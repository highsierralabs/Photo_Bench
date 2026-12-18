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

    /**
     * XMP plus every hint the packet's bytes [off, off+len) contain; [KindDetail.XMP_CONTENT] into found's details unless
     * the packet is empty ([xmpHasContent]). An extended XMP segment is a piece of a packet: always content.
     */
    fun xmp(b: ByteArray, off: Int, len: Int, found: Found, extended: Boolean = false) {
        val into = found.kinds
        into += MetaKind.XMP
        for ((needle, kind) in XMP_HINTS) if (kind !in into && contains(b, off, len, needle)) into += kind
        if (KindDetail.XMP_CONTENT !in found.details && (extended || xmpHasContent(b, off, len))) found.details += KindDetail.XMP_CONTENT
    }

    /**
     * (M8) Whether an XMP packet at b[off, off+len) holds a property. A bounded, byte-wise scan of the markup, not a parser:
     * processing instructions (`<?xpacket ...?>`), comments, whitespace, a BOM, and the wrappers `x:xmpmeta`, `x:xapmeta`
     * and `rdf:RDF` (any prefix, any attributes) are not content; nor is an `rdf:Description` whose only attributes are
     * namespaces (`xmlns...`) and `rdf:about`. Anything else is content: another element, another attribute, text, CDATA.
     * A packet whose markup ends inside a tag counts as content (it cannot be told empty).
     */
    fun xmpHasContent(b: ByteArray, off: Int, len: Int): Boolean {
        if (xmpBlanking(b, off, len) != XmpBlanking.NONE) return true // (M9) blanked by Android: content unknown, not empty
        val end = off + len
        var i = off
        fun at(k: Int): Int = if (k < end) b[k].toInt() and 0xFF else -1
        fun startsAt(k: Int, s: String): Boolean = k + s.length <= end && (s.indices).all { b[k + it] == s[it].code.toByte() }
        fun find(from: Int, s: String): Int {
            var k = from
            while (k + s.length <= end) { if (startsAt(k, s)) return k; k++ }
            return -1
        }
        fun space(c: Int) = c == 0x20 || c == 0x09 || c == 0x0A || c == 0x0D
        fun nameEnd(from: Int): Int { var k = from; while (k < end && !space(at(k)) && at(k) != '>'.code && at(k) != '/'.code && at(k) != '='.code) k++; return k }
        fun local(from: Int, to: Int): String {
            var s = from
            for (k in from until to) if (b[k] == ':'.code.toByte()) s = k + 1
            return String(b, s, to - s, Charsets.ISO_8859_1)
        }
        while (i < end) {
            val c = at(i)
            when {
                space(c) || c == 0 -> i++
                c == 0xEF && at(i + 1) == 0xBB && at(i + 2) == 0xBF -> i += 3
                c != '<'.code -> return true // text outside the wrappers' markup
                startsAt(i, "<?") -> { val k = find(i + 2, "?>"); if (k < 0) return true; i = k + 2 }
                startsAt(i, "<!--") -> { val k = find(i + 4, "-->"); if (k < 0) return true; i = k + 3 }
                startsAt(i, "<!") -> return true // CDATA or a declaration: not an empty packet
                startsAt(i, "</") -> { val k = find(i + 2, ">"); if (k < 0) return true; i = k + 1 }
                else -> {
                    val ns = i + 1
                    val ne = nameEnd(ns)
                    if (ne == ns) return true
                    val name = local(ns, ne)
                    val wrapper = name == "xmpmeta" || name == "xapmeta" || name == "RDF"
                    if (!wrapper && name != "Description") return true
                    // Attributes up to '>' (quoted values may hold '>').
                    var k = ne
                    while (true) {
                        while (k < end && space(at(k))) k++
                        if (k >= end) return true
                        if (at(k) == '>'.code) { k++; break }
                        if (at(k) == '/'.code) { if (at(k + 1) != '>'.code) return true; k += 2; break }
                        val an = k
                        val ae = nameEnd(an)
                        if (ae == an) return true
                        val attr = String(b, an, ae - an, Charsets.ISO_8859_1)
                        val aLocal = local(an, ae)
                        k = ae
                        while (k < end && space(at(k))) k++
                        if (at(k) == '='.code) {
                            k++
                            while (k < end && space(at(k))) k++
                            val q = at(k)
                            if (q != '"'.code && q != '\''.code) return true
                            var j = k + 1
                            while (j < end && at(j) != q) j++
                            if (j >= end) return true
                            k = j + 1
                        }
                        val structural = attr == "xmlns" || attr.startsWith("xmlns:") || (name == "Description" && aLocal == "about") ||
                            (wrapper && name != "RDF" && aLocal == "xmptk")
                        if (!structural) return true
                    }
                    i = k
                }
            }
        }
        return false
    }

    /** (M9) What zero bytes in an XMP packet say. */
    enum class XmpBlanking {
        /** No NUL, or NULs only after the last other byte (padding). */
        NONE,

        /** NULs and XML whitespace only, at least one NUL: the whole packet was blanked (MediaProvider could not parse it). */
        ALL,

        /** A NUL before the last other byte: text was blanked there (XML forbids U+0000, so no writer put it there). */
        PART,
    }

    /** (M9) Whether, and how much of, the XMP packet at b[off, off+len) Android blanked with NULs. One pass, no decoding. */
    fun xmpBlanking(b: ByteArray, off: Int, len: Int): XmpBlanking {
        if (len <= 0) return XmpBlanking.NONE
        var last = off + len - 1
        while (last >= off && b[last].toInt() == 0) last--
        val trailing = last < off + len - 1
        var inner = false // a NUL before the last non-NUL byte
        var other = false // a byte that is neither NUL nor XML whitespace
        for (i in off..last) {
            when (b[i].toInt()) {
                0 -> inner = true
                0x20, 0x09, 0x0A, 0x0D -> Unit
                else -> other = true
            }
        }
        return when {
            !other -> if (inner || trailing) XmpBlanking.ALL else XmpBlanking.NONE
            inner -> XmpBlanking.PART
            else -> XmpBlanking.NONE
        }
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
