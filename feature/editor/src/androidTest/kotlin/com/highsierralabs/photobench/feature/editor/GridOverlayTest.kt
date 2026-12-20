package com.highsierralabs.photobench.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.roundToInt

/**
 * v1.4.2, the grid (T05 plan, the grid entry), on a 1200 x 800 neutral grey card (0x70 to 0x90), screen px:
 * - off at first; 4 x 4 chosen with no tool open: lines at a quarter, a half and three quarters of the picture across and
 *   down, none at the golden ratio's places; the Preview shows none; None hides them;
 * - Crop & turn with None chosen (4 x 4 the last pattern): none in the box at rest, the 4 x 4 lines while the box is dragged
 *   (a held drag from the middle, so no loupe covers it), none after the lift;
 * - Golden chosen in Crop & turn: its lines in the box at rest, and still there in a new editor (the choice is kept).
 * Planted faults: the crop drag's grid back to the thirds whatever is chosen; the picture's grid not drawn.
 */
@RunWith(AndroidJUnit4::class)
class GridOverlayTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clear() {
        context.getSharedPreferences(PrefsGridStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun clearAfter() = clear()

    private fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000

    /** The card is at most 0x90; a grid line (white at 0.7 over it) is about 0xd9. */
    private fun bright(argb: Int): Boolean = luma(argb) >= 0xB8

    /**
     * For each fraction f, the share of the rows from 10% to 90% of [r]'s height in which a pixel within 2 px of the
     * vertical line at f is bright, and the same for the horizontal line at f; the smallest and the largest of them.
     */
    private fun scores(b: Bitmap, r: RectD, fractions: FloatArray): Pair<Double, Double> {
        val all = ArrayList<Double>()
        for (f in fractions) {
            val x = (r.left + r.width * f).roundToInt()
            var hit = 0
            var n = 0
            for (y in (r.top + r.height * 0.1).roundToInt() until (r.top + r.height * 0.9).roundToInt()) {
                n++
                if ((x - 2..x + 2).any { it in 0 until b.width && bright(b.getPixel(it, y)) }) hit++
            }
            all += hit.toDouble() / n
            val y = (r.top + r.height * f).roundToInt()
            hit = 0
            n = 0
            for (xx in (r.left + r.width * 0.1).roundToInt() until (r.left + r.width * 0.9).roundToInt()) {
                n++
                if ((y - 2..y + 2).any { it in 0 until b.height && bright(b.getPixel(xx, it)) }) hit++
            }
            all += hit.toDouble() / n
        }
        return all.min() to all.max()
    }

    private fun assertLines(b: Bitmap, r: RectD, p: GridPattern, what: String) {
        val (lo, _) = scores(b, r, p.fractions)
        TestReport.line(String.format(Locale.ROOT, "T05 grid: %s: %s lines, the weakest %.2f", what, p.tag, lo))
        assertTrue("$what: the ${p.tag} grid is not drawn (the weakest line is on ${"%.2f".format(lo)} of its length)", lo >= 0.9)
    }

    private fun assertNoLines(b: Bitmap, r: RectD, p: GridPattern, what: String) {
        val (_, hi) = scores(b, r, p.fractions)
        TestReport.line(String.format(Locale.ROOT, "T05 grid: %s: no %s lines, the strongest %.2f", what, p.tag, hi))
        assertTrue("$what: lines where the ${p.tag} grid's would be (${"%.2f".format(hi)} of a length)", hi <= 0.1)
    }

    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    /** The picture on screen in the OUTPUT frame (window px are screen px in the host). */
    private fun pictureRect(rig: EditorRig): RectD {
        val out = rig.committed().outputPixelSize()
        return rig.frameToScreen().mapRect(RectD(0.0, 0.0, out.width.toDouble(), out.height.toDouble()))
    }

    private fun waitFor(timeoutMs: Long = 5000, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(50)
        }
        return cond()
    }

    @Test
    fun theChosenGridShowsWhileEditingAndInTheCropButNotInThePreview() {
        val others = listOf(GridPattern.THIRDS, GridPattern.QUARTERS, GridPattern.GOLDEN)
        EditorRig("pb.picture" to "neutral", "pb.size" to "1200x800").use { rig ->
            shot { b -> for (p in others) assertNoLines(b, pictureRect(rig), p, "at first") }

            rig.click(GridTags.choice(GridPattern.QUARTERS))
            shot { b ->
                assertLines(b, pictureRect(rig), GridPattern.QUARTERS, "4 x 4 chosen")
                assertNoLines(b, pictureRect(rig), GridPattern.GOLDEN, "4 x 4 chosen")
            }

            // The Preview: full screen, the picture found on the black backdrop as PreviewAndLoupeTest does.
            rig.click(EditorTags.PREVIEW)
            assertTrue("the Preview did not open", waitFor { rig.main { it.previewOpen } })
            rig.device.wait(Until.findObject(By.text("Got it")), 2_500)?.let { it.click(); rig.settle(600) }
            rig.settle(1500)
            shot { b ->
                val midY = b.height / 2
                val midX = b.width / 2
                val xs = (0 until b.width).filter { luma(b.getPixel(it, midY)) > 12 }
                val ys = (0 until b.height).filter { luma(b.getPixel(midX, it)) > 12 }
                assertTrue("no picture on the Preview", xs.isNotEmpty() && ys.isNotEmpty())
                val r = RectD(xs.first().toDouble(), ys.first().toDouble(), xs.last() + 1.0, ys.last() + 1.0)
                TestReport.line("T05 grid: the Preview's picture at $r")
                assertNoLines(b, r, GridPattern.QUARTERS, "the Preview")
            }
            rig.device.pressBack()
            assertTrue("Back did not close the Preview", waitFor { !rig.main { it.previewOpen } })
            rig.settle()

            rig.click(GridTags.choice(null))
            shot { b -> assertNoLines(b, pictureRect(rig), GridPattern.QUARTERS, "None chosen") }

            // Crop & turn, the grid off: none at rest, the last pattern (4 x 4) while the box is dragged.
            rig.click(EditorTags.tool(GeometryTool.ID))
            shot { b -> assertNoLines(b, rig.boxOnScreen(), GridPattern.QUARTERS, "the crop at rest, grid off") }
            val box = rig.boxOnScreen()
            val f = Finger.down(Vec2(box.centerX, box.centerY))
            try {
                f.moveTo(Vec2(box.centerX + 30, box.centerY + 20), 300)
                f.hold(400)
                shot { b ->
                    val held = rig.boxOnScreen()
                    assertLines(b, held, GridPattern.QUARTERS, "the crop dragged, grid off")
                    assertNoLines(b, held, GridPattern.THIRDS, "the crop dragged, grid off")
                }
            } finally {
                f.up()
            }
            rig.settle()
            shot { b -> assertNoLines(b, rig.boxOnScreen(), GridPattern.QUARTERS, "the crop after the lift, grid off") }

            rig.click(GridTags.choice(GridPattern.GOLDEN))
            shot { b ->
                assertLines(b, rig.boxOnScreen(), GridPattern.GOLDEN, "the crop at rest, golden chosen")
                assertNoLines(b, rig.boxOnScreen(), GridPattern.QUARTERS, "the crop at rest, golden chosen")
            }
        }
        // A new editor keeps the choice.
        EditorRig("pb.picture" to "neutral", "pb.size" to "1200x800", "pb.tool" to GeometryTool.ID).use { rig ->
            shot { b -> assertLines(b, rig.boxOnScreen(), GridPattern.GOLDEN, "a new editor") }
        }
    }
}
