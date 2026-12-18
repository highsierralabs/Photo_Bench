package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.Pixels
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
     * Main thread or any thread owning the canvas; no I/O, no bitmap allocation per call. The picture, then the marks through the
     * MarkPainter the implementation was built with, under one source-to-canvas matrix. OUTPUT: doc.sourceToOutput() then frameToCanvas,
     * clipped to the output rectangle. TURNED: doc.geometry.sourceToTurned(sourceSize) then frameToCanvas, unclipped.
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
}
