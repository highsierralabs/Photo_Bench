package com.highsierralabs.photobench.feature.markup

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
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.ui.ToolTestHostState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import kotlin.math.roundToInt

/** Shared by T06's device cases. */
object Dev {
    val instr get() = InstrumentationRegistry.getInstrumentation()
    val device: UiDevice get() = UiDevice.getInstance(instr)
    const val TOL: Int = 60

    fun settle(ms: Long = 500) {
        instr.waitForIdleSync()
        SystemClock.sleep(ms)
    }

    /** Starts the debug host and waits until the tool host is shown. */
    fun launch(vararg extras: Pair<String, String>): ActivityScenario<DebugHostActivity> {
        MarkupHostProbe.state = null
        // The style chosen last is kept for the process (M-5): each case starts from the defaults, whatever ran before.
        LastStyle.style = MarkupStyle()
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.theme", "light").putExtra("pb.orientation", "portrait")
        for ((k, v) in extras) intent.putExtra(k, v)
        val sc = ActivityScenario.launch<DebugHostActivity>(intent)
        val until = SystemClock.uptimeMillis() + 90_000
        while (MarkupHostProbe.state == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(100)
        assertNotNull("the host did not show the tool", MarkupHostProbe.state)
        settle(800)
        waitForPicture(sc)
        return sc
    }

    /** Until the picture's centre on the screen is no longer the viewport's backdrop (the first frame can lag). */
    fun waitForPicture(sc: ActivityScenario<DebugHostActivity>, timeoutMs: Long = 15_000) {
        val until = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < until) {
            val r = pictureRect(sc)
            if (!r.isEmpty && MarkupProbe.overlayOrigin.y > 0f) {
                val b = Screen.capture()
                val c = b.getPixel(((r.left + r.right) / 2).coerceIn(0, b.width - 1), ((r.top + r.bottom) / 2).coerceIn(0, b.height - 1))
                b.recycle()
                if (!PixelProbe.matches(c, BACKDROP_LIGHT, 6) && !PixelProbe.matches(c, BACKDROP_DARK, 6)) {
                    settle(300)
                    return
                }
            }
            SystemClock.sleep(200)
        }
        throw AssertionError("the picture did not reach the screen in $timeoutMs ms")
    }

    private const val BACKDROP_LIGHT: Int = 0xFFE4E4E4.toInt()
    private const val BACKDROP_DARK: Int = 0xFF0C0C0C.toInt()

    fun <T> onMain(sc: ActivityScenario<DebugHostActivity>, f: (ToolTestHostState) -> T): T {
        var r: Result<T>? = null
        sc.onActivity { r = runCatching { f(MarkupHostProbe.state!!) } }
        return r!!.getOrThrow()
    }

    fun find(tag: String, timeoutMs: Long = 3000): UiObject2 {
        val o = device.wait(Until.findObject(By.res(tag)), timeoutMs)
        assertNotNull("nothing tagged $tag on the screen", o)
        return o!!
    }

    fun tapTag(tag: String) {
        find(tag).click()
        settle(300)
    }

