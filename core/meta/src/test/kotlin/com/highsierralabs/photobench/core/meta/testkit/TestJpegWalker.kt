package com.highsierralabs.photobench.core.meta.testkit

/**
 * An independent JPEG segment lister for the tests, written from the marker table of ITU-T T.81 (Table B.1), not from
 * the main code: markers without a length are SOI, EOI, RST0..7 and TEM; every other marker has a big-endian length.
 * Entropy-coded data after SOS runs to the first FF not followed by 00 or RSTn (FF fill before a marker is skipped).
 * Index-based over a ByteArray; shares nothing with core/meta's main source.
 */
object TestJpegWalker {
    /** marker: the byte after FF; at: offset of that FF; total: bytes from at to the segment's end (scan data excluded). */
    class Seg(val marker: Int, val at: Int, val total: Int, val ident: String?, val payload: ByteArray) {
        val label: String get() = name(marker) + (ident?.let { ":$it" } ?: "")
        override fun toString() = "$label@$at"
    }

    class Walk(
        val segments: List<Seg>,
        /** Each SOS segment with its entropy-coded data, in order. */
        val scans: List<ByteArray>,
        /** Offset just after the primary EOI, or -1. */
        val end: Int,
        val trailing: ByteArray,
        val problems: List<String>,
    ) {
        val labels: List<String> get() = segments.map { it.label }
        val ok: Boolean get() = problems.isEmpty()
    }

    fun name(m: Int): String = when (m) {
        0xD8 -> "SOI"; 0xD9 -> "EOI"; 0xDA -> "SOS"; 0xDB -> "DQT"; 0xC4 -> "DHT"; 0xCC -> "DAC"; 0xDD -> "DRI"; 0xDC -> "DNL"
        0xFE -> "COM"; 0x01 -> "TEM"
        in 0xD0..0xD7 -> "RST${m - 0xD0}"
        in 0xE0..0xEF -> "APP${m - 0xE0}"
        in 0xC0..0xCF -> "SOF${m - 0xC0}"
        else -> "M" + Integer.toHexString(m)
    }

    fun walk(b: ByteArray): Walk {
        val segs = ArrayList<Seg>()
        val scans = ArrayList<ByteArray>()
        val problems = ArrayList<String>()
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        if (at(0) != 0xFF || at(1) != 0xD8) return Walk(segs, scans, -1, ByteArray(0), listOf("no SOI"))
        segs += Seg(0xD8, 0, 2, null, ByteArray(0))
        var i = 2
        while (true) {
            if (i >= b.size) { problems += "ran out before EOI"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            if (at(i) != 0xFF) { problems += "no marker at $i"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            while (at(i + 1) == 0xFF) i++
            val m = at(i + 1)
            if (m < 0) { problems += "ran out at $i"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            if (m == 0xD9) {
                segs += Seg(m, i, 2, null, ByteArray(0))
                val end = i + 2
                return Walk(segs, scans, end, b.copyOfRange(end, b.size), problems)
            }
            if (m == 0xD8 || m in 0xD0..0xD7 || m == 0x01 || m == 0x00) { problems += "unexpected ${name(m)} at $i"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            if (i + 4 > b.size) { problems += "ran out in a length at $i"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            val len = (at(i + 2) shl 8) or at(i + 3)
            if (len < 2 || i + 2 + len > b.size) { problems += "bad length at $i"; return Walk(segs, scans, -1, ByteArray(0), problems) }
            val payload = b.copyOfRange(i + 4, i + 2 + len)
            segs += Seg(m, i, 2 + len, if (m in 0xE0..0xEF) identOf(payload) else null, payload)
            val segStart = i
            i += 2 + len
            if (m == 0xDA) {
                var j = i
                while (true) {
                    if (j + 1 >= b.size) { problems += "scan runs off the end"; return Walk(segs, scans, -1, ByteArray(0), problems) }
                    if (at(j) == 0xFF) {
                        var k = j + 1
                        while (at(k) == 0xFF) k++
                        val n = at(k)
                        if (n == 0x00 || n in 0xD0..0xD7) { j = k + 1; continue }
                        break
                    }
                    j++
                }
                scans += b.copyOfRange(segStart, j)
                i = j
            }
        }
    }

    private fun identOf(p: ByteArray): String? {
        val sb = StringBuilder()
        for (x in p) {
            val c = x.toInt() and 0xFF
            if (c == 0 || sb.length == 40) break
            if (c < 32 || c > 126) return null
            sb.append(c.toChar())
        }
        return sb.toString().ifEmpty { null }
    }

    /** The labels a clean JPEG may hold (T02 M1's keep list), as a predicate. */
    fun allowedInClean(s: Seg): Boolean = when (s.marker) {
        0xD8, 0xD9, 0xDA, 0xDB, 0xC4, 0xCC, 0xDD, 0xDC, 0xC0, 0xC1, 0xC2, 0xC3, 0xC9, 0xCA, 0xCB -> true
        0xE0 -> s.ident == "JFIF"
        0xE2 -> s.ident == "ICC_PROFILE"
        0xEE -> s.ident == "Adobe"
        else -> false
    }
}
