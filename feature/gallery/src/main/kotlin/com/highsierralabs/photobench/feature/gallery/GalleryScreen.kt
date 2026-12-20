package com.highsierralabs.photobench.feature.gallery

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.min
import com.highsierralabs.photobench.ui.common.R as CommonR

/** Test tags of the gallery, for this module's tests and T10's. */
object GalleryTags {
    const val ROOT = "pb.gallery.root"
    const val CHOOSE = "pb.gallery.choose"
    const val CHANGE_FOLDER = "pb.gallery.changeFolder"
    const val GRID = "pb.gallery.grid"
    fun tile(displayName: String): String = "pb.gallery.tile.$displayName"
    fun folder(displayName: String): String = "pb.gallery.folder.$displayName"
    const val VIEWER = "pb.gallery.viewer"
    const val EDIT = "pb.gallery.edit"
    const val CLEAN = "pb.gallery.clean"
    const val JOIN = "pb.gallery.join"
    const val SELECTION_CANCEL = "pb.gallery.selectionCancel"

    /** The first-run explanation, and its line saying why the folder must be chosen again. */
    const val EXPLAIN = "pb.gallery.explain"
    const val REASON = "pb.gallery.reason"

    /** The top bar's Back, title (the open folder's name) and subtitle (count or path). */
    const val BACK = "pb.gallery.back"
    const val TITLE = "pb.gallery.title"
    const val SUBTITLE = "pb.gallery.subtitle"

    /** The progress line of a first read (GL-7) and the empty folder's text. */
    const val PROGRESS = "pb.gallery.progress"
    const val EMPTY = "pb.gallery.empty"

    /** The selection's count, its line when more than nine are selected, and its hint with one. */
    const val SELECTION_COUNT = "pb.gallery.selectionCount"
    const val JOIN_LIMIT = "pb.gallery.joinLimit"
    const val JOIN_HINT = "pb.gallery.joinHint"

    /** A selected tile's number badge (its text is the number). */
    fun number(displayName: String): String = "pb.gallery.number.$displayName"

    /** The viewer's Back, the name in its top bar, and a page by the picture's name. */
    const val VIEWER_BACK = "pb.gallery.viewerBack"
    const val VIEWER_TITLE = "pb.gallery.viewerTitle"
    fun page(displayName: String): String = "pb.gallery.page.$displayName"
}

