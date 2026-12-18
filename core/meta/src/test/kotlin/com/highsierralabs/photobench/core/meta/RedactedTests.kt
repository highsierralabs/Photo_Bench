package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestJpegWalker
import com.highsierralabs.photobench.core.meta.testkit.TestTiff
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * (M9) What MediaProvider does to the bytes it serves an app without ACCESS_MEDIA_LOCATION, as an investigator saw it on the
 * API 36 emulator (Photo Picker and a shared MediaStore URI alike; the length unchanged): every GPS IFD entry keeps its tag,
 * type, count and offset while its value bytes become zero; an XMP packet it cannot parse becomes NULs from end to end;
 * otherwise each `exif:GPS*` element (start tag, content and end tag) becomes NULs. [Redact] does the same to a fixture.
 */
internal object Redact {
    private fun u16(b: ByteArray, i: Int, le: Boolean): Int =
        if (le) (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) else ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun u32(b: ByteArray, i: Int, le: Boolean): Int =
        if (le) u16(b, i, true) or (u16(b, i + 2, true) shl 16) else (u16(b, i, false) shl 16) or u16(b, i + 2, false)

    private fun typeSize(t: Int): Int = when (t) {
        1, 2, 6, 7 -> 1
        3, 8 -> 2
        4, 9, 11, 13 -> 4
        5, 10, 12 -> 8
        else -> 0
    }

    private fun app1(b: ByteArray, ident: String): TestJpegWalker.Seg =
        TestJpegWalker.walk(b).segments.first { it.marker == 0xE1 && it.ident == ident }

    /** A copy of the JPEG [src] with every GPS IFD entry's value bytes zeroed, inline or at its offset. */
    fun gps(src: ByteArray): ByteArray {
        val b = src.copyOf()
        val t = app1(b, "Exif").at + 4 + 6
        val le = b[t] == 'I'.code.toByte()
        val ifd0 = t + u32(b, t + 4, le)
        var gpsAt = -1
        for (i in 0 until u16(b, ifd0, le)) {
            val e = ifd0 + 2 + 12 * i
            if (u16(b, e, le) == 0x8825) gpsAt = t + u32(b, e + 8, le)
        }
        require(gpsAt > t) { "no GPS IFD" }
        for (i in 0 until u16(b, gpsAt, le)) {
            val e = gpsAt + 2 + 12 * i
            val size = typeSize(u16(b, e + 2, le)) * u32(b, e + 4, le)
            val at = if (size <= 4) e + 8 else t + u32(b, e + 8, le)
            for (k in 0 until size) b[at + k] = 0
        }
        return b
    }

    private fun xmpRange(b: ByteArray): IntRange {
        val s = app1(b, Jpeg.XMP_ID)
        return (s.at + 4 + Jpeg.XMP_ID.length + 1) until (s.at + s.total)
    }

    /** A copy of [src] with its XMP packet NULs from end to end (the segment's header and identifier kept). */
    fun xmpAll(src: ByteArray): ByteArray {
        val b = src.copyOf()
        for (i in xmpRange(b)) b[i] = 0
        return b
    }

    private val GPS_ELEMENT = Regex("<(exif:GPS\\w+)>.*?</\\1>")

    /** A copy of [src] with each `exif:GPS*` element of its XMP packet, tags and content, NULs; attributes untouched. */
    fun xmpGpsElements(src: ByteArray): ByteArray {
        val b = src.copyOf()
        val r = xmpRange(b)
        val text = String(b, r.first, r.last - r.first + 1, Charsets.ISO_8859_1)
        var n = 0
        for (m in GPS_ELEMENT.findAll(text)) {
            for (i in m.range) b[r.first + i] = 0
            n++
        }
        require(n > 0) { "no GPS element" }
        return b
    }
}

class RedactedBytesTest {
    private val hiddenGps = "In the file, but Android hid it from this app"
    private val hiddenXmp = "Hidden by Android: the packet is in the file, but Android replaced all of it with zero bytes before this app could read it"
    private val partPrefix = "Partly hidden by Android:"
    private val mark = "[hidden by Android]"

    private fun xmpSegment(packet: String) = Samples.seg(0xE1, Samples.a(Jpeg.XMP_ID + "\u0000") + packet.toByteArray(Charsets.UTF_8))

    private fun jpegWith(vararg segments: ByteArray): ByteArray = Samples.assemble(*segments, Samples.bodyAfterApp0(Samples.baseline))

    private fun detailed(bytes: ByteArray): DetailedReport = (Meta.detailedReport(ByteSource.of(bytes)) as MetaResult.Ok).value

    private fun keys(l: MetaListing, g: MetaGroup) = l.fieldsIn(g).map { it.key }

    /** The investigator's element-form packet, with fabricated values: one property kept, two GPS elements. */
    private val elementPacket =
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:exif=\"http://ns.adobe.com/exif/1.0/\" xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\">" +
            "<xmp:CreatorTool>x-elem-tool</xmp:CreatorTool><exif:GPSLatitude>12,30.0N</exif:GPSLatitude>" +
            "<exif:GPSLongitude>140,15.0W</exif:GPSLongitude></rdf:Description></rdf:RDF></x:xmpmeta>"

