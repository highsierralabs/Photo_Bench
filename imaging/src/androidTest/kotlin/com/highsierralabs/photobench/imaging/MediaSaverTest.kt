package com.highsierralabs.photobench.imaging

import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    /**
     * Runs a shell script as the shell user (the test's own UiAutomation, not adb). executeShellCommand splits on whitespace
     * and has no quoting, so the script has none: ${IFS} stands for a space and Photo?Bench globs the save folder's name.
     */
    private fun shell(script: String): String {
        require(script.none { it.isWhitespace() })
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("sh -c $script")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { String(it.readBytes()) }.trim()
    }

    private val inSaveFolder = "cd\${IFS}/sdcard/Pictures/Photo?Bench&&"

    private fun removeGhost() {
        runCatching { shell(inSaveFolder + "rm\${IFS}-f\${IFS}$GHOST") }
    }

    /** The row's DISPLAY_NAME and the name of its file (DATA), as MediaStore holds them. */
    @Suppress("DEPRECATION")
    private fun stored(uri: Uri): Pair<String, String?> =
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA), null, null, null)!!.use { c ->
            assertTrue("no row for $uri", c.moveToFirst()); c.getString(0) to c.getString(1)?.substringAfterLast('/')
        }

    private fun assertReportedAsStored(what: String, s: com.highsierralabs.photobench.contracts.SavedPicture) {
        val (row, file) = stored(s.uri)
        assertEquals("$what: the returned name is the row's DISPLAY_NAME", row, s.displayName)
        if (file != null) assertEquals("$what: the row's DISPLAY_NAME is its file's name", file, row)
    }

    private fun bytesOf(uri: Uri): ByteArray = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }

    /**
     * OUT-7 (v1.1; 1 of 3 with T08's and T10's): a typed name is stored as typed; the same name again is numbered, never
     * overwritten; the returned name is the one stored, also when MediaStore rewrites characters or numbers a name taken by
     * a file this app cannot see. Planted fault: the saver returns the name it asked for instead of the row's.
     */
    @Smoke
    @Test
    fun aTakenNameIsNumberedAndReportedAsStored() = runBlocking {
        removeGhost()
        val saver = T04.parts().mediaSaver
        val one = Fixtures.orientedJpeg(1)
        val two = Fixtures.orientedJpeg(6)
        assertTrue(!one.contentEquals(two))
        try {
            // A tag unique to this run, so rows left by earlier runs or installs (which this app may not see or delete)
            // never take the names this case types.
            val tag = java.lang.Long.toString(System.currentTimeMillis(), 36)
            val typed = Limits.TEST_NAME_PREFIX + "Holiday_" + tag
            val s1 = saver.saveStream(typed, "image/jpeg", null) { it.write(one) }
            assertEquals("a typed name is stored as typed, with the format's suffix", "$typed.jpg", s1.displayName)
            assertReportedAsStored("first", s1)

            val s2 = saver.saveStream("$typed.jpg", "image/jpeg", null) { it.write(two) }
            assertNotEquals("the second save of a taken name got the same name", s1.displayName, s2.displayName)
            assertEquals("$typed (1).jpg", s2.displayName)
            assertReportedAsStored("second", s2)
            assertTrue("the first file's bytes changed", one.contentEquals(bytesOf(s1.uri)))
            assertTrue("the second file's bytes are not its own", two.contentEquals(bytesOf(s2.uri)))
            val ids = MediaStoreFixtures.rowsWithPrefix(ctx).map { android.content.ContentUris.parseId(it) }.toSet()
            assertTrue("both rows exist", android.content.ContentUris.parseId(s1.uri) in ids && android.content.ContentUris.parseId(s2.uri) in ids)

            val s3 = saver.saveStream(Limits.TEST_NAME_PREFIX + "a:b?c_" + tag, "image/jpeg", null) { it.write(one) }
            assertReportedAsStored("rewritten characters", s3)
            assertEquals(Limits.TEST_NAME_PREFIX + "a_b_c_" + tag + ".jpg", s3.displayName)

            // A file this app cannot see, made by the shell, takes the name: MediaStore must number it, and the result say so.
            val made = shell(inSaveFolder + "echo\${IFS}ghostbytes>$GHOST&&cat\${IFS}$GHOST")
            assertEquals("the shell could not make the hidden file", "ghostbytes", made)
            val s4 = saver.saveStream(GHOST, "image/jpeg", null) { it.write(two) }
            assertNotEquals("a name taken by a file the app cannot see was reported as free", GHOST, s4.displayName)
            assertReportedAsStored("taken by a hidden file", s4)
            assertEquals("the hidden file changed", "ghostbytes", shell(inSaveFolder + "cat\${IFS}$GHOST"))
            assertTrue(two.contentEquals(bytesOf(s4.uri)))
            TestReport.line("OUT7 sdk=${android.os.Build.VERSION.SDK_INT} stored ${s1.displayName}, then ${s2.displayName}; " +
                "a:b?c as ${s3.displayName}; a name held by a hidden file as ${s4.displayName}")
        } finally {
            removeGhost()
        }
    }

    private companion object {
        val GHOST = Limits.TEST_NAME_PREFIX + "ghost.jpg"
    }
}
