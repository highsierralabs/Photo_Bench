package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The Solid areas painted into a base before a tile is made from it (v1.6, M13.4, BL-7), so that a blur beside a Solid can
 * spread the Solid's own colour and never what it hides. Pure arithmetic, no Android in it.
 *
 * A base pixel takes the colour whole or not at all, never a share of it: a share would keep the rest of what is hidden.
 */
internal object SolidPaint {
    /**
     * How far past the outline the colour goes, base px. A pixel an outline only touches is taken by the rule itself; this is
     * for what a pixel holds from beyond its own square. The app's own halvings are exact and need none; a join comes to its
     * base through two filtered draws (its cell's, then the last step to the base's size), each reaching up to 1 px further.
     *
     * A single JPEG that its decoder reduces needs more. Measured (M13.4, M13.5): at 3072 x 4096 a growth of 2 left the base up
     * to 2 levels off the page with nothing hidden, up to 21 source px from the edge; at 4 it was equal, there and at 3072 x 4080
     * (decoded whole), 6144 x 8160 and 6144 x 8192. The reason, inferred: hidden colour spreads over the file's 16 px colour block
     * (4:2:0), and a reduced decode is not the mean of the px the page shows. The decoder reduces from a long side of 4,096 px,
     * where a base pixel is 4 source px, and more on a longer page: 4 base px are never less than the block.
     * SolidLeakLargeJpegTest holds it.
     */
    const val GROW: Double = 4.0

    /** One Solid: its outline in source px, implicitly closed, non-zero winding, and its colour as a raw pixel of the base. */
    class Solid(val outline: List<Vec2>, val pixel: Int)

    /** Pixels [x0] until [x1] by [y0] until [y1]. */
    private class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /** [base] with [solids] painted, a later one over an earlier. A new pyramid: [base] is shared, and is never written to. */
    fun painted(base: Pyramid, sourceToBase: Affine, solids: List<Solid>): Pyramid {
        var last = base.levels[0].let { Raster(it.width, it.height, it.px.copyOf()) }
        var boxes = solids.mapNotNull { s -> fill(last, s.outline.map { sourceToBase.mapPoint(it) }, s.pixel) }
        if (boxes.isEmpty()) return base
        val levels = arrayListOf(last)
        for (i in 1 until base.levels.size) {
            val next = base.levels[i].let { Raster(it.width, it.height, it.px.copyOf()) }
            boxes = boxes.map { Box(it.x0 / 2, it.y0 / 2, (it.x1 + 1) / 2, (it.y1 + 1) / 2) }
            for (b in boxes) halve(last, next, b)
            levels += next
            last = next
        }
        return Pyramid(levels)
    }

