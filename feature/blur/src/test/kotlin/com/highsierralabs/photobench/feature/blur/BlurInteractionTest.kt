package com.highsierralabs.photobench.feature.blur

import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.EditSession
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The state machine on a 4000 x 3000 picture shown at a quarter (1000 x 750) with its top left at (40, 200) of a 1080 x 1200
 * viewport, 1 px per dp, over the real EditSession.
 */
class BlurInteractionTest {
    private class Host(doc: EditDoc, val zoom: Double = 0.25) : ToolHost {
        var session = EditSession.of(doc)
        override val shown: EditDoc get() = session.shown
        override val committed: EditDoc get() = session.committed
        override val sourceSize: IntSize get() = session.shown.sourceSize
        override val frame = ToolFrame.OUTPUT
        override val frameToScreen: Affine = Affine.scale(zoom, zoom) then Affine.translate(40.0, 200.0)
        override val sourceToScreen: Affine get() = shown.sourceToOutput() then frameToScreen
        override val viewportSize = IntSize(1080, 1200)
        override fun propose(doc: EditDoc) { session = session.propose(doc) }
        override fun commit(doc: EditDoc) { session = session.commit(doc) }
        override fun cancel() { session = session.cancel() }
        val steps get() = session.history.size - 1
        val proposing get() = session.shown != session.committed
    }

    private class Store(override var state: BlurState) : BlurStateStore

    private val plain = EditDoc.unedited(SourceRef.File("s/a.jpg", PictureFormat.JPEG, IntSize(4000, 3000), 1, null, "image/jpeg"))

    private inner class Rig(kind: CoverKind, doc: EditDoc = plain, zoom: Double = 0.25, val memory: BlurMemory = BlurMemory()) {
        val host = Host(doc, zoom)
        val store = Store(BlurState(kind = kind))
        val ix = BlurInteraction(host, store, memory) { 1.0 }
        val covers get() = host.committed.covers
        val selected get() = ix.selectedCover()

        fun tap(x: Double, y: Double) { ix.claim(Vec2(x, y)); ix.tap(Vec2(x, y)) }

        /** Down, each point, up; false when the tool did not claim the finger. */
        fun drag(vararg p: Vec2, lift: Boolean = true): Boolean {
            if (!ix.claim(p[0])) return false
            ix.dragStart(p[0])
            for (q in p.drop(1)) ix.drag(q)
            if (lift) ix.dragEnd()
            return true
        }

        fun screen(c: Cover) = host.sourceToScreen.mapPoint(c.centre)
    }

    private fun loop(cx: Double, cy: Double, r: Double, n: Int = 40) =
        Array(n) { Vec2(cx + r * cos(2 * PI * it / n), cy + r * sin(2 * PI * it / n)) }

    // ---------------------------------------------------------------- placing and drawing

    @Test
    fun aTapPlacesEachShapeSelectedInOneStep() {
        for (k in CoverKind.entries - CoverKind.FREEHAND) {
            val r = Rig(k)
            r.tap(540.0, 575.0)
            val c = r.covers.single()
            assertEquals(k, c.kind)
            assertEquals(Vec2(2000.0, 1500.0), c.centre)
            assertEquals(0.0, c.angle, 0.0)
            assertEquals(c.id, r.store.state.selectedId)
            assertEquals(1, r.host.steps)
            val across = if (k == CoverKind.BAR) 375.0 else 750.0
            assertEquals("$k", across, 2 * c.halfHeight, 1e-6)
            assertEquals("$k", across * when (k) { CoverKind.OVAL -> 1.5; CoverKind.BAR -> 4.0; else -> 1.0 }, 2 * c.halfWidth, 1e-6)
        }
    }

    @Test
    fun aTapAwayFromEveryAreaLetsGoAndPlacesNothing() {
        for (k in CoverKind.entries) {
            val r = Rig(CoverKind.CIRCLE)
            r.tap(540.0, 575.0)
            r.store.state = r.store.state.copy(kind = k)
            val before = r.host.committed
            // On the picture, and beside it.
            for (at in listOf(Vec2(100.0, 250.0), Vec2(540.0, 100.0))) {
                r.ix.select(before.covers.single().id)
                r.tap(at.x, at.y)
                assertNull("$k at $at", r.store.state.selectedId)
                assertEquals("$k at $at", before, r.host.committed)
                assertEquals("$k at $at", 1, r.host.steps)
                assertNull("$k at $at", r.ix.notice)
            }
        }
    }

