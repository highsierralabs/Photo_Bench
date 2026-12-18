package com.highsierralabs.photobench.core.model

import com.highsierralabs.photobench.core.model.fixtures.ViewerFixtures
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class MetaListingTest {
    private fun f(group: MetaGroup, key: String, value: String) = MetaField(group, key, key, value)

    @Test fun groupsComeInDisplayOrderAndEmptyOnesAreLeftOut() {
        val l = MetaListing(
            PictureFormat.JPEG,
            listOf(f(MetaGroup.XMP, "XMP", "x"), f(MetaGroup.CAMERA, "Make", "m"), f(MetaGroup.LOCATION, "GPSLatitude", "1"), f(MetaGroup.CAMERA, "Model", "n")),
            listOf(MetaBlock(BlockKind.THUMBNAIL, "thumbnail", 10)),
        )
        assertEquals(listOf(MetaGroup.LOCATION, MetaGroup.CAMERA, MetaGroup.XMP), l.groups)
        assertEquals(listOf("Make", "Model"), l.fieldsIn(MetaGroup.CAMERA).map { it.key })
        assertEquals(emptyList<MetaField>(), l.fieldsIn(MetaGroup.IPTC))
        assertFalse(l.isEmpty)
        assertTrue(MetaListing.empty(PictureFormat.HEIF).isEmpty)
        assertEquals(PictureFormat.HEIF, MetaListing.empty(PictureFormat.HEIF).format)
        assertTrue(MetaListing.empty(PictureFormat.PNG).complete)
        assertFalse(MetaListing(PictureFormat.PNG, emptyList(), listOf(MetaBlock(BlockKind.UNKNOWN, "chunk", 12))).isEmpty)
        assertEquals(
            listOf("LOCATION", "CAMERA", "DATES", "CAPTURE", "IDENTITY", "SOFTWARE", "EXIF_OTHER", "IPTC", "COMMENTS", "XMP"),
            MetaGroup.entries.map { it.name },
        )
    }

    @Test fun toStringCarriesNoValue() {
        for (file in listOf(ViewerFixtures.png(PngBase.bytes), ViewerFixtures.webp(ByteArray(10), 4, 4))) {
            val listing = ViewerPlanted.listing(file)
            val texts = listOf(listing.toString()) + listing.fields.map { it.toString() } + listing.copy(complete = false).toString()
            for (t in texts) {
                for (s in ViewerPlanted.STRINGS) assertFalse("\"$t\" carries a planted value", t.contains(s))
                for (field in listing.fields) assertFalse("\"$t\" carries ${field.key}'s value", t.contains(field.value))
            }
            assertEquals("MetaListing(format=${file.format}, fields=${listing.fields.size}, blocks=${listing.blocks.size}, complete=true)", listing.toString())
        }
        assertEquals("MetaField(group=CAMERA, key=Make, label=Camera maker)", MetaField(MetaGroup.CAMERA, "Make", "Camera maker", "Secret").toString())
    }

    @Test fun aListerIsAFunction() {
        val lister = MetadataLister { open, format -> open().use { MetaListing(format, listOf(f(MetaGroup.COMMENTS, "COM", "${it.read()}")), emptyList()) } }
        assertEquals("7", lister.list({ ByteArrayInputStream(byteArrayOf(7)) }, PictureFormat.JPEG).fields.single().value)
    }

    /** A real PNG is not needed for the toString check; a structural one with an IDAT is. */
    private object PngBase {
        val bytes: ByteArray = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
            byteArrayOf(0, 0, 0, 0) + "IDAT".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0x35, 0xAF.toByte(), 0x06, 0x1E)
    }
}
