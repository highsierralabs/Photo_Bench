package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The user operations on a [Geometry] (T01 §4), in the conventions of core/model's `Geometry` KDoc. The crop frame is
 * the turned frame (W' x H' = `Geometry.turnedFrameSize`); R is that frame turned by `angleDeg` about its centre O.
 *
 * Every function is pure and total: it never throws, never returns NaN, and never returns a crop outside R (within
 * [Inscribed.TOLERANCE_PX]). With an empty source size there is no R, and the geometry comes back as given.
 */
object GeometryOps {

    /**
     * T05's crop drag, from the geometry at the start of the drag and the total delta since the finger went down (crop-frame
     * px). The box stays inside R, keeps sides of at least [minSide] (or the start box's own side, if that is smaller),
     * keeps the preset's aspect (FREE: any), and never turns inside out. A corner under FREE follows the finger where
     * allowed, else goes to the allowed point nearest it (after a per-axis clamp), so it slides along an edge; an edge
     * moves one side; under a preset a corner keeps the opposite
     * corner, an edge keeps the opposite edge and grows both neighbours about the centre line. MOVE goes to the nearest
     * allowed position. A zero delta returns the start crop exactly. Result: cropAuto = false, angle and orientation kept.
     *
     * A start crop outside R is first [Inscribed.shrinkToFit]; under a preset, a start crop of another aspect is first
     * replaced by the largest box of the preset's aspect inside it, about its centre.
     */
    fun dragCrop(
        start: Geometry,
        sourceSize: IntSize,
        handle: CropHandle,
        totalDelta: Vec2,
        preset: AspectPreset,
        minSide: Double = Limits.MIN_CROP_PX,
    ): Geometry {
        if (sourceSize.isEmpty) return withCrop(start, start.crop, false)
        val frame = start.turnedFrameSize(sourceSize)
        val fw = frame.width.toDouble()
        val fh = frame.height.toDouble()
        val th = start.angleDeg
        val c = cosDeg(th)
        val s = sinDeg(th)
        val m = if (minSide.isFinite() && minSide > 0.0) max(minSide, 1e-3) else Limits.MIN_CROP_PX
        var box = start.crop
        if (!fitsCS(fw, fh, c, s, box)) box = Inscribed.shrinkToFit(fw, fh, th, box, m)
        val ratio = preset.ratio(frame)
        if (ratio != null && abs(box.width / box.height - ratio) > 1e-9 * ratio) {
            box = ensureInside(fitAspectInside(box, ratio), fw, fh, th)
        }
        if (box.isEmpty) box = Inscribed.largestArea(fw, fh, th)
        val dx = if (totalDelta.x.isFinite()) totalDelta.x else 0.0
        val dy = if (totalDelta.y.isFinite()) totalDelta.y else 0.0
        if (dx == 0.0 && dy == 0.0) return withCrop(start, box, false)
        val mx = min(m, box.width)
        val my = min(m, box.height)
        val out = when {
            handle == CropHandle.MOVE -> move(box, dx, dy, fw, fh, c, s, th)
            ratio == null && handle.sx != 0 && handle.sy != 0 -> freeCorner(box, handle.sx, handle.sy, dx, dy, mx, my, fw, fh, c, s)
            ratio == null -> freeEdge(box, handle.sx, handle.sy, dx, dy, mx, my, fw, fh, c, s)
            handle.sx != 0 && handle.sy != 0 -> fixedCorner(box, handle.sx, handle.sy, dx, dy, ratio, mx, my, fw, fh, c, s)
            else -> fixedEdge(box, handle.sx, handle.sy, dx, dy, ratio, mx, my, fw, fh, c, s)
        }
        return withCrop(start, if (finite(out) && !out.isEmpty) out else box, false)
    }

