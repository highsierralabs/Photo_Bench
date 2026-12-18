package com.highsierralabs.photobench.testing

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import java.io.File
import java.io.FileNotFoundException

data class FixtureUri(val uri: Uri, val displayName: String, val mimeType: String, val size: IntSize)

/**
 * content:// URIs for test files, served by testing's FixtureProvider (authority "<package>.pbtest", declared in testing's
 * manifest and so merged into each test APK only). DISPLAY_NAME is Limits.TEST_NAME_PREFIX + name; no MediaStore row.
 *
 * context must be the context of the package that declares the provider: in a library module's tests (the test APK
 * instruments itself) both InstrumentationRegistry contexts qualify. The app's own instrumentation (T10, target = the app)
 * is not covered by T00's self-tests.
 */
object FixtureUris {
    internal fun dir(context: Context) = File(context.cacheDir, "pbtest-fixtures").also { it.mkdirs() }
    internal fun authority(context: Context) = "${context.packageName}.pbtest"

    private fun sizeOf(file: File): IntSize {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        return IntSize(maxOf(0, o.outWidth), maxOf(0, o.outHeight))
    }

    private fun register(context: Context, name: String, mimeType: String, write: (File) -> Unit): FixtureUri {
        require(name.isNotEmpty() && !name.contains('/')) { "a fixture name has no '/'" }
        val display = Limits.TEST_NAME_PREFIX + name
        val f = File(dir(context), display)
        write(f)
        File(dir(context), "$display.mime").writeText(mimeType)
        val uri = Uri.Builder().scheme("content").authority(authority(context)).appendPath(display).build()
        return FixtureUri(uri, display, mimeType, sizeOf(f))
    }

    fun of(context: Context, name: String, bytes: ByteArray, mimeType: String): FixtureUri = register(context, name, mimeType) { it.writeBytes(bytes) }

    /** Copies file (streamed) into the provider's folder. */
    fun ofFile(context: Context, name: String, file: File, mimeType: String): FixtureUri = register(context, name, mimeType) { file.copyTo(it, overwrite = true) }

    fun png(context: Context, name: String, bitmap: Bitmap): FixtureUri = of(context, name, Fixtures.encode(bitmap, FixtureFormat.PNG), "image/png")

    fun clear(context: Context) {
        dir(context).deleteRecursively()
    }
}

/** Serves FixtureUris' files read-only, with DISPLAY_NAME and SIZE. */
class FixtureProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun file(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw FileNotFoundException("no name")
        if (name.contains('/') || name.endsWith(".mime")) throw FileNotFoundException(name)
        val f = File(FixtureUris.dir(context!!), name)
        if (!f.exists()) throw FileNotFoundException(name)
        return f
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = file(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols)
        c.addRow(cols.map { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> f.name
                OpenableColumns.SIZE -> f.length()
                else -> null
            }
        })
        return c
    }

    override fun getType(uri: Uri): String? = runCatching { File(FixtureUris.dir(context!!), uri.lastPathSegment + ".mime").readText() }.getOrNull()

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("fixtures are read-only")
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
