package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import java.util.Random
import kotlin.math.sqrt

/**
 * Test-side geometry written independently of the module: R's four vertices come from core/model's own
 * Affine.rotateDegrees, and containment is by signed distances to R's edges (cross products), not by the module's
 * half-extent formula.
 */
object Brute {
    /** TL, TR, BR, BL of the frame turned by angleDeg about its centre: x0, y0, x1, y1, ... */
    fun vertices(w: Double, h: Double, angleDeg: Double): DoubleArray {
        val m = Affine.rotateDegrees(angleDeg, w / 2.0, h / 2.0)
        val xs = doubleArrayOf(0.0, w, w, 0.0)
        val ys = doubleArrayOf(0.0, 0.0, h, h)
        val v = DoubleArray(8)
        for (i in 0 until 4) {
            v[2 * i] = m.mapX(xs[i], ys[i])
            v[2 * i + 1] = m.mapY(xs[i], ys[i])
        }
        return v
    }

    /** The least signed distance from (x, y) to R's edge lines; positive inside (clockwise vertex order, y down). */
    fun depth(v: DoubleArray, x: Double, y: Double): Double {
        var d = Double.POSITIVE_INFINITY
        for (i in 0 until 4) {
            val x1 = v[2 * i]; val y1 = v[2 * i + 1]
            val x2 = v[(2 * i + 2) % 8]; val y2 = v[(2 * i + 3) % 8]
            val ex = x2 - x1; val ey = y2 - y1
            val len = sqrt(ex * ex + ey * ey)
            val cross = (ex * (y - y1) - ey * (x - x1)) / len
            if (cross < d) d = cross
        }
        return d
    }

    fun containsPoint(v: DoubleArray, x: Double, y: Double, tol: Double): Boolean = depth(v, x, y) >= -tol

    fun containsBox(v: DoubleArray, b: RectD, tol: Double = 1e-6): Boolean =
        containsPoint(v, b.left, b.top, tol) && containsPoint(v, b.right, b.top, tol) &&
            containsPoint(v, b.right, b.bottom, tol) && containsPoint(v, b.left, b.bottom, tol)

    fun containsBox(w: Double, h: Double, angleDeg: Double, b: RectD, tol: Double = 1e-6): Boolean =
        containsBox(vertices(w, h, angleDeg), b, tol)

    fun inside(g: Geometry, src: IntSize, tol: Double = 1e-6): Boolean {
        val f = g.turnedFrameSize(src)
        return containsBox(f.width.toDouble(), f.height.toDouble(), g.angleDeg, g.crop, tol)
    }

    fun scaled(b: RectD, k: Double): RectD {
        val cx = b.centerX; val cy = b.centerY
        val hw = b.width * k / 2.0; val hh = b.height * k / 2.0
        return RectD(cx - hw, cy - hh, cx + hw, cy + hh)
    }

    fun finite(b: RectD): Boolean = b.left.isFinite() && b.top.isFinite() && b.right.isFinite() && b.bottom.isFinite()
}

/** Seeded random geometries for the property tests. */
class Gen(seed: Long) {
    val rnd = Random(seed)

    fun range(lo: Double, hi: Double): Double = lo + (hi - lo) * rnd.nextDouble()
    fun int(lo: Int, hi: Int): Int = lo + rnd.nextInt(hi - lo + 1)
    fun bool(): Boolean = rnd.nextBoolean()

    fun angle(): Double = when (rnd.nextInt(10)) {
        0 -> 0.0
        1 -> 45.0
        2 -> -45.0
        else -> range(-45.0, 45.0)
    }

    fun size(lo: Int = 1, hi: Int = 4000): IntSize = IntSize(int(lo, hi), int(lo, hi))

    /** A crop inside R: a random box shrunk to fit; the automatic box when that comes out empty. */
    fun handMadeCrop(f: IntSize, angle: Double): RectD {
        val w = f.width.toDouble(); val h = f.height.toDouble()
        val cx = range(0.0, w); val cy = range(0.0, h)
        val bw = range(0.05, 1.0) * w; val bh = range(0.05, 1.0) * h
        val b = Inscribed.shrinkToFit(w, h, angle, RectD(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2), 1.0)
        return if (b.isEmpty) Inscribed.largestArea(w, h, angle) else b
    }

    fun geometry(src: IntSize): Geometry {
        val q = int(0, 3)
        val flip = bool()
        val a = angle()
        val f = if (q % 2 == 1) src.swapped() else src
        val auto = bool()
        val crop = if (auto) Inscribed.largestArea(f.width.toDouble(), f.height.toDouble(), a) else handMadeCrop(f, a)
        return Geometry(q, flip, a, crop, auto)
    }
}
