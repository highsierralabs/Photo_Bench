package com.highsierralabs.photobench.feature.gallery

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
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

/**
 * GL-3 (filter, order, folder tiles, subfolders and Back), GL-4 (the viewer: open, swipe, zoom, Edit and Remove metadata
 * hand out the file), GL-5 (the selection: order picked, the 2..9 rule) and GL-6 (no seeded file's bytes or modified time
 * changed) on one seeded folder, granted once through the real picker. Phone AVD.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class GalleryBrowseTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var vm: GalleryViewModel? = null

    @Before
    fun setUp() {
        HostCalls.clear()
        // 1.4.1: each case starts at the starting level (on the phone AVD, three columns: full frame).
        GalleryDevice.storeTileDp(null)
        compose.setContent {
            val vm: GalleryViewModel = viewModel(factory = GalleryViewModel.factory())
            this.vm = vm
            PhotoBenchTheme {
                GalleryScreen(
                    vm,
                    onBack = { HostCalls.backs++ },
                    onEdit = { HostCalls.edits += it },
                    onJoin = { HostCalls.joins += listOf(it) },
                    onClean = { HostCalls.cleans += listOf(it) },
                )
            }
        }
        waitTag(GalleryTags.GRID)
    }

    private fun waitTag(tag: String, ms: Long = 20_000) {
        compose.waitUntil(ms) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    private fun text(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun docUri(display: String, sub: String = ""): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), folder.documentId(display, sub))

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag(GalleryTags.GRID).performScrollToNode(hasTestTag(tag))
    }

    /** Pure red pixels (the card's top-left patch) in what the node draws. */
    private fun redPixels(tag: String): Int {
        var b = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        if (b.config == android.graphics.Bitmap.Config.HARDWARE) b = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { val r = (it shr 16) and 0xFF; val g = (it shr 8) and 0xFF; val bl = it and 0xFF; r > 200 && g < 60 && bl < 60 }
    }

    @Test
    fun a_filterOrderFoldersAndBack() {
        // The order is read from the tiles' places row by row, which holds for square tiles: four columns (1.4.1; at three
        // or fewer the grid is staggered by each picture's aspect and its places are not rows).
        compose.runOnUiThread { vm!!.setTileDp(92) }
        compose.waitForIdle()
        val expected = listOf("Many", "Trip") + ordered
        val tags = listOf(GalleryTags.folder("Many"), GalleryTags.folder("Trip")) + ordered.map { GalleryTags.tile(it) }
        for (t in tags) compose.onNodeWithTag(t).assertExists()
        for (gone in listOf("pbtest_g.gif", "pbtest_h.txt")) compose.onNodeWithTag(GalleryTags.tile(gone)).assertDoesNotExist()
        // The grid's reading order (rows, then left to right).
        val placed = tags.zip(expected).map { (t, name) ->
            val b = compose.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
            Triple(name, b.top.toInt(), b.left.toInt())
        }.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
        TestReport.line("GL3 order on screen: ${placed.joinToString()}")
        assertEquals(expected, placed)
        assertEquals(folder.name, text(GalleryTags.TITLE))
        // Stranger's pass B: the counts, of folders too, at the chosen folder and in a subfolder.
        val rootSub = text(GalleryTags.SUBTITLE)
        assertEquals("${ordered.size} pictures · 2 folders", rootSub)

        compose.onNodeWithTag(GalleryTags.folder("Trip")).performClick()
        waitTag(GalleryTags.tile("pbtest_t1.jpg"))
        assertEquals("Trip", text(GalleryTags.TITLE))
        val tripSub = text(GalleryTags.SUBTITLE)
        TestReport.line("GL3 subtitles: chosen folder \"$rootSub\"; Trip \"$tripSub\"")
        assertEquals("${folder.name} / Trip · 2 pictures", tripSub)
        compose.onNodeWithTag(GalleryTags.tile("pbtest_t2.jpg")).assertExists()
        compose.onNodeWithTag(GalleryTags.tile("pbtest_a.jpg")).assertDoesNotExist()
        back()
        waitTag(GalleryTags.tile("pbtest_a.jpg"))
        assertEquals(folder.name, text(GalleryTags.TITLE))
        assertEquals("Back inside the gallery does not leave it", 0, HostCalls.backs)
        back()
        compose.waitForIdle()
        assertEquals("Back at the chosen folder leaves the gallery", 1, HostCalls.backs)
        assertEquals(folder.name, text(GalleryTags.TITLE))
        TestReport.line("GL3 kept ${ordered.size} pictures and 2 folders, dropped GIF and text; Trip opened; Back climbed to ${folder.name} and then left (onBack once)")
    }

    @Test
    fun b_viewerSwipesZoomsAndHandsOut() {
        val dm = GalleryDevice.context.resources.displayMetrics
        compose.onNodeWithTag(GalleryTags.tile("pbtest_a.jpg")).performClick()
        waitTag(GalleryTags.VIEWER)
        assertEquals("pbtest_a.jpg", text(GalleryTags.VIEWER_TITLE))
        // Swipe to the next (older) picture and back.
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { text(GalleryTags.VIEWER_TITLE) == "pbtest_c.webp" }
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeRight() }
        compose.waitUntil(5_000) { text(GalleryTags.VIEWER_TITLE) == "pbtest_a.jpg" }
        // Double-tap zooms: a swipe now pans, the page stays; a second double-tap returns to fit and the swipe turns the page.
        compose.waitUntil(5_000) { GalleryProbe.viewerDecodes.containsKey("pbtest_a.jpg") }
        compose.onNodeWithTag(GalleryTags.page("pbtest_a.jpg")).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("zoomed in, a swipe pans", "pbtest_a.jpg", text(GalleryTags.VIEWER_TITLE))
        compose.onNodeWithTag(GalleryTags.page("pbtest_a.jpg")).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { text(GalleryTags.VIEWER_TITLE) == "pbtest_c.webp" }
        // Pinch zooms too.
        val pageC = GalleryTags.page("pbtest_c.webp")
        compose.waitUntil(5_000) { GalleryProbe.viewerDecodes.containsKey("pbtest_c.webp") }
        compose.waitForIdle()
        // Review 13 C4: the drawn picture is scaled, not only the paging stopped. The card's red corner patch is on the
        // page at fit and leaves it when the picture is zoomed about its centre.
        val redFit = redPixels(pageC)
        compose.onNodeWithTag(pageC).performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(250f, 0f), center + Offset(40f, 0f), center + Offset(250f, 0f))
        }
        compose.waitForIdle()
        val redPinched = redPixels(pageC)
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("pinched in, a swipe pans", "pbtest_c.webp", text(GalleryTags.VIEWER_TITLE))
        compose.onNodeWithTag(pageC).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        val redBack = redPixels(pageC)
        compose.onNodeWithTag(pageC).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        val redDouble = redPixels(pageC)
        compose.onNodeWithTag(pageC).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        TestReport.line("GL4 zoom drawn: red corner pixels at fit $redFit, pinched $redPinched, double-tap back to fit $redBack, double-tap in $redDouble")
        assertTrue("the card's red corner is not drawn at fit ($redFit)", redFit > 500)
        assertEquals("pinch did not scale the drawn picture", 0, redPinched)
        assertTrue("double-tap did not return to fit ($redBack)", redBack > 500)
        assertEquals("double-tap did not scale the drawn picture", 0, redDouble)

        // Edit and Remove metadata hand out the file the viewer shows, readable through the grant, byte for byte.
        compose.onNodeWithTag(GalleryTags.EDIT).performClick()
        compose.onNodeWithTag(GalleryTags.CLEAN).performClick()
        compose.waitForIdle()
        val edited = HostCalls.edits.single()
        assertEquals(docUri("pbtest_c.webp"), edited)
        assertEquals(listOf(listOf(docUri("pbtest_c.webp"))), HostCalls.cleans.toList())
        val bytes = GalleryDevice.context.contentResolver.openInputStream(edited)!!.use { it.readBytes() }
        assertEquals(folder.seededShas()["pbtest_c.webp"], GalleryDevice.sha256(bytes))

        // The big picture is decoded at screen size; the sideways one is turned upright.
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        waitTag(GalleryTags.GRID)
        compose.onNodeWithTag(GalleryTags.VIEWER).assertDoesNotExist()
        scrollTo(GalleryTags.tile("pbtest_e_big.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_e_big.jpg")).performClick()
        compose.waitUntil(15_000) { GalleryProbe.viewerDecodes.containsKey("pbtest_e_big.jpg") && GalleryProbe.viewerDecodes.containsKey("pbtest_d_sideways.jpg") }
        val big = GalleryProbe.viewerDecodes["pbtest_e_big.jpg"]!!
        val side = GalleryProbe.viewerDecodes["pbtest_d_sideways.jpg"]!!
        TestReport.line("GL4 viewer: big 4000x3000 decoded ${big.first}x${big.second} on a ${dm.widthPixels}x${dm.heightPixels} screen; sideways (stored 400x600, orientation 6) decoded ${side.first}x${side.second}")
        assertTrue("decoded larger than the screen", big.first <= dm.widthPixels && big.second <= dm.heightPixels)
        assertEquals(4f / 3f, big.first.toFloat() / big.second, 0.02f)
        assertEquals("EXIF orientation applied", 600 to 400, side)
        back()
        waitTag(GalleryTags.GRID)
        compose.onNodeWithTag(GalleryTags.VIEWER).assertDoesNotExist()
        assertEquals(0, HostCalls.backs)
    }

    @Test
    fun c_selectionInTheOrderPickedAndTheNineRule() {
        compose.onNodeWithTag(GalleryTags.folder("Many")).performClick()
        waitTag(GalleryTags.tile("pbtest_m01.jpg"))
        fun tap(n: Int) {
            val t = GalleryTags.tile("pbtest_m%02d.jpg".format(n))
            scrollTo(t)
            compose.onNodeWithTag(t).performClick()
        }
        val first = GalleryTags.tile("pbtest_m01.jpg")
        scrollTo(first)
        compose.onNodeWithTag(first).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithTag(GalleryTags.VIEWER).assertDoesNotExist()
        tap(5)
        tap(3)
        for ((n, k) in listOf(1 to "1", 5 to "2", 3 to "3")) {
            val tag = GalleryTags.number("pbtest_m%02d.jpg".format(n))
            scrollTo(GalleryTags.tile("pbtest_m%02d.jpg".format(n)))
            compose.onNodeWithTag(tag, useUnmergedTree = true).assertTextEquals(k)
        }
        compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertTextEquals("3 selected")
        compose.onNodeWithTag(GalleryTags.JOIN).assertIsEnabled().performClick()
        val picked = listOf(1, 5, 3).map { docUri("pbtest_m%02d.jpg".format(it), "Many") }
        assertEquals(listOf(picked), HostCalls.joins.toList())
        TestReport.line("GL5 join handed out m01, m05, m03 in the order picked")

        for (n in listOf(2, 4, 6, 7, 8, 9)) tap(n)
        compose.onNodeWithTag(GalleryTags.JOIN).assertIsEnabled()
        compose.onNodeWithTag(GalleryTags.JOIN_LIMIT).assertDoesNotExist()
        tap(10)
        compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertTextEquals("10 selected")
        compose.onNodeWithTag(GalleryTags.JOIN).assertIsNotEnabled()
        compose.onNodeWithTag(GalleryTags.JOIN_LIMIT).assertIsDisplayed()
        val limit = text(GalleryTags.JOIN_LIMIT)
        assertTrue(limit, limit.contains("nine") && limit.contains("10"))
        compose.onNodeWithTag(GalleryTags.CLEAN).assertIsEnabled().performClick()
        val ten = listOf(1, 5, 3, 2, 4, 6, 7, 8, 9, 10).map { docUri("pbtest_m%02d.jpg".format(it), "Many") }
        assertEquals(ten, HostCalls.cleans.last())
        tap(10)
        compose.onNodeWithTag(GalleryTags.JOIN).assertIsEnabled()
        compose.onNodeWithTag(GalleryTags.JOIN_LIMIT).assertDoesNotExist()
        TestReport.line("GL5 ten selected: Join off with \"$limit\"; Remove metadata handed out 10 in the order picked; nine: Join on")
        // Back ends the selection first, then climbs.
        back()
        compose.waitForIdle()
        compose.onNodeWithTag(GalleryTags.SELECTION_CANCEL).assertDoesNotExist()
        assertEquals("Many", text(GalleryTags.TITLE))
        // A long press and Cancel.
        compose.onNodeWithTag(first).performTouchInput { longClick() }
        compose.onNodeWithTag(GalleryTags.SELECTION_CANCEL).performClick()
        compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertDoesNotExist()
        assertEquals(0, HostCalls.backs)
    }

    @Test
    fun z_noFileChanged() {
        val now = folder.fingerprint()
        assertEquals("GL-6: bytes or modified times changed", seededPrint, now)
        val shas = now.mapValues { it.value.substringBefore(' ') }
        assertEquals(folder.seededShas(), shas)
        TestReport.line("GL6 ${now.size} seeded files: bytes and modified times unchanged after the cases")
    }

    companion object {
        internal lateinit var folder: SeededFolder
        lateinit var tree: String
        lateinit var seededPrint: Map<String, String>

        /** The kept pictures newest first, as the grid must show them. */
        val ordered = ArrayList<String>()

        @BeforeClass
        @JvmStatic
        fun seed() {
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("browse")
            folder = f
            val heic = Fixtures.heic()
            f.add("a.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(1)), "image/jpeg")
            f.add("b.png", Fixtures.encode(TestPictures.card(480, 360), FixtureFormat.PNG), "image/png")
            f.add("c.webp", Fixtures.encode(TestPictures.card(360, 480), FixtureFormat.WEBP), "image/webp")
            f.add("d_sideways.jpg", Fixtures.orientedJpeg(6, 600, 400), "image/jpeg")
            f.add("e_big.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(5, 4000, 3000)), "image/jpeg")
            if (heic != null) f.add("f.heic", heic, "image/heic")
            f.add("g.gif", Fixtures.gif(), "image/gif")
            f.addByShell("h.txt", "not a picture\n".toByteArray())
            for (i in 1..2) f.add("t$i.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(20 + i)), "image/jpeg", "Trip")
            for (i in 1..11) f.add("m%02d.jpg".format(i), GalleryDevice.jpeg(GalleryDevice.numbered(40 + i)), "image/jpeg", "Many")
            // Modified times out of name order, so the order checked is the modified time's.
            val stamps = linkedMapOf(
                "pbtest_f.heic" to "202601061000.00", "pbtest_a.jpg" to "202601051000.00", "pbtest_c.webp" to "202601041000.00",
                "pbtest_b.png" to "202601031000.00", "pbtest_d_sideways.jpg" to "202601021000.00", "pbtest_e_big.jpg" to "202601011000.00",
                "pbtest_g.gif" to "202601071000.00", "pbtest_h.txt" to "202601081000.00",
            )
            for ((n, s) in stamps) if (n != "pbtest_f.heic" || heic != null) f.touch(n, s)
            ordered.clear()
            ordered += stamps.keys.filter { it.endsWith(".jpg") || it.endsWith(".png") || it.endsWith(".webp") || (it.endsWith(".heic") && heic != null) }
            seededPrint = f.fingerprint()
            tree = GalleryDevice.grantByPicker(f)
            TestReport.line("GL3 seeded ${f.files.size} files in ${f.name} (HEIC ${if (heic != null) "made" else "not available"})")
        }

        @AfterClass
        @JvmStatic
        fun cleanUp() {
            GalleryDevice.reset()
            if (::folder.isInitialized) folder.delete()
        }
    }
}
