package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** The effect tiles' arithmetic (v1.6, BL-5): plans/T04-imaging.md M13. */
class CoverGridTest {
    private fun grey(v: Int) = (255 shl 24) or (v shl 16) or (v shl 8) or v
    private fun value(p: Int) = p and 255

    private fun raster(w: Int, h: Int, f: (Int, Int) -> Int) = Raster(w, h, IntArray(w * h) { f(it % w, it / w) })

    /** Exact 2 x 2 means, an odd side's edge repeated: what Bitmaps.halve does. */
    private fun halved(r: Raster): Raster = raster((r.width + 1) / 2, (r.height + 1) / 2) { x, y ->
        fun at(i: Int, j: Int) = r.px[minOf(j, r.height - 1) * r.width + minOf(i, r.width - 1)]
        val four = listOf(at(2 * x, 2 * y), at(2 * x + 1, 2 * y), at(2 * x, 2 * y + 1), at(2 * x + 1, 2 * y + 1))
        listOf(24, 16, 8, 0).fold(0) { acc, s -> acc or (((four.sumOf { it ushr s and 255 } + 2) / 4) shl s) }
    }

    private fun pyramid(r: Raster): Pyramid {
        val levels = arrayListOf(r)
        while (maxOf(levels.last().width, levels.last().height) > 8) levels += halved(levels.last())
        return Pyramid(levels)
    }

    private fun stats(r: Raster): Pair<Double, Double> {
        val m = r.px.map { value(it).toDouble() }.average()
        return m to sqrt(r.px.map { (value(it) - m) * (value(it) - m) }.average())
    }

    private fun cover(effect: CoverEffect, half: Double = 100.0, angle: Double = 0.0, centre: Vec2 = Vec2(400.0, 300.0), id: Long = 1) =
        Cover(id, CoverKind.SQUARE, centre, half, half, angle, emptyList(), effect)

    private val size = IntSize(800, 600)
    private val stripes by lazy { pyramid(raster(800, 600) { x, _ -> grey(if (x / 8 % 2 == 0) 20 else 220) }) }

    private fun tile(c: Cover, base: Pyramid = stripes) = CoverGrid.build(c, size, base, Affine.IDENTITY)

    @Test
    fun gaussianKeepsTheMeanAndSpreadsMoreWithStrength() {
        // Stripes of 20 px: those of 8 are gone at strength 1 already, since its blur starts at 1.2% of the long side (T11).
        val wide = pyramid(raster(800, 600) { x, _ -> grey(if (x / 20 % 2 == 0) 20 else 220) })
        var last = Double.MAX_VALUE
        for (strength in listOf(1, 25, 50)) {
            val (mean, sd) = stats(tile(cover(CoverEffect.Gaussian(strength)), wide).second)
            assertEquals("mean at $strength", 120.0, mean, 3.0)
            assertTrue("spread $sd at $strength, $last before", sd < last)
            assertTrue("strength $strength leaves $sd of the stripes' 100", sd < 50.0)
            last = sd
        }
        // A step's edge: the wider the blur, the wider the ramp, and half way up at the edge.
        val step = pyramid(raster(800, 600) { x, _ -> grey(if (x < 400) 0 else 200) })
        fun ramp(strength: Int): Double {
            val (g, r) = tile(cover(CoverEffect.Gaussian(strength), 250.0), step)
            val row = (0 until r.width).map { value(r.px[r.width * (r.height / 2) + it]) }
            assertEquals("the edge has moved", 100.0, (row[-g.i0 - 1] + row[-g.i0]) / 2.0, 2.0)
            return row.count { it in 32..168 } * g.cell // 16% to 84%: two sigmas
        }
        for (s in listOf(1, 50, 100)) {
            val sigma = CoverGeometry.scale(CoverEffect.Gaussian(s), 800).sigmaPx
            assertEquals("ramp at $s", 2 * sigma, ramp(s), 1.2 * sigma / 2)
        }
    }

    @Test
    fun gaussianOfAFlatPictureIsFlat() {
        val flat = pyramid(raster(800, 600) { _, _ -> 0x7F123456 })
        for (e in listOf(CoverEffect.Gaussian(1), CoverEffect.Gaussian(100), CoverEffect.Pixelate(40), CoverEffect.Frosted(70))) {
            assertTrue("$e", tile(cover(e, angle = 33.0), flat).second.px.all { it == 0x7F123456 })
        }
    }

