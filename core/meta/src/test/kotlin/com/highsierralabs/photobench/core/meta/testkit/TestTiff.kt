package com.highsierralabs.photobench.core.meta.testkit

import com.highsierralabs.photobench.core.model.fixtures.Planted
import java.io.ByteArrayOutputStream

/** The tests' own TIFF lister and builder (TIFF 6.0 / EXIF 2.3), sharing nothing with core/meta. */
object TestTiff {
    /** IFD0's (tag, type, count, inline value as an unsigned 16-bit short when type is SHORT) entries, or null when unreadable. */
    fun ifd0(t: ByteArray): List<IntArray>? {
        if (t.size < 8) return null
        val le = t[0] == 'I'.code.toByte() && t[1] == 'I'.code.toByte()
        if (!le && !(t[0] == 'M'.code.toByte() && t[1] == 'M'.code.toByte())) return null
        fun u16(i: Int) = if (le) (t[i].toInt() and 0xFF) or ((t[i + 1].toInt() and 0xFF) shl 8) else ((t[i].toInt() and 0xFF) shl 8) or (t[i + 1].toInt() and 0xFF)
        fun u32(i: Int) = if (le) u16(i).toLong() or (u16(i + 2).toLong() shl 16) else (u16(i).toLong() shl 16) or u16(i + 2).toLong()
        val at = u32(4)
        if (at + 2 > t.size) return null
        val n = u16(at.toInt())
        if (at + 2 + 12L * n + 4 > t.size) return null
        return (0 until n).map { k ->
            val e = at.toInt() + 2 + 12 * k
            intArrayOf(u16(e), u16(e + 2), u32(e + 4).toInt(), u16(e + 8))
        }
    }

    class Entry(val tag: Int, val type: Int, val count: Int, val data: ByteArray)

