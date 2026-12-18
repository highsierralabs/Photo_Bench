package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.isOffered
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Trim
import kotlin.math.max
import kotlin.math.min

/** A change of doc, and the layout it had to switch to because the count changed (null when it did not). */
internal data class Reduced(val doc: JoinDoc, val layoutSwitchedTo: JoinGrid? = null)

/**
 * Every action of the join screen as a pure change of JoinDoc (plan §5 M2). An action that cannot apply returns the doc
 * unchanged (History.push then adds no entry).
 */
internal object JoinReducer {
    /** A new id, unique in doc: "c" and one more than the largest number among the "c<n>" ids. */
    fun nextId(doc: JoinDoc, also: Collection<String> = emptyList()): String {
        var n = 0
        for (id in doc.cells.map { it.id } + also) {
            if (id.startsWith("c")) id.substring(1).toIntOrNull()?.let { n = max(n, it) }
        }
        return "c${n + 1}"
    }

    /** The picture at [from] goes to place [to]; the ones between shift by one. */
    fun move(doc: JoinDoc, from: Int, to: Int): JoinDoc {
        if (from !in doc.cells.indices || to !in doc.cells.indices || from == to) return doc
        val cells = doc.cells.toMutableList()
        val c = cells.removeAt(from)
        cells.add(to, c)
        return doc.copy(cells = cells)
    }

    fun swap(doc: JoinDoc, i: Int, j: Int): JoinDoc {
        if (i !in doc.cells.indices || j !in doc.cells.indices || i == j) return doc
        val cells = doc.cells.toMutableList()
        val t = cells[i]
        cells[i] = cells[j]
        cells[j] = t
        return doc.copy(cells = cells)
    }

    fun canAdd(doc: JoinDoc): Boolean = doc.cells.size < Limits.JOIN_MAX_CELLS
    fun canRemove(doc: JoinDoc): Boolean = doc.cells.size > Limits.JOIN_MIN_CELLS

    /** Shown beside a disabled Add (J-6): "9 pictures is the most"; null while Add is enabled. */
    fun addLimitNote(doc: JoinDoc): String? = if (canAdd(doc)) null else "${Limits.JOIN_MAX_CELLS} pictures is the most"

    /** Appends up to JOIN_MAX_CELLS, each with a new id; switches the layout when the count no longer fits it. */
    fun add(doc: JoinDoc, refs: List<SourceRef.File>): Reduced {
        val room = Limits.JOIN_MAX_CELLS - doc.cells.size
        if (room <= 0 || refs.isEmpty()) return Reduced(doc)
        val cells = doc.cells.toMutableList()
        for (r in refs.take(room)) {
            cells += JoinCell(nextId(doc, cells.map { it.id }), r)
        }
        return fitGrid(doc.copy(cells = cells), before = doc)
    }

    /** Not below JOIN_MIN_CELLS. */
    fun remove(doc: JoinDoc, index: Int): Reduced {
        if (!canRemove(doc) || index !in doc.cells.indices) return Reduced(doc)
        return fitGrid(doc.copy(cells = doc.cells.toMutableList().also { it.removeAt(index) }), before = doc)
    }

    /** In place: a new id, trims reset, fill offset centred. */
    fun replace(doc: JoinDoc, index: Int, ref: SourceRef.File): JoinDoc {
        if (index !in doc.cells.indices) return doc
        val cells = doc.cells.toMutableList()
        cells[index] = JoinCell(nextId(doc), ref)
        return doc.copy(cells = cells)
    }

    /** Only a layout offered for the count; the grid mode follows [modeAfter]. */
    fun setLayout(doc: JoinDoc, grid: JoinGrid): JoinDoc =
        if (isOffered(grid, doc.cells.size) && grid != doc.grid) modeAfter(doc, doc.copy(grid = grid)) else doc

    /** Whether a grid with modes leaves empty slots for n pictures in fill and fit (5 in a 2x3, 7 or 8 in a 3x3). */
    fun hasEmptySlots(grid: JoinGrid, n: Int): Boolean = hasModes(grid) && n < grid.rows * grid.cols

    /** The grid mode a new layout starts in (T07 J-3): tight when fill would leave empty slots, else fill. */
    fun defaultMode(grid: JoinGrid, n: Int): GridMode = if (hasEmptySlots(grid, n)) GridMode.TIGHT else GridMode.FILL

    /**
     * The mode after a change of grid or count (J-3): when the layout now has empty slots and did not before (or the grid
     * changed into one that has them), tight; when it had empty slots and has none now, a tight that was the default goes
     * back to fill; otherwise the user's choice stays. Never called when a doc is loaded, so a restored doc keeps its mode.
     */
    fun modeAfter(before: JoinDoc, after: JoinDoc): JoinDoc {
        val was = hasEmptySlots(before.grid, before.cells.size)
        val now = hasEmptySlots(after.grid, after.cells.size)
        val gridChanged = before.grid != after.grid
        return when {
            now && (!was || gridChanged) -> after.copy(mode = GridMode.TIGHT)
            !now && was && after.mode == GridMode.TIGHT -> after.copy(mode = GridMode.FILL)
            else -> after
        }
    }