    @Test
    fun withNoneSelectedATapAwayPlacesTheNextShape() {
        for (k in CoverKind.entries - CoverKind.FREEHAND) {
            val r = Rig(k)
            r.tap(540.0, 575.0)
            val first = r.covers.single()
            r.tap(100.0, 250.0) // lets go
            assertEquals("$k: the tap that lets go", listOf(first), r.covers)
            r.tap(100.0, 250.0) // places
            assertEquals("$k", 2, r.covers.size)
            assertEquals("$k", 2, r.host.steps)
            assertEquals(r.covers.last().id, r.store.state.selectedId)
            // A tap on an area selects it, though another is selected.
            r.tap(540.0, 575.0)
            assertEquals("$k", first.id, r.store.state.selectedId)
            assertEquals("$k", 2, r.host.steps)
        }
    }

    @Test
    fun aNewShapeIsAShareOfWhatIsOnTheScreen() {
        // At 2x the viewport shows 520 x 500 source px of the picture's corner.
        val r = Rig(CoverKind.CIRCLE, zoom = 2.0)
        r.tap(500.0, 700.0)
        assertEquals(0.25 * 500.0, 2 * r.covers.single().halfWidth, 1e-6)
    }

    @Test
    fun aDrawnOutlineClosesAndCoversWhatItWentRound() {
        val r = Rig(CoverKind.FREEHAND)
        r.drag(*loop(540.0, 575.0, 100.0), lift = false)
        assertEquals("nothing is committed while drawing", 0, r.host.steps)
        assertFalse(r.host.proposing)
        assertNotNull(r.ix.drawnOutline())
        r.ix.dragEnd()
        assertNull(r.ix.drawnOutline())
        val c = r.covers.single()
        assertEquals(CoverKind.FREEHAND, c.kind)
        assertEquals(1, r.host.steps)
        assertEquals(c.id, r.store.state.selectedId)
        for (a in 0 until 360 step 7) {
            fun at(rad: Double) = Vec2(2000 + rad * cos(Math.toRadians(a.toDouble())), 1500 + rad * sin(Math.toRadians(a.toDouble())))
            assertTrue("inside at $a", CoverGeometry.contains(c, at(385.0)))
            assertFalse("outside at $a", CoverGeometry.contains(c, at(405.0)))
        }
    }

    @Test
    fun aDragThatEnclosesNothingAddsNothingAndSaysSo() {
        val r = Rig(CoverKind.FREEHAND)
        r.drag(Vec2(300.0, 400.0), Vec2(400.0, 400.0), Vec2(500.0, 400.0))
        assertEquals(plain, r.host.committed)
        assertEquals(0, r.host.steps)
        assertEquals(BlurNotice.TOO_SMALL, r.ix.notice)
        // One wholly beside the picture, too.
        r.ix.clearNotice()
        r.drag(*loop(540.0, 100.0, 50.0))
        assertEquals(0, r.host.steps)
        assertEquals(BlurNotice.TOO_SMALL, r.ix.notice)
        r.tap(300.0, 400.0)
        assertEquals(BlurNotice.DRAW_ROUND, r.ix.notice)
    }

    @Test
    fun anOutlineDrawnPastThePicturesCornerCoversTheCorner() {
        val r = Rig(CoverKind.FREEHAND)
        // Round the top left corner (40, 200), begun and ended outside the picture.
        r.drag(Vec2(20.0, 400.0), Vec2(200.0, 400.0), Vec2(200.0, 150.0), Vec2(10.0, 150.0))
        val c = r.covers.single()
        assertEquals(RectD(0.0, 0.0, 640.0, 800.0).toString(), CoverGeometry.bounds(c).let { RectD(Math.rint(it.left) + 0.0, Math.rint(it.top) + 0.0, Math.rint(it.right), Math.rint(it.bottom)) }.toString())
        assertTrue(CoverGeometry.contains(c, Vec2(2.0, 2.0)))
    }

    @Test
    fun aSecondFingerDropsTheOutlineAndKeepsTheSelection() {
        val r = Rig(CoverKind.FREEHAND)
        r.drag(*loop(300.0, 400.0, 60.0))
        val id = r.store.state.selectedId
        r.drag(*loop(700.0, 700.0, 60.0), lift = false)
        r.ix.cancel()
        assertEquals(1, r.covers.size)
        assertEquals(id, r.store.state.selectedId)
        assertNull(r.ix.drawnOutline())
    }

