package com.highsierralabs.photobench.ui.common

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * ED-11, the crop magnifier (architecture.md §12.3), on the debug host's loupe scene: while a scripted drag of the vertical
 * crop line is held (down and moves, no lift), the loupe is up and left of the finger, its centre line falls on the crop
 * edge (the card's columns are numbered by colour: the columns either side of the loupe's line are the card's columns
 * either side of the edge, magnified 3x), and after the lift it is gone.
 */
@RunWith(AndroidJUnit4::class)
class LoupeTest {
    private val instr = InstrumentationRegistry.getInstrumentation()

    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    @Test
    fun heldDragShowsTheEdgeColumnAtTheCentre() {
        LoupeSceneProbe.lineX = 384.0
        LoupeSceneProbe.lineY = 256.0
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "loupe").putExtra("pb.theme", "light")
        ActivityScenario.launch<DebugHostActivity>(intent).use {
            instr.waitForIdleSync()
            Thread.sleep(500)
            val state = LoupeSceneProbe.state!!
            val origin = LoupeSceneProbe.origin
            val m0 = state.contentToScreen
            fun toScreen(p: Offset) = Vec2(origin.x + p.x.toDouble(), origin.y + p.y.toDouble())
            val start = Vec2(origin.x + m0.mapX(LoupeSceneProbe.lineX, 0.0), origin.y + m0.mapY(0.0, 520.0))

            // Down on the vertical line, then moves to the right; the finger stays down.
            val finger = V12Input.Finger(start)
            finger.moveTo(start + Vec2(90.0, -20.0), 300)
            instr.waitForIdleSync()
            Thread.sleep(600)
            assertTrue("the loupe is not showing while the finger is down", LoupeSceneProbe.holding)
            val calls = (LoupeSceneProbe.imaging as com.highsierralabs.photobench.testing.FakeImaging).regionCalls
            TestReport.line("T13 loupe detail: ${calls.size} region call(s), held=${LoupeSceneProbe.detailHeld}, last ${calls.lastOrNull()?.let { "${it.frameRect} scale=${it.scale}" }}")
            assertTrue("no sharper copy was asked for or shown", calls.isNotEmpty() && LoupeSceneProbe.detailHeld)
            val loupe = LoupeSceneProbe.loupe!!
            val c = toScreen(LoupeSceneProbe.centre)
            val f = toScreen(LoupeSceneProbe.finger)
            val lineX = LoupeSceneProbe.lineX
            val m = state.contentToScreen
            val r = loupe.diameterPx / 2.0
            val k = loupe.magnification * m.sx
            TestReport.line("T13 loupe finger=(%.1f,%.1f) centre=(%.1f,%.1f) lineX=%.2f px/content=%.4f".format(java.util.Locale.ROOT, f.x, f.y, c.x, c.y, lineX, k))
            assertTrue("the loupe is not left of the finger", c.x < f.x - 50)
            assertTrue("the loupe is not above the finger", c.y < f.y - 50)
            assertEquals("the focus is not on the crop line", origin.x + m.mapX(lineX, 0.0), origin.x + LoupeSceneProbe.focus.x.toDouble(), 0.5)

            val (lineCentre, samples) = shot { b ->
                val y = (c.y - 0.4 * r).roundToInt()
                // The light line: the white pixels across the row near the centre.
                val whites = ((c.x - 0.8 * r).toInt()..(c.x + 0.8 * r).toInt()).filter { x ->
                    val p = b.getPixel(x, y)
                    ((p shr 16) and 0xFF) >= 248 && ((p shr 8) and 0xFF) >= 248 && (p and 0xFF) >= 248
                }
                assertTrue("no light line in the loupe", whites.isNotEmpty())
                val lc = (whites.first() + whites.last()) / 2.0
                // Columns either side of the line (past its dark edge) and further out (the magnification).
                val edge = loupe.lineEdgePx / 2.0 + 4.0
                val offsets = listOf(-edge, edge, -0.6 * r, 0.6 * r, -0.3 * r, 0.3 * r)
                lc to offsets.map { dx ->
                    val px = (c.x + dx).roundToInt()
                    Triple(dx, b.getPixel(px, y), lineX + (px - c.x) / k)
                }
            }
            finger.up()
            TestReport.line("T13 loupe light line centre %.1f, loupe centre %.1f".format(java.util.Locale.ROOT, lineCentre, c.x))
            assertEquals("the loupe's line is not at its centre (the crop edge)", c.x, lineCentre, 1.5)
            for ((dx, argb, cx) in samples) {
                val want = floor(cx / LoupeSceneProbe.COLUMN).toInt()
                val got = LoupeSceneProbe.columnOf(argb)
                val toBoundary = abs(cx - Math.round(cx / LoupeSceneProbe.COLUMN) * LoupeSceneProbe.COLUMN.toDouble()) * k
                TestReport.line("T13 loupe at %+.0f px: column %d, expected %d (content x %.2f)".format(java.util.Locale.ROOT, dx, got, want, cx))
                if (toBoundary < 3.0) assertTrue("at $dx: column $got, expected $want or its neighbour", got == want || got == want - 1 || got == want + 1)
                else assertEquals("at %+.0f px the loupe shows column %d, not the card's column %d".format(dx, got, want), want, got)
            }

            // After the lift it is gone: the screen at its centre is the card itself there.
            instr.waitForIdleSync()
            Thread.sleep(500)
            assertFalse("the loupe is still held after the lift", LoupeSceneProbe.holding)
            var sx = c.x
            fun contentAt(x: Double) = state.screenToContent(Offset((x - origin.x).toFloat(), (c.y - origin.y).toFloat())).x
            // Off a column boundary, where the card's own drawing blends two columns.
            val b0 = contentAt(sx)
            if (abs(b0 - Math.round(b0 / LoupeSceneProbe.COLUMN) * LoupeSceneProbe.COLUMN.toDouble()) * m.sx < 3.0) sx += 6.0
            val after = shot { b -> b.getPixel(sx.roundToInt(), c.y.roundToInt()) }
            val plainCol = floor(contentAt(sx.roundToInt().toDouble()) / LoupeSceneProbe.COLUMN).toInt()
            assertEquals("after the lift the loupe's place does not show the card", plainCol, LoupeSceneProbe.columnOf(after))
        }
    }
}