    /**
     * A TIFF in either byte order: IFD0 with Make, Model, Software, DateTime, Artist, Copyright, ImageDescription and
     * (when given) Orientation; an Exif IFD with DateTimeOriginal, UserComment, BodySerialNumber, LensModel and
     * MakerNote; a GPS IFD with latitude and longitude; IFD1 pointing at a small thumbnail. Planted marker values only.
     */
    fun full(bigEndian: Boolean, orientation: Int?): ByteArray {
        val b = Builder(bigEndian)
        val ifd0 = mutableListOf(
            b.ascii(0x010F, "TestCam"), b.ascii(0x0110, "T-1 " + Planted.CAMERA), b.ascii(0x0131, Planted.SOFTWARE),
            b.ascii(0x0132, Planted.DATE), b.ascii(0x013B, Planted.AUTHOR), b.ascii(0x8298, Planted.AUTHOR + " (c)"),
            b.ascii(0x010E, Planted.COMMENT),
        )
        if (orientation != null) ifd0 += b.short(0x0112, orientation)
        val exif = listOf(
            b.ascii(0x9003, Planted.DATE), Entry(0x9286, 7, 8 + Planted.COMMENT.length, "ASCII\u0000\u0000\u0000${Planted.COMMENT}".toByteArray(Charsets.ISO_8859_1)),
            b.ascii(0xA431, Planted.CAMERA), b.ascii(0xA434, "Lens " + Planted.CAMERA), Entry(0x927C, 7, 16, "MAKERNOTE-PBSCRT".toByteArray(Charsets.ISO_8859_1)),
        )
        val gps = listOf(b.ascii(0x0001, "N"), b.rationals(0x0002, 12, 1, 34, 1, 56, 1), b.ascii(0x0003, "W"), b.rationals(0x0004, 1, 1, 2, 1, 3, 1), b.ascii(0x001B, Planted.GPS))
        val thumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0, 17) + Planted.THUMBNAIL.toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        return b.build(ifd0, exif, gps, thumb)
    }

    /** IFD0 with only the Orientation tag (and nothing else), in the given byte order. */
    fun orientationOnly(bigEndian: Boolean, orientation: Int): ByteArray {
        val b = Builder(bigEndian)
        return b.build(mutableListOf(b.short(0x0112, orientation)), emptyList(), emptyList(), null)
    }

    class Builder(private val be: Boolean) {
        private fun u16(v: Int) = if (be) byteArrayOf((v ushr 8).toByte(), v.toByte()) else byteArrayOf(v.toByte(), (v ushr 8).toByte())
        private fun u32(v: Long) = if (be) u16((v ushr 16).toInt()) + u16(v.toInt()) else u16(v.toInt()) + u16((v ushr 16).toInt())
        fun ascii(tag: Int, s: String): Entry { val d = (s + "\u0000").toByteArray(Charsets.ISO_8859_1); return Entry(tag, 2, d.size, d) }
        fun short(tag: Int, v: Int) = Entry(tag, 3, 1, u16(v))
        fun long(tag: Int, v: Long) = Entry(tag, 4, 1, u32(v))
        fun rationals(tag: Int, vararg v: Long): Entry { var d = ByteArray(0); for (x in v) d += u32(x); return Entry(tag, 5, v.size / 2, d) }

        private fun size(es: List<Entry>) = 2 + 12 * es.size + 4 + es.sumOf { if (it.data.size > 4) (it.data.size + 1) and 1.inv() else 0 }

        fun build(ifd0In: MutableList<Entry>, exif: List<Entry>, gps: List<Entry>, thumb: ByteArray?): ByteArray {
            val ifd0 = ifd0In.toMutableList()
            val ptrExif = if (exif.isNotEmpty()) long(0x8769, 0).also { ifd0 += it } else null
            val ptrGps = if (gps.isNotEmpty()) long(0x8825, 0).also { ifd0 += it } else null
            ifd0.sortBy { it.tag }
            val ifd1 = if (thumb != null) mutableListOf(short(0x0103, 6), long(0x0201, 0), long(0x0202, thumb.size.toLong())) else mutableListOf()
            val o0 = 8
            val oE = o0 + size(ifd0)
            val oG = oE + (if (exif.isEmpty()) 0 else size(exif))
            val o1 = oG + (if (gps.isEmpty()) 0 else size(gps))
            val oT = o1 + (if (ifd1.isEmpty()) 0 else size(ifd1))
            fun fix(list: MutableList<Entry>, tag: Int, v: Int) { val i = list.indexOfFirst { it.tag == tag }; if (i >= 0) list[i] = long(tag, v.toLong()) }
            if (ptrExif != null) fix(ifd0, 0x8769, oE)
            if (ptrGps != null) fix(ifd0, 0x8825, oG)
            if (thumb != null) fix(ifd1, 0x0201, oT)
            val out = ByteArrayOutputStream()
            out.write(if (be) byteArrayOf(0x4D, 0x4D) else byteArrayOf(0x49, 0x49)); out.write(u16(42)); out.write(u32(o0.toLong()))
            write(out, ifd0, o0, if (ifd1.isEmpty()) 0 else o1)
            if (exif.isNotEmpty()) write(out, exif.sortedBy { it.tag }, oE, 0)
            if (gps.isNotEmpty()) write(out, gps.sortedBy { it.tag }, oG, 0)
            if (ifd1.isNotEmpty()) write(out, ifd1, o1, 0)
            if (thumb != null) out.write(thumb)
            return out.toByteArray()
        }

        private fun write(out: ByteArrayOutputStream, es: List<Entry>, at: Int, next: Int) {
            check(out.size() == at)
            var data = at + 2 + 12 * es.size + 4
            out.write(u16(es.size))
            for (e in es) {
                out.write(u16(e.tag)); out.write(u16(e.type)); out.write(u32(e.count.toLong()))
                if (e.data.size <= 4) { out.write(e.data); repeat(4 - e.data.size) { out.write(0) } } else { out.write(u32(data.toLong())); data += (e.data.size + 1) and 1.inv() }
            }
            out.write(u32(next.toLong()))
            for (e in es) if (e.data.size > 4) { out.write(e.data); if (e.data.size % 2 == 1) out.write(0) }
        }
    }
}
