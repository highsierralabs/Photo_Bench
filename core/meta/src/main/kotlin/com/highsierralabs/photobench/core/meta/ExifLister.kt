package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaGroup
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.Charset

/**
 * Lists every value of one EXIF TIFF block held in memory (v1.1, M7), for the metadata viewer. Separate from [Tiff], which
 * reads kinds only. Both byte orders; IFD0, the Exif IFD, the GPS IFD, the Interop IFD and IFD1 (its thumbnail as a block);
 * each IFD visited once, at most [Tiff.MAX_ENTRIES] entries in all, offsets and count x size checked in Long, at most
 * [MAX_VALUES] elements of one value read. A damaged part marks the sink damaged and is skipped; what was read stays listed.
 */
internal class ExifLister(private val b: ByteArray, private val off: Int, private val len: Int, private val sink: ListingSink) {
    private var le = false
    private val visited = HashSet<Long>()
    private var budget = Tiff.MAX_ENTRIES

    private class Entry(val tag: Int, val type: Int, val count: Long, val at: Long, val size: Long)

    /** A number as read: an integer or rational (n / d), or a float (f). */
    private class Num(val n: Long, val d: Long, val f: Double? = null) {
        val double: Double get() = f ?: if (d != 0L) n.toDouble() / d else Double.NaN
        val int: Int get() = (f?.toLong() ?: if (d != 0L) n / d else 0L).toInt()
    }

    private fun u8(i: Long): Int {
        if (i < 0 || i >= len) throw IndexOutOfBoundsException()
        return b[off + i.toInt()].toInt() and 0xFF
    }

    private fun u16(i: Long): Int = if (le) u8(i) or (u8(i + 1) shl 8) else (u8(i) shl 8) or u8(i + 1)
    private fun u32(i: Long): Long = if (le) u16(i).toLong() or (u16(i + 2).toLong() shl 16) else (u16(i).toLong() shl 16) or u16(i + 2).toLong()

    private fun damaged() {
        sink.damaged = true
    }

    /** (M8) The DATES fields of IFD0 and the Exif IFD, held until both are read so a date can carry its OffsetTime. */
    private val dates = ArrayList<Pair<Entry, Def>>()

    fun run() {
        try {
            walk()
        } finally {
            flushDates()
        }
    }

    private fun walk() {
        if (len < 8 || off < 0 || off + len > b.size) return damaged()
        le = when {
            b[off] == 'I'.code.toByte() && b[off + 1] == 'I'.code.toByte() -> true
            b[off] == 'M'.code.toByte() && b[off + 1] == 'M'.code.toByte() -> false
            else -> return damaged()
        }
        if (u16(2) != 42) return damaged()
        val ifd0 = u32(4)
        val e0 = entries(ifd0) ?: return
        var exifAt = -1L
        var gpsAt = -1L
        var interopAt = -1L
        for (e in e0) when (e.tag) {
            TAG_EXIF_IFD -> exifAt = pointer(e)
            TAG_GPS_IFD -> gpsAt = pointer(e)
            TAG_INTEROP_IFD -> interopAt = pointer(e)
            else -> main(e)
        }
        if (exifAt >= 0) entries(exifAt)?.forEach { e ->
            when (e.tag) {
                TAG_INTEROP_IFD -> interopAt = pointer(e)
                TAG_EXIF_IFD, TAG_GPS_IFD -> Unit
                else -> main(e)
            }
        }
        if (gpsAt >= 0) entries(gpsAt)?.let(::gps)
        if (interopAt >= 0) entries(interopAt)?.forEach(::interop)
        val ifd1 = next(ifd0)
        if (ifd1 != 0L) entries(ifd1)?.let(::thumbnail)
    }

    /** The entries of the IFD at at; null (and damaged) when it cannot be read or was visited. Unreadable entries are left out. */
    private fun entries(at: Long): List<Entry>? {
        if (at < 8 || at + 2 > len || !visited.add(at)) {
            damaged()
            return null
        }
        val n = u16(at)
        if (at + 2 + 12L * n > len || n > budget) {
            damaged()
            return null
        }
        budget -= n
        val out = ArrayList<Entry>(n)
        for (i in 0 until n) {
            val e = at + 2 + 12L * i
            val type = u16(e + 2)
            val count = u32(e + 4)
            val size = typeSize(type) * count
            val dataAt = if (size <= 4) e + 8 else u32(e + 8)
            if (dataAt + size > len) {
                damaged()
                continue
            }
            out += Entry(u16(e), type, count, dataAt, size)
        }
        return out
    }

    private fun next(at: Long): Long {
        val p = at + 2 + 12L * u16(at)
        return if (p + 4 <= len) u32(p) else 0L
    }

    private fun pointer(e: Entry): Long = if ((e.type == LONG || e.type == IFD || e.type == SLONG) && e.count >= 1) u32(e.at) else -1L.also { damaged() }

    // ------------------------------------------------------------------ the IFDs

