package com.highsierralabs.photobench.feature.editor

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.LoupeDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Columns numbered by colour (v1.2, ED-11): column i of [WIDTH] px has red 20 + 6i, green 240 - 6i, blue by parity. */
object ColumnCard {
    const val WIDTH: Int = 90

    fun colour(i: Int): Int = (0xFF shl 24) or ((20 + 6 * i) shl 16) or ((240 - 6 * i) shl 8) or (if (i % 2 == 0) 70 else 190)

    /** The crop view's shade (50% black, 0x80) over [argb]. */
    fun shaded(argb: Int): Int {
        fun ch(s: Int) = (((argb shr s) and 0xFF) * (255 - 0x80) + 127) / 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun bitmap(width: Int, height: Int): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width) { colour(it / WIDTH) }
        for (y in 0 until height) b.setPixels(row, 0, width, 0, y, width, 1)
        return b
    }

    /** The column whose colour (shaded or not) is nearest to [argb], or -1 when none is within 9 (sum over channels). */
    fun columnOf(argb: Int, shade: Boolean, columns: Int): Int {
        var best = -1
        var bestD = Int.MAX_VALUE
        for (i in 0 until columns) {
            val want = if (shade) shaded(colour(i)) else colour(i)
            val d = abs(((argb shr 16) and 0xFF) - ((want shr 16) and 0xFF)) + abs(((argb shr 8) and 0xFF) - ((want shr 8) and 0xFF)) +
                abs((argb and 0xFF) - (want and 0xFF))
            if (d < bestD) { bestD = d; best = i }
        }
        return if (bestD <= 9) best else -1
    }
}

/**
 * Version 1.2 (DC-02) on the debug host:
 * - ED-10: the Preview opens from the editor of a turned, flipped, 1:1, straightened picture with marks (scene `marked`) and
 *   shows the output (the picture's rectangle has the output's aspect; its pixels agree with the export reduced to it); Back
 *   closes it and the history, the committed document and the proposal are as before. Planted fault: the page is given the
 *   unedited source document.
 * - ED-11: a held drag of the crop's left edge, then of its bottom-right corner, on a card whose columns are numbered by
 *   colour: the loupe is up and left of the finger, its light line at its centre on the crop edge (the unshaded column
 *   inside the box just right of it, the shaded column outside just left, both the card's columns there, 3x magnified
 *   further out), and it is gone after the lift. Planted fault: the focus shifted by the loupe line's own width.
 */
