package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverScale
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The effect tiles' arithmetic (v1.6, M13; architecture.md §15.2, D-42), with no Android in it. A pixel is four 8-bit
 * channels packed in an Int, premultiplied, in the picture's own colour space; every function treats the channels alike, so
 * their order does not matter.
 */
internal class Raster(val width: Int, val height: Int, val px: IntArray) {
    init { require(width > 0 && height > 0 && px.size == width * height) { "a raster of $width x $height with ${px.size} px" } }
}

/** A picture ([levels]`[0]`) and its exact halvings: a level's pixel covers 2 x 2 of the level before, sides rounded up. */
internal class Pyramid(val levels: List<Raster>)

/**
 * An effect tile's grid in the area's own frame ([CoverGeometry.localToSource]): cell (i, j) covers
 * `[i, i + 1) * cell` by `[j, j + 1) * cell` local px, for i in [i0] until [i0] + [nx] and j in [j0] until [j0] + [ny]. The
 * area's centre is a corner of four cells, so a moved or resized area keeps its pattern.
 */
internal data class TileGrid(val i0: Int, val j0: Int, val nx: Int, val ny: Int, val cell: Double) {
    /** Tile px (cells from the grid's corner) to source px. */
    fun toSource(cover: Cover): Affine =
        Affine.translate(i0.toDouble(), j0.toDouble()) then Affine.scale(cell) then CoverGeometry.localToSource(cover)

    fun grown(by: Int): TileGrid = copy(i0 = i0 - by, j0 = j0 - by, nx = nx + 2 * by, ny = ny + 2 * by)

    companion object {
        /**
         * The grid over the part of the area's box that can lie on the picture (an area may be far larger than the picture;
         * its cells past the picture would all repeat the edge, which the tile's clamped draw does anyway), with one cell
         * to spare round a tile that is drawn filtered. The cell is [CoverScale.cellPx], larger when the grid would pass
         * [Limits.COVER_TILE_MAX_CELLS] a side.
         */
        fun of(cover: Cover, source: IntSize, scale: CoverScale): TileGrid {
            val picture = CoverGeometry.localToSource(cover).inverse()!!.mapRect(RectD.of(source))
            val x = overlap(cover.halfWidth, picture.left, picture.right)
            val y = overlap(cover.halfHeight, picture.top, picture.bottom)
            val spare = if (scale.drawSmooth) 1 else 0
            val room = Limits.COVER_TILE_MAX_CELLS - 2 * spare - 2 // 2: a range may start and end inside a cell
            val cell = max(scale.cellPx, max(x.second - x.first, y.second - y.first) / room)
            val i0 = floor(x.first / cell).toInt()
            val j0 = floor(y.first / cell).toInt()
            val i1 = max(i0 + 1, ceil(x.second / cell).toInt())
            val j1 = max(j0 + 1, ceil(y.second / cell).toInt())
            return TileGrid(i0, j0, i1 - i0, j1 - j0, cell).grown(spare)
        }

        /** -half..half cut to lo..hi; the end nearest to it when they do not meet. */
        private fun overlap(half: Double, lo: Double, hi: Double): Pair<Double, Double> {
            val a = max(-half, lo)
            val b = min(half, hi)
            if (a < b) return a to b
            val near = if (hi <= -half) -half else half
            return near to near
        }
    }
}

internal object CoverGrid {
    /**
     * One area's tile, the pixels of [grid]'s cells, from the whole picture [base] ([baseToSource]: base px to source px).
     * Depends on the area, the source and nothing about what it will be drawn to.
     */
    fun build(cover: Cover, source: IntSize, base: Pyramid, baseToSource: Affine): Pair<TileGrid, Raster> {
        val effect = cover.effect as CoverEffect.Graded
        val scale = CoverGeometry.scale(effect, source.longSide)
        val grid = TileGrid.of(cover, source, scale)
        fun cells(g: TileGrid, samples: Int) = sample(base, g.toSource(cover) then baseToSource.inverse()!!, g.nx, g.ny, samples, pictureOn(base, source, baseToSource))
        val out = when (effect) {
            is CoverEffect.Pixelate -> cells(grid, 4)
            is CoverEffect.Gaussian -> {
                val sigma = scale.sigmaPx / grid.cell
                val m = kernelRadius(sigma)
                gaussian(cells(grid.grown(m), 2), sigma, m)
            }
            is CoverEffect.Frosted -> {
                val reach = max(1.0, scale.reachPx / grid.cell)
                val m = ceil(reach).toInt()
                val wide = grid.grown(m)
                frosted(softened(wide, reach * FROST_SOFTENING) { cells(it, 2) }, reach, m, grid.i0, grid.j0, cover.id)
            }
        }
        return grid to out
    }

    /**
     * The frost's softening, a Gaussian's sigma as a share of the reach. Without it each grain has the picture's own colours,
     * and a face reads through the speckle as it does through a dither (M13.3).
     */
    const val FROST_SOFTENING: Double = 0.75

