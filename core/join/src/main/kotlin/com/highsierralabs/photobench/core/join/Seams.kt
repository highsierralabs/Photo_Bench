package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Trim
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// The seam model and the drags (plans/T03-join-layout.md M4). Every drag is computed from the gesture's start doc and
// start layout with the total delta, so a slow drag equals a fast one and a reversal returns exactly.

enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

/** One edge of one cell; [cell] is its index in `doc.cells`. */
data class CellEdge(val cell: Int, val edge: Edge)

/**
 * A seam segment on the canvas, in the middle of the gap (or on the shared line when the gap is 0); a is the left or
 * upper side. A vertical seam has x0 == x1, a horizontal one y0 == y1; the segment spans the overlap of the two slots.
 * [aId] and [bId] are the two cells' stable [com.highsierralabs.photobench.core.model.JoinCell.id]s.
 */
data class Seam(
    val a: CellEdge,
    val b: CellEdge,
    val x0: Int,
    val y0: Int,
    val x1: Int,
    val y1: Int,
    val aId: String = "",
    val bId: String = "",
) {
    val vertical: Boolean get() = a.edge == Edge.RIGHT
}

/**
 * The seams of [layout] (the layout of [doc]): between neighbours in a row (vertical), and between cells of consecutive
 * rows over each overlap of their slots (horizontal; in tight mode one picture's bottom may face several below it). An
 * empty slot is not a cell and makes no seam. Ordered: row by row, the row's vertical seams, then the horizontal seams
 * to the next row.
 */
fun seams(doc: JoinDoc, layout: JoinLayout): List<Seam> {
    val byIndex = placements(layout, doc.cells.size)
    val rows = rowsOf(doc)
    val out = ArrayList<Seam>()
    for (j in rows.indices) {
        val row = rows[j]
        for (i in row.first until row.last) {
            val a = byIndex[i] ?: continue
            val b = byIndex[i + 1] ?: continue
            val y0 = max(a.slot.top, b.slot.top)
            val y1 = min(a.slot.bottom, b.slot.bottom)
            if (y1 <= y0) continue
            val x = (a.slot.right + b.slot.left) / 2
            out.add(Seam(CellEdge(i, Edge.RIGHT), CellEdge(i + 1, Edge.LEFT), x, y0, x, y1, a.id, b.id))
        }
        if (j + 1 < rows.size) {
            for (i in row) {
                val a = byIndex[i] ?: continue
                for (k in rows[j + 1]) {
                    val b = byIndex[k] ?: continue
                    val x0 = max(a.slot.left, b.slot.left)
                    val x1 = min(a.slot.right, b.slot.right)
                    if (x1 <= x0) continue
                    val y = (a.slot.bottom + b.slot.top) / 2
                    out.add(Seam(CellEdge(i, Edge.BOTTOM), CellEdge(k, Edge.TOP), x0, y, x1, y, a.id, b.id))
                }
            }
        }
    }
    return out
}

/** The edges of [cell] that face a seam (the edges "Trim empty space" examines, JN-7). */
fun facingEdges(doc: JoinDoc, layout: JoinLayout, cell: Int): Set<Edge> {
    val out = LinkedHashSet<Edge>()
    for (s in seams(doc, layout)) {
        if (s.a.cell == cell) out.add(s.a.edge)
        if (s.b.cell == cell) out.add(s.b.edge)
    }
    return out
}

/** The cell crop's limits: the largest trim each edge can take with the other three as they are (1 source px remains). */
fun trimLimits(doc: JoinDoc, cell: Int): Trim {
    if (cell !in doc.cells.indices) return Trim()
    val c = doc.cells[cell]
    val w = max(1, c.source.size.width)
    val h = max(1, c.source.size.height)
    val t = c.trim
    return Trim(
        left = max(0, w - 1 - t.right),
        top = max(0, h - 1 - t.bottom),
        right = max(0, w - 1 - t.left),
        bottom = max(0, h - 1 - t.top),
    )
}

