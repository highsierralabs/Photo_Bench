package com.highsierralabs.photobench.feature.clean

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.highsierralabs.photobench.ui.common.R as CommonR
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.Formats
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.toolPlacement
import kotlin.math.max

/** Test tags of the clean screen (for this module's device tests and T10's end-to-end tests). */
object CleanTags {
    const val CLOSE: String = "pb.clean.close"
    const val HDR_NOTICE: String = "pb.clean.hdr"
    const val NAME_NOTICE: String = "pb.clean.name"
    const val LIST: String = "pb.clean.list"
    const val BAR: String = "pb.clean.bar"
    const val CLEAN: String = "pb.clean.clean"
    const val STOP: String = "pb.clean.stop"
    const val SHARE: String = "pb.clean.share"
    const val DONE: String = "pb.clean.done"

    fun item(i: Int): String = "pb.clean.item.$i"

    /** (v1.3.2) The X on the note tagged [notice] ([HDR_NOTICE] or [NAME_NOTICE]). */
    fun dismiss(notice: String): String = "$notice.dismiss"
    fun report(i: Int): String = "pb.clean.item.$i.report"
    fun state(i: Int): String = "pb.clean.item.$i.state"
    fun jpegCopy(i: Int): String = "pb.clean.item.$i.jpeg"

    /** (v1.3.3) Card [i]'s "Clean this picture" box, shown when more than one picture is open. */
    fun include(i: Int): String = "pb.clean.item.$i.include"
    fun details(i: Int): String = "pb.clean.item.$i.details"

    /** (v1.1, OUT-8) The (i) beside card [i]'s name, which opens the metadata viewer. */
    fun info(i: Int): String = "pb.clean.item.$i.info"

    /** (v1.1, OUT-8) The metadata viewer: the page, its Back button, its list, its notes, a group's heading, the blocks. */
    const val VIEWER: String = "pb.clean.viewer"
    const val VIEWER_BACK: String = "pb.clean.viewer.back"
    const val VIEWER_LIST: String = "pb.clean.viewer.list"
    const val VIEWER_NOTES: String = "pb.clean.viewer.notes"
    const val VIEWER_BLOCKS: String = "pb.clean.viewer.blocks"

    fun viewerGroup(name: String): String = "pb.clean.viewer.group.$name"
}

/**
 * The "Remove metadata" flow (OUT-5): what each picture carries, Clean, the copies, Share. [onDone] on Done, the close
 * button or back (a running clean is stopped first); T10 then deletes the flow's session folder.
 */
@Composable
fun CleanScreen(viewModel: CleanViewModel, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val previews by viewModel.previews.collectAsStateWithLifecycle()
    val viewer by viewModel.viewer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    BackHandler { viewModel.leave(onDone) }
    val onShare = { viewModel.shareIntentOrNull()?.let { context.startActivity(it) }; Unit }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val placement = toolPlacement(maxWidth.value, maxHeight.value)
            // The list stays composed under an open viewer (its scroll kept), hidden from accessibility and tests.
            val under = if (viewer != null) Modifier.clearAndSetSemantics {} else Modifier
            Column(Modifier.fillMaxSize().then(under)) {
                TopRow(state.items.size, onClose = { viewModel.leave(onDone) })
                HorizontalDivider()
                if (placement == ToolPlacement.BESIDE) {
                    Row(Modifier.fillMaxSize()) {
                        ItemList(state, previews, viewModel, Modifier.weight(1f).fillMaxHeight())
                        VerticalDivider()
                        Column(
                            Modifier.width(280.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp).testTag(CleanTags.BAR),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Bar(state, viewModel, onShare, onDone, placement == ToolPlacement.BESIDE)
                        }
                    }
                } else {
                    ItemList(state, previews, viewModel, Modifier.weight(1f).fillMaxWidth())
                    HorizontalDivider()
                    Column(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 16.dp, vertical = 8.dp).testTag(CleanTags.BAR),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Bar(state, viewModel, onShare, onDone, placement == ToolPlacement.BESIDE)
                    }
                }
            }
            viewer?.let { v -> MetadataViewer(v, onClose = viewModel::closeViewer) }
        }
    }
}

