package com.highsierralabs.photobench.core.model.fixtures

import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat

/**
 * Which kinds of fabricated metadata a fixture carries. Fabricated values only: a made-up location, camera "TestCam T-1",
 * dates in 2001, and planted marker strings ([Planted]) so a test can check that no value leaks.
 *
 * The EXIF-borne kinds (gps, camera, dates, software, author, thumbnail, orientation) are written only when [exif] is set.
 */
data class FabricatedMeta(
    val exif: Boolean = true,
    val gps: Boolean = true,
    val camera: Boolean = true,
    val dates: Boolean = true,
    val software: Boolean = true,
    val author: Boolean = true,
    val thumbnail: Boolean = true,
    /** 1..8 written as the EXIF orientation tag; null writes none. */
    val orientation: Int? = null,
    val xmp: Boolean = true,
    val extendedXmp: Boolean = false,
    val iptc: Boolean = true,
    val comment: Boolean = true,
    /** APP11 "JP" JUMBF box with a "c2pa" label (PNG caBX, WebP "C2PA" chunk). */
    val contentCredentials: Boolean = false,
    /** APP2 MPF and ISO 21496-1 (PNG gmAP and gdAT). */
    val gainMapMetadata: Boolean = false,
) {
    init {
        require(orientation == null || orientation in 1..8) { "orientation must be 1..8 or null" }
    }

    /**
     * The kinds a JPEG or PNG made with this carries. An EXIF block with none of the named fields (only its version)
     * counts as OTHER. ORIENTATION only for 2..8.
     */
    val expectedKinds: Set<MetaKind>
        get() = buildSet {
            if (exif) {
                if (gps) add(MetaKind.LOCATION)
                if (camera) add(MetaKind.CAMERA)
                if (dates) add(MetaKind.DATES)
                if (software) add(MetaKind.SOFTWARE)
                if (author) add(MetaKind.AUTHOR)
                if (thumbnail) add(MetaKind.THUMBNAIL)
                if (orientation != null && orientation != 1) add(MetaKind.ORIENTATION)
                if (!gps && !camera && !dates && !software && !author && !thumbnail && (orientation == null || orientation == 1)) add(MetaKind.OTHER)
            }
            if (xmp || extendedXmp) add(MetaKind.XMP)
            if (iptc) add(MetaKind.IPTC)
            if (comment) add(MetaKind.COMMENTS)
            if (contentCredentials) add(MetaKind.CONTENT_CREDENTIALS)
            if (gainMapMetadata) add(MetaKind.HDR_GAIN_MAP)
        }

    /**
     * The kinds a file of this format made with this carries. WebP has no carrier for IPTC or comments, so
     * [WebpFixtures.container] writes neither. It has no MPF or ISO 21496-1 chunk either: gain-map metadata reaches a
     * WebP only as the `hdrgm:` namespace in the XMP packet, so HDR_GAIN_MAP is here when [gainMapMetadata] is set and an
     * XMP chunk is written ([xmp] or [extendedXmp]), and absent otherwise. JPEG and PNG equal [expectedKinds].
     */
    fun expectedKindsFor(format: PictureFormat): Set<MetaKind> = when (format) {
        PictureFormat.WEBP -> buildSet {
            addAll(expectedKinds - setOf(MetaKind.IPTC, MetaKind.COMMENTS, MetaKind.HDR_GAIN_MAP))
            if (gainMapMetadata && (xmp || extendedXmp)) add(MetaKind.HDR_GAIN_MAP)
        }
        else -> expectedKinds
    }

    companion object {
        /** Every kind, extended XMP, content credentials and gain-map metadata included; no orientation tag. */
        val FULL: FabricatedMeta = FabricatedMeta(extendedXmp = true, contentCredentials = true, gainMapMetadata = true)

        /** What a Pixel camera writes: EXIF (camera, dates, GPS, software, thumbnail), XMP and extended XMP, C2PA, gain-map data. */
        val ULTRA_HDR_LIKE: FabricatedMeta = FabricatedMeta(
            author = false, iptc = false, comment = false, extendedXmp = true, contentCredentials = true, gainMapMetadata = true,
        )

        val NONE: FabricatedMeta = FabricatedMeta(
            exif = false, gps = false, camera = false, dates = false, software = false, author = false, thumbnail = false,
            xmp = false, extendedXmp = false, iptc = false, comment = false, contentCredentials = false, gainMapMetadata = false,
        )
    }
}

/** The marker strings planted in fabricated metadata. A test checks that none of them reaches a saved file. */
object Planted {
    const val GPS: String = "PB-SECRET-GPS"
    const val CAMERA: String = "PB-SECRET-CAMERA"
    /** Dates are written as this (EXIF DateTime, DateTimeOriginal, DateTimeDigitized); PNG tIME holds the same instant. */
    const val DATE: String = "2001:02:03 04:05:06"
    const val SOFTWARE: String = "PB-SECRET-SOFTWARE"
    const val AUTHOR: String = "PB-SECRET-AUTHOR"
    const val XMP: String = "PB-SECRET-XMP"
    const val IPTC: String = "PB-SECRET-IPTC"
    const val COMMENT: String = "PB-SECRET-COMMENT"
    const val THUMBNAIL: String = "PB-SECRET-THUMB"
    const val C2PA: String = "PB-SECRET-C2PA"
    val ALL: List<String> = listOf(GPS, CAMERA, DATE, SOFTWARE, AUTHOR, XMP, IPTC, COMMENT, THUMBNAIL, C2PA)
}
