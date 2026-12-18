package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal enum class HandleKind { SEAM, CROP }

/**
 * One drag handle on screen. It trims [edge] of cell [cell] (an index of doc.cells). [centre] is in viewport px; [along] is the
 * length of the edge it sits on, on screen (px), and [alongVertical] whether that edge runs top to bottom (LEFT and RIGHT).
 */
internal data class JoinHandle(val kind: HandleKind, val cell: Int, val edge: Edge, val centre: Vec2, val alongVertical: Boolean)

/** Where the handles go (plan §5 M3), pure. Numbers in dp are converted with density. */
internal object HandlePlacement {
    /** A handle sits this far inside the edge it trims. */
    const val INSET_DP: Float = 12f

    /** Handles are hidden on a cell side shorter than this on screen (plan §10). */
    const val MIN_SIDE_DP: Float = 64f

    /** The touch target's radius: 48 dp across. */
    const val TOUCH_RADIUS_DP: Float = 24f

    /**
     * Seam handles: one per cell per seam side (from T03's seam list), on the picture's facing edge (its dst rectangle) at the
     * middle of the part of that edge the seam covers, [INSET_DP] inside it, so the two handles of one seam sit side by side.
     * The selected cell's seam handles give way to its four cell-crop handles, one at the middle of each edge of its dst. A
     * handle whose edge (the seam's stretch of it for a seam handle) is shorter than [MIN_SIDE_DP] on screen is left out.
     * canvasToScreen must be a scale and a translation (the viewport's map).
     */
    fun place(doc: JoinDoc, layout: JoinLayout, canvasToScreen: Affine, density: Float, selected: Int?): List<JoinHandle> {
        val inset = INSET_DP * density
        val minSide = MIN_SIDE_DP * density
        val sx = abs(canvasToScreen.sx)
        val sy = abs(canvasToScreen.sy)
        val dst = HashMap<Int, IntRect>()
        for (p in layout.cells) dst[p.index] = p.dst
        val out = ArrayList<JoinHandle>()
        for (s in seams(doc, layout)) {
            for (side in listOf(s.a, s.b)) {
                if (side.cell == selected) continue
                val d = dst[side.cell] ?: continue
                if (s.vertical) {
                    // The stretch of the picture's edge the seam covers.
                    val y0 = max(s.y0, d.top).toDouble()
                    val y1 = min(s.y1, d.bottom).toDouble()
                    if ((y1 - y0) * sy < minSide) continue
                    val x = if (side.edge == Edge.RIGHT) d.right.toDouble() else d.left.toDouble()
                    val c = canvasToScreen.mapPoint(Vec2(x, (y0 + y1) / 2))
                    val inward = if (side.edge == Edge.RIGHT) -inset else inset
                    out += JoinHandle(HandleKind.SEAM, side.cell, side.edge, Vec2(c.x + inward, c.y), alongVertical = true)
                } else {
                    val x0 = max(s.x0, d.left).toDouble()
                    val x1 = min(s.x1, d.right).toDouble()
                    if ((x1 - x0) * sx < minSide) continue
                    val y = if (side.edge == Edge.BOTTOM) d.bottom.toDouble() else d.top.toDouble()
                    val c = canvasToScreen.mapPoint(Vec2((x0 + x1) / 2, y))
                    val inward = if (side.edge == Edge.BOTTOM) -inset else inset
                    out += JoinHandle(HandleKind.SEAM, side.cell, side.edge, Vec2(c.x, c.y + inward), alongVertical = false)
                }
            }
        }
        val sel = selected?.let { dst[it] }
        if (selected != null && sel != null) {
            val l = canvasToScreen.mapPoint(Vec2(sel.left.toDouble(), sel.top.toDouble()))
            val r = canvasToScreen.mapPoint(Vec2(sel.right.toDouble(), sel.bottom.toDouble()))
            val w = r.x - l.x
            val h = r.y - l.y
            val cx = (l.x + r.x) / 2
            val cy = (l.y + r.y) / 2
            if (h >= minSide) {
                out += JoinHandle(HandleKind.CROP, selected, Edge.LEFT, Vec2(l.x + inset, cy), alongVertical = true)
                out += JoinHandle(HandleKind.CROP, selected, Edge.RIGHT, Vec2(r.x - inset, cy), alongVertical = true)
            }
            if (w >= minSide) {
                out += JoinHandle(HandleKind.CROP, selected, Edge.TOP, Vec2(cx, l.y + inset), alongVertical = false)
                out += JoinHandle(HandleKind.CROP, selected, Edge.BOTTOM, Vec2(cx, r.y - inset), alongVertical = false)
            }
        }
        return out
    }

    /** The handle whose centre is nearest to p, if p is inside its touch target (radius px); overlapping targets: the nearest wins. */
    fun nearest(handles: List<JoinHandle>, p: Vec2, radiusPx: Double): JoinHandle? {
        var best: JoinHandle? = null
        var bestD = Double.MAX_VALUE
        for (h in handles) {
            val d = (h.centre - p).length
            if (d <= radiusPx && d < bestD) {
                best = h
                bestD = d
            }
        }
        return best
    }
}
