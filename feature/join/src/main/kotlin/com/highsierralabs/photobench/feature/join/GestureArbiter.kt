package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.model.Vec2

/** What a finger landed on, as the screen's hit test says (plan §5 M1). */
internal sealed interface Hit {
    /** A seam handle or a cell-crop handle: wins inside its touch target. */
    data class Handle(val handle: JoinHandle) : Hit

    /** A cell (not a handle). fillDrag: the selected cell of a fill grid, whose picture slides under a drag. */
    data class Cell(val index: Int, val fillDrag: Boolean) : Hit

    /** Background, gap, border, an empty slot or outside the canvas. */
    data object Background : Hit
}

internal enum class GestureKind { HANDLE, REORDER, FILL }

internal sealed interface ArbiterEvent {
    /** A claimed one-finger gesture begins. at: the down position (HANDLE, FILL) or where the finger is at the long press (REORDER). */
    data class Start(val kind: GestureKind, val hit: Hit, val at: Vec2) : ArbiterEvent

    data class Drag(val at: Vec2) : ArbiterEvent

    /** The finger lifted: commit. */
    data class End(val at: Vec2) : ArbiterEvent

    /** A second finger, or the system took the pointer: revert to the value at the start. */
    data object Cancel : ArbiterEvent

    /** Up before slop and before the long press. */
    data class Tap(val at: Vec2) : ArbiterEvent

    /** A one-finger move past slop that this screen left to the viewport (it pans when zoomed). onCell: it began on a cell. */
    data class Pan(val onCell: Boolean) : ArbiterEvent
}

/**
 * The one-surface gesture rule of plan §5 M1, pure (no Compose): one finger on a handle drags it after slop; held still for
 * the long-press timeout on a cell it lifts the cell (reorder); moved past slop before the timeout inside the selected fill
 * cell it slides the picture, anywhere else it is the viewport's (pan); up before slop and timeout it is a tap. A second
 * finger at any moment cancels whatever one-finger gesture there is and nothing more happens until every finger is up (the
 * viewport pinches meanwhile). Every Start is followed by exactly one End or Cancel.
 *
 * [consuming] says whether the adapter must consume the primary pointer's changes now (so the viewport leaves it alone). Times
 * are milliseconds on one clock (the pointer events' uptime). Not thread-safe; main thread.
 */
internal class GestureArbiter(
    private val touchSlopPx: Float,
    private val longPressMs: Long,
    private val hitTest: (Vec2) -> Hit,
) {
    private enum class Mode { IDLE, PENDING, DRAGGING, PASSIVE, WAIT_ALL_UP }

    private val down = LinkedHashSet<Long>()
    private var mode = Mode.IDLE
    private var primary = -1L
    private var hit: Hit = Hit.Background
    private var start = Vec2.ZERO
    private var last = Vec2.ZERO
    private var downTime = 0L
    private var kind: GestureKind? = null

    /** The primary pointer belongs to this screen now. */
    val consuming: Boolean
        get() = when (mode) {
            Mode.DRAGGING -> true
            Mode.PENDING -> hit is Hit.Handle || (hit as? Hit.Cell)?.fillDrag == true
            else -> false
        }

    /** When a long press would fire (absolute ms), or null when none is pending. */
    val deadline: Long?
        get() = if (mode == Mode.PENDING && hit is Hit.Cell) downTime + longPressMs else null

    /** The kind of the gesture in progress, or null. */
    val active: GestureKind? get() = if (mode == Mode.DRAGGING) kind else null

    val isIdle: Boolean get() = mode == Mode.IDLE

    fun down(id: Long, at: Vec2, timeMs: Long): List<ArbiterEvent> {
        down += id
        if (mode == Mode.IDLE) {
            primary = id
            start = at
            last = at
            downTime = timeMs
            hit = hitTest(at)
            kind = null
            mode = Mode.PENDING
            return emptyList()
        }
        // A second finger: the viewport's from now on.
        val out = if (mode == Mode.DRAGGING) listOf<ArbiterEvent>(ArbiterEvent.Cancel) else emptyList()
        mode = Mode.WAIT_ALL_UP
        kind = null
        return out
    }

    fun move(id: Long, at: Vec2, timeMs: Long): List<ArbiterEvent> {
        if (id != primary || id !in down) return emptyList()
        val out = ArrayList<ArbiterEvent>(2)
        // A long press due before this move fires first, at the position the finger had.
        out += tick(timeMs)
        last = at
        when (mode) {
            Mode.PENDING -> if ((at - start).length > touchSlopPx) {
                val h = hit
                when {
                    h is Hit.Handle -> begin(GestureKind.HANDLE, start, out).also { out += ArbiterEvent.Drag(at) }
                    h is Hit.Cell && h.fillDrag -> begin(GestureKind.FILL, start, out).also { out += ArbiterEvent.Drag(at) }
                    else -> {
                        mode = Mode.PASSIVE
                        out += ArbiterEvent.Pan(h is Hit.Cell)
                    }
                }
            }
            Mode.DRAGGING -> out += ArbiterEvent.Drag(at)
            else -> Unit
        }
        return out
    }

    /** Call when the deadline passes with no event. */
    fun tick(timeMs: Long): List<ArbiterEvent> {
        val d = deadline ?: return emptyList()
        if (timeMs < d) return emptyList()
        val out = ArrayList<ArbiterEvent>(1)
        begin(GestureKind.REORDER, last, out)
        return out
    }

    fun up(id: Long, at: Vec2, timeMs: Long): List<ArbiterEvent> {
        if (!down.remove(id)) return emptyList()
        val out = ArrayList<ArbiterEvent>(2)
        if (id == primary) {
            if (mode == Mode.PENDING && hit is Hit.Cell && timeMs >= downTime + longPressMs) {
                // Held to the timeout and released before the timer ran: a lift and a drop in place.
                begin(GestureKind.REORDER, last, out)
            }
            when (mode) {
                Mode.PENDING -> out += ArbiterEvent.Tap(at)
                Mode.DRAGGING -> out += ArbiterEvent.End(at)
                else -> Unit
            }
        }
        if (down.isEmpty()) {
            mode = Mode.IDLE
            primary = -1L
            kind = null
        } else {
            mode = Mode.WAIT_ALL_UP
        }
        return out
    }

    /** The system took the pointers (the back gesture), or the detector stopped. */
    fun systemCancel(): List<ArbiterEvent> {
        val out = if (mode == Mode.DRAGGING) listOf<ArbiterEvent>(ArbiterEvent.Cancel) else emptyList()
        down.clear()
        mode = Mode.IDLE
        primary = -1L
        kind = null
        return out
    }

    private fun begin(k: GestureKind, at: Vec2, out: MutableList<ArbiterEvent>) {
        mode = Mode.DRAGGING
        kind = k
        out += ArbiterEvent.Start(k, hit, at)
    }
}
