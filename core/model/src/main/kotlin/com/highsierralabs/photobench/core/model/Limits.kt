package com.highsierralabs.photobench.core.model

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The constants of architecture.md §5 in one place. Starting values: a change is logged in the owning plan. */
object Limits {
    /** PF-2: the most pixels a saved picture may have. */
    const val PIXEL_CAP: Long = 64_000_000

    /** The largest side a JPEG can have [M: libjpeg]. */
    const val MAX_SIDE: Int = 65_500
    const val MIN_CROP_PX: Double = 16.0
    const val STRAIGHTEN_MAX_DEG: Double = 45.0
    const val STRAIGHTEN_STEP_DEG: Double = 0.1
    const val DEFAULT_QUALITY: Int = 92
    const val QUALITY_FLOOR: Int = 40
    const val QUALITY_MAX: Int = 100
    const val DOWNSCALE_OFFER_QUALITY: Int = 80
    const val HEIC_COPY_QUALITY: Int = 95

    /** Or the window's long side, whichever is larger. */
    const val PREVIEW_LONG_SIDE: Int = 2048
    const val EMPTY_TOLERANCE: Int = 12
    const val EMPTY_FRACTION: Double = 0.99
    const val JOIN_MIN_CELLS: Int = 2
    const val JOIN_MAX_CELLS: Int = 9
    const val JOIN_MAX_GAP: Int = 1_000
    const val WIDE_MIN_WIDTH_DP: Int = 600
    const val SESSION_MAX_AGE_DAYS: Int = 7

    /** Target-size presets in bytes; 1 KB = 1000 bytes. */
    val TARGET_PRESETS_BYTES: List<Long> = listOf(500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000)
    const val SAVE_RELATIVE_PATH: String = "Pictures/Photo Bench/"
    const val CLEAN_SUFFIX: String = "_clean"

    /** Every fixture, and every file saved from one in a test, starts with this. */
    const val TEST_NAME_PREFIX: String = "pbtest_"

    // ------------------------------------------------------------ v1.6: the blur tool's areas (BL-1 to BL-8, §5's v1.6 rows).
    // A "share" is a fraction of the source's long side in source px, so one setting looks the same on any picture (D-44).

    /** A strength ([CoverEffect.Graded]) is a whole number in COVER_STRENGTH_MIN..COVER_STRENGTH_MAX. */
    const val COVER_STRENGTH_MIN: Int = 1
    const val COVER_STRENGTH_MAX: Int = 100
    const val COVER_STRENGTH_DEFAULT: Int = 50

    /** Gaussian: the blur radius (sigma) at strength 1 and at 100, shares. [CoverGeometry.scale] is their only reader. */
    const val COVER_GAUSSIAN_MIN_SHARE: Double = 0.012
    const val COVER_GAUSSIAN_MAX_SHARE: Double = 0.05

    /** Pixelate: the block's side at strength 1 and at 100, shares. */
    const val COVER_PIXELATE_MIN_SHARE: Double = 0.016
    const val COVER_PIXELATE_MAX_SHARE: Double = 0.06

    /** Frosted: how far a colour is thrown at strength 1 and at 100, shares. */
    const val COVER_FROSTED_MIN_SHARE: Double = 0.015
    const val COVER_FROSTED_MAX_SHARE: Double = 0.06

    /** Frosted: the grain's side at every strength, a share. */
    const val COVER_FROSTED_GRAIN_SHARE: Double = 0.0025

    /** Source px: for [CoverGeometry.scale] a smaller long side counts as this, or the weakest settings would be under a pixel or two. */
    const val COVER_MIN_LONG_SIDE: Int = 200

    /**
     * A shape's **size** is its extent across, 2 * halfHeight, in source px (CIRCLE, SQUARE, STAR: both ways; OVAL, BAR: the
     * short side). A new shape's size is this share of the source's **short** side.
     */
    const val COVER_DEFAULT_SIZE_SHARE: Double = 0.25

    /** The Size slider's range, shares of the source's **long** side. A FREEHAND area: of its longer extent. */
    const val COVER_MIN_SIZE_SHARE: Double = 0.02
    const val COVER_MAX_SIZE_SHARE: Double = 1.0

    /** An OVAL's or a BAR's **length** is halfWidth / halfHeight: the Length slider's range, and what a new one starts with. */
    const val COVER_MIN_LENGTH: Double = 1.0
    const val COVER_MAX_LENGTH: Double = 8.0
    const val COVER_OVAL_LENGTH: Double = 1.5
    const val COVER_BAR_LENGTH: Double = 4.0

    /** A STAR's inner radius as a fraction of its outer one. */
    const val COVER_STAR_INNER_RADIUS: Double = 0.5

    /** [CoverGeometry.freehand] drops a point nearer than this share to the one kept before it. */
    const val COVER_FREEHAND_STEP: Double = 0.001

    /** [CoverGeometry.freehand] refuses an outline that encloses less than a square with this side, a share. */
    const val COVER_FREEHAND_MIN_SIDE: Double = 0.005

    /** A turned area snaps to 0, 90, 180 or 270 degrees within this many degrees, as a text mark does (ED-12). */
    const val COVER_ROTATE_SNAP_DEG: Double = 4.0

    /** An effect tile's most cells a side; past it the cells grow (D-42). */
    const val COVER_TILE_MAX_CELLS: Int = 512

    /** What the tile store may keep: this many tiles or this many bytes, whichever is reached first. */
    const val COVER_TILE_STORE_MAX: Int = 16
    const val COVER_TILE_STORE_BYTES: Long = 8L * 1024 * 1024

    /**
     * The one cap formula for a single picture: k = min(1, sqrt(cap / pixels), maxSide / width, maxSide / height);
     * each side floored, at least 1. (A join is capped by T03's layout, which keeps gaps.) An empty size is returned as is.
     */
    fun capToPixels(size: IntSize, cap: Long = PIXEL_CAP, maxSide: Int = MAX_SIDE): IntSize {
        if (size.isEmpty) return size
        val w = size.width.toDouble()
        val h = size.height.toDouble()
        val k = min(min(1.0, sqrt(cap.toDouble() / size.pixels.toDouble())), min(maxSide / w, maxSide / h))
        if (k >= 1.0) return size
        // The 1e-9 keeps an exact product (65500 / 70000 * 70000) from flooring a pixel short.
        var nw = max(1, floor(w * k + 1e-9).toInt())
        var nh = max(1, floor(h * k + 1e-9).toInt())
        // Floating error can leave the product a pixel row over the cap: step down until it is not.
        while (nw.toLong() * nh.toLong() > cap && (nw > 1 || nh > 1)) {
            if (nw >= nh) nw-- else nh--
        }
        return IntSize(min(nw, maxSide), min(nh, maxSide))
    }
}
