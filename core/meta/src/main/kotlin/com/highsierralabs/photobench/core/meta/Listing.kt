package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.concurrent.CancellationException

/** Text for display (v1.1, M7): bounded decoding, NULs and control characters out, a cut with a mark. */
internal object Text {
    /** The longest value shown, in characters. */
    const val CUT = 500

    /** The longest XMP packet shown: the one long text the viewer shows on purpose. */
    const val XMP_CUT = 20_000

    const val MARK = " ... (cut)"

    private val XPACKET = Regex("<\\?xpacket[^>]*\\?>")

    /** b[off, off+len) as UTF-8 (Latin-1 when it is not valid UTF-8), cleaned and cut at [max] characters. */
    fun utf8(b: ByteArray, off: Int, len: Int, max: Int = CUT): String {
        val n = bound(b, off, len, max * 4L + 4)
        val s = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b, off, n)).toString()
        } catch (e: CharacterCodingException) {
            String(b, off, n, Charsets.ISO_8859_1)
        }
        return clean(s, max, n < len)
    }

    /** b[off, off+len) as Latin-1 (PNG tEXt and zTXt), cleaned and cut. */
    fun latin1(b: ByteArray, off: Int, len: Int, max: Int = CUT): String {
        val n = minOf(len.toLong(), max + 1L).toInt()
        return clean(String(b, off, maxOf(0, n), Charsets.ISO_8859_1), max, n < len)
    }

    /** b[off, off+len) in [charset] (UTF-16 forms, Shift_JIS), cleaned and cut. */
    fun decode(b: ByteArray, off: Int, len: Int, charset: Charset, max: Int = CUT): String {
        var n = minOf(len.toLong(), max * 4L + 4).toInt()
        if (charset.name().startsWith("UTF-16")) n -= n % 2
        return clean(String(b, off, maxOf(0, n), charset), max, n < len)
    }

    /** An XMP packet as text: the xpacket wrappers and the padding removed, cut at [max]. With [marked], NUL runs before the last other character become [MetaLister.XMP_HIDDEN_MARK]. */
    fun xmp(b: ByteArray, off: Int, len: Int, max: Int = XMP_CUT, marked: Boolean = false): String {
        val n = bound(b, off, len, max * 4L + 4)
        var raw = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
                .decode(ByteBuffer.wrap(b, off, n)).toString()
        } catch (e: CharacterCodingException) {
            String(b, off, n, Charsets.ISO_8859_1)
        }
        if (marked) raw = NUL_RUN.replace(raw.trimEnd('\u0000'), MetaLister.XMP_HIDDEN_MARK)
        return clean(XPACKET.replace(raw.trimStart('﻿'), ""), max, n < len)
    }

    private val NUL_RUN = Regex("\u0000+")

    /**
     * (M9) An XMP packet as the viewer shows it: [MetaLister.XMP_HIDDEN] when Android blanked all of it,
     * [MetaLister.XMP_PART_HIDDEN] and the marked text when it blanked a part, otherwise [xmp]. [alreadyCut]: the bytes are
     * the start of a longer packet (an extended XMP joined up to its cap).
     */
    fun xmpShown(b: ByteArray, off: Int, len: Int, alreadyCut: Boolean = false): String = when (Hints.xmpBlanking(b, off, len)) {
        Hints.XmpBlanking.ALL -> MetaLister.XMP_HIDDEN
        Hints.XmpBlanking.PART -> MetaLister.XMP_PART_HIDDEN + withCut(xmp(b, off, len, XMP_CUT - MetaLister.XMP_PART_HIDDEN.length, marked = true), alreadyCut)
        Hints.XmpBlanking.NONE -> withCut(xmp(b, off, len), alreadyCut)
    }

    private fun withCut(t: String, alreadyCut: Boolean) = if (alreadyCut && !t.endsWith(MARK)) t + MARK else t

    /** At most [max] bytes from off, backed off to a UTF-8 character boundary when cut. */
    private fun bound(b: ByteArray, off: Int, len: Int, max: Long): Int {
        if (len <= 0) return 0
        if (len <= max) return len
        var n = max.toInt()
        while (n > 0 && (b[off + n].toInt() and 0xC0) == 0x80) n--
        return n
    }

    /** NUL runs become one space, other control characters (but tab and line breaks) go, the ends are trimmed, then the cut. */
    fun clean(s: String, max: Int = CUT, alreadyCut: Boolean = false): String {
        val sb = StringBuilder(minOf(s.length, max + 2))
        var nul = false
        for (c in s) {
            if (sb.length > max) break
            when {
                c == '\u0000' -> nul = true
                (c < ' ' && c != '\n' && c != '\t' && c != '\r') || c == '\u007F' -> Unit
                else -> {
                    if (nul && sb.isNotEmpty()) sb.append(' ')
                    nul = false
                    sb.append(c)
                }
            }
        }
        val t = sb.toString().trim()
        if (t.length > max) {
            var k = max
            if (Character.isHighSurrogate(t[k - 1])) k--
            return t.substring(0, k).trimEnd() + MARK
        }
        return if (alreadyCut) t + MARK else t
    }

    /** A decimal for reading: at most 6 places, trailing zeros dropped, never an exponent. */
    fun dec(x: BigDecimal): String {
        val r = x.setScale(6, RoundingMode.HALF_UP)
        return if (r.signum() == 0) "0" else r.stripTrailingZeros().toPlainString()
    }

    fun dec(x: Double): String = if (x.isNaN() || x.isInfinite()) x.toString() else dec(BigDecimal(x))

    /** Bytes as hex pairs, at most 64, with the count when more. */
    fun hex(b: ByteArray, off: Int, len: Int): String {
        val n = minOf(len, 64)
        val sb = StringBuilder(n * 3 + 24)
        for (i in 0 until n) {
            if (i > 0) sb.append(' ')
            val v = b[off + i].toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 15])
        }
        if (len > n) sb.append(" ... ($len bytes)")
        return sb.toString()
    }

    // ------------------------------------------------------------------ dates (M8)
    // Only separators change: the digits are the file's; no zone, calendar or locale is applied (no java.text, no
    // DateTimeFormatter). A value not exactly of the form, or with a field out of range, gives null: the caller shows it as
    // written.

    private fun digits(s: String, from: Int, n: Int): Int {
        if (from + n > s.length) return -1
        var v = 0
        for (k in from until from + n) {
            val c = s[k]
            if (c !in '0'..'9') return -1
            v = v * 10 + (c - '0')
        }
        return v
    }

    private fun dateOk(month: Int, day: Int) = month in 1..12 && day in 1..31
    private fun timeOk(h: Int, m: Int, s: Int) = h in 0..23 && m in 0..59 && s in 0..60

    /** EXIF "YYYY:MM:DD HH:MM:SS" as "YYYY-MM-DD HH:MM:SS", with " " and [offset] when that is a valid "+HH:MM"/"-HH:MM". */
    fun exifDateTime(s: String, offset: String? = null): String? {
        if (s.length != 19 || s[4] != ':' || s[7] != ':' || s[10] != ' ' || s[13] != ':' || s[16] != ':') return null
        if (digits(s, 0, 4) < 0 || !dateOk(digits(s, 5, 2), digits(s, 8, 2))) return null
        if (!timeOk(digits(s, 11, 2), digits(s, 14, 2), digits(s, 17, 2))) return null
        val base = s.substring(0, 4) + "-" + s.substring(5, 7) + "-" + s.substring(8)
        val o = offset?.let(::exifOffset)
        return if (o != null) "$base $o" else base
    }

    /** EXIF "YYYY:MM:DD" (GPSDateStamp) as "YYYY-MM-DD". */
    fun exifDate(s: String): String? {
        if (s.length != 10 || s[4] != ':' || s[7] != ':') return null
        if (digits(s, 0, 4) < 0 || !dateOk(digits(s, 5, 2), digits(s, 8, 2))) return null
        return s.substring(0, 4) + "-" + s.substring(5, 7) + "-" + s.substring(8)
    }

    /** An EXIF OffsetTime "+HH:MM" or "-HH:MM", as written, when valid. */
    fun exifOffset(s: String): String? {
        if (s.length != 6 || (s[0] != '+' && s[0] != '-') || s[3] != ':') return null
        return if (digits(s, 1, 2) in 0..23 && digits(s, 4, 2) in 0..59) s else null
    }

    /** IPTC-IIM "CCYYMMDD" as "YYYY-MM-DD". */
    fun iptcDate(s: String): String? {
        if (s.length != 8 || digits(s, 0, 4) < 0 || !dateOk(digits(s, 4, 2), digits(s, 6, 2))) return null
        return s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6)
    }

    /** IPTC-IIM "HHMMSS±HHMM" as "HH:MM:SS ±HH:MM" (and "HHMMSS" as "HH:MM:SS"). */
    fun iptcTime(s: String): String? {
        if (s.length != 6 && s.length != 11) return null
        if (!timeOk(digits(s, 0, 2), digits(s, 2, 2), digits(s, 4, 2))) return null
        val t = s.substring(0, 2) + ":" + s.substring(2, 4) + ":" + s.substring(4, 6)
        if (s.length == 6) return t
        if ((s[6] != '+' && s[6] != '-') || digits(s, 7, 2) !in 0..23 || digits(s, 9, 2) !in 0..59) return null
        return t + " " + s[6] + s.substring(7, 9) + ":" + s.substring(9)
    }

    /** "0x" and four upper-case hex digits (MetaField's key rule for an unknown tag). */
    fun hex4(tag: Int): String = "0x" + Integer.toHexString(tag and 0xFFFF).uppercase().padStart(4, '0')

    /** True when the bytes (trailing NULs aside) are printable ASCII or line breaks. */
    fun printable(b: ByteArray, off: Int, len: Int): Boolean {
        var end = off + len
        while (end > off && b[end - 1].toInt() == 0) end--
        for (i in off until end) {
            val c = b[i].toInt() and 0xFF
            if (!(c in 0x20..0x7E || c == 0x0A || c == 0x0D || c == 0x09)) return false
        }
        return true
    }

    private const val HEX = "0123456789ABCDEF"
}

