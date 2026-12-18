package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    @Test fun pushUndoToStartRedoToEnd() {
        var h = History.of("a").push("b").push("c")
        assertEquals(3, h.size)
        h = h.undo().undo()
        assertEquals("a", h.present)
        assertFalse(h.canUndo)
        assertSame(h, h.undo())
        h = h.redo().redo()
        assertEquals("c", h.present)
        assertFalse(h.canRedo)
        assertSame(h, h.redo())
    }

    @Test fun pushAfterUndoClearsTheFuture() {
        val h = History.of(1).push(2).push(3).undo().push(4)
        assertEquals(listOf(1, 2), h.past)
        assertEquals(4, h.present)
        assertTrue(h.future.isEmpty())
    }

    @Test fun anEqualPushIsANoOp() {
        val h = History.of("a").push("b")
        assertSame(h, h.push("b"))
    }

    @Test fun replacePresentAddsNoStep() {
        val h = History.of("a").push("b").undo().replacePresent("x")
        assertEquals("x", h.present)
        assertEquals(listOf("b"), h.future)
        assertEquals(2, h.size)
    }

    @Test fun resetPushesTheFirstValueAsOneUndoableStep() {
        val start = History.of("opened")
        assertEquals("opened", start.first)
        assertFalse("nothing to reset at the start", start.canReset)
        assertSame(start, start.reset())

        val edited = start.push("crop").push("turn").push("mark")
        assertEquals("opened", edited.first)
        assertTrue(edited.canReset)
        val reset = edited.reset()
        assertEquals("opened", reset.present)
        assertEquals(listOf("opened", "crop", "turn", "mark"), reset.past)
        assertTrue(reset.future.isEmpty())
        assertFalse(reset.canReset)
        assertSame(reset, reset.reset())
        assertEquals("Undo after Reset gives the edited document", "mark", reset.undo().present)
        assertEquals("opened", reset.undo().first)

        // Undone back to the start: present is the first value, Reset is disabled though Redo is not.
        val undone = edited.undo().undo().undo()
        assertEquals("opened", undone.present)
        assertFalse(undone.canReset)
        assertTrue(undone.canRedo)
        // After a redo, Reset clears the future like any push.
        val again = undone.redo().reset()
        assertEquals(listOf("opened", "crop"), again.past)
        assertTrue(again.future.isEmpty())

        // A restored history keeps its first value.
        assertEquals("a", History.restore(listOf("a", "b"), "c", listOf("d")).first)
        assertEquals("c", History.restore(emptyList(), "c", listOf("d")).first)
    }

    @Test fun equalityAndRestore() {
        val h = History.of(1).push(2).push(3).undo()
        assertEquals(h, History.restore(listOf(1), 2, listOf(3)))
        assertEquals(h.hashCode(), History.restore(listOf(1), 2, listOf(3)).hashCode())
    }
}

class EditSessionTest {
    @Test fun proposeLeavesTheHistoryCommitPushesOnce() {
        var s = EditSession.of("a")
        s = s.propose("b")
        assertEquals("b", s.shown)
        assertEquals("a", s.committed)
        assertEquals(1, s.history.size)
        s = s.commit("b")
        assertNull(s.proposal)
        assertEquals("b", s.committed)
        assertEquals(2, s.history.size)
        assertEquals(2, s.commit("b").history.size)
    }

    @Test fun cancelUndoAndRedoDropTheProposal() {
        var s = EditSession.of(1).commit(2).propose(3)
        assertEquals(2, s.cancel().shown)
        s = s.undo()
        assertNull(s.proposal)
        assertEquals(1, s.shown)
        s = s.propose(9).redo()
        assertNull(s.proposal)
        assertEquals(2, s.shown)
        assertTrue(s.canUndo)
        assertFalse(s.canRedo)
    }

    @Test fun resetDropsTheProposalAndPushesTheFirstValue() {
        var s = EditSession.of(1)
        assertFalse(s.canReset)
        s = s.commit(2).commit(3).propose(4)
        assertTrue(s.canReset)
        s = s.reset()
        assertNull(s.proposal)
        assertEquals(1, s.shown)
        assertEquals(4, s.history.size)
        assertFalse(s.canReset)
        assertEquals(3, s.undo().shown)
    }
}
