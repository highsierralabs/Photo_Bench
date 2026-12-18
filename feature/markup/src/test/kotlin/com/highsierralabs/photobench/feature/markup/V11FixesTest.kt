package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version 1.1 fixes after the second stranger's report (plans/T06-markup.md §5, "Version 1.1 fixes and polish"). The
 * picture (4000 x 3000) is fitted at a quarter into 1000 x 750 screen px at (20, 30), so it spans (20, 30) to (1020, 780);
 * DENSITY 2: the stroke tolerance is 32 px, a 4-unit stroke 10 px on screen (half 5).
 */
class V11FixesTest {
    private val s = Affine.scale(0.25) then Affine.translate(20.0, 30.0)
    private val host = FakeHost(doc(), s)
    private val store = FieldStore()
    private val ix = interaction(host, store)

    private fun circle(): Mark.Circle = host.committed.marks.last() as Mark.Circle
    private fun screenRadius(m: Mark.Circle): Double = m.radius * (m.affine then s).meanScale

    private fun drag(vararg pts: Vec2) {
        assertTrue("the tool should claim ${pts[0]}", ix.claim(pts[0]))
        ix.dragStart(pts[0])
        for (p in pts.drop(1)) ix.drag(p)
        ix.dragEnd()
    }

    /** A committed outline circle centred at a screen point with a screen radius, 10 px stroke. */
    private fun addRing(centre: Vec2, rPx: Double, filled: Boolean = false): Mark.Circle {
        val a = SizeConversion.placement(s, centre)!!
        val m = Mark.Circle(host.committed.nextMarkId(), a, 0xFF00FFFF.toInt(), 40.0, rPx * 4, filled)
        host.commit(host.committed.copy(marks = host.committed.marks + m))
        return m
    }

    // ------------------------------------------------------------------ R1 [1.5]: a circle the user cannot see

    @Test
    fun hugeCircleDragIsCapped() {
        ix.setKind(MarkKind.CIRCLE)
        // From (400, 400) far past the picture: the finger is 1414 px from the centre.
        drag(Vec2(400.0, 400.0), Vec2(900.0, 900.0), Vec2(1400.0, 1400.0))
        assertEquals("one entry", 2, host.history)
        val c = circle()
        // The farthest of the four handle places that stays on the picture: the right one, 620 px away.
        assertEquals("the radius is capped so the ring crosses the picture", 620.0, screenRadius(c), 1e-9)
        ix.tap(Vec2(1020.0, 400.0))
        assertEquals("its ring can be tapped", c.id, store.state.selectedId)
        assertTrue("its handle is on the picture", ix.handle()!!.x <= 1020.0 + 1e-6)
        // The proposal during the drag is capped too.
        ix.done()
        ix.dragStart(Vec2(500.0, 500.0))
        ix.drag(Vec2(1500.0, 500.0))
        val p = host.session.proposal!!.marks.last() as Mark.Circle
        assertEquals(520.0, screenRadius(p), 1e-9)
        ix.cancel()
    }

    @Test
    fun resizeIsCapped() {
        ix.setKind(MarkKind.CIRCLE)
        drag(Vec2(400.0, 400.0), Vec2(460.0, 400.0), Vec2(520.0, 400.0))
        ix.tap(Vec2(520.0, 400.0))
        val hd = ix.handle()!!
        // The handle dragged 980 px further out: capped at 620 px (to the picture's right edge).
        drag(hd, hd + Vec2(500.0, 0.0), hd + Vec2(980.0, 0.0))
        assertEquals(620.0, screenRadius(circle()), 1e-9)
        assertTrue("the handle stays on the picture", near(ix.handle()!!, Vec2(1020.0, 400.0), 1e-6))
        assertEquals("one entry each", 3, host.history)
    }

    @Test
    fun circleWithRingOutsideIsSelectedFromInside() {
        // A ring wholly outside the picture whose disc covers it (as a later crop or move can leave one).
        val big = addRing(Vec2(520.0, 405.0), 2000.0)
        ix.setKind(MarkKind.ARROW)
        ix.tap(Vec2(500.0, 400.0))
        assertEquals("a tap inside it selects it", big.id, store.state.selectedId)
        ix.done()
        ix.setKind(MarkKind.CIRCLE)
        val h = host.history
        ix.tap(Vec2(700.0, 300.0))
        assertEquals("with Circle chosen too, and no new circle", big.id, store.state.selectedId)
        assertEquals(h, host.history)
        ix.delete()
        assertTrue("and it can be deleted", host.committed.marks.isEmpty())
    }

