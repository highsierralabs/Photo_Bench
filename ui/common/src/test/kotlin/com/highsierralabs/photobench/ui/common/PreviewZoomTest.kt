package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ED-10's zoom maths (architecture.md §12.3): fit, the 4x limit, the focal point, pan clamped, double-tap both ways. */
class PreviewZoomTest {
    private val phone = IntSize(1080, 2400)
    private val photo = IntSize(8160, 6120)

    private fun close(want: Vec2, got: Vec2, tol: Double = 1e-6) {
        assertEquals("x", want.x, got.x, tol)
        assertEquals("y", want.y, got.y, tol)
    }

    @Test
    fun fitShowsTheWholePictureCentredBothWays() {
        val z = PreviewZoom(photo, phone)
        assertEquals(1080.0 / 8160, z.fitScale, 1e-12)
        val m = z.contentToScreen(z.fit())
        // Width-bound in portrait: the picture spans the width and is centred vertically.
        assertEquals(0.0, m.mapX(0.0, 0.0), 1e-6)
        assertEquals(1080.0, m.mapX(8160.0, 0.0), 1e-6)
        assertEquals((2400 - 6120 * z.fitScale) / 2, m.mapY(0.0, 0.0), 1e-6)
        // A tall picture in landscape is height-bound and centred across.
        val l = PreviewZoom(IntSize(3000, 4000), IntSize(2400, 1080))
        assertEquals(1080.0 / 4000, l.fitScale, 1e-12)
        val ml = l.contentToScreen(l.fit())
        assertEquals((2400 - 3000 * l.fitScale) / 2, ml.mapX(0.0, 0.0), 1e-6)
        assertEquals(0.0, ml.mapY(0.0, 0.0), 1e-6)
    }

    @Test
    fun theLimitIsFourScreenPixelsPerSavedPixel() {
        val z = PreviewZoom(photo, phone)
        assertEquals(4.0, z.maxScale, 1e-12)
        val v = z.zoomAbout(z.fit(), 1000.0, Vec2(540.0, 1200.0))
        assertEquals(4.0, v.scale, 1e-12)
        // No overshoot carried: one pinch in from the clamp zooms out at once.
        assertTrue(z.zoomAbout(v, 0.9, Vec2(540.0, 1200.0)).scale < 4.0)
        // A capped join saved at half its output size: four screen px per saved px is two per output px.
        val capped = PreviewZoom(IntSize(24000, 12000), phone, actualScale = 0.5)
        assertEquals(2.0, capped.maxScale, 1e-12)
        // A tiny picture whose fit is already beyond 4x: the maximum is fit, and nothing zooms.
        val tiny = PreviewZoom(IntSize(100, 50), phone)
        assertEquals(10.8, tiny.fitScale, 1e-9)
        assertEquals(tiny.fitScale, tiny.maxScale, 1e-12)
        assertEquals(tiny.fitScale, tiny.zoomAbout(tiny.fit(), 3.0, Vec2(540.0, 1200.0)).scale, 1e-12)
        // Never below fit.
        assertEquals(z.fitScale, z.zoomAbout(z.fit(), 0.1, Vec2(10.0, 10.0)).scale, 1e-12)
    }

    @Test
    fun thePointUnderTheFingersStaysUnderThem() {
        val z = PreviewZoom(photo, phone)
        val focus = Vec2(300.0, 1100.0)
        val v0 = z.zoomAbout(z.fit(), 8.0, Vec2(540.0, 1200.0)) // zoomed well in, room to move every way
        val under = z.screenToContent(v0, focus)
        val v1 = z.zoomAbout(v0, 1.7, focus)
        close(focus, z.contentToScreen(v1).mapPoint(under))
        val v2 = z.zoomAbout(v1, 0.8, focus)
        close(focus, z.contentToScreen(v2).mapPoint(under))
    }

    @Test
    fun panIsClampedAndCentredWhenSmaller() {
        val z = PreviewZoom(photo, phone)
        // At fit nothing moves: the picture fits across and is smaller than the screen up and down.
        assertEquals(z.fit(), z.panBy(z.fit(), 500.0, -800.0))
        // Zoomed so the picture is taller than the screen: no backdrop beyond either edge.
        val v = z.zoomAbout(z.fit(), 3.0, Vec2(540.0, 1200.0))
        val far = z.panBy(v, 1e6, 1e6)
        val m = z.contentToScreen(far)
        assertEquals(0.0, m.mapX(0.0, 0.0), 1e-6)
        assertEquals(0.0, m.mapY(0.0, 0.0), 1e-6)
        val other = z.contentToScreen(z.panBy(v, -1e6, -1e6))
        assertEquals(1080.0, other.mapX(8160.0, 0.0), 1e-6)
        assertEquals(2400.0, other.mapY(0.0, 6120.0), 1e-6)
        // Smaller than the screen on one axis only (landscape picture at 1.2x fit in portrait): centred up and down, free across.
        val w = z.zoomAbout(z.fit(), 1.2, Vec2(540.0, 1200.0))
        val p = z.panBy(w, 100.0, 300.0)
        assertEquals(3060.0, p.centre.y, 1e-6)
        assertTrue(p.centre.x < w.centre.x)
        // A pan follows the finger.
        val q = z.panBy(v, -50.0, 0.0)
        assertEquals(v.centre.x + 50.0 / v.scale, q.centre.x, 1e-6)
    }

