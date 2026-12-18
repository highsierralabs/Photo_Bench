package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.SourceRef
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
            MetaKind.CAMERA to "camera details",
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
            "Carries: location, camera details, dates and times, thumbnail, software used, author or copyright, " +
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
    fun anOverCapHeicNamesTheSizeOfItsCopy() {
        // R10 (PF-2): the JPEG copy goes through the export, which caps it at Limits.PIXEL_CAP; the offer says so first.
        val r = MetaReport(PictureFormat.HEIF, setOf(MetaKind.LOCATION), 1, false, 0, false, null)
        val big = heicRef(IntSize(9000, 8000))
        val over = MetaWording.heic(r, big)
        assertEquals(MetaWording.heic(r) + "This picture is 9,000 x 8,000 (72 MP). It will be saved at 8,485 x 7,542 to stay under the 64 MP limit.", over)
        // The export's own formula gives the same size (imaging's OutputPlans: capToPixels of the unedited output size).
        assertEquals(IntSize(8485, 7542), Limits.capToPixels(EditDoc.unedited(big).outputPixelSize()))
        val noneListed = MetaWording.heic(r.copy(kinds = emptySet()), big)
        assertEquals(3, noneListed.size)
        assertTrue(noneListed.last().contains("It will be saved at 8,485 x 7,542"))
        // Under the cap (and exactly at it): unchanged.
        assertEquals(MetaWording.heic(r), MetaWording.heic(r, heicRef(IntSize(4000, 3000))))
        assertEquals(MetaWording.heic(r), MetaWording.heic(r, heicRef(IntSize(8000, 8000))))
    }

    private fun heicRef(size: IntSize) = SourceRef.File("s/src-01.heic", PictureFormat.HEIF, size, 1, "IMG_0001.HEIC", "image/heic")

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
        // v1.1 fixes 1.7: no rename control is promised; the advice names what the user can do elsewhere.
        val advice = "If a name gives something away, rename the copy afterwards in a files app, or open the picture in the " +
            "editor (Edit a picture) and save it under a new name."
        assertEquals("The file name is kept. $advice", MetaWording.nameNotice(named = true, unnamed = false))
        assertFalse(MetaWording.NAME_KEPT.contains("Rename the copy if"))
        // v1.1 fixes 1.6: both ways in, in the About screen's terms.
        assertEquals(
            "The Photo Picker does not pass on file names, so a picture that comes without one is copied under the date and " +
                "time, such as Photo_20261218_093005_clean.jpg.",
            MetaWording.nameNotice(named = false, unnamed = true),
        )
        val mixed = MetaWording.nameNotice(named = true, unnamed = true)!!
        assertTrue(mixed, mixed.startsWith("The file name is kept when the picture comes with one; the others are copied under the date and time"))
        assertTrue(mixed, mixed.endsWith(advice))
        assertNull(MetaWording.nameNotice(named = false, unnamed = false))
    }

    @Test
    fun theListingNarrowsCameraAndXmp() {
        // v1.1 fixes 1.9: the summary claims no more than the listing found.
        val cam = setOf(MetaKind.CAMERA)
        val x = setOf(MetaKind.XMP)
        assertEquals("Carries: camera maker and model.", MetaWording.carries(jpeg(cam), MetaDetail(maker = true, model = true)))
        assertEquals("Carries: camera model.", MetaWording.carries(jpeg(cam), MetaDetail(model = true)))
        assertEquals(
            "Carries: camera maker, model, lens and settings.",
            MetaWording.carries(jpeg(cam), MetaDetail(maker = true, model = true, lens = true, settings = true)),
        )
        assertEquals("Carries: camera serial numbers and maker notes.", MetaWording.carries(jpeg(cam), MetaDetail(serials = true, makerNotes = true)))
        assertEquals("Carries: camera details.", MetaWording.carries(jpeg(cam), MetaDetail()))
        assertEquals("Carries: an empty XMP packet.", MetaWording.carries(jpeg(x), MetaDetail(xmpEmpty = true)))
        assertEquals("Carries: extra description data (XMP).", MetaWording.carries(jpeg(x), MetaDetail()))
        assertEquals(
            "Removed: camera maker and model, an empty XMP packet.",
            MetaWording.removed(cam + x, null, MetaDetail(maker = true, model = true, xmpEmpty = true)),
        )
        val heic = MetaReport(PictureFormat.HEIF, cam, 1, false, 0, false, com.highsierralabs.photobench.core.model.CleanBlocker.NOT_LOSSLESS)
        assertEquals("Carries: camera model.", MetaWording.heic(heic, detail = MetaDetail(model = true)).first())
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