/**
 * Collects a [MetaListing] while a walk of M1, M4 or M5 runs (v1.1, M7). The walkers call it where they already hold a
 * segment or chunk; every method is guarded, so a damaged block marks the listing incomplete and the walk goes on.
 * Bounded: at most [MAX_FIELDS] fields and [MAX_BLOCKS] distinct blocks; blocks of the same kind and name are summed.
 */
internal class ListingSink {
    private val fields = ArrayList<MetaField>()
    private val blocks = LinkedHashMap<String, MetaBlock>()

    /** Something was not read (a damaged block, a cap reached): the listing is not complete. */
    var damaged = false

    private var gainSignal = false
    private var mpfBytes = 0L
    private var isoBytes = 0L
    private var trailingBytes = 0L
    private var jumbfBytes = 0L
    private var jumbfC2pa = false

    /** (M9, review item 9) The extended XMP of the first GUID met: its declared length, its bytes up to [EXT_CAP], the pieces placed. */
    private var extGuid: String? = null
    private var extFull = -1L
    private var extBuf: ByteArray? = null
    private val extPieces = ArrayList<IntArray>()

    /** (M9, review item 8) The listing's inflate work across the file. */
    private val inflateBudget = Png.InflateBudget()

    val full: Boolean get() = fields.size >= MAX_FIELDS

