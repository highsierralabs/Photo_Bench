package com.highsierralabs.photobench.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import com.highsierralabs.photobench.core.model.Vec2

/**
 * The overlay half of the one pointer rule (plans/T13-ui-common.md §2), for one pointer, over [ToolPointerRules].
 *
 * On a gesture's first down it asks claim(position); a claimed pointer is consumed from then on, so the [ZoomableViewport]
 * around it leaves it alone. The drag starts after touch slop with onDragStart(down position) and a first onDrag (or at the
 * down, with startImmediately, for freehand); onDrag gets the position and the historical positions since the last call. A
 * second pointer before release calls onCancel and stops consuming (the viewport then pinches). A release before slop calls
 * onTap whether or not the pointer was claimed (a claimed tap does not also call onDragEnd; with startImmediately it gets
 * onCancel first, since onDragStart already went). A drag that ends by a release gets a last onDrag at the release position
 * when it differs from the last one delivered, then onDragEnd, so the drag ends where the finger lifted; a cancel (a second
 * finger, the system taking the pointer) gets no such move. Every claimed gesture ends in exactly one of onTap, onDragEnd, onCancel.
 * The callbacks are always the latest ones passed; key restarts the detector (a drag in progress gets onCancel).
 */
fun Modifier.toolPointerInput(
    key: Any?,
    claim: (Offset) -> Boolean,
    onTap: (Offset) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (position: Offset, historical: List<Offset>) -> Unit,
    onDragEnd: () -> Unit,
    onCancel: () -> Unit,
    startImmediately: Boolean = false,
): Modifier = composed {
    val claimNow by rememberUpdatedState(claim)
    val tapNow by rememberUpdatedState(onTap)
    val startNow by rememberUpdatedState(onDragStart)
    val dragNow by rememberUpdatedState(onDrag)
    val endNow by rememberUpdatedState(onDragEnd)
    val cancelNow by rememberUpdatedState(onCancel)
    pointerInput(key, startImmediately) {
        val rules = ToolPointerRules(viewConfiguration.touchSlop, startImmediately)
        fun Vec2.offset() = Offset(x.toFloat(), y.toFloat())
        fun dispatch(events: List<ToolPointerRules.Event>) {
            for (e in events) when (e) {
                is ToolPointerRules.Event.Start -> startNow(e.at.offset())
                is ToolPointerRules.Event.Drag -> dragNow(e.at.offset(), e.historical.map { it.offset() })
                ToolPointerRules.Event.End -> endNow()
                is ToolPointerRules.Event.Tap -> tapNow(e.at.offset())
                ToolPointerRules.Event.Cancel -> cancelNow()
            }
        }
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    for (c in event.changes) {
                        val id = c.id.value
                        val at = Vec2(c.position.x.toDouble(), c.position.y.toDouble())
                        when {
                            c.changedToDownIgnoreConsumed() -> {
                                val claimed = rules.isIdle && !c.isConsumed && claimNow(c.position)
                                dispatch(rules.down(id, at, claimed))
                                if (rules.consuming) c.consume()
                            }
                            c.changedToUpIgnoreConsumed() -> {
                                val was = rules.consuming
                                // The system took the pointer (the back gesture, a window change): not a release.
                                if (c.isSyntheticCancel(event)) {
                                    dispatch(rules.systemCancel())
                                } else {
                                    val historical = if (was) c.historical.map { Vec2(it.position.x.toDouble(), it.position.y.toDouble()) } else emptyList()
                                    dispatch(rules.up(id, at, historical))
                                }
                                if (was) c.consume()
                            }
                            c.pressed && c.positionChangedIgnoreConsumed() -> {
                                val was = rules.consuming
                                val historical = if (was) c.historical.map { Vec2(it.position.x.toDouble(), it.position.y.toDouble()) } else emptyList()
                                dispatch(rules.move(id, at, historical))
                                if (was && rules.consuming) c.consume()
                            }
                        }
                    }
                }
            }
        } finally {
            dispatch(rules.systemCancel())
        }
    }
}

/**
 * True for the release Compose synthesises when the system cancels a pointer (MotionEvent ACTION_CANCEL: the back gesture
 * taking an edge drag, a window change). Read it in the pass you handle the event in, before you consume the change.
 *
 * At the pinned Compose 1.11.4 (bytecode of SuspendingPointerInputModifierNodeImpl.onCancelPointerInput, plan §9) that
 * release is built from the node's last event as a new PointerEvent(changes) with no platform event behind it, each change
 * pressed = false, previousPressed = the old pressed, already consumed when it arrives, and repeating the old position and
 * time. A real release is dispatched while its MotionEvent is attached ([PointerEvent.motionEvent] is not null; Compose
 * clears it only after the dispatch returns). So: a release, from no platform event, consumed on arrival, at the previous
 * time and position. A tap whose down and up share one millisecond and one position (adb's `input tap`), or a lift reported
 * with the last move's time and position, is a real release here.
 */
fun PointerInputChange.isSyntheticCancel(event: PointerEvent): Boolean =
    SyntheticCancel.rule(
        released = !pressed && previousPressed,
        consumed = isConsumed,
        fromPlatform = event.motionEvent != null,
        sameTime = uptimeMillis == previousUptimeMillis,
        samePosition = position == previousPosition,
    )

/**
 * The same test without the event, for a caller that does not have it at hand: it cannot see whether a platform event is
 * behind the release, so it relies on the rest. It still tells a real release that nothing consumed before you (a same-
 * millisecond tap, a lift at the last move's time and position) from a system cancel, but a real release that another
 * handler (a child in the Main pass, an ancestor in the Initial pass) consumed before you and that repeats the previous
 * time and position is read as a cancel. Prefer [isSyntheticCancel] with the event.
 */
fun PointerInputChange.isSyntheticCancel(): Boolean =
    SyntheticCancel.rule(
        released = !pressed && previousPressed,
        consumed = isConsumed,
        fromPlatform = null,
        sameTime = uptimeMillis == previousUptimeMillis,
        samePosition = position == previousPosition,
    )

/** The rule of [isSyntheticCancel], pure. fromPlatform: whether a platform event is behind the change; null when unknown. */
internal object SyntheticCancel {
    fun rule(released: Boolean, consumed: Boolean, fromPlatform: Boolean?, sameTime: Boolean, samePosition: Boolean): Boolean =
        released && consumed && sameTime && samePosition && fromPlatform != true
}