    /** The same with nothing but the GPS elements. */
    private val gpsOnlyPacket =
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:exif=\"http://ns.adobe.com/exif/1.0/\">" +
            "<exif:GPSLatitude>12,30.0N</exif:GPSLatitude><exif:GPSLongitude>140,15.0W</exif:GPSLongitude>" +
            "</rdf:Description></rdf:RDF></x:xmpmeta>"

    /** The packet MediaProvider failed to parse (an undeclared rdf: prefix): blanked whole. */
    private val undeclaredPacket = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF/></x:xmpmeta>"

    @Test
    fun aRedactedGpsIfdIsOneHiddenLocationField() {
        val file = ViewerFixtures.jpeg(L.jpegBase)
        val red = Redact.gps(file.bytes)
        assertEquals("length unchanged", file.bytes.size, red.size)
        val before = L.list(file.bytes, PictureFormat.JPEG)
        val l = L.list(red, PictureFormat.JPEG)
        assertTrue("complete", l.complete)
        assertEquals("one LOCATION field", listOf("GPSInfoIFDPointer"), keys(l, MetaGroup.LOCATION))
        val f = l.fieldsIn(MetaGroup.LOCATION).single()
        assertEquals("label", "Location", f.label)
        assertTrue("value says the location is hidden", f.value == hiddenGps)
        assertEquals("the public key", MetaLister.GPS_HIDDEN_KEY, f.key)
        assertTrue("no other GPS key", l.fields.none { it.key.startsWith("GPS") && it.key != "GPSInfoIFDPointer" })
        for (g in MetaGroup.entries) if (g != MetaGroup.LOCATION) assertEquals("$g unchanged", keys(before, g), keys(l, g))
        assertEquals("blocks unchanged", before.blocks, l.blocks)
        assertTrue("the report still says LOCATION", MetaKind.LOCATION in detailed(red).report.kinds)
        L.assertQuiet(l)
    }

    @Test
    fun aRedactedGpsIfdInEitherByteOrder() {
        for (be in listOf(false, true)) {
            val b = TestTiff.Builder(be)
            val gps = listOf(
                TestTiff.Entry(0x0000, 1, 4, byteArrayOf(2, 3, 0, 0)), b.ascii(0x0001, "S"), b.rationals(0x0002, 33, 1, 51, 1, 2154, 100),
                b.ascii(0x0003, "E"), b.rationals(0x0004, 151, 1, 12, 1, 3, 1), b.ascii(0x001D, "2001:02:03"),
            )
            val jpeg = jpegWith(Samples.exifSegment(b.build(mutableListOf(b.ascii(0x0110, "x-model")), emptyList(), gps, null)))
            val l = L.list(Redact.gps(jpeg), PictureFormat.JPEG)
            assertEquals("be=$be: one LOCATION field", listOf("GPSInfoIFDPointer"), keys(l, MetaGroup.LOCATION))
            assertEquals("be=$be: camera kept", listOf("Model"), keys(l, MetaGroup.CAMERA))
            assertTrue("be=$be: complete", l.complete)
        }
    }

    @Test
    fun aRealZeroLocationIsStillCoordinates() {
        val b = TestTiff.Builder(false)
        // 0° N 0° E at sea level, written as a writer would: 0/1 rationals. And the same with the version and refs zero.
        val real = listOf(
            TestTiff.Entry(0x0000, 1, 4, byteArrayOf(2, 3, 0, 0)), b.ascii(0x0001, "N"), b.rationals(0x0002, 0, 1, 0, 1, 0, 1),
            b.ascii(0x0003, "E"), b.rationals(0x0004, 0, 1, 0, 1, 0, 1), TestTiff.Entry(0x0005, 1, 1, byteArrayOf(0)), b.rationals(0x0006, 0, 1),
        )
        val zeroRefs = listOf(
            TestTiff.Entry(0x0000, 1, 4, ByteArray(4)), TestTiff.Entry(0x0001, 2, 2, ByteArray(2)), b.rationals(0x0002, 0, 1, 0, 1, 0, 1),
            TestTiff.Entry(0x0003, 2, 2, ByteArray(2)), b.rationals(0x0004, 0, 1, 0, 1, 0, 1),
        )
        for ((name, gps) in listOf("real" to real, "zero refs" to zeroRefs)) {
            val l = L.list(jpegWith(Samples.exifSegment(b.build(mutableListOf(b.ascii(0x0110, "x-model")), emptyList(), gps, null))), PictureFormat.JPEG)
            assertFalse("$name: not called hidden", l.fields.any { it.key == "GPSInfoIFDPointer" })
            L.assertValue(l, "GPSLatitude", "0°")
            L.assertValue(l, "GPSLongitude", "0°")
        }
    }

