package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * One view of the Preview page (ED-10): [scale] screen px per content unit (content = the document's OUTPUT frame, output
 * px) and [centre], the content point shown at the viewport's centre.
 */
data class ZoomView(val scale: Double, val centre: Vec2)

/**
 * The Preview page's zoom maths (ED-10, `architecture.md` §12.1), pure and immutable: one instance per content and
 * viewport size (a rotation makes a new one, and the page goes back to [fit]).
 *
 * - **Fit**: the whole content inside the viewport, centred, no margin.
 * - **The limit**: [maxActual] screen px per pixel of the saved picture, [actualScale] being screen px per content unit at
 *   100% (1 when the saved picture is the output itself; below 1 for a capped join, whose saved pixels are fewer). When fit
 *   is already beyond it, the maximum is fit.
 * - **Pan** is clamped so the picture cannot leave the screen: on an axis where it is no larger than the viewport it is
 *   centred, otherwise no backdrop shows beyond either edge.
 * - **Pinch** keeps the content point under the focus under it (as far as the clamp allows).
 * - **Double-tap**: from any zoom above fit back to fit; at fit to 100% at the tapped point (that point kept under the
 *   finger), or to the maximum when fit is already 100% or more.
 */
class PreviewZoom(
    val content: IntSize,
    val viewport: IntSize,
    val actualScale: Double = 1.0,
    val maxActual: Double = PreviewDefaults.MAX_ACTUAL,
    /** The saved picture's px per content unit across (the export caps each axis by its own factor). */
    val actualX: Double = actualScale,
    /** The same up and down. */
    val actualY: Double = actualScale,
) {
    init {
        require(actualScale.isFinite() && actualScale > 0.0) { "actualScale must be finite and > 0, got $actualScale" }
        require(actualX.isFinite() && actualX > 0.0 && actualY.isFinite() && actualY > 0.0) { "actualX and actualY must be finite and > 0" }
        require(maxActual.isFinite() && maxActual > 0.0) { "maxActual must be finite and > 0, got $maxActual" }
    }

    private val empty = content.isEmpty || viewport.isEmpty

    /** Screen px per content unit at fit; 1 when either size is empty. */
    val fitScale: Double = if (empty) 1.0 else min(viewport.width.toDouble() / content.width, viewport.height.toDouble() / content.height)

    /** max(fitScale, maxActual * actualScale). */
    val maxScale: Double = max(fitScale, maxActual * actualScale)

    private val half = Vec2(viewport.width / 2.0, viewport.height / 2.0)
    private val contentCentre = Vec2(content.width / 2.0, content.height / 2.0)

    fun fit(): ZoomView = ZoomView(fitScale, contentCentre)

    /** Within a relative 1e-6 of fit. */
    fun isFit(v: ZoomView): Boolean = v.scale <= fitScale * (1.0 + 1e-6)

    /** Past the saved picture's own resolution (drawn unfiltered there). */
    fun isPastActual(v: ZoomView): Boolean = v.scale > actualScale * (1.0 + 1e-6)

    /** The nearest allowed view: scale in fitScale..maxScale, the centre clamped as the class says. */
    fun clamp(v: ZoomView): ZoomView {
        if (empty) return fit()
        val s = if (v.scale.isFinite()) v.scale.coerceIn(fitScale, maxScale) else fitScale
        fun axis(c: Double, len: Int, view: Int): Double {
            if (len * s <= view + 1e-6) return len / 2.0
            val h = view / 2.0 / s
            return (if (c.isFinite()) c else len / 2.0).coerceIn(h, len - h)
        }
        return ZoomView(s, Vec2(axis(v.centre.x, content.width, viewport.width), axis(v.centre.y, content.height, viewport.height)))
    }

    /** Scale by factor about a screen point; clamped (no overshoot carried to the next call). */
    fun zoomAbout(v: ZoomView, factor: Double, focus: Vec2): ZoomView {
        if (empty || !(factor > 0.0) || !factor.isFinite()) return clamp(v)
        val s2 = (v.scale * factor).coerceIn(fitScale, maxScale)
        return zoomTo(v, s2, focus)
    }

    /** The content follows a screen delta (the finger); clamped. */
    fun panBy(v: ZoomView, dx: Double, dy: Double): ZoomView =
        clamp(ZoomView(v.scale, Vec2(v.centre.x - dx / v.scale, v.centre.y - dy / v.scale)))

    /** Above fit: fit. At fit: 100% at the tapped point, or the maximum when fit is already 100% or more. */
    fun doubleTap(v: ZoomView, at: Vec2): ZoomView {
        if (empty) return fit()
        if (!isFit(v)) return fit()
        val target = if (actualScale > fitScale * (1.0 + 1e-3)) min(actualScale, maxScale) else maxScale
        if (target <= fitScale * (1.0 + 1e-6)) return fit()
        return zoomTo(v, target, at)
    }

    /**
     * At the end of a gesture that pinched (every finger up): a scale within [SNAP] (relative) of fit, of the maximum or of
     * 100% becomes exactly that, about the viewport's centre, fit first (review finding 8: an exact fit near 100% stays fit).
     * Touch resampling can overshoot the last move of a pinch, so a pinch held at the limit otherwise ends a little below it
     * (3.98x seen on the emulator), and the pixels are no longer even squares. [PreviewGesture] never calls it after a tap.
     */
    fun snap(v: ZoomView): ZoomView {
        if (empty) return fit()
        for (target in listOf(fitScale, maxScale, actualScale)) {
            if (target < fitScale || target > maxScale) continue
            if (abs(v.scale / target - 1.0) < SNAP) return if (v.scale == target) v else zoomTo(v, target, half)
        }
        return v
    }

    /**
     * One pinch step (review finding 7): the content point under [from] goes to [to], the scale times [factor]; clamped
     * once. A pure translation (factor 1) keeps the zoom; a symmetric spread keeps the point between the fingers.
     */
    fun pinch(v: ZoomView, from: Vec2, to: Vec2, factor: Double): ZoomView {
        if (empty) return fit()
        val s2 = if (factor > 0.0 && factor.isFinite()) (v.scale * factor).coerceIn(fitScale, maxScale) else v.scale
        val under = screenToContent(v, from)
        return clamp(ZoomView(s2, under - (to - half) * (1.0 / s2)))
    }

    /** content units -> screen px. */
    fun contentToScreen(v: ZoomView): Affine =
        Affine(v.scale, 0.0, half.x - v.centre.x * v.scale, 0.0, v.scale, half.y - v.centre.y * v.scale)

    /** screen px -> content units. */
    fun screenToContent(v: ZoomView, p: Vec2): Vec2 = v.centre + (p - half) * (1.0 / v.scale)

    /**
     * What the region renderer is asked for at this view: the visible part of the content, snapped outward to the saved
     * picture's pixel grid on each axis (multiples of 1 / actualX content units across and 1 / actualY up and down, as the
     * export caps each axis by its own factor, review finding 4), and the scale min(v.scale, actualScale) (capped at the
     * saved picture's own resolution). Null when nothing of the content is visible or a size is empty.
     */
    fun regionFor(v: ZoomView): Pair<RectD, Double>? {
        if (empty) return null
        val a = screenToContent(v, Vec2.ZERO)
        val b = screenToContent(v, Vec2(viewport.width.toDouble(), viewport.height.toDouble()))
        val gx = 1.0 / actualX
        val gy = 1.0 / actualY
        fun lo(x: Double, g: Double) = floor(x / g + 1e-9) * g
        fun hi(x: Double, g: Double) = ceil(x / g - 1e-9) * g
        val left = max(0.0, lo(a.x, gx))
        val top = max(0.0, lo(a.y, gy))
        val right = min(content.width.toDouble(), hi(b.x, gx))
        val bottom = min(content.height.toDouble(), hi(b.y, gy))
        if (right <= left || bottom <= top) return null
        return RectD(left, top, right, bottom) to min(v.scale, actualScale)
    }

    private fun zoomTo(v: ZoomView, s2: Double, focus: Vec2): ZoomView {
        val off = focus - half
        val under = v.centre + off * (1.0 / v.scale)
        return clamp(ZoomView(s2, under - off * (1.0 / s2)))
    }

    companion object {
        /** [snap]'s reach: 2%. */
        const val SNAP: Double = 0.02

        /**
         * The zoom for a picture whose output is [content] and whose saved picture is [saved] (from `imaging.plan(doc)`;
         * null or empty: the output itself): [actualX] and [actualY] each axis's saved px per output px, capped at 1, and
         * [actualScale] (100%, the 4x limit) the smaller of the two.
         */
        fun forSaved(content: IntSize, viewport: IntSize, saved: IntSize?): PreviewZoom {
            if (content.isEmpty || saved == null || saved.isEmpty) return PreviewZoom(content, viewport)
            val ax = (saved.width.toDouble() / content.width).coerceIn(1e-6, 1.0)
            val ay = (saved.height.toDouble() / content.height).coerceIn(1e-6, 1.0)
            val a = min(ax, ay)
            return PreviewZoom(content, viewport, a, actualX = ax, actualY = ay)
        }
    }
}

