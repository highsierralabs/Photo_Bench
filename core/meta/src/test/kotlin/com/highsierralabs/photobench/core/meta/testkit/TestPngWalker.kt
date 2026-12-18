package com.highsierralabs.photobench.core.meta.testkit

import java.util.zip.CRC32

/** An independent PNG chunk lister for the tests (PNG specification, section 5): checks every CRC; shares nothing with core/meta. */
object TestPngWalker {
    class Chunk(val type: String, val at: Int, val data: ByteArray, val crcOk: Boolean) {
        override fun toString() = "$type@$at"
    }

    class Walk(val chunks: List<Chunk>, val end: Int, val trailing: Int, val problems: List<String>) {
        val types: List<String> get() = chunks.map { it.type }
        val ok: Boolean get() = problems.isEmpty()
    }

    private val SIG = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun walk(b: ByteArray): Walk {
        val out = ArrayList<Chunk>()
        val problems = ArrayList<String>()
        if (b.size < 8 || SIG.indices.any { (b[it].toInt() and 0xFF) != SIG[it] }) return Walk(out, -1, 0, listOf("no signature"))
        var i = 8
        while (true) {
            if (i + 12 > b.size) { problems += "ran out at $i"; return Walk(out, -1, 0, problems) }
            val len = ((b[i].toLong() and 0xFF) shl 24) or ((b[i + 1].toLong() and 0xFF) shl 16) or ((b[i + 2].toLong() and 0xFF) shl 8) or (b[i + 3].toLong() and 0xFF)
            if (i + 12L + len > b.size) { problems += "chunk past the end at $i"; return Walk(out, -1, 0, problems) }
            val type = String(b, i + 4, 4, Charsets.ISO_8859_1)
            val data = b.copyOfRange(i + 8, i + 8 + len.toInt())
            val c = CRC32().apply { update(b, i + 4, 4 + len.toInt()) }.value
            val p = i + 8 + len.toInt()
            val stored = ((b[p].toLong() and 0xFF) shl 24) or ((b[p + 1].toLong() and 0xFF) shl 16) or ((b[p + 2].toLong() and 0xFF) shl 8) or (b[p + 3].toLong() and 0xFF)
            out += Chunk(type, i, data, c == stored)
            if (c != stored) problems += "CRC of $type at $i"
            i = p + 4
            if (type == "IEND") return Walk(out, i, b.size - i, problems)
        }
    }

    val ALLOWED_IN_CLEAN: Set<String> = setOf(
        "IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "pHYs",
        "cICP", "mDCv", "cLLi", "mDCV", "cLLI", "acTL", "fcTL", "fdAT",
    )
}
