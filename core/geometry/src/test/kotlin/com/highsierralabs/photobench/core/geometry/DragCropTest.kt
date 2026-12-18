package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** M3: the drags a user makes, for FREE, 4:3 and 9:16, unturned and at 12.5 degrees. */
class DragCropTest {
    private val src = IntSize(1200, 900)
    private val presets = listOf(AspectPreset.FREE, AspectPreset.R4_3, AspectPreset.R9_16)
    private val angles = listOf(0.0, 12.5)
    private val handles = CropHandle.values().toList()

    private fun start(angle: Double, preset: AspectPreset): Geometry {
        val ratio = preset.ratio(src)
        val big = if (ratio == null) Inscribed.largestArea(1200.0, 900.0, angle) else Inscribed.largestOfAspect(1200.0, 900.0, angle, ratio)
        return Geometry(0, false, angle, Brute.scaled(big, 0.6), false)
    }

    private fun drag(g: Geometry, h: CropHandle, dx: Double, dy: Double, p: AspectPreset, minSide: Double = 16.0) =
        GeometryOps.dragCrop(g, src, h, Vec2(dx, dy), p, minSide)

    private fun assertBox(msg: String, want: RectD, got: RectD, tol: Double = 1e-9) {
        assertTrue("$msg: want $want got $got",
            abs(want.left - got.left) <= tol && abs(want.top - got.top) <= tol &&
                abs(want.right - got.right) <= tol && abs(want.bottom - got.bottom) <= tol)
    }

    /** The delta of a d px drag outward (d > 0) or inward for the handle, and the box it should give when room allows. */
    private fun shortCase(b: RectD, h: CropHandle, d: Double, ratio: Double?): Pair<Vec2, RectD> {
        val sx = h.sx; val sy = h.sy
        if (h == CropHandle.MOVE) return Vec2(d, -d / 2) to b.translate(d, -d / 2)
        if (ratio != null && sx != 0 && sy == 0) {
            val hh = d / (2 * ratio)
            return Vec2(sx * d, 0.0) to RectD(if (sx < 0) b.left - d else b.left, b.top - hh, if (sx > 0) b.right + d else b.right, b.bottom + hh)
        }
        if (ratio != null && sx == 0) {
            val hw = d * ratio / 2
            return Vec2(0.0, sy * d) to RectD(b.left - hw, if (sy < 0) b.top - d else b.top, b.right + hw, if (sy > 0) b.bottom + d else b.bottom)
        }
        val ddx = sx * d
        val ddy = if (ratio != null) sy * d / ratio else sy * d
        val r = RectD(
            if (sx < 0) b.left + ddx else b.left, if (sy < 0) b.top + ddy else b.top,
            if (sx > 0) b.right + ddx else b.right, if (sy > 0) b.bottom + ddy else b.bottom,
        )
        return Vec2(ddx, ddy) to r
    }

    @Test fun aShortDragMovesExactlyThatMuch() {
        for (a in angles) for (p in presets) for (h in handles) for (d in listOf(2.0, -2.0)) {
            val g = start(a, p)
            val (delta, want) = shortCase(g.crop, h, d, p.ratio(src))
            val r = drag(g, h, delta.x, delta.y, p)
            assertBox("$a $p $h $d", want, r.crop)
            assertFalse(r.cropAuto)
            assertEquals(a, r.angleDeg, 0.0)
        }
    }

    @Test fun aSlowDragEndsWhereOneStepDoes() {
        for (a in angles) for (p in presets) for (h in handles) {
            val g = start(a, p)
            val dx = 400.0 * (if (h.sx == 0) 0.3 else h.sx.toDouble()); val dy = 300.0 * (if (h.sy == 0) -0.2 else h.sy.toDouble())
            var last: Geometry? = null
            for (i in 1..200) {
                last = drag(g, h, dx * i / 200, dy * i / 200, p)
                assertTrue("$a $p $h step $i", Brute.inside(last, src))
            }
            assertEquals("$a $p $h", drag(g, h, dx, dy, p), last)
        }
    }

    @Test fun aReversalReturnsExactlyToTheStart() {
        for (a in angles) for (p in presets) for (h in handles) {
            val g = start(a, p)
            for (i in 0..300) drag(g, h, i.toDouble() * (h.sx.takeIf { it != 0 } ?: 1), i.toDouble() * (h.sy.takeIf { it != 0 } ?: 1), p)
            val back = drag(g, h, 0.0, 0.0, p)
            assertEquals("$a $p $h", g.crop, back.crop)
        }
    }

    private fun outward(h: CropHandle): Vec2 = if (h == CropHandle.MOVE) Vec2(1.0, 1.0) else Vec2(h.sx.toDouble(), h.sy.toDouble())

