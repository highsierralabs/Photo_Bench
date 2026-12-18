package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2

/**
 * Screen sizes to mark-local units and back (plans/T06-markup.md §2, "Placement"). S is sourceToScreen.
 *
 * A mark placed at screen point q gets A = translate(S^-1(q)) . (L / s), L the linear part of S^-1 and s = meanScale(S^-1)
 * (source px per screen px). Then S . A has linear part I / s: the mark is upright and undistorted on screen, and one local
 * unit is one source px in size. Screen offsets from q become local by times s. Widths and text sizes are size units of the
 * picture (see [UNITS_PER_LONG_SIDE]), not screen dp.
 */
object SizeConversion {
    /** The placement matrix for a mark created at screen point q. Null when S is not invertible. */
    fun placement(sourceToScreen: Affine, q: Vec2): Affine? {
        val inv = sourceToScreen.inverse() ?: return null
        val s = inv.meanScale
        if (!(s > 0.0) || !s.isFinite()) return null
        val o = inv.mapPoint(q)
        return Affine(inv.sx / s, inv.kx / s, o.x, inv.ky / s, inv.sy / s, o.y)
    }

    /** s: source px per screen px at placement. */
    fun sourcePerScreen(sourceToScreen: Affine): Double = 1.0 / sourceToScreen.meanScale

    /** A screen offset from the placement point, in local units at placement. */
    fun screenToLocalAtPlacement(sourceToScreen: Affine, q: Vec2, p: Vec2): Vec2 = (p - q) * sourcePerScreen(sourceToScreen)

    /**
     * Size units (pre-review fix M-4): the width and text size a user picks and reads are the picture's own, so a mark's
     * number does not change with the window, the zoom or a rotation of the phone. One unit is 1/[UNITS_PER_LONG_SIDE] of
     * the source's long side, so a number reads about as dp at the fit on a phone.
     */
    const val UNITS_PER_LONG_SIDE: Double = 400.0

    /** Source px per size unit. */
    fun sourcePerUnit(sourceSize: IntSize): Double = maxOf(sourceSize.width, sourceSize.height, 1) / UNITS_PER_LONG_SIDE

    /** A size in units as local units of a mark with matrix A (local to source). */
    fun unitsToLocal(units: Double, sourcePerUnit: Double, affine: Affine): Double = units * sourcePerUnit / affine.meanScale

    /** A mark's local size in units (the inverse of [unitsToLocal]). */
    fun localToUnits(local: Double, sourcePerUnit: Double, affine: Affine): Double = local * affine.meanScale / sourcePerUnit

    /**
     * A move by the total screen delta d since the gesture started: A' = translate(L . d) . A, from the matrix at the start
     * of the move, L the linear part of S^-1.
     */
    fun moved(startAffine: Affine, sourceToScreen: Affine, d: Vec2): Affine {
        val inv = sourceToScreen.inverse() ?: return startAffine
        val v = inv.mapVector(d)
        return startAffine then Affine.translate(v.x, v.y)
    }
}

/** Freehand point keeping and simplification (plans/T06-markup.md §5 M2). Screen px in, screen px out. */
object Thinning {
    const val MAX_POINTS: Int = 2000

    /** Whether p is far enough from the last kept point to be kept. */
    fun farEnough(last: Vec2, p: Vec2, minSpacing: Double): Boolean = (p - last).length >= minSpacing

    /** Keeps each point at least minSpacing from the last kept one; the first is always kept. */
    fun spaced(points: List<Vec2>, minSpacing: Double): List<Vec2> {
        if (points.isEmpty()) return points
        val out = ArrayList<Vec2>(points.size)
        out += points[0]
        for (i in 1 until points.size) if (farEnough(out.last(), points[i], minSpacing)) out += points[i]
        return out
    }

    /** Ramer-Douglas-Peucker at tolerance (iterative). The first and last points are always kept. */
    fun rdp(points: List<Vec2>, tolerance: Double): List<Vec2> {
        val n = points.size
        if (n <= 2) return points
        val keep = BooleanArray(n)
        keep[0] = true
        keep[n - 1] = true
        val stack = ArrayDeque<Long>()
        stack.addLast(pack(0, n - 1))
        while (stack.isNotEmpty()) {
            val e = stack.removeLast()
            val a = (e ushr 32).toInt()
            val b = (e and 0xFFFFFFFFL).toInt()
            if (b - a < 2) continue
            var best = -1.0
            var at = -1
            for (i in a + 1 until b) {
                val d = MarkHitTest.distToSegment(points[i], points[a], points[b])
                if (d > best) { best = d; at = i }
            }
            if (best > tolerance) {
                keep[at] = true
                stack.addLast(pack(a, at))
                stack.addLast(pack(at, b))
            }
        }
        val out = ArrayList<Vec2>()
        for (i in 0 until n) if (keep[i]) out += points[i]
        return out
    }

    /** RDP at tolerance, raising it by 1.5x until at most maxPoints remain. */
    fun simplify(points: List<Vec2>, tolerance: Double, maxPoints: Int = MAX_POINTS): List<Vec2> {
        var t = tolerance
        var r = rdp(points, t)
        while (r.size > maxPoints) {
            t *= 1.5
            r = rdp(points, t)
        }
        return r
    }

    private fun pack(a: Int, b: Int): Long = (a.toLong() shl 32) or (b.toLong() and 0xFFFFFFFFL)
}
