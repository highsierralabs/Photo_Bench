package com.highsierralabs.photobench.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Vec2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.max

/** Test tags of [PreviewPage]; UI Automator sees them as resource ids. */
object PreviewTags {
    const val PAGE: String = "pb.preview"
    const val CLOSE: String = "pb.preview.close"
}

/**
 * The full-screen Preview (ED-10, `architecture.md` §12.1): [doc] as it will be saved (OUTPUT: crop, turn, flip,
 * straighten and marks; for a join, the EditDoc whose source is the SourceRef.Join), read-only, with no controls over it but
 * a close button.
 *
 * - **Open it** by composing it, from anywhere in the host's tree: it is a full-screen Dialog, so it covers the host's
 *   screen, takes every pointer and keeps the screen below out of a screen reader's reach. Remove it from composition (or
 *   let [onClose] do so) to close it. Back and the close button call [onClose].
 * - **Hold "open" in the host's view model, not in saved state**: a rotation then keeps it open and back at fit (the zoom
 *   is not kept), and after process death it is gone (PL-4). It is not a step in any history and changes nothing.
 * - **Pictures**: [preview] is drawn as the base (the screen's own copy, the caller's to release); when null, the page
 *   loads one with `imaging.loadPreview(doc.source, max(Limits.PREVIEW_LONG_SIDE, the window's long side))` and releases
 *   it when it leaves. After the view has stayed still for [PreviewDefaults.SETTLE_MS], the visible rectangle is rendered
 *   by `imaging.renderRegion(doc, OUTPUT, ...)` at the zoom's scale, capped at the saved picture's own resolution (from
 *   `imaging.plan(doc)`, each axis on its own grid), and drawn in place of the base where it covers it ([RegionPainter]); a newer request cancels an older one, and a replaced region is
 *   released. Past 100% it is drawn unfiltered, so the saved picture's pixels are squares.
 * - **Gestures**: pinch about the fingers, drag to pan when zoomed in, double-tap to 100% at that point and back to fit;
 *   from fit up to [PreviewDefaults.MAX_ACTUAL] screen px per saved px ([PreviewZoom]).
 * - **System bars** are hidden while it is open (one back gesture from a side edge closes the page; a swipe from the top
 *   or bottom shows the bars) and shown again when it
 *   leaves composition.
 * - **Accessibility**: the picture is announced by [contentDescription] (default "Preview of the picture as it will be
 *   saved"); the close button says "Close preview".
 */
