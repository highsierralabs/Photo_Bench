package com.highsierralabs.photobench.testing

import android.os.Debug
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Peak native heap while a section runs (bitmap pixels live there). */
object NativeHeapProbe {
    fun start(periodMs: Long = 5): Session = Session(periodMs)

    class Session internal constructor(periodMs: Long) {
        val baseline: Long = Debug.getNativeHeapAllocatedSize()
        @Volatile var peak: Long = baseline
            private set
        @Volatile private var running = true
        private val thread = Thread {
            while (running) {
                val now = Debug.getNativeHeapAllocatedSize()
                if (now > peak) peak = now
                SystemClock.sleep(periodMs)
            }
        }.also { it.isDaemon = true; it.start() }

        fun stop() {
            running = false
            thread.join(1000)
            val now = Debug.getNativeHeapAllocatedSize()
            if (now > peak) peak = now
        }
    }
}

/** Frame statistics from `dumpsys gfxinfo` (PF-3). */
object FrameStats {
    fun reset(packageName: String) {
        DeviceShell.run("dumpsys gfxinfo $packageName reset")
    }

    data class Stats(val frames: Int, val medianMs: Double, val p95Ms: Double, val maxMs: Double, val refreshHz: Double)

    /** Since the last reset. Percentiles are gfxinfo's (whole ms); max is the highest non-empty histogram bucket. */
    fun read(packageName: String): Stats = parse(DeviceShell.run("dumpsys gfxinfo $packageName"), refreshHz())

    internal fun parse(text: String, refreshHz: Double): Stats {
        fun num(label: String) = Regex("$label:\\s*([0-9.]+)").find(text)?.groupValues?.get(1)?.toDouble()
        val frames = Regex("Total frames rendered:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: 0
        val hist = Regex("HISTOGRAM:(.*)").find(text)?.groupValues?.get(1).orEmpty()
        val maxMs = Regex("(\\d+)ms=(\\d+)").findAll(hist).filter { it.groupValues[2].toInt() > 0 }.map { it.groupValues[1].toDouble() }.maxOrNull() ?: 0.0
        return Stats(frames, num("50th percentile") ?: 0.0, num("95th percentile") ?: 0.0, maxMs, refreshHz)
    }

    /** The display's refresh rate from `dumpsys display`, 60 when not found. */
    fun refreshHz(): Double {
        val t = DeviceShell.run("dumpsys display")
        return Regex("renderFrameRate[= ]+([0-9.]+)").find(t)?.groupValues?.get(1)?.toDouble()
            ?: Regex("mRefreshRate=([0-9.]+)").find(t)?.groupValues?.get(1)?.toDouble()
            ?: 60.0
    }
}

/** Real MotionEvents through UiAutomation, paced in real time. Screen px. */
object InputInjector {
    private fun inject(e: MotionEvent) {
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    private fun along(path: List<Vec2>, t: Double): Vec2 {
        if (path.size == 1) return path[0]
        val lengths = path.zipWithNext { a, b -> (b - a).length }
        val total = lengths.sum()
        if (total == 0.0) return path[0]
        var d = t * total
        for (i in lengths.indices) {
            if (d <= lengths[i] || i == lengths.lastIndex) {
                val k = if (lengths[i] == 0.0) 0.0 else (d / lengths[i]).coerceIn(0.0, 1.0)
                return path[i] + (path[i + 1] - path[i]) * k
            }
            d -= lengths[i]
        }
        return path.last()
    }

    /** One finger along path (two or more points) in durationMs, rateHz moves a second. */
    fun drag(path: List<Vec2>, durationMs: Long, rateHz: Int) {
        require(path.isNotEmpty() && rateHz > 0)
        val down = SystemClock.uptimeMillis()
        val p0 = path[0]
        inject(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, p0.x.toFloat(), p0.y.toFloat(), 0))
        val steps = max(1, (durationMs * rateHz / 1000).toInt())
        for (i in 1..steps) {
            val at = down + durationMs * i / steps
            SystemClock.sleep(max(0, at - SystemClock.uptimeMillis()))
            val p = along(path, i.toDouble() / steps)
            inject(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, p.x.toFloat(), p.y.toFloat(), 0))
        }
        val pe = path.last()
        inject(MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, pe.x.toFloat(), pe.y.toFloat(), 0))
    }

    /** Two fingers on a horizontal line through center, their distance going from fromSpanPx to toSpanPx. */
    fun pinch(center: Vec2, fromSpanPx: Double, toSpanPx: Double, durationMs: Long, rateHz: Int = 60) {
        val down = SystemClock.uptimeMillis()
        val props = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun coords(span: Double) = Array(2) { i ->
            MotionEvent.PointerCoords().apply {
                val s = if (i == 0) -0.5 else 0.5
                x = (center.x + s * span * cos(0.0)).toFloat()
                y = (center.y + s * span * sin(0.0)).toFloat()
                pressure = 1f; size = 1f
            }
        }
        fun ev(action: Int, count: Int, span: Double) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, props, coords(span), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        inject(ev(MotionEvent.ACTION_DOWN, 1, fromSpanPx))
        inject(ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, fromSpanPx))
        val steps = max(1, (durationMs * rateHz / 1000).toInt())
        for (i in 1..steps) {
            val at = down + durationMs * i / steps
            SystemClock.sleep(max(0, at - SystemClock.uptimeMillis()))
            inject(ev(MotionEvent.ACTION_MOVE, 2, fromSpanPx + (toSpanPx - fromSpanPx) * i / steps))
        }
        inject(ev(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, toSpanPx))
        inject(ev(MotionEvent.ACTION_UP, 1, toSpanPx))
    }
}
