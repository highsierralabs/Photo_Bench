package com.highsierralabs.photobench.feature.gallery

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Assume.assumeTrue
import com.highsierralabs.photobench.testing.TestArgs
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The gate's crash of 2026-12-19 (a ComposePausableCompositionException while a lazy grid item was reused): the grid is
 * scrolled fast and then thrown away (a new screen, a subfolder, a folder change) many times over, while its prefetch and
 * the thumbnails are in flight. The process must not crash. Phone AVD. Opt-in: run with `--arg pb.stress=1`.
 */
@RunWith(AndroidJUnit4::class)
class GalleryGridStressTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun exists(tag: String) = runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess

    @Test
    fun scrollingAndThrowingTheGridAwayDoesNotCrash() {
        assumeTrue("run only on request (--arg pb.stress=1)", TestArgs.string("pb.stress") == "1")
        var visit by mutableIntStateOf(0)
        var vm: GalleryViewModel? = null
        compose.setContent {
            if (visit > 0) key(visit) {
                val v: GalleryViewModel = viewModel(key = "visit$visit", factory = GalleryViewModel.factory())
                vm = v
                PhotoBenchTheme { GalleryScreen(v, onBack = {}, onEdit = {}, onJoin = {}, onClean = {}) }
            }
        }
        GalleryProbe.reset()
        val rounds = 30
        val t0 = SystemClock.elapsedRealtime()
        for (round in 1..rounds) {
            // Every few rounds the thumbnails are forgotten, so the tiles' loads and their state changes are in flight.
            if (round % 3 == 0) GalleryImages.thumbs.clear()
            compose.runOnIdle { visit = round }
            compose.waitUntil(30_000) { exists(GalleryTags.GRID) }
            val grid = compose.onNodeWithTag(GalleryTags.GRID)
            repeat(2) { grid.performTouchInput { swipeUp(durationMillis = 120) } }
            if (round % 2 == 0) grid.performTouchInput { swipeDown(durationMillis = 120) }
            when (round % 3) {
                // Thrown away while the fling and the prefetch run: a new screen ...
                0 -> compose.runOnUiThread { visit = -round }
                // ... a subfolder (the grid is keyed on the folder path) ...
                1 -> compose.runOnUiThread { vm!!.state.value.listing?.folders?.firstOrNull()?.let { vm!!.openFolder(it) } }
                // ... and a quiet re-read that replaces the listing.
                else -> compose.runOnUiThread { vm!!.recheck() }
            }
            SystemClock.sleep(30)
        }
        compose.waitForIdle()
        val resumed = GalleryProbe.effectResumes.get()
        val offMain = GalleryProbe.effectResumesOffMain.get()
        TestReport.line("STRESS grid: $rounds rounds of fast scrolls and grid replacements in ${SystemClock.elapsedRealtime() - t0} ms; screen effects resumed $resumed times, off the main thread $offMain")
        org.junit.Assert.assertEquals("the screen's effects were resumed off the main thread", 0, offMain)
    }

    companion object {
        internal lateinit var folder: SeededFolder

        @BeforeClass
        @JvmStatic
        fun seed() {
            if (TestArgs.string("pb.stress") != "1") return
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("stress")
            folder = f
            val variants = (0 until 12).map { GalleryDevice.jpeg(GalleryDevice.numbered(500 + it, 320, 240)) }
            for (i in 0 until 400) f.add("s%03d.jpg".format(i), variants[i % variants.size], "image/jpeg")
            for (i in 0 until 60) f.add("sub%02d.jpg".format(i), variants[i % variants.size], "image/jpeg", "Sub")
            GalleryDevice.grantByPicker(f)
        }

        @AfterClass
        @JvmStatic
        fun cleanUp() {
            if (!::folder.isInitialized) return
            GalleryDevice.reset()
            if (::folder.isInitialized) folder.delete()
        }
    }
}