@Composable
fun PreviewPage(
    doc: EditDoc,
    imaging: Imaging,
    preview: Preview? = null,
    contentDescription: String? = null,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SystemBarsHidden(dialogWindow)
        PreviewContent(doc, imaging, preview, contentDescription, onClose)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Full-screen layout for the dialog's window, the bars hidden on it and on the activity's; shown again on leaving. */
@Composable
private fun SystemBarsHidden(dialogWindow: Window?) {
    val view = LocalView.current
    DisposableEffect(dialogWindow) {
        val activityWindow = view.context.findActivity()?.window
        val controllers = listOfNotNull(dialogWindow, activityWindow).map { w ->
            WindowCompat.getInsetsController(w, w.decorView)
        }
        dialogWindow?.let { w ->
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            w.setDimAmount(0f)
            w.attributes = w.attributes.also {
                it.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        val behaviours = controllers.map { it.systemBarsBehavior }
        for (c in controllers) {
            // BEHAVIOR_DEFAULT, not SHOW_TRANSIENT_BARS_BY_SWIPE: with the latter the first back swipe from a side edge only
            // showed the bars and a second one went back (M10); with the default one back gesture goes back (API 31 and up).
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controllers.forEachIndexed { i, c ->
                c.show(WindowInsetsCompat.Type.systemBars())
                c.systemBarsBehavior = behaviours[i]
            }
        }
    }
}

/** What this module's androidTest reads of the page that is open (one at a time). Not for other modules. */
internal object PreviewDebug {
    @Volatile var zoom: PreviewZoom? = null
    @Volatile var view: ZoomView? = null
    @Volatile var region: RenderedRegion? = null
    @Volatile var regionsShown: Int = 0
    @Volatile var open: Boolean = false

    /** When set, the view a new zoom starts at instead of fit (the debug host's `pb.zoom`, for screenshots). */
    @Volatile var startView: ((PreviewZoom) -> ZoomView)? = null
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PreviewContent(doc: EditDoc, imaging: Imaging, given: Preview?, description: String?, onClose: () -> Unit) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    var viewport by remember { mutableStateOf(IntSize(0, 0)) }
    val content = remember(doc) { doc.outputPixelSize() }
    val saved = remember(doc, imaging) { savedSize(imaging, doc) }
    val zoom = remember(content, viewport, saved) { PreviewZoom.forSaved(content, viewport, saved) }
    var view by remember(zoom) { mutableStateOf(PreviewDebug.startView?.invoke(zoom)?.let(zoom::clamp) ?: zoom.fit()) }
    SideEffect { PreviewDebug.zoom = zoom }

    // The base: the caller's preview, or one loaded here and released on leaving.
    var own by remember { mutableStateOf<Preview?>(null) }
    if (given == null) {
        val longSide = with(density) { max(Limits.PREVIEW_LONG_SIDE, max(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx()) }
        LaunchedEffect(doc.source) {
            val p = try {
                imaging.loadPreview(doc.source, longSide)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "preview failed: ${e.javaClass.simpleName}")
                null
            }
            val old = own
            own = p
            old?.release()
        }
    }
    DisposableEffect(Unit) {
        PreviewDebug.open = true
        onDispose {
            own?.release()
            own = null
            PreviewDebug.open = false
            PreviewDebug.zoom = null
            PreviewDebug.view = null
        }
    }
    val base = given ?: own

    // The sharp region in place of it, for the view that has settled.
    var region by remember { mutableStateOf<RenderedRegion?>(null) }
    val painter = remember { RegionPainter() }
    DisposableEffect(doc, imaging) {
        onDispose {
            region?.release()
            region = null
            PreviewDebug.region = null
        }
    }
    LaunchedEffect(zoom, doc, imaging) {
        snapshotFlow { view }.collectLatest { v ->
            delay(PreviewDefaults.SETTLE_MS)
            val (rect, scale) = zoom.regionFor(v) ?: return@collectLatest
            val made = try {
                imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, scale)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "region failed: ${e.javaClass.simpleName}")
                return@collectLatest
            }
            val old = region
            region = made
            PreviewDebug.region = made
            PreviewDebug.regionsShown++
            old?.release()
        }
    }

    val label = description ?: stringResource(R.string.pb_preview_picture)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .semantics { testTagsAsResourceId = true }
            .testTag(PreviewTags.PAGE),
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { viewport = IntSize(it.width, it.height) }
                .semantics { contentDescription = label }
                .pointerInput(zoom) {
                    val gesture = PreviewGesture(zoom, viewConfiguration.touchSlop, 100.dp.toPx().toDouble(), viewConfiguration.doubleTapTimeoutMillis)
                    try {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val changes = ArrayList<PreviewGesture.Change>(event.changes.size)
                                for (c in event.changes) {
                                    val kind = when {
                                        c.changedToUpIgnoreConsumed() && c.isSyntheticCancel(event) -> PreviewGesture.Kind.CANCEL
                                        c.changedToDownIgnoreConsumed() -> PreviewGesture.Kind.DOWN
                                        c.changedToUpIgnoreConsumed() -> PreviewGesture.Kind.UP
                                        c.pressed && c.positionChangedIgnoreConsumed() -> PreviewGesture.Kind.MOVE
                                        else -> null
                                    }
                                    if (kind != null) {
                                        changes += PreviewGesture.Change(c.id.value, Vec2(c.position.x.toDouble(), c.position.y.toDouble()), c.uptimeMillis, kind)
                                    }
                                    c.consume()
                                }
                                if (changes.isNotEmpty()) view = gesture.onEvent(view, changes)
                            }
                        }
                    } finally {
                        gesture.reset()
                    }
                },
        ) {
            if (viewport.isEmpty) return@Canvas
            val v = view
            PreviewDebug.view = v
            val m = zoom.contentToScreen(v)
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                base?.let { imaging.paint(nc, doc, it, ToolFrame.OUTPUT, m) }
                // In place of the base where it covers it, over the page's black (review finding 3).
                painter.draw(nc, region, m, !zoom.isPastActual(v), BACKDROP_ARGB)
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(8.dp),
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .background(CLOSE_DISC, CircleShape)
                    .border(1.dp, CLOSE_RIM, CircleShape)
                    .testTag(PreviewTags.CLOSE),
            ) {
                Icon(painterResource(BenchIcons.Close), stringResource(R.string.pb_close_preview), tint = Color.White)
            }
        }
    }
}

/** The saved picture's size (from the export's plan); null when the plan is not to be had. */
private fun savedSize(imaging: Imaging, doc: EditDoc): IntSize? = try {
    imaging.plan(doc).size
} catch (e: Exception) {
    null
}

private const val LOG_TAG = "PB_PREVIEW"

/** The page's backdrop (the Box's black), filled under the region. */
private const val BACKDROP_ARGB: Int = 0xFF000000.toInt()
private val CLOSE_DISC = Color(0x99000000)
private val CLOSE_RIM = Color(0x80FFFFFF)
