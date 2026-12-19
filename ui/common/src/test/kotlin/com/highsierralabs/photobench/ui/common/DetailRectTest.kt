package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M12: the loupe's sharper copy sometimes showed no detail (T05's LoupeDetailTest, 4 of 12 runs). Its region was asked for
 * at a fractional frame position (focus +- 2 reach, e.g. left 404.598) at scale 1, so the renderer resampled the picture
 * between its pixels and 1 px detail blurred to flat grey (worst at half a pixel: the failing runs' lefts were .52 to .64).
 * The rectangle must lie on the region's own pixel grid (multiples of 1 / scale) and still cover what was asked.
 */
class DetailRectTest {
    private fun onGrid(v: Double, scale: Double): Boolean {
        val k = v * scale
        return kotlin.math.abs(k - Math.rint(k)) < 1e-9
    }

    @Test
    fun theDetailRectangleLiesOnThePixelGridAndCoversTheAsk() {
        for (scale in listOf(1.0, 0.5, 0.81, 2.0 / 3.0)) {
            for ((fx, fy) in listOf(550.598 to 2000.0, 404.598 + 146.3 to 1853.659 + 146.5, 12.25 to 7.75, 585.0 to 2000.0)) {
                val half = 146.3
                val r = detailRect(Vec2(fx, fy), half, scale)
                for (e in listOf(r.left, r.top, r.right, r.bottom)) assertTrue("edge $e of $r is off the 1/$scale grid", onGrid(e, scale))
                assertTrue("$r does not cover the ask", r.left <= fx - half && r.top <= fy - half && r.right >= fx + half && r.bottom >= fy + half)
                // Outward by less than one region pixel a side.
                assertEquals(fx - half, r.left, 1.0 / scale)
                assertEquals(fy + half, r.bottom, 1.0 / scale)
            }
        }
    }
}
