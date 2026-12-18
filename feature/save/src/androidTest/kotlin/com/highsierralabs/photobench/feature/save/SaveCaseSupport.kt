package com.highsierralabs.photobench.feature.save

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.ShareReceiverActivity
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import java.io.File

/** Shared by T08's device cases: the debug host started with extras, the panel read by its test tags. */
abstract class SaveCaseSupport {
    @get:Rule val compose = createEmptyComposeRule()

    val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    var scenario: ActivityScenario<DebugHostActivity>? = null
    private val temps = ArrayList<File>()

    @Before
    fun cleanBefore() {
        MediaStoreFixtures.deleteWithPrefix(ctx)
        SaveHost.saved.clear()
        SaveHost.doc = null
        ShareReceiverActivity.reset()
    }

    @After
    fun cleanAfter() {
        scenario?.close()
        temps.forEach { it.delete() }
        MediaStoreFixtures.deleteWithPrefix(ctx)
        assertTrue("rows left behind", MediaStoreFixtures.rowsWithPrefix(ctx).isEmpty())
    }

    /**
     * Starts the host with a cleared remembered choice plus the given extras; waits for the panel and the document. With
     * `pb.targetOn=true` it then turns "Limit file size" on by hand: the switch starts off for every document (S-1), so a
     * remembered target-mode is not enough.
     */
    fun launch(vararg extras: Pair<String, String>) {
        val i = Intent(ctx, DebugHostActivity::class.java).putExtra("pb.reset", "true")
        for ((k, v) in extras) i.putExtra(k, v)
        scenario = ActivityScenario.launch(i)
        waitTag(SaveTags.PANEL)
        compose.waitUntil(60_000) { SaveHost.doc != null }
        if (extras.any { it.first == "pb.targetOn" && it.second == "true" }) {
            compose.onNodeWithTag(SaveTags.TARGET).assertIsOff()
            click(SaveTags.TARGET)
        }
    }

    fun has(tag: String): Boolean = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    fun waitTag(tag: String, timeoutMs: Long = 60_000) = compose.waitUntil(timeoutMs) { has(tag) }

    fun text(tag: String): String? =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    /** Waits until the node's text matches; returns the match. */
    fun waitMatch(tag: String, re: Regex, timeoutMs: Long = 120_000): MatchResult {
        var m: MatchResult? = null
        compose.waitUntil(timeoutMs) {
            m = text(tag)?.let { re.find(it) }
            m != null
        }
        return m!!
    }

    fun click(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo()
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    /** Waits for the result view and returns the picture onSaved reported. */
    fun waitSaved(count: Int = 1, timeoutMs: Long = 180_000): SavedPicture {
        compose.waitUntil(timeoutMs) { SaveHost.saved.size >= count && has(SaveTags.RESULT_NAME) }
        assertTrue("onSaved fired more than once: ${SaveHost.saved.size}", SaveHost.saved.size == count)
        val p = SaveHost.saved[count - 1]
        assertTrue("the result names ${p.displayName}: ${text(SaveTags.RESULT_NAME)}", text(SaveTags.RESULT_NAME) == SaveWording.savedName(p))
        return p
    }

    /** The saved row's bytes in a cache file, checked clean by OUT-4's two readers. */
    fun savedFile(p: SavedPicture): File {
        val f = SavedFiles.copyToCache(ctx, p.uri).also { temps += it }
        CleanCheck.assertClean(f, expectIcc = null)
        return f
    }

    /** The row's stored name and relative path. */
    fun rowFacts(uri: Uri): Pair<String, String> {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH), null, null, null)!!.use { c ->
            assertTrue("no row for $uri", c.moveToFirst())
            return c.getString(0) to c.getString(1)
        }
    }

    fun assertUnderSaveFolder(p: SavedPicture) {
        val (name, path) = rowFacts(p.uri)
        assertTrue("stored name $name != shown ${p.displayName}", name == p.displayName)
        assertTrue("relative path $path", path == Limits.SAVE_RELATIVE_PATH)
        assertTrue("$name does not start with the test prefix", name.startsWith(Limits.TEST_NAME_PREFIX))
        // The saver's URI names the volume "external_primary", the fixture helper's "external": compare the row ids.
        val ids = MediaStoreFixtures.rowsWithPrefix(ctx).map { it.lastPathSegment }
        assertTrue("row ${p.uri.lastPathSegment} not listed among $ids", ids.contains(p.uri.lastPathSegment))
    }

    fun temp(f: File): File = f.also { temps += it }

    fun report(line: String) = TestReport.line(line)

    /** "1,941,233" -> 1941233. */
    fun num(s: String): Long = s.replace(",", "").toLong()

    fun head(f: File, n: Int): ByteArray = f.inputStream().use { s -> ByteArray(n).also { var o = 0; while (o < n) { val r = s.read(it, o, n - o); if (r < 0) break; o += r } } }

    companion object {
        val FITS = Regex("""It will be .+ \(([\d,]+) bytes\) at quality (\d+), ([\d,]+) x ([\d,]+)\.""")
        val FITS_ANY = Regex("""It will be .+ \(([\d,]+) bytes\)""")
        val OFFER = Regex("""Scaled to ([\d,]+) x ([\d,]+) it fits at quality (\d+): .+ \(([\d,]+) bytes\)\.""")
        val FLOOR = Regex("""at the lowest quality \(40\) it is (.+)\.""")
        val JPEG_SOI = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val PNG_SIG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
