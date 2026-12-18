package com.highsierralabs.photobench.feature.editor

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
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
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.Closeable
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The debug host under ActivityScenario, for T05's device cases: real Imaging, the real editor, input through UiAutomation
 * (screen px: the host is full screen, so window px are screen px).
 */
class EditorRig(vararg extras: Pair<String, String>) : Closeable {
    val instr = InstrumentationRegistry.getInstrumentation()
    val device: UiDevice = UiDevice.getInstance(instr)
    val scenario: ActivityScenario<DebugHostActivity>

    init {
        EditorHostProbe.vm = null
        EditorHostProbe.events.clear()
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
        intent.putExtra("pb.theme", "dark")
        for ((k, v) in extras) intent.putExtra(k, v)
        scenario = ActivityScenario.launch(intent)
        waitReady()
    }

    fun waitReady(timeoutMs: Long = 60_000) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            var ok = false
            instr.runOnMainSync {
                val vm = EditorHostProbe.vm
                ok = vm != null && vm.preview != null && vm.viewportInWindow.width > 0f && vm.viewport.viewportSize.width > 0
            }
            if (ok) {
                settle()
                return
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("the editor host did not become ready in $timeoutMs ms")
    }

    /** Runs f on the main thread with the editor's view model. */
    fun <T> main(f: (EditorViewModel) -> T): T {
        var r: Result<T>? = null
        instr.runOnMainSync {
            val vm = EditorHostProbe.vm
            r = if (vm == null) Result.failure(AssertionError("no editor")) else runCatching { f(vm) }
        }
        return r!!.getOrThrow()
    }

    fun vm(): EditorViewModel = EditorHostProbe.vm ?: throw AssertionError("no editor")

    fun settle(ms: Long = 450) {
        instr.waitForIdleSync()
        SystemClock.sleep(ms)
        instr.waitForIdleSync()
    }

    fun historySize(): Int = main { it.session.history.size }
    fun committed(): EditDoc = main { it.committed }
    fun proposal(): EditDoc? = main { it.session.proposal }

    fun find(tag: String): UiObject2 {
        val o = device.wait(Until.findObject(By.res(tag)), 5_000)
        assertNotNull("no element tagged $tag on screen", o)
        return o!!
    }

    fun click(tag: String) {
        find(tag).click()
        settle()
    }

    /** frame px -> screen px. */
    fun frameToScreen(): Affine = main { vm ->
        val o = vm.viewportInWindow
        vm.host.frameToScreen then Affine.translate(o.left.toDouble(), o.top.toDouble())
    }

    fun handle(h: CropHandle): Vec2 = main { EditorHostProbe.handlesInWindow(it).getValue(h) }

    fun boxOnScreen(): RectD = main { EditorHostProbe.boxInWindow(it) }

    fun drag(from: Vec2, to: Vec2, ms: Long = 500) = drag(listOf(from, to), ms)

    /**
     * One finger along path, slowing to a stop, then held still at its end for 120 ms before it lifts. Both matter: the
     * platform resamples batched moves to the frame time, so the last move a view sees can overshoot a fast finger by a few
     * px, and the lift does not carry a move of its own to the tool (Surprises 2 in the plan).
     */
    fun drag(path: List<Vec2>, ms: Long) {
        val f = Finger.down(path[0])
        f.move(path, ms)
        f.up()
        settle()
    }

