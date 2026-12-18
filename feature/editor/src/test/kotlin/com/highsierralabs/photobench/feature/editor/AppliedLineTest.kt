package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Review round 1, number 10 (plans/T05-editor.md M9): the resize panel's "Resized to w x h px" is the line for the document
 * Apply made, so [ResizeForm.appliedLineFor] gives it only while that document is the committed one. Over the real
 * [EditorStateHolder], with the document changed by Reset, Undo, Redo and another commit. (The panel's own Compose state, which
 * must drop the remembered document as soon as it stops matching, is the device case `ResizeAppliedLineTest`.)
 */
class AppliedLineTest {
    private val source = SourceRef.File("s-1/src-01.png", PictureFormat.PNG, IntSize(1200, 800), 1, "card.png", "image/png")
    private val holder = EditorStateHolder(EditorSnapshot.start(source))

    /** What the panel does on Apply: the form's document is committed and remembered. */
    private fun apply(percent: Int): EditDoc {
        val c = holder.committed
        val next = ResizeForm.from(c).choosePercent(percent).applyTo(c)!!
        holder.commit(next)
        return next
    }

    @Test
    fun theLineIsForTheDocumentApplyMade() {
        val applied = apply(50)
        assertEquals("Resized to 600 x 400 px", ResizeForm.appliedLineFor(applied, holder.committed))
        assertNull("nothing remembered, no line", ResizeForm.appliedLineFor(null, holder.committed))
    }

    @Test
    fun resetUndoRedoAndAnotherCommitEndIt() {
        val applied = apply(50)

        holder.reset()
        assertNull("after Reset the line stays over 1200 x 800", ResizeForm.appliedLineFor(applied, holder.committed))
        assertEquals(IntSize(1200, 800), holder.committed.outputPixelSize())

        holder.undo()
        holder.undo()
        assertNull("after Undo of the Apply", ResizeForm.appliedLineFor(applied, holder.committed))
        assertEquals(IntSize(1200, 800), holder.committed.outputPixelSize())

        holder.redo()
        holder.commit(holder.committed.copy(geometry = holder.committed.geometry.copy(flip = true)))
        assertNull("after another commit, with the size unchanged", ResizeForm.appliedLineFor(applied, holder.committed))
    }

    @Test
    fun aSecondApplyReplacesTheFirstLine() {
        val first = apply(50)
        val second = apply(25)
        assertNull(ResizeForm.appliedLineFor(first, holder.committed))
        assertEquals("Resized to 300 x 200 px", ResizeForm.appliedLineFor(second, holder.committed))
    }
}
