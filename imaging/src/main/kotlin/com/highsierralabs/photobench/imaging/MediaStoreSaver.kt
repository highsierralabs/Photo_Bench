package com.highsierralabs.photobench.imaging

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/**
 * OUT-1's mechanics (T00 §4.4.4): every save is a new pending row under Limits.SAVE_RELATIVE_PATH in the primary external
 * images collection, streamed in (no whole file in memory, D-27), then published. The only stream opened for writing is
 * the new row's. On any failure or cancellation the row is deleted; a cancellation is rethrown, anything else becomes a
 * SaveException with its cause. The wished name is sanitised and made free among the rows this app can see.
 */
internal class MediaStoreSaver(private val context: Context) : MediaSaver {
    private val collection: Uri get() = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    override suspend fun save(file: EncodedFile, displayName: String): SavedPicture =
        saveStream(displayName, file.format.mimeType, file.size) { out ->
            FileInputStream(file.file).use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
        }

    override suspend fun saveStream(
        displayName: String, mimeType: String, size: IntSize?, write: suspend (OutputStream) -> Unit,
    ): SavedPicture = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val wished = DisplayNames.sanitise(displayName, mimeType)
        val name = DisplayNames.firstFree(wished, takenNames(cr, wished))
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Limits.SAVE_RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            cr.insert(collection, values)
        } catch (e: Exception) {
            throw SaveException("MediaStore refused a new row", e)
        } ?: throw SaveException("MediaStore refused a new row")
        try {
            var bytes = 0L
            val out = cr.openOutputStream(uri, "w") ?: throw SaveException("the new row could not be opened")
            out.use { raw ->
                val counting = object : OutputStream() {
                    override fun write(b: Int) { raw.write(b); bytes++ }
                    override fun write(b: ByteArray, off: Int, len: Int) { raw.write(b, off, len); bytes += len }
                    override fun flush() = raw.flush()
                }
                write(counting)
                counting.flush()
            }
            coroutineContext.ensureActive()
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (cr.update(uri, publish, null, null) < 1) throw SaveException("the new row could not be published")
            val stored = readName(cr, uri) ?: name
            SavedPicture(uri, stored, bytes, size, mimeType)
        } catch (e: Throwable) {
            runCatching { cr.delete(uri, null, null) }
            when (e) {
                is CancellationException -> throw e
                is SaveException -> throw e
                else -> throw SaveException("the picture could not be saved", e)
            }
        }
    }

    /** Names of the rows this app can see under the save folder that start like the wished one. */
    private fun takenNames(cr: ContentResolver, wished: String): List<String> {
        val base = wished.substringBeforeLast('.')
        val like = base.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val out = ArrayList<String>()
        runCatching {
            cr.query(
                collection, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? ESCAPE '\\'",
                arrayOf(Limits.SAVE_RELATIVE_PATH, like), null,
            )?.use { c -> while (c.moveToNext()) c.getString(0)?.let { out += it } }
        }
        return out
    }

    private fun readName(cr: ContentResolver, uri: Uri): String? = runCatching {
        cr.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
}
