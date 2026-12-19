package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD

/**
 * Rows [top, bottom) of a region's result bitmap (M11), painted with the picture [plan] builds: the part of the source (or
 * of each join cell) those rows show. A request whose part of the source would pass [RegionPlan.BAND_PX] held at once is
 * cut into bands by [split], so a large request at a scale near 1 (Preview's whole picture at MAX_SIDE) never decodes
 * the whole source at once. Each band is clipped to its own whole rows, so every result pixel is painted exactly once,
 * from source pixels the same as one draw would use (the plan's margin covers the filtered draw's footprint).
 */
internal class RegionBand(val top: Int, val bottom: Int, val plan: Plan) {
    /** [parts]: what is decoded (one for a file, one a visible cell for a join, decoded one at a time). */
    class Plan(val parts: List<RegionPlan>, val make: (check: () -> Unit) -> PreparedPicture) {
        val heldPx: Long get() = parts.maxOfOrNull { it.heldPx } ?: 0L
    }

    override fun toString(): String = "RegionBand($top..$bottom, ${plan.parts.size} parts, held ${plan.heldPx} px)"

    companion object {
        /**
         * The bands of a [size] bitmap whose painted part is [visible] (bitmap px; null: nothing is painted). Bands that
         * show nothing of [visible] are left out (the painter's clip would leave them transparent anyway). A band is
         * halved while its plan holds more than [budgetPx] and it has more than one row.
         */
        fun split(size: IntSize, visible: RectD?, planner: (RectD) -> Plan, budgetPx: Long = RegionPlan.BAND_PX): List<RegionBand> {
            val out = ArrayList<RegionBand>()
            if (visible == null) return out
            fun go(top: Int, bottom: Int) {
                val seen = visible.intersect(RectD(0.0, top.toDouble(), size.width.toDouble(), bottom.toDouble())) ?: return
                val plan = planner(seen)
                if (plan.heldPx > budgetPx && bottom - top > 1) {
                    val mid = (top + bottom) / 2
                    go(top, mid)
                    go(mid, bottom)
                } else {
                    out += RegionBand(top, bottom, plan)
                }
            }
            go(0, size.height)
            return out
        }
    }
}
