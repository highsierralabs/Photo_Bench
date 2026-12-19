package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ED-12 (v1.3): the text rotate handle on the JVM. The picture (4000 x 3000) is fitted at a quarter into 1000 x 750 screen
 * px at (20, 30); DENSITY 2, so the handle's touch is 48 px and its stem 56 px. Angles are screen angles in degrees, y down
 * (clockwise positive), as Affine.rotateDegrees.
 */
class RotateTest {
    private val s0 = Affine.scale(0.25) then Affine.translate(20.0, 30.0)
    private val host = FakeHost(doc(), s0)
    private val store = FieldStore()
    private val ix = interaction(host, store)
    private val red = 0xFFE53935.toInt()

    /** A committed text "Hello world" (size 100 local: 25 px tall on screen) centred at screen point q, selected by a tap. */
    private fun selectedText(q: Vec2 = Vec2(500.0, 400.0), content: String = "Hello world"): Mark.Text {
        val a = SizeConversion.placement(host.s, q)!!
        val d = host.committed
        val t = Mark.Text(d.nextMarkId(), a, red, 1.0, content, 100.0, Backing.OUTLINE)
        host.commit(d.copy(marks = d.marks + t))
        ix.tap(q)
        assertEquals("the tap selects the text", t.id, store.state.selectedId)
        return t
    }

    private fun text(): Mark.Text = host.committed.marks.filterIsInstance<Mark.Text>().last()

    private fun centre(m: Mark): Vec2 = (m.affine then host.s).mapPoint(Vec2.ZERO)

    private fun angle(m: Mark): Double = MarkupInteraction.screenAngleDeg((m.affine then host.s).mapVector(Vec2(1.0, 0.0)))

    /** a - b as an angle in (-180, 180]. */
    private fun diff(a: Double, b: Double): Double {
        var d = (a - b) % 360.0
        if (d <= -180.0) d += 360.0
        if (d > 180.0) d -= 360.0
        return d
    }

    /** The finger takes the handle and goes round the text's centre by [deg] (screen), in [steps] moves, then lifts. */
    private fun turn(deg: Double, steps: Int = 12, lift: Boolean = true) {
        val h = ix.rotateHandle() ?: throw AssertionError("no rotate handle")
        val c = centre(text())
        assertTrue("the tool claims the handle", ix.claim(h))
        ix.dragStart(h)
        for (i in 1..steps) ix.drag(Affine.rotateDegrees(deg * i / steps, c.x, c.y).mapPoint(h))
        if (lift) ix.dragEnd()
    }

    @Test
    fun dragTurnsAboutTheCentre() {
        val t = selectedText()
        val h0 = host.history
        val hd = ix.rotateHandle()!!
        assertTrue("the handle is above the text on its stem", hd.y < centre(t).y - 56.0 && kotlin.math.abs(hd.x - centre(t).x) < 1e-6)
        turn(45.0, lift = false)
        assertNotNull("the turn is proposed live", host.session.proposal)
        // (review-10 finding 10) What is shown while the finger is down is the turned text, not the original.
        val held = host.shown.marks.first { it.id == t.id }
        assertEquals("the shown text has turned while held", 45.0, angle(held), 1e-6)
        assertEquals("nothing committed during the drag", h0, host.history)
        ix.dragEnd()
        assertEquals("one entry", h0 + 1, host.history)
        val r = text()
        assertEquals(45.0, angle(r), 1e-6)
        assertTrue("the centre stays", near(centre(r), centre(t), 1e-6))
        assertEquals("the size on screen stays", (t.affine then host.s).meanScale, (r.affine then host.s).meanScale, 1e-9)
        assertEquals(t.size, r.size, 0.0)
        assertEquals(t.content, r.content)
        assertEquals(t.backing, r.backing)
        assertEquals("still selected", t.id, store.state.selectedId)
        // The handle turned with the text: 45 degrees about the centre from where it was.
        val c = centre(r)
        assertEquals(45.0, diff(MarkupInteraction.screenAngleDeg(ix.rotateHandle()!! - c), MarkupInteraction.screenAngleDeg(hd - c)), 1e-6)
        // The draft shows the turned text (so a Done or a restyle does not put the old angle back).
        assertEquals(r, ix.selectedMark())
        ix.done()
        assertEquals(r, text())
    }

    @Test
    fun snapsLevelFromBothSides() {
        selectedText()
        turn(3.0)
        assertEquals("3 degrees off level snaps to level", 0.0, angle(text()), 1e-9)
        turn(-3.0)
        assertEquals("-3 degrees snaps to level", 0.0, angle(text()), 1e-9)
        turn(5.0)
        assertEquals("5 degrees does not snap", 5.0, angle(text()), 1e-6)
        turn(-8.5)
        assertEquals("-3.5 degrees (from 5, by -8.5) snaps", 0.0, angle(text()), 1e-9)
    }

    @Test
    fun snapsAt90() {
        selectedText()
        turn(87.0)
        assertEquals(90.0, angle(text()), 1e-9)
        turn(10.0)
        assertEquals(100.0, angle(text()), 1e-6)
        turn(83.0)
        assertEquals("183 snaps to 180", 180.0, kotlin.math.abs(angle(text())), 1e-9)
        turn(-185.0)
        assertEquals("-5 does not snap", -5.0, angle(text()), 1e-6)
        turn(-82.0)
        assertEquals("-87 snaps to -90", -90.0, angle(text()), 1e-9)
    }

