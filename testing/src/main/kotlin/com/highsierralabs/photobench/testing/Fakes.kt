package com.highsierralabs.photobench.testing

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.PickerLauncher
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.StripPolicy
import com.highsierralabs.photobench.core.model.StripResult
import java.io.File
import java.io.OutputStream
import java.util.Collections

/** Draws nothing, hits nothing. */
object FakeMarkPainter : MarkPainter {
    override fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine) = Unit
    override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? = null
}

/** Copies input to output: Stripped with no kinds. */
object PassThroughStripper : MetadataStripper {
    override fun strip(input: File, output: File, policy: StripPolicy): StripResult {
        input.copyTo(output, overwrite = true)
        val head = input.inputStream().use { s -> ByteArray(32).let { b -> b.copyOf(maxOf(0, s.read(b))) } }
        return StripResult.Stripped(PictureFormat.sniff(head), emptySet(), null, output.length())
    }
}

/** Records each call's policy, then delegates. */
class RecordingStripper(private val inner: MetadataStripper = PassThroughStripper) : MetadataStripper {
    private val list = Collections.synchronizedList(ArrayList<StripPolicy>())
    val calls: List<StripPolicy> get() = synchronized(list) { list.toList() }

    override fun strip(input: File, output: File, policy: StripPolicy): StripResult {
        list += policy
        return inner.strip(input, output, policy)
    }
}

/** launch() delivers the next queued result (empty when the queue is done); requests records each launch's maxItems. */
class FakePicturePicker(results: List<List<Uri>>) : PicturePicker {
    private val queue = ArrayDeque(results)
    private val asked = Collections.synchronizedList(ArrayList<Int>())
    val requests: List<Int> get() = synchronized(asked) { asked.toList() }

    @Composable
    override fun rememberLauncher(maxItems: Int, onResult: (List<Uri>) -> Unit): PickerLauncher {
        val current by rememberUpdatedState(onResult)
        return remember(maxItems) {
            PickerLauncher {
                asked += maxItems
                current(queue.removeFirstOrNull() ?: emptyList())
            }
        }
    }
}

/** Saves into dir with file:// URIs; never overwrites (adds " (n)" before the extension). */
class FileMediaSaver(private val dir: File) : MediaSaver {
    private val list = Collections.synchronizedList(ArrayList<SavedPicture>())
    val saved: List<SavedPicture> get() = synchronized(list) { list.toList() }

    private fun freeName(wish: String): File {
        dir.mkdirs()
        var f = File(dir, wish)
        var n = 1
        val base = wish.substringBeforeLast('.')
        val ext = wish.substringAfterLast('.', "")
        while (f.exists()) f = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext").also { n++ }
        return f
    }

    override suspend fun save(file: EncodedFile, displayName: String): SavedPicture {
        val target = freeName(displayName)
        try {
            file.file.copyTo(target)
        } catch (e: Exception) {
            target.delete()
            throw SaveException("could not save", e)
        }
        return SavedPicture(Uri.fromFile(target), target.name, target.length(), file.size, file.format.mimeType).also { list += it }
    }

    override suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (OutputStream) -> Unit): SavedPicture {
        val target = freeName(displayName)
        try {
            target.outputStream().use { write(it) }
        } catch (e: Throwable) {
            target.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw SaveException("could not save", e)
        }
        return SavedPicture(Uri.fromFile(target), target.name, target.length(), size, mimeType).also { list += it }
    }
}
