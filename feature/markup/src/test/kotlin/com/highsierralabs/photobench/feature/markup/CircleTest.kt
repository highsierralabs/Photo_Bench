package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditSession
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ED-8 (v1.1): the circle tool's behaviour on the JVM. The picture (4000 x 3000) is fitted at a quarter into 1000 x 750 screen
 * px at (20, 30); DENSITY 2, so 12 dp = 24 px, the stroke tolerance 16 dp = 32 px, the handle's touch 24 dp = 48 px.
 */
class CircleTest {
    private val s = Affine.scale(0.25) then Affine.translate(20.0, 30.0)
    private val host = FakeHost(doc(), s)
    private val store = FieldStore()
    private val ix = interaction(host, store)
    private val blue = 0xFF1E88E5.toInt()

    private fun circle(): Mark.Circle = host.committed.marks.last() as Mark.Circle

    private fun screenRadius(m: Mark.Circle): Double = m.radius * (m.affine then s).meanScale

    private fun drag(vararg pts: Vec2) {
        assertTrue("the tool should claim ${pts[0]}", ix.claim(pts[0]))
        ix.dragStart(pts[0])
        for (p in pts.drop(1)) ix.drag(p)
        ix.dragEnd()
    }

    /** A circle dragged out to a 120 px radius at (400, 400), then selected by a tap on its ring. */
    private fun selectedCircle(): Mark.Circle {
        ix.setKind(MarkKind.CIRCLE)
        drag(Vec2(400.0, 400.0), Vec2(460.0, 400.0), Vec2(520.0, 400.0))
        ix.tap(Vec2(520.0, 400.0))
        val c = circle()
        assertEquals(c.id, store.state.selectedId)
        return c
    }

    // ------------------------------------------------------------------ placing

    @Test
    fun circleTapPlacesDefaultRadius() {
        ix.setKind(MarkKind.CIRCLE)
        assertTrue(ix.claim(Vec2(300.0, 300.0)))
        ix.tap(Vec2(300.0, 300.0))
        assertEquals("a tap places one circle: one entry", 2, host.history)
        val c = circle()
        assertTrue("centred on the tap", near(onScreen(c, s), Vec2(300.0, 300.0)))
        assertEquals("a tenth of the shorter visible side (750 px)", 75.0, screenRadius(c), 1e-9)
        assertFalse("outline by default", c.filled)
        assertEquals(MarkupStyle.DEFAULT_SHAPE_COLOUR, c.colour)
        assertEquals("width 4 units = 40 source px", 4.0 * PX_PER_UNIT, c.strokeWidth * c.affine.meanScale, 1e-9)
        assertNull(host.session.proposal)
        // Zoomed in: the picture's visible part is the viewport's 600 x 400, so the default is a tenth of the 370 px left.
        host.viewport = IntSize(600, 400)
        ix.tap(Vec2(400.0, 200.0))
        assertEquals(37.0, screenRadius(circle()), 1e-9)
    }

    @Test
    fun circleOffThePictureIsNotPlaced() {
        ix.setKind(MarkKind.CIRCLE)
        ix.tap(Vec2(500.0, 790.0))
        drag(Vec2(500.0, 800.0), Vec2(500.0, 900.0))
        assertEquals(1, host.history)
        assertTrue(host.committed.marks.isEmpty())
    }

    @Test
    fun circleDragRadiusFollowsFinger() {
        ix.setKind(MarkKind.CIRCLE)
        ix.dragStart(Vec2(400.0, 400.0))
        ix.drag(Vec2(450.0, 400.0))
        val p = host.session.proposal
        assertNotNull("the drag proposes", p)
        assertEquals(50.0, screenRadius(p!!.marks.single() as Mark.Circle), 1e-9)
        ix.drag(Vec2(400.0, 520.0))
        ix.dragEnd()
        assertEquals("one entry", 2, host.history)
        val c = circle()
        assertTrue("centred where the finger came down", near(onScreen(c, s), Vec2(400.0, 400.0)))
        assertEquals("the ring is where the finger let go", 120.0, screenRadius(c), 1e-9)
    }

    @Test
    fun shortCircleDragIsATap() {
        ix.setKind(MarkKind.CIRCLE)
        drag(Vec2(400.0, 400.0), Vec2(405.0, 400.0), Vec2(410.0, 400.0))
        assertEquals(2, host.history)
        val c = circle()
        assertTrue("placed at the down point", near(onScreen(c, s), Vec2(400.0, 400.0)))
        assertEquals("the default radius", 75.0, screenRadius(c), 1e-9)
    }

