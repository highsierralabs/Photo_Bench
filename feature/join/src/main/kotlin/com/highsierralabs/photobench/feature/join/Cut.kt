package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.trimForDrag
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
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
        // A Fill grid shows a window of each picture, and the shade starts at the window's edge (v1.2 review, finding 1).
        if (isFillGrid(doc)) return FillCut.apply(doc, i, edge, amount)
        return doc.withTrim(i, edge, trim)
    }
}

/** A grid in Fill mode (more than one row and column): each cell shows a window of its trimmed picture (T03). */
internal fun isFillGrid(doc: JoinDoc): Boolean = doc.mode == GridMode.FILL && JoinReducer.hasModes(doc.grid)

/**
 * A cut in a Fill grid (JN-9, v1.2 review finding 1). The shade covers the part of the cell's window (its visible source
 * rectangle) from the window's edge to the cut line; a plain trim of the source edge would re-centre the window (T03's
 * geometric-mean cell aspect changes), keeping shaded pixels and showing hidden ones. So the checkmark sets the cell's
 * trims and fill offset from the window instead (no change to core/join's maths):
 *
 * - U, the unshaded window; the trimmed rectangle T holds U, its cut edge on the cut line (the shaded part and the hidden
 *   margin past it are gone, so a later fill drag cannot bring them back);
 * - T spends the picture's other hidden margins (centred on U) so that the grid's new cell aspect becomes U's, as far as
 *   those margins allow;
 * - the fill offset puts the window on U: flush with the cut line along the cut, centred on U across it.
 *
 * Where the margins suffice the window is U (to a source px); where they do not, it is the largest window the grid's
 * aspect allows inside U. Either way no shaded and no hidden pixel shows. Null when nothing would remain.
 */
internal object FillCut {
    fun apply(doc: JoinDoc, i: Int, edge: Edge, amount: Int): JoinDoc? {
        val p = layout(doc).cells.firstOrNull { it.index == i } ?: return null
        val cell = doc.cells[i]
        val a = EmptySpaceFinder.trimmedRect(cell)
        val win = p.src
        var ul = win.left
        var ut = win.top
        var ur = win.right
        var ub = win.bottom
        when (edge) {
            Edge.LEFT -> ul += amount
            Edge.RIGHT -> ur -= amount
            Edge.TOP -> ut += amount
            Edge.BOTTOM -> ub -= amount
        }
        val uw = ur - ul
        val uh = ub - ut
        if (!(uw >= 1.0 && uh >= 1.0)) return null
        // The room T may take beyond U on each side: the trimmed rectangle's, none past the cut line.
        val roomL = if (edge == Edge.LEFT) 0.0 else ul - a.left
        val roomR = if (edge == Edge.RIGHT) 0.0 else a.right - ur
        val roomT = if (edge == Edge.TOP) 0.0 else ut - a.top
        val roomB = if (edge == Edge.BOTTOM) 0.0 else a.bottom - ub
        // The aspect T needs for the cell aspect (the geometric mean of the trimmed aspects) to be U's.
        var others = 0.0
        for ((k, c) in doc.cells.withIndex()) {
            if (k == i) continue
            val r = EmptySpaceFinder.trimmedRect(c)
            others += ln(r.width.toDouble() / r.height.toDouble())
        }
        val want = exp(doc.cells.size * ln(uw / uh) - others)
        var tl = ul
        var tr = ur
        var tt = ut
        var tb = ub
        if (want > uw / uh) {
            val (lo, hi) = grow(want * uh - uw, roomL, roomR)
            tl -= lo
            tr += hi
        } else {
            val (lo, hi) = grow(uw / want - uh, roomT, roomB)
            tt -= lo
            tb += hi
        }
        // Whole source px: the cut edge rounds inward (no shaded fraction stays), the others outward within the trimmed rect.
        val l = (if (edge == Edge.LEFT) ceil(tl - EPS) else floor(tl + EPS)).toInt().coerceIn(a.left, a.right - 1)
        val r = (if (edge == Edge.RIGHT) floor(tr + EPS) else ceil(tr - EPS)).toInt().coerceIn(l + 1, a.right)
        val t = (if (edge == Edge.TOP) ceil(tt - EPS) else floor(tt + EPS)).toInt().coerceIn(a.top, a.bottom - 1)
        val b = (if (edge == Edge.BOTTOM) floor(tb + EPS) else ceil(tb - EPS)).toInt().coerceIn(t + 1, a.bottom)
        val sw = cell.source.size.width
        val sh = cell.source.size.height
        val old = cell.trim
        val trim = Trim(
            left = max(old.left, l),
            top = max(old.top, t),
            right = max(old.right, sw - r),
            bottom = max(old.bottom, sh - b),
        )
        val trimmed = doc.copy(cells = doc.cells.toMutableList().also { it[i] = cell.copy(trim = trim) })
        // The window's size in the new layout (it does not depend on the offset), then the offset that puts it on U.
        val q = layout(trimmed).cells.firstOrNull { it.index == i } ?: return trimmed
        val tr2 = EmptySpaceFinder.trimmedRect(trimmed.cells[i])
        val ww = q.src.width
        val wh = q.src.height
        val wantLeft = when (edge) {
            Edge.LEFT -> ul
            Edge.RIGHT -> ur - ww
            else -> (ul + ur) / 2 - ww / 2
        }
        val wantTop = when (edge) {
            Edge.TOP -> ut
            Edge.BOTTOM -> ub - wh
            else -> (ut + ub) / 2 - wh / 2
        }
        fun offset(want: Double, start: Int, extent: Int, window: Double, keep: Double): Double {
            val slack = extent - window
            if (slack <= 1e-9) return keep
            return (2.0 * (want - start) / slack - 1.0).coerceIn(-1.0, 1.0)
        }
        val f = FillOffset(
            offset(wantLeft, tr2.left, tr2.width, ww, cell.fill.x),
            offset(wantTop, tr2.top, tr2.height, wh, cell.fill.y),
        )
        return trimmed.copy(cells = trimmed.cells.toMutableList().also { it[i] = it[i].copy(fill = f) })
    }

