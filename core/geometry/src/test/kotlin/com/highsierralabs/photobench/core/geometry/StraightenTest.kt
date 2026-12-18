package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

/** M4: ED-4 as D-18 reads it. */
class StraightenTest {
    private val src = IntSize(1200, 900)

    /** 0 -> 45 -> -45 -> 0 in tenths, as T05's dial steps. */
    private val sweep: List<Double> = (0..450).map { it / 10.0 } + (449 downTo -450).map { it / 10.0 } + (-449..0).map { it / 10.0 }

    @Test fun anAutomaticCropUnderFreeIsTheLargestAreaAtEveryAngle() {
        val start = Geometry.identity(src)
        for (a in sweep) {
            val g = GeometryOps.straighten(start, src, a, AspectPreset.FREE)
            assertEquals("$a", Inscribed.largestArea(1200.0, 900.0, a), g.crop)
            assertTrue(g.cropAuto)
            assertTrue("$a", Brute.inside(g, src))
        }
        assertTrue(GeometryOps.straighten(start, src, 0.0, AspectPreset.FREE).isIdentity(src))
        val r10 = GeometryOps.straighten(start, src, 10.0, AspectPreset.FREE).crop
        val r30 = GeometryOps.straighten(start, src, 30.0, AspectPreset.FREE).crop
        assertTrue(abs(r10.width / r10.height - r30.width / r30.height) > 1e-3)
    }

    @Test fun anAutomaticCropUnderAPresetIsTheLargestOfItsAspect() {
        for (p in listOf(AspectPreset.R16_9, AspectPreset.R1_1, AspectPreset.ORIGINAL)) {
            val start = GeometryOps.applyPreset(Geometry.identity(src), src, p)
            for (a in sweep) {
                val g = GeometryOps.straighten(start, src, a, p)
                assertEquals("$p $a", Inscribed.largestOfAspect(1200.0, 900.0, a, p.ratio(src)!!), g.crop)
                assertTrue(g.cropAuto)
            }
        }
        // ORIGINAL back at 0 degrees is the whole picture again.
        assertTrue(GeometryOps.straighten(Geometry.identity(src), src, 0.0, AspectPreset.ORIGINAL).isIdentity(src))
    }

    @Test fun aHandMadeCropIsKeptWhileItFitsAndShrunkAboutItsCentreAfter() {
        // Off-centre, drawn by hand.
        val drawn = RectD(150.0, 140.0, 1050.0, 700.0)
        val start = Geometry(0, false, 0.0, drawn, cropAuto = false)
        for (a in listOf(0.1, 2.0, 5.0)) assertSame("$a", drawn, GeometryOps.straighten(start, src, a, AspectPreset.FREE).crop)
        var firstMiss = Double.NaN
        for (a in sweep) {
            val g = GeometryOps.straighten(start, src, a, AspectPreset.R16_9)
            assertFalse(g.cropAuto)
            assertTrue("$a", Brute.inside(g, src))
            val fits = Brute.containsBox(1200.0, 900.0, a, drawn, 0.0)
            if (fits) {
                assertSame("$a fits: kept as drawn", drawn, g.crop)
            } else {
                if (firstMiss.isNaN()) firstMiss = a
                val c = g.crop
                assertNotEquals("$a: not the automatic box", Inscribed.largestArea(1200.0, 900.0, a), c)
                assertTrue("$a: never larger than drawn", c.width < drawn.width && c.height < drawn.height)
                if (min(c.width, c.height) > 16.0 + 1e-6) {
                    assertEquals("$a centre", drawn.centerX, c.centerX, 1e-9)
                    assertEquals("$a centre", drawn.centerY, c.centerY, 1e-9)
                    assertEquals("$a aspect", drawn.width / drawn.height, c.width / c.height, 1e-9)
                    assertFalse("$a least shrink", Brute.containsBox(1200.0, 900.0, a, Brute.scaled(c, 1 + 1e-6), 0.0))
                }
            }
        }
        assertTrue("the sweep went past the angle where the drawn crop fits ($firstMiss)", !firstMiss.isNaN())
        // Back where it fitted: the drawn size again.
        assertSame(drawn, GeometryOps.straighten(start, src, 1.0, AspectPreset.FREE).crop)
    }

    @Test fun aHandMadeCropWhoseCentreIsCutAwayMovesTowardTheCentre() {
        val drawn = RectD(0.0, 0.0, 60.0, 60.0)
        val start = Geometry(0, false, 0.0, drawn, cropAuto = false)
        val g = GeometryOps.straighten(start, src, 30.0, AspectPreset.FREE)
        assertTrue(Brute.inside(g, src))
        assertTrue("${g.crop}", min(g.crop.width, g.crop.height) >= 16.0 - 1e-9)
        assertTrue(g.crop.centerX > 30.0 && g.crop.centerY > 30.0)
        assertFalse(g.cropAuto)
    }

    @Test fun anglesClampAndTenthsCount() {
        val start = Geometry.identity(src)
        assertEquals(45.0, GeometryOps.straighten(start, src, 60.0, AspectPreset.FREE).angleDeg, 0.0)
        assertEquals(-45.0, GeometryOps.straighten(start, src, -100.0, AspectPreset.FREE).angleDeg, 0.0)
        assertEquals(0.0, GeometryOps.straighten(start, src, Double.NaN, AspectPreset.FREE).angleDeg, 0.0)
        assertEquals(0.0, GeometryOps.straighten(start, src, Double.POSITIVE_INFINITY, AspectPreset.FREE).angleDeg, 0.0)
        for (k in 0 until 450) {
            val a = GeometryOps.straighten(start, src, k / 10.0, AspectPreset.FREE).crop
            val b = GeometryOps.straighten(start, src, (k + 1) / 10.0, AspectPreset.FREE).crop
            assertNotEquals("tenth $k", a, b)
        }
    }
}