    /** The output rectangle on the screen, whole px. */
    fun pictureRect(sc: ActivityScenario<DebugHostActivity>): IntRect {
        val r = onMain(sc) { HostGeometry.pictureOnScreen(it) }
        return IntRect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())
    }

    /** Source px -> window px for the shown document. */
    fun sourceToWindow(sc: ActivityScenario<DebugHostActivity>): com.highsierralabs.photobench.core.model.Affine = onMain(sc) {
        val o = MarkupProbe.overlayOrigin
        it.sourceToScreen then com.highsierralabs.photobench.core.model.Affine.translate(o.x.toDouble(), o.y.toDouble())
    }

    /** The whole screen as presented. */
    fun screen(): Bitmap = Screen.capture()

    /** The picture's rectangle of the screen. */
    fun picture(sc: ActivityScenario<DebugHostActivity>): Bitmap {
        val r = pictureRect(sc)
        val full = Screen.capture()
        try {
            return Bitmap.createBitmap(full, r.left, r.top, r.width, r.height)
        } finally {
            full.recycle()
        }
    }

    /** The document exported as PNG at full size, decoded; the file is deleted. */
    fun export(state: ToolTestHostState, doc: EditDoc): Bitmap = runBlocking {
        val r = state.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG))
        assertTrue("the export failed: $r", r is ExportResult.Encoded)
        val f = (r as ExportResult.Encoded).file
        try {
            SavedFiles.decode(f.file)
        } finally {
            f.delete()
        }
    }

    data class Blob(val centroid: Vec2, val bounds: IntRect, val count: Int)

    fun blob(b: Bitmap, colour: Int, region: IntRect? = null, tol: Int = TOL): Blob? {
        val c = PixelProbe.centroidOf(b, colour, tol, region) ?: return null
        return Blob(c, PixelProbe.boundsOf(b, colour, tol, region)!!, PixelProbe.countOf(b, colour, tol, region))
    }

    /** Pixels of colour (within 40) on the screen now, in region. */
    fun countOnScreen(colour: Int, region: IntRect? = null): Int {
        val b = Screen.capture()
        try {
            return PixelProbe.countOf(b, colour, 40, region)
        } finally {
            b.recycle()
        }
    }

    /** A tap with a real down and up (not `input tap`, whose two events share a time and read as a cancel). */
    fun tapAt(p: Vec2) {
        com.highsierralabs.photobench.testing.InputInjector.drag(listOf(p, p), 60, 60)
        settle(300)
    }

    private fun injectTouch(down: Long, action: Int, p: Vec2) {
        val e = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.x.toFloat(), p.y.toFloat(), 0)
        e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        check(instr.uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    /**
     * One finger along [path] in [durationMs] at [rateHz] moves a second, then held still at the last point while [whileHeld]
     * runs (after [holdMs]), then lifted. The lift is always sent, also when [whileHeld] throws (AGENTS.md I-10).
     */
    fun <T> held(path: List<Vec2>, durationMs: Long, rateHz: Int, holdMs: Long = 600, whileHeld: () -> T): T {
        require(path.size >= 2 && rateHz > 0)
        val down = SystemClock.uptimeMillis()
        injectTouch(down, android.view.MotionEvent.ACTION_DOWN, path[0])
        try {
            val steps = maxOf(1, (durationMs * rateHz / 1000).toInt())
            for (i in 1..steps) {
                val at = down + durationMs * i / steps
                SystemClock.sleep(maxOf(0, at - SystemClock.uptimeMillis()))
                val f = i.toDouble() * (path.size - 1) / steps
                val j = minOf(f.toInt(), path.size - 2)
                injectTouch(down, android.view.MotionEvent.ACTION_MOVE, path[j] + (path[j + 1] - path[j]) * (f - j))
            }
            SystemClock.sleep(holdMs)
            return whileHeld()
        } finally {
            injectTouch(down, android.view.MotionEvent.ACTION_UP, path.last())
        }
    }

    /** A point of the picture on the window, by fractions of its rectangle. */
    fun inPicture(sc: ActivityScenario<DebugHostActivity>, fx: Double, fy: Double): Vec2 {
        val r = pictureRect(sc)
        return Vec2(r.left + fx * r.width, r.top + fy * r.height)
    }

    fun history(sc: ActivityScenario<DebugHostActivity>): Int = onMain(sc) { it.historySize }

    /** Palette indices (ui/common MarkPalette). */
    const val RED_I: Int = 2
    const val GREEN_I: Int = 5
    const val BLUE_I: Int = 6
    const val MAGENTA_I: Int = 7

    fun mark(state: ToolTestHostState, id: Long): Mark? = state.session.committed.marks.firstOrNull { it.id == id }

    /** A mark's local point on the window. */
    fun markOnWindow(sc: ActivityScenario<DebugHostActivity>, m: Mark, local: Vec2 = Vec2.ZERO): Vec2 =
        (m.affine then sourceToWindow(sc)).mapPoint(local)

    fun rectAround(p: Vec2, r: Double): IntRect = IntRect((p.x - r).toInt(), (p.y - r).toInt(), (p.x + r).toInt(), (p.y + r).toInt())

    @Suppress("unused")
    fun toRect(r: RectD): IntRect = IntRect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt())

    /** For looking at a failure: the bitmap as PNG at /data/local/tmp/photobench-t06-<name>.png (pull it with device.mjs). */
    fun dump(name: String, b: Bitmap) {
        runCatching {
            val f = java.io.File(instr.targetContext.cacheDir, "t06-dump-$name.png")
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            com.highsierralabs.photobench.testing.DeviceShell.writeFile("/data/local/tmp/photobench-t06-$name.png", f)
            f.delete()
        }
    }
}
