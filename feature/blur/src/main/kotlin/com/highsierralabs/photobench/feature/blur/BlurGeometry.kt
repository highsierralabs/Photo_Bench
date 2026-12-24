package com.highsierralabs.photobench.feature.blur

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * The tool's own arithmetic on areas, pure. Outlines, the inside test and the paint order are `CoverGeometry`'s; nothing here
 * builds a second outline. "Screen" is viewport px; every turn goes through the host's source-to-screen matrix, so a flipped,
 * turned or unevenly scaled picture needs no case of its own.
 */
internal object BlurGeometry {
    // ---------------------------------------------------------------- size and length (Limits, v1.6)

    /** Source px: the extent across (the short side of an oval or a bar); a freehand area's longer extent. */
    fun sizePx(c: Cover): Double = if (c.kind == CoverKind.FREEHAND) 2.0 * max(c.halfWidth, c.halfHeight) else 2.0 * c.halfHeight

    /** Under a pixel on the largest picture, and far under one px of the slider's travel. */
    private const val SAME_SIZE = 1e-4

    fun hasLength(kind: CoverKind): Boolean = kind == CoverKind.OVAL || kind == CoverKind.BAR

    /** Long side over short side. */
    fun lengthOf(c: Cover): Double = c.halfWidth / c.halfHeight

    /**
     * The area made [share] of [longSide] in size about its centre, its proportions kept; clamped to the slider's range, from
     * [least]. The size it has to within [SAME_SIZE] is the area as it is: a slider's place goes through a Float and a logarithm.
     */
    fun withSize(c: Cover, share: Double, longSide: Int, least: Double = Limits.COVER_MIN_SIZE_SHARE): Cover {
        val px = share.coerceIn(least, Limits.COVER_MAX_SIZE_SHARE) * longSide
        if (abs(px - sizePx(c)) <= SAME_SIZE * sizePx(c)) return c
        if (c.kind == CoverKind.FREEHAND) {
            val k = px / sizePx(c)
            return c.copy(halfWidth = c.halfWidth * k, halfHeight = c.halfHeight * k)
        }
        val h = px / 2.0
        return c.copy(halfWidth = if (hasLength(c.kind)) max(h, h * lengthOf(c)) else h, halfHeight = h)
    }

    /** An oval or a bar made [length] times as long as wide: only the long side changes. Any other area is returned as it is. */
    fun withLength(c: Cover, length: Double): Cover =
        if (!hasLength(c.kind)) c
        else c.copy(halfWidth = c.halfHeight * length.coerceIn(Limits.COVER_MIN_LENGTH, Limits.COVER_MAX_LENGTH))

    /**
     * A new shape's size as a share of the picture side it is measured against. A bar starts as long as half that side
     * (its length is 4 times its width): a quarter across would make it as long as the whole side.
     */
    fun defaultSizeShare(kind: CoverKind): Double =
        if (kind == CoverKind.BAR) 0.5 / Limits.COVER_BAR_LENGTH else Limits.COVER_DEFAULT_SIZE_SHARE

    /** A new shape centred at [centre] (source px), upright on the screen. [acrossPx]: the side the size is a share of, source px. */
    fun newShape(id: Long, kind: CoverKind, centre: Vec2, acrossPx: Double, longSide: Int, sourceToScreen: Affine, effect: CoverEffect): Cover {
        require(kind != CoverKind.FREEHAND) { "a freehand area is drawn, not placed" }
        val size = (defaultSizeShare(kind) * acrossPx).coerceIn(Limits.COVER_MIN_SIZE_SHARE * longSide, Limits.COVER_MAX_SIZE_SHARE * longSide)
        val h = size / 2.0
        val w = when (kind) {
            CoverKind.OVAL -> h * Limits.COVER_OVAL_LENGTH
            CoverKind.BAR -> h * Limits.COVER_BAR_LENGTH
            else -> h
        }
        return Cover(id, kind, positive(centre), w, h, uprightAngle(sourceToScreen), emptyList(), effect)
    }

    // ---------------------------------------------------------------- sliders: a position 0..1, even by ratio

    fun toSlider(value: Double, min: Double, max: Double): Double = (ln(value.coerceIn(min, max) / min) / ln(max / min)).coerceIn(0.0, 1.0)

    fun fromSlider(t: Double, min: Double, max: Double): Double = (min * (max / min).pow(t.coerceIn(0.0, 1.0))).coerceIn(min, max)

    // ---------------------------------------------------------------- angles

    /** The screen angle of a vector, degrees, clockwise for > 0 (y down). */
    fun angleDeg(v: Vec2): Double = Math.toDegrees(atan2(v.y, v.x))

