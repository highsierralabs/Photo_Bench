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
 * One handle drag (a seam handle or a cell-crop handle, JN-6). The trim comes from T03's trimForDrag with the total delta
 * since the finger went down, in canvas px of the start layout, so it does not drift as the layout re-flows. When the trim
 * reaches a limit (0, or trimLimits) the start is rebased there (the clamped doc becomes the base and the delta resets, T03's
 * note), so that a reversal answers at once; the start layout is kept for the whole gesture.
 */
internal class TrimDrag(val startDoc: JoinDoc, val cell: Int, val edge: Edge, val startLayout: JoinLayout) {
    private val limit = trimLimits(startDoc, cell).of(edge)
    private var base = startDoc
    private var baseDelta = 0.0

    /** The doc for the finger at totalDelta (canvas px of the start layout, positive right or down). */
    fun update(totalDelta: Double): JoinDoc {
        if (!totalDelta.isFinite()) return base
        val next = trimForDrag(base, cell, edge, totalDelta - baseDelta, startLayout)
        val v = next.cells.getOrNull(cell)?.trim?.of(edge) ?: return next
        if (v <= 0 || v >= limit) {
            base = next
            baseDelta = totalDelta
        }
        return next
    }
}

/** A fill-offset drag (the picture slides inside its cell), from the start doc and layout with the total delta. */
internal class FillDrag(val startDoc: JoinDoc, val cell: Int, val startLayout: JoinLayout) {
    fun update(dx: Double, dy: Double): JoinDoc = fillForDrag(startDoc, cell, dx, dy, startLayout)
}

/**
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
