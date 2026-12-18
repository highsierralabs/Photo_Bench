package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestTiff
import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.StripPolicy
import com.highsierralabs.photobench.core.model.StripResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.random.Random

/**
 * T02 M6: a 400 MB JPEG produced on the fly strips through the module's 256 MB test heap (CCR-2.3) in bounded time, so
 * a design that buffered the file would fail.
 */
class StreamingTest {
    private class Synthetic(private val head: ByteArray, private val block: ByteArray, private val blocks: Int, private val tail: ByteArray) : InputStream() {
        val size: Long = head.size + block.size.toLong() * blocks + tail.size
        private var pos = 0L
        override fun read(): Int {
            val b = ByteArray(1)
            return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= size) return -1
            val bodyEnd = head.size + block.size.toLong() * blocks
            val n: Int
            when {
                pos < head.size -> { n = minOf(len, head.size - pos.toInt()); System.arraycopy(head, pos.toInt(), b, off, n) }
                pos < bodyEnd -> { val i = ((pos - head.size) % block.size).toInt(); n = minOf(len, block.size - i); System.arraycopy(block, i, b, off, n) }
                else -> { val i = (pos - bodyEnd).toInt(); n = minOf(len, tail.size - i); System.arraycopy(tail, i, b, off, n) }
            }
            pos += n
            return n
        }
    }

    private class Counting : OutputStream() {
        var n = 0L
        override fun write(b: Int) { n++ }
        override fun write(b: ByteArray, off: Int, len: Int) { n += len }
    }

    @Test
    fun fourHundredMegabytes() {
        val s = Samples
        val exif = s.exifSegment(TestTiff.full(false, 1))
        val xmp = s.seg(0xE1, s.a("http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta/>"))
        val dqt = s.seg(0xDB, ByteArray(65) { if (it == 0) 0 else 1 })
        val sof = s.seg(0xC0, byteArrayOf(8, 0x17, 0xE8.toByte(), 0x1F, 0xE0.toByte(), 3, 1, 0x22, 0, 2, 0x11, 0, 3, 0x11, 0))
        val dht = s.seg(0xC4, byteArrayOf(0, 0, 1) + ByteArray(14) + byteArrayOf(0))
        val sos = s.seg(0xDA, byteArrayOf(3, 1, 0, 2, 0, 3, 0, 0, 0x3F, 0))
        val head = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + exif + xmp + dqt + sof + dht + sos
        val rnd = Random(42)
        val block = ByteArray(1 shl 16)
        var i = 0
        var rst = 0
        while (i < block.size) {
            if (i % 4096 == 4000 && i + 2 <= block.size) { block[i++] = 0xFF.toByte(); block[i++] = (0xD0 + (rst++ % 8)).toByte(); continue }
            val v = rnd.nextInt(256)
            if (v == 0xFF) { if (i + 2 <= block.size) { block[i++] = 0xFF.toByte(); block[i++] = 0 } else block[i++] = 0x12 } else block[i++] = v.toByte()
        }
        val trailer = Random(43).nextBytes(1 shl 20)
        val tail = byteArrayOf(0xFF.toByte(), 0xD9.toByte()) + trailer
        val blocks = 6100
        val size = Synthetic(head, block, blocks, tail).size
        assertTrue(size > 400_000_000L)
        val out = Counting()
        val t0 = System.nanoTime()
        val r = Meta.strip({ Synthetic(head, block, blocks, tail) }, out, StripMode.EXPORT)
        val secs = (System.nanoTime() - t0) / 1e9
        assertTrue("got $r", r is MetaResult.Ok)
        val sum = (r as MetaResult.Ok).value
        assertEquals(size - trailer.size - exif.size - xmp.size, out.n)
        assertEquals(out.n, sum.bytesOut)
        assertEquals(size, sum.bytesIn)
        println("StreamingTest: ${size / 1_000_000} MB in %.2f s, max heap %d MB".format(secs, Runtime.getRuntime().maxMemory() / (1 shl 20)))
        assertTrue("took $secs s", secs < 10)
        assertTrue("the test heap is bounded", Runtime.getRuntime().maxMemory() <= 300L shl 20)
    }
}

/** T02 M6: for 500 seeded fixtures of all three formats, EXPORT never writes more than it reads, and the copy walks cleanly. */
class ExportModeTest {
    @Test
    fun neverLonger() {
        val bases = Samples.all()
        val rnd = Random(7)
        repeat(500) { n ->
            val f = bases[rnd.nextInt(bases.size)]
            val b = decorate(f.bytes, rnd)
            val s = strip(b, StripMode.EXPORT)
            assertTrue("fixture $n (${f.name}): ${s.result}", s.result is MetaResult.Ok)
            assertTrue("fixture $n (${f.name}): ${s.bytes.size} > ${b.size}", s.bytes.size <= b.size)
            val format = (s.result as MetaResult.Ok).value.format
            assertEquals("fixture $n (${f.name})", null, Robustness.cleanWalk(format, s.bytes))
        }
    }

