package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.max
import kotlin.math.min

/**
 * Which mark a point on the screen touches (plans/T06-markup.md §5 M3), in screen px: each mark's local geometry mapped
 * through sourceToScreen . affine. A line, an arrow's shaft or a freehand polyline is hit within strokeTolerance plus half its
 * on-screen stroke width; an arrow's head inside it or within strokeTolerance; a text inside its on-screen box (the box
 * backing's rectangle, or the block's bounds) grown by textTolerance. Topmost (last in the list) wins.
 */
object MarkHitTest {
    fun topmost(
        marks: List<Mark>, sourceToScreen: Affine, x: Double, y: Double,
        strokeTolerance: Double, textTolerance: Double, measure: TextMeasure, baselineFromCentre: Double,
    ): Long? {
        val p = Vec2(x, y)
        for (i in marks.indices.reversed()) {
            val m = marks[i]
            if (hits(m, sourceToScreen, p, strokeTolerance, textTolerance, measure, baselineFromCentre)) return m.id
        }
        return null
    }

    fun hits(
        m: Mark, sourceToScreen: Affine, p: Vec2, strokeTolerance: Double, textTolerance: Double,
        measure: TextMeasure, baselineFromCentre: Double,
    ): Boolean {
        val k = m.affine then sourceToScreen
        val half = m.strokeWidth * k.meanScale / 2
        return when (m) {
            is Mark.Line -> distToSegment(p, k.mapPoint(m.start), k.mapPoint(m.end)) <= strokeTolerance + half
            is Mark.Arrow -> {
                val a = MarkGeometry.arrow(m.start, m.end, m.strokeWidth)
                if (a == null) {
                    distToSegment(p, k.mapPoint(m.start), k.mapPoint(m.end)) <= strokeTolerance + half
                } else {
                    distToSegment(p, k.mapPoint(a.shaftStart), k.mapPoint(a.shaftEnd)) <= strokeTolerance + half ||
                        distToPolygon(p, listOf(k.mapPoint(a.tip), k.mapPoint(a.left), k.mapPoint(a.right))) <= strokeTolerance
                }
            }
            is Mark.Freehand -> {
                var best = Double.POSITIVE_INFINITY
                var prev = k.mapPoint(m.points[0])
                for (j in 1 until m.points.size) {
                    val cur = k.mapPoint(m.points[j])
                    best = min(best, distToSegment(p, prev, cur))
                    prev = cur
                }
                best <= strokeTolerance + half
            }
            is Mark.Text -> distToPolygon(p, quad(textRect(m, measure, baselineFromCentre), k)) <= textTolerance
            is Mark.Circle -> circleHit(m, k, p, strokeTolerance)
        }
    }

    /**
     * (ED-8) The point is taken back into the circle's local units, so a circle a later resize stretched (D-25) is tested on
     * its own shape; distances are then scaled to screen px by the mark's mean on-screen scale. An outline is hit on its ring,
     * within the tolerance plus half the stroke; its inside is not (a ring smaller than that band is hit everywhere inside, so
     * a small ring stays selectable). A filled circle is hit anywhere inside its outer edge or within the tolerance of it.
     */
    private fun circleHit(m: Mark.Circle, k: Affine, p: Vec2, tolerance: Double): Boolean {
        val inv = k.inverse() ?: return false
        val ms = k.meanScale
        val d = inv.mapPoint(p).length
        return if (m.filled) (d - MarkGeometry.circleOuter(m)) * ms <= tolerance
        else kotlin.math.abs(d - m.radius) * ms <= tolerance + m.strokeWidth * ms / 2
    }

    /** The rectangle a text is touched in: the box when it has one, else the block. */
    fun textRect(m: Mark.Text, measure: TextMeasure, baselineFromCentre: Double): RectD {
        val l = MarkGeometry.textLayout(m.content, m.size, measure, baselineFromCentre)
        return if (m.backing == Backing.BOX) l.boxBounds else l.blockBounds
    }

    /** The four corners of a local rectangle mapped by k, in order. */
    fun quad(r: RectD, k: Affine): List<Vec2> = listOf(
        k.mapPoint(Vec2(r.left, r.top)), k.mapPoint(Vec2(r.right, r.top)),
        k.mapPoint(Vec2(r.right, r.bottom)), k.mapPoint(Vec2(r.left, r.bottom)),
    )

    fun distToSegment(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val l2 = ab.x * ab.x + ab.y * ab.y
        if (l2 < 1e-18) return (p - a).length
        val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / l2).coerceIn(0.0, 1.0)
        val q = a + ab * t
        return (p - q).length
    }

    /** 0 inside a convex polygon (either winding), else the distance to its nearest edge. */
    fun distToPolygon(p: Vec2, poly: List<Vec2>): Double {
        var pos = false
        var neg = false
        var best = Double.POSITIVE_INFINITY
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
            if (cross > 0) pos = true
            if (cross < 0) neg = true
            best = min(best, distToSegment(p, a, b))
        }
        return if (!(pos && neg)) 0.0 else best
    }

    /** Axis-aligned screen bounds of the points. */
    fun boundsOf(points: List<Vec2>): RectD {
        var l = Double.POSITIVE_INFINITY; var t = Double.POSITIVE_INFINITY
        var r = Double.NEGATIVE_INFINITY; var b = Double.NEGATIVE_INFINITY
        for (v in points) { l = min(l, v.x); t = min(t, v.y); r = max(r, v.x); b = max(b, v.y) }
        return RectD(l, t, r, b)
    }
}
