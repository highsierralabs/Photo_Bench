package com.highsierralabs.photobench.feature.gallery

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestArgs
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * The mechanism behind the gate's crash, without the gallery (opt-in: `--arg pb.resume=direct|hop`). A grid's items each
 * restart an effect every few frames that does a little work on a worker and then writes state, as a tile's thumbnail
 * load does, while the main thread recomposes every frame. With `direct` the effect is resumed from the worker
 * (`withContext(worker)`), with `hop` through [onWorker], which resumes it from the main thread. Under compose-ui-test the
 * first lets the Recomposer run on the worker; the process then fails with a Compose runtime error.
 */
@RunWith(AndroidJUnit4::class)
class GalleryResumeThreadTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun effectsResumedFromAWorkerWhileTheMainThreadRecomposes() {
        val mode = TestArgs.string("pb.resume")
        assumeTrue("run only on request (--arg pb.resume=direct|hop)", mode == "direct" || mode == "hop")
        val worker = Dispatchers.IO.limitedParallelism(4)
        val resumes = AtomicInteger()
        val effectsOffMain = AtomicInteger()
        val compositionsOffMain = AtomicInteger()
        val main = android.os.Looper.getMainLooper()
        var tick by mutableIntStateOf(0)
        compose.setContent {
            LazyVerticalGrid(GridCells.Fixed(6)) {
                items(240, key = { it }) { i ->
                    if (android.os.Looper.myLooper() != main) compositionsOffMain.incrementAndGet()
                    var v by remember { mutableIntStateOf(0) }
                    LaunchedEffect(tick / 2) {
                        val r = if (mode == "hop") onWorker(worker) { i + 1 } else withContext(worker) { i + 1 }
                        if (android.os.Looper.myLooper() != main) effectsOffMain.incrementAndGet()
                        v = r + tick
                        resumes.incrementAndGet()
                    }
                    Text("$i:$v")
                }
            }
        }
        val until = SystemClock.uptimeMillis() + 20_000
        // The main thread recomposes every tick; every second tick restarts all the visible items' effects.
        while (SystemClock.uptimeMillis() < until) {
            compose.runOnUiThread { tick++ }
            compose.mainClock.advanceTimeByFrame()

        }
        compose.waitForIdle()
        TestReport.line("RESUME mode=$mode: ${resumes.get()} effect resumptions over 20 s; resumed off the main thread ${effectsOffMain.get()}, items composed off the main thread ${compositionsOffMain.get()}")
        org.junit.Assert.assertEquals("effects resumed off the main thread", 0, effectsOffMain.get())
        org.junit.Assert.assertEquals("items composed off the main thread", 0, compositionsOffMain.get())
    }
}
