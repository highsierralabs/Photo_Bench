package com.highsierralabs.photobench.testing.ui

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The stand-in host T06 relies on (no commitment of its own): with TestCropTool, a drag proposes on every move and commits
 * once on release; a drag cut off by a second finger commits nothing; a tap commits an unchanged document, which adds no
 * history entry; Undo (through its button) restores the initial document; recreate() keeps the history and a pending
 * proposal.
 */
@RunWith(AndroidJUnit4::class)
class ToolTestHostTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val dot = TestPictures.CARD_DOTS[0] // at source (300, 200): inside the 200..1000 x 150..650 crop

    private fun settle() {
        instr.waitForIdleSync()
        Thread.sleep(400)
    }

    private fun dotOnScreen(): Vec2 {
        val b = Screen.capture()
        try {
            return PixelProbe.centroidOf(b, dot, 8) ?: throw AssertionError("the card's first dot is not on the screen")
        } finally {
            b.recycle()
        }
    }

    @Test
    fun proposeCommitCancelUndoAndRecreate() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java).putExtra("pb.theme", "light")
        ActivityScenario.launch<DebugHostActivity>(intent).use { scenario ->
            settle()
            fun <T> onMain(f: (ToolTestHostState) -> T): T {
                var r: T? = null
                scenario.onActivity { r = f(ToolHostProbe.state!!) }
                @Suppress("UNCHECKED_CAST") return r as T
            }
            assertEquals(1, onMain { it.historySize })
            val d0 = dotOnScreen()

            // A drag proposes on every move, the history untouched, and commits once on release.
            TestCropTool.historyWhileDragging = 0
            val start = d0 + Vec2(200.0, 100.0)
            InputInjector.drag(listOf(start, start + Vec2(150.0, 0.0)), 600, 60)
            settle()
            val proposals = onMain { it.proposalCount }
            TestReport.line("T13 tool host drag: proposals=$proposals commits=${onMain { it.commitCount }} history=${onMain { it.historySize }} whileDragging=${TestCropTool.historyWhileDragging}")
            assertTrue("only $proposals proposals during a 36-move drag", proposals >= 10)
            assertEquals("the history grew while the drag proposed", 1, TestCropTool.historyWhileDragging)
            assertEquals(1, onMain { it.commitCount })
            assertEquals(2, onMain { it.historySize })
            assertNull(onMain { it.session.proposal })
            val d1 = dotOnScreen()
            assertEquals("the dot is not where the drag put it (x)", d0.x + 150.0, d1.x, 3.0)
            assertEquals("the dot moved vertically", d0.y, d1.y, 2.0)
            val moved = onMain { it.session.committed }

            // A drag with a second finger commits nothing and leaves no proposal.
            val a = d1 + Vec2(150.0, 150.0)
            MultiTouch.dragThenSecondFinger(a, a + Vec2(-120.0, 0.0), a + Vec2(200.0, 0.0), a + Vec2(-150.0, 0.0), a + Vec2(260.0, 0.0), 300, 300)
            settle()
            assertEquals("a cut-off drag committed", 1, onMain { it.commitCount })
            assertEquals(2, onMain { it.historySize })
            assertNull("a cut-off drag left its proposal", onMain { it.session.proposal })
            assertEquals(moved, onMain { it.session.committed })

            // A tap commits the unchanged document: no history entry.
            val v = onMain { it.viewport.viewportSize }
            val tapAt = d1 + Vec2(60.0, 220.0)
            InputInjector.drag(listOf(tapAt, tapAt), 50, 60)
            settle()
            assertEquals("the tap did not reach the tool", 2, onMain { it.commitCount })
            assertEquals("an unchanged commit added a history entry", 2, onMain { it.historySize })
            assertTrue(v.width > 0)

            // Undo, through its button, restores the initial document.
            val device = UiDevice.getInstance(instr)
            val undo = device.wait(Until.findObject(By.res(ToolTestTags.UNDO)), 2000)
            assertNotNull("no Undo button with the tag ${ToolTestTags.UNDO}", undo)
            undo!!.click()
            settle()
            assertEquals(ToolHostProbe.INITIAL, onMain { it.session.committed })
            assertTrue(onMain { it.session.canRedo })

            // recreate() keeps the history and a pending proposal.
            onMain { it.host.propose(moved) }
            val before = onMain { it.session }
            scenario.recreate()
            settle()
            val after = onMain { it.session }
            assertEquals("the history did not survive recreate()", before.history, after.history)
            assertEquals("the proposal did not survive recreate()", moved, after.proposal)
        }
    }
}
