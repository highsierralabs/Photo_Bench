package com.highsierralabs.photobench.feature.editor

import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import com.highsierralabs.photobench.core.model.RectD
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.BenchScaffold
import com.highsierralabs.photobench.ui.common.PreviewPage
import com.highsierralabs.photobench.ui.common.R as CommonR
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.ZoomableViewport

/** The editor's own tools, in rail order: the geometry tool (crop, rotate, flip, straighten), then resize. */
fun editorOwnTools(): List<EditorTool> = listOf(GeometryTool, ResizeTool)

/** The editor's test tags (testTagsAsResourceId is set by BenchScaffold, so UI Automator sees them as resource ids). */
object EditorTags {
    const val ROOT: String = "pb.editor.root"
    const val VIEWPORT: String = "pb.editor.viewport"
    const val BACK: String = "pb.editor.back"
    const val UNDO: String = "pb.editor.undo"
    const val REDO: String = "pb.editor.redo"

    /** (v1.1, ED-9) The top bar's Reset: back to the document as opened. */
    const val RESET: String = "pb.editor.reset"

    /** (v1.3, ED-13) The top bar's Home, right of Reset: straight to the app's home screen (the app asks first if unsaved). */
    const val HOME: String = "pb.editor.home"

    /** (v1.2, ED-10) The top bar's Preview: the picture full screen as it will be saved. */
    const val PREVIEW: String = "pb.editor.preview"
    const val SAVE: String = "pb.editor.save"
    const val REMOVE_METADATA: String = "pb.editor.removeMetadata"
    const val FIT: String = "pb.editor.fit"
    fun tool(id: String): String = "pb.editor.tool.$id"
}

/** Where some controls are on screen, for tests and the debug host's probe (window px). */
@Stable
class EditorProbe {
    var dialInWindow: Rect by mutableStateOf(Rect.Zero)
}

internal val LocalEditorProbe = compositionLocalOf<EditorProbe?> { null }