    /**
     * Sets the angle (non-finite: 0; clamped to +-STRAIGHTEN_MAX_DEG) and the crop by ED-4 (D-18): an automatic crop
     * becomes [Inscribed.largestArea] under FREE, else [Inscribed.largestOfAspect] of the preset; a hand-made crop is
     * [Inscribed.shrinkToFit] of start's crop (itself while it fits). Call it with the geometry from before the straighten
     * gesture began, on every frame and at commit. Keeps cropAuto.
     */
    fun straighten(start: Geometry, sourceSize: IntSize, angleDeg: Double, preset: AspectPreset): Geometry {
        if (sourceSize.isEmpty) return start
        val th = clampAngle(angleDeg)
        val frame = start.turnedFrameSize(sourceSize)
        val fw = frame.width.toDouble()
        val fh = frame.height.toDouble()
        val crop = if (start.cropAuto) automatic(fw, fh, th, preset.ratio(frame)) else Inscribed.shrinkToFit(fw, fh, th, start.crop)
        return Geometry(start.quarterTurns, start.flip, th, safe(crop, fw, fh, th), start.cropAuto)
    }

    /**
     * Automatic crop: the largest box of the preset (FREE: largest area) centred at O. Hand-made crop: the largest box of
     * the preset's aspect inside the current crop, about its centre, then shrunk into R if needed (FREE: the crop
     * unchanged, unless it was outside R). Keeps cropAuto.
     */
    fun applyPreset(g: Geometry, sourceSize: IntSize, preset: AspectPreset): Geometry {
        if (sourceSize.isEmpty) return g
        val frame = g.turnedFrameSize(sourceSize)
        val fw = frame.width.toDouble()
        val fh = frame.height.toDouble()
        val ratio = preset.ratio(frame)
        val crop = when {
            g.cropAuto -> automatic(fw, fh, g.angleDeg, ratio)
            ratio == null -> ensureInside(g.crop, fw, fh, g.angleDeg)
            else -> ensureInside(fitAspectInside(g.crop, ratio), fw, fh, g.angleDeg)
        }
        return withCrop(g, safe(crop, fw, fh, g.angleDeg), g.cropAuto)
    }

    /**
     * A quarter turn of the picture as it now stands, with its crop carried (clockwise: [l, t, r, b] -> [H'-b, l, H'-t, r]
     * in the new frame; anticlockwise: [t, W'-r, b, W'-l]). The angle is kept. An automatic crop carried this way is the
     * automatic crop of the new frame for the turned preset (the turn maps R onto the new R), so it is not recomputed;
     * T05 passes preset.turned() to later calls. Keeps cropAuto.
     */
    fun turn(g: Geometry, sourceSize: IntSize, clockwise: Boolean): Geometry {
        if (sourceSize.isEmpty) return g
        val f = g.turnedFrameSize(sourceSize)
        val fw = f.width.toDouble()
        val fh = f.height.toDouble()
        val k = g.crop
        val crop: RectD
        val q: Int
        if (clockwise) {
            crop = RectD(fh - k.bottom, k.left, fh - k.top, k.right)
            q = (g.quarterTurns + 1) and 3
        } else {
            crop = RectD(k.top, fw - k.right, k.bottom, fw - k.left)
            q = (g.quarterTurns + 3) and 3
        }
        // The new frame is fh x fw.
        val inside = ensureInside(crop, fh, fw, g.angleDeg)
        return Geometry(q, g.flip, g.angleDeg, safe(inside, fh, fw, g.angleDeg), g.cropAuto)
    }

    /**
     * A mirror of the picture as it now stands: horizontal about a vertical axis ([l, t, r, b] -> [W'-r, t, W'-l, b]),
     * vertical about a horizontal one ([l, H'-b, r, H'-t]). The angle is negated. Orientation by T01 §2.1: horizontal
     * T^(-t) F^(f+1), vertical T^(2-t) F^(f+1). Keeps cropAuto.
     */
    fun flip(g: Geometry, sourceSize: IntSize, horizontal: Boolean): Geometry {
        if (sourceSize.isEmpty) return g
        val f = g.turnedFrameSize(sourceSize)
        val fw = f.width.toDouble()
        val fh = f.height.toDouble()
        val k = g.crop
        val crop: RectD
        val q: Int
        if (horizontal) {
            crop = RectD(fw - k.right, k.top, fw - k.left, k.bottom)
            q = (4 - g.quarterTurns) and 3
        } else {
            crop = RectD(k.left, fh - k.bottom, k.right, fh - k.top)
            q = (6 - g.quarterTurns) and 3
        }
        val angle = if (g.angleDeg == 0.0) 0.0 else -g.angleDeg
        val inside = ensureInside(crop, fw, fh, angle)
        return Geometry(q, !g.flip, angle, safe(inside, fw, fh, angle), g.cropAuto)
    }

