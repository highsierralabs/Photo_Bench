package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeicReportMappingTest {
    private fun src(tags: Map<String, String>, thumb: Boolean = false) = object : TagSource {
        override val tags = tags
        override val hasThumbnail = thumb
    }

    @Test
    fun gpsMakeDateThumbnail() {
        val r = HeicReport.report(
            src(mapOf("GPSLatitude" to "1/1,2/1,3/1", "GPSLongitude" to "1/1,2/1,3/1", "Make" to "x", "DateTimeOriginal" to "2001:02:03 04:05:06"), thumb = true),
        )
        assertEquals(setOf(MetaKind.LOCATION, MetaKind.CAMERA, MetaKind.DATES, MetaKind.THUMBNAIL), r.kinds)
        assertEquals(PictureFormat.HEIF, r.format)
        assertFalse(r.cleanable)
        assertEquals(CleanBlocker.NOT_LOSSLESS, r.blocker)
        assertTrue(r.kept.isEmpty())
    }

    @Test
    fun noTags() {
        assertTrue(HeicReport.report(src(emptyMap())).kinds.isEmpty())
        // Structural and defaulted tags are not metadata a person would mind.
        assertTrue(HeicReport.report(src(mapOf("ImageWidth" to "4000", "ImageLength" to "3000", "Orientation" to "0", "LightSource" to "0"))).kinds.isEmpty())
    }

    @Test
    fun theRest() {
        val r = HeicReport.report(
            src(mapOf("Software" to "s", "Artist" to "a", "UserComment" to "c", "Xmp" to "<x/>", "Orientation" to "6", "ImageUniqueID" to "u", "Model" to "")),
        )
        assertEquals(setOf(MetaKind.SOFTWARE, MetaKind.AUTHOR, MetaKind.COMMENTS, MetaKind.XMP, MetaKind.ORIENTATION, MetaKind.OTHER), r.kinds)
        assertEquals(6, r.orientation)
    }

    /** Review round 1, finding 2's sibling: every GPS tag ExifInterface 1.4.2 exposes is read and counts as location. */
    @Test
    fun everyGpsTagIsReadAndIsLocation() {
        val gps = listOf(
            "GPSLatitudeRef", "GPSLatitude", "GPSLongitudeRef", "GPSLongitude", "GPSAltitudeRef", "GPSAltitude", "GPSTimeStamp",
            "GPSSatellites", "GPSStatus", "GPSMeasureMode", "GPSDOP", "GPSSpeedRef", "GPSSpeed", "GPSTrackRef", "GPSTrack",
            "GPSImgDirectionRef", "GPSImgDirection", "GPSMapDatum", "GPSDestLatitudeRef", "GPSDestLatitude", "GPSDestLongitudeRef",
            "GPSDestLongitude", "GPSDestBearingRef", "GPSDestBearing", "GPSDestDistanceRef", "GPSDestDistance", "GPSProcessingMethod",
            "GPSAreaInformation", "GPSDateStamp", "GPSDifferential", "GPSHPositioningError",
        )
        for (tag in gps) {
            assertTrue("$tag is read", tag in HeicReport.READ)
            assertEquals(tag, setOf(MetaKind.LOCATION), HeicReport.report(src(mapOf(tag to "A"))).kinds)
        }
    }
}
