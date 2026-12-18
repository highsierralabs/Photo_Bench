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
            "GPSLatitude" to "12/1,30/1,0/1", "GPSLongitude" to "140/1,15/1,0/1", "GPSLongitudeRef" to "W", "GPSAltitude" to "12345/10",
        ),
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

    // Review round 1, finding 1: coordinates are converted here from ExifInterface's rational strings, never by its
    // coordinate helper (which logs both coordinates and refs when a conversion fails).
    @Test
    fun coordinatesAreConvertedFromTheRationalStrings() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSLatitude" to "37/1,46/1,3000/100", "GPSLatitudeRef" to "S",
                    "GPSLongitude" to "122/1,25/1,0/1", "GPSLongitudeRef" to "W",
                    "GPSAltitude" to "1234/10", "GPSAltitudeRef" to "1",
                ),
            ),
        )
        assertEquals("-37.775°", l.value("GPSLatitude"))
        assertEquals("-122.4166667°", l.value("GPSLongitude"))
        assertEquals("-123.4 m", l.value("GPSAltitude"))
        val n = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "12/1,30/1,0/1", "GPSLatitudeRef" to "N", "GPSAltitude" to "5/2", "GPSAltitudeRef" to "0")))
        assertEquals("12.5°", n.value("GPSLatitude"))
        assertEquals("2.5 m", n.value("GPSAltitude"))
        assertTrue("no ref tag is listed on its own when its value is there", n.fields.none { it.key.endsWith("Ref") })
    }

    @Test
    fun anUnreadableCoordinateIsShownAsWrittenNotDropped() {
        val l = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "37/1,46/1,30/1", "GPSLatitudeRef" to "X", "GPSLongitude" to "1/0,2/1,3/1", "GPSLongitudeRef" to "E")))
        assertEquals("37, 46, 30 (X)", l.value("GPSLatitude"))
        assertEquals("1/0, 2, 3 (E)", l.value("GPSLongitude"))
    }

    // Finding 2: every GPS tag ExifInterface 1.4.2 exposes is listed, with its unit or reference.
    private val allGps = listOf(
        "GPSVersionID", "GPSLatitudeRef", "GPSLatitude", "GPSLongitudeRef", "GPSLongitude", "GPSAltitudeRef", "GPSAltitude",
        "GPSTimeStamp", "GPSSatellites", "GPSStatus", "GPSMeasureMode", "GPSDOP", "GPSSpeedRef", "GPSSpeed", "GPSTrackRef",
        "GPSTrack", "GPSImgDirectionRef", "GPSImgDirection", "GPSMapDatum", "GPSDestLatitudeRef", "GPSDestLatitude",
        "GPSDestLongitudeRef", "GPSDestLongitude", "GPSDestBearingRef", "GPSDestBearing", "GPSDestDistanceRef",
        "GPSDestDistance", "GPSProcessingMethod", "GPSAreaInformation", "GPSDateStamp", "GPSDifferential", "GPSHPositioningError",
    )

    @Test
    fun everyGpsTagAloneIsListedAsLocation() {
        for (tag in allGps) {
            val l = HeicListing.listing(Fake(tags = mapOf(tag to "1")))
            assertFalse("$tag alone lists as empty", l.isEmpty)
            assertEquals(tag, listOf(tag), l.fields.map { it.key })
            assertEquals(tag, MetaGroup.LOCATION, l.group(tag))
        }
    }

    @Test
    fun destinationOnlyIsLocationWithUnits() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSDestLatitude" to "10/1,30/1,0/1", "GPSDestLatitudeRef" to "N", "GPSDestLongitude" to "20/1,15/1,0/1",
                    "GPSDestLongitudeRef" to "W", "GPSDestDistance" to "25/2", "GPSDestDistanceRef" to "K",
                ),
            ),
        )
        assertFalse(l.isEmpty)
        assertEquals("10.5°", l.value("GPSDestLatitude"))
        assertEquals("-20.25°", l.value("GPSDestLongitude"))
        assertEquals("12.5 km", l.value("GPSDestDistance"))
        assertTrue(l.fields.all { it.group == MetaGroup.LOCATION })
        assertFalse(MetaDetail.of(l).nothing)
    }

    @Test
    fun speedAndDirectionsCarryTheirReference() {
        val l = HeicListing.listing(
            Fake(
                tags = mapOf(
                    "GPSSpeed" to "50/1", "GPSSpeedRef" to "K", "GPSTrack" to "90/1", "GPSTrackRef" to "M",
                    "GPSImgDirection" to "181/2", "GPSImgDirectionRef" to "T", "GPSDestBearing" to "45/1", "GPSDestBearingRef" to "M",
                    "GPSDestDistance" to "3/1", "GPSDestDistanceRef" to "N",
                ),
            ),
        )
        assertEquals("50 km/h", l.value("GPSSpeed"))
        assertEquals("90° (magnetic north)", l.value("GPSTrack"))
        assertEquals("90.5° (true north)", l.value("GPSImgDirection"))
        assertEquals("45° (magnetic north)", l.value("GPSDestBearing"))
        assertEquals("3 nautical miles", l.value("GPSDestDistance"))
        assertEquals("12 mph", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "12/1", "GPSSpeedRef" to "M"))).value("GPSSpeed"))
        assertEquals("7 knots", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "7/1", "GPSSpeedRef" to "N"))).value("GPSSpeed"))
        assertEquals("an unknown reference is shown as written", "7 (Q)", HeicListing.listing(Fake(tags = mapOf("GPSSpeed" to "7/1", "GPSSpeedRef" to "Q"))).value("GPSSpeed"))
        assertTrue(l.fields.none { it.key.endsWith("Ref") })
    }

    /**
     * Finding 1, the whole class: no ExifInterface helper that logs values is called from this module's code. In
     * ExifInterface 1.4.2 (read from its bytecode) these are the coordinate helpers, setAttribute and the GPS date-time
     * helper; getAttribute logs the GPS time stamp's array when it is not three rationals, so every getAttribute call goes
     * through the one guarded accessor in HeicListing.kt.
     */
    @Test
    fun noExifInterfaceHelperThatLogsValuesIsCalled() {
        val root = java.io.File("src/main/kotlin")
        assertTrue("run from the module folder", root.isDirectory)
        val code = root.walkTopDown().filter { it.extension == "kt" }.associate { f ->
            f.name to f.readLines().filterNot { val t = it.trim(); t.startsWith("*") || t.startsWith("/*") || t.startsWith("//") }.joinToString("\n")
        }
        val banned = Regex("""\b(latLong|getLatLong|setLatLong|setGpsInfo|gpsDateTime|getGpsDateTime|setAttribute|saveAttributes)\b""")
        for ((name, text) in code) assertEquals("$name calls a helper that logs values", null, banned.find(text)?.value)
        val calls = code.mapValues { (_, text) -> Regex("""\.getAttribute\(""").findAll(text).count() }.filterValues { it > 0 }
        assertEquals("getAttribute is called in one place, the guarded accessor", mapOf("HeicListing.kt" to 1), calls)
    }

    /**
     * D-37 for HEIC: Android zeroes every GPS value for an app without ACCESS_MEDIA_LOCATION. Through ExifInterface that
     * reads as rationals 0/0, empty refs, zero bytes and a stamp of 00:00:00: listed as core/meta's one hidden field, not as
     * zeros. A real 0/1 coordinate is still a coordinate.
     */
    @Test
    fun aGpsBlockAndroidZeroedIsOneHiddenLocationField() {
        val lister = com.highsierralabs.photobench.core.meta.MetaLister
        val zeroed = mapOf(
            "GPSLatitude" to "0/0,0/0,0/0", "GPSLatitudeRef" to "\u0000", "GPSLongitude" to "0/0,0/0,0/0", "GPSLongitudeRef" to "",
            "GPSAltitude" to "0/0", "GPSAltitudeRef" to "0", "GPSTimeStamp" to "00:00:00", "GPSDateStamp" to "\u0000\u0000\u0000",
            "GPSVersionID" to "0,0,0,0", "GPSImgDirection" to "0/0", "GPSImgDirectionRef" to "\u0000",
            "Make" to "TestCam",
        )
        val l = HeicListing.listing(Fake(tags = zeroed))
        val loc = l.fields.filter { it.group == MetaGroup.LOCATION }
        assertEquals(listOf(lister.GPS_HIDDEN_KEY to lister.GPS_HIDDEN), loc.map { it.key to it.value })
        assertEquals("TestCam", l.value("Make"))
        assertEquals("the summary still says location", setOf(com.highsierralabs.photobench.core.model.MetaKind.LOCATION, com.highsierralabs.photobench.core.model.MetaKind.CAMERA),
            HeicReport.kinds(object : TagSource { override val tags = zeroed; override val hasThumbnail = false }))
        // Only the latitude zeroed is enough too.
        assertEquals(lister.GPS_HIDDEN, HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "0/0,0/0,0/0"))).value(lister.GPS_HIDDEN_KEY))
        // A real 0° (0/1) is a coordinate, and one non-zero value means the block was not zeroed.
        val real = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "0/1,0/1,0/1", "GPSLatitudeRef" to "N", "GPSAltitudeRef" to "0")))
        assertEquals("0°", real.value("GPSLatitude"))
        assertEquals(null, real.value(lister.GPS_HIDDEN_KEY))
        val mixed = HeicListing.listing(Fake(tags = mapOf("GPSLatitude" to "0/0,0/0,0/0", "GPSDateStamp" to "2002:03:04")))
        assertEquals(null, mixed.value(lister.GPS_HIDDEN_KEY))
        assertEquals("2002:03:04", mixed.value("GPSDateStamp"))
        // Zero bytes with no rational at all (no 0/0 tell) are listed as they are.
        assertEquals(null, HeicListing.listing(Fake(tags = mapOf("GPSAltitudeRef" to "0"))).value(lister.GPS_HIDDEN_KEY))
    }

    /** getAttribute("GPSTimeStamp") logs the array when it is not three rationals: it is then never asked for. */
    @Test
    fun aTimeStampThatIsNotThreeRationalsIsNeverAskedFor() {
        val refuse: (String) -> String? = { throw AssertionError("getAttribute($it) called on a stamp it would log") }
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", refuse) { ByteArray(16) })
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", refuse) { ByteArray(32) })
        assertEquals(null, HeicListing.guarded("GPSTimeStamp", refuse) { null })
        assertEquals("05:06:07", HeicListing.guarded("GPSTimeStamp", { "05:06:07" }) { ByteArray(24) })
        // 24 bytes that are not rationals: ExifInterface logs only the format number and gives null; still listed.
        assertEquals(HeicListing.UNREADABLE, HeicListing.guarded("GPSTimeStamp", { null }) { ByteArray(24) })
        assertEquals("other tags are read as they are", "x", HeicListing.guarded("Make", { "x" }) { throw AssertionError() })
        assertEquals(null, HeicListing.guarded("Make", { throw IllegalStateException() }) { null })
    }

    @Test
    fun aLongValueIsCutButXmpIsNot() {
        val long = "x".repeat(5000)
        val l = HeicListing.listing(Fake(tags = mapOf("UserComment" to long, "Xmp" to long)))
        assertEquals(2001, l.value("UserComment")!!.length)
        assertEquals(5000, l.value("Xmp")!!.length)
    }
}
