package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6: degenerate inputs; every public function returns a finite crop inside R and never throws. */
class TotalityTest {
    private val sizes = listOf(IntSize(1, 1), IntSize(1, 10000), IntSize(10000, 1), IntSize(2, 3), IntSize(400, 300))
    private val angles = listOf(0.0, 45.0, -45.0, 0.1, Double.NaN, Double.POSITIVE_INFINITY, 1000.0)
    private val deltas = listOf(Vec2(0.0, 0.0), Vec2(1e9, -1e9), Vec2(-0.5, 0.25), Vec2(Double.NaN, 3.0), Vec2(Double.NEGATIVE_INFINITY, 0.0), Vec2(1e-300, 1e-300))
    private val minSides = listOf(16.0, 1e6, -5.0, Double.NaN)

    private fun ok(ctx: String, g: Geometry, src: IntSize) {
        assertTrue(ctx, Brute.finite(g.crop) && !g.crop.isEmpty)
        assertTrue("$ctx outside: $g", Brute.inside(g, src))
    }

    @Test fun everyOperationOnDegenerateFrames() {
        for (src in sizes) for (q in 0..3) for (a in angles) {
            val f = if (q % 2 == 1) src.swapped() else src
            val starts = listOf(
                Geometry(q, false, 0.0, RectD.of(f)),
                GeometryOps.straighten(Geometry(q, true, 0.0, RectD.of(f)), src, a, AspectPreset.FREE),
                GeometryOps.straighten(Geometry(q, false, 0.0, RectD(0.0, 0.0, 1e-9, 1e-9), cropAuto = false), src, a, AspectPreset.R16_9),
                // A hand-made crop far outside the frame (a caller's mistake).
                Geometry(q, false, GeometryOps.clampAngle(a), RectD(-5000.0, -5000.0, -4000.0, 7000.0), cropAuto = false),
            )
            for (st in starts) {
                val ctx = "$src q=$q a=$a start=$st"
                for (p in AspectPreset.values()) {
                    ok("$ctx straighten $p", GeometryOps.straighten(st, src, a, p), src)
                    ok("$ctx preset $p", GeometryOps.applyPreset(st, src, p), src)
                    ok("$ctx reset $p", GeometryOps.resetCrop(st, src, p), src)
                    for (h in CropHandle.values()) for (d in deltas) for (m in minSides) {
                        ok("$ctx drag $p $h $d $m", GeometryOps.dragCrop(st, src, h, d, p, m), src)
                    }
                }
                ok("$ctx turn", GeometryOps.turn(st, src, true), src)
                ok("$ctx turn", GeometryOps.turn(st, src, false), src)
                ok("$ctx flip", GeometryOps.flip(st, src, true), src)
                ok("$ctx flip", GeometryOps.flip(st, src, false), src)
                ok("$ctx snap", GeometryOps.snap(st, src), src)
            }
        }
    }

    @Test fun inscribedTakesAnything() {
        val bad = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0, 0.0)
        for (w in bad + 300.0) for (h in bad + 200.0) for (a in angles) {
            for (box in listOf(Inscribed.largestArea(w, h, a), Inscribed.largestOfAspect(w, h, a, Double.NaN), Inscribed.ofAspect(w, h, a, -1.0, Double.NaN, 5.0))) {
                assertTrue("$w $h $a $box", Brute.finite(box))
            }
        }
        for (box in listOf(RectD(Double.NaN, 0.0, 1.0, 1.0), RectD(10.0, 10.0, 5.0, 5.0), RectD(3.0, 3.0, 3.0, 3.0), RectD(0.0, 0.0, Double.POSITIVE_INFINITY, 2.0))) {
            val r = Inscribed.shrinkToFit(300.0, 200.0, 12.0, box)
            assertEquals(Inscribed.largestArea(300.0, 200.0, 12.0), r)
        }
    }

    @Test fun anEmptySourceComesBackAsGiven() {
        val g = Geometry.identity(IntSize(10, 10))
        val empty = IntSize(0, 0)
        assertEquals(g, GeometryOps.straighten(g, empty, 10.0, AspectPreset.FREE))
        assertEquals(g, GeometryOps.turn(g, empty, true))
        assertEquals(g.crop, GeometryOps.dragCrop(g, empty, CropHandle.MOVE, Vec2(5.0, 5.0), AspectPreset.FREE).crop)
        val r = Resize.compute(IntSize(0, 0), ResizeRequest.ByWidth(10))
        assertTrue(r.width >= 1 && r.height >= 1 && r.scaleX.isFinite() && r.scaleY.isFinite())
        val m = Resize.maxAtAspect(IntSize(0, 5))
        assertTrue(m.width >= 1 && m.height >= 1)
    }
}