    fun field(group: MetaGroup, key: String, label: String, value: String) {
        if (fields.size >= MAX_FIELDS) {
            damaged = true
            return
        }
        fields += MetaField(group, key, label, value.ifEmpty { "(empty)" })
    }

    fun block(kind: BlockKind, name: String, bytes: Long) {
        if (bytes <= 0) return
        val k = kind.name + "|" + name
        val cur = blocks[k]
        if (cur == null && blocks.size >= MAX_BLOCKS) {
            damaged = true
            return
        }
        blocks[k] = MetaBlock(kind, name, (cur?.bytes ?: 0L) + bytes)
    }

    private inline fun guarded(body: () -> Unit) {
        try {
            body()
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            damaged = true
        }
    }

    // ------------------------------------------------------------------ shared

    /** An EXIF TIFF block at b[off, off+len). */
    fun exif(b: ByteArray, off: Int, len: Int) = guarded {
        if (full) damaged = true else ExifLister(b, off, len, this).run()
    }

    /** An XMP packet at b[off, off+len), as text in the XMP group. */
    fun xmp(key: String, b: ByteArray, off: Int, len: Int) = guarded {
        if (len <= 0) return@guarded
        if (Hints.contains(b, off, len, "hdrgm:") || Hints.contains(b, off, len, "GainMap")) gainSignal = true
        field(MetaGroup.XMP, key, if (key == "XMP") "XMP packet" else "Extended XMP", Text.xmpShown(b, off, len))
    }

