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
        assertEquals("28 units: 280 source px", 28.0 * PX_PER_UNIT, d.mark.size * d.mark.affine.meanScale, 1e-9)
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
        assertEquals("4 units", 4.0 * PX_PER_UNIT, a.strokeWidth * a.affine.meanScale, 1e-9)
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
        assertEquals(16.0 * PX_PER_UNIT, w.strokeWidth * w.affine.meanScale, 1e-9)
        assertEquals("the restyle becomes the current style", 16.0, store.state.style.width, 0.0)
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

    // ------------------------------------------------------------------ fixes before review (2026-12-17)

    /** M-1: the picture is (20, 30) to (1020, 780) on screen; a tap or a stroke off it places nothing. */
    @Test
    fun nothingIsPlacedOffThePicture() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(500.0, 790.0))
        assertNull("a tap below the picture begins no text", store.state.draft)
        assertNull(host.session.proposal)
        ix.tap(Vec2(500.0, 770.0))
        assertNotNull("a tap on the picture does", store.state.draft)
        ix.delete()
        drag(MarkKind.LINE, Vec2(10.0, 400.0), Vec2(200.0, 400.0), Vec2(400.0, 400.0))
        drag(MarkKind.FREEHAND, Vec2(500.0, 800.0), Vec2(500.0, 700.0), Vec2(600.0, 600.0))
        assertTrue("a line or a stroke begun off the picture is not drawn", host.committed.marks.isEmpty())
        assertEquals(1, host.history)
    }

    /** M-1: a move, of a mark or of a text being typed, stops with the anchor on the picture's edge. */
    @Test
    fun movesAreClampedToThePicture() {
        val m = drawLine(Vec2(100.0, 100.0), Vec2(400.0, 100.0))
        ix.tap(Vec2(250.0, 100.0))
        drag(null, Vec2(250.0, 100.0), Vec2(1250.0, 1100.0), Vec2(2250.0, 2100.0))
        val moved = host.committed.marks.single()
        assertEquals(m.id, moved.id)
        assertTrue("anchor ${onScreen(moved, s)}", near(onScreen(moved, s), Vec2(1020.0, 780.0), 1e-6))
        ix.done()
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(300.0, 200.0))
        ix.editText("Hi")
        drag(null, Vec2(300.0, 200.0), Vec2(-500.0, 250.0))
        assertTrue("draft ${onScreen(store.state.draft!!.mark, s)}", near(onScreen(store.state.draft!!.mark, s), Vec2(20.0, 250.0), 1e-6))
    }

    /** M-3: a drag that starts inside the selected mark's dashed outline, off its stroke, moves it. */
    @Test
    fun dragInsideSelectionOutlineMoves() {
        ix.setKind(MarkKind.FREEHAND)
        val c = Vec2(500.0, 400.0)
        val loop = (0..60).map { i -> val t = i / 60.0 * 2 * Math.PI; c + Vec2(100.0 * cos(t), 100.0 * sin(t)) }
        drag(null, *loop.toTypedArray())
        val f = host.committed.marks.single()
        ix.tap(Vec2(600.0, 400.0))
        assertEquals(f.id, store.state.selectedId)
        val h = host.history
        val before = onScreen(f, s)
        drag(null, c, c + Vec2(30.0, 20.0), c + Vec2(50.0, 30.0))
        assertEquals("no new stroke", 1, host.committed.marks.size)
        assertTrue(near(onScreen(host.committed.marks.single(), s), before + Vec2(50.0, 30.0), 1e-6))
        assertEquals(h + 1, host.history)
        ix.tap(c + Vec2(50.0, 30.0))
        assertEquals("a tap inside the outline keeps the selection", f.id, store.state.selectedId)
    }

    /** M-4: the number a mark shows is the same in another window and at another zoom; a whole number. */
    @Test
    fun sizeShownDoesNotDependOnWindowOrZoom() {
        drag(MarkKind.ARROW, Vec2(100.0, 100.0), Vec2(300.0, 200.0))
        val a = host.committed.marks.single()
        assertEquals(4, ix.sizeShown(a))
        host.s = Affine.scale(0.15) then Affine.translate(400.0, 10.0) // a landscape window
        assertEquals(4, ix.sizeShown(a))
        host.s = Affine.scale(1.0) then Affine.translate(-900.0, -700.0) // zoomed in 4x
        assertEquals(4, ix.sizeShown(a))
        ix.tap(onScreen(a, host.s, (a as Mark.Arrow).end * 0.5))
        assertEquals(a.id, store.state.selectedId)
        ix.setWidth(12.0)
        ix.sizeFinished()
        val w = host.committed.marks.single()
        host.s = s
        assertEquals(12, ix.sizeShown(w))
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(700.0, 500.0))
        val t = store.state.draft!!.mark
        host.s = Affine.scale(0.15) then Affine.translate(400.0, 10.0)
        assertEquals(28, ix.sizeShown(t))
    }

    /** M-5: a new session of the tool starts with the text style (and colour) chosen last. */
    @Test
    fun textStyleRememberedInANewSession() {
        val memory = StyleMemory()
        val first = interaction(host, FieldStore(memory.startState()), memory)
        first.setKind(MarkKind.TEXT)
        first.setBacking(Backing.BOX)
        first.pickColour(0xFFFDD835.toInt())
        first.tap(Vec2(300.0, 200.0))
        first.editText("One")
        first.done()
        val second = interaction(host, FieldStore(memory.startState()), memory)
        second.setKind(MarkKind.TEXT)
        second.tap(Vec2(600.0, 500.0))
        val d = second.state.draft!!.mark
        assertEquals(Backing.BOX, d.backing)
        assertEquals(0xFFFDD835.toInt(), d.colour)
    }

    private val textAt = Vec2(300.0, 200.0)

    /** A text "A" committed (one entry after the blank document). */
    private fun commitTextA() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(textAt)
        ix.editText("A")
        ix.done()
        ix.onCommittedChanged(host.committed)
        assertEquals(2, host.history)
    }

    private fun content(): String = (host.committed.marks.single() as Mark.Text).content

    /**
     * R2 (review round 1, ED-6), adapted in the reserve repair: an undo or a redo under a selected text lets the text go, so
     * a later finishPending (Save, a tool switch) commits nothing and the redo history stays.
     */
    @Test
    fun undoUnderSelectedTextIsNotCommittedBack() {
        commitTextA()
        ix.tap(textAt)
        ix.editText("B")
        ix.done()
        ix.onCommittedChanged(host.committed)
        ix.tap(textAt)
        assertNotNull("selected again", store.state.selectedId)
        assertEquals(3, host.history)
        // Undo, as the editor does it: pending typing first, then the undo, then the committed document is reported.
        ix.finishPending()
        host.undo()
        ix.onCommittedChanged(host.committed)
        assertEquals("A", content())
        assertNull("the text is let go", store.state.selectedId)
        assertNull(store.state.draft)
        // Save.
        ix.finishPending()
        assertEquals("Save after Undo commits nothing", "A", content())
        assertTrue("the redo history stays", host.session.canRedo)
        assertNull(host.session.proposal)
        // The redo direction.
        host.redo()
        ix.onCommittedChanged(host.committed)
        ix.finishPending()
        assertEquals("B", content())
        assertEquals("no new entry", 3, host.history)
        host.undo()
        ix.onCommittedChanged(host.committed)
        assertTrue(host.session.canRedo)
        // Selected again after the undo, typed and not committed: still committed by finishPending.
        ix.tap(textAt)
        ix.editText("C")
        ix.finishPending()
        assertEquals("C", content())
        assertFalse(host.session.canRedo)
    }

    /** Reserve repair T1: typing without Done, then Undo (finishPending and the undo in one snapshot: no report), then Save. */
    @Test
    fun undoOfUncommittedTypingWithoutReportThenSave() {
        commitTextA()
        ix.tap(textAt)
        ix.editText("B")
        // Undo exactly as the host does it; onCommittedChanged is not called (snapshotFlow saw A before and after).
        ix.finishPending()
        host.undo()
        assertEquals("A", content())
        // Save.
        ix.finishPending()
        assertEquals("Save after Undo commits nothing", "A", content())
        assertTrue("the redo history still holds B", host.session.canRedo)
        host.redo()
        assertEquals("B", content())
    }

    /** Reserve repair T2: typing without Done, then a rotation: a new interaction from the saved state keeps the typing. */
    @Test
    fun typingSurvivesRecreation() {
        commitTextA()
        ix.tap(textAt)
        ix.editText("B")
        val saved = ToolStateCodec.encode(store.state)
        val store2 = FieldStore(ToolStateCodec.decode(saved)!!)
        val ix2 = interaction(host, store2)
        // The new session's first collection reports the committed document (A).
        ix2.onCommittedChanged(host.committed)
        assertEquals("the typing is kept", "B", store2.state.draft!!.mark.content)
        ix2.finishPending()
        assertEquals("B", content())
    }

    /** Reserve repair T4: after an undo or a redo with a text selected, nothing is selected and no draft is left. */
    @Test
    fun undoAndRedoLetTheSelectedTextGo() {
        commitTextA()
        ix.tap(textAt)
        ix.editText("B")
        ix.done()
        ix.onCommittedChanged(host.committed)
        ix.tap(textAt)
        assertNotNull(store.state.draft)
        ix.finishPending()
        host.undo()
        ix.onCommittedChanged(host.committed)
        assertNull("after an undo", store.state.selectedId)
        assertNull(store.state.draft)
        ix.tap(textAt)
        assertNotNull(store.state.draft)
        ix.finishPending()
        host.redo()
        ix.onCommittedChanged(host.committed)
        assertNull("after a redo", store.state.selectedId)
        assertNull(store.state.draft)
        assertEquals("B", content())
    }

    /** A commit of the tool's own reported late, while typing goes on, does not undo the typing. */
    @Test
    fun ownCommitReportedLateKeepsTyping() {
        val at = Vec2(300.0, 200.0)
        ix.setKind(MarkKind.TEXT)
        ix.tap(at)
        ix.editText("A")
        ix.done()
        ix.tap(at)
        ix.pickColour(0xFF1E88E5.toInt())
        ix.editText("AB")
        ix.onCommittedChanged(host.committed)
        assertEquals("AB", store.state.draft!!.mark.content)
        ix.finishPending()
        assertEquals("AB", (host.committed.marks.single() as Mark.Text).content)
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