    @Test
    fun aPartlyZeroedGpsIfdIsNotCalledRedacted() {
        val b = TestTiff.Builder(false)
        // 0/0 rationals (a writer's "unknown") next to a real version and ref: not MediaProvider's pattern.
        val gps = listOf(
            TestTiff.Entry(0x0000, 1, 4, byteArrayOf(2, 3, 0, 0)), b.ascii(0x0001, "N"), b.rationals(0x0002, 0, 0, 0, 0, 0, 0),
        )
        val l = L.list(jpegWith(Samples.exifSegment(b.build(mutableListOf(b.ascii(0x0110, "x-model")), emptyList(), gps, null))), PictureFormat.JPEG)
        assertFalse("not called hidden", l.fields.any { it.key == "GPSInfoIFDPointer" })
        assertTrue("version listed", l.fields.any { it.key == "GPSVersionID" })
        assertTrue("latitude listed", l.fields.any { it.key == "GPSLatitude" })
    }

    @Test
    fun aWhollyBlankedPacketIsHiddenNotEmpty() {
        val files = listOf(
            "undeclared prefix" to Redact.xmpAll(jpegWith(xmpSegment(undeclaredPacket))),
            "viewer fixture" to Redact.xmpAll(ViewerFixtures.jpeg(L.jpegBase).bytes),
        )
        for ((name, red) in files) {
            val l = L.list(red, PictureFormat.JPEG)
            assertTrue("$name: complete", l.complete)
            assertEquals("$name: one XMP field", listOf("XMP"), keys(l, MetaGroup.XMP))
            assertTrue("$name: value says hidden", l.fieldsIn(MetaGroup.XMP).single().value == hiddenXmp)
            assertTrue("$name: isHiddenXmp", MetaLister.isHiddenXmp(l.fieldsIn(MetaGroup.XMP).single().value))
            val d = detailed(red)
            assertTrue("$name: XMP", MetaKind.XMP in d.report.kinds)
            assertTrue("$name: unknown content, not empty", KindDetail.XMP_CONTENT in d.details)
            L.assertQuiet(l)
        }
    }

    @Test
    fun blankedElementsAreMarkedAndTheRestShown() {
        val red = Redact.xmpGpsElements(jpegWith(xmpSegment(elementPacket)))
        val v = L.value(L.list(red, PictureFormat.JPEG), "XMP")
        assertTrue("starts by saying part is hidden", v.startsWith(partPrefix))
        assertTrue("the kept property is shown", v.contains("<xmp:CreatorTool>x-elem-tool</xmp:CreatorTool>"))
        // The two GPS elements are adjacent: one zeroed run (93 bytes in the investigator's file), one mark.
        assertEquals("one mark per zeroed run", 1, Regex(Regex.escape(mark)).findAll(v.removePrefix(MetaLister.XMP_PART_HIDDEN)).count())
        assertFalse("no NUL left", v.contains('\u0000'))
        assertTrue("content", KindDetail.XMP_CONTENT in detailed(red).details)
        assertTrue("isHiddenXmp", MetaLister.isHiddenXmp(v))

        val apart = elementPacket.replace(
            "<xmp:CreatorTool>x-elem-tool</xmp:CreatorTool><exif:GPSLatitude>12,30.0N</exif:GPSLatitude>",
            "<exif:GPSLatitude>12,30.0N</exif:GPSLatitude><xmp:CreatorTool>x-elem-tool</xmp:CreatorTool>",
        )
        val u = L.value(L.list(Redact.xmpGpsElements(jpegWith(xmpSegment(apart))), PictureFormat.JPEG), "XMP")
        assertEquals("two runs, two marks", 2, Regex(Regex.escape(mark)).findAll(u.removePrefix(MetaLister.XMP_PART_HIDDEN)).count())
        assertTrue("apart: the kept property is shown", u.contains("<xmp:CreatorTool>x-elem-tool</xmp:CreatorTool>"))

        val only = Redact.xmpGpsElements(jpegWith(xmpSegment(gpsOnlyPacket)))
        val w = L.value(L.list(only, PictureFormat.JPEG), "XMP")
        assertTrue("gps only: starts by saying part is hidden", w.startsWith(partPrefix))
        assertTrue("gps only: unknown content, not empty", KindDetail.XMP_CONTENT in detailed(only).details)
    }

    @Test
    fun trailingNulPaddingIsNotBlanking() {
        val plain = L.value(L.list(jpegWith(xmpSegment(elementPacket)), PictureFormat.JPEG), "XMP")
        val padded = L.value(L.list(jpegWith(xmpSegment(elementPacket + "\u0000".repeat(40))), PictureFormat.JPEG), "XMP")
        assertTrue("padding changes nothing", plain == padded)
        assertFalse("not called hidden", padded.startsWith(partPrefix) || padded == hiddenXmp)
        assertFalse("isHiddenXmp", MetaLister.isHiddenXmp(padded))
        assertFalse("an empty packet with padding stays empty", KindDetail.XMP_CONTENT in detailed(jpegWith(xmpSegment(undeclaredPacket + "\u0000\u0000"))).details)
    }
}
