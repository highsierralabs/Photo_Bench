package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.toRectF
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import android.os.Debug
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.math.max

/**
 * Self-test of the region renderer's contract code (version 1.2, M10): RenderedRegion.layout, draw and release, the
 * default body renderRegionByPainting, and testing's FakeImaging. T04's real renderer is not tested here.
 */
@RunWith(AndroidJUnit4::class)
class RegionRenderTest {
    /** Draws a magenta square at source (100, 100) .. (140, 140) whatever the marks: proves the marks go through the same map. */
    private object SquarePainter : MarkPainter {
        private val paint = Paint().apply { color = MAGENTA; isAntiAlias = false }
        override fun draw(canvas: Canvas, marks: List<Mark>, sourceToCanvas: Affine) {
            val r = sourceToCanvas.mapRect(RectD(100.0, 100.0, 140.0, 140.0))
            canvas.drawRect(r.toRectF(), paint)
        }
        override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? = null
    }

    private val card: Bitmap = TestPictures.card(600, 400)
    private val ref = SourceRef.File("s-test/src-01.jpg", PictureFormat.JPEG, IntSize(600, 400), 1, null, "image/jpeg")
    private val imaging = FakeImaging({ card }, SquarePainter)

    /** A quarter turn, a 2.5 degree straighten, a crop and a scale of 0.5: output 150 x 200. */
    private val doc = EditDoc(ref, Geometry(1, false, 2.5, RectD(50.0, 100.0, 350.0, 500.0), false), 0.5, 0.5)

    private fun paintWhole(frame: ToolFrame, size: IntSize, frameToCanvas: Affine): Bitmap = runBlocking {
        val out = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val preview = imaging.loadPreview(doc.source, 600)
        imaging.paint(Canvas(out), doc, preview, frame, frameToCanvas)
        preview.release()
        out
    }

    private fun channelDiff(a: Int, b: Int): Int = maxOf(
        abs(Argb.alpha(a) - Argb.alpha(b)), abs(Argb.red(a) - Argb.red(b)), abs(Argb.green(a) - Argb.green(b)), abs(Argb.blue(a) - Argb.blue(b)),
    )

    /**
     * Every region pixel equals the reference's pixel at (x + dx, y + dy) within [tolerance] a channel, or is transparent
     * where the reference has none; at most [allowedOff] pixels may differ more (the unsmoothed edge of a straightened
     * picture may fall a pixel either way).
     */
    private fun assertSamePixels(what: String, region: Bitmap, whole: Bitmap, dx: Int, dy: Int, tolerance: Int = 2, allowedOff: Int = 0) {
        var worst = 0
        var off = 0
        var at = ""
        for (y in 0 until region.height) for (x in 0 until region.width) {
            val wx = x + dx
            val wy = y + dy
            val expected = if (wx in 0 until whole.width && wy in 0 until whole.height) whole.getPixel(wx, wy) else 0
            val d = channelDiff(region.getPixel(x, y), expected)
            if (d > tolerance) off++
            if (d > worst) { worst = d; at = "($x, $y): ${Integer.toHexString(region.getPixel(x, y))} vs ${Integer.toHexString(expected)}" }
        }
        TestReport.line("REGION $what: ${region.width}x${region.height}, $off px off by more than $tolerance, worst $worst")
        assertTrue("$what: $off px off by more than $tolerance (allowed $allowedOff), worst $worst at $at", off <= allowedOff)
    }

