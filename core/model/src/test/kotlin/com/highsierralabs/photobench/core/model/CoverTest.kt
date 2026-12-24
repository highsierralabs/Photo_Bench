package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** v1.6 (T00 M16): the areas of the blur tool, their one outline, and the map from a strength to pixels. */
class CoverTest {
    private val blur = CoverEffect.Gaussian(50)
    private val c = Vec2(1000.0, 800.0)

    private fun shape(kind: CoverKind, hw: Double, hh: Double = hw, angle: Double = 0.0) =
        Cover(1, kind, c, hw, hh, angle, emptyList(), blur)

    private fun assertInside(cover: Cover, dx: Double, dy: Double) =
        assertTrue("$cover at $dx, $dy", CoverGeometry.contains(cover, c + Vec2(dx, dy)))

    private fun assertOutside(cover: Cover, dx: Double, dy: Double) =
        assertFalse("$cover at $dx, $dy", CoverGeometry.contains(cover, c + Vec2(dx, dy)))

    // ------------------------------------------------------------------ what the types refuse

    @Test fun strengthsColoursAndShapesAreChecked() {
        for (s in listOf(1, 50, 100)) {
            CoverEffect.Gaussian(s); CoverEffect.Pixelate(s); CoverEffect.Frosted(s)
        }
        CoverEffect.Solid(Argb.BLACK)
        val tri = listOf(Vec2(-1.0, -1.0), Vec2(1.0, -1.0), Vec2(0.0, 1.0))
        Cover(1, CoverKind.FREEHAND, c, 3.0, 9.0, 180.0, tri, blur)
        val bad: List<() -> Any> = listOf(
            { CoverEffect.Gaussian(0) }, { CoverEffect.Pixelate(101) }, { CoverEffect.Frosted(-1) },
            { CoverEffect.Solid(0x00FFFFFF) }, { CoverEffect.Solid(Argb.of(254, 0, 0, 0)) },
            { shape(CoverKind.CIRCLE, 10.0, 11.0) }, { shape(CoverKind.SQUARE, 11.0, 10.0) }, { shape(CoverKind.STAR, 10.0, 9.0) },
            { shape(CoverKind.OVAL, 10.0, 11.0) }, { shape(CoverKind.BAR, 10.0, 11.0) },
            { shape(CoverKind.CIRCLE, 0.0) }, { shape(CoverKind.CIRCLE, Double.NaN) }, { shape(CoverKind.BAR, Double.POSITIVE_INFINITY, 1.0) },
            { shape(CoverKind.CIRCLE, 10.0, angle = -180.0) }, { shape(CoverKind.CIRCLE, 10.0, angle = 180.5) },
            { shape(CoverKind.CIRCLE, 10.0, angle = Double.NaN) },
            { shape(CoverKind.CIRCLE, 10.0).copy(centre = Vec2(Double.NaN, 0.0)) },
            { shape(CoverKind.CIRCLE, 10.0).copy(outline = tri) },
            { Cover(1, CoverKind.FREEHAND, c, 3.0, 9.0, 0.0, tri.take(2), blur) },
            { Cover(1, CoverKind.FREEHAND, c, 3.0, 9.0, 0.0, tri + Vec2(1.1, 0.0), blur) },
            { Cover(1, CoverKind.FREEHAND, c, 3.0, 9.0, 0.0, tri + Vec2(0.0, Double.NaN), blur) },
        )
        bad.forEachIndexed { i, f -> assertThrows("bad value $i", IllegalArgumentException::class.java) { f() } }
    }

    // ------------------------------------------------------------------ each kind's outline