    /** IPTC-IIM datasets at b[off, off+len): one field per dataset, "IPTC:r:d", in file order. */
    fun iim(b: ByteArray, off: Int, len: Int) = guarded {
        var i = off
        val end = off + len
        fun u8(k: Int) = b[k].toInt() and 0xFF
        while (i < end) {
            if (b[i].toInt() == 0) break // padding after the last dataset
            if (u8(i) != 0x1C || i + 5 > end) {
                damaged = true
                break
            }
            val rec = u8(i + 1)
            val ds = u8(i + 2)
            var l = ((u8(i + 3) shl 8) or u8(i + 4)).toLong()
            i += 5
            if (l and 0x8000L != 0L) {
                val k = (l and 0x7FFF).toInt()
                if (k == 0 || k > 4 || i + k > end) {
                    damaged = true
                    break
                }
                l = 0
                for (j in 0 until k) l = (l shl 8) or u8(i + j).toLong()
                i += k
            }
            if (i + l > end) {
                damaged = true
                break
            }
            if (full) {
                damaged = true
                break
            }
            val n = l.toInt()
            field(MetaGroup.IPTC, "IPTC:$rec:$ds", Iptc.label(rec, ds), Iptc.value(rec, ds, b, i, n))
            i += n
        }
    }

    /** Photoshop image resources at p[from, end): the IPTC-NAA resource (0x0404) is read; true when one was found. */
    fun photoshop(p: ByteArray, from: Int, end: Int): Boolean {
        var found = false
        guarded {
            fun u8(k: Int) = p[k].toInt() and 0xFF
            var i = from
            while (i + 12 <= end) {
                if (!Text.printable(p, i, 4)) {
                    damaged = true
                    break
                }
                val id = (u8(i + 4) shl 8) or u8(i + 5)
                val nameLen = u8(i + 6)
                var j = i + 7 + nameLen
                if ((1 + nameLen) % 2 == 1) j++
                if (j + 4 > end) {
                    damaged = true
                    break
                }
                val size = (u8(j).toLong() shl 24) or (u8(j + 1).toLong() shl 16) or (u8(j + 2).toLong() shl 8) or u8(j + 3).toLong()
                val at = j + 4
                if (at + size > end) {
                    damaged = true
                    break
                }
                if (id == 0x0404) {
                    found = true
                    iim(p, at, size.toInt())
                }
                i = (at + size + (size and 1)).toInt()
            }
        }
        return found
    }

    // ------------------------------------------------------------------ JPEG

    /** An APPn segment: payload p[0, n), identifier id, total bytes from its marker. */
    fun jpegApp(m: Int, id: String?, p: ByteArray, n: Int, total: Long) = guarded {
        when (m) {
            0xE0 -> when (id) {
                "JFIF" -> if (n >= 14 && (p[12].toInt() != 0 || p[13].toInt() != 0)) block(BlockKind.THUMBNAIL, "JFIF thumbnail", total)
                "JFXX" -> block(BlockKind.THUMBNAIL, "JFIF extension thumbnail", total)
                else -> unknownApp(m, total)
            }
            0xE1 -> when (id) {
                "Exif" -> if (n >= 6) exif(p, 6, n - 6) else damaged = true
                Jpeg.XMP_ID -> xmp("XMP", p, id.length + 1, n - id.length - 1)
                Jpeg.EXT_XMP_ID -> extendedXmp(p, id.length + 1, n - id.length - 1)
                else -> unknownApp(m, total)
            }
            0xE2 -> when (id) {
                "ICC_PROFILE" -> Unit // a colour profile, not metadata (MetaListing's KDoc)
                "MPF" -> mpfBytes += total
                Jpeg.ISO_21496_ID -> {
                    isoBytes += total
                    gainSignal = true
                }
                else -> unknownApp(m, total)
            }
            0xEB -> if (Hints.startsWith(p, 0, n, "JP")) {
                jumbfBytes += total
                if (Hints.contains(p, 0, n, "c2pa")) jumbfC2pa = true
            } else {
                unknownApp(m, total)
            }
            0xED -> if (id == "Photoshop 3.0") {
                if (!photoshop(p, 14, n)) block(BlockKind.UNKNOWN, "Photoshop resources (APP13)", total)
            } else {
                unknownApp(m, total)
            }
            0xEE -> if (id != "Adobe") unknownApp(m, total)
            else -> unknownApp(m, total)
        }
    }