    private fun main(e: Entry) {
        if (e.tag == TAG_MAKER_NOTE) {
            sink.block(BlockKind.MAKER_NOTES, "Maker notes", e.size)
            return
        }
        if (e.tag == TAG_IPTC) {
            if (e.size > 0) sink.iim(b, off + e.at.toInt(), e.size.toInt())
            return
        }
        if (e.tag == TAG_XMP) {
            if (e.size > 0) sink.xmp("XMP", b, off + e.at.toInt(), e.size.toInt())
            return
        }
        val def = MAIN[e.tag]
        if (def == null) sink.field(MetaGroup.EXIF_OTHER, Text.hex4(e.tag), "Tag ${Text.hex4(e.tag)}", raw(e))
        else if (def.group == MetaGroup.DATES) dates += e to def
        else sink.field(def.group, def.key, def.label, format(e, def))
    }

    /**
     * (M8) The held DATES fields, in file order. A date-time written "YYYY:MM:DD HH:MM:SS" is shown "YYYY-MM-DD HH:MM:SS",
     * with " +HH:MM" from its OffsetTime field when that one is valid; anything else as written (Text.exifDateTime).
     */
    private fun flushDates() {
        if (dates.isEmpty()) return
        val held = dates.toList()
        dates.clear()
        for ((e, def) in held) {
            var v = format(e, def)
            if (def.f == F.DATETIME) {
                val partner = OFFSET_OF[e.tag]
                val o = held.firstOrNull { it.first.tag == partner }?.let { (oe, od) -> format(oe, od) }
                v = Text.exifDateTime(v, o) ?: v
            }
            sink.field(def.group, def.key, def.label, v)
        }
    }

    /**
     * (M9) Whether the GPS IFD is what MediaProvider serves an app without ACCESS_MEDIA_LOCATION: the entries kept, every
     * value byte zero. The tell is a rational with a zero denominator (0/0): a writer's real 0° is 0/1. So: at least one
     * RATIONAL or SRATIONAL entry with a value, and no non-zero byte in any entry's value. At most [REDACTION_SCAN] bytes are
     * looked at; past that it is not called redacted.
     */
    private fun redacted(es: List<Entry>): Boolean {
        if (es.none { (it.type == RATIONAL || it.type == SRATIONAL) && it.count >= 1 }) return false
        var budget = REDACTION_SCAN
        for (e in es) {
            if (e.size > budget) return false
            budget -= e.size
            var p = e.at
            while (p < e.at + e.size) {
                if (u8(p) != 0) return false
                p++
            }
        }
        return true
    }

    private fun gps(es: List<Entry>) {
        if (redacted(es)) {
            sink.field(MetaGroup.LOCATION, MetaLister.GPS_HIDDEN_KEY, "Location", MetaLister.GPS_HIDDEN)
            return
        }
        val byTag = HashMap<Int, Entry>()
        for (e in es) byTag.putIfAbsent(e.tag, e)
        for (e in es) when (e.tag) {
            0x0001, 0x0003, 0x0005, 0x0013, 0x0015 -> Unit // the Refs, folded into their values
            0x0002 -> coordinate("GPSLatitude", "Latitude", e, byTag[0x0001], 'S')
            0x0004 -> coordinate("GPSLongitude", "Longitude", e, byTag[0x0003], 'W')
            0x0006 -> altitude(e, byTag[0x0005])
            0x0014 -> coordinate("GPSDestLatitude", "Destination latitude", e, byTag[0x0013], 'S')
            0x0016 -> coordinate("GPSDestLongitude", "Destination longitude", e, byTag[0x0015], 'W')
            else -> {
                val def = GPS[e.tag]
                if (def == null) sink.field(MetaGroup.LOCATION, Text.hex4(e.tag), "GPS tag ${Text.hex4(e.tag)}", raw(e))
                else sink.field(MetaGroup.LOCATION, def.key, def.label, format(e, def))
            }
        }
    }

    private fun interop(e: Entry) {
        val def = INTEROP[e.tag]
        if (def == null) sink.field(MetaGroup.EXIF_OTHER, Text.hex4(e.tag), "Interoperability tag ${Text.hex4(e.tag)}", raw(e))
        else sink.field(def.group, def.key, def.label, format(e, def))
    }

    /** IFD1: only its thumbnail, as a block (JPEGInterchangeFormatLength, or the sum of the strips' byte counts). */
    private fun thumbnail(es: List<Entry>) {
        val start = es.firstOrNull { it.tag == 0x0201 }
        val length = es.firstOrNull { it.tag == 0x0202 }
        if (start != null && length != null) {
            val at = nums(start, 1).firstOrNull()?.n ?: -1L
            val n = nums(length, 1).firstOrNull()?.n ?: -1L
            if (at < 0 || n <= 0 || at + n > len) damaged() else sink.block(BlockKind.THUMBNAIL, "Thumbnail (EXIF)", n)
            return
        }
        val counts = es.firstOrNull { it.tag == 0x0117 }
        if (counts != null) {
            val total = nums(counts, Tiff.MAX_ENTRIES).sumOf { maxOf(0L, it.n) }
            sink.block(BlockKind.THUMBNAIL, "Thumbnail (EXIF)", total)
        }
    }

