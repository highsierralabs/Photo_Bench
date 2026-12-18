package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Review round 1, number 10 (plans/T05-editor.md M9): the resize panel's "Resized to w x h px" belongs to the document Apply
 * made. With the tool open, Reset, Undo, Redo or any other commit changes the document, and the line must go (the panel then
 * shows what the form says for the document it now has), not stay over the wrong dimensions. Planted fault: the old
 * behaviour, a remembered size cleared only by typing and by the tool's own Reset.
 */
@RunWith(AndroidJUnit4::class)
class ResizeAppliedLineTest {
    @Test
    fun theResizedLineGoesWhenTheDocumentChangesUnderIt() {
        EditorRig("pb.tool" to "resize", "pb.size" to "1200x800").use { rig ->
            fun line(): String = rig.find("pb.resize.result").text
            fun typePercent(p: String) {
                rig.find("pb.resize.percent").text = p
                rig.settle(250)
            }

            typePercent("50")
            rig.click("pb.resize.apply")
            assertEquals("Apply did not say what it did", "Resized to 600 x 400 px", line())

            // The top bar's Reset keeps the tool open (ED-9): the document is 1200 x 800 again.
            rig.click(EditorTags.RESET)
            assertEquals(1.0, rig.committed().scaleX, 0.0)
            TestReport.line("T05 applied line after Reset: '${line()}'")
            assertEquals("after Reset", "Result: 1,200 x 800 px", line())

            // Undo brings the 50% document back: the form says what the document is, the line does not claim an Apply.
            rig.click(EditorTags.UNDO)
            assertEquals(0.5, rig.committed().scaleX, 0.0)
            assertEquals("after Undo of the Reset", "Result: 600 x 400 px", line())

            // Apply again, then Undo (1200 x 800) and Redo (the very document Apply made): neither brings the line back.
            rig.click(EditorTags.RESET)
            typePercent("25")
            rig.click("pb.resize.apply")
            assertEquals("Resized to 300 x 200 px", line())
            rig.click(EditorTags.UNDO)
            assertEquals("after Undo of the Apply", "Result: 1,200 x 800 px", line())
            rig.click(EditorTags.REDO)
            assertEquals(0.25, rig.committed().scaleX, 0.0)
            assertEquals("after Redo of the Apply", "Result: 300 x 200 px", line())

            // A commit from outside the panel: a flip, with the size unchanged, still ends the claim.
            typePercent("50")
            rig.click("pb.resize.apply")
            assertEquals("Resized to 600 x 400 px", line())
            rig.main { vm ->
                val d = vm.committed
                vm.host.commit(d.copy(geometry = GeometryOps.flip(d.geometry, d.sourceSize, true)))
            }
            rig.settle()
            assertTrue("a flip was not committed", rig.committed().geometry.flip)
            val after = line()
            TestReport.line("T05 applied line after another commit: '$after'")
            assertFalse("the Apply line stayed after another commit: '$after'", after.startsWith("Resized"))
            assertTrue("the result line is gone: '$after'", after.startsWith("Result: "))
        }
    }
}
