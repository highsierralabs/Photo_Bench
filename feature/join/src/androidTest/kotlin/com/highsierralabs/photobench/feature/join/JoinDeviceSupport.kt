package com.highsierralabs.photobench.feature.join

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import kotlin.math.max

/** Real touches through UiAutomation, screen px (a press held still, then moved: testing's InputInjector cannot hold). */
internal object Touch {
    private fun inject(e: MotionEvent) {
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        check(InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    private fun ev(down: Long, action: Int, p: Vec2) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.x.toFloat(), p.y.toFloat(), 0)

    /** Down at from, still for holdMs, then to `to` in moveMs, then up. */
    fun holdThenDrag(from: Vec2, to: Vec2, holdMs: Long, moveMs: Long, rateHz: Int = 60) {
        val down = SystemClock.uptimeMillis()
        inject(ev(down, MotionEvent.ACTION_DOWN, from))
        SystemClock.sleep(holdMs)
        val steps = max(1, (moveMs * rateHz / 1000).toInt())
        val t0 = SystemClock.uptimeMillis()
        for (i in 1..steps) {
            SystemClock.sleep(max(0, t0 + moveMs * i / steps - SystemClock.uptimeMillis()))
            inject(ev(down, MotionEvent.ACTION_MOVE, from + (to - from) * (i.toDouble() / steps)))
        }
        SystemClock.sleep(50)
        inject(ev(down, MotionEvent.ACTION_UP, to))
    }

    /** A real tap: down, 60 ms, up (not the same millisecond, which would read as a system cancel). */
    fun tap(p: Vec2) {
        val down = SystemClock.uptimeMillis()
        inject(ev(down, MotionEvent.ACTION_DOWN, p))
        SystemClock.sleep(60)
        inject(ev(down, MotionEvent.ACTION_UP, p))
    }

    /** A drag with no hold: down, moves over moveMs, up. */
    fun drag(from: Vec2, to: Vec2, moveMs: Long) = holdThenDrag(from, to, 0, moveMs)

    /** A finger that stays down until [Held.up]: to look at the screen while it is held (JN-9's shade). */
    fun down(at: Vec2): Held {
        val t = SystemClock.uptimeMillis()
        inject(ev(t, MotionEvent.ACTION_DOWN, at))
        return Held(t, at)
    }

    class Held internal constructor(private val downTime: Long, var at: Vec2) {
        /** Moves to `to` in moveMs at 60 Hz; the finger stays down. */
        fun moveTo(to: Vec2, moveMs: Long) {
            val from = at
            val steps = max(1, (moveMs * 60 / 1000).toInt())
            val t0 = SystemClock.uptimeMillis()
            for (i in 1..steps) {
                SystemClock.sleep(max(0, t0 + moveMs * i / steps - SystemClock.uptimeMillis()))
                inject(ev(downTime, MotionEvent.ACTION_MOVE, from + (to - from) * (i.toDouble() / steps)))
            }
            at = to
        }

        fun up() {
            SystemClock.sleep(50)
            inject(ev(downTime, MotionEvent.ACTION_UP, at))
        }
    }
}

/** One debug host launched for a case, with ways to find things on screen and to export the doc. */
internal class JoinHost(private val rule: ComposeTestRule, extras: Map<String, String>) : AutoCloseable {
    private val instr = InstrumentationRegistry.getInstrumentation()
    val scenario: ActivityScenario<DebugHostActivity>

    init {
        JoinHostProbe.reset()
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
        intent.putExtra("pb.theme", "light")
        for ((k, v) in extras) intent.putExtra(k, v)
        scenario = ActivityScenario.launch(intent)
    }

    /** f on the main thread; fails after 20 s rather than hanging the run when the main thread is stuck. */
    fun <T> onMain(f: () -> T): T {
        val task = java.util.concurrent.FutureTask { f() }
        android.os.Handler(android.os.Looper.getMainLooper()).post(task)
        return try {
            task.get(20, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        } catch (e: java.util.concurrent.TimeoutException) {
            throw AssertionError("the main thread did not answer in 20 s")
        }
    }

    fun settle(ms: Long = 450) {
        rule.waitForIdle()
        SystemClock.sleep(ms)
    }

    /** Waits for the screen and every preview (timeout 60 s). */
    fun ready(timeoutMs: Long = 60_000): JoinViewModel {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            val vm = JoinHostProbe.vm
            if (vm != null && onMain { vm.committed.cells.all { it.source.key in vm.previews } }) {
                settle(600)
                return vm
            }
            SystemClock.sleep(100)
            rule.waitForIdle()
        }
        throw AssertionError("the join screen did not come up with its previews in $timeoutMs ms")
    }

