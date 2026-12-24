package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ED-6 and BL-4 (v1.6, plans/T05-editor.md M14.2): the areas are part of the document the real [EditorStateHolder] keeps
 * its history of. Each commit a tool makes is one step; Undo gives the document that stood before, Redo the one after;
 * Reset leaves no area. Documents are proposed and then committed, as a tool's gesture does.
 */
class AreaHistoryTest {
    private val first = Cover(1L, CoverKind.CIRCLE, Vec2(400.0, 300.0), 80.0, 80.0, 0.0, emptyList(), CoverEffect.Gaussian(50))
    private val second = Cover(2L, CoverKind.BAR, Vec2(1500.0, 900.0), 200.0, 60.0, 0.0, emptyList(), CoverEffect.Pixelate(30))
    private val line = Mark.Line(1L, Affine.IDENTITY, -1, 8.0, Vec2(10.0, 10.0), Vec2(300.0, 200.0))

    private fun holder() = EditorStateHolder(EditorSnapshot.start(TEST_SOURCE))

    private fun EditorStateHolder.gesture(change: (EditDoc) -> EditDoc): EditDoc {
        val next = change(committed)
        propose(next)
        commit(next)
        return next
    }

    private fun EditorStateHolder.add(area: Cover) = gesture { it.copy(covers = it.covers + area) }

    /** [docs] is every committed document in order, the opened one first: Undo to the start, then Redo to the end. */
    private fun EditorStateHolder.walks(docs: List<EditDoc>) {
        assertEquals("one step a commit", docs.size, session.history.size)
        assertEquals(docs.last(), committed)
        for (i in docs.size - 2 downTo 0) {
            undo()
            assertEquals("Undo to step $i", docs[i], committed)
            assertEquals("shown after Undo to step $i", docs[i], shown)
        }
        assertFalse(canUndo)
        for (i in 1 until docs.size) {
            redo()
            assertEquals("Redo to step $i", docs[i], committed)
        }
        assertFalse(canRedo)
    }

    @Test
    fun anAddedAreaIsOneStepThatUndoTakesAwayAndRedoBringsBack() {
        val h = holder()
        val added = h.add(first)
        assertEquals("adding an area is one step", 2, h.session.history.size)
        assertEquals(listOf(first), h.committed.covers)

        h.undo()
        assertEquals("Undo leaves no area", emptyList<Cover>(), h.committed.covers)
        assertEquals(START, h.committed)

        h.redo()
        assertEquals("Redo brings the same area back", listOf(first), h.committed.covers)
        assertEquals(added, h.committed)
    }

    @Test
    fun aSecondAreaAndChangesToTheFirstAreUndoneInOrder() {
        val h = holder()
        val docs = arrayListOf(START)
        docs += h.add(first)
        docs += h.add(second)
        docs += h.gesture { d -> d.copy(covers = d.covers.map { if (it.id == first.id) it.copy(centre = Vec2(700.0, 500.0)) else it }) }
        docs += h.gesture { d -> d.copy(covers = d.covers.map { if (it.id == first.id) it.copy(effect = CoverEffect.Frosted(80)) else it }) }
        h.walks(docs)
    }

    @Test
    fun undoOfAnAreaAMarkOrATurnLeavesTheOthersAsTheyWere() {
        val h = holder()
        val docs = arrayListOf(START)
        docs += h.add(first)
        docs += h.gesture { it.copy(marks = it.marks + line) }
        docs += h.gesture { it.copy(geometry = GeometryOps.turn(it.geometry, it.sourceSize, true)) }
        // And an area over a mark and a turn: its Undo keeps both.
        docs += h.add(second)
        assertNotEquals("the turn changed the geometry", START.geometry, docs.last().geometry)
        h.walks(docs)
    }

    @Test
    fun resetLeavesNoAreaAndUndoBringsThemBack() {
        val h = holder()
        h.add(first)
        val edited = h.add(second)
        assertTrue(h.canReset)

        h.reset()
        assertEquals("Reset leaves no area", emptyList<Cover>(), h.committed.covers)
        assertEquals(START, h.committed)
        assertEquals("Reset is one step", 4, h.session.history.size)

        h.undo()
        assertEquals("Undo after Reset brings both areas back", edited, h.committed)
        h.redo()
        assertEquals(START, h.committed)
    }

    @Test
    fun aCommitThatChangesNothingAddsNoStep() {
        val h = holder()
        h.add(first)
        val history = h.session.history
        // Equal values in new objects, as a gesture that ends where it began makes them.
        h.gesture { d -> d.copy(covers = d.covers.map { it.copy(centre = Vec2(400.0, 300.0)) }) }
        assertEquals(history, h.session.history)
        assertNull(h.session.proposal)
    }
}
