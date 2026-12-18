package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker
import com.highsierralabs.photobench.core.meta.testkit.TestPngWalker
import com.highsierralabs.photobench.core.meta.testkit.TestWebpWalker
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import kotlin.random.Random

/** The truncation and fuzz checks of T02 M2, shared by the three formats. Failures print a seed, a fixture and an offset only. */
internal object Robustness {
    /** Where the format's image ends in b (the first prefix length that must strip): JPEG primary EOI, PNG IEND, WebP RIFF. */
    fun imageEnd(format: PictureFormat, b: ByteArray): Int = when (format) {
        PictureFormat.JPEG -> TestJpegWalker.walk(b).end
        PictureFormat.PNG -> TestPngWalker.walk(b).end
        else -> (8 + TestWebpWalker.walk(b).riffSize).toInt()
    }

    /** The shortest prefix the sniff recognises. */
    private fun sniffLength(format: PictureFormat) = when (format) {
        PictureFormat.JPEG -> 3
        PictureFormat.PNG -> 8
        else -> 12
    }

    /** True when copy walks cleanly with the test walker and holds only kept parts. */
    fun cleanWalk(format: PictureFormat, copy: ByteArray, kept: Int? = null): String? = when (format) {
        PictureFormat.JPEG -> TestJpegWalker.walk(copy).let { w ->
            when {
                !w.ok -> "walk: ${w.problems}"
                w.trailing.isNotEmpty() -> "trailing bytes"
                w.segments.any { !TestJpegWalker.allowedInClean(it) && !(kept != null && it.label == "APP1:Exif" && it.total == 36) } -> "a dropped segment type is left"
                else -> null
            }
        }
        PictureFormat.PNG -> TestPngWalker.walk(copy).let { w ->
            when {
                !w.ok -> "walk: ${w.problems}"
                w.trailing != 0 -> "trailing bytes"
                w.chunks.any { it.type !in TestPngWalker.ALLOWED_IN_CLEAN && !(kept != null && it.type == "eXIf" && it.data.size == 26) } -> "a dropped chunk type is left"
                else -> null
            }
        }
        else -> TestWebpWalker.walk(copy).let { w ->
            when {
                !w.ok -> "walk: ${w.problems}"
                w.trailing != 0 -> "trailing bytes"
                w.riffSize != copy.size - 8L -> "RIFF size"
                w.chunks.any { it.fourcc !in TestWebpWalker.ALLOWED_IN_CLEAN && !(kept != null && it.fourcc == "EXIF" && it.payload.size == 26) } -> "a dropped chunk type is left"
                w.frameChunks.any { it.fourcc !in TestWebpWalker.ALLOWED_IN_FRAME } -> "a dropped frame sub-chunk is left"
                else -> null
            }
        }
    }

    fun truncation(name: String, format: PictureFormat, full: ByteArray) {
        val end = imageEnd(format, full)
        assertTrue("$name: the fixture has an end", end > 0)
        val whole = stripOk(full, StripMode.CLEAN, name)
        for (n in 0..full.size) {
            val p = full.copyOf(n)
            val s = strip(p, StripMode.CLEAN)
            val r = s.result
            if (n < end) {
                val allowed = if (n < sniffLength(format)) setOf(MetaFailure.UNRECOGNISED) else setOf(MetaFailure.TRUNCATED, MetaFailure.MALFORMED)
                if (r !is MetaResult.Failed || r.failure !in allowed) fail("$name: prefix $n of $end gave $r")
                if (s.bytes.isNotEmpty()) fail("$name: prefix $n wrote ${s.bytes.size} bytes on failure")
                assertNoPlanted("$name: detail", r.toString())
                val rep = Meta.report(ByteSource.of(p))
                assertNoPlanted("$name: report", rep.toString())
            } else {
                if (r !is MetaResult.Ok) fail("$name: prefix $n (end $end) gave $r")
                if (!sameBytes(whole, s.bytes)) fail("$name: prefix $n gave another copy")
            }
        }
    }

