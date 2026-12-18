package com.highsierralabs.photobench.ui.common

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.max

/**
 * A one-finger drag cut off by a second finger (testing's InputInjector has one-finger drags and a two-finger pinch, not this).
 * Real MotionEvents through UiAutomation, screen px. testing-ui's MultiTouch is the same code for the second wave.
 */
internal object TwoFingers {
    private fun inject(e: MotionEvent) {
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    private fun lerp(a: Vec2, b: Vec2, t: Double) = a + (b - a) * t

    /**
     * Finger A down at a, moves to aMid in firstMs; finger B lands at b; both move (A to aEnd, B to bEnd) in secondMs; B lifts,
     * then A.
     */
    fun dragThenSecondFinger(a: Vec2, aMid: Vec2, b: Vec2, aEnd: Vec2, bEnd: Vec2, firstMs: Long, secondMs: Long, rateHz: Int = 60) {
        val down = SystemClock.uptimeMillis()
        val props = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun coords(vararg p: Vec2) = Array(p.size) { i ->
            MotionEvent.PointerCoords().apply { x = p[i].x.toFloat(); y = p[i].y.toFloat(); pressure = 1f; size = 1f }
        }
        fun ev(action: Int, vararg p: Vec2) = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, p.size, props, coords(*p), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        fun pace(start: Long, ms: Long, steps: Int, i: Int) {
            val at = start + ms * i / steps
            SystemClock.sleep(max(0, at - SystemClock.uptimeMillis()))
        }
        inject(ev(MotionEvent.ACTION_DOWN, a))
        val s1 = max(1, (firstMs * rateHz / 1000).toInt())
        for (i in 1..s1) {
            pace(down, firstMs, s1, i)
            inject(ev(MotionEvent.ACTION_MOVE, lerp(a, aMid, i.toDouble() / s1)))
        }
        inject(ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), aMid, b))
        val t2 = SystemClock.uptimeMillis()
        val s2 = max(1, (secondMs * rateHz / 1000).toInt())
        for (i in 1..s2) {
            pace(t2, secondMs, s2, i)
            val k = i.toDouble() / s2
            inject(ev(MotionEvent.ACTION_MOVE, lerp(aMid, aEnd, k), lerp(b, bEnd, k)))
        }
        inject(ev(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), aEnd, bEnd))
        inject(ev(MotionEvent.ACTION_UP, aEnd))
    }

    /**
     * One finger down at a, moving at a steady pace to last in ms, then lifting one frame later at lift (a release reported
     * away from the last move, as when the moves were resampled short of or past the lift).
     */
    fun dragLiftingAt(a: Vec2, last: Vec2, lift: Vec2, ms: Long, rateHz: Int = 60) {
        val down = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        fun ev(action: Int, p: Vec2) = MotionEvent.obtain(
            down, SystemClock.uptimeMillis(), action, 1, props,
            arrayOf(MotionEvent.PointerCoords().apply { x = p.x.toFloat(); y = p.y.toFloat(); pressure = 1f; size = 1f }),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        inject(ev(MotionEvent.ACTION_DOWN, a))
        val steps = max(1, (ms * rateHz / 1000).toInt())
        for (i in 1..steps) {
            SystemClock.sleep(max(0, down + ms * i / steps - SystemClock.uptimeMillis()))
            inject(ev(MotionEvent.ACTION_MOVE, lerp(a, last, i.toDouble() / steps)))
        }
        SystemClock.sleep((1000 / rateHz).toLong())
        inject(ev(MotionEvent.ACTION_UP, lift))
    }
}
