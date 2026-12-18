package com.highsierralabs.photobench.feature.join

import android.net.Uri
import androidx.compose.runtime.Composable
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.PickerLauncher
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.SessionState
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Pictures made in memory for the empty-space tests (R6, R7). */
internal object TestPictures {
    /** Grey noise (no line of it is near-uniform), white from column whiteFrom to the right edge. Factor 1: sourceSize is its size. */
    fun noise(w: Int, h: Int, whiteFrom: Int = w): Pixels {
        val a = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            a[y * w + x] = if (x >= whiteFrom) {
                0xFFFFFFFF.toInt()
            } else {
                var k = x * 374761393 + y * 668265263
                k = (k xor (k ushr 13)) * 1274126177
                val v = (k xor (k ushr 16)) and 0xFF
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        return Pixels(w, h, a, IntSize(w, h))
    }

    /** A full-resolution strip of a picture, as loadRegionPixels gives it. */
    fun crop(p: Pixels, r: IntRect): Pixels {
        val w = r.right - r.left
        val h = r.bottom - r.top
        val a = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) a[y * w + x] = p.argb[(r.top + y) * p.width + r.left + x]
        return Pixels(w, h, a, IntSize(w, h))
    }
}

/** An Imaging that knows only pixel grids: by source key, whole (loadPixels) or by strip (loadRegionPixels, held on [barrier] when one is given). */
internal class GridImaging(private val pictures: Map<String, Pixels>, private val barrier: CompletableDeferred<Unit>? = null) : Imaging {
    var regionCalls = 0
        private set

    override suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels = pictures.getValue(ref.key)

    override suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels {
        regionCalls++
        barrier?.await()
        return TestPictures.crop(pictures.getValue(ref.key), uprightRect)
    }

    override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("no previews in a JVM test")
    override suspend fun open(uri: Uri, session: SessionId): OpenResult = throw UnsupportedOperationException()
    override fun openInput(ref: SourceRef.File): InputStream = throw UnsupportedOperationException()
    override suspend fun source(ref: SourceRef): PictureSource = throw UnsupportedOperationException()
    override fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine) = Unit
    override fun plan(doc: EditDoc): OutputPlan = throw UnsupportedOperationException()
    override suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult = throw UnsupportedOperationException()
}

internal fun testServices(imaging: Imaging): Services = Services(
    imaging = imaging,
    mediaSaver = object : MediaSaver {
        override suspend fun save(file: EncodedFile, displayName: String): SavedPicture = throw UnsupportedOperationException()
        override suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (OutputStream) -> Unit): SavedPicture =
            throw UnsupportedOperationException()
    },
    sessions = object : SessionStore {
        override val root: File get() = throw UnsupportedOperationException()
        override suspend fun create(): SessionId = throw UnsupportedOperationException()
        override fun folder(id: SessionId): File = throw UnsupportedOperationException()
        override suspend fun write(id: SessionId, state: SessionState) = throw UnsupportedOperationException()
        override suspend fun read(id: SessionId): SessionState? = null
        override suspend fun latest(): SessionId? = null
        override suspend fun delete(id: SessionId) = Unit
        override suspend fun deleteOlderThan(maxAgeDays: Int): Int = 0
    },
    picker = object : PicturePicker {
        @Composable
        override fun rememberLauncher(maxItems: Int, onResult: (List<Uri>) -> Unit): PickerLauncher = PickerLauncher { }
    },
    session = SessionId("s-test"),
)
