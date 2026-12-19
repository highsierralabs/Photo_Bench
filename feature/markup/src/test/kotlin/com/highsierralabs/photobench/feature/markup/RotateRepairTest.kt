package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ED-12 (v1.3), review round 1 (review-10) findings 2, 3 and 8, on the JVM. DENSITY 2: the handle's touch is 48 px, its
 * stem 56 px.
 */
class RotateRepairTest {
    private val red = 0xFFE53935.toInt()

    private fun angle(m: Mark, s: Affine): Double = MarkupInteraction.screenAngleDeg((m.affine then s).mapVector(Vec2(1.0, 0.0)))

    private fun segDist(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val k = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / (ab.x * ab.x + ab.y * ab.y)).coerceIn(0.0, 1.0)
        return (p - (a + ab * k)).length
    }

    private fun isNegativeZero(v: Double): Boolean = v == 0.0 && 1.0 / v < 0

    private fun Affine.hasNegativeZero(): Boolean = listOf(sx, kx, tx, ky, sy, ty).any { isNegativeZero(it) }

    /**
     * Finding 2, the reviewer's numbers: a 4000 x 3000 picture, an 800 x 800 viewport, 17 characters at size 280 centred at
     * source (2000, 1500), screen scale 0.704 and translation (-1508, -656). The text's centre is at screen (-100, 400): the
     * middles of its top and bottom sides are left of the viewport, its two ends beyond it on both sides. The handle must be
     * on the visible picture, reachable, and turn the text.
     */
    @Test
    fun handleReachableWhenZoomedAndPanned() {
        val s = Affine.scale(0.704) then Affine.translate(-1508.0, -656.0)
        val host = FakeHost(doc(), s)
        host.viewport = IntSize(800, 800)
        val store = FieldStore()
        val ix = interaction(host, store)
        val d = host.committed
        val t = Mark.Text(d.nextMarkId(), Affine.translate(2000.0, 1500.0), red, 1.0, "ABCDEFGHIJKLMNOPQ", 280.0, Backing.OUTLINE)
        host.commit(d.copy(marks = d.marks + t))
        ix.tap(Vec2(400.0, 400.0))
        assertEquals("the tap selects the text", t.id, store.state.selectedId)

        val (foot, knob) = ix.rotateStem() ?: throw AssertionError("no rotate handle")
        val touch = MarkupInteraction.HANDLE_TOUCH_DP * DENSITY
        assertTrue("the handle is in the viewport, its touch area too: $knob",
            knob.x >= touch && knob.x <= 800 - touch && knob.y >= touch && knob.y <= 800 - touch)
        // On a stem from the outline's top side (the top side reaches the viewport): the foot on that side, the knob 56 px out.
        val q = ix.selectionQuad(t)
        assertEquals("the foot is on the outline's top side", 0.0, segDist(foot, q[0], q[1]), 1e-6)
        assertEquals("the stem is 56 px", MarkupInteraction.ROTATE_STEM_DP * DENSITY, (knob - foot).length, 1e-6)
        assertTrue("the knob is above the text", knob.y < foot.y)

        // The handle works: a 20-degree turn about the centre (which is off the screen), one entry.
        val h0 = host.history
        val c = (t.affine then s).mapPoint(Vec2.ZERO)
        assertTrue("the tool claims the handle", ix.claim(knob))
        ix.dragStart(knob)
        for (i in 1..10) ix.drag(Affine.rotateDegrees(2.0 * i, c.x, c.y).mapPoint(knob))
        // While held the drawn handle stays on the shown text's top side, at the same place along it.
        val shown = host.shown.marks.first { it.id == t.id }
        val live = ix.rotateStem(live = true)!!
        val qs = ix.selectionQuad(shown)
        assertEquals("the live foot is on the turned outline's top side", 0.0, segDist(live.first, qs[0], qs[1]), 1e-6)
        assertTrue("the live knob is under the finger", (live.second - Affine.rotateDegrees(20.0, c.x, c.y).mapPoint(knob)).length < 1e-6)
        ix.dragEnd()
        assertEquals(h0 + 1, host.history)
        assertEquals(20.0, angle(host.committed.marks.first { it.id == t.id }, s), 1e-6)
        val after = ix.rotateHandle()!!
        assertTrue("after the turn the handle is still in the viewport: $after", after.x in 0.0..800.0 && after.y in 0.0..800.0)
        assertTrue("after the lift the handle stays where the finger left it: $after", near(after, Affine.rotateDegrees(20.0, c.x, c.y).mapPoint(knob), 1e-6))
    }

    /**
     * The same text with the picture panned so that no side of the outline reaches the viewport. Since the reserve repair
     * (review-11, finding 2) the last fallback is the top's knob clamped into the visible picture (was: the top's middle).
     */
    @Test
    fun noSideInSightClampsIntoTheViewport() {
        val s = Affine.scale(0.704) then Affine.translate(-1508.0, -656.0)
        val host = FakeHost(doc(), s)
        host.viewport = IntSize(800, 800)
        val store = FieldStore()
        val ix = interaction(host, store)
        val d = host.committed
        val t = Mark.Text(d.nextMarkId(), Affine.translate(1500.0, 1500.0), red, 1.0, "AB", 280.0, Backing.OUTLINE)
        host.commit(d.copy(marks = d.marks + t))
        store.state = store.state.copy(selectedId = t.id)
        val (_, knob) = ix.rotateStem()!!
        val touch = MarkupInteraction.HANDLE_TOUCH_DP * DENSITY
        assertTrue("the knob is clamped into the viewport: $knob", knob.x in (touch - 1e-6)..(800 - touch + 1e-6) && knob.y in (touch - 1e-6)..(800 - touch + 1e-6))
    }

    /** RotateTest's setup: a picture 4000 x 3000 fitted at a quarter at (20, 30); a level text selected at (500, 400). */
    private class Level(kind: MarkKind? = null) {
        val s0 = Affine.scale(0.25) then Affine.translate(20.0, 30.0)
        val host = FakeHost(doc(), s0)
        val store = FieldStore()
        val ix = interaction(host, store)
        val t: Mark.Text

        init {
            val q = Vec2(500.0, 400.0)
            val a = SizeConversion.placement(host.s, q)!!
            val d = host.committed
            t = Mark.Text(d.nextMarkId(), a, 0xFFE53935.toInt(), 1.0, "Hello world", 100.0, Backing.OUTLINE)
            host.commit(d.copy(marks = d.marks + t))
            if (kind != null) ix.setKind(kind)
            ix.tap(q)
            assertEquals(t.id, store.state.selectedId)
        }

        fun text(): Mark.Text = host.committed.marks.filterIsInstance<Mark.Text>().last()
        fun centre(): Vec2 = (text().affine then host.s).mapPoint(Vec2.ZERO)

        /** Takes the handle, goes round the centre through [degs] (screen degrees from the start), lifts. */
        fun drag(degs: List<Double>) {
            val h = ix.rotateHandle()!!
            val c = centre()
            ix.dragStart(h)
            for (d in degs) ix.drag(Affine.rotateDegrees(d, c.x, c.y).mapPoint(h))
            ix.dragEnd()
        }
    }

    /**
     * Finding 3: a drag away and back to within the snap of the start angle changes nothing: no history step, the text is the
     * same value (signed zeros included), nothing is left proposed. The placement affine of a level text holds -0.0.
     */
    @Test
    fun turnBackToTheStartIsNoStep() {
        val l = Level()
        assertTrue("the placement holds a negative zero (the case the finding needs)", l.t.affine.hasNegativeZero())
        val h0 = l.host.history
        val commits0 = l.host.commits
        l.drag(listOf(10.0, 30.0, 15.0, 2.0))
        assertEquals("no history step for a turn back to level", h0, l.host.history)
        assertEquals("the text is unchanged", l.t, l.text())
        assertNull("nothing is left proposed", l.host.session.proposal)
        // Exactly back to the start, too.
        l.drag(listOf(40.0, 0.0))
        assertEquals(h0, l.host.history)
        assertEquals(l.t, l.text())
        assertTrue("no commit at all", l.host.commits == commits0)
        // A real turn still is one step.
        l.drag(listOf(20.0, 45.0))
        assertEquals(h0 + 1, l.host.history)
    }

    /** Finding 3: a turned text's affine carries no -0.0 (turned a quarter, and back again in a second drag). */
    @Test
    fun turnedAffineHasNoNegativeZero() {
        val l = Level()
        l.drag(listOf(45.0, 88.0))
        assertEquals(90.0, angle(l.text(), l.host.s), 1e-9)
        assertFalse("no -0.0 after a quarter turn: ${l.text().affine}", l.text().affine.hasNegativeZero())
        l.drag(listOf(-45.0, -89.0))
        assertEquals(0.0, angle(l.text(), l.host.s), 1e-9)
        assertFalse("no -0.0 after the turn back: ${l.text().affine}", l.text().affine.hasNegativeZero())
    }

    /** Finding 8: during a move the stem's foot stays on the dashed outline as drawn (both from the shown text). */
    @Test
    fun stemStaysOnTheOutlineDuringAMove() {
        val l = Level()
        val c = l.centre()
        val q0 = l.ix.selectionQuad(l.t)
        assertTrue(l.ix.claim(c))
        l.ix.dragStart(c)
        l.ix.drag(c + Vec2(100.0, 40.0))
        assertNotNull("the move is proposed", l.host.session.proposal)
        val outlined = l.ix.outlinedMark()!!
        val q = l.ix.selectionQuad(outlined)
        val (foot, _) = l.ix.rotateStem(live = true)!!
        assertTrue("the outline follows the moved text", near(q[0], q0[0] + Vec2(100.0, 40.0), 1e-6) && near(q[2], q0[2] + Vec2(100.0, 40.0), 1e-6))
        assertTrue("the stem's foot is on the outline drawn: $foot vs ${(q[0] + q[1]) * 0.5}", near(foot, (q[0] + q[1]) * 0.5, 1e-6))
        l.ix.dragEnd()
        val q2 = l.ix.selectionQuad(l.ix.outlinedMark()!!)
        assertTrue("after the lift, the same", near(l.ix.rotateStem(live = true)!!.first, (q2[0] + q2[1]) * 0.5, 1e-6))
    }

    // ------------------------------------------------------------------ stranger 4, item 1: the text follows the finger

    /** Drives [ix] through ui/common's real pointer rules (touch slop 8 dp), as the overlay does. */
    private class Finger(val ix: MarkupInteraction, immediate: Boolean = false) {
        val rules = com.highsierralabs.photobench.ui.common.ToolPointerRules((8 * DENSITY).toFloat(), immediate)

        private fun run(events: List<com.highsierralabs.photobench.ui.common.ToolPointerRules.Event>) {
            for (e in events) when (e) {
                is com.highsierralabs.photobench.ui.common.ToolPointerRules.Event.Start -> ix.dragStart(e.at)
                is com.highsierralabs.photobench.ui.common.ToolPointerRules.Event.Drag -> ix.drag(e.at, e.historical)
                com.highsierralabs.photobench.ui.common.ToolPointerRules.Event.End -> ix.dragEnd()
                is com.highsierralabs.photobench.ui.common.ToolPointerRules.Event.Tap -> ix.tap(e.at)
                com.highsierralabs.photobench.ui.common.ToolPointerRules.Event.Cancel -> ix.cancel()
            }
        }

        /** Down at path[0] (asking for a claim, as the overlay does), a move to each later point, the lift at the last. */
        fun stroke(path: List<Vec2>) {
            run(rules.down(1, path[0], ix.claim(path[0])))
            for (p in path.drop(1)) run(rules.move(1, p, emptyList()))
            run(rules.up(1, path.last()))
        }
    }

    private fun arc(l: Level, deg: Double, steps: Int): List<Vec2> {
        val h = l.ix.rotateHandle()!!
        val c = l.centre()
        return (0..steps).map { Affine.rotateDegrees(deg * it / steps, c.x, c.y).mapPoint(h) }
    }

    /** A drag through the pointer rules (the slop's first pixels included) ends the text at the finger's angle. */
    @Test
    fun dragThroughThePointerRulesEndsAtTheFingersAngle() {
        val l = Level()
        val f = Finger(l.ix)
        f.stroke(arc(l, -52.0, 13))
        assertEquals(-52.0, angle(l.text(), l.host.s), 1e-6)
        // The first move alone past the slop: still exact.
        f.stroke(arc(l, 20.0, 1))
        assertEquals(-32.0, angle(l.text(), l.host.s), 1e-6)
    }

    /** A short drag on the handle, under the touch slop, turns the text by its own angle (one entry); a still tap does not. */
    @Test
    fun shortDragUnderTheSlopTurns() {
        val l = Level()
        val f = Finger(l.ix)
        val c = l.centre()
        val r = (l.ix.rotateHandle()!! - c).length
        val path = arc(l, 6.0, 3)
        assertTrue("the drag is under the slop: ${(path.last() - path.first()).length} px at radius $r", (path.last() - path.first()).length < 8 * DENSITY)
        val h0 = l.host.history
        f.stroke(path)
        assertEquals("a short drag turns the text by its own angle", 6.0, angle(l.text(), l.host.s), 1e-6)
        assertEquals(h0 + 1, l.host.history)
        assertEquals("still selected", l.t.id, l.store.state.selectedId)
        // A tap on the handle that does not move: nothing.
        val h = l.ix.rotateHandle()!!
        f.stroke(listOf(h, h))
        assertEquals(6.0, angle(l.text(), l.host.s), 1e-6)
        assertEquals(h0 + 1, l.host.history)
        // A short drag back to within the snap: level.
        f.stroke(arc(l, -4.5, 2))
        assertEquals(0.0, angle(l.text(), l.host.s), 1e-9)
    }

    // ------------------------------------------------------------------ review-11 (the reserve repair)

    /** The reviewer's picture and transform (density 2), 800 x 800 viewport, a fresh level text at screen (700, 400). */
    private class Reviewer(content: String, at: Vec2 = Vec2(700.0, 400.0), placed: Boolean = true) {
        val s = Affine.scale(0.704) then Affine.translate(-1508.0, -656.0)
        val host = FakeHost(doc(), s).also { it.viewport = IntSize(800, 800) }
        val store = FieldStore()
        val ix = interaction(host, store)
        val t: Mark.Text

        init {
            val d = host.committed
            val a = if (placed) SizeConversion.placement(s, at)!! else Affine.translate(2000.0, 1500.0)
            t = Mark.Text(d.nextMarkId(), a, 0xFFE53935.toInt(), 1.0, content, 280.0, Backing.OUTLINE)
            host.commit(d.copy(marks = d.marks + t))
            store.state = store.state.copy(selectedId = t.id)
        }

        fun text(): Mark.Text = host.committed.marks.first { it.id == t.id } as Mark.Text
    }

    /**
     * Finding 3 and the regression: from 5 px above the left knob to 5 px below it (the finger's angle about the centre goes
     * from about -178.6 to +178.6 degrees) is no turn: no history step, the text the same value, redo kept. Both as a drag
     * away and back (past the slop) and as a short lift (under it).
     */
    @Test
    fun acrossTheLeftKnobsLineIsNoStep() {
        val r = Reviewer("AB\nAB\nAB")
        assertTrue("the placement holds a negative zero", r.t.affine.hasNegativeZero())
        val (_, knob) = r.ix.rotateStem()!!
        val c = (r.t.affine then r.s).mapPoint(Vec2.ZERO)
        assertTrue("the left knob: $knob", knob.x < c.x - 100 && kotlin.math.abs(knob.y - c.y) < 1e-6)
        // Something to redo: a style change undone.
        val d0 = r.host.committed
        r.host.commit(d0.copy(marks = d0.marks.map { if (it.id == r.t.id) (it as Mark.Text).copy(colour = 0xFF1E88E5.toInt()) else it }))
        r.host.undo(); r.ix.onCommittedChanged(r.host.committed)
        r.store.state = r.store.state.copy(selectedId = r.t.id)
        val h0 = r.host.history
        assertTrue("redo available", r.host.session.history.canRedo)
        val above = knob + Vec2(0.0, -5.0)
        val below = knob + Vec2(0.0, 5.0)
        assertTrue("the angles straddle 180: ${MarkupInteraction.screenAngleDeg(above - c)} ${MarkupInteraction.screenAngleDeg(below - c)}",
            MarkupInteraction.screenAngleDeg(above - c) < -178.0 && MarkupInteraction.screenAngleDeg(below - c) > 178.0)
        val f = Finger(r.ix)
        f.stroke(listOf(above, knob + Vec2(-30.0, -60.0), below))
        assertEquals("a drag across the line and back: no step", h0, r.host.history)
        assertEquals(r.t, r.text())
        assertTrue("redo kept", r.host.session.history.canRedo)
        f.stroke(listOf(above, below))
        assertEquals("a short lift across the line: no step", h0, r.host.history)
        assertEquals(r.t, r.text())
        assertTrue("redo kept", r.host.session.history.canRedo)
        // Across the line for real: a small turn, not one of nearly 360 (live and committed).
        r.ix.dragStart(above)
        r.ix.drag(Affine.rotateDegrees(-30.0, c.x, c.y).mapPoint(above))
        assertEquals("live: -30", -30.0, angle(r.host.shown.marks.first { it.id == r.t.id }, r.s), 1e-6)
        r.ix.drag(Affine.rotateDegrees(20.0, c.x, c.y).mapPoint(above))
        r.ix.dragEnd()
        assertEquals("crossing the line on the way: +20", 20.0, angle(r.text(), r.s), 1e-6)
    }

    /** Finding 11: with Freehand chosen (the immediate-start pointer mode) a short drag on the handle still turns the text. */
    @Test
    fun shortTurnWithFreehandChosen() {
        val l = Level(MarkKind.FREEHAND)
        assertTrue(l.ix.startImmediately)
        val f = Finger(l.ix, immediate = true)
        val h0 = l.host.history
        f.stroke(arc(l, 6.0, 3))
        assertEquals("a short drag turns the text by its own angle", 6.0, angle(l.text(), l.host.s), 1e-6)
        assertEquals(h0 + 1, l.host.history)
        f.stroke(arc(l, 30.0, 8))
        assertEquals("a long one too", 36.0, angle(l.text(), l.host.s), 1e-6)
    }

    /**
     * Finding 2: three lines of 17 characters centred at source (2000, 1500), the viewport inside the outline: no side's
     * knob line crosses the viewport. The handle is still in the viewport, reachable, and turns the text.
     */
    @Test
    fun tallTextZoomedInKeepsAReachableHandle() {
        val line = "ABCDEFGHIJKLMNOPQ"
        val r = Reviewer("$line\n$line\n$line", placed = false)
        val (foot, knob) = r.ix.rotateStem() ?: throw AssertionError("no rotate handle")
        val touch = MarkupInteraction.HANDLE_TOUCH_DP * DENSITY
        assertTrue("the handle is in the viewport, its touch area too: $knob",
            knob.x >= touch - 1e-6 && knob.x <= 800 - touch + 1e-6 && knob.y >= touch - 1e-6 && knob.y <= 800 - touch + 1e-6)
        val q = r.ix.selectionQuad(r.t)
        val onOutline = (0 until 4).minOf { segDist(foot, q[it], q[(it + 1) % 4]) }
        assertEquals("the stem's foot is on the outline", 0.0, onOutline, 1e-6)
        assertTrue(r.ix.claim(knob))
        val c = (r.t.affine then r.s).mapPoint(Vec2.ZERO)
        val h0 = r.host.history
        r.ix.dragStart(knob)
        r.ix.drag(Affine.rotateDegrees(15.0, c.x, c.y).mapPoint(knob))
        val live = r.ix.rotateStem(live = true)!!.second
        assertTrue("the knob turns with the text: $live", near(live, Affine.rotateDegrees(15.0, c.x, c.y).mapPoint(knob), 1e-6))
        r.ix.dragEnd()
        assertEquals(h0 + 1, r.host.history)
        assertEquals(15.0, angle(r.text(), r.s), 1e-6)
    }
}
