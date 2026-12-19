package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.seams
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** SEAM: a seam side (JN-6). CROP: the selected cell's four (JN-6). END: an outer edge of the join (JN-8, v1.1). */
internal enum class HandleKind { SEAM, CROP, END }

/**
 * One drag handle on screen. It trims [edge] of cell [cell] (an index of doc.cells). [centre] is in viewport px;
 * [alongVertical] whether the edge it sits on runs top to bottom (LEFT and RIGHT); [lengthPx] the pill's length on screen
 * (it follows the edge's length, [HandlePlacement.pillLengthDp]).
 */
internal data class JoinHandle(
    val kind: HandleKind,
    val cell: Int,
    val edge: Edge,
    val centre: Vec2,
    val alongVertical: Boolean,
    val lengthPx: Double = 0.0,
)

/** Where the handles go (plan §5 M3, M7), pure. Numbers in dp are converted with density. */
internal object HandlePlacement {
    /** A handle's centre sits this far inside the edge it trims: the pill hugs the edge (v1.1 fixes, P 3.3). */
    const val INSET_DP: Float = 6f

    /**
     * A handle is drawn, and active, only on an edge at least this long on screen (the seam's stretch of it for a seam
     * handle) and on a picture at least [MIN_DEPTH_DP] deep across it. Below that it is neither drawn nor hit (v1.1 fixes,
     * R1; it was 64 dp, which hid every top and bottom handle of a column of screenshots on a phone). It must also have
     * range: see [range] (an untrimmed edge of a picture under [KEEP_DP] deep has none until the user zooms in).
     */
    const val MIN_EDGE_DP: Float = 24f
    const val MIN_DEPTH_DP: Float = 16f

    /** A handle drag keeps at least this much of its picture on screen, at the drag's start (R2; with [Drags]' share). */
    const val KEEP_DP: Double = 24.0

    /** [KEEP_DP] in canvas px at screenPerCanvas screen px per canvas px: what a drag started at this zoom keeps. */
    fun keepCanvasPx(density: Float, screenPerCanvas: Double): Double =
        if (screenPerCanvas > 0.0) KEEP_DP * density / screenPerCanvas else 0.0

    /** NOW: a drag started at this zoom moves the edge. ZOOM: only a closer zoom gives it room. NONE: at no zoom. */
    private enum class Range { NOW, ZOOM, NONE }

    /**
     * Whether a handle on [edge] of [cell] can move (review round 1, finding 5): when the drag's floor ([TrimDrag.floorLimit],
     * with keepCanvas from [keepCanvasPx], the very floor [CutDrag] gets) lies above the edge's trim. So a handle that is
     * shown always has range, and the show rule and the drag's floor are one computation. Since v1.2 (JN-9) a drag only cuts
     * further in from the edge as it stands (a part already cut comes back by Undo or Reset), so a trimmed edge has no range
     * of its own any more (in v1.1 it could always untrim).
     */
    private fun range(doc: JoinDoc, layout: JoinLayout, cell: Int, edge: Edge, keepCanvas: Double): Range {
        val t = doc.cells.getOrNull(cell)?.trim?.of(edge) ?: return Range.NONE
        if (TrimDrag.floorLimit(doc, cell, edge, layout, keepCanvas) > t) return Range.NOW
        return if (TrimDrag.floorLimit(doc, cell, edge, layout, 0.0) > t) Range.ZOOM else Range.NONE
    }

    /** The pill's length: a quarter of its edge, from [PILL_MIN_DP] to [PILL_MAX_DP]; 7 dp thin. */
    const val PILL_MIN_DP: Double = 14.0
    const val PILL_MAX_DP: Double = 28.0
    const val PILL_THIN_DP: Float = 7f

    fun pillLengthDp(edgeDp: Double): Double = (edgeDp * 0.25).coerceIn(PILL_MIN_DP, PILL_MAX_DP)

    /** The touch target's radius: 48 dp across. */
    const val TOUCH_RADIUS_DP: Float = 24f

    /**
     * Seam handles: one per cell per seam side (from T03's seam list), on the picture's facing edge (its dst rectangle) at the
     * middle of the part of that edge the seam covers, [INSET_DP] inside it, so the two handles of one seam sit side by side
     * and the seam line itself divides their targets (the nearest centre wins). The selected cell's seam handles give way to
     * its four cell-crop handles, one at the middle of each edge of its dst. A handle without room (see [MIN_EDGE_DP]) is
     * left out; [dropped] counts those. End handles (JN-8): see [outerEdges]; each sits like a seam handle, on the picture's
     * edge (its dst: in fit mode the letterboxed picture's edge, not the slot's) at the middle, [INSET_DP] inside.
     * canvasToScreen must be a scale and a translation (the viewport's map).
     */
    fun place(doc: JoinDoc, layout: JoinLayout, canvasToScreen: Affine, density: Float, selected: Int?): List<JoinHandle> =
        candidates(doc, layout, canvasToScreen, density, selected).filter { it.second }.map { it.first }