    @Test
    fun doubleTapGoesToActualSizeAtThePointAndBackToFit() {
        val z = PreviewZoom(photo, phone)
        val at = Vec2(200.0, 1000.0)
        val under = z.screenToContent(z.fit(), at)
        val v = z.doubleTap(z.fit(), at)
        assertEquals(1.0, v.scale, 1e-12)
        close(at, z.contentToScreen(v).mapPoint(under), 1e-6)
        assertEquals(z.fit(), z.doubleTap(v, Vec2(700.0, 700.0)))
        // From any zoom above fit, back to fit.
        val pinched = z.zoomAbout(z.fit(), 2.5, at)
        assertEquals(z.fit(), z.doubleTap(pinched, at))
        // Near an edge the point stays as close as the clamp allows: the picture does not leave the screen.
        val edge = z.doubleTap(z.fit(), Vec2(5.0, 800.0))
        assertEquals(0.0, z.contentToScreen(edge).mapY(0.0, 0.0), 1e-6)
        // Fit already at 100% or more: to the maximum instead.
        val small = PreviewZoom(IntSize(600, 400), phone)
        assertEquals(1.8, small.fitScale, 1e-12)
        assertEquals(4.0, small.doubleTap(small.fit(), Vec2(540.0, 1200.0)).scale, 1e-12)
        // A capped join: 100% is the saved picture's own pixels.
        val capped = PreviewZoom(IntSize(24000, 12000), phone, actualScale = 0.5)
        assertEquals(0.5, capped.doubleTap(capped.fit(), Vec2(540.0, 1200.0)).scale, 1e-12)
    }

    @Test
    fun theEndOfAGestureSnapsToTheLimitToActualSizeAndToFit() {
        val z = PreviewZoom(photo, phone)
        val mid = Vec2(540.0, 1200.0)
        // A pinch held at 4x whose last (resampled) move overshot: 3.985 ends at 4.
        val at = z.zoomAbout(z.fit(), 100.0, mid)
        val under = z.zoomAbout(at, 0.996, mid)
        assertEquals(4.0, z.snap(under).scale, 1e-12)
        assertEquals(1.0, z.snap(z.zoomAbout(z.fit(), 1.01 / z.fitScale, mid)).scale, 1e-12)
        assertEquals(z.fitScale, z.snap(z.zoomAbout(z.fit(), 1.015, mid)).scale, 1e-12)
        // Further away nothing moves; the centre of the screen stays where it was.
        val free = z.zoomAbout(z.fit(), 2.0 / z.fitScale, Vec2(300.0, 900.0))
        assertEquals(free, z.snap(free))
        val near = z.zoomAbout(free, 1.01 / 2.0, mid)
        val snapped = z.snap(near)
        assertEquals(1.0, snapped.scale, 1e-12)
        // Across, where there is room, the centre stays; up and down the clamp of the new scale applies (1188 -> 1200).
        assertEquals(near.centre.x, snapped.centre.x, 1e-6)
        assertEquals(snapped, z.clamp(snapped))
    }

    @Test
    fun aRotationMakesANewZoomAtFit() {
        val portrait = PreviewZoom(photo, phone)
        val landscape = PreviewZoom(photo, IntSize(2400, 1080))
        assertEquals(1080.0 / 6120, landscape.fitScale, 1e-12)
        assertTrue(landscape.isFit(landscape.fit()))
        assertFalse(portrait.isFit(portrait.zoomAbout(portrait.fit(), 2.0, Vec2(540.0, 1200.0))))
        // A view from the old size clamped into the new one stays inside it.
        val old = portrait.zoomAbout(portrait.fit(), 2.0, Vec2(540.0, 1200.0))
        val c = landscape.clamp(old)
        assertTrue(c.scale >= landscape.fitScale && c.scale <= landscape.maxScale)
    }

