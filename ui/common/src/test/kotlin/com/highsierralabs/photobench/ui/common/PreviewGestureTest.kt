package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.PreviewGesture.Change
import com.highsierralabs.photobench.ui.common.PreviewGesture.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review findings 7 and 8 (ED-10): one transform per pointer event; a tap never zooms; double-tap back to fit stays at fit. */
class PreviewGestureTest {
    private val phone = IntSize(1080, 2400)
    private fun gesture(z: PreviewZoom) = PreviewGesture(z, touchSlopPx = 20f, doubleTapSlopPx = 275.0, doubleTapTimeoutMs = 300)
    private fun ev(vararg c: Change) = c.toList()
    private fun down(id: Long, x: Double, y: Double, t: Long = 0) = Change(id, Vec2(x, y), t, Kind.DOWN)
    private fun move(id: Long, x: Double, y: Double, t: Long = 0) = Change(id, Vec2(x, y), t, Kind.MOVE)
    private fun up(id: Long, x: Double, y: Double, t: Long = 0) = Change(id, Vec2(x, y), t, Kind.UP)

    @Test
    fun aSymmetricSpreadKeepsThePointBetweenTheFingers() {
        // The reviewer's case: 4320 px wide fitted to 1080, fingers at 440 and 640 spread to 340 and 740 in one event.
        val z = PreviewZoom(IntSize(4320, 2880), phone)
        val g = gesture(z)
        var v = z.fit()
        v = g.onEvent(v, ev(down(1, 440.0, 1200.0)))
        v = g.onEvent(v, ev(down(2, 640.0, 1200.0, 10)))
        v = g.onEvent(v, ev(move(1, 340.0, 1200.0, 20), move(2, 740.0, 1200.0, 20)))
        assertEquals("zoom after a 2x spread", 0.5, v.scale, 1e-6)
        val centreOnScreen = z.contentToScreen(v).mapX(2160.0, 1440.0)
        assertEquals("the picture's centre moved on screen", 540.0, centreOnScreen, 1e-6)
    }

    @Test
    fun aPureTranslationAt4xKeepsTheZoom() {
        val z = PreviewZoom(IntSize(4320, 2880), phone)
        val g = gesture(z)
        var v = z.zoomAbout(z.fit(), 100.0, Vec2(540.0, 1200.0))
        assertEquals(4.0, v.scale, 1e-12)
        val c0 = v.centre
        v = g.onEvent(v, ev(down(1, 440.0, 1200.0)))
        v = g.onEvent(v, ev(down(2, 640.0, 1200.0, 10)))
        v = g.onEvent(v, ev(move(1, 400.0, 1200.0, 20), move(2, 600.0, 1200.0, 20)))
        assertEquals("a translation of both fingers changed the zoom", 4.0, v.scale, 1e-9)
        assertEquals("the content did not follow the fingers", c0.x + 40.0 / 4.0, v.centre.x, 1e-6)
    }

    @Test
    fun aTapNeverZoomsAndDoubleTapReturnsToAnExactFit() {
        // 1102 x 800 on 1080 x 2400: fit 0.980, within 2% of 100%.
        val z = PreviewZoom(IntSize(1102, 800), phone)
        val g = gesture(z)
        val fit = z.fit()
        var v = g.onEvent(fit, ev(down(1, 500.0, 1200.0, 0)))
        v = g.onEvent(v, ev(up(1, 500.0, 1200.0, 50)))
        assertEquals("a single tap zoomed the picture", fit, v)
        // A double tap (after the first tap's timeout): to 100%, then a second double tap: back to fit, exactly.
        v = g.onEvent(v, ev(down(2, 500.0, 1200.0, 1000)))
        v = g.onEvent(v, ev(up(2, 500.0, 1200.0, 1040)))
        v = g.onEvent(v, ev(down(3, 500.0, 1200.0, 1150)))
        v = g.onEvent(v, ev(up(3, 500.0, 1200.0, 1190)))
        assertEquals("double-tap did not go to 100%", 1.0, v.scale, 1e-12)
        v = g.onEvent(v, ev(down(4, 500.0, 1200.0, 2000)))
        v = g.onEvent(v, ev(up(4, 500.0, 1200.0, 2040)))
        v = g.onEvent(v, ev(down(5, 500.0, 1200.0, 2150)))
        v = g.onEvent(v, ev(up(5, 500.0, 1200.0, 2190)))
        assertEquals("double-tap back did not end at fit", fit, v)
        assertTrue(z.isFit(v))
    }

    @Test
    fun aPinchEndingNearBothFitAnd100PercentEndsAtFit() {
        val z = PreviewZoom(IntSize(1102, 800), phone)
        assertEquals("snap moved an exact fit", z.fit(), z.snap(z.fit()))
        val near = z.zoomAbout(z.fit(), 0.99 / z.fitScale, Vec2(540.0, 1200.0))
        assertEquals("fit must win over 100% when both are near", z.fitScale, z.snap(near).scale, 1e-12)
        // Through the gesture: a small pinch out from fit and back ends at fit.
        val g = gesture(z)
        var v = z.fit()
        v = g.onEvent(v, ev(down(1, 440.0, 1200.0)))
        v = g.onEvent(v, ev(down(2, 640.0, 1200.0, 10)))
        v = g.onEvent(v, ev(move(1, 439.0, 1200.0, 20), move(2, 641.0, 1200.0, 20)))
        v = g.onEvent(v, ev(up(1, 439.0, 1200.0, 30)))
        v = g.onEvent(v, ev(up(2, 641.0, 1200.0, 40)))
        assertEquals("a pinch ending near fit did not end at fit", z.fitScale, v.scale, 1e-12)
    }
}
