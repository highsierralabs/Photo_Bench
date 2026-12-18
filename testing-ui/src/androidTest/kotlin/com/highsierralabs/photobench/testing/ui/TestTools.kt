package com.highsierralabs.photobench.testing.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.contracts.toRectF
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.R as CommonR
import com.highsierralabs.photobench.ui.common.toolPointerInput

/** A Preview over one bitmap at the source's own size. */
class BitmapPreview(private val bitmap: Bitmap) : Preview {
    override val sourceSize: IntSize = IntSize(bitmap.width, bitmap.height)
    private val matrix = android.graphics.Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    @Volatile private var released = false

    override fun draw(canvas: Canvas, sourceToCanvas: Affine) {
        if (released) return
        sourceToCanvas.copyInto(matrix)
        canvas.drawBitmap(bitmap, matrix, paint)
    }

    override fun release() {
        released = true
    }
}

/** Only paint and plan are real (T04's Imaging is not a dependency of testing-ui). Marks are not drawn. */
object BitmapImaging : Imaging {
    override fun paint(canvas: Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine) {
        val m = ToolTestHostState.sourceToFrame(doc, frame) then frameToCanvas
        canvas.save()
        if (frame == ToolFrame.OUTPUT) canvas.clipRect(frameToCanvas.mapRect(RectD.of(doc.outputPixelSize())).toRectF())
        preview.draw(canvas, m)
        canvas.restore()
    }

    override fun plan(doc: EditDoc): OutputPlan = doc.outputPixelSize().let { OutputPlan(Limits.capToPixels(it), it, Limits.capToPixels(it) != it) }
    override suspend fun open(uri: android.net.Uri, session: SessionId): OpenResult = throw UnsupportedOperationException()
    override fun openInput(ref: SourceRef.File): java.io.InputStream = throw UnsupportedOperationException()
    override suspend fun source(ref: SourceRef): PictureSource = throw UnsupportedOperationException()
    override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw UnsupportedOperationException()
    override suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult = throw UnsupportedOperationException()
    override suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels = throw UnsupportedOperationException()
    override suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels = throw UnsupportedOperationException()
}

/**
 * A tiny tool in the OUTPUT frame: claims every one-finger drag and moves the crop against it (the picture follows the
 * finger), proposing on every move and committing on release; a second finger cancels; a tap commits the shown document
 * unchanged (which must add no history entry).
 */
object TestCropTool : EditorTool {
    override val id: String = "test.crop"
    override val icon: Int = BenchIcons.Crop
    override val label: Int = CommonR.string.pb_apply
    override val frame: ToolFrame = ToolFrame.OUTPUT

    /** The largest history size seen while a drag proposed (the device case reads it). */
    @Volatile var historyWhileDragging: Int = 0
    var historyProbe: () -> Int = { 0 }

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession = remember(host) { Session(host) }

    private class Session(private val host: ToolHost) : ToolSession {
        private var startDoc: EditDoc? = null
        private var startAt = androidx.compose.ui.geometry.Offset.Zero

        @Composable
        override fun Overlay(modifier: Modifier) {
            Box(
                modifier.toolPointerInput(
                    key = host,
                    claim = { true },
                    onTap = { host.commit(host.shown) },
                    onDragStart = { p -> startDoc = host.shown; startAt = p },
                    onDrag = { p, _ ->
                        val d = startDoc ?: return@toolPointerInput
                        val s = host.frameToScreen.sx
                        val g = d.geometry
                        val src = d.sourceSize
                        val dx = (-(p.x - startAt.x) / s).coerceIn(-g.crop.left, src.width - g.crop.right)
                        val dy = (-(p.y - startAt.y) / s).coerceIn(-g.crop.top, src.height - g.crop.bottom)
                        host.propose(d.copy(geometry = g.copy(crop = g.crop.translate(dx, dy))))
                        historyWhileDragging = maxOf(historyWhileDragging, historyProbe())
                    },
                    onDragEnd = { host.commit(host.shown); startDoc = null },
                    onCancel = { host.cancel(); startDoc = null },
                ),
            )
        }

        @Composable
        override fun Controls(modifier: Modifier) {
            Text("Test tool: drag the picture", style = MaterialTheme.typography.bodyMedium, modifier = modifier.padding(16.dp))
        }

        override fun finishPending() = Unit
    }
}