    /**
     * [grid]'s cells blurred by a Gaussian of [sigma] cells. Worked out on cells a whole number of times larger, two or more
     * to a sigma and anchored at the area's centre as [grid]'s are, and read back between them. [cells]: a grid's averages.
     */
    fun softened(grid: TileGrid, sigma: Double, cells: (TileGrid) -> Raster): Raster {
        val f = max(1, floor(sigma / 2.0).toInt())
        val i0 = Math.floorDiv(grid.i0, f)
        val j0 = Math.floorDiv(grid.j0, f)
        val i1 = Math.floorDiv(grid.i0 + grid.nx - 1, f) + 1
        val j1 = Math.floorDiv(grid.j0 + grid.ny - 1, f) + 1
        val coarse = TileGrid(i0, j0, i1 - i0, j1 - j0, grid.cell * f).grown(1) // 1: read between the outermost cells
        val m = kernelRadius(sigma / f)
        val soft = gaussian(cells(coarse.grown(m)), sigma / f, m)
        if (f == 1) return cut(soft, 1)
        val toCoarse = Affine.translate(grid.i0.toDouble(), grid.j0.toDouble()) then Affine.scale(1.0 / f) then
            Affine.translate(-coarse.i0.toDouble(), -coarse.j0.toDouble())
        return sample(Pyramid(listOf(soft)), toCoarse, grid.nx, grid.ny, 1, RectD(0.0, 0.0, soft.width.toDouble(), soft.height.toDouble()))
    }

    /** [r] less a border of [margin] cells a side. */
    private fun cut(r: Raster, margin: Int): Raster {
        val nx = r.width - 2 * margin
        val ny = r.height - 2 * margin
        return Raster(nx, ny, IntArray(nx * ny) { r.px[(it / nx + margin) * r.width + it % nx + margin] })
    }

    /** The picture's own rectangle in base px (a base with an odd side halved reaches a little past it). */
    private fun pictureOn(base: Pyramid, source: IntSize, baseToSource: Affine): RectD {
        val r = baseToSource.inverse()!!.mapRect(RectD.of(source))
        val b = base.levels[0]
        return RectD(max(0.0, r.left), max(0.0, r.top), min(b.width.toDouble(), r.right), min(b.height.toDouble(), r.bottom))
    }

    /**
     * [nx] x [ny] cell averages: cell (i, j) is the unit square at (i, j) under [cellToBase]. Each is the mean of
     * [samples] x [samples] filtered samples of the level whose pixels are [samples] / 2 to [samples] a cell, so every pixel
     * under a cell counts and none is skipped ([samples]: a power of two). A sample outside [inside] (base px) takes the nearest colour inside it.
     */
    fun sample(base: Pyramid, cellToBase: Affine, nx: Int, ny: Int, samples: Int, inside: RectD): Raster {
        var level = 0
        var perCell = cellToBase.meanScale
        while (level < base.levels.lastIndex && perCell >= samples) { perCell /= 2.0; level++ }
        val src = base.levels[level]
        val k = 1.0 / (1 shl level)
        val m = cellToBase then Affine.scale(k) then Affine.translate(-0.5, -0.5) // to pixel centres
        val x0 = max(0.0, inside.left * k - 0.5)
        val y0 = max(0.0, inside.top * k - 0.5)
        val x1 = min(src.width - 1.0, max(x0, inside.right * k - 0.5))
        val y1 = min(src.height - 1.0, max(y0, inside.bottom * k - 0.5))
        val out = IntArray(nx * ny)
        val px = src.px
        val w = src.width
        val lastX = src.width - 1
        val lastY = src.height - 1
        // Weights are 1/16ths a side, 1/256ths a sample, so two channels fit side by side in an Int (255 * 256 < 65536).
        val shift = 8 + 2 * Integer.numberOfTrailingZeros(samples)
        val half = 1 shl (shift - 1)
        Rows.run(ny, nx * ny) { from, to ->
            for (j in from until to) for (i in 0 until nx) {
                var a = half; var b = half; var c = half; var d = half
                for (sj in 0 until samples) for (si in 0 until samples) {
                    val u = i + (si + 0.5) / samples
                    val v = j + (sj + 0.5) / samples
                    val fx = (min(x1, max(x0, m.sx * u + m.kx * v + m.tx)) * 16.0 + 0.5).toInt()
                    val fy = (min(y1, max(y0, m.ky * u + m.sy * v + m.ty)) * 16.0 + 0.5).toInt()
                    val ix = fx shr 4
                    val iy = fy shr 4
                    val ax = fx and 15
                    val ay = fy and 15
                    val row = iy * w
                    val row1 = if (iy < lastY) row + w else row
                    val ix1 = if (ix < lastX) ix + 1 else ix
                    val p = px[row + ix]; val q = px[row + ix1]; val r = px[row1 + ix]; val t = px[row1 + ix1]
                    val ws = ax * ay
                    val wq = ax * 16 - ws
                    val wr = ay * 16 - ws
                    val wp = 256 - wq - wr - ws
                    val high = (p ushr 8 and LANES) * wp + (q ushr 8 and LANES) * wq + (r ushr 8 and LANES) * wr + (t ushr 8 and LANES) * ws
                    val low = (p and LANES) * wp + (q and LANES) * wq + (r and LANES) * wr + (t and LANES) * ws
                    a += high ushr 16; b += low ushr 16; c += high and 0xFFFF; d += low and 0xFFFF
                }
                out[j * nx + i] = (a shr shift shl 24) or (b shr shift shl 16) or (c shr shift shl 8) or (d shr shift)
            }
        }
        return Raster(nx, ny, out)
    }

