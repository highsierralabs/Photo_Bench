package com.highsierralabs.photobench.feature.gallery

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 1.4.1 (the operator's request of 2026-12-19): a real two-finger pinch on the grid changes its column count by steps and
 * stops at the ends; the level survives a recreate and a new process (its own preferences file); a pinch starts no
 * selection and opens no viewer and keeps the picture under the fingers in view; at three columns or fewer a portrait and a
 * landscape picture's tiles have their pictures' aspect, above three they are square; taps, long press, the selection and
 * the viewer work after a level change. On the debug host with the app's own factory, one seeded folder of generated
 * pictures, portrait and landscape mixed. Phone AVD, portrait.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GalleryPinchTest {
    @get:Rule val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<DebugHostActivity>? = null

    @Before
    fun setUp() {
        HostCalls.clear()
        GalleryDevice.clearMemory()
    }

    @After
    fun tearDown() {
        scenario?.close()
        scenario = null
    }

    private fun launch(): ActivityScenario<DebugHostActivity> = ActivityScenario.launch(DebugHostActivity::class.java).also {
        scenario = it
        waitTag(GalleryTags.GRID)
        compose.waitForIdle()
    }

    private fun waitTag(tag: String, ms: Long = 20_000) {
        compose.waitUntil(ms) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    private fun exists(tag: String) = runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess

    private fun text(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(tag))
        compose.waitForIdle()
    }

    private fun grid(): Rect = compose.onNodeWithTag(GalleryTags.GRID).fetchSemanticsNode().boundsInWindow

    /** Every placed picture or folder tile inside the grid's area, by tag. */
    private fun tiles(): Map<String, Rect> {
        val g = grid()
        val m = SemanticsMatcher("a tile") { n ->
            val t = n.config.getOrNull(SemanticsProperties.TestTag) ?: ""
            t.startsWith("pb.gallery.tile.") || t.startsWith("pb.gallery.folder.")
        }
        return compose.onAllNodes(m).fetchSemanticsNodes().associate { it.config[SemanticsProperties.TestTag] to it.boundsInWindow }
            .filterValues { it.bottom > g.top + 1 && it.top < g.bottom - 1 && it.width > 0 }
    }

    /** The tiles wholly inside the grid (a tile cut by the grid's edge reports a clipped box, its left edge moved too). */
    private fun wholeTiles(): Map<String, Rect> {
        val g = grid()
        val all = tiles()
        val whole = all.filterValues { it.top >= g.top + 1 && it.bottom <= g.bottom - 1 }
        return whole.ifEmpty { all }
    }

    /** The grid's columns, counted from the tiles' left edges. */
    private fun columns(): Int {
        val t = wholeTiles()
        val n = t.values.map { (it.left / 4f).roundToInt() }.distinct().size
        if (n != GalleryProbe.gridColumns) TestReport.line("PINCH DEBUG counted $n, composed ${GalleryProbe.gridColumns}: " + t.entries.sortedBy { it.value.top }.joinToString { it.key.removePrefix("pb.gallery.") + "@" + it.value.left.toInt() + "," + it.value.top.toInt() + "/" + it.value.width.toInt() + "x" + it.value.height.toInt() })
        return n
    }

    /** The window's place on the screen (the host draws edge to edge; checked, not assumed). */
    private fun windowOrigin(): Pair<Int, Int> {
        val xy = IntArray(2)
        scenario!!.onActivity { a -> a.window.decorView.getLocationOnScreen(xy) }
        return xy[0] to xy[1]
    }

    /** A real two-finger pinch (UiAutomation events), horizontal, centred at (fx, fy) of the grid's width and height. */
    private fun pinch(fromSpan: Double, toSpan: Double, fx: Float = 0.5f, fy: Float = 0.5f, ms: Long = 500) {
        val g = grid()
        val (ox, oy) = windowOrigin()
        InputInjector.pinch(Vec2(ox + g.left + g.width * fx.toDouble(), oy + g.top + g.height * fy.toDouble()), fromSpan, toSpan, ms)
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
    }

    /** One step in (more columns) or out (fewer): a ratio of 0.76 or 1.32, past one threshold and short of the second. */
    private fun stepIn(fy: Float = 0.5f) = pinch(500.0, 380.0, fy = fy)
    private fun stepOut(fy: Float = 0.5f) = pinch(380.0, 500.0, fy = fy)

    /**
     * Two fingers held on the screen between moves (UiAutomation events, horizontal about a centre in screen px), so a case
     * can look at the grid while the fingers are still down. [up] always lifts both (AGENTS.md, version 1.2: a run that
     * dies between down and up leaves the pointer down).
     */
    private inner class TwoFingers(private val cx: Double, private val cy: Double, startSpan: Double) {
        private val down = android.os.SystemClock.uptimeMillis()
        private val props = Array(2) { android.view.MotionEvent.PointerProperties().apply { id = it; toolType = android.view.MotionEvent.TOOL_TYPE_FINGER } }
        private var span = startSpan

        private fun ev(action: Int, count: Int, s: Double): android.view.MotionEvent {
            val coords = Array(2) { i ->
                android.view.MotionEvent.PointerCoords().apply {
                    x = (cx + (if (i == 0) -0.5 else 0.5) * s).toFloat(); y = cy.toFloat(); pressure = 1f; size = 1f
                }
            }
            return android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, count, props, coords, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
        }

        private fun inject(e: android.view.MotionEvent) {
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            check(GalleryDevice.inst.uiAutomation.injectInputEvent(e, true)) { "injectInputEvent refused" }
            e.recycle()
        }

        init {
            inject(ev(android.view.MotionEvent.ACTION_DOWN, 1, span))
            inject(ev(android.view.MotionEvent.ACTION_POINTER_DOWN or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, span))
        }

        /** Moves the fingers to [to] span in [ms], 60 moves a second. */
        fun moveTo(to: Double, ms: Long) {
            val from = span
            val steps = kotlin.math.max(1, (ms * 60 / 1000).toInt())
            val t0 = android.os.SystemClock.uptimeMillis()
            for (i in 1..steps) {
                android.os.SystemClock.sleep(kotlin.math.max(0, t0 + ms * i / steps - android.os.SystemClock.uptimeMillis()))
                span = from + (to - from) * i / steps
                inject(ev(android.view.MotionEvent.ACTION_MOVE, 2, span))
            }
        }

        fun up() {
            inject(ev(android.view.MotionEvent.ACTION_POINTER_UP or (1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, span))
            inject(ev(android.view.MotionEvent.ACTION_UP, 1, span))
        }
    }

    private fun fingersAtGridCentre(span: Double): TwoFingers {
        val g = grid()
        val (ox, oy) = windowOrigin()
        return TwoFingers(ox + g.center.x.toDouble(), oy + g.center.y.toDouble(), span)
    }

    private fun settle() {
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
    }

    private fun assertNoSelectionNoViewer(what: String) {
        assertTrue("$what started a selection", !exists(GalleryTags.SELECTION_COUNT))
        assertTrue("$what opened the viewer", !exists(GalleryTags.VIEWER))
        assertTrue("$what handed something out", HostCalls.edits.isEmpty() && HostCalls.joins.isEmpty() && HostCalls.cleans.isEmpty())
    }

    @Test
    fun a_pinchStepsTheColumnsAndStopsAtTheEnds() {
        GalleryDevice.storeTileDp(null)
        launch()
        val start = columns()
        TestReport.line("PINCH start (nothing stored): $start columns, stored ${GalleryDevice.prefsContent(PrefsViewStore.FILE)}")
        assertEquals("the starting level is 1.4.0's grid (3 columns at 411 dp)", 3, start)
        val inward = ArrayList<Int>()
        repeat(4) { stepIn(); inward += columns() }
        val outward = ArrayList<Int>()
        repeat(6) { stepOut(); outward += columns() }
        TestReport.line("PINCH one step at a time: in ${listOf(start) + inward}; out $outward")
        assertEquals(listOf(4, 5, 6, 6), inward)
        assertEquals(listOf(5, 4, 3, 2, 1, 1), outward)
        assertNoSelectionNoViewer("a pinch")
        // One long pinch in steps live all the way, and stops at six.
        pinch(950.0, 110.0, ms = 1_200)
        val all = columns()
        TestReport.line("PINCH one long pinch in from 1 column: $all columns; stored ${GalleryDevice.prefsContent(PrefsViewStore.FILE)}")
        assertEquals(6, all)
        assertEquals(mapOf(PrefsViewStore.KEY to 62), GalleryDevice.prefsContent(PrefsViewStore.FILE))
        assertNoSelectionNoViewer("a long pinch")
    }

    /** The picture under the fingers stays under them across a step (pinched low on the screen, where it would leave). */
    @Test
    fun b_thePictureUnderTheFingersStaysInView() {
        GalleryDevice.storeTileDp(74) // five columns
        launch()
        assertEquals(5, columns())
        compose.onNodeWithTag(GalleryTags.GRID).performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f) }
        compose.waitForIdle()
        Thread.sleep(500)
        val g = grid()
        val fy = 0.75f
        val y = g.top + g.height * fy
        val x = g.left + g.width * 0.5f
        val before = tiles()
        val (tag, box) = before.entries.minBy { (_, r) -> if (r.contains(androidx.compose.ui.geometry.Offset(x, y))) 0f else abs(r.center.y - y) + abs(r.center.x - x) }
        val firstBefore = before.entries.minBy { it.value.top }.key
        stepOut(fy)
        val after = tiles()
        val now = after[tag]
        TestReport.line(
            "PINCH focal: $tag under the fingers at y=${y.toInt()} (its box ${box.top.toInt()}..${box.bottom.toInt()}), 5 -> ${columns()} columns: " +
                "now ${now?.let { "${it.top.toInt()}..${it.bottom.toInt()}" } ?: "not on screen"}; top item before $firstBefore",
        )
        assertEquals(4, columns())
        assertTrue("the picture under the fingers left the screen", now != null)
        val f = (y - box.top) / box.height
        val expectedTop = y - f * now!!.height
        assertTrue("the picture under the fingers moved ${now.top - expectedTop} px from where the rule puts it", abs(now.top - expectedTop) < g.height * 0.1f)
        assertNoSelectionNoViewer("a pinch")
    }

    /** At three columns or fewer, whole pictures in their own aspect; above three, square crops. */
    @Test
    fun c_fullFrameAtThreeOrFewerSquareAbove() {
        val rows = ArrayList<String>()
        for ((dp, cols) in listOf(240 to 1, 160 to 2, 104 to 3, 92 to 4, 62 to 6)) {
            GalleryDevice.clearMemory()
            GalleryDevice.storeTileDp(dp)
            launch()
            assertEquals("level $dp dp", cols, columns())
            for (n in listOf(PORTRAIT, LANDSCAPE)) {
                compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(GalleryTags.tile(n)))
                compose.waitUntil(10_000) { GalleryProbe.thumbLoads.containsKey(n) }
            }
            compose.waitForIdle()
            val got = HashMap<String, Float>()
            for (n in listOf(PORTRAIT, LANDSCAPE)) {
                compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(GalleryTags.tile(n)))
                compose.waitForIdle()
                val r = compose.onNodeWithTag(GalleryTags.tile(n)).fetchSemanticsNode().boundsInWindow
                got[n] = r.width / r.height
            }
            // The folder tile keeps its name inside it at every level (at six columns it is 64 dp wide).
            scrollTo(GalleryTags.folder("Sub"))
            val folderBox = compose.onNodeWithTag(GalleryTags.folder("Sub")).fetchSemanticsNode().boundsInWindow
            val nameBox = compose.onNode(androidx.compose.ui.test.hasText("Sub").and(androidx.compose.ui.test.hasAnyAncestor(hasTestTag(GalleryTags.folder("Sub")))), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInWindow
            // A whole line of text, not squeezed (the 1.4.0 layout left it 5 px of a 64 dp tile at six columns).
            val line = 12f * GalleryDevice.context.resources.displayMetrics.density
            val nameInside = nameBox.height >= line && nameBox.top >= folderBox.top - 1f && nameBox.bottom <= folderBox.bottom + 1f
            rows += "$cols col: folder tile ${folderBox.width.toInt()}x${folderBox.height.toInt()}, its name ${nameBox.top.toInt() - folderBox.top.toInt()}..${nameBox.bottom.toInt() - folderBox.top.toInt()} inside=$nameInside"
            assertTrue("$cols columns: the folder's name is not inside its tile ($nameBox in $folderBox)", nameInside)
            // In full frame a folder tile is a square of at most 140 dp, a band of that height beyond (1.4.1).
            val maxFolder = GridLevels.FOLDER_MAX_HEIGHT_DP * GalleryDevice.context.resources.displayMetrics.density + 1f
            assertTrue("$cols columns: folder tile ${folderBox.height} px tall (at most $maxFolder, or square)", folderBox.height <= maxFolder || abs(folderBox.width - folderBox.height) <= 1f)
            if (cols <= 3) assertTrue("$cols columns: folder tile ${folderBox.height} px, over $maxFolder", folderBox.height <= maxFolder)
            val loads = listOf(PORTRAIT, LANDSCAPE).joinToString { n -> GalleryProbe.thumbLoads[n]!!.let { (w, h, px) -> "$n ${w}x$h for $px px" } }
            rows += "$cols col (${dp} dp): portrait tile ${"%.3f".format(got[PORTRAIT])}, landscape tile ${"%.3f".format(got[LANDSCAPE])}; thumbnails $loads"
            if (cols <= 3) {
                assertEquals("$cols columns: the portrait picture's tile (2:3)", 2f / 3f, got[PORTRAIT]!!, 0.03f)
                assertEquals("$cols columns: the landscape picture's tile (3:2)", 3f / 2f, got[LANDSCAPE]!!, 0.03f)
            } else {
                assertEquals("$cols columns: square", 1f, got[PORTRAIT]!!, 0.01f)
                assertEquals("$cols columns: square", 1f, got[LANDSCAPE]!!, 0.01f)
            }
            scenario?.close()
            scenario = null
        }
        for (r in rows) TestReport.line("PINCH full frame: $r")
    }

    /** After level changes: tap opens the viewer on that picture, Back, long press and taps select in order, the badge shows. */
    @Test
    fun d_tapsLongPressSelectionAndViewerAfterALevelChange() {
        GalleryDevice.storeTileDp(null)
        launch()
        stepOut() // 3 -> 2, full frame
        assertEquals(2, columns())
        scrollTo(GalleryTags.tile(PORTRAIT))
        compose.onNodeWithTag(GalleryTags.tile(PORTRAIT)).performClick()
        waitTag(GalleryTags.VIEWER)
        assertEquals(PORTRAIT, text(GalleryTags.VIEWER_TITLE))
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        waitTag(GalleryTags.GRID)
        scrollTo(GalleryTags.tile(LANDSCAPE))
        compose.onNodeWithTag(GalleryTags.tile(LANDSCAPE)).performTouchInput { longClick() }
        compose.waitForIdle()
        assertTrue("a long press opened the viewer", !exists(GalleryTags.VIEWER))
        scrollTo(GalleryTags.tile(PORTRAIT))
        compose.onNodeWithTag(GalleryTags.tile(PORTRAIT)).performClick()
        compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertTextEquals("2 selected")
        compose.onNodeWithTag(GalleryTags.number(LANDSCAPE), useUnmergedTree = true).assertTextEquals("1")
        compose.onNodeWithTag(GalleryTags.number(PORTRAIT), useUnmergedTree = true).assertTextEquals("2")
        // A pinch while selecting changes the level and keeps the selection; taps still toggle.
        repeat(3) { stepIn() } // 2 -> 5, square
        assertEquals(5, columns())
        compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertTextEquals("2 selected")
        scrollTo(GalleryTags.tile(PORTRAIT))
        compose.onNodeWithTag(GalleryTags.number(PORTRAIT), useUnmergedTree = true).assertTextEquals("2")
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(GalleryTags.tile("pbtest_p01.jpg")))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_p01.jpg")).performClick()
        compose.onNodeWithTag(GalleryTags.number("pbtest_p01.jpg"), useUnmergedTree = true).assertTextEquals("3")
        compose.onNodeWithTag(GalleryTags.SELECTION_CANCEL).performClick()
        compose.waitForIdle()
        assertTrue(!exists(GalleryTags.SELECTION_COUNT))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_p01.jpg")).performClick()
        waitTag(GalleryTags.VIEWER)
        assertEquals("pbtest_p01.jpg", text(GalleryTags.VIEWER_TITLE))
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        waitTag(GalleryTags.GRID)
        // A folder tile still opens its folder.
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(GalleryTags.folder("Sub")))
        compose.onNodeWithTag(GalleryTags.folder("Sub")).performClick()
        waitTag(GalleryTags.tile("pbtest_s1.jpg"))
        TestReport.line("PINCH after level changes: viewer opened on $PORTRAIT at 2 columns and on p01 at 5; long press and taps selected in order (1, 2, then 3 after a pinch); Sub opened")
    }

    /** The level survives a recreate and a new process, in its own preferences file; the folder's file holds only the folder. */
    @Test
    fun e_theLevelSurvivesRecreateAndRestart() {
        GalleryDevice.storeTileDp(null)
        val sc = launch()
        stepOut()
        stepOut() // 3 -> 2 -> 1
        assertEquals(1, columns())
        sc.recreate()
        waitTag(GalleryTags.GRID)
        compose.waitForIdle()
        val afterRecreate = columns()
        // A new process: the activity gone, the memory empty, a new view model that has only the preferences.
        sc.close()
        scenario = null
        GalleryDevice.clearMemory()
        launch()
        val afterRestart = columns()
        val view = GalleryDevice.prefsContent(PrefsViewStore.FILE)
        val folderFile = GalleryDevice.prefsContent(PrefsFolderStore.FILE)
        TestReport.line("PINCH level after recreate $afterRecreate columns, after a new activity and empty memory $afterRestart; ${PrefsViewStore.FILE}=$view; ${PrefsFolderStore.FILE} keys ${folderFile.keys}")
        assertEquals("recreate", 1, afterRecreate)
        assertEquals("restart", 1, afterRestart)
        assertEquals(mapOf(PrefsViewStore.KEY to 240), view)
        assertEquals(setOf(PrefsFolderStore.KEY), folderFile.keys)
    }

    /**
     * The gesture's other shapes: the level steps while the fingers are still down (live), a pinch that turns back steps
     * back in the same gesture, a slow pinch steps as a quick one does, a short pinch (1.1x) does nothing, and two fingers
     * held still past the long-press time select nothing.
     */
    @Test
    fun f_liveReversedSlowShortAndHeld() {
        GalleryDevice.storeTileDp(null)
        launch()
        val start = columns()
        // Spread 300 -> 480 (two thresholds: 375, 469) and look before lifting; then back to 300 in the same gesture.
        val f = fingersAtGridCentre(300.0)
        val live: Int
        val back: Int
        try {
            f.moveTo(480.0, 600)
            settle()
            live = columns()
            f.moveTo(300.0, 600)
            settle()
            back = columns()
        } finally {
            f.up()
        }
        settle()
        val after = columns()
        // Slow: a one-step spread over 3 s.
        pinch(380.0, 500.0, ms = 3_000)
        val slow = columns()
        // Short: 1.1x either way changes nothing.
        pinch(400.0, 440.0)
        val shortOut = columns()
        pinch(440.0, 400.0)
        val shortIn = columns()
        // Held still for 1.5 s (past the long-press time), then lifted.
        val h = fingersAtGridCentre(400.0)
        try {
            Thread.sleep(1_500)
        } finally {
            h.up()
        }
        settle()
        TestReport.line("PINCH live and reversed: $start columns, $live with the fingers still down after spreading 1.6x, $back after turning back in the same gesture, $after lifted; slow 3 s spread $slow; short 1.1x out $shortOut, in $shortIn; held still 1.5 s: selection=${exists(GalleryTags.SELECTION_COUNT)}")
        assertEquals(3, start)
        assertEquals("live: two steps out while the fingers are down", 1, live)
        assertEquals("reversed in the same gesture", 3, back)
        assertEquals(3, after)
        assertEquals("slow", 2, slow)
        assertEquals("short out", 2, shortOut)
        assertEquals("short in", 2, shortIn)
        assertNoSelectionNoViewer("two fingers held still")
    }

    /**
     * A camera-sized portrait (3072x4080) at one column, its aspect already known (as after a level change): the thumbnail
     * is asked with its long side for the tile's width and kept at about the tile's width, not the provider's whole-step
     * size (1536x2040 seen before the shrink), so the 32 MB cache holds more than two.
     */
    @Test
    fun g_aBigPortraitIsKeptAtTheTilesWidth() {
        GalleryDevice.storeTileDp(240)
        launch()
        scrollTo(GalleryTags.tile(BIG))
        compose.waitUntil(15_000) { GalleryProbe.thumbLoads.containsKey(BIG) }
        val first = GalleryProbe.thumbLoads[BIG]!!
        // The same picture again with its aspect known and no thumbnail held.
        GalleryImages.thumbs.clear()
        GalleryProbe.thumbLoads.clear()
        scenario!!.recreate()
        waitTag(GalleryTags.GRID)
        scrollTo(GalleryTags.tile(BIG))
        compose.waitUntil(15_000) { GalleryProbe.thumbLoads.containsKey(BIG) }
        val (w, h, px) = GalleryProbe.thumbLoads[BIG]!!
        val held = GalleryImages.thumbs.bytes
        TestReport.line("PINCH big portrait at 1 column: first ${first.first}x${first.second} for ${first.third} px; aspect known ${w}x$h for $px px; cache $held bytes")
        assertTrue("narrower than its tile: ${w}x$h for $px", w >= px * 0.9f)
        assertTrue("kept bigger than its tile shows: ${w}x$h for $px", w <= px * 1.25f)
    }

    companion object {
        const val BIG = "pbtest_big_portrait.jpg"
        internal lateinit var folder: SeededFolder
        const val PORTRAIT = "pbtest_portrait.jpg"
        const val LANDSCAPE = "pbtest_landscape.jpg"

        @BeforeClass
        @JvmStatic
        fun seed() {
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("pinch")
            folder = f
            // A portrait (2:3) and a landscape (3:2) picture newest, then 40 numbered ones, portrait and landscape mixed.
            f.add("portrait.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(7, 800, 1200)), "image/jpeg")
            f.add("landscape.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(8, 1200, 800)), "image/jpeg")
            for (i in 1..40) {
                val (w, h) = if (i % 3 == 0) 360 to 480 else 480 to 360
                f.add("p%02d.jpg".format(i), GalleryDevice.jpeg(GalleryDevice.numbered(i, w, h)), "image/jpeg")
                f.touch("pbtest_p%02d.jpg".format(i), "2026010%d%02d00.00".format(1 + i / 20, 10 + i % 20))
            }
            f.add("big_portrait.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(9, 3072, 4080)), "image/jpeg")
            f.touch(BIG, "202601311000.00")
            f.touch(LANDSCAPE, "202602011000.00")
            f.touch(PORTRAIT, "202602021000.00")
            f.add("s1.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(90)), "image/jpeg", "Sub")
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
