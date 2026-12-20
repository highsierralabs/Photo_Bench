package com.highsierralabs.photobench.feature.join

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * JN-9 (v1.2), architecture.md §12.3, on the ruled scene: a row of two 600 x 400 cards, each with a 40 px band of its own
 * colour along every edge (left: grey with red bands; right: blue-grey with yellow bands). One case for the brief's list:
 * the held drag, the X, the checkmark and Undo. Planted fault (§12.3): the checkmark trims the opposite edge.
 */
@RunWith(AndroidJUnit4::class)
class JoinCutTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val red = HostPictures.RULE_COLOURS[0]
    private val yellow = HostPictures.RULE_COLOURS[1]
    private val leftFill = TestPictures.MID_GREY
    private val rightFill = 0xFF4060A0.toInt()

    private fun luma(c: Int) = 0.299 * Argb.red(c) + 0.587 * Argb.green(c) + 0.114 * Argb.blue(c)

    private fun at(b: Bitmap, x: Int, y: Int) = PixelProbe.colourAt(b, x.coerceIn(0, b.width - 1), y.coerceIn(0, b.height - 1))

    /** Each cell's picture on screen (screen px), as the canvas draws it now (the display's drawn layout, through its maps). */
    private fun screenRects(host: JoinHost): List<RectD> = host.onMain {
        val d = host.vm.display
        val m = d.drawnToFrame then host.vm.lastContentToScreen
        val o = host.vm.viewportOrigin
        d.drawn.cells.sortedBy { it.index }.map { m.mapRect(it.dst.toRectD()).let { r -> RectD(r.left + o.x, r.top + o.y, r.right + o.x, r.bottom + o.y) } }
    }

    private fun canvasDelta(host: JoinHost, canvasPx: Double): Double = canvasPx * host.onMain { host.vm.lastContentToScreen.sx }

    @Test
    fun cutThenConfirm() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            val vm = host.ready()
            val doc0 = host.onMain { vm.committed }
            val hist0 = host.onMain { vm.historyState }
            val l0 = host.layoutNow()
            val rects0 = screenRects(host)
            val shot0 = host.viewport(rule)
            val left = l0.cells.first { it.index == 0 }.dst
            val cy = (left.top + left.bottom) / 2.0
            // Inside the part the cut will take (it reaches 120 canvas px in; the band is 40), outside it, the other card.
            val inShade = Vec2(left.right - 75.0, cy)
            val outside = Vec2(left.left + 150.0, cy)
            val other = centreOf(l0.cells.first { it.index == 1 }.dst)
            val before = listOf(inShade, outside, other).map { host.colourOnScreen(shot0, it) }
            // Where the loupe is read (viewport px), found during the held drag.
            var loupeX = 0.0
            var loupeProbeY = 0.0
            var loupeReport = ""

            // 1. A held drag: nothing moves or resizes, the part to cut is shaded.
            val h = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val finger = Touch.down(h)
            var c: PendingCut? = null
            var during: List<Int> = emptyList()
            try {
                finger.moveTo(Vec2(h.x - canvasDelta(host, 120.0), h.y), 700)
                host.settle(600)
                c = host.onMain { vm.cut }
                assertNotNull("a cut is being made", c)
                assertTrue("it cuts more than the band: ${c!!.amount}", c.amount > 60)
                assertEquals("the committed doc is unchanged during the drag", doc0, host.onMain { vm.committed })
                assertEquals("the layout on screen is the committed one", l0, host.onMain { vm.layoutOf(vm.shown) })
                val held = screenRects(host)
                for (i in rects0.indices) assertRectNear("cell $i on screen during the held drag", rects0[i], held[i])
                // The viewport as drawn, with the loupe in it (the loupe draws over the canvas while the finger is down).
                val shot1 = host.viewport(rule)
                during = listOf(inShade, outside, other).map { host.colourOnScreen(shot1, it) }
                assertTrue("the part to cut is darker: %08x -> %08x".format(before[0], during[0]), luma(during[0]) < 0.6 * luma(before[0]))
                assertColour("the rest of the left card is as it was", during[1], before[1])
                assertColour("the right card is as it was", during[2], before[2])
                // ED-11: the loupe, up and left of the finger, with the cut line at its centre: its light line there, the
                // picture that stays just left of it and the shaded part just right (magnified 3x about the line).
                val lc = host.onMain { vm.lastLoupeCentre }
                val f = host.onMain { vm.cutFinger }
                assertNotNull("a loupe is drawn during the held drag", lc)
                assertTrue("up and left of the finger $f: $lc", lc!!.x < f!!.x && lc.y < f.y)
                val dens = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
                loupeProbeY = lc.y - 25 * dens
                loupeX = lc.x
                val side = 6.0 * dens
                val onLine = at(shot1, lc.x.toInt(), loupeProbeY.toInt())
                val leftOf = at(shot1, (lc.x - side).toInt(), loupeProbeY.toInt())
                val rightOf = at(shot1, (lc.x + side).toInt(), loupeProbeY.toInt())
                shot1.recycle()
                assertTrue("the loupe's line at its centre is light: %08x".format(onLine), luma(onLine) > 230)
                assertColour("left of the loupe's line: the picture that stays", leftOf, before[1])
                assertColour("right of the loupe's line: the shaded part to cut", rightOf, during[0])
                loupeReport = "the loupe at (%.0f, %.0f) up and left of the finger at (%.0f, %.0f): %08x | %08x | %08x across its line".format(lc.x, lc.y, f.x, f.y, leftOf, onLine, rightOf)
            } finally {
                // Always lift: a pointer left down makes the next injected stream refused (seen once on phone3).
                finger.up()
            }
            host.settle()
            assertNull("no loupe after the lift", host.onMain { vm.lastLoupeCentre })
            val shot2 = host.viewport(rule)
            val after = at(shot2, loupeX.toInt(), loupeProbeY.toInt())
            val at0 = at(shot0, loupeX.toInt(), loupeProbeY.toInt())
            shot2.recycle()
            shot0.recycle()
            assertColour("the loupe is gone from the screen after the lift", after, at0)
            TestReport.line("ED-11: $loupeReport; gone after the lift")

            // 2. After the lift: the X and the checkmark on the picture's top edge, halfway over it (v1.3.2: a vertical cut
            // line), side by side, centred on the line; the cells where they were; the doc still unchanged.
            assertTrue("the cut waits", host.onMain { vm.cutWaiting })
            assertEquals(doc0, host.onMain { vm.committed })
            val lifted = screenRects(host)
            for (i in rects0.indices) assertRectNear("cell $i on screen after the lift", rects0[i], lifted[i])
            val ph = host.pendingHandle()
            val x = host.bounds(JoinTags.CUT_CANCEL)
            val ok = host.bounds(JoinTags.CUT_APPLY)
            val pictureTop = rects0.minOf { it.top }
            for ((what, b) in listOf("X" to x, "checkmark" to ok)) {
                assertTargetSize(what, b)
                // v1.3.2: centred on the picture's top edge, half above it and half over it.
                assertEquals("$what centred on the picture's top at $pictureTop: $b", pictureTop.toDouble(), b.center.y.toDouble(), 1.0 * dp())
            }
            assertTrue("side by side, X first", x.right <= ok.left && abs(x.center.y - ok.center.y) < 1f)
            assertEquals("the pair centred on the cut line", ph.x, ((x.left + ok.right) / 2.0), 2.0)
            TestReport.line("JN-9: during a held drag of ${c!!.amount} px the two cells kept their screen rectangles and the part to cut went from %08x to %08x; after the lift X at (%.0f, %.0f) and the checkmark at (%.0f, %.0f), on the picture's top at %.0f, centred on the line at x %.0f".format(before[0], during[0], x.center.x, x.center.y, ok.center.x, ok.center.y, pictureTop, ph.x))

            // 3. The X: nothing changes.
            host.tapNode(JoinTags.CUT_CANCEL)
            assertNull("the X drops the cut", host.onMain { vm.cut })
            assertEquals("the X leaves the doc", doc0, host.onMain { vm.committed })
            assertEquals("and the history", hist0, host.onMain { vm.historyState })

            // 4. A cut and the checkmark: the v1.1 trim of that amount; the layout closes up.
            val h2 = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            Touch.drag(h2, Vec2(h2.x - canvasDelta(host, 90.0), h2.y), 700)
            host.settle()
            val amount = host.onMain { vm.cut!!.amount }
            host.applyCut()
            val doc = host.onMain { vm.committed }
            assertEquals("the checkmark gives the trim of that amount on that edge", doc0.withTrim(0, Edge.RIGHT, amount), doc)
            assertEquals("one step", hist0.past.size + 1, host.onMain { vm.historyState.past.size })
            val l = layout(doc)
            assertEquals("the canvas narrowed by the cut (no gap)", l0.canvas.width - amount, l.canvas.width)
            assertEquals("the pictures touch", l.cells[0].dst.right, l.cells[1].dst.left)
            val b = host.export(doc)
            try {
                val lc = edgeColours(b, l.cells[0].dst)
                val rc = edgeColours(b, l.cells[1].dst)
                assertColour("left card, right edge: band gone", lc.getValue(Edge.RIGHT), leftFill)
                for (e in listOf(Edge.LEFT, Edge.TOP, Edge.BOTTOM)) assertColour("left card, $e band kept", lc.getValue(e), red)
                for (e in Edge.values()) assertColour("right card, $e band kept", rc.getValue(e), yellow)
                assertColour("right card's middle", at(b, centreOf(l.cells[1].dst).x.toInt(), centreOf(l.cells[1].dst).y.toInt()), rightFill)
            } finally {
                b.recycle()
            }

            // 5. Undo: the join before the cut.
            rule.onNodeWithTag(JoinTags.UNDO).performClick()
            host.waitFor("the untrimmed join") { vm.committed == doc0 }
            assertEquals(l0, host.layoutNow())
            TestReport.line("JN-9: the X left the doc and history unchanged; a cut of $amount px and the checkmark gave the trim of that amount, canvas ${l0.canvas.width} -> ${l.canvas.width}, the left card's right band gone from the export; Undo gave the untrimmed join")

            // 6. A horizontal cut line (the seam of a column of the same two cards): the X over the checkmark on the
            // picture's right edge, halfway over it (v1.3.2), centred on the line; the cells unmoved before, during and after.
            host.onMain { vm.setLayout(JoinGrid(2, 1)) }
            host.waitFor("a column of two") { vm.committed.grid == JoinGrid(2, 1) }
            host.settle(600)
            val col0 = screenRects(host)
            val hc = host.handle(HandleKind.SEAM, 0, Edge.BOTTOM)
            val f2 = Touch.down(hc)
            try {
                f2.moveTo(Vec2(hc.x, hc.y - canvasDelta(host, 90.0)), 700)
                host.settle(600)
                assertNotNull("a cut is being made on the column's seam", host.onMain { vm.cut })
                val held = screenRects(host)
                for (i in col0.indices) assertRectNear("column cell $i on screen during the held drag", col0[i], held[i])
            } finally {
                f2.up()
            }
            host.settle()
            assertTrue("the column's cut waits", host.onMain { vm.cutWaiting })
            val colLifted = screenRects(host)
            for (i in col0.indices) assertRectNear("column cell $i on screen after the lift", col0[i], colLifted[i])
            val ph2 = host.pendingHandle()
            val x2 = host.bounds(JoinTags.CUT_CANCEL)
            val ok2 = host.bounds(JoinTags.CUT_APPLY)
            val pictureRight = col0.maxOf { it.right }
            for ((what, b) in listOf("X" to x2, "checkmark" to ok2)) {
                assertTargetSize(what, b)
                assertEquals("$what centred on the picture's right at $pictureRight: $b", pictureRight.toDouble(), b.center.x.toDouble(), 1.0 * dp())
            }
            assertTrue("X above the checkmark", x2.bottom <= ok2.top && abs(x2.center.x - ok2.center.x) < 1f)
            assertEquals("the pair centred on the cut line", ph2.y, ((x2.top + ok2.bottom) / 2.0), 2.0)
            host.tapNode(JoinTags.CUT_CANCEL)
            assertNull("the X drops the column's cut", host.onMain { vm.cut })
            TestReport.line("JN-9 (v1.3): on the column's seam X at (%.0f, %.0f) above the checkmark at (%.0f, %.0f), on the picture's right at %.0f, centred on the line at y %.0f; the cells unmoved before, during and after the drag".format(x2.center.x, x2.center.y, ok2.center.x, ok2.center.y, pictureRight, ph2.y))
        }
    }

    private fun dp(): Float = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private fun assertTargetSize(what: String, b: androidx.compose.ui.geometry.Rect) {
        val min = 48f * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density - 1f
        assertTrue("$what is at least 48 dp: $b", b.width >= min && b.height >= min)
    }

    /**
     * ED-11 (v1.2 review finding 13): the loupe's sharper copy reaches the screen. Two 1000 x 6000 JPEGs in a row: at fit the
     * loupe's scale (3x the screen's) is about 1.7 times the 1,536-px previews', so it asks for the detail. The host's
     * renderer is the real one with its regions painted magenta ([HostPictures.MARKED_DETAIL]), so the detail is told apart
     * from the coarse copy by colour alone. During a held seam drag the loupe just left of its line is read until it is
     * magenta (or 5 s). Planted fault: the join's loupe never draws `LoupeDetail`.
     */
    @Test
    fun theLoupeShowsItsSharperCopy() {
        JoinHost(rule, mapOf("pb.scene" to "lines", "pb.detail" to "marked")).use { host ->
            val vm = host.ready()
            val dens = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            val h = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val finger = Touch.down(h)
            var report = ""
            try {
                finger.moveTo(Vec2(h.x - canvasDelta(host, 400.0), h.y), 700)
                host.settle(600)
                val lc = host.onMain { vm.lastLoupeCentre }
                assertNotNull("a loupe is drawn during the held drag", lc)
                val px = (lc!!.x - 12 * dens).toInt()
                val py = lc.y.toInt()
                var got = 0
                var first = 0
                var waited = 0L
                val t0 = android.os.SystemClock.uptimeMillis()
                while (true) {
                    val shot = host.viewport(rule)
                    got = at(shot, px, py)
                    shot.recycle()
                    if (waited == 0L) first = got
                    waited = android.os.SystemClock.uptimeMillis() - t0
                    if (near(got, HostPictures.MARKED_DETAIL) || waited > 5000) break
                    host.settle(250)
                }
                report = "the loupe at (%.0f, %.0f): %08x just left of its line after %d ms (first read %08x)".format(lc.x, lc.y, got, waited, first)
                assertColour("the loupe shows the sharper copy: $report", got, HostPictures.MARKED_DETAIL)
            } finally {
                finger.up()
            }
            host.settle()
            TestReport.line("ED-11 detail: $report")
        }
    }

    /**
     * JN-9 in a grid (1.4.3, the operator: "They should appear along the edge of image in the grid being edited"): four cards
     * in a 2 x 2 grid. A cut on a bottom-row picture's vertical seam puts the X and the checkmark on that picture's top edge
     * (the grid's inner seam), not the join's top; a cut on a left-column picture's horizontal seam puts them on that
     * picture's right edge, not the join's right. Planted fault: the pair placed on the whole join's edge (1.4.2).
     */
    @Test
    fun inAGridTheButtonsSitOnTheCutPicturesEdge() {
        JoinHost(rule, mapOf("pb.count" to "4")).use { host ->
            val vm = host.ready()
            host.onMain { vm.setLayout(JoinGrid(2, 2)) }
            host.waitFor("a 2 x 2 grid") { vm.committed.grid == JoinGrid(2, 2) }
            host.settle(600)
            val rects = screenRects(host)
            val join = RectD(rects.minOf { it.left }, rects.minOf { it.top }, rects.maxOf { it.right }, rects.maxOf { it.bottom })
            val midX = (join.left + join.right) / 2
            val midY = (join.top + join.bottom) / 2
            val seams = host.onMain {
                val dens = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
                HandlePlacement.place(vm.shown, vm.display.drawn, vm.display.drawnToFrame then vm.lastContentToScreen, dens, vm.selectedIndex)
                    .filter { it.kind == HandleKind.SEAM }
            }
            val reports = mutableListOf<String>()
            for (vertical in listOf(true, false)) {
                // A vertical seam of the bottom row, or a horizontal seam of the left column.
                val s = seams.firstOrNull {
                    val r = rects[it.cell]
                    if (vertical) CutGeometry.isVertical(it.edge) && r.top > midY - 1 else !CutGeometry.isVertical(it.edge) && r.right < midX + 1
                } ?: throw AssertionError("no ${if (vertical) "bottom-row vertical" else "left-column horizontal"} seam handle in $seams")
                val h = s.centre + host.onMain { vm.viewportOrigin }
                val toward = inward(s.edge)
                Touch.drag(h, Vec2(h.x + toward.x * canvasDelta(host, 60.0), h.y + toward.y * canvasDelta(host, 60.0)), 700)
                host.settle()
                val cut = host.onMain { vm.cut }
                assertNotNull("a cut waits after the drag on cell ${s.cell} ${s.edge}", cut)
                val cell = rects[cut!!.cell]
                val ph = host.pendingHandle()
                val x = host.bounds(JoinTags.CUT_CANCEL)
                val ok = host.bounds(JoinTags.CUT_APPLY)
                for ((what, b) in listOf("X" to x, "checkmark" to ok)) {
                    assertTargetSize(what, b)
                    if (vertical) {
                        assertTrue("the cut picture's top ${cell.top} is inside the grid, below the join's ${join.top}", cell.top - join.top > 48 * dp())
                        assertEquals("$what centred on the cut picture's top at ${cell.top}, not the join's ${join.top}: $b", cell.top, b.center.y.toDouble(), 1.0 * dp())
                    } else {
                        assertTrue("the cut picture's right ${cell.right} is inside the grid, left of the join's ${join.right}", join.right - cell.right > 48 * dp())
                        assertEquals("$what centred on the cut picture's right at ${cell.right}, not the join's ${join.right}: $b", cell.right, b.center.x.toDouble(), 1.0 * dp())
                    }
                }
                if (vertical) {
                    assertTrue("side by side, X first", x.right <= ok.left && abs(x.center.y - ok.center.y) < 1f)
                    assertEquals("the pair centred on the cut line", ph.x, ((x.left + ok.right) / 2.0), 2.0)
                } else {
                    assertTrue("X above the checkmark", x.bottom <= ok.top && abs(x.center.x - ok.center.x) < 1f)
                    assertEquals("the pair centred on the cut line", ph.y, ((x.top + ok.bottom) / 2.0), 2.0)
                }
                reports += "%s cut on cell %d %s: X at (%.0f, %.0f), checkmark at (%.0f, %.0f); the cell's %s %.0f, the join's %.0f".format(
                    if (vertical) "vertical" else "horizontal", cut.cell, cut.edge, x.center.x, x.center.y, ok.center.x, ok.center.y,
                    if (vertical) "top" else "right", if (vertical) cell.top else cell.right, if (vertical) join.top else join.right,
                )
                host.tapNode(JoinTags.CUT_CANCEL)
                assertNull("the X drops the cut", host.onMain { vm.cut })
                host.settle()
            }
            TestReport.line("JN-9 (1.4.3) in a 2 x 2 grid: ${reports.joinToString("; ")}")
        }
    }

    private fun near(a: Int, b: Int, tol: Int = 10) =
        abs(Argb.red(a) - Argb.red(b)) <= tol && abs(Argb.green(a) - Argb.green(b)) <= tol && abs(Argb.blue(a) - Argb.blue(b)) <= tol

    private fun edgeColours(b: Bitmap, r: IntRect): Map<Edge, Int> {
        val cx = (r.left + r.right) / 2
        val cy = (r.top + r.bottom) / 2
        return mapOf(
            Edge.LEFT to at(b, r.left + 5, cy), Edge.RIGHT to at(b, r.right - 6, cy),
            Edge.TOP to at(b, cx, r.top + 5), Edge.BOTTOM to at(b, cx, r.bottom - 6),
        )
    }

    private fun assertRectNear(what: String, want: RectD, got: RectD) {
        val d = listOf(abs(want.left - got.left), abs(want.top - got.top), abs(want.right - got.right), abs(want.bottom - got.bottom)).max()
        assertTrue("$what: $want, now $got", d < 0.5)
    }
}
