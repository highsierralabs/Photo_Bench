package com.highsierralabs.photobench.imaging

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
 * SaveException with its cause. The wished name is sanitised and made free among the rows this app can see; a name taken
 * by a row or file it cannot see is numbered by MediaStore; the name returned is the row's DISPLAY_NAME as stored (OUT-7).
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
        val taken = HashSet(takenNames(cr, wished))
        val (uri, nameAtInsert) = newRow(cr, wished, mimeType, taken)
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
            val stored = readName(cr, uri) ?: nameAtInsert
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

    /**
     * A new pending row named by the first name free among taken (OUT-7), with its stored name. MediaStore itself numbers
     * a name taken by a row or file this app cannot see (API 36, seen: "name (1).jpg"; Android 10, read: FileUtils'
     * buildUniqueFile on the file system). Where the row's DISPLAY_NAME and its file's name disagree (possible on Android
     * 10, whose MediaProvider numbers the file but may keep the wished DISPLAY_NAME: read, not run), the row is deleted
     * and the next number tried, so the name returned is the file's and the row's alike.
     */
    private fun newRow(cr: ContentResolver, wished: String, mimeType: String, taken: MutableSet<String>): Pair<Uri, String> {
        repeat(MAX_TRIES) {
            val name = DisplayNames.firstFree(wished, taken)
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
            val (row, file) = try {
                readPendingNames(cr, uri)
            } catch (e: Exception) {
                runCatching { cr.delete(uri, null, null) }
                throw SaveException("the new row could not be read", e)
            }
            if (row == null || file == null || row == file) return uri to (row ?: name)
            runCatching { cr.delete(uri, null, null) }
            taken += name; taken += row; taken += file
        }
        throw SaveException("no free name for the picture after $MAX_TRIES tries")
    }

    /** The pending row's DISPLAY_NAME and the name of its file (DATA, with the pending prefix removed); null where unreadable. */
    @Suppress("DEPRECATION")
    private fun readPendingNames(cr: ContentResolver, uri: Uri): Pair<String?, String?> {
        val cols = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA)
        val c = if (Build.VERSION.SDK_INT >= 30) {
            cr.query(uri, cols, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }, null)
        } else {
            cr.query(MediaStore.setIncludePending(uri), cols, null, null, null)
        }
        return c?.use { if (it.moveToFirst()) it.getString(0) to DisplayNames.fileNameOf(it.getString(1)) else null to null } ?: (null to null)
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

    private companion object {
        const val MAX_TRIES = 8
    }
}
