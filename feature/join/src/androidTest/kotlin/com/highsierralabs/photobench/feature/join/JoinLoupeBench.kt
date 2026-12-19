package com.highsierralabs.photobench.feature.join

import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.Locale

/**
 * The first loupe drag's frames on the join (PF-3, ED-11; T13's LoupeHitchBench for this host): the GPU shader cache files
 * emptied, the ruled scene, a 1 s held seam drag, every frame's FrameMetrics. A measurement, not a check: skipped without
 * `pb.bench` (so check-task does not run it). Run in its own process:
 * `node scripts/device.mjs instrument --on phone3 --task T07 --class com.highsierralabs.photobench.feature.join.JoinLoupeBench --arg pb.bench=<label>`.
 */
@RunWith(AndroidJUnit4::class)
class JoinLoupeBench {
    @get:Rule val rule = createEmptyComposeRule()

    @Test
    fun firstLoupeDrag() {
        val label = InstrumentationRegistry.getArguments().getString("pb.bench") ?: ""
        assumeTrue("a bench: pass pb.bench=<label>", label.isNotEmpty())
        val instr = InstrumentationRegistry.getInstrumentation()
        var cleared = 0
        instr.targetContext.codeCacheDir.walkTopDown().filter { it.isFile && it.name.contains("shader") }.forEach { if (it.delete()) cleared++ }
        val frames = Collections.synchronizedList(ArrayList<Double>())
        var atLift = 0
        var second = -1
        var secondLift = -1
        val thread = HandlerThread("pb-frames").apply { start() }
        try {
            JoinHost(rule, mapOf("pb.scene" to "ruled")).use { host ->
                host.ready()
                host.settle(1000)
                val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> frames += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
                host.scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
                val h = host.handle(HandleKind.SEAM, 0, Edge.RIGHT)
                val finger = Touch.down(h)
                try {
                    finger.moveTo(Vec2(h.x - 150.0, h.y - 40.0), 1000)
                } finally {
                    atLift = frames.size
                    finger.up()
                }
                host.settle(500)
                // pb.drags=2: the X, then the same drag again in the same process (is the lift's long frame a first-time one?).
                if (InstrumentationRegistry.getArguments().getString("pb.drags") == "2") {
                    host.onMain { host.vm.dropCut() }
                    host.settle(800)
                    second = frames.size
                    val f2 = Touch.down(h)
                    try {
                        f2.moveTo(Vec2(h.x - 150.0, h.y - 40.0), 1000)
                    } finally {
                        secondLift = frames.size
                        f2.up()
                    }
                    host.settle(500)
                }
                host.scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                host.onMain { host.vm.dropCut() }
            }
        } finally {
            thread.quitSafely()
        }
        val t = frames.toList()
        val sorted = t.sorted()
        fun p(q: Double) = if (sorted.isEmpty()) 0.0 else sorted[((sorted.size - 1) * q).toInt()]
        val worst = t.withIndex().sortedByDescending { it.value }.take(3).joinToString { (i, v) -> "#%d %.1f".format(Locale.ROOT, i, v) }
        // The drag (the loupe on screen) and what follows the lift (the X and checkmark appear) apart.
        val firstEnd = if (second >= 0) second else t.size
        val drag = t.take(atLift).maxOrNull() ?: 0.0
        val lift = t.subList(atLift.coerceAtMost(firstEnd), firstEnd).maxOrNull() ?: 0.0
        if (second >= 0) {
            TestReport.line(
                "T07 loupe bench %s, second drag: drag max %.1f, after its lift max %.1f ms".format(
                    Locale.ROOT, label, t.subList(second, secondLift).maxOrNull() ?: 0.0, t.drop(secondLift).maxOrNull() ?: 0.0,
                ),
            )
        }
        TestReport.line(
            "T07 loupe bench %s: %d frames (%d during the drag), median %.1f, p95 %.1f, max %.1f ms; drag max %.1f, after the lift max %.1f; shader cache files cleared %d; worst %s".format(
                Locale.ROOT, label, t.size, atLift, p(0.5), p(0.95), sorted.lastOrNull() ?: 0.0, drag, lift, cleared, worst,
            ),
        )
    }
}
