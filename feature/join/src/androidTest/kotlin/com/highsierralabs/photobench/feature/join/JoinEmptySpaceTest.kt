package com.highsierralabs.photobench.feature.join

import android.graphics.Bitmap
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-7 (1 of 1) on the margins scene: three cards in a row with white margins on their seam-facing edges (the middle one's
 * noisy within the tolerance, the right one's noisy beyond it) and a white margin on the outer left edge. The panel's
 * preview shows the hatch over each expected band and not over the outer margin or the too-noisy one; Apply to all removes
 * the inner margins to the pixel and keeps the outer one; undo brings them back. Planted fault: Apply pushes no history entry.
 */
@RunWith(AndroidJUnit4::class)
class JoinEmptySpaceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val white = 0xFFFFFFFF.toInt()
    private val m = HostPictures.MARGINS

    /** Hatch pixels inside a source-px strip of cell i, on the viewport as drawn. */
    private fun hatchIn(host: JoinHost, shot: Bitmap, doc: JoinDoc, i: Int, strip: RectD): Int {
        val p = layout(doc).cells.first { it.index == i }
        val sx = p.dst.width / p.src.width
        val sy = p.dst.height / p.src.height
        val a = host.toViewport(Vec2(p.dst.left + (strip.left - p.src.left) * sx, p.dst.top + (strip.top - p.src.top) * sy))
        val b = host.toViewport(Vec2(p.dst.left + (strip.right - p.src.left) * sx, p.dst.top + (strip.bottom - p.src.top) * sy))
        val r = IntRect(a.x.toInt() + 1, a.y.toInt() + 1, b.x.toInt() - 1, b.y.toInt() - 1)
        return PixelProbe.countOf(shot, JoinColours.HATCH, 40, r)
    }

    private fun strip(doc: JoinDoc, i: Int, edge: Edge, px: Int): RectD {
        val s = doc.cells[i].source.size
        return when (edge) {
            Edge.LEFT -> RectD(0.0, 0.0, px.toDouble(), s.height.toDouble())
            Edge.RIGHT -> RectD(s.width - px.toDouble(), 0.0, s.width.toDouble(), s.height.toDouble())
            else -> error("rows only")
        }
    }

    @Test
    fun previewApplyUndo() {
        JoinHost(rule, mapOf("pb.scene" to "margins")).use { host ->
            val vm = host.ready()
            val start: JoinDoc = host.onMain { vm.committed }
            rule.onNodeWithTag(JoinTags.TRIM).performScrollTo().performClick()
            host.waitFor("detection") { vm.panel?.loading == false }
            // J-5: in a person's words (three margins on two joins).
            rule.onNodeWithTag(JoinTags.TRIM_SUMMARY).assertTextEquals("Blank margins found at 2 joins.")
            val shot = host.viewport(rule)
            for ((i, e, px) in listOf(Triple(0, Edge.RIGHT, m[0].right), Triple(1, Edge.LEFT, m[1].left), Triple(1, Edge.RIGHT, m[1].right))) {
                val n = hatchIn(host, shot, start, i, strip(start, i, e, px))
                assertTrue("the hatch over cell $i's $e margin: $n px", n > 20)
            }
            assertEquals("no hatch over the outer margin", 0, hatchIn(host, shot, start, 0, strip(start, 0, Edge.LEFT, m[0].left)))
            assertEquals("no hatch over the too-noisy margin", 0, hatchIn(host, shot, start, 2, strip(start, 2, Edge.LEFT, m[2].left)))
            shot.recycle()
            rule.onNodeWithTag(JoinTags.TRIM_ALL).performClick()
            host.waitFor("the bands applied") { vm.panel == null && vm.committed != start }
            val applied: JoinDoc = host.onMain { vm.committed }
            assertEquals("cell 1: its right margin, to the pixel; the outer one kept", Trim(0, 0, m[0].right, 0), applied.cells[0].trim)
            assertEquals("cell 2: both noisy margins within the tolerance", Trim(m[1].left, 0, m[1].right, 0), applied.cells[1].trim)
            assertEquals("cell 3: the noisy margin beyond the tolerance kept", Trim(), applied.cells[2].trim)
            val la = layout(applied)
            val b = host.export(applied)
            val cy = b.height / 2
            assertColour("the outer margin is kept", PixelProbe.colourAt(b, 3, cy), white)
            assertColour("card 1 runs to the seam", PixelProbe.colourAt(b, la.cells[0].dst.right - 1, cy), HostPictures.COLOURS[0])
            assertColour("card 2 starts at the seam", PixelProbe.colourAt(b, la.cells[1].dst.left, cy), HostPictures.COLOURS[1])
            assertColour("card 2 runs to the next seam", PixelProbe.colourAt(b, la.cells[1].dst.right - 1, cy), HostPictures.COLOURS[1])
            assertFalse("card 3's noisy margin is still there", PixelProbe.matches(PixelProbe.colourAt(b, la.cells[2].dst.left + 2, cy), HostPictures.COLOURS[2], 60))
            b.recycle()
            rule.onNodeWithTag(JoinTags.UNDO).performClick()
            host.settle()
            val undone: JoinDoc = host.onMain { vm.committed }
            assertEquals("undo restores the doc before Apply", start, undone)
            val lu = layout(undone)
            val u = host.export(undone)
            assertColour("the margin is back at the first seam", PixelProbe.colourAt(u, lu.cells[0].dst.right - 3, cy * u.height / b.height), white)
            u.recycle()
            TestReport.line("JN-7: blank margins found at 2 joins (3 bands); Apply to all trimmed ${applied.cells.map { it.trim }}; the outer and the too-noisy margins kept; undo restored them")
        }
    }
}
