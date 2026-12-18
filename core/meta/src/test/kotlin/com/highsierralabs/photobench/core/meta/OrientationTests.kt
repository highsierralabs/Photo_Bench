package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker
import com.highsierralabs.photobench.core.meta.testkit.TestPngWalker
import com.highsierralabs.photobench.core.meta.testkit.TestTiff
import com.highsierralabs.photobench.core.meta.testkit.TestWebpWalker
import com.highsierralabs.photobench.core.model.MetaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** T02 M3: the bounded TIFF reader. */
class TiffReaderTest {
    private fun read(t: ByteArray) = Tiff.read(t, 0, t.size)

    @Test
    fun bothByteOrdersAndEachTagGroup() {
        for (be in listOf(true, false)) {
            val info = read(TestTiff.full(be, 6))!!
            assertEquals(6, info.orientation)
            assertEquals(Samples.FULL_TIFF_KINDS + MetaKind.ORIENTATION, info.kinds)
        }
        val b = TestTiff.Builder(true)
        fun only(vararg e: TestTiff.Entry) = read(b.build(e.toMutableList(), emptyList(), emptyList(), null))!!.kinds
        assertEquals(setOf(MetaKind.CAMERA), only(b.ascii(0x010F, "x")))
        assertEquals(setOf(MetaKind.SOFTWARE), only(b.ascii(0x0131, "x")))
        assertEquals(setOf(MetaKind.DATES), only(b.ascii(0x0132, "x")))
        assertEquals(setOf(MetaKind.AUTHOR), only(b.ascii(0x013B, "x")))
        assertEquals(setOf(MetaKind.COMMENTS), only(b.ascii(0x010E, "x")))
        assertEquals(setOf(MetaKind.OTHER), only(b.short(0x0128, 2))) // ResolutionUnit
        val exifOnly = b.build(mutableListOf(), listOf(b.rationals(0x829A, 1, 100)), emptyList(), null)
        assertEquals(setOf(MetaKind.CAMERA), read(exifOnly)!!.kinds)
        val gpsOnly = b.build(mutableListOf(), emptyList(), listOf(b.ascii(0x0001, "N")), null)
        assertEquals(setOf(MetaKind.LOCATION), read(gpsOnly)!!.kinds)
        val thumbOnly = b.build(mutableListOf(b.short(0x0112, 1)), emptyList(), emptyList(), ByteArray(10))
        assertEquals(setOf(MetaKind.THUMBNAIL), read(thumbOnly)!!.kinds)
    }

    @Test
    fun orientationValues() {
        for (be in listOf(true, false)) {
            for (v in 1..8) assertEquals(v, read(TestTiff.orientationOnly(be, v))!!.orientation)
            for (v in listOf(0, 9, 255, 0xFFFF)) {
                val i = read(TestTiff.orientationOnly(be, v))!!
                assertEquals("value $v", 1, i.orientation)
                assertEquals(setOf(MetaKind.OTHER), i.kinds)
            }
        }
        val b = TestTiff.Builder(false)
        assertEquals(1, read(b.build(mutableListOf(b.ascii(0x010F, "x")), emptyList(), emptyList(), null))!!.orientation)
    }

    @Test
    fun hostileBlocks() {
        val t = TestTiff.orientationOnly(true, 6)
        // IFD0 offset past the end; a bad header; too short
        assertNull(read(t.copyOf().also { it[7] = 0x7F }))
        assertNull(read(t.copyOf().also { it[0] = 0x41 }))
        assertNull(read(t.copyOf().also { it[3] = 0x2B }))
        assertNull(read(t.copyOf(6)))
        // an entry count of 0x7FFF runs past the block
        assertNull(read(t.copyOf().also { it[8] = 0x7F; it[9] = 0xFF.toByte() }))
        // a cyclic next-IFD pointer (IFD0 -> IFD0) and an Exif IFD pointing at itself: read once, no loop
        val b = TestTiff.Builder(true)
        val cyc = b.build(mutableListOf(b.short(0x0112, 3)), emptyList(), emptyList(), null).also { it[it.size - 1] = 8 }
        assertEquals(3, read(cyc)!!.orientation)
        val self = b.build(mutableListOf(b.short(0x0112, 3), b.long(0x8769, 8)), emptyList(), emptyList(), null)
        assertEquals(3, read(self)!!.orientation)
        // a count of 0x7FFFFFFF on a value: harmless, the value is never read
        val huge = TestTiff.orientationOnly(true, 6).also { it[14] = 0x7F; it[15] = 0xFF.toByte(); it[16] = 0xFF.toByte(); it[17] = 0xFF.toByte() }
        assertEquals(6, read(huge)!!.orientation)
        // a sub-IFD offset past the end is skipped, IFD0 still read
        val far = b.build(mutableListOf(b.short(0x0112, 5), b.long(0x8825, 0x7FFFFFF0)), emptyList(), emptyList(), null)
        assertEquals(5, read(far)!!.orientation)
    }
}

