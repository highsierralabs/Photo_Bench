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

    private companion object {
        /**
         * Grey-level standard deviation allowed in a reduced checkerboard. Measured 2026-12-17 on phone3: 0.0 for every
         * format and factor with the real chain; 127.5 (pure 0/255) for PNG and WebP at 3x with one halving fewer. 12 sits
         * far from both, so filtering noise on another device does not trip it and any point sampling does.
         */
        const val MAX_SPREAD = 12.0
    }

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
                // 8x as planned; 3x and 6x (planted-fault gap, 2026-12-17): at exactly 8x the last filtered step is 0.5 and
                // averages 2x2 blocks by itself, so a missing halving did not show (with one halving fewer, PNG and WebP at
                // 3x gave spread 127.5; the real chain 0.0). JPEG also at 24x, where its chain has a halving (sample 8, one
                // halving, then 0.67); its DCT decode of a 1 px board is already even grey, so a missing halving cannot
                // show on this picture for JPEG.
                val factors = if (mime == "image/jpeg") listOf(8, 3, 6, 24) else listOf(8, 3, 6)
                for (k in factors) {
                    val doc = EditDoc.unedited(r.ref).copy(scaleX = 1.0 / k, scaleY = 1.0 / k)
                    val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)))
                    val b = SavedFiles.decode(e.file.file)
                    assertEquals(doc.outputPixelSize(), IntSize(b.width, b.height))
                    val s = PixelProbe.greyStats(b)
                    b.recycle()
                    e.file.delete()
                    TestReport.line("ED1 $name reduced ${k}x: mean %.1f spread %.1f".format(s.mean, s.sd))
                    if (abs(s.mean - 127.5) > 12 || s.sd >= MAX_SPREAD) failures += "$name ${k}x: mean %.1f spread %.1f".format(s.mean, s.sd)
                }
            }
            assertTrue("not even grey: $failures", failures.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }
}