    /** How many handles [place] left out for lack of room (the screen then says to zoom in). */
    fun dropped(doc: JoinDoc, layout: JoinLayout, canvasToScreen: Affine, density: Float, selected: Int?): Int =
        candidates(doc, layout, canvasToScreen, density, selected).count { !it.second }

    /** Every handle the join has, each with whether it has room on screen. */
    private fun candidates(doc: JoinDoc, layout: JoinLayout, canvasToScreen: Affine, density: Float, selected: Int?): List<Pair<JoinHandle, Boolean>> {
        val inset = INSET_DP * density
        val minEdge = MIN_EDGE_DP * density
        val minDepth = MIN_DEPTH_DP * density
        val sx = abs(canvasToScreen.sx)
        val sy = abs(canvasToScreen.sy)
        val dst = HashMap<Int, IntRect>()
        for (p in layout.cells) dst[p.index] = p.dst
        val out = ArrayList<Pair<JoinHandle, Boolean>>()
        // The floor a drag started now would get (GestureController.start passes the same share), in canvas px of layout.
        val keepNow = keepCanvasPx(density, sx)
        fun add(kind: HandleKind, cell: Int, edge: Edge, centre: Vec2, vertical: Boolean, edgePx: Double, depthPx: Double) {
            val range = range(doc, layout, cell, edge, keepNow)
            // No range at any zoom: nothing to reach, so neither shown nor counted for the zoom hint (review round 1, 5).
            if (range == Range.NONE) return
            val len = pillLengthDp(edgePx / density) * density
            out += JoinHandle(kind, cell, edge, centre, vertical, len) to (edgePx >= minEdge && depthPx >= minDepth && range == Range.NOW)
        }
        for (s in seams(doc, layout)) {
            for (side in listOf(s.a, s.b)) {
                if (side.cell == selected) continue
                val d = dst[side.cell] ?: continue
                if (s.vertical) {
                    // The stretch of the picture's edge the seam covers.
                    val y0 = max(s.y0, d.top).toDouble()
                    val y1 = min(s.y1, d.bottom).toDouble()
                    val x = if (side.edge == Edge.RIGHT) d.right.toDouble() else d.left.toDouble()
                    val c = canvasToScreen.mapPoint(Vec2(x, (y0 + y1) / 2))
                    val inward = if (side.edge == Edge.RIGHT) -inset else inset
                    add(HandleKind.SEAM, side.cell, side.edge, Vec2(c.x + inward, c.y), true, (y1 - y0) * sy, d.width * sx)
                } else {
                    val x0 = max(s.x0, d.left).toDouble()
                    val x1 = min(s.x1, d.right).toDouble()
                    val y = if (side.edge == Edge.BOTTOM) d.bottom.toDouble() else d.top.toDouble()
                    val c = canvasToScreen.mapPoint(Vec2((x0 + x1) / 2, y))
                    val inward = if (side.edge == Edge.BOTTOM) -inset else inset
                    add(HandleKind.SEAM, side.cell, side.edge, Vec2(c.x, c.y + inward), false, (x1 - x0) * sx, d.height * sy)
                }
            }
        }
        fun edgeHandle(kind: HandleKind, cell: Int, edge: Edge, d: IntRect) {
            val l = canvasToScreen.mapPoint(Vec2(d.left.toDouble(), d.top.toDouble()))
            val r = canvasToScreen.mapPoint(Vec2(d.right.toDouble(), d.bottom.toDouble()))
            val w = r.x - l.x
            val h = r.y - l.y
            val cx = (l.x + r.x) / 2
            val cy = (l.y + r.y) / 2
            when (edge) {
                Edge.LEFT -> add(kind, cell, edge, Vec2(l.x + inset, cy), true, h, w)
                Edge.RIGHT -> add(kind, cell, edge, Vec2(r.x - inset, cy), true, h, w)
                Edge.TOP -> add(kind, cell, edge, Vec2(cx, l.y + inset), false, w, h)
                Edge.BOTTOM -> add(kind, cell, edge, Vec2(cx, r.y - inset), false, w, h)
            }
        }
        for ((cell, edge) in outerEdges(doc, layout)) {
            if (cell == selected) continue
            val d = dst[cell] ?: continue
            edgeHandle(HandleKind.END, cell, edge, d)
        }
        val sel = selected?.let { dst[it] }
        if (selected != null && sel != null) {
            for (e in listOf(Edge.LEFT, Edge.RIGHT, Edge.TOP, Edge.BOTTOM)) edgeHandle(HandleKind.CROP, selected, e, sel)
        }
        return out
    }

