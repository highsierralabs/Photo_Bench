package com.highsierralabs.photobench.feature.markup

import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.ui.ToolTestTags
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.min

/**
 * ED-8 (v1.1), through the UI on the debug host: a circle placed by a tap (the default radius) and by a drag outward from
 * its centre; selected; resized by its handle (a slow drag, a short one, one reversed through the centre); fill on and off;
 * deleted; undone. Each action exactly one history entry, and the circle's colour on the screen where the document says.
 * Planted fault (placeResizeRestyleDelete): the handle scales the circle's affine instead of its radius, so the stroke grows.
 * Planted fault (handleNearTheEdgeResizes): the right-hand exclusion strip is not moved onto a handle near the edge.
 */
@RunWith(AndroidJUnit4::class)
class MarkupCircleTest {
    private val green = MarkPalette[Dev.GREEN_I]

    private fun circle(sc: androidx.test.core.app.ActivityScenario<DebugHostActivity>, id: Long): Mark.Circle =
        Dev.onMain(sc) { Dev.mark(it, id) } as? Mark.Circle ?: throw AssertionError("circle $id is not in the document")

    /** A circle's centre on the window and its radius in window px. */
    private fun onWindow(sc: androidx.test.core.app.ActivityScenario<DebugHostActivity>, c: Mark.Circle): Pair<Vec2, Double> {
        val k = c.affine then Dev.sourceToWindow(sc)
        return k.mapPoint(Vec2.ZERO) to c.radius * k.meanScale
    }