    private fun unknownApp(m: Int, total: Long) = block(BlockKind.UNKNOWN, "APP${m - 0xE0} segment", total)

    /**
     * One extended XMP segment: a 32-character GUID, the packet's full length and this piece's offset (both big-endian),
     * then the piece (M9, review item 9). Pieces of the first GUID met are placed at their offsets in a buffer of at most
     * [EXT_CAP] bytes, whatever their order; a piece of another GUID, another full length, or one past the full length is
     * not listed and marks the listing incomplete. [finish] shows the bytes from 0 to the first gap.
     */
    private fun extendedXmp(p: ByteArray, off: Int, len: Int) {
        if (len < 40) {
            damaged = true
            return
        }
        if (Hints.contains(p, off, len, "hdrgm:") || Hints.contains(p, off, len, "GainMap")) gainSignal = true
        fun be32(k: Int): Long = ((p[k].toLong() and 0xFF) shl 24) or ((p[k + 1].toLong() and 0xFF) shl 16) or
            ((p[k + 2].toLong() and 0xFF) shl 8) or (p[k + 3].toLong() and 0xFF)
        val guid = String(p, off, 32, Charsets.ISO_8859_1)
        val full = be32(off + 32)
        val at = be32(off + 36)
        val n = len - 40
        if (extGuid == null) {
            extGuid = guid
            extFull = full
            extBuf = ByteArray(minOf(full, EXT_CAP.toLong()).toInt())
        } else if (guid != extGuid || full != extFull) {
            damaged = true
            return
        }
        if (at + n > full) {
            damaged = true
            return
        }
        val buf = extBuf ?: return
        if (at >= buf.size) return // past what is shown: the cut covers it
        if (extPieces.size >= MAX_EXT_PIECES) {
            damaged = true
            return
        }
        val s = at.toInt()
        val e = minOf(at + n, buf.size.toLong()).toInt()
        if (e > s) {
            System.arraycopy(p, off + 40, buf, s, e - s)
            extPieces += intArrayOf(s, e)
        }
    }

    /** The extended XMP's bytes covered from offset 0 without a gap. */
    private fun extCovered(): Int {
        var covered = 0
        for (pc in extPieces.sortedBy { it[0] }) {
            if (pc[0] > covered) break
            if (pc[1] > covered) covered = pc[1]
        }
        return covered
    }

    /** A COM segment's payload p[0, n). */
    fun jpegComment(p: ByteArray, n: Int) = guarded { field(MetaGroup.COMMENTS, "COM", "Comment", Text.utf8(p, 0, n)) }

    /** Bytes after the primary image's EOI. */
    fun jpegTrailing(bytes: Long) {
        trailingBytes += bytes
    }

    // ------------------------------------------------------------------ PNG

    /** A tEXt, zTXt or iTXt chunk's data d[0, n); total is the chunk's size with length, type and CRC. */
    fun pngText(type: String, d: ByteArray, n: Int, total: Long) = guarded { pngTextBody(type, d, n, total) }