    // ---------------------------------------------------------------- selecting

    @Test
    fun aTapTakesTheTopmostAreaSolidFirst() {
        fun circle(id: Long, x: Double, e: CoverEffect) = Cover(id, CoverKind.CIRCLE, Vec2(x, 1500.0), 400.0, 400.0, 0.0, emptyList(), e)
        val doc = plain.copy(
            covers = listOf(
                circle(1, 1500.0, CoverEffect.Solid(Argb.BLACK)), circle(2, 1900.0, CoverEffect.Gaussian(50)), circle(3, 2300.0, CoverEffect.Pixelate(50)),
            ),
        )
        val r = Rig(CoverKind.STAR, doc)
        r.tap(40 + 1800 / 4.0, 575.0) // in 1 and 2
        assertEquals(1L, r.store.state.selectedId)
        r.tap(40 + 2100 / 4.0, 575.0) // in 2 and 3
        assertEquals(3L, r.store.state.selectedId)
        r.tap(40 + 2100 / 4.0, 575.0)
        assertEquals(3L, r.store.state.selectedId)
        assertEquals(0, r.host.steps)
        assertEquals(3, r.covers.size)
    }

    @Test
    fun aShapesDragElsewhereIsLeftToTheViewport() {
        val r = Rig(CoverKind.CIRCLE)
        assertFalse(r.drag(Vec2(300.0, 400.0), Vec2(500.0, 400.0)))
        r.tap(540.0, 575.0)
        assertFalse(r.drag(Vec2(100.0, 250.0), Vec2(300.0, 250.0)))
        assertTrue(r.drag(Vec2(540.0, 575.0), Vec2(600.0, 575.0)))
    }

    @Test
    fun aTinyAreaCanStillBeTaken() {
        val tiny = Cover(7, CoverKind.SQUARE, Vec2(1000.0, 1000.0), 20.0, 20.0, 0.0, emptyList(), CoverEffect.Gaussian(5))
        val r = Rig(CoverKind.CIRCLE, plain.copy(covers = listOf(tiny)))
        r.tap(290.0 + 15, 450.0 + 15)
        assertEquals(7L, r.store.state.selectedId)
        assertEquals(1, r.covers.size)
    }

    // ---------------------------------------------------------------- moving

    @Test
    fun aDragMovesTheSelectedAreaInOneStep() {
        val r = Rig(CoverKind.OVAL)
        r.tap(540.0, 575.0)
        val before = r.covers.single()
        r.drag(Vec2(560.0, 580.0), Vec2(600.0, 600.0), Vec2(660.0, 480.0), lift = false)
        assertEquals("committed only on the lift", 1, r.host.steps)
        assertEquals(before.copy(centre = Vec2(2400.0, 1100.0)), r.host.shown.covers.single())
        r.ix.dragEnd()
        assertEquals(2, r.host.steps)
        assertEquals(before.copy(centre = Vec2(2400.0, 1100.0)), r.covers.single())
        // There and back again is no step, nor is a shake smaller than the slop.
        r.drag(Vec2(640.0, 475.0), Vec2(700.0, 475.0), Vec2(640.0, 475.0))
        r.drag(Vec2(640.0, 475.0), Vec2(645.0, 475.0))
        assertEquals(2, r.host.steps)
        // A cancel puts it back.
        r.drag(Vec2(640.0, 475.0), Vec2(700.0, 475.0), lift = false)
        r.ix.cancel()
        assertFalse(r.host.proposing)
        assertEquals(2, r.host.steps)
    }

    @Test
    fun anAreaCannotBeDraggedOutOfReach() {
        val r = Rig(CoverKind.CIRCLE)
        r.tap(540.0, 575.0)
        r.drag(Vec2(540.0, 575.0), Vec2(2000.0, -900.0))
        assertEquals(Vec2(4000.0, 0.0), r.covers.single().centre)

        // An L, whose top right quarter is empty: with only its centre held it could vanish past the bottom left corner.
        val f = Rig(CoverKind.FREEHAND)
        f.drag(Vec2(300.0, 300.0), Vec2(320.0, 300.0), Vec2(320.0, 480.0), Vec2(500.0, 480.0), Vec2(500.0, 500.0), Vec2(300.0, 500.0))
        assertEquals(1, f.covers.size)
        f.drag(Vec2(310.0, 400.0), Vec2(-900.0, 2500.0))
        val c = f.covers.single()
        val left = CoverGeometry.sourceOutline(c).count { it.x > 0 && it.x < 4000 && it.y > 0 && it.y < 3000 }
        assertTrue("part of it is still on the picture", left > 0 || CoverGeometry.contains(c, Vec2(40.0, 2960.0)))
        assertTrue(c.centre.x >= 0 && c.centre.y <= 3000)
    }

