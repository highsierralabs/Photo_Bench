package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Upright boxes inside the straightened picture R (T01 §2.1): the turned frame [0, w] x [0, h] turned by angleDeg
 * (clockwise-positive, y down) about its centre O = (w/2, h/2). Boxes are core/model's RectD in turned-frame px.
 *
 * Every function is total: a non-finite angle counts as 0, a non-finite or negative frame side as 0, a non-finite or
 * non-positive ratio as 1. A frame of zero size gives a zero-size box at O.
 */
object Inscribed {
    /** Containment tolerance in px: a box over R's edge by no more than this counts as inside (floating error only). */
    const val TOLERANCE_PX: Double = 1e-7

    /**
     * The largest box of aspect [ratio] (width / height) centred at (cx, cy) that lies inside R. Exact (closed form: the
     * box's half-extents in R's own frame are linear in its width). Zero-size when (cx, cy) is outside R.
     */
    fun ofAspect(w: Double, h: Double, angleDeg: Double, ratio: Double, cx: Double, cy: Double): RectD {
        val fw = side(w)
        val fh = side(h)
        val a = ratioOr1(ratio)
        val th = angleOr0(angleDeg)
        val x = if (cx.isFinite()) cx else fw / 2.0
        val y = if (cy.isFinite()) cy else fh / 2.0
        val c = cosDeg(th)
        val s = sinDeg(th)
        val width = maxWidthAt(fw, fh, c, s, a, x, y)
        val hw = width / 2.0
        val hh = width / (2.0 * a)
        val box = RectD(x - hw, y - hh, x + hw, y + hh)
        return if (th == 0.0 && width > 0.0) clampToFrame(box, fw, fh) else box
    }

    /** The largest box of aspect [ratio] inside R, centred at O. At 0 degrees and the frame's own aspect: the frame, exactly. */
    fun largestOfAspect(w: Double, h: Double, angleDeg: Double, ratio: Double): RectD {
        val fw = side(w)
        val fh = side(h)
        val th = angleOr0(angleDeg)
        val a = ratioOr1(ratio)
        if (th == 0.0 && fw > 0.0 && fh > 0.0 && abs(a - fw / fh) <= 1e-12 * a) return RectD(0.0, 0.0, fw, fh)
        return ofAspect(fw, fh, th, a, fw / 2.0, fh / 2.0)
    }

    /**
     * The largest-area upright box inside R, any aspect, centred at O. At 0 degrees: the frame, exactly. The closed form
     * (half-constrained when the short side S <= 2 sin a cos a L, else fully constrained) chooses the aspect; the box is
     * then [largestOfAspect] of that aspect, so it fits by construction.
     */
    fun largestArea(w: Double, h: Double, angleDeg: Double): RectD {
        val fw = side(w)
        val fh = side(h)
        val th = angleOr0(angleDeg)
        if (fw <= 0.0 || fh <= 0.0) return RectD(fw / 2.0, fh / 2.0, fw / 2.0, fh / 2.0)
        if (th == 0.0) return RectD(0.0, 0.0, fw, fh)
        val sa = abs(sinDeg(th))
        val ca = abs(cosDeg(th))
        val wide = fw >= fh
        val long = if (wide) fw else fh
        val short = if (wide) fh else fw
        val bw: Double
        val bh: Double
        if (short <= 2.0 * sa * ca * long || abs(sa - ca) < 1e-10) {
            val x = 0.5 * short
            if (wide) { bw = x / sa; bh = x / ca } else { bw = x / ca; bh = x / sa }
        } else {
            val cos2a = ca * ca - sa * sa
            bw = (fw * ca - fh * sa) / cos2a
            bh = (fh * ca - fw * sa) / cos2a
        }
        val ratio = if (bw > 0.0 && bh > 0.0 && (bw / bh).isFinite()) bw / bh else 1.0
        return ofAspect(fw, fh, th, ratio, fw / 2.0, fh / 2.0)
    }

    /** Whether [box] lies inside R, within [TOLERANCE_PX]. A non-finite or empty box does not. */
    fun fits(w: Double, h: Double, angleDeg: Double, box: RectD): Boolean {
        if (!finite(box) || box.isEmpty) return false
        val th = angleOr0(angleDeg)
        return fitsCS(side(w), side(h), cosDeg(th), sinDeg(th), box)
    }

