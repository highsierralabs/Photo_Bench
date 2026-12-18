package com.highsierralabs.photobench.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * isSyntheticCancel (plan §9): the release Compose 1.11.4 synthesises for a cancelled pointer has no platform event behind it,
 * is consumed on arrival and repeats the previous time and position; a real release, even one in the same millisecond at
 * the same place as the event before (adb's `input tap`, a lift reported at the last move's time), is a release.
 */
class SyntheticCancelTest {
    private fun rule(released: Boolean = true, consumed: Boolean, fromPlatform: Boolean?, sameTime: Boolean = true, samePosition: Boolean = true) =
        SyntheticCancel.rule(released, consumed, fromPlatform, sameTime, samePosition)

    @Test fun systemCancelShapeIsACancel() {
        assertTrue(rule(consumed = true, fromPlatform = false))
        assertTrue("without the event, the shape alone", rule(consumed = true, fromPlatform = null))
    }

    @Test fun sameMillisecondTapIsARelease() {
        // adb's input tap: down and up at one time and place; the up is a platform event nobody consumed yet.
        assertFalse(rule(consumed = false, fromPlatform = true))
        assertFalse("without the event: not consumed on arrival", rule(consumed = false, fromPlatform = null))
        // Even if a child consumed it first: a platform event is never a synthetic cancel.
        assertFalse(rule(consumed = true, fromPlatform = true))
    }

    @Test fun sameTimestampLiftIsARelease() {
        assertFalse(rule(consumed = false, fromPlatform = true, sameTime = true, samePosition = true))
        assertFalse(rule(consumed = false, fromPlatform = null, sameTime = true, samePosition = true))
    }

    @Test fun anythingElseIsNotACancel() {
        assertFalse("not a release", rule(released = false, consumed = true, fromPlatform = false))
        assertFalse("later time", rule(consumed = true, fromPlatform = false, sameTime = false))
        assertFalse("moved", rule(consumed = true, fromPlatform = false, samePosition = false))
    }

    /** The change exactly as onCancelPointerInput builds it (bytecode at 1.11.4), in an event with no MotionEvent. */
    @Test fun composeObjectsInTheCancelShape() {
        val p = Offset(420f, 1068f)
        val cancel = PointerInputChange(
            id = PointerId(3), uptimeMillis = 5000, position = p, pressed = false, pressure = 1f,
            previousUptimeMillis = 5000, previousPosition = p, previousPressed = true, isInitiallyConsumed = true,
        )
        assertTrue(cancel.isSyntheticCancel(PointerEvent(listOf(cancel))))
        assertTrue(cancel.isSyntheticCancel())
        // A same-millisecond real release as it reaches the first handler: not consumed.
        val tap = PointerInputChange(
            id = PointerId(4), uptimeMillis = 5000, position = p, pressed = false, pressure = 0f,
            previousUptimeMillis = 5000, previousPosition = p, previousPressed = true, isInitiallyConsumed = false,
        )
        assertFalse(tap.isSyntheticCancel())
        assertFalse(tap.isSyntheticCancel(PointerEvent(listOf(tap))))
    }
}