/**
 * The editor (ED-1 to ED-4, ED-6, PL-1): the picture in a zoomable viewport, painted only through Imaging.paint (D-01); the
 * top bar (Back, Undo, Redo, Reset (v1.1, ED-9), Home (v1.3, ED-13) ... Preview (v1.2, ED-10), Save); the tool rail; the active tool's overlay over the picture and its controls under it (or
 * beside it on a wide window, BenchScaffold's rule). [tools] is the rail in order; a snapshot's tool id that matches none is
 * ignored.
 */
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    tools: List<EditorTool>,
    onEvent: (EditorEvent) -> Unit,
    modifier: Modifier = Modifier,
    probe: EditorProbe? = null,
) {
    val vm = viewModel
    val ids = remember(tools) { tools.map { it.id } }
    SideEffect { vm.setTools(ids) }
    val activeTool = tools.firstOrNull { it.id == vm.toolId }
    val frame = activeTool?.frame ?: ToolFrame.OUTPUT
    SideEffect { vm.setFrame(frame) }

    val window = LocalWindowInfo.current.containerSize
    LaunchedEffect(Unit) { vm.requestPreview(maxOf(window.width, window.height)) }

    val session = activeTool?.let { t -> key(t.id) { t.rememberSession(vm.host) } }
    SideEffect { vm.attach(session) }

    BackHandler { if (vm.back()) onEvent(EditorEvent.Back) }

    val canUndo by remember { derivedStateOf { vm.session.canUndo } }
    val canRedo by remember { derivedStateOf { vm.session.canRedo } }
    val canReset by remember { derivedStateOf { vm.session.canReset } }
    val contentSize by remember(frame) { derivedStateOf { ViewMatrices.frameSize(vm.committed, frame) } }
    val loading = vm.preview == null
    val cleanable by remember { derivedStateOf { vm.removeMetadataSource } }
    // v1.4.2: the grid setting, kept in the app's preferences; read in the draw phase.
    val context = LocalContext.current
    val grid = remember { EditorGrid(PrefsGridStore(context)) }

    androidx.compose.runtime.CompositionLocalProvider(LocalEditorProbe provides probe, LocalEditorGrid provides grid) {
        BenchScaffold(
            modifier = modifier.testTag(EditorTags.ROOT),
            // A tool's controls keep one height across its states (T11): only a change of tool may move the picture.
            steadyKey = vm.toolId,
            topBar = {
                TopBar(
                    canUndo = canUndo && !loading,
                    canRedo = canRedo && !loading,
                    canReset = canReset && !loading,
                    canHome = !loading,
                    canPreview = !loading,
                    canSave = !loading,
                    onBack = { if (vm.back()) onEvent(EditorEvent.Back) },
                    onUndo = { vm.undo() },
                    onRedo = { vm.redo() },
                    onReset = { vm.reset() },
                    // The event carries the snapshot after finishPending (v1.3 review repairs, finding 1).
                    onHome = { onEvent(vm.home()) },
                    onPreview = { vm.openPreview() },
                    onSave = { onEvent(EditorEvent.Save(vm.prepareSave())) },
                )
            },
            picture = {
                val preview = vm.preview
                // Reused every frame: no allocation in the draw lambda (PF-3).
                val clip = remember { android.graphics.Path() }
                ZoomableViewport(
                    state = vm.viewport,
                    contentSize = contentSize,
                    margin = fitMargin(frame),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(EditorTags.VIEWPORT)
                        .onGloballyPositioned { vm.viewportInWindow = it.boundsInWindow() },
                    draw = { m ->
                        if (preview != null) drawIntoCanvas { c ->
                            val canvas = c.nativeCanvas
                            val doc = vm.shown
                            if (frame == ToolFrame.TURNED) {
                                // The turned frame is painted unclipped (C5); the file clips marks at the picture's edge, so
                                // this view does too (v1.1 fixes, R2): marks end where the straightened picture ends.
                                val saved = canvas.save()
                                pictureOutline(doc, m, clip)
                                canvas.clipPath(clip)
                                vm.imaging.paint(canvas, doc, preview, frame, m)
                                canvas.restoreToCount(saved)
                            } else {
                                vm.imaging.paint(canvas, doc, preview, frame, m)
                            }
                        }
                        // v1.4.2: the grid over the picture while it is on. The crop view (TURNED) draws its own, in the box.
                        // Never part of the document: the Preview and the saved file have none.
                        if (preview != null && frame == ToolFrame.OUTPUT && grid.shown) {
                            val s = ViewMatrices.frameSize(vm.shown, frame)
                            val r = m.mapRect(RectD(0.0, 0.0, s.width.toDouble(), s.height.toDouble()))
                            drawGridLines(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), grid.pattern)
                        }
                    },
                ) {
                    if (preview != null) session?.Overlay(Modifier.fillMaxSize())
                }
                if (loading) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        val error = vm.previewError
                        if (error == null) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.pb_editor_loading), style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                val zoomed by remember { derivedStateOf { vm.viewport.zoom > 1.05f } }
                if (zoomed) {
                    AssistChip(
                        onClick = { vm.viewport.fit() },
                        label = { Text(stringResource(CommonR.string.pb_fit)) },
                        leadingIcon = { Icon(painterResource(BenchIcons.Fit), null, Modifier.size(18.dp)) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).testTag(EditorTags.FIT),
                    )
                }
            },
            rail = { placement ->
                ToolRail(tools, vm.toolId, enabled = !loading, placement = placement) { vm.selectTool(it) }
            },
            controls = { placement ->
                if (session != null) {
                    session.Controls(Modifier.fillMaxWidth())
                } else {
                    NoToolControls(cleanable, placement) { onEvent(EditorEvent.RemoveMetadata(it)) }
                }
                // v1.4.2: under every tool's controls and the no-tool panel.
                GridChooser(grid, placement)
            },
        )
        if (vm.previewOpen) EditorPreview(vm)
    }
}

/**
 * (v1.2, ED-10) The full-screen Preview of the document as it stands ([EditorViewModel.shown]: the committed document, or a
 * tool's live proposal such as markup's text being typed, which Save would commit), with the screen's own preview as its
 * base. Its own scope, so reading the document here recomposes only this while it is open.
 */
@Composable
private fun EditorPreview(vm: EditorViewModel) {
    val preview = vm.preview ?: return
    PreviewPage(doc = vm.shown, imaging = vm.imaging, preview = preview, onClose = { vm.closePreview() })
}

/**
 * The viewport's fit margin. In the crop view (TURNED) at least the system's Back-gesture strip plus 12 dp, so at fit the
 * crop's side edges lie outside it: the system allows only 200 dp of exclusion a side, less than a tall crop edge's
 * handle strip, so a finger on the edge away from its handles was taken by Back (stranger 3, report 1.1). With
 * three-button navigation the strip is 0 and the margin stays 24 dp; the other frames keep 24 dp.
 */
@Composable
private fun fitMargin(frame: ToolFrame): Dp {
    if (frame != ToolFrame.TURNED) return BASE_MARGIN
    val density = LocalDensity.current
    val ld = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val strip = maxOf(gestures.getLeft(density, ld), gestures.getRight(density, ld))
    return maxOf(BASE_MARGIN, with(density) { strip.toDp() } + EDGE_CLEARANCE)
}

private val BASE_MARGIN = 24.dp
private val EDGE_CLEARANCE = 12.dp