    /** The outward unit normal of the edge of R that (x, y) lies on (within 1e-6 px), or null. */
    private fun touchedNormal(angle: Double, x: Double, y: Double): Vec2? {
        val v = Brute.vertices(1200.0, 900.0, angle)
        for (i in 0 until 4) {
            val x1 = v[2 * i]; val y1 = v[2 * i + 1]; val x2 = v[(2 * i + 2) % 8]; val y2 = v[(2 * i + 3) % 8]
            val len = sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1))
            val d = ((x2 - x1) * (y - y1) - (y2 - y1) * (x - x1)) / len
            if (abs(d) < 1e-6) return Vec2((y2 - y1) / len, -(x2 - x1) / len)
        }
        return null
    }

    @Test fun pushingOutwardAtTheEdgeChangesNothing() {
        for (a in angles) for (p in presets) for (h in handles) {
            val g = start(a, p)
            val o = outward(h)
            // A finger that keeps pushing outward past the limit changes nothing.
            val g1 = drag(g, h, 5000 * o.x, 5000 * o.y, p)
            assertBox("$a $p $h further", g1.crop, drag(g, h, 6000 * o.x, 6000 * o.y, p).crop, 0.0)
            // A new drag that starts at the edge and pushes straight out of it changes nothing.
            val push: Vec2
            val held: Geometry
            if (p == AspectPreset.FREE && h.sx != 0 && h.sy != 0) {
                // A free corner, pushed sideways onto R's edge (or onto the limit the other corners set), then pushed
                // out along that edge's normal (or sideways again).
                held = drag(g, h, 5000.0 * h.sx, 0.0, p)
                val cx = if (h.sx > 0) held.crop.right else held.crop.left
                val cy = if (h.sy > 0) held.crop.bottom else held.crop.top
                val n = touchedNormal(a, cx, cy)
                push = if (n != null && a != 0.0) Vec2(5 * n.x, 5 * n.y) else Vec2(5.0 * h.sx, 0.0)
            } else {
                held = g1
                push = Vec2(50 * o.x, 50 * o.y)
            }
            val g2 = drag(held, h, push.x, push.y, p)
            assertBox("$a $p $h push $push", held.crop, g2.crop, 1e-6)
        }
    }

    @Test fun pastTheEdgeAndBackFollowsTheFingerAgain() {
        for (a in angles) for (p in presets) for (h in handles) {
            val g = start(a, p)
            val o = outward(h)
            val far = drag(g, h, 5000 * o.x, 5000 * o.y, p)
            assertTrue(Brute.inside(far, src))
            val (delta, want) = shortCase(g.crop, h, 10.0, p.ratio(src))
            assertBox("$a $p $h", want, drag(g, h, delta.x, delta.y, p).crop)
        }
    }

    @Test fun aCornerDraggedPastAnEdgeSlidesAlongIt() {
        val g0 = start(0.0, AspectPreset.FREE)
        val r0 = drag(g0, CropHandle.BOTTOM_RIGHT, 5000.0, 20.0, AspectPreset.FREE).crop
        assertEquals(1200.0, r0.right, 0.0)
        assertEquals(g0.crop.bottom + 20.0, r0.bottom, 1e-9)
        val g = start(12.5, AspectPreset.FREE)
        var prev = Double.NEGATIVE_INFINITY
        val bottoms = ArrayList<Double>()
        for (d in listOf(-40.0, -20.0, 0.0, 20.0, 40.0)) {
            val r = drag(g, CropHandle.BOTTOM_RIGHT, 5000.0, d, AspectPreset.FREE)
            assertTrue(Brute.inside(r, src))
            assertTrue("bottom at $d: ${r.crop.bottom} after $prev", r.crop.bottom >= prev - 1e-9)
            prev = r.crop.bottom
            bottoms.add(r.crop.bottom)
        }
        assertTrue("the free coordinate kept moving: $bottoms", bottoms.last() - bottoms.first() > 30.0)
    }

    @Test fun aHandleDraggedThroughItsOppositeStopsAtMinSide() {
        for (a in angles) for (p in presets) for (h in handles) {
            if (h == CropHandle.MOVE) continue
            val g = start(a, p)
            val o = outward(h)
            val r = drag(g, h, -5000 * o.x, -5000 * o.y, p).crop
            val ctx = "$a $p $h: $r"
            if (p == AspectPreset.FREE) {
                if (h.sx != 0) assertEquals(ctx, 16.0, r.width, 1e-9)
                if (h.sy != 0) assertEquals(ctx, 16.0, r.height, 1e-9)
            } else {
                assertEquals(ctx, 16.0, min(r.width, r.height), 1e-9)
            }
            assertTrue(ctx, r.right > r.left && r.bottom > r.top)
        }
    }

    @Test fun aFixedAspectDragKeepsTheAspect() {
        val gen = Gen(11)
        for (a in angles) for (p in presets.drop(1)) for (h in handles) {
            val g = start(a, p)
            val ratio = p.ratio(src)!!
            repeat(200) {
                val r = drag(g, h, gen.range(-3000.0, 3000.0), gen.range(-3000.0, 3000.0), p).crop
                assertEquals("$a $p $h $r", ratio, r.width / r.height, 1e-9 * ratio)
            }
        }
    }

    /** The edges of R the box touches (within 1e-6 px). */
    private fun touched(angle: Double, b: RectD): Int {
        val v = Brute.vertices(1200.0, 900.0, angle)
        var n = 0
        for (i in 0 until 4) {
            val x1 = v[2 * i]; val y1 = v[2 * i + 1]; val x2 = v[(2 * i + 2) % 8]; val y2 = v[(2 * i + 3) % 8]
            val len = sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1))
            var d = Double.POSITIVE_INFINITY
            for ((x, y) in listOf(b.left to b.top, b.right to b.top, b.right to b.bottom, b.left to b.bottom)) {
                d = min(d, ((x2 - x1) * (y - y1) - (y2 - y1) * (x - x1)) / len)
            }
            if (d < 1e-6) n++
        }
        return n
    }

    @Test fun aMoveIntoACornerOfATurnedFrameStopsTouchingTwoSides() {
        for (p in presets) for (dir in listOf(Vec2(5000.0, 5000.0), Vec2(-5000.0, 5000.0), Vec2(-5000.0, -5000.0), Vec2(5000.0, -5000.0))) {
            val g = start(12.5, p)
            val r = drag(g, CropHandle.MOVE, dir.x, dir.y, p)
            assertTrue(Brute.inside(r, src))
            assertEquals("$p $dir ${r.crop}", 2, touched(12.5, r.crop))
            assertEquals(g.crop.width, r.crop.width, 1e-9)
            assertEquals(g.crop.height, r.crop.height, 1e-9)
        }
    }
}
