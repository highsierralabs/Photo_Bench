package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaWordingTest {
    private fun jpeg(kinds: Set<MetaKind>, orientation: Int = 1) =
        MetaReport(PictureFormat.JPEG, kinds, orientation, true, 1000, true, null)

    @Test
    fun everyKindAlone() {
        val expected = mapOf(
            MetaKind.LOCATION to "location",
            MetaKind.CAMERA to "camera model and settings",
            MetaKind.DATES to "dates and times",
            MetaKind.THUMBNAIL to "thumbnail",
            MetaKind.SOFTWARE to "software used",
            MetaKind.AUTHOR to "author or copyright",
            MetaKind.COMMENTS to "comments or description",
            MetaKind.XMP to "extra description data (XMP)",
            MetaKind.IPTC to "press and caption data (IPTC)",
            MetaKind.CONTENT_CREDENTIALS to "content credentials (a record of how it was made and edited)",
            MetaKind.HDR_GAIN_MAP to "Ultra HDR gain map",
            MetaKind.OTHER_EMBEDDED to "other embedded images",
            MetaKind.ORIENTATION to "orientation",
            MetaKind.OTHER to "other metadata",
        )
        assertEquals(MetaKind.entries.toSet(), expected.keys)
        assertEquals(MetaKind.entries.toSet(), MetaWording.ORDER.toSet())
        for ((k, w) in expected) {
            // Orientation 1 is never reported; a kind alone on an upright picture.
            assertEquals("Carries: $w.", MetaWording.carries(jpeg(setOf(k))))
        }
    }

    @Test
    fun allTogetherInOrder() {
        val line = MetaWording.carries(jpeg(MetaKind.entries.reversed().toSet()))
        assertEquals(
            "Carries: location, camera model and settings, dates and times, thumbnail, software used, author or copyright, " +
                "comments or description, extra description data (XMP), press and caption data (IPTC), content credentials " +
                "(a record of how it was made and edited), Ultra HDR gain map, other embedded images, orientation, other metadata.",
            line,
        )
    }

    @Test
    fun orientationKeptAndRemoved() {
        val sideways = jpeg(setOf(MetaKind.LOCATION, MetaKind.ORIENTATION), orientation = 6)
        assertEquals(setOf(MetaKind.ORIENTATION), sideways.kept)
        // C-1: what is kept is not in the "Carries" sentence; it has its own line.
        assertEquals(
            listOf("Carries: location.", "Kept: the orientation, so it opens the right way up."),
            MetaWording.carriesLines(sideways),
        )
        assertEquals("Carries: location.\nKept: the orientation, so it opens the right way up.", MetaWording.carries(sideways))
        assertEquals(
            listOf(MetaWording.NOTHING_TO_REMOVE, MetaWording.KEPT_ORIENTATION),
            MetaWording.carriesLines(jpeg(setOf(MetaKind.ORIENTATION), orientation = 6)),
        )
        // Not cleanable: nothing is kept, so the word is plain.
        val broken = MetaReport(PictureFormat.JPEG, setOf(MetaKind.ORIENTATION), 6, false, 0, false, null)
        assertEquals("Carries: orientation.", MetaWording.carries(broken))
        // After the strip: the summary decides.
        assertEquals("Removed: location. Kept: the orientation, so it opens the right way up.", MetaWording.removed(setOf(MetaKind.LOCATION), 6))
        assertEquals("Removed: location, orientation.", MetaWording.removed(setOf(MetaKind.LOCATION, MetaKind.ORIENTATION), null))
        assertEquals("Kept: the orientation, so it opens the right way up.", MetaWording.removed(emptySet(), 3))
        assertNull(MetaWording.removed(emptySet(), null))
    }

    @Test
    fun afterCleanSaysAllOnlyWhenTheStripAgrees() {
        val l = MetaKind.LOCATION
        val o = MetaKind.ORIENTATION
        val x = MetaKind.XMP
        assertEquals("All of it was removed.", MetaWording.afterClean(setOf(l, x), setOf(l, x), null))
        assertEquals(
            "All of it was removed but the orientation, kept so it opens the right way up.",
            MetaWording.afterClean(setOf(l, o), setOf(l), 6),
        )
        assertEquals("Kept: the orientation, so it opens the right way up.", MetaWording.afterClean(setOf(o), emptySet(), 6))
        // The strip left something the report listed: named, never "all".
        assertEquals("Removed: location. Still in the copy: extra description data (XMP).", MetaWording.afterClean(setOf(l, x), setOf(l), null))
        assertEquals("Removed: location. Still in the copy: orientation.", MetaWording.afterClean(setOf(l, o), setOf(l), null))
        // The strip removed more than the report listed: its own list.
        assertEquals("Removed: location, extra description data (XMP).", MetaWording.afterClean(setOf(l), setOf(l, x), null))
        assertNull(MetaWording.afterClean(emptySet(), emptySet(), null))
    }

    @Test
    fun nothing() {
        assertEquals("Carries no metadata. The copy will be the same picture under a new name.", MetaWording.carries(jpeg(emptySet())))
    }

    @Test
    fun heicLines() {
        val r = MetaReport(PictureFormat.HEIF, setOf(MetaKind.DATES, MetaKind.LOCATION), 6, false, 0, false, null)
        assertEquals(
            listOf(
                "Carries: location, dates and times.",
                "It may carry more that this app cannot list.",
                "HEIC cannot be cleaned without re-encoding. A JPEG copy at high quality (95) has none of it.",
            ),
            MetaWording.heic(r),
        )
        // HEIC is never cleanable, so its orientation is never "kept".
        assertTrue(r.kept.isEmpty())
        val none = MetaWording.heic(r.copy(kinds = emptySet()))
        assertEquals(2, none.size)
        assertFalse(none[0].startsWith("Carries:"))
    }

    @Test
    fun capitalisationAndPunctuation() {
        val all = listOf(
            MetaWording.carries(jpeg(setOf(MetaKind.CAMERA))), MetaWording.NOTHING, MetaWording.UNSUPPORTED, MetaWording.UNREADABLE,
            MetaWording.HEIC_UNDECODABLE, MetaWording.NOT_LOSSLESS, MetaWording.ULTRA_HDR, MetaWording.HEIC_OFFER, MetaWording.HEIC_MORE,
            MetaWording.notSaved("the file ends early"),
        )
        for (s in all) {
            assertTrue(s, s.first().isUpperCase())
            assertTrue(s, s.endsWith("."))
            assertFalse(s, s.contains(".."))
        }
        assertEquals("Not a supported picture. Supported: JPEG, PNG, WebP, HEIC. It will be skipped.", MetaWording.UNSUPPORTED)
        assertEquals("1 picture", MetaWording.count(1))
        assertEquals("3 pictures", MetaWording.count(3))
        assertEquals("Clean 1 picture", MetaWording.cleanButton(1))
        assertEquals("Share 3 copies", MetaWording.shareButton(3))
    }

    @Test
    fun oneShortLinePerSavedPicture() {
        // C-4: after a clean each card says it in one line; the detail is behind a tap.
        val b: (Long) -> String = { "${it / 1000} KB" }
        val l = MetaKind.LOCATION
        val o = MetaKind.ORIENTATION
        val x = MetaKind.XMP
        fun copy(removed: Set<MetaKind>, kept: Int? = null, jpegCopy: Boolean = false, out: Long = 58_000) =
            CopyRecord("content://x/1", "X_clean.jpg", "image/jpeg", 100_000, out, removed, kept, jpegCopy)
        assertEquals("Saved as X_clean.jpg, 42 KB smaller. Everything listed was removed.", MetaWording.savedSummary(copy(setOf(l, x)), setOf(l, x), b))
        assertEquals(
            "Saved as X_clean.jpg, 42 KB smaller. Everything listed was removed but the orientation.",
            MetaWording.savedSummary(copy(setOf(l), kept = 6), setOf(l, o), b),
        )
        assertEquals(
            "Saved as X_clean.jpg, 42 KB smaller. Some of it is still in the copy: see the details.",
            MetaWording.savedSummary(copy(setOf(l)), setOf(l, x), b),
        )
        assertEquals("Saved as X_clean.jpg, the same size.", MetaWording.savedSummary(copy(emptySet(), out = 100_000), emptySet(), b))
        assertEquals(
            "Saved as X_clean.jpg, 26 KB larger. A JPEG copy with no metadata.",
            MetaWording.savedSummary(copy(setOf(l), jpegCopy = true, out = 126_000), setOf(l), b),
        )
    }

    @Test
    fun theNameNotice() {
        assertEquals("The file name is kept. Rename the copy if the name itself gives something away.", MetaWording.NAME_KEPT)
    }

    @Test
    fun savedLine() {
        val b: (Long) -> String = { "${it}B" }
        assertEquals("Saved as a_clean.jpg, 900B (100B smaller).", MetaWording.saved("a_clean.jpg", 900, 1000, b))
        assertEquals("Saved as a_clean.jpg, 1000B.", MetaWording.saved("a_clean.jpg", 1000, 1000, b))
        assertEquals("Saved as a_clean.jpg, 1200B (200B larger).", MetaWording.saved("a_clean.jpg", 1200, 1000, b))
        assertEquals("Saved as a_clean.jpg, 1200B.", MetaWording.saved("a_clean.jpg", 1200, 0, b))
    }
}
