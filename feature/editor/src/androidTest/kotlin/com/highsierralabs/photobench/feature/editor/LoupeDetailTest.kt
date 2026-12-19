package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.BenchPalette
import com.highsierralabs.photobench.ui.common.LoupeDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** v1.2 review repairs (3, 13): the top half 1 px black and white stripes; the bottom half white at 50% alpha. */
object DetailCard {
    const val TRANSLUCENT: Int = 0x80FFFFFF.toInt()

    fun bitmap(width: Int, height: Int): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val stripes = IntArray(width) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val clear = IntArray(width) { TRANSLUCENT }
        for (y in 0 until height) b.setPixels(if (y < height / 2) stripes else clear, 0, width, 0, y, width, 1)
        return b
    }
}

/**
 * Review findings 3 and 13 (ED-11, ED-7) on a 6000 x 4000 picture made in code ([DetailCard]): the viewport zoomed 3x about
 * the left handle, so the loupe shows about 1.4 loupe px a source px, past what the 2400 px preview holds. While the left
 * edge is held:
 * - 13: inside the box, the stripes reach the loupe as black and white pixels (only the full-resolution detail has them;
 *   the preview's copy is a grey blur there);
 * - 3: inside the box, the translucent white reads as the saved file's pixel composited once over the loupe's backdrop,
 *   not twice (the sharp region over the base).
 * Planted faults: the scene's detail call skipped; the region drawn straight over the base.
 */
@RunWith(AndroidJUnit4::class)
class LoupeDetailTest {
    private fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000

    /**
     * One screenshot: the share of the expected dark-light alternations along the stripes row (0.4 r above the loupe's
     * centre, inside the box), and the median luma of the translucent row (0.4 r below it, inside the box).
     */
    private fun measure(c: Vec2, r: Double, k: Double): Pair<Double, Int> {
        val b = Screen.capture()
        try {
            val y = (c.y - 0.4 * r).roundToInt()
            val xs = (c.x + 0.12 * r).roundToInt()..(c.x + 0.7 * r).roundToInt()
            // Alternations between dark (< 96) and light (> 160), with hysteresis: the 1 px stripes give one about every k
            // loupe px; the preview's copy holds none of them (a flat or slowly beating grey).
            var state = 0
            var flips = 0
            for (x in xs) {
                val v = luma(b.getPixel(x, y))
                val s = if (v < 96) -1 else if (v > 160) 1 else state
                if (state != 0 && s != state) flips++
                state = s
            }
            val expected = xs.count() / k
            val ty = (c.y + 0.4 * r).roundToInt()
            val tv = ((c.x + 0.2 * r).roundToInt()..(c.x + 0.6 * r).roundToInt() step 7).map { luma(b.getPixel(it, ty)) }.sorted()
            return flips / expected to tv[tv.size / 2]
        } finally {
            b.recycle()
        }
    }

    @Test
    fun detailReachesTheLoupeOnceOverTranslucentPixels() {
        EditorRig("pb.picture" to "detail", "pb.size" to "6000x4000", "pb.tool" to "geometry").use { rig ->
            val density = rig.instr.targetContext.resources.displayMetrics.density
            val r = LoupeDefaults.Diameter.value * density / 2.0
            val origin = rig.main { Vec2(it.viewportInWindow.left.toDouble(), it.viewportInWindow.top.toDouble()) }
            val h0 = rig.handle(CropHandle.LEFT)
            // 5x: about 2 loupe px a source px whatever the fit margin (at 1.3 the filtered 1 px stripes lose their contrast).
            rig.main { it.viewport.zoomBy(5f, Offset((h0.x - origin.x).toFloat(), (h0.y - origin.y).toFloat())) }
            rig.settle(800)
            val start = rig.handle(CropHandle.LEFT)
            val finger = Finger.down(start)
            finger.moveTo(start + Vec2(420.0, 0.0), 600)
            val still = android.os.SystemClock.uptimeMillis()
            val requestsAtStill = CropLoupeProbe.detailRequests
            rig.instr.waitForIdleSync()
            assertTrue("no loupe while the crop edge is held", CropLoupeProbe.showing)
            val c = Vec2(origin.x + CropLoupeProbe.centreX, origin.y + CropLoupeProbe.centreY)
            val m = rig.frameToScreen()
            val k = LoupeDefaults.MAGNIFICATION * m.sx
            val doc = rig.proposal()!!
            // The finger stays still; the sharp copy is waited for on its own condition (the stripes on screen), with a
            // ceiling of 10 s, and its arrival time after the finger stopped is reported.
            var measured = measure(c, r, k)
            var captures = 1
            while (measured.first < 0.5 && android.os.SystemClock.uptimeMillis() - still < 10_000) {
                finger.hold(150)
                measured = measure(c, r, k)
                captures++
            }
            val arrivalMs = android.os.SystemClock.uptimeMillis() - still
            TestReport.line(
                "T05 loupe detail arrival: ${if (measured.first >= 0.5) "${arrivalMs} ms" else "not within 10 s"} after the finger stopped, " +
                    "$captures captures, requests ${CropLoupeProbe.detailRequests} (${CropLoupeProbe.detailRequests - requestsAtStill} while still)",
            )
            if (measured.first < 0.5) {
                val log = rig.instr.uiAutomation.executeShellCommand("logcat -d -s PB_LOUPE:*")
                val text = android.os.ParcelFileDescriptor.AutoCloseInputStream(log).bufferedReader().readText()
                TestReport.line("T05 loupe detail PB_LOUPE log: ${text.lines().takeLast(10).joinToString(" | ")}")
            }
            val (fraction, translucent) = try {
                measured
            } finally {
                finger.up()
            }
            rig.settle(400)

            // The saved file's pixel there (a small crop of the bottom half: one export, not the whole 24 MP).
            val fy = 2000 + 0.4 * r / k
            val fx = doc.geometry.crop.left + 0.4 * r / k
            val small = doc.copy(geometry = doc.geometry.copy(crop = RectD(Math.floor(fx) - 8, Math.floor(fy) - 8, Math.floor(fx) + 8, Math.floor(fy) + 8), cropAuto = false))
            val file = rig.export(small)
            val px = try { file.getPixel(8, 8) } finally { file.recycle() }
            val a = ((px ushr 24) and 0xFF) / 255.0
            val back = BenchPalette.Dark.backdrop and 0xFF
            val once = (luma(px or (0xFF shl 24)) * a + back * (1 - a)).roundToInt()
            val twice = (luma(px or (0xFF shl 24)) * a + once * (1 - a)).roundToInt()
            TestReport.line(
                String.format(
                    Locale.ROOT, "T05 loupe detail: k %.3f, stripes row %.2f of the expected dark-light flips, translucent %d (file argb %08x: once %d, twice %d), detail requests %d",
                    k, fraction, translucent, px, once, twice, CropLoupeProbe.detailRequests,
                ),
            )
            assertEquals("the translucent picture in the loupe is not the file's pixel over the backdrop once (twice would be $twice)", once.toDouble(), translucent.toDouble(), 8.0)
            assertTrue(String.format(Locale.ROOT, "the full-resolution detail did not reach the loupe: %.2f of the stripes' dark-light flips", fraction), fraction >= 0.5)
            assertTrue("the test cannot tell once from twice", abs(twice - once) > 24)
        }
    }
}