    // ------------------------------------------------------------------ values

    private fun nums(e: Entry, max: Int = MAX_VALUES): List<Num> {
        val k = minOf(e.count, max.toLong()).toInt()
        val s = typeSize(e.type)
        val out = ArrayList<Num>(k)
        for (i in 0 until k) {
            val p = e.at + i * s
            out += when (e.type) {
                BYTE, UNDEFINED -> Num(u8(p).toLong(), 1)
                SBYTE -> Num(u8(p).toByte().toLong(), 1)
                SHORT -> Num(u16(p).toLong(), 1)
                SSHORT -> Num(u16(p).toShort().toLong(), 1)
                LONG, IFD -> Num(u32(p), 1)
                SLONG -> Num(u32(p).toInt().toLong(), 1)
                RATIONAL -> Num(u32(p), u32(p + 4))
                SRATIONAL -> Num(u32(p).toInt().toLong(), u32(p + 4).toInt().toLong())
                FLOAT -> Num(0, 0, java.lang.Float.intBitsToFloat(u32(p).toInt()).toDouble())
                DOUBLE -> Num(0, 0, java.lang.Double.longBitsToDouble((u32(if (le) p + 4 else p) shl 32) or u32(if (le) p else p + 4)))
                else -> return out
            }
        }
        return out
    }

    private fun isNumeric(type: Int) = type != ASCII && type != UNDEFINED && typeSize(type) > 0

    private fun plain(x: Num): String = when {
        x.f != null -> Text.dec(x.f)
        x.d == 1L -> x.n.toString()
        x.d == 0L -> "${x.n}/0"
        else -> Text.dec(BigDecimal(x.n).divide(BigDecimal(x.d), 6, RoundingMode.HALF_UP))
    }

    private fun joined(e: Entry): String {
        val ns = nums(e)
        val s = ns.joinToString(", ") { plain(it) }
        return if (e.count > ns.size) "$s, ... (${e.count} values)" else s
    }

    private fun bytesAt(e: Entry): Int = off + e.at.toInt()

    private fun text(e: Entry): String = Text.utf8(b, bytesAt(e), e.size.toInt())

    /** An unknown tag's raw value: text when it is text, numbers otherwise, bytes as hex. */
    private fun raw(e: Entry): String = when {
        typeSize(e.type) == 0L ->"(unknown type ${e.type}, ${e.count} values)"
        e.type == ASCII -> text(e)
        e.type == UNDEFINED || e.type == BYTE ->
            if (e.size > 0 && Text.printable(b, bytesAt(e), e.size.toInt())) text(e) else Text.hex(b, bytesAt(e), e.size.toInt())
        else -> joined(e)
    }

    private fun format(e: Entry, def: Def): String {
        if (e.count == 0L) return "(empty)"
        if (def.f != F.TEXT && def.f != F.DATETIME && def.f != F.DATE && def.f != F.VERSION && def.f != F.USER_COMMENT && def.f != F.XP && def.f != F.COMPONENTS &&
            def.f != F.ENUM && !isNumeric(e.type)) return raw(e)
        val first = { nums(e, 1).firstOrNull() }
        return when (def.f) {
            F.TEXT, F.DATETIME -> if (e.type == ASCII || e.type == UNDEFINED) text(e) else raw(e)
            F.DATE -> if (e.type == ASCII || e.type == UNDEFINED) text(e).let { Text.exifDate(it) ?: it } else raw(e)
            F.NUM -> joined(e)
            F.EXPOSURE -> first()?.let(::exposure) ?: raw(e)
            F.FNUM -> first()?.let { "f/" + plain(it) } ?: raw(e)
            F.MM -> joined(e) + " mm"
            F.EV -> first()?.let { val s = plain(it); if (it.double > 0) "+$s EV" else "$s EV" } ?: raw(e)
            F.M -> joined(e) + " m"
            F.DEGREES -> joined(e) + "°"
            F.VERSION -> version(e)
            F.USER_COMMENT -> userComment(e)
            F.XP -> Text.decode(b, bytesAt(e), e.size.toInt(), Charsets.UTF_16LE)
            F.FLASH -> first()?.let { flash(it.int) } ?: raw(e)
            F.LENS -> lens(e)
            F.ENUM -> enumName(e)
            F.COMPONENTS -> components(e)
            F.GPS_TIME -> gpsTime(e)
            F.DOTTED -> nums(e).joinToString(".") { plain(it) }
        }
    }

