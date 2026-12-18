package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeamModelTest {
    private val shapes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 333, 777, 1000, 1000, 120, 900, 900, 120)

    private fun pairs(d: JoinDoc): Set<String> =
        seams(d, layout(d)).map { "${it.a.cell}${it.a.edge.name[0]}-${it.b.cell}${it.b.edge.name[0]}" }.toSet()

    @Test
    fun aRowOfThree() {
        val d = J.doc(shapes.take(3), 1, 3, gap = 6)
        val l = layout(d)
        val s = seams(d, l)
        assertEquals(setOf("0R-1L", "1R-2L"), pairs(d))
        // In the middle of the gap, over the cells' full height.
        assertEquals((l.cells[0].dst.right + l.cells[1].dst.left) / 2, s[0].x0)
        assertEquals(s[0].x0, s[0].x1)
        assertEquals(0, s[0].y0)
        assertEquals(l.canvas.height, s[0].y1)
        assertTrue(s.all { it.vertical })
        assertEquals(setOf(Edge.RIGHT), facingEdges(d, l, 0))
        assertEquals(setOf(Edge.LEFT, Edge.RIGHT), facingEdges(d, l, 1))
        assertEquals(setOf(Edge.LEFT), facingEdges(d, l, 2))
    }

    @Test
    fun aColumnOfThreeWithNoGapSitsOnTheSharedLine() {
        val d = J.doc(shapes.take(3), 3, 1)
        val l = layout(d)
        assertEquals(setOf("0B-1T", "1B-2T"), pairs(d))
        val s = seams(d, l)
        assertEquals(l.cells[0].dst.bottom, s[0].y0)
        assertEquals(l.cells[1].dst.top, s[0].y0)
        assertEquals(0, s[0].x0)
        assertEquals(l.canvas.width, s[0].x1)
    }

    @Test
    fun aFullFillGrid() {
        val d = J.doc(shapes.take(4), 2, 2, GridMode.FILL, gap = 4)
        assertEquals(setOf("0R-1L", "2R-3L", "0B-2T", "1B-3T"), pairs(d))
    }

    @Test
    fun threeInATwoByTwoFill() {
        val d = J.doc(shapes.take(3), 2, 2, GridMode.FILL)
        val l = layout(d)
        assertEquals(setOf("0R-1L", "0B-2T"), pairs(d))
        // The top-right cell's bottom faces the empty slot, not a seam.
        assertEquals(setOf(Edge.LEFT), facingEdges(d, l, 1))
        assertEquals(setOf(Edge.TOP), facingEdges(d, l, 2))
    }

    @Test
    fun aTightGridWhoseRowsDoNotLineUp() {
        val d = J.doc(shapes.take(4), 2, 2, GridMode.TIGHT)
        val l = layout(d)
        val x0 = l.cells[0].dst.right
        val x2 = l.cells[2].dst.right
        assertNotEquals(x0, x2)
        val expected = mutableSetOf("0R-1L", "2R-3L", "0B-2T", "1B-3T")
        expected.add(if (x0 > x2) "0B-3T" else "1B-2T")
        assertEquals(expected, pairs(d))
        // Each horizontal seam spans exactly the overlap of its two cells.
        for (s in seams(d, l).filter { !it.vertical }) {
            val a = l.cells[s.a.cell].slot
            val b = l.cells[s.b.cell].slot
            assertEquals(maxOf(a.left, b.left), s.x0)
            assertEquals(minOf(a.right, b.right), s.x1)
        }
    }

    @Test
    fun aTightShortLastRowFacesEveryCellAboveIt() {
        val d = J.doc(shapes.take(3), 2, 2, GridMode.TIGHT)
        val l = layout(d)
        assertEquals(setOf("0R-1L", "0B-2T", "1B-2T"), pairs(d))
        assertEquals(setOf(Edge.TOP), facingEdges(d, l, 2))
    }

    @Test
    fun everyOfferedLayout() {
        for (n in 2..9) for (g in layoutsFor(n)) for (mode in GridMode.values()) {
            val d = J.doc(shapes.take(n), g.rows, g.cols, mode, gap = 3)
            val l = layout(d)
            val s = seams(d, l)
            val rows = rowsOf(d)
            val vertical = rows.sumOf { it.count() - 1 }
            assertEquals("$n in $g $mode vertical", vertical, s.count { it.vertical })
            if (!isTight(d)) assertEquals("$n in $g $mode horizontal", n - rows[0].count(), s.count { !it.vertical })
            else assertTrue(s.count { !it.vertical } >= rows.size - 1)
            for (seam in s) {
                assertEquals(d.cells[seam.a.cell].id, seam.aId)
                assertEquals(d.cells[seam.b.cell].id, seam.bId)
                assertTrue(seam.x0 <= seam.x1 && seam.y0 <= seam.y1)
            }
            // Outer edges face no seam.
            val b = if (d.border) d.gap else 0
            for (c in l.cells) {
                val f = facingEdges(d, l, c.index)
                if (c.slot.left == b) assertTrue(Edge.LEFT !in f)
                if (c.slot.top == b) assertTrue(Edge.TOP !in f)
                if (c.slot.right == l.canvas.width - b) assertTrue(Edge.RIGHT !in f)
                if (c.slot.bottom == l.canvas.height - b) assertTrue(Edge.BOTTOM !in f)
            }
        }
    }
}
