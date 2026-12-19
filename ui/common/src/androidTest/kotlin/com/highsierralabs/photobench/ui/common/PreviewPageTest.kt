package com.highsierralabs.photobench.ui.common

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * ED-10, the Preview page (architecture.md §12.3), on the debug host's preview scene over testing's FakeImaging:
 * (a) an edited picture (a quarter turn and a crop) at fit agrees with its output painted and reduced to the screen, the
 * system bars are hidden, the region renderer was asked for the whole output at the saved picture's scale; (b) on a 1 px
 * checker, double-tap goes to 100% and back to fit, a pinch stops at 4x, and the screen shows each pixel as a 4 x 4
 * square; (c) a rotation keeps it open, back at fit; (d) Back calls onClose, the page goes and the bars come back.
 */
@RunWith(AndroidJUnit4::class)
class PreviewPageTest {
    private val instr = InstrumentationRegistry.getInstrumentation()

    private fun launch(doc: String): ActivityScenario<DebugHostActivity> {
        PreviewSceneProbe.open = false
        PreviewSceneProbe.closed = 0
        PreviewDebug.startView = null
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "preview").putExtra("pb.doc", doc).putExtra("pb.open", "true").putExtra("pb.theme", "light")
        return ActivityScenario.launch(intent)
    }

    /** Open, the notice dismissed, a region shown for the view as it stands. */
    private fun waitSettled(what: String, regionsBefore: Int = -1) {
        assertTrue("$what: the page did not open", V12Input.waitFor { PreviewDebug.open && PreviewDebug.view != null })
        if (V12Input.dismissFullScreenNotice()) TestReport.line("T13 preview: dismissed the system's full-screen notice")
        assertTrue("$what: no region was shown", V12Input.waitFor { PreviewDebug.region != null && PreviewDebug.regionsShown > regionsBefore })
        instr.waitForIdleSync()
        Thread.sleep(600)
    }

    private fun barsVisible(scenario: ActivityScenario<DebugHostActivity>): Boolean {
        var v = true
        scenario.onActivity { a -> v = ViewCompat.getRootWindowInsets(a.window.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true }
        return v
    }

    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    private fun channelDiff(a: Int, b: Int): Int = maxOf(
        abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)), abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)), abs((a and 0xFF) - (b and 0xFF)),
    )

    /** Review finding 3: the sharp region replaces the base where it covers it, so a 50% white reads 50% over black, not 75%. */
    @Test
    fun aTranslucentPictureIsCompositedOnce() {
        launch("translucent").use {
            waitSettled("translucent")
            val zoom = PreviewDebug.zoom!!
            val m = zoom.contentToScreen(PreviewDebug.view!!)
            val cx = m.mapX(800.0, 600.0).roundToInt()
            val cy = m.mapY(800.0, 600.0).roundToInt()
            val lumas = shot { b -> listOf(-200, 0, 200).map { d -> V12Input.luma(b.getPixel(cx + d, cy + d / 2)) } }
            TestReport.line("T13 preview translucent: luma $lumas with a region shown (50% white over black reads about 128; twice composited about 191)")
            for (l in lumas) assertTrue("50% white reads luma $l: the region is composited over the base", l in 110..150)
            UiDevice.getInstance(instr).pressBack()
            assertTrue(V12Input.waitFor { !PreviewDebug.open })
        }
    }

    @Test
    fun fitAgreesWithOutputSquaresAt4xBackCloses() {
        // (a) The edited picture at fit.
        launch("edited").use { scenario ->
            waitSettled("edited")
            val zoom = PreviewDebug.zoom!!
            val view = PreviewDebug.view!!
            val doc = PreviewSceneProbe.doc!!
            val imaging = PreviewSceneProbe.imaging!!
            assertTrue("not at fit when opened: $view", zoom.isFit(view))
            assertFalse("the system bars are showing while the preview is open", barsVisible(scenario))

            // The region asked for: the whole output, capped at the saved picture's own scale (fit here is 1.8 > 1).
            val out = doc.outputPixelSize()
            val call = imaging.regionCalls.last()
            TestReport.line("T13 preview region call: ${call.frame} ${call.frameRect} scale=${call.scale} (fit ${zoom.fitScale})")
            assertEquals(ToolFrame.OUTPUT, call.frame)
            assertEquals(RectD(0.0, 0.0, out.width.toDouble(), out.height.toDouble()), call.frameRect)
            assertEquals(minOf(zoom.fitScale, 1.0), call.scale, 1e-9)

            // The screen against the output painted at the fit scale (the ED-7 comparison, reduced to the screen).
            val m = zoom.contentToScreen(view)
            val left = m.mapX(0.0, 0.0).roundToInt()
            val top = m.mapY(0.0, 0.0).roundToInt()
            val w = (out.width * m.sx).roundToInt()
            val h = (out.height * m.sy).roundToInt()
            val ref = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            runBlocking {
                val p = imaging.loadPreview(doc.source, doc.sourceSize.longSide)
                imaging.paint(Canvas(ref), doc, p, ToolFrame.OUTPUT, Affine.scale(m.sx))
                p.release()
            }
            val (off, total) = shot { b ->
                assertEquals("the page does not fill the screen", zoom.viewport.width, b.width)
                var off = 0
                var n = 0
                for (y in 2 until h - 2 step 3) for (x in 2 until w - 2 step 3) {
                    n++
                    if (channelDiff(b.getPixel(left + x, top + y), ref.getPixel(x, y)) > 64) off++
                }
                // Backdrop above and below the picture.
                assertTrue("not black above the picture", V12Input.luma(b.getPixel(left + w / 2, top - 4)) < 8)
                off to n
            }
            ref.recycle()
            TestReport.line("T13 preview fit: ${w}x$h at ($left,$top), $off of $total sampled px differ by more than 64")
            assertTrue("the preview at fit is not the output: $off of $total px differ", off <= total / 100)

            // (d) One back gesture closes it (M10: with the bars hidden, the first edge swipe must not only show them):
            // onClose, the page gone, the bars back.
            val vh = zoom.viewport.height.toDouble()
            val edge = V12Input.Finger(Vec2(1.0, vh * 0.55))
            edge.moveTo(Vec2(450.0, vh * 0.55), 250, 15)
            edge.up()
            assertTrue("one back gesture did not close the page", V12Input.waitFor(3000) { !PreviewSceneProbe.open && !PreviewDebug.open })
            assertEquals("onClose calls", 1, PreviewSceneProbe.closed)
            assertTrue("the system bars did not come back", V12Input.waitFor { barsVisible(scenario) })
            assertEquals("the document changed", doc, PreviewSceneProbe.doc)
        }

        // (b) The 1 px checker: double-tap both ways, a pinch to the 4x limit, pixels as 4 x 4 squares.
        launch("checker").use { scenario ->
            waitSettled("checker")
            val zoom = PreviewDebug.zoom!!
            val centre = Vec2(zoom.viewport.width / 2.0 + 0.3, zoom.viewport.height / 2.0 + 0.7)
            assertTrue(zoom.isFit(PreviewDebug.view!!))
            V12Input.doubleTap(centre)
            assertTrue("double-tap did not go to 100%: ${PreviewDebug.view}", V12Input.waitFor { abs(PreviewDebug.view!!.scale - 1.0) < 1e-9 })
            Thread.sleep(400)
            V12Input.doubleTap(centre)
            assertTrue("double-tap did not go back to fit: ${PreviewDebug.view}", V12Input.waitFor { zoom.isFit(PreviewDebug.view!!) })
            Thread.sleep(400)
            V12Input.doubleTap(centre)
            assertTrue(V12Input.waitFor { abs(PreviewDebug.view!!.scale - 1.0) < 1e-9 })
            Thread.sleep(400)
            val before = PreviewDebug.regionsShown
            InputInjector.pinch(centre, 200.0, 1000.0, 500)
            assertTrue("the pinch did not stop at 4x: ${PreviewDebug.view}", V12Input.waitFor { abs(PreviewDebug.view!!.scale - 4.0) < 1e-9 })
            waitSettled("checker 4x", before)
            val call = PreviewSceneProbe.imaging!!.regionCalls.last()
            assertEquals("the region at 4x is not at the saved picture's own scale", 1.0, call.scale, 1e-9)
            // Each saved pixel a 4 x 4 square: runs of 4 along rows, and nothing between black and white (a filtered
            // draw at 4x also gives runs of 4 once thresholded, but every pixel at a block's edge is a grey).
            val rows = shot { b ->
                listOf(300, b.height / 2, b.height - 300).map { y ->
                    V12Input.runs(b, y, 40, b.width - 40) to (40 until b.width - 40).count { x -> V12Input.luma(b.getPixel(x, y)) in 24..231 }
                }
            }
            for ((i, rm) in rows.withIndex()) {
                val (r, mid) = rm
                val inner = r.drop(1).dropLast(1)
                TestReport.line("T13 preview 4x row $i: ${inner.size} runs, lengths ${inner.toSortedSet()}, $mid grey px")
                assertTrue("row $i: pixels are not 4 px squares: ${inner.toSortedSet()}", inner.size > 100 && inner.all { it == 4 })
                assertTrue("row $i: $mid px are grey: the pixels are drawn filtered, not as squares", mid <= 10)
            }

            // (c) A rotation keeps it open and goes back to fit.
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            assertTrue("not landscape after the turn", V12Input.waitFor(8000) {
                val z = PreviewDebug.zoom
                z != null && z.viewport.width > z.viewport.height && PreviewDebug.view != null
            })
            Thread.sleep(500)
            val z2 = PreviewDebug.zoom!!
            TestReport.line("T13 preview after rotation: open=${PreviewSceneProbe.open} viewport=${z2.viewport} view=${PreviewDebug.view}")
            assertTrue("the page closed on rotation", PreviewSceneProbe.open && PreviewDebug.open)
            assertTrue("not back at fit after rotation", z2.isFit(PreviewDebug.view!!))
            // The back key closes it too.
            UiDevice.getInstance(instr).pressBack()
            assertTrue("the back key did not close the page", V12Input.waitFor { !PreviewSceneProbe.open && !PreviewDebug.open })
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }
}