    /** The screen angle of the area's local +x axis. */
    fun screenAngle(c: Cover, sourceToScreen: Affine): Double = angleDeg(sourceToScreen.mapVector(unit(c.angle)))

    /** The area turned about its centre until its local +x axis stands at [degrees] on the screen. */
    fun withScreenAngle(c: Cover, sourceToScreen: Affine, degrees: Double): Cover {
        val inv = sourceToScreen.inverse() ?: return c
        return c.copy(angle = tidy(angleDeg(inv.mapVector(unit(degrees)))))
    }

    /** The angle at which an area's local -y points straight up on the screen (a star's first tip), on any turn or flip. */
    fun uprightAngle(sourceToScreen: Affine): Double {
        val inv = sourceToScreen.inverse() ?: return 0.0
        return tidy(angleDeg(inv.mapVector(Vec2(0.0, -1.0))) + 90.0)
    }

    /** The nearest multiple of 90 degrees when within the snap (ED-12), else the angle as it is. */
    fun snapLevel(deg: Double, within: Double = Limits.COVER_ROTATE_SNAP_DEG): Double {
        val m = Math.round(deg / 90.0) * 90.0
        return if (abs(deg - m) <= within) m else deg
    }

    private fun unit(deg: Double): Vec2 = Vec2(cos(deg * PI / 180.0), sin(deg * PI / 180.0))

    /** Rounding taken off a level angle, then into Cover.angle's range. */
    private fun tidy(deg: Double): Double = CoverGeometry.wrapDegrees(snapLevel(deg, 1e-7))

    /** No -0.0 in a value that is compared. */
    fun positive(p: Vec2): Vec2 = Vec2(p.x + 0.0, p.y + 0.0)

    // ---------------------------------------------------------------- polygons and segments

    /**
     * The closed polygon [points] cut to the rectangle [r] (Sutherland-Hodgman). Every point inside [r] keeps its winding
     * number, so what a drawn outline covers of the picture does not change; its parts outside are laid along the edge.
     */
    fun clipToRect(points: List<Vec2>, r: RectD): List<Vec2> {
        fun cut(poly: List<Vec2>, signedDistance: (Vec2) -> Double): List<Vec2> {
            if (poly.isEmpty()) return poly
            val out = ArrayList<Vec2>(poly.size + 8)
            var a = poly.last()
            var da = signedDistance(a)
            for (b in poly) {
                val db = signedDistance(b)
                if ((da >= 0) != (db >= 0)) out += a + (b - a) * (da / (da - db))
                if (db >= 0) out += b
                a = b
                da = db
            }
            return out
        }
        var p = cut(points) { it.x - r.left }
        p = cut(p) { r.right - it.x }
        p = cut(p) { it.y - r.top }
        return cut(p) { r.bottom - it.y }
    }

    fun nearestOnSegment(p: Vec2, a: Vec2, b: Vec2): Vec2 {
        val ab = b - a
        val l2 = ab.x * ab.x + ab.y * ab.y
        if (l2 < 1e-18) return a
        return a + ab * (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / l2).coerceIn(0.0, 1.0)
    }

    /** The point of the closed polygon [poly] (not empty) nearest [p]. */
    fun nearestOnOutline(poly: List<Vec2>, p: Vec2): Vec2 {
        var best = poly[0]
        var bestD = Double.POSITIVE_INFINITY
        var a = poly.last()
        for (b in poly) {
            val q = nearestOnSegment(p, a, b)
            val d = (q - p).length
            if (d < bestD) { best = q; bestD = d }
            a = b
        }
        return best
    }

    /** How much of the segment [a]..[b] lies in [r], as a range of 0..1, or null (Liang-Barsky). */
    fun insideRange(a: Vec2, b: Vec2, r: RectD): ClosedFloatingPointRange<Double>? {
        val d = b - a
        var lo = 0.0
        var hi = 1.0
        val ps = doubleArrayOf(-d.x, d.x, -d.y, d.y)
        val qs = doubleArrayOf(a.x - r.left, r.right - a.x, a.y - r.top, r.bottom - a.y)
        for (i in 0 until 4) {
            if (ps[i] == 0.0) {
                if (qs[i] < 0) return null
            } else {
                val k = qs[i] / ps[i]
                if (ps[i] < 0) lo = max(lo, k) else hi = minOf(hi, k)
            }
        }
        return if (lo > hi) null else lo..hi
    }

    fun RectD.has(p: Vec2, spare: Double = 0.0): Boolean =
        p.x >= left - spare && p.x <= right + spare && p.y >= top - spare && p.y <= bottom + spare

