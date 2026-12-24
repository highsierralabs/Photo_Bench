package com.highsierralabs.photobench.feature.blur

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.CoverPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** BL-4, BL-5 and the tool's part of BL-8 through the UI. */
@RunWith(AndroidJUnit4::class)
class BlurEditTest {

    /**
     * BL-4: a tap selects; a drag, the Size slider, the rotate handle and Delete are one history step each, and what the
     * screen shows follows; Undo brings the area back. On a flipped picture, where a clockwise turn on the screen is a
     * negative change of the area's angle.
     */
    @Test
    fun anAreaIsSelectedMovedSizedTurnedAndDeleted() {
        Dev.launch("pb.geometry" to "flipped").use { d ->
            d.press(BlurTags.kind(CoverKind.BAR))
            d.press(BlurTags.effect(EffectKind.SOLID))
            d.tap(d.at(0.4, 0.5))
            d.press(BlurTags.DONE)
            assertNull(d.selected)
            d.tap(d.at(0.4, 0.5))
            assertEquals(d.covers.single(), d.selected)
            assertEquals(1, d.steps)

            val from = d.at(0.4, 0.5)
            val by = Vec2(90.0, 120.0)
            d.drag(listOf(from, from + by), 400)
            assertEquals("the drag is one step", 2, d.steps)
            val c = d.centreOnWindow(d.covers.single())
            assertTrue("it did not follow the finger: $c", (c - (from + by)).length < 2.0)
            Dev.assertColour("where it was left", Argb.BLACK, d.colour(c))

            val was = d.covers.single()
            d.slide(BlurTags.SIZE, 0.4, 0.65)
            assertEquals("the slide is one step", 3, d.steps)
            val big = d.covers.single()
            assertTrue("Size did not enlarge it", big.halfHeight > 1.4 * was.halfHeight)
            assertEquals(was.copy(halfWidth = big.halfWidth, halfHeight = big.halfHeight), big)
            assertEquals(4.0, BlurGeometry.lengthOf(big), 1e-9)

            val h = d.knob
            val end = c + Vec2(0.0, 1.4 * big.halfHeight * d.sourceToWindow.meanScale)
            Dev.assertNotColour("below it before the turn", Argb.BLACK, d.colour(end))
            // Slowly, clockwise on the screen, to 2 degrees short of upright: snapped.
            d.drag((0..22).map { Affine.rotateDegrees(it * 4.0, c.x, c.y).mapPoint(h) }, 1200)
            assertEquals("the turn is one step", 4, d.steps)
            val angle = BlurGeometry.screenAngle(d.covers.single(), d.sourceToWindow)
            assertEquals(90.0, kotlin.math.abs(angle), 1e-6)
            assertEquals(big.copy(angle = d.covers.single().angle), d.covers.single())
            Dev.assertColour("below it after the turn", Argb.BLACK, d.colour(end))
            // And by an angle the snap leaves alone: clockwise is clockwise.
            d.drag((0..10).map { Affine.rotateDegrees(it * 3.0, c.x, c.y).mapPoint(d.knobAtStart(h)) }, 600)
            assertEquals(30.0, turnBetween(angle, BlurGeometry.screenAngle(d.covers.single(), d.sourceToWindow)), 1.0)

            // The file shows it where it was left: its long end, and not where it was placed or how it lay.
            val k = d.sourceToWindow.meanScale
            val last = d.covers.single()
            val along = d.sourceToWindow.mapVector(Affine.rotateDegrees(last.angle).mapVector(Vec2(last.halfWidth, 0.0)))
            val tip = listOf(c + along * 0.6, c - along * 0.6).first { it.y < d.at(0.0, 0.95).y && it.y > d.at(0.0, 0.05).y }
            val (savedCentre, savedTip, savedLevel) = d.savedColours(listOf(c, tip, c + Vec2(2.2 * last.halfHeight * k, 0.0)))
            Dev.assertColour("saved, its centre", Argb.BLACK, savedCentre, 0)
            Dev.assertColour("saved, towards its end", Argb.BLACK, savedTip, 0)
            Dev.assertNotColour("saved, beside it", Argb.BLACK, savedLevel)

            d.press(BlurTags.DELETE)
            assertEquals("Delete is one step", 6, d.steps)
            assertTrue(d.covers.isEmpty())
            Dev.assertNotColour("after Delete", Argb.BLACK, d.colour(c))
            d.onMain { it.undo() }
            Dev.assertColour("after Undo", Argb.BLACK, d.colour(c))
        }
    }

    /** Where the knob stands after the first turn of 88 degrees from [h]: under the finger. */
    private fun Dev.knobAtStart(h: Vec2): Vec2 = knob.also { check((it - h).length > 50) { "the handle did not turn with the area" } }

    private fun turnBetween(a: Double, b: Double): Double = ((b - a) % 360.0 + 360.0) % 360.0

