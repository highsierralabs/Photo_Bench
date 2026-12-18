package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.roundToLong

/** M4: whole pixels for a commit. */
class SnapTest {
    private fun whole(v: Double) = v == floor(v)

    @Test fun atZeroDegreesEdgesMoveInwardToWholePixels() {
        val gen = Gen(31)
        repeat(3000) {
            val src = gen.size(1, 3000)
            val crop = gen.handMadeCrop(src, 0.0)
            val g = Geometry(0, false, 0.0, crop, gen.bool())
            val s = GeometryOps.snap(g, src)
            val b = s.crop
            val ctx = "$src $crop -> $b"
            assertTrue(ctx, whole(b.left) && whole(b.top) && whole(b.right) && whole(b.bottom))
            assertTrue(ctx, b.left >= 0 && b.top >= 0 && b.right <= src.width && b.bottom <= src.height)
            assertTrue(ctx, b.width >= 1 && b.height >= 1)
            if (crop.width >= 2) assertTrue(ctx, b.left >= crop.left - 1e-6 && b.right <= crop.right + 1e-6)
            assertEquals(ctx, s.outputSize(src), IntSize(b.width.toInt(), b.height.toInt()))
            assertEquals(g.cropAuto, s.cropAuto)
        }
        // The whole frame stays the whole frame, and the identity stays the identity.
        val src = IntSize(301, 199)
        assertTrue(GeometryOps.snap(Geometry.identity(src), src).isIdentity(src))
        assertEquals(RectD(10.0, 20.0, 30.0, 40.0), GeometryOps.snap(Geometry(0, false, 0.0, RectD(10.0 - 1e-9, 20.0, 30.0 + 1e-9, 40.0)), src).crop)
    }

    @Test fun atOtherAnglesSidesAreWholeAndInside() {
        val gen = Gen(32)
        repeat(3000) {
            val src = gen.size(2, 3000)
            val a = gen.range(-45.0, 45.0).let { if (it == 0.0) 1.0 else it }
            val crop = gen.handMadeCrop(src, a)
            val g = Geometry(0, false, a, crop, gen.bool())
            val s = GeometryOps.snap(g, src)
            val b = s.crop
            val ctx = "$src $a $crop -> $b"
            assertTrue(ctx, Brute.inside(s, src))
            if (b != crop) {
                assertEquals(ctx, b.width, b.width.roundToLong().toDouble(), 1e-9)
                assertEquals(ctx, b.height, b.height.roundToLong().toDouble(), 1e-9)
                assertTrue(ctx, b.width >= 1 && b.height >= 1)
                assertEquals(ctx, s.outputSize(src), IntSize(b.width.roundToLong().toInt(), b.height.roundToLong().toInt()))
            } else {
                // Unsnapped only when no box of whole sides fits.
                assertTrue(ctx, crop.width < 1.5 || crop.height < 1.5)
            }
        }
    }
}
