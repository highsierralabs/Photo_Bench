package com.highsierralabs.photobench.feature.join

import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Version 1.3 review repairs (M14, `triage-10.md` findings 4, 5 and 6), on the ruled scene (a row of two 600 x 400 cards).
 * Planted faults: the hint's timer back in the viewport's composition scope (4), the area laid out in the screen's
 * direction (5), the bar's old fixed layout (6); each seen on the code as it stood before M14.
 */
@RunWith(AndroidJUnit4::class)
class JoinRepairTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val dens: Float get() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    private fun hintOnScreen(): Boolean = rule.onAllNodesWithTag(JoinTags.HINT).fetchSemanticsNodes().isNotEmpty()

    /** A quick short swipe down through cell [i]'s middle at fit (away from every handle): a pan on a picture, which shows the move hint once. */
    private fun swipeOnCell(host: JoinHost, i: Int) {
        val c = host.cellCentre(i)
        Touch.drag(Vec2(c.x, c.y - 20 * dens), Vec2(c.x, c.y + 20 * dens), 150)
        check(host.onMain { host.vm.cut == null }) { "the swipe started a cut" }
    }

    private fun canvasDelta(host: JoinHost, canvasPx: Double): Double = canvasPx * host.onMain { host.vm.lastContentToScreen.sx }

    private fun screenRects(host: JoinHost): List<RectD> = host.onMain {
        val d = host.vm.display
        val m = d.drawnToFrame then host.vm.lastContentToScreen
        val o = host.vm.viewportOrigin
        d.drawn.cells.sortedBy { it.index }.map { m.mapRect(it.dst.toRectD()).let { r -> RectD(r.left + o.x, r.top + o.y, r.right + o.x, r.bottom + o.y) } }
    }

    /**
     * Finding 4: the move hint never outlives its 2.5 s, even when the screen is left meanwhile (Next to the editor and back),
     * and never shows while a cut holds the screen. Finding 5: in a right-to-left language the join's area is laid out as in
     * left to right (the strip at the physical right, the pair next to the picture and centred on the line).
     */
    @Test
    fun hintNeverOutlivesItsTimerAndRtlCut() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            val vm = host.ready()
            val ltrViewport = host.bounds(JoinTags.VIEWPORT)

            // 4a. The hint, then the screen left within 2.5 s, then back after 3 s.
            swipeOnCell(host, 0)
            val raw = host.onMain { "hintShown ${vm.hintShown}, showHint ${vm.showHint}" }
            host.settle(150)
            val settled = host.onMain { "hintShown ${vm.hintShown}, showHint ${vm.showHint}" }
            assertTrue("precondition: a swipe on a picture at fit shows the move hint (right after: $raw; settled: $settled)", hintOnScreen())
            val t0 = SystemClock.uptimeMillis()
            host.onMain { JoinHostProbe.away = true }
            rule.waitForIdle()
            SystemClock.sleep(3000)
            host.onMain { JoinHostProbe.away = false }
            host.settle(600)
            val left = SystemClock.uptimeMillis() - t0
            val flag = host.onMain { vm.showHint }
            // Every finding's check is collected and asserted at the end, so one run shows each that fails.
            val problems = ArrayList<String>()
            if (hintOnScreen() || flag) problems += "the move hint is still there after leaving the screen and coming back $left ms later (showHint $flag)"

            // 4b. The hint, then a cut at once: no hint while the cut is made or waits for its X and checkmark.
            host.onMain { vm.hintShown = false }
            swipeOnCell(host, 0)
            host.settle(100)
            assertTrue("precondition: the move hint shows again", hintOnScreen())
            val t1 = SystemClock.uptimeMillis()
            val h = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            val f = Touch.down(h)
            var during = true
            try {
                f.moveTo(Vec2(h.x - canvasDelta(host, 90.0), h.y), 300)
                rule.waitForIdle()
                SystemClock.sleep(100)
                assertNotNull("a cut is being made", host.onMain { vm.cut })
                during = hintOnScreen()
            } finally {
                f.up()
            }
            rule.waitForIdle()
            SystemClock.sleep(100)
            val waiting = host.onMain { vm.cutWaiting }
            val after = hintOnScreen()
            val sinceHint = SystemClock.uptimeMillis() - t1
            host.tapNode(JoinTags.CUT_CANCEL)
            assertTrue("the cut waits", waiting)
            if (during) problems += "the move hint shows while the cut is made ($sinceHint ms after the hint)"
            if (after) problems += "the move hint shows over the X and checkmark ($sinceHint ms after the hint)"
            TestReport.line("JN-9 hint (M14): after leaving and coming back $left ms later shown ${flag}; during a cut made at once shown $during, while it waits shown $after ($sinceHint ms after the hint)")

            // 5. RTL: the area as in LTR; a row's seam and a column's seam place their pairs as in LTR.
            host.onMain { JoinHostProbe.rtl = true }
            host.settle(600)
            val rtlViewport = host.bounds(JoinTags.VIEWPORT)
            if (!near(ltrViewport, rtlViewport)) problems += "the viewport in RTL is at $rtlViewport, in LTR at $ltrViewport (the strip moved)"
            val row = screenRects(host)
            val hr = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
            Touch.drag(hr, Vec2(hr.x - canvasDelta(host, 90.0), hr.y), 500)
            host.settle()
            assertTrue("the row's cut waits in RTL", host.onMain { vm.cutWaiting })
            val ph = host.pendingHandle()
            val x = host.bounds(JoinTags.CUT_CANCEL)
            val ok = host.bounds(JoinTags.CUT_APPLY)
            val top = row.minOf { it.top }
            for ((what, b) in listOf("X" to x, "checkmark" to ok)) {
                if (b.bottom > top + 0.5 || top - b.bottom > 12 * dens + 0.5) problems += "RTL row: $what $b is not just above the picture's top at $top"
            }
            if (!(x.right <= ok.left)) problems += "RTL row: X $x is not left of the checkmark $ok"
            if (abs(ph.x - (x.left + ok.right) / 2.0) > 2.0) problems += "RTL row: the pair ${x.left}..${ok.right} is not centred on the line at x ${ph.x}"
            val rowReport = "row: X at (%.0f, %.0f), checkmark at (%.0f, %.0f), line at x %.0f".format(x.center.x, x.center.y, ok.center.x, ok.center.y, ph.x)
            host.tapNode(JoinTags.CUT_CANCEL)

            host.onMain { vm.setLayout(JoinGrid(2, 1)) }
            host.waitFor("a column of two") { vm.committed.grid == JoinGrid(2, 1) }
            host.settle(600)
            val col = screenRects(host)
            val hc = host.handle(HandleKind.SEAM, 0, Edge.BOTTOM)
            Touch.drag(hc, Vec2(hc.x, hc.y - canvasDelta(host, 90.0)), 500)
            host.settle()
            assertTrue("the column's cut waits in RTL", host.onMain { vm.cutWaiting })
            val ph2 = host.pendingHandle()
            val x2 = host.bounds(JoinTags.CUT_CANCEL)
            val ok2 = host.bounds(JoinTags.CUT_APPLY)
            val right = col.maxOf { it.right }
            for ((what, b) in listOf("X" to x2, "checkmark" to ok2)) {
                if (b.left < right - 0.5 || b.left - right > 12 * dens + 0.5) problems += "RTL column: $what $b is not just right of the picture's right at $right"
            }
            if (!(x2.bottom <= ok2.top)) problems += "RTL column: X $x2 is not above the checkmark $ok2"
            if (abs(ph2.y - (x2.top + ok2.bottom) / 2.0) > 2.0) problems += "RTL column: the pair is not centred on the line at y ${ph2.y}"
            val colReport = "column: X at (%.0f, %.0f), checkmark at (%.0f, %.0f), right of the picture's right at %.0f".format(x2.center.x, x2.center.y, ok2.center.x, ok2.center.y, right)
            host.tapNode(JoinTags.CUT_CANCEL)
            assertTrue("M14: ${problems.joinToString("; ")}", problems.isEmpty())
            TestReport.line("JN-9 RTL (M14): the viewport where it is in LTR ($rtlViewport); $rowReport; $colReport")
        }
    }

    private fun near(a: Rect, b: Rect) = abs(a.left - b.left) < 1f && abs(a.top - b.top) < 1f && abs(a.right - b.right) < 1f && abs(a.bottom - b.bottom) < 1f

    /** The label of Next as laid out, from its own text node (null when Next shows no text). */
    private fun nextLabel(): TextLayoutResult? {
        val nodes = rule.onAllNodes(hasText("Next") and hasAnyAncestor(hasTestTag(JoinTags.NEXT)), useUnmergedTree = true).fetchSemanticsNodes()
        val n = nodes.firstOrNull() ?: return null
        val out = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
        return out.firstOrNull()
    }

    /**
     * Finding 6 (PL-1): the join's top bar at a usable width of 320 dp, at the phone's width with the system font at 1.3x,
     * and at the phone's width as it is. Every target lies inside the bar without overlapping the next, each icon button is
     * at least 40 dp wide, Next at least 48 dp; Next shows its label whole or (as an icon) is labelled "Next" for TalkBack.
     * At the normal width the icon buttons are 48 dp and Next is the labelled text button, as before M14.
     */
    @Test
    fun topBarFitsNarrowWidths() {
        JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
            host.ready()
            val screenW = rule.onNode(isRoot()).fetchSemanticsNode().boundsInWindow.width
            val tags = listOf(JoinTags.BACK, JoinTags.UNDO, JoinTags.REDO, JoinTags.RESET_ALL, JoinTags.HOME, JoinTags.PREVIEW, JoinTags.NEXT)
            val problems = ArrayList<String>()
            val lines = ArrayList<String>()
            for ((name, width, scale) in listOf(Triple("411 dp", null, null), Triple("320 dp", 320f, null), Triple("411 dp at font 1.3", null, 1.3f))) {
                host.onMain {
                    JoinHostProbe.widthDp = width
                    JoinHostProbe.fontScale = scale
                }
                host.settle(500)
                val limit = if (width != null) width * dens else screenW
                val b = tags.map { host.bounds(it) }
                for ((i, r) in b.withIndex()) {
                    if (r.right > limit + 0.5f || r.left < -0.5f) problems += "$name: ${tags[i]} $r leaves the bar (0..$limit)"
                    if (i > 0 && r.left < b[i - 1].right - 0.5f) problems += "$name: ${tags[i]} $r overlaps ${tags[i - 1]} ${b[i - 1]}"
                    val min = (if (tags[i] == JoinTags.NEXT) 48f else 40f) * dens - 1f
                    if (r.width < min) problems += "$name: ${tags[i]} is %.1f dp wide".format(r.width / dens)
                }
                val next = b.last()
                val label = nextLabel()
                val described = rule.onAllNodesWithTag(JoinTags.NEXT).fetchSemanticsNodes().firstOrNull()
                    ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.contains("Next") == true
                val labelW = label?.size?.width ?: 0
                // The label's own width unconstrained: "whole" means the laid-out text is at least that wide, on one line.
                val whole = label?.multiParagraph?.intrinsics?.maxIntrinsicWidth ?: 0f
                when {
                    label != null && (label.lineCount != 1 || labelW + 0.5f < whole || labelW > next.width + 0.5f) ->
                        problems += "$name: Next's label does not fit: %d px of %.0f px in a %.0f px button, %d lines".format(labelW, whole, next.width, label.lineCount)
                    label == null && !described -> problems += "$name: Next shows no label and has none for TalkBack"
                }
                if (width == null && scale == null) {
                    // v1.3.1: 48 dp slots (40 dp buttons) from Back to Home, together on the left; the title's gap; Preview in
                    // the slot before Material's labelled text button.
                    for (i in 1..4) if (abs(b[i].left - b[i - 1].left - 48f * dens) > 1f) problems += "$name: ${tags[i]} is %.1f dp after ${tags[i - 1]}, not 48".format((b[i].left - b[i - 1].left) / dens)
                    if (b[0].left > 12f * dens) problems += "$name: Back starts %.1f dp from the left".format(b[0].left / dens)
                    if (b[5].left - b[4].right < 48f * dens) problems += "$name: no gap between Home and Preview (%.1f dp)".format((b[5].left - b[4].right) / dens)
                    if (b[6].left - b[5].right > 12f * dens) problems += "$name: Next is %.1f dp after Preview".format((b[6].left - b[5].right) / dens)
                    if (limit - b[6].right > 12f * dens) problems += "$name: Next ends %.1f dp from the right".format((limit - b[6].right) / dens)
                    if (label == null || next.width - labelW < 24f * dens - 1f) problems += "$name: Next is not the labelled text button ($next, label $labelW px)"
                }
                lines += "$name: buttons at %s dp, Next %.1f dp wide (label %s)".format(b.joinToString("/") { "%.1f".format(it.left / dens) }, next.width / dens, if (label != null) "%.1f dp".format(labelW / dens) else "icon")
            }
            host.onMain {
                JoinHostProbe.widthDp = null
                JoinHostProbe.fontScale = null
            }
            assertTrue("PL-1: ${problems.joinToString("; ")} [${lines.joinToString("; ")}]", problems.isEmpty())
            TestReport.line("PL-1 join top bar (M14): ${lines.joinToString("; ")}")
        }
    }
}
