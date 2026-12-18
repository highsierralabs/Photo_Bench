package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestWebpWalker
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T02 M5: each WebP copy walks cleanly, its RIFF size is right, VP8X flags fixed, every kept chunk byte-identical. */
class WebpStripTest {
    @Test
    fun everyFixture() {
        for (f in Samples.webpFixtures()) for (mode in StripMode.entries) {
            val name = "${f.name}/$mode"
            val orig = TestWebpWalker.walk(f.bytes)
            assertTrue("$name: original walks ${orig.problems}", orig.ok)
            val copy = stripOk(f.bytes, mode, name)
            val w = TestWebpWalker.walk(copy)
            assertTrue("$name: copy walks ${w.problems}", w.ok)
            assertEquals("$name: RIFF size", copy.size - 8L, w.riffSize)
            assertEquals("$name: no trailing", 0, w.trailing)
            val extended = orig.fourccs.first() == "VP8X"
            val kept = if (extended) orig.chunks.filter { it.fourcc in TestWebpWalker.ALLOWED_IN_CLEAN } else orig.chunks.take(1)
            val expected = kept.map { it.fourcc }.toMutableList()
            val orient = mode == StripMode.CLEAN && f.orientation != 1 && extended
            if (orient) expected += "EXIF"
            assertEquals("$name: chunks", expected, w.fourccs)
            assertTrue("$name: frames hold only image sub-chunks", w.frameChunks.all { it.fourcc in TestWebpWalker.ALLOWED_IN_FRAME })
            for (i in kept.indices) if (kept[i].fourcc != "VP8X") assertTrue("$name: ${kept[i].fourcc} identical", sameBytes(kept[i].payload, w.chunks[i].payload))
            if (extended) {
                val before = orig.chunks[0].payload
                val after = w.chunks[0].payload
                assertEquals("$name: VP8X flags", (before[0].toInt() and 0x0C.inv()) or (if (orient) 0x08 else 0), after[0].toInt())
                assertTrue("$name: VP8X rest", sameBytes(before.copyOfRange(1, 10), after.copyOfRange(1, 10)))
            }
            assertEquals("$name: image data hash", ContainerWalker.imageDataHash(f.bytes), ContainerWalker.imageDataHash(copy))
            assertEquals("$name: findings", emptyList<String>(), ContainerWalker.findings(copy).filter { !(orient && it.startsWith("WebP EXIF")) })
        }
    }

    @Test
    fun oddSizedChunksAndRefusals() {
        val odd = Samples.webpChunk("VP8L", Samples.vp8l(9, 9, 3, 300)) // payload 305 bytes: a pad byte
        val src = Samples.riff(Samples.vp8x(0x04, 9, 9), Samples.webpChunk("XMP ", Samples.a("x")), odd, Samples.webpChunk("abc ", Samples.a("odd")))
        val c = stripOk(src)
        assertEquals(listOf("VP8X", "VP8L"), TestWebpWalker.walk(c).fourccs)
        assertTrue(sameBytes(odd, c.copyOfRange(30, c.size)))
        fun failure(b: ByteArray) = (strip(b).result as MetaResult.Failed).failure
        assertEquals(MetaFailure.TRUNCATED, failure(src.copyOf(src.size - 3)))
        assertEquals(MetaFailure.MALFORMED, failure(Samples.riff(Samples.webpChunk("ICCP", Samples.a("x")), odd)))
        // a chunk that claims more than the RIFF holds
        val over = src.copyOf().also { it[16] = 0x7F }
        assertTrue(strip(over).result is MetaResult.Failed)
    }
}

/** R1 (review round 1): an ANMF frame keeps its header, ALPH, VP8 and VP8L byte for byte and loses every other sub-chunk. */
class WebpFrameSubChunkTest {
    private val note = "R1 PRIVATE FRAME NOTE"

    private fun frame(vararg subs: ByteArray) = Samples.webpChunk("ANMF", ByteArray(16) { (it * 3 + 1).toByte() } + subs.fold(ByteArray(0)) { a, s -> a + s })

    private fun source(): ByteArray = Samples.riff(
        Samples.vp8x(0x02 or 0x10, 40, 30),
        Samples.webpChunk("ANIM", ByteArray(6)),
        frame(Samples.webpChunk("VP8L", Samples.vp8l(20, 20, 31, 120)), Samples.webpChunk("ICMT", Samples.a(note))),
        frame(Samples.webpChunk("ALPH", kotlin.random.Random(32).nextBytes(41)), Samples.webpChunk("VP8 ", Samples.vp8(20, 20, 33, 90))),
    )

