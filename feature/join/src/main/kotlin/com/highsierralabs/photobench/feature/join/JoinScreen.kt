package com.highsierralabs.photobench.feature.join

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.ui.common.BackgroundPalette
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.BenchScaffold
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.ColourRow
import com.highsierralabs.photobench.ui.common.Formats
import com.highsierralabs.photobench.ui.common.PreviewPage
import com.highsierralabs.photobench.ui.common.R as UiR
import androidx.compose.ui.res.stringResource
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.rememberViewportState
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Test tags of the join screen. */
internal object JoinTags {
    const val VIEWPORT = "join.viewport"
    const val BACK = "join.back"
    const val UNDO = "join.undo"
    const val REDO = "join.redo"
    /** The top bar's Reset (ED-9): the whole join back to how it started. Not [RESET], the cell bar's "Reset crop". */
    const val RESET_ALL = "join.reset"
    /** The top bar's Home (ED-13), right of Reset. */
    const val HOME = "join.home"
    /** The top bar's title, present only when it fits whole (v1.3). */
    const val TITLE = "join.title"
    const val NEXT = "join.next"
    const val ADD = "join.add"
    const val ADD_NOTE = "join.add.note"
    const val TRIM = "join.trim"
    const val GAP = "join.gap"
    const val GAP_LABEL = "join.gap.label"
    /** The gap's fine steps beside its slider (1.4.3): one output px a press, repeating while held. */
    const val GAP_MINUS = "join.gap.minus"
    const val GAP_PLUS = "join.gap.plus"
    const val BORDER = "join.border"
    const val BACKGROUND = "join.bg."
    const val CAP_NOTICE = "join.capnotice"
    const val REPLACE = "join.cell.replace"
    const val REMOVE = "join.cell.remove"
    const val SWAP = "join.cell.swap"
    const val RESET = "join.cell.reset"
    const val DESELECT = "join.cell.close"
    const val SWAP_CANCEL = "join.swap.cancel"
    const val TRIM_ALL = "join.trim.all"
    const val TRIM_SEAM = "join.trim.seam"
    const val TRIM_CANCEL = "join.trim.cancel"
    const val TRIM_TOLERANCE = "join.trim.tolerance"
    const val TRIM_SUMMARY = "join.trim.summary"
    const val HINT = "join.hint"
    const val ZOOM_HINT = "join.hint.zoom"
    const val MAIN_HINT = "join.hint.main"
    /** A pending cut's X and checkmark (JN-9). */
    const val CUT_CANCEL = "join.cut.cancel"
    const val CUT_APPLY = "join.cut.apply"
    /** The top bar's Preview (ED-10). */
    const val PREVIEW = "join.preview"
    fun layout(g: JoinGrid) = "join.layout.${g.rows}x${g.cols}"
    fun mode(m: GridMode) = "join.mode.${m.name.lowercase()}"
}

/** The screen's hint lines (v1.1 fixes: R1, P 2.8). */
internal object JoinWords {
    const val MOVE_HINT = "Press and hold a picture to move it"
    const val ZOOM_HINT = "Zoom in to reach the handles of small pictures"
    const val MAIN_HINT = "Tap a picture to crop it. Press and hold to move it."
    const val CUT_HINT = "Apply or drop the cut (Undo or Back also drops it)."
    /** What the Preview page announces for the picture (ED-10). */
    const val PREVIEW_PICTURE = "Preview of the joined picture as it will be saved"
}

/** The display name the sender gave a URI, or null. */
private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()

/**
 * The join screen (JN-1 to JN-7, PF-2's notice). onNext receives the committed JoinDoc (history.value.present); the app makes
 * SourceRef.Join(doc, layout(doc)) of it for the editor (JN-5).
 */