@Composable
private fun TopBar(
    canUndo: Boolean,
    canRedo: Boolean,
    canReset: Boolean,
    canHome: Boolean,
    canPreview: Boolean,
    canSave: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onHome: () -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
) {
    val bar: @Composable (BarFit, Boolean) -> Unit = { fit, probe ->
        BarRow(
            fit, probe, canUndo, canRedo, canReset, canHome, canPreview, canSave,
            onBack, onUndo, onRedo, onReset, onHome, onPreview, onSave,
        )
    }
    // v1.3 review repairs, finding 6 (PL-1): measured, not guessed. The bar is measured at its natural width with the
    // labelled Save (at the window's own font scale), then with an icon-only Save; the first that fits is used. When even
    // that does not fit at 48 dp targets (320 dp), every control takes an equal share of the width as its minimum touch size.
    SubcomposeLayout(Modifier.fillMaxWidth().height(52.dp)) { c ->
        val free = Constraints(maxHeight = c.maxHeight)
        fun natural(fit: BarFit): Int = subcompose(fit) { bar(fit, true) }.sumOf { it.measure(free).width }
        val fit = when {
            natural(BarFit.LABELLED) <= c.maxWidth -> BarFit.LABELLED
            natural(BarFit.ICON) <= c.maxWidth -> BarFit.ICON
            else -> BarFit.COMPACT
        }
        val shown = subcompose("bar") {
            if (fit == BarFit.COMPACT) {
                val share = (c.maxWidth / BAR_CONTROLS).toDp().coerceIn(MIN_SHARE, 48.dp)
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides share) { bar(fit, false) }
            } else {
                bar(fit, false)
            }
        }.map { it.measure(c) }
        layout(c.maxWidth, c.maxHeight) { shown.forEach { it.place(0, 0) } }
    }
}

/** How the top bar fits its width (v1.3 review repairs, finding 6). */
internal enum class BarFit {
    /** Save with its icon and word. */
    LABELLED,

    /** Save as a tonal icon button, its word as its content description. */
    ICON,

    /** ICON, with the bar's padding gone and every control's touch width an equal share of the bar (at least 40 dp). */
    COMPACT,
}

private const val BAR_CONTROLS = 7
private val MIN_SHARE = 40.dp

