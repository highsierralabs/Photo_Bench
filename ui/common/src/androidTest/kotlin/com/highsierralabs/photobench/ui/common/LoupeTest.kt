package com.highsierralabs.photobench.ui.common

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * ED-11, the crop magnifier (architecture.md §12.3), on the debug host's loupe scene: while a scripted drag of the vertical
 * crop line is held (down and moves, no lift), the loupe is up and left of the finger, its centre line falls on the crop
 * edge (the card's columns are numbered by colour: the columns either side of the loupe's line are the card's columns
 * either side of the edge, magnified 3x), and after the lift it is gone.
 */
@RunWith(AndroidJUnit4::class)
class LoupeTest {
    private val instr = InstrumentationRegistry.getInstrumentation()

    private inline fun <T> shot(f: (Bitmap) -> T): T {
        val b = Screen.capture()
        try { return f(b) } finally { b.recycle() }
    }

    /**
     * Review findings 13 and 3: with a detail picture unlike the base (blue at 50% over the opaque card), the loupe shows the
     * detail in place of the base: blue at 50% over the backdrop. A no-op LoupeDetail.draw leaves the card's colour; a draw
     * over the base mixes blue with the card.
     */
    @Test
    fun heldDragShowsTheDetailInPlaceOfTheBase() {
        LoupeSceneProbe.lineX = 384.0
        LoupeSceneProbe.lineY = 256.0
        LoupeSceneProbe.detailPicture = "blue50"
        try {
            val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
                .putExtra("pb.scene", "loupe").putExtra("pb.theme", "light")
            ActivityScenario.launch<DebugHostActivity>(intent).use {
                instr.waitForIdleSync()
                Thread.sleep(500)
                val state = LoupeSceneProbe.state!!
                val origin = LoupeSceneProbe.origin
                val m0 = state.contentToScreen
                val start = Vec2(origin.x + m0.mapX(LoupeSceneProbe.lineX, 0.0), origin.y + m0.mapY(0.0, 520.0))
                val finger = V12Input.Finger(start)
                finger.moveTo(start + Vec2(90.0, -20.0), 300)
                instr.waitForIdleSync()
                Thread.sleep(600)
                assertTrue("the loupe is not showing while the finger is down", LoupeSceneProbe.holding)
                val calls = (LoupeSceneProbe.imaging as com.highsierralabs.photobench.testing.FakeImaging).regionCalls
                assertTrue("no detail was asked for or held: ${calls.size} call(s)", calls.isNotEmpty() && LoupeSceneProbe.detailHeld)
                val loupe = LoupeSceneProbe.loupe!!
                val c = Vec2(origin.x + LoupeSceneProbe.centre.x.toDouble(), origin.y + LoupeSceneProbe.centre.y.toDouble())
                val r = loupe.diameterPx / 2.0
                val bd = loupe.backdropArgb
                fun mix(ch: Int) = (((bd shr ch) and 0xFF) + (((LoupeSceneProbe.BLUE50 shr ch) and 0xFF))) / 2
                val want = intArrayOf(mix(16), mix(8), mix(0))
                val got = shot { b -> listOf(Vec2(0.4, -0.4), Vec2(-0.5, 0.3), Vec2(0.4, 0.4)).map { o -> b.getPixel((c.x + o.x * r).roundToInt(), (c.y + o.y * r).roundToInt()) } }
                finger.up()
                for (p in got) {
                    val rgb = intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                    TestReport.line("T13 loupe detail colour (%d,%d,%d), want (%d,%d,%d) (50%% blue over the backdrop)".format(java.util.Locale.ROOT, rgb[0], rgb[1], rgb[2], want[0], want[1], want[2]))
                    for (i in 0..2) assertTrue(
                        "the loupe shows (${rgb.joinToString()}), not the detail in place of the base (${want.joinToString()})",
                        abs(rgb[i] - want[i]) <= 12,
                    )
                }
            }
        } finally {
            LoupeSceneProbe.detailPicture = "card"
        }
    }