    // ---------------------------------------------------------------- turning

    private fun around(c: Vec2, from: Vec2, deg: Double) = Affine.rotateDegrees(deg, c.x, c.y).mapPoint(from)

    @Test
    fun theHandleTurnsTheAreaWithTheFingerOnAnyPicture() {
        val flipped = plain.copy(geometry = plain.geometry.copy(flip = true))
        val quarter = Geometry(1, false, 0.0, RectD(0.0, 0.0, 3000.0, 4000.0), true)
        for (doc in listOf(plain, flipped, plain.copy(geometry = quarter))) {
            val r = Rig(CoverKind.BAR, doc)
            r.tap(400.0, 575.0)
            fun angle() = BlurGeometry.screenAngle(r.covers.single(), r.host.sourceToScreen)
            fun axis(d: Double) = CoverGeometry.wrapDegrees(d * 2) / 2 // a bar looks the same turned by 180
            assertEquals("placed level", 0.0, axis(angle()), 1e-9)
            val c = r.screen(r.covers.single())
            val h = r.ix.handle()!!
            assertTrue("the handle stands above it: $h", h.y < c.y - 30 && abs(h.x - c.x) < 1e-6)
            r.drag(h, around(c, h, 10.0), around(c, h, 30.0))
            assertEquals(30.0, axis(angle()), 1e-6)
            assertEquals(2, r.host.steps)
            // The handle is where the finger left it; near level it snaps.
            val h2 = r.ix.handle()!!
            assertEquals(0.0, (h2 - around(c, h, 30.0)).length, 1e-6)
            r.drag(h2, around(c, h2, 20.0), around(c, h2, 57.5))
            assertEquals(90.0, abs(axis(angle())), 1e-9)
        }
    }

    @Test
    fun aTurnAcrossTheHalfTurnLineIsSmall() {
        val r = Rig(CoverKind.BAR)
        r.tap(540.0, 575.0)
        val c = r.screen(r.covers.single())
        r.drag(r.ix.handle()!!, around(c, r.ix.handle()!!, -45.0), around(c, r.ix.handle()!!, -90.0))
        val h = r.ix.handle()!! // now left of the centre, on the +-180 degree line
        assertTrue(h.x < c.x - 30 && abs(h.y - c.y) < 1e-6)
        val steps = r.host.steps
        val before = r.covers.single()
        r.drag(h + Vec2(0.0, -5.0), h + Vec2(-20.0, -40.0), h + Vec2(0.0, -5.0))
        assertEquals("away and back is no step", steps, r.host.steps)
        assertEquals(before, r.covers.single())
        r.drag(around(c, h, 5.0), around(c, h, 0.0), around(c, h, -5.0))
        assertEquals(-100.0, r.covers.single().angle, 1e-6)
        assertEquals(steps + 1, r.host.steps)
    }

    @Test
    fun aTurnShorterThanTheSlopStillTurns() {
        val r = Rig(CoverKind.BAR)
        r.tap(540.0, 575.0)
        val c = r.screen(r.covers.single())
        val h = r.ix.handle()!!
        r.ix.claim(h)
        r.ix.tap(around(c, h, 5.0)) // about 7 px: under the slop, over the 4 degree snap
        assertEquals(5.0, r.covers.single().angle, 1e-6)
        assertEquals(2, r.host.steps)
        r.tap(r.ix.handle()!!.x, r.ix.handle()!!.y)
        assertEquals("a tap on the handle does nothing", 2, r.host.steps)
        assertEquals(1, r.covers.size)
    }