@Composable
private fun BarRow(
    fit: BarFit,
    probe: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    canReset: Boolean,
    canHome: Boolean,
    canPreview: Boolean,
    canSave: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onHome: () -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
) {
    val compact = fit == BarFit.COMPACT
    // A probe is measured, never placed: no tags and no labels (its nodes stay in the unmerged semantics tree), so tests
    // and TalkBack find one bar.
    fun tag(t: String): Modifier = if (probe) Modifier else Modifier.testTag(t)
    @Composable
    fun label(id: Int): String? = if (probe) null else stringResource(id)
    val rowModifier = if (probe) Modifier.clearAndSetSemantics {} else Modifier.fillMaxWidth()
    Row(rowModifier.fillMaxHeight().padding(horizontal = if (compact) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = tag(EditorTags.BACK)) {
            Icon(painterResource(BenchIcons.Back), label(CommonR.string.pb_back))
        }
        if (!compact) Spacer(Modifier.width(4.dp))
        IconButton(onClick = onUndo, enabled = canUndo, modifier = tag(EditorTags.UNDO)) {
            Icon(painterResource(BenchIcons.Undo), label(CommonR.string.pb_undo))
        }
        IconButton(onClick = onRedo, enabled = canRedo, modifier = tag(EditorTags.REDO)) {
            Icon(painterResource(BenchIcons.Redo), label(CommonR.string.pb_redo))
        }
        // ED-9: asks nothing; Undo takes it back. Not BenchIcons.Reset, which is the geometry tool's "reset crop".
        IconButton(onClick = onReset, enabled = canReset, modifier = tag(EditorTags.RESET)) {
            Icon(painterResource(BenchIcons.ResetAll), label(CommonR.string.pb_reset))
        }
        // ED-13 (v1.3): right of Reset; enabled with nothing to reset too. The app asks about unsaved changes, not this screen.
        IconButton(onClick = onHome, enabled = canHome, modifier = tag(EditorTags.HOME)) {
            Icon(painterResource(BenchIcons.Home), label(CommonR.string.pb_home))
        }
        // A probe has no flexible gap: it is measured at its natural width.
        if (!probe) Spacer(Modifier.weight(1f))
        // ED-10: beside Save, the other way to see the result (Back, Undo, Redo, Reset ... Preview, Save).
        IconButton(onClick = onPreview, enabled = canPreview, modifier = tag(EditorTags.PREVIEW)) {
            Icon(painterResource(BenchIcons.Preview), label(CommonR.string.pb_preview))
        }
        if (fit == BarFit.LABELLED) {
            // v1.3: Material's padding for a button with a leading icon (16 dp start, not 24), so the bar keeps room with Home in it.
            FilledTonalButton(
                onClick = onSave,
                enabled = canSave,
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.padding(end = 4.dp).then(tag(EditorTags.SAVE)),
            ) {
                Icon(painterResource(BenchIcons.Save), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                // The probe measures the word too.
                Text(stringResource(CommonR.string.pb_save))
            }
        } else {
            // The same tonal fill marks it as the main action; TalkBack reads "Save".
            FilledTonalIconButton(
                onClick = onSave,
                enabled = canSave,
                modifier = Modifier.padding(end = if (compact) 0.dp else 4.dp).then(tag(EditorTags.SAVE)),
            ) {
                Icon(painterResource(BenchIcons.Save), label(CommonR.string.pb_save))
            }
        }
    }
}

/**
 * The row of tools. Where the tools fit at their own widths it is as it has always been. Where they do not (v1.6, DC-07:
 * four tools beside the picture at a 1.3x font, or a narrow window) the row is tightened: less room between and inside the
 * tools, so every label stays whole on one line. It scrolls only when even that is too wide.
 */
@Composable
private fun ToolRail(tools: List<EditorTool>, activeId: String?, enabled: Boolean, placement: ToolPlacement, onSelect: (String) -> Unit) {
    val measurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.merge(MaterialTheme.typography.labelMedium)
    val labels = tools.map { stringResource(it.label) }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widths = with(density) {
            labels.sumOf { measurer.measure(it, labelStyle, softWrap = false, maxLines = 1).size.width.let { w -> maxOf(TOOL_MIN.roundToPx(), w + 2 * TOOL_PADDING.roundToPx()) } }
        }
        val gaps = if (placement == ToolPlacement.UNDER) 0.dp else TOOL_GAP * (tools.size - 1)
        val tight = with(density) { widths + (gaps + RAIL_PADDING * 2).roundToPx() } > constraints.maxWidth
        val scroll = rememberScrollState()
        Row(
            Modifier.fillMaxWidth()
                .then(if (tight) Modifier.horizontalScroll(scroll) else Modifier)
                .padding(horizontal = if (tight) TIGHT_PADDING else RAIL_PADDING, vertical = 4.dp),
            horizontalArrangement = if (placement == ToolPlacement.UNDER) {
                Arrangement.SpaceEvenly
            } else {
                Arrangement.spacedBy(if (tight) TIGHT_PADDING else TOOL_GAP)
            },
        ) {
            for (t in tools) {
                val selected = t.id == activeId
                Surface(
                    onClick = { onSelect(t.id) },
                    enabled = enabled,
                    selected = selected,
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = if (tight) TIGHT_TOOL_MIN else TOOL_MIN).testTag(EditorTags.tool(t.id)),
                ) {
                    Column(
                        Modifier.padding(horizontal = if (tight) TIGHT_PADDING else TOOL_PADDING, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(t.icon), null)
                        Text(stringResource(t.label), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
}

private val RAIL_PADDING = 8.dp
private val TOOL_GAP = 8.dp
private val TOOL_PADDING = 12.dp
private val TOOL_MIN = 72.dp
private val TIGHT_PADDING = 4.dp
private val TIGHT_TOOL_MIN = 48.dp

@Composable
private fun NoToolControls(cleanable: SourceRef.File?, placement: ToolPlacement, onRemoveMetadata: (SourceRef.File) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = if (placement == ToolPlacement.UNDER) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.pb_editor_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = if (placement == ToolPlacement.UNDER) TextAlign.Center else TextAlign.Start,
        )
        if (cleanable != null) {
            OutlinedButton(onClick = { onRemoveMetadata(cleanable) }, modifier = Modifier.testTag(EditorTags.REMOVE_METADATA)) {
                Icon(painterResource(BenchIcons.Clean), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pb_editor_remove_metadata))
            }
            Text(
                stringResource(R.string.pb_editor_remove_metadata_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The straightened picture's outline on screen in the TURNED frame (the source rectangle through sourceToTurned, then
 * [frameToScreen]), written into [into] (reset first; no allocation). The crop view clips its paint to it (v1.1 fixes, R2).
 */
internal fun pictureOutline(doc: EditDoc, frameToScreen: Affine, into: android.graphics.Path) {
    val m = doc.geometry.sourceToTurned(doc.sourceSize) then frameToScreen
    val w = doc.sourceSize.width.toDouble()
    val h = doc.sourceSize.height.toDouble()
    into.reset()
    into.moveTo(m.mapX(0.0, 0.0).toFloat(), m.mapY(0.0, 0.0).toFloat())
    into.lineTo(m.mapX(w, 0.0).toFloat(), m.mapY(w, 0.0).toFloat())
    into.lineTo(m.mapX(w, h).toFloat(), m.mapY(w, h).toFloat())
    into.lineTo(m.mapX(0.0, h).toFloat(), m.mapY(0.0, h).toFloat())
    into.close()
}
