package com.highsierralabs.photobench.feature.blur

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** BL-2 and BL-3 through the UI, on the real painter: what a finger adds, on the screen as presented and in the saved file. */
@RunWith(AndroidJUnit4::class)
class BlurPlaceTest {
    private val black = Argb.BLACK

    /**
     * BL-2: with Solid chosen, a drag round a patch makes it the colour and leaves what is outside alone; the outline closes
     * by itself (the finger stops an eighth short of the start); a tiny scribble adds nothing and says so; a second finger
     * landing on a half-drawn outline pinches and adds nothing.
     */
    @Test
    fun anOutlineCoversWhatItWentRound() {
        Dev.launch().use { d ->
            d.press(BlurTags.effect(EffectKind.SOLID))
            val c = d.at(0.5, 0.5)
            val r = 200.0
            fun ring(k: Double, eighths: Int) = Vec2(c.x + k * r * cos(eighths * PI / 4), c.y + k * r * sin(eighths * PI / 4))
            val outside = (0..7).map { ring(1.2, it) }
            val before = d.colours(outside)
            d.drag((0..56).map { Vec2(c.x + r * cos(it * PI / 32), c.y + r * sin(it * PI / 32)) }, 1200)
            assertEquals(1, d.steps)
            assertEquals(CoverKind.FREEHAND, d.covers.single().kind)
            assertEquals(CoverEffect.Solid(black), d.covers.single().effect)
            assertEquals(d.covers.single(), d.selected)
            d.press(BlurTags.DONE) // the rotate handle would stand on one of the points outside
            // 0.8 of the radius is inside on every eighth but the last, whose chord passes at 0.92 of it.
            (0..7).map { ring(0.8, it) }.let(d::colours).forEachIndexed { i, saw -> Dev.assertColour("inside, eighth $i", black, saw) }
            d.colours(outside).forEachIndexed { i, saw -> Dev.assertColour("outside, eighth $i", before[i], saw) }
            d.savedColours((0..7).map { ring(0.8, it) }).forEachIndexed { i, saw -> Dev.assertColour("saved, inside, eighth $i", black, saw, 0) }
            d.savedColours(outside).forEachIndexed { i, saw -> Dev.assertColour("saved, outside, eighth $i", before[i], saw) }

            val doc = d.covers
            val q = d.at(0.15, 0.2)
            d.drag(listOf(q, q + Vec2(45.0, 0.0), q), 300)
            assertEquals("a tiny drag changed the document", doc, d.covers)
            assertEquals(1, d.steps)
            assertTrue("no word about the tiny drag", d.shows(BlurTags.NOTICE))

            // Three quarters of a ring, enough to be an area had the finger been lifted.
            val a = d.at(0.2, 0.3)
            d.drawThenPinch((0..24).map { Vec2(a.x + 80 * cos(it * PI / 16), a.y + 80 * sin(it * PI / 16)) }, a + Vec2(200.0, 100.0), a + Vec2(600.0, 500.0))
            assertEquals("a pinch added an area", doc, d.covers)
            assertTrue("the pinch did not reach the viewport", d.onMain { it.viewport.isZoomed })
        }
    }

    /**
     * BL-3: each shape is placed by one tap, upright on a turned and straightened picture as well, and shows where it was
     * tapped: a point inside is the colour, one outside (inside its box, for the star between two arms) is not. Length
     * changes an oval's and a bar's long side only.
     */
    @Test
    fun eachShapeIsPlacedByATap() {
        for (geometry in listOf("none", "turned")) Dev.launch("pb.geometry" to geometry).use { d ->
            d.press(BlurTags.effect(EffectKind.SOLID))
            // The shape's half-height across, on the screen: an eighth of the picture's short side.
            val u = d.onMain { HostGeometry.pictureOnScreen(it) }.let { minOf(it.width, it.height) } / 8
            val probes = mapOf(
                CoverKind.CIRCLE to (Vec2(0.6, 0.6) to Vec2(0.85, 0.85)),
                CoverKind.OVAL to (Vec2(1.3, 0.0) to Vec2(1.3, 0.8)),
                CoverKind.SQUARE to (Vec2(0.85, 0.85) to Vec2(1.2, 0.0)),
                CoverKind.BAR to (Vec2(1.8, 0.35) to Vec2(0.0, 0.7)),
                CoverKind.STAR to (Vec2(0.0, -0.8) to Vec2(0.5, -0.65)),
            )
            for ((kind, p) in probes) {
                val name = "$kind, geometry $geometry"
                d.press(BlurTags.kind(kind))
                val c = d.at(0.5, 0.5)
                d.tap(c)
                assertEquals(name, kind, d.covers.single().kind)
                assertEquals(name, 1, d.steps)
                val (inside, outside) = d.colours(listOf(c + p.first * u, c + p.second * u))
                Dev.assertColour("$name, inside", black, inside)
                Dev.assertNotColour("$name, outside", black, outside)
                val (savedIn, savedOut) = d.savedColours(listOf(c + p.first * u, c + p.second * u))
                Dev.assertColour("$name, saved, inside", black, savedIn, 0)
                Dev.assertNotColour("$name, saved, outside", black, savedOut)
                if (BlurGeometry.hasLength(kind)) {
                    val was = d.covers.single()
                    d.slide(BlurTags.LENGTH, if (kind == CoverKind.BAR) 0.667 else 0.2, 0.9)
                    val now = d.covers.single()
                    assertTrue("$name: Length did not lengthen it", now.halfWidth > 1.3 * was.halfWidth)
                    assertEquals("$name: Length changed something else", was.copy(halfWidth = now.halfWidth), now)
                    assertEquals(name, 2, d.steps)
                    val farther = c + Vec2(1.2 * was.halfWidth * d.sourceToWindow.meanScale, 0.0)
                    Dev.assertColour("$name, saved, longer", black, d.savedColours(listOf(farther)).single(), 0)
                    d.onMain { it.undo() }
                }
                d.onMain { it.undo() }
                Dev.settle()
                assertTrue(d.covers.isEmpty())
            }
        }
    }
}
