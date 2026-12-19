package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Vec2

/**
 * The view of a [ZoomableViewport]: zoom relative to fit (1..maxZoom) and the content point at the viewport's centre. Every
 * value is snapshot-backed: [contentToScreen] read in a draw lambda invalidates drawing, not composition. Main thread.
 */
@Stable
class ViewportState internal constructor(initialZoom: Float, initialCentre: Vec2, initialContent: IntSize) {
    constructor() : this(1f, Vec2.ZERO, IntSize(0, 0))

    private var zoomValue by mutableFloatStateOf(initialZoom)
    private var centreValue by mutableStateOf(initialCentre)
    private var contentValue by mutableStateOf(initialContent)
    private var viewportValue by mutableStateOf(IntSize(0, 0))
    private var marginValue by mutableFloatStateOf(0f)
    private var maxZoomValue by mutableFloatStateOf(8f)

    /** 1 = fit, up to the viewport's maxZoom. */
    val zoom: Float get() = zoomValue

    /** zoom > 1.01. */
    val isZoomed: Boolean get() = zoomValue > 1.01f

    /** Content px at the viewport's centre. */
    val centre: Vec2 get() = centreValue

    /** Content px. */
    val contentSize: IntSize get() = contentValue

    /** px. */
    val viewportSize: IntSize get() = viewportValue

    /** content px -> viewport px. */
    val contentToScreen: Affine get() = ViewportMath.matrix(contentValue, viewportValue, marginValue, zoomValue, centreValue)

    fun fit() {
        zoomValue = 1f
        centreValue = ViewportMath.contentCentre(contentValue)
    }

    /** Clamped to 1..maxZoom per call; the content point under focus (viewport px) stays under it where the clamp allows. */
    fun zoomBy(factor: Float, focus: Offset) {
        if (!(factor > 0f) || !factor.isFinite()) return
        val (z, c) = ViewportMath.zoomAbout(
            zoomValue, centreValue, factor, Vec2(focus.x.toDouble(), focus.y.toDouble()),
            contentValue, viewportValue, marginValue, maxZoomValue,
        )
        zoomValue = z
        centreValue = c
    }

    /** The content follows delta (viewport px); clamped so at most the margin of backdrop shows beyond a content edge. */
    fun panBy(delta: Offset) {
        centreValue = ViewportMath.panBy(zoomValue, centreValue, delta.x, delta.y, contentValue, viewportValue, marginValue)
    }

    /** viewport px -> content px. */
    fun screenToContent(p: Offset): Vec2 =
        contentToScreen.inverse()?.mapPoint(Vec2(p.x.toDouble(), p.y.toDouble())) ?: Vec2.ZERO

    internal fun setContent(content: IntSize, marginPx: Float, maxZoom: Float, refit: Boolean = true) {
        marginValue = marginPx
        maxZoomValue = maxOf(1f, maxZoom)
        if (content != contentValue) {
            val old = contentValue
            contentValue = content
            if (refit || old.isEmpty || content.isEmpty || !isZoomed) {
                fit()
            } else {
                // T11: the same place stays in view (the content point at the centre, in proportion) and the zoom is kept.
                centreValue = Vec2(centreValue.x * content.width / old.width, centreValue.y * content.height / old.height)
                zoomValue = zoomValue.coerceIn(1f, maxZoomValue)
                clamp()
            }
        } else {
            zoomValue = zoomValue.coerceIn(1f, maxZoomValue)
            clamp()
        }
    }

    internal fun setViewport(size: IntSize) {
        if (size == viewportValue) return
        viewportValue = size
        clamp()
    }

    private fun clamp() {
        if (contentValue.isEmpty || viewportValue.isEmpty) return
        centreValue = ViewportMath.clampCentre(contentValue, viewportValue, marginValue, zoomValue, centreValue)
    }

    companion object {
        /** Keeps the relative zoom, the content point at the centre and the content size it belongs to. */
        val Saver: Saver<ViewportState, *> = listSaver(
            save = { listOf(it.zoomValue, it.centreValue.x.toFloat(), it.centreValue.y.toFloat(), it.contentValue.width.toFloat(), it.contentValue.height.toFloat()) },
            restore = {
                ViewportState(it[0], Vec2(it[1].toDouble(), it[2].toDouble()), IntSize(it[3].toInt(), it[4].toInt()))
            },
        )
    }
}

@Composable
fun rememberViewportState(): ViewportState = rememberSaveable(saver = ViewportState.Saver) { ViewportState() }

/**
 * Draws the backdrop, then draw(contentToScreen) inside the viewport's bounds (clipped), then overlay above it.
 *
 * Pointers (plans/T13-ui-common.md §2): the overlay is a child, so it gets each event first in the Main pass; this viewport
 * then reads what the overlay consumed and applies [ViewportGestureRules]: two fingers zoom and pan whatever was consumed;
 * one unconsumed finger past slop pans when zoomed; a consumed one is the overlay's.
 *
 * A change of contentSize refits (with refitOnContentChange false and the view zoomed in, it keeps the zoom and the same
 * place in view instead: the join, whose canvas changes with every gap or trim); a change of the viewport's own size (rotation, IME) keeps the relative zoom and the content
 * point at the centre, clamped. No fling, no double-tap.
 */
@Composable
fun ZoomableViewport(
    state: ViewportState,
    contentSize: IntSize,
    modifier: Modifier = Modifier,
    margin: Dp = 24.dp,
    maxZoom: Float = 8f,
    refitOnContentChange: Boolean = true,
    draw: DrawScope.(contentToScreen: Affine) -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val marginPx = with(LocalDensity.current) { margin.toPx() }
    SideEffect { state.setContent(contentSize, marginPx, maxZoom, refitOnContentChange) }
    val backdrop = BenchColors.backdrop
    Box(
        modifier
            .clipToBounds()
            .background(backdrop)
            .onSizeChanged { state.setViewport(IntSize(it.width, it.height)) }
            .pointerInput(state) {
                val rules = ViewportGestureRules(viewConfiguration.touchSlop)
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            for (c in event.changes) {
                                val id = c.id.value
                                val at = Vec2(c.position.x.toDouble(), c.position.y.toDouble())
                                val actions = when {
                                    c.changedToDownIgnoreConsumed() -> rules.down(id, at, c.isConsumed)
                                    c.changedToUpIgnoreConsumed() -> rules.up(id)
                                    c.pressed && c.positionChangedIgnoreConsumed() -> rules.move(id, at, c.isConsumed, state.isZoomed)
                                    else -> emptyList()
                                }
                                if (actions.isEmpty()) continue
                                for (a in actions) when (a) {
                                    is ViewportGestureRules.Action.Pan -> state.panBy(Offset(a.dx, a.dy))
                                    is ViewportGestureRules.Action.Zoom -> state.zoomBy(a.factor, Offset(a.focus.x.toFloat(), a.focus.y.toFloat()))
                                    is ViewportGestureRules.Action.Pinch -> Unit // only from moveAll, which this loop does not call
                                }
                                c.consume()
                            }
                        }
                    }
                } finally {
                    rules.cancelAll()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) { draw(state.contentToScreen) }
        Box(Modifier.fillMaxSize()) { overlay() }
    }
}
