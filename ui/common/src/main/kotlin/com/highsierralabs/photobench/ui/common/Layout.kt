package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shared screen layout (PL-1). Decides UNDER or BESIDE from its own incoming constraints with [toolPlacement] (so a
 * test can host it in a sized box), applies the system bars' and the cutout's insets, and sets testTagsAsResourceId on its
 * root so UI Automator sees every test tag below it.
 *
 * - UNDER: topBar; the picture filling what is left; the rail as a row; the controls, which wrap their height up to 45% of the
 *   height and then scroll.
 * - BESIDE: topBar; the picture at the start; a side panel of sidePanelWidth at the end holding the rail, then the controls
 *   (scrolling).
 *
 * The picture stays still under the finger (T11):
 * - The controls area never gets shorter while [steadyKey] and the window size stay the same ([steadyHeight]): a state with
 *   fewer controls leaves the space empty rather than giving it to the picture, so the viewport does not refit. A screen
 *   passes a new key where a change of height is expected (the editor: a new tool). With [reserveControls] the controls
 *   take their whole share (45% of the height) from the start, for a screen whose states would reach it (the join).
 * - The keyboard never resizes the picture. UNDER: the picture keeps the height it has without the keyboard, and the tools
 *   (without the rail) rise above the keyboard over the picture's lower part. BESIDE: only the side panel is shortened, and
 *   it leaves out the rail.
 *
 * The picture slot is tagged [BenchTags.PICTURE], the controls [BenchTags.CONTROLS], the rail [BenchTags.RAIL]. The tools sit
 * on surfaceContainerLow with a hairline divider from the picture.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BenchScaffold(
    topBar: @Composable () -> Unit,
    picture: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.(ToolPlacement) -> Unit,
    modifier: Modifier = Modifier,
    rail: (@Composable (ToolPlacement) -> Unit)? = null,
    sidePanelWidth: Dp = 360.dp,
    steadyKey: Any? = null,
    reserveControls: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        val w = if (constraints.hasBoundedWidth) maxWidth.value else Float.MAX_VALUE
        val h = if (constraints.hasBoundedHeight) maxHeight.value else Float.MAX_VALUE
        val placement = toolPlacement(w, h)
        val toolsMax = maxHeight * 0.45f
        val toolsColour = MaterialTheme.colorScheme.surfaceContainerLow
        val frame = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val density = LocalDensity.current
        // How much of this screen's bottom the keyboard covers, beyond the navigation bar the frame already keeps clear of.
        val imeLift = (WindowInsets.ime.getBottom(density) - frame.getBottom(density)).coerceAtLeast(0)
        val imeUp = imeLift > 0
        val key = listOf(steadyKey, maxWidth, maxHeight, placement)
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(frame)) {
                topBar()
                when (placement) {
                    ToolPlacement.UNDER -> {
                        // The tools' height without the keyboard, which the picture keeps while the keyboard is up.
                        val resting = remember(key) { IntArray(1) }
                        Layout(
                            content = {
                                Box(Modifier.fillMaxWidth().testTag(BenchTags.PICTURE), content = picture)
                                Surface(color = toolsColour, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth().steadyHeight(key, enabled = !imeUp)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        if (rail != null && !imeUp) {
                                            Box(Modifier.fillMaxWidth().testTag(BenchTags.RAIL)) { rail(ToolPlacement.UNDER) }
                                        }
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .then(if (reserveControls && !imeUp) Modifier.height(toolsMax) else Modifier.heightIn(max = toolsMax))
                                                .verticalScroll(rememberScrollState())
                                                .testTag(BenchTags.CONTROLS),
                                        ) { controls(ToolPlacement.UNDER) }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) { measurables, c ->
                            val total = c.maxHeight
                            val room = (total - imeLift).coerceAtLeast(0)
                            val tools = measurables[1].measure(c.copy(minHeight = 0, maxHeight = room))
                            if (!imeUp) resting[0] = tools.height
                            val pictureH = (total - (if (imeUp && resting[0] > 0) resting[0] else tools.height)).coerceAtLeast(0)
                            val pic = measurables[0].measure(c.copy(minHeight = pictureH, maxHeight = pictureH))
                            layout(c.maxWidth, total) {
                                pic.place(0, 0)
                                tools.place(0, (room - tools.height).coerceAtLeast(0))
                            }
                        }
                    }
                    ToolPlacement.BESIDE -> Row(Modifier.fillMaxWidth().weight(1f)) {
                        Box(Modifier.weight(1f).fillMaxHeight().testTag(BenchTags.PICTURE), content = picture)
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Surface(color = toolsColour, modifier = Modifier.width(sidePanelWidth).fillMaxHeight()) {
                            val lift = with(density) { imeLift.toDp() }
                            Column(Modifier.fillMaxSize().padding(bottom = lift)) {
                                // A short window has little room above the keyboard: it goes to the field being typed in.
                                if (rail != null && !imeUp) {
                                    Box(Modifier.fillMaxWidth().padding(top = 4.dp).testTag(BenchTags.RAIL)) { rail(ToolPlacement.BESIDE) }
                                }
                                Column(
                                    Modifier.fillMaxWidth()
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .testTag(BenchTags.CONTROLS),
                                ) { controls(ToolPlacement.BESIDE) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Never gets shorter while [key] stays the same: measured with a minimum height of the tallest it has been since the key
 * changed (within the incoming constraints). With enabled false it measures as it is and does not remember. A panel whose
 * states differ in height keeps the tallest, so what is above or behind it does not move (T11).
 */
fun Modifier.steadyHeight(key: Any?, enabled: Boolean = true): Modifier = composed {
    val tallest = remember(key) { IntArray(1) }
    layout { m, c ->
        val min = if (enabled) tallest[0].coerceIn(c.minHeight, c.maxHeight) else c.minHeight
        val p = m.measure(c.copy(minHeight = min))
        if (enabled) tallest[0] = maxOf(tallest[0], p.height)
        layout(p.width, p.height) { p.place(0, 0) }
    }
}
