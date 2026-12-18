package com.highsierralabs.photobench.core.model.fixtures

import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest

/**
 * The independent reader of OUT-4's checks (it shares no code with core/meta). Walks JPEG segments, PNG chunks and WebP
 * RIFF chunks; never searches bytes for a signature. Reads a File as a stream (a 25 MB photo is not loaded whole) or a
 * small ByteArray. Findings name kinds and offsets, never a metadata value.
 */
object ContainerWalker {
    data class Part(val name: String, val offset: Long, val length: Long, val ident: String?)
    data class Walk(val format: PictureFormat, val parts: List<Part>, val primaryEoiOffset: Long?, val trailingBytes: Long, val problems: List<String>)

    fun walk(file: File): Walk = open(file) { run(it, false, null).walk }
    fun walk(bytes: ByteArray): Walk = run(src(bytes), false, null).walk

    /**
     * What a clean file may not hold (empty = clean): EXIF (or more than orientation when allowOrientation), XMP, extended
     * XMP, APP13, COM, MPF, APP11, ISO 21496-1, any APPn but JFIF/ICC_PROFILE/Adobe, a JFIF or EXIF thumbnail, bytes after
     * the primary EOI; PNG eXIf, tEXt, zTXt, iTXt, tIME, caBX, gmAP, gdAT; WebP EXIF, XMP, unknown chunks. A file that
     * cannot be walked (truncated, malformed, another format) is a finding too.
     */
    fun findings(file: File, allowOrientation: Boolean = false): List<String> = open(file) { run(it, allowOrientation, null).findings }
    fun findings(bytes: ByteArray, allowOrientation: Boolean = false): List<String> = run(src(bytes), allowOrientation, null).findings

    /** JPEG APP2 ICC_PROFILE; PNG iCCP or sRGB; WebP ICCP. */
    fun hasIcc(file: File): Boolean = open(file) { s ->
        val r = run(s, false, null)
        r.walk.parts.any { (it.name.startsWith("APP2") && it.ident == "ICC_PROFILE") || it.name == "iCCP" || it.name == "sRGB" || it.name == "ICCP" }
    }