    /** Adds random metadata the stripper must drop: APPn segments and COM, ancillary PNG chunks, unknown WebP chunks. */
    private fun decorate(b: ByteArray, rnd: Random): ByteArray {
        val k = rnd.nextInt(4)
        return when (com.highsierralabs.photobench.core.model.PictureFormat.sniff(b.copyOf(32))) {
            PictureFormat.JPEG -> {
                var x = b
                repeat(k) {
                    val m = listOf(0xE3, 0xE4, 0xE7, 0xEC, 0xEF, 0xFE)[rnd.nextInt(6)]
                    x = x.copyOfRange(0, 2) + Samples.seg(m, rnd.nextBytes(rnd.nextInt(1, 3000))) + x.copyOfRange(2, x.size)
                }
                if (rnd.nextBoolean()) x += rnd.nextBytes(rnd.nextInt(1, 500))
                x
            }
            PictureFormat.PNG -> {
                var x = b
                repeat(k) { x = Samples.insertBeforeIdat(x, Samples.chunk(listOf("tEXt", "prVt", "zzZz", "tIME")[rnd.nextInt(4)], rnd.nextBytes(rnd.nextInt(1, 2000)))) }
                x
            }
            else -> {
                val extra = (0 until k).fold(ByteArray(0)) { acc, _ -> acc + Samples.webpChunk("Q" + rnd.nextInt(100, 999), rnd.nextBytes(rnd.nextInt(1, 999))) }
                val body = b.copyOfRange(12, 8 + com.highsierralabs.photobench.core.meta.testkit.TestWebpWalker.walk(b).riffSize.toInt()) + extra
                Samples.a("RIFF") + Samples.le32(body.size + 4) + Samples.a("WEBP") + body
            }
        }
    }
}

/** T02 M6: the seam T04 calls, file to file. Files go only under this module's build folder. */
class FileStripperTest {
    private val dir: File = File(FileStripperTest::class.java.protectionDomain.codeSource.location.toURI())
        .let { generateSequence(it) { f -> f.parentFile }.first { f -> f.name == "classes" }.parentFile }
        .resolve("tmp/t02-filestripper").apply { mkdirs() }

    private fun file(name: String, b: ByteArray? = null) = File(dir, name).apply { delete(); if (b != null) writeBytes(b) }

    @Test
    fun matchesMetaStrip() {
        for (name in listOf("jpeg-baseline-everything", "jpeg-no-jfif-o6", "png-rgb-everything", "png-exif-o6", "webp-extended-everything", "webp-exif-o6")) {
            val b = Samples.fixtureNamed(name)
            for (policy in StripPolicy.entries) {
                val input = file("$name.in", b)
                val output = file("$name.$policy.out")
                val r = FileStripper.strip(input, output, policy)
                val m = strip(b, if (policy == StripPolicy.CLEAN_COPY) StripMode.CLEAN else StripMode.EXPORT)
                assertTrue("$name/$policy: $r", r is StripResult.Stripped)
                r as StripResult.Stripped
                assertTrue("$name/$policy: same bytes", sameBytes(m.bytes, output.readBytes()))
                assertEquals(m.summary.format, r.format)
                assertEquals(m.summary.removed, r.removed)
                assertEquals(m.summary.orientationKept, r.keptOrientation)
                assertEquals(m.summary.bytesOut, r.bytesOut)
                assertEquals(output.length(), r.bytesOut)
                if (policy == StripPolicy.EXPORT) assertTrue(r.bytesOut <= input.length())
                input.delete(); output.delete()
            }
        }
    }

    @Test
    fun refusals() {
        val b = Samples.fixtureNamed("jpeg-baseline-everything")
        val truncated = file("t.in", b.copyOf(b.size / 2))
        val out = file("t.out", byteArrayOf(1, 2, 3)) // an existing output is removed too
        val r = FileStripper.strip(truncated, out, StripPolicy.CLEAN_COPY)
        assertTrue("$r", r is StripResult.Refused && r.blocker == CleanBlocker.TRUNCATED)
        assertFalse("no output left", out.exists())

        val other = file("o.in", "GIF89a and more".toByteArray())
        val r2 = FileStripper.strip(other, file("o.out"), StripPolicy.EXPORT)
        assertTrue("$r2", r2 is StripResult.Refused && r2.blocker == CleanBlocker.NOT_LOSSLESS)
        assertFalse(File(dir, "o.out").exists())

        var n = 0
        val changing = ByteSource { ByteArrayInputStream(if (n++ == 0) b else b.copyOf(b.size - 5000)) }
        val out3 = file("c.out")
        val r3 = FileStripper.stripFrom(changing, out3, StripPolicy.EXPORT)
        assertTrue("$r3", r3 is StripResult.Refused && r3.blocker == CleanBlocker.MALFORMED && r3.detail.startsWith("source changed"))
        assertFalse("partial output removed", out3.exists())

        val same = file("s.in", b)
        val r4 = FileStripper.strip(same, same, StripPolicy.EXPORT)
        assertTrue("$r4", r4 is StripResult.Refused)
        assertTrue("input untouched", sameBytes(b, same.readBytes()))

        val missing = FileStripper.strip(File(dir, "absent.in"), file("m.out"), StripPolicy.EXPORT)
        assertTrue("$missing", missing is StripResult.Refused && missing.blocker == CleanBlocker.MALFORMED && missing.detail.startsWith("io:"))
        listOf("t.in", "o.in", "s.in").forEach { File(dir, it).delete() }
    }
}
