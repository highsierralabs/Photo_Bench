package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaKind

/** What one EXIF block says: the kinds it carries (values never kept) and its orientation (1..8, 1 when absent). */
internal class TiffInfo(val kinds: Set<MetaKind>, val orientation: Int, val details: Set<KindDetail> = emptySet())

/**
 * A bounded reader of an EXIF TIFF block held in memory: both byte orders; IFD0, the Exif IFD (0x8769), the GPS IFD
 * (0x8825) and IFD1; offsets and counts checked against the block in Long arithmetic, each IFD visited once, at most
 * [MAX_ENTRIES] entries in all. Returns null when the header or IFD0 cannot be read.
 */
internal object Tiff {
    const val MAX_ENTRIES = 1000

    private const val TAG_ORIENTATION = 0x0112
    private const val TAG_EXIF_IFD = 0x8769
    private const val TAG_GPS_IFD = 0x8825
    private const val TAG_INTEROP_IFD = 0xA005

    private val IFD0_KINDS: Map<Int, MetaKind> = buildMap {
        put(0x010F, MetaKind.CAMERA); put(0x0110, MetaKind.CAMERA)                 // Make, Model
        put(0x0131, MetaKind.SOFTWARE); put(0x000B, MetaKind.SOFTWARE)             // Software, ProcessingSoftware
        put(0x0132, MetaKind.DATES)                                                // DateTime
        put(0x013B, MetaKind.AUTHOR); put(0x8298, MetaKind.AUTHOR); put(0x9C9D, MetaKind.AUTHOR) // Artist, Copyright, XPAuthor
        put(0xA430, MetaKind.AUTHOR)                                               // CameraOwnerName
        put(0x010E, MetaKind.COMMENTS); put(0x9C9C, MetaKind.COMMENTS); put(0x9C9B, MetaKind.COMMENTS) // ImageDescription, XPComment, XPTitle
        put(0x9C9F, MetaKind.COMMENTS); put(0x9C9E, MetaKind.COMMENTS)             // XPSubject, XPKeywords
        put(0x9286, MetaKind.COMMENTS)                                             // UserComment
        put(0x927C, MetaKind.CAMERA)                                               // MakerNote
        put(0xA431, MetaKind.CAMERA); put(0xA433, MetaKind.CAMERA); put(0xA434, MetaKind.CAMERA); put(0xA435, MetaKind.CAMERA)
        put(0xA420, MetaKind.CAMERA)                                               // ImageUniqueID
        put(0x9003, MetaKind.DATES); put(0x9004, MetaKind.DATES)
        put(0x9010, MetaKind.DATES); put(0x9011, MetaKind.DATES); put(0x9012, MetaKind.DATES)
        put(0x9290, MetaKind.DATES); put(0x9291, MetaKind.DATES); put(0x9292, MetaKind.DATES)
    }

    /** The Exif IFD's tags that carry something: the same map, plus the capture settings (CAMERA). */
    private val CAPTURE_SETTINGS: Set<Int> = setOf(
        0x829A, 0x829D, 0x8822, 0x8824, 0x8827, 0x8828, 0x8830, 0x8831, 0x8832, 0x8833, 0x8834, 0x8835,
        0x9201, 0x9202, 0x9203, 0x9204, 0x9205, 0x9206, 0x9207, 0x9208, 0x9209, 0x920A, 0x9214,
        0xA20B, 0xA20C, 0xA20E, 0xA20F, 0xA210, 0xA214, 0xA215, 0xA217, 0xA300, 0xA301, 0xA302,
        0xA401, 0xA402, 0xA403, 0xA404, 0xA405, 0xA406, 0xA407, 0xA408, 0xA409, 0xA40A, 0xA40B, 0xA40C,
        0xA432, 0xA460, 0xA461, 0xA462,
    )

    /** (M8) What a CAMERA tag is: the model, a serial number, or the maker note; any other CAMERA tag is a capture setting. */
    private val CAMERA_DETAIL: Map<Int, KindDetail> = mapOf(
        0x010F to KindDetail.CAMERA_MODEL, 0x0110 to KindDetail.CAMERA_MODEL, 0xA432 to KindDetail.CAMERA_MODEL,
        0xA433 to KindDetail.CAMERA_MODEL, 0xA434 to KindDetail.CAMERA_MODEL,
        0xA431 to KindDetail.CAMERA_SERIAL, 0xA435 to KindDetail.CAMERA_SERIAL, 0xA420 to KindDetail.CAMERA_SERIAL,
        0x927C to KindDetail.MAKER_NOTES,
    )