/** T02 M3: Meta.orientation for every value in each format and both byte orders. */
class OrientationTest {
    @Test
    fun allValuesAllFormats() {
        val img = Samples.webpChunk("VP8L", Samples.vp8l(40, 30, 7))
        for (v in 1..8) for (be in listOf(true, false)) {
            val tiff = TestTiff.orientationOnly(be, v)
            val files = mapOf(
                "jpeg" to Samples.orientedJpeg(v, be),
                "png" to Samples.splicePng(Samples.pngRgb, listOf(Samples.exifChunk(tiff))),
                "webp" to Samples.riff(Samples.vp8x(0x08, 40, 30), img, Samples.webpExif(tiff, false)),
                "webp-prefixed" to Samples.riff(Samples.vp8x(0x08, 40, 30), img, Samples.webpExif(tiff, true)),
            )
            for ((k, b) in files) assertEquals("$k o$v be=$be", MetaResult.Ok(v), Meta.orientation(ByteSource.of(b)))
        }
        assertEquals(MetaResult.Ok(1), Meta.orientation(ByteSource.of(Samples.baseline)))
        assertEquals(MetaResult.Ok(1), Meta.orientation(ByteSource.of(Samples.pngRgb)))
    }

    @Test
    fun unreadableExif() {
        val bad = Samples.assemble(Samples.exifSegment(byteArrayOf(0x41, 0x41, 0, 42, 0, 0, 0, 8)), Samples.bodyAfterApp0(Samples.baseline))
        val o = Meta.orientation(ByteSource.of(bad))
        assertTrue("$o", o is MetaResult.Failed && o.failure == MetaFailure.MALFORMED)
        val clean = strip(bad, StripMode.CLEAN)
        assertTrue("${clean.result}", clean.result is MetaResult.Failed && (clean.result as MetaResult.Failed).failure == MetaFailure.MALFORMED)
        assertEquals(0, clean.bytes.size)
        // EXPORT simply drops it.
        assertTrue(strip(bad, StripMode.EXPORT).result is MetaResult.Ok)
        val rep = (Meta.report(ByteSource.of(bad)) as MetaResult.Ok).value
        assertEquals(false, rep.cleanable)
    }

    @Test
    fun firstExifBlockWins() {
        val two = Samples.assemble(Samples.exifSegment(TestTiff.orientationOnly(true, 6)), Samples.exifSegment(TestTiff.orientationOnly(true, 3)), Samples.bodyAfterApp0(Samples.baseline))
        assertEquals(MetaResult.Ok(6), Meta.orientation(ByteSource.of(two)))
    }
}

