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
}
