package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestTiff
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1 fixes (M8): the details behind CAMERA and XMP that the clean screen's summary needs (the stranger's report 1.9: "camera
 * model and settings" for a file with only maker and model, "extra description data (XMP)" for an empty rdf:RDF packet).
 */
class DetailedReportTest {
    private val b = TestTiff.Builder(be = true)

    private fun jpegWith(vararg segments: ByteArray): ByteArray = Samples.assemble(*segments, Samples.bodyAfterApp0(Samples.baseline))

    private fun detailed(bytes: ByteArray): DetailedReport = (Meta.detailedReport(ByteSource.of(bytes)) as MetaResult.Ok).value

    private fun exif(ifd0: List<TestTiff.Entry>, exif: List<TestTiff.Entry> = emptyList()) =
        Samples.exifSegment(b.build(ifd0.toMutableList(), exif, emptyList(), null))

    private fun xmpSegment(packet: String) = Samples.seg(0xE1, Samples.a(Jpeg.XMP_ID + "\u0000") + packet.toByteArray(Charsets.UTF_8))

    /** The stranger's sample's packet, rebuilt: an x:xmpmeta holding an empty rdf:RDF. */
    private val strangerPacket = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF/></x:xmpmeta>"

    @Test
    fun makerAndModelAloneAreTheModelNotTheSettings() {
        val d = detailed(jpegWith(exif(listOf(b.ascii(0x010F, "x-make"), b.ascii(0x0110, "x-model"), b.short(0x0112, 6), b.ascii(0x0132, "2001:02:03 04:05:06")))))
        assertTrue("CAMERA", MetaKind.CAMERA in d.report.kinds)
        assertEquals("details", setOf(KindDetail.CAMERA_MODEL), d.details)
    }

    @Test
    fun eachCameraDetail() {
        val settings = detailed(jpegWith(exif(listOf(b.ascii(0x0131, "x-sw")), listOf(b.rationals(0x829A, 1, 250), b.short(0x8827, 640)))))
        assertEquals("settings only", setOf(KindDetail.CAMERA_SETTINGS), settings.details)
        assertTrue("settings are CAMERA", MetaKind.CAMERA in settings.report.kinds)
        val serial = detailed(jpegWith(exif(listOf(b.ascii(0x0131, "x-sw")), listOf(b.ascii(0xA431, "x-serial"), b.ascii(0xA420, "x-id")))))
        assertEquals("serial only", setOf(KindDetail.CAMERA_SERIAL), serial.details)
        val note = detailed(jpegWith(exif(listOf(b.ascii(0x0110, "x-model")), listOf(TestTiff.Entry(0x927C, 7, 8, ByteArray(8))))))
        assertTrue("maker note", KindDetail.MAKER_NOTES in note.details)
        assertFalse("a maker note and a model are not settings", KindDetail.CAMERA_SETTINGS in note.details)
        val lens = detailed(jpegWith(exif(listOf(b.ascii(0x0131, "x-sw")), listOf(b.ascii(0xA434, "x-lens")))))
        assertEquals("a lens model is the model", setOf(KindDetail.CAMERA_MODEL), lens.details)
        val none = detailed(jpegWith(exif(listOf(b.ascii(0x0131, "x-sw"), b.ascii(0x0132, "2001:02:03 04:05:06")))))
        assertFalse("no CAMERA", MetaKind.CAMERA in none.report.kinds)
        assertTrue("no camera details without CAMERA", none.details.isEmpty())
        val png = detailed(Samples.splicePng(Samples.pngRgb, listOf(Samples.text("Source", "x-device"))))
        assertEquals("PNG Source names the device", setOf(KindDetail.CAMERA_MODEL), png.details)
    }