    /**
     * Review finding 5: region A held, a move far enough to ask for B, back to A while B renders and held still. The loupe must
     * end with a region covering A (B cancelled, or its result not put in A's place).
     */
    @Test
    fun reversingWhileARegionRendersEndsWithTheNewestFocusCovered() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val bitmap = LoupeSceneProbe.card()
        val fake = com.highsierralabs.photobench.testing.FakeImaging({ bitmap })
        var calls = 0
        val imaging = object : com.highsierralabs.photobench.contracts.Imaging by fake {
            override suspend fun renderRegion(
                doc: com.highsierralabs.photobench.core.model.EditDoc, frame: com.highsierralabs.photobench.contracts.ToolFrame,
                frameRect: com.highsierralabs.photobench.core.model.RectD, scale: Double,
            ): com.highsierralabs.photobench.contracts.RenderedRegion {
                calls++
                if (calls == 2) gate.await()
                return fake.renderRegion(doc, frame, frameRect, scale)
            }
        }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())
        val doc = com.highsierralabs.photobench.core.model.EditDoc.unedited(PreviewSceneProbe.ref(com.highsierralabs.photobench.core.model.IntSize(960, 640)))
        lateinit var detail: LoupeDetail
        lateinit var loupe: Loupe
        instr.runOnMainSync {
            loupe = Loupe(300f, 3f, 0f, 1f, 0xFFE4E4E4.toInt())
            detail = LoupeDetail(imaging, scope, 0L)
        }
        val ff = com.highsierralabs.photobench.contracts.ToolFrame.OUTPUT
        val a = Vec2(200.0, 300.0)
        val b = Vec2(420.0, 300.0)
        fun covers(focus: Vec2): Boolean {
            var ok = false
            instr.runOnMainSync {
                val h = detail.region
                ok = h != null && !h.isReleased && h.frameRect.left <= focus.x - 50 && h.frameRect.right >= focus.x + 50
            }
            return ok
        }
        try {
            instr.runOnMainSync { detail.request(doc, ff, a, 1.0, loupe) }
            assertTrue("region A never came", V12Input.waitFor(5000) { covers(a) })
            instr.runOnMainSync { detail.request(doc, ff, b, 1.0, loupe) }
            assertTrue("region B was not asked for", V12Input.waitFor(5000) { calls >= 2 })
            instr.runOnMainSync { detail.request(doc, ff, a, 1.0, loupe) } // back to A, still held
            gate.complete(Unit)
            Thread.sleep(800)
            instr.waitForIdleSync()
            var held = ""
            instr.runOnMainSync { held = detail.region.toString() }
            TestReport.line("T13 loupe reversal: $calls render call(s), held $held, newest focus $a")
            assertTrue("after reversing to A while B rendered, the held region ($held) does not cover A", covers(a))
        } finally {
            instr.runOnMainSync { detail.clear() }
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            bitmap.recycle()
        }
    }

    @Test
    fun heldDragShowsTheEdgeColumnAtTheCentre() {
        LoupeSceneProbe.lineX = 384.0
        LoupeSceneProbe.lineY = 256.0
        val intent = Intent(ApplicationProvider.getApplicationContext(), DebugHostActivity::class.java)
            .putExtra("pb.scene", "loupe").putExtra("pb.theme", "light")
        ActivityScenario.launch<DebugHostActivity>(intent).use {
            instr.waitForIdleSync()
            Thread.sleep(500)
            val state = LoupeSceneProbe.state!!
            val origin = LoupeSceneProbe.origin
            val m0 = state.contentToScreen
            fun toScreen(p: Offset) = Vec2(origin.x + p.x.toDouble(), origin.y + p.y.toDouble())
            val start = Vec2(origin.x + m0.mapX(LoupeSceneProbe.lineX, 0.0), origin.y + m0.mapY(0.0, 520.0))

            // Down on the vertical line, then moves to the right; the finger stays down.
            val finger = V12Input.Finger(start)
            finger.moveTo(start + Vec2(90.0, -20.0), 300)
            instr.waitForIdleSync()
            Thread.sleep(600)
            assertTrue("the loupe is not showing while the finger is down", LoupeSceneProbe.holding)
            val calls = (LoupeSceneProbe.imaging as com.highsierralabs.photobench.testing.FakeImaging).regionCalls
            TestReport.line("T13 loupe detail: ${calls.size} region call(s), held=${LoupeSceneProbe.detailHeld}, last ${calls.lastOrNull()?.let { "${it.frameRect} scale=${it.scale}" }}")
            assertTrue("no sharper copy was asked for or shown", calls.isNotEmpty() && LoupeSceneProbe.detailHeld)
            val loupe = LoupeSceneProbe.loupe!!
            val c = toScreen(LoupeSceneProbe.centre)
            val f = toScreen(LoupeSceneProbe.finger)
            val lineX = LoupeSceneProbe.lineX
            val m = state.contentToScreen
            val r = loupe.diameterPx / 2.0
            val k = loupe.magnification * m.sx
            TestReport.line("T13 loupe finger=(%.1f,%.1f) centre=(%.1f,%.1f) lineX=%.2f px/content=%.4f".format(java.util.Locale.ROOT, f.x, f.y, c.x, c.y, lineX, k))
            assertTrue("the loupe is not left of the finger", c.x < f.x - 50)
            assertTrue("the loupe is not above the finger", c.y < f.y - 50)
            assertEquals("the focus is not on the crop line", origin.x + m.mapX(lineX, 0.0), origin.x + LoupeSceneProbe.focus.x.toDouble(), 0.5)

            val (lineCentre, samples) = shot { b ->
                val y = (c.y - 0.4 * r).roundToInt()
                // The light line: the white pixels across the row near the centre.
                val whites = ((c.x - 0.8 * r).toInt()..(c.x + 0.8 * r).toInt()).filter { x ->
                    val p = b.getPixel(x, y)
                    ((p shr 16) and 0xFF) >= 248 && ((p shr 8) and 0xFF) >= 248 && (p and 0xFF) >= 248
                }
                assertTrue("no light line in the loupe", whites.isNotEmpty())
                val lc = (whites.first() + whites.last()) / 2.0
                // Columns either side of the line (past its dark edge) and further out (the magnification).
                val edge = loupe.lineEdgePx / 2.0 + 4.0
                val offsets = listOf(-edge, edge, -0.6 * r, 0.6 * r, -0.3 * r, 0.3 * r)
                lc to offsets.map { dx ->
                    val px = (c.x + dx).roundToInt()
                    Triple(dx, b.getPixel(px, y), lineX + (px - c.x) / k)
                }
            }
            finger.up()
            TestReport.line("T13 loupe light line centre %.1f, loupe centre %.1f".format(java.util.Locale.ROOT, lineCentre, c.x))
            assertEquals("the loupe's line is not at its centre (the crop edge)", c.x, lineCentre, 1.5)
            for ((dx, argb, cx) in samples) {
                val want = floor(cx / LoupeSceneProbe.COLUMN).toInt()
                val got = LoupeSceneProbe.columnOf(argb)
                val toBoundary = abs(cx - Math.round(cx / LoupeSceneProbe.COLUMN) * LoupeSceneProbe.COLUMN.toDouble()) * k
                TestReport.line("T13 loupe at %+.0f px: column %d, expected %d (content x %.2f)".format(java.util.Locale.ROOT, dx, got, want, cx))
                if (toBoundary < 3.0) assertTrue("at $dx: column $got, expected $want or its neighbour", got == want || got == want - 1 || got == want + 1)
                else assertEquals("at %+.0f px the loupe shows column %d, not the card's column %d".format(dx, got, want), want, got)
            }

            // After the lift it is gone: the screen at its centre is the card itself there.
            instr.waitForIdleSync()
            Thread.sleep(500)
            assertFalse("the loupe is still held after the lift", LoupeSceneProbe.holding)
            var sx = c.x
            fun contentAt(x: Double) = state.screenToContent(Offset((x - origin.x).toFloat(), (c.y - origin.y).toFloat())).x
            // Off a column boundary, where the card's own drawing blends two columns.
            val b0 = contentAt(sx)
            if (abs(b0 - Math.round(b0 / LoupeSceneProbe.COLUMN) * LoupeSceneProbe.COLUMN.toDouble()) * m.sx < 3.0) sx += 6.0
            val after = shot { b -> b.getPixel(sx.roundToInt(), c.y.roundToInt()) }
            val plainCol = floor(contentAt(sx.roundToInt().toDouble()) / LoupeSceneProbe.COLUMN).toInt()
            assertEquals("after the lift the loupe's place does not show the card", plainCol, LoupeSceneProbe.columnOf(after))
        }
    }
}
