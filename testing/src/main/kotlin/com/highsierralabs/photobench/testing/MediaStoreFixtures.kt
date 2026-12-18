package com.highsierralabs.photobench.testing

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.highsierralabs.photobench.core.model.Limits

/**
 * Real MediaStore rows, where a MediaStore source is the point (D-T00-23). Every name starts with Limits.TEST_NAME_PREFIX.
 *
 * [rowsWithPrefix] and [deleteWithPrefix] see pending rows too (IS_PENDING = 1), so a "no row left behind" check made
 * through them catches a failed save that left its pending row: on API 30 and up through the query argument
 * MediaStore.QUERY_ARG_MATCH_PENDING = MATCH_INCLUDE, on API 29 through MediaStore.setIncludePending.
 */
object MediaStoreFixtures {
    private val images: Uri get() = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    /** A published row named TEST_NAME_PREFIX + name under relativePath; returns its content URI. */
    fun insert(context: Context, bytes: ByteArray, name: String, mimeType: String, relativePath: String = "Pictures/PhotoBenchTest/"): Uri {
        val cr = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, Limits.TEST_NAME_PREFIX + name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(images, values) ?: error("MediaStore refused the row")
        try {
            cr.openOutputStream(uri)!!.use { it.write(bytes) }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
        return uri
    }

    /** This package's rows under relativePath whose name starts with the prefix, pending ones included. */
    fun rowsWithPrefix(context: Context, relativePath: String = Limits.SAVE_RELATIVE_PATH): List<Uri> =
        query(context, "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(relativePath, Limits.TEST_NAME_PREFIX + "%"))

    /** Deletes every row this package owns whose name starts with the prefix, pending ones included. */
    fun deleteWithPrefix(context: Context) {
        val cr = context.contentResolver
        for (u in query(context, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(Limits.TEST_NAME_PREFIX + "%"))) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 30) cr.delete(u, includePending())
                else @Suppress("DEPRECATION") cr.delete(MediaStore.setIncludePending(u), null, null)
            }
        }
    }

    private fun includePending(): Bundle = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }

    private fun query(context: Context, selection: String, args: Array<String>): List<Uri> {
        val out = ArrayList<Uri>()
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val cursor = if (Build.VERSION.SDK_INT >= 30) {
            val q = includePending().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            }
            context.contentResolver.query(images, projection, q, null)
        } else {
            @Suppress("DEPRECATION")
            context.contentResolver.query(MediaStore.setIncludePending(images), projection, selection, args, null)
        }
        cursor?.use { c ->
            while (c.moveToNext()) out += ContentUris.withAppendedId(images, c.getLong(0))
        }
        return out
    }
}
