package com.highsierralabs.photobench

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.feature.markup.MarkKind
import com.highsierralabs.photobench.feature.markup.MarkupTags
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.LoupeDefaults
import com.highsierralabs.photobench.ui.common.LoupeInsets
import com.highsierralabs.photobench.ui.common.LoupePlacement
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Version 1.2's end-to-end cases (T10 M11): the Preview (ED-10), the crop loupe (ED-11) and cut-then-confirm (JN-9) through
// the installed app, with the real AndroidImaging bound by the app. Generated pictures only, made in code.

private object V12 {
    const val CHECKER_W = 6000
    const val CHECKER_H = 4000

    /** The join's tags this file uses beyond JoinT (feature/join's JoinTags strings, T07 §4). */
    const val JOIN_PREVIEW = "join.preview"
    const val JOIN_UNDO = "join.undo"
    const val JOIN_REDO = "join.redo"
    const val CUT_CANCEL = "join.cut.cancel"
    const val CUT_APPLY = "join.cut.apply"

    /** The Preview page's tags (ui/common PreviewTags). */
    const val PREVIEW_PAGE = "pb.preview"

    fun luma(argb: Int): Int = (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1000

    fun white(argb: Int): Boolean = ((argb shr 16) and 0xFF) >= 248 && ((argb shr 8) and 0xFF) >= 248 && (argb and 0xFF) >= 248

    /** Mean luma of b over x0..x1 (exclusive), y0..y1 (exclusive). */
    fun meanLuma(b: Bitmap, x0: Int, x1: Int, y0: Int, y1: Int): Double {
        var s = 0L
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) { s += luma(b.getPixel(x, y)); n++ }
        return if (n == 0) Double.NaN else s.toDouble() / n
    }