    /** Splits [extra] over two sides with [roomLo] and [roomHi] of room, half each where it fits, the rest to the other side. */
    private fun grow(extra: Double, roomLo: Double, roomHi: Double): Pair<Double, Double> {
        if (!(extra > 0.0)) return 0.0 to 0.0
        var lo = min(extra / 2, max(0.0, roomLo))
        var hi = min(extra - lo, max(0.0, roomHi))
        lo = min(extra - hi, max(0.0, roomLo))
        return lo to hi
    }

    private const val EPS = 1e-6

    /**
     * The most a drag may cut in a Fill grid, from [base]: the window's extent on the cut's axis less what the floor keeps
     * ([TrimDrag.KEEP_SHARE] of it, and the px that make the screen's share), so the shade never passes the cell.
     */
    fun dragLimit(layout: JoinLayout, cell: Int, edge: Edge, base: Int, keepCanvasPx: Double): Int? {
        val p = layout.cells.firstOrNull { it.index == cell } ?: return null
        val horizontal = edge == Edge.LEFT || edge == Edge.RIGHT
        val extent = if (horizontal) p.src.width else p.src.height
        val scale = CutGeometry.scale(layout, cell, edge)
        val byScreen = if (scale > 0.0 && keepCanvasPx.isFinite() && keepCanvasPx > 0.0) ceil(keepCanvasPx / scale) else 0.0
        val keep = max(1.0, max(ceil(TrimDrag.KEEP_SHARE * extent), byScreen))
        return base + max(0, floor(extent - keep).toInt())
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
    val floor: Int = max(
        start,
        TrimDrag.floorLimit(committed, cell, edge, layout, keepCanvasPx).let { v ->
            if (isFillGrid(committed)) min(v, FillCut.dragLimit(layout, cell, edge, base, keepCanvasPx) ?: v) else v
        },
    )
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
        val d = layout.cells.firstOrNull { it.index == cut.cell }?.dst ?: return null
        // Along the edge the focus stays on the cut's own picture (v1.2 review, finding 6), as the editor's stays on its crop.
        return if (isVertical(cut.edge)) {
            Vec2(s.x, clampAxis(finger.y, canvasToScreen.sy * d.top + canvasToScreen.ty, canvasToScreen.sy * d.bottom + canvasToScreen.ty))
        } else {
            Vec2(clampAxis(finger.x, canvasToScreen.sx * d.left + canvasToScreen.tx, canvasToScreen.sx * d.right + canvasToScreen.tx), s.y)
        }
    }

