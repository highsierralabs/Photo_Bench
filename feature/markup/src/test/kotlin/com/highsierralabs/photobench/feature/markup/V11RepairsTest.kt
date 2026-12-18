package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The version 1.1 review repairs (plans/T06-markup.md §5, "Version 1.1 review repairs"), review round 1, finding 4: a
 * selected circle's resize handle must sit on the visible part of its ring, at any angle, not only at the four places on
 * the circle's local axes.
 */
class V11RepairsTest {
    private fun within(r: RectD, p: Vec2, e: Double = MarkupInteraction.ON_EDGE_PX): Boolean =
        p.x >= r.left - e && p.x <= r.right + e && p.y >= r.top - e && p.y <= r.bottom + e

    private fun drag(ix: MarkupInteraction, vararg pts: Vec2) {
        assertTrue("the tool should claim ${pts[0]}", ix.claim(pts[0]))
        ix.dragStart(pts[0])
        for (p in pts.drop(1)) ix.drag(p)
        ix.dragEnd()
    }

    /**
     * The finding's case: a 1000 x 1000 picture, an outline circle at (500, 500) with radius 400, cropped to (700, 700) to
     * (900, 900) and shown at 5x, so the crop fills (40, 100) to (1040, 1100) on screen. Only an arc of the ring is visible,
     * from (846.4, 700) to (700, 846.4); the four axis places are all outside the crop.
     */
    @Test
    fun handleOnTheVisibleArcAfterACrop() {
        val d0 = doc(1000, 1000).let { it.copy(geometry = it.geometry.copy(crop = RectD(700.0, 700.0, 900.0, 900.0), cropAuto = false)) }
        val s = d0.sourceToOutput() then Affine.scale(5.0) then Affine.translate(40.0, 100.0)
        val host = FakeHost(d0, s).apply { viewport = IntSize(1080, 1500) }
        val store = FieldStore()
        val ix = interaction(host, store)
        val ring = Mark.Circle(1, Affine.translate(500.0, 500.0), 0xFF00FFFF.toInt(), 4.0, 400.0, false)
        host.commit(host.committed.copy(marks = listOf(ring)))
        val vis = RectD(40.0, 100.0, 1040.0, 1100.0)
        val inset = RectD(60.0, 120.0, 1020.0, 1080.0)
        val centre = s.mapPoint(Vec2(500.0, 500.0))
        val q = 400.0 / sqrt(2.0)

        // The visible arc near (783, 783) selects the circle.
        ix.setKind(MarkKind.ARROW)
        val arcMiddle = s.mapPoint(Vec2(500.0 + q, 500.0 + q))
        ix.tap(arcMiddle)
        assertEquals("the visible arc selects the circle", ring.id, store.state.selectedId)

        // Its handle is on the visible picture and on the ring: the middle of the visible arc.
        val hd = ix.handle()!!
        assertTrue("the handle is on the visible picture: $hd", within(vis, hd))
        assertEquals("the handle is on the ring", 2000.0, (hd - centre).length, 1e-6)
        assertTrue("the handle is the middle of the visible arc: $hd", near(hd, arcMiddle, 1e-6))

        // Dragged 60 px outward along the radius: the radius grows by 60 / 5 source px, the affine stays, one entry.
        val h = host.history
        val out = (hd - centre) * (1.0 / (hd - centre).length)
        drag(ix, hd, hd + out * 30.0, hd + out * 60.0)
        val c1 = host.committed.marks.single() as Mark.Circle
        assertEquals(412.0, c1.radius, 1e-9)
        assertEquals("the affine is untouched", ring.affine, c1.affine)
        assertEquals("one entry", h + 1, host.history)
        assertTrue("the handle stays on the visible picture", within(vis, ix.handle()!!))

        // Far outward: the ring still crosses the visible picture (at most the crop's far corner, 565.7 from the centre).
        val hd2 = ix.handle()!!
        drag(ix, hd2, hd2 + out * 2000.0, hd2 + out * 5000.0)
        val c2 = host.committed.marks.single() as Mark.Circle
        assertTrue("the ring still reaches the visible picture: ${c2.radius}", c2.radius <= 400.0 * sqrt(2.0) + 1e-9)
        assertTrue("the handle stays on the visible picture: ${ix.handle()}", within(vis, ix.handle()!!))
        // Not only touching the far corner: an arc of the ring stays in sight, the handle well inside the picture.
        assertTrue("an arc stays in sight: ${ix.handle()}", within(inset, ix.handle()!!, 0.0))

        // Reversed, far inward: the ring still crosses it (at least the near corner, 282.8 from the centre).
        val hd3 = ix.handle()!!
        drag(ix, hd3, hd3 - out * 2000.0, hd3 - out * 5000.0)
        val c3 = host.committed.marks.single() as Mark.Circle
        assertTrue("the ring still reaches the visible picture: ${c3.radius}", c3.radius >= 200.0 * sqrt(2.0) - 1e-9)
        assertTrue("the handle stays on the visible picture: ${ix.handle()}", within(vis, ix.handle()!!))
        assertTrue("an arc stays in sight: ${ix.handle()}", within(inset, ix.handle()!!, 0.0))
        assertEquals("one entry each", h + 3, host.history)
    }

    /** The sibling: no crop, but zoomed so the viewport shows only that corner of the picture; the handle is in the viewport. */
    @Test
    fun handleOnTheVisibleArcWhenZoomed() {
        val d0 = doc(1000, 1000)
        val s = Affine.translate(-700.0, -700.0) then Affine.scale(5.0) then Affine.translate(40.0, 100.0)
        val host = FakeHost(d0, s).apply { viewport = IntSize(1080, 1200) }
        val store = FieldStore()
        val ix = interaction(host, store)
        val ring = Mark.Circle(1, Affine.translate(500.0, 500.0), 0xFF00FFFF.toInt(), 4.0, 400.0, false)
        host.commit(host.committed.copy(marks = listOf(ring)))
        val view = RectD(0.0, 0.0, 1080.0, 1200.0)
        ix.setKind(MarkKind.ARROW)
        val q = 400.0 / sqrt(2.0)
        ix.tap(s.mapPoint(Vec2(500.0 + q, 500.0 + q)))
        assertEquals(ring.id, store.state.selectedId)
        val hd = ix.handle()!!
        assertTrue("the handle is in the viewport: $hd", within(view, hd))
        assertEquals("the handle is on the ring", 2000.0, (hd - s.mapPoint(Vec2(500.0, 500.0))).length, 1e-6)
    }
}