    /**
     * A 6000 x 4000 (24.0 MP) JPEG of 1 px black and white squares, made in code once and kept in the app's cache between
     * runs. A perfect 1 px checker is one DCT coefficient per 8 x 8 block, so the JPEG is small and exact; any decode that
     * scales it down (the preview's sampled decode) gives a flat grey, so squares on screen come from a full-size region.
     */
    fun checkerJpeg(): ByteArray {
        val f = File(E2E.ctx.cacheDir, "pbtest_v12_checker_${CHECKER_W}x${CHECKER_H}_v1.jpg")
        if (!f.exists() || f.length() == 0L) {
            val b = Bitmap.createBitmap(CHECKER_W, CHECKER_H, Bitmap.Config.ARGB_8888)
            val even = IntArray(CHECKER_W) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
            val odd = IntArray(CHECKER_W) { if (it % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
            for (y in 0 until CHECKER_H) b.setPixels(if (y % 2 == 0) even else odd, 0, CHECKER_W, 0, y, CHECKER_W, 1)
            val tmp = File(f.path + ".part")
            tmp.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            b.recycle()
            check(tmp.renameTo(f))
        }
        return f.readBytes()
    }

    inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    /** The system's one-time "Viewing full screen" notice, the first time this package hides the bars: dismissed. */
    fun dismissFullScreenNotice() {
        E2E.device.wait(Until.findObject(By.text("Got it")), 2_500)?.let {
            it.click()
            E2E.settle(600)
            TestReport.line("T10 v1.2: dismissed the system's full-screen notice")
        }
    }

    /** Whether the status bar is visible on MainActivity's window (edge to edge; the Preview hides it). */
    fun statusBarVisible(): Boolean {
        val a = E2E.resumed() ?: throw AssertionError("no resumed MainActivity")
        return E2E.onMain { ViewCompat.getRootWindowInsets(a.window.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true }
    }

    fun waitUntil(timeoutMs: Long, what: String, cond: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return
            SystemClock.sleep(100)
        }
        if (!cond()) throw AssertionError("timed out waiting for $what")
    }

    fun enabled(tag: String): Boolean = E2E.find(tag).isEnabled
}

/** One finger held down through UiAutomation (screen px): down, eased moves, a hold, and the lift, always lifted. */
private class HeldFinger(start: Vec2) : AutoCloseable {
    private val downAt = SystemClock.uptimeMillis()
    var at: Vec2 = start
        private set
    private var up = false

    init { inject(MotionEvent.ACTION_DOWN, start) }

    private fun inject(action: Int, p: Vec2) {
        val e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, p.x.toFloat(), p.y.toFloat(), 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        check(E2E.instr.uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
        e.recycle()
    }

    /** To target in durationMs, eased out (a finger slows before it stops), 60 moves a second. */
    fun moveTo(target: Vec2, durationMs: Long) {
        val from = at
        val steps = maxOf(1, (durationMs * 60 / 1000).toInt())
        val t0 = SystemClock.uptimeMillis()
        for (i in 1..steps) {
            SystemClock.sleep(maxOf(0, t0 + durationMs * i / steps - SystemClock.uptimeMillis()))
            val t = i.toDouble() / steps
            val k = 1 - (1 - t) * (1 - t)
            at = from + (target - from) * k
            inject(MotionEvent.ACTION_MOVE, at)
        }
    }

    /** Stays put, with a move at the same place every 50 ms (as a resting finger reports). */
    fun hold(ms: Long) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(50)
            inject(MotionEvent.ACTION_MOVE, at)
        }
    }

    fun lift() {
        if (up) return
        up = true
        inject(MotionEvent.ACTION_UP, at)
    }

    override fun close() = lift()
}

/**
 * ED-10 and ED-11 through the app (T10 M11; architecture.md §12.3): a 24 MP checker shared in; geometry: a quarter turn,
 * then a held drag of the crop's left edge shows the loupe where LoupePlacement puts it for that finger, its light line at
 * its centre with the shaded outside of the box just left of the line and the inside just right; after the lift it is gone
 * and the crop is committed. Markup: a blue line. The Preview: full screen with the bars hidden, the picture's rectangle
 * with the output's aspect and the line on it; a double-tap and a pinch past 100% show the checker as squares of 2 to 4
 * screen px at full contrast (the real region renderer: the base preview alone is flat grey there); Back closes it, the bars
 * come back, the history is unchanged. Planted faults: the app's Services hand the features an Imaging whose OUTPUT paint
 * and region draw the unedited source (the Preview shows the source); the loupe's focus shifted by its line's width.
 */
@RunWith(AndroidJUnit4::class)
class EditorPreviewAndLoupeThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    /** The picture's box in screen px, from the viewport's capture: non-backdrop pixels on the rows at 30% and 70%. */
    private fun pictureBox(): android.graphics.Rect {
        val v = E2E.bounds(EditorTags.VIEWPORT)
        val b = E2E.capture(EditorTags.VIEWPORT)
        try {
            fun backdrop(p: Int) = PixelProbe.matches(p, E2E.BACKDROP_LIGHT, 6) || PixelProbe.matches(p, E2E.BACKDROP_DARK, 6)
            var l = b.width; var r = -1
            for (fy in listOf(0.3, 0.7)) {
                val y = (b.height * fy).toInt()
                for (x in 0 until b.width) if (!backdrop(b.getPixel(x, y))) { if (x < l) l = x; if (x > r) r = x }
            }
            var t = b.height; var bt = -1
            for (fx in listOf(0.3, 0.7)) {
                val x = (l + (r - l) * fx).toInt()
                for (y in 0 until b.height) if (!backdrop(b.getPixel(x, y))) { if (y < t) t = y; if (y > bt) bt = y }
            }
            assertTrue("no picture in the editor's viewport", r > l && bt > t)
            return android.graphics.Rect(v.left + l, v.top + t, v.left + r + 1, v.top + bt + 1)
        } finally {
            b.recycle()
        }
    }

