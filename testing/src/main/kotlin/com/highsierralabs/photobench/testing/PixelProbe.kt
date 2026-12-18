package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Reading pixels of a result (T05 C10, T04, T09 7). Bitmaps are read a row at a time. */
object PixelProbe {
    fun colourAt(b: Bitmap, x: Int, y: Int): Int = b.getPixel(x, y)

    /** Every channel (alpha included) within tolerance. */
    fun matches(a: Int, b: Int, tolerance: Int): Boolean =
        abs(Argb.alpha(a) - Argb.alpha(b)) <= tolerance && abs(Argb.red(a) - Argb.red(b)) <= tolerance &&
            abs(Argb.green(a) - Argb.green(b)) <= tolerance && abs(Argb.blue(a) - Argb.blue(b)) <= tolerance

    private inline fun forEachMatch(b: Bitmap, colour: Int, tolerance: Int, region: IntRect?, f: (Int, Int) -> Unit) {
        val r = region ?: IntRect(0, 0, b.width, b.height)
        val x0 = r.left.coerceIn(0, b.width); val x1 = r.right.coerceIn(0, b.width)
        val y0 = r.top.coerceIn(0, b.height); val y1 = r.bottom.coerceIn(0, b.height)
        if (x1 <= x0) return
        val row = IntArray(x1 - x0)
        for (y in y0 until y1) {
            b.getPixels(row, 0, row.size, x0, y, row.size, 1)
            for (i in row.indices) if (matches(row[i], colour, tolerance)) f(x0 + i, y)
        }
    }

    /** The mean position of the matching pixels (pixel centres), or null when none match. */
    fun centroidOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): Vec2? {
        var n = 0L; var sx = 0.0; var sy = 0.0
        forEachMatch(b, colour, tolerance, region) { x, y -> n++; sx += x + 0.5; sy += y + 0.5 }
        return if (n == 0L) null else Vec2(sx / n, sy / n)
    }

    /** The half-open bounding box of the matching pixels, or null. */
    fun boundsOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): IntRect? {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = Int.MIN_VALUE; var bo = Int.MIN_VALUE
        forEachMatch(b, colour, tolerance, region) { x, y ->
            if (x < l) l = x; if (y < t) t = y; if (x + 1 > r) r = x + 1; if (y + 1 > bo) bo = y + 1
        }
        return if (l == Int.MAX_VALUE) null else IntRect(l, t, r, bo)
    }

    fun countOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): Int {
        var n = 0
        forEachMatch(b, colour, tolerance, region) { _, _ -> n++ }
        return n
    }

    /** Mean absolute difference per channel (RGB), 0..255. The two must have the same size. */
    fun meanAbsDiff(a: Bitmap, b: Bitmap): Double {
        require(a.width == b.width && a.height == b.height) { "sizes differ: ${a.width}x${a.height} and ${b.width}x${b.height}" }
        val ra = IntArray(a.width); val rb = IntArray(b.width)
        var sum = 0.0
        for (y in 0 until a.height) {
            a.getPixels(ra, 0, a.width, 0, y, a.width, 1)
            b.getPixels(rb, 0, b.width, 0, y, b.width, 1)
            for (i in ra.indices) {
                sum += abs(Argb.red(ra[i]) - Argb.red(rb[i])) + abs(Argb.green(ra[i]) - Argb.green(rb[i])) + abs(Argb.blue(ra[i]) - Argb.blue(rb[i]))
            }
        }
        return sum / (3.0 * a.width * a.height)
    }

    /** b scaled to width x height with filtering, in halving steps first so large reductions average. */
    fun reduceTo(b: Bitmap, width: Int, height: Int): Bitmap {
        var cur = b
        while (cur.width / 2 >= width && cur.height / 2 >= height) {
            val next = Bitmap.createScaledBitmap(cur, max(1, cur.width / 2), max(1, cur.height / 2), true)
            if (cur !== b) cur.recycle()
            cur = next
        }
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(cur, Rect(0, 0, cur.width, cur.height), Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        if (cur !== b) cur.recycle()
        return out
    }

    data class Stats(val mean: Double, val sd: Double)

    /** Mean and standard deviation of luma (0.299 R + 0.587 G + 0.114 B). */
    fun greyStats(b: Bitmap, region: IntRect? = null): Stats {
        val r = region ?: IntRect(0, 0, b.width, b.height)
        val row = IntArray(r.width)
        var n = 0L; var s = 0.0; var s2 = 0.0
        for (y in r.top until r.bottom) {
            b.getPixels(row, 0, row.size, r.left, y, row.size, 1)
            for (c in row) {
                val l = 0.299 * Argb.red(c) + 0.587 * Argb.green(c) + 0.114 * Argb.blue(c)
                n++; s += l; s2 += l * l
            }
        }
        if (n == 0L) return Stats(0.0, 0.0)
        val mean = s / n
        return Stats(mean, sqrt(max(0.0, s2 / n - mean * mean)))
    }
}

object Screen {
    /** The whole screen as presented, through UiAutomation.takeScreenshot(), as a readable ARGB_8888 bitmap. */
    fun capture(): Bitmap {
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: throw AssertionError("UiAutomation.takeScreenshot() returned null")
        if (shot.config == Bitmap.Config.ARGB_8888 && shot.isMutable) return shot
        val copy = shot.copy(Bitmap.Config.ARGB_8888, true)
        shot.recycle()
        return copy
    }
}
