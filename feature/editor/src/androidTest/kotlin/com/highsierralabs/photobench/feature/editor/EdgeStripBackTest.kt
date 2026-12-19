package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * The stranger's pass on 1.2.0, report 1.1: a picture that fills the width in portrait puts its left crop edge in the
 * system's Back-gesture zone. A finger on that edge, level with it but away from its handles (between the corner and the
 * middle), dragged right, was taken by Back: Crop & turn closed, nothing cropped. Here: the same drag (a shell `input
 * swipe`, as a person's finger reaches the system) must leave the tool open and move the left edge with the finger.
 */
@RunWith(AndroidJUnit4::class)
class EdgeStripBackTest {
    @Test
    fun leftEdgeAwayFromItsHandlesIsNotTakenByBack() {
        EditorRig("pb.tool" to "geometry", "pb.size" to "3000x2000").use { rig ->
            rig.settle(800)
            val box = rig.boxOnScreen()
            val density = rig.instr.targetContext.resources.displayMetrics.density
            // Between the top-left corner's target (24 dp below the top) and the middle of the edge, nearer the corner.
            val y = box.top + 24 * density + (box.centerY - box.top - 24 * density) * 0.35
            val x = box.left + 1.0
            val h0 = rig.historySize()
            val before = rig.committed().geometry.crop
            TestReport.line(String.format(Locale.ROOT, "T05 edge strip: box %s, swipe from (%.0f, %.0f) to (%.0f, %.0f)", box, x, y, x + 300, y))
            rig.instr.uiAutomation.executeShellCommand(String.format(Locale.ROOT, "input swipe %d %d %d %d 600", x.toInt(), y.toInt(), (x + 300).toInt(), y.toInt())).close()
            rig.settle(1500)
            val tool = rig.main { it.toolId }
            val after = rig.committed().geometry.crop
            TestReport.line("T05 edge strip: tool=$tool history ${h0} -> ${rig.historySize()}, crop.left ${before.left} -> ${after.left}")
            assertEquals("the Back gesture took the drag: Crop & turn closed", GeometryTool.ID, tool)
            assertEquals("the drag did not commit one crop", h0 + 1, rig.historySize())
            val m = rig.frameToScreen()
            val edgeOnScreen = m.mapX(after.left, 0.0)
            assertTrue("the left edge did not follow the finger (now at x $edgeOnScreen)", edgeOnScreen > x + 200)
            Vec2(0.0, 0.0)
        }
    }
}