    private fun selectedId(sc: androidx.test.core.app.ActivityScenario<DebugHostActivity>): Long? =
        Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId }

    private fun handleCentre(): Vec2 {
        val b = Dev.find(MarkupTags.HANDLE).visibleBounds
        return Vec2(b.exactCenterX().toDouble(), b.exactCenterY().toDouble())
    }

    @Test
    fun placeResizeRestyleDelete() {
        Dev.launch().use { sc ->
            var h = Dev.history(sc)
            fun oneMore(what: String) {
                val now = Dev.history(sc)
                assertEquals("$what: one history entry", h + 1, now)
                h = now
            }
            fun greenNear(p: Vec2, r: Double = 10.0) = Dev.countOnScreen(green, Dev.rectAround(p, r))
            Dev.tapTag(MarkupTags.kind(MarkKind.CIRCLE))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.GREEN_I)
            Dev.find(MarkupTags.fill(false))

            // A tap: a circle of the default radius, a tenth of the picture's shorter side at fit.
            val pr = Dev.pictureRect(sc)
            val t = Dev.inPicture(sc, 0.3, 0.35)
            Dev.tapAt(t)
            oneMore("a tap")
            val c1 = Dev.onMain(sc) { it.session.committed.marks.last() } as Mark.Circle
            val (o1, r1) = onWindow(sc, c1)
            TestReport.line("T06 circle tap: centre $o1 for $t, radius %.1f px".format(r1))
            assertTrue("centred on the tap", (o1 - t).length < 2.0)
            assertEquals("the default radius", 0.1 * min(pr.width, pr.height), r1, 2.0)
            assertFalse(c1.filled)
            assertTrue("its ring is not on the screen", greenNear(o1 + Vec2(r1, 0.0)) > 20)
            assertEquals("an outline circle is empty inside", 0, greenNear(o1))

            // A drag out from the centre: the ring follows the finger.
            val d0 = Dev.inPicture(sc, 0.7, 0.6)
            InputInjector.drag(listOf(d0, d0 + Vec2(60.0, 0.0), d0 + Vec2(150.0, 0.0)), 500, 60)
            Dev.settle()
            oneMore("a drag")
            val id = Dev.onMain(sc) { it.session.committed.marks.last().id }
            val c2 = circle(sc, id)
            val (o2, r2) = onWindow(sc, c2)
            TestReport.line("T06 circle drag: centre $o2 for $d0, radius %.1f px".format(r2))
            assertTrue("centred where the drag began", (o2 - d0).length < 2.0)
            assertEquals("the ring where the finger let go", 150.0, r2, 3.0)
            assertTrue(greenNear(o2 + Vec2(0.0, r2)) > 20)

            // Select it by its ring: the outline and the handle on its edge; the picture does not move.
            Dev.tapAt(o2 + Vec2(0.0, r2))
            assertEquals("the tap on the ring did not select the circle", id, selectedId(sc))
            assertEquals("a selection is not an entry", h, Dev.history(sc))
            assertEquals("selecting moved the picture", o2.y, onWindow(sc, circle(sc, id)).first.y, 1.0)
            Dev.find(MarkupTags.SELECTION)
            val hd = handleCentre()
            assertTrue("the handle is not on the circle's edge: $hd", (hd - (o2 + Vec2(r2, 0.0))).length < 3.0)

            // Slow: the handle dragged 80 px outward in 1.5 s; the radius follows, the affine and the stroke do not change.
            InputInjector.drag((0..8).map { hd + Vec2(it * 10.0, 0.0) }, 1500, 60)
            Dev.settle()
            oneMore("a slow resize")
            val c3 = circle(sc, id)
            val (_, r3) = onWindow(sc, c3)
            TestReport.line("T06 circle slow resize: radius %.1f -> %.1f px".format(r2, r3))
            assertEquals("the radius", r2 + 80, r3, 4.0)
            assertEquals("the affine is untouched", c2.affine, c3.affine)
            assertEquals("the stroke keeps its width", c2.strokeWidth, c3.strokeWidth, 0.0)
            assertEquals("still selected", id, selectedId(sc))
            assertTrue("the ring is not at its new radius", greenNear(o2 + Vec2(0.0, r3)) > 20)

            // Short: 30 px inward, quickly.
            val hd2 = handleCentre()
            assertTrue("the handle did not follow", (hd2 - (o2 + Vec2(r3, 0.0))).length < 3.0)
            InputInjector.drag(listOf(hd2, hd2 - Vec2(30.0, 0.0)), 150, 60)
            Dev.settle()
            oneMore("a short resize")
            val (_, r4) = onWindow(sc, circle(sc, id))
            assertEquals(r3 - 30, r4, 4.0)

            // Reversed: in through the centre and out the other side to 120 px from it.
            val hd3 = handleCentre()
            InputInjector.drag(listOf(hd3, o2, o2 - Vec2(120.0, 0.0)), 900, 60)
            Dev.settle()
            oneMore("a reversed resize")
            val (_, r5) = onWindow(sc, circle(sc, id))
            TestReport.line("T06 circle short and reversed: radius %.1f, %.1f px".format(r4, r5))
            assertEquals(120.0, r5, 4.0)
            assertEquals(c2.strokeWidth, circle(sc, id).strokeWidth, 0.0)

            // Fill on: the inside is green; off: empty again.
            Dev.tapTag(MarkupTags.fill(true))
            oneMore("fill on")
            assertTrue(circle(sc, id).filled)
            val inside = greenNear(o2, 20.0)
            assertTrue("the filled circle is not green inside ($inside)", inside > 1000)
            Dev.tapTag(MarkupTags.fill(false))
            oneMore("fill off")
            assertFalse(circle(sc, id).filled)
            assertEquals("the outline circle is filled", 0, greenNear(o2, 20.0))
            TestReport.line("T06 circle fill: inside green $inside filled, 0 outline")

            // Delete, then Undo: back as it was.
            val before = circle(sc, id)
            Dev.tapTag(MarkupTags.DELETE)
            oneMore("delete")
            assertNull(Dev.onMain(sc) { Dev.mark(it, id) })
            assertEquals("the deleted circle is still on the screen", 0, greenNear(o2 + Vec2(0.0, r5)))
            Dev.tapTag(ToolTestTags.UNDO)
            Dev.settle()
            assertEquals("undo did not bring the circle back", before, circle(sc, id))
            assertTrue("the circle is not back on the screen", greenNear(o2 + Vec2(0.0, r5)) > 20)
            // The tapped circle stayed untouched throughout.
            assertEquals(c1, circle(sc, c1.id))
        }
    }

    @Test
    fun handleNearTheEdgeResizes() {
        // Zoomed in twice, so the picture runs under the screen's side edges (at fit it stops short of them).
        Dev.launch("pb.zoom" to "2").use { sc ->
            val pr = Dev.pictureRect(sc)
            val vp = Dev.onMain(sc) {
                val o = MarkupProbe.overlayOrigin
                val v = it.viewport.viewportSize
                com.highsierralabs.photobench.core.model.RectD(o.x.toDouble(), o.y.toDouble(), o.x.toDouble() + v.width, o.y.toDouble() + v.height)
            }
            val width = Dev.device.displayWidth
            val radius = 100.0
            // The handle 20 px from the screen's right edge, near the viewport's top: outside the 200 dp band the overlay
            // excludes round the picture's visible centre, so only a strip moved onto the handle keeps the back gesture off.
            val centre = Vec2(width - 20.0 - radius, vp.top + 45.0)
            assertTrue(
                "the handle is not on the visible picture (picture $pr, viewport $vp, screen width $width)",
                centre.x + radius < minOf(pr.right.toDouble(), vp.right) && centre.y > maxOf(pr.top.toDouble(), vp.top),
            )
            val sw = Dev.sourceToWindow(sc)
            val id = Dev.onMain(sc) { st ->
                val d = st.session.committed
                val a = SizeConversion.placement(sw, centre)!!
                val s = SizeConversion.sourcePerScreen(sw)
                val w = SizeConversion.unitsToLocal(4.0, SizeConversion.sourcePerUnit(d.sourceSize), a)
                val c = Mark.Circle(d.nextMarkId(), a, green, w, radius * s, false)
                st.commitDirect(d.copy(marks = d.marks + c))
                c.id
            }
            Dev.settle()
            Dev.tapTag(MarkupTags.kind(MarkKind.CIRCLE))
            val h = Dev.history(sc)
            Dev.tapAt(centre + Vec2(0.0, radius))
            assertEquals("the tap on the ring did not select the circle", id, selectedId(sc))
            // The handle's node is clipped by the screen's edge here: read the handle from the tool itself.
            Dev.find(MarkupTags.HANDLE)
            val hd = Dev.onMain(sc) {
                val o = MarkupProbe.overlayOrigin
                MarkupProbe.session!!.interaction.handle()!! + Vec2(o.x.toDouble(), o.y.toDouble())
            }
            TestReport.line("T06 circle edge: handle at $hd, screen width $width, picture $pr, viewport $vp")
            assertTrue("the handle is not by the edge: $hd", hd.x >= width - 24.0)
            InputInjector.drag(listOf(hd, hd - Vec2(30.0, 0.0), hd - Vec2(80.0, 0.0)), 600, 60)
            Dev.settle()
            assertEquals("the back gesture took the handle and closed the screen", Lifecycle.State.RESUMED, sc.state)
            assertEquals("a resize is one entry", h + 1, Dev.history(sc))
            val (_, r) = onWindow(sc, circle(sc, id))
            TestReport.line("T06 circle edge: radius %.1f -> %.1f px".format(radius, r))
            assertEquals(radius - 80, r, 4.0)
            assertNotNull(selectedId(sc))
        }
    }
}