    @Test
    fun secondFingerCancelsACircle() {
        ix.setKind(MarkKind.CIRCLE)
        ix.dragStart(Vec2(400.0, 400.0))
        ix.drag(Vec2(480.0, 400.0))
        ix.cancel()
        assertEquals(1, host.history)
        assertNull(host.session.proposal)
    }

    // ------------------------------------------------------------------ the handle

    @Test
    fun circleHandleResizesRadiusNotAffine() {
        val c = selectedCircle()
        val h = host.history
        val hd = ix.handle()!!
        assertTrue("the handle is on the ring's right", near(hd, Vec2(520.0, 400.0), 1e-6))
        // Taken 2 px off the handle's centre; the radius follows the change of distance, not the finger's absolute place.
        drag(hd + Vec2(2.0, 0.0), hd + Vec2(30.0, 0.0), hd + Vec2(62.0, 0.0))
        assertEquals("one entry", h + 1, host.history)
        val r = circle()
        assertEquals(180.0, screenRadius(r), 1e-9)
        assertEquals("the affine is untouched", c.affine, r.affine)
        assertEquals("the stroke keeps its width", c.strokeWidth, r.strokeWidth, 0.0)
        assertEquals("still selected", c.id, store.state.selectedId)
        // Dragged into the centre: the smallest radius, 6 dp (12 px) on screen.
        val hd2 = ix.handle()!!
        drag(hd2, Vec2(450.0, 400.0), Vec2(400.0, 400.0))
        assertEquals(12.0, screenRadius(circle()), 1e-9)
        assertEquals(h + 2, host.history)
        // Undo each step.
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals(180.0, screenRadius(circle()), 1e-9)
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals(120.0, screenRadius(circle()), 1e-9)
    }

    @Test
    fun circleHandleReversedDrag() {
        selectedCircle()
        val h = host.history
        val hd = ix.handle()!!
        // In through the centre and out the other side: the radius is the finger's distance from the centre again.
        drag(hd, Vec2(460.0, 400.0), Vec2(400.0, 400.0), Vec2(350.0, 400.0), Vec2(300.0, 400.0))
        assertEquals(h + 1, host.history)
        assertEquals(100.0, screenRadius(circle()), 1e-9)
        // Slow: many small moves outward, one entry, the radius where the finger stops.
        val hd2 = ix.handle()!!
        val pts = (0..60).map { hd2 + Vec2(it * 0.5, 0.0) }
        drag(*pts.toTypedArray())
        assertEquals(h + 2, host.history)
        assertEquals(130.0, screenRadius(circle()), 1e-9)
        // A second finger mid-resize: nothing committed, the proposal gone.
        val hd3 = ix.handle()!!
        ix.dragStart(hd3)
        ix.drag(hd3 + Vec2(40.0, 0.0))
        ix.cancel()
        assertEquals(h + 2, host.history)
        assertNull(host.session.proposal)
        assertEquals(130.0, screenRadius(circle()), 1e-9)
    }

    @Test
    fun tapOnHandleKeepsSelection() {
        val c = selectedCircle()
        val hd = ix.handle()!!
        // 40 px outside the ring: off the circle (tolerance 32 + 5 half stroke), on the handle's 48 px.
        ix.tap(hd + Vec2(40.0, 0.0))
        assertEquals(c.id, store.state.selectedId)
        assertEquals(2, host.history)
    }

    @Test
    fun handleMovesToASideOnThePicture() {
        // A circle whose right edge is past the picture's right side: the handle goes to the left.
        ix.setKind(MarkKind.CIRCLE)
        drag(Vec2(950.0, 400.0), Vec2(1050.0, 400.0))
        ix.tap(Vec2(850.0, 400.0))
        assertNotNull(store.state.selectedId)
        assertTrue(near(ix.handle()!!, Vec2(850.0, 400.0), 1e-6))
    }

    // ------------------------------------------------------------------ move, restyle, delete

    @Test
    fun circleMoves() {
        val c = selectedCircle()
        val h = host.history
        // From the ring's top.
        drag(Vec2(400.0, 280.0), Vec2(420.0, 300.0), Vec2(450.0, 330.0))
        assertEquals(h + 1, host.history)
        val m = circle()
        assertTrue(near(onScreen(m, s), Vec2(450.0, 450.0), 1e-6))
        assertEquals("a move keeps the radius", c.radius, m.radius, 0.0)
        // From inside its outline (its centre): moves it too (M-3), no new circle.
        drag(Vec2(450.0, 450.0), Vec2(430.0, 450.0), Vec2(400.0, 450.0))
        assertEquals(h + 2, host.history)
        assertEquals(1, host.committed.marks.size)
        assertTrue(near(onScreen(circle(), s), Vec2(400.0, 450.0), 1e-6))
        host.undo(); ix.onCommittedChanged(host.committed)
        assertTrue(near(onScreen(circle(), s), Vec2(450.0, 450.0), 1e-6))
    }

