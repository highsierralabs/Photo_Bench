package com.highsierralabs.photobench.core.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * A strength in **source px** ([CoverGeometry.scale]). What each effect uses:
 *
 * | Effect | [cellPx] | [sigmaPx] | [reachPx] | [drawSmooth] |
 * |---|---|---|---|---|
 * | Gaussian | the grid's cell, half of sigma | the blur radius (standard deviation) | 0 | true: the tile is drawn filtered |
 * | Pixelate | the block's side | 0 | 0 | false: hard blocks |
 * | Frosted | the grain | 0 | the farthest a cell's colour comes from | false |
 *
 * [cellPx] is the cell **wanted**. A grid that would pass [Limits.COVER_TILE_MAX_CELLS] a side uses larger cells; since
 * sigma and reach are in px, not in cells, they keep their meaning then: divide by the cell actually used.
 */
data class CoverScale(val cellPx: Double, val sigmaPx: Double, val reachPx: Double, val drawSmooth: Boolean)

/**
 * The one geometry of an area (v1.6, architecture.md §15.2): the painter fills or clips to [sourceOutline], the tool draws
 * it and hit-tests with [contains], and nobody builds a second outline. Pure functions; any thread; nothing is cached (a
 * caller that needs an outline on every frame keeps it by the [Cover], which is a value).
 *
 * **Inside** is always the **non-zero winding** rule (android.graphics.Path.FillType.WINDING, the default): a freehand
 * outline that crosses itself has no hole, except where its loops run in opposite directions and cancel out exactly.
 */
object CoverGeometry {
    /** The farthest an ellipse's chord may lie from the curve, source px. */
    private const val MAX_CHORD_ERROR_PX = 0.25
    private const val MIN_ELLIPSE_POINTS = 32
    private const val MAX_ELLIPSE_POINTS = 720
    private const val AREA_ROWS = 256

    /**
     * Local to source: a turn by the area's angle, then the move to its centre. No scale: 1 local unit is 1 source px, and
     * the area's box is -halfWidth..halfWidth by -halfHeight..halfHeight. The frame an effect tile's grid lies in.
     */
    fun localToSource(cover: Cover): Affine =
        Affine.rotateDegrees(cover.angle) then Affine.translate(cover.centre.x, cover.centre.y)

    /** Unit (-1..1 on both axes) to source: the half-extents' scale, then [localToSource]. Always invertible, never mirrored. */
    fun unitToSource(cover: Cover): Affine = Affine.scale(cover.halfWidth, cover.halfHeight) then localToSource(cover)

    /**
     * The area's one outline, a polygon in source px. Implicitly closed: the first point is not repeated at the end.
     * - CIRCLE, OVAL: points on the ellipse, starting at local +x, clockwise; the four extremes are always among them. No
     *   chord is more than 0.25 source px from the curve; 32 to 720 points, a multiple of 4 (720 are enough up to a half-extent
     *   of 26,000 px; beyond that the error grows slowly, 0.32 px at 33,000).
     * - SQUARE, BAR: the four corners, clockwise from the local top left.
     * - STAR: ten points, clockwise from the tip that points to local -y; tips on the outer radius, the corners between
     *   them on [Limits.COVER_STAR_INNER_RADIUS] of it.
     * - FREEHAND: the area's own points, in their order and direction. It may cross itself.
     *
     * "Clockwise" is as seen on the upright source.
     */
    fun sourceOutline(cover: Cover): List<Vec2> {
        val m = unitToSource(cover)
        return unitOutline(cover).map { m.mapPoint(it) }
    }

    /** The bounding box of [sourceOutline], source px. Never empty; it may reach outside the picture. */
    fun bounds(cover: Cover): RectD = boxOf(sourceOutline(cover))

    /**
     * Whether [p] (source px) is inside [sourceOutline], by the non-zero winding rule. No tolerance: a point on the outline
     * itself may fall either way. Says nothing about the picture's edge or about which area is on top ([paintOrder]).
     */
    fun contains(cover: Cover, p: Vec2): Boolean {
        val reach = max(cover.halfWidth, cover.halfHeight) * 1.5 // past the box's corner (1.4143) at any turn
        if (!(abs(p.x - cover.centre.x) <= reach && abs(p.y - cover.centre.y) <= reach)) return false
        return winding(sourceOutline(cover), p) != 0
    }

