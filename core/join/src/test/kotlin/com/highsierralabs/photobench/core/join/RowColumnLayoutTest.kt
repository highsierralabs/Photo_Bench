package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RowColumnLayoutTest {
    @Test
    fun aRowTakesTheTallestHeight() {
        val d = J.doc(J.sizes(4000, 3000, 3000, 4000), 1, 2)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(IntSize(8333, 4000), l.canvas)
        assertFalse(l.capped)
        assertEquals(1.0, l.scale, 0.0)
        assertEquals(IntRect(0, 0, 5333, 4000), l.cells[0].dst)
        assertEquals(IntRect(5333, 0, 8333, 4000), l.cells[1].dst)
        assertEquals(IntRect(0, 0, 4000, 3000).toRectD(), l.cells[0].src)
    }

    @Test
    fun aColumnTakesTheWidestWidth() {
        val d = J.doc(J.sizes(100, 50, 50, 100, 70, 70), 3, 1)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(IntSize(100, 350), l.canvas)
        assertEquals(listOf(50, 200, 100), l.cells.map { it.dst.height })
        assertEquals(listOf(100, 100, 100), l.cells.map { it.dst.width })
        assertEquals(listOf(0, 50, 250), l.cells.map { it.dst.top })
    }

    @Test
    fun aRowWithGapAndBorder() {
        val d = J.doc(J.sizes(100, 100, 200, 100), 1, 2, gap = 3, border = true)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(IntSize(309, 106), l.canvas)
        assertEquals(IntRect(3, 3, 103, 103), l.cells[0].dst)
        assertEquals(IntRect(106, 3, 306, 103), l.cells[1].dst)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun aColumnWithGapAndBorder() {
        val d = J.doc(J.sizes(100, 50, 50, 100), 2, 1, gap = 3, border = true)
        val l = layout(d)
        J.checkInvariants(d, l)
        assertEquals(IntSize(106, 259), l.canvas)
        assertEquals(IntRect(3, 3, 103, 53), l.cells[0].dst)
        assertEquals(IntRect(3, 56, 103, 256), l.cells[1].dst)
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun aRowWithGapNoBorder() {
        val d = J.doc(J.sizes(10, 10, 10, 10, 10, 10), 1, 3, gap = 3)
        val l = layout(d)
        assertEquals(IntSize(36, 10), l.canvas)
        assertEquals(listOf(0, 13, 26), l.cells.map { it.dst.left })
        J.checkCoverage(d, l, expectFull = true)
    }

    @Test
    fun rowsAndColumnsIgnoreTheGridMode() {
        for (mode in GridMode.values()) {
            val d = J.doc(J.sizes(4000, 3000, 3000, 4000), 1, 2, mode = mode)
            assertEquals(IntSize(8333, 4000), layout(d).canvas)
            val c = J.doc(J.sizes(100, 50, 50, 100, 70, 70), 3, 1, mode = mode)
            assertEquals(IntSize(100, 350), layout(c).canvas)
        }
    }

    @Test
    fun nothingIsCroppedInARow() {
        val d = J.doc(J.sizes(640, 480, 1080, 1920, 3000, 1000, 800, 800), 1, 4)
        val l = layout(d)
        J.checkInvariants(d, l)
        for ((i, c) in l.cells.withIndex()) {
            assertEquals(trimmedRect(d.cells[i]).toRectD(), c.src)
            assertEquals(l.canvas.height, c.dst.height)
        }
        assertEquals(l.canvas.width, l.cells.last().dst.right)
        assertEquals(1920, l.canvas.height)
    }
}