    /** Pointer tags in IFD0 that are structure, not content. */
    private val IFD0_STRUCTURE: Set<Int> = setOf(TAG_ORIENTATION, TAG_EXIF_IFD, TAG_GPS_IFD, TAG_INTEROP_IFD)

    fun read(b: ByteArray, off: Int, len: Int): TiffInfo? {
        if (len < 8 || off < 0 || off + len > b.size) return null
        val le = when {
            b[off] == 'I'.code.toByte() && b[off + 1] == 'I'.code.toByte() -> true
            b[off] == 'M'.code.toByte() && b[off + 1] == 'M'.code.toByte() -> false
            else -> return null
        }
        val t = Block(b, off, len, le)
        if (t.u16(2) != 42) return null
        val ifd0 = t.u32(4)
        val kinds = HashSet<MetaKind>()
        val details = HashSet<KindDetail>()
        fun camera(tag: Int) {
            kinds += MetaKind.CAMERA
            details += CAMERA_DETAIL[tag] ?: KindDetail.CAMERA_SETTINGS
        }
        val visited = HashSet<Long>()
        var budget = MAX_ENTRIES
        var orientation = 1

        /** Entries of the IFD at at, or null when it cannot be read. Each entry: tag, type, count, entry offset. */
        fun entries(at: Long): List<LongArray>? {
            if (at < 8 || at + 2 > len || !visited.add(at)) return null
            val n = t.u16(at.toInt())
            if (at + 2 + 12L * n + 4 > len) return null
            if (n > budget) return null
            budget -= n
            return List(n) { i ->
                val e = at + 2 + 12L * i
                longArrayOf(t.u16(e.toInt()).toLong(), t.u16(e.toInt() + 2).toLong(), t.u32(e.toInt() + 4), e)
            }
        }
        fun nextOf(at: Long): Long {
            val n = t.u16(at.toInt())
            return t.u32((at + 2 + 12L * n).toInt())
        }

        val e0 = entries(ifd0) ?: return null
        var exifPtr = -1L
        var gpsPtr = -1L
        for (e in e0) {
            val tag = e[0].toInt()
            when (tag) {
                TAG_ORIENTATION -> {
                    val v = when (e[1].toInt()) {
                        3 -> if (e[2] >= 1) t.u16(e[3].toInt() + 8) else 0
                        4 -> if (e[2] >= 1) t.u32(e[3].toInt() + 8).coerceAtMost(9L).toInt() else 0
                        else -> 0
                    }
                    orientation = if (v in 1..8) v else 1
                }
                TAG_EXIF_IFD -> exifPtr = t.u32(e[3].toInt() + 8)
                TAG_GPS_IFD -> gpsPtr = t.u32(e[3].toInt() + 8)
            }
            val k = IFD0_KINDS[tag]
            if (k == MetaKind.CAMERA) camera(tag) else if (k != null) kinds += k else if (tag !in IFD0_STRUCTURE) kinds += MetaKind.OTHER
        }
        if (exifPtr >= 0) entries(exifPtr)?.forEach { e ->
            val tag = e[0].toInt()
            val k = IFD0_KINDS[tag]
            if (k == MetaKind.CAMERA || (k == null && tag in CAPTURE_SETTINGS)) camera(tag) else if (k != null) kinds += k
        }
        if (gpsPtr >= 0) entries(gpsPtr)?.let { if (it.isNotEmpty()) kinds += MetaKind.LOCATION }
        val ifd1 = nextOf(ifd0)
        if (ifd1 != 0L) entries(ifd1)?.let { es -> if (es.any { it[0] == 0x0201L || it[0] == 0x0111L }) kinds += MetaKind.THUMBNAIL }

        if (orientation != 1) kinds += MetaKind.ORIENTATION
        if (kinds.isEmpty()) kinds += MetaKind.OTHER
        return TiffInfo(kinds, orientation, details)
    }

    private class Block(val b: ByteArray, val off: Int, val len: Int, val le: Boolean) {
        fun u8(i: Int): Int = b[off + i].toInt() and 0xFF
        fun u16(i: Int): Int = if (le) u8(i) or (u8(i + 1) shl 8) else (u8(i) shl 8) or u8(i + 1)
        fun u32(i: Int): Long = if (le) u16(i).toLong() or (u16(i + 2).toLong() shl 16) else (u16(i).toLong() shl 16) or u16(i + 2).toLong()
    }
}
