package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD

/**
 * The rectangle [left, right) x [top, bottom) of a region's result bitmap (M11), painted with the picture [plan] builds: the
 * part of the source (or of each join cell) those pixels show. A request whose part of the source would pass
 * [RegionPlan.BAND_PX] held at once is cut into bands by [split], so a large request at a scale near 1 (Preview's whole
 * picture at MAX_SIDE) never decodes the whole source at once; bands are cut across columns as well as rows (review 7,
 * finding 10), so a straightened picture, whose result row is a long diagonal of the source, is bounded too. Each band is
 * clipped to its own whole pixels, so every result pixel is painted exactly once, from source pixels the same as one draw
 * would use (the plan's margin covers the filtered draw's footprint).
 */
internal class RegionBand(val left: Int, val top: Int, val right: Int, val bottom: Int, val plan: Plan) {
    /** [parts]: what is decoded (one for a file, one a visible cell for a join, decoded one at a time). */
    class Plan(val parts: List<RegionPlan>, val make: (check: () -> Unit) -> PreparedPicture) {
        val heldPx: Long get() = parts.maxOfOrNull { it.heldPx } ?: 0L
    }

    override fun toString(): String = "RegionBand($left..$right x $top..$bottom, ${plan.parts.size} parts, held ${plan.heldPx} px)"

    companion object {
        /**
         * The bands of a [size] bitmap whose painted part is [visible] (bitmap px; null: nothing is painted). Bands that
         * show nothing of [visible] are left out (the painter's clip would leave them transparent anyway). A band is
         * halved across the longer side of what it shows while its plan holds more than [budgetPx] and that side has more
         * than one pixel (else across the other side).
         */
        fun split(size: IntSize, visible: RectD?, planner: (RectD) -> Plan, budgetPx: Long = RegionPlan.BAND_PX): List<RegionBand> {
            val out = ArrayList<RegionBand>()
            if (visible == null) return out
            fun go(left: Int, top: Int, right: Int, bottom: Int) {
                val seen = visible.intersect(RectD(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())) ?: return
                val plan = planner(seen)
                val wide = right - left > 1
                val tall = bottom - top > 1
                if (plan.heldPx > budgetPx && (wide || tall)) {
                    if (wide && (seen.width >= seen.height || !tall)) {
                        val mid = (left + right) / 2
                        go(left, top, mid, bottom)
                        go(mid, top, right, bottom)
                    } else {
                        val mid = (top + bottom) / 2
                        go(left, top, right, mid)
                        go(left, mid, right, bottom)
                    }
                } else {
                    out += RegionBand(left, top, right, bottom, plan)
                }
            }
            go(0, 0, size.width, size.height)
            return out
        }
    }
}
