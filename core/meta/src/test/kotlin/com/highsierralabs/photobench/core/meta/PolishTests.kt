package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.meta.testkit.Samples
import com.highsierralabs.photobench.core.meta.testkit.TestTiff
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * v1.1 fixes and polish (M8): dates shown for reading, PNG text keys in the group a reader looks in. The values here are
 * fabricated test strings; failures name keys and groups only.
 */
class ListerPolishTest {
    private val b = TestTiff.Builder(be = false)

    private fun jpegWith(tiff: ByteArray): ByteArray = Samples.assemble(Samples.exifSegment(tiff), Samples.bodyAfterApp0(Samples.baseline))

    private fun datesTiff(): ByteArray = b.build(
        mutableListOf(b.ascii(0x0132, "2001:02:03 04:05:06")),
        listOf(
            b.ascii(0x9003, "2001:02:03 04:05:01"),
            b.ascii(0x9004, "2001:13:03 04:05:02"), // month 13: shown as written
            b.ascii(0x9011, "-03:30"),
            b.ascii(0x9012, "+5:45"), // not +HH:MM: DateTimeDigitized gets no offset, and is unparsable anyway
        ),
        listOf(b.ascii(0x001D, "2001:02:03")),
        null,
    )

    @Test
    fun exifDatesReadAsDatesWithTheirOffset() {
        val l = L.list(jpegWith(datesTiff()), PictureFormat.JPEG)
        assertTrue("complete", l.complete)
        L.assertValue(l, "DateTime", "2001-02-03 04:05:06")
        L.assertValue(l, "DateTimeOriginal", "2001-02-03 04:05:01 -03:30")
        L.assertValue(l, "DateTimeDigitized", "2001:13:03 04:05:02")
        L.assertValue(l, "OffsetTimeOriginal", "-03:30")
        L.assertValue(l, "OffsetTimeDigitized", "+5:45")
        L.assertValue(l, "GPSDateStamp", "2001-02-03")
        assertEquals("dates group, file order", listOf("DateTime", "DateTimeOriginal", "DateTimeDigitized", "OffsetTimeOriginal", "OffsetTimeDigitized"),
            l.fieldsIn(MetaGroup.DATES).map { it.key })
    }

    @Test
    fun theViewerFixturesDatesCarryTheirOffsets() {
        for ((name, file) in L.viewerFiles()) {
            val l = L.list(file.bytes, file.format)
            assertTrue("$name: DateTime", L.value(l, "DateTime") == "2002-03-04 05:06:07 " + ViewerPlanted.OFFSET_TIME)
            assertTrue("$name: DateTimeOriginal", L.value(l, "DateTimeOriginal") == "2002-03-04 05:06:01 " + ViewerPlanted.OFFSET_TIME_ORIGINAL)
            assertEquals("$name: missing", emptyList<String>(), file.missingFrom(l))
        }
    }

    @Test
    fun unparsableDatesAreShownAsWritten() {
        val written = listOf(
            "    :  :     :  :  ", "2001-02-03 04:05:06", "2001:02:03T04:05:06", "2001:02:03 24:00:00", "2001:02:32 04:05:06",
            "2001:00:03 04:05:06", "2001:02:03 04:60:06", "2001:02:03 04:05:61", "2001:02:03 04:05", "12001:02:03 04:05:06", "abcd:ef:gh ij:kl:mn",
        )
        for ((i, w) in written.withIndex()) {
            val l = L.list(jpegWith(b.build(mutableListOf(b.ascii(0x0132, w)), emptyList(), emptyList(), null)), PictureFormat.JPEG)
            assertTrue("case $i is shown as written", L.value(l, "DateTime") == Text.clean(w).ifEmpty { "(empty)" })
        }
        val leap = L.list(jpegWith(b.build(mutableListOf(b.ascii(0x0132, "2016:12:31 23:59:60")), emptyList(), emptyList(), null)), PictureFormat.JPEG)
        L.assertValue(leap, "DateTime", "2016-12-31 23:59:60")
    }