    fun waitFor(what: String, timeoutMs: Long = 30_000, f: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (onMain(f)) {
                settle()
                return
            }
            SystemClock.sleep(100)
            rule.waitForIdle()
        }
        throw AssertionError("timed out waiting for: $what")
    }

    val vm: JoinViewModel get() = JoinHostProbe.vm!!

    /** Canvas px of the frame layout -> viewport px (the node's own coordinates). */
    fun toViewport(c: Vec2): Vec2 = onMain { vm.lastContentToScreen.mapPoint(c) }

    /** Canvas px -> screen px (the activity draws edge to edge from the screen's top start). */
    fun toScreen(c: Vec2): Vec2 = onMain { vm.lastContentToScreen.mapPoint(c) + vm.viewportOrigin }

    fun layoutNow() = onMain { vm.layoutOf(vm.committed) }

    /** The centre of cell i's picture on screen. */
    fun cellCentre(i: Int): Vec2 {
        val d = layoutNow().cells.first { it.index == i }.dst
        return toScreen(Vec2((d.left + d.right) / 2.0, (d.top + d.bottom) / 2.0))
    }

    /** The handle on screen (in the frame, as the screen draws it). */
    fun handle(kind: HandleKind, cell: Int, edge: com.highsierralabs.photobench.core.join.Edge): Vec2 = onMain {
        val d = vm.display
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val h = HandlePlacement.place(vm.shown, d.drawn, d.drawnToFrame then vm.lastContentToScreen, density, vm.selectedIndex)
            .firstOrNull { it.kind == kind && it.cell == cell && it.edge == edge }
            ?: throw AssertionError("no $kind handle for cell $cell $edge")
        h.centre + vm.viewportOrigin
    }

    /** A pending cut's own handle on screen (the only one shown while it is pending, JN-9). */
    fun pendingHandle(): Vec2 = onMain {
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        val h = shownHandles(vm, vm.display, vm.lastContentToScreen, density).singleOrNull()
            ?: throw AssertionError("no pending cut's handle on screen")
        h.centre + vm.viewportOrigin
    }

    /** A node's bounds on screen (the activity draws edge to edge, so the window is the screen). */
    fun bounds(tag: String): androidx.compose.ui.geometry.Rect {
        rule.waitForIdle()
        return rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    }

    /** Taps a node with a real touch at its centre (through the same input path as a finger, not performClick). */
    fun tapNode(tag: String) {
        val b = bounds(tag)
        Touch.tap(Vec2(b.center.x.toDouble(), b.center.y.toDouble()))
        settle()
    }

    /** After a handle drag: the checkmark of the pending cut (JN-9; v1.1's drag committed at the lift). */
    fun applyCut() {
        waitFor("the cut's checkmark") { vm.cutWaiting }
        tapNode(JoinTags.CUT_APPLY)
        waitFor("the cut applied") { vm.cut == null }
    }

    /** The viewport as drawn, through Compose's captureToImage (viewport px). */
    fun viewport(rule: ComposeTestRule): Bitmap = rule.onNodeWithTag(JoinTags.VIEWPORT).captureToImage().asAndroidBitmap()

    /** The colour at a canvas point of the committed layout, read from the viewport as drawn. */
    fun colourOnScreen(shot: Bitmap, c: Vec2): Int {
        val v = toViewport(c)
        return PixelProbe.colourAt(shot, v.x.toInt().coerceIn(0, shot.width - 1), v.y.toInt().coerceIn(0, shot.height - 1))
    }

    /** The doc exported as a PNG by the real export (T04), decoded. */
    fun export(doc: JoinDoc): Bitmap = runBlocking {
        val r = vm.services.imaging.export(EditDoc.unedited(SourceRef.Join(doc, layout(doc))), ExportRequest.Quality(OutputFormat.PNG))
        assertTrue("export: $r", r is ExportResult.Encoded)
        val f = (r as ExportResult.Encoded).file
        try { SavedFiles.decode(f.file) } finally { f.delete() }
    }

    override fun close() {
        val services = JoinHostProbe.vm?.services
        scenario.close()
        if (services != null) runBlocking { services.sessions.delete(services.session) }
        JoinHostProbe.reset()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }
}

internal fun centreOf(r: IntRect) = Vec2((r.left + r.right) / 2.0, (r.top + r.bottom) / 2.0)

internal fun assertColour(what: String, got: Int, want: Int, tolerance: Int = 10) {
    assertTrue("$what: %08x, expected %08x".format(got, want), PixelProbe.matches(got, want, tolerance))
}
