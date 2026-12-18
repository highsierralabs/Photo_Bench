package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// The join layout (plans/T03-join-layout.md §2.1, M1 to M3). Pure Kotlin: the standard library and kotlin.math only, so
// it runs on Android 10 (API 29).

private val ROW_2 = JoinGrid(1, 2)
private val COL_2 = JoinGrid(2, 1)
private val ROW_3 = JoinGrid(1, 3)
private val COL_3 = JoinGrid(3, 1)
private val ROW_4 = JoinGrid(1, 4)
private val COL_4 = JoinGrid(4, 1)
private val G_2X2 = JoinGrid(2, 2)
private val G_2X3 = JoinGrid(2, 3)
private val G_3X2 = JoinGrid(3, 2)
private val G_3X3 = JoinGrid(3, 3)

/** The grids of JN-1 (architecture.md §5, D-17), rows x columns; the first is the default. Empty for n < 2 or n > 9. */
fun layoutsFor(n: Int): List<JoinGrid> = when (n) {
    2 -> listOf(ROW_2, COL_2)
    3 -> listOf(ROW_3, COL_3, G_2X2)
    4 -> listOf(G_2X2, ROW_4, COL_4, G_2X3)
    5, 6 -> listOf(G_2X3, G_3X2)
    7, 8, 9 -> listOf(G_3X3)
    else -> emptyList()
}

/** Whether [grid] is one of [layoutsFor] (n). */
fun isOffered(grid: JoinGrid, n: Int): Boolean = grid in layoutsFor(n)

/**
 * The largest side any layout is given, whatever maxSide says: keeps every coordinate far inside Int and every product
 * inside Long. A natural layout this large is only ever looked at, never decoded.
 */
internal const val HARD_SIDE: Int = 1 shl 30

/**
 * The layout of [doc]: the canvas, each cell's slot, destination and source rectangles, and the empty slots.
 *
 * A grid with one row or one column is a row or a column: every picture at a common height (or width), uncropped, whatever
 * the mode says. Other grids follow [JoinDoc.mode]. Trims are applied first (clamped so one source px remains on each axis;
 * the doc is not changed). Gap and border are output px and are kept when the cap applies; only when even 1-px pictures
 * with them would pass the cap is the gap reduced, which [JoinLayout.capped] then covers.
 *
 * A count the grid does not fit is laid out in ceil(n / cols) rows. n = 0: a square canvas of max(1, 2 * border) and no
 * cell. `cap = Long.MAX_VALUE` gives the natural layout: maxSide then defaults to no limit either (only [HARD_SIDE]).
 * Never throws.
 */
fun layout(
    doc: JoinDoc,
    cap: Long = Limits.PIXEL_CAP,
    maxSide: Int = if (cap == Long.MAX_VALUE) Int.MAX_VALUE else Limits.MAX_SIDE,
): JoinLayout {
    val n = doc.cells.size
    val gap = doc.gap.coerceIn(0, Limits.JOIN_MAX_GAP)
    val side = min(max(1, maxSide), HARD_SIDE)
    val capPx = max(1L, cap)
    if (n == 0) {
        val b = if (doc.border) gap else 0
        val s = max(1, 2 * b)
        val size = IntSize(s, s)
        return JoinLayout(size, size, 1.0, false, emptyList(), emptyList())
    }
    val rects = doc.cells.map { trimmedRect(it) }
    val engine: Engine = if (isTight(doc)) TightEngine(doc, rects) else GridEngine(doc, rects)
    return engine.solve(gap, doc.border, capPx, side)
}

/** The index of the cell whose slot holds the canvas point (x, y), or -1. */
fun cellAt(layout: JoinLayout, x: Int, y: Int): Int {
    for (c in layout.cells) {
        val s = c.slot
        if (x >= s.left && x < s.right && y >= s.top && y < s.bottom) return c.index
    }
    return -1
}

/** Rows and columns are tight layouts of one row or one column (decision 2026-12-17). */
internal fun isTight(doc: JoinDoc): Boolean = doc.grid.rows == 1 || doc.grid.cols == 1 || doc.mode == GridMode.TIGHT

/**
 * The cell indices of each row, in reading order, in ceil(n / cols) rows (the grid's rows for an offered count).
 * Fill and fit: grid order, cols to a row, the last one possibly short (its empty slots are background). Tight (and so
 * rows and columns): the n pictures spread over the rows as evenly as possible, the earlier rows taking the extra ones,
 * never more than cols to a row: 7 in 3x3 is 3, 2, 2; 5 in 3x2 is 2, 2, 1 (D-17 as amended, 2026-12-17).
 */
