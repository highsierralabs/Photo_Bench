package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the resize tool asks for (ED-1). */
sealed interface ResizeRequest {
    /** Aspect locked: the height follows. */
    data class ByWidth(val width: Int) : ResizeRequest

    /** Aspect locked: the width follows. */
    data class ByHeight(val height: Int) : ResizeRequest

    /** Aspect unlocked. */
    data class Exact(val width: Int, val height: Int) : ResizeRequest

    /** Both sides by the same factor. Non-finite or <= 0 counts as 100; above 1000 as 1000. */
    data class ByPercent(val percent: Double) : ResizeRequest
}

/**
 * The output dimensions and the scales that give them: `EditDoc.outputPixelSize(base, scaleX, scaleY)` equals
 * `IntSize(width, height)` exactly. [capped]: the pixel cap or the longest side reduced the request, whose dimensions
 * [requestedWidth] and [requestedHeight] keep. With the aspect locked (ByWidth, ByHeight, ByPercent) scaleX == scaleY.
 */
data class ResizeResult(
    val width: Int,
    val height: Int,
    val scaleX: Double,
    val scaleY: Double,
    val requestedWidth: Int,
    val requestedHeight: Int,
    val capped: Boolean,
)

/** Resize arithmetic. Pure and total; base sides under 1 count as 1, requested sides under 1 become 1. */
object Resize {

    /**
     * [base] = the picture's size before scaling (`Geometry.outputSize(sourceSize)`). Locked requests derive the other
     * side through the model's own formula (`max(1, round(side * scale))`, half up), so what is shown is what is saved.
     * Over the cap: `Limits.capToPixels`, then for a locked request the dependent side is derived again from the master
     * side (the longer one for a percentage), stepping the master down by one until the result is under the cap.
     */
    fun compute(base: IntSize, request: ResizeRequest, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): ResizeResult {
        val bw = max(1, base.width)
        val bh = max(1, base.height)
        val cp = max(1L, cap)
        val ms = max(1, maxSide)
        return when (request) {
            is ResizeRequest.ByWidth -> {
                val w = max(1, request.width)
                val sc = w / bw.toDouble()
                val h = derive(bh, sc)
                if (ok(w, h, cp, ms)) ResizeResult(w, h, sc, sc, w, h, false) else cappedLocked(bw, bh, w, h, true, cp, ms)
            }
            is ResizeRequest.ByHeight -> {
                val h = max(1, request.height)
                val sc = h / bh.toDouble()
                val w = derive(bw, sc)
                if (ok(w, h, cp, ms)) ResizeResult(w, h, sc, sc, w, h, false) else cappedLocked(bw, bh, w, h, false, cp, ms)
            }
            is ResizeRequest.Exact -> {
                val w = max(1, request.width)
                val h = max(1, request.height)
                if (ok(w, h, cp, ms)) {
                    ResizeResult(w, h, w / bw.toDouble(), h / bh.toDouble(), w, h, false)
                } else {
                    val c = Limits.capToPixels(IntSize(w, h), cp, ms)
                    ResizeResult(c.width, c.height, c.width / bw.toDouble(), c.height / bh.toDouble(), w, h, true)
                }
            }
            is ResizeRequest.ByPercent -> {
                val p = request.percent.let { if (!it.isFinite() || it <= 0.0) 100.0 else min(it, 1000.0) }
                val sc = p / 100.0
                val w = derive(bw, sc)
                val h = derive(bh, sc)
                if (ok(w, h, cp, ms)) ResizeResult(w, h, sc, sc, w, h, false) else cappedLocked(bw, bh, w, h, bw >= bh, cp, ms)
            }
        }
    }

    /**
     * The largest width a ByWidth request may ask without being capped, and the largest height a ByHeight request may
     * (each with the other side derived at base's aspect), for T05's "Enter a width from 1 to M". At least 1 each.
     */
    fun maxAtAspect(base: IntSize, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): IntSize {
        val bw = max(1, base.width)
        val bh = max(1, base.height)
        val cp = max(1L, cap)
        val ms = max(1, maxSide)
        val k = min(sqrt(cp.toDouble() / (bw.toDouble() * bh.toDouble())), min(ms / bw.toDouble(), ms / bh.toDouble()))
        var w = estimate(bw, k, ms)
        while (w > 1 && !ok(w, derive(bh, w / bw.toDouble()), cp, ms)) w--
        while (w < ms && ok(w + 1, derive(bh, (w + 1) / bw.toDouble()), cp, ms)) w++
        var h = estimate(bh, k, ms)
        while (h > 1 && !ok(derive(bw, h / bh.toDouble()), h, cp, ms)) h--
        while (h < ms && ok(derive(bw, (h + 1) / bh.toDouble()), h + 1, cp, ms)) h++
        return IntSize(w, h)
    }

    /** The model's formula, EditDoc.outputPixelSize: max(1, round(side * scale)). */
    private fun derive(side: Int, scale: Double): Int = max(1, (side * scale).roundToInt())

    private fun ok(w: Int, h: Int, cap: Long, maxSide: Int): Boolean =
        w <= maxSide && h <= maxSide && w.toLong() * h.toLong() <= cap

    private fun estimate(side: Int, k: Double, maxSide: Int): Int {
        val v = floor(side * k)
        return if (!(v >= 1.0)) 1 else if (v >= maxSide) maxSide else v.toInt()
    }

    private fun cappedLocked(bw: Int, bh: Int, w: Int, h: Int, byWidth: Boolean, cap: Long, maxSide: Int): ResizeResult {
        val c = Limits.capToPixels(IntSize(w, h), cap, maxSide)
        if (byWidth) {
            var mw = c.width
            while (mw >= 1) {
                val sc = mw / bw.toDouble()
                val hh = derive(bh, sc)
                if (ok(mw, hh, cap, maxSide)) return ResizeResult(mw, hh, sc, sc, w, h, true)
                mw--
            }
        } else {
            var mh = c.height
            while (mh >= 1) {
                val sc = mh / bh.toDouble()
                val ww = derive(bw, sc)
                if (ok(ww, mh, cap, maxSide)) return ResizeResult(ww, mh, sc, sc, w, h, true)
                mh--
            }
        }
        // No locked size fits (an extreme aspect against the longest side): the capped size, unlocked.
        return ResizeResult(c.width, c.height, c.width / bw.toDouble(), c.height / bh.toDouble(), w, h, true)
    }
}