    /** The document exported as PNG at full resolution (the export file is deleted). */
    fun export(doc: EditDoc): Bitmap = runBlocking {
        val r = vm().imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG))
        assertTrue("export failed: $r", r is ExportResult.Encoded)
        val f = (r as ExportResult.Encoded).file
        try {
            SavedFiles.decode(f.file)
        } finally {
            f.delete()
        }
    }

    /** The viewport as on screen (a screenshot, cut to the viewport). */
    fun viewportPixels(): Bitmap {
        val shot = Screen.capture()
        val v = main { it.viewportInWindow }
        val l = v.left.roundToInt().coerceIn(0, shot.width - 1)
        val t = v.top.roundToInt().coerceIn(0, shot.height - 1)
        val w = v.width.roundToInt().coerceAtMost(shot.width - l)
        val h = v.height.roundToInt().coerceAtMost(shot.height - t)
        val out = Bitmap.createBitmap(shot, l, t, w, h)
        if (out !== shot) shot.recycle()
        return out
    }

    override fun close() {
        scenario.close()
        EditorHostProbe.vm = null
    }

    companion object {
        /** The card's dot centres in source px for a source of w x h, in reading order (TestPictures.card). */
        fun dotCentres(w: Int, h: Int): List<Vec2> = (0 until 9).map { i -> Vec2(w * (0.25 + 0.25 * (i % 3)), h * (0.25 + 0.25 * (i / 3))) }

        /** Each card dot found in b near where m (source px -> bitmap px) puts it: expected and found, for dots inside b. */
        fun dotsAgree(b: Bitmap, sourceW: Int, sourceH: Int, m: Affine, tolerancePx: Double, what: String) {
            var checked = 0
            for ((i, c) in dotCentres(sourceW, sourceH).withIndex()) {
                // The centre dot lies under the card's arrow.
                if (i == 4) continue
                val e = m.mapPoint(c)
                val margin = max(6.0, b.width * 0.03)
                if (e.x < margin || e.y < margin || e.x > b.width - margin || e.y > b.height - margin) continue
                val r = (b.width * 0.06).roundToInt().coerceAtLeast(8)
                val region = IntRect((e.x - r).roundToInt(), (e.y - r).roundToInt(), (e.x + r).roundToInt(), (e.y + r).roundToInt())
                val found = PixelProbe.centroidOf(b, TestPictures.CARD_DOTS[i], 40, region)
                assertNotNull("$what: dot $i not found near $e", found)
                assertEquals("$what: dot $i x", e.x, found!!.x, tolerancePx)
                assertEquals("$what: dot $i y", e.y, found.y, tolerancePx)
                checked++
            }
            assertTrue("$what: no dot was inside the picture", checked > 0)
        }
    }
}

/** One finger, injected step by step through UiAutomation (screen px), so a test can look while it is down. */
class Finger private constructor(private var at: Vec2) {
    private val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
    private val downTime = SystemClock.uptimeMillis()

    private fun inject(action: Int, p: Vec2) {
        val e = android.view.MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, p.x.toFloat(), p.y.toFloat(), 0)
        e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        check(ui.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    /** Along path (from where the finger is when path[0] is it), eased out to a stop, then held 120 ms. */
    fun move(path: List<Vec2>, ms: Long, rateHz: Int = 60) {
        val lengths = path.zipWithNext { a, b -> (b - a).length }
        val total = lengths.sum().coerceAtLeast(1e-9)
        fun along(t: Double): Vec2 {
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
        val start = SystemClock.uptimeMillis()
        val steps = max(1, (ms * rateHz / 1000).toInt())
        for (i in 1..steps) {
            SystemClock.sleep(max(0, start + ms * i / steps - SystemClock.uptimeMillis()))
            val t = i.toDouble() / steps
            at = along(1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t))
            inject(android.view.MotionEvent.ACTION_MOVE, at)
        }
        hold(120)
    }

    fun moveTo(to: Vec2, ms: Long) = move(listOf(at, to), ms)

    /** Stays put, sending a move every 15 ms. */
    fun hold(ms: Long) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(15)
            inject(android.view.MotionEvent.ACTION_MOVE, at)
        }
    }

    fun up() = inject(android.view.MotionEvent.ACTION_UP, at)

    companion object {
        fun down(at: Vec2): Finger = Finger(at).also { it.inject(android.view.MotionEvent.ACTION_DOWN, at) }
    }
}