    @Test
    fun turnedCroppedMarkedPreviewIsSharpPastActualSize() {
        val src = E2E.insert("v12_checker.jpg", V12.checkerJpeg(), "image/jpeg")
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR, 60_000)
        E2E.waitForPicture(EditorTags.VIEWPORT, 60_000)
        val density = E2E.ctx.resources.displayMetrics.density

        // ---- geometry: a quarter turn, then a held drag of the crop's left edge (ED-11) ----
        E2E.tap(EditorTags.tool("geometry"))
        E2E.settle(800)
        E2E.tap("pb.geometry.rotateRight")
        E2E.settle(1500)
        val turned = E2E.app().flowForTest!!.editor!!.history.present
        assertEquals("one quarter turn", 1, turned.geometry.quarterTurns)
        val pic = pictureBox()
        val vp = E2E.bounds(EditorTags.VIEWPORT)
        val start = Vec2(pic.left + 2.0, pic.exactCenterY().toDouble())
        val target = start + Vec2(pic.width() * 0.35, 0.0)
        val r = LoupeDefaults.Diameter.value * density / 2.0
        var cx = 0.0
        var cy = 0.0
        HeldFinger(start).use { f ->
            f.moveTo(target, 700)
            f.hold(700)
            E2E.instr.waitForIdleSync()
            SystemClock.sleep(300)
            // Where the loupe should be for this finger, in the viewport's own px (the overlay fills the viewport).
            val c = LoupePlacement.centre(
                vp.width().toFloat(), vp.height().toFloat(),
                Offset((f.at.x - vp.left).toFloat(), (f.at.y - vp.top).toFloat()), LoupeInsets.Zero,
                LoupeDefaults.Diameter.value * density, LoupeDefaults.FingerOffset.value * density,
            )
            cx = vp.left + c.x.toDouble()
            cy = vp.top + c.y.toDouble()
            V12.shot { b ->
                val y = (cy - 0.4 * r).roundToInt()
                val whites = ((cx - 0.8 * r).toInt()..(cx + 0.8 * r).toInt()).filter { V12.white(b.getPixel(it, y)) }
                assertTrue("no loupe while the crop's left edge is held: no light line near (${cx.toInt()}, ${cy.toInt()})", whites.isNotEmpty())
                val lineCentre = (whites.first() + whites.last()) / 2.0
                // The shade (the outside of the box) left of the line, the picture right of it: far and near the line.
                val half = 4.0 * density / 2.0 // the line's dark edge, half its width
                fun patch(dx0: Double, dx1: Double) = V12.meanLuma(b, (lineCentre + dx0).roundToInt(), (lineCentre + dx1).roundToInt(), (cy - 0.6 * r).roundToInt(), (cy - 0.2 * r).roundToInt())
                val farOut = patch(-0.75 * r, -0.45 * r)
                val farIn = patch(0.45 * r, 0.75 * r)
                val nearOut = patch(-(half + 6.5), -(half + 1.5))
                val nearIn = patch(half + 1.5, half + 6.5)
                TestReport.line(
                    String.format(
                        Locale.ROOT,
                        "T10 ED-11: finger (%.0f, %.0f), loupe centre (%.0f, %.0f), light line %d..%d (centre %.1f); luma outside far %.1f near %.1f, inside near %.1f far %.1f",
                        f.at.x, f.at.y, cx, cy, whites.first(), whites.last(), lineCentre, farOut, nearOut, nearIn, farIn,
                    ),
                )
                assertTrue("the loupe is not up and left of the finger", cx < f.at.x - 50 && cy < f.at.y - 50)
                assertEquals("the loupe's light line is not at its centre", cx, lineCentre, 3.0)
                assertTrue("the loupe does not show the shaded outside left of the line ($farOut against $farIn)", farOut < 0.8 * farIn)
                val span = farIn - farOut
                assertTrue("just left of the loupe's line is not the shaded outside of the box (the line is off the crop edge)", nearOut < farOut + 0.3 * span)
                assertTrue("just right of the loupe's line is not the inside of the box (the line is off the crop edge)", nearIn > farIn - 0.3 * span)
            }
        }
        E2E.settle(800)
        V12.shot { b ->
            val y = (cy - 0.4 * r).roundToInt()
            val whites = ((cx - 0.8 * r).toInt()..(cx + 0.8 * r).toInt()).count { V12.white(b.getPixel(it, y)) }
            assertEquals("a light line is still drawn where the loupe was after the lift", 0, whites)
        }
        val cropped = E2E.app().flowForTest!!.editor!!.history.present
        assertTrue("the edge drag committed no crop (${cropped.geometry.crop})", cropped.geometry.crop.left > 100.0)