internal fun rowsOf(doc: JoinDoc): List<IntRange> {
    val n = doc.cells.size
    val cols = max(1, doc.grid.cols)
    val out = ArrayList<IntRange>()
    if (n == 0) return out
    val rowCount = (n + cols - 1) / cols
    if (isTight(doc)) {
        val base = n / rowCount
        val extra = n % rowCount
        var i = 0
        for (j in 0 until rowCount) {
            val m = base + if (j < extra) 1 else 0
            out.add(i until i + m)
            i += m
        }
        return out
    }
    var i = 0
    while (i < n) {
        out.add(i until min(n, i + cols))
        i += cols
    }
    return out
}

/** The cell's upright source rectangle after its trim, clamped so that at least 1 px remains on each axis. */
internal fun trimmedRect(cell: JoinCell): IntRect {
    val w = max(1, cell.source.size.width)
    val h = max(1, cell.source.size.height)
    val t = cell.trim
    val l = min(t.left, w - 1)
    val r = min(t.right, w - 1 - l)
    val tp = min(t.top, h - 1)
    val b = min(t.bottom, h - 1 - tp)
    return IntRect(l, tp, w - r, h - b)
}

/**
 * Splits [total] into parts proportional to [weights] by rounding the cumulative positions, so the parts add up to
 * total exactly. When total >= the number of parts, every part is at least 1: a part of 0 takes 1 from the largest.
 */
internal fun partition(total: Int, weights: DoubleArray): IntArray {
    val n = weights.size
    val out = IntArray(n)
    if (n == 0) return out
    var sum = 0.0
    for (w in weights) sum += if (w.isFinite() && w > 0.0) w else 0.0
    var acc = 0.0
    var prev = 0
    for (i in 0 until n) {
        val w = weights[i]
        acc += if (w.isFinite() && w > 0.0) w else 0.0
        val edge = if (i == n - 1) {
            total
        } else {
            val e = if (sum > 0.0) (acc / sum * total).roundToLong() else ((i + 1).toLong() * total / n)
            e.coerceIn(prev.toLong(), total.toLong()).toInt()
        }
        out[i] = edge - prev
        prev = edge
    }
    if (total >= n) {
        for (i in 0 until n) {
            while (out[i] < 1) {
                var j = 0
                for (k in 1 until n) if (out[k] > out[j]) j = k
                out[j]--
                out[i]++
            }
        }
    }
    return out
}

/** One way of laying out, parameterised by one integer ("content"): monotone, so the cap is a bisection over it. */
private abstract class Engine(val doc: JoinDoc) {
    /** The smallest content for this gap (every picture at least 1 px). */
    abstract fun minParam(gap: Int): Long

    /** The content at which no picture is shown below its own resolution. */
    abstract fun naturalParam(gap: Int): Long

    /** Canvas width and height (as Double, they may be huge) for content p, gap and border. */
    abstract fun canvasOf(p: Long, gap: Int, border: Int): DoubleArray

    /** The content scale of p against the natural content (both at their gaps), (0, 1]. */
    abstract fun scaleOf(p: Long, gap: Int, natP: Long, natGap: Int): Double

    abstract fun place(p: Long, gap: Int, border: Int, canvas: IntSize, natural: IntSize, scale: Double, capped: Boolean): JoinLayout

