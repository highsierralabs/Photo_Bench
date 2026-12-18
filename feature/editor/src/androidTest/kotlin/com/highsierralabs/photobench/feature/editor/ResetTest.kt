package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * ED-9 (v1.1, plans/T05-editor.md M7): on a 1200 x 800 card, a crop drag and a turn through the geometry tool, then the tool
 * closed; tap the top bar's Reset: the document is the opened one and the viewport shows what it showed before the edits;
 * tap Undo: the edited document and its picture come back. Reset is disabled at the start and right after a Reset.
 * Planted fault: Reset pushes the step before instead of the first value.
 */
@RunWith(AndroidJUnit4::class)
class ResetTest {
    /** The picture as the viewport shows it (its rectangle cut from the screen, 1 px in), and its aspect (w / h). */
    private class Shown(val pixels: Bitmap, val aspect: Double)

    /**
     * The controls under the picture may keep a taller height after a change of document (BenchScaffold's steady height), so
     * the viewport's size, and the picture's scale in it, can differ between two moments: compare the picture, not the slot.
     */
    private fun shown(rig: EditorRig): Shown {
        val pic = rig.main { vm -> ViewMatrices.pictureOnScreen(vm.committed, vm.frame, vm.host.frameToScreen) }
        val view = rig.viewportPixels()
        val l = pic.left.roundToInt() + 1
        val t = pic.top.roundToInt() + 1
        val w = (pic.width.roundToInt() - 2).coerceAtMost(view.width - l)
        val h = (pic.height.roundToInt() - 2).coerceAtMost(view.height - t)
        val cut = Bitmap.createBitmap(view, l, t, w, h)
        val reduced = PixelProbe.reduceTo(cut, SIDE, SIDE)
        cut.recycle()
        view.recycle()
        return Shown(reduced, pic.width / pic.height)
    }

    private fun difference(what: String, a: Shown, b: Shown): Double {
        assertEquals("$what: the picture's aspect on screen", a.aspect, b.aspect, 0.02 * a.aspect)
        return PixelProbe.meanAbsDiff(a.pixels, b.pixels)
    }

    @Test
    fun resetShowsOriginalUndoBringsEditBack() {
        EditorRig("pb.size" to "1200x800").use { rig ->
            val opened = rig.committed()
            assertFalse("Reset is enabled before any edit", rig.find(EditorTags.RESET).isEnabled)
            val before = shown(rig)

            rig.click(EditorTags.tool(GeometryTool.ID))
            val p = rig.handle(CropHandle.BOTTOM_RIGHT)
            rig.drag(p, p + Vec2(-220.0, -140.0), 500)
            rig.click("pb.geometry.rotateRight")
            rig.click(EditorTags.tool(GeometryTool.ID)) // close the tool: the OUTPUT frame, as before the edits
            val edited = rig.committed()
            assertNotEquals("the crop and the turn changed nothing", opened, edited)
            assertEquals(1, edited.geometry.quarterTurns)
            val n = rig.historySize()
            assertTrue("Reset is disabled after edits", rig.find(EditorTags.RESET).isEnabled)
            val editedPixels = shown(rig)
            val dEdited = PixelProbe.meanAbsDiff(before.pixels, editedPixels.pixels)

            rig.click(EditorTags.RESET)
            assertEquals("Reset did not return to the opened document", opened, rig.committed())
            assertEquals("Reset is not one step", n + 1, rig.historySize())
            assertFalse("Reset is enabled right after a Reset", rig.find(EditorTags.RESET).isEnabled)
            assertTrue("Undo is disabled after a Reset", rig.find(EditorTags.UNDO).isEnabled)
            val afterReset = shown(rig)
            val dReset = difference("after Reset", before, afterReset)
            TestReport.line("T05 reset: picture after Reset vs before the edits meanAbsDiff=$dReset (edited vs before: $dEdited)")
            assertTrue("the edit did not change the picture (difference $dEdited)", dEdited > 5.0)
            assertTrue("after Reset the viewport does not show the original (mean difference $dReset)", dReset < 2.0)

            rig.click(EditorTags.UNDO)
            assertEquals("Undo after Reset did not bring the edit back", edited, rig.committed())
            assertTrue("Reset is disabled after Undo brought the edit back", rig.find(EditorTags.RESET).isEnabled)
            val afterUndo = shown(rig)
            val dUndo = difference("after Undo", editedPixels, afterUndo)
            TestReport.line("T05 reset: picture after Undo vs edited meanAbsDiff=$dUndo")
            assertTrue("after Undo the viewport does not show the edited picture (mean difference $dUndo)", dUndo < 2.0)

            for (s in listOf(before, editedPixels, afterReset, afterUndo)) s.pixels.recycle()
        }
    }

    private companion object {
        const val SIDE = 96
    }
}
