package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.Collections

/**
 * A Preview over a picture held in memory, drawn stretched over [sourceSize] (so a test may hand a small bitmap for a
 * large nominal source). It does not own the bitmap: [release] only stops drawing.
 */
class FakePreview(private val bitmap: Bitmap, override val sourceSize: IntSize) : Preview {
    private val matrix = android.graphics.Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val toSource = Affine.scale(sourceSize.width.toDouble() / bitmap.width, sourceSize.height.toDouble() / bitmap.height)

    @Volatile
    var released: Boolean = false
        private set

    override fun draw(canvas: Canvas, sourceToCanvas: Affine) {
        if (released) return
        (toSource then sourceToCanvas).copyInto(matrix)
        canvas.drawBitmap(bitmap, matrix, paint)
    }

    override fun release() {
        released = true
    }
}

/**
 * An Imaging over pictures held in memory, for screens' device tests (version 1.2: Preview, the loupe, the join's cut;
 * T13, T05, T07). Real: [loadPreview] (a [FakePreview] of `pictures(source)` over the source's upright size), [paint]
 * (the order and clip of T04's painter: OUTPUT through `doc.sourceToOutput()` clipped to the output rectangle, TURNED
 * through `geometry.sourceToTurned` unclipped; the picture, then the areas, then the marks through [markPainter], under one
 * source-to-canvas map), [plan], and [renderRegion] through Imaging's own default (`renderRegionByPainting`), so a region
 * has exactly the pixels this fake's [paint] gives that rectangle. Everything else throws UnsupportedOperationException.
 *
 * **The areas are a stand-in** (v1.6): each is its `CoverGeometry.sourceOutline` filled flat, in `CoverGeometry.paintOrder`
 * as the real painter's: a Solid in its colour, any other in opaque mid grey ([COVER_GREY]) whatever its effect and strength.
 * Place, size, turn and order are right; nothing is blurred. It is there so that the blur tool can be built and seen
 * without T04's painter.
 *
 * A join is a source like any other here: `pictures` returns the join's picture for a SourceRef.Join.
 *
 * Recording: [previewRequests] (each loadPreview's maxLongSide, renderRegion's included), [regionCalls] (each request
 * as asked), [cancelledRegions] (requests cancelled before they returned). When [regionGate] is set, each renderRegion
 * waits on it before rendering, so a test can send a newer request while an older one is held.
 */
class FakeImaging(
    private val pictures: (SourceRef) -> Bitmap,
    private val markPainter: MarkPainter = FakeMarkPainter,
) : Imaging {
    data class RegionCall(val doc: EditDoc, val frame: ToolFrame, val frameRect: RectD, val scale: Double)

    private val previews = Collections.synchronizedList(ArrayList<Int>())
    private val regions = Collections.synchronizedList(ArrayList<RegionCall>())
    private val cancelled = Collections.synchronizedList(ArrayList<RegionCall>())
    private val scratch = ThreadLocal.withInitial { android.graphics.Matrix() }

    val previewRequests: List<Int> get() = synchronized(previews) { previews.toList() }
    val regionCalls: List<RegionCall> get() = synchronized(regions) { regions.toList() }
    val cancelledRegions: List<RegionCall> get() = synchronized(cancelled) { cancelled.toList() }

    @Volatile
    var regionGate: CompletableDeferred<Unit>? = null

    override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview {
        previews += maxLongSide
        return FakePreview(pictures(source), source.size)
    }

    override fun paint(canvas: Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine) {
        val sourceToFrame = if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)
        val sourceToCanvas = sourceToFrame then frameToCanvas
        val saved = canvas.save()
        if (frame == ToolFrame.OUTPUT) {
            val m = scratch.get()!!
            val out = doc.outputPixelSize()
            frameToCanvas.copyInto(m)
            canvas.concat(m)
            canvas.clipRect(0f, 0f, out.width.toFloat(), out.height.toFloat())
            frameToCanvas.inverse()?.let { inv ->
                inv.copyInto(m)
                canvas.concat(m)
            }
        }
        preview.draw(canvas, sourceToCanvas)
        paintCovers(canvas, doc, sourceToCanvas)
        markPainter.draw(canvas, doc.marks, sourceToCanvas)
        canvas.restoreToCount(saved)
    }

    private fun paintCovers(canvas: Canvas, doc: EditDoc, sourceToCanvas: Affine) {
        if (doc.covers.isEmpty()) return
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (cover in CoverGeometry.paintOrder(doc.covers)) {
            val path = Path() // fill type WINDING, CoverGeometry's rule
            CoverGeometry.sourceOutline(cover).forEachIndexed { i, p ->
                val x = sourceToCanvas.mapX(p.x, p.y).toFloat()
                val y = sourceToCanvas.mapY(p.x, p.y).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            fill.color = (cover.effect as? CoverEffect.Solid)?.colour ?: COVER_GREY
            canvas.drawPath(path, fill)
        }
    }

    override suspend fun renderRegion(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion {
        val call = RegionCall(doc, frame, frameRect, scale)
        regions += call
        try {
            regionGate?.await()
            return super.renderRegion(doc, frame, frameRect, scale)
        } catch (e: CancellationException) {
            cancelled += call
            throw e
        }
    }

    override fun plan(doc: EditDoc): OutputPlan =
        doc.outputPixelSize().let { OutputPlan(Limits.capToPixels(it), it, Limits.capToPixels(it) != it) }

    override suspend fun open(uri: android.net.Uri, session: SessionId): OpenResult = throw UnsupportedOperationException("FakeImaging.open")
    override fun openInput(ref: SourceRef.File): java.io.InputStream = throw UnsupportedOperationException("FakeImaging.openInput")
    override suspend fun source(ref: SourceRef): PictureSource = throw UnsupportedOperationException("FakeImaging.source")
    override suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult =
        throw UnsupportedOperationException("FakeImaging.export")
    override suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels = throw UnsupportedOperationException("FakeImaging.loadPixels")
    override suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels =
        throw UnsupportedOperationException("FakeImaging.loadRegionPixels")

    companion object {
        /** What [paint] fills a Gaussian, Pixelate or Frosted area with. */
        const val COVER_GREY: Int = 0xFF808080.toInt()
    }
}