    /** JPEG: SHA-256 of the bytes from the first SOS to the primary EOI (both markers included); PNG: of the IDAT data; WebP: of the VP8/VP8L payload. */
    fun imageDataHash(file: File): String = open(file) { s ->
        val md = MessageDigest.getInstance("SHA-256")
        run(s, false, md)
        md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /** imageDataHash of a small byte array. */
    fun imageDataHash(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        run(src(bytes), false, md)
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    // ------------------------------------------------------------------ reading

    private fun <T> open(file: File, body: (Src) -> T): T = BufferedInputStream(FileInputStream(file), 1 shl 16).use { body(Src(it)) }
    private fun src(bytes: ByteArray) = Src(ByteArrayInputStream(bytes))

    private class Src(private val input: InputStream) {
        var pos = 0L
            private set
        /** When set, every byte read is fed to it. */
        var tap: MessageDigest? = null

        fun peek(n: Int): ByteArray {
            input.mark(n)
            val b = ByteArray(n)
            var got = 0
            while (got < n) {
                val k = input.read(b, got, n - got)
                if (k < 0) break
                got += k
            }
            input.reset()
            return b.copyOf(got)
        }

        fun u8(): Int {
            val c = input.read()
            if (c < 0) throw EOFException()
            pos++
            tap?.update(c.toByte())
            return c
        }

        fun be16(): Int = (u8() shl 8) or u8()
        fun le32(): Long = u8().toLong() or (u8().toLong() shl 8) or (u8().toLong() shl 16) or (u8().toLong() shl 24)
        fun be32(): Long = (u8().toLong() shl 24) or (u8().toLong() shl 16) or (u8().toLong() shl 8) or u8().toLong()

        fun bytes(n: Int): ByteArray {
            val b = ByteArray(n)
            var got = 0
            while (got < n) {
                val k = input.read(b, got, n - got)
                if (k < 0) throw EOFException()
                got += k
            }
            pos += n
            tap?.update(b)
            return b
        }

        /** Skips n bytes, feeding the tap if set. */
        fun skip(n: Long) {
            if (tap != null) {
                var left = n
                val buf = ByteArray(8192)
                while (left > 0) {
                    val k = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                    if (k < 0) throw EOFException()
                    tap!!.update(buf, 0, k)
                    pos += k
                    left -= k
                }
                return
            }
            var left = n
            while (left > 0) {
                val k = input.skip(left)
                if (k <= 0) {
                    if (input.read() < 0) throw EOFException()
                    pos++; left--
                } else {
                    pos += k; left -= k
                }
            }
        }

        /** Counts the bytes left. */
        fun rest(): Long {
            var n = 0L
            val buf = ByteArray(8192)
            while (true) {
                val k = input.read(buf)
                if (k < 0) return n
                n += k
            }
        }
    }

    private class Result(val walk: Walk, val findings: List<String>)

    private fun run(s: Src, allowOrientation: Boolean, hash: MessageDigest?): Result {
        val format = PictureFormat.sniff(s.peek(32))
        return when (format) {
            PictureFormat.JPEG -> jpeg(s, allowOrientation, hash)
            PictureFormat.PNG -> png(s, hash)
            PictureFormat.WEBP -> webp(s, hash)
            else -> Result(Walk(format, emptyList(), null, 0, listOf("not walked: $format")), listOf("not a JPEG, PNG or WebP: $format cannot be checked"))
        }
    }

    /** A printable identifier, or null; never longer than 40 characters. */
    private fun identOf(payload: ByteArray): String? {
        var end = 0
        while (end < payload.size && end < 40 && payload[end].toInt() != 0) end++
        if (end == 0) return null
        val s = String(payload, 0, end, Charsets.ISO_8859_1)
        return if (s.all { it in ' '..'~' }) s else null
    }

    private fun jpeg(s: Src, allowOrientation: Boolean, hash: MessageDigest?): Result {
        val parts = ArrayList<Part>()
        val problems = ArrayList<String>()
        val found = ArrayList<String>()
        var eoi: Long? = null
        var trailing = 0L
        var sawSos = false
        try {
            if (s.u8() != 0xFF || s.u8() != 0xD8) {
                problems += "no SOI"
            } else {
                parts += Part("SOI", 0, 2, null)
                var pending = -1 // a marker found at the end of entropy-coded data
                while (true) {
                    val markerAt: Long
                    val m: Int
                    if (pending >= 0) {
                        m = pending; pending = -1; markerAt = s.pos - 2
                    } else {
                        val start = s.pos
                        if (s.u8() != 0xFF) { problems += "expected a marker at $start"; break }
                        var x = s.u8()
                        while (x == 0xFF) x = s.u8()
                        m = x; markerAt = s.pos - 2
                    }
                    if (m == 0xDA && !sawSos && hash != null) {
                        sawSos = true
                        hash.update(0xFF.toByte()); hash.update(0xDA.toByte())
                        s.tap = hash
                    }
                    if (m == 0xD9) {
                        parts += Part("EOI", markerAt, 2, null)
                        eoi = markerAt
                        s.tap = null
                        break
                    }
                    if (m in 0xD0..0xD7 || m == 0x01) {
                        parts += Part(markerName(m), markerAt, 2, null)
                        continue
                    }
                    val len = s.be16()
                    if (len < 2) { problems += "bad segment length at $markerAt"; break }
                    val payload = s.bytes(len - 2)
                    val name = markerName(m)
                    val ident = when {
                        m == 0xEB && payload.size >= 2 && payload[0] == 'J'.code.toByte() && payload[1] == 'P'.code.toByte() -> "JP"
                        m in 0xE0..0xEF -> identOf(payload)
                        else -> null
                    }
                    parts += Part(name, markerAt, len + 2L, ident)
                    jpegFinding(m, ident, payload, markerAt, allowOrientation, found)
                    if (m == 0xDA) {
                        // Entropy-coded data until a marker that is not a stuffed 00 or a restart.
                        val ecsAt = s.pos
                        while (true) {
                            val c = s.u8()
                            if (c != 0xFF) continue
                            var d = s.u8()
                            while (d == 0xFF) d = s.u8()
                            if (d == 0x00 || d in 0xD0..0xD7) continue
                            pending = d
                            break
                        }
                        parts += Part("ECS", ecsAt, s.pos - 2 - ecsAt, null)
                    }
                }
            }
            if (eoi != null) trailing = s.rest()
        } catch (e: EOFException) {
            problems += "truncated at ${s.pos}"
        }
        if (trailing > 0) found += "$trailing bytes after the primary EOI"
        if (eoi == null && problems.none { it.startsWith("truncated") }) problems += "no EOI"
        found += problems.map { "malformed JPEG: $it" }
        return Result(Walk(PictureFormat.JPEG, parts, eoi, trailing, problems), found)
    }

    private fun markerName(m: Int): String = when (m) {
        in 0xE0..0xEF -> "APP${m - 0xE0}"
        in 0xC0..0xC3, in 0xC5..0xC7, in 0xC9..0xCB, in 0xCD..0xCF -> "SOF${m - 0xC0}"
        0xC4 -> "DHT"; 0xCC -> "DAC"; 0xDB -> "DQT"; 0xDA -> "SOS"; 0xDD -> "DRI"; 0xFE -> "COM"; 0xD8 -> "SOI"; 0xD9 -> "EOI"
        in 0xD0..0xD7 -> "RST${m - 0xD0}"
        else -> "M%02X".format(m)
    }

    private fun jpegFinding(m: Int, ident: String?, payload: ByteArray, at: Long, allowOrientation: Boolean, found: MutableList<String>) {
        when {
            m == 0xFE -> found += "COM comment at $at"
            m == 0xED -> found += "APP13 (IPTC/Photoshop) at $at"
            m == 0xEB -> found += "APP11 (${if (ident == "JP") "JUMBF/C2PA" else "unknown"}) at $at"
            m == 0xE1 && ident == "Exif" -> exifFindings(payload, 6, at, allowOrientation, found)
            m == 0xE1 && ident == JpegFixtures.XMP_ID -> found += "XMP (APP1) at $at"
            m == 0xE1 && ident == JpegFixtures.EXT_XMP_ID -> found += "extended XMP (APP1) at $at"
            m == 0xE2 && ident == "MPF" -> found += "MPF (APP2) at $at"
            m == 0xE2 && ident == JpegFixtures.ISO_21496_ID -> found += "ISO 21496-1 gain-map metadata (APP2) at $at"
            m == 0xE0 && ident == "JFIF" -> {
                // JFIF\0 ver(2) units(1) xd(2) yd(2) xthumb(1) ythumb(1)
                if (payload.size >= 14 && ((payload[12].toInt() and 0xFF) != 0 || (payload[13].toInt() and 0xFF) != 0)) found += "JFIF thumbnail at $at"
            }
            m == 0xE2 && ident == "ICC_PROFILE" -> Unit
            m == 0xEE && ident == "Adobe" -> Unit
            m in 0xE0..0xEF -> found += "APP${m - 0xE0} ${ident ?: "(unnamed)"} at $at"
        }
    }

    /** EXIF findings from the TIFF block that starts at tiffAt in payload. */
    private fun exifFindings(payload: ByteArray, tiffAt: Int, at: Long, allowOrientation: Boolean, found: MutableList<String>) {
        val tiff = payload.copyOfRange(minOf(tiffAt, payload.size), payload.size)
        val tags = ifd0Tags(tiff)
        if (tags == null) {
            found += "EXIF (unreadable) at $at"
            return
        }
        if (!allowOrientation) found += "EXIF at $at"
        else if (tags.first.any { it != 0x0112 }) found += "EXIF with more than orientation at $at"
        if (tags.second) found += "EXIF thumbnail (IFD1) at $at"
    }

    /** IFD0's tags and whether a next IFD (IFD1) follows; null when the TIFF header or IFD0 is unreadable. */
    private fun ifd0Tags(t: ByteArray): Pair<List<Int>, Boolean>? {
        if (t.size < 8) return null
        val le = when {
            t[0] == 'I'.code.toByte() && t[1] == 'I'.code.toByte() -> true
            t[0] == 'M'.code.toByte() && t[1] == 'M'.code.toByte() -> false
            else -> return null
        }
        fun u16(i: Int) = if (le) (t[i].toInt() and 0xFF) or ((t[i + 1].toInt() and 0xFF) shl 8) else ((t[i].toInt() and 0xFF) shl 8) or (t[i + 1].toInt() and 0xFF)
        fun u32(i: Int) = if (le) le32(t, i) else be32(t, i)
        val ifd = u32(4)
        if (ifd < 8 || ifd + 2 > t.size) return null
        val n = u16(ifd.toInt())
        val end = ifd.toInt() + 2 + 12 * n
        if (end + 4 > t.size) return null
        val tags = (0 until n).map { u16(ifd.toInt() + 2 + 12 * it) }
        return tags to (u32(end) != 0L)
    }

    private val PNG_BANNED = setOf("eXIf", "tEXt", "zTXt", "iTXt", "tIME", "caBX", "gmAP", "gdAT")

    private fun png(s: Src, hash: MessageDigest?): Result {
        val parts = ArrayList<Part>()
        val problems = ArrayList<String>()
        val found = ArrayList<String>()
        var trailing = 0L
        var ended: Long? = null
        try {
            s.bytes(8)
            parts += Part("signature", 0, 8, null)
            while (true) {
                val at = s.pos
                val len = s.be32()
                val type = String(s.bytes(4), Charsets.ISO_8859_1)
                if (!type.all { it in 'A'..'Z' || it in 'a'..'z' }) { problems += "bad chunk type at $at"; break }
                if (type == "IDAT" && hash != null) s.tap = hash
                s.skip(len)
                s.tap = null
                s.bytes(4) // CRC
                parts += Part(type, at, len + 12, null)
                if (type in PNG_BANNED) found += "PNG $type at $at"
                if (type == "IEND") { ended = at; break }
            }
            if (ended != null) trailing = s.rest()
        } catch (e: EOFException) {
            problems += "truncated at ${s.pos}"
        }
        if (trailing > 0) found += "$trailing bytes after IEND"
        if (ended == null && problems.isEmpty()) problems += "no IEND"
        found += problems.map { "malformed PNG: $it" }
        return Result(Walk(PictureFormat.PNG, parts, null, trailing, problems), found)
    }

    private val WEBP_KNOWN = setOf("VP8X", "VP8 ", "VP8L", "ALPH", "ICCP", "ANIM", "ANMF")

    private fun webp(s: Src, hash: MessageDigest?): Result {
        val parts = ArrayList<Part>()
        val problems = ArrayList<String>()
        val found = ArrayList<String>()
        var trailing = 0L
        try {
            s.bytes(4)
            val riff = s.le32()
            s.bytes(4)
            parts += Part("RIFF", 0, 12, "WEBP")
            val end = 8 + riff
            while (s.pos < end) {
                val at = s.pos
                val fourcc = String(s.bytes(4), Charsets.ISO_8859_1)
                val len = s.le32()
                if ((fourcc == "VP8 " || fourcc == "VP8L") && hash != null) s.tap = hash
                s.skip(len)
                s.tap = null
                if (len % 2 == 1L) s.skip(1)
                parts += Part(fourcc.trimEnd(), at, 8 + len + (len and 1), null)
                when {
                    fourcc == "EXIF" -> found += "WebP EXIF at $at"
                    fourcc == "XMP " -> found += "WebP XMP at $at"
                    fourcc !in WEBP_KNOWN -> found += "WebP unknown chunk ${if (fourcc.all { it in ' '..'~' }) fourcc.trimEnd() else "(unnamed)"} at $at"
                }
            }
            trailing = s.rest()
        } catch (e: EOFException) {
            problems += "truncated at ${s.pos}"
        }
        if (trailing > 0) found += "$trailing bytes after the RIFF container"
        found += problems.map { "malformed WebP: $it" }
        return Result(Walk(PictureFormat.WEBP, parts, null, trailing, problems), found)
    }
}
