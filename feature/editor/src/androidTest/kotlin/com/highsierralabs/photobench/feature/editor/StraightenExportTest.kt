package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.geometry.Inscribed
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * ED-4 (1 of 1): on a 3000 x 2000 card, the dial dragged to about +10 degrees shows the fine grid while the finger is down
 * and none after; nudges bring it to exactly +10.3 ("+10.3 deg"; ten nudges change the stored angle by exactly 1.0); the
 * export is the largest upright rectangle (Inscribed.largestArea, automatic crop, Free) within 1 px, and its four corner
 * pixels and those 2 px in are opaque card pixels. Planted fault: the automatic crop keeps the unrotated picture's bounds.
 */
@RunWith(AndroidJUnit4::class)
class StraightenExportTest {
    @Test
    fun largestRectangleNoBlankCorners() {
        EditorRig("pb.tool" to "geometry").use { rig ->
            val dial = rig.main { EditorHostProbe.probe.dialInWindow }
            assertTrue("the dial is not laid out", dial.width > 100f)
            val c = Vec2(dial.center.x.toDouble(), dial.center.y.toDouble())
            val pxPerDegree = StraightenDial.DP_PER_DEGREE * rig.instr.targetContext.resources.displayMetrics.density
            val box = rig.boxOnScreen()

            // About +10 degrees: the ruler follows the finger, so the finger goes left.
            val finger = Finger.down(c)
            finger.moveTo(c + Vec2(-10.0 * pxPerDegree, 0.0), 700)
            rig.settle(300)
            val during = gridPixels(rig.boxOnScreen())
            finger.up()
            rig.settle()
            val after = gridPixels(rig.boxOnScreen())
            val t0 = StraightenDial.tenthsOf(rig.committed().geometry.angleDeg)
            TestReport.line("T05 straighten drag: tenths=$t0 gridPixels during=$during after=$after box=$box")
            assertTrue("the dial did not reach about +10 degrees (tenths $t0)", t0 in 80..120)
            assertTrue("no fine grid while the dial moved ($during grid pixels)", during > 400)
            assertTrue("the grid stayed after release ($after grid pixels)", after < during / 10)

            // Nudges to +9.3, then ten nudges: exactly one degree more.
            val toward = 93 - t0
            repeat(kotlin.math.abs(toward)) { rig.click(if (toward > 0) "pb.geometry.nudgePlus" else "pb.geometry.nudgeMinus") }
            assertEquals(93, StraightenDial.tenthsOf(rig.committed().geometry.angleDeg))
            val h = rig.historySize()
            repeat(10) { rig.click("pb.geometry.nudgePlus") }
            assertEquals("ten nudges were not ten entries", h + 10, rig.historySize())
            val angle = rig.committed().geometry.angleDeg
            assertEquals(103, StraightenDial.tenthsOf(angle))
            assertEquals(10.3, angle, 0.0)
            assertEquals("+10.3 deg", rig.find("pb.geometry.angle").text)

            // Pre-review fix E-2: after a nudge the fine grid stays about a second (rig.click waits 450 ms), then goes.
            rig.click("pb.geometry.nudgeMinus")
            val afterNudge = gridPixels(rig.boxOnScreen())
            rig.settle(1200)
            val later = gridPixels(rig.boxOnScreen())
            TestReport.line("T05 straighten nudge: gridPixels 450 ms after=$afterNudge, 1.65 s after=$later")
            assertTrue("no fine grid just after a nudge ($afterNudge grid pixels)", afterNudge > 400)
            assertTrue("the grid stayed long after a nudge ($later grid pixels)", later < afterNudge / 10)
            rig.click("pb.geometry.nudgePlus")
            rig.settle(1200)
            assertEquals(103, StraightenDial.tenthsOf(rig.committed().geometry.angleDeg))

            // The export: the largest upright rectangle with no blank corner.
            val doc = rig.committed()
            val ideal = Inscribed.largestArea(3000.0, 2000.0, 10.3)
            val e = rig.export(doc)
            try {
                TestReport.line("T05 straighten export: ${e.width}x${e.height} ideal=${ideal.width}x${ideal.height} crop=${doc.geometry.crop}")
                assertEquals(ideal.width, e.width.toDouble(), 1.0)
                assertEquals(ideal.height, e.height.toDouble(), 1.0)
                for ((x, y) in cornerProbes(e)) {
                    val p = PixelProbe.colourAt(e, x, y)
                    assertEquals("pixel ($x, $y) is not opaque", 255, Argb.alpha(p))
                    assertTrue("pixel ($x, $y) is white (the flatten colour)", !PixelProbe.matches(p, Argb.WHITE, 8))
                }
            } finally {
                e.recycle()
            }
        }
    }

    private fun cornerProbes(e: Bitmap): List<Pair<Int, Int>> {
        val w = e.width - 1
        val h = e.height - 1
        return listOf(0 to 0, w to 0, w to h, 0 to h, 2 to 2, w - 2 to 2, w - 2 to h - 2, 2 to h - 2)
    }

    /** Light grid-line pixels inside the box (inset past the box line), on screen. The card has no white. */
    private fun gridPixels(box: RectD): Int {
        val shot = Screen.capture()
        try {
            val inset = 16
            val l = (box.left + inset).roundToInt().coerceIn(0, shot.width - 1)
            val t = (box.top + inset).roundToInt().coerceIn(0, shot.height - 1)
            val r = (box.right - inset).roundToInt().coerceIn(l + 1, shot.width)
            val b = (box.bottom - inset).roundToInt().coerceIn(t + 1, shot.height)
            var n = 0
            val row = IntArray(r - l)
            for (y in t until b step 2) {
                shot.getPixels(row, 0, r - l, l, y, r - l, 1)
                for (c in row) if (Argb.red(c) > 180 && Argb.green(c) > 180 && Argb.blue(c) > 180) n++
            }
            return n
        } finally {
            shot.recycle()
        }
    }
}
