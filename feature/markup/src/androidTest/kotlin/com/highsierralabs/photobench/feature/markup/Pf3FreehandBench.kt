package com.highsierralabs.photobench.feature.markup

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Mark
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * PF-3's freehand case (one of three, with T05's two): in this module's debug host (the stand-in host, the real Imaging and
 * CanvasMarkPainter) on the largest photo in photoDir, or the 12 MP generated card in the dry run, Freehand is chosen and a
 * 2 s stroke is injected at the display's refresh rate: a spiral of three turns across 60% of the viewport. Frame statistics
 * from `dumpsys gfxinfo`; one history entry; settle = release to commit. Judged by `device-suite.mjs --phone` from the PF3
 * line (architecture.md §5). Started with ActivityScenario, not a Compose test rule, whose clock drives recomposition.
 */
@PhoneSuite
@RunWith(AndroidJUnit4::class)
class Pf3FreehandBench {
    private var photo: PhonePhoto? = null

    @After
    fun close() {
        photo?.close()
        photo = null
    }

    @Test
    fun freehandStroke() {
        val ctx = Dev.instr.targetContext
        val (file: File, name: String) = if (PhonePhotos.available) {
            val p = PhonePhotos.largest(ctx) ?: throw AssertionError("photoDir has no photo")
            photo = p
            p.file to p.name
        } else {
            val f = Fixtures.large12MpJpeg()
            f to f.name
        }
        val size = SavedFiles.sizeOf(file)
        MarkupHostProbe.state = null
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.theme", "light").putExtra("pb.orientation", "portrait").putExtra("pb.picture", "file:" + file.path)
        ActivityScenario.launch<DebugHostActivity>(intent).use { sc ->
            val until = SystemClock.uptimeMillis() + 120_000
            while (MarkupHostProbe.state == null && SystemClock.uptimeMillis() < until) SystemClock.sleep(100)
            Dev.settle(800)
            Dev.waitForPicture(sc)
            Dev.tapTag(MarkupTags.kind(MarkKind.FREEHAND))
            val r = Dev.pictureRect(sc)
            val vp = Dev.onMain(sc) { it.viewport.viewportSize }
            val c = Vec2((r.left + r.right) / 2.0, (r.top + r.bottom) / 2.0)
            val radius = 0.3 * min(vp.width, vp.height)
            val n = 180
            val spiral = (0..n).map { i ->
                val t = i.toDouble() / n
                val a = t * 3 * 2 * Math.PI
                val k = radius * (0.15 + 0.85 * t)
                c + Vec2(k * cos(a), k * sin(a))
            }
            val hz = FrameStats.refreshHz()
            val pkg = ctx.packageName
            val h0 = Dev.history(sc)
            Dev.settle(600)
            FrameStats.reset(pkg)
            InputInjector.drag(spiral, 2000, hz.roundToInt().coerceAtLeast(30))
            val up = SystemClock.uptimeMillis()
            var settle = -1L
            while (SystemClock.uptimeMillis() - up < 2000) {
                if (Dev.onMain(sc) { it.session.history.size } > h0) {
                    settle = SystemClock.uptimeMillis() - up
                    break
                }
                SystemClock.sleep(4)
            }
            Dev.instr.waitForIdleSync()
            SystemClock.sleep(300)
            val s = FrameStats.read(pkg)
            fun f(v: Double) = String.format(Locale.ROOT, "%.2f", v)
            TestReport.line(
                "PF3 case=freehand photo=$name size=${size.width}x${size.height} frames=${s.frames} refreshHz=${f(s.refreshHz)} " +
                    "median=${f(s.medianMs)} p95=${f(s.p95Ms)} max=${f(s.maxMs)} settle=${if (settle < 0) 9999 else settle}",
            )
            assertEquals("the stroke did not add exactly one history entry", h0 + 1, Dev.history(sc))
            val m = Dev.onMain(sc) { it.session.committed.marks.last() }
            assertTrue("the stroke is not a freehand mark", m is Mark.Freehand)
            TestReport.line("T06 PF3 stroke kept ${(m as Mark.Freehand).points.size} points")
        }
    }
}
