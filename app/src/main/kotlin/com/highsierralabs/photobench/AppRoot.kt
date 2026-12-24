package com.highsierralabs.photobench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.feature.clean.CleanInput
import com.highsierralabs.photobench.feature.clean.CleanScreen
import com.highsierralabs.photobench.feature.clean.CleanViewModel
import com.highsierralabs.photobench.feature.editor.EditorEvent
import com.highsierralabs.photobench.feature.editor.EditorScreen
import com.highsierralabs.photobench.feature.editor.EditorSnapshot
import com.highsierralabs.photobench.feature.editor.EditorViewModel
import com.highsierralabs.photobench.feature.editor.editorOwnTools
import com.highsierralabs.photobench.feature.join.JoinScreen
import com.highsierralabs.photobench.feature.join.JoinViewModel
import com.highsierralabs.photobench.feature.markup.markupTool
import com.highsierralabs.photobench.feature.blur.blurTool
import com.highsierralabs.photobench.feature.save.SavePanel
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.toolPlacement
import kotlinx.coroutines.delay

/** The app's test tags (T10 §4). */
object AppTags {
    const val HOME_ROOT = "pb.home.root"
    const val OPEN_ONE = "pb.home.openOne"

    /** (v1.4, GL-1) The home's "Open gallery", above "Edit a picture". */
    const val OPEN_GALLERY = "pb.home.openGallery"

    /** (v1.4) The cover over the gallery while a picture from it is copied in. */
    const val GALLERY_BUSY = "pb.gallery.busyCover"
    const val OPEN_SEVERAL = "pb.home.openSeveral"
    const val REMOVE_METADATA = "pb.home.removeMetadata"
    const val HELP = "pb.home.help"

    /** (v1.5) The home's colours button, and the two choices in its menu. */
    const val COLOURS = "pb.home.colours"
    const val COLOURS_NEUTRAL = "pb.home.colours.neutral"
    const val COLOURS_PASTEL = "pb.home.colours.pastel"
    const val MESSAGE = "pb.message"
    const val MESSAGE_DISMISS = "pb.message.dismiss"
    const val GUARD_DISCARD = "pb.guard.discard"
    const val GUARD_KEEP = "pb.guard.keep"
    const val ABOUT_ROOT = "pb.about.root"
    const val LICENCE = "pb.about.licence"
    const val LICENCE_TOGGLE = "pb.about.licenceToggle"

    /** (v1.3.4) The "Made by" section: who made it, where the source is, and Photo Bench's own MIT License. */
    const val MADE_BY = "pb.about.madeBy"
    const val APP_LICENCE = "pb.about.appLicence"
    const val APP_LICENCE_TOGGLE = "pb.about.appLicenceToggle"
    const val SAVE_SIDE = "pb.save.side"
    const val SAVE_SHEET = "pb.save.sheet"
    const val BUSY = "pb.busy"
}

/** The editor's row of tools: Crop & turn, Markup, Blur (v1.6, BL-1), Resize. */
private val editorTools by lazy {
    val own = editorOwnTools()
    own.take(1) + markupTool() + blurTool() + own.drop(1)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppRoot(app: AppViewModel) {
    val holder = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        val top = app.stack.lastOrNull()
        if (top == null) {
            Busy(app.busy ?: stringResource(R.string.opening))
        } else {
            val entry = app.entryFor(top)
            key(top.id) {
                holder.SaveableStateProvider(top.id) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides entry) {
                        RouteContent(app, entry)
                    }
                }
            }
            // Forget the saved UI state of routes that are gone.
            val ids = app.stack.map { it.id }
            val seen = remember { HashSet<String>() }
            LaunchedEffect(ids) {
                for (id in seen.toList()) if (id !in ids) {
                    holder.removeState(id)
                    seen.remove(id)
                }
                seen.addAll(ids)
            }
        }
        Messages(app, Modifier.align(Alignment.BottomCenter))
        GuardDialog(app)
    }
}