    @Test fun starHasArmsAndGapsBetweenThem() {
        val star = shape(CoverKind.STAR, 100.0)
        assertEquals(10, CoverGeometry.sourceOutline(star).size)
        assertEquals("the first tip is straight up", c + Vec2(0.0, -100.0), CoverGeometry.sourceOutline(star).first())
        for (arm in 0 until 5) {
            val tip = 2 * PI * arm / 5
            assertInside(star, 97 * sin(tip), -97 * cos(tip))
            assertOutside(star, 101 * sin(tip), -101 * cos(tip))
            val gap = tip + PI / 5
            assertInside(star, 48 * sin(gap), -48 * cos(gap))
            assertOutside(star, 52 * sin(gap), -52 * cos(gap))
        }
        // Turned by half an arm, a gap points up and a tip down.
        val turned = shape(CoverKind.STAR, 100.0, angle = 180.0)
        assertInside(turned, 0.0, 97.0)
        assertOutside(turned, 0.0, -52.0)
    }

    @Test fun ovalAndCircleReachTheirEnds() {
        val oval = shape(CoverKind.OVAL, 300.0, 100.0)
        assertInside(oval, 299.5, 0.0); assertInside(oval, -299.5, 0.0); assertInside(oval, 0.0, 99.5); assertInside(oval, 0.0, -99.5)
        assertOutside(oval, 300.5, 0.0); assertOutside(oval, 0.0, 100.5)
        assertOutside(oval, 240.0, 80.0) // in the box, outside the ellipse
        assertEquals(RectD(700.0, 700.0, 1300.0, 900.0), CoverGeometry.bounds(oval))
        val upright = shape(CoverKind.OVAL, 300.0, 100.0, 90.0)
        assertInside(upright, 0.0, 299.5); assertOutside(upright, 299.5, 0.0)
        assertEquals(RectD(900.0, 500.0, 1100.0, 1100.0), CoverGeometry.bounds(upright))
        assertInside(shape(CoverKind.CIRCLE, 100.0), 70.0, 70.0)
        assertOutside(shape(CoverKind.CIRCLE, 100.0), 71.5, 71.5)
    }

    @Test fun noEllipseChordIsFarFromTheCurve() {
        for (r in listOf(0.1, 1.0, 40.0, 333.3, 4080.0, 26_000.0)) for (ratio in listOf(1.0, 4.0)) {
            val cover = shape(if (ratio == 1.0) CoverKind.CIRCLE else CoverKind.OVAL, r, r / ratio)
            val o = CoverGeometry.sourceOutline(cover)
            assertTrue("$r: ${o.size} points", o.size in 32..720 && o.size % 4 == 0)
            assertTrue("no point is repeated", o.toSet().size == o.size)
            for (i in o.indices) {
                val a = o[i]
                val b = o[(i + 1) % o.size]
                val a1 = 2 * PI * i / o.size
                val mid = a1 + PI / o.size
                val curve = c + Vec2(r * cos(mid), r / ratio * sin(mid))
                // Distance from the curve's own point to the chord's line.
                val d = abs((b.x - a.x) * (a.y - curve.y) - (a.x - curve.x) * (b.y - a.y)) / (b - a).length
                assertTrue("r $r ratio $ratio chord $i is $d px off", d <= 0.25 + 1e-6)
            }
        }
        assertEquals(720, CoverGeometry.sourceOutline(shape(CoverKind.CIRCLE, 60_000.0)).size)
    }

    @Test fun aTurnedBarCoversItsLongSideOnly() {
        val bar = shape(CoverKind.BAR, 200.0, 50.0, 30.0)
        val along = Vec2(cos(PI / 6), sin(PI / 6)) // clockwise on screen: down to the right
        val across = Vec2(-along.y, along.x)
        assertInside(bar, 199 * along.x, 199 * along.y)
        assertOutside(bar, 201 * along.x, 201 * along.y)
        assertInside(bar, 49 * across.x, 49 * across.y)
        assertOutside(bar, 51 * across.x, 51 * across.y)
        assertOutside(bar, 199 * along.x, -199 * along.y)
        val corner = along * 199.0 + across * 49.0
        assertInside(bar, corner.x, corner.y)
        val square = shape(CoverKind.SQUARE, 100.0)
        assertEquals(listOf(Vec2(900.0, 700.0), Vec2(1100.0, 700.0), Vec2(1100.0, 900.0), Vec2(900.0, 900.0)), CoverGeometry.sourceOutline(square))
    }

