package com.highsierralabs.photobench.ui.common

import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * The loupe's long frame (PF-3, M10), measured: a 1 s held drag of the loupe scene's line, every frame's FrameMetrics,
 * in a process whose GPU shader cache was emptied first. One variant per method; run each in its own process:
 * `node scripts/device.mjs instrument --on phone2 --task T13 --module ui/common --class <pkg>.LoupeHitchBench
 * --arg pb.bench=<variant>`. Skipped without pb.bench (so check-task does not run it). The "real", "t05", "t05prime" and
 * "heavy" variants assert the acceptance (no frame over [MAX_FRAME_MS]).
 */
@RunWith(AndroidJUnit4::class)
class LoupeHitchBench {
    /** One variant a run, named by the pb.bench argument: real, none, cold, clip, clipscene, lines, ring, mask, masknoring, t05, t05cold, t05big, t05late, t05prime, heavy. */
    @Test fun loupeDrag() = bench(InstrumentationRegistry.getArguments().getString("pb.bench") ?: "")

    private fun bench(variant: String) {
        assumeTrue("a bench: pass pb.bench=<variant>", variant.isNotEmpty())
        val r = LoupeFrames.drag(variant, clearShaderCache = true)
        TestReport.line("T13 hitch $variant: ${r.summary()}; warm-ups ${LoupeWarmUp.count}, primed ${LoupeWarmUp.primedCount}")
        // The acceptance (M10): the first loupe drag of a process has no long frame. The same drag with no loupe peaks
        // at 22 to 29 ms here; v1.1's crop drag at 48 ms on T05's bench. Before the fix: 303 ms.
        if (variant in listOf("real", "t05", "heavy", "t05prime")) assertTrue("a loupe drag frame took ${r.max} ms (limit $MAX_FRAME_MS)", r.max <= MAX_FRAME_MS)
    }

    companion object {
        const val MAX_FRAME_MS: Double = 80.0
    }
}

/** A held drag of the loupe scene's vertical line with the frames it drew. */
internal object LoupeFrames {
    class Frame(val totalMs: Double, val drawMs: Double, val syncMs: Double, val issueMs: Double, val swapMs: Double)

    class Result(val variant: String, val frames: List<Frame>, val clearedFiles: Int) {
        val totals: List<Double> get() = frames.map { it.totalMs }
        val max: Double get() = totals.maxOrNull() ?: 0.0
        fun percentile(p: Double): Double = totals.sorted().let { if (it.isEmpty()) 0.0 else it[((it.size - 1) * p).toInt()] }
        fun summary(): String {
            val worst = frames.withIndex().sortedByDescending { it.value.totalMs }.take(3).joinToString { (i, f) ->
                "#%d %.1f ms (draw %.1f sync %.1f issue %.1f swap %.1f)".format(java.util.Locale.ROOT, i, f.totalMs, f.drawMs, f.syncMs, f.issueMs, f.swapMs)
            }
            return "%d frames, median %.1f, p95 %.1f, max %.1f ms; cache files cleared %d; worst %s".format(
                java.util.Locale.ROOT, frames.size, percentile(0.5), percentile(0.95), max, clearedFiles, worst,
            )
        }
    }

    fun drag(variant: String, clearShaderCache: Boolean): Result {
        val instr = InstrumentationRegistry.getInstrumentation()
        var cleared = 0
        if (clearShaderCache) {
            instr.targetContext.codeCacheDir.walkTopDown().filter { it.isFile && it.name.contains("shader") }.forEach { if (it.delete()) cleared++ }
        }
        if (variant == "heavy") LoupeSceneProbe.heavyJpeg = com.highsierralabs.photobench.testing.Fixtures.large12MpJpeg()
        LoupeSceneProbe.variant = variant
        LoupeWarmUp.enabled = !variant.endsWith("cold") && !variant.endsWith("prime")
        LoupeSceneProbe.lineX = 384.0
        LoupeSceneProbe.lineY = 256.0
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "loupe").putExtra("pb.theme", "light")
        val frames = Collections.synchronizedList(ArrayList<Frame>())
        val thread = HandlerThread("pb-frames").apply { start() }
        try {
            ActivityScenario.launch<DebugHostActivity>(intent).use { scenario ->
                instr.waitForIdleSync()
                Thread.sleep(if (variant.endsWith("late")) 8000 else 1000)
                val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
                    fun ms(id: Int) = m.getMetric(id) / 1e6
                    frames += Frame(
                        ms(FrameMetrics.TOTAL_DURATION), ms(FrameMetrics.DRAW_DURATION), ms(FrameMetrics.SYNC_DURATION),
                        ms(FrameMetrics.COMMAND_ISSUE_DURATION), ms(FrameMetrics.SWAP_BUFFERS_DURATION),
                    )
                }
                scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
                val state = LoupeSceneProbe.state!!
                val origin = LoupeSceneProbe.origin
                val m = state.contentToScreen
                val start = Vec2(origin.x + m.mapX(384.0, 0.0), origin.y + m.mapY(0.0, 520.0))
                val finger = V12Input.Finger(start)
                finger.moveTo(start + Vec2(150.0, -40.0), 1000, 60)
                finger.up()
                instr.waitForIdleSync()
                Thread.sleep(500)
                scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
            }
        } finally {
            thread.quitSafely()
            LoupeSceneProbe.variant = "real"
        }
        return Result(variant, frames.toList(), cleared)
    }
}
