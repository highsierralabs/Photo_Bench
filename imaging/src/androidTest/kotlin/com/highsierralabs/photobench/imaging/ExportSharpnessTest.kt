package com.highsierralabs.photobench.imaging

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * ED-1 (1 of 3 with T05's): a 1 px checkerboard reduced eight times reads even grey in every format. Point sampling or
 * moire gives a mean near 0 or 255 or a large spread. Planted fault: PNG and WebP decoded with inSampleSize = 8.
 */
@RunWith(AndroidJUnit4::class)
class ExportSharpnessTest {
    private val ctx get() = T04.ctx

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    @Test
    fun checkerboardReducedEightTimesIsEvenGrey() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val board = TestPictures.checkerboard(4096)
            val files = listOf(
                Triple("board.jpg", Fixtures.encode(board, FixtureFormat.JPEG, 100), "image/jpeg"),
                Triple("board.png", Fixtures.encode(board, FixtureFormat.PNG), "image/png"),
                Triple("board.webp", Fixtures.encode(board, FixtureFormat.WEBP), "image/webp"),
            )
            board.recycle()
            val failures = ArrayList<String>()
            for ((name, bytes, mime) in files) {
                val r = T04.openBytes(parts, session, name, bytes, mime) as OpenResult.Opened
                val doc = EditDoc.unedited(r.ref).copy(scaleX = 0.125, scaleY = 0.125)
                val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)))
                val b = SavedFiles.decode(e.file.file)
                assertEquals(IntSize(512, 512), IntSize(b.width, b.height))
                val s = PixelProbe.greyStats(b)
                b.recycle()
                e.file.delete()
                TestReport.line("ED1 $name reduced 8x: mean %.1f spread %.1f".format(s.mean, s.sd))
                if (abs(s.mean - 127.5) > 12 || s.sd >= 12) failures += "$name: mean %.1f spread %.1f".format(s.mean, s.sd)
            }
            assertTrue("not even grey: $failures", failures.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }
}
