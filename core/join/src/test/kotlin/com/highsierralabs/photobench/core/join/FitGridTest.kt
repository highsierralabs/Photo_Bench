package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FitGridTest {
    @Test
    fun picturesAreLetterboxedInsideTheirSlots() {
        val shapes = J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 640, 480, 1000, 1000)
        for (gap in intArrayOf(0, 12)) {
            val d = J.doc(shapes, 2, 3, GridMode.FIT, gap = gap, border = true)
            val l = layout(d)
            J.checkInvariants(d, l)
            for (c in l.cells) {
                assertTrue(J.inside(c.dst, c.slot))
                val touchesX = c.dst.left == c.slot.left && c.dst.right == c.slot.right
                val touchesY = c.dst.top == c.slot.top && c.dst.bottom == c.slot.bottom
                assertTrue("cell ${c.index} touches its slot on one axis", touchesX || touchesY)
                val t = trimmedRect(d.cells[c.index])
                assertEquals(t.toRectD(), c.src)
                val a = t.width.toDouble() / t.height
                assertTrue("cell ${c.index} aspect", abs(c.dst.width - a * c.dst.height) <= 1.0 + a)
                // Centred: the two margins differ by at most 1 px.
                assertTrue(abs((c.dst.left - c.slot.left) - (c.slot.right - c.dst.right)) <= 1)
                assertTrue(abs((c.dst.top - c.slot.top) - (c.slot.bottom - c.dst.bottom)) <= 1)
            }
        }
    }

    @Test
    fun noPictureIsShownBelowItsResolution() {
        val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2, GridMode.FIT)
        val l = layout(d)
        for (c in l.cells) {
            val t = trimmedRect(d.cells[c.index])
            assertTrue("cell ${c.index} ${c.dst} for $t", c.dst.width >= t.width - 1 && c.dst.height >= t.height - 1)
        }
    }
}
