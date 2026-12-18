package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** M4: ED-2's preset change. */
class PresetTest {
    private val src = IntSize(1200, 900)

    @Test fun onAnAutomaticCropEveryPresetIsTheLargestOfItsAspectAtO() {
        for (a in listOf(0.0, 3.3, -20.0, 45.0)) for (p in AspectPreset.values()) {
            val g = GeometryOps.applyPreset(GeometryOps.straighten(Geometry.identity(src), src, a, AspectPreset.FREE), src, p)
            val want = p.ratio(src)?.let { Inscribed.largestOfAspect(1200.0, 900.0, a, it) } ?: Inscribed.largestArea(1200.0, 900.0, a)
            assertEquals("$a $p", want, g.crop)
            assertTrue(g.cropAuto)
        }
    }

    @Test fun onAHandMadeCropThePresetFitsInsideIt() {
        val gen = Gen(21)
        repeat(500) {
            val a = gen.angle()
            val crop = gen.handMadeCrop(src, a)
            val g = Geometry(0, false, a, crop, cropAuto = false)
            for (p in AspectPreset.values()) {
                val r = GeometryOps.applyPreset(g, src, p)
                assertTrue(Brute.inside(r, src))
                assertTrue(!r.cropAuto)
                if (p == AspectPreset.FREE) { assertSame(crop, r.crop); continue }
                val ratio = p.ratio(src)!!
                assertEquals("$p $crop -> ${r.crop}", ratio, r.crop.width / r.crop.height, 1e-9 * ratio)
                assertEquals(crop.centerX, r.crop.centerX, 1e-9 * 1200)
                assertEquals(crop.centerY, r.crop.centerY, 1e-9 * 900)
                assertTrue(r.crop.width <= crop.width + 1e-9 && r.crop.height <= crop.height + 1e-9)
                // Within 1 px of the ratio after snap.
                val s = GeometryOps.snap(r, src).crop
                assertTrue("$p snapped $s", abs(s.width - s.height * ratio) <= 1.0 + ratio)
            }
        }
    }

    @Test fun turnedPairsAndOriginalFollowsTheTurn() {
        assertEquals(AspectPreset.R3_4, AspectPreset.R4_3.turned())
        assertEquals(AspectPreset.R4_3, AspectPreset.R3_4.turned())
        assertEquals(AspectPreset.R2_3, AspectPreset.R3_2.turned())
        assertEquals(AspectPreset.R3_2, AspectPreset.R2_3.turned())
        assertEquals(AspectPreset.R9_16, AspectPreset.R16_9.turned())
        assertEquals(AspectPreset.R16_9, AspectPreset.R9_16.turned())
        for (p in listOf(AspectPreset.FREE, AspectPreset.ORIGINAL, AspectPreset.R1_1)) assertEquals(p, p.turned())
        for (p in AspectPreset.values()) assertEquals(p, p.turned().turned())
        assertEquals(null, AspectPreset.FREE.ratio(src))
        assertEquals(4.0 / 3.0, AspectPreset.R4_3.ratio(src)!!, 0.0)
        val g = GeometryOps.applyPreset(Geometry.identity(src), src, AspectPreset.ORIGINAL)
        val t = GeometryOps.turn(g, src, true)
        val tf = t.turnedFrameSize(src)
        assertEquals(900.0 / 1200.0, AspectPreset.ORIGINAL.ratio(tf)!!, 0.0)
        // The carried automatic crop is the automatic crop of the turned preset in the new frame.
        assertEquals(RectD.of(tf), t.crop)
        val g2 = GeometryOps.straighten(GeometryOps.applyPreset(Geometry.identity(src), src, AspectPreset.R16_9), src, 8.0, AspectPreset.R16_9)
        val t2 = GeometryOps.turn(g2, src, true)
        val want = Inscribed.largestOfAspect(900.0, 1200.0, 8.0, AspectPreset.R16_9.turned().ratio(tf)!!)
        assertTrue("${t2.crop} vs $want", abs(t2.crop.left - want.left) < 1e-9 && abs(t2.crop.top - want.top) < 1e-9 &&
            abs(t2.crop.right - want.right) < 1e-9 && abs(t2.crop.bottom - want.bottom) < 1e-9)
    }
}