@Composable
private fun TopRow(count: Int, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.testTag(CleanTags.CLOSE)) {
            Icon(painterResource(BenchIcons.Close), contentDescription = stringResource(CommonR.string.pb_close))
        }
        Text(MetaWording.TITLE, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp))
        Text(
            MetaWording.count(count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun ItemList(state: CleanUiState, previews: Map<Int, Preview>, viewModel: CleanViewModel, modifier: Modifier) {
    val listState = rememberLazyListState()
    // The notice arrives once a picture with a gain map has been read: keep it in view if the list is still at its top.
    // The same for the file-name notice (C-3).
    // v1.3.2: a note the user dismissed is not shown again (CleanNotice, NoticeStore).
    val dismissed by viewModel.dismissedNotices.collectAsStateWithLifecycle()
    val hdrNotice = state.anyGainMap && CleanNotice.ULTRA_HDR !in dismissed
    val nameNotice = state.nameNotice.takeIf { CleanNotice.FILE_NAME !in dismissed }
    LaunchedEffect(hdrNotice, nameNotice) {
        if ((hdrNotice || nameNotice != null) && listState.firstVisibleItemIndex <= 2) listState.scrollToItem(0)
    }
    LazyColumn(
        modifier.testTag(CleanTags.LIST),
        state = listState,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hdrNotice) {
            item(key = "hdr") { Notice(MetaWording.ULTRA_HDR, CleanTags.HDR_NOTICE) { viewModel.dismissNotice(CleanNotice.ULTRA_HDR) } }
        }
        if (nameNotice != null) {
            item(key = "name") { Notice(nameNotice, CleanTags.NAME_NOTICE) { viewModel.dismissNotice(CleanNotice.FILE_NAME) } }
        }
        items(state.items, key = { it.index }) { item ->
            ItemCard(
                item, previews[item.index], enabled = !state.running, onJpegCopy = { viewModel.setJpegCopy(item.index, it) },
                onInfo = if (viewModel.viewerAvailable && item.showsInfo) ({ viewModel.openViewer(item.index) }) else null,
                onInclude = if (state.choosing && item.choosable) ({ on: Boolean -> viewModel.setIncluded(item.index, on) }) else null,
            )
        }
    }
}

/** One note of the notice area at the top of the list, with an X that dismisses it for good (v1.3.2). */
@Composable
private fun Notice(text: String, tag: String, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(BenchIcons.Info), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(start = 12.dp).weight(1f),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.testTag(CleanTags.dismiss(tag))) {
                Icon(painterResource(BenchIcons.Close), contentDescription = MetaWording.DISMISS_NOTE, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@Composable
private fun ItemCard(
    item: CleanItem,
    preview: Preview?,
    enabled: Boolean,
    onJpegCopy: (Boolean) -> Unit,
    onInfo: (() -> Unit)?,
    onInclude: ((Boolean) -> Unit)?,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag(CleanTags.item(item.index)),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = if (onInfo != null) 0.dp else 12.dp)) {
            Thumbnail(preview, item.info?.kind)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // OUT-8: the (i) beside the name opens every value the app can read in this picture (48 dp target).
                    if (onInfo != null) {
                        IconButton(onClick = onInfo, modifier = Modifier.testTag(CleanTags.info(item.index))) {
                            Icon(painterResource(BenchIcons.Info), contentDescription = ViewerWording.infoDescription(item.name))
                        }
                    }
                }
                Spacer(Modifier.height(if (onInfo != null) 0.dp else 4.dp))
                // After a clean the card shows one short line; the report and the full result are behind Details (C-4).
                var details by rememberSaveable(item.index) { mutableStateOf(false) }
                val saved = item.run is RunState.Saved
                if (!saved || details) ReportLines(item, enabled, onJpegCopy, onInclude)
                RunLine(item, details, onDetails = { details = !details })
            }
        }
    }
}