    /** Back to the automatic crop for the current angle and [preset]; cropAuto = true. */
    fun resetCrop(g: Geometry, sourceSize: IntSize, preset: AspectPreset): Geometry {
        if (sourceSize.isEmpty) return g
        val frame = g.turnedFrameSize(sourceSize)
        val fw = frame.width.toDouble()
        val fh = frame.height.toDouble()
        return withCrop(g, safe(automatic(fw, fh, g.angleDeg, preset.ratio(frame)), fw, fh, g.angleDeg), true)
    }

    /**
     * Whole pixels for a commit. At 0 degrees each edge moves inward to a whole pixel (an edge within 1e-6 px of one is
     * taken as on it); at other angles the width and height are floored about the centre. The result is inside R with
     * sides of at least 1; when no box of whole sides fits (a picture under about 1.5 px across at a large angle) the crop
     * is returned unsnapped. Keeps cropAuto. T05 calls it once on release, not per frame.
     */
    fun snap(g: Geometry, sourceSize: IntSize): Geometry {
        if (sourceSize.isEmpty) return g
        val frame = g.turnedFrameSize(sourceSize)
        val fw = frame.width.toDouble()
        val fh = frame.height.toDouble()
        val th = g.angleDeg
        val k = ensureInside(g.crop, fw, fh, th)
        val out: RectD
        if (th == 0.0) {
            var l = ceil(k.left - 1e-6)
            var t = ceil(k.top - 1e-6)
            var r = floor(k.right + 1e-6)
            var b = floor(k.bottom + 1e-6)
            if (l <= 0.0) l = 0.0 // also turns a -0.0 from ceil into +0.0
            if (t <= 0.0) t = 0.0
            if (r > fw) r = fw
            if (b > fh) b = fh
            if (r - l < 1.0) {
                l = min(max(floor(k.centerX), 0.0), fw - 1.0)
                r = l + 1.0
            }
            if (b - t < 1.0) {
                t = min(max(floor(k.centerY), 0.0), fh - 1.0)
                b = t + 1.0
            }
            out = RectD(l, t, r, b)
        } else {
            val c = cosDeg(th)
            val s = sinDeg(th)
            var cand = centred(k, max(1.0, floor(k.width + 1e-7)), max(1.0, floor(k.height + 1e-7)))
            if (!fitsCS(fw, fh, c, s, cand)) cand = centred(k, max(1.0, floor(k.width)), max(1.0, floor(k.height)))
            out = if (fitsCS(fw, fh, c, s, cand)) cand else k
        }
        return withCrop(g, safe(out, fw, fh, th), g.cropAuto)
    }

    // ---- internals ----

    private fun withCrop(g: Geometry, crop: RectD, auto: Boolean): Geometry =
        if (crop == g.crop && auto == g.cropAuto) g else Geometry(g.quarterTurns, g.flip, g.angleDeg, crop, auto)

    internal fun clampAngle(deg: Double): Double {
        if (!deg.isFinite() || deg == 0.0) return 0.0
        return max(-Limits.STRAIGHTEN_MAX_DEG, min(Limits.STRAIGHTEN_MAX_DEG, deg))
    }

    private fun automatic(fw: Double, fh: Double, th: Double, ratio: Double?): RectD =
        if (ratio == null) Inscribed.largestArea(fw, fh, th) else Inscribed.largestOfAspect(fw, fh, th, ratio)

    private fun ensureInside(b: RectD, fw: Double, fh: Double, th: Double): RectD =
        if (finite(b) && !b.isEmpty && fitsCS(fw, fh, cosDeg(th), sinDeg(th), b)) b else Inscribed.shrinkToFit(fw, fh, th, b)