    @Test
    fun layoutCoversTheRequest() {
        val a = RenderedRegion.layout(RectD(10.25, 20.5, 110.25, 70.5), 2.0)
        assertEquals(IntSize(200, 100), a.size)
        assertEquals(2.0, a.scale, 0.0)
        assertEquals(RectD(10.25, 20.5, 110.25, 70.5), a.frameRect)

        val b = RenderedRegion.layout(RectD(0.0, 0.0, 10.1, 3.0), 1.0)
        assertEquals(IntSize(11, 3), b.size)
        assertEquals(11.0, b.frameRect.right, 1e-12)

        // Whole up to rounding: not a pixel more.
        assertEquals(IntSize(300, 300), RenderedRegion.layout(RectD(0.0, 0.0, 0.1 * 3000, 300.0), 1.0).size)

        val c = RenderedRegion.layout(RectD(0.0, 0.0, 10_000.0, 100.0), 1.0)
        assertTrue("$c", c.size.width <= RenderedRegion.MAX_SIDE && c.size.height <= RenderedRegion.MAX_SIDE)
        assertTrue("$c", c.size.width >= RenderedRegion.MAX_SIDE - 8)
        assertTrue("$c", c.scale < 1.0 && c.frameRect.width >= 10_000.0 - 1e-6 && c.frameRect.height >= 100.0)
        assertEquals(c.size.width.toDouble(), c.frameRect.width * c.scale, 1e-6)

        val m = c.frameToBitmap.mapRect(c.frameRect)
        assertEquals(0.0, m.left, 1e-6)
        assertEquals(0.0, m.top, 1e-6)
        assertEquals(c.size.width.toDouble(), m.right, 1e-6)
        assertEquals(c.size.height.toDouble(), m.bottom, 1e-6)
        assertTrue(c.bitmapToFrame.approxEquals(c.frameToBitmap.inverse()!!, 1e-9))

        for ((r, s) in listOf(RectD(0.0, 0.0, 0.0, 5.0) to 1.0, RectD(0.0, 0.0, 5.0, 5.0) to 0.0, RectD(0.0, 0.0, 5.0, 5.0) to Double.NaN,
            RectD(0.0, 0.0, Double.POSITIVE_INFINITY, 5.0) to 1.0, RectD(0.0, 0.0, 5.0, 5.0) to -1.0)) {
            try {
                RenderedRegion.layout(r, s)
                fail("layout($r, $s) was accepted")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun regionHasThePixelsPaintGivesThatRectangle() = runBlocking {
        val out = doc.outputPixelSize()
        assertEquals(IntSize(150, 200), out)

        // OUTPUT at scale 1, inside the picture, then over its bottom-right edge (transparent beyond the output rectangle).
        val whole1 = paintWhole(ToolFrame.OUTPUT, out, Affine.IDENTITY)
        // The rectangle holds the mark (near output (119, 12)) and the top edge.
        val r1 = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(80.0, 0.0, 140.0, 80.0), 1.0)
        assertEquals(IntSize(60, 80), r1.size)
        assertEquals(ToolFrame.OUTPUT, r1.frame)
        assertSamePixels("OUTPUT 1x", r1.bitmap, whole1, 80, 0)
        assertTrue("the mark in the region", PixelProbe.countOf(r1.bitmap, MAGENTA, 8) > 50)
        val edge = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(140.0, 190.0, 160.0, 210.0), 1.0)
        assertSamePixels("OUTPUT over the edge", edge.bitmap, whole1, 140, 190)
        assertEquals(0, edge.bitmap.getPixel(15, 15))
        assertTrue("the square mark is in the reference", PixelProbe.countOf(whole1, MAGENTA, 8) > 50)

        // OUTPUT at scale 2: the same rectangle of the whole frame painted at 2x.
        val whole2 = paintWhole(ToolFrame.OUTPUT, IntSize(300, 400), Affine.scale(2.0))
        val r2 = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(80.0, 0.0, 140.0, 80.0), 2.0)
        assertEquals(IntSize(120, 160), r2.size)
        assertSamePixels("OUTPUT 2x", r2.bitmap, whole2, 160, 0)
        val sq = PixelProbe.countOf(whole2, MAGENTA, 8)
        assertTrue("the mark at 2x: $sq", sq > 4 * 50)

        // TURNED, unclipped (the straightened picture's top-left corner pokes above the frame, near (13, -8)), reaching
        // past the frame's top-left corner: the reference is painted 20 px in, so it holds that corner too.
        val turned = doc.geometry.turnedFrameSize(doc.sourceSize)
        val wholeT = paintWhole(ToolFrame.TURNED, IntSize(turned.width + 40, turned.height + 40), Affine.translate(20.0, 20.0))
        val rt = imaging.renderRegion(doc, ToolFrame.TURNED, RectD(-20.0, -20.0, 180.0, 180.0), 1.0)
        // Seen on the phone AVD: 2 of 40,000 px differ, on the straightened picture's unsmoothed left edge (the same map,
        // a different bitmap size): a few edge pixels are allowed, never more than 8.
        assertSamePixels("TURNED", rt.bitmap, wholeT, 0, 0, allowedOff = 8)
        assertEquals("nothing at frame (-18, -18)", 0, rt.bitmap.getPixel(2, 2))
        assertTrue("the picture above the frame (unclipped)", Argb.alpha(rt.bitmap.getPixel(33 + 5, 12 + 4)) > 0 || Argb.alpha(rt.bitmap.getPixel(33, 12)) > 0)
        assertTrue("the mark in TURNED", PixelProbe.countOf(wholeT, MAGENTA, 8) > 1000)

        // The default asked for a preview no larger than the source and at least what the scale needs.
        val asked = imaging.previewRequests
        assertTrue("$asked", asked.all { it in 1..600 })
        assertEquals(4, imaging.regionCalls.size)
        listOf(r1, edge, r2, rt).forEach { it.release() }
    }

    @Test
    fun drawPutsTheRegionWherePaintPutsItAndReleaseStopsIt() = runBlocking {
        val region = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(30.0, 40.0, 90.0, 120.0), 1.0)
        val px = region.bitmap

