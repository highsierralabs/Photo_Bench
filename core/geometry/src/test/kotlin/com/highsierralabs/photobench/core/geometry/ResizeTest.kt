package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** M5: ED-1's figures and PF-2's cap. */
class ResizeTest {
    private fun size(r: ResizeResult) = IntSize(r.width, r.height)

    @Test fun knownFigures() {
        assertEquals(IntSize(4000, 3000), size(Resize.compute(IntSize(8160, 6120), ResizeRequest.ByWidth(4000))))
        assertEquals(IntSize(999, 666), size(Resize.compute(IntSize(3000, 2000), ResizeRequest.ByPercent(33.3))))
        assertEquals(IntSize(1, 1), size(Resize.compute(IntSize(1, 1), ResizeRequest.ByPercent(1.0))))
        assertEquals(IntSize(3, 1), size(Resize.compute(IntSize(101, 37), ResizeRequest.ByHeight(1))))
        assertEquals(IntSize(100, 5000), size(Resize.compute(IntSize(3000, 2000), ResizeRequest.Exact(100, 5000))))
        assertEquals(IntSize(1, 1), size(Resize.compute(IntSize(300, 200), ResizeRequest.Exact(0, -5))))
        assertEquals(IntSize(3000, 2000), size(Resize.compute(IntSize(3000, 2000), ResizeRequest.ByPercent(Double.NaN))))
        assertEquals(IntSize(3000, 2000), size(Resize.compute(IntSize(3000, 2000), ResizeRequest.ByPercent(-4.0))))
        val r = Resize.compute(IntSize(3000, 2000), ResizeRequest.ByWidth(1500))
        assertEquals(r.scaleX, r.scaleY, 0.0)
        assertFalse(r.capped)
    }

    @Test fun overTheCapIsCappedAndSaysSo() {
        val r = Resize.compute(IntSize(3000, 3000), ResizeRequest.Exact(9000, 9000))
        assertTrue(r.capped)
        assertEquals(9000, r.requestedWidth); assertEquals(9000, r.requestedHeight)
        assertTrue(r.width.toLong() * r.height <= Limits.PIXEL_CAP)
        assertTrue(abs(r.width - r.height) <= 1)
        val l = Resize.compute(IntSize(3000, 3000), ResizeRequest.ByWidth(9000))
        assertTrue(l.capped)
        assertTrue(l.width.toLong() * l.height <= Limits.PIXEL_CAP)
        assertEquals(l.scaleX, l.scaleY, 0.0)
        val side = Resize.compute(IntSize(7000, 1), ResizeRequest.Exact(70000, 10))
        assertTrue(side.capped)
        assertEquals(Limits.MAX_SIDE, side.width)
        assertEquals(9, side.height)
        val lockedSide = Resize.compute(IntSize(7000, 1), ResizeRequest.ByWidth(70000))
        assertTrue(lockedSide.capped)
        assertTrue(lockedSide.width <= Limits.MAX_SIDE)
    }

    @Test fun maxAtAspectIsTheLastUncappedWidth() {
        for (base in listOf(IntSize(3000, 2000), IntSize(8160, 6120), IntSize(1, 1), IntSize(101, 37), IntSize(1, 70000), IntSize(50000, 3))) {
            val m = Resize.maxAtAspect(base)
            val atW = Resize.compute(base, ResizeRequest.ByWidth(m.width))
            val atH = Resize.compute(base, ResizeRequest.ByHeight(m.height))
            assertFalse("$base $m", atW.capped && m.width > 1)
            assertFalse("$base $m", atH.capped && m.height > 1)
            assertTrue("$base $m", atW.width.toLong() * atW.height <= Limits.PIXEL_CAP)
            if (m.width < Limits.MAX_SIDE) assertTrue("$base $m", Resize.compute(base, ResizeRequest.ByWidth(m.width + 1)).capped)
            if (m.height < Limits.MAX_SIDE) assertTrue("$base $m", Resize.compute(base, ResizeRequest.ByHeight(m.height + 1)).capped)
        }
    }

    @Test fun theScalesGiveTheDimensionsThroughTheModelFormula() {
        val gen = Gen(41)
        for (case in 0 until 5000) {
            val base = IntSize(gen.int(1, 9000), gen.int(1, 9000))
            val req = when (gen.int(0, 3)) {
                0 -> ResizeRequest.ByWidth(gen.int(1, 20000))
                1 -> ResizeRequest.ByHeight(gen.int(1, 20000))
                2 -> ResizeRequest.Exact(gen.int(1, 20000), gen.int(1, 20000))
                else -> ResizeRequest.ByPercent(gen.range(0.1, 400.0))
            }
            val r = Resize.compute(base, req)
            val ctx = "case $case: $base $req -> $r"
            assertEquals(ctx, IntSize(r.width, r.height), EditDoc.outputPixelSize(base, r.scaleX, r.scaleY))
            assertTrue(ctx, r.width.toLong() * r.height <= Limits.PIXEL_CAP)
            assertTrue(ctx, r.width <= Limits.MAX_SIDE && r.height <= Limits.MAX_SIDE)
            assertTrue(ctx, r.width >= 1 && r.height >= 1)
            if (!r.capped) { assertEquals(ctx, r.requestedWidth, r.width); assertEquals(ctx, r.requestedHeight, r.height) }
            if (req !is ResizeRequest.Exact) assertEquals(ctx, r.scaleX, r.scaleY, 0.0)
            when (req) {
                is ResizeRequest.ByWidth -> if (!r.capped) assertEquals(ctx, req.width, r.width)
                is ResizeRequest.ByHeight -> if (!r.capped) assertEquals(ctx, req.height, r.height)
                else -> {}
            }
        }
    }
}
