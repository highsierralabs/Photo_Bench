package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TightGridTest {
    private val unlike = J.sizes(400, 300, 300, 400, 500, 200, 200, 500)

    /** Each picture shown at one scale within 1 px on each axis: |w' - a h'| <= 1 + a. */
    private fun assertUndistorted(d: JoinDoc, l: JoinLayout) {
        for ((i, c) in l.cells.withIndex()) {
            val t = trimmedRect(d.cells[i])
            val a = t.width.toDouble() / t.height
            assertTrue("cell $i ${c.dst} distorted (aspect $a)", abs(c.dst.width - a * c.dst.height) <= 1.0 + a + 1e-9)
        }
    }

    @Test
    fun everyRowEndsAtTheSameRightEdge() {
        val d = J.doc(unlike, 2, 2, GridMode.TIGHT)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(l.canvas.width, l.cells[1].dst.right)
        assertEquals(l.canvas.width, l.cells[3].dst.right)
        // Natural: the second row (S = 2.9, tallest 500) needs 1450 px.
        assertEquals(1450, l.canvas.width)
        assertEquals(500, l.cells[2].dst.height)
        assertUndistorted(d, l)
        // Rows are not aligned in columns (JN-3: tight).
        assertNotEquals(l.cells[0].dst.right, l.cells[2].dst.right)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun withGapAndBorderTheRightEdgeStillMeets() {
        val d = J.doc(unlike, 2, 2, GridMode.TIGHT, gap = 7, border = true)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(l.canvas.width - 7, l.cells[1].dst.right)
        assertEquals(l.canvas.width - 7, l.cells[3].dst.right)
        assertEquals(l.canvas.height - 7, l.cells[3].dst.bottom)
        assertEquals(l.cells[0].dst.bottom + 7, l.cells[2].dst.top)
        assertUndistorted(d, l)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun aShortLastRowSpansTheFullWidth() {
        val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200), 2, 2, GridMode.TIGHT)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertTrue(l.emptySlots.isEmpty())
        assertEquals(0, l.cells[2].dst.left)
        assertEquals(l.canvas.width, l.cells[2].dst.right)
        assertUndistorted(d, l)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun aThreeByThreeOfSeven() {
        val sizes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 480, 640, 1000, 1000)
        val d = J.doc(sizes, 3, 3, GridMode.TIGHT, gap = 4)
        val l = layout(d)
        J.checkInvariants(d, l)
        // Spread 3, 2, 2 (D-17 as amended): the rows end at cells 2, 4 and 6.
        for (i in intArrayOf(2, 4, 6)) assertEquals(l.canvas.width, l.cells[i].dst.right)
        for (i in intArrayOf(0, 3, 5)) assertEquals(0, l.cells[i].dst.left)
        assertUndistorted(d, l)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun picturesAreSpreadEvenlyOverTheRows() {
        val sizes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 480, 640, 1000, 1000, 120, 900, 900, 120)
        val cases = listOf(
            Triple(7, 3 to 3, listOf(3, 2, 2)),
            Triple(8, 3 to 3, listOf(3, 3, 2)),
            Triple(9, 3 to 3, listOf(3, 3, 3)),
            Triple(5, 2 to 3, listOf(3, 2)),
            Triple(6, 2 to 3, listOf(3, 3)),
            Triple(5, 3 to 2, listOf(2, 2, 1)),
            Triple(6, 3 to 2, listOf(2, 2, 2)),
            Triple(4, 2 to 3, listOf(2, 2)),
            Triple(3, 2 to 2, listOf(2, 1)),
            Triple(4, 2 to 2, listOf(2, 2)),
        )
        for ((n, grid, counts) in cases) {
            val d = J.doc(sizes.take(n), grid.first, grid.second, GridMode.TIGHT, gap = 3)
            assertEquals("$n in ${grid.first}x${grid.second}", counts, rowsOf(d).map { it.count() })
            val l = layout(d, cap = 1_000_000)
            J.checkInvariants(d, l, cap = 1_000_000)
            assertTrue(l.emptySlots.isEmpty())
            // The layout's rows (cells sharing a top) are the same groups, in order, each spanning the full width.
            val byTop = l.cells.groupBy { it.dst.top }.toSortedMap().values.map { row -> row.map { it.index } }
            assertEquals(rowsOf(d).map { it.toList() }, byTop)
            for (row in byTop) {
                assertEquals(0, l.cells[row.first()].dst.left)
                assertEquals(l.canvas.width, l.cells[row.last()].dst.right)
            }
            assertUndistorted(d, l)
            J.checkCoverage(d, l, expectFull = true)
        }
        // Fill and fit keep grid order: 7 in 3x3 is 3, 3, 1 with two empty slots.
        for (mode in listOf(GridMode.FILL, GridMode.FIT)) {
            val d = J.doc(sizes.take(7), 3, 3, mode)
            assertEquals(listOf(3, 3, 1), rowsOf(d).map { it.count() })
            assertEquals(2, layout(d).emptySlots.size)
        }
    }

    @Test
    fun noPictureBelowItsResolutionAtNaturalSize() {
        val d = J.doc(unlike, 2, 2, GridMode.TIGHT)
        val l = layout(d)
        for ((i, c) in l.cells.withIndex()) {
            val t = trimmedRect(d.cells[i])
            assertTrue("cell $i", c.dst.height >= t.height - 1 || c.dst.width >= t.width - 1)
        }
        // Each row: its tallest picture keeps its height in the row that decides the width.
        assertEquals(500, l.cells[3].dst.height)
    }
}
