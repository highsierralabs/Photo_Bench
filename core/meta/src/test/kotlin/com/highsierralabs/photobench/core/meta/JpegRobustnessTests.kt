package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** T02 M2: every prefix of a JPEG fails cleanly before the primary EOI and strips to the same copy after it. */
class JpegTruncationTest {
    @Test
    fun everyPrefix() {
        val fx = Samples.jpegFixtures()
        Robustness.truncation("baseline", PictureFormat.JPEG, fx.first { it.name == "jpeg-bigendian-exif-o3" }.bytes)
        Robustness.truncation("progressive", PictureFormat.JPEG, Samples.progressive)
        Robustness.truncation("with-trailer", PictureFormat.JPEG, fx.first { it.name == "jpeg-pixel-order" }.bytes)
    }
}

/** T02 M2: seeded mutations never throw; every Ok copy walks cleanly and holds no dropped segment type. */
class JpegFuzzTest {
    @Test
    fun mutations() {
        val fx = Samples.jpegFixtures()
        Robustness.fuzz("baseline-everything", PictureFormat.JPEG, fx.first { it.name == "jpeg-baseline-everything" }.bytes, 3000, 101)
        Robustness.fuzz("progressive-everything", PictureFormat.JPEG, fx.first { it.name == "jpeg-progressive-everything" }.bytes, 3000, 102)
        Robustness.fuzz("bigendian-o3", PictureFormat.JPEG, fx.first { it.name == "jpeg-bigendian-exif-o3" }.bytes, 3000, 103)
    }
}

/** T02 M2: the stated refusals, with nothing written. */
class JpegRefusalTest {
    private val base = Samples.baseline

    private fun failure(b: ByteArray): MetaFailure {
        val s = strip(b)
        val r = s.result
        assertTrue("expected Failed, got $r", r is MetaResult.Failed)
        assertEquals("nothing written", 0, s.bytes.size)
        return (r as MetaResult.Failed).failure
    }

    /** base with seg inserted right after SOI. */
    private fun withSegment(seg: ByteArray) = base.copyOfRange(0, 2) + seg + base.copyOfRange(2, base.size)

    /** base with every SOF0 marker byte replaced by m. */
    private fun withFrame(m: Int): ByteArray {
        val w = com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker.walk(base)
        val sof = w.segments.first { it.marker == 0xC0 }
        return base.copyOf().also { it[sof.at + 1] = m.toByte() }
    }