    @Test fun localFrameIsSourcePixelsTurnedAndMoved() {
        val bar = shape(CoverKind.BAR, 200.0, 50.0, 30.0)
        val local = CoverGeometry.localToSource(bar)
        assertEquals(1.0, local.det, 1e-12)
        assertEquals(c, local.mapPoint(Vec2.ZERO))
        val a = local.mapPoint(Vec2(200.0, -50.0))
        val b = CoverGeometry.unitToSource(bar).mapPoint(Vec2(1.0, -1.0))
        assertEquals(a.x, b.x, 1e-9); assertEquals(a.y, b.y, 1e-9)
        assertEquals(a.x, CoverGeometry.sourceOutline(bar)[1].x, 1e-9)
    }

    // ------------------------------------------------------------------ inside, against an independent count

    /** The winding number as the total turn of the outline seen from p: another method than the ray count in the code. */
    private fun turns(o: List<Vec2>, p: Vec2): Int {
        var sum = 0.0
        for (i in o.indices) {
            val a = o[i] - p
            val b = o[(i + 1) % o.size] - p
            sum += atan2(a.x * b.y - a.y * b.x, a.x * b.x + a.y * b.y)
        }
        return (sum / (2 * PI)).roundToInt()
    }

    @Test fun containsAgreesWithABruteForceCountOnSelfCrossingOutlines() {
        val rnd = Random(20261223)
        val pentagram = List(5) { i -> Vec2(1000 + 300 * sin(4 * PI * i / 5), 800 - 300 * cos(4 * PI * i / 5)) }
        val random = List(4) { List(12) { Vec2(rnd.nextDouble(400.0, 1600.0), rnd.nextDouble(300.0, 1300.0)) } }
        var twice = 0
        for (points in random + listOf(pentagram)) {
            val cover = CoverGeometry.freehand(1, points, 4000, blur)!!.copy(angle = 25.0)
            val outline = CoverGeometry.sourceOutline(cover)
            repeat(3000) {
                val p = Vec2(rnd.nextDouble(200.0, 1800.0), rnd.nextDouble(100.0, 1500.0))
                val w = turns(outline, p)
                if (abs(w) == 2) twice++
                assertEquals("$p, winding $w", w != 0, CoverGeometry.contains(cover, p))
            }
        }
        assertTrue("points wound twice were tried: $twice", twice > 100)
        // The middle of the five-pointed scribble, a hole under the even-odd rule, is covered.
        assertTrue(CoverGeometry.contains(CoverGeometry.freehand(1, pentagram, 4000, blur)!!, Vec2(1000.0, 800.0)))
    }

    // ------------------------------------------------------------------ freehand

    @Test fun freehandKeepsTheOutlineWhereItWasDrawn() {
        val drawn = List(40) { i -> Vec2(1200 + 250 * cos(2 * PI * i / 40), 900 + 100 * sin(2 * PI * i / 40)) }
        val cover = CoverGeometry.freehand(7, drawn, 4000, blur)!!
        assertEquals(7L, cover.id)
        assertEquals(CoverKind.FREEHAND, cover.kind)
        assertEquals(blur, cover.effect)
        assertEquals(0.0, cover.angle, 0.0)
        assertEquals(1200.0, cover.centre.x, 1e-9); assertEquals(900.0, cover.centre.y, 1e-9)
        assertEquals(250.0, cover.halfWidth, 1e-9); assertEquals(100.0, cover.halfHeight, 1e-9)
        val back = CoverGeometry.sourceOutline(cover)
        assertEquals(drawn.size, back.size)
        for ((a, b) in drawn.zip(back)) assertTrue("$a -> $b", (a - b).length < 1e-9)
        assertTrue(cover.outline.none { it.x.equals(-0.0) || it.y.equals(-0.0) })
    }