    /** A usable crop: finite and non-empty; else the largest-area box; else a 1e-3 px box at O (inside any R). */
    private fun safe(b: RectD, fw: Double, fh: Double, th: Double): RectD {
        if (finite(b) && !b.isEmpty) return b
        val la = Inscribed.largestArea(fw, fh, th)
        if (finite(la) && !la.isEmpty) return la
        return RectD(fw / 2.0 - 5e-4, fh / 2.0 - 5e-4, fw / 2.0 + 5e-4, fh / 2.0 + 5e-4)
    }

    private fun centred(k: RectD, w: Double, h: Double): RectD {
        val cx = k.centerX
        val cy = k.centerY
        return RectD(cx - w / 2.0, cy - h / 2.0, cx + w / 2.0, cy + h / 2.0)
    }

    /** The largest box of aspect [ratio] inside [b], about b's centre. */
    private fun fitAspectInside(b: RectD, ratio: Double): RectD {
        if (!finite(b) || b.isEmpty) return b
        val w = min(b.width, b.height * ratio)
        return centred(b, w, w / ratio)
    }

    /** MOVE: the allowed centres form an upright rectangle in R's own frame; clamp the target centre to it there. */
    private fun move(b: RectD, dx: Double, dy: Double, fw: Double, fh: Double, c: Double, s: Double, th: Double): RectD {
        val bw = b.width
        val bh = b.height
        if (th == 0.0) {
            var l = b.left + dx
            var t = b.top + dy
            l = max(0.0, min(fw - bw, l))
            t = max(0.0, min(fh - bh, t))
            return clampToFrame(RectD(l, t, l + bw, t + bh), fw, fh)
        }
        val ox = fw / 2.0
        val oy = fh / 2.0
        val ux = b.centerX + dx - ox
        val uy = b.centerY + dy - oy
        var lx = c * ux + s * uy
        var ly = -s * ux + c * uy
        val ex = max(0.0, fw / 2.0 - (abs(c) * bw / 2.0 + abs(s) * bh / 2.0))
        val ey = max(0.0, fh / 2.0 - (abs(s) * bw / 2.0 + abs(c) * bh / 2.0))
        lx = max(-ex, min(ex, lx))
        ly = max(-ey, min(ey, ly))
        val cx = ox + c * lx - s * ly
        val cy = oy + s * lx + c * ly
        return RectD(cx - bw / 2.0, cy - bh / 2.0, cx + bw / 2.0, cy + bh / 2.0)
    }

    /** Free aspect, one edge: clamp the moved coordinate between min side and the nearer crossing of R's edge. */
    private fun freeEdge(
        b: RectD, sx: Int, sy: Int, dx: Double, dy: Double, mx: Double, my: Double,
        fw: Double, fh: Double, c: Double, s: Double,
    ): RectD {
        if (sx > 0) {
            val hi = max(b.right, min(xHi(b.top, fw, fh, c, s), xHi(b.bottom, fw, fh, c, s)))
            val lo = min(b.right, b.left + mx)
            return RectD(b.left, b.top, clamp(b.right + dx, lo, hi), b.bottom)
        }
        if (sx < 0) {
            val lo = min(b.left, max(xLo(b.top, fw, fh, c, s), xLo(b.bottom, fw, fh, c, s)))
            val hi = max(b.left, b.right - mx)
            return RectD(clamp(b.left + dx, lo, hi), b.top, b.right, b.bottom)
        }
        if (sy > 0) {
            val hi = max(b.bottom, min(yHi(b.left, fw, fh, c, s), yHi(b.right, fw, fh, c, s)))
            val lo = min(b.bottom, b.top + my)
            return RectD(b.left, b.top, b.right, clamp(b.bottom + dy, lo, hi))
        }
        val lo = min(b.top, max(yLo(b.left, fw, fh, c, s), yLo(b.right, fw, fh, c, s)))
        val hi = max(b.top, b.bottom - my)
        return RectD(b.left, clamp(b.top + dy, lo, hi), b.right, b.bottom)
    }

