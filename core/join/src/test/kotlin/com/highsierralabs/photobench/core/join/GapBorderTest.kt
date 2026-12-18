package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class GapBorderTest {
    private val squares = J.sizes(100, 100, 100, 100, 100, 100, 100, 100)

    @Test
    fun gridCanvasByHand() {
        for (mode in listOf(GridMode.FILL, GridMode.FIT, GridMode.TIGHT)) for (gap in intArrayOf(0, 1, 17)) for (border in listOf(false, true)) {
            val d = J.doc(squares, 2, 2, mode, gap, border)
            val l = layout(d)
            J.checkInvariants(d, l)
            val b = if (border) gap else 0
            assertEquals("$mode gap $gap border $border", IntSize(200 + gap + 2 * b, 200 + gap + 2 * b), l.canvas)
            assertEquals(IntRect(b, b, b + 100, b + 100), l.cells[0].dst)
            assertEquals(IntRect(b + 100 + gap, b + 100 + gap, b + 200 + gap, b + 200 + gap), l.cells[3].dst)
        }
    }

    @Test
    fun theDefaultGapIsZero() {
        val d = J.doc(squares.take(2), 1, 2)
        assertEquals(0, d.gap)
        assertEquals(IntSize(200, 100), layout(d).canvas)
    }

    @Test
    fun aBorderWithoutGapIsNothing() {
        val d = J.doc(squares.take(3), 1, 3, gap = 0, border = true)
        assertEquals(IntSize(300, 100), layout(d).canvas)
    }

    @Test
    fun rowAndColumnByHand() {
        val row = layout(J.doc(J.sizes(100, 100, 200, 100, 50, 100), 1, 3, gap = 17, border = true))
        assertEquals(IntSize(17 * 4 + 350, 100 + 34), row.canvas)
        assertEquals(listOf(17, 134, 351), row.cells.map { it.dst.left })
        val col = layout(J.doc(J.sizes(100, 100, 100, 200), 2, 1, gap = 1))
        assertEquals(IntSize(100, 301), col.canvas)
        assertEquals(101, col.cells[1].dst.top)
    }
}
