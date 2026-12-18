package com.highsierralabs.photobench.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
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
 * onCancel first, since onDragStart already went). Every claimed gesture ends in exactly one of onTap, onDragEnd, onCancel.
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
                                dispatch(if (c.isSyntheticCancel()) rules.systemCancel() else rules.up(id, at))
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
 * Compose 1.11 delivers a cancelled pointer (MotionEvent ACTION_CANCEL, e.g. the system back gesture taking an edge drag) as
 * a synthetic release that repeats the last position and time (read from the bytecode of
 * SuspendingPointerInputModifierNodeImpl.onCancelPointerInput at the pinned version; seen on the emulator, plan §9). A real
 * release always comes later than the event before it.
 */
fun PointerInputChange.isSyntheticCancel(): Boolean =
    !pressed && previousPressed && uptimeMillis == previousUptimeMillis && position == previousPosition
