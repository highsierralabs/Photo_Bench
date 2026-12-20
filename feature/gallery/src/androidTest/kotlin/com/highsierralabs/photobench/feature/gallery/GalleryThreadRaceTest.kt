package com.highsierralabs.photobench.feature.gallery

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestArgs
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The gate's crash of 2026-12-19, reproduced on purpose (run only with `--arg pb.race=offmain|onmain`; skipped otherwise):
 * while the grid's thumbnails stream in and it scrolls, the test thread reads a grid node's merged semantics. With
 * `offmain` the read runs on the instrumentation thread, as a test's `fetchSemanticsNode().config`, `assert(...)` matcher
 * or touch injection does; with `onmain` the same read runs on the main thread. A read that has to recompute semantics
 * observes snapshot reads on its own thread while the main thread lays out and draws.
 */
@RunWith(AndroidJUnit4::class)
class GalleryThreadRaceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun semanticsReadsWhileThumbnailsStreamIn() {
        val mode = TestArgs.string("pb.race")
        assumeTrue("run only on request (--arg pb.race=offmain|onmain)", mode == "offmain" || mode == "onmain")
        compose.setContent {
            val vm: GalleryViewModel = viewModel(factory = GalleryViewModel.factory())
            PhotoBenchTheme { GalleryScreen(vm, onBack = {}, onEdit = {}, onJoin = {}, onClean = {}) }
        }
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithTag(GalleryTags.GRID).assertExists() }.isSuccess }
        val d = GalleryDevice.device
        val w = d.displayWidth
        val h = d.displayHeight
        val until = SystemClock.uptimeMillis() + 20_000
        var reads = 0
        var swipes = 0
        TestReport.line("RACE mode=$mode test thread id=${Thread.currentThread().id} name=${Thread.currentThread().name}")
        val swiper = Thread {
            while (SystemClock.uptimeMillis() < until) {
                GalleryImages.thumbs.clear()
                d.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 8)
                d.swipe(w / 2, h / 4, w / 2, h * 3 / 4, 8)
                swipes += 2
            }
        }.also { it.start() }
        while (SystemClock.uptimeMillis() < until) {
            val node: SemanticsNode = compose.onNodeWithTag(GalleryTags.GRID).fetchSemanticsNode()
            if (mode == "offmain") {
                node.children.forEach { it.config; it.boundsInRoot }
            } else {
                compose.runOnUiThread { node.children.forEach { it.config; it.boundsInRoot } }
            }
            reads++
        }
        swiper.join()
        TestReport.line("RACE mode=$mode: $reads semantics reads, $swipes swipes over 20 s, no crash")
    }

    companion object {
        internal lateinit var folder: SeededFolder

        @BeforeClass
        @JvmStatic
        fun seed() {
            if (TestArgs.string("pb.race") == null) return
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("race")
            folder = f
            val variants = (0 until 12).map { GalleryDevice.jpeg(GalleryDevice.numbered(600 + it, 320, 240)) }
            for (i in 0 until 400) f.add("r%03d.jpg".format(i), variants[i % variants.size], "image/jpeg")
            GalleryDevice.grantByPicker(f)
        }

        @AfterClass
        @JvmStatic
        fun cleanUp() {
            if (!::folder.isInitialized) return
            GalleryDevice.reset()
            folder.delete()
        }
    }
}