    fun setMode(doc: JoinDoc, mode: GridMode): JoinDoc = doc.copy(mode = mode)

    fun setGap(doc: JoinDoc, gap: Int): JoinDoc = doc.copy(gap = gap.coerceIn(0, Limits.JOIN_MAX_GAP))

    fun setBackground(doc: JoinDoc, argb: Int): JoinDoc = doc.copy(background = argb)

    fun setBorder(doc: JoinDoc, on: Boolean): JoinDoc = doc.copy(border = on)

    /** Sets the trims of the given cells (index -> trim); unknown indices are ignored. */
    fun applyTrims(doc: JoinDoc, trims: Map<Int, Trim>): JoinDoc {
        if (trims.isEmpty()) return doc
        val cells = doc.cells.toMutableList()
        for ((i, t) in trims) if (i in cells.indices) cells[i] = cells[i].copy(trim = t)
        return doc.copy(cells = cells)
    }

    /** Adds each band (source px) to that edge's trim, keeping one source px on each axis. */
    fun applyBands(doc: JoinDoc, bands: Map<Int, Map<Edge, Int>>): JoinDoc {
        val trims = HashMap<Int, Trim>()
        for ((i, edges) in bands) {
            val c = doc.cells.getOrNull(i) ?: continue
            var t = c.trim
            for ((e, b) in edges) if (b > 0) t = t.with(e, t.of(e) + b)
            val w = c.source.size.width
            val h = c.source.size.height
            // Keep at least one px: shave the excess off the far edge of each axis.
            if (t.left + t.right > w - 1) t = t.copy(right = max(0, w - 1 - t.left).let { min(it, t.right) })
            if (t.left + t.right > w - 1) t = t.copy(left = max(0, w - 1 - t.right))
            if (t.top + t.bottom > h - 1) t = t.copy(bottom = max(0, h - 1 - t.top).let { min(it, t.bottom) })
            if (t.top + t.bottom > h - 1) t = t.copy(top = max(0, h - 1 - t.bottom))
            trims[i] = t
        }
        return applyTrims(doc, trims)
    }

    /** The cell's crop undone: no trim, fill offset centred. */
    fun resetCrop(doc: JoinDoc, index: Int): JoinDoc {
        if (index !in doc.cells.indices) return doc
        val cells = doc.cells.toMutableList()
        cells[index] = cells[index].copy(trim = Trim(), fill = FillOffset())
        return doc.copy(cells = cells)
    }

    /**
     * When the count no longer fits the grid, the first layout offered for it. The grid mode follows [modeAfter] against
     * [before], the doc before the count changed (null: the mode is left as it is).
     */
    fun fitGrid(doc: JoinDoc, before: JoinDoc? = null): Reduced {
        val n = doc.cells.size
        if (isOffered(doc.grid, n)) return Reduced(if (before != null) modeAfter(before, doc) else doc)
        val offered = layoutsFor(n)
        // v1.1 fixes, R3: the user's family first (a column stays a column, a row a row, a grid a grid), else the first.
        val same = offered.firstOrNull { family(it) == family(doc.grid) }
        val next = same ?: offered.firstOrNull() ?: return Reduced(doc)
        val switched = doc.copy(grid = next)
        val mode = if (before != null) modeAfter(before, switched) else switched
        // A row or column that only grew or shrank needs no note; a new grid or a new family is said.
        val quiet = same != null && family(next) != Family.GRID
        return Reduced(mode, if (quiet) null else next)
    }

    private enum class Family { ROW, COLUMN, GRID }

    private fun family(g: JoinGrid): Family = when {
        g.rows == 1 -> Family.ROW
        g.cols == 1 -> Family.COLUMN
        else -> Family.GRID
    }

    /** The gap slider's top (plan §10): min(JOIN_MAX_GAP, max(64, the capped canvas's short side without gap / 10)). */
    fun maxGap(doc: JoinDoc): Int {
        val l = layout(doc.copy(gap = 0, border = false))
        val short = min(l.canvas.width, l.canvas.height)
        return min(Limits.JOIN_MAX_GAP, max(64, short / 10))
    }

    /** "Row of 3", "Column of 2", "2 x 3" (rows x columns). */
    fun layoutName(g: JoinGrid): String = when {
        g.rows == 1 -> "Row of ${g.cols}"
        g.cols == 1 -> "Column of ${g.rows}"
        else -> "${g.rows} x ${g.cols}"
    }

    /** Whether the grid has the fill, fit and tight modes (a row or a column does not). */
    fun hasModes(g: JoinGrid): Boolean = g.rows > 1 && g.cols > 1
}
