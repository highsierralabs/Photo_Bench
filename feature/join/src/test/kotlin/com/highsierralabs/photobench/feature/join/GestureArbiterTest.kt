package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureArbiterTest {
    private val slop = 10f
    private val longPress = 400L
    private val handle = JoinHandle(HandleKind.SEAM, 0, Edge.RIGHT, Vec2(480.0, 300.0), alongVertical = true)
    private val other = JoinHandle(HandleKind.SEAM, 1, Edge.LEFT, Vec2(520.0, 300.0), alongVertical = true)

    /** Cell 0 on the left, cell 1 (the selected cell of a fill grid) on the right, background below y = 1000; two handles on the seam. */
    private fun hit(p: Vec2): Hit {
        HandlePlacement.nearest(listOf(handle, other), p, 24.0)?.let { return Hit.Handle(it) }
        return when {
            p.y >= 1000 -> Hit.Background
            p.x < 500 -> Hit.Cell(0, fillDrag = false)
            else -> Hit.Cell(1, fillDrag = true)
        }
    }

    private fun arbiter() = GestureArbiter(slop, longPress, ::hit)
    private fun v(x: Int, y: Int) = Vec2(x.toDouble(), y.toDouble())

    @Test
    fun tapUnderSlopIsTap() {
        val a = arbiter()
        assertTrue(a.down(1, v(200, 300), 0).isEmpty())
        assertEquals(listOf(ArbiterEvent.Tap(v(200, 300))), a.up(1, v(200, 300), 80))
        assertTrue(a.isIdle)
    }

    @Test
    fun shortDragUnderSlopIsTap() {
        val a = arbiter()
        a.down(1, v(200, 300), 0)
        assertTrue(a.move(1, v(206, 304), 30).isEmpty())
        assertEquals(listOf(ArbiterEvent.Tap(v(206, 304))), a.up(1, v(206, 304), 60))
    }

    @Test
    fun slowDragBeforeTimeoutIsPan() {
        val a = arbiter()
        a.down(1, v(200, 300), 0)
        assertFalse("a plain cell is not claimed on its down, so the viewport may pan", a.consuming)
        assertTrue(a.move(1, v(204, 300), 100).isEmpty())
        assertEquals(listOf(ArbiterEvent.Pan(onCell = true)), a.move(1, v(240, 300), 300))
        assertNull("no long press after a pan", a.deadline)
        assertTrue(a.tick(2000).isEmpty())
        assertTrue(a.move(1, v(300, 300), 2100).isEmpty())
        assertTrue(a.up(1, v(300, 300), 2200).isEmpty())
    }

    @Test
    fun holdThenMoveIsReorder() {
        val a = arbiter()
        a.down(1, v(200, 300), 0)
        assertEquals(400L, a.deadline)
        assertTrue(a.tick(399).isEmpty())
        val lift = a.tick(400)
        assertEquals(listOf(ArbiterEvent.Start(GestureKind.REORDER, Hit.Cell(0, false), v(200, 300))), lift)
        assertTrue("a lifted cell is the screen's", a.consuming)
        assertEquals(listOf(ArbiterEvent.Drag(v(700, 300))), a.move(1, v(700, 300), 600))
        assertEquals(listOf(ArbiterEvent.End(v(700, 300))), a.up(1, v(700, 300), 700))
        // A long press found late by a move fires before it.
        val b = arbiter()
        b.down(1, v(200, 300), 0)
        val e = b.move(1, v(203, 300), 450)
        assertEquals(GestureKind.REORDER, (e[0] as ArbiterEvent.Start).kind)
        assertEquals(ArbiterEvent.Drag(v(203, 300)), e[1])
    }

    @Test
    fun handleWinsInsideTarget() {
        val a = arbiter()
        a.down(1, v(470, 310), 0)
        assertTrue("a handle is claimed at once", a.consuming)
        assertNull("no long press on a handle", a.deadline)
        assertTrue(a.tick(5000).isEmpty())
        val e = a.move(1, v(440, 310), 5100)
        assertEquals(ArbiterEvent.Start(GestureKind.HANDLE, Hit.Handle(handle), v(470, 310)), e[0])
        assertEquals(ArbiterEvent.Drag(v(440, 310)), e[1])
        assertEquals(listOf(ArbiterEvent.End(v(440, 310))), a.up(1, v(440, 310), 5200))
        // Up before slop on a handle is a tap.
        val b = arbiter()
        b.down(1, v(480, 300), 0)
        assertEquals(listOf(ArbiterEvent.Tap(v(480, 300))), b.up(1, v(480, 300), 50))
    }

    @Test
    fun nearestHandleWinsWhenTargetsOverlap() {
        // The two handles of one seam are 40 px apart; their 24 px targets overlap between them.
        assertEquals(handle, HandlePlacement.nearest(listOf(handle, other), v(495, 300), 24.0))
        assertEquals(other, HandlePlacement.nearest(listOf(handle, other), v(505, 300), 24.0))
        assertNull(HandlePlacement.nearest(listOf(handle, other), v(430, 300), 24.0))
        val a = arbiter()
        a.down(1, v(506, 300), 0)
        val e = a.move(1, v(540, 300), 50)
        assertEquals(Hit.Handle(other), (e[0] as ArbiterEvent.Start).hit)
    }

    @Test
    fun secondFingerCancelsHandleDragAndReverts() {
        val a = arbiter()
        a.down(1, v(480, 300), 0)
        a.move(1, v(450, 300), 50)
        assertEquals(listOf(ArbiterEvent.Cancel), a.down(2, v(600, 600), 80))
        assertFalse("the viewport has both fingers now", a.consuming)
        assertTrue(a.move(1, v(400, 300), 100).isEmpty())
        assertTrue(a.up(2, v(650, 650), 150).isEmpty())
        assertTrue(a.up(1, v(400, 300), 200).isEmpty())
        // Before slop: a second finger ends the claim without a Start, so nothing to cancel.
        val b = arbiter()
        b.down(1, v(480, 300), 0)
        assertTrue(b.down(2, v(600, 600), 20).isEmpty())
        assertFalse(b.consuming)
        // Reverting is the screen's: a TrimDrag's start doc is what Cancel restores.
        val doc = TestDocs.doc(2, com.highsierralabs.photobench.core.model.JoinGrid(1, 2))
        val t = TrimDrag(doc, 0, Edge.RIGHT, com.highsierralabs.photobench.core.join.layout(doc))
        val moved = t.update(-100.0)
        assertTrue(moved != doc)
        assertEquals(doc, t.startDoc)
    }

    @Test
    fun secondFingerCancelsReorder() {
        val a = arbiter()
        a.down(1, v(200, 300), 0)
        a.tick(400)
        a.move(1, v(300, 300), 500)
        assertEquals(listOf(ArbiterEvent.Cancel), a.down(2, v(250, 700), 550))
        assertTrue(a.up(1, v(300, 300), 600).isEmpty())
        assertTrue(a.up(2, v(250, 700), 650).isEmpty())
    }

    @Test
    fun liftAfterCancelThenOneFingerStartsFresh() {
        val a = arbiter()
        a.down(1, v(480, 300), 0)
        a.move(1, v(450, 300), 50)
        a.down(2, v(600, 600), 80)
        assertTrue("a finger left after the pinch starts nothing", a.up(2, v(600, 600), 100).isEmpty())
        assertTrue(a.move(1, v(300, 300), 150).isEmpty())
        assertTrue(a.up(1, v(300, 300), 200).isEmpty())
        assertTrue(a.isIdle)
        a.down(3, v(200, 300), 1000)
        assertEquals(listOf(ArbiterEvent.Tap(v(200, 300))), a.up(3, v(200, 300), 1050))
        a.down(4, v(480, 300), 2000)
        assertEquals(GestureKind.HANDLE, (a.move(4, v(400, 300), 2050)[0] as ArbiterEvent.Start).kind)
    }

    @Test
    fun startOnBackgroundIsPanOrDeselect() {
        val a = arbiter()
        a.down(1, v(200, 1200), 0)
        assertNull("no long press on the background", a.deadline)
        assertFalse(a.consuming)
        assertEquals(listOf(ArbiterEvent.Tap(v(200, 1200))), a.up(1, v(200, 1200), 900))
        a.down(1, v(200, 1200), 1000)
        assertEquals(listOf(ArbiterEvent.Pan(onCell = false)), a.move(1, v(260, 1200), 1100))
        assertTrue(a.up(1, v(260, 1200), 1200).isEmpty())
    }

    @Test
    fun startAtScreenEdgeIsNotAHandleDragUnlessOnHandle() {
        val a = arbiter()
        a.down(1, v(2, 300), 0)
        assertFalse(a.consuming)
        assertEquals(listOf(ArbiterEvent.Pan(onCell = true)), a.move(1, v(60, 300), 50))
        a.up(1, v(60, 300), 80)
        // On a handle: a drag; the system taking the pointer (the back gesture) cancels it.
        val b = arbiter()
        b.down(1, v(480, 300), 0)
        b.move(1, v(520, 300), 50)
        assertEquals(listOf(ArbiterEvent.Cancel), b.systemCancel())
        assertTrue(b.isIdle)
        assertTrue(b.systemCancel().isEmpty())
    }

    @Test
    fun fillDragOnlyInsideSelectedFillCell() {
        val a = arbiter()
        a.down(1, v(700, 300), 0)
        assertTrue("the selected fill cell is claimed", a.consuming)
        val e = a.move(1, v(760, 330), 50)
        assertEquals(ArbiterEvent.Start(GestureKind.FILL, Hit.Cell(1, true), v(700, 300)), e[0])
        assertEquals(listOf(ArbiterEvent.End(v(760, 330))), a.up(1, v(760, 330), 100))
        // Held still in the selected fill cell: still a reorder.
        a.down(1, v(700, 300), 200)
        assertEquals(GestureKind.REORDER, (a.tick(600)[0] as ArbiterEvent.Start).kind)
        a.up(1, v(700, 300), 700)
        // Another cell: a pan, not a fill drag.
        a.down(1, v(200, 300), 1000)
        assertEquals(listOf(ArbiterEvent.Pan(onCell = true)), a.move(1, v(260, 300), 1050))
    }
}