    @Test
    fun aPixelateBlockIsItsCellsMean() {
        val rnd = Random(4)
        val pic = raster(800, 600) { x, y -> grey(((x * 255 / 800) + (y * 90 / 600) + rnd.nextInt(-40, 41)).coerceIn(0, 255)) }
        val c = cover(CoverEffect.Pixelate(60), 200.0)
        val (g, r) = tile(c, pyramid(pic))
        assertEquals(CoverGeometry.scale(CoverEffect.Pixelate(60), 800).cellPx, g.cell, 1e-9)
        for (j in 0 until g.ny) for (i in 0 until g.nx) {
            val x0 = 400 + (g.i0 + i) * g.cell
            val y0 = 300 + (g.j0 + j) * g.cell
            var sum = 0.0
            var n = 0
            for (y in y0.toInt() until (y0 + g.cell).toInt()) for (x in x0.toInt() until (x0 + g.cell).toInt()) { sum += value(pic.px[y * 800 + x]); n++ }
            assertEquals("block ($i, $j)", sum / n, value(r.px[j * g.nx + i]).toDouble(), 4.0)
        }
    }

    @Test
    fun everyFrostedCellIsTheSoftenedValueOfACellWithinTheReach() {
        // The picture blurred at full size, its cells' means, then the scatter, which frostScattersValuesTheSameWayEveryTime shows stays in reach.
        val rnd = Random(8)
        val patches = IntArray(40 * 30) { rnd.nextInt(256) }
        val pic = raster(800, 600) { x, y -> grey(patches[y / 20 * 40 + x / 20]) }
        val worst = listOf(1, 50, 100).map { strength ->
            val c = cover(CoverEffect.Frosted(strength), 60.0)
            val scale = CoverGeometry.scale(c.effect as CoverEffect.Graded, 800)
            val (g, r) = tile(c, pyramid(pic))
            assertEquals(2.0, g.cell, 1e-9)
            val blurred = CoverGrid.gaussian(pic, CoverGrid.FROST_SOFTENING * scale.reachPx, 0)
            val m = kotlin.math.ceil(scale.reachPx / 2).toInt()
            val cells = raster(g.nx + 2 * m, g.ny + 2 * m) { i, j ->
                val x = 400 + 2 * (g.i0 - m + i)
                val y = 300 + 2 * (g.j0 - m + j)
                grey((0..3).sumOf { value(blurred.px[(y + it / 2) * 800 + x + it % 2]) } / 4)
            }
            val want = CoverGrid.frosted(cells, scale.reachPx / 2, m, g.i0, g.j0, c.id)
            r.px.indices.maxOf { abs(value(r.px[it]) - value(want.px[it])) }
        }
        assertTrue("the worst cells at 1, 50 and 100 are $worst off", worst.all { it <= 8 })
    }

    @Test
    fun frostLeavesNoGrainOfASmallDarkSpotsOwnColour() {
        // An eye: 3% of the long side across, 20 on 200. Scattered unsoftened, its grains are 20.
        val eye = pyramid(raster(800, 600) { x, y -> grey(if ((x - 400) * (x - 400) + (y - 300) * (y - 300) <= 144) 20 else 200) })
        for (strength in listOf(50, 100)) {
            val darkest = tile(cover(CoverEffect.Frosted(strength)), eye).second.px.minOf { value(it) }
            assertTrue("strength $strength leaves a grain of $darkest", darkest in 150..199)
        }
    }

    @Test
    fun frostScattersValuesTheSameWayEveryTime() {
        val src = raster(60, 50) { x, y -> y * 60 + x }
        val a = CoverGrid.frosted(src, 5.0, 5, -25, -20, 7)
        assertEquals(50, a.width)
        assertEquals(40, a.height)
        var moved = 0
        for (j in 0 until 40) for (i in 0 until 50) {
            val from = a.px[j * 50 + i]
            val dx = from % 60 - (i + 5)
            val dy = from / 60 - (j + 5)
            assertTrue("($i, $j) came from ($dx, $dy) away", dx * dx + dy * dy <= 5.8 * 5.8)
            if (dx != 0 || dy != 0) moved++
        }
        assertTrue("$moved of 2000 moved", moved > 1900)
        assertArrayEquals(a.px, CoverGrid.frosted(src, 5.0, 5, -25, -20, 7).px)
        assertFalse("another area has the same grain", a.px.contentEquals(CoverGrid.frosted(src, 5.0, 5, -25, -20, 8).px))
        // The step belongs to the cell's place in the area, not to where the tile starts.
        val shifted = CoverGrid.frosted(raster(59, 50) { x, y -> y * 60 + x + 1 }, 5.0, 5, -24, -20, 7)
        for (j in 0 until 40) for (i in 0 until 49) assertEquals(a.px[j * 50 + i + 1], shifted.px[j * 49 + i])
    }