    fun fuzz(name: String, format: PictureFormat, base: ByteArray, mutations: Int, seed: Int) {
        val rnd = Random(seed)
        var oks = 0
        for (i in 0 until mutations) {
            val m = mutate(format, base, rnd)
            val s = try {
                strip(m, if (i % 2 == 0) StripMode.EXPORT else StripMode.CLEAN)
            } catch (t: Throwable) {
                fail("$name seed $seed mutation $i: ${t.javaClass.simpleName} escaped"); return
            }
            val rep = try { Meta.report(ByteSource.of(m)) } catch (t: Throwable) { fail("$name seed $seed mutation $i: report threw ${t.javaClass.simpleName}"); return }
            assertNoPlanted("$name seed $seed mutation $i: report", rep.toString())
            when (val r = s.result) {
                is MetaResult.Ok -> {
                    oks++
                    val problem = cleanWalk(r.value.format, s.bytes, r.value.orientationKept)
                    if (problem != null) fail("$name seed $seed mutation $i: copy $problem")
                    assertEquals("$name seed $seed mutation $i: bytesOut", s.bytes.size.toLong(), r.value.bytesOut)
                    if (i % 2 == 0 && s.bytes.size > m.size) fail("$name seed $seed mutation $i: EXPORT grew")
                }
                is MetaResult.Failed -> {
                    assertNoPlanted("$name seed $seed mutation $i: detail", r.detail)
                    if (s.bytes.isNotEmpty()) fail("$name seed $seed mutation $i: ${r.failure} wrote bytes")
                }
            }
        }
        assertTrue("$name: some mutations still strip ($oks)", oks > 0)
    }

    private fun mutate(format: PictureFormat, b: ByteArray, rnd: Random): ByteArray {
        val x = b.copyOf()
        val keepHead = when (format) { PictureFormat.JPEG -> 3; PictureFormat.PNG -> 8; else -> 12 }
        fun pos() = keepHead + rnd.nextInt(x.size - keepHead)
        return when (rnd.nextInt(6)) {
            0 -> x.also { repeat(1 + rnd.nextInt(4)) { val p = pos(); x[p] = (x[p].toInt() xor (1 shl rnd.nextInt(8))).toByte() } }
            1 -> { val p = pos(); x.copyOfRange(0, p) + rnd.nextBytes(1 + rnd.nextInt(8)) + x.copyOfRange(p, x.size) }
            2 -> { val p = pos(); val n = minOf(1 + rnd.nextInt(8), x.size - p); x.copyOfRange(0, p) + x.copyOfRange(p + n, x.size) }
            3 -> x.also { val p = pos(); x[p] = rnd.nextInt(256).toByte() }
            else -> setLength(format, x, rnd)
        }
    }

    /** Sets one segment or chunk length field to 0, 1 or the maximum. */
    private fun setLength(format: PictureFormat, x: ByteArray, rnd: Random): ByteArray {
        val v = listOf(0L, 1L, 0xFFFFL, 0xFFFFFFFFL)[rnd.nextInt(4)]
        when (format) {
            PictureFormat.JPEG -> {
                val segs = TestJpegWalker.walk(x).segments.filter { it.total > 2 }
                if (segs.isEmpty()) return x
                val s = segs[rnd.nextInt(segs.size)]
                val w = minOf(v, 0xFFFFL).toInt()
                x[s.at + 2] = (w ushr 8).toByte(); x[s.at + 3] = w.toByte()
            }
            PictureFormat.PNG -> {
                val cs = TestPngWalker.walk(x).chunks
                if (cs.isEmpty()) return x
                val c = cs[rnd.nextInt(cs.size)]
                for (k in 0 until 4) x[c.at + k] = (v ushr (24 - 8 * k)).toByte()
            }
            else -> {
                val cs = TestWebpWalker.walk(x).chunks
                if (cs.isEmpty()) return x
                val c = cs[rnd.nextInt(cs.size)]
                for (k in 0 until 4) x[c.at + 4 + k] = (v ushr (8 * k)).toByte()
            }
        }
        return x
    }
}
