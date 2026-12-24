package com.highsierralabs.photobench.feature.gallery

import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/**
 * GL-7 with 2,000 seeded files (phone AVD): the progress line on the first read and Back while it runs; the first open's
 * listing and first drawn thumbnail; a second open in the same process (starting budget 300 ms); and, after browsing, no
 * picture file anywhere in the package's own storage.
 *
 * The first open is judged by the app's share (T14's plan, section 14): nearly all of its time is one query of the system's
 * documents provider, whose speed on an emulator changes from day to day. So the listing is held to the time of the same
 * query made by the test itself in the same run, and the first thumbnail to the moment the listing ended; the whole time is
 * reported, and held only to a ceiling past which the device is unfit for the case.
 */
@RunWith(AndroidJUnit4::class)
class GalleryScaleTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun exists(tag: String) = runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess

    /** At the starting level (on the phone AVD three columns, full frame since 1.4.1). */
    @Test
    fun twoThousandFiles() = twoThousandFilesAt(null, "default")

    /** 1.4.1: at the biggest level (one column in portrait), whose thumbnails are the largest asked for. */
    @Test
    fun twoThousandFilesAtOneColumn() = twoThousandFilesAt(240, "one column")

    private fun twoThousandFilesAt(tileDp: Int?, level: String) {
        GalleryDevice.storeTileDp(tileDp)
        GalleryDevice.clearMemory()
        HostCalls.clear()
        val rawBefore = rawListingMs()
        val listed = ListingEnd()
        var visit by mutableIntStateOf(0)
        val t0 = System.nanoTime()
        compose.setContent {
            if (visit > 0) key(visit) {
                val vm: GalleryViewModel = viewModel(key = "visit$visit", factory = GalleryViewModel.factory())
                PhotoBenchTheme { GalleryScreen(vm, onBack = { HostCalls.backs++ }, onEdit = {}, onJoin = {}, onClean = {}) }
            }
        }
        compose.runOnIdle { visit = 1 }
        // While the folder is read: the progress line, and Back leaves.
        compose.waitUntil(5_000) { exists(GalleryTags.PROGRESS) }
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        val leftWhileReading = HostCalls.backs == 1 && exists(GalleryTags.PROGRESS)
        compose.waitUntil(60_000) { GalleryProbe.firstThumbDrawnNanos != 0L }
        val firstThumb1 = (GalleryProbe.firstThumbDrawnNanos - t0) / 1_000_000
        val list1 = GalleryProbe.lastListMs
        val afterList1 = (GalleryProbe.firstThumbDrawnNanos - listed.nanos()) / 1_000_000
        val count = GalleryProbe.lastListCount
        compose.onNodeWithTag(GalleryTags.PROGRESS).assertDoesNotExist()
        val rawAfter = rawListingMs()
        val raw = maxOf(rawBefore, rawAfter)
        val listLimit = raw * RAW_PERCENT / 100 + RAW_PLUS_MS

        // Browse: a few pages down and back, and one picture full screen.
        repeat(4) { compose.onNodeWithTag(GalleryTags.GRID).performTouchInput { swipeUp() }; compose.waitForIdle() }
        SystemClock.sleep(500)
        repeat(4) { compose.onNodeWithTag(GalleryTags.GRID).performTouchInput { swipeDown() }; compose.waitForIdle() }
        compose.onNodeWithTag(GalleryTags.tile(newest)).performClick()
        compose.waitUntil(10_000) { GalleryProbe.viewerDecodes.containsKey(newest) }
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        compose.waitForIdle()

        // The second open in the same process: a new screen and view model, the memory kept.
        compose.runOnIdle { visit = -1 }
        compose.waitForIdle()
        GalleryProbe.reset()
        val t1 = System.nanoTime()
        compose.runOnIdle { visit = 2 }
        compose.waitUntil(10_000) { GalleryProbe.firstThumbDrawnNanos != 0L }
        val firstTile2 = (GalleryProbe.firstTileDrawnNanos - t1) / 1_000_000
        val firstThumb2 = (GalleryProbe.firstThumbDrawnNanos - t1) / 1_000_000
        val progress2 = exists(GalleryTags.PROGRESS)
        compose.waitUntil(30_000) { GalleryProbe.lastListMs >= 0 }
        val list2 = GalleryProbe.lastListMs

        val files = GalleryDevice.imageFilesInAppStorage()
        TestReport.line("GL7 level $level: ${GalleryProbe.gridColumns} columns")
        TestReport.line("GL7 screen effects resumed off the main thread (since the second open): ${GalleryProbe.effectResumesOffMain.get()} of ${GalleryProbe.effectResumes.get()}")
        TestReport.line("GL7 seeded $seeded files in $seedMs ms")
        TestReport.line("GL7 first open: listing $count children in $list1 ms; first thumbnail drawn ${firstThumb1} ms after the screen was set ($afterList1 ms after the listing ended); progress line shown, Back during the read left=${leftWhileReading}")
        TestReport.line("GL7 raw query of the same children, every row read: $rawBefore ms before the screen was set, $rawAfter ms after the first thumbnail; the app's listing may take $listLimit ms")
        TestReport.line("GL7 second open, same process: first tile ${firstTile2} ms, first thumbnail ${firstThumb2} ms (budget 300 ms), progress line=${progress2}; quiet re-read ${list2} ms")
        TestReport.line("GL7 thumbnail cache ${GalleryImages.thumbs.size()} thumbnails, ${GalleryImages.thumbs.bytes / 1024} KB of ${GalleryRules.THUMB_CACHE_BYTES / 1024} KB")
        TestReport.line("GL7 picture files in the package's storage after browsing: ${files.size}${if (files.isEmpty()) "" else " " + files.take(5)}")
        TestReport.metric("gl7_first_list_ms" + (if (tileDp == null) "" else "_$tileDp"), list1.toDouble(), "ms")
        TestReport.metric("gl7_first_thumb_ms" + (if (tileDp == null) "" else "_$tileDp"), firstThumb1.toDouble(), "ms")
        TestReport.metric("gl7_second_thumb_ms" + (if (tileDp == null) "" else "_$tileDp"), firstThumb2.toDouble(), "ms")

        assertEquals(seeded, count)
        assertTrue("progress line or Back while reading", leftWhileReading)
        assertEquals("GL-7: thumbnails or pictures written to the app's storage: $files", emptyList<String>(), files)
        assertTrue("second open showed the progress line", !progress2)
        assertTrue("first open: the app's listing took $list1 ms, over $listLimit ms ($RAW_PERCENT% of the raw query's $raw ms plus $RAW_PLUS_MS)", list1 <= listLimit)
        assertTrue("first open: first thumbnail $afterList1 ms after the listing ended (budget $AFTER_LIST_MS)", afterList1 <= AFTER_LIST_MS)
        assertTrue("this device is unfit for the case: first thumbnail after $firstThumb1 ms (ceiling $UNFIT_MS), the raw query alone $raw ms", firstThumb1 <= UNFIT_MS)
        assertTrue("second open: first thumbnail after $firstThumb2 ms (budget 300)", firstThumb2 <= 300)
    }

    /**
     * The least the app must do to list the folder, timed by the test itself: one query of the same children with the same
     * columns, every row read. None of the gallery's listing code runs here.
     */
    private fun rawListingMs(): Long {
        val tree = Uri.parse(GalleryDevice.storedTree() ?: error("no stored folder"))
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
        val started = System.nanoTime()
        var rows = 0
        GalleryDevice.context.contentResolver.query(children, columns, null, null, null)!!.use { c ->
            while (c.moveToNext()) {
                c.getString(0); c.getString(1); c.getString(2); c.getLong(3); c.getInt(4)
                rows++
            }
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertEquals("rows of the raw query", seeded, rows)
        return ms
    }

    /**
     * When the first listing ended, on the clock the probe's drawing times use: the probe keeps only how long the listing
     * took, so a thread of the test's own watches for it, once a millisecond. Made after the probe's reset.
     */
    private class ListingEnd {
        @Volatile private var ended = 0L
        private val watcher = thread(name = "pb-listing-end", isDaemon = true, priority = Thread.MAX_PRIORITY) {
            val limit = System.nanoTime() + 90_000_000_000L
            while (GalleryProbe.lastListMs < 0 && System.nanoTime() < limit) Thread.sleep(1)
            ended = System.nanoTime()
        }

        fun nanos(): Long {
            watcher.join()
            return ended
        }
    }

    companion object {
        internal lateinit var folder: SeededFolder
        const val seeded = 2_000

        /** The app's listing against the slower of the two raw queries around it: at most this share of it, plus a constant. */
        const val RAW_PERCENT = 130
        const val RAW_PLUS_MS = 300

        /** The first thumbnail after the listing ended: about 100 ms in a module run, up to 390 when the class runs alone (a cold process). */
        const val AFTER_LIST_MS = 750

        /** The whole first open: over this the device, not the app, is too slow for the case. */
        const val UNFIT_MS = 15_000
        var seedMs = 0L
        val newest = "pbtest_n%04d.jpg".format(seeded - 1)

        @BeforeClass
        @JvmStatic
        fun seed() {
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("scale")
            folder = f
            val variants = (0 until 20).map { GalleryDevice.jpeg(GalleryDevice.numbered(it, 320, 240)) }
            val t = SystemClock.elapsedRealtime()
            for (i in 0 until seeded) f.add("n%04d.jpg".format(i), variants[i % variants.size], "image/jpeg")
            seedMs = SystemClock.elapsedRealtime() - t
            // The newest by modified time is the last one written; make sure of it.
            f.touch("pbtest_n%04d.jpg".format(seeded - 1), "203001011000.00")
            GalleryDevice.grantByPicker(f)
        }

        @AfterClass
        @JvmStatic
        fun cleanUp() {
            GalleryDevice.reset()
            if (::folder.isInitialized) folder.delete()
        }
    }
}
