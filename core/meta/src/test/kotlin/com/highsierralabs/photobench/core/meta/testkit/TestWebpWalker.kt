package com.highsierralabs.photobench.core.meta.testkit

/** An independent WebP RIFF chunk lister for the tests (the WebP container specification); shares nothing with core/meta. */
object TestWebpWalker {
    /**
     * One chunk. For an ANMF, [frameHeader] is its 16-byte frame header and [sub] the chunks of its frame data (R1: the
     * walker looks inside frames, so "nothing left" covers them); both are empty for any other chunk.
     */
    class Chunk(val fourcc: String, val at: Int, val payload: ByteArray, val frameHeader: ByteArray = ByteArray(0), val sub: List<Chunk> = emptyList()) {
        override fun toString() = "$fourcc@$at"
    }

    class Walk(val riffSize: Long, val chunks: List<Chunk>, val trailing: Int, val problems: List<String>) {
        val fourccs: List<String> get() = chunks.map { it.fourcc }
        val ok: Boolean get() = problems.isEmpty()

        /** Every frame's sub-chunks, in order. */
        val frameChunks: List<Chunk> get() = chunks.flatMap { it.sub }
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
            val payload = b.copyOfRange(i + 8, i + 8 + size.toInt())
            out += if (fourcc == "ANMF") frame(fourcc, i, payload, problems) else Chunk(fourcc, i, payload)
            i += 8 + size.toInt() + (size and 1).toInt()
        }
        if (i.toLong() != end && problems.isEmpty()) problems += "chunks end at $i, RIFF at $end"
        return Walk(riff, out, maxOf(0, b.size - end.toInt()), problems)
    }

    /** An ANMF: 16 bytes of frame header, then chunks filling the rest of the payload (the last one's pad may be absent). */
    private fun frame(fourcc: String, at: Int, p: ByteArray, problems: MutableList<String>): Chunk {
        if (p.size < 16) { problems += "ANMF shorter than its header at $at"; return Chunk(fourcc, at, p) }
        val sub = ArrayList<Chunk>()
        var j = 16
        while (j < p.size) {
            if (j + 8 > p.size) { problems += "frame sub-chunk header past the frame at ${at + 8 + j}"; break }
            val name = String(p, j, 4, Charsets.ISO_8859_1)
            val size = le32(p, j + 4)
            if (j + 8 + size > p.size) { problems += "frame sub-chunk past the frame at ${at + 8 + j}"; break }
            sub += Chunk(name, at + 8 + j, p.copyOfRange(j + 8, j + 8 + size.toInt()))
            j += 8 + size.toInt() + (size and 1).toInt()
        }
        return Chunk(fourcc, at, p, p.copyOfRange(0, 16), sub)
    }

    val ALLOWED_IN_CLEAN: Set<String> = setOf("VP8X", "VP8 ", "VP8L", "ALPH", "ICCP", "ANIM", "ANMF")

    /** What a clean frame may hold after its header. */
    val ALLOWED_IN_FRAME: Set<String> = setOf("ALPH", "VP8 ", "VP8L")
}