    @Test fun freehandThinsByTheLongSide() {
        // One point a px along three sides of a 400 px square: on a 4000 px picture the step is 4 px.
        val dense = List(400) { Vec2(100.0 + it, 100.0) } + List(400) { Vec2(500.0, 100.0 + it) } + List(400) { Vec2(500.0 - it, 500.0) }
        assertEquals(300, CoverGeometry.freehand(1, dense, 4000, blur)!!.outline.size)
        // A last point back at the first is dropped: the outline closes itself.
        val closed = listOf(Vec2(100.0, 100.0), Vec2(500.0, 100.0), Vec2(500.0, 500.0), Vec2(101.0, 101.0))
        assertEquals(3, CoverGeometry.freehand(1, closed, 4000, blur)!!.outline.size)
    }

    @Test fun freehandRefusesWhatEnclosesNothing() {
        fun none(what: String, vararg p: Vec2) = assertNull(what, CoverGeometry.freehand(1, p.toList(), 4000, blur))
        none("nothing")
        none("a tap", Vec2(5.0, 5.0))
        none("two points", Vec2(0.0, 0.0), Vec2(900.0, 900.0))
        none("three on a level line", Vec2(0.0, 50.0), Vec2(500.0, 50.0), Vec2(1000.0, 50.0))
        none("three on an upright line", Vec2(50.0, 0.0), Vec2(50.0, 500.0), Vec2(50.0, 1000.0))
        none("three on a slanted line", Vec2(0.0, 0.0), Vec2(300.0, 100.0), Vec2(900.0, 300.0))
        none("there and back", Vec2(0.0, 0.0), Vec2(900.0, 300.0), Vec2(600.0, 200.0), Vec2(300.0, 100.0))
        // The least area on this picture is a square of 20 px.
        none("a tiny scribble", Vec2(0.0, 0.0), Vec2(18.0, 0.0), Vec2(18.0, 18.0), Vec2(0.0, 18.0))
        assertNotNull(CoverGeometry.freehand(1, listOf(Vec2(0.0, 0.0), Vec2(22.0, 0.0), Vec2(22.0, 22.0), Vec2(0.0, 22.0)), 4000, blur))
        assertThrows(IllegalArgumentException::class.java) { CoverGeometry.freehand(1, listOf(Vec2(Double.NaN, 0.0)), 4000, blur) }
    }

    /** The two loops have opposite directions, so the signed (shoelace) area of the whole is nothing: it still encloses both. */
    @Test fun aFigureOfEightIsAnArea() {
        val eight = listOf(Vec2(0.0, 0.0), Vec2(400.0, 400.0), Vec2(400.0, 0.0), Vec2(0.0, 400.0))
        val cover = CoverGeometry.freehand(1, eight, 4000, blur)
        assertNotNull(cover)
        assertTrue(CoverGeometry.contains(cover!!, Vec2(40.0, 200.0)))
        assertTrue(CoverGeometry.contains(cover, Vec2(360.0, 200.0)))
        assertFalse(CoverGeometry.contains(cover, Vec2(200.0, 40.0)))
    }

    // ------------------------------------------------------------------ strengths

    @Test fun strengthEndsAreTheRangesOfTheDesign() {
        val long = 4000
        val g1 = CoverGeometry.scale(CoverEffect.Gaussian(1), long)
        val g100 = CoverGeometry.scale(CoverEffect.Gaussian(100), long)
        assertEquals(32.0, g1.sigmaPx, 1e-9); assertEquals(200.0, g100.sigmaPx, 1e-9)
        assertEquals(16.0, g1.cellPx, 1e-9); assertTrue(g1.drawSmooth); assertEquals(0.0, g1.reachPx, 0.0)
        val p1 = CoverGeometry.scale(CoverEffect.Pixelate(1), long)
        assertEquals(CoverScale(48.0, 0.0, 0.0, false), p1.copy(cellPx = p1.cellPx.let { Math.round(it * 1e9) / 1e9 }))
        assertEquals(240.0, CoverGeometry.scale(CoverEffect.Pixelate(100), long).cellPx, 1e-9)
        val f1 = CoverGeometry.scale(CoverEffect.Frosted(1), long)
        val f100 = CoverGeometry.scale(CoverEffect.Frosted(100), long)
        assertEquals(60.0, f1.reachPx, 1e-9); assertEquals(240.0, f100.reachPx, 1e-9)
        assertEquals(10.0, f1.cellPx, 1e-9); assertEquals(10.0, f100.cellPx, 1e-9); assertFalse(f1.drawSmooth)
    }

