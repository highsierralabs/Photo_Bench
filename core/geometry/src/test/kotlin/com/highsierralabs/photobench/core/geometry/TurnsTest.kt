package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** M1: T01 §2.1's turn and flip algebra checked against core/model's own matrices, not trusted. */
class TurnsTest {
    private val eps = 1e-6

    private fun check(seed: Long, g: Geometry, src: IntSize, g2: Geometry, what: String, expect: (Double, Double, Double, Double) -> Pair<Double, Double>) {
        val m1 = g.sourceToOutput(src)
        val m2 = g2.sourceToOutput(src)
        val outW = g.crop.width
        val outH = g.crop.height
        val gen = Gen(seed * 31 + 7)
        for (i in 0 until 6) {
            val x = gen.range(-0.25, 1.25) * src.width
            val y = gen.range(-0.25, 1.25) * src.height
            val ox = m1.mapX(x, y); val oy = m1.mapY(x, y)
            val (ex, ey) = expect(ox, oy, outW, outH)
            val nx = m2.mapX(x, y); val ny = m2.mapY(x, y)
            assertTrue("seed $seed $what: $g -> $g2 point ($x, $y): want ($ex, $ey) got ($nx, $ny)",
                abs(nx - ex) <= eps && abs(ny - ey) <= eps)
        }
        assertEquals("seed $seed $what cropAuto", g.cropAuto, g2.cropAuto)
        assertTrue("seed $seed $what inside R: $g2", Brute.inside(g2, src))
    }

    @Test fun everyTurnAndFlipCarriesTheOutputAsThePictureMoves() {
        for (seed in 1L..2000L) {
            val gen = Gen(seed)
            val src = gen.size(1, 3001)
            val g = gen.geometry(src)
            check(seed, g, src, GeometryOps.turn(g, src, true), "clockwise") { x, y, _, h -> (h - y) to x }
            check(seed, g, src, GeometryOps.turn(g, src, false), "anticlockwise") { x, y, w, _ -> y to (w - x) }
            check(seed, g, src, GeometryOps.flip(g, src, true), "flip horizontal") { x, y, w, _ -> (w - x) to y }
            check(seed, g, src, GeometryOps.flip(g, src, false), "flip vertical") { x, y, _, h -> x to (h - y) }
        }
    }

    private fun near(a: Geometry, b: Geometry, tol: Double): Boolean =
        a.quarterTurns == b.quarterTurns && a.flip == b.flip && a.angleDeg == b.angleDeg && a.cropAuto == b.cropAuto &&
            abs(a.crop.left - b.crop.left) <= tol && abs(a.crop.top - b.crop.top) <= tol &&
            abs(a.crop.right - b.crop.right) <= tol && abs(a.crop.bottom - b.crop.bottom) <= tol

    @Test fun fourTurnsAndTwoFlipsReturnTheStart() {
        for (seed in 1L..2000L) {
            val gen = Gen(seed)
            val src = gen.size(1, 3001)
            val g = gen.geometry(src)
            var cw = g
            var ccw = g
            repeat(4) { cw = GeometryOps.turn(cw, src, true); ccw = GeometryOps.turn(ccw, src, false) }
            val hh = GeometryOps.flip(GeometryOps.flip(g, src, true), src, true)
            val vv = GeometryOps.flip(GeometryOps.flip(g, src, false), src, false)
            for ((name, r) in listOf("4 cw" to cw, "4 ccw" to ccw, "2 h" to hh, "2 v" to vv)) {
                assertTrue("seed $seed $name: $g -> $r", near(g, r, 1e-9))
            }
            // Whole-pixel crops (every committed crop is snapped) come back exactly.
            val s = GeometryOps.snap(g, src)
            var t = s
            repeat(4) { t = GeometryOps.turn(t, src, true) }
            if (s.angleDeg == 0.0) {
                assertEquals("seed $seed snapped, 4 turns", s, t)
                assertEquals("seed $seed snapped, 2 flips", s, GeometryOps.flip(GeometryOps.flip(s, src, true), src, true))
                assertEquals("seed $seed snapped, 2 flips", s, GeometryOps.flip(GeometryOps.flip(s, src, false), src, false))
            }
        }
    }

    @Test fun outputSizeSwapsOnATurnAndStaysOnAFlip() {
        for (seed in 1L..500L) {
            val gen = Gen(seed)
            val src = gen.size(1, 3001)
            val g = GeometryOps.snap(gen.geometry(src), src)
            val o = g.outputSize(src)
            assertEquals("seed $seed", o.swapped(), GeometryOps.turn(g, src, true).outputSize(src))
            assertEquals("seed $seed", o.swapped(), GeometryOps.turn(g, src, false).outputSize(src))
            assertEquals("seed $seed", o, GeometryOps.flip(g, src, true).outputSize(src))
            assertEquals("seed $seed", o, GeometryOps.flip(g, src, false).outputSize(src))
        }
    }

    @Test fun theOrientationFollowsTheGroupIdentities() {
        val src = IntSize(400, 300)
        for (q in 0..3) for (f in listOf(false, true)) {
            val frame = if (q % 2 == 1) src.swapped() else src
            val g = Geometry(q, f, 0.0, RectD.of(frame))
            assertEquals((q + 1) % 4, GeometryOps.turn(g, src, true).quarterTurns)
            assertEquals((q + 3) % 4, GeometryOps.turn(g, src, false).quarterTurns)
            assertEquals((4 - q) % 4, GeometryOps.flip(g, src, true).quarterTurns)
            assertEquals((6 - q) % 4, GeometryOps.flip(g, src, false).quarterTurns)
            assertEquals(!f, GeometryOps.flip(g, src, true).flip)
            // A flipped identity-frame crop is the whole frame again, and the angle 0 stays +0.0 (never -0.0).
            assertEquals(RectD.of(frame), GeometryOps.flip(g, src, false).crop)
            assertEquals(0.0.toBits(), GeometryOps.flip(g, src, true).angleDeg.toBits())
        }
        val g = Geometry(0, false, 7.5, Inscribed.largestArea(400.0, 300.0, 7.5))
        assertEquals(-7.5, GeometryOps.flip(g, src, true).angleDeg, 0.0)
        assertEquals(7.5, GeometryOps.turn(g, src, true).angleDeg, 0.0)
    }
}
