package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-6 (1 of 1): through the UI on a 1200 x 800 card, a crop drag, a preset, a turn, a flip, a straighten drag, a nudge and a
 * resize each add exactly one history entry; export E; Undo to the start gives the start document and the plain card's
 * pixels; Redo to the end gives the end document and E pixel for pixel. Planted fault: a commit pushed on every proposal frame.
 */
@RunWith(AndroidJUnit4::class)
class UndoRedoSessionTest {
    @Test
    fun undoToStartRedoToEnd() {
        EditorRig("pb.tool" to "geometry", "pb.size" to "1200x800").use { rig ->
            val start = rig.committed()
            var n = rig.historySize()
            fun step(what: String, act: () -> Unit) {
                act()
                val now = rig.historySize()
                TestReport.line("T05 session $what: history $n -> $now")
                assertEquals("$what did not add exactly one entry", n + 1, now)
                n = now
            }
            step("crop drag") { val p = rig.handle(CropHandle.BOTTOM_RIGHT); rig.drag(p, p + Vec2(-160.0, -90.0), 500) }
            step("preset 4:3") { rig.click("pb.geometry.preset.4x3") }
            step("turn") { rig.click("pb.geometry.rotateRight") }
            step("flip") { rig.click("pb.geometry.flipH") }
            step("straighten drag") {
                val d = rig.main { EditorHostProbe.probe.dialInWindow }
                val c = Vec2(d.center.x.toDouble(), d.center.y.toDouble())
                rig.drag(c, c + Vec2(-120.0, 0.0), 600)
            }
            step("nudge") { rig.click("pb.geometry.nudgePlus") }
            rig.click(EditorTags.tool("resize"))
            step("resize 50%") {
                rig.find("pb.resize.percent").text = "50"
                rig.settle(250)
                rig.click("pb.resize.apply")
            }
            val end = rig.committed()
            val e = rig.export(end)

            repeat(n - 1) { rig.click(EditorTags.UNDO) }
            assertEquals("undo did not reach the start", start, rig.committed())
            assertFalse(rig.main { it.session.canUndo })
            val s = rig.export(rig.committed())
            val card = TestPictures.card(1200, 800)
            try {
                val d = PixelProbe.meanAbsDiff(s, card)
                TestReport.line("T05 session start export vs card: meanAbsDiff=$d")
                assertTrue("the start's export is not the plain card (mean difference $d)", d < 0.5)
            } finally {
                s.recycle(); card.recycle()
            }

            repeat(n - 1) { rig.click(EditorTags.REDO) }
            assertEquals("redo did not reach the end", end, rig.committed())
            val e2 = rig.export(rig.committed())
            try {
                assertEquals(e.width, e2.width)
                assertEquals(e.height, e2.height)
                assertTrue("the end's export differs after undo and redo", e.sameAs(e2))
            } finally {
                e.recycle(); e2.recycle()
            }
        }
    }
}
