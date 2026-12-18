package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Short last rows (D-17): empty slots at their grid positions in fill and fit; the full width in tight. */
class PartialGridTest {
    private val shapes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 333, 777, 1000, 1000, 120, 900, 900, 120)
    private val cases = listOf(Triple(4, 2, 3), Triple(5, 2, 3), Triple(5, 3, 2), Triple(3, 2, 2), Triple(7, 3, 3), Triple(8, 3, 3))

    @Test
    fun fillAndFitKeepGridPositions() {
        for ((n, r, c) in cases) for (mode in listOf(GridMode.FILL, GridMode.FIT)) for (gap in intArrayOf(0, 5)) {
            val d = J.doc(shapes.take(n), r, c, mode, gap = gap, border = gap > 0)
            val l = layout(d, cap = 1_000_000)
            J.checkInvariants(d, l)
            val cw = l.cells[0].slot.width
            val ch = l.cells[0].slot.height
            val b = if (d.border) gap else 0
            fun slotAt(k: Int): IntRect {
                val x = b + (k % c) * (cw + gap)
                val y = b + (k / c) * (ch + gap)
                return IntRect(x, y, x + cw, y + ch)
            }
            for (cell in l.cells) assertEquals("$n in ${r}x$c $mode", slotAt(cell.index), cell.slot)
            assertEquals((n until r * c).map { slotAt(it) }, l.emptySlots)
            for (e in l.emptySlots) for (cell in l.cells) assertTrue(!J.overlaps(e, cell.dst))
            assertEquals(2 * b + c * cw + (c - 1) * gap, l.canvas.width)
            assertEquals(2 * b + r * ch + (r - 1) * gap, l.canvas.height)
            J.checkCoverage(d, l, expectFull = mode == GridMode.FILL)
        }
    }

    @Test
    fun tightHasNoEmptySlot() {
        for ((n, r, c) in cases) for (gap in intArrayOf(0, 5)) {
            val d = J.doc(shapes.take(n), r, c, GridMode.TIGHT, gap = gap, border = gap > 0)
            val l = layout(d, cap = 1_000_000)
            J.checkInvariants(d, l)
            assertTrue(l.emptySlots.isEmpty())
            val b = if (d.border) gap else 0
            for (row in rowsOf(d)) assertEquals(l.canvas.width - b, l.cells[row.last].dst.right)
            assertEquals(r, rowsOf(d).size)
            J.checkCoverage(d, l, expectFull = true)
        }
    }

    @Test
    fun aCountTheGridDoesNotFitIsStillLaidOut() {
        // T07 should not pass these; the layout never throws.
        val d = J.doc(shapes.take(2), 3, 3, GridMode.FILL)
        val l = layout(d, cap = 1_000_000)
        J.checkInvariants(d, l)
        assertEquals(1, l.emptySlots.size)
        val many = J.doc(shapes + shapes.take(3), 3, 3, GridMode.FIT)
        val lm = layout(many)
        J.checkInvariants(many, lm)
        assertEquals(12, lm.cells.size + lm.emptySlots.size)
        val none = layout(J.doc(emptyList(), 2, 2, gap = 7, border = true))
        assertEquals(14, none.canvas.width)
        assertTrue(none.cells.isEmpty())
        assertEquals(1, layout(J.doc(emptyList(), 2, 2)).canvas.width)
        val one = J.doc(shapes.take(1), 1, 2)
        J.checkInvariants(one, layout(one))
    }
}
