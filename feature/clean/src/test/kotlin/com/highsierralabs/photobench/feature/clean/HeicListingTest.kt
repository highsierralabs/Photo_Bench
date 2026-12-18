package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** The HEIC listing's mapping (OUT-8): ExifInterface's strings, as its getAttribute gives them, to groups, labels and values. */
class HeicListingTest {
    private class Fake(
        val tags: Map<String, String> = emptyMap(),
        override val latLong: DoubleArray? = null,
        override val altitude: Double? = null,
        override val thumbnailBytes: Long? = null,
        override val makerNoteBytes: Long? = null,
    ) : ExifAttributes {
        override fun attribute(tag: String): String? = tags[tag]
    }

    private val full = Fake(
        tags = mapOf(
            "Make" to "TestCam", "Model" to "T-2", "LensModel" to "Wide",
            "DateTime" to "2002:03:04 05:06:07", "DateTimeOriginal" to "2002:03:04 05:06:01", "OffsetTime" to "+05:45",
            "ExposureTime" to "0.004", "FNumber" to "2.8", "PhotographicSensitivity" to "640", "FocalLength" to "435/100",
            "Flash" to "16", "BodySerialNumber" to "SERIAL-42", "Artist" to "Someone", "Software" to "Edit 2.0",
            "ColorSpace" to "1", "ExifVersion" to "0232", "UserComment" to "A comment", "Xmp" to "<x:xmpmeta>a/b 1/2</x:xmpmeta>",
            "GPSLatitudeRef" to "N", "Orientation" to "6",
        ),
        latLong = doubleArrayOf(12.5, -140.25),
        altitude = 1234.5,
        thumbnailBytes = 5123,
        makerNoteBytes = 64,
    )

    private fun MetaListing.value(key: String): String? = fields.firstOrNull { it.key == key }?.value
    private fun MetaListing.group(key: String): MetaGroup? = fields.firstOrNull { it.key == key }?.group

    @Test
    fun everyFieldInItsGroupWithItsValueFormatted() {
        val l = HeicListing.listing(full)
        assertEquals(PictureFormat.HEIF, l.format)
        assertTrue(l.complete)
        assertEquals("12.5°", l.value("GPSLatitude"))
        assertEquals("-140.25°", l.value("GPSLongitude"))
        assertEquals("1234.5 m", l.value("GPSAltitude"))
        assertEquals("0.004 s", l.value("ExposureTime"))
        assertEquals("f/2.8", l.value("FNumber"))
        assertEquals("640", l.value("PhotographicSensitivity"))
        assertEquals("4.35 mm", l.value("FocalLength"))
        assertEquals("did not fire (16)", l.value("Flash"))
        assertEquals("sRGB (1)", l.value("ColorSpace"))
        assertEquals("turned right (6)", l.value("Orientation"))
        assertEquals("2002:03:04 05:06:07", l.value("DateTime"))
        assertEquals("XMP is shown as written", "<x:xmpmeta>a/b 1/2</x:xmpmeta>", l.value("Xmp"))
        val groups = mapOf(
            "GPSLatitude" to MetaGroup.LOCATION, "Make" to MetaGroup.CAMERA, "LensModel" to MetaGroup.CAMERA, "DateTime" to MetaGroup.DATES,
            "OffsetTime" to MetaGroup.DATES, "ExposureTime" to MetaGroup.CAPTURE, "FocalLength" to MetaGroup.CAPTURE,
            "BodySerialNumber" to MetaGroup.IDENTITY, "Artist" to MetaGroup.IDENTITY, "Software" to MetaGroup.SOFTWARE,
            "ColorSpace" to MetaGroup.EXIF_OTHER, "ExifVersion" to MetaGroup.EXIF_OTHER, "UserComment" to MetaGroup.COMMENTS, "Xmp" to MetaGroup.XMP,
        )
        for ((k, g) in groups) assertEquals(k, g, l.group(k))
        // The Ref tags are folded into the signed values, not listed on their own.
        assertEquals(null, l.group("GPSLatitudeRef"))
        assertEquals("fields in MetaGroup order", l.fields.sortedBy { it.group.ordinal }, l.fields)
        assertEquals(listOf(MetaBlock(BlockKind.THUMBNAIL, "Thumbnail", 5123), MetaBlock(BlockKind.MAKER_NOTES, "Maker notes", 64)), l.blocks)
        assertTrue("labels are words, not tag names", l.fields.first { it.key == "Make" }.label == "Camera maker")
    }

    @Test
    fun nothingGivesAnEmptyCompleteListing() {
        // Blank values, and the values ExifInterface fills in by itself for a HEIF with no EXIF (seen on the emulator).
        val l = HeicListing.listing(Fake(tags = mapOf("Make" to "  ", "Model" to "", "LightSource" to "0", "Orientation" to "1")))
        assertTrue(l.isEmpty)
        assertTrue(l.complete)
    }

    @Test
    fun aReadThatThrowsIsIncomplete() {
        val l = HeicListing.read { throw IOException("gone") }
        assertTrue(l.isEmpty)
        assertFalse(l.complete)
        assertEquals(PictureFormat.HEIF, l.format)
    }

    @Test
    fun numbersAreRead() {
        assertEquals("12, 30, 0", HeicListing.numbers("12/1,30/1,0/1"))
        assertEquals("4.35", HeicListing.numbers("435/100"))
        assertEquals("-0.333333", HeicListing.numbers("-1/3"))
        assertEquals("0/0", HeicListing.numbers("0/0"))
        assertEquals("abc", HeicListing.numbers("abc"))
        assertEquals("72", HeicListing.numbers("72.0"))
    }

    @Test
    fun aLongValueIsCutButXmpIsNot() {
        val long = "x".repeat(5000)
        val l = HeicListing.listing(Fake(tags = mapOf("UserComment" to long, "Xmp" to long)))
        assertEquals(2001, l.value("UserComment")!!.length)
        assertEquals(5000, l.value("Xmp")!!.length)
    }
}
