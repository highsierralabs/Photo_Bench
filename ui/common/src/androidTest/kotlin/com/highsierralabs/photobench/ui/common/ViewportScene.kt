package com.highsierralabs.photobench.ui.common

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.toComposeMatrix
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestPictures
import kotlinx.coroutines.flow.first

/** What the viewport scene shows, for the device case (same process). Main thread. */
object ViewportSceneProbe {
    @Volatile var state: ViewportState? = null
    @Volatile var marker: Vec2 = Vec2.ZERO
    val events: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())

    const val CARD_W = 1200
    const val CARD_H = 800
    /** The marker starts left of the card's centre, so a pinch about the centre lands its first finger on the claim square. */
    val MARKER_START = Vec2(450.0, 400.0)
    /** Half the side of the claim square, content px. */
    const val CLAIM_HALF = 80.0
    const val MARKER_COLOUR: Int = 0xFFFFFFFF.toInt()
}

/**
 * The test card in a ZoomableViewport with a demo overlay: a white marker in a white-outlined square that claims drags
 * starting inside it and moves the marker by the drag (back where it was on cancel). Logs `PB_PROBE {...}` on every change
 * and `PB_PROBE event ...` for each tool callback.
 */
@Composable
fun ViewportScene(immediate: Boolean, startZoom: Float = 1f) {
    val card = remember { TestPictures.card(ViewportSceneProbe.CARD_W, ViewportSceneProbe.CARD_H).asImageBitmap() }
    val state = rememberViewportState()
    var markerX by rememberSaveable { mutableStateOf(ViewportSceneProbe.MARKER_START.x) }
    var markerY by rememberSaveable { mutableStateOf(ViewportSceneProbe.MARKER_START.y) }
    val drag = remember { DragMemo() }
    ViewportSceneProbe.state = state
    ViewportSceneProbe.marker = Vec2(markerX, markerY)

    fun event(text: String) {
        ViewportSceneProbe.events += text
        Log.i("PB_PROBE", "event $text")
    }

    var zoomApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (!zoomApplied && startZoom > 1f) {
            snapshotFlow { state.viewportSize }.first { !it.isEmpty }
            state.zoomBy(startZoom, Offset(state.viewportSize.width / 2f, state.viewportSize.height / 2f))
        }
        zoomApplied = true
    }
    LaunchedEffect(state) {
        snapshotFlow { Triple(state.zoom, state.contentToScreen, Vec2(markerX, markerY)) }.collect { (z, m, mk) ->
            val c = state.centre
            Log.i(
                "PB_PROBE",
                ("{\"zoom\":%.4f,\"centre\":[%.1f,%.1f],\"viewport\":\"%s\",\"contentToScreen\":[%.4f,%.4f,%.2f,%.4f,%.4f,%.2f]," +
                    "\"marker\":[%.1f,%.1f]}").format(
                    java.util.Locale.ROOT, z, c.x, c.y, state.viewportSize, m.sx, m.kx, m.tx, m.ky, m.sy, m.ty, mk.x, mk.y,
                ),
            )
        }
    }
    val activity = LocalContext.current as? Activity

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "viewport  zoom %.2f%s".format(java.util.Locale.ROOT, state.zoom, if (immediate) "  (immediate)" else ""),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
            TextButton(onClick = {
                val a = activity ?: return@TextButton
                val land = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                a.requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }, modifier = Modifier.testTag("pb.t13.turn")) { Text("Turn") }
        }
        ZoomableViewport(
            state = state,
            contentSize = IntSize(ViewportSceneProbe.CARD_W, ViewportSceneProbe.CARD_H),
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("pb.t13.viewport"),
            draw = { m ->
                withTransform({ transform(m.toComposeMatrix()) }) {
                    drawImage(card, filterQuality = FilterQuality.None)
                }
            },
        ) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    // Watches every release before the tool sees it (Initial pass, consumes nothing): whether a platform
                    // MotionEvent is behind it, for the system-cancel test (plan §9).
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            for (c in e.changes) if (c.changedToUpIgnoreConsumed()) {
                                event("release platform=%s consumed=%s sameTime=%s".format(
                                    java.util.Locale.ROOT, e.motionEvent != null, c.isConsumed, c.uptimeMillis == c.previousUptimeMillis,
                                ))
                            }
                        }
                    }
                }.toolPointerInput(
                    key = Unit,
                    claim = { p ->
                        val c = state.screenToContent(p)
                        drag.startMarker = Vec2(markerX, markerY)
                        val hit = kotlin.math.abs(c.x - markerX) <= ViewportSceneProbe.CLAIM_HALF && kotlin.math.abs(c.y - markerY) <= ViewportSceneProbe.CLAIM_HALF
                        event("down %.0f,%.0f claimed=%s".format(java.util.Locale.ROOT, p.x, p.y, hit))
                        hit
                    },
                    onTap = { p -> event("tap %.0f,%.0f".format(java.util.Locale.ROOT, p.x, p.y)) },
                    onDragStart = { p ->
                        drag.startMarker = Vec2(markerX, markerY)
                        drag.startContent = state.screenToContent(p)
                        event("start %.0f,%.0f".format(java.util.Locale.ROOT, p.x, p.y))
                    },
                    onDrag = { p, _ ->
                        val c = state.screenToContent(p)
                        markerX = drag.startMarker.x + (c.x - drag.startContent.x)
                        markerY = drag.startMarker.y + (c.y - drag.startContent.y)
                    },
                    onDragEnd = { event("end") },
                    onCancel = {
                        markerX = drag.startMarker.x
                        markerY = drag.startMarker.y
                        event("cancel")
                    },
                    startImmediately = immediate,
                ),
            ) {
                val m = state.contentToScreen
                val cx = m.mapX(markerX, markerY).toFloat()
                val cy = m.mapY(markerX, markerY).toFloat()
                val half = (ViewportSceneProbe.CLAIM_HALF * m.sx).toFloat()
                val white = Color(ViewportSceneProbe.MARKER_COLOUR)
                drawRect(white, topLeft = Offset(cx - half, cy - half), size = Size(2 * half, 2 * half), style = Stroke(width = 2.dp.toPx()))
                drawCircle(white, radius = 10.dp.toPx(), center = Offset(cx, cy))
            }
        }
    }
}

private class DragMemo {
    var startMarker: Vec2 = Vec2.ZERO
    var startContent: Vec2 = Vec2.ZERO
}
