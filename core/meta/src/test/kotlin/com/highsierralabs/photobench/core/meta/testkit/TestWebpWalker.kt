package com.highsierralabs.photobench.core.meta.testkit

/** An independent WebP RIFF chunk lister for the tests (the WebP container specification); shares nothing with core/meta. */
object TestWebpWalker {
    class Chunk(val fourcc: String, val at: Int, val payload: ByteArray) {
        override fun toString() = "$fourcc@$at"
    }

    class Walk(val riffSize: Long, val chunks: List<Chunk>, val trailing: Int, val problems: List<String>) {
        val fourccs: List<String> get() = chunks.map { it.fourcc }
        val ok: Boolean get() = problems.isEmpty()
    }

    private fun le32(b: ByteArray, i: Int): Long =
        (b[i].toLong() and 0xFF) or ((b[i + 1].toLong() and 0xFF) shl 8) or ((b[i + 2].toLong() and 0xFF) shl 16) or ((b[i + 3].toLong() and 0xFF) shl 24)

    fun walk(b: ByteArray): Walk {
        val out = ArrayList<Chunk>()
        val problems = ArrayList<String>()
        if (b.size < 12 || String(b, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(b, 8, 4, Charsets.ISO_8859_1) != "WEBP") return Walk(-1, out, 0, listOf("not RIFF/WEBP"))
        val riff = le32(b, 4)
        val end = 8 + riff
        if (end > b.size) problems += "declared size past the end"
        var i = 12
        while (i < minOf(end, b.size.toLong())) {
            if (i + 8 > b.size) { problems += "ran out at $i"; break }
            val fourcc = String(b, i, 4, Charsets.ISO_8859_1)
            val size = le32(b, i + 4)
            if (i + 8 + size > b.size) { problems += "chunk past the end at $i"; break }
            out += Chunk(fourcc, i, b.copyOfRange(i + 8, i + 8 + size.toInt()))
            i += 8 + size.toInt() + (size and 1).toInt()
        }
        if (i.toLong() != end && problems.isEmpty()) problems += "chunks end at $i, RIFF at $end"
        return Walk(riff, out, maxOf(0, b.size - end.toInt()), problems)
    }

    val ALLOWED_IN_CLEAN: Set<String> = setOf("VP8X", "VP8 ", "VP8L", "ALPH", "ICCP", "ANIM", "ANMF")
}