    @Test
    fun flippedPictureFollowsTheFinger() {
        selectedText()
        // The picture is flipped after the text was placed: the text is mirrored on screen (D-03).
        host.s = s0 then Affine.mirrorX(1040.0)
        ix.onCommittedChanged(host.committed)
        val t = text()
        assertTrue("the text is mirrored on screen", (t.affine then host.s).det < 0)
        val a0 = angle(t)
        val c0 = centre(t)
        turn(30.0)
        val r = text()
        assertEquals("the text turns the way the finger went", 30.0, diff(angle(r), a0), 1e-6)
        assertTrue(near(centre(r), c0, 1e-6))
        assertTrue("still mirrored", (r.affine then host.s).det < 0)
        turn(-33.0)
        assertEquals("level again: snapped", 0.0, diff(angle(text()), a0), 1e-9)
    }

    @Test
    fun turnedPictureFollowsTheFinger() {
        selectedText()
        // A quarter turn and +7 degrees of straightening after the text was placed: it shows at 97 degrees.
        host.s = s0 then Affine.rotateDegrees(97.0, 520.0, 405.0)
        val t = text()
        assertEquals(97.0, angle(t), 1e-6)
        turn(20.0)
        assertEquals(117.0, angle(text()), 1e-6)
        turn(-24.0)
        assertEquals("93 snaps to 90 on screen", 90.0, angle(text()), 1e-9)
        assertEquals((t.affine then host.s).meanScale, (text().affine then host.s).meanScale, 1e-9)
    }

    @Test
    fun oneStepAndUndo() {
        val t = selectedText()
        val h0 = host.history
        turn(60.0)
        val r = text()
        assertEquals(h0 + 1, host.history)
        host.undo(); ix.onCommittedChanged(host.committed)
        assertEquals("one undo takes the whole turn back", t, text())
        host.redo(); ix.onCommittedChanged(host.committed)
        assertEquals(r, text())
        // A slow, reversed drag (out 50 degrees and back to 20): only where the finger ends counts, one entry.
        val h1 = host.history
        val hd = ix.rotateHandle()!!
        val c = centre(text())
        ix.dragStart(hd)
        for (d in listOf(10.0, 25.0, 40.0, 50.0, 40.0, 30.0, 20.0)) ix.drag(Affine.rotateDegrees(d, c.x, c.y).mapPoint(hd))
        ix.dragEnd()
        assertEquals(h1 + 1, host.history)
        assertEquals(80.0, angle(text()), 1e-6)
    }

    @Test
    fun secondFingerCommitsNothing() {
        val t = selectedText()
        val h0 = host.history
        turn(40.0, lift = false)
        ix.cancel()
        assertEquals(h0, host.history)
        assertNull(host.session.proposal)
        assertEquals(t, text())
    }

    @Test
    fun typedTextIsCommittedBeforeTheTurn() {
        selectedText()
        val h0 = host.history
        ix.editText("Hello there")
        turn(30.0)
        assertEquals("the typing and the turn: two entries", h0 + 2, host.history)
        assertEquals("Hello there", text().content)
        assertEquals(30.0, angle(text()), 1e-6)
    }

    @Test
    fun handleMovesOffAnEdge() {
        // A text near the picture's top edge (y 30): the top place would be above the picture, so the handle goes below.
        val t = selectedText(Vec2(500.0, 60.0))
        val hd = ix.rotateHandle()!!
        assertTrue("the handle is below the text: $hd", hd.y > centre(t).y + 56.0)
        turn(-90.0)
        assertEquals(-90.0, angle(text()), 1e-9)
        // After the lift the handle stays where the finger left it (right of the centre), not on the text's top (now left).
        val after = ix.rotateHandle()!!
        val c = centre(text())
        assertTrue("the handle hopped away from the finger: $after", after.x > c.x + 56.0 && kotlin.math.abs(after.y - c.y) < 1e-6)
    }

    @Test
    fun newDraftAndCircleHaveNoRotateHandle() {
        ix.setKind(MarkKind.TEXT)
        ix.tap(Vec2(500.0, 400.0))
        ix.editText("Hi")
        assertNotNull(store.state.draft)
        assertNull("a text being typed has no rotate handle", ix.rotateHandle())
        ix.done()
        ix.tap(Vec2(500.0, 400.0))
        assertNotNull("selected after Done, it has one", ix.rotateHandle())
        ix.done()
        // A selected circle keeps its resize handle and gets no rotate handle.
        ix.setKind(MarkKind.CIRCLE)
        ix.dragStart(Vec2(300.0, 600.0)); ix.drag(Vec2(380.0, 600.0)); ix.dragEnd()
        ix.tap(Vec2(380.0, 600.0))
        assertTrue(store.state.selectedId != null)
        assertNotNull(ix.handle())
        assertNull(ix.rotateHandle())
        assertEquals(ix.handle(), ix.anyHandle())
    }

    @Test
    fun turnedTextHitAndMove() {
        val t = selectedText()
        turn(90.0)
        val c = centre(text())
        ix.done()
        assertNull(store.state.selectedId)
        // The wide text now stands tall: a tap 60 px below its centre is on it, 60 px to its side is not.
        ix.tap(c + Vec2(60.0, 0.0))
        assertNull("beside the turned text: nothing", store.state.selectedId)
        ix.tap(c + Vec2(0.0, 60.0))
        assertEquals("along the turned text: selected", t.id, store.state.selectedId)
        val q = ix.selectionQuad(ix.selectedMark()!!)
        val b = MarkHitTest.boundsOf(q)
        assertTrue("the outline is tall: $b", b.height > 2 * b.width)
        // A move keeps the angle.
        ix.dragStart(c); ix.drag(c + Vec2(-100.0, 20.0)); ix.dragEnd()
        assertTrue(near(centre(text()), c + Vec2(-100.0, 20.0), 1e-6))
        assertEquals(90.0, angle(text()), 1e-9)
        assertNotEquals(t.affine, text().affine)
    }
}