    /** "1/250 s" when the time reduces to one over a whole number, otherwise seconds as a decimal. */
    private fun exposure(x: Num): String {
        if (x.f == null && x.d > 0 && x.n > 0) {
            val g = gcd(x.n, x.d)
            val n = x.n / g
            val d = x.d / g
            if (n == 1L && d > 1) return "1/$d s"
        }
        return plain(x) + " s"
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** "0232" as 2.32, "0100" as 1.0; anything else as text. */
    private fun version(e: Entry): String {
        if (e.size == 4L && Text.printable(b, bytesAt(e), 4)) {
            val s = String(b, bytesAt(e), 4, Charsets.ISO_8859_1)
            if (s.all { it.isDigit() }) {
                val minor = s.substring(2).trimEnd('0').ifEmpty { "0" }
                return "${s.substring(0, 2).toInt()}.$minor"
            }
        }
        return if (e.type == ASCII || e.type == UNDEFINED) text(e) else raw(e)
    }

    /** UserComment and the GPS text tags: an 8-byte character code, then the text. */
    private fun userComment(e: Entry): String {
        val at = bytesAt(e)
        val n = e.size.toInt()
        if (n < 8) return text(e)
        val code = String(b, at, 8, Charsets.ISO_8859_1)
        return when {
            code.startsWith("ASCII") -> Text.utf8(b, at + 8, n - 8)
            code.startsWith("UNICODE") -> Text.decode(b, at + 8, n - 8, if (le) Charsets.UTF_16LE else Charsets.UTF_16BE)
            code.startsWith("JIS") -> try {
                Text.decode(b, at + 8, n - 8, Charset.forName("Shift_JIS"))
            } catch (x: IllegalArgumentException) {
                Text.utf8(b, at + 8, n - 8)
            }
            code.all { it == '\u0000' } -> Text.utf8(b, at + 8, n - 8)
            else -> text(e)
        }
    }

    private fun flash(v: Int): String {
        if ((v shr 5) and 1 == 1) return "No flash function"
        val parts = ArrayList<String>(4)
        parts += if (v and 1 == 1) "Fired" else "Did not fire"
        when ((v shr 3) and 3) {
            1 -> parts += "compulsory"
            2 -> parts += "suppressed"
            3 -> parts += "auto mode"
        }
        when ((v shr 1) and 3) {
            2 -> parts += "return not detected"
            3 -> parts += "return detected"
        }
        if ((v shr 6) and 1 == 1) parts += "red-eye reduction"
        return parts.joinToString(", ")
    }

    /** LensSpecification: "24-70 mm f/2.8-4" (a 0/0 is unknown). */
    private fun lens(e: Entry): String {
        val ns = nums(e, 4)
        if (ns.size != 4) return joined(e)
        fun v(x: Num) = if (x.f == null && x.d == 0L) "?" else plain(x)
        fun range(a: Num, c: Num): String { val x = v(a); val y = v(c); return if (x == y) x else "$x-$y" }
        return "${range(ns[0], ns[1])} mm f/${range(ns[2], ns[3])}"
    }

    private fun enumName(e: Entry): String {
        val code = if (e.type == ASCII) {
            if (e.size < 1) return "(empty)"
            u8(e.at)
        } else {
            nums(e, 1).firstOrNull()?.int ?: return raw(e)
        }
        val names = ENUMS[e.tag] ?: return raw(e)
        return names[code] ?: if (e.type == ASCII) "Unknown (${code.toChar()})" else "Unknown ($code)"
    }

    private fun components(e: Entry): String {
        val names = arrayOf("-", "Y", "Cb", "Cr", "R", "G", "B")
        return nums(e, 4).joinToString(" ") { names.getOrElse(it.int) { "?" } }
    }

    private fun gpsTime(e: Entry): String {
        val ns = nums(e, 3)
        if (ns.size != 3) return joined(e)
        fun two(x: Num): String { val s = plain(x); return if (s.indexOf('.') < 0) s.padStart(2, '0') else (if (s.indexOf('.') == 1) "0$s" else s) }
        return "${two(ns[0])}:${two(ns[1])}:${two(ns[2])} UTC"
    }

    /** Degrees, minutes and seconds with the Ref folded in: a signed decimal, south and west negative. */
    private fun coordinate(key: String, label: String, e: Entry, ref: Entry?, negative: Char) {
        val ns = if (isNumeric(e.type)) nums(e, 3) else emptyList()
        if (ns.isEmpty() || ns.any { it.double.isNaN() }) {
            sink.field(MetaGroup.LOCATION, key, label, raw(e))
            return
        }
        var v = ns[0].double
        if (ns.size > 1) v += ns[1].double / 60
        if (ns.size > 2) v += ns[2].double / 3600
        val r = if (ref != null && ref.size >= 1) u8(ref.at).toChar().uppercaseChar() else ' '
        if (r == negative) v = -v
        sink.field(MetaGroup.LOCATION, key, label, Text.dec(v) + "°")
    }

    /** Metres with the sea-level Ref folded in: below sea level negative. */
    private fun altitude(e: Entry, ref: Entry?) {
        val x = if (isNumeric(e.type)) nums(e, 1).firstOrNull() else null
        if (x == null || x.double.isNaN()) {
            sink.field(MetaGroup.LOCATION, "GPSAltitude", "Altitude", raw(e))
            return
        }
        val below = ref != null && ref.size >= 1 && u8(ref.at) == 1
        val s = plain(x)
        sink.field(MetaGroup.LOCATION, "GPSAltitude", "Altitude", if (below) "-$s m below sea level" else "$s m above sea level")
    }

    private enum class F { TEXT, DATETIME, DATE, NUM, EXPOSURE, FNUM, MM, EV, M, DEGREES, VERSION, USER_COMMENT, XP, FLASH, LENS, ENUM, COMPONENTS, GPS_TIME, DOTTED }

    private class Def(val key: String, val label: String, val group: MetaGroup, val f: F)

    private companion object {
        const val MAX_VALUES = 64

        /** (M9) The most GPS value bytes [redacted] reads. */
        const val REDACTION_SCAN = 1L shl 16

        const val BYTE = 1
        const val ASCII = 2
        const val SHORT = 3
        const val LONG = 4
        const val RATIONAL = 5
        const val SBYTE = 6
        const val UNDEFINED = 7
        const val SSHORT = 8
        const val SLONG = 9
        const val SRATIONAL = 10
        const val FLOAT = 11
        const val DOUBLE = 12
        const val IFD = 13

        const val TAG_EXIF_IFD = 0x8769
        const val TAG_GPS_IFD = 0x8825
        const val TAG_INTEROP_IFD = 0xA005
        const val TAG_MAKER_NOTE = 0x927C
        const val TAG_IPTC = 0x83BB
        const val TAG_XMP = 0x02BC

        /** (M8) Each date-time tag's OffsetTime tag. */
        val OFFSET_OF: Map<Int, Int> = mapOf(0x0132 to 0x9010, 0x9003 to 0x9011, 0x9004 to 0x9012)

        fun typeSize(type: Int): Long = when (type) {
            BYTE, ASCII, SBYTE, UNDEFINED -> 1
            SHORT, SSHORT -> 2
            LONG, SLONG, FLOAT, IFD -> 4
            RATIONAL, SRATIONAL, DOUBLE -> 8
            else -> 0
        }

        private val L = MetaGroup.LOCATION
        private val C = MetaGroup.CAMERA
        private val D = MetaGroup.DATES
        private val P = MetaGroup.CAPTURE
        private val I = MetaGroup.IDENTITY
        private val S = MetaGroup.SOFTWARE
        private val O = MetaGroup.EXIF_OTHER
        private val M = MetaGroup.COMMENTS

        fun d(key: String, label: String, group: MetaGroup, f: F = F.TEXT) = Def(key, label, group, f)

        /** IFD0 and the Exif IFD (one tag space). Keys as AndroidX ExifInterface's TAG_ constants spell them. */
        val MAIN: Map<Int, Def> = mapOf(
            0x000B to d("ProcessingSoftware", "Processing software", S),
            0x00FE to d("NewSubfileType", "Subfile type", O, F.NUM),
            0x0100 to d("ImageWidth", "Image width", O, F.NUM),
            0x0101 to d("ImageLength", "Image height", O, F.NUM),
            0x0102 to d("BitsPerSample", "Bits per sample", O, F.NUM),
            0x0103 to d("Compression", "Compression", O, F.ENUM),
            0x0106 to d("PhotometricInterpretation", "Photometric interpretation", O, F.ENUM),
            0x010E to d("ImageDescription", "Description", M),
            0x010F to d("Make", "Camera maker", C),
            0x0110 to d("Model", "Camera model", C),
            0x0111 to d("StripOffsets", "Strip offsets", O, F.NUM),
            0x0112 to d("Orientation", "Orientation", O, F.ENUM),
            0x0115 to d("SamplesPerPixel", "Samples per pixel", O, F.NUM),
            0x0116 to d("RowsPerStrip", "Rows per strip", O, F.NUM),
            0x0117 to d("StripByteCounts", "Strip byte counts", O, F.NUM),
            0x011A to d("XResolution", "Horizontal resolution", O, F.NUM),
            0x011B to d("YResolution", "Vertical resolution", O, F.NUM),
            0x011C to d("PlanarConfiguration", "Planar configuration", O, F.ENUM),
            0x0128 to d("ResolutionUnit", "Resolution unit", O, F.ENUM),
            0x012D to d("TransferFunction", "Transfer function", O, F.NUM),
            0x0131 to d("Software", "Software", S),
            0x0132 to d("DateTime", "Date and time (modified)", D, F.DATETIME),
            0x013B to d("Artist", "Artist", I),
            0x013C to d("HostComputer", "Host computer", S),
            0x013E to d("WhitePoint", "White point", O, F.NUM),
            0x013F to d("PrimaryChromaticities", "Primary chromaticities", O, F.NUM),
            0x0201 to d("JPEGInterchangeFormat", "Thumbnail offset", O, F.NUM),
            0x0202 to d("JPEGInterchangeFormatLength", "Thumbnail length", O, F.NUM),
            0x0211 to d("YCbCrCoefficients", "YCbCr coefficients", O, F.NUM),
            0x0212 to d("YCbCrSubSampling", "YCbCr subsampling", O, F.NUM),
            0x0213 to d("YCbCrPositioning", "YCbCr positioning", O, F.ENUM),
            0x0214 to d("ReferenceBlackWhite", "Reference black and white", O, F.NUM),
            0x8298 to d("Copyright", "Copyright", I),
            0x829A to d("ExposureTime", "Exposure time", P, F.EXPOSURE),
            0x829D to d("FNumber", "F-number", P, F.FNUM),
            0x8822 to d("ExposureProgram", "Exposure program", P, F.ENUM),
            0x8824 to d("SpectralSensitivity", "Spectral sensitivity", P),
            0x8827 to d("PhotographicSensitivity", "ISO", P, F.NUM),
            0x8828 to d("OECF", "Opto-electric conversion function", O, F.NUM),
            0x8830 to d("SensitivityType", "Sensitivity type", P, F.ENUM),
            0x8831 to d("StandardOutputSensitivity", "Standard output sensitivity", P, F.NUM),
            0x8832 to d("RecommendedExposureIndex", "Recommended exposure index", P, F.NUM),
            0x8833 to d("ISOSpeed", "ISO speed", P, F.NUM),
            0x8834 to d("ISOSpeedLatitudeyyy", "ISO speed latitude yyy", P, F.NUM),
            0x8835 to d("ISOSpeedLatitudezzz", "ISO speed latitude zzz", P, F.NUM),
            0x9000 to d("ExifVersion", "EXIF version", O, F.VERSION),
            0x9003 to d("DateTimeOriginal", "Date and time taken", D, F.DATETIME),
            0x9004 to d("DateTimeDigitized", "Date and time digitised", D, F.DATETIME),
            0x9010 to d("OffsetTime", "Time zone (modified)", D),
            0x9011 to d("OffsetTimeOriginal", "Time zone (taken)", D),
            0x9012 to d("OffsetTimeDigitized", "Time zone (digitised)", D),
            0x9101 to d("ComponentsConfiguration", "Components configuration", O, F.COMPONENTS),
            0x9102 to d("CompressedBitsPerPixel", "Compressed bits per pixel", O, F.NUM),
            0x9201 to d("ShutterSpeedValue", "Shutter speed (APEX)", P, F.NUM),
            0x9202 to d("ApertureValue", "Aperture (APEX)", P, F.NUM),
            0x9203 to d("BrightnessValue", "Brightness (APEX)", P, F.NUM),
            0x9204 to d("ExposureBiasValue", "Exposure compensation", P, F.EV),
            0x9205 to d("MaxApertureValue", "Largest aperture (APEX)", P, F.NUM),
            0x9206 to d("SubjectDistance", "Subject distance", P, F.M),
            0x9207 to d("MeteringMode", "Metering mode", P, F.ENUM),
            0x9208 to d("LightSource", "Light source", P, F.ENUM),
            0x9209 to d("Flash", "Flash", P, F.FLASH),
            0x920A to d("FocalLength", "Focal length", P, F.MM),
            0x9214 to d("SubjectArea", "Subject area", P, F.NUM),
            0x9286 to d("UserComment", "User comment", M, F.USER_COMMENT),
            0x9290 to d("SubSecTime", "Fraction of a second (modified)", D),
            0x9291 to d("SubSecTimeOriginal", "Fraction of a second (taken)", D),
            0x9292 to d("SubSecTimeDigitized", "Fraction of a second (digitised)", D),
            0x9400 to d("AmbientTemperature", "Ambient temperature (°C)", O, F.NUM),
            0x9401 to d("Humidity", "Humidity (%)", O, F.NUM),
            0x9402 to d("Pressure", "Pressure (hPa)", O, F.NUM),
            0x9403 to d("WaterDepth", "Water depth (m)", O, F.NUM),
            0x9404 to d("Acceleration", "Acceleration (mGal)", O, F.NUM),
            0x9405 to d("CameraElevationAngle", "Camera elevation angle", O, F.DEGREES),
            0x9C9B to d("XPTitle", "Title (Windows)", M, F.XP),
            0x9C9C to d("XPComment", "Comment (Windows)", M, F.XP),
            0x9C9D to d("XPAuthor", "Author (Windows)", I, F.XP),
            0x9C9E to d("XPKeywords", "Keywords (Windows)", M, F.XP),
            0x9C9F to d("XPSubject", "Subject (Windows)", M, F.XP),
            0xA000 to d("FlashpixVersion", "Flashpix version", O, F.VERSION),
            0xA001 to d("ColorSpace", "Colour space", O, F.ENUM),
            0xA002 to d("PixelXDimension", "Image width (pixels)", O, F.NUM),
            0xA003 to d("PixelYDimension", "Image height (pixels)", O, F.NUM),
            0xA004 to d("RelatedSoundFile", "Related sound file", O),
            0xA20B to d("FlashEnergy", "Flash energy (BCPS)", P, F.NUM),
            0xA20C to d("SpatialFrequencyResponse", "Spatial frequency response", O, F.NUM),
            0xA20E to d("FocalPlaneXResolution", "Focal plane horizontal resolution", O, F.NUM),
            0xA20F to d("FocalPlaneYResolution", "Focal plane vertical resolution", O, F.NUM),
            0xA210 to d("FocalPlaneResolutionUnit", "Focal plane resolution unit", O, F.ENUM),
            0xA214 to d("SubjectLocation", "Subject location", P, F.NUM),
            0xA215 to d("ExposureIndex", "Exposure index", P, F.NUM),
            0xA217 to d("SensingMethod", "Sensing method", P, F.ENUM),
            0xA300 to d("FileSource", "File source", O, F.ENUM),
            0xA301 to d("SceneType", "Scene type", O, F.ENUM),
            0xA302 to d("CFAPattern", "Colour filter array pattern", O, F.NUM),
            0xA401 to d("CustomRendered", "Custom rendered", P, F.ENUM),
            0xA402 to d("ExposureMode", "Exposure mode", P, F.ENUM),
            0xA403 to d("WhiteBalance", "White balance", P, F.ENUM),
            0xA404 to d("DigitalZoomRatio", "Digital zoom ratio", P, F.NUM),
            0xA405 to d("FocalLengthIn35mmFilm", "Focal length (35 mm equivalent)", P, F.MM),
            0xA406 to d("SceneCaptureType", "Scene capture type", P, F.ENUM),
            0xA407 to d("GainControl", "Gain control", P, F.ENUM),
            0xA408 to d("Contrast", "Contrast", P, F.ENUM),
            0xA409 to d("Saturation", "Saturation", P, F.ENUM),
            0xA40A to d("Sharpness", "Sharpness", P, F.ENUM),
            0xA40B to d("DeviceSettingDescription", "Device setting description", P, F.NUM),
            0xA40C to d("SubjectDistanceRange", "Subject distance range", P, F.ENUM),
            0xA420 to d("ImageUniqueID", "Image unique ID", I),
            0xA430 to d("CameraOwnerName", "Camera owner", I),
            0xA431 to d("BodySerialNumber", "Camera serial number", I),
            0xA432 to d("LensSpecification", "Lens specification", C, F.LENS),
            0xA433 to d("LensMake", "Lens maker", C),
            0xA434 to d("LensModel", "Lens model", C),
            0xA435 to d("LensSerialNumber", "Lens serial number", I),
            0xA460 to d("CompositeImage", "Composite image", O, F.ENUM),
            0xA461 to d("SourceImageNumberOfCompositeImage", "Source images of the composite", O, F.NUM),
            0xA462 to d("SourceExposureTimesOfCompositeImage", "Source exposure times of the composite", O, F.NUM),
            0xA500 to d("Gamma", "Gamma", O, F.NUM),
        )

        /** The GPS IFD (LOCATION); latitude, longitude and altitude are folded with their Refs in code. */
        val GPS: Map<Int, Def> = mapOf(
            0x0000 to d("GPSVersionID", "GPS version", L, F.DOTTED),
            0x0007 to d("GPSTimeStamp", "GPS time", L, F.GPS_TIME),
            0x0008 to d("GPSSatellites", "Satellites", L),
            0x0009 to d("GPSStatus", "Receiver status", L, F.ENUM),
            0x000A to d("GPSMeasureMode", "Measurement mode", L, F.ENUM),
            0x000B to d("GPSDOP", "Precision (DOP)", L, F.NUM),
            0x000C to d("GPSSpeedRef", "Speed unit", L, F.ENUM),
            0x000D to d("GPSSpeed", "Speed", L, F.NUM),
            0x000E to d("GPSTrackRef", "Direction of movement reference", L, F.ENUM),
            0x000F to d("GPSTrack", "Direction of movement", L, F.DEGREES),
            0x0010 to d("GPSImgDirectionRef", "Image direction reference", L, F.ENUM),
            0x0011 to d("GPSImgDirection", "Image direction", L, F.DEGREES),
            0x0012 to d("GPSMapDatum", "Map datum", L),
            0x0017 to d("GPSDestBearingRef", "Destination bearing reference", L, F.ENUM),
            0x0018 to d("GPSDestBearing", "Destination bearing", L, F.DEGREES),
            0x0019 to d("GPSDestDistanceRef", "Destination distance unit", L, F.ENUM),
            0x001A to d("GPSDestDistance", "Destination distance", L, F.NUM),
            0x001B to d("GPSProcessingMethod", "Positioning method", L, F.USER_COMMENT),
            0x001C to d("GPSAreaInformation", "Area information", L, F.USER_COMMENT),
            0x001D to d("GPSDateStamp", "GPS date", L, F.DATE),
            0x001E to d("GPSDifferential", "Differential correction", L, F.ENUM),
            0x001F to d("GPSHPositioningError", "Horizontal positioning error", L, F.M),
        )

        val INTEROP: Map<Int, Def> = mapOf(
            0x0001 to d("InteroperabilityIndex", "Interoperability index", O),
            0x0002 to d("InteroperabilityVersion", "Interoperability version", O, F.VERSION),
        )

        private val RESOLUTION_UNIT = mapOf(1 to "None", 2 to "Inches", 3 to "Centimetres")
        private val DIRECTION_REF = mapOf('T'.code to "True north", 'M'.code to "Magnetic north")
        private val DISTANCE_UNIT = mapOf('K'.code to "Kilometres", 'M'.code to "Miles", 'N'.code to "Nautical miles")

        /** Known enumerations by tag (GPS tags have no clash with these numbers but 0x0009 to 0x001E, kept apart below). */
        val ENUMS: Map<Int, Map<Int, String>> = mapOf(
            0x0103 to mapOf(1 to "Uncompressed", 6 to "JPEG", 7 to "JPEG", 8 to "Deflate", 32773 to "PackBits"),
            0x0106 to mapOf(0 to "White is zero", 1 to "Black is zero", 2 to "RGB", 6 to "YCbCr"),
            0x0112 to mapOf(
                1 to "Normal", 2 to "Mirrored horizontally", 3 to "Rotated 180°", 4 to "Mirrored vertically",
                5 to "Mirrored horizontally, rotated 270° clockwise", 6 to "Rotated 90° clockwise",
                7 to "Mirrored horizontally, rotated 90° clockwise", 8 to "Rotated 270° clockwise",
            ),
            0x011C to mapOf(1 to "Chunky", 2 to "Planar"),
            0x0128 to RESOLUTION_UNIT,
            0xA210 to RESOLUTION_UNIT,
            0x0213 to mapOf(1 to "Centred", 2 to "Co-sited"),
            0x8822 to mapOf(
                0 to "Not defined", 1 to "Manual", 2 to "Normal program", 3 to "Aperture priority", 4 to "Shutter priority",
                5 to "Creative program", 6 to "Action program", 7 to "Portrait mode", 8 to "Landscape mode",
            ),
            0x8830 to mapOf(
                0 to "Unknown", 1 to "Standard output sensitivity", 2 to "Recommended exposure index", 3 to "ISO speed",
                4 to "SOS and REI", 5 to "SOS and ISO speed", 6 to "REI and ISO speed", 7 to "SOS, REI and ISO speed",
            ),
            0x9207 to mapOf(0 to "Unknown", 1 to "Average", 2 to "Centre-weighted average", 3 to "Spot", 4 to "Multi-spot", 5 to "Pattern", 6 to "Partial", 255 to "Other"),
            0x9208 to mapOf(
                0 to "Unknown", 1 to "Daylight", 2 to "Fluorescent", 3 to "Tungsten", 4 to "Flash", 9 to "Fine weather",
                10 to "Cloudy", 11 to "Shade", 12 to "Daylight fluorescent", 13 to "Day white fluorescent",
                14 to "Cool white fluorescent", 15 to "White fluorescent", 16 to "Warm white fluorescent",
                17 to "Standard light A", 18 to "Standard light B", 19 to "Standard light C", 20 to "D55", 21 to "D65",
                22 to "D75", 23 to "D50", 24 to "ISO studio tungsten", 255 to "Other",
            ),
            0xA001 to mapOf(1 to "sRGB", 2 to "Adobe RGB", 0xFFFF to "Uncalibrated"),
            0xA217 to mapOf(
                1 to "Not defined", 2 to "One-chip colour area", 3 to "Two-chip colour area", 4 to "Three-chip colour area",
                5 to "Colour sequential area", 7 to "Trilinear", 8 to "Colour sequential linear",
            ),
            0xA300 to mapOf(0 to "Others", 1 to "Film scanner", 2 to "Reflection print scanner", 3 to "Digital camera"),
            0xA301 to mapOf(1 to "Directly photographed"),
            0xA401 to mapOf(0 to "Normal", 1 to "Custom"),
            0xA402 to mapOf(0 to "Auto", 1 to "Manual", 2 to "Auto bracket"),
            0xA403 to mapOf(0 to "Auto", 1 to "Manual"),
            0xA406 to mapOf(0 to "Standard", 1 to "Landscape", 2 to "Portrait", 3 to "Night"),
            0xA407 to mapOf(0 to "None", 1 to "Low gain up", 2 to "High gain up", 3 to "Low gain down", 4 to "High gain down"),
            0xA408 to mapOf(0 to "Normal", 1 to "Soft", 2 to "Hard"),
            0xA409 to mapOf(0 to "Normal", 1 to "Low", 2 to "High"),
            0xA40A to mapOf(0 to "Normal", 1 to "Soft", 2 to "Hard"),
            0xA40C to mapOf(0 to "Unknown", 1 to "Macro", 2 to "Close", 3 to "Distant"),
            0xA460 to mapOf(0 to "Unknown", 1 to "Not a composite", 2 to "General composite", 3 to "Composite taken while shooting"),
            // GPS (their tag numbers do not clash with the ones above)
            0x0009 to mapOf('A'.code to "Measurement in progress", 'V'.code to "Measurement interrupted"),
            0x000A to mapOf('2'.code to "2D", '3'.code to "3D"),
            0x000C to mapOf('K'.code to "km/h", 'M'.code to "mph", 'N'.code to "knots"),
            0x000E to DIRECTION_REF,
            0x0010 to DIRECTION_REF,
            0x0017 to DIRECTION_REF,
            0x0019 to DISTANCE_UNIT,
            0x001E to mapOf(0 to "No correction", 1 to "Differential correction applied"),
        )
    }
}
