package com.highsierralabs.photobench.imaging

import android.graphics.ColorSpace
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.EditDoc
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

/**
 * §5's targets: transparent pixels saved as JPEG are flattened onto white, a PNG keeps them; the output keeps the source's
 * colour space (a Display P3 card exports as Display P3, so its profile was written). Planted fault: no eraseColor(WHITE).
 */
@RunWith(AndroidJUnit4::class)
class ExportPixelsTest {
    private val ctx get() = T04.ctx
    private val p3: ColorSpace = ColorSpace.get(ColorSpace.Named.DISPLAY_P3)

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    @Test
    fun alphaFlattenedAndColourSpaceKept() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val alpha = TestPictures.alphaCard(600, 400)
            val ra = parts.imaging.open(FixtureUris.png(ctx, "alpha.png", alpha).uri, session) as OpenResult.Opened
            alpha.recycle()
            val doc = EditDoc.unedited(ra.ref)
            val jpeg = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.JPEG, 92)))
            SavedFiles.decode(jpeg.file.file).let { b ->
                for ((x, y) in listOf(450 to 200, 590 to 10, 310 to 390)) {
                    val c = PixelProbe.colourAt(b, x, y)
                    assertTrue("JPEG at ($x, $y) is %08x, not white".format(c), PixelProbe.matches(c, Argb.WHITE, 2))
                }
                assertTrue(PixelProbe.matches(PixelProbe.colourAt(b, 6, 6), TestPictures.RED, 40))
                b.recycle()
            }
            jpeg.file.delete()
            val png = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)))
            SavedFiles.decode(png.file.file).let { b ->
                assertTrue(b.hasAlpha())
                assertEquals(0, Argb.alpha(PixelProbe.colourAt(b, 450, 200)))
                assertEquals(255, Argb.alpha(PixelProbe.colourAt(b, 100, 200)))
                b.recycle()
            }
            png.file.delete()

            val card = TestPictures.p3Card(600, 400)
            val p3png = Fixtures.encode(card, FixtureFormat.PNG)
            card.recycle()
            val rp = T04.openBytes(parts, session, "p3.png", p3png, "image/png") as OpenResult.Opened
            for (f in listOf(OutputFormat.JPEG, OutputFormat.PNG)) {
                val e = T04.encoded(parts.imaging.export(EditDoc.unedited(rp.ref), ExportRequest.Quality(f)))
                val b = SavedFiles.decode(e.file.file)
                val cs = b.colorSpace
                b.recycle()
                e.file.delete()
                TestReport.line("COLOUR $f export of a Display P3 card decodes as ${cs?.name}")
                assertEquals("$f export colour space", p3, cs)
            }
        } finally {
            parts.sessions.delete(session)
        }
    }
}
