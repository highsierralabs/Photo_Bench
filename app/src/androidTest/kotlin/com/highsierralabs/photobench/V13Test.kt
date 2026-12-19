package com.highsierralabs.photobench

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.feature.markup.MarkKind
import com.highsierralabs.photobench.feature.markup.MarkupTags
import com.highsierralabs.photobench.feature.save.SaveTags
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.atan2

// Version 1.3's end-to-end cases (T10 M12; architecture.md §13.3): the cleared name field (OUT-7 v1.3), the text rotate
// handle (ED-12), Home (ED-13) and the cut buttons off the picture (JN-9 v1.3), through the installed app. Generated
// pictures only, made in code.

private object V13 {
    const val JOIN_RESET = "join.reset"
    const val JOIN_HOME = "join.home"
    const val CUT_CANCEL = "join.cut.cancel"
    const val CUT_APPLY = "join.cut.apply"
    const val LIGHT_GREY: Int = 0xFFD0D0D0.toInt()

    /** The bounding box of the pixels of b within tol of colour (b's own px), with their count and ink centroid; null if none. */
    data class Blob(val box: Rect, val count: Int, val cx: Double, val cy: Double)

    fun blob(b: Bitmap, colour: Int, tol: Int = 50, area: Rect = Rect(0, 0, b.width, b.height)): Blob? {
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var bt = -1; var n = 0; var sx = 0.0; var sy = 0.0
        for (y in maxOf(0, area.top) until minOf(b.height, area.bottom)) for (x in maxOf(0, area.left) until minOf(b.width, area.right)) {
            if (PixelProbe.matches(b.getPixel(x, y), colour, tol)) {
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
                n++; sx += x; sy += y
            }
        }
        return if (n == 0) null else Blob(Rect(l, t, r + 1, bt + 1), n, sx / n, sy / n)
    }

    fun displayName(id: Long): String? =
        E2E.ctx.contentResolver.query(E2E.rowUri(id), arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    /** Every accessibility node, in every window the app shows, whose resource name is tag (Compose test tags as ids). */
    fun nodes(tag: String): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.viewIdResourceName == tag) out += n
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        val ua = E2E.instr.uiAutomation
        val roots = runCatching { ua.windows.mapNotNull { it.root } }.getOrDefault(emptyList()).ifEmpty { listOfNotNull(ua.rootInActiveWindow) }
        for (r in roots) walk(r)
        return out
    }

    /** Every string a node and its descendants expose (text, hint, description, state, tooltip), each split at ", " and new lines. */
    fun strings(n: AccessibilityNodeInfo): List<String> {
        val raw = ArrayList<String>()
        fun walk(x: AccessibilityNodeInfo?) {
            if (x == null) return
            listOfNotNull(x.text, x.hintText, x.contentDescription, x.tooltipText).forEach { raw += it.toString() }
            if (android.os.Build.VERSION.SDK_INT >= 30) x.stateDescription?.let { raw += it.toString() }
            for (i in 0 until x.childCount) walk(x.getChild(i))
        }
        walk(n)
        return raw.flatMap { it.split(", ", "\n") }.map { it.trim() }
    }

    fun shot(): Bitmap = Screen.capture()

    fun waitUntil(timeoutMs: Long, what: String, cond: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return
            SystemClock.sleep(150)
        }
        if (!cond()) throw AssertionError("timed out waiting for $what")
    }

    fun overlaps(a: Rect, b: Rect, tol: Int = 1): Boolean =
        a.left < b.right - tol && b.left < a.right - tol && a.top < b.bottom - tol && b.top < a.bottom - tol
}

/**
 * ED-12 and OUT-7 (v1.3) through the app: a light grey card shared in; markup, a long blue text ("WWWWWWW" then seven dots,
 * so its ink is heavier at its start) placed and selected; its rotate handle dragged a quarter turn clockwise round the
 * text's centre: one history step, the text at +90 degrees in the output, tall on the screen. The save sheet: the name field
 * cleared: its text is empty and no string inside the field is the default, the line under it names it; Save as PNG: the
 * row is stored under the default name, and in the file the text's blue is taller than wide with its heavy start at the
 * top (a quarter turn clockwise, not the other way). Planted faults: the name field showing the default as a placeholder
 * (feature/save, restored), the rotate drag turning the opposite way (feature/markup, restored).
 */