    @Test
    fun theFormatDoesNotDependOnTheLocale() {
        val bytes = jpegWith(datesTiff())
        val expected = L.list(bytes, PictureFormat.JPEG).fields.map { it.value }
        val saved = Locale.getDefault()
        try {
            for (tag in listOf("ar-EG", "hi-IN", "th-TH-u-nu-thai", "fa-IR", "de-DE")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertTrue("same values under $tag", L.list(bytes, PictureFormat.JPEG).fields.map { it.value } == expected)
            }
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test
    fun iptcDatesAndTimesReadAsDates() {
        fun ds(n: Int, s: String) = byteArrayOf(0x1C, 2, n.toByte(), 0, s.length.toByte()) + Samples.a(s)
        val iim = ds(55, "20010203") + ds(60, "040506+0100") + ds(30, "2001023") + ds(35, "0405") + ds(62, "20011332") + ds(63, "235960-0930")
        val ps = Samples.a("Photoshop 3.0\u0000") + Samples.a("8BIM") + byteArrayOf(4, 4, 0, 0) +
            byteArrayOf(0, 0, 0, iim.size.toByte()) + iim + (if (iim.size % 2 == 1) byteArrayOf(0) else ByteArray(0))
        val l = L.list(Samples.assemble(Samples.seg(0xED, ps), Samples.bodyAfterApp0(Samples.baseline)), PictureFormat.JPEG)
        assertTrue("complete", l.complete)
        fun v(key: String, i: Int = 0) = l.fields.filter { it.key == key }[i].value
        assertTrue("2:55", v("IPTC:2:55") == "2001-02-03")
        assertTrue("2:60", v("IPTC:2:60") == "04:05:06 +01:00")
        assertTrue("2:30 as written", v("IPTC:2:30") == "2001023")
        assertTrue("2:35 as written", v("IPTC:2:35") == "0405")
        assertTrue("2:62 as written (month 13)", v("IPTC:2:62") == "20011332")
        assertTrue("2:63", v("IPTC:2:63") == "23:59:60 -09:30")
    }

    @Test
    fun pngTextKeysAreGroupedByMeaning() {
        val chunks = listOf(
            Samples.text("Author", "x-author"), Samples.text("Copyright", "x-copyright"), Samples.text("Software", "x-software"),
            Samples.text("Creation Time", "x-created"), Samples.text("Source", "x-source"), Samples.text("Title", "x-title"),
            Samples.text("Description", "x-description"), Samples.text("Comment", "x-comment"), Samples.text("Disclaimer", "x-disclaimer"),
            Samples.text("Warning", "x-warning"), Samples.text("date:create", "x-date-create"), Samples.text("date:modify", "x-date-modify"),
            Samples.text("MyPrivateKey", "x-private"), Samples.text("author", "x-lower-author"),
            Samples.chunk("iTXt", Samples.a("Copyright\u0000\u0000\u0000\u0000\u0000x-itxt-copyright")),
            Samples.chunk("zTXt", Samples.a("Software\u0000") + byteArrayOf(0) + Samples.deflate(Samples.a("x-ztxt-software"))),
        )
        val l = L.list(Samples.splicePng(Samples.pngRgb, chunks), PictureFormat.PNG)
        assertTrue("complete", l.complete)
        fun group(key: String): MetaGroup = l.fields.first { it.key == key }.group
        val expected = mapOf(
            "PNG:tEXt:Author" to MetaGroup.IDENTITY, "PNG:tEXt:Copyright" to MetaGroup.IDENTITY, "PNG:tEXt:Software" to MetaGroup.SOFTWARE,
            "PNG:tEXt:Creation Time" to MetaGroup.DATES, "PNG:tEXt:Source" to MetaGroup.CAMERA, "PNG:tEXt:Title" to MetaGroup.COMMENTS,
            "PNG:tEXt:Description" to MetaGroup.COMMENTS, "PNG:tEXt:Comment" to MetaGroup.COMMENTS, "PNG:tEXt:Disclaimer" to MetaGroup.COMMENTS,
            "PNG:tEXt:Warning" to MetaGroup.COMMENTS, "PNG:tEXt:date:create" to MetaGroup.DATES, "PNG:tEXt:date:modify" to MetaGroup.DATES,
            "PNG:tEXt:MyPrivateKey" to MetaGroup.COMMENTS, "PNG:tEXt:author" to MetaGroup.IDENTITY,
            "PNG:iTXt:Copyright" to MetaGroup.IDENTITY, "PNG:zTXt:Software" to MetaGroup.SOFTWARE,
        )
        for ((key, g) in expected) assertEquals("group of $key", g, group(key))
        assertTrue("values unchanged", L.value(l, "PNG:tEXt:Creation Time") == "x-created" && L.value(l, "PNG:zTXt:Software") == "x-ztxt-software")
        // The viewer fixture's keys (Comment, Description, Title) stay in COMMENTS.
        val png = L.list(ViewerFixtures.png(L.pngBase).bytes, PictureFormat.PNG)
        assertEquals("viewer fixture comments", listOf("PNG:tEXt:Comment", "PNG:zTXt:Description", "PNG:iTXt:Title"), png.fieldsIn(MetaGroup.COMMENTS).map { it.key })
    }
}
