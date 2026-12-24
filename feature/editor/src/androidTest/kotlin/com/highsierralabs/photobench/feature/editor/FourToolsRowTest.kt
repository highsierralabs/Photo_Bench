package com.highsierralabs.photobench.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.BenchTags
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * v1.6 (DC-07), M14: the row of tools holds four. The editor with the app's four tools ([fourTools]) in a phone-landscape
 * box (the row beside the picture) and a phone-portrait box, at font scale 1.0 and 1.3: every tool lies inside the rail, in
 * order and without overlap, is at least 48 dp each way, shows its label whole on one line, and takes a tap.
 */
@RunWith(AndroidJUnit4::class)
class FourToolsRowTest {
    @get:Rule val rule = createComposeRule()

    private val tools = listOf("geometry" to "Crop & turn", "markup" to "Markup", "blur" to "Blur", "resize" to "Resize")

    @Test
    fun fourToolsAreWholeInTheRow() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val parts = EditorHostProbe.parts(ctx)
        val (services, ref) = runBlocking {
            val session = parts.sessions.create()
            val bmp = TestPictures.card(1200, 800)
            val fx = FixtureUris.png(ctx, "tools-card.png", bmp)
            bmp.recycle()
            val opened = parts.imaging.open(fx.uri, session) as OpenResult.Opened
            Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session) to opened.ref
        }
        val vm = EditorViewModel(services, EditorSnapshot.start(ref))
        // box width dp, box height dp, font scale
        val cases = listOf(Triple(914, 411, 1.0f), Triple(914, 411, 1.3f), Triple(411, 914, 1.0f), Triple(411, 914, 1.3f))
        var case by mutableStateOf(cases[0])
        var shrink = 1f
        rule.setContent {
            PhotoBenchTheme(darkTheme = false) {
                val conf = LocalConfiguration.current
                val base = LocalDensity.current
                val (w, h, font) = case
                val scale = minOf(1f, conf.screenWidthDp * 0.95f / w, conf.screenHeightDp * 0.85f / h)
                shrink = scale
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(
                        Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                            .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
                            .requiredSize(w.dp, h.dp),
                    ) {
                        CompositionLocalProvider(LocalDensity provides Density(base.density, font), LocalServices provides services) {
                            EditorScreen(vm, fourTools(), onEvent = {})
                        }
                    }
                }
            }
        }
        rule.waitUntil(30_000) { vm.preview != null }
        val density = ctx.resources.displayMetrics.density
        val wrong = ArrayList<String>()
        for (c in cases) {
            case = c
            rule.waitForIdle()
            val (w, h, font) = c
            val what = "${w}x$h at ${font}x"
            val rail = rule.onNodeWithTag(BenchTags.RAIL, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            var last = rail.left
            val line = StringBuilder("T05 tools $what: rail ${(rail.width / shrink / density).roundToInt()}dp;")
            for ((id, label) in tools) {
                val node = rule.onNodeWithTag(EditorTags.tool(id), useUnmergedTree = true).fetchSemanticsNode()
                // Layout sizes and positions, not the clipped bounds: a tool pushed out of the row still says where it is.
                val left = node.positionInRoot.x
                val right = left + node.size.width * shrink
                val word = rule.onAllNodes(hasText(label) and hasAnyAncestor(hasTestTag(EditorTags.tool(id))), useUnmergedTree = true)
                    .fetchSemanticsNodes().single()
                val layouts = ArrayList<TextLayoutResult>()
                word.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                val layout = layouts.single()
                val needs = ceil(layout.multiParagraph.intrinsics.maxIntrinsicWidth)
                line.append(
                    " $id=${((left - rail.left) / shrink / density).roundToInt()}..${((right - rail.left) / shrink / density).roundToInt()}dp" +
                        " (word ${(word.size.width / density).roundToInt()}/${(needs / density).roundToInt()}dp, ${layout.lineCount} line)",
                )
                if (left < last - 1f) wrong += "$what: $id overlaps what is before it"
                if (right > rail.right + 1f) wrong += "$what: $id ends outside the row"
                if (node.size.width < 48 * density - 1f || node.size.height < 48 * density - 1f) wrong += "$what: $id is under 48 dp"
                if (layout.lineCount != 1) wrong += "$what: $id's label is on ${layout.lineCount} lines"
                if (word.size.width < needs - 1f) wrong += "$what: $id's label is cut"
                last = right
            }
            TestReport.line(line.toString())
            // Each takes a tap: the tool it names opens.
            for ((id, _) in tools) {
                rule.onNodeWithTag(EditorTags.tool(id)).performClick()
                rule.waitForIdle()
                assertEquals("$what: a tap on $id", id, vm.toolId)
            }
            rule.runOnIdle { vm.selectTool(tools.last().first) }
            rule.waitForIdle()
        }
        assertTrue(wrong.joinToString("; "), wrong.isEmpty())
    }
}
