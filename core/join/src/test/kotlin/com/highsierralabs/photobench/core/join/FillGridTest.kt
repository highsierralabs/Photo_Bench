package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class FillGridTest {
    private val shapes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500)

    private fun withFill(d: JoinDoc, i: Int, x: Double, y: Double = 0.0): JoinDoc =
        d.copy(cells = d.cells.mapIndexed { k, c -> if (k == i) c.copy(fill = FillOffset(x, y)) else c })

    @Test
    fun theWindowHasTheSlotsAspectAndStaysInsideThePicture() {
        val d = J.doc(shapes, 2, 2, GridMode.FILL, gap = 4)
        val l = layout(d)
        J.checkInvariants(d, l)
        for (c in l.cells) {
            assertEquals(c.slot, c.dst)
            val slotAspect = c.slot.width.toDouble() / c.slot.height
            assertEquals(slotAspect, c.src.width / c.src.height, 1e-9)
            assertEquals(1.0, max(c.src.width / trimmedRect(d.cells[c.index]).width, c.src.height / trimmedRect(d.cells[c.index]).height), 1e-9)
        }
        // Every slot the same size.
        assertEquals(1, l.cells.map { it.slot.width to it.slot.height }.toSet().size)
    }

    @Test
    fun noPictureBelowItsResolutionAtNaturalSize() {
        val d = J.doc(shapes, 2, 2, GridMode.FILL)
        val l = layout(d)
        for (c in l.cells) {
            val s = c.dst.width / c.src.width
            assertTrue("cell ${c.index} at scale $s", s >= 1.0 - 1.0 / min(c.src.width, c.src.height))
        }
    }

    @Test
    fun offsetsMoveTheWindowAcrossTheSlack() {
        val d = J.doc(shapes, 2, 2, GridMode.FILL)
        // Cell 2 (500x200) is wider than the cell's aspect: its slack is horizontal.
        val left = layout(withFill(d, 2, -1.0)).cells[2].src
        val mid = layout(d).cells[2].src
        val right = layout(withFill(d, 2, 1.0)).cells[2].src
        assertEquals(0.0, left.left, 1e-9)
        assertEquals(500.0, right.right, 1e-9)
        assertEquals(250.0, mid.centerX, 1e-9)
        assertEquals(0.0, mid.top, 1e-9)
        assertEquals(200.0, mid.bottom, 1e-9)
        // Vertical offset on a picture with horizontal slack does nothing.
        assertEquals(mid, layout(withFill(d, 2, 0.0, 1.0)).cells[2].src)
        // Cell 1 (300x400) has vertical slack.
        assertEquals(0.0, layout(withFill(d, 1, 0.0, -1.0)).cells[1].src.top, 1e-9)
        assertEquals(400.0, layout(withFill(d, 1, 0.0, 1.0)).cells[1].src.bottom, 1e-9)
    }

    @Test
    fun aPictureOfTheCellsAspectHasNoSlack() {
        val d = J.doc(J.sizes(400, 300, 800, 600, 200, 150, 1200, 900), 2, 2, GridMode.FILL)
        val l = layout(d)
        for (i in 0 until 4) {
            val a = layout(withFill(d, i, -1.0, 1.0)).cells[i].src
            val b = l.cells[i].src
            assertEquals(b.left, a.left, 1e-6)
            assertEquals(b.top, a.top, 1e-6)
            assertEquals(trimmedRect(d.cells[i]).toRectD().width, b.width, 1e-6)
        }
    }
}