        // Unfiltered at 4x: each region pixel is a 4 x 4 square of its own colour.
        val f4 = Affine.scale(4.0) then Affine.translate(7.0, 9.0)
        val big = Bitmap.createBitmap(4 * 150 + 20, 4 * 200 + 20, Bitmap.Config.ARGB_8888)
        region.draw(Canvas(big), f4, filter = false)
        var worst = 0
        for (j in 0 until px.height step 3) for (i in 0 until px.width step 3) for (dy in 0..3) for (dx in 0..3) {
            val p = f4.mapPoint(com.highsierralabs.photobench.core.model.Vec2(30.0 + i, 40.0 + j))
            worst = max(worst, channelDiff(big.getPixel(p.x.toInt() + dx, p.y.toInt() + dy), px.getPixel(i, j)))
        }
        assertTrue("4x squares: worst channel difference $worst", worst <= 1)
        assertEquals("nothing left of the region", 0, big.getPixel(4 * 30 + 7 - 1, 4 * 60 + 9))

        // Filtered at 1x with a whole-pixel offset: the pixels land where paint puts them.
        val f1 = Affine.translate(5.0, 6.0)
        val at1 = Bitmap.createBitmap(170, 220, Bitmap.Config.ARGB_8888)
        region.draw(Canvas(at1), f1, filter = true)
        val painted = paintWhole(ToolFrame.OUTPUT, IntSize(170, 220), f1)
        val back = Bitmap.createBitmap(at1, 35, 46, 60, 80)
        assertSamePixels("drawn at 1x", back, painted, 35, 46)

