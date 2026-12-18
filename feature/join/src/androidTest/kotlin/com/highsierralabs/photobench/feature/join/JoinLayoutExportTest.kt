package com.highsierralabs.photobench.feature.join

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.BackgroundPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-1, JN-3, JN-4 (1 of 3, with T04's JoinSourceTest). Four colour cards of unlike shapes. Through the UI: the chooser shows
 * exactly layoutsFor(4); 2x2, fit, gap 40, a background, border on; Next; the received doc exported: each card's colour at
 * its rectangle's centre, the background in the gap, the letterbox and the border, the canvas size against layout().
 * Planted fault: the gap slider's value is ignored (gap always 0).
 */
@RunWith(AndroidJUnit4::class)
class JoinLayoutExportTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test
    fun coloredCardsExportInTheirRectangles() {
        JoinHost(rule, mapOf("pb.kind" to "colour", "pb.count" to "4")).use { host ->
            host.ready()
            // The chooser offers exactly layoutsFor(4).
            val all = listOf(JoinGrid(1, 2), JoinGrid(2, 1), JoinGrid(1, 3), JoinGrid(3, 1), JoinGrid(2, 2), JoinGrid(1, 4), JoinGrid(4, 1), JoinGrid(2, 3), JoinGrid(3, 2), JoinGrid(3, 3))
            for (g in all) {
                val shown = rule.onAllNodesWithTagCount(JoinTags.layout(g)) > 0
                assertEquals("layout $g on the chooser", g in layoutsFor(4), shown)
            }
            rule.onNodeWithTag(JoinTags.layout(JoinGrid(2, 2))).performScrollTo().performClick()
            rule.onNodeWithTag(JoinTags.mode(GridMode.FIT)).performScrollTo().performClick()
            rule.onNodeWithTag(JoinTags.GAP).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
            rule.waitForIdle()
            val bg = BackgroundPalette[2]
            rule.onNodeWithTag(JoinTags.BACKGROUND + "2").performScrollTo().performClick()
            rule.onNodeWithTag(JoinTags.BORDER).performScrollTo().performClick()
            rule.onNodeWithTag(JoinTags.NEXT).performClick()
            rule.waitForIdle()
            val doc = JoinHostProbe.nextDoc
            assertNotNull("Next delivered no doc", doc)
            doc!!
            assertEquals(JoinGrid(2, 2), doc.grid)
            assertEquals(GridMode.FIT, doc.mode)
            assertEquals("the gap set on the slider", 40, doc.gap)
            assertEquals(bg, doc.background)
            assertTrue("border on", doc.border)
            val l = layout(doc)
            val b = host.export(doc)
            assertEquals("canvas size", l.canvas, IntSize(b.width, b.height))
            for (p in l.cells) {
                val c = centreOf(p.dst)
                assertColour("card ${p.index} at its centre", PixelProbe.colourAt(b, c.x.toInt(), c.y.toInt()), HostPictures.COLOURS[p.index])
            }
            val s0 = l.cells[0].slot
            val s1 = l.cells[1].slot
            val s2 = l.cells[2].slot
            assertEquals("the gap between columns", 40, s1.left - s0.right)
            assertEquals("the gap between rows", 40, s2.top - s0.bottom)
            assertColour("gap between columns", PixelProbe.colourAt(b, s0.right + 20, (s0.top + s0.bottom) / 2), bg)
            assertColour("gap between rows", PixelProbe.colourAt(b, (s0.left + s0.right) / 2, s0.bottom + 20), bg)
            assertEquals("border of gap width", 40, s0.left)
            assertColour("border", PixelProbe.colourAt(b, 20, 20), bg)
            assertColour("border at the far corner", PixelProbe.colourAt(b, b.width - 20, b.height - 20), bg)
            // Fit: a picture of another aspect than its slot is letterboxed on the background.
            val boxed = l.cells.first { it.dst != it.slot }
            val gapPx = if (boxed.dst.top > boxed.slot.top) (boxed.slot.left + boxed.slot.right) / 2 to boxed.slot.top + 2 else boxed.slot.left + 2 to (boxed.slot.top + boxed.slot.bottom) / 2
            assertColour("letterbox of card ${boxed.index}", PixelProbe.colourAt(b, gapPx.first, gapPx.second), bg)
            b.recycle()
            TestReport.line("JN-1/3/4: chooser = layoutsFor(4); 2x2 fit, gap 40, border, background ${"%08x".format(bg)}: ${l.canvas} exported, every colour in its rectangle")
        }
    }
}

private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String): Int =
    onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