        // ---- markup: a blue line in the upper part of the picture ----
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.LINE))
        E2E.tap(MarkupTags.COLOUR_PREFIX + 6)
        E2E.settle(800)
        val pm = pictureBox()
        InputInjector.drag(listOf(Vec2(pm.left + pm.width() * 0.2, pm.top + pm.height() * 0.2), Vec2(pm.left + pm.width() * 0.8, pm.top + pm.height() * 0.2)), 500, 60)
        E2E.settle(1000)
        E2E.device.pressBack() // closes the tool; the editor stays
        E2E.settle(1000)
        val flow = E2E.app().flowForTest!!.editor!!
        val doc = flow.history.present
        assertEquals("one line mark", 1, doc.marks.size)
        val historyBefore = SessionCodec.encodeEditHistory(flow.history)
        val out = doc.outputPixelSize()
        assertTrue("the bars are shown in the editor", V12.statusBarVisible())

        // ---- the Preview (ED-10) ----
        E2E.tap(EditorTags.PREVIEW)
        assertTrue("the Preview did not open", E2E.has(V12.PREVIEW_PAGE, 5000))
        V12.dismissFullScreenNotice()
        E2E.settle(2500)
        assertFalse("the status bar is shown while the Preview is open", V12.statusBarVisible())
        val blue = MarkPalette[6]
        V12.shot { b ->
            // The tall output fills the height at fit: the page's black shows at the left, top and bottom included, where
            // the status and navigation bars would be.
            assertTrue("the Preview does not cover the top of the screen", V12.luma(b.getPixel(3, 3)) < 8)
            assertTrue("the Preview does not cover the bottom of the screen", V12.luma(b.getPixel(3, b.height - 3)) < 8)
            val midY = b.height / 2
            val midX = b.width / 2
            val xs = (0 until b.width).filter { V12.luma(b.getPixel(it, midY)) > 12 }
            val ys = (0 until b.height).filter { V12.luma(b.getPixel(midX, it)) > 12 }
            assertTrue("no picture on the Preview", xs.isNotEmpty() && ys.isNotEmpty())
            val aspect = (xs.last() + 1 - xs.first()).toDouble() / (ys.last() + 1 - ys.first())
            val want = out.width.toDouble() / out.height
            val lines = PixelProbe.countOf(b, blue, 60, IntRect(0, 0, b.width, b.height))
            TestReport.line(String.format(Locale.ROOT, "T10 ED-10: Preview at fit: picture %d..%d x %d..%d, aspect %.4f, output %dx%d aspect %.4f, line px %d", xs.first(), xs.last(), ys.first(), ys.last(), aspect, out.width, out.height, want, lines))
            assertEquals("the Preview's picture does not have the output's aspect (is it the source?)", want, aspect, want * 0.01)
            assertTrue("the Preview does not show the line mark ($lines px of its colour)", lines > 100)
        }

        // A double-tap at the centre (to 100%) and a pinch out (stopped at 4x actual pixels).
        val centre = V12.shot { Vec2(it.width / 2.0, it.height / 2.0) }
        InputInjector.drag(listOf(centre, centre), 50, 60)
        SystemClock.sleep(90)
        InputInjector.drag(listOf(centre, centre), 50, 60)
        E2E.settle(1200)
        InputInjector.pinch(centre, 200.0, 1000.0, 600)
        E2E.settle(3000)
        V12.shot { b ->
            val x0 = (centre.x - 100).toInt()
            val y0 = (centre.y - 100).toInt()
            var dark = 0; var light = 0; var n = 0
            for (y in y0 until y0 + 200) for (x in x0 until x0 + 200) {
                val l = V12.luma(b.getPixel(x, y)); n++
                if (l < 60) dark++ else if (l > 195) light++
            }
            fun runs(horizontal: Boolean): List<Int> {
                val out2 = ArrayList<Int>()
                for (k in 0 until 5) {
                    var run = 0
                    var last: Boolean? = null
                    for (i in 0 until 200) {
                        val p = if (horizontal) b.getPixel(x0 + i, y0 + 40 * k + 20) else b.getPixel(x0 + 40 * k + 20, y0 + i)
                        val isLight = V12.luma(p) > 128
                        if (last == null || isLight == last) run++ else { out2 += run; run = 1 }
                        last = isLight
                    }
                }
                return out2.drop(1).sorted()
            }
            val h = runs(true)
            val v = runs(false)
            val hm = if (h.isEmpty()) 0 else h[h.size / 2]
            val vm = if (v.isEmpty()) 0 else v[v.size / 2]
            TestReport.line(String.format(Locale.ROOT, "T10 ED-10: zoomed: %.0f%% dark, %.0f%% light of 200x200 px at the centre; squares %d px across, %d px down (median runs of %d and %d)", 100.0 * dark / n, 100.0 * light / n, hm, vm, h.size, v.size))
            assertTrue("past 100% the checker is not sharp at the centre ($dark dark, $light light of $n): no detail from the region renderer", dark > n / 4 && light > n / 4)
            assertTrue("the saved pixels are not squares of 2 to 4 screen px (median runs $hm across, $vm down)", hm in 2..4 && vm in 2..4 && abs(hm - vm) <= 1)
        }

        E2E.device.pressBack()
        V12.waitUntil(5000, "the Preview to close") { !E2E.has(V12.PREVIEW_PAGE, 200) }
        E2E.settle(1000)
        E2E.find(EditorTags.ROOT)
        assertTrue("the bars did not come back after the Preview", V12.statusBarVisible())
        val after = E2E.app().flowForTest!!.editor!!
        assertEquals("the Preview changed the history", historyBefore, SessionCodec.encodeEditHistory(after.history))
        E2E.assertTop(Route.EDITOR)
    }
}

