package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef

sealed interface OpenResult {
    /** ref carries name, MIME, upright size, orientation. bytes is the stored copy's length. */
    data class Opened(val ref: SourceRef.File, val bytes: Long) : OpenResult

    data class Unsupported(val mimeType: String?, val detected: PictureFormat, val deviceCannotDecode: Boolean) : OpenResult

    /** reason names no metadata value. */
    data class Unreadable(val reason: String) : OpenResult
}

enum class OutputFormat(val mimeType: String, val extension: String) { JPEG("image/jpeg", "jpg"), PNG("image/png", "png") }

sealed interface ExportRequest {
    /** quality: JPEG only. */
    data class Quality(val format: OutputFormat, val quality: Int = Limits.DEFAULT_QUALITY) : ExportRequest
    data class JpegTarget(val maxBytes: Long) : ExportRequest

    /** The downscaled PNG that fits. */
    data class PngTarget(val maxBytes: Long) : ExportRequest
}

/** An encoded, already stripped file in the app's private export cache. */
class EncodedFile(val file: java.io.File, val format: OutputFormat, val size: IntSize, val quality: Int?) {
    /** The file's length. */
    val bytes: Long get() = file.length()

    /** Deletes the file; true when it is gone afterwards. */
    fun delete(): Boolean = file.delete() || !file.exists()

    override fun toString(): String = "EncodedFile(${file.name}, $format, $size, quality=$quality)"
}

sealed interface ExportResult {
    /** bytes measured after stripping, and these very bytes are saved (D-06). */
    data class Encoded(val file: EncodedFile) : ExportResult

    /** offer: the downscale at Limits.DOWNSCALE_OFFER_QUALITY that fits. */
    data class Unreachable(val floorBytes: Long, val offer: Encoded?) : ExportResult
    data class Failed(val message: String) : ExportResult
}

enum class ExportPhase { DECODING, DRAWING, ENCODING, SEARCHING, WRITING }

data class ExportProgress(
    val phase: ExportPhase,
    val fraction: Float,
    val step: Int = 0,
    val of: Int = 0,
    val lastQuality: Int? = null,
    val lastBytes: Long? = null,
)

data class OutputPlan(val size: IntSize, val uncapped: IntSize, val capped: Boolean)

/**
 * Decoding, preview, the document painter, export and pixel grids (T04). One instance for the process (from T04's
 * factory); open copies into the given session's folder. Every suspend function is main-safe and cancellable.
 */
interface Imaging {
    suspend fun open(uri: android.net.Uri, session: SessionId): OpenResult

    /** The stored copy, unchanged; not on main; the caller closes it. */
    fun openInput(ref: SourceRef.File): java.io.InputStream

    suspend fun source(ref: SourceRef): PictureSource

    suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview

    /**
     * Main thread or any thread owning the canvas; no I/O. The picture, then the areas (v1.6), then the marks through the
     * MarkPainter the implementation was built with, all under one source-to-canvas matrix. OUTPUT: doc.sourceToOutput() then
     * frameToCanvas, clipped to the output rectangle. TURNED: doc.geometry.sourceToTurned(sourceSize) then frameToCanvas,
     * unclipped.
     *
     * The areas ([EditDoc.covers], D-43) are painted in CoverGeometry.paintOrder: the blurred, pixelated and frosted ones in
     * list order, each worked out from the picture alone, then the Solid ones in list order, each inside
     * CoverGeometry.sourceOutline (non-zero winding).
     *
     * No bitmap allocation per call, with one exception: the call that first paints an area that is not Solid, or paints one
     * whose value has changed, may build that area's small effect tile (D-42) and so allocate and take longer. Later calls with
     * the same area reuse it.
     */
    fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine)

    /** Pure, the export's own sizes; any thread. */
    fun plan(doc: EditDoc): OutputPlan

    /** onProgress may be called from any thread. Cancelling deletes partial files. Held results are the caller's to delete. */
    suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit = {}): ExportResult

    /** Upright, reduced with a filtered step. */
    suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels

    /** Full resolution. */
    suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels

    /**
     * The region renderer (version 1.2, ED-10 Preview, ED-11 the loupe; `architecture.md` §12.1): [frameRect] of [doc]'s
     * [frame] rendered at [scale] into a bitmap the caller draws ([RenderedRegion.draw], under the same frame-to-canvas
     * map it gives [paint]) and must release ([RenderedRegion.release]).
     *
     * - **Frame and units** as [paint] takes them: OUTPUT is output px (`0,0 .. doc.outputPixelSize()`, the picture
     *   clipped to it), TURNED is turned-frame px (unclipped). The areas and the marks are drawn in both, in [paint]'s
     *   order; an area whose tile is missing may have it built by this call, from a reduced copy of the whole source. [scale] is bitmap px per frame
     *   unit: in OUTPUT, 1 is the saved picture's own pixels (the caller caps there; past actual size it draws the result
     *   unfiltered). Where the frame has nothing the bitmap is transparent. A join is the [EditDoc] whose source is a
     *   [SourceRef.Join] (JN-5), with no other call.
     * - **The bitmap** has [RenderedRegion.layout]`(frameRect, scale)`'s size; the result's frameRect and scale are that
     *   layout's (at least the request, from its top-left corner; the scale lower than asked only when a side would
     *   exceed [RenderedRegion.MAX_SIDE]). Requires a finite, non-empty [frameRect] and a finite [scale] > 0
     *   (IllegalArgumentException).
     * - **One painter (D-01, A6):** the pixels are those [paint] and the export draw for that rectangle, through the same
     *   map ([EditDoc.sourceToOutput] or `geometry.sourceToTurned`) and the same MarkPainter; only the source pixels it
     *   starts from are sharper than the screen's preview.
     * - **Decoding (T04):** only the part of each source the rectangle needs, with a sample size for the scale (a
     *   `BitmapRegionDecoder` region; per cell for a join), upright and with the gain map dropped. It never decodes a whole
     *   50 MP source at full size. Peak memory: the result bitmap (at most MAX_SIDE a side; about the screen's size for
     *   Preview, the loupe's for ED-11) plus the decoded source region(s) for it.
     * - **Main-safe and cancellable:** the work runs off the main thread; a cancelled call frees what it made and throws
     *   CancellationException. A caller with a newer request cancels the older one (a newer request replaces an older).
     *
     * The default body is [renderRegionByPainting]: the same pixels through [loadPreview] and [paint], but it decodes the
     * whole source at the needed sample, so its memory is not bounded as above. It keeps implementations written before
     * version 1.2 compiling (the fakes in other modules' tests); T04's AndroidImaging overrides it.
     */
    suspend fun renderRegion(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion =
        renderRegionByPainting(doc, frame, frameRect, scale)
}