    @Test fun strengthsAreEvenByRatioAndScaleWithThePicture() {
        val factor = (0.05 / 0.008).pow(1.0 / 99)
        for (s in 1..99) {
            val a = CoverGeometry.scale(CoverEffect.Gaussian(s), 4000).sigmaPx
            val b = CoverGeometry.scale(CoverEffect.Gaussian(s + 1), 4000).sigmaPx
            assertEquals("step $s", factor, b / a, 1e-12)
            assertEquals(2 * a, CoverGeometry.scale(CoverEffect.Gaussian(s), 8000).sigmaPx, 1e-9)
        }
        val p = { s: Int -> CoverGeometry.scale(CoverEffect.Pixelate(s), 4000).cellPx }
        val f = { s: Int -> CoverGeometry.scale(CoverEffect.Frosted(s), 4000).reachPx }
        for (s in 1..98) {
            assertEquals(p(s + 1) / p(s), p(s + 2) / p(s + 1), 1e-12)
            assertEquals(f(s + 1) / f(s), f(s + 2) / f(s + 1), 1e-12)
        }
    }

    @Test fun aTinyPictureStillGetsAVisibleEffect() {
        for (long in listOf(1, 40, 199)) {
            assertEquals(CoverGeometry.scale(CoverEffect.Pixelate(1), 200), CoverGeometry.scale(CoverEffect.Pixelate(1), long))
            assertTrue(CoverGeometry.scale(CoverEffect.Pixelate(1), long).cellPx >= 2.0)
            val f = CoverGeometry.scale(CoverEffect.Frosted(1), long)
            assertTrue("$f", f.cellPx >= 1.0 && f.reachPx >= 2 * f.cellPx)
        }
    }

    // ------------------------------------------------------------------ order, angles

    @Test fun solidAreasArePaintedLast() {
        val a = shape(CoverKind.CIRCLE, 10.0).copy(id = 1, effect = CoverEffect.Solid(Argb.BLACK))
        val b = a.copy(id = 2, effect = CoverEffect.Frosted(3))
        val d = a.copy(id = 3, effect = CoverEffect.Solid(Argb.WHITE))
        val e = a.copy(id = 4, effect = CoverEffect.Pixelate(9))
        assertEquals(listOf(2L, 4L, 1L, 3L), CoverGeometry.paintOrder(listOf(a, b, d, e)).map { it.id })
    }

    @Test fun anglesWrapIntoTheCoversRange() {
        val zero = java.lang.Double.doubleToRawLongBits(0.0)
        for ((d, want) in listOf(190.0 to -170.0, -180.0 to 180.0, 180.0 to 180.0, 540.0 to 180.0, -190.0 to 170.0, 45.5 to 45.5)) {
            assertEquals("$d", want, CoverGeometry.wrapDegrees(d), 1e-12)
            shape(CoverKind.CIRCLE, 1.0, angle = CoverGeometry.wrapDegrees(d))
        }
        for (d in listOf(-0.0, 360.0, -360.0)) assertEquals("$d", zero, java.lang.Double.doubleToRawLongBits(CoverGeometry.wrapDegrees(d)))
        assertThrows(IllegalArgumentException::class.java) { CoverGeometry.wrapDegrees(Double.NaN) }
    }
}