    /** The rectangle drawn in by [by] on each side, by a quarter of a side at most. */
    fun RectD.inset(by: Double): RectD {
        val x = minOf(by, width / 4)
        val y = minOf(by, height / 4)
        return RectD(left + x, top + y, right - x, bottom - y)
    }
}

/**
 * Where an area's rotate handle sits, in the area's own terms, so that it turns and moves with the area: [t] along one
 * [side] of its box (0 top, 1 bottom, 2 right, 3 left, in the local frame), a stem outward; or, when no side's knob can be
 * seen (an area larger than what is on the screen), at the [local] point.
 */
internal data class HandlePlace(val side: Int, val t: Double, val local: Vec2? = null)

/** The rotate handle's geometry (BL-4), after the text mark's (ED-12). Screen px. */
internal class HandleGeometry(private val padPx: Double, private val stemPx: Double, private val touchPx: Double) {

    /** The area's box grown by the pad, on the screen: local top left, top right, bottom right, bottom left. */
    fun box(c: Cover, sourceToScreen: Affine): List<Vec2> {
        val k = CoverGeometry.localToSource(c) then sourceToScreen
        val p = padPx / k.meanScale
        val w = c.halfWidth + p
        val h = c.halfHeight + p
        return listOf(Vec2(-w, -h), Vec2(w, -h), Vec2(w, h), Vec2(-w, h)).map { k.mapPoint(it) }
    }

    /** The knob's centre on the screen. */
    fun knob(c: Cover, sourceToScreen: Affine, at: HandlePlace): Vec2 {
        if (at.local != null) return (CoverGeometry.localToSource(c) then sourceToScreen).mapPoint(at.local)
        val (a, b) = knobLine(box(c, sourceToScreen), at.side)
        return a + (b - a) * at.t
    }

    /** The knob's possible centres for a side: the side moved out by the stem. */
    private fun knobLine(q: List<Vec2>, side: Int): Pair<Vec2, Vec2> {
        val (a, b) = when (side) {
            0 -> q[0] to q[1]
            1 -> q[2] to q[3]
            2 -> q[1] to q[2]
            else -> q[3] to q[0]
        }
        val out = (a + b) * 0.5 - (q[0] + q[1] + q[2] + q[3]) * 0.25
        val len = out.length
        val stem = (if (len > 1e-9) out * (1.0 / len) else Vec2(0.0, -1.0)) * stemPx
        return (a + stem) to (b + stem)
    }

    /**
     * The place for an area at rest: [last] (where its last turn left the handle) while that is in sight; else the middle of
     * the side that is highest on the screen and in sight over the picture, then over the whole viewport; else the point of
     * a side nearest its middle; else a point inside the area, away from its centre.
     */
    fun place(c: Cover, sourceToScreen: Affine, picture: RectD, viewport: RectD, last: HandlePlace?): HandlePlace {
        val area = with(BlurGeometry) { viewport.inset(touchPx) }
        fun seen(r: RectD, p: Vec2) = with(BlurGeometry) { r.has(p, EDGE) }
        if (last != null && seen(viewport, knob(c, sourceToScreen, last))) return last
        val q = box(c, sourceToScreen)
        val lines = (0 until 4).map { it to knobLine(q, it) }.sortedBy { (_, l) -> l.first.y + l.second.y }
        for ((side, l) in lines) if (seen(picture, (l.first + l.second) * 0.5) && seen(area, (l.first + l.second) * 0.5)) return HandlePlace(side, 0.5)
        for ((side, l) in lines) if (seen(area, (l.first + l.second) * 0.5)) return HandlePlace(side, 0.5)
        for ((side, l) in lines) BlurGeometry.insideRange(l.first, l.second, area)?.let { return HandlePlace(side, 0.5.coerceIn(it.start, it.endInclusive)) }
        val k = CoverGeometry.localToSource(c) then sourceToScreen
        val inv = k.inverse() ?: return HandlePlace(0, 0.5)
        val centre = k.mapPoint(Vec2.ZERO)
        val inside = lines.map { (side, l) ->
            val m = (l.first + l.second) * 0.5
            side to Vec2(m.x.coerceIn(area.left, area.right), m.y.coerceIn(area.top, area.bottom))
        }
        val (side, p) = inside.firstOrNull { (it.second - centre).length >= 3 * touchPx } ?: inside.maxByOrNull { (it.second - centre).length }!!
        return HandlePlace(side, 0.5, inv.mapPoint(p))
    }

    private companion object {
        const val EDGE = 0.5
    }
}
