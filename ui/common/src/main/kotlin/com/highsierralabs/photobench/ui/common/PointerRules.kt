package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.abs

/**
 * The viewport half of the one pointer rule (plans/T13-ui-common.md §2), as a pure state machine. The Compose adapter
 * ([ZoomableViewport]) feeds it every change after the overlay has seen it, with whether the overlay consumed it.
 *
 * - Two or more fingers, at any moment: zoom about their centre and pan with it, whatever the overlay consumed.
 * - One finger the overlay consumed (on its down, or later before slop): ignored.
 * - One unconsumed finger past slop: pan, only when zoomed; at fit nothing moves for the rest of that gesture.
 * - Fingers left after a pinch: nothing until every finger is up (a second finger landing again pinches again).
 *
 * Not thread-safe; one instance per viewport, main thread.
 */
class ViewportGestureRules(private val touchSlopPx: Float) {
    sealed interface Action {
        data class Pan(val dx: Float, val dy: Float) : Action
        data class Zoom(val factor: Float, val focus: Vec2) : Action

        /**
         * One pinch step ([moveAll] only): the content point under [from] (the fingers' last centroid) goes to [to] (their
         * new one), the scale multiplied by [factor] (new mean span over the last).
         */
        data class Pinch(val from: Vec2, val to: Vec2, val factor: Double) : Action
    }

    private enum class Mode { IDLE, PENDING, PAN, NO_PAN, CLAIMED, PINCH, LOCKED }

    private val pointers = LinkedHashMap<Long, Vec2>()
    private var mode = Mode.IDLE
    private var start = Vec2.ZERO
    private var lastCentroid = Vec2.ZERO
    private var lastSpan = 0.0

    /** Pointers down now. */
    val pointerCount: Int get() = pointers.size

    fun down(id: Long, at: Vec2, consumed: Boolean): List<Action> {
        pointers[id] = at
        if (pointers.size == 1) {
            mode = if (consumed) Mode.CLAIMED else Mode.PENDING
            start = at
        } else {
            mode = Mode.PINCH
            rebase()
        }
        return emptyList()
    }

    fun move(id: Long, at: Vec2, consumed: Boolean, zoomed: Boolean): List<Action> {
        val old = pointers[id] ?: return emptyList()
        pointers[id] = at
        return when (mode) {
            Mode.PENDING -> when {
                consumed -> { mode = Mode.CLAIMED; emptyList() }
                (at - start).length > touchSlopPx -> if (zoomed) {
                    mode = Mode.PAN
                    // The whole move since the down, so the content point under the finger stays under it.
                    listOf(Action.Pan((at.x - start.x).toFloat(), (at.y - start.y).toFloat()))
                } else {
                    mode = Mode.NO_PAN
                    emptyList()
                }
                else -> emptyList()
            }
            Mode.PAN -> if (consumed) emptyList() else listOf(Action.Pan((at.x - old.x).toFloat(), (at.y - old.y).toFloat()))
            Mode.PINCH -> pinchStep()
            Mode.IDLE, Mode.NO_PAN, Mode.CLAIMED, Mode.LOCKED -> emptyList()
        }
    }

    /**
     * Every pointer that moved in one event, together. In a pinch: all positions first, then one [Action.Pinch] from the
     * centroid and span before the event to those after it (a caller applying it once clamps once; per-finger steps with
     * clamps between moved the focal point and the zoom, review finding 7). Otherwise each as [move], in order.
     */
    fun moveAll(moved: List<Pair<Long, Vec2>>, consumed: Boolean, zoomed: Boolean): List<Action> {
        if (mode != Mode.PINCH) return moved.flatMap { (id, at) -> move(id, at, consumed, zoomed) }
        var any = false
        for ((id, at) in moved) if (pointers.containsKey(id)) { pointers[id] = at; any = true }
        if (!any) return emptyList()
        val c = centroid()
        val s = span(c)
        val from = lastCentroid
        val f = if (lastSpan > 1e-3 && s > 1e-3) s / lastSpan else 1.0
        lastCentroid = c
        lastSpan = s
        if (c == from && abs(f - 1.0) <= 1e-6) return emptyList()
        return listOf(Action.Pinch(from, c, if (abs(f - 1.0) <= 1e-6) 1.0 else f))
    }

    fun up(id: Long): List<Action> {
        if (pointers.remove(id) == null) return emptyList()
        when {
            pointers.isEmpty() -> mode = Mode.IDLE
            mode == Mode.PINCH && pointers.size == 1 -> mode = Mode.LOCKED
            mode == Mode.PINCH -> rebase()
        }
        return emptyList()
    }

    fun cancelAll() {
        pointers.clear()
        mode = Mode.IDLE
    }

    private fun centroid(): Vec2 {
        var x = 0.0; var y = 0.0
        for (p in pointers.values) { x += p.x; y += p.y }
        return Vec2(x / pointers.size, y / pointers.size)
    }

    private fun span(c: Vec2): Double {
        var s = 0.0
        for (p in pointers.values) s += (p - c).length
        return s / pointers.size
    }

    private fun rebase() {
        lastCentroid = centroid()
        lastSpan = span(lastCentroid)
    }

