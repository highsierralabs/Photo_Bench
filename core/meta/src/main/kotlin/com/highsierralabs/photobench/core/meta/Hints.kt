package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaKind

/**
 * Searches inside a metadata packet that was already found by walking (an XMP packet, a JUMBF box), never inside image
 * data. Byte-wise ASCII search, no decoding of the text.
 */
internal object Hints {
    private val XMP_HINTS: List<Pair<ByteArray, MetaKind>> = listOf(
        "GPSLatitude" to MetaKind.LOCATION, "GPSLongitude" to MetaKind.LOCATION,
        "DateCreated" to MetaKind.DATES, "CreateDate" to MetaKind.DATES, "DateTimeOriginal" to MetaKind.DATES,
        "creator" to MetaKind.AUTHOR, "rights" to MetaKind.AUTHOR,
        "CreatorTool" to MetaKind.SOFTWARE,
        "hdrgm:" to MetaKind.HDR_GAIN_MAP, "GainMap" to MetaKind.HDR_GAIN_MAP,
        "MotionPhoto" to MetaKind.OTHER_EMBEDDED, "MicroVideo" to MetaKind.OTHER_EMBEDDED, "GContainer" to MetaKind.OTHER_EMBEDDED,
        "c2pa" to MetaKind.CONTENT_CREDENTIALS,
    ).map { (s, k) -> s.toByteArray(Charsets.ISO_8859_1) to k }

    /** XMP plus every hint the packet's bytes [off, off+len) contain. */
    fun xmp(b: ByteArray, off: Int, len: Int, into: MutableSet<MetaKind>) {
        into += MetaKind.XMP
        for ((needle, kind) in XMP_HINTS) if (kind !in into && contains(b, off, len, needle)) into += kind
    }

    fun contains(b: ByteArray, off: Int, len: Int, needle: ByteArray): Boolean {
        val end = off + len - needle.size
        var i = off
        outer@ while (i <= end) {
            for (j in needle.indices) if (b[i + j] != needle[j]) { i++; continue@outer }
            return true
        }
        return false
    }

    fun contains(b: ByteArray, off: Int, len: Int, needle: String): Boolean = contains(b, off, len, needle.toByteArray(Charsets.ISO_8859_1))

    /** True when b[off..] starts with the ASCII of s. */
    fun startsWith(b: ByteArray, off: Int, len: Int, s: String): Boolean {
        if (len < s.length) return false
        for (i in s.indices) if (b[off + i] != s[i].code.toByte()) return false
        return true
    }

    /** The APPn identifier: printable ASCII bytes before the first NUL, at most 40; null when absent or not printable. */
    fun ident(b: ByteArray, off: Int, len: Int): String? {
        var end = 0
        while (end < len && end < 40 && b[off + end].toInt() != 0) end++
        if (end == 0) return null
        val sb = StringBuilder(end)
        for (i in 0 until end) {
            val c = b[off + i].toInt() and 0xFF
            if (c < 0x20 || c > 0x7E) return null
            sb.append(c.toChar())
        }
        return sb.toString()
    }
}
