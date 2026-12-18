package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.max
import kotlin.math.min

/**
 * The viewport's maths, pure. Content px are the content's own pixels; screen px are the viewport's, origin at its top start.
 * Zoom is relative to fit (1 = the whole content inside the viewport minus [marginPx] on each side, centred). The view is
 * described by the zoom and the content point shown at the viewport's centre.
 */
object ViewportMath {

    /** The scale at zoom 1. 1 when either size is empty. */
    fun fitScale(content: IntSize, viewport: IntSize, marginPx: Float): Double {
        if (content.isEmpty || viewport.isEmpty) return 1.0
        val aw = max(1.0, viewport.width - 2.0 * marginPx)
        val ah = max(1.0, viewport.height - 2.0 * marginPx)
        return min(aw / content.width, ah / content.height)
    }

    fun contentCentre(content: IntSize): Vec2 = Vec2(content.width / 2.0, content.height / 2.0)

    fun fit(content: IntSize, viewport: IntSize, marginPx: Float): Affine =
        matrix(content, viewport, marginPx, 1f, contentCentre(content))

    /** content px -> viewport px for zoom and centre (content px at the viewport's centre), unclamped. */
    fun matrix(content: IntSize, viewport: IntSize, marginPx: Float, zoom: Float, centre: Vec2): Affine {
        val s = fitScale(content, viewport, marginPx) * zoom
        return Affine(s, 0.0, viewport.width / 2.0 - centre.x * s, 0.0, s, viewport.height / 2.0 - centre.y * s)
    }

    /**
     * The nearest allowed centre: on an axis where the content (at this zoom) fits inside the viewport minus the margins it is
     * centred; on one where it is larger, at most marginPx of backdrop shows beyond either content edge.
     */
    fun clampCentre(content: IntSize, viewport: IntSize, marginPx: Float, zoom: Float, centre: Vec2): Vec2 {
        if (content.isEmpty || viewport.isEmpty) return contentCentre(content)
        val s = fitScale(content, viewport, marginPx) * zoom
        fun axis(c: Double, contentLen: Int, viewLen: Int): Double {
            val shown = contentLen * s
            if (shown <= viewLen - 2.0 * marginPx + 1e-6) return contentLen / 2.0
            val half = (viewLen / 2.0 - marginPx) / s
            return c.coerceIn(half, contentLen - half)
        }
        return Vec2(axis(centre.x, content.width, viewport.width), axis(centre.y, content.height, viewport.height))
    }

    /**
     * Zoom by factor about a screen point: the new zoom is clamped to 1..maxZoom (so no overshoot is carried to the next call),
     * the content point under focusScreen stays under it as far as the clamp of the centre allows. Returns (zoom, centre).
     */
    fun zoomAbout(
        zoom: Float, centre: Vec2, factor: Float, focusScreen: Vec2, content: IntSize, viewport: IntSize,
        marginPx: Float, maxZoom: Float,
    ): Pair<Float, Vec2> {
        val newZoom = (zoom * factor).coerceIn(1f, max(1f, maxZoom))
        val s0 = fitScale(content, viewport, marginPx)
        val s = s0 * zoom
        val s2 = s0 * newZoom
        val half = Vec2(viewport.width / 2.0, viewport.height / 2.0)
        val off = focusScreen - half
        val under = centre + off * (1.0 / s)
        val c2 = under - off * (1.0 / s2)
        return newZoom to clampCentre(content, viewport, marginPx, newZoom, c2)
    }

    /** Move the view by a screen delta (the content follows the finger); clamped. */
    fun panBy(zoom: Float, centre: Vec2, dx: Float, dy: Float, content: IntSize, viewport: IntSize, marginPx: Float): Vec2 {
        val s = fitScale(content, viewport, marginPx) * zoom
        return clampCentre(content, viewport, marginPx, zoom, Vec2(centre.x - dx / s, centre.y - dy / s))
    }
}
