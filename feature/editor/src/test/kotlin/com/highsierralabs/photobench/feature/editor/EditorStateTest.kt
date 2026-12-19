package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal val TEST_SOURCE = SourceRef.File("s-1/src-01.png", PictureFormat.PNG, IntSize(3000, 2000), 1, "card.png", "image/png")
internal val START: EditDoc = EditDoc.unedited(TEST_SOURCE)

private fun cropped(d: EditDoc, r: RectD) = d.copy(geometry = d.geometry.copy(crop = r, cropAuto = false))

class EditorStateHolderTest {
    private fun holder() = EditorStateHolder(EditorSnapshot.start(TEST_SOURCE)).also { it.setTools(listOf("geometry", "resize", "markup")) }

    @Test
    fun proposeLeavesHistory() {
        val h = holder()
        val d = cropped(START, RectD(0.0, 0.0, 100.0, 100.0))
        h.propose(d)
        assertEquals(d, h.shown)
        assertEquals(START, h.committed)
        assertEquals(1, h.session.history.size)
    }

    @Test
    fun commitPushesOnce() {
        val h = holder()
        val d = cropped(START, RectD(0.0, 0.0, 100.0, 100.0))
        h.propose(d)
        h.commit(d)
        assertEquals(2, h.session.history.size)
        assertNull(h.session.proposal)
        assertEquals(d, h.committed)
    }

    @Test
    fun commitOfEqualDocPushesNothing() {
        val h = holder()
        h.propose(cropped(START, RectD(0.0, 0.0, 100.0, 100.0)))
        h.commit(START)
        assertEquals(1, h.session.history.size)
        assertNull(h.session.proposal)
    }

    @Test
    fun cancelDropsProposal() {
        val h = holder()
        h.propose(cropped(START, RectD(0.0, 0.0, 100.0, 100.0)))
        h.cancel()
        assertNull(h.session.proposal)
        assertEquals(START, h.shown)
        assertEquals(1, h.session.history.size)
    }

    @Test
    fun undoRedoAcrossKinds() {
        val h = holder()
        val docs = ArrayList<EditDoc>()
        var d = START
        d = cropped(d, RectD(100.0, 100.0, 2900.0, 1900.0)); docs += d
        d = d.copy(geometry = GeometryOps.turn(d.geometry, d.sourceSize, true)); docs += d
        d = d.copy(geometry = GeometryOps.flip(d.geometry, d.sourceSize, true)); docs += d
        d = d.copy(geometry = GeometryOps.straighten(d.geometry, d.sourceSize, 4.2, AspectPreset.FREE)); docs += d
        d = d.copy(scaleX = 0.5, scaleY = 0.5); docs += d
        d = d.copy(marks = listOf(Mark.Line(1, Affine.translate(500.0, 500.0), -1, 8.0, Vec2(0.0, 0.0), Vec2(100.0, 0.0)))); docs += d
        for (x in docs) h.commit(x)
        assertEquals(docs.size + 1, h.session.history.size)
        for (i in docs.indices.reversed()) {
            h.undo()
            assertEquals(if (i == 0) START else docs[i - 1], h.committed)
        }
        assertFalse(h.canUndo)
        for (x in docs) {
            h.redo()
            assertEquals(x, h.committed)
        }
        assertFalse(h.canRedo)
    }

    @Test
    fun finishPendingCalledBeforeUndoRedoSwitchSaveBack() {
        val h = holder()
        val calls = ArrayList<String>()
        var current = "none"
        h.finishPending = { calls += current }
        h.commit(cropped(START, RectD(0.0, 0.0, 10.0, 10.0)))
        current = "undo"; h.undo()
        current = "redo"; h.redo()
        current = "switch"; h.selectTool("geometry")
        current = "save"; h.prepareSave()
        current = "back-with-tool"; h.back()
        current = "back"; assertTrue(h.back())
        assertEquals(listOf("undo", "redo", "switch", "save", "back-with-tool", "back"), calls)
    }

    /** v1.3, ED-13: Home finishes pending work (a text draft is committed), drops a leftover proposal, keeps the tool. */
    @Test
    fun homeFinishesPendingDropsTheProposalAndKeepsTheTool() {
        val h = holder()
        h.selectTool("markup")
        val draft = cropped(START, RectD(0.0, 0.0, 50.0, 50.0))
        val leftover = cropped(START, RectD(0.0, 0.0, 70.0, 70.0))
        var calls = 0
        // As markup's finishPending: the draft is committed; then a gesture's proposal is left standing.
        h.finishPending = { calls++; h.commit(draft); h.propose(leftover) }
        h.home()
        assertEquals("finishPending was not called once", 1, calls)
        assertEquals("the draft was not committed", draft, h.committed)
        assertEquals(2, h.session.history.size)
        assertNull("a leftover proposal outlived Home", h.session.proposal)
        assertEquals("Home closed the tool", "markup", h.toolId)
    }