    @Test
    fun theHandleIsAlwaysInSight() {
        for ((w, h, a) in listOf(Triple(3000.0, 3000.0, 20.0), Triple(4000.0, 500.0, 90.0), Triple(100.0, 100.0, 0.0), Triple(30000.0, 4000.0, 33.0))) {
            for (at in listOf(Vec2(0.0, 0.0), Vec2(4000.0, 3000.0), Vec2(2000.0, 0.0), Vec2(2000.0, 1500.0))) {
                val c = Cover(1, CoverKind.BAR, at, maxOf(w, h) / 2, minOf(w, h) / 2, a, emptyList(), CoverEffect.Gaussian(50))
                for (zoom in listOf(0.25, 2.0)) {
                    val r = Rig(CoverKind.CIRCLE, plain.copy(covers = listOf(c)), zoom)
                    r.ix.select(1)
                    val p = r.ix.handle()!!
                    assertTrue("$w x $h at $at, zoom $zoom: $p", p.x in 0.0..1080.0 && p.y in 0.0..1200.0)
                }
            }
        }
    }

    // ---------------------------------------------------------------- the controls

    @Test
    fun aSliderIsOneStepAndKeepsTheCentre() {
        val r = Rig(CoverKind.OVAL)
        r.tap(540.0, 575.0)
        val c = r.covers.single()
        for (s in listOf(0.3, 0.6, 0.5)) r.ix.setSize(s)
        assertEquals(1, r.host.steps)
        assertEquals(0.5, r.ix.panel().sizeShare, 1e-9)
        r.ix.sliderFinished()
        assertEquals(2, r.host.steps)
        val big = r.covers.single()
        assertEquals(c.copy(halfWidth = 1500.0, halfHeight = 1000.0), big)
        r.ix.setLength(3.0)
        r.ix.sliderFinished()
        assertEquals(big.copy(halfWidth = 3000.0), r.covers.single())
        // To and fro is no step; past the ends is clamped; the end of a slide with nothing live is nothing.
        r.ix.setSize(0.2)
        r.ix.setSize(0.5)
        r.ix.sliderFinished()
        r.ix.sliderFinished()
        assertEquals(3, r.host.steps)
        r.ix.setSize(9.0); r.ix.setLength(99.0); r.ix.sliderFinished()
        assertEquals(8.0, BlurGeometry.lengthOf(r.covers.single()), 1e-9)
        r.ix.setSize(0.0); r.ix.sliderFinished()
        assertEquals(80.0, BlurGeometry.sizePx(r.covers.single()), 1e-9)
    }

    @Test
    fun sizeScalesAFreehandAreaWhole() {
        val r = Rig(CoverKind.FREEHAND)
        r.drag(Vec2(300.0, 300.0), Vec2(500.0, 300.0), Vec2(500.0, 400.0), Vec2(300.0, 400.0))
        val c = r.covers.single()
        assertEquals(0.2, r.ix.panel().sizeShare, 1e-9)
        r.ix.setSize(0.4)
        r.ix.sliderFinished()
        val d = r.covers.single()
        assertEquals(2 * c.halfWidth, d.halfWidth, 1e-6)
        assertEquals(2 * c.halfHeight, d.halfHeight, 1e-6)
        assertEquals(c.centre, d.centre)
    }

    @Test
    fun theLastEffectStrengthAndColourGoToTheNextArea() {
        val memory = BlurMemory()
        val r = Rig(CoverKind.SQUARE, memory = memory)
        r.tap(200.0, 300.0)
        assertEquals(CoverEffect.Gaussian(50), r.covers[0].effect)
        r.ix.setEffect(EffectKind.FROSTED)
        r.ix.setStrength(70); r.ix.setStrength(80); r.ix.sliderFinished()
        assertEquals(CoverEffect.Frosted(80), r.covers[0].effect)
        assertEquals("place, effect, strength", 3, r.host.steps)
        r.ix.done()
        r.tap(600.0, 300.0)
        assertEquals(CoverEffect.Frosted(80), r.covers[1].effect)
        r.ix.setEffect(EffectKind.SOLID)
        assertEquals("black until a colour is picked", CoverEffect.Solid(Argb.BLACK), r.covers[1].effect)
        r.ix.setColour(Argb.WHITE)
        r.ix.done()
        r.tap(600.0, 700.0)
        assertEquals(CoverEffect.Solid(Argb.WHITE), r.covers[2].effect)
        // The first area keeps its own strength when it changes effect.
        r.tap(200.0, 300.0)
        r.ix.setEffect(EffectKind.PIXELATE)
        assertEquals(CoverEffect.Pixelate(80), r.covers[0].effect)
        assertEquals(BlurStyle(EffectKind.PIXELATE, 80, Argb.WHITE), memory.last.style)
        assertNull(memory.last.selectedId)
        // Chosen with nothing selected: no step.
        r.ix.done()
        val steps = r.host.steps
        r.ix.setEffect(EffectKind.GAUSSIAN); r.ix.setStrength(5); r.ix.sliderFinished()
        assertEquals(steps, r.host.steps)
        r.tap(900.0, 800.0)
        assertEquals(CoverEffect.Gaussian(5), r.covers.last().effect)
    }