    fun solve(gap: Int, borderOn: Boolean, cap: Long, side: Int): JoinLayout {
        fun b(g: Int) = if (borderOn) g else 0
        fun fits(p: Long, g: Int): Boolean {
            val c = canvasOf(p, g, b(g))
            return c[0] <= side && c[1] <= side && c[0] * c[1] <= cap.toDouble()
        }
        val natP = max(naturalParam(gap), minParam(gap))
        val natC = canvasOf(natP, gap, b(gap))
        val natural = IntSize(clampInt(natC[0]), clampInt(natC[1]))
        if (fits(natP, gap)) {
            return place(natP, gap, b(gap), natural, natural, 1.0, false)
        }
        var g = gap
        if (!fits(minParam(g), g)) {
            // Even 1-px pictures pass the cap with this gap: the largest gap at which they fit, or 0 (decision 2026-12-17).
            var lo = 0
            var hi = g - 1
            var best = 0
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (fits(minParam(mid), mid)) {
                    best = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            g = best
        }
        val pMin = minParam(g)
        var p = pMin
        var squeeze = 1.0
        if (fits(pMin, g)) {
            var lo = pMin
            var hi = max(pMin, natP)
            while (lo < hi) {
                val mid = lo + (hi - lo + 1) / 2
                if (fits(mid, g)) lo = mid else hi = mid - 1
            }
            p = lo
        } else {
            // Even 1-px pictures with no gap pass the cap (a 1-px sliver beside a long picture): the other axis is
            // squeezed to fit and those pictures are distorted (decision 2026-12-17).
            squeeze = squeezeTo(p, g, b(g), cap, side)
        }
        val c = canvasOf(p, g, b(g))
        val canvas = IntSize(clampInt(c[0]), clampInt(c[1]))
        val scale = (scaleOf(p, g, natP, gap) * squeeze).let { if (it.isFinite() && it > 0.0) min(1.0, it) else Double.MIN_VALUE }
        return place(p, g, b(g), canvas, natural, scale, true)
    }

    /** Forces the second axis of content p down so the canvas fits; returns the extra scale applied (<= 1). */
    abstract fun squeezeTo(p: Long, gap: Int, border: Int, cap: Long, side: Int): Double
}

private fun clampInt(v: Double): Int = if (v >= Int.MAX_VALUE) Int.MAX_VALUE else max(1, v.roundToLong().toInt())

private fun roundL(v: Double): Long = if (v >= Long.MAX_VALUE / 4) Long.MAX_VALUE / 4 else v.roundToLong()

/** Tight: each row at a common height, then scaled to the full content width. Rows and columns are its one-row and one-column cases. */
private class TightEngine(doc: JoinDoc, val rects: List<IntRect>) : Engine(doc) {
    val rows = rowsOf(doc)
    val aspect = DoubleArray(rects.size) { rects[it].width.toDouble() / rects[it].height.toDouble() }
    val aspectSum = DoubleArray(rows.size) { j -> rows[j].sumOf { aspect[it] } }
    val maxH = DoubleArray(rows.size) { j -> rows[j].maxOf { rects[it].height }.toDouble() }

    override fun minParam(gap: Int): Long = rows.maxOf { (it.count() - 1).toLong() * gap + it.count() }

    override fun naturalParam(gap: Int): Long {
        var m = 0.0
        for (j in rows.indices) m = max(m, (rows[j].count() - 1).toDouble() * gap + aspectSum[j] * maxH[j])
        return roundL(m)
    }

    fun rowHeights(p: Long, gap: Int): DoubleArray =
        DoubleArray(rows.size) { j -> (p - (rows[j].count() - 1).toDouble() * gap) / aspectSum[j] }

    /** A forced content height (>= the number of rows), or -1. */
    var squeezed: Long = -1

    fun contentHeight(p: Long, gap: Int): Double =
        if (squeezed >= 0) squeezed.toDouble() else max(rows.size.toDouble(), roundL(rowHeights(p, gap).sum()).toDouble())

    override fun squeezeTo(p: Long, gap: Int, border: Int, cap: Long, side: Int): Double {
        val before = contentHeight(p, gap)
        val w = p + 2L * border
        val budget = min(side.toLong(), cap / max(1L, w)) - (rows.size - 1).toLong() * gap - 2L * border
        squeezed = min(before.toLong(), max(rows.size.toLong(), budget))
        return squeezed / before
    }

    override fun canvasOf(p: Long, gap: Int, border: Int): DoubleArray =
        doubleArrayOf(p.toDouble() + 2.0 * border, contentHeight(p, gap) + (rows.size - 1).toDouble() * gap + 2.0 * border)

    override fun scaleOf(p: Long, gap: Int, natP: Long, natGap: Int): Double {
        val now = rowHeights(p, gap)
        val nat = rowHeights(natP, natGap)
        var s = 1.0
        for (j in rows.indices) s = min(s, now[j] / nat[j])
        return s
    }