        assertFalse(region.isReleased)
        region.release()
        region.release()
        assertTrue(region.isReleased)
        assertTrue(px.isRecycled)
        val after = Bitmap.createBitmap(170, 220, Bitmap.Config.ARGB_8888)
        region.draw(Canvas(after), f1, filter = true)
        assertEquals("a draw after release draws nothing", 0, PixelProbe.countOf(after, 0, 0).let { 170 * 220 - it })
    }

    /** v1.6 (T00 M16): the fake's areas: where the geometry puts them, grey under Solid (D-43), under the marks, winding filled. */
    @Test
    fun theFakePaintsAreasFlatBetweenThePictureAndTheMarks() = runBlocking {
        val solid = Cover(1, CoverKind.BAR, Vec2(300.0, 200.0), 80.0, 20.0, 0.0, emptyList(), CoverEffect.Solid(CYAN))
        val blurred = Cover(2, CoverKind.SQUARE, Vec2(300.0, 200.0), 50.0, 50.0, 0.0, emptyList(), CoverEffect.Gaussian(1))
        val underMark = Cover(3, CoverKind.CIRCLE, Vec2(120.0, 120.0), 40.0, 40.0, 0.0, emptyList(), CoverEffect.Solid(CYAN))
        val pentagram = CoverGeometry.freehand(4, List(5) { i -> Vec2(480 + 60 * kotlin.math.sin(4 * Math.PI * i / 5), 100 - 60 * kotlin.math.cos(4 * Math.PI * i / 5)) }, 600, CoverEffect.Solid(CYAN))!!
        // A quarter turn clockwise: source (x, y) is output (400 - y, x).
        val turned = EditDoc(ref, Geometry(1, false, 0.0, RectD(0.0, 0.0, 400.0, 600.0)), covers = listOf(solid, blurred, underMark, pentagram))
        val region = imaging.renderRegion(turned, ToolFrame.OUTPUT, RectD(0.0, 0.0, 400.0, 600.0), 1.0)
        val plain = imaging.renderRegion(turned.copy(covers = emptyList()), ToolFrame.OUTPUT, RectD(0.0, 0.0, 400.0, 600.0), 1.0)
        fun at(r: RenderedRegion, x: Int, y: Int) = r.bitmap.getPixel(400 - y, x)
        assertEquals("a Solid made first is above a blurred area made later", CYAN, at(region, 300, 200))
        assertEquals("the bar's end", CYAN, at(region, 375, 200))
        assertEquals("the blurred square beside the bar", FakeImaging.COVER_GREY, at(region, 300, 240))
        assertEquals("the mark is above the area", MAGENTA, at(region, 120, 120))
        assertEquals("the area beside the mark", CYAN, at(region, 120, 90))
        assertEquals("no hole in a self-crossing outline", CYAN, at(region, 480, 100))
        for ((x, y) in listOf(300 to 260, 375 to 230, 120 to 165, 480 to 170)) assertEquals("untouched at $x, $y", at(plain, x, y), at(region, x, y))
        region.release()
        plain.release()
    }

    @Test
    fun aCancelledRequestIsRecordedAndLeavesNothing() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        imaging.regionGate = gate
        val older = async { imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(0.0, 0.0, 50.0, 50.0), 1.0) }
        withTimeout(5_000) { while (imaging.regionCalls.isEmpty()) yield() }
        older.cancel()
        older.join()
        assertTrue(older.isCancelled)
        assertEquals(1, imaging.cancelledRegions.size)
        assertEquals("nothing was rendered for it", 0, imaging.previewRequests.size)

        gate.complete(Unit)
        val newer = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(0.0, 0.0, 50.0, 50.0), 1.0)
        assertEquals(IntSize(50, 50), newer.size)
        assertEquals(1, imaging.cancelledRegions.size)
        assertEquals(2, imaging.regionCalls.size)
        newer.release()
    }

    /** A dispatcher the test drives by hand: what is dispatched waits in a queue until the test runs it. */
    private class ManualDispatcher : CoroutineDispatcher() {
        private val queue = LinkedBlockingQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.add(block)
        }
        fun awaitQueued(timeoutMs: Long): Boolean {
            val end = System.nanoTime() + timeoutMs * 1_000_000
            while (queue.isEmpty() && System.nanoTime() < end) Thread.sleep(2)
            return queue.isNotEmpty()
        }
        fun runNext(timeoutMs: Long): Boolean = (queue.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: return false).run().let { true }
    }

    /**
     * v1.2 review, finding 11: the default body made its region on Dispatchers.Default and handed it back to the caller's
     * dispatcher. A caller cancelled after the region was finished and before it resumed lost the result (withContext
     * throws CancellationException and drops the value), so nobody released the bitmap. The caller here runs on a
     * dispatcher the test steps by hand, so the cancel falls exactly in that gap.
     */
    @Test
    fun aRegionFinishedAsItsCallerIsCancelledIsReleased() {
        val manual = ManualDispatcher()
        val scope = CoroutineScope(manual + Job())
        val rect = RectD(0.0, 0.0, 150.0, 200.0)   // at scale 10: 1500 x 2000 px, 12 MB of native memory
        val bitmapBytes = 1500L * 2000 * 4
        val before = Debug.getNativeHeapAllocatedSize()
        val call = scope.async { imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, 10.0) }

        assertTrue("the call started", manual.runNext(5_000))
        // The region is finished on Default; its delivery to the caller is queued and not yet run.
        assertTrue("the region was finished and queued for delivery", manual.awaitQueued(15_000))
        val held = Debug.getNativeHeapAllocatedSize() - before
        TestReport.line("REGION cancel: held $held bytes with the region finished and undelivered")
        assertTrue("the probe sees the region's bitmap ($held of $bitmapBytes bytes)", held >= bitmapBytes * 9 / 10)

        call.cancel()
        var steps = 0
        while (!call.isCompleted && steps++ < 20) manual.runNext(1_000)
        assertTrue("the caller ended", call.isCompleted)
        assertTrue("the caller was cancelled, it did not get the region", call.isCancelled)

        val left = Debug.getNativeHeapAllocatedSize() - before
        TestReport.line("REGION cancel: $left bytes still held after the cancelled caller ended")
        assertTrue("the finished region was not released: $left of $held bytes still held", left <= held / 2)
        scope.cancel()
    }

    /**
     * v1.2 review, finding 12: RenderedRegion.draw promises no allocation per call, and built an Affine through `then` on
     * every one. Counts the calling thread's allocations over 1,000 draws, filtered and not, after a calibration that the
     * probe does count (a loop that allocates one Affine a turn).
     */
    @Test
    fun drawAllocatesNothingPerCall() = runBlocking {
        val region = imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(30.0, 40.0, 90.0, 120.0), 1.0)
        val canvas = Canvas(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888))
        val f = Affine.scale(2.0) then Affine.translate(7.0, 9.0)

        val known = allocationsDuring { repeat(1_000) { sink = f then f } }
        TestReport.line("REGION alloc probe: $known allocations over 1,000 Affine.then calls")
        assertTrue("the probe counts allocations ($known for 1,000 known ones)", known >= 1_000)

        repeat(20) { region.draw(canvas, f, true); region.draw(canvas, f, false) }   // warm up
        val seen = allocationsDuring {
            repeat(500) { region.draw(canvas, f, true); region.draw(canvas, f, false) }
        }
        TestReport.line("REGION draw: $seen allocations over 1,000 draws")
        assertTrue("1,000 draws allocated $seen objects", seen <= 20)
        region.release()
    }

    @Volatile
    private var sink: Affine? = null

    @Suppress("DEPRECATION")
    private fun allocationsDuring(block: () -> Unit): Int {
        Debug.startAllocCounting()
        try {
            val before = Debug.getThreadAllocCount()
            block()
            return Debug.getThreadAllocCount() - before
        } finally {
            Debug.stopAllocCounting()
        }
    }

    private companion object {
        val MAGENTA: Int = 0xFFFF00FF.toInt()
        val CYAN: Int = 0xFF00FFFF.toInt()
    }
}