@RunWith(AndroidJUnit4::class)
class SaveNameAndRotatedTextThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun editorDoc() = E2E.app().flowForTest!!.editor!!.history

    @Test
    fun rotatedTextSavedTurnedUnderTheDefaultName() {
        val blue = MarkPalette[6]
        val src = E2E.insert("v13_rotate_${System.currentTimeMillis() % 1_000_000}.png", Fixtures.encode(TestPictures.colourCard(1600, 1200, V13.LIGHT_GREY), FixtureFormat.PNG), "image/png")
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)

        // ---- a long blue text, placed and selected ----
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.TEXT))
        E2E.tap(MarkupTags.COLOUR_PREFIX + 6)
        if (E2E.has(MarkupTags.backing(Backing.NONE), 500)) E2E.tap(MarkupTags.backing(Backing.NONE))
        E2E.settle(600)
        val vp = E2E.bounds(EditorTags.VIEWPORT)
        E2E.tapAt(Vec2(vp.exactCenterX().toDouble(), vp.exactCenterY().toDouble()))
        E2E.find(MarkupTags.TEXT).text = "WWWWWWW......."
        E2E.settle(400)
        E2E.tap(MarkupTags.DONE)
        E2E.settle(1000)
        val placed = editorDoc().present.marks.filterIsInstance<Mark.Text>()
        assertEquals("one text in the document", 1, placed.size)
        val before = V13.blob(E2E.capture(EditorTags.VIEWPORT), blue) ?: throw AssertionError("the blue text is not on the screen")
        TestReport.line("T10 ED-12: before, blue bounds ${before.box.width()} x ${before.box.height()} on the screen")
        assertTrue("the text is not wide to start with", before.box.width() > 3 * before.box.height())
        val c = Vec2(vp.left + before.box.exactCenterX().toDouble(), vp.top + before.box.exactCenterY().toDouble())
        if (!E2E.has(MarkupTags.ROTATE_HANDLE, 800)) {
            E2E.tapAt(c)
            E2E.settle(800)
        }
        val hb = E2E.bounds(MarkupTags.ROTATE_HANDLE)
        val h = Vec2(hb.exactCenterX().toDouble(), hb.exactCenterY().toDouble())
        assertTrue("the rotate handle is not above the text: $h, centre $c", h.y < c.y - 20)
        val steps = editorDoc().size

        // ---- the handle dragged a quarter turn clockwise on the screen, slowly, round the text's centre ----
        InputInjector.drag((0..18).map { Affine.rotateDegrees(it * 5.0, c.x, c.y).mapPoint(h) }, 2000, 60)
        E2E.settle(1200)
        val hist = editorDoc()
        assertEquals("the turn is one history step", steps + 1, hist.size)
        val doc = hist.present
        val t = doc.marks.filterIsInstance<Mark.Text>().single()
        val v = (t.affine then doc.sourceToOutput()).mapVector(Vec2(1.0, 0.0))
        val angle = Math.toDegrees(atan2(v.y, v.x))
        TestReport.line("T10 ED-12: the text at %.2f degrees in the output".format(angle))
        assertEquals("the text did not turn a quarter turn clockwise, the way the finger went", 90.0, angle, 0.5)
        val turnedOnScreen = V13.blob(E2E.capture(EditorTags.VIEWPORT), blue) ?: throw AssertionError("the turned text is not on the screen")
        TestReport.line("T10 ED-12: after, blue bounds ${turnedOnScreen.box.width()} x ${turnedOnScreen.box.height()} on the screen")
        assertTrue("the drawn text is not tall after the turn", turnedOnScreen.box.height() > 3 * turnedOnScreen.box.width())
        E2E.device.pressBack() // closes the tool
        E2E.settle(800)

        // ---- the save sheet: clear the name (OUT-7 v1.3) ----
        E2E.tap(EditorTags.SAVE)
        E2E.find(SaveTags.PANEL, 10_000)
        E2E.settle(800)
        E2E.tap(SaveTags.FORMAT_PNG)
        val target = E2E.find(SaveTags.TARGET)
        if (target.isChecked) E2E.tap(SaveTags.TARGET)
        val field = E2E.find(SaveTags.NAME)
        val default = field.text ?: ""
        assertTrue("the field did not start with a default name (\"$default\")", default.isNotBlank())
        // Cleared as a person would: the field focused, the cursor at the end, the characters deleted one by one.
        field.click()
        E2E.settle(800)
        E2E.device.pressKeyCode(android.view.KeyEvent.KEYCODE_MOVE_END)
        repeat(default.length + 2) { E2E.device.pressDelete() }
        E2E.settle(1000)
        val node = V13.nodes(SaveTags.NAME).firstOrNull() ?: throw AssertionError("no name field node")
        val editable = node.text?.toString().orEmpty()
        val shown = V13.strings(node)
        TestReport.line("T10 OUT-7: default \"$default\"; cleared: text \"${if (node.isShowingHintText) "" else editable}\" (showing hint ${node.isShowingHintText}), strings in the field ${shown.map { "\"$it\"" }}")
        assertTrue("the field's text is not empty after clearing: \"$editable\"", editable.isEmpty() || node.isShowingHintText)
        assertFalse("a string inside the cleared field is the default name: $shown", shown.any { it == default })
        val line = "it is saved as $default.png"
        val joined = shown.joinToString(" ")
        val lineShown = joined.contains(line) || E2E.device.hasObject(By.textContains(line))
        assertTrue("the line under the field does not name the default ($line)", lineShown)
        if (E2E.device.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) {
            E2E.device.pressBack()
            E2E.settle(600)
        }
        V13.waitUntil(60_000, "Save to be enabled") { E2E.device.findObject(By.res(SaveTags.SAVE))?.isEnabled == true }
        val rows = E2E.savedRows()
        E2E.tap(SaveTags.SAVE)
        val id = E2E.newRow(rows, 60_000)
        val stored = V13.displayName(id)
        TestReport.line("T10 OUT-7: saved with the field empty, stored \"$stored\"")
        assertEquals("an empty field does not save under the default name", "$default.png", stored)

        // ---- the saved file: the text turned clockwise ----
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(id))
        val bmp = SavedFiles.decode(file)
        try {
            val e = V13.blob(bmp, blue) ?: throw AssertionError("the text is not in the saved file")
            val heavyAtTop = e.cy < e.box.exactCenterY()
            TestReport.line("T10 ED-12: saved ${bmp.width}x${bmp.height}, blue bounds ${e.box.width()} x ${e.box.height()}, ink centroid y %.1f, box centre %.1f".format(e.cy, e.box.exactCenterY()))
            assertTrue("the saved text is not taller than wide", e.box.height() > 3 * e.box.width())
            assertTrue("the saved text's heavy start is not at the top (turned the other way)", heavyAtTop)
        } finally {
            bmp.recycle()
            file.delete()
        }
    }
}

