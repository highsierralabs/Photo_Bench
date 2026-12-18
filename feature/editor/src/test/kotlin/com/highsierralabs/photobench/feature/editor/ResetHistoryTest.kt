package com.highsierralabs.photobench.feature.editor

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ED-9 (v1.1, plans/T05-editor.md M7): the top bar's Reset returns the document to the one the editor was opened with, as one
 * undoable step, after edits of every kind made through the tools' own code paths; Undo takes it back, Redo resets again; it
 * is disabled when there is nothing to reset; pending work is handled as Undo handles it.
 */
class ResetHistoryTest {
    private val source = SourceRef.File("s-1/src-01.png", PictureFormat.PNG, IntSize(1200, 800), 1, "card.png", "image/png")

    private class Host(private val state: EditorStateHolder, override val sourceSize: IntSize) : ToolHost {
        override val shown: EditDoc get() = state.shown
        override val committed: EditDoc get() = state.committed
        override val frame: ToolFrame = ToolFrame.TURNED
        override val frameToScreen: Affine = Affine.IDENTITY
        override val sourceToScreen: Affine = Affine.IDENTITY
        override val viewportSize: IntSize = IntSize(1200, 800)
        override fun propose(doc: EditDoc) = state.propose(doc)
        override fun commit(doc: EditDoc) = state.commit(doc)
        override fun cancel() = state.cancel()
    }

    private inner class Rig {
        val holder = EditorStateHolder(EditorSnapshot.start(source))
        val opened: EditDoc = holder.committed
        val geometry = GeometrySession(Host(holder, source.size), mutableStateOf("FREE"))

        /** A bottom-right corner drag inward, as the overlay drives it (frame px = screen px here). */
        fun crop() {
            geometry.beginDrag(Offset(1199f, 799f), 48.0)
            geometry.dragTo(Offset(1000f, 700f))
            geometry.dragTo(Offset(900f, 600f))
            geometry.endDrag()
        }

        fun turn() = geometry.turn(true)
        fun flip() = geometry.flip(true)

        /** The dial's path: begin, a few nudges (+0.7 deg), let go: one commit. */
        fun straighten() {
            geometry.beginTurn()
            repeat(7) { geometry.nudgeStep(1) }
            geometry.endTurn()
        }

        /** Through the resize tool's own form: 50%. */
        fun resize() {
            val c = holder.committed
            holder.commit(ResizeForm.from(c).choosePercent(50).applyTo(c)!!)
        }

        /** A mark, as the markup tool commits one. */
        fun mark() {
            val c = holder.committed
            val line = Mark.Line(7L, Affine.IDENTITY, 0xFFFF0000.toInt(), 4.0, Vec2(10.0, 10.0), Vec2(300.0, 200.0))
            holder.commit(c.copy(marks = c.marks + line))
        }
    }

    private fun resetsAfter(name: String, edit: Rig.() -> Unit) {
        val rig = Rig()
        assertFalse("$name: Reset is disabled before any edit", rig.holder.canReset)
        rig.edit()
        val edited = rig.holder.committed
        assertNotEquals("$name: the edit changed the document", rig.opened, edited)
        assertTrue("$name: Reset is enabled after the edit", rig.holder.canReset)
        val entries = rig.holder.session.history.past.size

        rig.holder.reset()
        assertEquals("$name: Reset gives the opened document", rig.opened, rig.holder.committed)
        assertEquals("$name: Reset is one step", entries + 1, rig.holder.session.history.past.size)
        assertFalse("$name: Reset is disabled right after a Reset", rig.holder.canReset)

        rig.holder.undo()
        assertEquals("$name: Undo after Reset gives the edited document", edited, rig.holder.committed)
        assertTrue(rig.holder.canReset)

        rig.holder.redo()
        assertEquals("$name: Redo after that Undo resets again", rig.opened, rig.holder.committed)
        assertFalse(rig.holder.canReset)
    }

    @Test fun resetAfterACrop() = resetsAfter("crop") { crop() }
    @Test fun resetAfterATurn() = resetsAfter("turn") { turn() }
    @Test fun resetAfterAFlip() = resetsAfter("flip") { flip() }
    @Test fun resetAfterAStraighten() = resetsAfter("straighten") { straighten() }
    @Test fun resetAfterAResize() = resetsAfter("resize") { resize() }
    @Test fun resetAfterAMark() = resetsAfter("mark") { mark() }
    @Test fun resetAfterEveryKindTogether() = resetsAfter("all") { crop(); turn(); flip(); straighten(); resize(); mark() }

    @Test
    fun disabledAtTheStartAndResetThenDoesNothing() {
        val rig = Rig()
        assertFalse(rig.holder.canReset)
        val before = rig.holder.session.history
        rig.holder.reset()
        assertEquals(before, rig.holder.session.history)
        assertFalse(rig.holder.session.canUndo)
    }

    @Test
    fun editingBackToTheOpenedDocumentLeavesNothingToReset() {
        val rig = Rig()
        rig.flip()
        rig.flip()
        // Two horizontal flips are the opened geometry again: nothing to reset, though Undo has two steps.
        assertEquals(rig.opened, rig.holder.committed)
        assertFalse(rig.holder.canReset)
        assertTrue(rig.holder.canUndo)
    }

    @Test
    fun pendingWorkIsTreatedAsUndoTreatsIt() {
        // finishPending first (a markup text draft commits there), then the proposal is dropped.
        val rig = Rig()
        rig.turn()
        val order = ArrayList<String>()
        rig.holder.finishPending = { order += "finishPending proposal=${rig.holder.session.proposal != null}" }
        rig.holder.propose(rig.holder.committed.copy(scaleX = 0.5, scaleY = 0.5))
        rig.holder.reset()
        assertEquals(listOf("finishPending proposal=true"), order)
        assertNull("the proposal is dropped", rig.holder.session.proposal)
        assertEquals(rig.opened, rig.holder.shown)

        // What finishPending commits is part of what Undo brings back (as with Undo itself).
        val rig2 = Rig()
        rig2.turn()
        val typed = rig2.holder.committed.copy(marks = listOf(Mark.Line(9L, Affine.IDENTITY, -1, 2.0, Vec2(0.0, 0.0), Vec2(5.0, 5.0))))
        rig2.holder.finishPending = { if (rig2.holder.committed != typed) rig2.holder.commit(typed) }
        rig2.holder.reset()
        assertEquals(rig2.opened, rig2.holder.committed)
        rig2.holder.finishPending = {}
        rig2.holder.undo()
        assertEquals(typed, rig2.holder.committed)
    }

    @Test
    fun theToolStaysAndTheSnapshotChanges() {
        val rig = Rig()
        rig.holder.setTools(listOf(GeometryTool.ID, ResizeTool.ID))
        rig.holder.selectTool(GeometryTool.ID)
        rig.turn()
        var changes = 0
        rig.holder.onChange = { changes++ }
        val before = rig.holder.snapshot
        rig.holder.reset()
        assertEquals("the tool stays, as after Undo", GeometryTool.ID, rig.holder.toolId)
        assertNotEquals(before, rig.holder.snapshot)
        assertEquals(rig.opened, rig.holder.snapshot.history.present)
        assertEquals(1, changes)
    }

    @Test
    fun resetGoesToTheFirstValueNotTheStepBefore() {
        val rig = Rig()
        rig.turn()
        rig.flip()
        rig.resize()
        rig.holder.undo() // the future holds the resize
        rig.holder.reset()
        assertEquals(rig.opened, rig.holder.committed)
        assertFalse("Reset clears the future, as any new step does", rig.holder.canRedo)
    }
}