    @Test
    fun anEmptyXmpPacketIsXmpWithoutContent() {
        val empties = listOf(
            strangerPacket,
            "<?xpacket begin=\"﻿\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"Tool 1.0\">\n" +
                " <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n  <rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"/>\n" +
                " </rdf:RDF>\n</x:xmpmeta>\n" + " ".repeat(200) + "\n<?xpacket end=\"w\"?>",
            "<rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'><rdf:Description about=''></rdf:Description></rdf:RDF>",
            "<!-- nothing --><x:xmpmeta xmlns:x=\"adobe:ns:meta/\"></x:xmpmeta>\u0000\u0000",
        )
        for ((i, p) in empties.withIndex()) {
            val d = detailed(jpegWith(xmpSegment(p)))
            assertTrue("case $i: XMP", MetaKind.XMP in d.report.kinds)
            assertFalse("case $i: empty", KindDetail.XMP_CONTENT in d.details)
        }
        val full = listOf(
            ViewerFixtures.xmpPacket(),
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><rdf:Description rdf:about=\"\" xmp:CreatorTool=\"x-tool\"/></rdf:RDF></x:xmpmeta>",
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><rdf:Description rdf:about=\"\"><dc:title>x</dc:title></rdf:Description></rdf:RDF></x:xmpmeta>",
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF>text</rdf:RDF></x:xmpmeta>",
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><![CDATA[x]]></rdf:RDF></x:xmpmeta>",
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><rdf:Description rdf:about=\"\" xmlns:a=\"u\" a:b=\"c",  // cut inside a tag
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF rdf:about=\"x\"/></x:xmpmeta>",
            "not xml at all",
        )
        for ((i, p) in full.withIndex()) {
            val d = detailed(jpegWith(xmpSegment(p)))
            assertTrue("full case $i: XMP_CONTENT", KindDetail.XMP_CONTENT in d.details)
        }
        // One empty and one full packet: content.
        assertTrue("mixed", KindDetail.XMP_CONTENT in detailed(jpegWith(xmpSegment(strangerPacket), xmpSegment(full[1]))).details)
        // PNG iTXt and WebP "XMP " chunks are scanned the same way.
        fun itxt(p: String) = Samples.chunk("iTXt", Samples.a("XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000") + p.toByteArray(Charsets.UTF_8))
        assertFalse("png empty", KindDetail.XMP_CONTENT in detailed(Samples.splicePng(Samples.pngRgb, listOf(itxt(strangerPacket)))).details)
        assertTrue("png full", KindDetail.XMP_CONTENT in detailed(Samples.splicePng(Samples.pngRgb, listOf(itxt(full[1])))).details)
        fun webp(p: String) = Samples.riff(Samples.vp8x(0x04, 40, 30), L.webpImage, Samples.webpChunk("XMP ", p.toByteArray(Charsets.UTF_8)))
        assertFalse("webp empty", KindDetail.XMP_CONTENT in detailed(webp(strangerPacket)).details)
        assertTrue("webp full", KindDetail.XMP_CONTENT in detailed(webp(full[1])).details)
        // The viewer lists the empty packet as it is (the clean screen decides how to word it).
        val l = L.list(jpegWith(xmpSegment(strangerPacket)), PictureFormat.JPEG)
        assertEquals("one XMP field", 1, l.fieldsIn(MetaGroup.XMP).size)
        assertEquals("the packet's markup is shown", strangerPacket, L.value(l, "XMP"))
    }

    @Test
    fun theDetailedReportIsTheReportForEveryFixture() {
        for (f in Samples.all()) {
            val r = Meta.report(ByteSource.of(f.bytes))
            val d = Meta.detailedReport(ByteSource.of(f.bytes))
            assertTrue("$f: both Ok", r is MetaResult.Ok && d is MetaResult.Ok)
            val report = (r as MetaResult.Ok).value
            val detail = (d as MetaResult.Ok).value
            assertEquals("$f: same report", report, detail.report)
            val camera = setOf(KindDetail.CAMERA_MODEL, KindDetail.CAMERA_SETTINGS, KindDetail.CAMERA_SERIAL, KindDetail.MAKER_NOTES)
            assertEquals("$f: CAMERA comes with a camera detail", MetaKind.CAMERA in report.kinds, detail.details.any { it in camera })
            if (KindDetail.XMP_CONTENT in detail.details) assertTrue("$f: XMP_CONTENT only with XMP", MetaKind.XMP in report.kinds)
            if (MetaKind.XMP in report.kinds) assertTrue("$f: the fixtures' XMP packets hold properties", KindDetail.XMP_CONTENT in detail.details)
        }
        for ((name, file) in L.viewerFiles()) {
            val d = detailed(file.bytes)
            assertTrue("$name: model, settings, serial, maker note, XMP content",
                d.details.containsAll(setOf(KindDetail.CAMERA_MODEL, KindDetail.CAMERA_SETTINGS, KindDetail.CAMERA_SERIAL, KindDetail.MAKER_NOTES, KindDetail.XMP_CONTENT)))
            assertFalse("$name: no value in toString", d.toString().contains("PB-VIEW-"))
        }
    }

    @Test
    fun unrecognisedAndHeifAreAsBefore() {
        val heif = byteArrayOf(0, 0, 0, 24) + Samples.a("ftypheic") + byteArrayOf(0, 0, 0, 0) + Samples.a("mif1heic")
        val d = detailed(heif)
        assertEquals("HEIF report", (Meta.report(ByteSource.of(heif)) as MetaResult.Ok).value, d.report)
        assertTrue("no details", d.details.isEmpty())
        assertTrue("other", Meta.detailedReport(ByteSource.of(Samples.a("hello world, not a picture"))) is MetaResult.Failed)
    }
}