    // ------------------------------------------------------------------ P [2.1]: a tap inside a ring

    @Test
    fun tapInsideARingSelectsIt() {
        val outer = addRing(Vec2(400.0, 400.0), 200.0)
        val inner = addRing(Vec2(420.0, 400.0), 80.0)
        ix.setKind(MarkKind.CIRCLE)
        val h = host.history
        ix.tap(Vec2(400.0, 400.0))
        assertEquals("inside both: the smaller is selected", inner.id, store.state.selectedId)
        assertEquals("no circle stacked on it", h, host.history)
        ix.tap(Vec2(300.0, 400.0))
        assertEquals("inside the outer only, with the inner selected: the outer", outer.id, store.state.selectedId)
        ix.tap(Vec2(900.0, 700.0))
        assertNull("a tap on empty space deselects", store.state.selectedId)
        ix.tap(Vec2(900.0, 700.0))
        assertEquals("then places a new circle", h + 1, host.history)
        // A drag inside a ring still draws: circles can be nested.
        drag(Vec2(400.0, 400.0), Vec2(430.0, 400.0), Vec2(450.0, 400.0))
        assertEquals(h + 2, host.history)
        // With Text chosen, a tap inside a ring begins a text there.
        ix.done()
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(250.0, 450.0))
        assertNull(store.state.selectedId)
        assertNotNull(store.state.draft)
        // A mark inside the ring is still reached first.
        ix.done()
        ix.setKind(MarkKind.LINE)
        drag(Vec2(300.0, 300.0), Vec2(340.0, 300.0), Vec2(380.0, 300.0))
        val line = host.committed.marks.last()
        ix.tap(Vec2(340.0, 302.0))
        assertEquals(line.id, store.state.selectedId)
    }

    // ------------------------------------------------------------------ P [2.2]: crossing rings

    @Test
    fun crossingRingsPickTheNearest() {
        val small = addRing(Vec2(700.0, 400.0), 60.0)
        val big = addRing(Vec2(400.0, 400.0), 300.0) // drawn last: topmost
        ix.setKind(MarkKind.ARROW)
        // On the small ring, 25 px inside the big ring: within both bands (37 px).
        ix.tap(Vec2(670.0, 400.0 - 51.96))
        assertEquals("the nearer ring: the small one", small.id, store.state.selectedId)
        ix.done()
        // On the big ring, 23 px off the small one: the big one.
        ix.tap(Vec2(688.37, 317.31))
        assertEquals(big.id, store.state.selectedId)
    }

    // ------------------------------------------------------------------ P [3.5]: new text near an edge

    @Test
    fun newTextNearTheEdgeStaysInside() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(30.0, 200.0))
        ix.editText("Hello Bench")
        fun box(): com.highsierralabs.photobench.core.model.RectD {
            val m = store.state.draft!!.mark
            return MarkHitTest.boundsOf(MarkHitTest.quad(MarkGeometry.bounds(m, FakeMeasure, FAKE_BASELINE), m.affine then s))
        }
        assertTrue("starts inside the picture's left edge: ${box()}", box().left >= 20.0 - 1e-6)
        ix.done()
        val t = host.committed.marks.last() as Mark.Text
        val b = MarkHitTest.boundsOf(MarkHitTest.quad(MarkGeometry.bounds(t, FakeMeasure, FAKE_BASELINE), t.affine then s))
        assertTrue("committed where it was shown", b.left >= 20.0 - 1e-6)
        // Near the right edge: ends inside it.
        ix.tap(Vec2(1010.0, 600.0))
        ix.editText("Photo Bench")
        assertTrue(box().right <= 1020.0 + 1e-6)
        assertTrue(box().left >= 20.0 - 1e-6)
        // In the middle a text stays centred on the tap.
        ix.done()
        ix.tap(Vec2(520.0, 450.0))
        ix.editText("Mid")
        assertTrue(near(onScreen(store.state.draft!!.mark, s), Vec2(520.0, 450.0), 1e-6))
    }
}
