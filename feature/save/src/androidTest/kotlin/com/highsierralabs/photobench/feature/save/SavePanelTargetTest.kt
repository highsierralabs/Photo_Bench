package com.highsierralabs.photobench.feature.save

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.testing.SavedFiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** OUT-3 (3 of 3) on a 3,000 x 2,000 soft-noise picture (SoftNoise: its JPEG size spans 0.4 to several MB with quality). */
@RunWith(AndroidJUnit4::class)
class SavePanelTargetTest : SaveCaseSupport() {

    @Test
    fun threeTargetsFit() {
        launch("pb.picture" to "noise", "pb.targetOn" to "true", "pb.target" to "500000")
        val doc = SaveHost.doc!!
        val imaging = DebugHostActivity.parts(ctx).imaging
        val targets = listOf(500_000L, 1_000_000L, 2_000_000L)
        for ((i, target) in targets.withIndex()) {
            if (i > 0) {
                // Done, then open again: "Limit file size" starts off after a target-mode save (S-1) and nothing
                // estimates by itself; turn it on (the last target is offered again) and choose the next preset.
                click(SaveTags.DONE)
                waitTag(DebugHostActivity.OPEN_TAG)
                click(DebugHostActivity.OPEN_TAG)
                waitTag(SaveTags.PANEL)
                compose.onNodeWithTag(SaveTags.TARGET).assertIsOff()
                Thread.sleep(SaveController.DEBOUNCE_MS + 300)
                compose.waitForIdle()
                assertTrue("a size search ran by itself: ${text(SaveTags.STATUS)}", text(SaveTags.STATUS) == null)
                click(SaveTags.TARGET)
                compose.onNodeWithTag(SaveTags.PRESET_PREFIX + targets[i - 1]).assertIsSelected()
                click(SaveTags.PRESET_PREFIX + target)
            }
            val m = waitMatch(SaveTags.STATUS, FITS)
            // The line must be about this target: the estimate for the previous one may still be on screen for a moment.
            val shownBytes = num(m.groupValues[1])
            val shownQ = m.groupValues[2].toInt()
            assertTrue("shown $shownBytes > target $target", shownBytes <= target)
            assertEquals(IntSize(3000, 2000), IntSize(num(m.groupValues[3]).toInt(), num(m.groupValues[4]).toInt()))
            click(SaveTags.SAVE)
            val p = waitSaved(i + 1)
            assertUnderSaveFolder(p)
            val f = savedFile(p)
            assertEquals("the saved file is the size shown before saving", shownBytes, f.length())
            assertTrue(f.length() <= target)
            assertArrayEquals(JPEG_SOI, head(f, 3))
            assertEquals(IntSize(3000, 2000), SavedFiles.sizeOf(f))
            var next = "q100"
            if (shownQ < 100) {
                val r = runBlocking { imaging.export(doc, ExportRequest.Quality(OutputFormat.JPEG, shownQ + 1)) }
                assertTrue("$r", r is ExportResult.Encoded)
                val up = (r as ExportResult.Encoded).file
                try {
                    assertTrue("quality ${shownQ + 1} gives ${up.bytes}, not over $target: the shown quality is not the highest that fits", up.bytes > target)
                    next = "q${shownQ + 1}=${up.bytes}"
                } finally {
                    up.delete()
                }
            }
            report("target $target: shown and saved $shownBytes bytes at q$shownQ; $next")
        }
    }

    @Test
    fun unreachableTargetOffersDownscale() {
        launch("pb.picture" to "noise", "pb.targetOn" to "true", "pb.target" to "50000")
        val floor = waitMatch(SaveTags.STATUS, FLOOR)
        val m = waitMatch(SaveTags.OFFER, OFFER)
        val w = num(m.groupValues[1]).toInt()
        val h = num(m.groupValues[2]).toInt()
        val q = m.groupValues[3].toInt()
        val bytes = num(m.groupValues[4])
        assertEquals(80, q)
        assertTrue(bytes <= 50_000)
        assertTrue("the offer is smaller than the picture", w < 3000 && h < 2000)
        assertTrue("the status names the full size", text(SaveTags.STATUS)!!.contains("3,000 x 2,000"))
        click(SaveTags.SAVE_SCALED)
        val p = waitSaved()
        assertUnderSaveFolder(p)
        val f = savedFile(p)
        assertTrue("${f.length()} > 50,000", f.length() <= 50_000)
        assertEquals("the file is the offer shown", bytes, f.length())
        assertEquals(IntSize(w, h), SavedFiles.sizeOf(f))
        assertEquals(IntSize(w, h), p.size)
        report("50 KB: floor ${floor.groupValues[1]}; offer ${w}x$h at q$q, $bytes bytes; saved ${f.length()} bytes at ${SavedFiles.sizeOf(f)}")
    }

    @Test
    fun pngWithTargetExplainsAndOffers() {
        launch("pb.picture" to "noise", "pb.format" to "png", "pb.targetOn" to "true", "pb.target" to "1000000")
        compose.waitUntil(60_000) { text(SaveTags.STATUS) == SaveWording.PNG_TARGET }
        assertTrue(has(SaveTags.PNG_AS_JPEG))
        assertTrue(has(SaveTags.PNG_SMALLER))
        assertEquals("Save as JPEG under 1 MB", text(SaveTags.PNG_AS_JPEG))
        // Nothing is encoded while the explanation shows: no new file in the export cache. (Files a killed host process
        // left there earlier are not this case's; the app empties the cache at start, T04.)
        val cache = ImagingFactory.exportCache(ctx)
        val before = cache.list()?.toSet() ?: emptySet()
        Thread.sleep(2_000)
        compose.waitForIdle()
        assertEquals(SaveWording.PNG_TARGET, text(SaveTags.STATUS))
        val added = (cache.list()?.toSet() ?: emptySet()) - before
        assertTrue("no encode in the export cache: $added", added.isEmpty())
        click(SaveTags.PNG_AS_JPEG)
        val m = waitMatch(SaveTags.STATUS, FITS)
        val shown = num(m.groupValues[1])
        assertTrue(shown <= 1_000_000)
        click(SaveTags.SAVE)
        val p = waitSaved()
        assertUnderSaveFolder(p)
        assertEquals("image/jpeg", p.mimeType)
        val f = savedFile(p)
        assertArrayEquals(JPEG_SOI, head(f, 3))
        assertEquals(shown, f.length())
        assertTrue(f.length() <= 1_000_000)
        report("PNG with 1 MB: explanation and both offers, export cache empty; as JPEG: $shown bytes at q${m.groupValues[2]}")
    }
}
