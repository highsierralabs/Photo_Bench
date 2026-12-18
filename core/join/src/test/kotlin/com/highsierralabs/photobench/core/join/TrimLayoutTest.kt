package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TrimLayoutTest {
    private fun trimmed(d: JoinDoc, i: Int, t: Trim): JoinDoc =
        d.copy(cells = d.cells.mapIndexed { k, c -> if (k == i) c.copy(trim = t) else c })

    @Test
    fun aTrimClosesTheRowUp() {
        val d = J.doc(J.sizes(400, 300, 400, 300, 400, 300), 1, 3, gap = 5)
        val before = layout(d, cap = Long.MAX_VALUE)
        for (t in intArrayOf(1, 37, 100, 399)) {
            val after = layout(trimmed(d, 0, Trim(right = t)), cap = Long.MAX_VALUE)
            J.checkInvariants(trimmed(d, 0, Trim(right = t)), after)
            val s = before.cells[0].dst.width / before.cells[0].src.width
            assertTrue(abs((before.cells[0].dst.width - after.cells[0].dst.width) - t * s) <= 1.0)
            for (i in 1..2) assertTrue(abs((before.cells[i].dst.left - after.cells[i].dst.left) - t * s) <= 1.0)
            assertTrue(abs((before.canvas.width - after.canvas.width) - t * s) <= 1.0)
            assertEquals(before.canvas.height, after.canvas.height)
        }
    }

    @Test
    fun trimmingTheTallestLowersTheCommonHeight() {
        val d = J.doc(J.sizes(400, 300, 300, 400), 1, 2)
        assertEquals(400, layout(d).canvas.height)
        val l = layout(trimmed(d, 1, Trim(top = 100)))
        assertEquals(300, l.canvas.height)
        assertEquals(RectD(0.0, 100.0, 300.0, 400.0), l.cells[1].src)
    }

    @Test
    fun aFourEdgeTrimIsTheSource() {
        for (mode in listOf(GridMode.TIGHT, GridMode.FIT)) {
            val d = trimmed(J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2, mode), 0, Trim(10, 20, 30, 40))
            assertEquals(RectD(10.0, 20.0, 370.0, 260.0), layout(d).cells[0].src)
        }
        val fill = trimmed(J.doc(J.sizes(400, 300, 400, 300, 400, 300, 400, 300), 2, 2, GridMode.FILL), 0, Trim(10, 20, 30, 40))
        val src = layout(fill).cells[0].src
        assertTrue(src.left >= 10.0 && src.top >= 20.0 && src.right <= 370.0 && src.bottom <= 260.0)
    }

    @Test
    fun aTrimThatWouldLeaveNothingIsClamped() {
        val d = trimmed(J.doc(J.sizes(400, 300, 300, 400), 1, 2), 0, Trim(left = 300, right = 1000, top = 299, bottom = 5))
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(RectD(300.0, 299.0, 301.0, 300.0), l.cells[0].src)
        // The doc is not changed by the layout.
        assertEquals(Trim(left = 300, right = 1000, top = 299, bottom = 5), d.cells[0].trim)
    }

    @Test
    fun aColumnClosesUpVertically() {
        val d = J.doc(J.sizes(300, 200, 300, 200), 2, 1, gap = 4, border = true)
        val a = layout(d)
        val b = layout(trimmed(d, 0, Trim(bottom = 50)))
        assertEquals(a.canvas.height - 50, b.canvas.height)
        assertEquals(a.cells[1].dst.top - 50, b.cells[1].dst.top)
        assertEquals(a.canvas.width, b.canvas.width)
    }
}
