package com.highsierralabs.photobench.feature.editor

import androidx.compose.runtime.mutableStateOf
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * R5 (review round 1, ED-3): EditDoc.scaleX and scaleY apply to the output's axes after the geometry, so a quarter turn must
 * swap them, or the turned picture is the same picture squeezed along the other axis.
 */
class QuarterTurnScaleTest {
    private val source = SourceRef.File("s-1/src-01.png", PictureFormat.PNG, IntSize(1200, 800), 1, "card.png", "image/png")
    private val start = EditDoc.unedited(source)

    private class Host(private val state: EditorStateHolder, override val sourceSize: IntSize) : ToolHost {
        override val shown: EditDoc get() = state.shown
        override val committed: EditDoc get() = state.committed
        override val frame: ToolFrame = ToolFrame.TURNED
        override val frameToScreen: Affine = Affine.IDENTITY
        override val sourceToScreen: Affine = Affine.IDENTITY
        override val viewportSize: IntSize = IntSize(1000, 1000)
        override fun propose(doc: EditDoc) = state.propose(doc)
        override fun commit(doc: EditDoc) = state.commit(doc)
        override fun cancel() = state.cancel()
    }

    private class Rig(start: EditDoc, source: SourceRef) {
        val holder = EditorStateHolder(EditorSnapshot.start(source))
        val session = GeometrySession(Host(holder, source.size), mutableStateOf("FREE"))

        init {
            if (start != holder.committed) holder.commit(start)
        }
    }

    /** Resize through the tool's own form, as the user does: unlocked, 600 x 800 from 1200 x 800. */
    private fun resized(fields: (ResizeForm) -> ResizeForm): EditDoc = fields(ResizeForm.from(start).withLock(false)).applyTo(start)!!

    @Test
    fun unlockedResizeThenQuarterTurnIsTheSamePictureTurned() {
        val doc = resized { it.typeWidth("600").typeHeight("800") }
        assertEquals(IntSize(600, 800), doc.outputPixelSize())
        assertFalse(doc.scaleX == doc.scaleY)
        val rig = Rig(doc, source)

        rig.session.turn(true)

        val turned = rig.holder.committed
        assertEquals(1, turned.geometry.quarterTurns)
        // The 600 x 800 picture, turned a quarter: 800 x 600 (the defect gave 400 x 1200).
        assertEquals(IntSize(800, 600), turned.outputPixelSize())
        assertEquals(doc.scaleX, turned.scaleY, 0.0)
        assertEquals(doc.scaleY, turned.scaleX, 0.0)
    }

    @Test
    fun theResizeFieldsShowTheSwappedSizeAfterTheTurn() {
        val rig = Rig(resized { it.typeWidth("600").typeHeight("800") }, source)
        rig.session.turn(false)
        val form = ResizeForm.from(rig.holder.committed)
        assertEquals(IntSize(800, 1200), form.base)
        assertEquals("800", form.widthText)
        assertEquals("600", form.heightText)
        assertFalse(form.locked)
        assertEquals("From 800 x 1,200", form.fromLine)
        assertEquals("Result: 800 x 600 px", form.resultLine)
    }

    @Test
    fun undoAndRedoRestoreGeometryAndBothScales() {
        val doc = resized { it.typeWidth("600").typeHeight("800") }
        val rig = Rig(doc, source)
        rig.session.turn(true)
        val turned = rig.holder.committed

        rig.holder.undo()
        assertEquals(doc, rig.holder.committed)
        assertEquals(IntSize(600, 800), rig.holder.committed.outputPixelSize())

        rig.holder.redo()
        assertEquals(turned, rig.holder.committed)
        assertEquals(IntSize(800, 600), rig.holder.committed.outputPixelSize())
    }

    @Test
    fun fourQuarterTurnsEitherWayBringTheScalesHome() {
        val doc = resized { it.typeWidth("600").typeHeight("800") }
        for (clockwise in listOf(true, false)) {
            val rig = Rig(doc, source)
            val seen = ArrayList<IntSize>()
            repeat(4) { rig.session.turn(clockwise); seen += rig.holder.committed.outputPixelSize() }
            assertEquals(listOf(IntSize(800, 600), IntSize(600, 800), IntSize(800, 600), IntSize(600, 800)), seen)
            assertEquals(doc.scaleX, rig.holder.committed.scaleX, 0.0)
            assertEquals(doc.scaleY, rig.holder.committed.scaleY, 0.0)
        }
    }

    @Test
    fun aLockedResizeTurnsAsBefore() {
        val doc = ResizeForm.from(start).choosePercent(50).applyTo(start)!!
        assertEquals(doc.scaleX, doc.scaleY, 0.0)
        val rig = Rig(doc, source)
        rig.session.turn(true)
        val turned = rig.holder.committed
        assertEquals(IntSize(400, 600), turned.outputPixelSize())
        assertEquals(doc.scaleX, turned.scaleX, 0.0)
        assertEquals(doc.scaleY, turned.scaleY, 0.0)
        // An unresized picture too.
        val plain = Rig(start, source)
        plain.session.turn(true)
        assertEquals(IntSize(800, 1200), plain.holder.committed.outputPixelSize())
        assertEquals(1.0, plain.holder.committed.scaleX, 0.0)
        assertEquals(1.0, plain.holder.committed.scaleY, 0.0)
    }

    @Test
    fun flipLeavesTheScalesAlone() {
        val doc = resized { it.typeWidth("600").typeHeight("800") }
        val rig = Rig(doc, source)
        rig.session.flip(true)
        rig.session.flip(false)
        assertEquals(doc.scaleX, rig.holder.committed.scaleX, 0.0)
        assertEquals(doc.scaleY, rig.holder.committed.scaleY, 0.0)
        assertEquals(IntSize(600, 800), rig.holder.committed.outputPixelSize())
    }

    @Test
    fun resettingATurnedPictureUnturnsTheScalesToo() {
        val doc = resized { it.typeWidth("600").typeHeight("800") }
        val rig = Rig(doc, source)
        rig.session.turn(true)
        rig.session.resetAll()
        // Reset takes the quarter turn back, so it is a quarter turn the other way for the two factors.
        assertEquals(0, rig.holder.committed.geometry.quarterTurns)
        assertEquals(IntSize(600, 800), rig.holder.committed.outputPixelSize())
        assertEquals(doc.scaleX, rig.holder.committed.scaleX, 0.0)
        assertEquals(doc.scaleY, rig.holder.committed.scaleY, 0.0)
    }
}