/**
 * The trim for a handle drag on any edge of a cell (a seam handle or the four-edge cell crop of JN-6). [deltaCanvasPx] is
 * the signed movement since the finger went down, in canvas px of [startLayout], along the axis normal to the edge
 * (positive right or down). Moving the edge into its picture trims; out of it untrims, never below 0, never past
 * [trimLimits]. The start layout's scale for that cell (its dst over its src on that axis) holds for the whole gesture.
 * Returns startDoc with that one trim changed (startDoc itself for an unknown cell or a non-finite delta).
 */
fun trimForDrag(
    startDoc: JoinDoc,
    cell: Int,
    edge: Edge,
    deltaCanvasPx: Double,
    startLayout: JoinLayout = layout(startDoc),
): JoinDoc {
    if (cell !in startDoc.cells.indices || !deltaCanvasPx.isFinite()) return startDoc
    val p = placements(startLayout, startDoc.cells.size)[cell] ?: return startDoc
    val horizontal = edge == Edge.LEFT || edge == Edge.RIGHT
    val scale = if (horizontal) p.dst.width / p.src.width else p.dst.height / p.src.height
    if (!scale.isFinite() || scale <= 0.0) return startDoc
    val into = when (edge) {
        Edge.LEFT, Edge.TOP -> deltaCanvasPx
        Edge.RIGHT, Edge.BOTTOM -> -deltaCanvasPx
    }
    val c = startDoc.cells[cell]
    val t = c.trim
    val lim = trimLimits(startDoc, cell)
    val change = (into / scale).let { if (it > 1e12) 1e12 else if (it < -1e12) -1e12 else it }.roundToLong()
    fun next(start: Int, limit: Int): Int = (start.toLong() + change).coerceIn(0L, limit.toLong()).toInt()
    val nt = when (edge) {
        Edge.LEFT -> t.copy(left = next(t.left, lim.left))
        Edge.TOP -> t.copy(top = next(t.top, lim.top))
        Edge.RIGHT -> t.copy(right = next(t.right, lim.right))
        Edge.BOTTOM -> t.copy(bottom = next(t.bottom, lim.bottom))
    }
    if (nt == t) return startDoc
    return startDoc.copy(cells = startDoc.cells.toMutableList().also { it[cell] = c.copy(trim = nt) })
}

/**
 * Fill mode: the content follows the finger. dx, dy: canvas px of [startLayout] since the finger went down. Returns
 * startDoc with that cell's fill offset changed, clamped to [-1, 1]; an axis with no slack (or a mode other than fill)
 * does not change.
 */
fun fillForDrag(
    startDoc: JoinDoc,
    cell: Int,
    dx: Double,
    dy: Double,
    startLayout: JoinLayout = layout(startDoc),
): JoinDoc {
    if (cell !in startDoc.cells.indices || isTight(startDoc) || startDoc.mode != GridMode.FILL) return startDoc
    val p = placements(startLayout, startDoc.cells.size)[cell] ?: return startDoc
    val r = trimmedRect(startDoc.cells[cell])
    val c = startDoc.cells[cell]
    fun axis(start: Double, d: Double, trimmed: Int, window: Double, dstSide: Int): Double {
        val slack = trimmed - window
        val scale = dstSide / window
        if (!d.isFinite() || slack <= 1e-9 || !scale.isFinite() || scale <= 0.0) return start
        return (start - 2.0 * d / (slack * scale)).coerceIn(-1.0, 1.0)
    }
    val nx = axis(c.fill.x, dx, r.width, p.src.width, p.dst.width)
    val ny = axis(c.fill.y, dy, r.height, p.src.height, p.dst.height)
    val nf = FillOffset(nx, ny)
    if (nf == c.fill) return startDoc
    return startDoc.copy(cells = startDoc.cells.toMutableList().also { it[cell] = c.copy(fill = nf) })
}

/** The layout's placements by cell index (null where the layout has none, e.g. a stale layout). */
internal fun placements(layout: JoinLayout, n: Int): Array<CellPlacement?> {
    val out = arrayOfNulls<CellPlacement>(n)
    for (p in layout.cells) if (p.index in 0 until n) out[p.index] = p
    return out
}
