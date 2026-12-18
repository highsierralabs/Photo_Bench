package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.ui.MultiTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ED-2 (2 of 3): in the geometry tool, a pinch whose first finger lands on the crop box zooms and adds no history entry; at
 * that zoom a handle drag adds exactly one; a handle drag cut off by a second finger adds none and leaves the box where it
 * was; one finger outside the box pans. Planted fault: the overlay's onCancel commits the proposal instead of dropping it.
 */
@RunWith(AndroidJUnit4::class)
class GestureArbitrationTest {
    @Test
    fun pinchHandleAndCancelCoexist() {
        EditorRig("pb.tool" to "geometry", "pb.scene" to "cropped").use { rig ->
            val h0 = rig.historySize()
            val tl0 = rig.handle(CropHandle.TOP_LEFT)

            // A pinch whose first finger lands inside the box, by its top-left corner.
            val centre = tl0 + Vec2(100.0, 40.0)
            InputInjector.pinch(centre, 120.0, 264.0, 600)
            rig.settle()
            val zoom = rig.main { it.viewport.zoom }
            TestReport.line("T05 arbitration pinch: zoom=$zoom history=${rig.historySize()} (was $h0)")
            assertTrue("the pinch over the box did not zoom (zoom $zoom)", zoom > 2f)
            assertEquals("the pinch over the box added a history entry", h0, rig.historySize())
            assertNull("the pinch left a proposal", rig.proposal())

            // At that zoom, a handle drag commits exactly one entry, and the corner ends under the finger.
            val tl = rig.handle(CropHandle.TOP_LEFT)
            val target = tl + Vec2(150.0, 100.0)
            rig.drag(tl, target, 500)
            val tl2 = rig.handle(CropHandle.TOP_LEFT)
            TestReport.line("T05 arbitration handle at zoom: from=$tl to=$tl2 target=$target history=${rig.historySize()}")
            assertEquals("a handle drag at zoom did not add one entry", h0 + 1, rig.historySize())
            assertEquals(target.x, tl2.x, 4.0)
            assertEquals(target.y, tl2.y, 4.0)
            val committed = rig.committed()

            // A handle drag cut off by a second finger: nothing committed, the box back where it was.
            val a = tl2
            MultiTouch.dragThenSecondFinger(a, a + Vec2(120.0, 90.0), a + Vec2(420.0, 380.0), a + Vec2(140.0, 100.0), a + Vec2(470.0, 420.0), 300, 300)
            rig.settle()
            TestReport.line("T05 arbitration cut-off drag: history=${rig.historySize()} proposal=${rig.proposal() != null}")
            assertEquals("a drag cut off by a second finger added an entry", h0 + 1, rig.historySize())
            assertNull("a drag cut off by a second finger left a proposal", rig.proposal())
            assertEquals(committed, rig.committed())
            // The box's left edge on screen, where the committed crop maps now: the white box line is drawn there.
            val box = rig.boxOnScreen()
            val shot = Screen.capture()
            try {
                val y = ((maxOf(box.top, rig.main { it.viewportInWindow.top.toDouble() }) + minOf(box.bottom, rig.main { it.viewportInWindow.bottom.toDouble() })) / 2).roundToInt()
                val x = box.left.roundToInt()
                var white = false
                for (dx in -3..3) if (PixelProbe.matches(PixelProbe.colourAt(shot, x + dx, y), 0xFFFFFFFF.toInt(), 30)) white = true
                assertTrue("no box line at the committed crop's left edge ($x, $y)", white)
            } finally {
                shot.recycle()
            }

            // One finger outside the box pans while zoomed, and commits nothing.
            val before = rig.frameToScreen()
            val v = rig.main { it.viewportInWindow }
            val box2 = rig.boxOnScreen()
            val candidates = listOf(0.5 to 0.08, 0.5 to 0.92, 0.25 to 0.08, 0.75 to 0.92, 0.2 to 0.5, 0.8 to 0.5)
                .map { (fx, fy) -> Vec2(v.left + v.width * fx, v.top + v.height * fy) }
            val outside = candidates.firstOrNull { CropHitTest.hit(it, box2, 140.0) == null }
                ?: throw AssertionError("no point of the viewport is outside the box $box2")
            rig.drag(outside, outside + Vec2(-160.0, 120.0), 500)
            val after = rig.frameToScreen()
            TestReport.line("T05 arbitration pan: tx ${before.tx} -> ${after.tx}, ty ${before.ty} -> ${after.ty}")
            assertTrue("one finger outside the box did not pan", abs(after.tx - before.tx) > 40 || abs(after.ty - before.ty) > 40)
            assertEquals("the pan added an entry", h0 + 1, rig.historySize())

            // recreate() (a configuration change) keeps the tool, the history, a pending proposal and the zoom.
            val pending = rig.main { vm ->
                val d = vm.committed
                d.copy(geometry = d.geometry.copy(crop = d.geometry.crop.translate(-10.0, 0.0))).also { vm.host.propose(it) }
            }
            val zoomBefore = rig.main { it.viewport.zoom }
            val historyBefore = rig.main { it.session.history }
            rig.scenario.recreate()
            rig.waitReady()
            TestReport.line("T05 recreate: tool=${rig.main { it.toolId }} zoom $zoomBefore -> ${rig.main { it.viewport.zoom }} proposal kept=${rig.proposal() == pending}")
            assertEquals("geometry", rig.main { it.toolId })
            assertEquals(historyBefore, rig.main { it.session.history })
            assertEquals("the pending proposal did not survive recreate()", pending, rig.proposal())
            assertEquals(zoomBefore, rig.main { it.viewport.zoom }, 0.01f)
        }
    }
}