/**
 * Double-tap detection for the Preview page, pure (times in ms). A tap is a gesture of one pointer that never moved more
 * than [slopPx] from its down; two taps make a double tap when the second goes down within [timeoutMs] of the first's
 * release and within [doubleTapSlopPx] of it. A second pointer, a drag or [reset] (a system cancel) forget the first tap.
 * Not thread-safe; main thread.
 */
class DoubleTapRule(private val slopPx: Double, private val doubleTapSlopPx: Double, private val timeoutMs: Long) {
    private var pointers = 0
    private var downId = -1L
    private var downAt = Vec2.ZERO
    private var downTime = 0L
    private var isTap = false
    private var lastTapAt: Vec2? = null
    private var lastTapUp = 0L

    fun down(id: Long, at: Vec2, timeMs: Long) {
        pointers++
        if (pointers == 1) {
            downId = id
            downAt = at
            downTime = timeMs
            isTap = true
            val prev = lastTapAt
            if (prev != null && (timeMs - lastTapUp > timeoutMs || (at - prev).length > doubleTapSlopPx)) lastTapAt = null
        } else {
            isTap = false
            lastTapAt = null
        }
    }

    fun move(id: Long, at: Vec2) {
        if (id == downId && isTap && (at - downAt).length > slopPx) {
            isTap = false
            lastTapAt = null
        }
    }

    /** The double tap's position (the first tap's), or null. */
    fun up(id: Long, at: Vec2, timeMs: Long): Vec2? {
        if (pointers > 0) pointers--
        if (id != downId) return null
        if (isTap && (at - downAt).length > slopPx) isTap = false
        val result: Vec2?
        if (!isTap) {
            lastTapAt = null
            result = null
        } else {
            val prev = lastTapAt
            if (prev != null) {
                lastTapAt = null
                result = prev
            } else {
                lastTapAt = downAt
                lastTapUp = timeMs
                result = null
            }
        }
        downId = -1L
        isTap = false
        return result
    }

    fun reset() {
        pointers = 0
        downId = -1L
        isTap = false
        lastTapAt = null
    }
}

/** The Preview page's starting values (ED-10, `architecture.md` §12.1). */
object PreviewDefaults {
    /** The view must stay unchanged this long before the region renderer is asked for it. */
    const val SETTLE_MS: Long = 120

    /** Screen px per pixel of the saved picture at the largest zoom. */
    const val MAX_ACTUAL: Double = 4.0
}
