package com.highsierralabs.photobench.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayNamesTest {
    @Test
    fun freeNameKept() {
        assertEquals("photo.jpg", DisplayNames.firstFree("photo.jpg", listOf("other.jpg", "photo.png")))
    }

    /** v1.1 (OUT-7): MediaStore's own form, " (1)", " (2)", ..., seen on API 36 and read in Android 10's FileUtils. */
    @Test
    fun takenGetsNumber1Then2() {
        assertEquals("photo (1).jpg", DisplayNames.firstFree("photo.jpg", listOf("photo.jpg")))
        assertEquals("photo (2).jpg", DisplayNames.firstFree("photo.jpg", listOf("PHOTO.jpg", "photo (1).JPG")))
        assertEquals("a (1) (1).png", DisplayNames.firstFree("a (1).png", listOf("a (1).png")))
    }

    /** v1.1: the characters MediaStore rewrites (API 36, seen) are rewritten the same way here, so the name asked for is the one stored. */
    @Test
    fun mediaStoreRewritesMirrored() {
        assertEquals("a_b_c_d_e_f_g_h.jpg", DisplayNames.sanitise("a:b*c?d\"e<f>g|h", "image/jpeg"))
        assertEquals("_.hidden.jpg", DisplayNames.sanitise(".hidden.jpg", "image/jpeg"))
        assertEquals("_.x.png", DisplayNames.sanitise(" .x", "image/png"))
        assertEquals("Holiday (1).jpg", DisplayNames.sanitise("Holiday (1)", "image/jpeg"))
        assertEquals("café 日本.webp", DisplayNames.sanitise("café 日本", "image/webp"))
    }

    /** v1.1: MediaStore cuts a name over 255 UTF-8 bytes in its middle; the base stays under MAX_BASE_BYTES. */
    @Test
    fun longMultibyteNameCutByBytes() {
        val b = DisplayNames.base("日".repeat(120))   // 120 characters, 360 bytes
        assertTrue(b.toByteArray(Charsets.UTF_8).size <= DisplayNames.MAX_BASE_BYTES)
        assertEquals(DisplayNames.MAX_BASE_BYTES / 3, b.length)
    }

    @Test
    fun fileNameOfStripsThePendingPrefix() {
        assertEquals("x (1).jpg", DisplayNames.fileNameOf("/storage/emulated/0/Pictures/Photo Bench/.pending-1798212156-x (1).jpg"))
        assertEquals("x.jpg", DisplayNames.fileNameOf("/storage/emulated/0/Pictures/Photo Bench/x.jpg"))
        assertEquals(null, DisplayNames.fileNameOf(null))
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