    /**
     * The edges that get an end handle (JN-8), as (cell index, edge), read from the layout's slots, never from index
     * arithmetic (AGENTS.md: the rows depend on the mode). An edge is outer when its slot lies on the content's outer
     * boundary: the least left and top and the greatest right and bottom over every slot, the empty ones included, so an
     * edge facing an empty slot is not outer. A row (one grid row) keeps only LEFT and RIGHT (its first picture's left
     * edge and its last's right), a column (one grid column) only TOP and BOTTOM; any other grid every outer edge.
     */
    fun outerEdges(doc: JoinDoc, layout: JoinLayout): List<Pair<Int, Edge>> {
        if (layout.cells.isEmpty()) return emptyList()
        val slots = layout.cells.map { it.slot } + layout.emptySlots
        val minL = slots.minOf { it.left }
        val minT = slots.minOf { it.top }
        val maxR = slots.maxOf { it.right }
        val maxB = slots.maxOf { it.bottom }
        val allowed = when {
            doc.grid.rows == 1 -> setOf(Edge.LEFT, Edge.RIGHT)
            doc.grid.cols == 1 -> setOf(Edge.TOP, Edge.BOTTOM)
            else -> Edge.values().toSet()
        }
        val out = ArrayList<Pair<Int, Edge>>()
        for (p in layout.cells.sortedBy { it.index }) {
            if (p.index !in doc.cells.indices) continue
            val s = p.slot
            for (e in Edge.values()) {
                if (e !in allowed) continue
                val outer = when (e) {
                    Edge.LEFT -> s.left == minL
                    Edge.TOP -> s.top == minT
                    Edge.RIGHT -> s.right == maxR
                    Edge.BOTTOM -> s.bottom == maxB
                }
                if (outer) out += p.index to e
            }
        }
        return out
    }

    /**
     * The back gesture's exclusion for the handles near the window's side edges (AGENTS.md: cover each handle's edge
     * strip, within 180 dp a side), in viewport px. A handle whose target (centre plus or minus [half]) comes within [zone]
     * of the left edge ([leftEdge], the window's left in viewport px) gets a strip from that edge to the far side of its
     * target, 2 * half tall, clipped to [view]'s height; the same on the right. Only a handle whose target overlaps [view]
     * (the viewport, in its own px) counts, and a side's handles are served nearest the edge first (end and crop handles
     * before seam handles at an equal distance), each charged its clipped height, until the side holds [cap]; the rest go
     * without (review round 1, finding 6: off-screen handles in cell order spent it before a visible one at the edge). A
     * handle away from both edges needs none. A null view counts every handle.
     */
    fun exclusions(handles: List<JoinHandle>, leftEdge: Double, rightEdge: Double, zone: Double, half: Double, cap: Double, view: RectD? = null): List<RectD> {
        val out = ArrayList<RectD>()
        val vTop = view?.top ?: Double.NEGATIVE_INFINITY
        val vBottom = view?.bottom ?: Double.POSITIVE_INFINITY
        val vLeft = view?.left ?: Double.NEGATIVE_INFINITY
        val vRight = view?.right ?: Double.POSITIVE_INFINITY
        val onScreen = handles.filter {
            it.centre.y + half > vTop && it.centre.y - half < vBottom && it.centre.x + half > vLeft && it.centre.x - half < vRight
        }
        fun serve(qualifies: (JoinHandle) -> Boolean, distance: (JoinHandle) -> Double, strip: (JoinHandle, Double, Double) -> RectD) {
            var used = 0.0
            val order = onScreen.filter(qualifies).sortedWith(compareBy<JoinHandle>({ distance(it) }, { if (it.kind == HandleKind.SEAM) 1 else 0 }))
            for (h in order) {
                val top = max(h.centre.y - half, vTop)
                val bottom = min(h.centre.y + half, vBottom)
                val tall = bottom - top
                if (tall <= 0.0 || used + tall > cap + 1e-6) continue
                out += strip(h, top, bottom)
                used += tall
            }
        }
        serve({ it.centre.x - half < leftEdge + zone }, { it.centre.x - leftEdge }) { h, t, b -> RectD(leftEdge, t, h.centre.x + half, b) }
        serve({ it.centre.x + half > rightEdge - zone }, { rightEdge - it.centre.x }) { h, t, b -> RectD(h.centre.x - half, t, rightEdge, b) }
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
