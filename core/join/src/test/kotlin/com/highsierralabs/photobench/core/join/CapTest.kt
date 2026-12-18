package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class CapTest {
    @Test
    fun nineFiftyMegapixelPhotosInAThreeByThree() {
        val d = J.doc(List(9) { 8160 to 6120 }, 3, 3, GridMode.FILL)
        val natural = layout(d, cap = Long.MAX_VALUE)
        assertEquals(IntSize(24480, 18360), natural.canvas)
        assertFalse(natural.capped)
        val l = layout(d)
        J.checkInvariants(d, l, Limits.PIXEL_CAP, Limits.MAX_SIDE)
        assertTrue(l.capped)
        assertEquals(IntSize(24480, 18360), l.natural)
        val ideal = sqrt(Limits.PIXEL_CAP.toDouble() / (24480.0 * 18360.0))
        assertTrue("scale ${l.scale} vs $ideal", l.scale <= ideal && l.scale > ideal * 0.999)
        for ((i, c) in l.cells.withIndex()) {
            val n = natural.cells[i].dst
            assertTrue("cell $i width", abs(c.dst.width - n.width * l.scale) <= 1.0)
            assertTrue("cell $i height", abs(c.dst.height - n.height * l.scale) <= 1.0)
        }
        // The largest that fits: one more row of cells would pass the cap.
        assertTrue(l.canvas.pixels > Limits.PIXEL_CAP * 0.998)
        println("CAP 3x3 of 8160x6120: canvas ${l.canvas} (${l.canvas.pixels} px), scale ${l.scale}")
    }

    @Test
    fun panoramasAreCappedBySide() {
        val d = J.doc(List(4) { 20000 to 500 }, 1, 4)
        val l = layout(d)
        J.checkInvariants(d, l, Limits.PIXEL_CAP, Limits.MAX_SIDE)
        assertEquals(IntSize(80000, 500), l.natural)
        assertTrue(l.natural.pixels < Limits.PIXEL_CAP)
        assertTrue(l.capped)
        assertTrue(l.canvas.width <= Limits.MAX_SIDE && l.canvas.width > Limits.MAX_SIDE - 4)
        assertEquals(65500.0 / 80000.0, l.scale, 1e-3)
        assertEquals(l.canvas.width, l.cells[3].dst.right)
    }

    @Test
    fun aSmallCapGivesAValidLayout() {
        for (mode in GridMode.values()) for (gap in intArrayOf(0, 3, 40)) {
            val d = J.doc(List(9) { 8160 to 6120 }, 3, 3, mode, gap, border = true)
            val l = layout(d, cap = 10_000)
            J.checkInvariants(d, l, cap = 10_000)
            assertTrue(l.capped)
        }
    }

    @Test
    fun gapAndBorderAreKeptUnderTheCap() {
        val d = J.doc(List(9) { 8160 to 6120 }, 3, 3, GridMode.FILL, gap = 100, border = true)
        val l = layout(d)
        J.checkInvariants(d, l, Limits.PIXEL_CAP)
        assertEquals(100, l.cells[0].dst.left)
        assertEquals(100, l.cells[1].dst.left - l.cells[0].dst.right)
        assertEquals(100, l.canvas.width - l.cells[2].dst.right)
        assertEquals(IntSize(24480 + 400, 18360 + 400), l.natural)
    }

    @Test
    fun theGapShrinksOnlyWhenNothingElseFits() {
        val d = J.doc(List(9) { 100 to 100 }, 3, 3, GridMode.FILL, gap = 1000, border = true)
        val l = layout(d, cap = 10_000)
        J.checkInvariants(d, l, cap = 10_000)
        assertTrue(l.capped)
        val gap = l.cells[1].dst.left - l.cells[0].dst.right
        assertTrue("gap $gap", gap in 1 until 1000)
        assertEquals(gap, l.cells[0].dst.left)
    }

    @Test
    fun theNaturalLayoutIsNotCappedBySideEither() {
        val d = J.doc(List(4) { 20000 to 500 }, 1, 4)
        val l = layout(d, cap = Long.MAX_VALUE)
        assertFalse(l.capped)
        assertEquals(IntSize(80000, 500), l.canvas)
    }

    @Test
    fun underTheCapNothingChanges() {
        val d = J.doc(List(4) { 4000 to 3000 }, 2, 2, GridMode.FILL)
        val l = layout(d)
        assertFalse(l.capped)
        assertEquals(1.0, l.scale, 0.0)
        assertEquals(l.natural, l.canvas)
        assertEquals(IntSize(8000, 6000), l.canvas)
    }
}
