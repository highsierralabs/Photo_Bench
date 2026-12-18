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

            // R4 (review round 1, 2026-12-18): an odd-sided picture halved keeps its last row and column. A solid red
            // opaque 1023 x 1023 PNG saved 256 px wide (scale 256/1023, as the resize tool's ByWidth gives) goes
            // 1023 -> 511 -> 255 in the chain; a halving that drops the odd pixel left the saved file's right column and
            // bottom row partly unpainted. PNG: exact. The 25% request (scale 0.25, as the resize tool's ByPercent(25)
            // gives; output round(255.75) = 256) is asserted too since T00's R4b: sourceToOutput maps the picture onto the
            // whole rounded output rectangle.
            val red = TestPictures.colourCard(1023, 1023, TestPictures.RED).also { it.setHasAlpha(false) }
            val oddBytes = Fixtures.encode(red, FixtureFormat.PNG)
            red.recycle()
            val odd = T04.openBytes(parts, session, "odd.png", oddBytes, "image/png") as OpenResult.Opened
            for ((label, s) in listOf("256/1023" to 256.0 / 1023, "25%" to 0.25)) {
                val oddDoc = EditDoc.unedited(odd.ref).copy(scaleX = s, scaleY = s)
                val oe = T04.encoded(parts.imaging.export(oddDoc, ExportRequest.Quality(OutputFormat.PNG)))
                val ob = SavedFiles.decode(oe.file.file)
                oe.file.delete()
                assertEquals(oddDoc.outputPixelSize(), IntSize(ob.width, ob.height))
                var wrong = 0
                var first: String? = null
                for (i in 0 until ob.height) {
                    for ((x, y) in listOf(ob.width - 1 to i, i.coerceAtMost(ob.width - 1) to ob.height - 1)) {
                        val c = PixelProbe.colourAt(ob, x, y)
                        if (c != TestPictures.RED) {
                            wrong++
                            if (first == null) first = "(%d, %d) = %08x".format(x, y, c)
                        }
                    }
                }
                ob.recycle()
                TestReport.line("ED7 odd.png 1023x1023 at $label: ${oddDoc.outputPixelSize()}, edge pixels not red: $wrong, first $first")
                assertEquals("edge pixels not red in the $label export of a 1023 px PNG (first $first)", 0, wrong)
            }
        } finally {
            parts.sessions.delete(session)
        }
    }
}