    @Test
    fun snapshotChangesOnlyOnCommitUndoRedoSwitch() {
        val h = holder()
        val seen = ArrayList<EditorSnapshot>()
        var last = h.snapshot
        h.onChange = {
            val s = h.snapshot
            if (s.history !== last.history || s.toolId != last.toolId) { seen += s; last = s }
        }
        val d = cropped(START, RectD(0.0, 0.0, 100.0, 100.0))
        repeat(20) { h.propose(cropped(START, RectD(0.0, 0.0, 100.0 + it, 100.0))) }
        assertEquals(0, seen.size)
        h.cancel()
        h.commit(START) // equal: no push
        assertEquals(0, seen.size)
        h.commit(d); assertEquals(1, seen.size)
        h.undo(); assertEquals(2, seen.size)
        h.redo(); assertEquals(3, seen.size)
        h.selectTool("resize"); assertEquals(4, seen.size)
        assertEquals("resize", seen.last().toolId)
        assertEquals(h.session.history, seen.last().history)
    }

    @Test
    fun isUneditedAfterUndoToStart() {
        val h = holder()
        assertTrue(h.committed.isUnedited)
        h.commit(cropped(START, RectD(10.0, 0.0, 3000.0, 2000.0)))
        h.commit(h.committed.copy(scaleX = 0.5, scaleY = 0.5))
        assertFalse(h.committed.isUnedited)
        h.undo(); h.undo()
        assertTrue(h.committed.isUnedited)
    }

    @Test
    fun unknownToolIdIgnored() {
        val restored = EditorStateHolder(EditorSnapshot(EditorSnapshot.start(TEST_SOURCE).history, "gone"))
        restored.setTools(listOf("geometry", "resize"))
        assertNull(restored.toolId)
        val h = holder()
        assertFalse(h.selectTool("nope"))
        assertNull(h.toolId)
        assertTrue(h.selectTool("geometry"))
        assertEquals("geometry", h.toolId)
        h.selectTool("geometry") // the active one: deselects
        assertNull(h.toolId)
    }
}

class ViewMatricesTest {
    private val view = Affine.scale(0.3) then Affine.translate(40.0, 70.0)

    @Test
    fun outputFrameMapsCropCornersToViewport() {
        val d = cropped(START, RectD(500.0, 300.0, 2500.0, 1700.0)).copy(scaleX = 0.5, scaleY = 0.5)
        val m = ViewMatrices.sourceToScreen(d, ToolFrame.OUTPUT, view)
        assertEquals(IntSize(1000, 700), ViewMatrices.frameSize(d, ToolFrame.OUTPUT))
        val tl = m.mapPoint(Vec2(500.0, 300.0))
        val br = m.mapPoint(Vec2(2500.0, 1700.0))
        assertEquals(40.0, tl.x, 1e-9); assertEquals(70.0, tl.y, 1e-9)
        assertEquals(40.0 + 1000 * 0.3, br.x, 1e-9); assertEquals(70.0 + 700 * 0.3, br.y, 1e-9)
        assertEquals(RectD(40.0, 70.0, 340.0, 280.0), ViewMatrices.pictureOnScreen(d, ToolFrame.OUTPUT, view))
    }

    @Test
    fun turnedFrameMapsPictureCorners() {
        val d = START.copy(geometry = GeometryOps.turn(START.geometry, START.sourceSize, true))
        assertEquals(IntSize(2000, 3000), ViewMatrices.frameSize(d, ToolFrame.TURNED))
        val m = ViewMatrices.sourceToScreen(d, ToolFrame.TURNED, view)
        // A clockwise turn puts the source's top-left corner at the frame's top right.
        val p = m.mapPoint(Vec2(0.0, 0.0))
        assertEquals(40.0 + 2000 * 0.3, p.x, 1e-9)
        assertEquals(70.0, p.y, 1e-9)
    }