    private fun pngTextBody(type: String, d: ByteArray, n: Int, total: Long) {
        if (full) { // (M9, review item 8) the field cap reached: nothing more is read, let alone inflated
            damaged = true
            return
        }
        var k = 0
        while (k < n && k < 80 && d[k].toInt() != 0) k++
        if (k == 0 || k >= n || k > 79) {
            damaged = true
            return
        }
        val kw = String(d, 0, k, Charsets.ISO_8859_1)
        var i = k + 1
        val utf8: Boolean
        var src = d
        var off: Int
        var len: Int
        when (type) {
            "tEXt" -> {
                utf8 = false; off = i; len = n - i
            }
            "zTXt" -> {
                if (i >= n) {
                    damaged = true
                    return
                }
                val z = Png.inflate(d, i + 1, n - i - 1, inflateBudget)
                if (z == null) {
                    damaged = true
                    return
                }
                if (!z.finished) damaged = true // (M9, review item 7) cut, or short of its end: what inflated is shown
                utf8 = false; src = z.bytes; off = 0; len = z.bytes.size
            }
            else -> {
                if (i + 2 > n) {
                    damaged = true
                    return
                }
                val compressed = d[i].toInt() != 0
                i += 2
                while (i < n && d[i].toInt() != 0) i++ // language tag
                i++
                while (i < n && d[i].toInt() != 0) i++ // translated keyword
                i++
                if (i > n) {
                    damaged = true
                    return
                }
                utf8 = true
                if (compressed) {
                    val z = Png.inflate(d, i, n - i, inflateBudget)
                    if (z == null) {
                        damaged = true
                        return
                    }
                    if (!z.finished) damaged = true
                    src = z.bytes; off = 0; len = z.bytes.size
                } else {
                    off = i; len = n - i
                }
            }
        }
        when {
            kw == "XML:com.adobe.xmp" -> xmp("XMP", src, off, len)
            kw.startsWith("Raw profile type ") -> rawProfile(kw.substring(17).lowercase(), src, off, len, total)
            else -> field(Png.textGroup(kw), "PNG:$type:$kw", kw, if (utf8) Text.utf8(src, off, len) else Text.latin1(src, off, len))
        }
    }

    /** ImageMagick's "Raw profile type <name>" text: a name, a decimal length, then hex digits. */
    private fun rawProfile(name: String, b: ByteArray, off: Int, len: Int, total: Long) {
        val end = off + len
        var i = off
        fun ws() { while (i < end && (b[i].toInt() == 0x20 || b[i].toInt() == 0x0A || b[i].toInt() == 0x0D || b[i].toInt() == 0x09)) i++ }
        ws()
        while (i < end && b[i].toInt() > 0x20) i++ // the profile's name
        ws()
        var declared = 0L
        var digits = 0
        while (i < end && b[i].toInt() in 48..57 && digits < 9) {
            declared = declared * 10 + (b[i].toInt() - 48); i++; digits++
        }
        if (digits == 0 || declared > Png.READ_CAP) {
            damaged = true
            return
        }
        val data = ByteArray(minOf(declared, (len / 2).toLong()).toInt())
        var n = 0
        var hi = -1
        while (i < end && n < data.size) {
            val c = b[i++].toInt().toChar()
            val v = Character.digit(c, 16)
            if (v < 0) {
                if (c > ' ') {
                    damaged = true
                    return
                }
                continue
            }
            if (hi < 0) hi = v else {
                data[n++] = ((hi shl 4) or v).toByte(); hi = -1
            }
        }
        if (n < declared) damaged = true
        when (name) {
            "exif", "app1" -> when {
                Hints.startsWith(data, 0, n, "Exif\u0000\u0000") -> exif(data, 6, n - 6)
                Hints.startsWith(data, 0, n, "II") || Hints.startsWith(data, 0, n, "MM") -> exif(data, 0, n)
                Hints.startsWith(data, 0, n, Jpeg.XMP_ID + "\u0000") -> xmp("XMP", data, Jpeg.XMP_ID.length + 1, n - Jpeg.XMP_ID.length - 1)
                else -> block(BlockKind.UNKNOWN, "Raw profile text chunk", total)
            }
            "iptc" -> when {
                Hints.startsWith(data, 0, n, "Photoshop 3.0\u0000") -> { if (!photoshop(data, 14, n)) block(BlockKind.UNKNOWN, "Raw profile text chunk", total) }
                Hints.startsWith(data, 0, n, "8BIM") -> { if (!photoshop(data, 0, n)) block(BlockKind.UNKNOWN, "Raw profile text chunk", total) }
                n > 0 && data[0].toInt() == 0x1C -> iim(data, 0, n)
                else -> block(BlockKind.UNKNOWN, "Raw profile text chunk", total)
            }
            "xmp" -> xmp("XMP", data, 0, n)
            else -> block(BlockKind.UNKNOWN, "Raw profile text chunk", total)
        }
    }