    /**
     * BL-5: the effect buttons, the Strength slider and the colours change the selected area, one step each, and the next
     * area starts with what was used last. BL-7's line is on the panel. Each change changes the saved file: over stripes the
     * contrast inside falls, further at a higher strength, and a Solid is its colour.
     */
    @Test
    fun theEffectControlsChangeTheAreaAndTheNextOne() {
        Dev.launch("pb.picture" to "stripes").use { d ->
            assertTrue(d.shows(BlurTags.CAUTION))
            d.press(BlurTags.kind(CoverKind.SQUARE))
            d.tap(d.at(0.25, 0.3))
            fun effect(i: Int = 0) = d.covers[i].effect
            // Inside the square, clear of its edge: 200 x 200 of the saved picture's px, five stripes across.
            fun saved(fx: Double = 0.25): PixelProbe.Stats {
                val p = d.windowToSaved.mapPoint(d.at(fx, 0.3))
                val b = d.saved()
                return PixelProbe.greyStats(b, IntRect(p.x.toInt() - 100, p.y.toInt() - 100, p.x.toInt() + 100, p.y.toInt() + 100)).also { b.recycle() }
            }
            val bare = 127.5 // black and white in equal parts
            val gaussian = saved().sd
            assertTrue("a Gaussian area's contrast is $gaussian", gaussian < 0.8 * bare)
            assertEquals(CoverEffect.Gaussian(50), effect())
            d.press(BlurTags.effect(EffectKind.PIXELATE))
            assertEquals(CoverEffect.Pixelate(50), effect())
            val pixelate = saved().sd
            assertTrue("Pixelate left the file as Gaussian had it: $pixelate, $gaussian", kotlin.math.abs(pixelate - gaussian) > 3)
            d.slide(BlurTags.STRENGTH, 0.5, 0.85)
            val strong = (effect() as CoverEffect.Pixelate).strength
            assertTrue("Strength went to $strong", strong in 75..95)
            assertEquals("place, effect, strength", 3, d.steps)
            val stronger = saved().sd
            assertTrue("more strength left more contrast: $stronger after $pixelate", stronger < pixelate - 3)
            TestReport.line("T15 effects: contrast (sd) in the saved file, bare $bare, Gaussian 50 %.1f, Pixelate 50 %.1f, Pixelate $strong %.1f".format(gaussian, pixelate, stronger))
            d.press(BlurTags.effect(EffectKind.FROSTED))
            assertEquals(CoverEffect.Frosted(strong), effect())
            // With an area selected, a tap away from every area lets go of it and places nothing; the next one places.
            d.tap(d.at(0.75, 0.3))
            assertEquals("a tap away from the selected area placed another", 1, d.covers.size)
            assertNull(d.selected)
            d.tap(d.at(0.75, 0.3))
            assertEquals("the next area", CoverEffect.Frosted(strong), effect(1))
            d.press(BlurTags.effect(EffectKind.SOLID))
            assertEquals("black until another is picked", CoverEffect.Solid(Argb.BLACK), effect(1))
            d.press(BlurTags.COLOUR_PREFIX + 3)
            assertEquals(CoverEffect.Solid(CoverPalette[3]), effect(1))
            Dev.assertColour("the picked colour, saved", CoverPalette[3], d.savedColours(listOf(d.at(0.75, 0.3))).single(), 0)
            Dev.assertColour("the picked colour", CoverPalette[3], d.colour(d.at(0.75, 0.3)))
            d.press(BlurTags.DONE)
            d.tap(d.at(0.5, 0.75))
            assertEquals("the area after that", CoverEffect.Solid(CoverPalette[3]), effect(2))
            assertEquals("the first is as it was", CoverEffect.Frosted(strong), effect(0))
            assertEquals(8, d.steps)
        }
    }

    /**
     * BL-8, the tool's part: a recreated screen keeps the kind, the effect and the selection; one recreated under a held
     * finger drops what was half done; Undo and Reset with an area selected leave no selection on an area that is gone.
     */
    @Test
    fun theStateOutlivesARecreateAndNoSelectionOutlivesItsArea() {
        Dev.launch().use { d ->
            d.press(BlurTags.kind(CoverKind.STAR))
            d.press(BlurTags.effect(EffectKind.FROSTED))
            d.tap(d.at(0.3, 0.4))
            d.press(BlurTags.DONE)
            d.tap(d.at(0.7, 0.6))
            val state = d.toolState
            val covers = d.covers
            LastBlur.last = BlurState() // what comes back must come from the saved state
            d.sc.recreate()
            Dev.settle(1000)
            assertEquals(state, d.toolState)
            assertEquals(covers, d.covers)
            assertTrue(d.shows(BlurTags.SELECTION) && d.shows(BlurTags.ROTATE_HANDLE) && d.shows(BlurTags.DELETE))

            // The finger is down and has moved the area when the screen is made anew.
            val p = d.centreOnWindow(d.selected!!)
            val down = SystemClock.uptimeMillis()
            touch(down, MotionEvent.ACTION_DOWN, p)
            try {
                for (i in 1..8) touch(down, MotionEvent.ACTION_MOVE, p + Vec2(-10.0 * i, 0.0))
                Dev.settle(200)
                assertTrue("the drag is not live", d.onMain { it.session.shown != it.session.committed })
                d.sc.recreate()
                Dev.settle(800)
            } finally {
                touch(down, MotionEvent.ACTION_UP, p + Vec2(-80.0, 0.0))
            }
            assertEquals("a half-done drag was kept", covers, d.onMain { it.session.shown.covers })
            assertEquals(2, d.steps)

            d.press("pb.test.undo")
            assertEquals(1, d.covers.size)
            assertNull(d.toolState.selectedId)
            assertTrue("the kinds are back", d.shows(BlurTags.kind(CoverKind.STAR)))
            d.tap(d.centreOnWindow(d.covers.single()))
            assertEquals(d.covers.single(), d.selected)
            d.onMain { it.commitDirect(EditDoc.unedited(it.session.committed.source)) } // Reset, as the editor does it
            Dev.settle()
            assertNull(d.toolState.selectedId)
        }
    }

    private fun touch(down: Long, action: Int, p: Vec2) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.x.toFloat(), p.y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(e, true)
        e.recycle()
    }
}
