package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.trimForDrag
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.max
import kotlin.math.min

/** The doc with one trim of one cell set (nothing else changes); the doc itself for an unknown cell. */
internal fun JoinDoc.withTrim(cell: Int, edge: Edge, value: Int): JoinDoc {
    val c = cells.getOrNull(cell) ?: return this
    if (c.trim.of(edge) == value) return this
    return copy(cells = cells.toMutableList().also { it[cell] = c.copy(trim = c.trim.with(edge, value)) })
}

/** The unit vector pointing from an edge into its picture (screen and canvas axes alike: x right, y down). */
internal fun inward(edge: Edge): Vec2 = when (edge) {
    Edge.LEFT -> Vec2(1.0, 0.0)
    Edge.RIGHT -> Vec2(-1.0, 0.0)
    Edge.TOP -> Vec2(0.0, 1.0)
    Edge.BOTTOM -> Vec2(0.0, -1.0)
}

/**
 * A cut waiting to be accepted or dropped (JN-9, v1.2): held by the view model, never by the document or its history, so
 * it survives rotation and is gone after process death (PL-4: a gesture in progress). [base] is the edge's trim as
 * committed and [trim] the trim the cut would give it (source px; [amount] is the difference, never negative). [anchor] is
 * the handle's point on the edge as it stands, in canvas px of the committed layout: only its coordinate along the edge is
 * used (the cut line's own position comes from the layout and the amount), so the pending handle stays where the user put
 * it through a rotation, a zoom and a pan. [kind] and [lengthDp] say how the handle is drawn.
 */
internal data class PendingCut(
    val cellId: String,
    val cell: Int,
    val edge: Edge,
    val kind: HandleKind,
    val base: Int,
    val trim: Int,
    val anchor: Vec2,
    val lengthDp: Double,
) {
    val amount: Int get() = trim - base

    /**
     * The committed doc with the cut applied: that one trim set, exactly what T03's trimForDrag returns for the same amount
     * (the existing trim path; `CutTest` asserts the equality with a v1.1 TrimDrag). Null when there is nothing to apply or
     * the doc is no longer the one the cut was made on (the cell gone, or its trim on that edge changed).
     */
    fun applyTo(doc: JoinDoc): JoinDoc? {
        if (amount <= 0) return null
        val i = doc.cells.indexOfFirst { it.id == cellId }
        if (i < 0 || doc.cells[i].trim.of(edge) != base) return null
        return doc.withTrim(i, edge, trim)
    }
}

/**
 * One drag of a cut (JN-9): the trim from T03's trimForDrag with the total delta since the finger went down, in canvas px
 * of the committed layout (which the screen keeps showing, so the handle follows the finger in every mode), clamped to
 * [base] (a drag only cuts further in from the edge as it stands; a part already cut comes back by Undo or Reset) and to
 * [floor] (v1.1's floor, [TrimDrag.floorLimit]: 10% of the side and the px that make 24 dp on screen at the drag's start;
 * never below where a re-drag starts). At either end the start is rebased there, as [TrimDrag] does, so that a reversal
 * answers at once. [startTrim]: where a re-drag of a pending cut starts (its trim); null for a new cut.
 */
internal class CutDrag(
    val committed: JoinDoc,
    val cell: Int,
    val edge: Edge,
    val layout: JoinLayout,
    keepCanvasPx: Double = 0.0,
    startTrim: Int? = null,
) {
    val base: Int = committed.cells.getOrNull(cell)?.trim?.of(edge) ?: 0
    val start: Int = max(base, startTrim ?: base)
    val floor: Int = max(start, TrimDrag.floorLimit(committed, cell, edge, layout, keepCanvasPx))
    private var fromTrim = start
    private var fromDelta = 0.0

    /** The edge's trim for the finger at totalDelta (canvas px of the committed layout, positive right or down). */
    fun update(totalDelta: Double): Int {
        if (!totalDelta.isFinite() || committed.cells.getOrNull(cell) == null) return fromTrim
        val next = trimForDrag(committed.withTrim(cell, edge, fromTrim), cell, edge, totalDelta - fromDelta, layout)
        val v = next.cells[cell].trim.of(edge).coerceIn(base, floor)
        if (v <= base || v >= floor) {
            fromTrim = v
            fromDelta = totalDelta
        }
        return v
    }
}

/** Where a cut is on the committed layout and on screen (pure; canvas px of the layout, viewport px on screen). */
internal object CutGeometry {
    /** Canvas px per source px of the cell on the axis the edge cuts (dst over src: the scale trimForDrag uses); 0 if unknown. */
    fun scale(layout: JoinLayout, cell: Int, edge: Edge): Double {
        val p = layout.cells.firstOrNull { it.index == cell } ?: return 0.0
        val horizontal = edge == Edge.LEFT || edge == Edge.RIGHT
        val s = if (horizontal) p.dst.width / p.src.width else p.dst.height / p.src.height
        return if (s.isFinite() && s > 0.0) s else 0.0
    }

    /** The cut line's position on the axis normal to the edge, in canvas px: the edge moved in by amount x scale. */
    fun line(layout: JoinLayout, cut: PendingCut): Double? {
        val p = layout.cells.firstOrNull { it.index == cut.cell } ?: return null
        val d = cut.amount * scale(layout, cut.cell, cut.edge)
        return when (cut.edge) {
            Edge.LEFT -> p.dst.left + d
            Edge.RIGHT -> p.dst.right - d
            Edge.TOP -> p.dst.top + d
            Edge.BOTTOM -> p.dst.bottom - d
        }
    }

