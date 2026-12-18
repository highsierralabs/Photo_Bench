package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.OutputFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SaveFileNameTest {
    private val now = LocalDateTime.of(2026, 12, 17, 9, 5, 7)

    @Test
    fun baseFromAPixelName() {
        assertEquals("PXL_20261201_123456789_edited.jpg", saveFileName("PXL_20261201_123456789.jpg", false, OutputFormat.JPEG, now))
        assertEquals("PXL_20261201_123456789_edited.png", saveFileName("PXL_20261201_123456789.jpg", false, OutputFormat.PNG, now))
        assertEquals("pbtest_card.v2_edited.jpg", saveFileName("pbtest_card.v2.png", false, OutputFormat.JPEG, now))
    }

    @Test
    fun nameWithoutExtension() {
        assertEquals("IMG 1234_edited.jpg", saveFileName("IMG 1234", false, OutputFormat.JPEG, now))
    }

    @Test
    fun join() {
        assertEquals("Join_20261217_090507.jpg", saveFileName("ignored.jpg", true, OutputFormat.JPEG, now))
        assertEquals("Join_20261217_090507.png", saveFileName(null, true, OutputFormat.PNG, now))
    }

    @Test
    fun noName() {
        assertEquals("Photo_20261217_090507_edited.jpg", saveFileName(null, false, OutputFormat.JPEG, now))
        assertEquals("Photo_20261217_090507_edited.jpg", saveFileName("", false, OutputFormat.JPEG, now))
        assertEquals("Photo_20261217_090507_edited.jpg", saveFileName(".jpg", false, OutputFormat.JPEG, now))
    }

    @Test
    fun bareNumberFromThePhotoPicker() {
        // The Photo Picker hides file names: a bare number is no name (S-2).
        assertEquals("Photo_20261217_090507_edited.jpg", saveFileName("281.jpg", false, OutputFormat.JPEG, now))
        assertEquals("Photo_20261217_090507_edited.png", saveFileName("1000000123", false, OutputFormat.PNG, now))
        // A real name that merely has digits in it is kept.
        assertEquals("IMG_1234_edited.jpg", saveFileName("IMG_1234.jpg", false, OutputFormat.JPEG, now))
        assertEquals("20261201_123456_edited.jpg", saveFileName("20261201_123456.jpg", false, OutputFormat.JPEG, now))
        assertEquals("1 2_edited.jpg", saveFileName("1 2.jpg", false, OutputFormat.JPEG, now))
    }

    @Test
    fun unsafeCharacters() {
        assertEquals("a_b_c_d (1)-x_edited.jpg", saveFileName("a:b*c?d (1)-x.jpeg", false, OutputFormat.JPEG, now))
        assertEquals("evil_edited.jpg", saveFileName("../../evil.jpg", false, OutputFormat.JPEG, now))
        assertEquals("Photoé_edited.jpg", saveFileName("Photoé.jpg", false, OutputFormat.JPEG, now))
        assertEquals("tab_name_edited.jpg", saveFileName("tab\tname.jpg", false, OutputFormat.JPEG, now))
    }

    @Test
    fun longNameIsCut() {
        val name = "x".repeat(300) + ".jpg"
        val out = saveFileName(name, false, OutputFormat.JPEG, now)
        assertEquals("x".repeat(100) + "_edited.jpg", out)
        assertTrue(out.length <= 100 + "_edited.jpg".length)
    }
}