    @Test
    fun circleRestyleColourWidthFill() {
        val c = selectedCircle()
        var h = host.history
        ix.pickColour(blue)
        assertEquals("colour: one entry", ++h, host.history)
        assertEquals(blue, circle().colour)
        ix.setWidth(12.0)
        assertEquals("a slider move only proposes", h, host.history)
        ix.sizeFinished()
        assertEquals("width: one entry", ++h, host.history)
        assertEquals(12.0 * PX_PER_UNIT, circle().strokeWidth * circle().affine.meanScale, 1e-9)
        assertEquals(12, ix.sizeShown(circle()))
        ix.setFilled(true)
        assertEquals("fill: one entry", ++h, host.history)
        assertTrue(circle().filled)
        assertEquals("a restyle keeps the size", c.radius, circle().radius, 0.0)
        assertTrue("the fill is the style of new circles", store.state.style.circleFilled)
        assertEquals("the colour is the style of new shapes", blue, store.state.style.shapeColour)
        ix.setFilled(true)
        assertEquals("the same fill again is no entry", h, host.history)
        // Each undone by one undo.
        host.undo(); ix.onCommittedChanged(host.committed)
        assertFalse(circle().filled)
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals(c.strokeWidth, circle().strokeWidth, 0.0)
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals(c.colour, circle().colour)
        assertEquals(c, circle())
    }

    @Test
    fun fillStyleCarriesToNewCircles() {
        ix.setKind(MarkKind.CIRCLE)
        assertTrue(ix.editsCircle)
        ix.setFilled(true)
        assertEquals("nothing selected: no entry", 1, host.history)
        ix.tap(Vec2(300.0, 300.0))
        assertTrue(circle().filled)
        // The style is remembered by the next session of the tool (M-5).
        val memory = StyleMemory()
        val a = interaction(host, FieldStore(), memory)
        a.setKind(MarkKind.CIRCLE)
        a.setFilled(true)
        val b = interaction(host, FieldStore(memory.startState()), memory)
        b.setKind(MarkKind.CIRCLE)
        b.tap(Vec2(700.0, 500.0))
        assertTrue(circle().filled)
        assertFalse("Arrow chosen: no fill row", interaction(host).editsCircle)
    }

    @Test
    fun deleteCircleAndUndo() {
        val c = selectedCircle()
        val h = host.history
        ix.delete()
        assertEquals(h + 1, host.history)
        assertTrue(host.committed.marks.isEmpty())
        assertNull(store.state.selectedId)
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals(c, host.committed.marks.single())
    }