/** T02 M3: CLEAN keeps orientation 2..8 as exactly the planned minimal block; 1, absent and EXPORT add none. */
class OrientationBlockTest {
    private val tiff6 = byteArrayOf(0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08, 0x00, 0x01, 0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, 0x06, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    @Test
    fun jpeg() {
        val f = Samples.jpegFixtures().first { it.name == "jpeg-baseline-everything" }.bytes
        // put an orientation-6 EXIF in front of the everything fixture's own segments
        val src = Samples.assemble(Samples.exifSegment(TestTiff.full(false, 6)), f.copyOfRange(2, f.size))
        val s = strip(src, StripMode.CLEAN)
        assertEquals(6, s.summary.orientationKept)
        assertTrue(MetaKind.ORIENTATION !in s.summary.removed)
        val w = TestJpegWalker.walk(s.bytes)
        val app1 = w.segments.filter { it.marker == 0xE1 }
        assertEquals(1, app1.size)
        assertEquals(36, app1[0].total)
        assertEquals("right after JFIF", "APP0:JFIF", w.segments[w.segments.indexOf(app1[0]) - 1].label)
        assertTrue(sameBytes(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x00, 0x22, 0x45, 0x78, 0x69, 0x66, 0x00, 0x00) + tiff6, s.bytes.copyOfRange(app1[0].at, app1[0].at + 36)))
        val tags = TestTiff.ifd0(app1[0].payload.copyOfRange(6, app1[0].payload.size))!!
        assertEquals(1, tags.size)
        assertEquals(0x0112, tags[0][0])
        assertEquals(6, tags[0][3])
        // pixels as decoded by ImageIO are the original's
        System.setProperty("java.awt.headless", "true")
        val a = ImageIO.read(ByteArrayInputStream(src)); val b = ImageIO.read(ByteArrayInputStream(s.bytes))
        assertTrue(a.getRGB(0, 0, a.width, a.height, null, 0, a.width).contentEquals(b.getRGB(0, 0, b.width, b.height, null, 0, b.width)))
        // no JFIF: right after SOI
        val noJfif = strip(Samples.fixtureNamed("jpeg-no-jfif-o6"), StripMode.CLEAN).bytes
        assertEquals("APP1:Exif", TestJpegWalker.walk(noJfif).segments[1].label)
        // EXPORT never adds one; orientation 1 or absent gives none
        assertEquals(0, TestJpegWalker.walk(strip(src, StripMode.EXPORT).bytes).segments.count { it.marker == 0xE1 })
        for (o in listOf(Samples.orientedJpeg(1, true), Samples.baseline)) {
            val c = strip(o, StripMode.CLEAN)
            assertNull(c.summary.orientationKept)
            assertEquals(0, TestJpegWalker.walk(c.bytes).segments.count { it.marker == 0xE1 })
        }
    }

    @Test
    fun png() {
        val src = Samples.splicePng(Samples.pngRgb, listOf(Samples.text("Comment", "x")), after = listOf(Samples.exifChunk(TestTiff.full(true, 6))))
        val s = strip(src, StripMode.CLEAN)
        assertEquals(6, s.summary.orientationKept)
        val w = TestPngWalker.walk(s.bytes)
        assertTrue(w.ok)
        assertEquals("eXIf", w.types[1])
        val ex = w.chunks[1]
        assertTrue(sameBytes(tiff6, ex.data))
        assertTrue(ex.crcOk)
        assertTrue(sameBytes(byteArrayOf(0, 0, 0, 0x1A, 0x65, 0x58, 0x49, 0x66), s.bytes.copyOfRange(ex.at, ex.at + 8)))
        assertEquals(0, TestPngWalker.walk(strip(src, StripMode.EXPORT).bytes).types.count { it == "eXIf" })
        assertNull(strip(Samples.fixtureNamed("png-exif-o1"), StripMode.CLEAN).summary.orientationKept)
    }

    @Test
    fun webp() {
        val img = Samples.webpChunk("VP8L", Samples.vp8l(40, 30, 7))
        val src = Samples.riff(Samples.vp8x(0x20 or 0x08 or 0x04, 40, 30), Samples.webpChunk("ICCP", Samples.icc), img, Samples.webpExif(TestTiff.full(false, 6), true), Samples.webpXmp())
        val s = strip(src, StripMode.CLEAN)
        assertEquals(6, s.summary.orientationKept)
        val w = TestWebpWalker.walk(s.bytes)
        assertTrue(w.ok)
        assertEquals(listOf("VP8X", "ICCP", "VP8L", "EXIF"), w.fourccs)
        assertTrue(sameBytes(tiff6, w.chunks[3].payload))
        assertEquals("flags: ICC and EXIF", 0x20 or 0x08, w.chunks[0].payload[0].toInt())
        assertEquals(s.bytes.size - 8L, w.riffSize)
        val e = TestWebpWalker.walk(strip(src, StripMode.EXPORT).bytes)
        assertEquals(listOf("VP8X", "ICCP", "VP8L"), e.fourccs)
        assertEquals(0x20, e.chunks[0].payload[0].toInt())
        // a simple WebP has no place for EXIF: never one
        assertNull(strip(Samples.riff(img), StripMode.CLEAN).summary.orientationKept)
    }
}
