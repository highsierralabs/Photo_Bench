package com.highsierralabs.photobench.feature.gallery

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * GL-8 on the debug host with the app's own factory (phone AVD): a subfolder with the viewer open, and a selection of
 * three, each come back after `recreate()` and after a killed process. The killed process is emulated in this process,
 * since `am instrument` cannot carry an activity's saved state across a real kill (AGENTS.md §3): the activity's saved
 * state is taken as the system takes it (onSaveInstanceState), sent through a Parcel, the activity finished (its view
 * models cleared), the gallery's memory emptied (listings, thumbnails), and a new activity is created from that bundle.
 */
@RunWith(AndroidJUnit4::class)
class GalleryStateTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun waitTag(tag: String, ms: Long = 20_000) {
        compose.waitUntil(ms) { runCatching { compose.onNodeWithTag(tag).assertExists() }.isSuccess }
    }

    private fun text(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun launch(): ActivityScenario<DebugHostActivity> = ActivityScenario.launch(DebugHostActivity::class.java)

    /** A process death: the saved state through a Parcel, the activity gone, the memory empty, a new activity. */
    private fun killAndRestore(sc: ActivityScenario<DebugHostActivity>, whileDead: () -> Unit = {}): ActivityScenario<DebugHostActivity> {
        var saved: Bundle? = null
        sc.onActivity { a ->
            val b = Bundle()
            GalleryDevice.inst.callActivityOnSaveInstanceState(a, b)
            saved = b
        }
        val p = Parcel.obtain()
        val restored = try {
            p.writeBundle(saved)
            p.setDataPosition(0)
            p.readBundle(DebugHostActivity::class.java.classLoader)
        } finally {
            p.recycle()
        }
        sc.close()
        GalleryDevice.clearMemory()
        whileDead()
        HostRestore.pending = restored
        return launch()
    }

    /**
     * Review 13 #1: B open in a folder ordered A, B, C; the process dies; a newer picture X arrives; the restore reopens B
     * (now the third), not whatever is now at B's old page.
     */
    @Test
    fun aRestoredViewerReopensTheSamePictureAfterTheFolderChanged() {
        val sc = launch()
        waitTag(GalleryTags.GRID)
        compose.onNodeWithTag(GalleryTags.folder("Order")).performClick()
        waitTag(GalleryTags.tile("pbtest_o_b.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_o_b.jpg")).performClick()
        waitTag(GalleryTags.VIEWER)
        assertEquals("pbtest_o_b.jpg", text(GalleryTags.VIEWER_TITLE))
        val sc2 = killAndRestore(sc) {
            folder.add("o_x.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(89)), "image/jpeg", "Order")
            folder.touch("pbtest_o_x.jpg", "202601041000.00", "Order")
        }
        waitTag(GalleryTags.VIEWER)
        compose.waitForIdle()
        val shown = text(GalleryTags.VIEWER_TITLE)
        TestReport.line("GL8 reorder across a killed process: B open in A,B,C, X added, viewer came back on $shown")
        assertEquals("the viewer came back on another picture", "pbtest_o_b.jpg", shown)
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        waitTag(GalleryTags.tile("pbtest_o_x.jpg"))
        sc2.close()
    }

    @Test
    fun aSubfolderWithTheViewerOpenComesBack() {
        val sc = launch()
        waitTag(GalleryTags.GRID)
        compose.onNodeWithTag(GalleryTags.folder("Sub")).performClick()
        waitTag(GalleryTags.tile("pbtest_u2.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_u2.jpg")).performClick()
        waitTag(GalleryTags.VIEWER)
        val first = text(GalleryTags.VIEWER_TITLE)
        compose.onNodeWithTag(GalleryTags.VIEWER).performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { text(GalleryTags.VIEWER_TITLE) != first }
        val shown = text(GalleryTags.VIEWER_TITLE)

        sc.recreate()
        waitTag(GalleryTags.VIEWER)
        assertEquals("recreate: the picture open full screen", shown, text(GalleryTags.VIEWER_TITLE))

        val sc2 = killAndRestore(sc)
        waitTag(GalleryTags.VIEWER)
        assertEquals("killed process: the picture open full screen", shown, text(GalleryTags.VIEWER_TITLE))
        compose.onNodeWithTag(GalleryTags.VIEWER_BACK).performClick()
        waitTag(GalleryTags.GRID)
        assertEquals("killed process: the subfolder", "Sub", text(GalleryTags.TITLE))
        TestReport.line("GL8 subfolder Sub with $shown full screen: back after recreate and after a killed process (parcelled state, memory emptied)")
        sc2.close()
    }

    @Test
    fun aSelectionOfThreeComesBack() {
        val sc = launch()
        waitTag(GalleryTags.tile("pbtest_s4.jpg"))
        compose.onNodeWithTag(GalleryTags.tile("pbtest_s4.jpg")).performTouchInput { longClick() }
        compose.onNodeWithTag(GalleryTags.tile("pbtest_s1.jpg")).performClick()
        compose.onNodeWithTag(GalleryTags.tile("pbtest_s3.jpg")).performClick()
        fun check(label: String) {
            compose.waitUntil(20_000) {
                runCatching { compose.onNodeWithTag(GalleryTags.number("pbtest_s3.jpg"), useUnmergedTree = true).assertExists() }.isSuccess
            }
            compose.onNodeWithTag(GalleryTags.SELECTION_COUNT).assertTextEquals("3 selected")
            for ((n, k) in listOf(4 to "1", 1 to "2", 3 to "3")) {
                compose.onNodeWithTag(GalleryTags.number("pbtest_s$n.jpg"), useUnmergedTree = true).assertTextEquals(k)
            }
            compose.onNodeWithTag(GalleryTags.number("pbtest_s2.jpg"), useUnmergedTree = true).assertDoesNotExist()
            TestReport.line("GL8 selection s4, s1, s3 back after $label")
        }
        check("nothing")
        sc.recreate()
        check("recreate")
        val sc2 = killAndRestore(sc)
        check("a killed process")
        assertTrue(GalleryProbe.lastListCount >= 0)
        sc2.close()
    }

    companion object {
        internal lateinit var folder: SeededFolder

        @BeforeClass
        @JvmStatic
        fun seed() {
            GalleryDevice.removeStale()
            GalleryDevice.reset()
            val f = SeededFolder("state")
            folder = f
            for (i in 1..4) f.add("s$i.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(60 + i)), "image/jpeg")
            for (i in 1..3) f.add("u$i.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(70 + i)), "image/jpeg", "Sub")
            // A, B, C newest first by modified time.
            for ((n, stamp) in listOf("a" to "202601031000.00", "b" to "202601021000.00", "c" to "202601011000.00")) {
                f.add("o_$n.jpg", GalleryDevice.jpeg(GalleryDevice.numbered(n[0].code)), "image/jpeg", "Order")
                f.touch("pbtest_o_$n.jpg", stamp, "Order")
            }
            GalleryDevice.grantByPicker(f)
        }

        @AfterClass
        @JvmStatic
        fun cleanUp() {
            GalleryDevice.reset()
            HostRestore.pending = null
            if (::folder.isInitialized) folder.delete()
        }
    }
}
