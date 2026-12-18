package com.highsierralabs.photobench.feature.editor

import androidx.compose.runtime.mutableStateOf
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * R1 of the v1.1 fixes (stranger report 2, item 1.3): rotate right, flip horizontally, crop 1:1, straighten +0.5 degrees, add a
 * text, then the crop panel's reset. The text must stay readable (upright, not mirrored) where it was on the picture; Undo
 * brings the edited document back. Other marks stay as paint on the picture (D-25).
 */
class CropResetMarksTest {
    private val source = SourceRef.File("s-1/src-01.png", PictureFormat.PNG, IntSize(1200, 800), 1, "card.png", "image/png")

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

    private val holder = EditorStateHolder(EditorSnapshot.start(source))
    private val session = GeometrySession(Host(holder, source.size), mutableStateOf("FREE"))

    /** How markup places a mark at screen point q (SizeConversion.placement): upright on screen, one local unit a source px. */
    private fun placement(sourceToScreen: Affine, q: Vec2): Affine {
        val inv = sourceToScreen.inverse()!!
        val s = inv.meanScale
        val o = inv.mapPoint(q)
        return Affine(inv.sx / s, inv.kx / s, o.x, inv.ky / s, inv.sy / s, o.y)
    }

    /** The stranger's steps, through the tool's own actions; the marks placed in the OUTPUT frame as markup shows it. */
    private fun edited(): EditDoc {
        session.turn(true)
        session.flip(true)
        session.choosePreset(AspectPreset.R1_1)
        session.beginTurn()
        session.nudgeStep(5)
        session.endTurn()
        val doc = holder.committed
        assertEquals(1, doc.geometry.quarterTurns % 2) // a flip after a turn is stored as flip, then three turns
        assertTrue(doc.geometry.flip)
        assertEquals(0.5, doc.geometry.angleDeg, 1e-9)
        val screen = doc.sourceToOutput() // the markup view at fit, up to a uniform scale and a shift
        val text = Mark.Text(1, placement(screen, Vec2(200.0, 120.0)), 0xFFFFFFFF.toInt(), 3.0, "Hello Bench", 40.0, Backing.OUTLINE)
        val line = Mark.Line(2, placement(screen, Vec2(300.0, 300.0)), 0xFFFF0000.toInt(), 4.0, Vec2(0.0, 0.0), Vec2(120.0, 0.0))
        holder.commit(doc.copy(marks = listOf(text, line)))
        return holder.committed
    }

    private fun near(a: Double, b: Double, what: String) = assertTrue("$what: $a vs $b", abs(a - b) < 1e-6)

    @Test
    fun textStaysReadableWhereItWasOnThePicture() {
        val before = edited()
        val textBefore = before.marks[0] as Mark.Text

        session.resetAll()

        val after = holder.committed
        assertEquals(Geometry.identity(source.size), after.geometry)
        val text = after.marks[0] as Mark.Text
        // On screen (the output frame) the text is upright and not mirrored: a positive uniform scale, no turn.
        val k = text.affine then after.sourceToOutput()
        assertTrue("the text is turned or mirrored after the reset: $k", abs(k.kx) < 1e-9 && abs(k.ky) < 1e-9)
        assertTrue("the text is mirrored after the reset: $k", k.sx > 0.0 && k.sy > 0.0)
        near(k.sx, k.sy, "the text is stretched")
        // Its place on the picture and its size on the picture are kept.
        val o0 = textBefore.affine.mapPoint(Vec2.ZERO)
        val o1 = text.affine.mapPoint(Vec2.ZERO)
        near(o0.x, o1.x, "origin x")
        near(o0.y, o1.y, "origin y")
        near(textBefore.affine.meanScale, text.affine.meanScale, "size")
        assertEquals(textBefore.content, text.content)
        assertEquals(textBefore.size, text.size, 0.0)
    }

    @Test
    fun otherMarksStayAsPaintOnThePicture() {
        val before = edited()
        session.resetAll()
        assertEquals(before.marks[1], holder.committed.marks[1])
    }

    @Test
    fun undoBringsTheEditedDocumentBack() {
        val before = edited()
        val n = holder.session.history.size
        session.resetAll()
        assertEquals(n + 1, holder.session.history.size)
        holder.undo()
        assertEquals(before, holder.committed)
    }

    @Test
    fun aTextPlacedBeforeAFlipIsReadableAgainAfterTheReset() {
        val doc = holder.committed
        val text = Mark.Text(1, placement(doc.sourceToOutput(), Vec2(100.0, 100.0)), 0xFFFFFFFF.toInt(), 3.0, "Hi", 40.0, Backing.NONE)
        holder.commit(doc.copy(marks = listOf(text)))
        session.flip(true)
        session.resetAll()
        val after = holder.committed
        val k = (after.marks[0] as Mark.Text).affine then after.sourceToOutput()
        assertTrue("mirrored after the reset: $k", k.sx > 0.0 && k.sy > 0.0 && abs(k.kx) < 1e-9 && abs(k.ky) < 1e-9)
        assertTrue((after.marks[0] as Mark.Text).affine.approxEquals(text.affine))
    }
}
