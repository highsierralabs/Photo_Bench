package com.highsierralabs.photobench.feature.blur

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.ui.ToolTestHostState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import kotlin.math.roundToInt

/** Shared by T15's device cases. */
internal class Dev(val sc: ActivityScenario<DebugHostActivity>) : AutoCloseable {
    override fun close() = sc.close()

    fun <T> onMain(f: (ToolTestHostState) -> T): T {
        var r: Result<T>? = null
        sc.onActivity { r = runCatching { f(BlurHostProbe.state!!) } }
        return r!!.getOrThrow()
    }

    val covers: List<Cover> get() = onMain { it.session.committed.covers }
    val steps: Int get() = onMain { it.historySize - 1 }
    val selected: Cover? get() = onMain { BlurProbe.session!!.interaction.selectedCover() }
    val toolState: BlurState get() = onMain { BlurProbe.session!!.interaction.state }

    /** Source px to window px, for the shown document. */
    val sourceToWindow: Affine
        get() = onMain {
            val o = BlurProbe.overlayOrigin
            it.sourceToScreen then Affine.translate(o.x.toDouble(), o.y.toDouble())
        }

    fun centreOnWindow(c: Cover): Vec2 = sourceToWindow.mapPoint(c.centre)

    /** The rotate handle's knob on the window. */
    val knob: Vec2
        get() = onMain {
            val o = BlurProbe.overlayOrigin
            BlurProbe.session!!.interaction.handle()!! + Vec2(o.x.toDouble(), o.y.toDouble())
        }

    /** A point of the picture on the window, by fractions of its rectangle. */
    fun at(fx: Double, fy: Double): Vec2 = onMain { HostGeometry.pictureOnScreen(it) }.let { Vec2(it.left + fx * it.width, it.top + fy * it.height) }

    fun find(tag: String): UiObject2 {
        val o = device.wait(Until.findObject(By.res(tag)), 3000)
        assertNotNull("nothing tagged $tag on the screen", o)
        return o!!
    }

    fun shows(tag: String): Boolean = device.wait(Until.hasObject(By.res(tag)), 1000) == true

    fun press(tag: String) {
        find(tag).click()
        settle(300)
    }

    fun tap(p: Vec2) {
        InputInjector.drag(listOf(p, p), 60, 60)
        settle(300)
    }

    fun drag(path: List<Vec2>, ms: Long = 500) {
        InputInjector.drag(path, ms, 60)
        settle(300)
    }

    /** A slider dragged from one place on its track to another (fractions), in one gesture. */
    fun slide(tag: String, from: Double, to: Double) {
        val b = find(tag).visibleBounds
        fun p(f: Double) = Vec2(b.left + b.width() * f, b.exactCenterY().toDouble())
        drag(listOf(p(from), p(to)))
    }

    /** The colours now on the screen at window points. */
    fun colours(points: List<Vec2>): List<Int> {
        settle()
        val b = Screen.capture()
        try {
            return points.map { PixelProbe.colourAt(b, it.x.roundToInt(), it.y.roundToInt()) }
        } finally {
            b.recycle()
        }
    }

    fun colour(p: Vec2): Int = colours(listOf(p)).single()

    /** The committed document as the saved PNG holds it, decoded; the file is deleted. */
    fun saved(): Bitmap {
        val st = onMain { it }
        val doc = onMain { it.session.committed }
        val r = runBlocking { st.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)) }
        check(r is ExportResult.Encoded) { "the export failed: $r" }
        try {
            return SavedFiles.decode(r.file.file)
        } finally {
            r.file.delete()
        }
    }

    /** Window px to px of the saved picture, for the committed document. */
    val windowToSaved: Affine get() = sourceToWindow.inverse()!! then onMain { it.session.committed.sourceToOutput() }

    /** The colours of the saved picture at window points. */
    fun savedColours(points: List<Vec2>): List<Int> {
        val m = windowToSaved
        val b = saved()
        try {
            return points.map { p -> m.mapPoint(p).let { PixelProbe.colourAt(b, it.x.toInt(), it.y.toInt()) } }
        } finally {
            b.recycle()
        }
    }

    /** Finger A along [path], held there while finger B lands at [b] and goes to [bEnd] (a pinch out); then both lift. */
    fun drawThenPinch(path: List<Vec2>, b: Vec2, bEnd: Vec2) {
        val down = SystemClock.uptimeMillis()
        val props = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, vararg p: Vec2) {
            val at = Array(p.size) { i -> MotionEvent.PointerCoords().apply { x = p[i].x.toFloat(); y = p[i].y.toFloat(); pressure = 1f; size = 1f } }
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.size, props, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            check(instr.uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
            e.recycle()
            SystemClock.sleep(16)
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val a = path.last()
        send(MotionEvent.ACTION_DOWN, path[0])
        for (p in path.drop(1)) send(MotionEvent.ACTION_MOVE, p)
        send(MotionEvent.ACTION_POINTER_DOWN or second, a, b)
        for (i in 1..12) send(MotionEvent.ACTION_MOVE, a, b + (bEnd - b) * (i / 12.0))
        send(MotionEvent.ACTION_POINTER_UP or second, a, bEnd)
        send(MotionEvent.ACTION_UP, a)
        settle()
    }

    companion object {
        private val instr get() = InstrumentationRegistry.getInstrumentation()
        val device: UiDevice get() = UiDevice.getInstance(instr)

        fun settle(ms: Long = 500) {
            instr.waitForIdleSync()
            SystemClock.sleep(ms)
        }

        fun launch(vararg extras: Pair<String, String>): Dev {
            BlurHostProbe.state = null
            // The choices last made are kept for the process: each case starts from the defaults, whatever ran before.
            LastBlur.last = BlurState()
            val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
                .putExtra("pb.theme", "light").putExtra("pb.orientation", "portrait")
            for ((k, v) in extras) intent.putExtra(k, v)
            val dev = Dev(ActivityScenario.launch(intent))
            val until = SystemClock.uptimeMillis() + 60_000
            while (BlurHostProbe.state == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(100)
            assertNotNull("the host did not show the tool", BlurHostProbe.state)
            settle(1500)
            return dev
        }

        fun assertColour(what: String, expected: Int, actual: Int, tolerance: Int = 6) =
            assertTrue("$what: expected %08X, saw %08X".format(expected, actual), PixelProbe.matches(expected, actual, tolerance))

        fun assertNotColour(what: String, other: Int, actual: Int) =
            assertTrue("$what: saw %08X".format(actual), !PixelProbe.matches(other, actual, 40))
    }
}