@Composable
private fun Thumbnail(preview: Preview?, kind: ItemKind?) {
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (preview != null) {
            Canvas(Modifier.fillMaxSize()) {
                val s = preview.sourceSize
                if (s.width > 0 && s.height > 0) {
                    val k = max(size.width / s.width, size.height / s.height).toDouble()
                    val tx = (size.width - s.width * k) / 2.0
                    val ty = (size.height - s.height * k) / 2.0
                    clipRect {
                        drawIntoCanvas { c -> preview.draw(c.nativeCanvas, Affine.scale(k) then Affine.translate(tx, ty)) }
                    }
                }
            }
        } else if (kind == null) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else if (kind != ItemKind.LOSSLESS && kind != ItemKind.HEIC) {
            Icon(painterResource(BenchIcons.Info), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ColumnScope.ReportLines(item: CleanItem, enabled: Boolean, onJpegCopy: (Boolean) -> Unit, onInclude: ((Boolean) -> Unit)?) {
    val info = item.info
    val body = MaterialTheme.typography.bodyMedium
    val lines: List<String> = when (info?.kind) {
        null -> listOf(MetaWording.READING)
        ItemKind.LOSSLESS -> listOf(MetaWording.carries(info.report!!, item.detail))
        ItemKind.HEIC -> MetaWording.heic(info.report!!, info.ref, item.detail)
        ItemKind.UNSUPPORTED -> listOf(MetaWording.UNSUPPORTED)
        ItemKind.HEIC_UNDECODABLE -> listOf(MetaWording.HEIC_UNDECODABLE)
        ItemKind.UNREADABLE -> listOf(MetaWording.UNREADABLE)
        ItemKind.NOT_LOSSLESS -> listOf(MetaWording.NOT_LOSSLESS)
    }
    // A picture the user left out (v1.3.3) reads like a skipped one.
    val skipped = info != null && ((info.kind != ItemKind.LOSSLESS && info.kind != ItemKind.HEIC) || (onInclude != null && !item.included))
    Text(
        lines.joinToString("\n"),
        style = body,
        color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag(CleanTags.report(item.index)),
    )
    if (onInclude != null) {
        Row(
            Modifier
                .toggleable(value = item.included, enabled = enabled, role = Role.Checkbox, onValueChange = onInclude)
                .padding(vertical = 2.dp)
                .testTag(CleanTags.include(item.index)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = item.included, onCheckedChange = null, enabled = enabled)
            Text(MetaWording.INCLUDE_CHECKBOX, style = body, modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (info?.kind == ItemKind.HEIC) {
        val canToggle = enabled && item.run !is RunState.Saved
        Row(
            Modifier
                .toggleable(value = item.jpegCopy, enabled = canToggle, role = Role.Checkbox, onValueChange = onJpegCopy)
                .padding(vertical = 2.dp)
                .testTag(CleanTags.jpegCopy(item.index)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = item.jpegCopy, onCheckedChange = null, enabled = canToggle)
            Text(MetaWording.HEIC_CHECKBOX, style = body, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun RunLine(item: CleanItem, details: Boolean, onDetails: () -> Unit) {
    val body = MaterialTheme.typography.bodyMedium
    val tag = Modifier.semantics(mergeDescendants = true) {}.testTag(CleanTags.state(item.index))
    when (val run = item.run) {
        RunState.Idle -> Unit
        RunState.Waiting -> Text(MetaWording.WAITING, style = body, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = tag.padding(top = 4.dp))
        is RunState.Cleaning -> Column(tag.padding(top = 4.dp)) {
            Text(MetaWording.CLEANING, style = body)
            LinearProgressIndicator(progress = { run.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        is RunState.Saved -> Column(Modifier.padding(top = 6.dp)) {
            val c = run.copy
            val reported = item.info?.report?.kinds.orEmpty()
            Row(tag) {
                Icon(painterResource(BenchIcons.Check), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Column(Modifier.padding(start = 8.dp)) {
                    if (!details) {
                        Text(MetaWording.savedSummary(c, reported, Formats::bytes), style = body, color = MaterialTheme.colorScheme.onSurface)
                    } else {
                        Text(MetaWording.saved(c.name, c.bytesOut, c.bytesIn, Formats::bytes), style = body, color = MaterialTheme.colorScheme.onSurface)
                        val what = if (c.jpegCopy) MetaWording.JPEG_COPY_CLEAN else MetaWording.afterClean(reported, c.removed, c.orientationKept, item.detail)
                        if (what != null) Text(what, style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TextButton(onClick = onDetails, modifier = Modifier.testTag(CleanTags.details(item.index))) {
                Text(if (details) MetaWording.HIDE_DETAILS else MetaWording.SHOW_DETAILS)
            }
        }
        is RunState.Failed -> Text(MetaWording.notSaved(run.reason), style = body, color = MaterialTheme.colorScheme.error, modifier = tag.padding(top = 4.dp))
    }
}

@Composable
private fun Bar(state: CleanUiState, viewModel: CleanViewModel, onShare: () -> Unit, onDone: () -> Unit, beside: Boolean) {
    val full = Modifier.fillMaxWidth()
    if (state.running) {
        val status = if (state.stopping) MetaWording.STOPPING else MetaWording.running(max(1, state.runPosition), state.runTotal)
        @Composable
        fun stop(m: Modifier) = OutlinedButton(onClick = { viewModel.stop() }, enabled = !state.stopping, modifier = m.testTag(CleanTags.STOP)) {
            Icon(painterResource(BenchIcons.Close), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(MetaWording.STOP, modifier = Modifier.padding(start = 8.dp))
        }
        if (beside) {
            Text(status, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
            stop(full)
        } else {
            Row(full, verticalAlignment = Alignment.CenterVertically) {
                Text(status, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                stop(Modifier)
            }
        }
        return
    }
    val toClean = state.toClean.size
    val copies = state.copies.size
    if (toClean > 0 || copies == 0) {
        val label = when {
            state.reading -> "Reading ${state.items.count { it.info != null } + 1} of ${state.items.size}"
            toClean == 0 -> "Nothing to clean"
            else -> MetaWording.cleanButton(toClean)
        }
        Button(onClick = { viewModel.clean() }, enabled = toClean > 0 && !state.reading, modifier = full.testTag(CleanTags.CLEAN)) {
            Icon(painterResource(BenchIcons.Clean), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(label, modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (copies > 0) {
        @Composable
        fun share(m: Modifier) = FilledTonalButton(onClick = onShare, modifier = m.testTag(CleanTags.SHARE)) {
            Icon(painterResource(BenchIcons.Share), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(MetaWording.shareButton(copies), modifier = Modifier.padding(start = 8.dp))
        }

        @Composable
        fun done(m: Modifier) = OutlinedButton(onClick = { viewModel.leave(onDone) }, modifier = m.testTag(CleanTags.DONE)) {
            Icon(painterResource(BenchIcons.Check), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(CommonR.string.pb_done), modifier = Modifier.padding(start = 8.dp))
        }
        if (beside) {
            share(full)
            done(full)
        } else {
            Row(full, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                share(Modifier.weight(1f))
                done(Modifier)
            }
        }
    }
}
