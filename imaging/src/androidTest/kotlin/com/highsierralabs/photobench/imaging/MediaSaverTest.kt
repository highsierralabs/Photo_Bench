package com.highsierralabs.photobench.imaging

import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * OUT-1 (1 of 3 with T08's): two saves of the same wished name make two published rows under Pictures/Photo Bench/ with
 * different names and the exported bytes; the MediaStore source is unchanged; a failing stream leaves no row.
 * Planted fault: the row left in place when the copy fails.
 */
@RunWith(AndroidJUnit4::class)
class MediaSaverTest {
    private val ctx get() = T04.ctx

    @Before
    fun before() {
        MediaStoreFixtures.deleteWithPrefix(ctx)
        rowsIncludingPending(delete = true)
    }

    @After
    fun clean() {
        MediaStoreFixtures.deleteWithPrefix(ctx)
        rowsIncludingPending(delete = true)
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private fun pending(uri: Uri): Int = ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)!!.use { c ->
        assertTrue(c.moveToFirst()); c.getInt(0)
    }

    /** This package's rows whose name starts with the test prefix, pending ones included (a plain query hides them). */
    private fun rowsIncludingPending(delete: Boolean = false): Int {
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val sel = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val args = arrayOf(Limits.TEST_NAME_PREFIX + "%")
        val c = if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = android.os.Bundle().apply {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            ctx.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH), b, null)
        } else {
            @Suppress("DEPRECATION")
            ctx.contentResolver.query(MediaStore.setIncludePending(images), arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH), sel, args, null)
        }
        var n = 0
        c?.use {
            while (it.moveToNext()) {
                if (delete) runCatching { ctx.contentResolver.delete(android.content.ContentUris.withAppendedId(images, it.getLong(0)), null, null) }
                else if (it.getString(1) == Limits.SAVE_RELATIVE_PATH) n++
            }
        }
        return n
    }

    private fun relativePath(uri: Uri): String? = ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)!!.use { c ->
        assertTrue(c.moveToFirst()); c.getString(0)
    }

    private fun hashOf(uri: Uri): String {
        val f = SavedFiles.copyToCache(ctx, uri)
        try { return SavedFiles.sha256(f) } finally { f.delete() }
    }

    @Smoke
    @Test
    fun newRowsNeverCollideAndTheSourceIsUntouched() = runBlocking {
        val source = MediaStoreFixtures.insert(ctx, Fixtures.orientedJpeg(6), "source.jpg", "image/jpeg")
        val before = hashOf(source)
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val r = parts.imaging.open(source, session) as OpenResult.Opened
            val saved = (1..2).map {
                val e = T04.encoded(parts.imaging.export(EditDoc.unedited(r.ref), ExportRequest.Quality(OutputFormat.JPEG, 90)))
                val exportHash = SavedFiles.sha256(e.file.file)
                val s = parts.mediaSaver.save(e.file, Limits.TEST_NAME_PREFIX + "saved.jpg")
                assertEquals(e.file.bytes, s.bytes)
                assertEquals("the saved bytes are the export's", exportHash, hashOf(s.uri))
                assertEquals(IntSize(600, 400), s.size)
                assertEquals("image/jpeg", s.mimeType)
                e.file.delete()
                s
            }
            // The folder written out, not read from Limits (planted-fault gap, 2026-12-17: a changed constant passed).
            saved.forEach { assertEquals("${it.displayName}'s folder", "Pictures/Photo Bench/", relativePath(it.uri)) }
            val rows = MediaStoreFixtures.rowsWithPrefix(ctx)
            assertEquals("rows under ${Limits.SAVE_RELATIVE_PATH}: $rows", 2, rows.size)
            assertNotEquals(saved[0].displayName, saved[1].displayName)
            saved.forEach { assertEquals("${it.displayName} still pending", 0, pending(it.uri)) }
            TestReport.line("OUT1 saved as ${saved[0].displayName} and ${saved[1].displayName}")
            assertEquals("the source changed", before, hashOf(source))

            // A stream that fails midway leaves no row and is a SaveException.
            try {
                parts.mediaSaver.saveStream(Limits.TEST_NAME_PREFIX + "broken.png", "image/png", null) { out ->
                    out.write(ByteArray(10_000))
                    throw IOException("planted")
                }
                fail("no SaveException")
            } catch (e: SaveException) {
                assertTrue(e.cause is IOException)
            }
            assertEquals("a row was left behind (pending rows counted)", 2, rowsIncludingPending())
        } finally {
            parts.sessions.delete(session)
        }
    }
}
