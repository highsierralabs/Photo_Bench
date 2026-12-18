package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/** Builders and invariant checks shared by the layout tests. */
object J {
    fun source(i: Int, w: Int, h: Int): SourceRef.File =
        SourceRef.File("s-test/src-$i.jpg", PictureFormat.JPEG, IntSize(w, h), 1, "p$i.jpg", "image/jpeg")

    fun cell(i: Int, w: Int, h: Int, trim: Trim = Trim(), fill: FillOffset = FillOffset()): JoinCell =
        JoinCell("id-$i", source(i, w, h), trim, fill)

    fun doc(
        sizes: List<Pair<Int, Int>>,
        rows: Int,
        cols: Int,
        mode: GridMode = GridMode.FILL,
        gap: Int = 0,
        border: Boolean = false,
    ): JoinDoc = JoinDoc(sizes.mapIndexed { i, (w, h) -> cell(i, w, h) }, JoinGrid(rows, cols), mode, gap, border = border)

    fun sizes(vararg wh: Int): List<Pair<Int, Int>> = wh.toList().chunked(2).map { it[0] to it[1] }

    /** How many dst rectangles cover each canvas pixel (small canvases only). */
    fun coverage(l: JoinLayout): IntArray {
        val w = l.canvas.width
        val a = IntArray(w * l.canvas.height)
        for (c in l.cells) for (y in c.dst.top until c.dst.bottom) for (x in c.dst.left until c.dst.right) a[y * w + x]++
        return a
    }

    fun overlaps(a: IntRect, b: IntRect): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    fun describe(doc: JoinDoc): String = buildString {
        append("grid=${doc.grid.rows}x${doc.grid.cols} mode=${doc.mode} gap=${doc.gap} border=${doc.border} cells=[")
        for (c in doc.cells) append("${c.source.size} trim=${c.trim.left},${c.trim.top},${c.trim.right},${c.trim.bottom} fill=${c.fill.x},${c.fill.y}; ")
        append("]")
    }

    /**
     * The invariants every layout keeps: cells in order with their ids, dst at least 1x1 and inside its slot and the
     * canvas, slots, dst and empty slots pairwise disjoint, src non-empty and inside the trimmed rectangle, scale in
     * (0, 1], canvas within the cap when [cap] is given.
     */
    fun checkInvariants(doc: JoinDoc, l: JoinLayout, cap: Long? = null, maxSide: Int? = null, what: String = describe(doc)) {
        fun check(ok: Boolean, msg: () -> String) {
            if (!ok) fail("${msg()} :: $what :: canvas=${l.canvas}")
        }
        check(l.cells.size == doc.cells.size) { "cell count ${l.cells.size}" }
        val canvas = IntRect.of(l.canvas)
        for ((i, c) in l.cells.withIndex()) {
            check(c.index == i && c.id == doc.cells[i].id) { "cell $i index/id" }
            check(c.dst.width >= 1 && c.dst.height >= 1) { "cell $i dst ${c.dst} empty" }
            check(inside(c.dst, c.slot)) { "cell $i dst ${c.dst} outside slot ${c.slot}" }
            check(inside(c.slot, canvas)) { "cell $i slot ${c.slot} outside canvas" }
            val t = trimmedRect(doc.cells[i])
            val e = 1e-6
            check(c.src.left >= t.left - e && c.src.top >= t.top - e && c.src.right <= t.right + e && c.src.bottom <= t.bottom + e) {
                "cell $i src ${c.src} outside trimmed $t"
            }
            check(c.src.width > 0 && c.src.height > 0) { "cell $i src empty" }
        }
        val all = l.cells.map { it.slot } + l.emptySlots
        for (i in all.indices) for (k in i + 1 until all.size) check(!overlaps(all[i], all[k])) { "slots $i and $k overlap" }
        for (s in l.emptySlots) check(inside(s, canvas)) { "empty slot $s outside canvas" }
        check(l.scale > 0.0 && l.scale <= 1.0) { "scale ${l.scale}" }
        check(l.capped || (l.scale == 1.0 && l.canvas == l.natural)) { "uncapped but scale ${l.scale}, natural ${l.natural}" }
        if (cap != null) check(l.canvas.pixels <= cap) { "canvas ${l.canvas} over cap $cap" }
        if (maxSide != null) check(l.canvas.width <= maxSide && l.canvas.height <= maxSide) { "canvas over side $maxSide" }
    }

    fun inside(a: IntRect, b: IntRect): Boolean = a.left >= b.left && a.top >= b.top && a.right <= b.right && a.bottom <= b.bottom

    /** With gap 0 every content pixel is covered once; with a gap, the uncovered pixels are the gaps and the border. */
    fun checkCoverage(doc: JoinDoc, l: JoinLayout, expectFull: Boolean) {
        val cov = coverage(l)
        assertTrue("a pixel is covered twice", cov.all { it <= 1 })
        if (expectFull) {
            val b = if (doc.border) doc.gap else 0
            val w = l.canvas.width
            for (y in b until l.canvas.height - b) for (x in b until w - b) {
                val inEmpty = l.emptySlots.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
                val inGap = inEmpty || gapAt(doc, l, x, y)
                if (inGap) assertEquals("gap pixel ($x,$y) covered", 0, cov[y * w + x])
                else assertEquals("content pixel ($x,$y) covered", 1, cov[y * w + x])
            }
            for (y in 0 until l.canvas.height) for (x in 0 until w) {
                if (x < b || y < b || x >= w - b || y >= l.canvas.height - b) assertEquals("border pixel covered", 0, cov[y * w + x])
            }
        }
    }

    /** Whether (x, y) lies in a gap line: between two rows, or between two cells of its row (tight layouts and full grids). */
    private fun gapAt(doc: JoinDoc, l: JoinLayout, x: Int, y: Int): Boolean {
        if (doc.gap == 0) return false
        val rows = rowsOf(doc)
        for (r in rows) {
            val first = l.cells[r.first].slot
            if (y >= first.top && y < first.bottom) {
                for (i in r) {
                    val s = l.cells[i].slot
                    if (x >= s.left && x < s.right) return false
                }
                if (l.emptySlots.any { x >= it.left && x < it.right && y >= it.top && y < it.bottom }) return false
                return true
            }
        }
        return true
    }
}
