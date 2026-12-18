package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class CleanFileNameTest {
    private val now = SimpleDateFormat("yyyyMMdd HHmmss", Locale.ROOT).parse("20261217 093005")!!.time

    private fun n(name: String?, f: PictureFormat = PictureFormat.JPEG) = CleanFileName.of(name, f, now)

    @Test
    fun pixelName() = assertEquals("PXL_20261201_123456789_clean.jpg", n("PXL_20261201_123456789.jpg"))

    @Test
    fun extensionCaseAndSpellingKept() {
        assertEquals("IMG_1_clean.JPG", n("IMG_1.JPG"))
        assertEquals("IMG_1_clean.jpeg", n("IMG_1.jpeg"))
        assertEquals("shot_clean.png", n("shot.png", PictureFormat.PNG))
        assertEquals("shot_clean.webp", n("shot.webp", PictureFormat.WEBP))
    }

    @Test
    fun wrongExtensionGetsTheFormats() {
        assertEquals("fake_clean.png", n("fake.jpg", PictureFormat.PNG))
        assertEquals("noext_clean.webp", n("noext", PictureFormat.WEBP))
    }

    @Test
    fun heicCopyIsJpg() = assertEquals("IMG_0001_clean.jpg", n("IMG_0001.HEIC", PictureFormat.JPEG))

    @Test
    fun noName() {
        assertEquals("Photo_20261217_093005_clean.jpg", n(null))
        assertEquals("Photo_20261217_093005_clean.png", n("   ", PictureFormat.PNG))
        assertEquals("Photo_20261217_093005_clean.jpg", n(".jpg"))
    }

    @Test
    fun unsafeCharacters() {
        assertEquals("a_b_c_ d-e (1)_clean.jpg", n("a/b:c* d-e (1).jpg"))
        // A dot that is not a picture extension stays part of the name.
        assertEquals("v1.2 final_clean.jpg", n("v1.2 final"))
    }

    @Test
    fun longName() {
        val r = n("x".repeat(300) + ".jpg")
        assertEquals("x".repeat(100) + "_clean.jpg", r)
        assertTrue(r.length <= 100 + "_clean.jpg".length)
    }
}
