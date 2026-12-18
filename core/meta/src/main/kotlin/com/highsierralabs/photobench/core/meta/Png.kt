package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaKind
import java.util.zip.CRC32
import java.util.zip.Inflater

/**
 * Pass 1 for PNG (T02 M4): the signature, then chunks (length, type, data, CRC) to IEND. Kept chunks are the image and
 * its colour signalling; every other ancillary chunk is dropped; an unknown critical chunk is refused. A CRC mismatch
 * on a kept chunk is MALFORMED; a dropped chunk's CRC is not checked.
 */
internal object Png {
    private val KEEP: Set<String> = setOf(
        "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "pHYs",
        "cICP", "mDCv", "cLLi", "mDCV", "cLLI", "acTL", "fcTL", "fdAT",
    )

    /** A dropped chunk is read whole for classification only up to this size; a larger one is classed by its type. */
    const val READ_CAP = 1 shl 20

    /** The orientation eXIf chunk: length 26, type, the TIFF, CRC (38 bytes). */
    fun orientationChunk(n: Int): ByteArray {
        val tiff = orientationTiff(n)
        val type = byteArrayOf(0x65, 0x58, 0x49, 0x66)
        val crc = CRC32().apply { update(type); update(tiff) }.value
        return byteArrayOf(0, 0, 0, 0x1A) + type + tiff + byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte())
    }

    fun walk(r: Reader, found: Found, scratch: ByteArray): Walked {
        val ops = OpList()
        r.skip(8) // the signature, checked by the sniff
        ops.copy(0, 8)
        var insertAt = -1
        var first = true
        var sawIdat = false
        val type = ByteArray(4)
        while (true) {
            val at = r.pos
            val len = r.be32()
            if (len > 0x7FFFFFFFL) fail(MetaFailure.MALFORMED, "chunk length at $at")
            val crc = CRC32()
            r.read(type, 0, 4, crc)
            if (!type.all { (it in 'A'.code.toByte()..'Z'.code.toByte()) || (it in 'a'.code.toByte()..'z'.code.toByte()) }) {
                fail(MetaFailure.MALFORMED, "bad chunk type at $at")
            }
            val name = String(type, Charsets.ISO_8859_1)
            if (first && name != "IHDR") fail(MetaFailure.MALFORMED, "first chunk is not IHDR at $at")
            first = false
            if (name in KEEP) {
                r.skip(len, crc)
                val stored = r.be32()
                if (stored != crc.value) fail(MetaFailure.MALFORMED, "CRC of $name at $at")
                ops.copy(at, 12 + len)
                when (name) {
                    "IHDR" -> insertAt = ops.mark()
                    "IDAT", "fdAT" -> sawIdat = true
                    "iCCP", "sRGB" -> found.colourProfile = true
                }
                if (name == "IEND") break
            } else {
                if (name[0] in 'A'..'Z') fail(MetaFailure.UNSUPPORTED_FEATURE, "unknown critical chunk $name at $at")
                classify(r, name, len, found, scratch)
                r.skip(4) // CRC, not checked on a dropped chunk
                found.dropped += 12 + len
            }
        }
        if (!sawIdat) fail(MetaFailure.MALFORMED, "no IDAT before IEND")
        r.stopCrc()
        val walkEnd = r.pos
        val crc = r.crcValue()
        val trailing = r.countRest()
        if (trailing > 0) {
            found.kinds += MetaKind.OTHER_EMBEDDED
            found.dropped += trailing
        }
        val at = insertAt
        return Walked(found, walkEnd + trailing, walkEnd, crc, true) { keep -> ops.with(at, keep?.let(::orientationChunk)) }
    }

    private fun classify(r: Reader, name: String, len: Long, found: Found, scratch: ByteArray) {
        val kinds = found.kinds
        val sink = found.sink
        when (name) {
            "tIME" -> {
                kinds += MetaKind.DATES
                if (sink != null && len == 7L) {
                    r.read(scratch, 0, 7)
                    sink.pngTime(scratch)
                } else {
                    r.skip(len)
                }
                return
            }
            "caBX" -> { kinds += MetaKind.CONTENT_CREDENTIALS; sink?.pngChunk(name, 12 + len); r.skip(len); return }
            "gmAP", "gdAT" -> { kinds += MetaKind.HDR_GAIN_MAP; sink?.pngChunk(name, 12 + len); r.skip(len); return }
            "tEXt", "zTXt", "iTXt", "eXIf" -> Unit
            else -> { kinds += MetaKind.OTHER; sink?.pngChunk(name, 12 + len); r.skip(len); return }
        }
        if (len > READ_CAP) {
            // Too large to read for classification: the keyword (at most 79 bytes and a NUL) is enough for text.
            val head = minOf(len, 80L).toInt()
            r.read(scratch, 0, head)
            r.skip(len - head)
            if (name == "eXIf") found.exif(null) else found.textKind(textKind(keyword(scratch, head)))
            sink?.block(BlockKind.UNKNOWN, "$name chunk too large to read", 12 + len)
            return
        }
        val n = len.toInt()
        val d = if (n <= scratch.size) scratch else ByteArray(n)
        r.read(d, 0, n)
        if (sink != null) {
            if (name == "eXIf") {
                val off = if (Hints.startsWith(d, 0, n, "Exif\u0000\u0000")) 6 else 0
                sink.exif(d, off, n - off)
            } else {
                sink.pngText(name, d, n, 12 + len)
            }
        }
        when (name) {
            "eXIf" -> {
                val off = if (Hints.startsWith(d, 0, n, "Exif\u0000\u0000")) 6 else 0
                found.exif(Tiff.read(d, off, n - off))
            }
            "tEXt" -> found.textKind(textKind(keyword(d, n)))
            "zTXt" -> {
                val kw = keyword(d, n)
                val k = textKind(kw)
                if (k == MetaKind.XMP && kw.length + 2 <= n) {
                    inflate(d, kw.length + 2, n - kw.length - 2)?.let { Hints.xmp(it, 0, it.size, found) } ?: found.xmpUnread()
                } else {
                    found.textKind(k)
                }
            }
            "iTXt" -> {
                val kw = keyword(d, n)
                val k = textKind(kw)
                if (k != MetaKind.XMP) {
                    found.textKind(k)
                    return
                }
                // keyword\0 flag method language\0 translated\0 text
                var i = kw.length + 1
                if (i + 2 > n) { found.xmpUnread(); return }
                val compressed = d[i].toInt() != 0
                i += 2
                while (i < n && d[i].toInt() != 0) i++
                i++
                while (i < n && d[i].toInt() != 0) i++
                i++
                if (i > n) { found.xmpUnread(); return }
                if (compressed) inflate(d, i, n - i)?.let { Hints.xmp(it, 0, it.size, found) } ?: found.xmpUnread()
                else Hints.xmp(d, i, n - i, found)
            }
        }
    }

    private fun keyword(d: ByteArray, n: Int): String {
        var end = 0
        while (end < n && end < 79 && d[end].toInt() != 0) end++
        return String(d, 0, end, Charsets.ISO_8859_1)
    }

    private fun textKind(keyword: String): MetaKind = when (keyword) {
        "XML:com.adobe.xmp", "Raw profile type xmp" -> MetaKind.XMP
        "Raw profile type iptc" -> MetaKind.IPTC
        else -> when (textGroup(keyword)) {
            MetaGroup.IDENTITY -> MetaKind.AUTHOR
            MetaGroup.DATES -> MetaKind.DATES
            MetaGroup.SOFTWARE -> MetaKind.SOFTWARE
            MetaGroup.CAMERA -> MetaKind.CAMERA
            else -> if (keyword.lowercase() in COMMENT_KEYWORDS) MetaKind.COMMENTS else MetaKind.OTHER
        }
    }

    private val COMMENT_KEYWORDS = setOf("comment", "description", "title", "disclaimer", "warning")

    /**
     * (M8) The viewer's group for a PNG text keyword other than XMP and raw profiles, by what the PNG specification's
     * keywords mean (case ignored): Author and Copyright IDENTITY, Software SOFTWARE, Creation Time (and ImageMagick's
     * date:create, date:modify, date:timestamp) DATES, Source (the device) CAMERA; Title, Description, Comment, Disclaimer,
     * Warning and every unknown keyword COMMENTS. The report's kind for the same keyword follows the same meaning (an
     * unknown keyword is OTHER there).
     */
    internal fun textGroup(keyword: String): MetaGroup = when (keyword.lowercase()) {
        "author", "copyright" -> MetaGroup.IDENTITY
        "software" -> MetaGroup.SOFTWARE
        "creation time", "date:create", "date:modify", "date:timestamp" -> MetaGroup.DATES
        "source" -> MetaGroup.CAMERA
        else -> MetaGroup.COMMENTS
    }

    /** Inflates at most [READ_CAP] bytes; null when the data is not a valid zlib stream. */
    internal fun inflate(d: ByteArray, off: Int, len: Int): ByteArray? {
        val inf = Inflater()
        return try {
            inf.setInput(d, off, len)
            var out = ByteArray(minOf(READ_CAP, maxOf(1024, len * 4)))
            var n = 0
            while (!inf.finished() && n < READ_CAP) {
                if (n == out.size) out = out.copyOf(minOf(READ_CAP, out.size * 2))
                val k = inf.inflate(out, n, out.size - n)
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break
                n += k
            }
            out.copyOf(n)
        } catch (e: java.util.zip.DataFormatException) {
            null
        } finally {
            inf.end()
        }
    }
}
