package com.highsierralabs.photobench.feature.join

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-8 and ED-9 on the join screen (v1.1). The end cases use the ruled scene: a row of two 600 x 400 cards, each with a
 * 40 px band of its own colour along every edge (left: grey with red bands; right: blue-grey with yellow bands), read from
 * the exported file. Planted faults: an end handle trims the opposite edge of its picture (both end cases); Reset replaces
 * the present value instead of adding a step (resetThenUndo).
 */
@RunWith(AndroidJUnit4::class)
class JoinEndHandleTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val red = HostPictures.RULE_COLOURS[0]
    private val yellow = HostPictures.RULE_COLOURS[1]
    private val leftFill = TestPictures.MID_GREY
    private val rightFill = 0xFF4060A0.toInt()

    private fun at(b: Bitmap, x: Int, y: Int) = PixelProbe.colourAt(b, x.coerceIn(0, b.width - 1), y.coerceIn(0, b.height - 1))

    /** The colour 5 px inside the middle of each edge of r. */
    private fun edgeColours(b: Bitmap, r: IntRect): Map<Edge, Int> {
        val cx = (r.left + r.right) / 2
        val cy = (r.top + r.bottom) / 2
        return mapOf(
            Edge.LEFT to at(b, r.left + 5, cy), Edge.RIGHT to at(b, r.right - 6, cy),
            Edge.TOP to at(b, cx, r.top + 5), Edge.BOTTOM to at(b, cx, r.bottom - 6),
        )
    }

    private fun canvasDelta(host: JoinHost, canvasPx: Double): Double = canvasPx * host.onMain { host.vm.lastContentToScreen.sx }

    /** Drags the end handle of [cell]'s [edge] inward by 90 canvas px, with no cell selected; returns the committed doc. */
    private fun dragEnd(host: JoinHost, cell: Int, edge: Edge): JoinDoc {
        assertEquals("no cell selected first", null, host.onMain { host.vm.selectedIndex })
        val h = host.handle(HandleKind.END, cell, edge)
        val d = canvasDelta(host, 90.0)
        val to = when (edge) {
            Edge.LEFT -> Vec2(h.x + d, h.y)
            Edge.RIGHT -> Vec2(h.x - d, h.y)
            Edge.TOP -> Vec2(h.x, h.y + d)
            Edge.BOTTOM -> Vec2(h.x, h.y - d)
        }
        Touch.drag(h, to, 700)
        host.settle()
        // v1.2 (JN-9): the lift leaves the cut pending; the checkmark applies it and the layout closes up.
        host.applyCut()
        return host.onMain { host.vm.committed }
    }

    /** Checks the export: only [edge]'s band of the right-hand (or lower) card is gone, every other band is kept. */
    private fun assertOnlyThatBandGone(host: JoinHost, doc: JoinDoc, edge: Edge) {
        val l = layout(doc)
        val b = host.export(doc)
        try {
            assertEquals("the export is the layout's size", l.canvas.width, b.width)
            assertEquals(l.canvas.height, b.height)
            val first = edgeColours(b, l.cells[0].dst)
            val second = edgeColours(b, l.cells[1].dst)
            for (e in Edge.values()) assertColour("first card, $e band kept", first.getValue(e), red)
            assertColour("second card, $edge band trimmed away", second.getValue(edge), rightFill)
            for (e in Edge.values().filter { it != edge }) assertColour("second card, $e band kept", second.getValue(e), yellow)
            assertColour("first card's middle", at(b, centreOf(l.cells[0].dst).x.toInt(), centreOf(l.cells[0].dst).y.toInt()), leftFill)
        } finally {
            b.recycle()
        }
    }

    /** A row: the right end handle of the last picture trims its right edge only; the canvas narrows by the trim. */
    @Test
    fun rowRightEndTrimsOnlyThatEdge() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            host.ready()
            val before = host.layoutNow()
            val doc = dragEnd(host, 1, Edge.RIGHT)
            val t = doc.cells[1].trim
            assertTrue("the right card's right edge is trimmed by more than its 40 px band: $t", t.right > 50)
            assertEquals("nothing else of the right card", Trim(right = t.right), t)
            assertEquals("the left card is untouched", Trim(), doc.cells[0].trim)
            val l = layout(doc)
            assertEquals("the canvas narrowed by the trim", before.canvas.width - t.right, l.canvas.width)
            assertEquals("the pictures still touch", l.cells[0].dst.right, l.cells[1].dst.left)
            assertOnlyThatBandGone(host, doc, Edge.RIGHT)
            TestReport.line("JN-8: the row's right end handle trimmed the last card's right edge by ${t.right} px; only that band left the export; canvas ${before.canvas.width} -> ${l.canvas.width}")
        }
    }

    /** A column (chosen on screen): the bottom end handle of the last picture trims its bottom edge only. */
    @Test
    fun columnBottomEndTrimsOnlyThatEdge() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            host.ready()
            rule.onNodeWithTag(JoinTags.layout(JoinGrid(2, 1))).performClick()
            host.waitFor("a column") { host.vm.committed.grid == JoinGrid(2, 1) }
            host.settle(600)
            val before = host.layoutNow()
            val doc = dragEnd(host, 1, Edge.BOTTOM)
            val t = doc.cells[1].trim
            assertTrue("the lower card's bottom edge is trimmed by more than its 40 px band: $t", t.bottom > 50)
            assertEquals("nothing else of the lower card", Trim(bottom = t.bottom), t)
            assertEquals("the upper card is untouched", Trim(), doc.cells[0].trim)
            val l = layout(doc)
            assertEquals("the canvas shortened by the trim", before.canvas.height - t.bottom, l.canvas.height)
            assertEquals("the pictures still touch", l.cells[0].dst.bottom, l.cells[1].dst.top)
            assertOnlyThatBandGone(host, doc, Edge.BOTTOM)
            TestReport.line("JN-8: the column's bottom end handle trimmed the last card's bottom edge by ${t.bottom} px; only that band left the export; canvas ${before.canvas.height} -> ${l.canvas.height}")
        }
    }

    /** Edits (an end trim, a swap, a remove), then Reset gives the first join, as one step; Undo gives the edited join back. */
    @Test
    fun resetThenUndo() {
        val c = HostPictures.COLOURS
        JoinHost(rule, mapOf("pb.kind" to "colour", "pb.count" to "4")).use { host ->
            val vm = host.ready()
            val first = host.onMain { vm.committed }
            rule.onNodeWithTag(JoinTags.RESET_ALL).assertIsNotEnabled()
            // A trim at the 2x2's outer left end of card 1, then tap card 2, Swap, tap card 4, then Remove card 1.
            dragEnd(host, 0, Edge.LEFT)
            Touch.tap(host.cellCentre(1))
            host.settle()
            rule.onNodeWithTag(JoinTags.SWAP).performClick()
            rule.waitForIdle()
            Touch.tap(host.cellCentre(3))
            host.settle()
            Touch.tap(host.cellCentre(0))
            host.settle()
            rule.onNodeWithTag(JoinTags.REMOVE).performClick()
            host.waitFor("three pictures") { vm.committed.cells.size == 3 }
            host.settle(4500)
            val edited = host.onMain { vm.committed }
            assertNotEquals(first, edited)
            assertTrue("the trim went in", host.onMain { vm.historyState.past.any { d -> d.cells.any { it.trim.left > 0 } } })
            expectOrder(host, "edited", listOf(c[3], c[2], c[1]))
            val steps = host.onMain { vm.historyState.past.size }
            rule.onNodeWithTag(JoinTags.RESET_ALL).assertIsEnabled().performClick()
            host.waitFor("the reset's previews") { vm.committed == first && first.cells.all { it.source.key in vm.previews } }
            assertEquals("one step", steps + 1, host.onMain { vm.historyState.past.size })
            expectOrder(host, "after Reset", listOf(c[0], c[1], c[2], c[3]))
            rule.onNodeWithTag(JoinTags.RESET_ALL).assertIsNotEnabled()
            rule.onNodeWithTag(JoinTags.UNDO).performClick()
            host.waitFor("the edited join") { vm.committed == edited }
            expectOrder(host, "after Undo", listOf(c[3], c[2], c[1]))
            TestReport.line("JN/ED-9: after a trim, a swap and a remove, Reset showed the four cards in their first order (one step); Undo showed the edited three")
        }
    }

    private fun expectOrder(host: JoinHost, what: String, colours: List<Int>) {
        host.settle()
        val shot = host.viewport(rule)
        val l = host.layoutNow()
        assertEquals("$what: the number of pictures", colours.size, l.cells.size)
        for (p in l.cells) assertColour("$what: place ${p.index}", host.colourOnScreen(shot, centreOf(p.dst)), colours[p.index])
    }
}
