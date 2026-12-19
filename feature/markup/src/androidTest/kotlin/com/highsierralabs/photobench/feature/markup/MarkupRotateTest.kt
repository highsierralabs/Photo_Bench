package com.highsierralabs.photobench.feature.markup

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-12 (v1.3), through the UI on the debug host: a wide red text is selected by a tap; its rotate handle (on a stem above
 * it) is dragged slowly a quarter turn clockwise round the text's centre. The red pixels on the screen go from wide to tall,
 * the document's text stands at +90 degrees on screen (it followed the finger, not the other way), the drag is one history
 * entry, and the export shows the text tall too. The finger is held at the quarter turn before the lift: the screen shows
 * the text tall already and nothing is committed yet (review-10, finding 10).
 * Planted faults: the turn applied the opposite way (the finger's angle change negated); the drag proposing the original
 * document while keeping the turned one for the commit (a frozen live preview).
 */
@RunWith(AndroidJUnit4::class)
class MarkupRotateTest {
    private val red = MarkPalette[Dev.RED_I]

    private fun text(sc: ActivityScenario<DebugHostActivity>, id: Long): Mark.Text =
        Dev.onMain(sc) { Dev.mark(it, id) } as? Mark.Text ?: throw AssertionError("text $id is not in the document")

    /** The text's screen angle now, degrees. */
    private fun angleOf(sc: ActivityScenario<DebugHostActivity>, id: Long): Double =
        MarkupInteraction.screenAngleDeg((text(sc, id).affine then Dev.sourceToWindow(sc)).mapVector(Vec2(1.0, 0.0)))

    private fun handleOnWindow(sc: ActivityScenario<DebugHostActivity>): Vec2 = Dev.onMain(sc) {
        val o = MarkupProbe.overlayOrigin
        MarkupProbe.session!!.interaction.rotateHandle()!! + Vec2(o.x.toDouble(), o.y.toDouble())
    }

    /** From the handle, round [c] by [deg] degrees in [ms] (real moves at 60 Hz, then the lift). */
    private fun turnBy(sc: ActivityScenario<DebugHostActivity>, c: Vec2, deg: Double, ms: Long, steps: Int = 12) {
        val hd = handleOnWindow(sc)
        com.highsierralabs.photobench.testing.InputInjector.drag((0..steps).map { Affine.rotateDegrees(deg * it / steps, c.x, c.y).mapPoint(hd) }, ms, 60)
        Dev.settle()
    }

    /**
     * (stranger 4, item 1) The text ends at the finger's angle: a quick drag of -52 degrees (outside any snap) leaves the
     * text at -52 within 1 degree; a short follow-up drag of +6 degrees (under the touch slop) turns it by its own angle; a
     * drag that ends 2 degrees short of level snaps to level exactly. Each a history entry.
     */
    @Test
    fun turnEndsAtTheFingersAngle() {
        Dev.launch().use { sc ->
            val q = Dev.inPicture(sc, 0.5, 0.55)
            val sw = Dev.sourceToWindow(sc)
            val id = Dev.onMain(sc) { st ->
                val d = st.session.committed
                val a = SizeConversion.placement(sw, q)!!
                val t = Mark.Text(d.nextMarkId(), a, red, 1.0, "Photo Bench 1234", 36.0 * SizeConversion.sourcePerScreen(sw), Backing.NONE)
                st.commitDirect(d.copy(marks = d.marks + t))
                t.id
            }
            Dev.settle()
            val c = Dev.markOnWindow(sc, text(sc, id))
            Dev.tapAt(c)
            assertEquals("the tap did not select the text", id, Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            val h0 = Dev.history(sc)
            val r = (handleOnWindow(sc) - c).length
            TestReport.line("T06 rotate follow: handle %.1f px from the centre".format(r))

            turnBy(sc, c, -52.0, 500)
            val a1 = angleOf(sc, id)
            TestReport.line("T06 rotate follow: a -52 degree drag left the text at %.2f".format(a1))
            assertEquals("the text did not end at the finger's angle", -52.0, a1, 1.0)
            assertEquals(h0 + 1, Dev.history(sc))

            turnBy(sc, c, 6.0, 300, steps = 4)
            val a2 = angleOf(sc, id)
            TestReport.line("T06 rotate follow: a short +6 degree drag (%.1f px) left the text at %.2f".format(r * Math.toRadians(6.0), a2))
            assertEquals("a short drag did not turn the text by its own angle", a1 + 6.0, a2, 1.0)
            assertEquals(h0 + 2, Dev.history(sc))

            turnBy(sc, c, -a2 - 2.0, 500)
            val a3 = angleOf(sc, id)
            TestReport.line("T06 rotate follow: a drag ending 2 degrees short of level left the text at %.4f".format(a3))
            assertEquals("a drag ending within the snap did not snap to level", 0.0, a3, 1e-6)
            assertEquals(h0 + 3, Dev.history(sc))
        }
    }

    /**
     * (review-11, finding 3) A tall fresh text near the picture's right edge, so its handle takes the left side (its knob on
     * the +-180 degree line about the centre). A short lift from 5 px above the knob to 5 px below, and a drag away and
     * back across that line, are no turn: the history count stays the same.
     * Planted fault: the finger's turn not wrapped into (-180, 180].
     */
    @Test
    fun acrossTheLeftKnobsLineIsNoStep() {
        Dev.launch().use { sc ->
            val pr = Dev.pictureRect(sc)
            val q = Vec2(pr.right - 60.0, (pr.top + pr.bottom) / 2.0)
            val sw = Dev.sourceToWindow(sc)
            val id = Dev.onMain(sc) { st ->
                val d = st.session.committed
                val a = SizeConversion.placement(sw, q)!!
                val t = Mark.Text(d.nextMarkId(), a, red, 1.0, "AB\nAB\nAB", 200.0 * SizeConversion.sourcePerScreen(sw), Backing.OUTLINE)
                st.commitDirect(d.copy(marks = d.marks + t))
                t.id
            }
            Dev.settle()
            val c0 = Dev.markOnWindow(sc, text(sc, id))
            Dev.tapAt(c0)
            assertEquals("the tap did not select the text", id, Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            Dev.settle()
            // Selecting a text can change the controls' height and so move the picture: the centre read again.
            val c = Dev.markOnWindow(sc, text(sc, id))
            val knob = handleOnWindow(sc)
            TestReport.line("T06 rotate line: centre $c, knob $knob")
            assertTrue("the handle is not on the text's left: $knob, centre $c", knob.x < c.x - 100 && kotlin.math.abs(knob.y - c.y) < 2.0)
            val before = text(sc, id)
            val h0 = Dev.history(sc)
            com.highsierralabs.photobench.testing.InputInjector.drag(listOf(knob + Vec2(0.0, -5.0), knob + Vec2(0.0, 5.0)), 200, 60)
            Dev.settle()
            TestReport.line("T06 rotate line: short lift across the line, history $h0 -> ${Dev.history(sc)}")
            assertEquals("a short lift across the left knob's line added a history step", h0, Dev.history(sc))
            com.highsierralabs.photobench.testing.InputInjector.drag(listOf(knob + Vec2(0.0, -5.0), knob + Vec2(-30.0, -60.0), knob + Vec2(0.0, 5.0)), 600, 60)
            Dev.settle()
            TestReport.line("T06 rotate line: drag away and back across the line, history $h0 -> ${Dev.history(sc)}")
            assertEquals("a drag away and back across the left knob's line added a history step", h0, Dev.history(sc))
            assertEquals("the text changed", before, text(sc, id))
        }
    }

    @Test
    fun handleTurnsTheText() {
        Dev.launch().use { sc ->
            val q = Dev.inPicture(sc, 0.5, 0.55)
            val sw = Dev.sourceToWindow(sc)
            val id = Dev.onMain(sc) { st ->
                val d = st.session.committed
                // Upright on the screen at q, letters 36 px tall.
                val a = SizeConversion.placement(sw, q)!!
                val t = Mark.Text(d.nextMarkId(), a, red, 1.0, "Photo Bench 1234", 36.0 * SizeConversion.sourcePerScreen(sw), Backing.NONE)
                st.commitDirect(d.copy(marks = d.marks + t))
                t.id
            }
            Dev.settle()
            val c = Dev.markOnWindow(sc, text(sc, id))
            assertTrue("the text is not where it was placed: $c for $q", (c - q).length < 2.0)
            val area = Dev.rectAround(c, 330.0)
            val before = Dev.blob(Dev.screen(), red, area) ?: throw AssertionError("the red text is not on the screen")
            TestReport.line("T06 rotate: before, red bounds ${before.bounds.width} x ${before.bounds.height}")
            assertTrue("the text is not wide to start with", before.bounds.width > 3 * before.bounds.height)

            Dev.tapAt(c)
            assertEquals("the tap did not select the text", id, Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            Dev.find(MarkupTags.ROTATE_HANDLE)
            val h0 = Dev.history(sc)
            val hd = Dev.onMain(sc) {
                val o = MarkupProbe.overlayOrigin
                MarkupProbe.session!!.interaction.rotateHandle()!! + Vec2(o.x.toDouble(), o.y.toDouble())
            }
            assertTrue("the handle is not above the text: $hd, centre $c", hd.y < c.y - 40 && kotlin.math.abs(hd.x - c.x) < 3.0)

            // Slow: a quarter turn clockwise on the screen in 2 s, round the text's centre; held there before the lift
            // (review-10, finding 10): the text on the screen has turned while the finger is still down, nothing committed.
            Dev.held((0..18).map { Affine.rotateDegrees(it * 5.0, c.x, c.y).mapPoint(hd) }, 2000, 60) {
                val shot = Dev.screen()
                try {
                    val held = Dev.blob(shot, red, area) ?: throw AssertionError("the red text is not on the screen while held")
                    TestReport.line("T06 rotate: held, red bounds ${held.bounds.width} x ${held.bounds.height}")
                    assertTrue("the drawn text has not turned while the finger is down (${held.bounds.width} x ${held.bounds.height})",
                        held.bounds.height > 3 * held.bounds.width)
                } finally {
                    shot.recycle()
                }
                assertEquals("committed before the lift", h0, Dev.history(sc))
            }
            Dev.settle()
            assertEquals("a turn is one history entry", h0 + 1, Dev.history(sc))
            val t = text(sc, id)
            val k = t.affine then Dev.sourceToWindow(sc)
            val angle = MarkupInteraction.screenAngleDeg(k.mapVector(Vec2(1.0, 0.0)))
            TestReport.line("T06 rotate: text at %.2f degrees on screen, centre %s".format(angle, k.mapPoint(Vec2.ZERO)))
            assertEquals("the text did not follow the finger a quarter turn clockwise", 90.0, angle, 1e-6)
            assertTrue("the centre moved", (k.mapPoint(Vec2.ZERO) - c).length < 2.0)
            val after = Dev.blob(Dev.screen(), red, area) ?: throw AssertionError("the turned text is not on the screen")
            TestReport.line("T06 rotate: after, red bounds ${after.bounds.width} x ${after.bounds.height}")
            assertTrue("the drawn text is not tall after the turn", after.bounds.height > 3 * after.bounds.width)
            assertEquals("the letters' count changed", before.count.toDouble(), after.count.toDouble(), 0.2 * before.count)
            assertNotNull("the handle is gone", Dev.find(MarkupTags.ROTATE_HANDLE))

            // The saved file shows it turned too.
            val png = Dev.onMain(sc) { it.session.committed }.let { doc -> Dev.export(MarkupHostProbe.state!!, doc) }
            try {
                val e = Dev.blob(png, red) ?: throw AssertionError("the text is not in the export")
                TestReport.line("T06 rotate: export ${png.width} x ${png.height}, red bounds ${e.bounds.width} x ${e.bounds.height}")
                assertTrue("the exported text is not tall", e.bounds.height > 3 * e.bounds.width)
            } finally {
                png.recycle()
            }
        }
    }
}