    @Test
    fun theGridFollowsTheAreaAndStaysInItsLimits() {
        // A turned area's cells lie along its own axes: the stripes run across them.
        val turned = tile(cover(CoverEffect.Pixelate(1), angle = 90.0)).let { (g, r) -> (0 until g.ny).map { value(r.px[it * g.nx]) } }
        val level = tile(cover(CoverEffect.Pixelate(1))).let { (g, r) -> (0 until g.nx).map { value(r.px[it]) } }
        assertEquals(level.size, turned.size)
        for (i in level.indices) assertEquals("cell $i", level[i].toDouble(), turned[turned.size - 1 - i].toDouble(), 4.0)
        for (half in listOf(3.0, 90.0, 800.0, 6400.0)) for (angle in listOf(0.0, 45.0)) for (e in listOf(CoverEffect.Gaussian(1), CoverEffect.Pixelate(1), CoverEffect.Frosted(1))) {
            for (long in listOf(200, 800, 9000)) {
                val s = IntSize(long, long * 3 / 4)
                val c = Cover(1, CoverKind.SQUARE, Vec2(long * 0.5, long * 0.4), half * long / 800, half * long / 800, angle, emptyList(), e)
                val scale = CoverGeometry.scale(e, long)
                val g = TileGrid.of(c, s, scale)
                assertTrue("$g", g.nx <= Limits.COVER_TILE_MAX_CELLS && g.ny <= Limits.COVER_TILE_MAX_CELLS && g.cell >= scale.cellPx)
                // It covers the part of the area that lies on the picture.
                val local = CoverGeometry.localToSource(c).inverse()!!.mapRect(RectD.of(s)).intersect(RectD(-c.halfWidth, -c.halfHeight, c.halfWidth, c.halfHeight))!!
                val eps = 1e-6 * g.cell
                assertTrue("$g does not cover $local", g.i0 * g.cell <= local.left + eps && (g.i0 + g.nx) * g.cell >= local.right - eps &&
                    g.j0 * g.cell <= local.top + eps && (g.j0 + g.ny) * g.cell >= local.bottom - eps)
            }
        }
    }

    @Test
    fun cellsOffThePictureTakeTheNearestColourInside() {
        val sides = pyramid(raster(800, 600) { x, _ -> grey(if (x < 400) 40 else 200) })
        for (e in listOf(CoverEffect.Gaussian(1), CoverEffect.Pixelate(1), CoverEffect.Frosted(1))) {
            val left = tile(cover(e, 90.0, centre = Vec2(-30.0, 300.0)), sides).second
            assertTrue("$e over the edge", left.px.all { abs(value(it) - 40) <= 1 && it ushr 24 == 255 })
            val off = tile(cover(e, 90.0, centre = Vec2(5000.0, 300.0)), sides).second
            assertTrue("$e off the picture", off.px.all { abs(value(it) - 200) <= 1 && it ushr 24 == 255 })
        }
    }

    @Test
    fun storeKeepsTheLatestAndNeverDropsWhatIsInUse() {
        val s = CoverStore<Int, Int>(3, 100) { it.toLong() }
        for (i in 1..4) { s.put(i, 10); s.trim(setOf(i)) }
        assertEquals(null, s.get(1))
        s.get(2)
        s.put(5, 10); s.trim(setOf(5))
        assertEquals("the longest unused goes first", null, s.get(3))
        assertEquals(10, s.get(2))
        s.put(6, 95); s.trim(setOf(6))
        assertEquals(1, s.size)
        assertEquals(95L, s.heldBytes)
        for (i in 10..19) s.put(i, 10)
        s.trim((10..19).toSet())
        assertEquals("ten in use are kept", 10, (10..19).count { s.get(it) != null })
        s.removeIf { it != 12 }
        assertEquals(10L, s.heldBytes)
    }
}
