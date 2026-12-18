package com.highsierralabs.photobench

import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.highsierralabs.photobench.core.meta.MetaLister
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import com.highsierralabs.photobench.feature.clean.CleanTags
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.feature.markup.MarkKind
import com.highsierralabs.photobench.feature.markup.MarkupTags
import com.highsierralabs.photobench.feature.save.SaveTags
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import kotlin.math.cos
import kotlin.math.sin

// Version 1.1's end-to-end cases (T10 M9): the additions through the installed app's own containers. Generated pictures
// and testing's fabricated metadata only; report lines name keys, groups, counts and names, never a metadata value.

private const val GREY: Int = 0xFF808080.toInt()

private fun v11EditorDoc(): EditDoc = E2E.app().flowForTest!!.editor!!.history.present

/** The bounding box, in viewport px, of the pixels of the viewport's capture that are not its backdrop. */
private fun pictureOnScreen(): android.graphics.Rect {
    val v = E2E.bounds(EditorTags.VIEWPORT)
    val b = E2E.capture(EditorTags.VIEWPORT)
    var l = b.width; var t = b.height; var r = -1; var bt = -1
    for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) {
        val p = b.getPixel(x, y)
        if (!PixelProbe.matches(p, E2E.BACKDROP_LIGHT, 3) && !PixelProbe.matches(p, E2E.BACKDROP_DARK, 3)) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
        }
    }
    b.recycle()
    return android.graphics.Rect(v.left + l, v.top + t, v.left + r + 1, v.top + bt + 1)
}

private fun at(r: android.graphics.Rect, fx: Double, fy: Double) = Vec2(r.left + r.width() * fx, r.top + r.height() * fy)

/** The MediaStore row's stored display name. */
private fun displayName(id: Long): String? =
    E2E.ctx.contentResolver.query(E2E.rowUri(id), arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }

/**
 * ED-8 (3 of 3, with T06's two MarkupCircleTest cases): a grey card shared in; in the markup tool an outline circle placed
 * by a tap in one colour and a filled circle placed by a drag outward in another; saved as PNG through the app's save
 * sheet. The file shows both where the document puts them: the outline's colour on its ring and grey at its centre; the
 * filled one's colour at its centre and half way out. Planted fault: the app's wiring hands imaging a painter that skips
 * circles.
 */
@RunWith(AndroidJUnit4::class)
class CircleThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Test
    fun outlineAndFilledCircleSavedAsShown() {
        val src = E2E.insert("v11_circle.png", Fixtures.encode(TestPictures.colourCard(1200, 800, GREY), FixtureFormat.PNG), "image/png")
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.CIRCLE))
        val pic = pictureOnScreen()
        val outlineColour = MarkPalette[6]
        val filledColour = MarkPalette[3]

        E2E.tap(MarkupTags.COLOUR_PREFIX + 6)
        E2E.tap(MarkupTags.fill(false))
        E2E.tapAt(at(pic, 0.3, 0.5)) // a tap: the default radius
        E2E.settle(600)
        E2E.tap(MarkupTags.COLOUR_PREFIX + 3)
        E2E.tap(MarkupTags.fill(true))
        val c = at(pic, 0.72, 0.5)
        InputInjector.drag(listOf(c, Vec2(c.x + pic.width() * 0.04, c.y), Vec2(c.x + pic.width() * 0.09, c.y)), 500, 60) // outward from the centre
        E2E.settle(800)

        val doc = v11EditorDoc()
        val circles = doc.marks.filterIsInstance<Mark.Circle>()
        assertEquals("two circles in the document (marks ${doc.marks.map { it.javaClass.simpleName }})", 2, circles.size)
        val outline = circles.single { !it.filled }
        val filled = circles.single { it.filled }
        assertEquals("the outline circle's colour", outlineColour, outline.colour)
        assertEquals("the filled circle's colour", filledColour, filled.colour)

        val id = SaveFlow.save(png = true)
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(id))
        val bmp = SavedFiles.decode(file)
        val toOut = doc.sourceToOutput()
        fun box(p: Vec2, h: Int) = IntRect(p.x.toInt() - h, p.y.toInt() - h, p.x.toInt() + h, p.y.toInt() + h)
        fun pixel(p: Vec2) = bmp.getPixel(p.x.toInt().coerceIn(0, bmp.width - 1), p.y.toInt().coerceIn(0, bmp.height - 1))

        // The outline: its colour all round the ring, the card's grey at the centre.
        val om = outline.affine then toOut
        val oc = om.mapPoint(Vec2.ZERO)
        val ringPx = (om.mapPoint(Vec2(outline.radius, 0.0)) - oc).length
        assertTrue("grey at the outline circle's centre (${Integer.toHexString(pixel(oc))})", PixelProbe.matches(pixel(oc), GREY, 30))
        for (k in 0 until 8) {
            val a = k * Math.PI / 4
            val p = om.mapPoint(Vec2(outline.radius * cos(a), outline.radius * sin(a)))
            val n = PixelProbe.countOf(bmp, outlineColour, 50, box(p, 4))
            assertTrue("the outline's colour on its ring at ${k * 45} degrees ($n px)", n >= 4)
        }
        // The filled one: its colour at the centre and half way to the ring in four directions.
        val fm = filled.affine then toOut
        val fc = fm.mapPoint(Vec2.ZERO)
        assertTrue("the filled circle's colour at its centre (${Integer.toHexString(pixel(fc))})", PixelProbe.matches(pixel(fc), filledColour, 40))
        for (k in 0 until 4) {
            val a = k * Math.PI / 2
            val p = fm.mapPoint(Vec2(filled.radius * 0.5 * cos(a), filled.radius * 0.5 * sin(a)))
            assertTrue("the filled circle's colour half way out at ${k * 90} degrees", PixelProbe.matches(pixel(p), filledColour, 40))
        }
        val fillPx = (fm.mapPoint(Vec2(filled.radius, 0.0)) - fc).length
        TestReport.line(
            "T10 ED-8: saved ${bmp.width}x${bmp.height}; outline radius ${"%.1f".format(ringPx)} px at (${oc.x.toInt()}, ${oc.y.toInt()}), " +
                "filled radius ${"%.1f".format(fillPx)} px at (${fc.x.toInt()}, ${fc.y.toInt()}): both drawn as placed",
        )
        bmp.recycle()
        file.delete()
    }
}

