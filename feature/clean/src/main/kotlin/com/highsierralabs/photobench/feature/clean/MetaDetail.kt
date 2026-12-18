package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.model.BlockKind
import com.highsierralabs.photobench.core.model.MetaGroup
import com.highsierralabs.photobench.core.model.MetaListing

/**
 * What a card's summary may say beyond the report's kinds (v1.1 fixes, stranger 2 item 1.9): read from the same listing
 * the viewer shows and reduced to flags, so the summary claims no more than the file holds ("camera maker and model"
 * without "settings" when no capture setting is there; "an empty XMP packet" when that is all the XMP is). Flags only:
 * no value is kept, and toString names flags alone. The kinds (what the strip removes) stay core/meta's report.
 */
internal data class MetaDetail(
    val maker: Boolean = false,
    val model: Boolean = false,
    val lens: Boolean = false,
    val settings: Boolean = false,
    val serials: Boolean = false,
    val makerNotes: Boolean = false,
    /** Every XMP packet in the file holds no property (`<rdf:RDF/>` and its wrappers only). */
    val xmpEmpty: Boolean = false,
    /**
     * An XMP packet arrived blanked by Android, all of it or in part (D-37; core/meta's MetaLister.isHiddenXmp): its content
     * is unknown, so it is never "empty".
     */
    val xmpHidden: Boolean = false,
    /** The viewer would show nothing: no field, no block, and the file was read to its end. */
    val nothing: Boolean = false,
) {
    companion object {
        private val LENS_KEYS = setOf("LensMake", "LensModel", "LensSpecification")
        private val SERIAL_KEYS = setOf("BodySerialNumber", "LensSerialNumber", "ImageUniqueID")

        /** PNG text keywords core/meta reports as CAMERA ("Source": the device that made the picture). */
        private fun isPngSource(key: String): Boolean = key.startsWith("PNG:") && key.substringAfterLast(':') == "Source"

        fun of(listing: MetaListing): MetaDetail {
            val f = listing.fields
            val keys = f.map { it.key }.toSet()
            val xmp = f.filter { it.group == MetaGroup.XMP }
            return MetaDetail(
                maker = "Make" in keys,
                model = "Model" in keys || f.any { isPngSource(it.key) },
                lens = keys.any { it in LENS_KEYS },
                settings = f.any { it.group == MetaGroup.CAPTURE },
                serials = keys.any { it in SERIAL_KEYS },
                makerNotes = listing.blocks.any { it.kind == BlockKind.MAKER_NOTES },
                xmpEmpty = xmp.isNotEmpty() && xmp.all { !MetaLister.isHiddenXmp(it.value) && isEmptyXmp(it.value) },
                xmpHidden = xmp.any { MetaLister.isHiddenXmp(it.value) },
                nothing = listing.isEmpty && listing.complete,
            )
        }

        private val WRAPPERS = listOf(
            Regex("<\\?xpacket[^>]*\\?>"),
            Regex("</?x:xmpmeta[^>]*>"),
            Regex("</?rdf:RDF[^>]*>"),
        )
        private const val PLAIN_ATTRS = "((\\s+(rdf:about|xmlns(:[\\w.-]+)?)\\s*=\\s*(\"[^\"]*\"|'[^']*'))*)\\s*"
        private val EMPTY_DESCRIPTION = Regex("<rdf:Description$PLAIN_ATTRS/>")
        private val EMPTY_DESCRIPTION_PAIR = Regex("<rdf:Description$PLAIN_ATTRS>\\s*</rdf:Description>")

        /**
         * True when an XMP packet's text holds no property: blank, the lister's "(empty)", or only the xpacket, xmpmeta,
         * RDF and empty Description wrappers (with their namespace attributes). A Description that carries attributes
         * other than about and xmlns ones holds properties, so it is not empty.
         */
        fun isEmptyXmp(text: String): Boolean {
            var s = text.trim()
            if (s.isEmpty() || s == "(empty)") return true
            s = s.replace(EMPTY_DESCRIPTION, "").replace(EMPTY_DESCRIPTION_PAIR, "")
            for (w in WRAPPERS) s = s.replace(w, "")
            return s.isBlank()
        }
    }
}