    // ---------------------------------------------------------------- the review's findings (M6)

    /** The Size slider as BlurTool draws it and hears it: the place goes through a Float each way. */
    private fun Rig.sizeAt(): Float = ix.panel().let { BlurGeometry.toSlider(it.sizeShare, it.sizeLeast, Limits.COVER_MAX_SIZE_SHARE) }.toFloat()
    private fun Rig.slideSizeTo(at: Float) =
        ix.setSize(BlurGeometry.fromSlider(at.toDouble(), ix.panel().sizeLeast, Limits.COVER_MAX_SIZE_SHARE))

    @Test
    fun choosingTheEffectAnAreaHasChangesNothing() {
        val r = Rig(CoverKind.SQUARE)
        r.ix.setEffect(EffectKind.SOLID)
        r.tap(200.0, 300.0)
        r.ix.done()
        r.tap(600.0, 300.0)
        r.ix.setColour(Argb.WHITE)
        r.tap(200.0, 300.0)
        assertEquals(Argb.BLACK, r.ix.panel().style.colour)
        var before = r.host.committed
        var steps = r.host.steps
        r.ix.setEffect(EffectKind.SOLID)
        assertEquals("the black area", CoverEffect.Solid(Argb.BLACK), r.covers[0].effect)
        assertEquals(before, r.host.committed)
        assertEquals(steps, r.host.steps)
        for (k in EffectKind.entries - EffectKind.SOLID) {
            r.tap(200.0, 300.0)
            r.ix.setEffect(k); r.ix.setStrength(20); r.ix.sliderFinished()
            r.tap(600.0, 300.0)
            r.ix.setEffect(k); r.ix.setStrength(80); r.ix.sliderFinished()
            r.tap(200.0, 300.0)
            before = r.host.committed
            steps = r.host.steps
            r.ix.setEffect(k)
            assertEquals("$k", 20, r.ix.panel().style.strength)
            assertEquals("$k", before, r.host.committed)
            assertEquals("$k", steps, r.host.steps)
        }
    }

    /** A U, 200 px square with arms 20 px thick; its middle, (500, 500), is 80 px from the nearest of it. */
    private fun drawnU() = Rig(CoverKind.FREEHAND).also {
        it.drag(
            Vec2(400.0, 400.0), Vec2(420.0, 400.0), Vec2(420.0, 580.0), Vec2(580.0, 580.0),
            Vec2(580.0, 400.0), Vec2(600.0, 400.0), Vec2(600.0, 600.0), Vec2(400.0, 600.0),
        )
        assertEquals(1, it.covers.size)
    }

    @Test
    fun aTapInTheHollowOfAnOutlineLetsGo() {
        val r = drawnU()
        r.tap(500.0, 500.0)
        assertNull("still selected", r.store.state.selectedId)
        assertEquals(1, r.host.steps)
    }

    @Test
    fun aDragInTheHollowOfAnOutlineDrawsAnother() {
        val r = drawnU()
        val u = r.covers.single()
        r.drag(Vec2(500.0, 500.0), Vec2(540.0, 500.0), Vec2(540.0, 540.0), Vec2(500.0, 540.0))
        assertEquals("the U has not moved", u, r.covers.first())
        assertEquals(2, r.covers.size)
    }

    @Test
    fun aTinySelectedAreaIsStillTakenByADragNearItsCentre() {
        // 10 px across on the screen; the finger is 14 px from its corner and 21 px from its centre.
        val tiny = Cover(7, CoverKind.SQUARE, Vec2(1000.0, 1000.0), 20.0, 20.0, 0.0, emptyList(), CoverEffect.Gaussian(5))
        val r = Rig(CoverKind.FREEHAND, plain.copy(covers = listOf(tiny)))
        r.ix.select(7)
        r.drag(Vec2(305.0, 465.0), Vec2(355.0, 465.0))
        assertEquals(tiny.copy(centre = Vec2(1200.0, 1000.0)), r.covers.single())
    }