    /**
     * Free aspect, a corner: the moving corner (X, Y) must keep (X, Ya) and (Xa, Y) inside R (an upright range for each
     * coordinate, with min side), and itself be inside R. That set P is convex. The finger is clamped to the upright
     * ranges, and the result is the point of P nearest that (exact: the point itself, else the nearest feasible projection
     * onto one of P's eight edge lines or the nearest feasible vertex). At 0 degrees this is a per-axis clamp.
     */
    private fun freeCorner(
        b: RectD, sx: Int, sy: Int, dx: Double, dy: Double, mx: Double, my: Double,
        fw: Double, fh: Double, c: Double, s: Double,
    ): RectD {
        val xa = if (sx > 0) b.left else b.right
        val ya = if (sy > 0) b.top else b.bottom
        val x0 = if (sx > 0) b.right else b.left
        val y0 = if (sy > 0) b.bottom else b.top
        val xlo: Double
        val xhi: Double
        val ylo: Double
        val yhi: Double
        if (sx > 0) { xlo = min(x0, xa + mx); xhi = max(x0, xHi(ya, fw, fh, c, s)) } else { xlo = min(x0, xLo(ya, fw, fh, c, s)); xhi = max(x0, xa - mx) }
        if (sy > 0) { ylo = min(y0, ya + my); yhi = max(y0, yHi(xa, fw, fh, c, s)) } else { ylo = min(y0, yLo(xa, fw, fh, c, s)); yhi = max(y0, ya - my) }
        // The finger, clamped first to the upright ranges (so a finger far outside does not drag the corner to R's
        // extreme vertex), then the nearest point of P to that.
        val tx = clamp(x0 + dx, xlo, xhi)
        val ty = clamp(y0 + dy, ylo, yhi)
        var bx: Double
        var by: Double
        if (s == 0.0) {
            bx = tx
            by = ty
        } else {
            val ox = fw / 2.0
            val oy = fh / 2.0
            val w2 = fw / 2.0
            val h2 = fh / 2.0
            val kx = c * ox + s * oy
            val ky = -s * ox + c * oy
            if (inP(tx, ty, xlo, xhi, ylo, yhi, c, s, ox, oy, w2, h2)) {
                bx = tx; by = ty
            } else {
                bx = Double.NaN; by = Double.NaN
                var best = Double.POSITIVE_INFINITY
                for (i in 0 until 8) {
                    val a1 = lineA(i, c, s)
                    val b1 = lineB(i, c, s)
                    val d1 = lineD(i, xlo, xhi, ylo, yhi, w2, h2, kx, ky)
                    val e = a1 * tx + b1 * ty - d1
                    val px = tx - e * a1
                    val py = ty - e * b1
                    if (inP(px, py, xlo, xhi, ylo, yhi, c, s, ox, oy, w2, h2)) {
                        val dd = (px - tx) * (px - tx) + (py - ty) * (py - ty)
                        if (dd < best) { best = dd; bx = px; by = py }
                    }
                    for (j in i + 1 until 8) {
                        val a2 = lineA(j, c, s)
                        val b2 = lineB(j, c, s)
                        val det = a1 * b2 - a2 * b1
                        if (abs(det) < 1e-12) continue
                        val d2 = lineD(j, xlo, xhi, ylo, yhi, w2, h2, kx, ky)
                        val vx = (d1 * b2 - d2 * b1) / det
                        val vy = (a1 * d2 - a2 * d1) / det
                        if (inP(vx, vy, xlo, xhi, ylo, yhi, c, s, ox, oy, w2, h2)) {
                            val dd = (vx - tx) * (vx - tx) + (vy - ty) * (vy - ty)
                            if (dd < best) { best = dd; bx = vx; by = vy }
                        }
                    }
                }
                if (!(best < Double.POSITIVE_INFINITY)) {
                    // Floating fallback: the clamped target, reached along the segment from the start corner.
                    val u = min(1.0, max(0.0, rayMax(x0, y0, tx - x0, ty - y0, fw, fh, c, s)))
                    bx = x0 + u * (tx - x0)
                    by = y0 + u * (ty - y0)
                }
            }
        }
        return RectD(min(xa, bx), min(ya, by), max(xa, bx), max(ya, by))
    }