    /** A tIME chunk's seven bytes. */
    fun pngTime(d: ByteArray) = guarded {
        fun u8(k: Int) = d[k].toInt() and 0xFF
        fun two(v: Int) = v.toString().padStart(2, '0')
        val year = (u8(0) shl 8) or u8(1)
        field(MetaGroup.DATES, "PNG:tIME", "Last modified",
            "${year.toString().padStart(4, '0')}-${two(u8(2))}-${two(u8(3))} ${two(u8(4))}:${two(u8(5))}:${two(u8(6))} UTC")
    }

    /** A dropped PNG chunk that is not read: content credentials, a gain map, or an unknown chunk. */
    fun pngChunk(name: String, total: Long) = when (name) {
        "caBX" -> block(BlockKind.CONTENT_CREDENTIALS, "Content credentials (caBX)", total)
        "gmAP", "gdAT" -> block(BlockKind.GAIN_MAP, "Gain map ($name)", total)
        else -> block(BlockKind.UNKNOWN, "PNG chunk $name", total)
    }

    // ------------------------------------------------------------------ WebP

    /** A WebP EXIF or "XMP " chunk's payload d[0, n). */
    fun webpMeta(name: String, d: ByteArray, n: Int) = guarded {
        if (name == "EXIF") {
            val off = if (Hints.startsWith(d, 0, n, "Exif\u0000\u0000")) 6 else 0
            exif(d, off, n - off)
        } else {
            xmp("XMP", d, 0, n)
        }
    }

    /** A WebP chunk not read: C2PA or unknown. */
    fun webpChunk(name: String, total: Long) {
        val printable = name.all { it in ' '..'~' }
        when {
            name == "C2PA" -> block(BlockKind.CONTENT_CREDENTIALS, "Content credentials (C2PA)", total)
            printable -> block(BlockKind.UNKNOWN, "WebP chunk ${name.trimEnd()}", total)
            else -> block(BlockKind.UNKNOWN, "Unnamed WebP chunk", total)
        }
    }

    // ------------------------------------------------------------------ the result

    /** The listing: what the walk listed, the blocks only known at the end, complete only when nothing was missed. */
    fun finish(format: PictureFormat, walkComplete: Boolean): MetaListing {
        val ext = extBuf
        if (ext != null) {
            val covered = extCovered()
            if (covered < ext.size) damaged = true // a gap, or short of the declared length
            if (covered > 0) {
                if (fields.size < MAX_FIELDS) {
                    fields += MetaField(MetaGroup.XMP, "XMP:extended", "Extended XMP", Text.xmpShown(ext, 0, covered, covered < extFull))
                } else {
                    damaged = true
                }
            }
        }
        if (jumbfBytes > 0) {
            if (jumbfC2pa) block(BlockKind.CONTENT_CREDENTIALS, "Content credentials (C2PA)", jumbfBytes)
            else block(BlockKind.UNKNOWN, "JUMBF box (APP11)", jumbfBytes)
        }
        val gain = gainSignal || (mpfBytes > 0 && trailingBytes > 0)
        if (mpfBytes > 0) block(if (gain) BlockKind.GAIN_MAP else BlockKind.UNKNOWN, "Multi-picture index (MPF)", mpfBytes)
        if (isoBytes > 0) block(BlockKind.GAIN_MAP, "Gain map metadata (ISO 21496-1)", isoBytes)
        if (trailingBytes > 0) {
            if (gain) block(BlockKind.GAIN_MAP, "Gain map image", trailingBytes)
            else block(BlockKind.UNKNOWN, "Data after the image", trailingBytes)
        }
        return MetaListing(format, fields.toList(), blocks.values.toList(), walkComplete && !damaged)
    }

