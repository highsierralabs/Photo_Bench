package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.ui.common.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerWordingTest {
    private fun f(g: MetaGroup, key: String) = MetaField(g, key, "label $key", "value $key")

    @Test
    fun sectionsFollowMetaGroupOrderAndLeaveEmptyGroupsOut() {
        // Fields given out of order, two groups empty of all.
        val listing = MetaListing(
            PictureFormat.JPEG,
            listOf(f(MetaGroup.XMP, "XMP"), f(MetaGroup.CAMERA, "Make"), f(MetaGroup.LOCATION, "GPSLatitude"), f(MetaGroup.CAMERA, "Model"), f(MetaGroup.XMP, "XMP:extended")),
            emptyList(),
        )
        val s = ViewerWording.sections(listing)
        assertEquals(listOf(MetaGroup.LOCATION, MetaGroup.CAMERA, MetaGroup.XMP), s.map { it.group })
        assertEquals(listOf("Make", "Model"), s[1].fields.map { it.key })
        assertEquals(listOf("XMP", "XMP:extended"), s[2].fields.map { it.key })
        assertEquals(listOf(false, false, true), s.map { it.monospace })
        assertEquals(listOf("Location", "Camera and lens", "Extra description data (XMP)"), s.map { it.heading })
    }

    @Test
    fun everyGroupHasAHeadingAndOnlyXmpIsMonospace() {
        val all = MetaListing(PictureFormat.JPEG, MetaGroup.entries.map { f(it, it.name) }, emptyList())
        val s = ViewerWording.sections(all)
        assertEquals(MetaGroup.entries, s.map { it.group })
        assertEquals(MetaGroup.entries.size, s.map { it.heading }.toSet().size)
        assertEquals(listOf(MetaGroup.XMP), s.filter { it.monospace }.map { it.group })
    }

    @Test
    fun blockLinesNameTheBlockAndItsSize() {
        assertEquals("Content credentials: 5.12 KB", ViewerWording.blockLine(MetaBlock(BlockKind.CONTENT_CREDENTIALS, "content credentials", 5120), Formats::bytes))
        assertEquals("Maker notes: 64 bytes", ViewerWording.blockLine(MetaBlock(BlockKind.MAKER_NOTES, "", 64), Formats::bytes))
        assertEquals("Ultra HDR gain map: 1 byte", ViewerWording.blockLine(MetaBlock(BlockKind.GAIN_MAP, "  ", 1), Formats::bytes))
    }

    @Test
    fun notesForNothingIncompleteAndHeic() {
        val empty = MetaListing.empty(PictureFormat.PNG)
        assertEquals(listOf(ViewerWording.NOTHING), ViewerWording.notes(empty, heic = false))
        assertEquals(listOf(ViewerWording.HEIC, ViewerWording.NOTHING), ViewerWording.notes(MetaListing.empty(PictureFormat.HEIF), heic = true))
        val cut = MetaListing(PictureFormat.JPEG, listOf(f(MetaGroup.CAMERA, "Make")), emptyList(), complete = false)
        assertEquals(listOf(ViewerWording.INCOMPLETE), ViewerWording.notes(cut, heic = false))
        assertEquals(listOf(ViewerWording.INCOMPLETE, ViewerWording.NOTHING_READ), ViewerWording.notes(empty.copy(complete = false), heic = false))
        val some = MetaListing(PictureFormat.JPEG, emptyList(), listOf(MetaBlock(BlockKind.THUMBNAIL, "thumbnail", 10)))
        assertEquals("a file with only a block is not \"nothing\"", emptyList<String>(), ViewerWording.notes(some, heic = false))
    }

    @Test
    fun noValueInASectionsText() {
        val s = ViewerWording.sections(MetaListing(PictureFormat.JPEG, listOf(MetaField(MetaGroup.IDENTITY, "Artist", "Author", "SECRET-VALUE")), emptyList()))
        assertFalse(s.toString().contains("SECRET-VALUE"))
        assertTrue(ViewerWording.infoDescription("IMG_1.jpg").contains("IMG_1.jpg"))
    }
}