@Composable
fun JoinScreen(
    viewModel: JoinViewModel,
    onNext: (JoinDoc) -> Unit,
    onBack: () -> Unit,
    /** Home (ED-13): the app asks about unsaved changes and ends the flow at its home screen; not called while a cut waits. */
    onHome: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val vm = viewModel
    val context = LocalContext.current.applicationContext
    val doc = vm.shown
    val n = vm.committed.cells.size
    val picker = vm.services.picker
    val nameOf: (Uri) -> String? = { displayName(context, it) }
    val addLauncher = picker.rememberLauncher(max(1, Limits.JOIN_MAX_CELLS - n)) { vm.onPicked(it, replace = false, nameOf) }
    val replaceLauncher = picker.rememberLauncher(1) { vm.onPicked(it, replace = true, nameOf) }
    val viewport = rememberViewportState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.messages.id) {
        // Taken, not read: a message is shown once, when it happens, not again when the screen comes back (J-4).
        val m = vm.messages.take() ?: return@LaunchedEffect
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(m)
    }
    val add = { if (JoinReducer.canAdd(vm.committed) && !vm.locked) addLauncher.launch() }
    // JN-9: with a cut pending, Back drops the cut and stays (the app's own Back handler, composed before, leaves).
    BackHandler(enabled = vm.locked) { vm.dropCut() }
    // ED-10: the join as it stands (committed, never a pending cut), full screen; Back or its close button closes it.
    if (vm.previewOpen) {
        PreviewPage(vm.joinEditDoc(), vm.services.imaging, contentDescription = JoinWords.PREVIEW_PICTURE, onClose = vm::closePreview)
    }
    BenchScaffold(
        modifier = modifier,
        // The join's states (a cell selected, the trim panel) reach the controls' whole share: take it from the start, so
        // the preview does not move when one opens (T11).
        reserveControls = true,
        topBar = {
            TopBar(
                count = doc.cells.size,
                canUndo = vm.canUndo,
                canRedo = vm.canRedo,
                canReset = vm.canReset,
                canPreview = vm.canPreview,
                onBack = { vm.back(onBack) },
                onUndo = vm::undo,
                onRedo = vm::redo,
                onReset = vm::reset,
                canHome = vm.canHome,
                onHome = { vm.home(onHome) },
                onPreview = vm::openPreview,
                onNext = { vm.next(onNext) },
                canNext = vm.canNext,
            )
        },
        picture = {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    JoinViewport(vm, viewport, onAddRequested = add, modifier = Modifier.fillMaxSize())
                    // Never while a cut holds the screen: it would cover the X and checkmark (v1.3 review, finding 4).
                    if (vm.showHint && !vm.locked) {
                        Surface(
                            color = MaterialTheme.colorScheme.inverseSurface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).testTag(JoinTags.HINT),
                        ) {
                            Text(JoinWords.MOVE_HINT, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (vm.handlesDropped > 0 && !vm.locked) {
                        // R1: a handle with no room is not drawn and not active; say how to reach it.
                        Surface(
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp).testTag(JoinTags.ZOOM_HINT),
                        ) {
                            Text(JoinWords.ZOOM_HINT, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
                val capped = vm.layoutOf(doc)
                if (capped.capped) {
                    Text(
                        Formats.capNotice(capped.natural, capped.canvas, CapSubject.JOIN),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag(JoinTags.CAP_NOTICE),
                    )
                }
            }
        },
        controls = { placement ->
            val panel = vm.panel
            when {
                panel != null -> EmptySpaceControls(vm, panel)
                else -> {
                    if (vm.swapMode) SwapBar(vm) else if (vm.selectedIndex != null) CellBar(vm, onReplace = {
                        vm.pendingReplace = vm.selectedId
                        replaceLauncher.launch()
                    })
                    MainControls(vm, doc, placement, onAdd = add)
                }
            }
        },
    )
}

@Composable
private fun TopBar(
    count: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    canReset: Boolean,
    canPreview: Boolean,
    canNext: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    canHome: Boolean,
    onHome: () -> Unit,
    onPreview: () -> Unit,
    onNext: () -> Unit,
) {
    // PL-1 (v1.3 review, finding 6): measured. At 320 dp six 48 dp icon buttons left Next 24 dp; below the width where the
    // labelled Next fits beside them, Next becomes compact and the icon buttons share the rest ([TopBarFit]).
    BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp)) {
    val measurer = rememberTextMeasurer()
    val nextStyle = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val labelDp = remember(nextStyle, measurer, density) {
        with(density) { measurer.measure("Next", nextStyle, maxLines = 1, softWrap = false).size.width.toDp().value }
    }
    val fit = TopBarFit.of(maxWidth.value, labelDp)
    val slot = fit.slotDp.dp
    val slotted: @Composable (@Composable () -> Unit) -> Unit = { button ->
        if (fit.mode == TopBarFit.Mode.FULL) button() else {
            Box(Modifier.width(slot), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides slot) { button() }
            }
        }
    }
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        // v1.3.1 (operator, 2026-12-19): Back, Undo, Redo, Reset and Home together on the left, as in the editor's bar;
        // the title takes the gap, then Preview and Next on the right.
        slotted { IconButton(onClick = onBack, modifier = Modifier.testTag(JoinTags.BACK)) { Icon(painterResource(BenchIcons.Back), "Back") } }
        slotted { IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag(JoinTags.UNDO)) { Icon(painterResource(BenchIcons.Undo), "Undo") } }
        slotted { IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag(JoinTags.REDO)) { Icon(painterResource(BenchIcons.Redo), "Redo") } }
        slotted { IconButton(onClick = onReset, enabled = canReset, modifier = Modifier.testTag(JoinTags.RESET_ALL)) { Icon(painterResource(BenchIcons.ResetAll), "Reset") } }
        // ED-13 (v1.3): Home right of Reset.
        slotted {
            IconButton(onClick = onHome, enabled = canHome, modifier = Modifier.testTag(JoinTags.HOME)) {
                Icon(painterResource(BenchIcons.Home), stringResource(UiR.string.pb_home))
            }
        }
        // v1.2: "4 pictures" (was "Join 4 pictures", cut to "Join 4 pictur..." beside six buttons on a phone in portrait).
        // v1.3: with Home there are eight items and it read "2 pict...": the title shows only when it fits whole, else the
        // slot stays empty. TalkBack hears "Join N pictures" either way.
        val title = "$count pictures"
        val style = MaterialTheme.typography.titleMedium
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(
            Modifier.weight(1f).padding(start = 8.dp).clearAndSetSemantics { contentDescription = "Join $count pictures" },
            contentAlignment = Alignment.CenterStart,
        ) {
            val need = remember(title, style, measurer) { measurer.measure(title, style, maxLines = 1, softWrap = false).size.width }
            if (need <= constraints.maxWidth) Text(title, style = style, maxLines = 1, softWrap = false, modifier = Modifier.testTag(JoinTags.TITLE))
        }
        // ED-10: Preview beside Next (look at the result, then go on with it).
        slotted {
            IconButton(onClick = onPreview, enabled = canPreview, modifier = Modifier.testTag(JoinTags.PREVIEW)) {
                Icon(painterResource(BenchIcons.Preview), stringResource(UiR.string.pb_preview))
            }
        }
        when (fit.mode) {
            TopBarFit.Mode.FULL -> TextButton(onClick = onNext, enabled = canNext, modifier = Modifier.testTag(JoinTags.NEXT)) { Text("Next") }
            TopBarFit.Mode.COMPACT -> TextButton(
                onClick = onNext,
                enabled = canNext,
                contentPadding = PaddingValues(horizontal = TopBarFit.COMPACT_PAD_DP.dp),
                modifier = Modifier.width(fit.nextDp.dp).testTag(JoinTags.NEXT),
            ) { Text("Next", maxLines = 1, softWrap = false) }
            // The Back arrow turned to point forward, labelled for TalkBack.
            TopBarFit.Mode.ICON -> IconButton(onClick = onNext, enabled = canNext, modifier = Modifier.width(fit.nextDp.dp).testTag(JoinTags.NEXT)) {
                Icon(painterResource(BenchIcons.Back), "Next", Modifier.graphicsLayer { scaleX = -1f })
            }
        }
    }
    }
}

