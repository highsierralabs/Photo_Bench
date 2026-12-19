package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * What the region renderer (M11, ED-10, ED-11) decodes of one stored file (pure): [rect] in stored px, decoded by
 * `BitmapRegionDecoder` at [sampleSize], then [halvings] exact halvings, in strips of [stripRows] stored rows.
 *
 * [rect] is aligned outward to [align] (the reduction `sampleSize shl halvings`, at least 16 for JPEG and HEIF, whose
 * blocks are 8 or 16 px) and clamped to the stored picture, so its 2x2 halving blocks are the very blocks the export's
 * whole-picture chain ([Bitmaps.decodeReduced]) averages: the reduced bitmap is the export's for that rectangle. A strip's
 * rows are a multiple of the reduction, so halving strip by strip gives the same pixels as halving the whole rectangle;
 * only one strip is decoded at a time.
 */
data class RegionPlan(
    val stored: IntSize,
    val rect: IntRect,
    val sampleSize: Int,
    val halvings: Int,
    val stripRows: Int,
) {
    /** Stored px per reduced px. */
    val reduction: Int get() = sampleSize shl halvings

    val stripCount: Int get() = (rect.height + stripRows - 1) / stripRows

    /** Strip i in stored px (the last may be shorter). */
    fun strip(i: Int): IntRect {
        require(i in 0 until stripCount) { "strip $i of $stripCount" }
        val top = rect.top + i * stripRows
        return IntRect(rect.left, top, rect.right, min(rect.bottom, top + stripRows))
    }

    /** Decoded px of one strip at the sample (the most held at once before halving), the first strip's being the largest. */
    val largestDecodePx: Long get() = ceilDiv(rect.width, sampleSize).toLong() * ceilDiv(min(stripRows, rect.height), sampleSize)

    /** Decoded px over every strip. */
    val totalDecodePx: Long get() = ceilDiv(rect.width, sampleSize).toLong() * (0 until stripCount).sumOf { ceilDiv(strip(it).height, sampleSize).toLong() }

    /**
     * Pixels held at once while this plan is decoded: the whole decode when there is no halving (one strip), else one strip
     * plus the reduced bitmap the strips are copied into.
     */
    val heldPx: Long get() = if (halvings == 0) totalDecodePx else largestDecodePx + totalDecodePx / (1L shl (2 * halvings))

    companion object {
        /** A strip's decoded pixels at most (starting value, plan §10): 4 MP, 16 MB at ARGB_8888. */
        const val STRIP_PX: Long = 4_000_000

        /**
         * What one band of the result may hold decoded at once (starting value, plan §10): 8 MP, 32 MB. A request whose
         * part of the source passes it is rendered in horizontal bands of the result, each decoding only its own part.
         */
        const val BAND_PX: Long = 8_000_000

        /** Margin round the needed rectangle, in reduced px, for the filtered last draw. */
        const val MARGIN_REDUCED_PX: Int = 2

        /**
         * The plan for the part [uprightNeeded] (upright source px) of [ref] at [scale] (output px per source px, the
         * export's `ReductionPlan.axisScale`), or null when that part misses the picture.
         */
        fun of(ref: SourceRef.File, uprightNeeded: RectD, scale: Double, stripBudgetPx: Long = STRIP_PX, minSample: Int = 1): RegionPlan? =
            of(ref.format, ref.orientation, ref.size, uprightNeeded, scale, stripBudgetPx, minSample)

        /**
         * [minSample] (a power of two, review 7 finding 10): the decoder's sample at least this, the halvings reduced so the
         * reduction stays the export's where it can ([RegionPlanner.coarseSample] chooses it; 1 keeps the export's chain).
         */
        fun of(
            format: PictureFormat, orientation: Int, upright: IntSize, uprightNeeded: RectD, scale: Double,
            stripBudgetPx: Long = STRIP_PX, minSample: Int = 1,
        ): RegionPlan? {
            if (upright.isEmpty) return null
            val stored = OrientationMatrix.storedSize(orientation, upright)
            val plan = coarsened(ReductionPlan.plan(stored, format, scale), minSample)
            val r = plan.reduction
            val m = (MARGIN_REDUCED_PX * r).toDouble()
            val grown = RectD(uprightNeeded.left - m, uprightNeeded.top - m, uprightNeeded.right + m, uprightNeeded.bottom + m)
            val up = grown.intersect(RectD.of(upright)) ?: return null
            val st = OrientationMatrix.uprightToStored(orientation, stored).mapRect(up)
            val align = if (format == PictureFormat.JPEG || format == PictureFormat.HEIF) max(r, 16) else r
            val l = (floor(st.left / align).toInt() * align).coerceIn(0, stored.width)
            val t = (floor(st.top / align).toInt() * align).coerceIn(0, stored.height)
            val rt = (ceil(st.right / align).toInt() * align).coerceIn(0, stored.width)
            val b = (ceil(st.bottom / align).toInt() * align).coerceIn(0, stored.height)
            if (rt <= l || b <= t) return null
            val rect = IntRect(l, t, rt, b)
            val rows = if (plan.halvings == 0) rect.height else {
                // Rows a multiple of the reduction r (and of align, so every strip starts on a block), within the budget.
                val decodedWidth = ceilDiv(rect.width, plan.sampleSize).toLong()
                val budgetRows = (stripBudgetPx / max(1L, decodedWidth)) * plan.sampleSize
                val unit = max(r, align)
                max(unit.toLong(), budgetRows / unit * unit).coerceAtMost(rect.height.toLong()).toInt()
            }
            return RegionPlan(stored, rect, plan.sampleSize, plan.halvings, max(1, rows))
        }

        /** [p] with its sample raised to [minSample], keeping its reduction where the halvings allow. */
        private fun coarsened(p: ReductionPlan, minSample: Int): ReductionPlan {
            if (minSample <= p.sampleSize) return p
            var h = 0
            while ((minSample shl (h + 1)) <= p.reduction) h++
            return ReductionPlan(minSample, h, p.finalFactor * (minSample shl h).toDouble() / p.reduction)
        }

        private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b
    }
}