    /** The same point in canvas px (the join's OUTPUT frame: what the loupe's sharper detail is asked for), [fingerCanvas] in canvas px. */
    fun focusInCanvas(layout: JoinLayout, cut: PendingCut, fingerCanvas: Vec2): Vec2? {
        val at = line(layout, cut) ?: return null
        val d = layout.cells.firstOrNull { it.index == cut.cell }?.dst ?: return null
        return if (isVertical(cut.edge)) {
            Vec2(at, clampAxis(fingerCanvas.y, d.top.toDouble(), d.bottom.toDouble()))
        } else {
            Vec2(clampAxis(fingerCanvas.x, d.left.toDouble(), d.right.toDouble()), at)
        }
    }

    /** v clamped between a and b, in either order (the screen map may flip nothing here, but the order is not assumed). */
    private fun clampAxis(v: Double, a: Double, b: Double): Double = v.coerceIn(min(a, b), max(a, b))

    /**
     * The screen's own copy of the cut cell, in preview px per canvas px: the preview's px per source px (its long side,
     * capped at the source's) over [scale]. The loupe asks for nothing sharper when its scale is within this.
     */
    fun hostScale(layout: JoinLayout, cut: PendingCut, sourceLongSide: Int, previewLongSide: Int): Double? {
        val s = scale(layout, cut.cell, cut.edge)
        if (!(s > 0.0) || sourceLongSide <= 0) return null
        return min(1.0, previewLongSide.toDouble() / sourceLongSide) / s
    }

}

/**
 * Where a pending cut's X and checkmark go (JN-9, v1.3 note; `architecture.md` §13.1): never over the joined picture, in
 * the strips the join's area keeps free at all times, one along its top and one along its end (right).
 *
 * The area is [areaWidth] x [areaHeight] px (origin at its top-left); the viewport, which clips the picture, is the area
 * less a [strip] px strip at the top and a [strip] px strip at the right, so the picture never reaches a strip at any zoom.
 * Each button is a [button] px square target, the two [gap] px apart.
 * - A vertical cut line (a LEFT or RIGHT edge), at area x = [line]: X then checkmark side by side, their bottom [pad] px
 *   above the [picture]'s top; centred on the line, moved sideways to stay inside the area (centred in it when the area
 *   is narrower than the pair).
 * - A horizontal one (TOP or BOTTOM), at area y = [line]: X over the checkmark, their left [pad] px right of the
 *   [picture]'s right; centred on the line, moved up or down to stay inside the area.
 * [picture] is the joined picture on screen clipped to the viewport (area px), null when none of it shows. Next to it, but
 * never over it and never outside the area: when it reaches the strip (or its edge is off the viewport, so the clipped
 * edge is the viewport's), or when none of it shows, the pair sits in the strip, centred across it (flush with the area's
 * edge when the strip is narrower than the button).
 */
internal object CutButtonPlacement {
    /** The two targets, area px. */
    data class Pair(val cancel: RectD, val apply: RectD)

    fun place(
        vertical: Boolean, line: Double, areaWidth: Double, areaHeight: Double, strip: Double, button: Double, gap: Double,
        picture: RectD? = null, pad: Double = 0.0,
    ): Pair {
        val span = 2 * button + gap
        val inStrip = max(0.0, (strip - button) / 2)
        return if (vertical) {
            val left = along(line, span, areaWidth)
            // In the strip, or pad above the picture's top when there is room below the strip (never past its top).
            val top = if (picture == null) inStrip else max(inStrip, picture.top - pad - button)
            Pair(RectD(left, top, left + button, top + button), RectD(left + button + gap, top, left + span, top + button))
        } else {
            val stripLeft = areaWidth - strip + inStrip
            val left = if (picture == null) stripLeft else min(stripLeft, picture.right + pad)
            val top = along(line, span, areaHeight)
            Pair(RectD(left, top, left + button, top + button), RectD(left, top + button + gap, left + button, top + span))
        }
    }

    /** The start of a [span] centred on [line], kept inside [0, extent] (centred in it when it is shorter). */
    private fun along(line: Double, span: Double, extent: Double): Double =
        if (extent < span) (extent - span) / 2 else (line - span / 2).coerceIn(0.0, extent - span)
}
