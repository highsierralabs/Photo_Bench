package com.highsierralabs.photobench.core.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A 2x3 affine map of y-down pixel space:
 * x' = sx*x + kx*y + tx ; y' = ky*x + sy*y + ty.
 * Field order is android.graphics.Matrix's (MSCALE_X, MSKEW_X, MTRANS_X, MSKEW_Y, MSCALE_Y, MTRANS_Y).
 */
data class Affine(val sx: Double, val kx: Double, val tx: Double, val ky: Double, val sy: Double, val ty: Double) {

    /** First this, then next: (a then b).mapPoint(p) == b.mapPoint(a.mapPoint(p)). */
    infix fun then(next: Affine): Affine = Affine(
        sx = next.sx * sx + next.kx * ky,
        kx = next.sx * kx + next.kx * sy,
        tx = next.sx * tx + next.kx * ty + next.tx,
        ky = next.ky * sx + next.sy * ky,
        sy = next.ky * kx + next.sy * sy,
        ty = next.ky * tx + next.sy * ty + next.ty,
    )

    val det: Double get() = sx * sy - kx * ky

    /** sqrt(|det|): the factor by which lengths scale on average. */
    val meanScale: Double get() = sqrt(abs(det))

    /** Null when |det| < 1e-12. */
    fun inverse(): Affine? {
        val d = det
        if (abs(d) < 1e-12) return null
        val isx = sy / d
        val ikx = -kx / d
        val iky = -ky / d
        val isy = sx / d
        return Affine(
            sx = isx, kx = ikx, tx = -(isx * tx + ikx * ty),
            ky = iky, sy = isy, ty = -(iky * tx + isy * ty),
        )
    }

    fun mapPoint(p: Vec2): Vec2 = Vec2(mapX(p.x, p.y), mapY(p.x, p.y))

    /** The linear part only (no translation). */
    fun mapVector(v: Vec2): Vec2 = Vec2(sx * v.x + kx * v.y, ky * v.x + sy * v.y)

    /** Allocation-free. */
    fun mapX(x: Double, y: Double): Double = sx * x + kx * y + tx

    /** Allocation-free. */
    fun mapY(x: Double, y: Double): Double = ky * x + sy * y + ty

    /** The bounding box of the four mapped corners. */
    fun mapRect(r: RectD): RectD {
        val x1 = mapX(r.left, r.top); val y1 = mapY(r.left, r.top)
        val x2 = mapX(r.right, r.top); val y2 = mapY(r.right, r.top)
        val x3 = mapX(r.right, r.bottom); val y3 = mapY(r.right, r.bottom)
        val x4 = mapX(r.left, r.bottom); val y4 = mapY(r.left, r.bottom)
        return RectD(
            min(min(x1, x2), min(x3, x4)), min(min(y1, y2), min(y3, y4)),
            max(max(x1, x2), max(x3, x4)), max(max(y1, y2), max(y3, y4)),
        )
    }

    fun approxEquals(o: Affine, eps: Double = 1e-9): Boolean =
        abs(sx - o.sx) <= eps && abs(kx - o.kx) <= eps && abs(tx - o.tx) <= eps &&
            abs(ky - o.ky) <= eps && abs(sy - o.sy) <= eps && abs(ty - o.ty) <= eps

    companion object {
        val IDENTITY: Affine = Affine(1.0, 0.0, 0.0, 0.0, 1.0, 0.0)

        fun translate(dx: Double, dy: Double): Affine = Affine(1.0, 0.0, dx, 0.0, 1.0, dy)

        fun scale(sx: Double, sy: Double = sx): Affine = Affine(sx, 0.0, 0.0, 0.0, sy, 0.0)

        /**
         * A turn by degrees about (px, py), clockwise on screen for degrees > 0 (y-down: [[cos, -sin], [sin, cos]]).
         * Multiples of 90 are exact (no 6e-17 residue).
         */
        fun rotateDegrees(degrees: Double, px: Double = 0.0, py: Double = 0.0): Affine {
            val (c, s) = cosSinDegrees(degrees)
            return Affine(
                sx = c, kx = -s, tx = px - c * px + s * py,
                ky = s, sy = c, ty = py - s * px - c * py,
            )
        }

        /** (x, y) -> (width - x, y). */
        fun mirrorX(width: Double): Affine = Affine(-1.0, 0.0, width, 0.0, 1.0, 0.0)

        /** Maps from onto to: scale each axis, then translate. Both must be non-empty. */
        fun rectToRect(from: RectD, to: RectD): Affine {
            require(!from.isEmpty) { "rectToRect needs a non-empty source rectangle" }
            val kx = to.width / from.width
            val ky = to.height / from.height
            return Affine(kx, 0.0, to.left - from.left * kx, 0.0, ky, to.top - from.top * ky)
        }

        private fun cosSinDegrees(degrees: Double): Pair<Double, Double> {
            val r = degrees % 360.0
            val n = if (r < 0) r + 360.0 else r
            return when (n) {
                0.0 -> 1.0 to 0.0
                90.0 -> 0.0 to 1.0
                180.0 -> -1.0 to 0.0
                270.0 -> 0.0 to -1.0
                else -> {
                    val rad = Math.toRadians(degrees)
                    cos(rad) to sin(rad)
                }
            }
        }
    }
}