    @Test
    fun sourceToScreenThroughTurnsFlipAngleAndScale() {
        val src = START.sourceSize
        val corner = Vec2(0.0, 0.0) // the red corner
        var g = START.geometry
        val expected = listOf(
            // after 1, 2, 3 clockwise turns: where the source's top-left lands in the frame
            Vec2(2000.0, 0.0), Vec2(3000.0, 2000.0), Vec2(0.0, 3000.0), Vec2(0.0, 0.0),
        )
        for (k in 0 until 4) {
            g = GeometryOps.turn(g, src, true)
            val d = START.copy(geometry = g)
            val f = ViewMatrices.sourceToFrame(d, ToolFrame.TURNED).mapPoint(corner)
            assertEquals("turn ${k + 1} x", expected[k].x, f.x, 1e-9)
            assertEquals("turn ${k + 1} y", expected[k].y, f.y, 1e-9)
        }
        val fh = START.copy(geometry = GeometryOps.flip(START.geometry, src, true))
        assertEquals(Vec2(3000.0, 0.0), ViewMatrices.sourceToFrame(fh, ToolFrame.TURNED).mapPoint(corner))
        val fv = START.copy(geometry = GeometryOps.flip(START.geometry, src, false))
        val v = ViewMatrices.sourceToFrame(fv, ToolFrame.TURNED).mapPoint(corner)
        assertEquals(0.0, v.x, 1e-9); assertEquals(2000.0, v.y, 1e-9)
        // +7.5 degrees and a non-uniform scale: the source centre stays at the frame centre, and the output frame scales.
        val tilted = START.copy(geometry = GeometryOps.straighten(START.geometry, src, 7.5, AspectPreset.FREE), scaleX = 0.5, scaleY = 0.25)
        val c = ViewMatrices.sourceToFrame(tilted, ToolFrame.TURNED).mapPoint(Vec2(1500.0, 1000.0))
        assertEquals(1500.0, c.x, 1e-9); assertEquals(1000.0, c.y, 1e-9)
        // The crop here is fractional (unsnapped), so the output map scales by the rounded output over the crop, per axis
        // (EditDoc.sourceToOutput's contract, R4b), not by the raw factors.
        val crop = tilted.geometry.crop
        val out = tilted.outputPixelSize()
        val sx = out.width / crop.width
        val sy = out.height / crop.height
        val o = ViewMatrices.sourceToScreen(tilted, ToolFrame.OUTPUT, view).mapPoint(Vec2(1500.0, 1000.0))
        assertEquals(40.0 + (1500.0 - crop.left) * sx * 0.3, o.x, 1e-6)
        assertEquals(70.0 + (1000.0 - crop.top) * sy * 0.3, o.y, 1e-6)
        // The straightened turn: a point right of the centre moves down (clockwise on screen).
        val r = ViewMatrices.sourceToFrame(tilted, ToolFrame.TURNED).mapPoint(Vec2(2500.0, 1000.0))
        assertTrue(r.y > 1000.0)
    }

    @Test
    fun inverseRoundTrips() {
        val d = START.copy(
            geometry = GeometryOps.straighten(GeometryOps.flip(GeometryOps.turn(START.geometry, START.sourceSize, false), START.sourceSize, true), START.sourceSize, -12.3, AspectPreset.R3_2),
            scaleX = 0.7, scaleY = 0.4,
        )
        for (frame in ToolFrame.entries) {
            val m = ViewMatrices.sourceToScreen(d, frame, view)
            val inv = m.inverse()!!
            for (p in listOf(Vec2(0.0, 0.0), Vec2(1234.5, 678.9), Vec2(3000.0, 2000.0))) {
                val q = inv.mapPoint(m.mapPoint(p))
                assertEquals(p.x, q.x, 1e-6); assertEquals(p.y, q.y, 1e-6)
            }
        }
    }
}

class EditorSnapshotCodecTest {
    @Test
    fun historyAndToolSurviveCodec() {
        val h = EditorStateHolder(EditorSnapshot.start(TEST_SOURCE))
        h.commit(cropped(START, RectD(10.0, 20.0, 2990.0, 1980.0)))
        h.commit(h.committed.copy(geometry = GeometryOps.straighten(h.committed.geometry, TEST_SOURCE.size, 3.7, AspectPreset.FREE)))
        h.commit(h.committed.copy(scaleX = 0.25, scaleY = 0.25))
        h.undo()
        h.selectTool("geometry")
        val snap = h.snapshot
        val text = SessionCodec.encodeEditHistory(snap.history)
        val back = EditorSnapshot(SessionCodec.decodeEditHistory(text), snap.toolId)
        assertEquals(snap, back)
        assertEquals(snap.history.past, back.history.past)
        assertEquals(snap.history.future, back.history.future)
        // A restored holder behaves the same: redo reaches the scaled document.
        val restored = EditorStateHolder(back)
        restored.redo()
        assertEquals(0.25, restored.committed.scaleX, 0.0)
        assertEquals("geometry", restored.toolId)
        assertSame(back.history, EditorStateHolder(back).session.history)
    }
}