    /** A photograph of 50 MP cropped to a square of [side] source px. */
    private fun cropped(side: Double) =
        EditDoc.unedited(SourceRef.File("s/b.jpg", PictureFormat.JPEG, IntSize(8160, 6120), 1, null, "image/jpeg"))
            .let { it.copy(geometry = it.geometry.copy(crop = RectD(3000.0, 2000.0, 3000.0 + side, 2000.0 + side))) }

    private fun square(x: Double, y: Double, side: Double) = arrayOf(Vec2(x, y), Vec2(x + side, y), Vec2(x + side, y + side), Vec2(x, y + side))

    @Test
    fun anOutlineIsJudgedAgainstWhatIsInSight() {
        // 200 x 200 left of the picture, shown 4 times as large: 32 source px are 128 on the screen.
        val r = Rig(CoverKind.FREEHAND, cropped(200.0), zoom = 4.0)
        r.drag(*square(300.0, 400.0, 128.0))
        assertNull("16% of the picture in sight, in a crop of 200", r.ix.notice)
        assertEquals(32.0, BlurGeometry.sizePx(r.covers.single()), 1e-6)
        // The whole of a crop of 32.
        val w = Rig(CoverKind.FREEHAND, cropped(32.0), zoom = 25.0)
        w.drag(*square(40.0, 200.0, 800.0))
        assertNull("the whole picture, in a crop of 32", w.ix.notice)
        assertEquals(32.0, BlurGeometry.sizePx(w.covers.single()), 1e-6)
        // Nothing enclosed is still nothing.
        w.ix.done()
        w.drag(Vec2(100.0, 300.0), Vec2(300.0, 300.0), Vec2(500.0, 300.0))
        assertEquals(BlurNotice.TOO_SMALL, w.ix.notice)
        assertEquals(1, w.covers.size)
    }

    @Test
    fun aSmallOutlineIsNotMadeLargerByATouchOfSizeAndCanGoBack() {
        val r = Rig(CoverKind.FREEHAND)
        r.drag(*square(300.0, 300.0, 10.0)) // 40 source px: 1% of the long side, under the slider's 2%
        val c = r.covers.single()
        r.slideSizeTo(r.sizeAt())
        r.ix.sliderFinished()
        assertEquals("a touch that did not move", 40.0, BlurGeometry.sizePx(r.covers.single()), 1e-6)
        assertEquals(c, r.covers.single())
        assertEquals(1, r.host.steps)
        r.slideSizeTo(0.5f)
        r.ix.sliderFinished()
        assertTrue(BlurGeometry.sizePx(r.covers.single()) > 80.0)
        val at = r.sizeAt()
        assertEquals("the slider stays where it was let go", 0.5f, at, 1e-4f)
        r.slideSizeTo(0f)
        r.ix.sliderFinished()
        assertEquals("back again after a lift", 40.0, BlurGeometry.sizePx(r.covers.single()), 1e-6)
    }

    @Test
    fun sizeSlidBackToWhereItBeganIsNoStep() {
        val r = Rig(CoverKind.OVAL)
        r.tap(540.0, 575.0)
        for (share in listOf(0.25, 0.03, 0.1, 0.37, 0.6, 0.99)) {
            r.ix.setSize(share); r.ix.sliderFinished()
            val before = r.covers.single()
            val steps = r.host.steps
            val at = r.sizeAt()
            r.slideSizeTo(at + 0.005f)
            assertTrue("$share: a small slide is seen", r.host.proposing)
            r.slideSizeTo(at)
            r.ix.sliderFinished()
            assertEquals("$share", before, r.covers.single())
            assertEquals("$share", steps, r.host.steps)
        }
    }