/**
 * OUT-7 (3 of 3, with T08's two SaveNameDeviceTest cases): the name typed into the app's own save sheet is the name stored;
 * a second save under the same name is numbered and the result says so. Planted fault: the app's Services hand the sheet a
 * saver that stores under a fixed name.
 */
@RunWith(AndroidJUnit4::class)
class RenamedSaveTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun openSheet() {
        if (!E2E.has(SaveTags.PANEL, 300)) {
            E2E.tap(EditorTags.SAVE)
            E2E.find(SaveTags.PANEL, 10_000)
            E2E.settle(800)
        }
    }

    private fun saveAs(name: String, rows: Set<Long>): Long {
        openSheet()
        E2E.tap(SaveTags.FORMAT_JPEG)
        val target = E2E.find(SaveTags.TARGET)
        if (target.isChecked) E2E.tap(SaveTags.TARGET)
        val field = E2E.find(SaveTags.NAME)
        if (field.text != name) field.text = name
        E2E.settle(600)
        val until = SystemClock.uptimeMillis() + 60_000
        while (SystemClock.uptimeMillis() < until) {
            val b = E2E.device.findObject(By.res(SaveTags.SAVE))
            if (b != null && b.isEnabled) break
            SystemClock.sleep(300)
        }
        // If setting the text raised the keyboard, Back hides it (and only it); the sheet stays open.
        if (keyboardShown()) {
            E2E.device.pressBack()
            E2E.settle(600)
        }
        E2E.tap(SaveTags.SAVE)
        return E2E.newRow(rows, 60_000)
    }

    private fun keyboardShown(): Boolean = E2E.device.executeShellCommand("dumpsys input_method").contains("mInputShown=true")

    private fun resultText(): String = E2E.find(SaveTags.RESULT_NAME, 5000).text ?: ""

    @Smoke
    @Test
    fun renamedSaveIsStoredAndATakenNameNumbered() {
        val name = "pbtest_v11 renamed ${System.currentTimeMillis() % 1_000_000}"
        val src = E2E.card("v11_rename", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)

        val first = saveAs(name, E2E.savedRows())
        val stored1 = displayName(first)
        val result1 = resultText()
        TestReport.line("T10 OUT-7: typed \"$name\", stored \"$stored1\", the result names it: ${result1.contains("$name.jpg")}")
        assertEquals("the row is stored under the typed name", "$name.jpg", stored1)
        assertTrue("the result names the stored file", result1.contains("$name.jpg"))
        assertTrue("no taken-name line the first time", !E2E.has(SaveTags.RESULT_TAKEN, 500))

        E2E.tap(SaveTags.DONE)
        E2E.settle(800)
        val second = saveAs(name, E2E.savedRows())
        val stored2 = displayName(second)
        val result2 = resultText()
        val taken = E2E.has(SaveTags.RESULT_TAKEN, 3000)
        TestReport.line("T10 OUT-7: the same name again, stored \"$stored2\", the result names it: ${result2.contains("$name (1).jpg")}, taken line shown: $taken")
        assertEquals("a taken name is numbered", "$name (1).jpg", stored2)
        assertTrue("the result names the numbered file", result2.contains("$name (1).jpg"))
        assertTrue("the result says the asked name was taken", taken)
    }
}