    override fun place(p: Long, gap: Int, border: Int, canvas: IntSize, natural: IntSize, scale: Double, capped: Boolean): JoinLayout {
        val heights = partition(contentHeight(p, gap).toInt(), rowHeights(p, gap))
        val out = ArrayList<CellPlacement>(rects.size)
        var top = border
        for (j in rows.indices) {
            val row = rows[j]
            val m = row.count()
            val widths = partition((p - (m - 1).toLong() * gap).toInt(), DoubleArray(m) { aspect[row.first + it] })
            var left = border
            for (k in 0 until m) {
                val i = row.first + k
                val dst = IntRect(left, top, left + widths[k], top + heights[j])
                out.add(CellPlacement(i, doc.cells[i].id, dst, dst, rects[i].toRectD()))
                left += widths[k] + gap
            }
            top += heights[j] + gap
        }
        return JoinLayout(canvas, natural, scale, capped, out, emptyList())
    }
}

/** Fill and fit: every slot the same size, the slots in a regular grid; a short last row leaves empty slots. */
private class GridEngine(doc: JoinDoc, val rects: List<IntRect>) : Engine(doc) {
    val cols = max(1, doc.grid.cols)
    val rowCount = (rects.size + cols - 1) / cols
    val fill = doc.mode == GridMode.FILL

    /** The cell aspect: the geometric mean of the trimmed aspects (decision 2026-12-17). */
    val a: Double = exp(rects.sumOf { ln(it.width.toDouble() / it.height.toDouble()) } / rects.size)

    /** A forced cell width, or -1. */
    var squeezed: Long = -1

    fun cellW(p: Long): Long = if (squeezed >= 0) squeezed else max(1L, roundL(a * p))

    override fun squeezeTo(p: Long, gap: Int, border: Int, cap: Long, side: Int): Double {
        val before = cellW(p)
        val h = rowCount * p + (rowCount - 1).toLong() * gap + 2L * border
        val budget = (min(side.toLong(), cap / max(1L, h)) - (cols - 1).toLong() * gap - 2L * border) / cols
        squeezed = min(before, max(1L, budget))
        return squeezed.toDouble() / before
    }

    override fun minParam(gap: Int): Long = 1L

    override fun naturalParam(gap: Int): Long {
        var ch = 0.0
        for (r in rects) {
            val byW = r.width / a
            val h = r.height.toDouble()
            ch = max(ch, if (fill) min(byW, h) else max(byW, h))
        }
        return max(1L, roundL(ch))
    }

    override fun canvasOf(p: Long, gap: Int, border: Int): DoubleArray = doubleArrayOf(
        cols.toDouble() * cellW(p) + (cols - 1).toDouble() * gap + 2.0 * border,
        rowCount.toDouble() * p + (rowCount - 1).toDouble() * gap + 2.0 * border,
    )

    override fun scaleOf(p: Long, gap: Int, natP: Long, natGap: Int): Double =
        min(cellW(p).toDouble() / cellW(natP), p.toDouble() / natP)

    override fun place(p: Long, gap: Int, border: Int, canvas: IntSize, natural: IntSize, scale: Double, capped: Boolean): JoinLayout {
        val cw = cellW(p).toInt()
        val ch = p.toInt()
        val out = ArrayList<CellPlacement>(rects.size)
        val empty = ArrayList<IntRect>()
        for (k in 0 until rowCount * cols) {
            val x = border + (k % cols) * (cw + gap)
            val y = border + (k / cols) * (ch + gap)
            val slot = IntRect(x, y, x + cw, y + ch)
            if (k >= rects.size) {
                empty.add(slot)
                continue
            }
            val r = rects[k]
            val w = r.width.toDouble()
            val h = r.height.toDouble()
            if (fill) {
                val s = max(cw / w, ch / h)
                val ww = min(w, cw / s)
                val wh = min(h, ch / s)
                val off = doc.cells[k].fill
                val left = r.left + (w - ww) * (1.0 + off.x) / 2.0
                val top = r.top + (h - wh) * (1.0 + off.y) / 2.0
                out.add(CellPlacement(k, doc.cells[k].id, slot, slot, RectD(left, top, left + ww, top + wh)))
            } else {
                val s = min(cw / w, ch / h)
                val dw = roundL(w * s).toInt().coerceIn(1, cw)
                val dh = roundL(h * s).toInt().coerceIn(1, ch)
                val dx = x + (cw - dw) / 2
                val dy = y + (ch - dh) / 2
                out.add(CellPlacement(k, doc.cells[k].id, slot, IntRect(dx, dy, dx + dw, dy + dh), r.toRectD()))
            }
        }
        return JoinLayout(canvas, natural, scale, capped, out, empty)
    }
}