    /**
     * A FREEHAND area from the points a finger drew, in order, in **source px**, or null when they enclose too little
     * (BL-2: such a drag adds nothing). [sourceLongSide] is the source's long side in px (> 0).
     *
     * A point nearer than [Limits.COVER_FREEHAND_STEP] of the long side to the one kept before it is dropped, and so are
     * points at the end that near to the first one (the outline closes itself). Null when fewer than three points are left,
     * or when the area inside them (non-zero winding, so a figure of eight counts both its loops) is less than a square of
     * [Limits.COVER_FREEHAND_MIN_SIDE] of the long side. Otherwise: centre and half-extents are the kept points' bounding
     * box, angle 0, and the points normalised to it. Every kept point is on [sourceOutline] again to rounding.
     *
     * Throws IllegalArgumentException for a point that is not finite.
     */
    fun freehand(id: Long, sourcePoints: List<Vec2>, sourceLongSide: Int, effect: CoverEffect): Cover? {
        require(sourceLongSide > 0) { "the source's long side must be > 0" }
        require(sourcePoints.all { it.x.isFinite() && it.y.isFinite() }) { "a freehand area's points must be finite" }
        val step = Limits.COVER_FREEHAND_STEP * sourceLongSide
        val kept = ArrayList<Vec2>()
        for (p in sourcePoints) if (kept.isEmpty() || (p - kept.last()).length >= step) kept.add(p)
        while (kept.size > 1 && (kept.last() - kept.first()).length < step) kept.removeAt(kept.size - 1)
        if (kept.size < 3) return null
        val box = boxOf(kept)
        val minSide = Limits.COVER_FREEHAND_MIN_SIDE * sourceLongSide
        if (box.isEmpty || enclosedArea(kept, box) < minSide * minSide) return null
        val c = Vec2(box.centerX, box.centerY)
        val hw = box.width / 2.0
        val hh = box.height / 2.0
        // + 0.0: no -0.0 in a value that is compared.
        val unit = kept.map { Vec2(((it.x - c.x) / hw).coerceIn(-1.0, 1.0) + 0.0, ((it.y - c.y) / hh).coerceIn(-1.0, 1.0) + 0.0) }
        return Cover(id, CoverKind.FREEHAND, c, hw, hh, 0.0, unit, effect)
    }

    /**
     * The one map from a strength to picture pixels (BL-5, D-44). [sourceLongSide] is the source's long side in px (> 0),
     * the same for the screen, Preview and the file, so one strength is one look in all of them. Strengths are spaced
     * evenly by ratio: each step multiplies by the same factor, from the range's weakest share of the long side at 1 to its
     * strongest at 100 ([Limits]' COVER_*_SHARE constants). Two floors keep the weakest setting visible on a tiny picture: a long
     * side under [Limits.COVER_MIN_LONG_SIDE] counts as that, and [CoverScale.cellPx] is at least 1.
     */
    fun scale(effect: CoverEffect.Graded, sourceLongSide: Int): CoverScale {
        require(sourceLongSide > 0) { "the source's long side must be > 0" }
        val long = max(sourceLongSide, Limits.COVER_MIN_LONG_SIDE).toDouble()
        val t = (effect.strength - Limits.COVER_STRENGTH_MIN).toDouble() / (Limits.COVER_STRENGTH_MAX - Limits.COVER_STRENGTH_MIN)
        fun px(weakest: Double, strongest: Double) = weakest * (strongest / weakest).pow(t) * long
        return when (effect) {
            is CoverEffect.Gaussian -> {
                val sigma = px(Limits.COVER_GAUSSIAN_MIN_SHARE, Limits.COVER_GAUSSIAN_MAX_SHARE)
                CoverScale(max(1.0, sigma / 2.0), sigma, 0.0, drawSmooth = true)
            }
            is CoverEffect.Pixelate ->
                CoverScale(max(1.0, px(Limits.COVER_PIXELATE_MIN_SHARE, Limits.COVER_PIXELATE_MAX_SHARE)), 0.0, 0.0, drawSmooth = false)
            is CoverEffect.Frosted -> CoverScale(
                max(1.0, Limits.COVER_FROSTED_GRAIN_SHARE * long), 0.0,
                px(Limits.COVER_FROSTED_MIN_SHARE, Limits.COVER_FROSTED_MAX_SHARE), drawSmooth = false,
            )
        }
    }

    /**
     * [covers] bottom to top as painted (D-43): every [CoverEffect.Graded] area in list order, then every
     * [CoverEffect.Solid] one in list order; the marks go above them all. A hit test asks in the reverse of this.
     */
    fun paintOrder(covers: List<Cover>): List<Cover> {
        val (solid, graded) = covers.partition { it.effect is CoverEffect.Solid }
        return graded + solid
    }

