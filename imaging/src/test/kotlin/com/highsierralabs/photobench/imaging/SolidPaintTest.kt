package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The Solids painted into the base (v1.6, BL-7, plans/T04-imaging.md M13.4). The page's hidden part has a colour of its own, a
 * channel that neither the page nor the Solid uses, so one count of that channel anywhere is a leak.
 */
class SolidPaintTest {
    private val page = 0xFF0000FF.toInt()
    private val hidden = 0xFFFF0000.toInt()
    private val colour = 0xFF00FF00.toInt()
    private fun secret(p: Int) = p ushr 16 and 255

    private val source = IntSize(800, 600)
    private val w = 200 // the base: 4 source px to one, as a 4,000 px picture's
    private val h = 150
    private val toBase = Affine.scale(0.25)

    private fun shapes(): List<Cover> {
        fun of(kind: CoverKind, hw: Double, hh: Double, angle: Double, x: Double = 401.3, y: Double = 298.6, outline: List<Vec2> = emptyList()) =
            Cover(1, kind, Vec2(x, y), hw, hh, angle, outline, CoverEffect.Solid(colour))
        val spiky = List(26) { val r = if (it % 2 == 0) 1.0 else 0.35; Vec2(r * cos(it * PI / 13), r * sin(it * PI / 13)) }
        val eight = listOf(Vec2(-1.0, -1.0), Vec2(1.0, 1.0), Vec2(1.0, -1.0), Vec2(-1.0, 1.0)) // crosses itself, its loops the two ways round
        return listOf(0.0, 8.0, 45.0, 90.0, -137.5).flatMap { a ->
            listOf(
                of(CoverKind.CIRCLE, 130.0, 130.0, a), of(CoverKind.OVAL, 190.0, 60.0, a), of(CoverKind.SQUARE, 101.0, 101.0, a),
                of(CoverKind.BAR, 240.0, 5.0, a), of(CoverKind.STAR, 170.0, 170.0, a), of(CoverKind.STAR, 9.0, 9.0, a),
                of(CoverKind.FREEHAND, 180.0, 140.0, a, outline = spiky), of(CoverKind.FREEHAND, 150.0, 100.0, a, outline = eight),
                of(CoverKind.SQUARE, 150.0, 150.0, a, x = 10.0, y = 590.0), // over the picture's corner
            )
        }
    }

