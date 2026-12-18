package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shared screen layout (PL-1). Decides UNDER or BESIDE from its own incoming constraints with [toolPlacement] (so a
 * test can host it in a sized box), applies the safe-drawing insets (which include the IME), and sets testTagsAsResourceId on
 * its root so UI Automator sees every test tag below it.
 *
 * - UNDER: topBar; the picture filling what is left; the rail as a row; the controls, which wrap their height up to 45% of the
 *   height and then scroll.
 * - BESIDE: topBar; the picture at the start; a side panel of sidePanelWidth at the end holding the rail, then the controls
 *   (scrolling).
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
) {
    BoxWithConstraints(modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        val w = if (constraints.hasBoundedWidth) maxWidth.value else Float.MAX_VALUE
        val h = if (constraints.hasBoundedHeight) maxHeight.value else Float.MAX_VALUE
        val placement = toolPlacement(w, h)
        val toolsMax = maxHeight * 0.45f
        val toolsColour = MaterialTheme.colorScheme.surfaceContainerLow
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                topBar()
                when (placement) {
                    ToolPlacement.UNDER -> {
                        Box(Modifier.fillMaxWidth().weight(1f).testTag(BenchTags.PICTURE), content = picture)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Surface(color = toolsColour, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                if (rail != null) {
                                    Box(Modifier.fillMaxWidth().testTag(BenchTags.RAIL)) { rail(ToolPlacement.UNDER) }
                                }
                                Column(
                                    Modifier.fillMaxWidth()
                                        .heightIn(max = toolsMax)
                                        .verticalScroll(rememberScrollState())
                                        .testTag(BenchTags.CONTROLS),
                                ) { controls(ToolPlacement.UNDER) }
                            }
                        }
                    }
                    ToolPlacement.BESIDE -> Row(Modifier.fillMaxWidth().weight(1f)) {
                        Box(Modifier.weight(1f).fillMaxHeight().testTag(BenchTags.PICTURE), content = picture)
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Surface(color = toolsColour, modifier = Modifier.width(sidePanelWidth).fillMaxHeight()) {
                            Column(Modifier.fillMaxSize()) {
                                if (rail != null) {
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