/**
 * ED-13 through the app: Home is right of Reset in the editor's and the join's top bars. In a share-begun editor with
 * nothing changed Home goes straight to the app's home (not out of the app). With an edit it asks; Keep stays with the edit;
 * Discard goes home and ends the flow. From an editor reached from a join (a join commit, then Next) Home asks once and
 * the whole flow ends at the home. Review repairs (M13): a text typed and not Done, then Home: it asks, Keep stays with the
 * text, Discard goes home (finding 1); the join's own Home: unchanged straight home, changed asks, Keep stays on the join,
 * Discard goes home (finding 9). Planted faults: a Home that skips the question; the editor's Home snapshot dropped; the
 * join's `onHome` not wired.
 */
@RunWith(AndroidJUnit4::class)
class HomeThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun assertRightOf(home: String, reset: String, bar: String) {
        val h = E2E.bounds(home)
        val r = E2E.bounds(reset)
        TestReport.line("T10 ED-13: $bar: Reset $r, Home $h")
        assertTrue("$bar: Home is not right of Reset (Reset $r, Home $h)", h.left >= r.right - 1)
        assertTrue("$bar: Home is not on Reset's row", abs(h.centerY() - r.centerY()) <= 4)
    }

    private fun stackRoutes(): List<Route> = E2E.app().let { m -> E2E.onMain { m.stack.map { it.route } } }

    private fun assertAtHome(what: String) {
        V13.waitUntil(5000, "the home ($what)") { E2E.top() == Route.HOME }
        E2E.settle(500)
        assertEquals("$what: the stack is not the home alone", listOf(Route.HOME), stackRoutes())
        val a = E2E.resumed() ?: throw AssertionError("$what: no resumed activity (Home left the app)")
        assertTrue("$what: the activity is finishing (Home left the app)", E2E.onMain { !a.isFinishing })
        assertEquals("$what: the flow did not end", null, E2E.app().sessionForTest)
        E2E.find(AppTags.HOME_ROOT)
    }

    @Test
    fun homeAsksLikeBackAndEndsTheWholeFlow() {
        // ---- a share-begun editor, nothing changed: straight home ----
        val card = E2E.card("v13_home_a", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(card)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        assertRightOf(EditorTags.HOME, EditorTags.RESET, "editor")
        E2E.tap(EditorTags.HOME)
        E2E.settle(800)
        assertFalse("Home with nothing changed asked a question", E2E.has(AppTags.GUARD_KEEP, 800))
        assertAtHome("unchanged editor")
        TestReport.line("T10 ED-13: unchanged share-begun editor: Home went straight to the app's home")

        // ---- with an edit: asks; Keep stays; Discard goes home ----
        E2E.start(E2E.share(listOf(E2E.card("v13_home_b", TestPictures.GREEN))))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("geometry"))
        E2E.settle(800)
        E2E.tap("pb.geometry.rotateRight")
        E2E.settle(1200)
        val edited = E2E.app().flowForTest!!.editor!!.history
        assertEquals("the turn is in the history", 1, edited.present.geometry.quarterTurns)
        E2E.tap(EditorTags.HOME)
        assertTrue("Home with an edit did not ask", E2E.has(AppTags.GUARD_KEEP, 3000))
        E2E.tap(AppTags.GUARD_KEEP)
        E2E.settle(800)
        E2E.assertTop(Route.EDITOR)
        assertEquals("Keep changed the editor's history", edited, E2E.app().flowForTest!!.editor!!.history)
        E2E.tap(EditorTags.HOME)
        assertTrue("Home asked nothing the second time", E2E.has(AppTags.GUARD_DISCARD, 3000))
        E2E.tap(AppTags.GUARD_DISCARD)
        assertAtHome("edited editor, Discard")
        TestReport.line("T10 ED-13: edited editor: Home asked, Keep stayed (history equal), Discard went home")

        // ---- a text typed and not Done (review finding 1): Home asks; Keep stays with the text; Discard goes home ----
        E2E.start(E2E.share(listOf(E2E.card("v13_home_t", TestPictures.GREEN))))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.TEXT))
        E2E.settle(600)
        val tvp = E2E.bounds(EditorTags.VIEWPORT)
        E2E.tapAt(Vec2(tvp.exactCenterX().toDouble(), tvp.exactCenterY().toDouble()))
        val typed = "Home draft"
        E2E.find(MarkupTags.TEXT).text = typed
        E2E.settle(600)
        assertTrue("the typed text is already in the history before Home (not a draft)", E2E.app().flowForTest!!.editor!!.history.present.marks.none { it is Mark.Text })
        E2E.tap(EditorTags.HOME)
        assertTrue("Home after typing a text without Done did not ask (the draft was lost)", E2E.has(AppTags.GUARD_KEEP, 3000))
        E2E.tap(AppTags.GUARD_KEEP)
        E2E.settle(800)
        E2E.assertTop(Route.EDITOR)
        val kept = E2E.app().flowForTest!!.editor!!.history.present.marks.filterIsInstance<Mark.Text>()
        TestReport.line("T10 ED-13: typed text, Home: asked; Keep: texts in the history ${kept.map { "\"${it.content}\"" }}")
        assertEquals("Keep did not stay with the typed text", listOf(typed), kept.map { it.content })
        E2E.tap(EditorTags.HOME)
        assertTrue("Home with the kept text asked nothing", E2E.has(AppTags.GUARD_DISCARD, 3000))
        E2E.tap(AppTags.GUARD_DISCARD)
        assertAtHome("typed text, Discard")
        TestReport.line("T10 ED-13: typed text without Done: Home asked, Keep stayed with it, Discard went home")

        // ---- a join, its own Home (review finding 9): unchanged straight home; changed asks, Keep stays, Discard home ----
        fun shareJoin(tag: String) {
            val cs = listOf(E2E.card("v13_home_${tag}1", TestPictures.RED), E2E.card("v13_home_${tag}2", TestPictures.GREEN), E2E.card("v13_home_${tag}3", TestPictures.BLUE))
            E2E.start(E2E.share(cs))
            E2E.waitForRoute(Route.JOIN)
            E2E.waitForPicture(JoinT.VIEWPORT)
            E2E.settle(800)
        }
        shareJoin("j")
        assertRightOf(V13.JOIN_HOME, V13.JOIN_RESET, "join")
        E2E.tap(V13.JOIN_HOME)
        E2E.settle(800)
        assertFalse("the join's Home with nothing changed asked a question", E2E.has(AppTags.GUARD_KEEP, 800))
        assertAtHome("unchanged join, its own Home")
        shareJoin("k")
        E2E.tap(JoinT.layout(3, 1))
        E2E.settle(1200)
        val joined = E2E.app().flowForTest!!.join!!
        assertEquals("the column layout is one commit", 2, joined.size)
        E2E.tap(V13.JOIN_HOME)
        assertTrue("the join's Home after a change did not ask", E2E.has(AppTags.GUARD_KEEP, 3000))
        E2E.tap(AppTags.GUARD_KEEP)
        E2E.settle(800)
        E2E.assertTop(Route.JOIN)
        assertEquals("Keep changed the join's history", joined, E2E.app().flowForTest!!.join!!)
        E2E.tap(V13.JOIN_HOME)
        assertTrue("the join's Home asked nothing the second time", E2E.has(AppTags.GUARD_DISCARD, 3000))
        E2E.tap(AppTags.GUARD_DISCARD)
        assertAtHome("changed join, its own Home, Discard")
        TestReport.line("T10 ED-13: join's own Home: unchanged went home; changed asked, Keep stayed (history equal), Discard went home")

        // ---- a join: a commit, Next, the editor: one question, the whole flow ends ----
        shareJoin("e")
        E2E.tap(JoinT.layout(3, 1))
        E2E.settle(1200)
        assertEquals("the column layout is one commit", 2, E2E.app().flowForTest!!.join!!.size)
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        assertEquals("the editor is over the join", listOf(Route.JOIN, Route.EDITOR), stackRoutes())
        E2E.tap(EditorTags.HOME)
        assertTrue("Home from an editor over a changed join did not ask", E2E.has(AppTags.GUARD_DISCARD, 3000))
        E2E.tap(AppTags.GUARD_DISCARD)
        E2E.settle(800)
        assertFalse("a second question after Discard", E2E.has(AppTags.GUARD_DISCARD, 800))
        assertAtHome("editor over a join, Discard")
        TestReport.line("T10 ED-13: editor over a join: Home asked once, Discard ended the whole flow at the home")
    }
}

