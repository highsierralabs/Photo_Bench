package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FillDragTest {
    private val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2, GridMode.FILL, gap = 3)

    @Test
    fun theContentFollowsTheFinger() {
        val start = layout(d)
        val before = start.cells[2].src
        val s = start.cells[2].dst.width / before.width
        val r = fillForDrag(d, 2, 10.0, 0.0, start)
        assertTrue(r.cells[2].fill.x < 0.0)
        val after = layout(r).cells[2].src
        // Dragging right by 10 canvas px moves the window left by 10 / scale source px: the picture moves right with the finger.
        assertEquals(before.left - 10.0 / s, after.left, 1e-6)
        assertEquals(before.top, after.top, 1e-9)
        // A slow drag (each step from the start) ends where one step does.
        var last = d
        for (k in 1..50) last = fillForDrag(d, 2, 0.2 * k, 0.0, start)
        assertEquals(r.cells[2].fill.x, last.cells[2].fill.x, 1e-12)
    }

    @Test
    fun theLimitsHold() {
        assertEquals(FillOffset(-1.0, 0.0), fillForDrag(d, 2, 1e6, 0.0).cells[2].fill)
        assertEquals(FillOffset(1.0, 0.0), fillForDrag(d, 2, -1e6, 0.0).cells[2].fill)
        assertEquals(FillOffset(0.0, -1.0), fillForDrag(d, 1, 0.0, 1e6).cells[1].fill)
        val l = layout(fillForDrag(d, 2, -1e6, 0.0))
        assertEquals(500.0, l.cells[2].src.right, 1e-9)
    }

    @Test
    fun noSlackNoChange() {
        // Cell 2 has only horizontal slack: a vertical drag changes nothing.
        assertEquals(d, fillForDrag(d, 2, 0.0, 40.0))
        val same = J.doc(List(4) { 400 to 300 }, 2, 2, GridMode.FILL)
        assertEquals(same, fillForDrag(same, 0, 30.0, 30.0))
        // Fit and tight show the whole picture: nothing to move.
        assertEquals(d.copy(mode = GridMode.FIT), fillForDrag(d.copy(mode = GridMode.FIT), 2, 30.0, 0.0))
        assertEquals(d.copy(mode = GridMode.TIGHT), fillForDrag(d.copy(mode = GridMode.TIGHT), 2, 30.0, 0.0))
        assertEquals(d, fillForDrag(d, 9, 30.0, 0.0))
    }
}
