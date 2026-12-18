package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MarkupInteractionTest {
    /** A 4000 x 3000 picture fitted into 1000 x 750 screen px, offset as a viewport would be. */
    private val s = Affine.scale(0.25) then Affine.translate(20.0, 30.0)
    private val host = FakeHost(doc(), s)
    private val store = FieldStore()
    private val ix = interaction(host, store)

    private fun drag(kind: MarkKind?, vararg pts: Vec2) {
        if (kind != null) ix.setKind(kind)
        assertTrue("the tool should claim ${pts[0]}", ix.claim(pts[0]))
        ix.dragStart(pts[0])
        for (p in pts.drop(1)) ix.drag(p)
        ix.dragEnd()
    }

    private fun drawLine(a: Vec2, b: Vec2): Mark {
        drag(MarkKind.LINE, a, (a + b) * 0.5, b)
        return host.committed.marks.last()
    }

    @Test
    fun tapOnMarkSelects() {
        val m = drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        val h = host.history
        ix.tap(Vec2(250.0, 110.0))
        assertEquals(m.id, store.state.selectedId)
        assertEquals("a tap commits nothing", h, host.history)
    }

    @Test
    fun tapOnEmptyDeselectsOnly() {
        drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(250.0, 100.0))
        assertNotNull(store.state.selectedId)
        ix.tap(Vec2(600.0, 500.0))
        assertNull(store.state.selectedId)
        assertNull("no text begun while deselecting", store.state.draft)
        assertNull(host.session.proposal)
    }

    @Test
    fun tapOnEmptyWithTextBeginsDraft() {
        ix.setKind(MarkKind.TEXT)
        val h = host.history
        ix.tap(Vec2(300.0, 200.0))
        val d = store.state.draft
        assertNotNull(d)
        assertTrue(d!!.isNew)
        assertEquals("", d.mark.content)
        assertTrue("placed at the tap", near(onScreen(d.mark, s), Vec2(300.0, 200.0), 1e-6))
        assertEquals("28 dp on screen", 28.0 * DENSITY, d.mark.size * (d.mark.affine then s).meanScale, 1e-9)
        assertEquals(Backing.OUTLINE, d.mark.backing)
        assertEquals(h, host.history)
    }

    @Test
    fun tapWithArrowMakesNoMark() {
        ix.setKind(MarkKind.ARROW)
        assertTrue(ix.claim(Vec2(300.0, 300.0)))
        ix.tap(Vec2(300.0, 300.0))
        assertTrue(host.committed.marks.isEmpty())
        assertNull(host.session.proposal)
        assertEquals(1, host.history)
    }

    @Test
    fun shortDragUnder12dpIsTap() {
        val m = drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        val h = host.history
        // 10 dp along, starting on the line: no mark, and the tap selects it.
        drag(MarkKind.ARROW, Vec2(200.0, 100.0), Vec2(205.0, 100.0), Vec2(200.0 + 10 * DENSITY, 100.0))
        assertEquals(h, host.history)
        assertEquals(1, host.committed.marks.size)
        assertNull(host.session.proposal)
        assertEquals(m.id, store.state.selectedId)
        // 12 dp makes a mark.
        ix.deselect()
        drag(MarkKind.ARROW, Vec2(500.0, 500.0), Vec2(500.0 + 12 * DENSITY, 500.0))
        assertEquals(h + 1, host.history)
    }

    @Test
    fun slowFreehandKeepsShape() {
        ix.setKind(MarkKind.FREEHAND)
        val c = Vec2(500.0, 400.0)
        val r = 100.0
        val pts = (0..2000).map { i -> val t = i / 2000.0 * 2 * Math.PI; c + Vec2(r * cos(t), r * sin(t)) }
        ix.dragStart(pts[0])
        // Slow: many moves of 0.3 px, below the 1.5 dp spacing, each with historical points.
        for (i in 1 until pts.size step 4) ix.drag(pts[minOf(i + 3, pts.lastIndex)], pts.subList(i, minOf(i + 3, pts.lastIndex)))
        ix.dragEnd()
        val f = host.committed.marks.single() as Mark.Freehand
        val screen = f.points.map { (f.affine then s).mapPoint(it) }
        val b = MarkHitTest.boundsOf(screen)
        assertEquals(2 * r, b.width, 1.5)
        assertEquals(2 * r, b.height, 1.5)
        assertTrue("closed loop", (screen.first() - screen.last()).length < 1.0)
        assertTrue("${f.points.size} points", f.points.size in 12..400)
        assertEquals(2, host.history)
    }

    @Test
    fun reversingFreehandKeepsBothLegs() {
        ix.setKind(MarkKind.FREEHAND)
        val out = (0..100).map { Vec2(300.0 + it * 2, 300.0) }
        val back = (1..50).map { Vec2(500.0 - it * 2, 300.0 + it * 0.05) }
        ix.dragStart(out[0])
        for (p in (out + back).drop(1)) ix.drag(p)
        ix.dragEnd()
        val f = host.committed.marks.single() as Mark.Freehand
        val screen = f.points.map { (f.affine then s).mapPoint(it) }
        assertEquals("the far end is kept", 500.0, screen.maxOf { it.x }, 0.5)
        assertEquals("the stroke ends where the finger did", 400.0, screen.last().x, 0.5)
        assertEquals(300.0, screen.first().x, 1e-6)
    }

    @Test
    fun dragOnSelectedMoves() {
        val m = drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        ix.tap(Vec2(250.0, 100.0))
        val h = host.history
        val before = onScreen(m, s)
        drag(null, Vec2(250.0, 100.0), Vec2(300.0, 150.0), Vec2(350.0, 220.0))
        val moved = host.committed.marks.single()
        assertEquals(m.id, moved.id)
        assertTrue(near(onScreen(moved, s), before + Vec2(100.0, 120.0), 1e-6))
        assertEquals("one entry for the move", h + 1, host.history)
        assertEquals(m.id, store.state.selectedId)
    }

    @Test
    fun dragOnUnselectedWithLineDraws() {
        drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        drawLine(Vec2(250.0, 100.0), Vec2(250.0, 300.0))
        assertEquals(2, host.committed.marks.size)
        assertEquals(listOf(1L, 2L), host.committed.marks.map { it.id })
    }

    @Test
    fun secondFingerCancelsWithoutCommit() {
        ix.setKind(MarkKind.LINE)
        ix.dragStart(Vec2(100.0, 100.0))
        ix.drag(Vec2(200.0, 100.0))
        assertNotNull(host.session.proposal)
        ix.cancel()
        assertNull(host.session.proposal)
        assertEquals(0, host.commits)
        ix.setKind(MarkKind.FREEHAND)
        ix.dragStart(Vec2(100.0, 100.0))
        ix.drag(Vec2(150.0, 120.0))
        ix.cancel()
        ix.dragEnd() // nothing more arrives after a cancel, but a stray end must not commit
        assertEquals(0, host.commits)
        assertTrue(host.committed.marks.isEmpty())
    }

    @Test
    fun oneCommitPerAction() {
        drag(MarkKind.ARROW, Vec2(100.0, 100.0), Vec2(150.0, 120.0), Vec2(200.0, 140.0), Vec2(300.0, 200.0))
        assertEquals(1, host.commits)
        assertEquals(2, host.history)
        val a = host.committed.marks.single() as Mark.Arrow
        assertTrue(near(onScreen(a, s, a.end), Vec2(300.0, 200.0), 1e-6))
        assertEquals("4 dp", 4.0 * DENSITY, a.strokeWidth * (a.affine then s).meanScale, 1e-9)
        assertEquals(MarkupStyle.DEFAULT_SHAPE_COLOUR, a.colour)
    }

    @Test
    fun restyleCommitsOnce() {
        val m = drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        ix.tap(Vec2(250.0, 100.0))
        val h = host.history
        ix.pickColour(0xFF1E88E5.toInt())
        assertEquals(h + 1, host.history)
        assertEquals(0xFF1E88E5.toInt(), host.committed.marks.single().colour)
        for (dp in listOf(5.0, 8.0, 12.0, 16.0)) ix.setWidth(dp)
        assertEquals("the slider proposes", h + 1, host.history)
        ix.sizeFinished()
        assertEquals(h + 2, host.history)
        val w = host.committed.marks.single()
        assertEquals(16.0 * DENSITY, w.strokeWidth * (w.affine then s).meanScale, 1e-9)
        assertEquals("the restyle becomes the current style", 16.0, store.state.style.widthDp, 0.0)
        assertEquals(m.id, w.id)
    }

    @Test
    fun emptyDraftCommitsNothing() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(300.0, 200.0))
        ix.finishPending()
        assertEquals(1, host.history)
        assertNull(host.session.proposal)
        assertNull(store.state.draft)
        // Typed and erased again: still nothing.
        ix.tap(Vec2(300.0, 200.0))
        ix.editText("a")
        ix.editText("")
        ix.done()
        assertEquals(1, host.history)
    }

    @Test
    fun emptiedTextDeletes() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(300.0, 200.0))
        ix.editText("Hello")
        ix.done()
        assertEquals(2, host.history)
        val t = host.committed.marks.single() as Mark.Text
        ix.tap(Vec2(300.0, 200.0))
        assertEquals(t.id, store.state.selectedId)
        ix.editText("")
        ix.done()
        assertTrue(host.committed.marks.isEmpty())
        assertEquals("deleting by emptying is one step", 3, host.history)
    }

    @Test
    fun undoOfSelectedClearsSelection() {
        drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        ix.tap(Vec2(250.0, 100.0))
        assertNotNull(store.state.selectedId)
        ix.finishPending()
        host.undo()
        ix.onCommittedChanged(host.committed)
        assertNull(store.state.selectedId)
        assertTrue(host.committed.marks.isEmpty())
        // With Text chosen and nothing selected, a pointer is not claimed (it may pan when zoomed).
        ix.setKind(MarkKind.TEXT)
        assertFalse(ix.claim(Vec2(250.0, 100.0)))
    }

    @Test
    fun dragOnDraftMovesItWithoutCommit() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(300.0, 200.0))
        ix.editText("Hello")
        assertTrue(ix.claim(Vec2(300.0, 200.0)))
        ix.dragStart(Vec2(300.0, 200.0))
        ix.drag(Vec2(340.0, 260.0))
        ix.dragEnd()
        assertEquals("moving a draft commits nothing", 1, host.history)
        val d = store.state.draft!!
        assertTrue(near(onScreen(d.mark, s), Vec2(340.0, 260.0), 1e-6))
        ix.done()
        assertTrue(near(onScreen(host.committed.marks.single(), s), Vec2(340.0, 260.0), 1e-6))
        assertEquals(2, host.history)
    }

    @Test
    fun finishPendingCommitsDraft() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(300.0, 200.0))
        ix.editText("H")
        ix.editText("Hi")
        assertEquals("typing proposes", "Hi", (host.session.shown.marks.single() as Mark.Text).content)
        assertEquals(1, host.history)
        ix.finishPending()
        assertEquals(2, host.history)
        assertEquals("Hi", (host.committed.marks.single() as Mark.Text).content)
        assertNull(host.session.proposal)
    }
}