/**
 * JN-9 (v1.3) through the app: three cards shared into a join. A cut pending on a vertical seam (the default row): the X
 * and the checkmark lie above the picture's top, side by side, X first. The column layout, then a cut pending on a
 * horizontal seam: both right of the picture's right edge, X above the checkmark. Neither overlaps the picture, whose cells
 * stay where they were. No exact positions (T07 places them next to the picture). Planted fault: buttons drawn over the
 * picture (feature/join, restored).
 */
@RunWith(AndroidJUnit4::class)
class JoinCutButtonsThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private val colours = listOf(TestPictures.RED, TestPictures.GREEN, TestPictures.BLUE)

    /** The cards' boxes on the screen (screen px), red, green, blue. */
    private fun cards(): List<Rect> {
        val b = V13.shot()
        try {
            val vp = E2E.bounds(JoinT.VIEWPORT)
            return colours.map { V13.blob(b, it, 30, vp)?.box ?: throw AssertionError("a card is not on the join screen") }
        } finally {
            b.recycle()
        }
    }

    private fun union(rs: List<Rect>) = Rect(rs.minOf { it.left }, rs.minOf { it.top }, rs.maxOf { it.right }, rs.maxOf { it.bottom })

    private fun pending(): Pair<Rect, Rect> {
        assertTrue("no X for a pending cut", E2E.has(V13.CUT_CANCEL, 3000))
        assertTrue("no checkmark for a pending cut", E2E.has(V13.CUT_APPLY, 1000))
        return E2E.bounds(V13.CUT_CANCEL) to E2E.bounds(V13.CUT_APPLY)
    }

    @Test
    fun cutButtonsSitOffThePicture() {
        val density = E2E.ctx.resources.displayMetrics.density
        E2E.start(E2E.share(colours.mapIndexed { i, c -> E2E.card("v13_cut_$i", c) }))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.settle(1000)

        // ---- a vertical seam (red | green) ----
        val row = cards()
        val pic = union(row)
        val seamX = row[1].left
        val handle = Vec2(seamX - 6.0 * density, row[0].exactCenterY().toDouble())
        InputInjector.drag(listOf(handle, handle + Vec2(-30.0 * density, 0.0), handle + Vec2(-60.0 * density, 0.0)), 600, 60)
        E2E.settle(1000)
        val (x1, c1) = pending()
        TestReport.line("T10 JN-9: vertical seam at $seamX: picture $pic, X $x1, checkmark $c1")
        assertTrue("vertical: the X is not above the picture's top (X $x1, picture top ${pic.top})", x1.bottom <= pic.top + 1)
        assertTrue("vertical: the checkmark is not above the picture's top (checkmark $c1, picture top ${pic.top})", c1.bottom <= pic.top + 1)
        assertTrue("vertical: X and checkmark are not side by side, X first (X $x1, checkmark $c1)", abs(x1.centerY() - c1.centerY()) <= 2 && x1.right <= c1.left + 1)
        assertFalse("vertical: the X overlaps the picture", V13.overlaps(x1, pic))
        assertFalse("vertical: the checkmark overlaps the picture", V13.overlaps(c1, pic))
        E2E.tap(V13.CUT_CANCEL)
        E2E.settle(800)
        assertEquals("the cells moved during the cut", row, cards())

        // ---- the column layout, a horizontal seam (red over green) ----
        E2E.tap(JoinT.layout(3, 1))
        E2E.settle(1500)
        val col = cards()
        val pic2 = union(col)
        val seamY = col[1].top
        val h2 = Vec2(col[0].exactCenterX().toDouble(), seamY - 6.0 * density)
        InputInjector.drag(listOf(h2, h2 + Vec2(0.0, -30.0 * density), h2 + Vec2(0.0, -60.0 * density)), 600, 60)
        E2E.settle(1000)
        val (x2, c2) = pending()
        TestReport.line("T10 JN-9: horizontal seam at $seamY: picture $pic2, X $x2, checkmark $c2")
        assertTrue("horizontal: the X is not right of the picture (X $x2, picture right ${pic2.right})", x2.left >= pic2.right - 1)
        assertTrue("horizontal: the checkmark is not right of the picture (checkmark $c2, picture right ${pic2.right})", c2.left >= pic2.right - 1)
        assertTrue("horizontal: X is not above the checkmark (X $x2, checkmark $c2)", x2.bottom <= c2.top + 1 && abs(x2.centerX() - c2.centerX()) <= 2)
        assertFalse("horizontal: the X overlaps the picture", V13.overlaps(x2, pic2))
        assertFalse("horizontal: the checkmark overlaps the picture", V13.overlaps(c2, pic2))
        E2E.tap(V13.CUT_CANCEL)
        E2E.settle(800)
        assertEquals("the cells moved during the cut", col, cards())
        assertNotNull(E2E.app().flowForTest!!.join)
    }
}
