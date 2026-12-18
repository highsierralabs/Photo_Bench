package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T02 M5: the report's kinds are exactly the table's for every fixture, and never hold a planted value. */
class ReportTest {
    @Test
    fun kindsForEveryFixture() {
        val all = Samples.all()
        assertTrue(all.size >= 20)
        for (f in all) {
            val r = Meta.report(ByteSource.of(f.bytes))
            assertTrue("${f.name}: $r", r is MetaResult.Ok)
            val rep = (r as MetaResult.Ok).value
            assertEquals("${f.name}: kinds", f.kinds, rep.kinds)
            assertEquals("${f.name}: orientation", f.orientation, rep.orientation)
            assertEquals("${f.name}: cleanable", true, rep.cleanable)
            assertEquals("${f.name}: blocker", null, rep.blocker)
            assertEquals("${f.name}: colour profile", f.colourProfile, rep.colourProfile)
            assertEquals("${f.name}: kept", if (f.orientation != 1) setOf(MetaKind.ORIENTATION) else emptySet<MetaKind>(), rep.kept)
            val export = strip(f.bytes, StripMode.EXPORT).summary
            assertEquals("${f.name}: metadataBytes is what EXPORT removes", f.bytes.size - export.bytesOut, rep.metadataBytes)
            assertNoPlanted("${f.name}: report", rep.toString())
            assertNoPlanted("${f.name}: summary", export.toString())
        }
    }

    @Test
    fun formatsAndBrokenFiles() {
        assertEquals(MetaResult.Ok(PictureFormat.JPEG), Meta.sniff(ByteSource.of(Samples.baseline)))
        assertEquals(MetaResult.Ok(PictureFormat.PNG), Meta.sniff(ByteSource.of(Samples.pngRgb)))
        assertEquals(MetaResult.Ok(PictureFormat.OTHER), Meta.sniff(ByteSource.of(ByteArray(0))))
        val heif = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + byteArrayOf(0, 0, 0, 0) + "mif1heic".toByteArray()
        assertEquals(MetaResult.Ok(PictureFormat.HEIF), Meta.sniff(ByteSource.of(heif)))
        val h = (Meta.report(ByteSource.of(heif)) as MetaResult.Ok).value
        assertEquals(PictureFormat.HEIF, h.format)
        assertEquals(CleanBlocker.NOT_LOSSLESS, h.blocker)
        val u = Meta.report(ByteSource.of("not a picture".toByteArray()))
        assertTrue(u is MetaResult.Failed && u.failure == MetaFailure.UNRECOGNISED)
        // a truncated file is reported, not cleanable, with what was seen before the cut
        val f = Samples.jpegFixtures().first { it.name == "jpeg-baseline-everything" }.bytes
        val t = (Meta.report(ByteSource.of(f.copyOf(f.size / 2))) as MetaResult.Ok).value
        assertEquals(false, t.cleanable)
        assertEquals(CleanBlocker.TRUNCATED, t.blocker)
        assertTrue(MetaKind.LOCATION in t.kinds)
        assertNoPlanted("truncated report", t.toString())
        val unsupported = Samples.baseline.copyOfRange(0, 2) + Samples.seg(0xF0, ByteArray(2)) + Samples.baseline.copyOfRange(2, Samples.baseline.size)
        assertEquals(CleanBlocker.UNSUPPORTED_FEATURE, (Meta.report(ByteSource.of(unsupported)) as MetaResult.Ok).value.blocker)
    }

    @Test
    fun xmpHintsAndSegmentKinds() {
        fun kindsOf(vararg segs: ByteArray) = (Meta.report(ByteSource.of(Samples.assemble(*segs, Samples.bodyAfterApp0(Samples.baseline)))) as MetaResult.Ok).value.kinds
        fun xmp(body: String) = Samples.seg(0xE1, Samples.a("http://ns.adobe.com/xap/1.0/\u0000$body"))
        assertEquals(setOf(MetaKind.XMP, MetaKind.LOCATION), kindsOf(xmp("exif:GPSLongitude=\"1\"")))
        assertEquals(setOf(MetaKind.XMP, MetaKind.DATES), kindsOf(xmp("xmp:CreateDate=\"1\"")))
        assertEquals(setOf(MetaKind.XMP, MetaKind.AUTHOR), kindsOf(xmp("<dc:creator>")))
        assertEquals(setOf(MetaKind.XMP, MetaKind.SOFTWARE), kindsOf(xmp("xmp:CreatorTool=\"1\"")))
        assertEquals(setOf(MetaKind.XMP, MetaKind.HDR_GAIN_MAP), kindsOf(xmp("hdrgm:Version=\"1\"")))
        assertEquals(setOf(MetaKind.XMP, MetaKind.OTHER_EMBEDDED), kindsOf(xmp("GCamera:MotionPhoto=\"1\"")))
        assertEquals(setOf(MetaKind.COMMENTS), kindsOf(Samples.seg(0xFE, Samples.a("hi"))))
        assertEquals(setOf(MetaKind.OTHER_EMBEDDED), kindsOf(Samples.seg(0xE2, Samples.a("MPF\u0000MM"))))
        assertEquals(setOf(MetaKind.OTHER), kindsOf(Samples.seg(0xEB, Samples.a("JPxxxx"))))
        assertEquals(setOf(MetaKind.OTHER), kindsOf(Samples.seg(0xED, Samples.a("Photoshop 3.0\u00008BIM\u0003í\u0000\u0000\u0000\u0000\u0000\u0002ab"))))
        assertEquals(setOf(MetaKind.OTHER), kindsOf(Samples.seg(0xE5, Samples.a("whatever"))))
    }
}
