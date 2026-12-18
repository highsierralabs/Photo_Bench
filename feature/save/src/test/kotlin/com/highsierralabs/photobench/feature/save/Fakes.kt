package com.highsierralabs.photobench.feature.save

import android.net.TestUri
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.io.InputStream

/** A test-only store in memory. writes counts write calls. */
internal class MemorySaveSettingsStore(var value: SaveSettings = SaveSettings()) : SaveSettingsStore {
    var writes = 0
    override fun read(): SaveSettings = value
    override fun write(settings: SaveSettings) {
        writes++
        value = settings
    }
}

/** One export call held on a gate the test opens. */
internal class ExportCall(val doc: EditDoc, val request: ExportRequest, val onProgress: (ExportProgress) -> Unit) {
    val gate = CompletableDeferred<ExportResult>()
    var cancelled = false
    var finished = false
}

/**
 * A gated Imaging: every export suspends until the test completes its call's gate; cancelling the caller marks the call
 * cancelled. Encodes are files in [dir], made by [encoded].
 */
internal class GatedImaging(private val dir: File, var planOf: (EditDoc) -> OutputPlan = { d -> OutputPlan(d.outputPixelSize(), d.outputPixelSize(), false) }) : Imaging {
    val calls = ArrayList<ExportCall>()
    private var n = 0

    val last: ExportCall get() = calls.last()

    /** A stripped encode of exactly bytes bytes. */
    fun encoded(bytes: Int, format: OutputFormat = OutputFormat.JPEG, quality: Int? = 80, size: IntSize = IntSize(4000, 3000)): EncodedFile {
        val f = File(dir, "enc-${++n}.${format.extension}")
        f.writeBytes(ByteArray(bytes))
        return EncodedFile(f, format, size, quality)
    }

    override suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult {
        val call = ExportCall(doc, request, onProgress)
        calls += call
        try {
            return call.gate.await().also { call.finished = true }
        } catch (e: CancellationException) {
            call.cancelled = true
            throw e
        }
    }

    override fun plan(doc: EditDoc): OutputPlan = planOf(doc)

    override suspend fun open(uri: android.net.Uri, session: SessionId): OpenResult = throw UnsupportedOperationException()
    override fun openInput(ref: SourceRef.File): InputStream = throw UnsupportedOperationException()
    override suspend fun source(ref: SourceRef): PictureSource = throw UnsupportedOperationException()
    override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw UnsupportedOperationException()
    override fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine) = throw UnsupportedOperationException()
    override suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels = throw UnsupportedOperationException()
    override suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels = throw UnsupportedOperationException()
}

/** Records every save; [gate] (when set) holds the save until completed; [fail] makes it throw. */
internal class RecordingSaver : MediaSaver {
    data class Saved(val file: File, val bytes: Long, val displayName: String, val format: OutputFormat, val quality: Int?)

    val saves = ArrayList<Saved>()
    var gate: CompletableDeferred<Unit>? = null
    var fail: String? = null
    var cancelled = 0

    override suspend fun save(file: EncodedFile, displayName: String): SavedPicture {
        // Read before the gate: the file must exist at the moment the saver is handed it.
        val bytes = file.file.length()
        check(file.file.exists()) { "the saver was handed a deleted file" }
        try {
            gate?.await()
        } catch (e: CancellationException) {
            cancelled++
            throw e
        }
        fail?.let { throw SaveException(it) }
        saves += Saved(file.file, bytes, displayName, file.format, file.quality)
        return SavedPicture(TestUri("content://media/test/${saves.size}"), displayName, bytes, file.size, file.format.mimeType)
    }

    override suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (java.io.OutputStream) -> Unit): SavedPicture =
        throw UnsupportedOperationException()
}

internal object Docs {
    fun file(name: String? = "PXL_20261201_123456789.jpg", size: IntSize = IntSize(4000, 3000)): EditDoc =
        EditDoc.unedited(SourceRef.File("s-1/src-01.jpg", PictureFormat.JPEG, size, 1, name, "image/jpeg"))
}