    /** The part of the cell the cut would remove, as drawn on the committed layout (canvas px), or null when none. */
    fun shade(layout: JoinLayout, cut: PendingCut): RectD? {
        if (cut.amount <= 0) return null
        val p = layout.cells.firstOrNull { it.index == cut.cell } ?: return null
        val at = line(layout, cut) ?: return null
        val d = p.dst
        val r = when (cut.edge) {
            Edge.LEFT -> RectD(d.left.toDouble(), d.top.toDouble(), min(at, d.right.toDouble()), d.bottom.toDouble())
            Edge.RIGHT -> RectD(max(at, d.left.toDouble()), d.top.toDouble(), d.right.toDouble(), d.bottom.toDouble())
            Edge.TOP -> RectD(d.left.toDouble(), d.top.toDouble(), d.right.toDouble(), min(at, d.bottom.toDouble()))
            Edge.BOTTOM -> RectD(d.left.toDouble(), max(at, d.top.toDouble()), d.right.toDouble(), d.bottom.toDouble())
        }
        return if (r.isEmpty) null else r
    }

    /** The point of the cut line at the anchor's place along the edge, in canvas px. */
    private fun linePoint(layout: JoinLayout, cut: PendingCut): Vec2? {
        val at = line(layout, cut) ?: return null
        return if (cut.edge == Edge.LEFT || cut.edge == Edge.RIGHT) Vec2(at, cut.anchor.y) else Vec2(cut.anchor.x, at)
    }

    /**
     * The pending handle on screen: centred on the cut line, at the anchor's place along it (v1.2 part 2: in part 1 it sat
     * [HandlePlacement.INSET_DP] inside the part that stays, so the pill and the shade's edge did not line up; the pill is
     * what a user lines up). canvasToScreen: the viewport's map (a scale and a translation).
     */
    fun handle(layout: JoinLayout, cut: PendingCut, canvasToScreen: Affine, density: Float): JoinHandle? {
        val p = linePoint(layout, cut) ?: return null
        val c = canvasToScreen.mapPoint(p)
        return JoinHandle(cut.kind, cut.cell, cut.edge, c, isVertical(cut.edge), cut.lengthDp * density)
    }

    /** Whether the edge (so the cut line and the loupe's line) runs top to bottom: LEFT and RIGHT. */
    fun isVertical(edge: Edge): Boolean = edge == Edge.LEFT || edge == Edge.RIGHT

    /**
     * For the loupe (ED-11): the point of the cut line level with the finger, in viewport px (for a LEFT or RIGHT edge the
     * line's x at the finger's y; for TOP or BOTTOM the line's y at the finger's x). The loupe's line kind is the edge's:
     * vertical for LEFT and RIGHT, horizontal for TOP and BOTTOM.
     */
    fun focus(layout: JoinLayout, cut: PendingCut, canvasToScreen: Affine, finger: Vec2): Vec2? {
        val p = linePoint(layout, cut) ?: return null
        val s = canvasToScreen.mapPoint(p)
        return if (isVertical(cut.edge)) Vec2(s.x, finger.y) else Vec2(finger.x, s.y)
    }

    /** The same point in canvas px (the join's OUTPUT frame: what the loupe's sharper detail is asked for), [fingerCanvas] in canvas px. */
    fun focusInCanvas(layout: JoinLayout, cut: PendingCut, fingerCanvas: Vec2): Vec2? {
        val at = line(layout, cut) ?: return null
        return if (isVertical(cut.edge)) Vec2(at, fingerCanvas.y) else Vec2(fingerCanvas.x, at)
    }

    /**
     * The screen's own copy of the cut cell, in preview px per canvas px: the preview's px per source px (its long side,
     * capped at the source's) over [scale]. The loupe asks for nothing sharper when its scale is within this.
     */
    fun hostScale(layout: JoinLayout, cut: PendingCut, sourceLongSide: Int, previewLongSide: Int): Double? {
        val s = scale(layout, cut.cell, cut.edge)
        if (!(s > 0.0) || sourceLongSide <= 0) return null
        return min(1.0, previewLongSide.toDouble() / sourceLongSide) / s
    }

    /**
     * The top-left corner of the X and checkmark pair (two [button] px squares, [gap] px apart), in viewport px: centred on
     * the handle, its bottom [extent] px above the handle's centre; below the handle (its top [extent] px under the centre)
     * when above would pass the viewport's top; then moved sideways, and up or down, so the pair stays [margin] px inside a
     * viewport of width x height (centred when the viewport is narrower than the pair).
     */
    fun buttons(handle: Vec2, extent: Double, width: Double, height: Double, button: Double, gap: Double, margin: Double): Vec2 {
        val w = 2 * button + gap
        var left = handle.x - w / 2
        var top = handle.y - extent - button
        if (top < margin) top = handle.y + extent
        left = if (width - 2 * margin < w) (width - w) / 2 else left.coerceIn(margin, width - margin - w)
        top = if (height - 2 * margin < button) (height - button) / 2 else top.coerceIn(margin, height - margin - button)
        return Vec2(left, top)
    }
}