    @Test
    fun tapInsideALargeRingSelectsItButNotWithText() {
        // v1.1 fix (P 2.1): the inside of an outline ring selects it with every kind but Text, where a tap begins a text.
        ix.setKind(MarkKind.CIRCLE)
        drag(Vec2(400.0, 400.0), Vec2(600.0, 400.0))
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(400.0, 400.0))
        assertNull("with Text chosen the inside of a 200 px ring is not the ring", store.state.selectedId)
        assertNotNull("a text begins there", store.state.draft)
        ix.done()
        ix.tap(Vec2(600.0, 410.0))
        assertNotNull("its ring is", store.state.selectedId)
        ix.done()
        ix.setKind(MarkKind.ARROW)
        ix.tap(Vec2(400.0, 400.0))
        assertEquals("with Arrow chosen the inside selects it", circle().id, store.state.selectedId)
    }

    // ------------------------------------------------------------------ state and the session

    @Test
    fun circleSurvivesToolStateCodec() {
        val st = ToolState(MarkKind.CIRCLE, MarkupStyle(circleFilled = true, width = 7.0), 42L, null)
        val enc = ToolStateCodec.encode(st)
        assertEquals(st, ToolStateCodec.decode(enc))
        // A version 1 list (no fill) still decodes, with fill off.
        val v1 = ArrayList(enc).apply { removeAt(8); set(0, "1") }
        assertEquals(st.copy(style = st.style.copy(circleFilled = false)), ToolStateCodec.decode(v1))
        // A text draft after the fill.
        val draft = TextDraft(Mark.Text(3, Affine.translate(5.0, 6.0), 7, 1.0, "a\nb", 30.0, com.highsierralabs.photobench.core.model.Backing.BOX), true)
        val st2 = st.copy(draft = draft)
        assertEquals(st2, ToolStateCodec.decode(ToolStateCodec.encode(st2)))
    }

    @Test
    fun circlesRoundTripThroughTheSession() {
        val sel = selectedCircle()
        ix.setFilled(true)
        ix.setKind(MarkKind.CIRCLE)
        ix.tap(Vec2(800.0, 600.0))
        val history = host.session.history
        val back = SessionCodec.decodeEditHistory(SessionCodec.encodeEditHistory(history))
        assertEquals(history, back)
        val restored = EditSession.of(back.present)
        assertEquals(host.committed, restored.committed)
        assertEquals(2, restored.committed.marks.count { it is Mark.Circle })
        assertTrue((restored.committed.marks.first { it.id == sel.id } as Mark.Circle).filled)
    }

    // ------------------------------------------------------------------ hit-test and geometry

    private val tol = MarkupInteraction.STROKE_TOLERANCE_DP * DENSITY // 32 px

    private fun hits(m: Mark, p: Vec2): Boolean = MarkHitTest.hits(m, s, p, tol, tol / 2, FakeMeasure, FAKE_BASELINE)

    /** A circle at screen (400, 400), radius r and stroke w in screen px. */
    private fun ringAt(rPx: Double, wPx: Double = 10.0, filled: Boolean = false, a: Affine? = null): Mark.Circle =
        Mark.Circle(1, a ?: SizeConversion.placement(s, Vec2(400.0, 400.0))!!, 0xFF00FFFF.toInt(), wPx * 4, rPx * 4, filled)

    @Test
    fun outlineCircleHitOnRing() {
        val m = ringAt(100.0)
        assertTrue(hits(m, Vec2(500.0, 400.0)))
        assertTrue("within 32 + 5", hits(m, Vec2(536.0, 400.0)))
        assertTrue(hits(m, Vec2(400.0, 300.0 + 36.0)))
        assertFalse(hits(m, Vec2(540.0, 400.0)))
    }

    @Test
    fun outlineCircleInsideNotHit() {
        assertFalse(hits(ringAt(100.0), Vec2(400.0, 400.0)))
        assertFalse(hits(ringAt(100.0), Vec2(450.0, 400.0)))
    }

    @Test
    fun smallRingHitInside() {
        assertTrue("a 20 px ring is hit at its centre", hits(ringAt(20.0), Vec2(400.0, 400.0)))
    }

    @Test
    fun filledCircleHitInside() {
        val m = ringAt(100.0, filled = true)
        assertTrue(hits(m, Vec2(400.0, 400.0)))
        assertTrue(hits(m, Vec2(450.0, 420.0)))
        assertTrue("outer edge 105, plus 32", hits(m, Vec2(537.0, 400.0)))
        assertFalse(hits(m, Vec2(538.0, 400.0)))
    }

    @Test
    fun stretchedCircleHitOnItsEllipse() {
        // A later unlocked resize stretched it twice as wide (D-25): its ring on screen is an ellipse 200 by 100 px.
        val a = SizeConversion.placement(s, Vec2(400.0, 400.0))!!
        val stretched = Affine.translate(-a.tx, -a.ty) then Affine(2.0, 0.0, 0.0, 0.0, 1.0, 0.0) then Affine.translate(a.tx, a.ty)
        val m = ringAt(100.0, a = a then stretched)
        assertTrue("on the ellipse's long side", hits(m, Vec2(600.0, 400.0)))
        assertTrue("on its short side", hits(m, Vec2(400.0, 500.0)))
        assertFalse("where the unstretched ring would be", hits(m, Vec2(500.0, 400.0)))
    }

    @Test
    fun circleBoundsIncludeHalfStroke() {
        val m = Mark.Circle(1, Affine.translate(10.0, 10.0), 0, 6.0, 50.0, false)
        val b = MarkGeometry.bounds(m, FakeMeasure, FAKE_BASELINE)
        assertEquals(-53.0, b.left, 0.0)
        assertEquals(-53.0, b.top, 0.0)
        assertEquals(53.0, b.right, 0.0)
        assertEquals(53.0, b.bottom, 0.0)
        assertEquals("a fill reaches the same edge", b, MarkGeometry.bounds(m.copy(filled = true), FakeMeasure, FAKE_BASELINE))
    }
}