    @Test
    fun theRegionIsTheVisiblePartSnappedAndCapped() {
        val z = PreviewZoom(photo, phone)
        // At fit: the whole picture, at the screen's scale (below 1).
        val (r0, s0) = z.regionFor(z.fit())!!
        assertEquals(0.0, r0.left, 1e-9); assertEquals(0.0, r0.top, 1e-9)
        assertEquals(8160.0, r0.right, 1e-9); assertEquals(6120.0, r0.bottom, 1e-9)
        assertEquals(z.fitScale, s0, 1e-12)
        // At 4x: a screen's worth, whole output px, at scale 1 (the saved picture's own).
        val v = z.zoomAbout(z.fit(), 100.0, Vec2(333.3, 1222.2))
        val (r, s) = z.regionFor(v)!!
        assertEquals(1.0, s, 1e-12)
        for (e in listOf(r.left, r.top, r.right, r.bottom)) assertEquals(Math.rint(e), e, 1e-9)
        val a = z.screenToContent(v, Vec2.ZERO)
        val b = z.screenToContent(v, Vec2(1080.0, 2400.0))
        assertTrue(r.left <= a.x && r.top <= a.y && r.right >= b.x && r.bottom >= b.y)
        assertTrue(r.width <= 1080 / 4.0 + 1 && r.height <= 2400 / 4.0 + 1)
        // A capped picture snaps to its saved pixels (2 output px each) and caps at 0.5.
        val capped = PreviewZoom(IntSize(24000, 12000), phone, actualScale = 0.5)
        val (rc, sc) = capped.regionFor(capped.zoomAbout(capped.fit(), 100.0, Vec2(301.0, 1201.0)))!!
        assertEquals(0.5, sc, 1e-12)
        for (e in listOf(rc.left, rc.top, rc.right, rc.bottom)) assertEquals(0.0, e % 2.0, 1e-9)
        // Nothing to render for an empty viewport.
        assertNull(PreviewZoom(photo, IntSize(0, 0)).regionFor(ZoomView(1.0, Vec2.ZERO)))
        assertNotNull(z.regionFor(z.fit()))
    }

    @Test
    fun aCappedPictureSnapsEachAxisToItsOwnSavedGrid() {
        // Review finding 4: 18000 x 6000 output capped to 13856 x 4618 (each axis by its own factor, as the export).
        val content = IntSize(18000, 6000)
        val z = PreviewZoom.forSaved(content, phone, IntSize(13856, 4618))
        val gx = 18000.0 / 13856
        val gy = 6000.0 / 4618
        // At the maximum near the far right and bottom, where one shared grid drifts most.
        val v = z.clamp(ZoomView(z.maxScale, Vec2(17800.0, 5800.0)))
        val (r, _) = z.regionFor(v)!!
        for ((name, e, g) in listOf(Triple("left", r.left, gx), Triple("right", r.right, gx), Triple("top", r.top, gy), Triple("bottom", r.bottom, gy))) {
            val k = e / g
            assertEquals("$name edge $e is not on the saved grid (${"%.4f".format(java.util.Locale.ROOT, k)} saved px)", Math.rint(k), k, 1e-6)
        }
    }

    @Test
    fun doubleTapRuleNeedsTwoQuickNearTaps() {
        fun rule() = DoubleTapRule(slopPx = 20.0, doubleTapSlopPx = 275.0, timeoutMs = 300)
        val p = Vec2(500.0, 900.0)
        // Two quick taps: the first tap's position.
        rule().apply {
            down(1, p, 0); assertNull(up(1, p, 60))
            down(2, p + Vec2(30.0, 10.0), 200); assertEquals(p, up(2, p + Vec2(30.0, 10.0), 250))
            // A third tap starts again.
            down(3, p, 320); assertNull(up(3, p, 360))
        }
        // Too slow.
        rule().apply { down(1, p, 0); up(1, p, 50); down(2, p, 400); assertNull(up(2, p, 450)) }
        // Too far apart.
        rule().apply { down(1, p, 0); up(1, p, 50); val q = p + Vec2(400.0, 0.0); down(2, q, 150); assertNull(up(2, q, 200)) }
        // A drag is not a tap, before or after.
        rule().apply { down(1, p, 0); move(1, p + Vec2(60.0, 0.0)); up(1, p + Vec2(60.0, 0.0), 80); down(2, p, 150); assertNull(up(2, p, 200)) }
        rule().apply { down(1, p, 0); up(1, p, 50); down(2, p, 150); move(2, p + Vec2(0.0, 80.0)); assertNull(up(2, p + Vec2(0.0, 80.0), 250)) }
        // A second finger (a pinch) is not a tap.
        rule().apply {
            down(1, p, 0); up(1, p, 50)
            down(2, p, 150); down(3, p + Vec2(200.0, 0.0), 160); assertNull(up(3, p + Vec2(200.0, 0.0), 220)); assertNull(up(2, p, 230))
        }
        // A system cancel forgets the first tap.
        rule().apply { down(1, p, 0); up(1, p, 50); reset(); down(2, p, 150); assertNull(up(2, p, 200)) }
    }
}
