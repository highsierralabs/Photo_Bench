package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.fillForDrag
import com.highsierralabs.photobench.core.join.trimForDrag
import com.highsierralabs.photobench.core.join.trimLimits
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Trim

internal fun Trim.of(edge: Edge): Int = when (edge) {
    Edge.LEFT -> left
    Edge.TOP -> top
    Edge.RIGHT -> right
    Edge.BOTTOM -> bottom
}

internal fun Trim.with(edge: Edge, value: Int): Trim = when (edge) {
    Edge.LEFT -> copy(left = value)
    Edge.TOP -> copy(top = value)
    Edge.RIGHT -> copy(right = value)
    Edge.BOTTOM -> copy(bottom = value)
}

/**
 * One handle drag (a seam handle, an end handle or a cell-crop handle, JN-6, JN-8). The trim comes from T03's trimForDrag
 * with the total delta since the finger went down, in canvas px of the start layout, so it does not drift as the layout
 * re-flows. When the trim reaches a limit (0, or the floor below) the start is rebased there (the clamped doc becomes the
 * base and the delta resets, T03's note), so that a reversal answers at once; the start layout is kept for the whole gesture.
 *
 * The floor (v1.1 fixes, R2): a drag keeps at least [KEEP_SHARE] of the picture's side and at least [keepCanvasPx] canvas px
 * of the start layout (the screen gives the px that make [HandlePlacement.KEEP_DP] at the drag's start), so a picture is
 * never trimmed to a sliver that the screen cannot show and the file still holds; removing a picture is Remove's job. A trim
 * already past the floor (from "Trim empty space" or an older doc) is kept, never pushed back. The doc is what the screen
 * draws and the export saves, so the two agree.
 */
internal class TrimDrag(
    val startDoc: JoinDoc,
    val cell: Int,
    val edge: Edge,
    val startLayout: JoinLayout,
    keepCanvasPx: Double = 0.0,
) {
    private val limit = floorLimit(startDoc, cell, edge, startLayout, keepCanvasPx)
    private var base = startDoc
    private var baseDelta = 0.0

    /** The doc for the finger at totalDelta (canvas px of the start layout, positive right or down). */
    fun update(totalDelta: Double): JoinDoc {
        if (!totalDelta.isFinite()) return base
        var next = trimForDrag(base, cell, edge, totalDelta - baseDelta, startLayout)
        val c = next.cells.getOrNull(cell) ?: return next
        var v = c.trim.of(edge)
        if (v > limit) {
            v = limit
            next = next.copy(cells = next.cells.toMutableList().also { it[cell] = c.copy(trim = c.trim.with(edge, v)) })
        }
        if (v <= 0 || v >= limit) {
            base = next
            baseDelta = totalDelta
        }
        return next
    }

    companion object {
        /** The share of a picture's side a handle drag always keeps (R2). */
        const val KEEP_SHARE: Double = 0.1

        /** The most this edge may be trimmed in a drag: T03's limit, lowered to the floor, never below the trim it has. */
        fun floorLimit(doc: JoinDoc, cell: Int, edge: Edge, startLayout: JoinLayout, keepCanvasPx: Double): Int {
            val c = doc.cells.getOrNull(cell) ?: return 0
            val hardLimit = trimLimits(doc, cell).of(edge)
            val horizontal = edge == Edge.LEFT || edge == Edge.RIGHT
            val side = if (horizontal) c.source.size.width else c.source.size.height
            val other = if (horizontal) c.trim.of(if (edge == Edge.LEFT) Edge.RIGHT else Edge.LEFT) else c.trim.of(if (edge == Edge.TOP) Edge.BOTTOM else Edge.TOP)
            val p = startLayout.cells.firstOrNull { it.index == cell }
            val scale = if (p == null) 0.0 else if (horizontal) p.dst.width.toDouble() / p.src.width else p.dst.height.toDouble() / p.src.height
            val bySide = kotlin.math.ceil(KEEP_SHARE * side)
            val byScreen = if (scale > 0.0 && keepCanvasPx.isFinite() && keepCanvasPx > 0.0) kotlin.math.ceil(keepCanvasPx / scale) else 0.0
            val keep = kotlin.math.max(1.0, kotlin.math.max(bySide, byScreen)).coerceAtMost(side.toDouble()).toInt()
            val floor = kotlin.math.max(0, side - other - keep)
            return kotlin.math.max(c.trim.of(edge), kotlin.math.min(hardLimit, floor))
        }
    }
}

/** A fill-offset drag (the picture slides inside its cell), from the start doc and layout with the total delta. */
internal class FillDrag(val startDoc: JoinDoc, val cell: Int, val startLayout: JoinLayout) {
    fun update(dx: Double, dy: Double): JoinDoc = fillForDrag(startDoc, cell, dx, dy, startLayout)
}

/**
 * v1.1 only; the screen no longer uses it since v1.2 (JN-9: a trim handle's drag keeps the committed layout on screen and
 * shades the cut, so nothing reflows during the drag). Kept, with its test, in case a live view of the closed-up join returns.
 *
 * During a handle drag the viewport keeps the start layout's frame; the live layout is drawn into it by this map (canvas px
 * of live -> canvas px of start): the cap's content scale is undone (so a source px keeps its size on screen) and the
 * dragged cell's opposite edge stays where it was, so the edge being dragged follows the finger. Identity for an unknown cell.
 */
internal fun liveToStart(start: JoinLayout, live: JoinLayout, cell: Int, edge: Edge): Affine {
    val a = start.cells.firstOrNull { it.index == cell }?.dst ?: return Affine.IDENTITY
    val b = live.cells.firstOrNull { it.index == cell }?.dst ?: return Affine.IDENTITY
    val k = if (live.scale > 0.0 && start.scale > 0.0) start.scale / live.scale else 1.0
    fun anchor(r: com.highsierralabs.photobench.core.model.IntRect): Pair<Double, Double> = when (edge) {
        Edge.LEFT -> r.right.toDouble() to r.top.toDouble()
        Edge.RIGHT -> r.left.toDouble() to r.top.toDouble()
        Edge.TOP -> r.left.toDouble() to r.bottom.toDouble()
        Edge.BOTTOM -> r.left.toDouble() to r.top.toDouble()
    }
    val (ax, ay) = anchor(a)
    val (bx, by) = anchor(b)
    return Affine(k, 0.0, ax - k * bx, 0.0, k, ay - k * by)
}
