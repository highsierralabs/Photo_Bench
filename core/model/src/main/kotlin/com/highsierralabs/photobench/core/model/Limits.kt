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