    /** Fixed aspect, a corner: the opposite corner stays; the width s follows the finger's projection on the diagonal. */
    private fun fixedCorner(
        b: RectD, sx: Int, sy: Int, dx: Double, dy: Double, a: Double, mx: Double, my: Double,
        fw: Double, fh: Double, c: Double, s: Double,
    ): RectD {
        val xa = if (sx > 0) b.left else b.right
        val ya = if (sy > 0) b.top else b.bottom
        val w0 = b.width
        val px = (if (sx > 0) b.right else b.left) + dx
        val py = (if (sy > 0) b.bottom else b.top) + dy
        val target = (sx * (px - xa) + sy * (py - ya) / a) / (1.0 + 1.0 / (a * a))
        val size: Double
        if (target > w0) {
            var hi = rayMax(xa, ya, sx.toDouble(), 0.0, fw, fh, c, s)
            hi = min(hi, rayMax(xa, ya, 0.0, sy / a, fw, fh, c, s))
            hi = min(hi, rayMax(xa, ya, sx.toDouble(), sy / a, fw, fh, c, s))
            size = max(w0, min(target, hi))
        } else {
            val lo = min(w0, max(mx, my * a))
            size = max(target, lo)
        }
        val x1 = xa + sx * size
        val y1 = ya + sy * size / a
        return RectD(min(xa, x1), min(ya, y1), max(xa, x1), max(ya, y1))
    }

    /** Fixed aspect, an edge: the opposite edge stays; the two neighbouring edges move symmetrically about the centre line. */
    private fun fixedEdge(
        b: RectD, sx: Int, sy: Int, dx: Double, dy: Double, a: Double, mx: Double, my: Double,
        fw: Double, fh: Double, c: Double, s: Double,
    ): RectD {
        if (sx != 0) {
            val xa = if (sx > 0) b.left else b.right
            val ya = b.centerY
            val w0 = b.width
            val target = w0 + sx * dx
            val size: Double
            if (target > w0) {
                val v = 1.0 / (2.0 * a)
                var hi = rayMax(xa, ya, 0.0, v, fw, fh, c, s)
                hi = min(hi, rayMax(xa, ya, 0.0, -v, fw, fh, c, s))
                hi = min(hi, rayMax(xa, ya, sx.toDouble(), v, fw, fh, c, s))
                hi = min(hi, rayMax(xa, ya, sx.toDouble(), -v, fw, fh, c, s))
                size = max(w0, min(target, hi))
            } else {
                size = max(target, min(w0, max(mx, my * a)))
            }
            val x1 = xa + sx * size
            val hh = size / (2.0 * a)
            return RectD(min(xa, x1), ya - hh, max(xa, x1), ya + hh)
        }
        val xa = b.centerX
        val ya = if (sy > 0) b.top else b.bottom
        val h0 = b.height
        val target = h0 + sy * dy
        val size: Double
        if (target > h0) {
            val v = a / 2.0
            var hi = rayMax(xa, ya, v, 0.0, fw, fh, c, s)
            hi = min(hi, rayMax(xa, ya, -v, 0.0, fw, fh, c, s))
            hi = min(hi, rayMax(xa, ya, v, sy.toDouble(), fw, fh, c, s))
            hi = min(hi, rayMax(xa, ya, -v, sy.toDouble(), fw, fh, c, s))
            size = max(h0, min(target, hi))
        } else {
            size = max(target, min(h0, max(my, mx / a)))
        }
        val y1 = ya + sy * size
        val hw = size * a / 2.0
        return RectD(xa - hw, min(ya, y1), xa + hw, max(ya, y1))
    }

    private fun clamp(v: Double, lo: Double, hi: Double): Double = if (v < lo) lo else if (v > hi) hi else v