    private const val LANES = 0x00FF00FF

    /** Cells a Gaussian of [sigma] cells reaches: three of them. */
    fun kernelRadius(sigma: Double): Int = max(1, ceil(3.0 * sigma).toInt())

    /** [src] blurred by a Gaussian of [sigma] cells, less a border of [margin] cells a side. Past [src]'s edge its edge repeats. */
    fun gaussian(src: Raster, sigma: Double, margin: Int): Raster {
        val radius = kernelRadius(sigma)
        val kernel = FloatArray(2 * radius + 1) { exp(-(it - radius) * (it - radius) / (2.0 * sigma * sigma)).toFloat() }
        val sum = kernel.sum()
        for (i in kernel.indices) kernel[i] /= sum
        val w = src.width
        val h = src.height
        val nx = w - 2 * margin
        val ny = h - 2 * margin
        // Rows first (only the columns kept), then columns.
        val mid = FloatArray(nx * h * 4)
        Rows.run(h, nx * h) { from, to -> for (y in from until to) for (x in 0 until nx) {
            var a = 0f; var b = 0f; var c = 0f; var d = 0f
            for (k in kernel.indices) {
                val sx = x + margin + k - radius
                val p = src.px[y * w + (if (sx < 0) 0 else if (sx >= w) w - 1 else sx)]
                val f = kernel[k]
                a += (p ushr 24) * f; b += (p shr 16 and 255) * f; c += (p shr 8 and 255) * f; d += (p and 255) * f
            }
            val o = (y * nx + x) * 4
            mid[o] = a; mid[o + 1] = b; mid[o + 2] = c; mid[o + 3] = d
        } }
        val out = IntArray(nx * ny)
        Rows.run(ny, nx * ny) { from, to -> val row = FloatArray(nx * 4); for (y in from until to) {
            row.fill(0.5f) // to round
            for (k in kernel.indices) {
                val sy = y + margin + k - radius
                var o = (if (sy < 0) 0 else if (sy >= h) h - 1 else sy) * nx * 4
                val f = kernel[k]
                for (i in row.indices) row[i] += mid[o++] * f
            }
            for (x in 0 until nx) {
                val o = x * 4
                out[y * nx + x] = (row[o].toInt() shl 24) or (row[o + 1].toInt() shl 16) or (row[o + 2].toInt() shl 8) or row[o + 3].toInt()
            }
        } }
        return Raster(nx, ny, out)
    }

    /**
     * Frosted glass: each cell of [src] (the [softened] picture) less a border of [margin] takes the value of the cell a pseudo-random step of up to
     * [reach] cells away. The step depends on the cell's place in the area's frame ([i0], [j0]: the first kept cell's) and
     * the area's [id] alone, so it is the same on every run and at every size. Values are only moved, never mixed.
     */
    fun frosted(src: Raster, reach: Double, margin: Int, i0: Int, j0: Int, id: Long): Raster {
        val nx = src.width - 2 * margin
        val ny = src.height - 2 * margin
        val out = IntArray(nx * ny)
        val seed = (id xor (id ushr 32)).toInt()
        Rows.run(ny, nx * ny) { from, to -> for (j in from until to) for (i in 0 until nx) {
            var h = mix(mix(seed xor -0x61c88647, i0 + i), j0 + j)
            var dx: Double
            var dy: Double
            do { // a point in the disc: a point in the square, drawn again until it is inside
                dx = (h and 0xFFFF) / 32767.5 - 1.0
                dy = (h ushr 16) / 32767.5 - 1.0
                h = mix(h, 0x2545F491)
            } while (dx * dx + dy * dy > 1.0)
            val x = (i + margin + (dx * reach).roundToInt()).coerceIn(0, src.width - 1)
            val y = (j + margin + (dy * reach).roundToInt()).coerceIn(0, src.height - 1)
            out[j * nx + i] = src.px[y * src.width + x]
        } }
        return Raster(nx, ny, out)
    }

    /** An integer hash step (MurmurHash3's constants). */
    private fun mix(h: Int, v: Int): Int {
        var x = (h xor v) * -0x7a143595
        x = x xor (x ushr 13)
        x *= -0x3d4d51cb
        return x xor (x ushr 16)
    }
}