/**
 * OUT-8 (3 of 3, with T09's two MetadataViewerTest cases): testing's viewer fixtures (fabricated values in every group)
 * shared to "Remove metadata" in one SEND_MULTIPLE; on the clean screen each (i) opens the viewer, which the app built with
 * the real core/meta lister: what that lister reads from the same bytes misses nothing planted, and each planted field's
 * value is on the screen. Then this process's log holds none of ViewerPlanted.STRINGS. Planted fault: the app builds the
 * clean screen with no lister, so there is no (i).
 *
 * The screen is read through Compose semantics (an empty compose rule: the viewer's rows merge label and value, which UI
 * Automator does not show apart); under that rule the app's compositions advance only inside the rule's waits.
 */
@RunWith(AndroidJUnit4::class)
class ViewerThroughTheAppTest {
    @get:Rule val compose = createEmptyComposeRule()

    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun processLog(): String {
        val pfd = E2E.instr.uiAutomation.executeShellCommand("logcat -d -v brief --pid=${Process.myPid()}")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun exists(tag: String): Boolean = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun sharedToRemoveMetadataShowsPlantedValuesAndLogsNone() {
        val formats = listOf(FixtureFormat.JPEG to "image/jpeg", FixtureFormat.PNG to "image/png", FixtureFormat.WEBP to "image/webp")
        val files = formats.map { (f, _) -> Fixtures.viewer(f) }
        val uris = formats.mapIndexed { i, (f, mime) -> E2E.insert("v11_viewer_$i.${f.name.lowercase()}", files[i].bytes, mime) }
        E2E.start(E2E.share(uris, alias = true))
        E2E.waitForRoute(Route.CLEAN)
        try {
            compose.waitUntil(30_000) { exists(CleanTags.info(formats.size - 1)) || exists(CleanTags.info(0)) }
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("no (i) on the clean screen in 30 s: the viewer cannot be opened (is a lister bound?)")
        }

        for ((i, f) in formats.withIndex()) {
            val file = files[i]
            val format = PictureFormat.entries.first { it.name == f.first.name }
            // What the app's lister (core/meta's MetaLister, bound by CleanViewModel.factory's default) reads from these bytes.
            val listing = MetaLister.list({ ByteArrayInputStream(file.bytes) }, format)
            assertEquals("${f.first}: the lister misses nothing planted", emptyList<String>(), file.missingFrom(listing))

            compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.info(i)))
            compose.onNodeWithTag(CleanTags.info(i)).performClick()
            compose.waitUntil(15_000) { exists(CleanTags.VIEWER_LIST) }
            compose.waitForIdle()
            var shown = 0
            for (p in file.fields) {
                val value = listing.fields.first { it.group == p.group && it.key == p.key && p.accepts(it.value) }.value
                try {
                    compose.onNodeWithTag(CleanTags.VIEWER_LIST).performScrollToNode(hasText(value, substring = true))
                } catch (e: AssertionError) {
                    throw AssertionError("${f.first}: the viewer does not show the value of ${p.group} ${p.key}")
                }
                shown++
            }
            for (g in listing.groups) compose.onNodeWithTag(CleanTags.VIEWER_LIST).performScrollToNode(hasTestTag(CleanTags.viewerGroup(g.name)))
            TestReport.line("T10 OUT-8 ${f.first}: ${shown} planted values of ${listing.fields.size} fields in ${listing.groups.size} groups shown, ${listing.blocks.size} blocks")
            compose.onNodeWithTag(CleanTags.VIEWER_BACK).performClick()
            compose.waitUntil(5000) { !exists(CleanTags.VIEWER) }
        }
        E2E.assertTop(Route.CLEAN)

        val log = processLog()
        assertTrue("the process log could not be read", log.lines().size > 10)
        val leaked = ViewerPlanted.STRINGS.withIndex().filter { (_, s) -> log.contains(s) }.map { it.index }
        TestReport.line("T10 OUT-8 log: ${log.lines().size} lines of the app's process read, planted strings found: ${leaked.size} of ${ViewerPlanted.STRINGS.size}")
        assertEquals("planted strings (by index in ViewerPlanted.STRINGS) found in the app's log", emptyList<Int>(), leaked)
    }
}