    /** The largest k >= 0 (may be negative when p is outside R; +Inf when v is zero) with p + k v inside R. */
    private fun rayMax(px: Double, py: Double, vx: Double, vy: Double, fw: Double, fh: Double, c: Double, s: Double): Double {
        val w2 = fw / 2.0
        val h2 = fh / 2.0
        val ux = px - w2
        val uy = py - h2
        val ax = c * ux + s * uy
        val bx = c * vx + s * vy
        val ay = -s * ux + c * uy
        val by = -s * vx + c * vy
        var k = Double.POSITIVE_INFINITY
        if (bx > 1e-15) k = min(k, (w2 - ax) / bx) else if (bx < -1e-15) k = min(k, (-w2 - ax) / bx)
        if (by > 1e-15) k = min(k, (h2 - ay) / by) else if (by < -1e-15) k = min(k, (-h2 - ay) / by)
        return k
    }

    // Spans of R along a horizontal line (x range at height y) and a vertical line (y range at x). c > 0 since |angle| <= 45.

    private fun xHi(y: Double, fw: Double, fh: Double, c: Double, s: Double): Double {
        val uy = y - fh / 2.0
        var hi = (fw / 2.0 - s * uy) / c
        if (s > 1e-15) hi = min(hi, (c * uy + fh / 2.0) / s) else if (s < -1e-15) hi = min(hi, (c * uy - fh / 2.0) / s)
        return fw / 2.0 + hi
    }

    private fun xLo(y: Double, fw: Double, fh: Double, c: Double, s: Double): Double {
        val uy = y - fh / 2.0
        var lo = (-fw / 2.0 - s * uy) / c
        if (s > 1e-15) lo = max(lo, (c * uy - fh / 2.0) / s) else if (s < -1e-15) lo = max(lo, (c * uy + fh / 2.0) / s)
        return fw / 2.0 + lo
    }

    private fun yHi(x: Double, fw: Double, fh: Double, c: Double, s: Double): Double {
        val ux = x - fw / 2.0
        var hi = (fh / 2.0 + s * ux) / c
        if (s > 1e-15) hi = min(hi, (fw / 2.0 - c * ux) / s) else if (s < -1e-15) hi = min(hi, (-fw / 2.0 - c * ux) / s)
        return fh / 2.0 + hi
    }

    private fun yLo(x: Double, fw: Double, fh: Double, c: Double, s: Double): Double {
        val ux = x - fw / 2.0
        var lo = (-fh / 2.0 + s * ux) / c
        if (s > 1e-15) lo = max(lo, (-fw / 2.0 - c * ux) / s) else if (s < -1e-15) lo = max(lo, (fw / 2.0 - c * ux) / s)
        return fh / 2.0 + lo
    }

    private const val P_TOL = 1e-9

    private fun inP(
        x: Double, y: Double, xlo: Double, xhi: Double, ylo: Double, yhi: Double,
        c: Double, s: Double, ox: Double, oy: Double, w2: Double, h2: Double,
    ): Boolean {
        if (x < xlo - P_TOL || x > xhi + P_TOL || y < ylo - P_TOL || y > yhi + P_TOL) return false
        val ux = x - ox
        val uy = y - oy
        return abs(c * ux + s * uy) <= w2 + P_TOL && abs(-s * ux + c * uy) <= h2 + P_TOL
    }

    // P's eight edge lines a x + b y = d, unit normals: x = xlo, x = xhi, y = ylo, y = yhi, then R's four sides.
    private fun lineA(i: Int, c: Double, s: Double): Double = when (i) {
        0, 1 -> 1.0
        2, 3 -> 0.0
        4, 5 -> c
        else -> -s
    }

    private fun lineB(i: Int, c: Double, s: Double): Double = when (i) {
        0, 1 -> 0.0
        2, 3 -> 1.0
        4, 5 -> s
        else -> c
    }

    private fun lineD(i: Int, xlo: Double, xhi: Double, ylo: Double, yhi: Double, w2: Double, h2: Double, kx: Double, ky: Double): Double =
        when (i) {
            0 -> xlo
            1 -> xhi
            2 -> ylo
            3 -> yhi
            4 -> kx + w2
            5 -> kx - w2
            6 -> ky + h2
            else -> ky - h2
        }
}