@Composable
private fun LabelledIcon(icon: Int, label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier
            .width(72.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val c = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        Icon(painterResource(icon), null, tint = c)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c, maxLines = 1)
    }
}

@Composable
private fun CellBar(vm: JoinViewModel, onReplace: () -> Unit) {
    val doc = vm.committed
    val fill = doc.mode == GridMode.FILL && JoinReducer.hasModes(doc.grid)
    // JN-9: every cell action is off while a cut is pending.
    val on = !vm.locked
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            LabelledIcon(BenchIcons.Replace, "Replace", JoinTags.REPLACE, enabled = on, onClick = onReplace)
            LabelledIcon(BenchIcons.Remove, "Remove", JoinTags.REMOVE, enabled = on && JoinReducer.canRemove(doc), onClick = vm::removeSelected)
            LabelledIcon(BenchIcons.Swap, "Swap", JoinTags.SWAP, enabled = on, onClick = vm::startSwap)
            LabelledIcon(BenchIcons.Reset, "Reset crop", JoinTags.RESET, enabled = on, onClick = vm::resetSelectedCrop)
            LabelledIcon(BenchIcons.Check, "Done", JoinTags.DESELECT, enabled = on) { vm.select(null) }
        }
        val note = when {
            !JoinReducer.canRemove(doc) -> "A join needs at least two pictures."
            fill -> "Drag to position. Drag the handles to crop. Press and hold to move."
            else -> "Drag the handles to crop. Press and hold a picture to move it."
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun SwapBar(vm: JoinViewModel) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(BenchIcons.Swap), null)
        Text("Tap the picture to swap with", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = vm::cancelSwap, modifier = Modifier.testTag(JoinTags.SWAP_CANCEL)) { Text("Cancel") }
    }
}

