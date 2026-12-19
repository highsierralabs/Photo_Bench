package com.highsierralabs.photobench.feature.join

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.ui.MultiTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-6 (2 of 2) on the ruled scene: a row of two 600 x 400 cards, each with a 40 px band of its own colour along every
 * edge (left: grey with red bands; right: blue-grey with yellow bands). Read from the exported file.
 */
@RunWith(AndroidJUnit4::class)
class JoinTrimTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val red = HostPictures.RULE_COLOURS[0]
    private val yellow = HostPictures.RULE_COLOURS[1]
    private val leftFill = TestPictures.MID_GREY
    private val rightFill = 0xFF4060A0.toInt()

    private fun at(b: Bitmap, x: Int, y: Int) = PixelProbe.colourAt(b, x.coerceIn(0, b.width - 1), y.coerceIn(0, b.height - 1))

    /** The band colour 5 px inside each named edge of r (the middle of the edge), or the fill when the band is gone. */
    private fun edgeColours(b: Bitmap, r: IntRect): Map<Edge, Int> {
        val cx = (r.left + r.right) / 2
        val cy = (r.top + r.bottom) / 2
        return mapOf(
            Edge.LEFT to at(b, r.left + 5, cy), Edge.RIGHT to at(b, r.right - 6, cy),
            Edge.TOP to at(b, cx, r.top + 5), Edge.BOTTOM to at(b, cx, r.bottom - 6),
        )
    }

    private fun canvasDelta(host: JoinHost, canvasPx: Double): Double = canvasPx * host.onMain { host.vm.lastContentToScreen.sx }

    /**
     * Drags the left card's handle on the seam inward by more than its band; the export loses that band only and the canvas
     * narrows by the trim. Then a second drag cut off by a second finger leaves the committed trim. Planted fault: the handle
     * trims the right card instead of the left.
     */
    @Test
    fun seamHandleTrimsFacingEdgeOnly() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            val vm = host.ready()
            val before = host.layoutNow()
            val h = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val d = canvasDelta(host, 90.0)
            Touch.drag(h, Vec2(h.x - d, h.y), 700)
            host.settle()
            // v1.2 (JN-9): the lift leaves the cut pending; the checkmark applies it and the layout closes up.
            host.applyCut()
            val doc: JoinDoc = host.onMain { vm.committed }
            val t0 = doc.cells[0].trim
            assertTrue("the left card's right edge is trimmed by more than its 40 px band: $t0", t0.right > 50)
            assertEquals("nothing else of the left card", Trim(0, 0, t0.right, 0), t0)
            assertEquals("the right card is untouched", Trim(), doc.cells[1].trim)
            val l = layout(doc)
            assertEquals("the canvas narrowed by the trim (no gap opened)", before.canvas.width - t0.right, l.canvas.width)
            assertEquals("the right card starts where the left ends", l.cells[0].dst.right, l.cells[1].dst.left)
            val b = host.export(doc)
            val left = edgeColours(b, l.cells[0].dst)
            val right = edgeColours(b, l.cells[1].dst)
            assertColour("left card, right edge: band gone", left.getValue(Edge.RIGHT), leftFill)
            for (e in listOf(Edge.LEFT, Edge.TOP, Edge.BOTTOM)) assertColour("left card, $e band kept", left.getValue(e), red)
            for (e in Edge.values()) assertColour("right card, $e band kept", right.getValue(e), yellow)
            b.recycle()
            // A second drag, then a second finger mid-drag: the trim reverts to the committed value.
            val h2 = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val mid = Vec2(h2.x - canvasDelta(host, 60.0), h2.y)
            // The second finger inside the viewport (v1.3: the viewport lost its top and right strips to the cut's buttons, and
            // 360 px under the handle can now be below it): under the handle when there is room, else above it.
            val vb = host.bounds(JoinTags.VIEWPORT)
            val dy = if (h2.y + 380 < vb.bottom) 1.0 else -1.0
            val fit = host.onMain { vm.lastContentToScreen.sx }
            MultiTouch.dragThenSecondFinger(h2, mid, Vec2(h2.x + 200, h2.y + dy * 300), Vec2(mid.x - 40, mid.y), Vec2(h2.x + 260, h2.y + dy * 360), 400, 300)
            host.settle()
            assertTrue("the second finger pinched the view in: $fit -> ${host.onMain { vm.lastContentToScreen.sx }}", host.onMain { vm.lastContentToScreen.sx } > fit * 1.05)
            assertEquals("the second finger left the committed trim", doc, host.onMain { vm.committed })
            assertNull("no proposal left", host.onMain { vm.proposal })
            assertNull("no cut left (JN-9: a cancelled first drag leaves none)", host.onMain { vm.cut })
            assertNull("no drag left", host.onMain { vm.cutDrag })
            // The second finger pinched: zoomed in now. A cut accepted while zoomed keeps the zoom across its commit.
            val zoomed = host.onMain { vm.lastContentToScreen.sx }
            val h3 = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val vpb = host.bounds(JoinTags.VIEWPORT)
            assertTrue("the seam handle at $h3 is in the viewport $vpb after the pinch", h3.x > vpb.left && h3.x < vpb.right && h3.y > vpb.top && h3.y < vpb.bottom)
            // 40 canvas px: past the touch slop at the v1.3 fit, which is smaller by the reserved strips (20 px was under it).
            Touch.drag(h3, Vec2(h3.x - canvasDelta(host, 40.0), h3.y), 500)
            host.settle()
            host.applyCut()
            val t3 = host.onMain { vm.committed }.cells[0].trim.right
            assertTrue("the zoomed trim went in: ${t0.right} -> $t3", t3 > t0.right)
            val after = host.onMain { vm.lastContentToScreen.sx }
            assertEquals("screen px per canvas px kept across the commit", zoomed, after, zoomed * 0.03)
            TestReport.line("JN-6: the seam handle trimmed the left card's right edge by ${t0.right} px; only that band left the export; canvas ${before.canvas.width} -> ${l.canvas.width}; a second finger reverted the next drag")
        }
    }

    /** Selects the left card and drags each of its four crop handles inward. Planted fault: the bottom handle writes the top trim. */
    @Test
    fun cellFourEdgeCrop() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            val vm = host.ready()
            Touch.tap(host.cellCentre(0))
            host.settle()
            assertEquals(0, host.onMain { vm.selectedIndex })
            for (e in Edge.values()) {
                val h = host.handle(HandleKind.CROP, 0, e)
                val d = canvasDelta(host, 70.0)
                val to = when (e) {
                    Edge.LEFT -> Vec2(h.x + d, h.y)
                    Edge.RIGHT -> Vec2(h.x - d, h.y)
                    Edge.TOP -> Vec2(h.x, h.y + d)
                    Edge.BOTTOM -> Vec2(h.x, h.y - d)
                }
                Touch.drag(h, to, 600)
                host.settle()
                host.applyCut()
            }
            val doc: JoinDoc = host.onMain { vm.committed }
            val t = doc.cells[0].trim
            for (e in Edge.values()) assertTrue("the $e crop trimmed more than the 40 px band: $t", t.of(e) > 45)
            assertEquals(Trim(), doc.cells[1].trim)
            val l = layout(doc)
            val b = host.export(doc)
            val left = edgeColours(b, l.cells[0].dst)
            for (e in Edge.values()) {
                assertColour("left card, $e band cropped away", left.getValue(e), leftFill)
                assertFalse("left card, $e: no red", PixelProbe.matches(left.getValue(e), red, 10))
            }
            val right = edgeColours(b, l.cells[1].dst)
            for (e in Edge.values()) assertColour("right card, $e band kept", right.getValue(e), yellow)
            assertColour("right card's middle", at(b, centreOf(l.cells[1].dst).x.toInt(), centreOf(l.cells[1].dst).y.toInt()), rightFill)
            b.recycle()
            TestReport.line("JN-6: four crop handles trimmed the left card to $t; its four bands are gone from the export, the right card is unchanged")
        }
    }
}
