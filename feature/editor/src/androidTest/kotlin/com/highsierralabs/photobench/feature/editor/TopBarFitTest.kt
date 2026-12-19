package com.highsierralabs.photobench.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * v1.3 review repairs, finding 6 (PL-1): the top bar keeps every control whole at a usable width of 320 dp, and at 411 dp
 * with a 1.3x system font, and is unchanged (the labelled Save) at 411 dp with the normal font. The editor is hosted in a
 * box of that width, with the font scale set through LocalDensity. At each: the seven controls in order on one row, none
 * overlapping, inside the box, each at least 40 dp wide; Save is either labelled with its word on one line and not cut, or
 * an icon button whose label for TalkBack is "Save"; Save shows the tonal fill (secondaryContainer) over a good part of it.
 */
@RunWith(AndroidJUnit4::class)
class TopBarFitTest {
    @get:Rule val rule = createComposeRule()

    private val order = listOf(
        EditorTags.BACK, EditorTags.UNDO, EditorTags.REDO, EditorTags.RESET, EditorTags.HOME, EditorTags.PREVIEW, EditorTags.SAVE,
    )

    @Test
    fun saveStaysWholeAtNarrowWidthsAndLargeFonts() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val parts = EditorHostProbe.parts(ctx)
        val (services, ref) = runBlocking {
            val session = parts.sessions.create()
            val bmp = TestPictures.card(1200, 800)
            val fx = FixtureUris.png(ctx, "topbar-card.png", bmp)
            bmp.recycle()
            val opened = parts.imaging.open(fx.uri, session) as OpenResult.Opened
            Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session) to opened.ref
        }
        val vm = EditorViewModel(services, EditorSnapshot.start(ref))
        // width dp, font scale, the labelled Save required
        val cases = listOf(Triple(320, 1.0f, false), Triple(411, 1.3f, false), Triple(411, 2.0f, false), Triple(411, 1.0f, true))
        var case by mutableStateOf(cases[0])
        var tonal = Color.Unspecified
        rule.setContent {
            PhotoBenchTheme(darkTheme = false) {
                tonal = MaterialTheme.colorScheme.secondaryContainer
                val base = LocalDensity.current
                val (w, scale) = case
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    CompositionLocalProvider(LocalDensity provides Density(base.density, scale), LocalServices provides services) {
                        Box(Modifier.requiredWidth(w.dp).fillMaxHeight()) {
                            EditorScreen(vm, editorOwnTools(), onEvent = {})
                        }
                    }
                }
            }
        }
        rule.waitUntil(30_000) { vm.preview != null }
        val density = ctx.resources.displayMetrics.density
        for (c in cases) {
            case = c
            rule.waitForIdle()
            Thread.sleep(400)
            val (w, scale, labelledRequired) = c
            val what = "${w} dp at ${scale}x"
            fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            val bounds: List<Rect> = order.map { node(it).boundsInWindow }
            val left0 = bounds[0].left
            TestReport.line("T05 topbar $what: " + order.zip(bounds).joinToString { (t, b) -> "${t.substringAfterLast('.')}=${((b.left - left0) / density).roundToInt()}..${((b.right - left0) / density).roundToInt()}dp" })
            for (i in order.indices) {
                val b = bounds[i]
                assertTrue("$what: ${order[i]} is outside the bar's ${w} dp ($b)", b.left >= left0 - 1f && b.right <= left0 + w * density + 1f)
                assertTrue("$what: ${order[i]} is cut to ${b.width / density} dp", b.width >= 40 * density - 1f)
                assertTrue("$what: ${order[i]} is not on the bar's row", kotlin.math.abs(b.center.y - bounds[0].center.y) <= 4 * density)
                if (i > 0) assertTrue("$what: ${order[i]} overlaps ${order[i - 1]}", b.left >= bounds[i - 1].right - 1f)
            }
            // What accessibility (TalkBack, UI Automator) sees: seven controls on the bar's row, not the bar's measuring probes.
            val rowY = bounds[0].center.y
            val ui = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            // The accessibility tree may still be settling after the bar changed form: read it again if a node went stale.
            val exposed = (1..5).firstNotNullOfOrNull {
                ui.waitForIdle()
                try {
                    ui.findObjects(By.clazz("android.widget.Button"))
                        .map { o -> Triple(o.visibleBounds, o.resourceName, o.contentDescription) }
                        .filter { (b, _, _) -> kotlin.math.abs(b.exactCenterY() - rowY) <= 8 * density }
                } catch (e: androidx.test.uiautomator.StaleObjectException) {
                    Thread.sleep(200)
                    null
                }
            } ?: throw AssertionError("$what: the accessibility tree did not settle")
            assertEquals("$what: accessibility sees ${exposed.map { it.second to it.third }} on the bar", 7, exposed.size)
            // Save: its word whole on one line, or an icon button TalkBack reads as "Save".
            val words = rule.onAllNodes(hasText("Save") and hasAnyAncestor(hasTestTag(EditorTags.SAVE)), useUnmergedTree = true).fetchSemanticsNodes()
            val labelled = words.isNotEmpty()
            if (labelled) {
                val word = words.single()
                val layouts = ArrayList<TextLayoutResult>()
                word.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val layout = layouts.single()
                // The semantics' TextLayoutResult reports hasVisualOverflow when the word is narrower than its maxWidth (seen:
                // size 108 px, layout width 111 px): compare the word's own width with what it needs instead.
                val needs = layout.multiParagraph.intrinsics.maxIntrinsicWidth
                val has = word.boundsInWindow.width
                TestReport.line("T05 topbar $what: labelled Save, word ${has / density} dp of ${needs / density} dp needed, lines ${layout.lineCount}, room ${layout.layoutInput.constraints.maxWidth / density} dp")
                assertEquals("$what: Save's word is not on one line", 1, layout.lineCount)
                assertTrue("$what: Save's word is cut: $has px of $needs", has >= kotlin.math.ceil(needs) - 1f)
                assertTrue("$what: Save's word lies outside the button", word.boundsInWindow.left >= bounds[6].left && word.boundsInWindow.right <= bounds[6].right + 1f)
            } else {
                val desc = rule.onNodeWithTag(EditorTags.SAVE).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
                TestReport.line("T05 topbar $what: icon-only Save, content description $desc")
                assertEquals("$what: the icon-only Save has no label for TalkBack", listOf("Save"), desc)
            }
            if (labelledRequired) assertTrue("$what: the normal bar lost Save's word", labelled)
            // The tonal fill that marks Save as the main action.
            val shot = Screen.capture()
            try {
                val s = bounds[6]
                val region = IntRect(s.left.roundToInt(), s.top.roundToInt(), s.right.roundToInt(), s.bottom.roundToInt())
                val filled = PixelProbe.countOf(shot, tonal.toArgb(), 12, region)
                val share = filled.toDouble() / (region.width * region.height).coerceAtLeast(1)
                TestReport.line("T05 topbar $what: Save tonal share ${"%.2f".format(share)}")
                assertTrue("$what: Save does not show its tonal fill (share $share)", share > 0.25)
            } finally {
                shot.recycle()
            }
        }
    }
}
