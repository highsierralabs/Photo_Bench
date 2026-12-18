package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1 fixes 1.9: the summary's flags from a listing (keys, groups and blocks only; values only to tell an empty XMP). */
class MetaDetailTest {
    private fun f(group: MetaGroup, key: String, value: String = "v") = MetaField(group, key, key, value)
    private fun listing(vararg fields: MetaField, blocks: List<MetaBlock> = emptyList(), complete: Boolean = true) =
        MetaListing(PictureFormat.JPEG, fields.toList(), blocks, complete)

    @Test
    fun theStrangersPicture() {
        // Maker and model, a date, an orientation, a comment and an empty XMP packet: no settings, no XMP content.
        val d = MetaDetail.of(
            listing(
                f(MetaGroup.CAMERA, "Make"), f(MetaGroup.CAMERA, "Model"), f(MetaGroup.DATES, "DateTime"),
                f(MetaGroup.EXIF_OTHER, "Orientation"), f(MetaGroup.COMMENTS, "COM"), f(MetaGroup.XMP, "XMP", "(empty)"),
                blocks = listOf(MetaBlock(BlockKind.GAIN_MAP, "Gain map image", 930)),
            ),
        )
        assertEquals(MetaDetail(maker = true, model = true, xmpEmpty = true), d)
        assertEquals("camera maker and model", MetaWording.camera(d))
    }

    @Test
    fun partsOfTheCamera() {
        val d = MetaDetail.of(
            listing(
                f(MetaGroup.CAMERA, "LensModel"), f(MetaGroup.CAPTURE, "FNumber"), f(MetaGroup.IDENTITY, "BodySerialNumber"),
                blocks = listOf(MetaBlock(BlockKind.MAKER_NOTES, "Maker notes", 64)),
            ),
        )
        assertEquals(MetaDetail(lens = true, settings = true, serials = true, makerNotes = true), d)
        assertTrue(MetaDetail.of(listing(f(MetaGroup.COMMENTS, "PNG:tEXt:Source"))).model)
        assertFalse(MetaDetail.of(listing(f(MetaGroup.COMMENTS, "PNG:tEXt:Comment"))).model)
    }

    @Test
    fun emptyXmp() {
        val wrapped = "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" +
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"/></x:xmpmeta><?xpacket end=\"w\"?>"
        assertTrue(MetaDetail.isEmptyXmp(""))
        assertTrue(MetaDetail.isEmptyXmp("(empty)"))
        assertTrue(MetaDetail.isEmptyXmp("<rdf:RDF/>"))
        assertTrue(MetaDetail.isEmptyXmp(wrapped))
        assertTrue(MetaDetail.isEmptyXmp("<rdf:RDF><rdf:Description rdf:about=\"\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"/></rdf:RDF>"))
        assertTrue(MetaDetail.isEmptyXmp("<rdf:RDF>\n <rdf:Description rdf:about=''>\n </rdf:Description>\n</rdf:RDF>"))
        assertFalse(MetaDetail.isEmptyXmp("<rdf:RDF><rdf:Description rdf:about=\"\" xmp:CreatorTool=\"x\"/></rdf:RDF>"))
        assertFalse(MetaDetail.isEmptyXmp("<rdf:RDF><rdf:Description><dc:title>t</dc:title></rdf:Description></rdf:RDF>"))
        // One packet with content is enough for "extra description data".
        assertFalse(MetaDetail.of(listing(f(MetaGroup.XMP, "XMP", "(empty)"), f(MetaGroup.XMP, "XMP:extended", "<rdf:RDF><a/></rdf:RDF>"))).xmpEmpty)
        // No XMP field at all (an incomplete read) is not "empty".
        assertFalse(MetaDetail.of(listing(complete = false)).xmpEmpty)
    }

    @Test
    fun nothingOnlyWhenReadToTheEnd() {
        assertTrue(MetaDetail.of(listing()).nothing)
        assertFalse(MetaDetail.of(listing(complete = false)).nothing)
        assertFalse(MetaDetail.of(listing(blocks = listOf(MetaBlock(BlockKind.UNKNOWN, "APP9", 12)))).nothing)
    }
}