    @Test
    fun hierarchicalFrames() {
        for (m in listOf(0xC5, 0xC6, 0xC7, 0xCD, 0xCE, 0xCF)) assertEquals("SOF %02X".format(m), MetaFailure.UNSUPPORTED_FEATURE, failure(withFrame(m)))
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(withSegment(Samples.seg(0xDE, ByteArray(6))))) // DHP
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(withSegment(Samples.seg(0xDF, ByteArray(1))))) // EXP
    }

    @Test
    fun jpegLsAndUnknownMarkers() {
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(withFrame(0xF7)))
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(withSegment(Samples.seg(0xF8, ByteArray(4)))))
        for (m in listOf(0x02, 0x4F, 0xBF, 0xC8, 0xF0, 0xFD)) assertEquals("marker %02X".format(m), MetaFailure.UNSUPPORTED_FEATURE, failure(withSegment(Samples.seg(m, ByteArray(4)))))
    }

    @Test
    fun missingAndSecondFrame() {
        val w = com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker.walk(base)
        val sof = w.segments.first { it.marker == 0xC0 }
        val noSof = base.copyOfRange(0, sof.at) + base.copyOfRange(sof.at + sof.total, base.size)
        assertEquals(MetaFailure.MALFORMED, failure(noSof))
        val two = base.copyOfRange(0, sof.at + sof.total) + base.copyOfRange(sof.at, sof.at + sof.total) + base.copyOfRange(sof.at + sof.total, base.size)
        assertEquals(MetaFailure.UNSUPPORTED_FEATURE, failure(two))
    }

    @Test
    fun badLengthsAndMarkers() {
        val shortLen = base.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, 1) + base.copyOfRange(2, base.size)
        assertEquals(MetaFailure.MALFORMED, failure(shortLen))
        val first = com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker.walk(base).segments[1]
        val notMarker = base.copyOfRange(0, first.at + first.total) + byteArrayOf(0x12) + base.copyOfRange(first.at + first.total, base.size)
        assertEquals(MetaFailure.MALFORMED, failure(notMarker))
        val pastEnd = base.copyOfRange(0, 2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x7F, 0x00, 1, 2, 3)
        assertEquals(MetaFailure.TRUNCATED, failure(pastEnd))
        assertEquals(MetaFailure.TRUNCATED, failure(base.copyOf(base.size - 2)))
    }

    @Test
    fun otherFormatsAndHeif() {
        assertEquals(MetaFailure.UNRECOGNISED, failure("GIF89a........".toByteArray()))
        val heif = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + byteArrayOf(0, 0, 0, 0) + "mif1heic".toByteArray()
        assertEquals(MetaFailure.NOT_LOSSLESS, failure(heif))
        val rep = Meta.report(ByteSource.of(heif)) as MetaResult.Ok
        assertEquals(false, rep.value.cleanable)
        assertEquals(com.highsierralabs.photobench.core.model.CleanBlocker.NOT_LOSSLESS, rep.value.blocker)
        assertTrue(Meta.report(ByteSource.of("GIF89a".toByteArray())) is MetaResult.Failed)
    }
}

/** T02 M2 and §4: a source whose second stream differs gives SOURCE_CHANGED; an IOException gives IO; nothing escapes. */
class SourceChangedTest {
    private val f = Samples.jpegFixtures().first { it.name == "jpeg-baseline-everything" }.bytes

    private fun twoFaced(second: ByteArray): ByteSource {
        var n = 0
        return ByteSource { ByteArrayInputStream(if (n++ == 0) f else second) }
    }

    @Test
    fun differentSecondStream() {
        for (second in listOf(f.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }, f.copyOf(f.size / 2), ByteArray(0))) {
            val r = Meta.strip(twoFaced(second), ByteArrayOutputStream(), StripMode.EXPORT)
            assertTrue("got $r", r is MetaResult.Failed && r.failure == MetaFailure.SOURCE_CHANGED)
        }
        // A change only in the trailing data (outside what the plan depends on) still strips to the same copy.
        val tail = f.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val r = Meta.strip(twoFaced(tail), ByteArrayOutputStream(), StripMode.EXPORT)
        assertTrue("got $r", r is MetaResult.Ok)
    }

    @Test
    fun ioFailures() {
        val failing = ByteSource {
            object : InputStream() {
                var n = 0
                override fun read(): Int = if (n++ < 100) f[n - 1].toInt() and 0xFF else throw IOException("disk gone")
                override fun read(b: ByteArray, off: Int, len: Int): Int { if (n >= 100) throw IOException("disk gone"); b[off] = f[n++]; return 1 }
            }
        }
        val r = Meta.strip(failing, ByteArrayOutputStream(), StripMode.EXPORT)
        assertTrue("got $r", r is MetaResult.Failed && r.failure == MetaFailure.IO)
        assertTrue(Meta.report(failing) is MetaResult.Failed)
        val cannotOpen = ByteSource { throw IOException("no such file") }
        assertTrue(Meta.sniff(cannotOpen).let { it is MetaResult.Failed && it.failure == MetaFailure.IO })
        val badOut = object : java.io.OutputStream() { override fun write(b: Int) = throw IOException("full") }
        val w = Meta.strip(ByteSource.of(f), badOut, StripMode.EXPORT)
        assertTrue("got $w", w is MetaResult.Failed && w.failure == MetaFailure.IO)
    }
}