@RunWith(AndroidJUnit4::class)
class PreviewAndLoupeTest {
    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    private fun waitFor(timeoutMs: Long = 5000, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(50)
        }
        return cond()
    }

    private fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000

    private fun white(argb: Int): Boolean = ((argb shr 16) and 0xFF) >= 248 && ((argb shr 8) and 0xFF) >= 248 && (argb and 0xFF) >= 248

    @Test
    fun previewShowsTheOutputBackLeavesHistory() {
        EditorRig("pb.scene" to "marked", "pb.size" to "1800x1200").use { rig ->
            val before = rig.main { Triple(it.session.history.size, it.committed, it.session.history) }
            val doc = before.second
            val out = doc.outputPixelSize()
            rig.click(EditorTags.PREVIEW)
            assertTrue("the Preview did not open", waitFor { rig.main { it.previewOpen } })
            // The system's "Viewing full screen" notice the first time a package hides the bars.
            // It slides in after the page opens: wait for it a moment.
            rig.device.wait(Until.findObject(By.text("Got it")), 2_500)?.let { it.click(); rig.settle(600); TestReport.line("T05 preview: dismissed the full-screen notice") }
            rig.settle(1500)

            val (rect, diff) = shot { b ->
                // Full screen, bars hidden: black at the very top and bottom, where the editor's bars were.
                assertTrue("the Preview does not cover the top of the screen", luma(b.getPixel(b.width / 2, 3)) < 8)
                assertTrue("the Preview does not cover the bottom of the screen", luma(b.getPixel(b.width / 2, b.height - 3)) < 8)
                // The picture's rectangle: the first and last non-black pixels on the middle row and the middle column
                // (the backdrop is black; the close button sits in the top-end corner, off both lines).
                val midY = b.height / 2
                val midX = b.width / 2
                val xs = (0 until b.width).filter { luma(b.getPixel(it, midY)) > 12 }
                val ys = (0 until b.height).filter { luma(b.getPixel(midX, it)) > 12 }
                assertTrue("no picture on the Preview", xs.isNotEmpty() && ys.isNotEmpty())
                val l = xs.first(); val r = xs.last() + 1; val t = ys.first(); val btm = ys.last() + 1
                val file = rig.export(doc)
                try {
                    val w = r - l - 4
                    val h = btm - t - 4
                    val screen = Bitmap.createBitmap(b, l + 2, t + 2, w, h)
                    val kx = file.width.toDouble() / (r - l)
                    val ky = file.height.toDouble() / (btm - t)
                    val inner = Bitmap.createBitmap(file, (2 * kx).roundToInt(), (2 * ky).roundToInt(), file.width - (4 * kx).roundToInt(), file.height - (4 * ky).roundToInt())
                    val reduced = PixelProbe.reduceTo(inner, w, h)
                    val d = PixelProbe.meanAbsDiff(screen, reduced)
                    screen.recycle(); reduced.recycle(); if (inner !== file) inner.recycle()
                    intArrayOf(l, t, r, btm) to d
                } finally {
                    file.recycle()
                }
            }
            val (l, t, r, btm) = rect.toList()
            val aspect = (r - l).toDouble() / (btm - t)
            val want = out.width.toDouble() / out.height
            TestReport.line(String.format(Locale.ROOT, "T05 preview: picture at (%d,%d)-(%d,%d) aspect %.4f, output %dx%d aspect %.4f, meanAbsDiff %.2f", l, t, r, btm, aspect, out.width, out.height, want, diff))
            assertEquals("the Preview's picture does not have the output's aspect", want, aspect, want * 0.01)
            assertTrue("the Preview and the saved picture differ by $diff of 255 on average", diff < 12.0)

            rig.device.pressBack()
            assertTrue("Back did not close the Preview", waitFor { !rig.main { it.previewOpen } })
            rig.settle()
            rig.find(EditorTags.ROOT)
            val after = rig.main { Triple(it.session.history.size, it.committed, it.session.history) }
            assertEquals("the history changed", before.first, after.first)
            assertEquals("the committed document changed", before.second, after.second)
            assertEquals("the history changed", before.third, after.third)
            assertNull("a proposal was left", rig.proposal())
        }
    }

    @Test
    fun heldCropDragShowsTheLoupe() {
        EditorRig("pb.picture" to "columns", "pb.size" to "3000x2000", "pb.tool" to "geometry").use { rig ->
            val density = rig.instr.targetContext.resources.displayMetrics.density
            val r = LoupeDefaults.Diameter.value * density / 2.0
            val lineEdge = 4.0 * density
            val columns = (3000 + ColumnCard.WIDTH - 1) / ColumnCard.WIDTH
            val origin = rig.main { Vec2(it.viewportInWindow.left.toDouble(), it.viewportInWindow.top.toDouble()) }

            // ---- an edge: the left one, inward to the middle of column 14 (not near a column boundary), held ----
            val start = rig.handle(CropHandle.LEFT)
            val inward = (14.5 * ColumnCard.WIDTH) * rig.frameToScreen().sx
            val finger = Finger.down(start)
            finger.moveTo(start + Vec2(inward, 0.0), 600)
            finger.hold(600)
            rig.instr.waitForIdleSync()
            assertTrue("no loupe while a crop edge is held", CropLoupeProbe.showing)
            val c = Vec2(origin.x + CropLoupeProbe.centreX, origin.y + CropLoupeProbe.centreY)
            val f = Vec2(origin.x + CropLoupeProbe.fingerX, origin.y + CropLoupeProbe.fingerY)
            val crop = rig.proposal()!!.geometry.crop
            val m = rig.frameToScreen()
            val k = LoupeDefaults.MAGNIFICATION * m.sx
            val edgeOnScreen = m.mapX(crop.left, 0.0)
            TestReport.line(String.format(Locale.ROOT, "T05 loupe edge: finger (%.1f,%.1f) centre (%.1f,%.1f) focus x %.1f edge x %.1f crop.left %.2f k %.4f detail requests %d", f.x, f.y, c.x, c.y, origin.x + CropLoupeProbe.focusX, edgeOnScreen, crop.left, k, CropLoupeProbe.detailRequests))
            assertTrue("the loupe is not left of the finger", c.x < f.x - 50)
            assertTrue("the loupe is not above the finger", c.y < f.y - 50)
            assertEquals("the loupe's focus is not on the crop edge", edgeOnScreen, origin.x + CropLoupeProbe.focusX, 0.5)
            assertTrue("no sharper copy was asked for", CropLoupeProbe.detailRequests > 0)

            shot { b ->
                val y = (c.y - 0.4 * r).roundToInt()
                val whites = ((c.x - 0.8 * r).toInt()..(c.x + 0.8 * r).toInt()).filter { white(b.getPixel(it, y)) }
                assertTrue("no light line in the loupe", whites.isNotEmpty())
                val lineCentre = (whites.first() + whites.last()) / 2.0
                TestReport.line(String.format(Locale.ROOT, "T05 loupe edge: light line %d..%d, centre %.1f against %.1f", whites.first(), whites.last(), lineCentre, c.x))
                assertEquals("the loupe's line is not at its centre", c.x, lineCentre, 1.5)
                val near = lineEdge / 2.0 + 4.0
                for (dx in listOf(-near, near, -0.3 * r, 0.3 * r, -0.6 * r, 0.6 * r)) {
                    val px = (c.x + dx).roundToInt()
                    val frameX = crop.left + (px - c.x) / k
                    val inside = dx > 0
                    val want = floor(frameX / ColumnCard.WIDTH).toInt()
                    val got = ColumnCard.columnOf(b.getPixel(px, y), shade = !inside, columns = columns)
                    val toBoundary = abs(frameX - Math.round(frameX / ColumnCard.WIDTH) * ColumnCard.WIDTH.toDouble()) * k
                    TestReport.line(String.format(Locale.ROOT, "T05 loupe edge at %+.0f px: %s column %d, expected %d (frame x %.1f)", dx, if (inside) "inside" else "shaded", got, want, frameX))
                    if (toBoundary < 3.0) assertTrue("at $dx: column $got, expected $want or a neighbour", got in (want - 1)..(want + 1))
                    else assertEquals(String.format(Locale.ROOT, "at %+.0f px the loupe shows %s column %d, not %d", dx, if (inside) "the inside" else "the shaded", got, want), want, got)
                }
            }
            finger.up()
            rig.settle(500)
            assertFalse("the loupe is still there after the lift", CropLoupeProbe.showing)
            shot { b ->
                val y = (c.y - 0.4 * r).roundToInt()
                val whites = ((c.x - 0.8 * r).toInt()..(c.x + 0.8 * r).toInt()).count { white(b.getPixel(it, y)) }
                assertEquals("a light line is still drawn where the loupe was", 0, whites)
            }

            // ---- a corner: the bottom-right one, 300 px up and left, held ----
            val start2 = rig.handle(CropHandle.BOTTOM_RIGHT)
            val finger2 = Finger.down(start2)
            finger2.moveTo(start2 + Vec2(-300.0, -300.0), 600)
            finger2.hold(600)
            rig.instr.waitForIdleSync()
            assertTrue("no loupe while a crop corner is held", CropLoupeProbe.showing)
            val c2 = Vec2(origin.x + CropLoupeProbe.centreX, origin.y + CropLoupeProbe.centreY)
            val f2 = Vec2(origin.x + CropLoupeProbe.fingerX, origin.y + CropLoupeProbe.fingerY)
            val crop2 = rig.proposal()!!.geometry.crop
            val corner = Vec2(m.mapX(crop2.right, 0.0), m.mapY(0.0, crop2.bottom))
            TestReport.line(String.format(Locale.ROOT, "T05 loupe corner: finger (%.1f,%.1f) centre (%.1f,%.1f) focus (%.1f,%.1f) corner (%.1f,%.1f)", f2.x, f2.y, c2.x, c2.y, origin.x + CropLoupeProbe.focusX, origin.y + CropLoupeProbe.focusY, corner.x, corner.y))
            assertTrue("the loupe is not up and left of the finger", c2.x < f2.x - 50 && c2.y < f2.y - 50)
            assertEquals("the focus is not the corner (x)", corner.x, origin.x + CropLoupeProbe.focusX, 0.5)
            assertEquals("the focus is not the corner (y)", corner.y, origin.y + CropLoupeProbe.focusY, 0.5)
            shot { b ->
                fun at(dx: Double, dy: Double) = b.getPixel((c2.x + dx).roundToInt(), (c2.y + dy).roundToInt())
                assertTrue("no line from the corner to the left", white(at(-0.5 * r, 0.0)))
                assertTrue("no line from the corner upward", white(at(0.0, -0.5 * r)))
                assertFalse("a line runs right of the corner", white(at(0.5 * r, 0.0)))
                assertFalse("a line runs below the corner", white(at(0.0, 0.5 * r)))
                for ((d, inside) in listOf(-0.4 to true, 0.4 to false)) {
                    val px = (c2.x + d * r).roundToInt()
                    val frameX = crop2.right + (px - c2.x) / k
                    val want = floor(frameX / ColumnCard.WIDTH).toInt()
                    val got = ColumnCard.columnOf(at(d * r, d * r), shade = !inside, columns = columns)
                    TestReport.line(String.format(Locale.ROOT, "T05 loupe corner at %+.1f r: %s column %d, expected %d", d, if (inside) "inside" else "shaded", got, want))
                    assertTrue("at $d r: column $got, expected $want", got in (want - 1)..(want + 1) && got >= 0)
                }
            }
            finger2.up()
            rig.settle(500)
            assertFalse("the loupe is still there after the corner's lift", CropLoupeProbe.showing)
        }
    }
}