@Composable
private fun RouteContent(app: AppViewModel, entry: RouteEntry) {
    when (entry.route) {
        Route.HOME -> HomeScreen(app)
        Route.ABOUT -> AboutScreen(onBack = { app.back() })
        Route.GALLERY -> GalleryRoute(app)
        Route.EDITOR, Route.JOIN, Route.CLEAN -> {
            val services = app.services ?: return Busy(app.busy ?: stringResource(R.string.restoring))
            CompositionLocalProvider(LocalServices provides services) {
                when (entry.route) {
                    Route.EDITOR -> EditorRoute(app, entry)
                    Route.JOIN -> JoinRoute(app, entry)
                    else -> CleanRoute(app, entry)
                }
            }
        }
    }
}

/** (v1.4) The gallery in its own entry (its SavedStateHandle survives process death, GL-8); it hands pictures to the flows. */
@Composable
private fun GalleryRoute(app: AppViewModel) {
    val vm: com.highsierralabs.photobench.feature.gallery.GalleryViewModel =
        viewModel(key = "gallery", factory = com.highsierralabs.photobench.feature.gallery.GalleryViewModel.factory())
    Box(Modifier.fillMaxSize()) {
        com.highsierralabs.photobench.feature.gallery.GalleryScreen(
            vm,
            onBack = { app.back() },
            onEdit = { app.onGalleryEdit(it) },
            onJoin = { app.onGalleryJoin(it) },
            onClean = { app.onGalleryClean(it) },
        )
        // Opening a picture from the gallery copies it into a session first: say so over the gallery. Review round 1, number
        // 10: meanwhile the gallery takes no touch and no Back, so the selection or the viewer it opened from stays as it was.
        app.busy?.let { text ->
            BackHandler(enabled = true) {}
            Box(
                Modifier.fillMaxSize().testTag(AppTags.GALLERY_BUSY).pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                },
            )
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.align(Alignment.Center).testTag(AppTags.BUSY)) {
                Column(Modifier.padding(20.dp)) {
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.material3.LinearProgressIndicator(Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun EditorRoute(app: AppViewModel, entry: RouteEntry) {
    val services = LocalServices.current
    val initial = app.initialFor(entry) as? EditorSnapshot ?: return
    val vm: EditorViewModel = viewModel(key = "editor", factory = EditorViewModel.factory(services, initial))
    LaunchedEffect(vm) { vm.snapshot.collect { app.onEditorSnapshot(entry.id, it) } }
    // The editor's scaffold decides under or beside from the same size by the same rule (toolPlacement, PL-1).
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = toolPlacement(maxWidth.value, maxHeight.value) == ToolPlacement.BESIDE
        EditorScreen(vm, editorTools, onEvent = { e ->
            when (e) {
                is EditorEvent.Save -> app.openSave(e.doc)
                is EditorEvent.RemoveMetadata -> app.onEditorRemoveMetadata(e.source)
                EditorEvent.Back -> app.back()
                is EditorEvent.Home -> {
                    // Review finding 1: judge from the snapshot taken after finishPending (a typed text without Done is in
                    // it), not the collector's last value, which arrives only after this click has been handled.
                    app.onEditorSnapshot(entry.id, e.snapshot)
                    app.home()
                }
            }
        })
        val doc = app.saveDoc
        // A-6: on a wide window the panel takes the side panel's place beside the picture; on a narrow one it is a sheet.
        if (doc != null) if (wide) SaveSide(app, doc) else SaveSheet(app, doc)
    }
}

/**
 * The save panel in the side panel's place, at the end, over the editor's own tools, with the picture left in view.
 * A tap on the picture closes it, as a tap outside a sheet does; nothing under it can be edited while it is open.
 * Given an exact height, so T08's footer stays pinned (its rule: the panel needs a bounded height).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SaveSide(app: AppViewModel, doc: com.highsierralabs.photobench.core.model.EditDoc) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(com.highsierralabs.photobench.ui.common.R.string.pb_close),
            ) { app.closeSave() },
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 6.dp,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().testTag(AppTags.SAVE_SIDE).semantics { testTagsAsResourceId = true },
        ) {
            Box(
                Modifier.fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                    .width(SIDE_PANEL_WIDTH),
            ) {
                SavePanel(doc, onSaved = { app.onSaved(doc) }, onClose = { app.closeSave() }, modifier = Modifier.fillMaxHeight())
            }
        }
    }
}

/** BenchScaffold's side panel width (ui/common's default, which the editor uses). */
private val SIDE_PANEL_WIDTH = 360.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun SaveSheet(app: AppViewModel, doc: com.highsierralabs.photobench.core.model.EditDoc) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // One height for every state of the panel (T11): turning on the size limit, the search's progress or an offer would
    // otherwise grow the sheet upwards and move the switch from under the finger. The body scrolls; the footer is pinned.
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
    ModalBottomSheet(
        onDismissRequest = { app.closeSave() },
        sheetState = state,
        modifier = Modifier.testTag(AppTags.SAVE_SHEET),
    ) {
        Box(Modifier.fillMaxWidth().semantics { testTagsAsResourceId = true }, contentAlignment = Alignment.TopCenter) {
            // T08: the panel's footer is pinned only under a bounded height.
            SavePanel(doc, onSaved = { app.onSaved(doc) }, onClose = { app.closeSave() }, modifier = Modifier.height(maxHeight))
        }
    }
}

@Composable
private fun JoinRoute(app: AppViewModel, entry: RouteEntry) {
    val services = LocalServices.current
    @Suppress("UNCHECKED_CAST")
    val initial = app.initialFor(entry) as? History<JoinDoc> ?: return
    val vm: JoinViewModel = viewModel(key = "join", factory = JoinViewModel.factory(services, initial))
    LaunchedEffect(vm) { vm.history.collect { app.onJoinHistory(entry.id, it) } }
    BackHandler { app.back() }
    JoinScreen(vm, onNext = { app.onJoinNext(it) }, onBack = { app.back() }, onHome = { app.home() })
}

@Composable
private fun CleanRoute(app: AppViewModel, entry: RouteEntry) {
    val services = LocalServices.current
    @Suppress("UNCHECKED_CAST")
    val inputs = app.initialFor(entry) as? List<CleanInput> ?: return
    val vm: CleanViewModel = viewModel(key = "clean", factory = CleanViewModel.factory(services, inputs))
    LaunchedEffect(vm) { vm.refs.collect { app.onCleanRefs(entry.id, it) } }
    CleanScreen(vm, onDone = { app.onCleanDone() })
}

@Composable
internal fun Busy(text: String) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).testTag(AppTags.BUSY),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp))
        }
    }
}