/** A small diagram of a grid, drawn in code (plan §5 M3). */
@Composable
private fun LayoutDiagram(grid: JoinGrid, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val box = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val name = JoinReducer.layoutName(grid)
    Box(
        Modifier
            .size(56.dp, 48.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .border(if (selected) 2.dp else 1.dp, ring, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name + if (selected) ", selected" else "" }
            .testTag(JoinTags.layout(grid)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(40.dp, 30.dp)) {
            val g = 2.dp.toPx()
            val w = (size.width - g * (grid.cols - 1)) / grid.cols
            val h = (size.height - g * (grid.rows - 1)) / grid.rows
            for (r in 0 until grid.rows) for (c in 0 until grid.cols) {
                drawRect(box, Offset(c * (w + g), r * (h + g)), Size(w, h), style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** Material's disabled content alpha, for the controls drawn here without an enabled state of their own. */
private const val DISABLED_ALPHA: Float = 0.38f

/** "1.2% (96 px)": the gap as a share of the join's short side, one decimal, with the output px. */
internal fun gapText(gap: Int, shortSide: Int): String {
    val pct = if (shortSide > 0) BigDecimal(gap * 100.0 / shortSide).setScale(1, RoundingMode.HALF_UP).toPlainString() else "0.0"
    return "$pct% ($gap px)"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.MainControls(vm: JoinViewModel, doc: JoinDoc, placement: ToolPlacement, onAdd: () -> Unit) {
    val committed = vm.committed
    val pad = Modifier.padding(horizontal = 16.dp)
    // JN-9: every control that changes the join is off while a cut is pending (the view model refuses them too).
    val on = !vm.locked
    // Add and Trim first (T11): with a cell selected its actions sit above, and these stayed out of sight below the fold.
    Row(pad.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = onAdd, enabled = on && JoinReducer.canAdd(committed), modifier = Modifier.testTag(JoinTags.ADD)) {
            Icon(painterResource(BenchIcons.Add), null)
            Text("Add", Modifier.padding(start = 6.dp))
        }
        OutlinedButton(onClick = vm::openPanel, enabled = on, modifier = Modifier.testTag(JoinTags.TRIM)) {
            Icon(painterResource(BenchIcons.Trim), null)
            Text("Trim empty space", Modifier.padding(start = 6.dp))
        }
    }
    if (vm.selectedIndex == null && !vm.swapMode) {
        Text(
            // While a cut waits the line says what to do now (stranger pass 3, S1); same place and height.
            if (vm.locked) JoinWords.CUT_HINT else JoinWords.MAIN_HINT,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = pad.padding(bottom = 4.dp).testTag(JoinTags.MAIN_HINT),
        )
    }
    JoinReducer.addLimitNote(committed)?.let { note ->
        Text(
            note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = pad.padding(bottom = 4.dp).testTag(JoinTags.ADD_NOTE),
        )
    }
    FlowRow(pad.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (g in layoutsFor(committed.cells.size)) LayoutDiagram(g, g == committed.grid, on) { vm.setLayout(g) }
    }
    if (JoinReducer.hasModes(committed.grid)) {
        Row(pad.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((m, label) in listOf(GridMode.FILL to "Fill", GridMode.FIT to "Fit", GridMode.TIGHT to "Tight")) {
                FilterChip(selected = committed.mode == m, onClick = { vm.setMode(m) }, enabled = on, label = { Text(label) }, modifier = Modifier.testTag(JoinTags.mode(m)))
            }
        }
    }
    // Gap: output px, shown as a share of the join's short side (plan §10).
    val maxGap = remember(committed.cells, committed.grid, committed.mode) { JoinReducer.maxGap(committed) }
    val shownLayout = vm.layoutOf(doc)
    val short = min(shownLayout.canvas.width, shownLayout.canvas.height)
    // 1.4.3: the value on the title's line, one line always (in a 96 dp box beside the slider it wrapped from 10 px), and a
    // -1 px and a +1 px either side of the slider for fine steps, as straighten's -0.1 and +0.1 are.
    Row(pad.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Gap", style = MaterialTheme.typography.bodyMedium)
        Text(
            gapText(doc.gap, short),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = 12.dp).testTag(JoinTags.GAP_LABEL),
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GapNudge(vm, "-1 px", "Gap 1 px smaller", JoinTags.GAP_MINUS, -1, maxGap, enabled = on && doc.gap > 0)
        Slider(
            value = doc.gap.coerceAtMost(maxGap).toFloat(),
            onValueChange = { vm.previewGap(it.roundToInt().coerceIn(0, maxGap)) },
            onValueChangeFinished = vm::commitProposal,
            valueRange = 0f..maxGap.toFloat(),
            enabled = on,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag(JoinTags.GAP),
        )
        GapNudge(vm, "+1 px", "Gap 1 px larger", JoinTags.GAP_PLUS, 1, maxGap, enabled = on && doc.gap < maxGap)
    }
    Row(pad.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Border", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = committed.border, onCheckedChange = vm::setBorder, enabled = on && committed.gap > 0, modifier = Modifier.testTag(JoinTags.BORDER))
    }
    Text("Background", style = MaterialTheme.typography.bodyMedium, modifier = pad.padding(top = 4.dp))
    // Off while a cut is pending (T13's enabled, 39d60e3); the view model refuses the pick then too.
    ColourRow(BackgroundPalette, committed.background, vm::setBackground, modifier = pad.fillMaxWidth(), enabled = on, tagPrefix = JoinTags.BACKGROUND)
    Spacer(Modifier.height(8.dp))
    if (placement == ToolPlacement.BESIDE) Spacer(Modifier.height(8.dp))
}

/**
 * A fine step of the gap (1.4.3): [step] output px on press, then again every 80 ms after 400 ms while held (straighten's
 * nudges' timing), shown as it goes and committed once on release, one undo step a press or hold. Held to 0 or [maxGap] it
 * stops there. Off while [enabled] is false (a cut pending, or at that end already).
 */
@Composable
private fun GapNudge(vm: JoinViewModel, text: String, description: String, tag: String, step: Int, maxGap: Int, enabled: Boolean) {
    val on by rememberUpdatedState(enabled)
    val max by rememberUpdatedState(maxGap)
    val once = { vm.previewGap((vm.shown.gap + step).coerceIn(0, max)) }
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .size(width = 56.dp, height = 40.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .testTag(tag)
            .semantics {
                role = Role.Button
                contentDescription = description
                if (!enabled) disabled()
                onClick { if (on) { once(); vm.commitProposal() }; on }
            }
            .pointerInput(step) {
                detectTapGestures(onPress = {
                    if (!on) return@detectTapGestures
                    once()
                    coroutineScope {
                        val repeat = launch {
                            delay(400)
                            while (true) {
                                once()
                                delay(80)
                            }
                        }
                        tryAwaitRelease()
                        repeat.cancel()
                    }
                    vm.commitProposal()
                })
            },
    ) {
        Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun EmptySpaceControls(vm: JoinViewModel, panel: EmptyPanel) {
    val pad = Modifier.padding(horizontal = 16.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Trim empty space", style = MaterialTheme.typography.titleSmall, modifier = pad)
        Text(panel.progress ?: panel.summary, style = MaterialTheme.typography.bodyMedium, modifier = pad.padding(top = 4.dp).testTag(JoinTags.TRIM_SUMMARY))
        Text(
            EmptySpaceFinder.SCOPE_NOTE,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = pad.padding(top = 2.dp),
        )
        Row(pad.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Sensitivity ${panel.tolerance}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(112.dp))
            Slider(
                value = panel.tolerance.toFloat(),
                onValueChange = { vm.setTolerance(it.roundToInt().coerceIn(0, 64)) },
                valueRange = 0f..64f,
                enabled = panel.progress == null,
                modifier = Modifier.weight(1f).testTag(JoinTags.TRIM_TOLERANCE),
            )
        }
        Text(
            EmptySpaceFinder.seamHint(panel.seam != null),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = pad,
        )
        val busy = panel.loading || panel.progress != null
        Row(pad.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { vm.applyBands(null) }, enabled = !busy && panel.bands.isNotEmpty(), modifier = Modifier.testTag(JoinTags.TRIM_ALL)) {
                Text("Apply to all")
            }
            OutlinedButton(onClick = { vm.applyBands(panel.seam) }, enabled = !busy && panel.seam != null, modifier = Modifier.testTag(JoinTags.TRIM_SEAM)) {
                Text("This join")
            }
            TextButton(onClick = vm::closePanel, modifier = Modifier.testTag(JoinTags.TRIM_CANCEL)) { Text("Cancel") }
        }
    }
}