    private fun contains(hay: ByteArray, needle: ByteArray): Boolean =
        (0..hay.size - needle.size).any { i -> needle.indices.all { hay[i + it] == needle[it] } }

    @Test
    fun privateSubChunkIsDropped() {
        val src = source()
        val orig = TestWebpWalker.walk(src)
        assertTrue("original walks ${orig.problems}", orig.ok)
        assertEquals(listOf("VP8L", "ICMT", "ALPH", "VP8 "), orig.frameChunks.map { it.fourcc })
        for (mode in StripMode.entries) {
            val s = strip(src, mode)
            val copy = s.bytes
            assertTrue("$mode: the note is not in the copy", !contains(copy, Samples.a(note)))
            val w = TestWebpWalker.walk(copy)
            assertTrue("$mode: copy walks ${w.problems}", w.ok)
            assertEquals("$mode: RIFF size", copy.size - 8L, w.riffSize)
            assertEquals("$mode: chunks", listOf("VP8X", "ANIM", "ANMF", "ANMF"), w.fourccs)
            assertEquals("$mode: frame sub-chunks", listOf("VP8L", "ALPH", "VP8 "), w.frameChunks.map { it.fourcc })
            val keptBefore = orig.frameChunks.filter { it.fourcc in TestWebpWalker.ALLOWED_IN_FRAME }
            for (i in keptBefore.indices) assertTrue("$mode: ${keptBefore[i].fourcc} identical", sameBytes(keptBefore[i].payload, w.frameChunks[i].payload))
            for (f in 0..1) assertTrue("$mode: frame $f header identical", sameBytes(orig.chunks[2 + f].frameHeader, w.chunks[2 + f].frameHeader))
            assertTrue("$mode: the untouched frame is identical", sameBytes(orig.chunks[3].payload, w.chunks[3].payload))
            assertEquals("$mode: cleanWalk", null, Robustness.cleanWalk(com.highsierralabs.photobench.core.model.PictureFormat.WEBP, copy, s.summary.orientationKept))
            assertTrue("$mode: removed names something ${s.summary.removed}", com.highsierralabs.photobench.core.model.MetaKind.OTHER in s.summary.removed)
            assertEquals("$mode: bytesOut", copy.size.toLong(), s.summary.bytesOut)
        }
        val rep = (Meta.report(ByteSource.of(src)) as MetaResult.Ok).value
        assertTrue("report names it ${rep.kinds}", com.highsierralabs.photobench.core.model.MetaKind.OTHER in rep.kinds)
        assertEquals("report counts the dropped sub-chunk", 8L + note.length + (note.length and 1), rep.metadataBytes)
    }

    @Test
    fun subChunkPastTheFrameIsMalformed() {
        val src = source()
        val w = TestWebpWalker.walk(src)
        val icmt = w.frameChunks.first { it.fourcc == "ICMT" }
        val bad = src.copyOf().also { it[icmt.at + 4] = 0x7F } // ICMT claims more than its frame holds
        assertEquals(MetaFailure.MALFORMED, (strip(bad).result as MetaResult.Failed).failure)
    }
}

class WebpTruncationTest {
    @Test
    fun everyPrefix() {
        val fx = Samples.webpFixtures()
        Robustness.truncation("simple", PictureFormat.WEBP, fx.first { it.name == "webp-simple-lossless" }.bytes)
        Robustness.truncation("o6", PictureFormat.WEBP, fx.first { it.name == "webp-exif-o6" }.bytes)
        Robustness.truncation("animated", PictureFormat.WEBP, fx.first { it.name == "webp-animated" }.bytes)
    }
}

class WebpFuzzTest {
    @Test
    fun mutations() {
        val fx = Samples.webpFixtures()
        Robustness.fuzz("everything", PictureFormat.WEBP, fx.first { it.name == "webp-extended-everything" }.bytes, 3000, 301)
        Robustness.fuzz("animated", PictureFormat.WEBP, fx.first { it.name == "webp-animated" }.bytes, 3000, 302)
        Robustness.fuzz("o8", PictureFormat.WEBP, fx.first { it.name == "webp-exif-o8-prefixed" }.bytes, 3000, 303)
    }
}
