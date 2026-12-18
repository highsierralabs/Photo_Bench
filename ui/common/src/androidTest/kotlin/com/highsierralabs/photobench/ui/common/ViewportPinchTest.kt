package com.highsierralabs.photobench.ui.common

import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ED-2 "pinch zooms the viewport" (1 of 3), on the debug host's viewport scene, read from the screen as presented:
 * (a) a pinch spread about the card's centre, its first finger on the overlay's claim square, zooms; (b) a one-finger drag
 * from the square moves the marker and not the picture; (c) a one-finger drag elsewhere pans; (d) a claimed drag cut off by
 * a second finger puts the marker back and zooms.
 */
@RunWith(AndroidJUnit4::class)
class ViewportPinchTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val dotTop = TestPictures.CARD_DOTS[1]

    private fun settle() {
        instr.waitForIdleSync()
        Thread.sleep(400)
    }

    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    @Test
    fun pinchZoomsAndOverlayKeepsOneFinger() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "viewport").putExtra("pb.theme", "light")
        ActivityScenario.launch<DebugHostActivity>(intent).use { scenario ->
            settle()
            fun <T> onMain(f: () -> T): T { var r: T? = null; scenario.onActivity { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
            val state = onMain { ViewportSceneProbe.state!! }
            fun matrix(): Affine = onMain { state.contentToScreen }
            fun zoom(): Float = onMain { state.zoom }
            fun marker(): Vec2 = onMain { ViewportSceneProbe.marker }

            // Where the viewport sits on the screen: the red patch's centre is content (32, 32) on the 1200 x 800 card.
            val (red, region) = shot { b ->
                val r = PixelProbe.centroidOf(b, TestPictures.RED, 8)
                assertNotNull("the card's red corner is not on the screen", r)
                val vp = onMain { state.viewportSize }
                val m = matrix()
                val off = Vec2(r!!.x - m.mapX(32.0, 32.0), r.y - m.mapY(32.0, 32.0))
                r to IntRect(off.x.toInt(), off.y.toInt(), off.x.toInt() + vp.width, off.y.toInt() + vp.height)
            }
            val offset = Vec2(region.left.toDouble(), region.top.toDouble())
            fun toScreen(c: Vec2): Vec2 = matrix().mapPoint(c) + offset
            val centre = toScreen(Vec2(600.0, 400.0))
            val dot0 = shot { PixelProbe.centroidOf(it, dotTop, 8, region) }!!
            val markerScreen0 = toScreen(marker())
            assertTrue("the pinch's first finger must land on the claim square", abs(centre.x - 120 - markerScreen0.x) < 60)

            // (a) Pinch: spread 240 -> 600 px about the card's centre, the first finger on the claim square.
            InputInjector.pinch(centre, 240.0, 600.0, 600)
            settle()
            val za = zoom()
            val ratio = 600.0 / 240.0
            val (redAfter, dotA) = shot { b ->
                PixelProbe.colourAt(b, red.x.toInt(), red.y.toInt()) to PixelProbe.centroidOf(b, dotTop, 8, region)
            }
            TestReport.line("T13 pinch zoom=%.3f expected=%.3f".format(java.util.Locale.ROOT, za, ratio))
            assertTrue("pinch zoom $za is not within 10% of $ratio", abs(za - ratio) <= 0.1 * ratio)
            assertFalse("the red corner's old place is still red after the pinch", PixelProbe.matches(redAfter, TestPictures.RED, 8))
            assertNotNull(dotA)
            val k = (dotA!! - centre).length / (dot0 - centre).length
            assertTrue("the dot moved away from the centre by $k, not about $za", abs(k - za) <= 0.1 * za)

            // (b) A one-finger drag from the claim square moves the marker, not the picture, and ends where the finger
            // lifted: its moves stop 20 px short and the release comes at +200 (the drag must deliver the release position).
            val mk0 = marker()
            val from = toScreen(mk0)
            val whiteBefore = shot { PixelProbe.centroidOf(it, ViewportSceneProbe.MARKER_COLOUR, 4, region) }!!
            TwoFingers.dragLiftingAt(from, from + Vec2(0.0, 180.0), from + Vec2(0.0, 200.0), 500)
            settle()
            val mkB = marker()
            val expectedDy = 200.0 / matrix().sy
            TestReport.line("T13 lift drag marker dy=%.2f expected=%.2f (content px)".format(java.util.Locale.ROOT, mkB.y - mk0.y, expectedDy))
            assertEquals("the drag did not end at the release position", expectedDy, mkB.y - mk0.y, 0.5)
            val (whiteAfter, dotB) = shot { b ->
                PixelProbe.centroidOf(b, ViewportSceneProbe.MARKER_COLOUR, 4, region) to PixelProbe.centroidOf(b, dotTop, 8, region)
            }
            assertEquals("zoom changed by a claimed drag", za, zoom(), 1e-4f)
            assertEquals("the marker did not follow the drag (x)", whiteBefore.x, whiteAfter!!.x, 6.0)
            assertEquals("the marker did not follow the drag (y)", whiteBefore.y + 200.0, whiteAfter.y, 6.0)
            assertEquals("the picture moved under a claimed drag", dotA.x, dotB!!.x, 2.0)
            assertEquals("the picture moved under a claimed drag", dotA.y, dotB.y, 2.0)

            // (c) A one-finger drag elsewhere pans (zoomed). The card fits vertically at this zoom, so only x moves.
            val start = centre + Vec2(250.0, 150.0)
            InputInjector.drag(listOf(start, start + Vec2(200.0, 0.0)), 500, 60)
            settle()
            val dotC = shot { PixelProbe.centroidOf(it, dotTop, 8, region) }!!
            assertEquals("an unclaimed drag did not pan by its length", dotB.x + 200.0, dotC.x, 8.0)
            assertEquals(dotB.y, dotC.y, 2.0)

            // (d) A claimed drag with a second finger added: the marker goes back, the view zooms.
            val mk1 = marker()
            val z1 = zoom()
            val a = toScreen(mk1)
            // Away from the screen edges, where the system's back gesture takes a pointer (plan §9).
            assertTrue("(d) would start at x=${a.x}, inside the back-gesture edge", a.x > 120.0 && a.x + 450.0 < region.right - 60.0)
            TwoFingers.dragThenSecondFinger(
                a = a, aMid = a + Vec2(100.0, 0.0), b = a + Vec2(300.0, 0.0),
                aEnd = a + Vec2(0.0, 0.0), bEnd = a + Vec2(450.0, 0.0), firstMs = 300, secondMs = 400,
            )
            settle()
            val mk2 = marker()
            val z2 = zoom()
            TestReport.line("T13 cut-off drag zoom %.3f -> %.3f marker (%.1f,%.1f) -> (%.1f,%.1f)".format(java.util.Locale.ROOT, z1, z2, mk1.x, mk1.y, mk2.x, mk2.y))
            assertEquals("the marker is not back where it started (x)", mk1.x, mk2.x, 0.5)
            assertEquals("the marker is not back where it started (y)", mk1.y, mk2.y, 0.5)
            assertTrue("the second finger did not zoom: $z1 -> $z2", z2 > z1 * 1.2f)
        }
    }
}