    /**
     * The base of a page whose part under [cover] is [hidden]: each pixel the mean of the source at 8 x 8 points spread over a
     * square [reach] base px wider a side than its own, as a filtered reduction gives.
     */
    private fun base(cover: Cover, reach: Double): Pyramid {
        val outline = CoverGeometry.sourceOutline(cover)
        fun inside(x: Double, y: Double): Boolean {
            var n = 0
            var a = outline.last()
            for (b in outline) {
                if ((a.y <= y) != (b.y <= y) && a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x) > x) n += if (b.y > a.y) 1 else -1
                a = b
            }
            return n != 0
        }
        val far = max(cover.halfWidth, cover.halfHeight) * 1.5 + 20
        val px = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var under = 0
            if (hypot(x * 4 - cover.centre.x, y * 4 - cover.centre.y) < far) for (sy in 0..7) for (sx in 0..7) {
                val u = x + 0.5 + ((sx + 0.5) / 8 - 0.5) * (1 + 2 * reach)
                val v = y + 0.5 + ((sy + 0.5) / 8 - 0.5) * (1 + 2 * reach)
                if (inside(u * 4, v * 4)) under++
            }
            val red = if (under == 0) 0 else max(1, under * 255 / 64) // one point under it already counts
            (255 shl 24) or (red shl 16) or (255 - red)
        }
        val levels = arrayListOf(Raster(w, h, px))
        while (max(levels.last().width, levels.last().height) > 8) {
            val r = levels.last()
            val nw = (r.width + 1) / 2
            levels += Raster(nw, (r.height + 1) / 2, IntArray(nw * ((r.height + 1) / 2)) { i ->
                fun at(dx: Int, dy: Int) = r.px[min(i / nw * 2 + dy, r.height - 1) * r.width + min(i % nw * 2 + dx, r.width - 1)]
                val four = listOf(at(0, 0), at(1, 0), at(0, 1), at(1, 1))
                listOf(24, 16, 8, 0).fold(0) { acc, s -> acc or (((four.sumOf { it ushr s and 255 } + 2) / 4) shl s) }
            })
        }
        return Pyramid(levels)
    }

    private fun paint(base: Pyramid, covers: List<Cover>) =
        SolidPaint.painted(base, toBase, covers.map { SolidPaint.Solid(CoverGeometry.sourceOutline(it), (it.effect as CoverEffect.Solid).colour) })

    @Test
    fun noPixelTheOutlineTouchesKeepsAnythingFromUnderIt() {
        val wrong = ArrayList<String>()
        for (reach in listOf(0.0, 1.9)) for (cover in shapes()) {
            val what = "${cover.kind} ${cover.halfWidth}x${cover.halfHeight} at ${cover.angle}, reach $reach"
            val before = base(cover, reach)
            assertTrue("$what: nothing is hidden", before.levels[0].px.any { secret(it) > 0 })
            val after = paint(before, listOf(cover))
            after.levels.forEachIndexed { i, r ->
                val n = r.px.count { secret(it) != 0 }
                if (n > 0) wrong += "$what: level $i has $n px of ${r.px.size} with what is hidden, the most ${r.px.maxOf { secret(it) }}"
            }
            // And in the tiles, whatever they reach for.
            for (e in listOf(CoverEffect.Gaussian(60), CoverEffect.Pixelate(60), CoverEffect.Frosted(60))) {
                val blur = Cover(2, CoverKind.CIRCLE, Vec2(500.0, 350.0), 150.0, 150.0, 12.0, emptyList(), e)
                val most = CoverGrid.build(blur, source, after, toBase.inverse()!!).second.px.maxOf { secret(it) }
                if (most > 0) wrong += "$what: a tile of $e holds $most of what is hidden"
            }
            // Outward, but not far: past the outline by GROW and a pixel's diagonal the page is as it was.
            val outline = CoverGeometry.sourceOutline(cover).map { toBase.mapPoint(it) }
            val limit = (SolidPaint.GROW + 1) * 1.4143
            for (i in after.levels[0].px.indices) if (after.levels[0].px[i] != before.levels[0].px[i]) {
                val x = i % w + 0.5
                val y = i / w + 0.5
                if (secret(before.levels[0].px[i]) > 0) continue
                var a = outline.last()
                var near = Double.MAX_VALUE
                for (b in outline) {
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val t = (((x - a.x) * dx + (y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                    near = min(near, hypot(a.x + t * dx - x, a.y + t * dy - y))
                    a = b
                }
                if (near > limit) wrong += "$what: ($x, $y) is painted, $near px from the outline"
            }
        }
        assertTrue("${wrong.size} wrong:\n" + wrong.take(12).joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun theKeptBaseIsNotWrittenToAndTheLaterSolidIsOnTop() {
        val cover = shapes().first()
        val before = base(cover, 0.0)
        val copy = before.levels.map { it.px.copyOf() }
        val other = 0xFF112233.toInt()
        val on = cover.copy(id = 2, halfWidth = 40.0, halfHeight = 40.0, effect = CoverEffect.Solid(other))
        val mid = 75 * w + 100
        assertEquals(other, paint(before, listOf(cover, on)).levels[0].px[mid])
        assertEquals(colour, paint(before, listOf(on, cover)).levels[0].px[mid])
        before.levels.forEachIndexed { i, r -> assertArrayEquals("level $i of the kept base", copy[i], r.px) }
        // Off the picture: nothing to paint.
        assertArrayEquals(copy[0], paint(before, listOf(cover.copy(centre = Vec2(9000.0, 0.0)))).levels[0].px)
    }
}
