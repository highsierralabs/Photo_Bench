package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaBlock
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing

/** One group of the viewer: its heading and its fields in the listing's order. [monospace] for XMP's text. */
internal data class ViewerSection(val group: MetaGroup, val heading: String, val fields: List<MetaField>, val monospace: Boolean) {
    /** Never a value: the viewer's values stay on screen. */
    override fun toString(): String = "ViewerSection($group, ${fields.size} fields)"
}

/**
 * Every sentence of the metadata viewer (OUT-8, T09 M5). Pure, so the wording and the order are unit-tested. Nothing here
 * logs, stores or copies a value.
 */
internal object ViewerWording {
    const val TITLE: String = "Metadata"
    const val READING: String = "Reading the metadata"
    const val FAILED: String = "This file could not be read."
    const val NOTHING: String = "No metadata found."
    const val NOTHING_READ: String = "No metadata was found in the part that could be read."
    const val INCOMPLETE: String = "This file could not be read to the end. What was read before that point is shown."
    const val HEIC: String = "Only what Android's own reader understands is shown. A HEIC file may carry more."
    const val BLOCKS: String = "Present, not shown"
    const val BLOCKS_NOTE: String = "These parts are in the file, but this app does not show what is in them."
    const val CLOSE: String = "Close metadata"

    const val XMP_NO_PROPERTIES: String = "No properties: the packet is only an empty frame."
    const val XMP_NO_TEXT: String = "No text: the packet is empty."

    /**
     * A line in plain words over an XMP field that holds nothing (v1.1 fixes 1.9): its markup with no property in it, or no
     * text at all (core/meta's "(empty)"). Null for a packet with content.
     */
    fun xmpNote(value: String): String? = when {
        // Blanked by Android (D-37): the value says so itself, and the content is unknown, not empty.
        com.highsierralabs.photobench.core.meta.MetaLister.isHiddenXmp(value) -> null
        value.isBlank() || value.trim() == "(empty)" -> XMP_NO_TEXT
        MetaDetail.isEmptyXmp(value) -> XMP_NO_PROPERTIES
        else -> null
    }

    /** The (i)'s content description. */
    fun infoDescription(name: String): String = "Metadata of $name"

    /** No else branch: a group added to core/model fails the compile here. */
    fun heading(group: MetaGroup): String = when (group) {
        MetaGroup.LOCATION -> "Location"
        MetaGroup.CAMERA -> "Camera and lens"
        MetaGroup.DATES -> "Dates and times"
        MetaGroup.CAPTURE -> "Capture settings"
        MetaGroup.IDENTITY -> "Serial numbers and owner"
        MetaGroup.SOFTWARE -> "Software"
        MetaGroup.EXIF_OTHER -> "Other EXIF fields"
        MetaGroup.IPTC -> "Press and caption data (IPTC)"
        MetaGroup.COMMENTS -> "Comments and descriptions"
        MetaGroup.XMP -> "Extra description data (XMP)"
    }

    /** The plain name of a block kind, used when the lister gave none. */
    fun kindName(kind: BlockKind): String = when (kind) {
        BlockKind.CONTENT_CREDENTIALS -> "Content credentials"
        BlockKind.GAIN_MAP -> "Ultra HDR gain map"
        BlockKind.MAKER_NOTES -> "Maker notes"
        BlockKind.THUMBNAIL -> "Thumbnail"
        BlockKind.UNKNOWN -> "Unknown data"
    }

    /** The groups that have fields, in MetaGroup order (empty groups left out). */
    fun sections(listing: MetaListing): List<ViewerSection> =
        listing.groups.map { g -> ViewerSection(g, heading(g), listing.fieldsIn(g), monospace = g == MetaGroup.XMP) }

    /** "Content credentials: 5.12 KB": the block's own name (first letter capitalised) and its size. */
    fun blockLine(block: MetaBlock, bytes: (Long) -> String): String {
        val name = block.name.trim().ifEmpty { kindName(block.kind) }.replaceFirstChar { it.uppercaseChar() }
        return "$name: ${bytes(block.bytes)}"
    }

    /** The lines above the groups: incomplete, the HEIC reader's limit, and "nothing found" when there is nothing. */
    fun notes(listing: MetaListing, heic: Boolean): List<String> = buildList {
        if (!listing.complete) add(INCOMPLETE)
        if (heic) add(HEIC)
        if (listing.isEmpty) add(if (listing.complete) NOTHING else NOTHING_READ)
    }
}
