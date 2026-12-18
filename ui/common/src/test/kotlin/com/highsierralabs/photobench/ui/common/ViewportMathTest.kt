package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportMathTest {
    private val m = 24f
    private val phone = IntSize(1080, 2400)

    @Test fun fitCentresWithMargin() {
        // Landscape content in a portrait viewport: width-limited, centred vertically.
        val c = IntSize(3000, 2000)
        val r = ViewportMath.fit(c, phone, m).mapRect(RectD.of(c))
        assertEquals(24.0, r.left, 1e-6)
        assertEquals(1056.0, r.right, 1e-6)
        assertEquals(1200.0, r.centerY, 1e-6)
        // Portrait content in a landscape viewport: height-limited, centred horizontally.
        val c2 = IntSize(2000, 3000)
        val v2 = IntSize(2400, 1080)
        val r2 = ViewportMath.fit(c2, v2, m).mapRect(RectD.of(c2))
        assertEquals(24.0, r2.top, 1e-6)
        assertEquals(1056.0, r2.bottom, 1e-6)
        assertEquals(1200.0, r2.centerX, 1e-6)
    }

    @Test fun zoomAboutKeepsFocusPointFixed() {
        val c = IntSize(3000, 2000)
        val focus = Vec2(600.0, 1250.0)
        val before = ViewportMath.matrix(c, phone, m, 1f, ViewportMath.contentCentre(c)).inverse()!!.mapPoint(focus)
        val (z, centre) = ViewportMath.zoomAbout(1f, ViewportMath.contentCentre(c), 4f, focus, c, phone, m, 8f)
        assertEquals(4f, z, 1e-6f)
        val after = ViewportMath.matrix(c, phone, m, z, centre).mapPoint(before)
        assertEquals(focus.x, after.x, 1e-6)
        assertEquals(focus.y, after.y, 1e-6)
    }

    @Test fun zoomClampedAtOneAndMax() {
        val c = IntSize(3000, 2000)
        val cc = ViewportMath.contentCentre(c)
        assertEquals(1f, ViewportMath.zoomAbout(1f, cc, 0.5f, Vec2(540.0, 1200.0), c, phone, m, 8f).first, 0f)
        assertEquals(8f, ViewportMath.zoomAbout(6f, cc, 3f, Vec2(540.0, 1200.0), c, phone, m, 8f).first, 0f)
    }

    @Test fun noOvershootDebtAtMax() {
        val c = IntSize(3000, 2000)
        var z = 1f
        var centre = ViewportMath.contentCentre(c)
        val f = Vec2(540.0, 1200.0)
        repeat(40) { val r = ViewportMath.zoomAbout(z, centre, 1.2f, f, c, phone, m, 8f); z = r.first; centre = r.second }
        assertEquals(8f, z, 0f)
        val r = ViewportMath.zoomAbout(z, centre, 0.9f, f, c, phone, m, 8f)
        assertEquals(7.2f, r.first, 1e-5f)
    }

    @Test fun panClampedAtMargin() {
        val c = IntSize(3000, 2000)
        val z = 4f
        var centre = ViewportMath.contentCentre(c)
        centre = ViewportMath.panBy(z, centre, 100000f, 100000f, c, phone, m)
        val r = ViewportMath.matrix(c, phone, m, z, centre).mapRect(RectD.of(c))
        // Dragged far right and down: the content's top-left corner stops at the margin.
        assertEquals(24.0, r.left, 1e-6)
        assertEquals(24.0, r.top, 1e-6)
        centre = ViewportMath.panBy(z, centre, -1e6f, -1e6f, c, phone, m)
        val r2 = ViewportMath.matrix(c, phone, m, z, centre).mapRect(RectD.of(c))
        assertEquals(1080.0 - 24.0, r2.right, 1e-6)
        assertEquals(2400.0 - 24.0, r2.bottom, 1e-6)
    }

    @Test fun centredAtFit() {
        val c = IntSize(3000, 2000)
        val centre = ViewportMath.panBy(1f, ViewportMath.contentCentre(c), 300f, -500f, c, phone, m)
        assertEquals(ViewportMath.contentCentre(c), centre)
        // Zoomed a little, the short axis still fits: centred on it, free on the other.
        val z = 1.5f
        val c2 = ViewportMath.panBy(z, ViewportMath.contentCentre(c), 50f, 300f, c, phone, m)
        assertEquals(1000.0, c2.y, 1e-9)
        assertTrue(c2.x < 1500.0)
    }

    @Test fun rotationKeepsRelativeZoomAndCentre() {
        val c = IntSize(3000, 2000)
        val z = 4f
        val centre = Vec2(1000.0, 900.0)
        val land = IntSize(2400, 1080)
        val kept = ViewportMath.clampCentre(c, land, m, z, ViewportMath.clampCentre(c, phone, m, z, centre))
        assertEquals(1000.0, kept.x, 1e-9)
        assertEquals(900.0, kept.y, 1e-9)
        // The same content point is at the centre of both viewports.
        val p1 = ViewportMath.matrix(c, phone, m, z, centre).inverse()!!.mapPoint(Vec2(540.0, 1200.0))
        val p2 = ViewportMath.matrix(c, land, m, z, kept).inverse()!!.mapPoint(Vec2(1200.0, 540.0))
        assertEquals(p1.x, p2.x, 1e-6)
        assertEquals(p1.y, p2.y, 1e-6)
    }
}