    companion object {
        const val MAX_FIELDS = 2000
        const val MAX_BLOCKS = 200

        /** (M9) The most extended XMP bytes kept: as many as [Text.XMP_CUT] characters can take. */
        const val EXT_CAP = Text.XMP_CUT * 4 + 4

        /** (M9) The most extended XMP pieces placed. */
        const val MAX_EXT_PIECES = 4096
    }
}

/** IPTC-IIM dataset names (IIM 4.2, records 1 and 2) and value forms. */
internal object Iptc {
    private val RECORD2: Map<Int, String> = mapOf(
        0 to "Record version", 3 to "Object type", 4 to "Object attribute", 5 to "Object name", 7 to "Edit status",
        8 to "Editorial update", 10 to "Urgency", 12 to "Subject reference", 15 to "Category", 20 to "Supplemental category",
        22 to "Fixture identifier", 25 to "Keywords", 26 to "Content location code", 27 to "Content location name",
        30 to "Release date", 35 to "Release time", 37 to "Expiration date", 38 to "Expiration time",
        40 to "Special instructions", 42 to "Action advised", 45 to "Reference service", 47 to "Reference date",
        50 to "Reference number", 55 to "Date created", 60 to "Time created", 62 to "Digital creation date",
        63 to "Digital creation time", 65 to "Originating program", 70 to "Program version", 75 to "Object cycle",
        80 to "By-line", 85 to "By-line title", 90 to "City", 92 to "Sub-location", 95 to "Province or state",
        100 to "Country code", 101 to "Country", 103 to "Original transmission reference", 105 to "Headline",
        110 to "Credit", 115 to "Source", 116 to "Copyright notice", 118 to "Contact", 120 to "Caption",
        121 to "Local caption", 122 to "Caption writer", 130 to "Image type", 131 to "Image orientation",
        135 to "Language", 150 to "Audio type", 151 to "Audio sampling rate", 152 to "Audio sampling resolution",
        153 to "Audio duration", 154 to "Audio outcue",
    )

    private val RECORD1: Map<Int, String> = mapOf(
        0 to "Envelope record version", 5 to "Destination", 20 to "File format", 22 to "File format version",
        30 to "Service identifier", 40 to "Envelope number", 50 to "Product identifier", 60 to "Envelope priority",
        70 to "Date sent", 80 to "Time sent", 90 to "Coded character set", 100 to "Unique name of object",
        120 to "ARM identifier", 122 to "ARM version",
    )

    fun label(rec: Int, ds: Int): String = when (rec) {
        1 -> RECORD1[ds]
        2 -> RECORD2[ds]
        else -> null
    } ?: "Dataset $rec:$ds"

    /** Binary datasets as numbers, the character set by name, everything else as text (hex when not text). */
    fun value(rec: Int, ds: Int, b: ByteArray, off: Int, len: Int): String {
        val binary = (rec == 1 && ds in setOf(0, 20, 22, 120, 122)) || (rec == 2 && ds == 0)
        if (binary && len in 1..4) {
            var v = 0L
            for (i in 0 until len) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
            return v.toString()
        }
        if (rec == 1 && ds == 90) {
            return if (len == 3 && b[off].toInt() == 0x1B && b[off + 1].toInt() == 0x25 && b[off + 2].toInt() == 0x47) "UTF-8" else Text.hex(b, off, len)
        }
        if (rec > 2 && !Text.printable(b, off, len)) return Text.hex(b, off, len)
        val s = Text.utf8(b, off, len)
        val key = rec * 1000 + ds
        return when (key) {
            in DATES -> Text.iptcDate(s) ?: s
            in TIMES -> Text.iptcTime(s) ?: s
            else -> s
        }
    }

    /** (M8) The IIM date datasets (CCYYMMDD) and time datasets (HHMMSS±HHMM), as record * 1000 + dataset. */
    private val DATES = setOf(1070, 2030, 2037, 2047, 2055, 2062)
    private val TIMES = setOf(1080, 2035, 2038, 2060, 2063)
}
