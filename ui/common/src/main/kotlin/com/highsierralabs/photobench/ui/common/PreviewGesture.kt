package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Vec2

/**
 * The Preview page's gestures (ED-10), pure: one pointer event at a time in, the new view out. Pinch about the fingers and
 * pan with them, one transform per event from the fingers' centroid and span ([ViewportGestureRules.moveAll],
 * [PreviewZoom.pinch]); one finger pans when zoomed in; a double-tap goes to 100% at that point and back to fit
 * ([PreviewZoom.doubleTap]); at the end of a gesture that pinched, [PreviewZoom.snap]. A tap or a double-tap is never
 * snapped. Not thread-safe; main thread.
 */
class PreviewGesture(
    private val zoom: PreviewZoom,
    touchSlopPx: Float,
    doubleTapSlopPx: Double,
    doubleTapTimeoutMs: Long,
) {
    enum class Kind { DOWN, MOVE, UP, CANCEL }

    /** One pointer's change in an event: [CANCEL] is a release the system made (a synthetic cancel). */
    data class Change(val id: Long, val at: Vec2, val timeMs: Long, val kind: Kind)

    private val rules = ViewportGestureRules(touchSlopPx)
    private val taps = DoubleTapRule(touchSlopPx.toDouble(), doubleTapSlopPx, doubleTapTimeoutMs)
    private var pinched = false

    /** The view after one pointer event's [changes]. */
    fun onEvent(view: ZoomView, changes: List<Change>): ZoomView {
        var v = view
        if (changes.any { it.kind == Kind.CANCEL }) {
            reset()
            return v
        }
        // Every finger's move in this event first, as one step (the clamps then apply once).
        val moves = changes.filter { it.kind == Kind.MOVE }
        if (moves.isNotEmpty()) {
            for (c in moves) taps.move(c.id, c.at)
            v = apply(v, rules.moveAll(moves.map { it.id to it.at }, false, !zoom.isFit(v)))
        }
        for (c in changes) when (c.kind) {
            Kind.DOWN -> {
                taps.down(c.id, c.at, c.timeMs)
                v = apply(v, rules.down(c.id, c.at, false))
            }
            Kind.UP -> {
                taps.up(c.id, c.at, c.timeMs)?.let { p -> v = zoom.doubleTap(v, p) }
                v = apply(v, rules.up(c.id))
                if (rules.pointerCount == 0) {
                    if (pinched) v = zoom.snap(v)
                    pinched = false
                }
            }
            Kind.MOVE, Kind.CANCEL -> Unit
        }
        return v
    }

    /** A system cancel, or the detector stopping. */
    fun reset() {
        rules.cancelAll()
        taps.reset()
        pinched = false
    }

    private fun apply(view: ZoomView, actions: List<ViewportGestureRules.Action>): ZoomView {
        var v = view
        for (a in actions) when (a) {
            is ViewportGestureRules.Action.Pan -> v = zoom.panBy(v, a.dx.toDouble(), a.dy.toDouble())
            is ViewportGestureRules.Action.Zoom -> { v = zoom.zoomAbout(v, a.factor.toDouble(), a.focus); pinched = true }
            is ViewportGestureRules.Action.Pinch -> { v = zoom.pinch(v, a.from, a.to, a.factor); pinched = true }
        }
        return v
    }
}
