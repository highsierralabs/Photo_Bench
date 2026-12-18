package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.ToolPointerRules.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPointerRulesTest {
    private val slop = 20f
    private fun v(x: Number, y: Number) = Vec2(x.toDouble(), y.toDouble())

    @Test fun unclaimedDownProducesNothingButTap() {
        val r = ToolPointerRules(slop, false)
        assertTrue(r.down(1, v(10, 10), claimed = false).isEmpty())
        assertFalse(r.consuming)
        assertTrue(r.move(1, v(12, 10), emptyList()).isEmpty())
        assertEquals(listOf(Event.Tap(v(12, 10))), r.up(1, v(12, 10)))
        // Unclaimed and past slop: nothing at all (the viewport may pan).
        val out = ArrayList<Event>()
        out += r.down(2, v(10, 10), false)
        for (i in 1..10) out += r.move(2, v(10 + i * 10, 10), emptyList())
        out += r.up(2, v(110, 10))
        assertTrue(out.isEmpty())
    }

    @Test fun claimedDragStartsAfterSlop() {
        val r = ToolPointerRules(slop, false)
        assertTrue(r.down(1, v(100, 100), claimed = true).isEmpty())
        assertTrue(r.consuming)
        assertTrue(r.move(1, v(110, 100), emptyList()).isEmpty())
        assertEquals(listOf(Event.Start(v(100, 100)), Event.Drag(v(125, 100), emptyList())), r.move(1, v(125, 100), emptyList()))
        assertEquals(listOf(Event.Drag(v(140, 100), emptyList())), r.move(1, v(140, 100), emptyList()))
        assertEquals(listOf(Event.End), r.up(1, v(140, 100)))
        assertFalse(r.consuming)
        assertTrue(r.isIdle)
    }

    @Test fun startImmediatelyStartsAtDown() {
        val r = ToolPointerRules(slop, true)
        assertEquals(listOf(Event.Start(v(100, 100))), r.down(1, v(100, 100), true))
        assertEquals(listOf(Event.Drag(v(102, 100), emptyList())), r.move(1, v(102, 100), emptyList()))
        r.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.End), r.up(1, v(150, 100)))
    }

    @Test fun historicalPointsPassedThrough() {
        val r = ToolPointerRules(slop, true)
        r.down(1, v(0, 0), true)
        val h = listOf(v(1, 1), v(2, 2), v(3, 3))
        assertEquals(listOf(Event.Drag(v(4, 4), h)), r.move(1, v(4, 4), h))
    }

    @Test fun secondPointerCancelsAndStopsConsuming() {
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        r.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.Cancel), r.down(2, v(300, 300), false))
        assertFalse(r.consuming)
        val rest = r.move(1, v(200, 100), emptyList()) + r.up(2, v(300, 300)) + r.up(1, v(200, 100))
        assertTrue("after cancel: $rest", rest.isEmpty())
        // Claimed but not started: a second finger also cancels the claim.
        r.down(3, v(100, 100), true)
        assertEquals(listOf(Event.Cancel), r.down(4, v(300, 300), false))
    }

    @Test fun tapBeforeSlopDeliveredClaimedOrNot() {
        val claimed = ToolPointerRules(slop, false)
        claimed.down(1, v(50, 50), true)
        claimed.move(1, v(55, 52), emptyList())
        assertEquals(listOf(Event.Tap(v(55, 52))), claimed.up(1, v(55, 52)))
        val free = ToolPointerRules(slop, false)
        free.down(1, v(50, 50), false)
        assertEquals(listOf(Event.Tap(v(50, 50))), free.up(1, v(50, 50)))
    }

    @Test fun claimedTapDoesNotEndADrag() {
        val r = ToolPointerRules(slop, false)
        r.down(1, v(50, 50), true)
        val out = r.up(1, v(50, 50))
        assertFalse(out.contains(Event.End))
        assertEquals(listOf(Event.Tap(v(50, 50))), out)
        // With startImmediately the Start already went: Cancel, then Tap; never End.
        val f = ToolPointerRules(slop, true)
        f.down(1, v(50, 50), true)
        f.move(1, v(53, 50), emptyList())
        assertEquals(listOf(Event.Cancel, Event.Tap(v(53, 50))), f.up(1, v(53, 50)))
    }

    @Test fun reversalKeepsOrder() {
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        val path = (1..10).map { v(100 + it * 10, 100) } + (1..10).map { v(200 - it * 10, 100) }
        val drags = path.flatMap { r.move(1, it, emptyList()) }.filterIsInstance<Event.Drag>().map { it.at }
        // Start happens on the first move past slop (130); every later point comes in order, the reversal included.
        assertEquals(path.drop(2), drags)
        assertEquals(listOf(Event.End), r.up(1, v(100, 100)))
    }

    @Test fun systemCancelCancels() {
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        r.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.Cancel), r.systemCancel())
        assertTrue(r.isIdle)
        assertTrue(r.up(1, v(150, 100)).isEmpty())
        val free = ToolPointerRules(slop, false)
        free.down(1, v(1, 1), false)
        assertTrue(free.systemCancel().isEmpty())
    }

    @Test fun releaseEndsTheDragWhereTheFingerLifted() {
        // A fast lift: the last (resampled) move overshoots, the release carries the real position.
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        r.move(1, v(130, 100), emptyList())
        assertEquals(listOf(Event.Drag(v(203, 101), emptyList())), r.move(1, v(203, 101), emptyList()))
        val h = listOf(v(201, 100))
        val out = r.up(1, v(200, 100), h)
        assertEquals(listOf(Event.Drag(v(200, 100), h), Event.End), out)
        val delivered = (listOf(Event.Drag(v(203, 101), emptyList())) + out).filterIsInstance<Event.Drag>().last().at
        assertEquals("the last position delivered is the release's", v(200, 100), delivered)
        assertTrue(r.isIdle)
        // A release at the last position delivered sends no extra move.
        val same = ToolPointerRules(slop, false)
        same.down(1, v(100, 100), true)
        same.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.End), same.up(1, v(150, 100)))
        // The same with startImmediately (freehand).
        val f = ToolPointerRules(slop, true)
        f.down(1, v(100, 100), true)
        f.move(1, v(160, 100), emptyList())
        assertEquals(listOf(Event.Drag(v(158, 100), emptyList()), Event.End), f.up(1, v(158, 100)))
        // An unclaimed gesture past slop still delivers nothing at its release.
        val free = ToolPointerRules(slop, false)
        free.down(1, v(100, 100), false)
        free.move(1, v(200, 100), emptyList())
        assertTrue(free.up(1, v(205, 100)).isEmpty())
    }

    @Test fun cancelDeliversNoFinalMove() {
        // A second finger: Cancel, and the first finger's later release at a new place sends nothing.
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        r.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.Cancel), r.down(2, v(300, 300), false))
        assertTrue((r.up(2, v(300, 300)) + r.up(1, v(180, 100))).isEmpty())
        // The system taking the pointer: Cancel only.
        val s = ToolPointerRules(slop, false)
        s.down(1, v(100, 100), true)
        s.move(1, v(150, 100), emptyList())
        assertEquals(listOf(Event.Cancel), s.systemCancel())
    }

    @Test fun noRestartUntilAllUp() {
        val r = ToolPointerRules(slop, false)
        r.down(1, v(100, 100), true)
        r.down(2, v(300, 100), false)
        r.up(1, v(100, 100))
        // Finger 2 is still down; a new finger is not a new gesture.
        val out = r.down(3, v(100, 100), true) + r.move(3, v(200, 100), emptyList()) + r.move(2, v(400, 100), emptyList()) + r.up(3, v(200, 100))
        assertTrue("restarted: $out", out.isEmpty())
        assertFalse(r.consuming)
        r.up(2, v(400, 100))
        assertTrue(r.isIdle)
        assertTrue(r.down(4, v(100, 100), true).isEmpty())
        assertTrue(r.consuming)
    }
}
