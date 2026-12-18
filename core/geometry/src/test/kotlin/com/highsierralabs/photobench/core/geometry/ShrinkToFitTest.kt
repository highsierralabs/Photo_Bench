package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** M2: the hand-made crop's shrink (ED-4, D-18). */
class ShrinkToFitTest {

    @Test fun aBoxThatFitsIsReturnedItself() {
        val gen = Gen(3)
        repeat(2000) {
            val w = gen.range(1.0, 5000.0); val h = gen.range(1.0, 5000.0); val a = gen.angle()
            val box = Inscribed.ofAspect(w, h, a, gen.range(0.1, 10.0), w / 2 + gen.range(-0.2, 0.2) * w, h / 2 + gen.range(-0.2, 0.2) * h)
            if (box.isEmpty) return@repeat
            val inner = Brute.scaled(box, gen.range(0.5, 1.0))
            assertSame(inner, Inscribed.shrinkToFit(w, h, a, inner))
        }
    }

    @Test fun aBoxThatDoesNotFitKeepsCentreAndAspectAndTouchesR() {
        val gen = Gen(4)
        var n = 0
        while (n < 2000) {
            val w = gen.range(50.0, 5000.0); val h = gen.range(50.0, 5000.0); val a = gen.range(-45.0, 45.0)
            val cx = gen.range(0.3, 0.7) * w; val cy = gen.range(0.3, 0.7) * h
            val bw = gen.range(0.5, 1.5) * w; val bh = gen.range(0.5, 1.5) * h
            val box = RectD(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2)
            if (Brute.containsBox(w, h, a, box, 0.0)) continue
            val r = Inscribed.shrinkToFit(w, h, a, box)
            val ctx = "w=$w h=$h a=$a box=$box -> $r"
            assertTrue(ctx, Brute.containsBox(w, h, a, r))
            // Centres in the middle 40 % keep a box far above min side: the centre is kept.
            if (min(r.width, r.height) > 16.0 + 1e-6) {
                assertEquals(ctx, cx, r.centerX, 1e-9 * w)
                assertEquals(ctx, cy, r.centerY, 1e-9 * h)
                assertEquals(ctx, bw / bh, r.width / r.height, 1e-9 * bw / bh)
                assertTrue(ctx, r.width < bw)
                assertFalse("$ctx: not the least shrink", Brute.containsBox(w, h, a, Brute.scaled(r, 1 + 1e-6), 0.0))
                n++
            }
        }
    }

    @Test fun aCentreOutsideRMovesTowardOAndKeepsMinSide() {
        val gen = Gen(5)
        var n = 0
        while (n < 500) {
            val w = gen.range(200.0, 4000.0); val h = gen.range(200.0, 4000.0); val a = gen.range(20.0, 45.0) * if (gen.bool()) 1 else -1
            // Near a frame corner, which the turn cuts away.
            val cx = gen.range(0.0, 0.05) * w; val cy = gen.range(0.0, 0.05) * h
            val v = Brute.vertices(w, h, a)
            if (Brute.containsPoint(v, cx, cy, 0.0)) continue
            val side = gen.range(20.0, 100.0)
            val box = RectD(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2)
            val r = Inscribed.shrinkToFit(w, h, a, box)
            val ctx = "w=$w h=$h a=$a box=$box -> $r"
            assertTrue(ctx, Brute.containsBox(v, r))
            assertTrue(ctx, min(r.width, r.height) >= 16.0 - 1e-9)
            assertEquals(ctx, 1.0, r.width / r.height, 1e-9)
            // On the segment from the centre to O, and closer to O.
            val ux = cx - w / 2; val uy = cy - h / 2
            val vx = r.centerX - w / 2; val vy = r.centerY - h / 2
            assertEquals(ctx, 0.0, ux * vy - uy * vx, 1e-6 * (abs(ux) + abs(uy)) * max(1.0, abs(vx) + abs(vy)))
            assertTrue(ctx, vx * vx + vy * vy < ux * ux + uy * uy)
            n++
        }
    }

    @Test fun aCentreNearTheEdgeMovesRatherThanFallUnderMinSide() {
        // 30 degrees on 1200 x 900: a 200 px box centred 2 px inside R's left corner would shrink to almost nothing.
        val w = 1200.0; val h = 900.0; val a = 30.0
        val v = Brute.vertices(w, h, a)
        // A point just inside R near its top vertex.
        val tx = v[0]; val ty = v[1]
        val cx = tx + (w / 2 - tx) * 0.01; val cy = ty + (h / 2 - ty) * 0.01
        assertTrue(Brute.containsPoint(v, cx, cy, 0.0))
        val r = Inscribed.shrinkToFit(w, h, a, RectD(cx - 100, cy - 100, cx + 100, cy + 100))
        assertTrue("$r", Brute.containsBox(v, r))
        assertEquals(16.0, min(r.width, r.height), 1e-6)
    }
}
