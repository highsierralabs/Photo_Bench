package com.highsierralabs.photobench.ui.common

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.highsierralabs.photobench.core.model.Vec2

/** Version 1.2 device cases' helpers: a held finger, a double tap, waiting, and the system's full-screen notice. */
internal object V12Input {
    private val instr get() = InstrumentationRegistry.getInstrumentation()

    private fun inject(e: MotionEvent) {
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        check(instr.uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    /** One finger that stays down until [up]: screen px. */
    class Finger(at: Vec2) {
        private val downTime = SystemClock.uptimeMillis()
        var last: Vec2 = at
            private set

        init { inject(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, at.x.toFloat(), at.y.toFloat(), 0)) }

        /** Moves to [to] in [steps] even steps over [ms]. */
        fun moveTo(to: Vec2, ms: Long, steps: Int = 12) {
            val from = last
            val t0 = SystemClock.uptimeMillis()
            for (i in 1..steps) {
                SystemClock.sleep(maxOf(0L, t0 + ms * i / steps - SystemClock.uptimeMillis()))
                val p = from + (to - from) * (i.toDouble() / steps)
                inject(MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, p.x.toFloat(), p.y.toFloat(), 0))
            }
            last = to
        }

        fun up() {
            inject(MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, last.x.toFloat(), last.y.toFloat(), 0))
        }
    }

    /** Two quick taps at [at]: 40 ms down, 90 ms apart. */
    fun doubleTap(at: Vec2) {
        repeat(2) { i ->
            val d = SystemClock.uptimeMillis()
            inject(MotionEvent.obtain(d, d, MotionEvent.ACTION_DOWN, at.x.toFloat(), at.y.toFloat(), 0))
            SystemClock.sleep(40)
            inject(MotionEvent.obtain(d, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, at.x.toFloat(), at.y.toFloat(), 0))
            if (i == 0) SystemClock.sleep(90)
        }
    }

    /** Polls [cond] (on the test thread) until true or [timeoutMs]; returns its last value. */
    fun waitFor(timeoutMs: Long = 5000, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(50)
        }
        return cond()
    }

    /**
     * The system shows "Viewing full screen ... Got it" the first time a package hides the system bars: dismiss it if it is
     * there (it dims and covers the top of the screen). True when one was dismissed.
     */
    fun dismissFullScreenNotice(): Boolean {
        val dev = UiDevice.getInstance(instr)
        val got = dev.findObject(By.text("Got it")) ?: return false
        got.click()
        dev.waitForIdle()
        SystemClock.sleep(600)
        return true
    }

    fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000

    /** Lengths of the black or white runs along row y between x0 and x1 (threshold at mid grey). */
    fun runs(b: Bitmap, y: Int, x0: Int, x1: Int): List<Int> {
        val out = ArrayList<Int>()
        var cur = luma(b.getPixel(x0, y)) > 127
        var n = 0
        for (x in x0 until x1) {
            val v = luma(b.getPixel(x, y)) > 127
            if (v == cur) n++ else { out += n; cur = v; n = 1 }
        }
        out += n
        return out
    }
}