    /**
     * Every pixel of [r] whose square, grown by [GROW] a side, the area of [poly] (px of [r]) touches. If an edge crosses the
     * grown square, it is taken; if none does, the winding rule has one answer all over it, so its centre speaks for it.
     * That holds for any outline: thin points, holes and crossings only ever take more. Null when nothing was.
     */
    private fun fill(r: Raster, poly: List<Vec2>, pixel: Int): Box? {
        val w = r.width
        val h = r.height
        val y0 = max(0.0, floor(poly.minOf { it.y } - GROW)).toInt()
        val y1 = min(h.toDouble(), ceil(poly.maxOf { it.y } + GROW)).toInt()
        val x0 = max(0.0, floor(poly.minOf { it.x } - GROW)).toInt()
        val x1 = min(w.toDouble(), ceil(poly.maxOf { it.x } + GROW)).toInt()
        if (x0 >= x1 || y0 >= y1) return null

        // The rows' crossings with the outline at their centres: counted, then laid out one row after another.
        val first = IntArray(y1 - y0 + 1)
        crossings(poly, y0, y1) { row, _, _ -> first[row - y0 + 1]++ }
        for (i in 1 until first.size) first[i] += first[i - 1]
        val at = DoubleArray(first.last())
        val turn = IntArray(first.last())
        val used = IntArray(y1 - y0)
        crossings(poly, y0, y1) { row, x, t ->
            val from = first[row - y0]
            var k = from + used[row - y0]++
            while (k > from && at[k - 1] > x) { at[k] = at[k - 1]; turn[k] = turn[k - 1]; k-- }
            at[k] = x
            turn[k] = t
        }
        for (row in y0 until y1) {
            var winding = 0
            for (k in first[row - y0] until first[row - y0 + 1] - 1) {
                winding += turn[k]
                if (winding != 0) span(r, row, ceil(at[k] - 0.5), floor(at[k + 1] - 0.5), pixel)
            }
        }

        // The edges: in each row, the part of the edge inside the row's band, grown, takes every pixel it comes near.
        var a = poly.last()
        for (b in poly) {
            val top = min(a.y, b.y)
            val bottom = max(a.y, b.y)
            val from = max(y0.toDouble(), floor(top - 1 - GROW)).toInt()
            val to = min(y1 - 1.0, floor(bottom + GROW)).toInt()
            val slope = if (b.y == a.y) 0.0 else (b.x - a.x) / (b.y - a.y)
            for (row in from..to) {
                val lo = max(top, row - GROW)
                val hi = min(bottom, row + 1 + GROW)
                if (lo > hi) continue
                val xa = if (b.y == a.y) a.x else a.x + (lo - a.y) * slope
                val xb = if (b.y == a.y) b.x else a.x + (hi - a.y) * slope
                span(r, row, ceil(min(xa, xb) - 1 - GROW - EPS), floor(max(xa, xb) + GROW + EPS), pixel)
            }
            a = b
        }
        return Box(x0, y0, x1, y1)
    }

    private inline fun crossings(poly: List<Vec2>, y0: Int, y1: Int, each: (row: Int, x: Double, turn: Int) -> Unit) {
        var a = poly.last()
        for (b in poly) {
            if (a.y != b.y) {
                val down = b.y > a.y
                // Centres in [upper, lower): an end shared by two edges counts once.
                val from = max(y0.toDouble(), ceil(min(a.y, b.y) - 0.5)).toInt()
                val until = min(y1.toDouble(), ceil(max(a.y, b.y) - 0.5)).toInt()
                val slope = (b.x - a.x) / (b.y - a.y)
                for (row in from until until) each(row, a.x + (row + 0.5 - a.y) * slope, if (down) 1 else -1)
            }
            a = b
        }
    }

    /** Pixels [from]..[to] of a row, cut to the raster. */
    private fun span(r: Raster, row: Int, from: Double, to: Double, pixel: Int) {
        val a = max(0.0, from).toInt()
        val b = min(r.width - 1.0, to).toInt()
        if (a <= b) r.px.fill(pixel, row * r.width + a, row * r.width + b + 1)
    }

    /** [box] of [dst] as the means of [src]'s 2 x 2 blocks, an odd side's edge repeated: Bitmaps.halve's arithmetic. */
    private fun halve(src: Raster, dst: Raster, box: Box) {
        val s = src.px
        Rows.run(box.y1 - box.y0, (box.y1 - box.y0) * (box.x1 - box.x0)) { from, to ->
            for (y in box.y0 + from until box.y0 + to) {
                val r0 = 2 * y * src.width
                val r1 = min(2 * y + 1, src.height - 1) * src.width
                for (x in box.x0 until box.x1) {
                    val x0 = 2 * x
                    val x1 = min(x0 + 1, src.width - 1)
                    val p = s[r0 + x0]; val q = s[r0 + x1]; val t = s[r1 + x0]; val u = s[r1 + x1]
                    val high = (p ushr 8 and LANES) + (q ushr 8 and LANES) + (t ushr 8 and LANES) + (u ushr 8 and LANES) + HALF
                    val low = (p and LANES) + (q and LANES) + (t and LANES) + (u and LANES) + HALF
                    dst.px[y * dst.width + x] = (high ushr 2 and LANES shl 8) or (low ushr 2 and LANES)
                }
            }
        }
    }

    private const val LANES = 0x00FF00FF
    private const val HALF = 0x00020002
    private const val EPS = 1e-6
}
