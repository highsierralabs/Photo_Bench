package com.highsierralabs.photobench.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayNamesTest {
    @Test
    fun freeNameKept() {
        assertEquals("photo.jpg", DisplayNames.firstFree("photo.jpg", listOf("other.jpg", "photo.png")))
    }

    @Test
    fun takenGetsSuffix2Then3() {
        assertEquals("photo_2.jpg", DisplayNames.firstFree("photo.jpg", listOf("photo.jpg")))
        assertEquals("photo_3.jpg", DisplayNames.firstFree("photo.jpg", listOf("PHOTO.jpg", "photo_2.jpg")))
    }

    @Test
    fun extensionFromMime() {
        assertEquals("a.jpg", DisplayNames.sanitise("a", "image/jpeg"))
        assertEquals("a.png", DisplayNames.sanitise("a.jpg", "image/png"))
        assertEquals("IMG_1.jpg", DisplayNames.sanitise("IMG_1.HEIC", "image/jpeg"))
        assertEquals("a.webp", DisplayNames.sanitise("a.webp", "image/webp"))
        assertEquals("v1.2.jpg", DisplayNames.sanitise("v1.2", "image/jpeg"))
    }

    @Test
    fun slashesAndControlsRemoved() {
        assertEquals("evil.jpg", DisplayNames.sanitise("../../evil.jpg", "image/jpeg"))
        assertEquals("ab.jpg", DisplayNames.sanitise("a\u0000\nb", "image/jpeg"))
        assertEquals("x.jpg", DisplayNames.sanitise("dir\\x", "image/jpeg"))
    }

    @Test
    fun longNameCut() {
        val n = DisplayNames.sanitise("x".repeat(300) + ".jpg", "image/jpeg")
        assertEquals(DisplayNames.MAX_BASE + 4, n.length)
        assertTrue(n.endsWith(".jpg"))
        // A surrogate pair at the cut is not split.
        val emoji = "x".repeat(119) + "😀" + "tail"
        val e = DisplayNames.base(emoji)
        assertEquals(119, e.length)
    }

    @Test
    fun emptyNameGetsDefault() {
        assertEquals("picture.jpg", DisplayNames.sanitise("", "image/jpeg"))
        assertEquals("picture.png", DisplayNames.sanitise("  /  ", "image/png"))
        assertEquals("picture.jpg", DisplayNames.sanitise(".jpg", "image/jpeg"))
    }
}