/**
 * Every message line (pb.message): refusals, the join notes, the restore note. Information lines go by themselves after
 * about 4 s; errors stay until dismissed or a new flow starts (A-5).
 */
@Composable
private fun Messages(app: AppViewModel, modifier: Modifier) {
    val current = app.messages.toList()
    LaunchedEffect(current) {
        val ms = AppMessages.timeoutMs(current) ?: return@LaunchedEffect
        delay(ms)
        app.timeOutInfo()
    }
    if (current.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 6.dp,
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                current.joinToString("\n") { it.text },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).testTag(AppTags.MESSAGE),
            )
            TextButton(onClick = { app.dismissMessages() }, modifier = Modifier.testTag(AppTags.MESSAGE_DISMISS)) {
                Text(stringResource(R.string.msg_dismiss), color = MaterialTheme.colorScheme.inversePrimary)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GuardDialog(app: AppViewModel) {
    val g = app.guard ?: return
    val (title, body) = when (g) {
        is GuardRequest.Leave -> stringResource(R.string.guard_title) to stringResource(if (g.isJoin) R.string.guard_body_join else R.string.guard_body)
        is GuardRequest.Replace -> stringResource(R.string.guard_new_share_title) to stringResource(R.string.guard_new_share_body)
    }
    AlertDialog(
        onDismissRequest = { app.guardKeep() },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { app.guardDiscard() }, modifier = Modifier.testTag(AppTags.GUARD_DISCARD)) { Text(stringResource(R.string.guard_discard)) }
        },
        dismissButton = {
            TextButton(onClick = { app.guardKeep() }, modifier = Modifier.testTag(AppTags.GUARD_KEEP)) { Text(stringResource(R.string.guard_keep)) }
        },
        modifier = Modifier.semantics { testTagsAsResourceId = true },
    )
}