/**
 * The gallery (T14, GL-2 to GL-8). [onBack] is called only when Back is pressed at the gallery's root; the viewer, a
 * subfolder and a selection handle Back themselves. [onEdit] is the viewer's Edit, [onJoin] the selection's Join (2 to 9
 * URIs in the order picked), [onClean] the viewer's or the selection's Remove metadata. The URIs are tree-document URIs the
 * app opens with the gallery's persisted read grant.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onBack: () -> Unit,
    onEdit: (Uri) -> Unit,
    onJoin: (List<Uri>) -> Unit,
    onClean: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { picked ->
        viewModel.onFolderPicked(picked?.toString())
    }
    val pick = { launcher.launch(viewModel.pickerStart?.let(Uri::parse)) }
    val back = { if (!viewModel.back()) onBack() }
    BackHandler { back() }
    // Every return to the screen (ON_RESUME, so also a return from a dialog or another app in front): the grant is checked
    // and the open folder read again quietly (stranger's pass A).
    LifecycleResumeEffect(viewModel) {
        viewModel.recheck()
        onPauseOrDispose { }
    }

    Surface(
        modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag(GalleryTags.ROOT),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize()) {
            val frame = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            // The grid stays composed under an open viewer (its scroll kept), hidden from accessibility and tests.
            val under = if (state.viewer != null) Modifier.clearAndSetSemantics {} else Modifier
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(frame).then(under)) {
                // A wide, short window (a phone in landscape): the selection's buttons go in the top bar, not under the grid.
                val wide = maxWidth > maxHeight && maxWidth >= 600.dp
                Column(Modifier.fillMaxSize()) {
                    when (state.mode) {
                        GalleryMode.CHECKING -> PlainTopBar(stringResource(R.string.pb_gallery_title), null, back)
                        GalleryMode.NEEDS_FOLDER -> {
                            PlainTopBar(stringResource(R.string.pb_gallery_title), null, back)
                            HorizontalDivider()
                            Explanation(state, pick, Modifier.weight(1f))
                        }
                        GalleryMode.BROWSING -> Browsing(state, viewModel, pick, back, onJoin, onClean, wide, Modifier.weight(1f))
                    }
                }
            }
            val listing = state.listing
            val open = state.viewer
            if (open != null && listing != null && listing.picture(open) != null) {
                PhotoBenchTheme(darkTheme = true) {
                    Viewer(listing.pictures, open, viewModel, onEdit, onClean)
                }
            }
        }
    }
}

@Composable
private fun PlainTopBar(title: String, subtitle: String?, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag(GalleryTags.BACK)) {
            Icon(painterResource(BenchIcons.Back), contentDescription = stringResource(CommonR.string.pb_back))
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(GalleryTags.TITLE))
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(GalleryTags.SUBTITLE),
                )
            }
        }
        actions()
    }
}

@Composable
private fun Explanation(state: GalleryUiState, pick: () -> Unit, modifier: Modifier) {
    Box(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp).testTag(GalleryTags.EXPLAIN),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(painterResource(BenchIcons.Gallery), contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.pb_gallery_explain_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            val reason = when (state.reason) {
                NeedReason.FIRST -> null
                NeedReason.GRANT_GONE -> state.lostName?.let { stringResource(R.string.pb_gallery_reason_grant, it) }
                    ?: stringResource(R.string.pb_gallery_reason_grant_unnamed)
                NeedReason.FOLDER_GONE -> state.lostName?.let { stringResource(R.string.pb_gallery_reason_folder, it) }
                    ?: stringResource(R.string.pb_gallery_reason_folder_unnamed)
                NeedReason.REFUSED -> stringResource(R.string.pb_gallery_reason_refused)
            }
            if (reason != null) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(
                        reason,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp).testTag(GalleryTags.REASON),
                    )
                }
            }
            Text(stringResource(R.string.pb_gallery_explain_body), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.pb_gallery_explain_private), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = pick, modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.CHOOSE)) {
                Icon(painterResource(BenchIcons.Folder), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.pb_gallery_choose))
            }
        }
    }
}

@Composable
private fun Browsing(
    state: GalleryUiState,
    viewModel: GalleryViewModel,
    pick: () -> Unit,
    back: () -> Unit,
    onJoin: (List<Uri>) -> Unit,
    onClean: (List<Uri>) -> Unit,
    wide: Boolean,
    modifier: Modifier,
) {
    val selection = state.selection
    if (selection.active) {
        SelectionTopBar(
            selection,
            onCancel = viewModel::cancelSelection,
            trailing = if (wide) ({ SelectionButtons(selection, viewModel, onJoin, onClean) }) else null,
        )
    } else {
        // Stranger's pass B: the count of pictures, and of folders when there are any, in a subfolder as at the top; a
        // subfolder also shows its path.
        val listing = state.listing
        val counts = listing?.let { l ->
            val pictures = pluralStringResource(R.plurals.pb_gallery_count, l.pictures.size, l.pictures.size)
            if (l.folders.isEmpty()) pictures else pictures + " · " + pluralStringResource(R.plurals.pb_gallery_folders, l.folders.size, l.folders.size)
        }
        val path = if (state.path.atRoot) null else (listOf(state.rootName) + state.path.crumbs.map { it.name }).joinToString(" / ")
        val subtitle = listOfNotNull(path, counts).joinToString(" · ").ifEmpty { null }
        PlainTopBar(state.folderName, subtitle, back) {
            TextButton(onClick = pick, modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.CHANGE_FOLDER)) {
                Icon(painterResource(BenchIcons.Folder), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.pb_gallery_change_folder))
            }
        }
    }
    HorizontalDivider()
    if (state.reading) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(GalleryTags.PROGRESS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.pb_gallery_reading), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 12.dp))
            LinearProgressIndicator(Modifier.weight(1f))
        }
    }
    Box(modifier.fillMaxWidth()) {
        val listing = state.listing
        when {
            listing == null -> Unit
            listing.isEmpty -> Column(
                Modifier.align(Alignment.Center).padding(24.dp).testTag(GalleryTags.EMPTY),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.pb_gallery_empty), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pb_gallery_empty_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            else -> key(state.tree, state.path) { Grid(listing, selection, viewModel) }
        }
    }
    if (selection.active && !wide) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        SelectionButtons(selection, viewModel, onJoin, onClean)
                    }
                    SelectionNote(selection)
                }
            }
        }
    }
}

@Composable
private fun SelectionTopBar(selection: Selection, onCancel: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val count = selection.size
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCancel, modifier = Modifier.testTag(GalleryTags.SELECTION_CANCEL)) {
            Icon(painterResource(BenchIcons.Close), contentDescription = stringResource(R.string.pb_gallery_cancel_selection))
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                pluralStringResource(R.plurals.pb_gallery_selected, count, count),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.testTag(GalleryTags.SELECTION_COUNT),
            )
            if (trailing != null) SelectionNote(selection)
        }
        if (trailing != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable
private fun SelectionButtons(selection: Selection, viewModel: GalleryViewModel, onJoin: (List<Uri>) -> Unit, onClean: (List<Uri>) -> Unit) {
    Button(
        onClick = { viewModel.selectedUris().takeIf { it.size in GalleryRules.JOIN_MIN..GalleryRules.JOIN_MAX }?.let { u -> onJoin(u.map(Uri::parse)) } },
        enabled = selection.canJoin,
        modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.JOIN),
    ) {
        Icon(painterResource(BenchIcons.LayoutGrid), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.pb_gallery_join))
    }
    FilledTonalButton(
        onClick = { viewModel.selectedUris().takeIf { it.isNotEmpty() }?.let { u -> onClean(u.map(Uri::parse)) } },
        enabled = selection.canClean,
        modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.CLEAN),
    ) {
        Icon(painterResource(BenchIcons.Clean), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.pb_gallery_remove_metadata))
    }
}

/** GL-5: with more than nine, why Join is off; with one, what Join needs. */
@Composable
private fun SelectionNote(selection: Selection) {
    when {
        selection.tooManyToJoin -> Text(
            stringResource(R.string.pb_gallery_join_limit, selection.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(GalleryTags.JOIN_LIMIT),
        )
        selection.size == 1 -> Text(
            stringResource(R.string.pb_gallery_join_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(GalleryTags.JOIN_HINT),
        )
    }
}

private val TILE_GAP: Dp = 4.dp

/** What the grid remembers between frames: the layout last composed, and where a pinch wants the next one to be. */
private class GridMemo {
    var lastFullFrame: Boolean? = null

    /** A pinch's step waiting for the composition at its level: the item to keep and its scroll offset there. */
    var pending: PendingAnchor? = null
}

private class PendingAnchor(val tileDp: Int, val index: Int, val offset: Int)

/**
 * The grid (GL-3) at the user's level (1.4.1): [GridLevels] tile widths laid out as `GridCells.Adaptive` would, square
 * crops above three columns, whole pictures in their own aspect in a staggered grid at three or fewer. A pinch steps the
 * level live while the fingers move ([pinchSteps]) and keeps the picture under the fingers where it was.
 */
@Composable
private fun Grid(listing: FolderListing, selection: Selection, viewModel: GalleryViewModel) {
    val tileDp by viewModel.tileDp.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val staggeredState = rememberLazyStaggeredGridState()
    val memo = remember { GridMemo() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val gapPx = with(density) { TILE_GAP.roundToPx() }
        val availablePx = constraints.maxWidth - 2 * gapPx
        val columnsOf = { dp: Int -> GridLevels.columns(availablePx, with(density) { dp.dp.roundToPx() }, gapPx) }
        val cols = columnsOf(tileDp)
        val fullFrame = GridLevels.fullFrame(cols)
        GalleryProbe.gridColumns = cols
        // The tile's size, rounded up to 64 px so a thumbnail survives a small change.
        val px = GridLevels.thumbPx(GridLevels.tileWidth(availablePx, cols, gapPx))

        // Applied once the new level is composed and before it is measured: asked for earlier, the request was consumed by
        // a measure at the old column count, which kept its own first line and lost the item (seen on the phone AVD).
        SideEffect {
            val last = memo.lastFullFrame
            memo.lastFullFrame = fullFrame
            val p = memo.pending
            if (p != null && p.tileDp == tileDp) {
                memo.pending = null
                if (fullFrame) staggeredState.requestScrollToItem(p.index, p.offset) else gridState.requestScrollToItem(p.index, p.offset)
            } else if (last != null && last != fullFrame) {
                // A rotation that crosses three columns changes the layout without a pinch: the new one opens where the old was.
                val from = if (last) staggeredState.firstVisibleItemIndex else gridState.firstVisibleItemIndex
                if (fullFrame) staggeredState.requestScrollToItem(from) else gridState.requestScrollToItem(from)
            }
        }

        val currentTileDp by rememberUpdatedState(tileDp)
        val currentColumnsOf by rememberUpdatedState(columnsOf)
        val currentListing by rememberUpdatedState(listing)
        val currentFullFrame by rememberUpdatedState(fullFrame)
        val currentAvailable by rememberUpdatedState(availablePx)
        val currentGap by rememberUpdatedState(gapPx)
        val currentDensity by rememberUpdatedState(density.density)
        val pinch = Modifier.pinchSteps(
            begin = { currentTileDp },
            next = { dp, direction -> GridLevels.next(dp, direction, currentColumnsOf) },
            apply = { dp, focal ->
                // Keep the item under the fingers there: its top moves so the same part of it stays under the focal point.
                val anchor = focalItem(currentFullFrame, gridState, staggeredState, focal)
                if (anchor != null) {
                    val newCols = currentColumnsOf(dp)
                    val newFull = GridLevels.fullFrame(newCols)
                    val w = GridLevels.tileWidth(currentAvailable, newCols, currentGap)
                    val nFolders = currentListing.folders.size
                    val h = if (anchor.index < nFolders) {
                        w / GridLevels.folderAspect(w / currentDensity, newFull)
                    } else if (newFull) {
                        val e = currentListing.pictures.getOrNull(anchor.index - nFolders)
                        w / GridLevels.shownAspect(e?.let { GalleryMemory.aspects.get(it.id, it.modified) })
                    } else {
                        w
                    }
                    val top = anchoredTop(focal.y, anchor.top, anchor.height, h)
                    // Item offsets count from the content's start, which lies the top padding below the grid's top.
                    val offset = (-(top + anchor.viewportStart)).toInt()
                    memo.pending = PendingAnchor(dp, anchor.index, offset)
                }
                viewModel.setTileDp(dp)
            },
        )
        val folderAspect = GridLevels.folderAspect(GridLevels.tileWidth(availablePx, cols, gapPx) / density.density, fullFrame)
        val gridModifier = Modifier.fillMaxSize().testTag(GalleryTags.GRID)
        Box(Modifier.fillMaxSize().then(pinch)) {
            if (fullFrame) {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(cols),
                    state = staggeredState,
                    modifier = gridModifier,
                    contentPadding = PaddingValues(TILE_GAP),
                    verticalItemSpacing = TILE_GAP,
                    horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                ) {
                    items(listing.folders, key = { "f:" + it.id }) { f ->
                        FolderTile(f, folderAspect) { viewModel.openFolder(f) }
                    }
                    items(listing.pictures, key = { "p:" + it.id }) { p ->
                        PictureTile(p, viewModel, px, fullFrame = true, selection)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    state = gridState,
                    modifier = gridModifier,
                    contentPadding = PaddingValues(TILE_GAP),
                    horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                    verticalArrangement = Arrangement.spacedBy(TILE_GAP),
                ) {
                    items(listing.folders, key = { "f:" + it.id }) { f ->
                        FolderTile(f, folderAspect) { viewModel.openFolder(f) }
                    }
                    items(listing.pictures, key = { "p:" + it.id }) { p ->
                        PictureTile(p, viewModel, px, fullFrame = false, selection)
                    }
                }
            }
        }
    }
}

/** The visible item a pinch is anchored on: its index, its top and height in the grid's px, and the content's start. */
private class Anchor(val index: Int, val top: Float, val height: Float, val viewportStart: Int)

/** The visible item under [focal] (grid px), or the nearest one to it; null when nothing is laid out. */
private fun focalItem(fullFrame: Boolean, grid: LazyGridState, staggered: LazyStaggeredGridState, focal: Offset): Anchor? {
    data class Box(val index: Int, val left: Float, val top: Float, val w: Float, val h: Float)
    val start: Int
    val boxes: List<Box>
    if (fullFrame) {
        val info = staggered.layoutInfo
        start = info.viewportStartOffset
        boxes = info.visibleItemsInfo.map { Box(it.index, it.offset.x.toFloat(), (it.offset.y - start).toFloat(), it.size.width.toFloat(), it.size.height.toFloat()) }
    } else {
        val info = grid.layoutInfo
        start = info.viewportStartOffset
        boxes = info.visibleItemsInfo.map { Box(it.index, it.offset.x.toFloat(), (it.offset.y - start).toFloat(), it.size.width.toFloat(), it.size.height.toFloat()) }
    }
    if (boxes.isEmpty()) return null
    fun distance(b: Box): Float {
        val dx = max(0f, max(b.left - focal.x, focal.x - (b.left + b.w)))
        val dy = max(0f, max(b.top - focal.y, focal.y - (b.top + b.h)))
        return dx * dx + dy * dy
    }
    val b = boxes.minBy { distance(it) }
    return Anchor(b.index, b.top, b.h, start)
}

/**
 * Two fingers on the grid step its level (1.4.1). Watched on the Initial pass, before the grid and its tiles see the
 * events: from the moment a second finger is down every change is consumed until all fingers are up, so the grid does
 * not scroll and no tile takes a tap or a long press from a pinch. One finger is left alone (scroll, tap, long press).
 * [begin] gives the level when the pinch starts; [next] the level one step on (null at the end); [apply] takes the level
 * reached after an event's steps, with the fingers' centre.
 */
private fun Modifier.pinchSteps(begin: () -> Int, next: (Int, Int) -> Int?, apply: (Int, Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        var ids: Set<PointerId> = emptySet()
        var level = 0
        val steps = PinchSteps()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.size >= 2) {
                var cx = 0f
                var cy = 0f
                for (c in down) {
                    cx += c.position.x
                    cy += c.position.y
                }
                val centre = Offset(cx / down.size, cy / down.size)
                val span = down.sumOf { (it.position - centre).getDistance().toDouble() }.toFloat() / down.size
                if (!pinching) {
                    pinching = true
                    level = begin()
                }
                val now = down.mapTo(HashSet()) { it.id }
                if (now != ids) {
                    // A finger came or went: measure from here.
                    ids = now
                    steps.start(span)
                } else {
                    val n = steps.update(span) { direction ->
                        val to = next(level, direction)
                        if (to != null) level = to
                        to != null
                    }
                    if (n != 0) apply(level, centre)
                }
            } else {
                ids = emptySet()
            }
            if (pinching) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

@Composable
private fun FolderTile(entry: GalleryEntry, aspect: Float, onOpen: () -> Unit) {
    val label = stringResource(R.string.pb_gallery_folder_label, entry.name)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .aspectRatio(aspect)
            .combinedClickable(onClick = onOpen, onClickLabel = stringResource(R.string.pb_gallery_open_action))
            .semantics(mergeDescendants = true) { contentDescription = label }
            .testTag(GalleryTags.folder(entry.name)),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // 1.4.1: at five and six columns a tile is under 96 dp: a smaller icon and one line, so the name still shows
            // (with the 40 dp icon it was pushed out of a 64 dp tile).
            val compact = maxWidth < 96.dp || maxHeight < 96.dp
            Column(
                Modifier.fillMaxSize().padding(if (compact) 4.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(painterResource(BenchIcons.Folder), contentDescription = null, modifier = Modifier.size(if (compact) 24.dp else 40.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    entry.name,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = if (compact) 2.dp else 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PictureTile(entry: GalleryEntry, viewModel: GalleryViewModel, px: Int, fullFrame: Boolean, selection: Selection) {
    PictureTile(
        entry = entry,
        uri = remember(entry.id) { viewModel.documentUri(entry.id)?.let(Uri::parse) ?: Uri.EMPTY },
        px = px,
        fullFrame = fullFrame,
        number = selection.numberOf(entry.id),
        selecting = selection.active,
        onTap = { viewModel.tapPicture(entry.id) },
        onLongPress = { viewModel.longPressPicture(entry.id) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PictureTile(
    entry: GalleryEntry,
    uri: Uri,
    px: Int,
    fullFrame: Boolean,
    number: Int?,
    selecting: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val key = GalleryImages.thumbKey(uri, entry.modified)
    // 1.4.1: the thumbnail held for this picture is shown at once, whatever tile width it was asked for; a sharper one is
    // loaded when the tile is now wider than that, and replaces it when it lands (no flash to an empty tile).
    var thumb by remember(key) { mutableStateOf(GalleryImages.thumbs[key]) }
    var failedAt by remember(key) { mutableStateOf(0) }
    val held = thumb
    if (GridLevels.thumbNeedsLoad(held?.px, px, fullFrame, held?.fullFrame ?: false, held?.bitmap?.width ?: 0) && failedAt < px) {
        LaunchedEffect(key, px, fullFrame) {
            val known = GalleryMemory.aspects.get(entry.id, entry.modified)
            val b = GalleryImages.thumbnail(context.contentResolver, uri, entry, px, fullFrame, known)
            GalleryProbe.effectResumed()
            if (b != null) {
                val t = GalleryImages.Thumb(b, px, fullFrame)
                GalleryImages.thumbs.put(key, t)
                GalleryMemory.aspects.put(entry.id, entry.modified, b.width, b.height)
                GalleryProbe.thumbLoaded(entry.name, b.width, b.height, px)
                thumb = t
            } else {
                failedAt = px
            }
        }
    }
    val bitmap = thumb?.bitmap
    // Full frame: the picture's own aspect once a thumbnail of it was seen (kept in memory by id and modified time), a
    // square until then.
    val aspect = if (fullFrame) {
        val known = GalleryMemory.aspects.get(entry.id, entry.modified)
            ?: bitmap?.let { b -> GalleryMemory.aspects.put(entry.id, entry.modified, b.width, b.height); b.width.toFloat() / b.height }
        GridLevels.shownAspect(known)
    } else {
        1f
    }
    val failed = bitmap == null && failedAt > 0
    val label = if (number != null) stringResource(R.string.pb_gallery_picture_selected, entry.name, number) else stringResource(R.string.pb_gallery_picture_label, entry.name)
    val selectLabel = stringResource(R.string.pb_gallery_select_action)
    Box(
        Modifier
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = onTap, onLongClick = onLongPress, onLongClickLabel = selectLabel)
            .semantics {
                contentDescription = label
                selected = number != null
                onLongClick(label = selectLabel) { onLongPress(); true }
            }
            .testTag(GalleryTags.tile(entry.name))
            .drawWithContent {
                drawContent()
                GalleryProbe.tileDrawn()
            },
    ) {
        val b = bitmap
        if (b != null) {
            val image = remember(b) { b.asImageBitmap() }
            Image(
                image,
                contentDescription = null,
                // Full frame: the whole picture (its tile has its aspect; a panorama beyond 3:1 is letterboxed in it).
                contentScale = if (fullFrame) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    GalleryProbe.thumbDrawn()
                },
            )
        } else if (failed) {
            Text(
                typeLabel(entry),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (number != null) {
            // Stranger's pass C: a selected tile is marked over the picture itself, the same in light and dark (the theme's
            // greys were low contrast in dark): the picture dimmed, a thick white frame with a dark edge, a white badge.
            Box(Modifier.fillMaxSize().background(SELECTED_SCRIM))
            Box(Modifier.fillMaxSize().border(6.dp, SELECTED_EDGE, RoundedCornerShape(4.dp)))
            Box(Modifier.fillMaxSize().padding(1.dp).border(4.dp, Color.White, RoundedCornerShape(3.dp)))
        }
        if (selecting) {
            val corner = Modifier.align(Alignment.TopEnd).padding(8.dp)
            if (number != null) {
                // Review 13 #13: the badge grows with its number (two digits, large fonts) and stays one line: a circle for
                // one digit at the normal size, a pill beyond.
                Box(
                    corner.defaultMinSize(minWidth = 28.dp, minHeight = 28.dp)
                        .background(Color.White, RoundedCornerShape(percent = 50))
                        .border(2.dp, SELECTED_EDGE, RoundedCornerShape(percent = 50)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        number.toString(),
                        color = SELECTED_EDGE,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp).testTag(GalleryTags.number(entry.name)),
                    )
                }
            } else {
                Box(corner.size(28.dp).background(Color.Black.copy(alpha = 0.25f), CircleShape).border(2.dp, Color.White, CircleShape))
            }
        }
    }
}

/** Selection marks drawn over pictures: the same in both themes, readable on light and dark pictures. */
private val SELECTED_SCRIM = Color.Black.copy(alpha = 0.32f)
private val SELECTED_EDGE = Color(0xFF1D242B)

private fun typeLabel(entry: GalleryEntry): String = when (entry.mime.lowercase()) {
    "image/jpeg" -> "JPEG"
    "image/png" -> "PNG"
    "image/webp" -> "WebP"
    "image/heic", "image/heif" -> "HEIC"
    else -> entry.mime
}

// ---- the viewer (GL-4) ----

@Composable
private fun Viewer(pictures: List<GalleryEntry>, openId: String, viewModel: GalleryViewModel, onEdit: (Uri) -> Unit, onClean: (List<Uri>) -> Unit) {
    val currentPictures by rememberUpdatedState(pictures)
    val currentOpen by rememberUpdatedState(openId)
    // Review 13 #1: the page comes from the view model's open document, never from a saved page number: the pager's own
    // saveable state would restore page n after a process death even when the folder's order changed meanwhile. Its
    // page count and keys read the latest listing (a stale list once crashed the key lookup after a big refresh).
    val pager = remember { PagerState(currentPage = pictures.indexOfFirst { it.id == openId }.coerceAtLeast(0)) { currentPictures.size } }
    // Review 13 #3: after a new listing, back to the open document's page; the pager's own key lookup searches only a
    // window around the old page and otherwise keeps the old number (another picture).
    LaunchedEffect(pictures) {
        val i = pictures.indexOfFirst { it.id == currentOpen }
        if (i >= 0 && i != pager.currentPage) pager.scrollToPage(i)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i -> currentPictures.getOrNull(i)?.let { viewModel.showInViewer(it.id) } }
    }
    LightStatusBars(false)
    var zoomed by remember { mutableStateOf(false) }
    val current = pictures.getOrNull(pager.currentPage) ?: pictures.first()
    val uriOf = { e: GalleryEntry -> viewModel.documentUri(e.id)?.let(Uri::parse) }
    val frame = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val actions: @Composable () -> Unit = {
        // Review 13 #8: a press that arrives after the folder was lost hands out nothing.
        Button(onClick = { uriOf(current)?.let(onEdit) }, modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.EDIT)) {
            Icon(painterResource(BenchIcons.Markup), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.pb_gallery_edit))
        }
        FilledTonalButton(onClick = { uriOf(current)?.let { onClean(listOf(it)) } }, modifier = Modifier.heightIn(min = 48.dp).testTag(GalleryTags.CLEAN)) {
            Icon(painterResource(BenchIcons.Clean), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.pb_gallery_remove_metadata))
        }
    }
    // The picture sits between the bars, so neither covers it. On a wide window (landscape) the two buttons join the top
    // bar and the picture gets the rest of the height.
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Review 13 #11: a pointer node over the whole viewer, so a touch anywhere on it (its bars included) is a hit
            // here and never reaches the grid composed underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .background(Color.Black)
            .windowInsetsPadding(frame)
            .testTag(GalleryTags.VIEWER),
    ) {
        val wide = maxWidth > maxHeight && maxWidth >= 600.dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::closeViewer, modifier = Modifier.testTag(GalleryTags.VIEWER_BACK)) {
                    Icon(painterResource(BenchIcons.Back), contentDescription = stringResource(R.string.pb_gallery_close_viewer), tint = Color.White)
                }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(current.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(GalleryTags.VIEWER_TITLE))
                    val date = remember(current.modified) { if (current.modified > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(current.modified)) else "" }
                    val position = stringResource(R.string.pb_gallery_viewer_position, pager.currentPage + 1, pictures.size)
                    Text(if (date.isEmpty()) position else "$date  ·  $position", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { actions() }
            }
            HorizontalPager(
                state = pager,
                key = { i -> currentPictures.getOrNull(i)?.id ?: "#$i" },
                beyondViewportPageCount = 1,
                userScrollEnabled = !zoomed,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { i ->
                val e = currentPictures.getOrNull(i) ?: return@HorizontalPager
                ViewerPage(e, remember(e.id) { uriOf(e) }, onZoomed = { z -> if (i == pager.currentPage) zoomed = z })
            }
            if (!wide) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) { actions() }
            }
        }
    }
}

private sealed interface PageImage {
    data object Loading : PageImage
    data object Failed : PageImage
    class Ready(val bitmap: Bitmap) : PageImage
}

@Composable
private fun ViewerPage(entry: GalleryEntry, uri: Uri?, onZoomed: (Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().testTag(GalleryTags.page(entry.name)), contentAlignment = Alignment.Center) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val context = LocalContext.current
        // Review 13 #2: keyed on what changes with the file (its modified time, and its type), so a file replaced while
        // it is open is decoded again instead of keeping the old pixels under the new date.
        val image by produceState<PageImage>(PageImage.Loading, uri, w, h, entry.modified, entry.mime) {
            val b = uri?.let { GalleryImages.forScreen(context.contentResolver, it, w, h) }
            GalleryProbe.effectResumed()
            if (b != null) GalleryProbe.viewerDecoded(entry.name, b.width, b.height)
            value = if (b != null) PageImage.Ready(b) else PageImage.Failed
        }
        when (val r = image) {
            PageImage.Loading -> CircularProgressIndicator(color = Color.White)
            PageImage.Failed -> Text(stringResource(R.string.pb_gallery_viewer_failed), color = Color.White, modifier = Modifier.padding(24.dp))
            is PageImage.Ready -> ZoomableImage(r.bitmap, w.toFloat(), h.toFloat(), entry.name, onZoomed)
        }
    }
}

/** Double-tap and pinch zoom up to [GalleryRules.MAX_ZOOM] of fit; pans while zoomed. At fit, one finger goes to the pager. */
@Composable
private fun ZoomableImage(bitmap: Bitmap, boxW: Float, boxH: Float, name: String, onZoomed: (Boolean) -> Unit) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val fit = min(boxW / bitmap.width, boxH / bitmap.height)
    val fitW = bitmap.width * fit
    val fitH = bitmap.height * fit
    val reportZoom by rememberUpdatedState(onZoomed)
    fun clamp(s: Float, o: Offset): Offset {
        val mx = max(0f, (fitW * s - boxW) / 2f)
        val my = max(0f, (fitH * s - boxH) / 2f)
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }
    fun zoomTo(target: Float, focus: Offset) {
        val s2 = target.coerceIn(1f, GalleryRules.MAX_ZOOM)
        val k = s2 / scale
        val centre = Offset(boxW / 2f, boxH / 2f)
        val o = offset * k + (focus - centre) * (1f - k)
        scale = s2
        offset = clamp(s2, o)
        reportZoom(s2 > 1.001f)
    }
    Image(
        image,
        contentDescription = name,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(bitmap) {
                detectTapGestures(onDoubleTap = { p -> if (scale > 1.001f) zoomTo(1f, p) else zoomTo(2.5f, p) })
            }
            .pointerInput(bitmap) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1.001f) {
                            val z = event.calculateZoom()
                            val pan = event.calculatePan()
                            val c = event.calculateCentroid(useCurrent = true)
                            if (z != 1f && c != Offset.Unspecified) zoomTo(scale * z, c)
                            if (pan != Offset.Zero && scale > 1.001f) offset = clamp(scale, offset + pan)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

/** While the viewer is open its black page wants light status-bar icons; restored when it closes. */
@Composable
private fun LightStatusBars(light: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, light) {
        val window = view.context.findActivity()?.window
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(window, view)
            val before = controller.isAppearanceLightStatusBars
            val beforeNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = light
            controller.isAppearanceLightNavigationBars = light
            onDispose {
                controller.isAppearanceLightStatusBars = before
                controller.isAppearanceLightNavigationBars = beforeNav
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
