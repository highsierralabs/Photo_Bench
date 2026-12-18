package com.highsierralabs.photobench.feature.join

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-2 (2 of 2): rearrange by dragging and by tap-to-swap; add, remove and replace in place. Read from the screen as drawn
 * (Compose's captureToImage of the viewport, a colour probe at each cell's centre).
 */
@RunWith(AndroidJUnit4::class)
class JoinArrangeTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val c = HostPictures.COLOURS
    private val extra = HostPictures.EXTRA_COLOURS

    private fun expectOrder(host: JoinHost, what: String, colours: List<Int>) {
        host.settle()
        val shot = host.viewport(rule)
        val l = host.layoutNow()
        assertEquals("$what: the number of pictures", colours.size, l.cells.size)
        for (p in l.cells) assertColour("$what: place ${p.index}", host.colourOnScreen(shot, centreOf(p.dst)), colours[p.index])
    }

    /** Long press and drag card 1 onto card 3; tap card 2, Swap, tap card 4; undo twice. Planted fault: the drop ignores the target and drops at the end. */
    @Test
    fun dragAndTapSwapReorder() {
        JoinHost(rule, mapOf("pb.kind" to "colour", "pb.count" to "4")).use { host ->
            host.ready()
            expectOrder(host, "start", listOf(c[0], c[1], c[2], c[3]))
            Touch.holdThenDrag(host.cellCentre(0), host.cellCentre(2), holdMs = 900, moveMs = 500)
            expectOrder(host, "after the drag of card 1 onto place 3", listOf(c[1], c[2], c[0], c[3]))
            Touch.tap(host.cellCentre(1))
            host.settle()
            rule.onNodeWithTag(JoinTags.SWAP).performClick()
            rule.waitForIdle()
            Touch.tap(host.cellCentre(3))
            expectOrder(host, "after tap, Swap, tap", listOf(c[1], c[3], c[0], c[2]))
            rule.onNodeWithTag(JoinTags.UNDO).performClick()
            expectOrder(host, "one undo", listOf(c[1], c[2], c[0], c[3]))
            rule.onNodeWithTag(JoinTags.UNDO).performClick()
            expectOrder(host, "two undos", listOf(c[0], c[1], c[2], c[3]))
            TestReport.line("JN-2: long-press drag moved card 1 to place 3; tap, Swap, tap exchanged places 2 and 4; two undos restored the order")
        }
    }

    /** Add appends the queued picture; Remove on cell 2 removes it; Replace on cell 1 puts the next in place 1. Planted fault: Replace appends. */
    @Test
    fun addRemoveReplace() {
        JoinHost(rule, mapOf("pb.kind" to "colour", "pb.count" to "4")).use { host ->
            host.ready()
            rule.onNodeWithTag(JoinTags.ADD).performClick()
            host.waitFor("five pictures") { host.vm.committed.cells.size == 5 && host.vm.previews.size == 5 }
            // The layout-change snackbar sits over the picture's bottom for its 4 s.
            host.settle(4500)
            expectOrder(host, "after Add", listOf(c[0], c[1], c[2], c[3], extra[0]))
            Touch.tap(host.cellCentre(1))
            host.settle()
            rule.onNodeWithTag(JoinTags.REMOVE).performClick()
            host.waitFor("four pictures") { host.vm.committed.cells.size == 4 }
            expectOrder(host, "after Remove on cell 2", listOf(c[0], c[2], c[3], extra[0]))
            Touch.tap(host.cellCentre(0))
            host.settle()
            rule.onNodeWithTag(JoinTags.REPLACE).performClick()
            host.waitFor("the replacement's preview") { host.vm.committed.cells[0].source.size.width == 800 && host.vm.previews.size == 4 }
            expectOrder(host, "after Replace on cell 1", listOf(extra[1], c[2], c[3], extra[0]))
            val asked = JoinHostProbe.picker!!.requests
            assertEquals("Add asks for 9 - 4, Replace for 1", listOf(5, 1), asked)
            TestReport.line("JN-2: Add appended (picker asked for 5), Remove took cell 2 out, Replace put the new picture in place 1 (asked for 1)")
        }
    }
}
