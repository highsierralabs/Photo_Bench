package com.highsierralabs.photobench.feature.gallery

import android.graphics.Bitmap
import android.net.Uri
import android.os.OperationCanceledException
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The repairs of review 13 (round 1 of version 1.4) that need a device: a changed file is decoded again (#2), a big
 * refresh keeps the open picture (#3), the thumbnail fallback is bounded (#7), a tile leaving the screen cancels the
 * provider's call (#9), the viewer takes every touch over its area (#11), and the selection badges grow with large fonts
 * (#13). One seeded folder of twelve pictures, granted once through the real picker. Phone AVD.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GalleryReviewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var vm: GalleryViewModel? = null
    private var fontScale by mutableFloatStateOf(1f)
    private var dark by androidx.compose.runtime.mutableStateOf(false)

    @Before
    fun setUp() {
        HostCalls.clear()
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                val v: GalleryViewModel = viewModel(factory = GalleryViewModel.factory())
                vm = v
                PhotoBenchTheme(darkTheme = dark) { GalleryScreen(v, onBack = { HostCalls.backs++ }, onEdit = { HostCalls.edits += it }, onJoin = {}, onClean = {}) }
            }
        }
        waitTag(GalleryTags.GRID)
    }

    private fun waitTag(tag: String, ms: Long = 20_000) {
        compose.waitUntil(ms) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    private fun text(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun name(n: Int) = "pbtest_p%02d.jpg".format(n)

    private fun open(n: Int) {
        val t = GalleryTags.tile(name(n))
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(t))
        compose.onNodeWithTag(t).performClick()
        waitTag(GalleryTags.VIEWER)
        compose.waitUntil(5_000) { text(GalleryTags.VIEWER_TITLE) == name(n) }
    }

    /** #2: the open picture's file is overwritten with other pixels (and so a newer modified time): it is decoded again. */
    @Test
    fun a_aChangedFileIsDecodedAgain() {
        open(5)
        compose.waitUntil(5_000) { GalleryProbe.viewerDecodes[name(5)] == (480 to 360) }
        val f = folder.files.first { it.displayName == name(5) }
        SystemClock.sleep(1_100) // a modified time that differs at the provider's resolution
        GalleryDevice.context.contentResolver.openOutputStream(f.mediaUri!!, "wt")!!.use {
            it.write(GalleryDevice.jpeg(GalleryDevice.numbered(95, 360, 480)))
        }
        compose.runOnUiThread { vm!!.recheck() }
        val redecoded = runCatching { compose.waitUntil(10_000) { GalleryProbe.viewerDecodes[name(5)] == (360 to 480) } }.isSuccess
        TestReport.line("REVIEW13 #2 file overwritten while open: viewer decode now ${GalleryProbe.viewerDecodes[name(5)]}, title ${text(GalleryTags.VIEWER_TITLE)}")
        assertTrue("the viewer kept the old pixels (decode ${GalleryProbe.viewerDecodes[name(5)]})", redecoded)
        assertEquals(name(5), text(GalleryTags.VIEWER_TITLE))
    }

    /** #11: with the viewer open, a tap where the grid's Change folder lies does not reach it. */
    @Test
    fun b_theViewerTakesEveryTouchOverItsArea() {
        val b = compose.onNodeWithTag(GalleryTags.CHANGE_FOLDER).fetchSemanticsNode().boundsInRoot
        open(1)
        compose.onRoot().performTouchInput { click(Offset(b.center.x, b.center.y)) }
        SystemClock.sleep(1_500)
        val pkg = GalleryDevice.device.currentPackageName ?: ""
        val reached = pkg.contains("documentsui")
        if (reached) {
            repeat(8) {
                if (GalleryDevice.device.currentPackageName?.contains("documentsui") == true) {
                    GalleryDevice.device.pressBack()
                    SystemClock.sleep(300)
                }
            }
        }
        TestReport.line("REVIEW13 #11 tap at Change folder's place under the viewer: picker opened=$reached")
        assertFalse("the tap went through the viewer to Change folder", reached)
        waitTag(GalleryTags.VIEWER)
    }

    /** #13: at font scale 2, a selection's two-digit badge holds its number on one line, all of it shown. */
    @Test
    fun c_badgesGrowWithLargeFonts() {
        compose.runOnIdle { fontScale = 2f }
        compose.waitForIdle()
        val first = GalleryTags.tile(name(12))
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(first))
        compose.onNodeWithTag(first).performTouchInput { longClick() }
        for (n in 11 downTo 3) {
            val t = GalleryTags.tile(name(n))
            compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(t))
            compose.onNodeWithTag(t).performClick()
        }
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(GalleryTags.tile(name(3))))
        val badge = compose.onNodeWithTag(GalleryTags.number(name(3)), useUnmergedTree = true).fetchSemanticsNode()
        val results = ArrayList<TextLayoutResult>()
        badge.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val r = results.single()
        val needs = r.multiParagraph.intrinsics.maxIntrinsicWidth
        TestReport.line("REVIEW13 #13 badge \"${r.layoutInput.text}\" at font scale 2: ${r.lineCount} line(s), needs ${"%.1f".format(needs)} px, got ${r.size.width} px")
        compose.runOnIdle { fontScale = 1f }
        assertEquals("10", r.layoutInput.text.text)
        assertEquals("the badge's number wraps", 1, r.lineCount)
        // Not hasVisualOverflow: it misreads unwrapped text (AGENTS.md, version 1.3); the widths are compared instead.
        assertTrue("the badge's number is clipped: needs $needs px, got ${r.size.width}", needs <= r.size.width + 0.5f)
    }

    /** #7: the fallback's cover decode of a 300 x 20,000 picture for a 256 px tile stays within 4x the tile's area. */
    @Test
    fun d_theThumbnailFallbackIsBounded() {
        val file = File(GalleryDevice.context.cacheDir, "pbtest-tall.png")
        try {
            val tall = TestPictures.colourCard(300, 20_000, android.graphics.Color.rgb(40, 90, 160))
            file.writeBytes(Fixtures.encode(tall, FixtureFormat.PNG))
            tall.recycle()
            val b = GalleryImages.decodeFitting(GalleryDevice.context.contentResolver, Uri.fromFile(file), 256, 256, cover = true)!!
            TestReport.line("REVIEW13 #7 fallback cover decode of 300x20000 for a 256 px tile: ${b.width}x${b.height} (${b.allocationByteCount / 1024} KB)")
            assertTrue("${b.width}x${b.height}", b.width.toLong() * b.height <= 4L * 256 * 256)
            assertEquals(300.0 / 20_000, b.width.toDouble() / b.height, 0.002)
            b.recycle()
        } finally {
            file.delete()
        }
    }

    /** #9: a provider call blocked for a tile that leaves the screen is cancelled at once, not when it returns. */
    @Test
    fun e_aSlowThumbnailIsCancelledWhenItsTileLeaves() {
        val started = CountDownLatch(1)
        val signalled = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val job = scope.launch {
                GalleryImages.thumbnailWith(
                    useProvider = true,
                    fetch = { signal ->
                        signal.setOnCancelListener { signalled.countDown() }
                        started.countDown()
                        val until = SystemClock.uptimeMillis() + 10_000
                        while (!signal.isCanceled && SystemClock.uptimeMillis() < until) SystemClock.sleep(5)
                        if (signal.isCanceled) throw OperationCanceledException()
                        null
                    },
                    fallback = { null as Bitmap? },
                )
            }
            assertTrue("the provider call did not start", started.await(5, TimeUnit.SECONDS))
            val t0 = SystemClock.uptimeMillis()
            job.cancel()
            val reached = signalled.await(2, TimeUnit.SECONDS)
            val ms = SystemClock.uptimeMillis() - t0
            val ended = runBlocking { withTimeoutOrNull(3_000) { job.join(); true } } == true
            TestReport.line("REVIEW13 #9 cancelled a blocked provider call: signal cancelled=$reached after $ms ms, coroutine ended=$ended")
            assertTrue("the CancellationSignal was not cancelled within 2 s", reached)
            assertTrue(ended)
        } finally {
            scope.cancel()
        }
    }

    /**
     * Stranger's pass A: files added while the app is away appear when it comes back to the foreground (ON_START), in the
     * grid and under an open viewer, which stays on its picture.
     */
    @Test
    fun f_filesAddedWhileAwayAppearOnReturn() {
        val sc = compose.activityRule.scenario
        val before = vm!!.state.value.listing!!.pictures.size
        sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        folder.add("away1.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(401)), "image/jpeg")
        sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        val grid = runCatching { waitTag(GalleryTags.tile("pbtest_away1.jpg"), 15_000) }.isSuccess
        open(12)
        sc.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        folder.add("away2.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(402)), "image/jpeg")
        sc.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.waitUntil(15_000) { vm!!.state.value.listing?.pictures?.size == before + 2 }
        compose.waitForIdle()
        val shown = text(GalleryTags.VIEWER_TITLE)
        TestReport.line("STRANGER A files added while away: grid tile appeared=$grid; with the viewer open the listing grew to ${vm!!.state.value.listing?.pictures?.size}, viewer on $shown")
        assertTrue("a file added while the app was away did not appear on return", grid)
        assertEquals(name(12), shown)
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
    }

    /**
     * Stranger's pass C: in dark, a selected tile is clearly marked: a white frame along its edge, and the picture dimmed
     * (its centre at most 80% as bright as before), not only a thin light border. The same marks are drawn in light.
     */
    @Test
    fun g_aSelectedTileIsClearlyMarkedInDarkAndLight() {
        val d = GalleryDevice.context.resources.displayMetrics.density
        fun capture(tag: String): Bitmap {
            var b = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            if (b.config == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false)
            return b
        }
        fun whiteEdge(b: Bitmap): Double {
            val x = (2.5f * d).toInt()
            val rows = (b.height / 4 until b.height * 3 / 4)
            return rows.count { y -> val p = b.getPixel(x, y); ((p shr 16) and 0xFF) > 235 && ((p shr 8) and 0xFF) > 235 && (p and 0xFF) > 235 }.toDouble() / rows.count()
        }
        fun centre(b: Bitmap): Double {
            var sum = 0.0
            var n = 0
            for (y in b.height / 3 until b.height * 2 / 3 step 2) for (x in b.width / 3 until b.width * 2 / 3 step 2) {
                val p = b.getPixel(x, y)
                sum += 0.299 * ((p shr 16) and 0xFF) + 0.587 * ((p shr 8) and 0xFF) + 0.114 * (p and 0xFF)
                n++
            }
            return sum / n
        }
        val results = ArrayList<String>()
        for (theme in listOf(true, false)) {
            compose.runOnIdle { dark = theme }
            compose.waitForIdle()
            val tag = GalleryTags.tile(name(12))
            compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(tag))
            compose.waitUntil(5_000) { GalleryProbe.firstThumbDrawnNanos != 0L }
            SystemClock.sleep(300)
            val before = capture(tag)
            compose.onNodeWithTag(tag).performTouchInput { longClick() }
            compose.waitForIdle()
            val after = capture(tag)
            val line = "${if (theme) "dark" else "light"}: white edge ${"%.2f".format(whiteEdge(before))} -> ${"%.2f".format(whiteEdge(after))}, centre ${"%.0f".format(centre(before))} -> ${"%.0f".format(centre(after))}"
            results += line
            compose.onNodeWithTag(GalleryTags.SELECTION_CANCEL).performClick()
            compose.waitForIdle()
            assertTrue("$line: no white frame on the selected tile", whiteEdge(after) >= 0.9)
            assertTrue("$line: the selected picture is not dimmed", centre(after) <= 0.8 * centre(before))
        }
        TestReport.line("STRANGER C selected tile marks: ${results.joinToString("; ")}")
        compose.runOnIdle { dark = false }
    }

    /** #3: the newest picture open, 200 newer pictures arrive, a quiet re-read: the viewer stays on the same picture. */
    @Test
    fun z_aBigRefreshKeepsTheOpenPicture() {
        open(12)
        val before = vm!!.state.value.listing!!.pictures.size
        val variants = (0 until 5).map { GalleryDevice.jpeg(GalleryDevice.numbered(300 + it, 160, 120)) }
        for (i in 0 until 200) folder.add("new%03d.jpg".format(i), variants[i % variants.size], "image/jpeg")
        compose.runOnUiThread { vm!!.recheck() }
        compose.waitUntil(20_000) { vm!!.state.value.listing?.pictures?.size == before + 200 }
        compose.waitForIdle()
        SystemClock.sleep(300)
        compose.waitForIdle()
        val shown = text(GalleryTags.VIEWER_TITLE)
        val open = vm!!.state.value.viewer
        TestReport.line("REVIEW13 #3 200 newer pictures while ${name(12)} was open: viewer shows $shown, view model's open id ends ${open?.substringAfterLast('/')}")
        assertEquals("the viewer moved to another picture", name(12), shown)
        assertEquals(folder.documentId(name(12)), open)
    }

    companion object {
        internal lateinit var folder: SeededFolder

        @BeforeClass
        @JvmStatic
        fun seed() {
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("review")
            folder = f
            for (i in 1..12) {
                f.add("p%02d.jpg".format(i), GalleryDevice.jpeg(GalleryDevice.numbered(i)), "image/jpeg")
                f.touch("pbtest_p%02d.jpg".format(i), "2026010%d%02d00.00".format(1 + i / 10, i))
            }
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