    private fun pinchStep(): List<Action> {
        val c = centroid()
        val s = span(c)
        val out = ArrayList<Action>(2)
        val dx = c.x - lastCentroid.x
        val dy = c.y - lastCentroid.y
        if (dx != 0.0 || dy != 0.0) out += Action.Pan(dx.toFloat(), dy.toFloat())
        if (lastSpan > 1e-3 && s > 1e-3) {
            val f = s / lastSpan
            if (abs(f - 1.0) > 1e-6) out += Action.Zoom(f.toFloat(), c)
        }
        lastCentroid = c
        lastSpan = s
        return out
    }
}

/**
 * The overlay half of the one pointer rule, for one pointer (the primary: the first finger of a gesture).
 *
 * Every claimed down ends in exactly one of [Event.Tap], [Event.End] or [Event.Cancel]; an unclaimed one in a Tap or
 * nothing. A [Event.Start] is always followed by End or Cancel before the next Start.
 *
 * - Claimed: the drag starts after touch slop with Start(down position) and a first Drag; with startImmediately, Start comes
 *   at the down and every move is a Drag.
 * - A release before slop is a Tap at the release position, claimed or not; a claimed tap gets no End (with
 *   startImmediately, whose Start was already sent, it gets Cancel then Tap).
 * - A release of a started drag ends it where the finger lifted: a last Drag at the release position (with the release's
 *   historical points) when it differs from the last position delivered, then End. Android resamples moves to the frame
 *   time, so the last move can overshoot a fast lift by a few px; the release itself carries the real position.
 * - A second pointer before release: Cancel (when claimed) and [consuming] turns false; nothing more until every finger
 *   is up.
 *
 * Not thread-safe; main thread.
 */
class ToolPointerRules(private val touchSlopPx: Float, private val startImmediately: Boolean) {
    sealed interface Event {
        data class Start(val at: Vec2) : Event
        data class Drag(val at: Vec2, val historical: List<Vec2>) : Event
        data object End : Event
        data class Tap(val at: Vec2) : Event
        data object Cancel : Event
    }

    private enum class Mode { IDLE, CLAIMED_PENDING, DRAGGING, UNCLAIMED_PENDING, WAIT_ALL_UP }

    private val down = LinkedHashSet<Long>()
    private var mode = Mode.IDLE
    private var primary = -1L
    private var start = Vec2.ZERO
    private var pastSlop = false
    /** The last position delivered for the drag (Start's with startImmediately, then each Drag's). */
    private var last = Vec2.ZERO

    /** True while the primary pointer is claimed and no second pointer has come: the adapter consumes its changes. */
    val consuming: Boolean get() = mode == Mode.CLAIMED_PENDING || mode == Mode.DRAGGING

    /** No pointer down: the next down is a new gesture's first and is asked for a claim. */
    val isIdle: Boolean get() = mode == Mode.IDLE

    fun down(id: Long, at: Vec2, claimed: Boolean): List<Event> {
        down += id
        if (mode == Mode.IDLE) {
            primary = id
            start = at
            last = at
            pastSlop = false
            return when {
                claimed && startImmediately -> { mode = Mode.DRAGGING; listOf(Event.Start(at)) }
                claimed -> { mode = Mode.CLAIMED_PENDING; emptyList() }
                else -> { mode = Mode.UNCLAIMED_PENDING; emptyList() }
            }
        }
        return when (mode) {
            Mode.CLAIMED_PENDING, Mode.DRAGGING -> { mode = Mode.WAIT_ALL_UP; listOf(Event.Cancel) }
            Mode.UNCLAIMED_PENDING -> { mode = Mode.WAIT_ALL_UP; emptyList() }
            else -> emptyList()
        }
    }

    fun move(id: Long, at: Vec2, historical: List<Vec2>): List<Event> {
        if (id != primary || id !in down) return emptyList()
        val beyond = (at - start).length > touchSlopPx
        return when (mode) {
            Mode.CLAIMED_PENDING -> if (beyond) {
                mode = Mode.DRAGGING
                pastSlop = true
                last = at
                listOf(Event.Start(start), Event.Drag(at, historical))
            } else {
                emptyList()
            }
            Mode.DRAGGING -> {
                if (beyond) pastSlop = true
                last = at
                listOf(Event.Drag(at, historical))
            }
            Mode.UNCLAIMED_PENDING -> { if (beyond) mode = Mode.WAIT_ALL_UP; emptyList() }
            else -> emptyList()
        }
    }

    /** [historical]: the release's own historical positions (passed on with the last Drag, if one is sent). */
    fun up(id: Long, at: Vec2, historical: List<Vec2> = emptyList()): List<Event> {
        if (!down.remove(id)) return emptyList()
        val out: List<Event> = if (id != primary) {
            emptyList()
        } else {
            when (mode) {
                Mode.CLAIMED_PENDING, Mode.UNCLAIMED_PENDING -> listOf(Event.Tap(at))
                Mode.DRAGGING -> when {
                    !pastSlop -> listOf(Event.Cancel, Event.Tap(at))
                    at != last -> { last = at; listOf(Event.Drag(at, historical), Event.End) }
                    else -> listOf(Event.End)
                }
                else -> emptyList()
            }
        }
        if (down.isEmpty()) {
            mode = Mode.IDLE
            primary = -1L
        } else {
            mode = Mode.WAIT_ALL_UP
        }
        return out
    }

    /** The system took the pointers (or the detector stopped): Cancel when a claim was live; back to idle. */
    fun systemCancel(): List<Event> {
        val out = if (consuming) listOf<Event>(Event.Cancel) else emptyList()
        down.clear()
        mode = Mode.IDLE
        primary = -1L
        return out
    }
}