/**
 * ED-10 on a join and JN-9 through the app (T10 M11): three cards shared (red with a yellow band on its right edge, green,
 * blue); the join's Preview shows them in order and Back leaves the history unchanged. A held drag of the red card's seam
 * handle: the cards keep their places, the part to cut is darker; on the lift the X and the checkmark show and Preview and
 * Next are disabled; the X leaves the document as it was; a second drag and the checkmark trim the red card's right edge
 * (one history step), the row closes up; Undo gives the untrimmed join, Redo the trim; Next and Save as PNG: the file is
 * the trimmed layout's size and the band is gone. Planted fault: the checkmark trims the opposite edge.
 */
@RunWith(AndroidJUnit4::class)
class JoinPreviewAndCutThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    /** Half the widest "N px" cut label ("9999 px" at 14 sp plus 16 dp of padding is about 72 dp), with room. */
    private val LABEL_HALF_DP = 48.0

    private val red = TestPictures.RED
    private val yellow = TestPictures.YELLOW
    private val green = TestPictures.GREEN
    private val blue = TestPictures.BLUE

    private fun joinHistory(): History<JoinDoc> = E2E.app().flowForTest!!.join!!

    /** The seam between the red card (its band) and the green one, and the row's vertical middle, in screen px. */
    /** The colours, in order, along the screen's row y (one of the join's rows off its handles). */
    private fun rowOrder(y: Int): List<Int> = V12.shot { b ->
        val row = Bitmap.createBitmap(b, 0, y - 1, b.width, 3)
        try { E2E.colourOrder(row, listOf(red, yellow, green, blue)) } finally { row.recycle() }
    }

    /** A screen row four fifths of the way down the red card (off the handles, which sit at the middle). */
    private fun cardsRowY(): Int {
        val v = E2E.bounds(JoinT.VIEWPORT)
        val b = E2E.capture(JoinT.VIEWPORT)
        try {
            val mid = b.height / 2
            val redX = (0 until b.width).firstOrNull { PixelProbe.matches(b.getPixel(it, mid), red, 40) }
                ?: throw AssertionError("no red card on the join screen's middle row")
            val col = (0 until b.height).filter { PixelProbe.matches(b.getPixel(redX + 4, it), red, 40) }
            return v.top + col.first() + (col.last() - col.first()) * 4 / 5
        } finally {
            b.recycle()
        }
    }

    /** (the seam's x, the row's middle, a row four fifths of the way down the cards, off the handles), in screen px. */
    private fun seam(): Triple<Int, Int, Int> {
        val v = E2E.bounds(JoinT.VIEWPORT)
        val b = E2E.capture(JoinT.VIEWPORT)
        try {
            // The seam's handle pills sit on the middle row: read the seam on a row four fifths of the way down the cards.
            val mid = b.height / 2
            val redX = (0 until b.width).firstOrNull { PixelProbe.matches(b.getPixel(it, mid), red, 40) }
            assertTrue("no red card on the join screen's middle row", redX != null)
            val col = (0 until b.height).filter { PixelProbe.matches(b.getPixel(redX!! + 4, it), red, 40) }
            val y = col.first() + (col.last() - col.first()) * 4 / 5
            // The seam is the green card's left edge (its band, shaded or not, lies just left of it).
            val firstGreen = (0 until b.width).firstOrNull { PixelProbe.matches(b.getPixel(it, y), green, 40) } ?: -1
            assertTrue(
                "no green card right of the red one on the join screen (row $y of ${b.height}: " +
                    (0 until b.width step 24).joinToString(" ") { Integer.toHexString(b.getPixel(it, y)) } + ")",
                firstGreen > 0 && firstGreen > col.let { redX!! },
            )
            val seamX = firstGreen
            return Triple(v.left + seamX, v.top + (col.first() + col.last()) / 2, v.top + y)
        } finally {
            b.recycle()
        }
    }

    private fun pixel(x: Int, y: Int): Int = V12.shot { it.getPixel(x, y) }

    @Test
    fun previewThenCutDropCutApplyUndoRedoSave() {
        val a = E2E.insert("v12_join_a.png", Fixtures.encode(TestPictures.ruledCard(600, 400, red, yellow, 60, setOf("right")), FixtureFormat.PNG), "image/png")
        val g = E2E.card("v12_join_b", green)
        val bl = E2E.card("v12_join_c", blue)
        E2E.start(E2E.share(listOf(a, g, bl)))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.settle(1000)
        val start = joinHistory()
        val startText = SessionCodec.encodeJoinHistory(start)
        val original = start.present

        // ---- the Preview of the join (ED-10) ----
        E2E.tap(V12.JOIN_PREVIEW)
        assertTrue("the join's Preview did not open", E2E.has(V12.PREVIEW_PAGE, 5000))
        V12.dismissFullScreenNotice()
        E2E.settle(2000)
        val order = V12.shot { E2E.colourOrder(it, listOf(red, yellow, green, blue)) }
        TestReport.line("T10 ED-10 join: the Preview's middle row shows ${order.map { Integer.toHexString(it) }}")
        assertEquals("the join's Preview shows the cards in order (red, its band, green, blue)", listOf(red, yellow, green, blue), order)
        E2E.device.pressBack()
        V12.waitUntil(5000, "the join's Preview to close") { !E2E.has(V12.PREVIEW_PAGE, 200) }
        E2E.settle(800)
        assertEquals("the join's Preview changed its history", startText, SessionCodec.encodeJoinHistory(joinHistory()))

        // ---- a held seam drag: nothing moves, the part to cut is shaded (JN-9) ----
        val density = E2E.ctx.resources.displayMetrics.density
        val (seamX, midY, rowY) = seam()
        val handle = Vec2(seamX - 6.0 * density, midY.toDouble())
        val inBand = seamX - (3 * density).roundToInt()
        // Where the finger will rest, and what the screen draws over the cut part there besides the shade: the "N px" label,
        // centred on the dragged handle (which follows the finger), at most LABEL_HALF wide either side of it; and the
        // loupe, where LoupePlacement puts it for that finger. The red sample sits right of the label's reach, left of the
        // band, on a row the loupe does not cover.
        val fingerAt = handle + Vec2(-90.0 * density, 0.0)
        val bandLeft = V12.shot { b -> (0 until seamX).lastOrNull { !PixelProbe.matches(b.getPixel(it, rowY), yellow, 40) }?.plus(1) ?: seamX }
        val labelRight = fingerAt.x + LABEL_HALF_DP * density
        val inRed = ((labelRight + bandLeft - 2 * density) / 2).roundToInt()
        assertTrue("no room in the cut part between the label's reach ($labelRight) and the band ($bandLeft)", inRed > labelRight + 2 && inRed < bandLeft - 2 * density)
        val vp = E2E.bounds(JoinT.VIEWPORT)
        val loupe = LoupePlacement.centre(
            vp.width().toFloat(), vp.height().toFloat(), Offset((fingerAt.x - vp.left).toFloat(), (fingerAt.y - vp.top).toFloat()), LoupeInsets.Zero,
            LoupeDefaults.Diameter.value * density, LoupeDefaults.FingerOffset.value * density,
        )
        fun clearOfLoupe(x: Int) = Math.hypot(x - (vp.left + loupe.x).toDouble(), rowY - (vp.top + loupe.y).toDouble()) > (LoupeDefaults.Diameter.value / 2 + 6) * density
        assertTrue("the red sample ($inRed, $rowY) is under the loupe", clearOfLoupe(inRed))
        assertTrue("the band sample ($inBand, $rowY) is under the loupe", clearOfLoupe(inBand))
        val bandBefore = pixel(inBand, rowY)
        val redBefore = pixel(inRed, rowY)
        HeldFinger(handle).use { f ->
            f.moveTo(fingerAt, 700)
            f.hold(600)
            E2E.settle(300)
            val (seamDuring, _, _) = seam()
            val bandDuring = pixel(inBand, rowY)
            val redDuring = pixel(inRed, rowY)
            TestReport.line("T10 JN-9: held: finger x %.0f, label reach to %.0f, band from %d; seam at $seamX then $seamDuring; band (%d) %08x -> %08x, red (%d) %08x -> %08x".format(f.at.x, labelRight, bandLeft, inBand, bandBefore, bandDuring, inRed, redBefore, redDuring))
            assertTrue("the cards moved during the held drag (seam $seamX, now $seamDuring)", abs(seamDuring - seamX) <= 2)
            assertTrue("the part to cut is not darker during the drag (band)", V12.luma(bandDuring) < 0.75 * V12.luma(bandBefore))
            assertTrue("the part to cut is not darker during the drag (red)", V12.luma(redDuring) < 0.75 * V12.luma(redBefore))
        }
        E2E.settle(800)
        assertTrue("no X after the lift", E2E.has(V12.CUT_CANCEL, 3000))
        assertTrue("no checkmark after the lift", E2E.has(V12.CUT_APPLY, 1000))
        assertFalse("Preview is enabled while a cut is pending", V12.enabled(V12.JOIN_PREVIEW))
        assertFalse("Next is enabled while a cut is pending", V12.enabled(JoinT.NEXT))
        assertEquals("a pending cut changed the join's history", startText, SessionCodec.encodeJoinHistory(joinHistory()))

        // ---- X: nothing changes ----
        E2E.tap(V12.CUT_CANCEL)
        E2E.settle(800)
        assertFalse("the X left the cut's buttons on screen", E2E.has(V12.CUT_APPLY, 500))
        assertEquals("the X changed the join's history", startText, SessionCodec.encodeJoinHistory(joinHistory()))
        assertTrue("after the X the band is not as it was", PixelProbe.matches(pixel(inBand, rowY), bandBefore, 12))

        // ---- drag again, the checkmark: one step, the red card's right edge trimmed, the row closed up ----
        HeldFinger(handle).use { f ->
            f.moveTo(handle + Vec2(-60.0 * density, 0.0), 600)
            f.hold(300)
        }
        E2E.settle(800)
        assertTrue("no checkmark after the second drag", E2E.has(V12.CUT_APPLY, 3000))
        E2E.tap(V12.CUT_APPLY)
        V12.waitUntil(5000, "the checkmark's commit") { joinHistory().size == start.size + 1 }
        E2E.settle(1000)
        val trimmed = joinHistory().present
        val t0 = trimmed.cells[0].trim
        val cardsAfter = rowOrder(cardsRowY())
        TestReport.line("T10 JN-9: the checkmark: red card trim $t0, others ${trimmed.cells.drop(1).map { it.trim }}; canvas ${layout(original).canvas} -> ${layout(trimmed).canvas}; on screen ${cardsAfter.map { Integer.toHexString(it) }}")
        assertTrue("the checkmark did not trim the red card's right edge, the one dragged ($t0)", t0.right > 60 && t0.left == 0 && t0.top == 0 && t0.bottom == 0)
        assertTrue("the checkmark trimmed another card", trimmed.cells.drop(1).all { it.trim == Trim() })
        assertTrue("the row did not close up (canvas ${layout(trimmed).canvas})", layout(trimmed).canvas.width == layout(original).canvas.width - t0.right)
        assertFalse("the cut part is still on screen (the band)", yellow in cardsAfter)

        // ---- Undo, Redo ----
        E2E.tap(V12.JOIN_UNDO)
        E2E.settle(1000)
        assertEquals("Undo did not give the untrimmed join", original, joinHistory().present)
        assertTrue("after Undo the band is not back", yellow in rowOrder(cardsRowY()))
        E2E.tap(V12.JOIN_REDO)
        E2E.settle(1000)
        assertEquals("Redo did not give the trim back", trimmed, joinHistory().present)

        // ---- Next, Save: the file closes up as the trim says ----
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        val id = SaveFlow.save(png = true)
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(id))
        val bmp = SavedFiles.decode(file)
        try {
            val want = layout(trimmed).canvas
            val bandPx = PixelProbe.countOf(bmp, yellow, 40, IntRect(0, 0, bmp.width, bmp.height))
            val fileOrder = E2E.colourOrder(bmp, listOf(red, yellow, green, blue))
            TestReport.line("T10 JN-9: saved ${bmp.width}x${bmp.height} (the trimmed layout ${want.width}x${want.height}), band px $bandPx, order ${fileOrder.map { Integer.toHexString(it) }}")
            assertEquals("the saved file's width is not the trimmed layout's", want.width, bmp.width)
            assertEquals("the saved file's height is not the trimmed layout's", want.height, bmp.height)
            assertEquals("the cut band is in the saved file", 0, bandPx)
            assertEquals("the saved file's cards", listOf(red, green, blue), fileOrder)
            // The red card keeps its left edge: red from the first column.
            assertTrue("the saved file does not start with the red card's left edge", PixelProbe.matches(bmp.getPixel(0, bmp.height / 2), red, 40))
        } finally {
            bmp.recycle()
            file.delete()
        }
    }
}
