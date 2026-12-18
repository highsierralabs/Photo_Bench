package com.highsierralabs.photobench.testing

import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Self-test of the metadata viewer's fixtures (T00 M9): on the device each decodes at the card's size, and AndroidX
 * ExifInterface (a reader independent of the fixture writer) reads every planted EXIF value from it. Prints no value.
 */
@RunWith(AndroidJUnit4::class)
class ViewerFixturesDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun viewerFixturesDecodeAndExifInterfaceReadsThePlantedValues() {
        for (format in FixtureFormat.entries) {
            val v = Fixtures.viewer(format)
            assertEquals(PictureFormat.valueOf(format.name), v.format)
            val f = File(ctx.cacheDir, "pbtest_viewer.${format.name.lowercase()}")
            try {
                f.writeBytes(v.bytes)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, o)
                assertEquals("$format decodes at the card's size", 600 to 400, o.outWidth to o.outHeight)
                assertNotNull("$format decodes", BitmapFactory.decodeFile(f.path))

                val x = ExifInterface(f.path)
                fun s(tag: String) = x.getAttribute(tag)
                fun same(tag: String, want: String) = assertTrue("$format: $tag", s(tag) == want)
                same(ExifInterface.TAG_MAKE, ViewerPlanted.MAKE)
                same(ExifInterface.TAG_MODEL, ViewerPlanted.MODEL)
                same(ExifInterface.TAG_LENS_MODEL, ViewerPlanted.LENS_MODEL)
                same(ExifInterface.TAG_DATETIME, ViewerPlanted.DATE_TIME)
                same(ExifInterface.TAG_DATETIME_ORIGINAL, ViewerPlanted.DATE_TIME_ORIGINAL)
                same(ExifInterface.TAG_OFFSET_TIME, ViewerPlanted.OFFSET_TIME)
                same(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ViewerPlanted.OFFSET_TIME_ORIGINAL)
                same(ExifInterface.TAG_BODY_SERIAL_NUMBER, ViewerPlanted.BODY_SERIAL)
                same(ExifInterface.TAG_CAMERA_OWNER_NAME, ViewerPlanted.CAMERA_OWNER)
                same(ExifInterface.TAG_ARTIST, ViewerPlanted.ARTIST)
                same(ExifInterface.TAG_COPYRIGHT, ViewerPlanted.COPYRIGHT)
                same(ExifInterface.TAG_SOFTWARE, ViewerPlanted.SOFTWARE)
                assertEquals("$format: ISO", ViewerPlanted.ISO, x.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, -1))
                assertEquals("$format: ColorSpace", ViewerPlanted.COLOR_SPACE, x.getAttributeInt(ExifInterface.TAG_COLOR_SPACE, -1))
                assertEquals("$format: ExposureTime", ViewerPlanted.EXPOSURE_TIME_S, x.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0), 1e-9)
                assertEquals("$format: FNumber", ViewerPlanted.F_NUMBER, x.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0), 1e-9)
                assertEquals("$format: FocalLength", ViewerPlanted.FOCAL_LENGTH_MM, x.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0), 1e-9)
                val ll = x.latLong
                assertNotNull("$format: GPS", ll)
                assertEquals("$format: latitude", ViewerPlanted.GPS_LATITUDE, ll!![0], 1e-9)
                assertEquals("$format: longitude", ViewerPlanted.GPS_LONGITUDE, ll[1], 1e-9)
                assertEquals("$format: altitude", ViewerPlanted.GPS_ALTITUDE_M, x.getAltitude(0.0), 1e-9)
                assertTrue("$format: thumbnail", x.hasThumbnail())
                if (format == FixtureFormat.JPEG) {
                    val thumb = x.thumbnailBytes
                    assertNotNull(thumb)
                    assertEquals(v.blocks.single { it.kind.name == "THUMBNAIL" }.bytes, thumb!!.size.toLong())
                    assertNotNull("the JPEG's thumbnail is a real picture", BitmapFactory.decodeByteArray(thumb, 0, thumb.size))
                    assertArrayEquals(thumb, x.thumbnail)
                }
                TestReport.line("VIEWER $format ${v.bytes.size} bytes, ${v.fields.size} planted fields, ${v.blocks.size} blocks: read back")
            } finally {
                f.delete()
            }
        }
    }
}
