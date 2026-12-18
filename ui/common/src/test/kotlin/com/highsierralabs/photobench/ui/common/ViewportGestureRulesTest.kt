package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.ViewportGestureRules.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportGestureRulesTest {
    private val slop = 20f
    private fun v(x: Number, y: Number) = Vec2(x.toDouble(), y.toDouble())
    private fun pans(a: List<Action>) = a.filterIsInstance<Action.Pan>()
    private fun zooms(a: List<Action>) = a.filterIsInstance<Action.Zoom>()
    private fun sumPan(a: List<Action>): Pair<Float, Float> = pans(a).fold(0f to 0f) { s, p -> (s.first + p.dx) to (s.second + p.dy) }

    @Test fun oneFingerUnzoomedDoesNothing() {
        val r = ViewportGestureRules(slop)
        val out = ArrayList<Action>()
        out += r.down(1, v(100, 100), false)
        for (i in 1..30) out += r.move(1, v(100 + i * 10, 100), false, zoomed = false)
        out += r.up(1)
        assertTrue("actions at fit: $out", out.isEmpty())
    }

    @Test fun oneFingerZoomedPansAfterSlop() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(100, 100), false)
        assertTrue(r.move(1, v(110, 100), false, true).isEmpty())
        val first = r.move(1, v(130, 100), false, true)
        assertEquals(listOf(Action.Pan(30f, 0f)), first)
        assertEquals(listOf(Action.Pan(10f, 5f)), r.move(1, v(140, 105), false, true))
    }

    @Test fun shortMoveUnderSlopIsNoPan() {
        val r = ViewportGestureRules(slop)
        val out = ArrayList<Action>()
        out += r.down(1, v(100, 100), false)
        out += r.move(1, v(103, 100), false, true)
        out += r.move(1, v(110, 108), false, true)
        out += r.up(1)
        assertTrue(out.isEmpty())
    }

    @Test fun slowPanIsSumOfMoves() {
        val r = ViewportGestureRules(slop)
        val out = ArrayList<Action>()
        out += r.down(1, v(200, 500), false)
        for (i in 1..200) out += r.move(1, v(200 + i * 1.5, 500 - i * 0.5), false, true)
        out += r.up(1)
        val (dx, dy) = sumPan(out)
        assertEquals(300f, dx, 1e-3f)
        assertEquals(-100f, dy, 1e-3f)
    }

    @Test fun reversalPansBack() {
        val r = ViewportGestureRules(slop)
        val out = ArrayList<Action>()
        out += r.down(1, v(200, 200), false)
        for (i in 1..20) out += r.move(1, v(200 + i * 10, 200), false, true)
        for (i in 1..20) out += r.move(1, v(400 - i * 10, 200), false, true)
        val (dx, dy) = sumPan(out)
        assertEquals(0f, dx, 1e-3f)
        assertEquals(0f, dy, 1e-3f)
        assertTrue(pans(out).any { it.dx < 0 })
    }

    @Test fun consumedOneFingerIsIgnored() {
        val r = ViewportGestureRules(slop)
        val out = ArrayList<Action>()
        out += r.down(1, v(200, 200), consumed = true)
        for (i in 1..20) out += r.move(1, v(200 + i * 10, 200), consumed = true, zoomed = true)
        out += r.up(1)
        assertTrue(out.isEmpty())
        // Consumed later, before slop: also the overlay's.
        out += r.down(2, v(200, 200), false)
        out += r.move(2, v(205, 200), consumed = true, zoomed = true)
        for (i in 1..20) out += r.move(2, v(205 + i * 10, 200), consumed = false, zoomed = true)
        assertTrue(out.isEmpty())
    }

    @Test fun twoFingersZoomEvenIfFirstWasConsumed() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(400, 500), consumed = true)
        r.move(1, v(400, 500), consumed = true, zoomed = false)
        r.down(2, v(600, 500), consumed = false)
        val out = ArrayList<Action>()
        for (i in 1..10) {
            out += r.move(1, v(400 - i * 10, 500), consumed = true, zoomed = false)
            out += r.move(2, v(600 + i * 10, 500), consumed = true, zoomed = false)
        }
        val total = zooms(out).fold(1.0) { k, z -> k * z.factor }
        assertEquals(2.0, total, 1e-4)
    }

    @Test fun pinchFocusIsFingersCentre() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(300, 700), false)
        r.down(2, v(500, 700), false)
        val a = r.move(1, v(250, 700), false, false)
        // Centroid after the move of finger 1 alone: (375, 700).
        val z = zooms(a).single()
        assertEquals(375.0, z.focus.x, 1e-6)
        assertEquals(700.0, z.focus.y, 1e-6)
        assertEquals(250.0 / 200.0, z.factor.toDouble(), 1e-5)
    }

    @Test fun twoFingerPanMovesWithCentroid() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(300, 700), false)
        r.down(2, v(500, 700), false)
        val out = ArrayList<Action>()
        for (i in 1..10) {
            out += r.move(1, v(300 + i * 5, 700 + i * 8), false, false)
            out += r.move(2, v(500 + i * 5, 700 + i * 8), false, false)
        }
        val (dx, dy) = sumPan(out)
        assertEquals(50f, dx, 1e-3f)
        assertEquals(80f, dy, 1e-3f)
        val k = zooms(out).fold(1.0) { s, z -> s * z.factor }
        assertEquals(1.0, k, 1e-4)
    }

    @Test fun fingerLeftAfterPinchDoesNothingUntilAllUp() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(300, 700), false)
        r.down(2, v(500, 700), false)
        r.move(2, v(600, 700), false, false)
        r.up(2)
        val out = ArrayList<Action>()
        for (i in 1..30) out += r.move(1, v(300 + i * 10, 700), false, zoomed = true)
        assertTrue("left finger acted: $out", out.isEmpty())
        r.up(1)
    }

    @Test fun newGestureAfterAllUpWorks() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(300, 700), false)
        r.down(2, v(500, 700), false)
        r.move(2, v(600, 700), false, false)
        r.up(2)
        r.up(1)
        r.down(3, v(100, 100), false)
        val a = r.move(3, v(150, 100), false, true)
        assertEquals(listOf(Action.Pan(50f, 0f)), a)
    }

    @Test fun secondFingerAgainAfterPinchPinchesAgain() {
        val r = ViewportGestureRules(slop)
        r.down(1, v(300, 700), false)
        r.down(2, v(500, 700), false)
        r.up(2)
        r.down(4, v(500, 700), false)
        val a = r.move(4, v(700, 700), false, false)
        assertTrue(zooms(a).isNotEmpty())
    }
}
