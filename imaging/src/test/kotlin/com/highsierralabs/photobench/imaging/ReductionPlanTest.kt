package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReductionPlanTest {
    private val big = IntSize(8160, 6120)

    private fun check(p: ReductionPlan, scale: Double) {
        // The chain lands on the scale: 1 / reduction * finalFactor == scale.
        assertEquals(scale, p.finalFactor / p.reduction, 1e-12)
    }

    @Test
    fun jpegSampleIsPowerOfTwoAtMost8() {
        val cases = mapOf(0.9 to 1, 0.5 to 2, 0.3 to 2, 0.25 to 4, 0.2 to 4, 0.125 to 8, 0.05 to 8, 0.001 to 8)
        for ((s, sample) in cases) {
            val p = ReductionPlan.plan(big, PictureFormat.JPEG, s)
            assertEquals("scale $s", sample, p.sampleSize)
            assertTrue(Integer.bitCount(p.sampleSize) == 1 && p.sampleSize <= 8)
            check(p, s)
        }
    }

    @Test
    fun halvingsLeaveFinalFactorAboveHalf() {
        for (s in listOf(0.9, 0.5, 0.37, 0.125, 0.1, 0.0625, 0.01, 0.001)) {
            for (f in listOf(PictureFormat.JPEG, PictureFormat.PNG, PictureFormat.WEBP)) {
                val p = ReductionPlan.plan(big, f, s)
                assertTrue("$f $s: ${p.finalFactor}", p.finalFactor > 0.5 && p.finalFactor <= 1.0)
                check(p, s)
            }
        }
        val p = ReductionPlan.plan(big, PictureFormat.JPEG, 0.01)
        assertEquals(8, p.sampleSize)
        assertEquals(3, p.halvings) // 0.08 -> 0.16 -> 0.32 -> 0.64
    }

    @Test
    fun enlargementDecodesFull() {
        val p = ReductionPlan.plan(big, PictureFormat.JPEG, 2.5)
        assertEquals(ReductionPlan(1, 0, 2.5), p)
        assertEquals(ReductionPlan(1, 0, 1.0), ReductionPlan.plan(big, PictureFormat.PNG, 1.0))
    }

    @Test
    fun pngAndWebpDecodeFull() {
        // 1/8 exactly: no decoder sample, three averaging halvings, nothing left for the final draw.
        for (f in listOf(PictureFormat.PNG, PictureFormat.WEBP)) {
            assertEquals(ReductionPlan(1, 3, 1.0), ReductionPlan.plan(IntSize(4096, 4096), f, 0.125))
            assertEquals(ReductionPlan(1, 1, 0.74), ReductionPlan.plan(IntSize(4096, 4096), f, 0.37))
        }
        assertEquals(ReductionPlan(8, 0, 1.0), ReductionPlan.plan(IntSize(4096, 4096), PictureFormat.JPEG, 0.125))
    }

    @Test
    fun nonJpegOverBudgetSamples() {
        val huge = IntSize(12000, 10000) // 120 MP
        val p = ReductionPlan.plan(huge, PictureFormat.PNG, 0.1)
        assertEquals(2, p.sampleSize)
        check(p, 0.1)
        assertEquals(1, ReductionPlan.plan(huge, PictureFormat.PNG, 0.1, nonJpegBudgetPx = 200_000_000).sampleSize)
        assertEquals(2, ReductionPlan.plan(huge, PictureFormat.WEBP, 1.0).sampleSize)
    }

    @Test
    fun nonUniformScaleUsesLargerAxis() {
        assertEquals(0.5, ReductionPlan.axisScale(Affine.scale(0.2, 0.5)), 1e-12)
        val turned = Affine.rotateDegrees(30.0) then Affine.scale(0.25)
        assertEquals(0.25, ReductionPlan.axisScale(turned), 1e-12)
        val quarter = Affine(0.0, -0.3, 10.0, 0.7, 0.0, 0.0)
        assertEquals(0.7, ReductionPlan.axisScale(quarter), 1e-12)
    }
}