    @Test
    fun lengthSlidBackToWhereItBeganIsNoStep() {
        val (lo, hi) = Limits.COVER_MIN_LENGTH to Limits.COVER_MAX_LENGTH
        fun Rig.slideTo(at: Float) = ix.setLength((BlurGeometry.fromSlider(at.toDouble(), lo, hi) * 10).roundToInt() / 10.0)
        for (kind in listOf(CoverKind.OVAL, CoverKind.BAR)) for (length in listOf(1.0, 1.3, 1.5, 2.7, 4.0, 7.9)) {
            val r = Rig(kind)
            r.tap(540.0, 575.0)
            r.ix.setLength(length); r.ix.sliderFinished()
            for (share in (2..100).map { it * 0.01 }) {
                r.ix.setSize(share); r.ix.sliderFinished() // the length is worked out anew from the two sides
                val before = r.covers.single()
                val steps = r.host.steps
                val at = BlurGeometry.toSlider(r.ix.panel().length, lo, hi).toFloat()
                r.slideTo(if (at > 0.5f) 0f else 1f)
                r.slideTo(at)
                r.ix.sliderFinished()
                assertEquals("$kind $length at $share", before, r.covers.single())
                assertEquals("$kind $length at $share", steps, r.host.steps)
            }
        }
    }

    @Test
    fun strengthSlidBackToWhereItBeganIsNoStep() {
        val r = Rig(CoverKind.CIRCLE)
        r.tap(540.0, 575.0)
        val range = (Limits.COVER_STRENGTH_MAX - Limits.COVER_STRENGTH_MIN).toDouble()
        fun slideTo(at: Float) = r.ix.setStrength(Limits.COVER_STRENGTH_MIN + (at.toDouble() * range).roundToInt())
        for (s in Limits.COVER_STRENGTH_MIN..Limits.COVER_STRENGTH_MAX) {
            r.ix.setStrength(s); r.ix.sliderFinished()
            val steps = r.host.steps
            val at = ((r.ix.panel().style.strength - Limits.COVER_STRENGTH_MIN) / range).toFloat()
            slideTo(if (at > 0.5f) 0f else 1f)
            slideTo(at)
            r.ix.sliderFinished()
            assertEquals("$s", CoverEffect.Gaussian(s), r.covers.single().effect)
            assertEquals("$s", steps, r.host.steps)
        }
    }

    // ---------------------------------------------------------------- state and edges

    @Test
    fun deleteAndUndoLeaveNoSelectionOnAnAreaThatIsGone() {
        val r = Rig(CoverKind.STAR)
        r.tap(540.0, 575.0)
        r.ix.delete()
        assertEquals(2, r.host.steps)
        assertTrue(r.covers.isEmpty())
        assertNull(r.store.state.selectedId)
        r.host.session = r.host.session.undo()
        assertEquals(1, r.covers.size)
        r.ix.select(r.covers.single().id)
        r.ix.finishPending()
        r.host.session = r.host.session.undo()
        assertNull("before the report has arrived", r.ix.selectedCover())
        r.ix.onCommittedChanged(r.host.committed)
        assertNull(r.store.state.selectedId)
        assertFalse(r.ix.panel().selected)
        r.ix.delete()
        assertTrue(r.covers.isEmpty())
    }

    @Test
    fun finishPendingDropsAGestureAndKeepsASlide() {
        val r = Rig(CoverKind.CIRCLE)
        r.tap(540.0, 575.0)
        r.drag(Vec2(540.0, 575.0), Vec2(700.0, 575.0), lift = false)
        r.ix.finishPending()
        assertFalse(r.host.proposing)
        r.ix.dragEnd()
        assertEquals(1, r.host.steps)
        r.ix.setSize(0.5)
        r.ix.finishPending()
        assertEquals(2, r.host.steps)
        r.ix.finishPending()
        assertEquals(2, r.host.steps)
        // A slider moved by a second hand while a finger drags is left out.
        r.drag(Vec2(540.0, 575.0), Vec2(700.0, 575.0), lift = false)
        r.ix.setSize(0.1)
        r.ix.dragEnd()
        assertEquals(1000.0, r.covers.single().halfWidth, 1e-9)
        assertEquals(3, r.host.steps)
    }

    @Test
    fun theStateGoesThroughABundle() {
        for (s in listOf(BlurState(), BlurState(CoverKind.BAR, BlurStyle(EffectKind.SOLID, 1, 0xFF123456.toInt()), 42L))) {
            assertEquals(s, BlurStateCodec.decode(BlurStateCodec.encode(s)))
        }
        assertNull(BlurStateCodec.decode(listOf("9")))
        assertNull(BlurStateCodec.decode(BlurStateCodec.encode(BlurState()).also { it[3] = "0" }))
    }
}