    /**
     * ED-4 for a hand-made crop: [box] itself (the same instance) when it fits; else the box with the same centre and
     * aspect, shrunk by the least that makes it fit. Two cases cannot keep the centre, and there the centre moves toward
     * O by the least that lets a box of the needed size fit (the box's own short side, or [minSide] if smaller, or what
     * fits at O if smaller still): the centre is outside R, or the shrink would leave the box's short side under that
     * size. A non-finite or empty box gives [largestArea].
     */
    fun shrinkToFit(w: Double, h: Double, angleDeg: Double, box: RectD, minSide: Double = Limits.MIN_CROP_PX): RectD {
        val fw = side(w)
        val fh = side(h)
        val th = angleOr0(angleDeg)
        if (!finite(box) || box.isEmpty) return largestArea(fw, fh, th)
        val c = cosDeg(th)
        val s = sinDeg(th)
        if (fitsCS(fw, fh, c, s, box)) return box
        val bw = box.width
        val bh = box.height
        val a = ratioOr1(bw / bh)
        val ox = fw / 2.0
        val oy = fh / 2.0
        val ux = box.centerX - ox
        val uy = box.centerY - oy
        val lx = c * ux + s * uy
        val ly = -s * ux + c * uy
        val kx = abs(c) / 2.0 + abs(s) / (2.0 * a)
        val ky = abs(s) / 2.0 + abs(c) / (2.0 * a)
        val w2 = fw / 2.0
        val h2 = fh / 2.0
        // The width a box of this aspect needs so that its short side is the needed size.
        val m = if (minSide.isFinite() && minSide > 0.0) minSide else Limits.MIN_CROP_PX
        val shortNeed = min(m, min(bw, bh))
        var need = if (a >= 1.0) shortNeed * a else shortNeed
        val atO = min(w2 / kx, h2 / ky)
        if (atO < need) need = atO
        val here = min((w2 - abs(lx)) / kx, (h2 - abs(ly)) / ky)
        var cx = box.centerX
        var cy = box.centerY
        var width = here
        if (!(here >= need)) {
            // (w2 - (1 - t)|lx|) / kx >= need, and likewise for y: the least t in [0, 1].
            var t = 0.0
            val ax = abs(lx)
            val ay = abs(ly)
            if (ax > 0.0) t = max(t, 1.0 - (w2 - need * kx) / ax)
            if (ay > 0.0) t = max(t, 1.0 - (h2 - need * ky) / ay)
            if (!(t >= 0.0)) t = 0.0
            if (t > 1.0) t = 1.0
            cx = ox + (1.0 - t) * ux
            cy = oy + (1.0 - t) * uy
            width = maxWidthAt(fw, fh, c, s, a, cx, cy)
        }
        if (width > bw) width = bw
        if (!(width > 0.0)) width = 0.0
        val hw = width / 2.0
        val hh = width / (2.0 * a)
        val out = RectD(cx - hw, cy - hh, cx + hw, cy + hh)
        return if (th == 0.0 && width > 0.0) clampToFrame(out, fw, fh) else out
    }
}

// ---- shared helpers (internal to the module) ----

internal fun side(v: Double): Double = if (v.isFinite() && v > 0.0) v else 0.0

internal fun ratioOr1(r: Double): Double = if (r.isFinite() && r > 0.0) r else 1.0

internal fun angleOr0(deg: Double): Double = if (deg.isFinite()) deg else 0.0

internal fun cosDeg(deg: Double): Double = if (deg == 0.0) 1.0 else cos(Math.toRadians(deg))

internal fun sinDeg(deg: Double): Double = if (deg == 0.0) 0.0 else sin(Math.toRadians(deg))

internal fun finite(r: RectD): Boolean =
    r.left.isFinite() && r.top.isFinite() && r.right.isFinite() && r.bottom.isFinite()

/** The largest width of a box of aspect a centred at (x, y) inside R; 0 when the centre is outside. */
internal fun maxWidthAt(fw: Double, fh: Double, c: Double, s: Double, a: Double, x: Double, y: Double): Double {
    val ux = x - fw / 2.0
    val uy = y - fh / 2.0
    val lx = c * ux + s * uy
    val ly = -s * ux + c * uy
    val kx = abs(c) / 2.0 + abs(s) / (2.0 * a)
    val ky = abs(s) / 2.0 + abs(c) / (2.0 * a)
    val width = min((fw / 2.0 - abs(lx)) / kx, (fh / 2.0 - abs(ly)) / ky)
    return if (width > 0.0) width else 0.0
}

internal fun fitsCS(fw: Double, fh: Double, c: Double, s: Double, box: RectD): Boolean {
    val ux = box.centerX - fw / 2.0
    val uy = box.centerY - fh / 2.0
    val lx = c * ux + s * uy
    val ly = -s * ux + c * uy
    val hw = box.width / 2.0
    val hh = box.height / 2.0
    val ex = abs(c) * hw + abs(s) * hh
    val ey = abs(s) * hw + abs(c) * hh
    return abs(lx) + ex <= fw / 2.0 + Inscribed.TOLERANCE_PX && abs(ly) + ey <= fh / 2.0 + Inscribed.TOLERANCE_PX
}

/** At 0 degrees R is the frame: keep floating error from putting an edge a hair outside it. */
internal fun clampToFrame(b: RectD, fw: Double, fh: Double): RectD {
    val l = if (b.left <= 0.0) 0.0 else b.left // <= also turns -0.0 into +0.0 (RectD's equals tells them apart)
    val t = if (b.top <= 0.0) 0.0 else b.top
    val r = if (b.right > fw) fw else b.right
    val bt = if (b.bottom > fh) fh else b.bottom
    return if (l == b.left && t == b.top && r == b.right && bt == b.bottom) b else RectD(l, t, r, bt)
}
