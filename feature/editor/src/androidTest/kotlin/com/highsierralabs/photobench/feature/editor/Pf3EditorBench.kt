package com.highsierralabs.photobench.feature.editor

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.FrameStats
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PhonePhoto
import com.highsierralabs.photobench.testing.PhonePhotos
import com.highsierralabs.photobench.testing.PhoneSuite
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * PF-3 (two of its three cases, with T06's Pf3FreehandBench): a real 2 s drag of the crop handle and of the straighten dial
 * in the debug host under ActivityScenario (not a Compose test rule, whose clock would drive recomposition), on the largest
 * photo of the phone suite's folder, or Fixtures.large12MpJpeg() in the dry run. Frame statistics from dumpsys gfxinfo; one
 * PF3 line a case, judged by device-suite.mjs; this asserts only that the drag added one history entry.
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class Pf3EditorBench {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private var photo: PhonePhoto? = null

    @After
    fun closePhoto() {
        photo?.close()
        photo = null
    }

    private class Picture(val file: File, val name: String, val size: IntSize)

    private fun picture(): Picture {
        val ctx = instr.targetContext
        val p = if (PhonePhotos.available) PhonePhotos.largest(ctx) else null
        if (p != null) {
            photo = p
            return Picture(p.file, p.name, p.size)
        }
        val f = Fixtures.large12MpJpeg()
        return Picture(f, f.name, SavedFiles.sizeOf(f))
    }

    private fun run(case: String, path: (EditorRig) -> List<Vec2>) {
        val pic = picture()
        EditorRig("pb.tool" to "geometry", "pb.picture" to "file:${pic.file.path}").use { rig ->
            val pkg = instr.targetContext.packageName
            val hz = FrameStats.refreshHz()
            val points = path(rig)
            val h0 = rig.historySize()
            rig.settle(600)
            FrameStats.reset(pkg)
            InputInjector.drag(points, 2000, hz.roundToInt().coerceAtLeast(30))
            val up = SystemClock.uptimeMillis()
            var settle = -1L
            while (SystemClock.uptimeMillis() - up < 2000) {
                if (rig.main { it.session.history.size } > h0) {
                    settle = SystemClock.uptimeMillis() - up
                    break
                }
                SystemClock.sleep(4)
            }
            instr.waitForIdleSync()
            SystemClock.sleep(300)
            val s = FrameStats.read(pkg)
            fun f(v: Double) = String.format(Locale.ROOT, "%.2f", v)
            TestReport.line(
                "PF3 case=$case photo=${pic.name} size=${pic.size.width}x${pic.size.height} frames=${s.frames} refreshHz=${f(s.refreshHz)} " +
                    "median=${f(s.medianMs)} p95=${f(s.p95Ms)} max=${f(s.maxMs)} settle=${if (settle < 0) 9999 else settle}",
            )
            assertEquals("the drag did not add exactly one history entry", h0 + 1, rig.historySize())
        }
    }

    /** The bottom-right corner inward 30% of the box, back out 20%, then in again, over 2 s. */
    @Test
    fun cropHandleDrag() = run("cropHandleDrag") { rig ->
        val br = rig.handle(CropHandle.BOTTOM_RIGHT) - Vec2(4.0, 4.0)
        val b = rig.boxOnScreen()
        val inward = Vec2(-0.3 * b.width, -0.3 * b.height)
        val out = Vec2(0.2 * b.width, 0.2 * b.height)
        listOf(br, br + inward, br + inward + out, br + inward)
    }

    /**
     * (v1.2, M10 follow-up) Not a PF-3 case and no PF3 line: the frames of opening Crop & turn the first time, where the
     * loupe's warm-up (T13's rememberLoupe and primeLoupe) has its one-time stall. One `T05 OPEN` line, judged by no one.
     */
    @Test
    fun openGeometryTool() {
        val pic = picture()
        EditorRig("pb.picture" to "file:${pic.file.path}").use { rig ->
            val pkg = instr.targetContext.packageName
            rig.settle(800)
            FrameStats.reset(pkg)
            val t0 = SystemClock.uptimeMillis()
            rig.find(EditorTags.tool(GeometryTool.ID)).click()
            instr.waitForIdleSync()
            val idle = SystemClock.uptimeMillis() - t0
            SystemClock.sleep(1500)
            instr.waitForIdleSync()
            val s = FrameStats.read(pkg)
            fun f(v: Double) = String.format(Locale.ROOT, "%.2f", v)
            TestReport.line(
                "T05 OPEN case=openGeometryTool photo=${pic.name} size=${pic.size.width}x${pic.size.height} frames=${s.frames} " +
                    "median=${f(s.medianMs)} p95=${f(s.p95Ms)} max=${f(s.maxMs)} idleAfterTapMs=$idle",
            )
            assertEquals("the tool did not open", GeometryTool.ID, rig.main { it.toolId })
        }
    }

    /** The dial from 0 to about +20 degrees and back to about -10, over 2 s. */
    @Test
    fun straightenDrag() = run("straightenDrag") { rig ->
        val d = rig.main { EditorHostProbe.probe.dialInWindow }
        val c = Vec2(d.center.x.toDouble(), d.center.y.toDouble())
        val px = StraightenDial.DP_PER_DEGREE * instr.targetContext.resources.displayMetrics.density
        listOf(c, c + Vec2(-20.0 * px, 0.0), c + Vec2(10.0 * px, 0.0))
    }
}