    /** [degrees] (finite) brought into (-180, 180], the range [Cover.angle] needs. Never -0.0. */
    fun wrapDegrees(degrees: Double): Double {
        require(degrees.isFinite()) { "an angle must be finite" }
        var r = degrees % 360.0
        if (r <= -180.0) r += 360.0
        if (r > 180.0) r -= 360.0
        return r + 0.0
    }

    // ---------------------------------------------------------------- the outlines in the unit frame

    private val SQUARE = listOf(Vec2(-1.0, -1.0), Vec2(1.0, -1.0), Vec2(1.0, 1.0), Vec2(-1.0, 1.0))

    private val STAR = List(10) { i ->
        val r = if (i % 2 == 0) 1.0 else Limits.COVER_STAR_INNER_RADIUS
        val a = i * PI / 5.0
        Vec2(r * sin(a), -r * cos(a))
    }

    private fun unitOutline(cover: Cover): List<Vec2> = when (cover.kind) {
        CoverKind.FREEHAND -> cover.outline
        CoverKind.SQUARE, CoverKind.BAR -> SQUARE
        CoverKind.STAR -> STAR
        CoverKind.CIRCLE, CoverKind.OVAL -> {
            val n = ellipsePoints(max(cover.halfWidth, cover.halfHeight))
            val quarter = n / 4
            List(n) { i ->
                // One quarter worked out, the others turned from it: the extremes are exact and the outline symmetric.
                val a = (i % quarter) * 2.0 * PI / n
                val c = cos(a)
                val s = sin(a)
                when (i / quarter) {
                    0 -> Vec2(c, s)
                    1 -> Vec2(-s, c)
                    2 -> Vec2(-c, -s)
                    else -> Vec2(s, -c)
                }
            }
        }
    }

    /** An ellipse is a stretched circle, so a chord's distance from it is at most the longer half-extent's: r (1 - cos(pi / n)). */
    private fun ellipsePoints(longHalf: Double): Int {
        val half = acos((1.0 - MAX_CHORD_ERROR_PX / longHalf).coerceIn(0.0, 1.0))
        val n = if (half <= 0.0) MAX_ELLIPSE_POINTS.toDouble() else ceil(PI / half)
        val whole = min(MAX_ELLIPSE_POINTS.toDouble(), max(MIN_ELLIPSE_POINTS.toDouble(), n)).toInt()
        return (whole + 3) / 4 * 4
    }

    private fun boxOf(points: List<Vec2>): RectD {
        var l = Double.POSITIVE_INFINITY
        var t = Double.POSITIVE_INFINITY
        var r = Double.NEGATIVE_INFINITY
        var b = Double.NEGATIVE_INFINITY
        for (p in points) {
            l = min(l, p.x); r = max(r, p.x)
            t = min(t, p.y); b = max(b, p.y)
        }
        return RectD(l, t, r, b)
    }

    /** How many times the closed polygon goes round p: the edges that cross the ray to the right of it, signed. */
    private fun winding(poly: List<Vec2>, p: Vec2): Int {
        var w = 0
        var a = poly.last()
        for (b in poly) {
            if ((a.y <= p.y) != (b.y <= p.y) && a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x) > p.x) w += if (b.y > a.y) 1 else -1
            a = b
        }
        return w
    }

    /**
     * The area inside the closed polygon by the non-zero winding rule: the inside length of [AREA_ROWS] evenly spaced rows.
     * Not the shoelace sum, which cancels the two loops of a figure of eight to nothing.
     */
    private fun enclosedArea(poly: List<Vec2>, box: RectD): Double {
        val rowHeight = box.height / AREA_ROWS
        var sum = 0.0
        val crossings = ArrayList<Pair<Double, Int>>()
        for (row in 0 until AREA_ROWS) {
            val y = box.top + (row + 0.5) * rowHeight
            crossings.clear()
            var a = poly.last()
            for (b in poly) {
                if ((a.y <= y) != (b.y <= y)) crossings.add(a.x + (y - a.y) / (b.y - a.y) * (b.x - a.x) to if (b.y > a.y) 1 else -1)
                a = b
            }
            crossings.sortBy { it.first }
            var w = 0
            for (i in 0 until crossings.size - 1) {
                w += crossings[i].second
                if (w != 0) sum += crossings[i + 1].first - crossings[i].first
            }
        }
        return sum * rowHeight
    }
}
