package com.highsierralabs.photobench.feature.join

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.IconButton
import com.highsierralabs.photobench.ui.common.BenchColors
import androidx.compose.ui.res.stringResource
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.Loupe
import com.highsierralabs.photobench.ui.common.LoupeDetail
import com.highsierralabs.photobench.ui.common.LoupeLine
import com.highsierralabs.photobench.ui.common.drawLoupe
import com.highsierralabs.photobench.ui.common.primeLoupe
import com.highsierralabs.photobench.ui.common.rememberLoupe
import com.highsierralabs.photobench.ui.common.rememberLoupeDetail
import com.highsierralabs.photobench.ui.common.R as UiR
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.cellAt
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.ViewportState
import com.highsierralabs.photobench.ui.common.ZoomableViewport
import com.highsierralabs.photobench.ui.common.argbColor
import com.highsierralabs.photobench.ui.common.isSyntheticCancel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object JoinColours {
    /** The opaque stripes of the empty-space preview (an unusual red, so a probe finds it on any picture). */
    const val HATCH: Int = 0xFFE0115F.toInt()
    const val HATCH_FILL: Int = 0x55E0115F
    const val PLACEHOLDER: Int = 0xFF9E9E9E.toInt()

    /** The shade over the part a pending cut would remove (JN-9): black at 55% alpha (0x8C = 140 of 255). */
    const val CUT_SHADE: Int = 0x8C000000.toInt()
}

/** The join on the viewport with this screen's one gesture surface as its overlay (plan §5 M1, M3). */
@Composable
internal fun JoinViewport(
    vm: JoinViewModel,
    state: ViewportState,
    onAddRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val haptics = LocalHapticFeedback.current
    val addNow by rememberUpdatedState(onAddRequested)
    val display = vm.display
    // The crop magnifier on a dragged trim handle (ED-11): T13's loupe, drawn in this canvas's draw phase.
    val loupe = rememberLoupe()
    val detail = rememberLoupeDetail(vm.services.imaging)
    val loupeScene = remember(vm, detail) { CutLoupeScene(vm, detail) }
    // The screen's geometry and the cut label's text, kept between frames (v1.2 review finding 12).
    val screenFrame = remember(vm) { SceneFrame() }
    val label = remember { CutLabelText() }
    val controller = remember(vm, state) { GestureController(vm, state) }
    // JN-9 (v1.3.2): a pending cut's X and checkmark sit centred on the picture's edge, over the viewport (1.3 kept a strip
    // free above it and one at its end for them; the operator gave that room back to the picture).
    // The area is laid out left to right in every language (v1.3 review, finding 5): the picture has no reading direction,
    // and the buttons' and the edge exclusions' offsets are physical coordinates.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(modifier.background(BenchColors.backdrop)) {
    ZoomableViewport(
        state = state,
        contentSize = display.frame.canvas,
        modifier = Modifier
            .fillMaxSize()
            .testTag(JoinTags.VIEWPORT)
            .onGloballyPositioned { val p = it.positionInWindow(); vm.viewportOrigin = Vec2(p.x.toDouble(), p.y.toDouble()) },
        draw = { m ->
            vm.lastContentToScreen = m
            val d = vm.display
            drawJoin(vm, d, m, density, primary, onPrimary, screenFrame, label)
            loupeScene.draw(this, loupe, d, m)
        },
        // A commit (a gap, a trim, a swap) changes the canvas: the zoomed view stays where the user was working (T11).
        refitOnContentChange = false,
        overlay = {
            controller.density = density
            controller.onAdd = { addNow() }
            controller.onLift = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
            controller.onCutMove = { loupeScene.requestDetail(loupe) }
            controller.onCutEnd = { detail.clear() }
            // Runs after the viewport's own SideEffect, which refits when the canvas changes at a trim's commit.
            val frameSize = display.frame.canvas
            SideEffect { controller.keepZoom(frameSize) }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(controller) {
                        val arbiter = GestureArbiter(viewConfiguration.touchSlop, viewConfiguration.longPressTimeoutMillis) { controller.hit(it) }
                        var lastTime = 0L
                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val dl = arbiter.deadline
                                    val event = if (dl == null) {
                                        awaitPointerEvent(PointerEventPass.Main)
                                    } else {
                                        withTimeoutOrNull(max(1L, dl - lastTime)) { awaitPointerEvent(PointerEventPass.Main) }
                                    }
                                    if (event == null) {
                                        controller.dispatch(arbiter.tick(dl ?: lastTime))
                                        continue
                                    }
                                    for (c in event.changes) {
                                        val id = c.id.value
                                        val at = Vec2(c.position.x.toDouble(), c.position.y.toDouble())
                                        lastTime = c.uptimeMillis
                                        when {
                                            c.changedToDownIgnoreConsumed() -> {
                                                controller.dispatch(arbiter.down(id, at, c.uptimeMillis))
                                                if (arbiter.consuming) c.consume()
                                            }
                                            c.changedToUpIgnoreConsumed() -> {
                                                val was = arbiter.consuming
                                                controller.dispatch(if (c.isSyntheticCancel()) arbiter.systemCancel() else arbiter.up(id, at, c.uptimeMillis))
                                                if (was) c.consume()
                                            }
                                            c.pressed && c.positionChangedIgnoreConsumed() -> {
                                                controller.dispatch(arbiter.move(id, at, c.uptimeMillis))
                                                if (arbiter.consuming) c.consume()
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            controller.dispatch(arbiter.systemCancel())
                        }
                    },
            )
            EdgeExclusions(controller.handles())
            // Handles with no room on screen are neither drawn nor active; the screen says to zoom in (v1.1 fixes, R1).
            val dropped = controller.dropped()
            SideEffect { vm.handlesDropped = dropped }
        },
    )
    if (vm.cutWaiting) CutButtons(vm, controller, state)
    }
    }
}

/**
 * The loupe on a dragged trim handle (ED-11, `architecture.md` §12.1), with its scene and detail lambdas made once (no
 * allocation per frame). While a cut's drag is in progress it draws T13's loupe at the finger ([JoinViewModel.cutFinger]),
 * focused on the cut line level with the finger ([CutGeometry.focus]), with the line kind of the cut's edge. The scene is the
 * canvas as drawn without the screen's chrome (background and pictures; no handles, labels, selection or buttons); the detail
 * lambda draws the sharper region of the committed join ([JoinViewModel.joinEditDoc], OUTPUT frame = canvas px) and then the
 * shade, so the shade reads over the detail too.
 */
internal class CutLoupeScene(private val vm: JoinViewModel, private val detail: LoupeDetail) {
    /** The geometry, kept between frames (v1.2 review finding 12: nothing here allocates per frame). */
    private val frame = SceneFrame()

    private val scene: DrawScope.() -> Unit = { drawJoinPictures(vm, frame) }
    private val overScene: DrawScope.() -> Unit = {
        detail.draw(this, frame.toScreen)
        drawCutShade(frame)
    }

    /** In the viewport's draw phase, after the join: the loupe while a cut is dragged, else nothing. True when drawn. */
    fun draw(scope: DrawScope, loupe: Loupe, display: Display, frameToScreen: Affine): Boolean {
        val drawn = drawIfDragging(scope, loupe, display, frameToScreen)
        if (!drawn) {
            prime(scope, loupe, display, frameToScreen)
            if (!vm.loupeCentreX.isNaN()) vm.loupeCentreX = Double.NaN
        }
        return drawn
    }

    private var primed = false

    /**
     * PF-3 (T13 `39d60e3`): while no cut is dragged, has T13's [primeLoupe] compile this exact scene's GPU programs inside
     * the loupe, so the first loupe frame does not stall. Waits until every committed picture's preview has loaded (the
     * pictures' bitmap draws are what it must compile); after that one call nothing more (not even the check) per frame.
     */
    private fun prime(scope: DrawScope, loupe: Loupe, display: Display, frameToScreen: Affine) {
        if (primed) return
        val cells = vm.committed.cells
        if (cells.isEmpty() || cells.any { it.source.key !in vm.previews }) return
        primed = true
        frame.update(display.drawn, display.drawnToFrame, frameToScreen)
        scope.primeLoupe(loupe, scene)
    }

    private fun drawIfDragging(scope: DrawScope, loupe: Loupe, display: Display, frameToScreen: Affine): Boolean {
        val cut = vm.cut ?: return false
        if (vm.cutDrag == null) return false
        val f = vm.cutFinger ?: return false
        frame.update(display.drawn, display.drawnToFrame, frameToScreen)
        if (!frame.cut(cut, f.x, f.y)) return false
        val line = if (CutGeometry.isVertical(cut.edge)) LoupeLine.Vertical else LoupeLine.Horizontal
        val c = scope.drawLoupe(loupe, Offset(f.x.toFloat(), f.y.toFloat()), Offset(frame.focusX.toFloat(), frame.focusY.toFloat()), line, detail = overScene, scene = scene)
        vm.loupeCentreY = c.y.toDouble()
        vm.loupeCentreX = c.x.toDouble()
        return true
    }

    /**
     * On each move of a cut's drag: ask for the sharper copy around the focus, of the committed join (which does not change
     * during the drag), unless the cell's preview is already sharp enough at the loupe's scale.
     */
    fun requestDetail(loupe: Loupe) {
        val cut = vm.cut ?: return
        val f = vm.cutFinger ?: return
        val m = vm.lastContentToScreen
        val inv = m.inverse() ?: return
        val layout = vm.layoutOf(vm.committed)
        val focus = CutGeometry.focusInCanvas(layout, cut, inv.mapPoint(f)) ?: return
        val c = vm.committed.cells.getOrNull(cut.cell) ?: return
        val long = max(c.source.size.width, c.source.size.height)
        val host = CutGeometry.hostScale(layout, cut, long, vm.previewSide(vm.committed.cells.size))
        detail.request(vm.joinEditDoc(), ToolFrame.OUTPUT, focus, m.sx, loupe, hostScale = host)
    }
}

/**
 * The X and the checkmark of a pending cut (JN-9; v1.3.2), centred on the edge of the picture being cut ([CutButtonPlacement];
 * 1.4.3: that cell's own picture, so in a grid they sit on the cell's edge, not the join's outer edge): on its top edge
 * side by side for a vertical cut line, on its right edge with X above for a horizontal one, centred on the line. Plain glyphs on the backdrop (no disc, ring or shadow): a red X and a green
 * checkmark, 28 dp in 48 dp targets, labelled for TalkBack ("Cancel cut", "Apply cut", ui/common's strings). Composed in
 * the area over the viewport (the same box); [state]'s map gives the line in viewport px.
 */
@Composable
private fun CutButtons(vm: JoinViewModel, controller: GestureController, state: ViewportState) {
    val d = LocalDensity.current
    val cut = vm.cut ?: return
    val display = vm.display
    val h = CutGeometry.handle(display.drawn, cut, display.drawnToFrame then state.contentToScreen, d.density) ?: return
    val vp = state.viewportSize
    val button = with(d) { CUT_BUTTON_DP.dp.toPx() }.toDouble()
    val gap = with(d) { CUT_BUTTON_GAP_DP.dp.toPx() }.toDouble()
    val vertical = CutGeometry.isVertical(cut.edge)
    // The viewport fills the area: the line in viewport px is the line in area px.
    val line = if (vertical) h.centre.x else h.centre.y
    // The cut's own picture on screen, clipped to the viewport: the pair goes on its edge (1.4.3; was the whole join's).
    val cell = display.drawn.cells.firstOrNull { it.index == cut.cell }?.dst ?: return
    val onScreen = (display.drawnToFrame then state.contentToScreen).mapRect(cell.toRectD())
    val picture = onScreen.intersect(RectD(0.0, 0.0, vp.width.toDouble(), vp.height.toDouble()))
    val p = CutButtonPlacement.place(vertical, line, vp.width.toDouble(), vp.height.toDouble(), button, gap, picture)
    val dark = BenchColors.isDark
    val red = Color(if (dark) CUT_RED_DARK else CUT_RED_LIGHT)
    val green = Color(if (dark) CUT_GREEN_DARK else CUT_GREEN_LIGHT)
    CutGlyph(p.cancel, CUT_X, stringResource(UiR.string.pb_cancel_cut), red, JoinTags.CUT_CANCEL, vm::dropCut)
    CutGlyph(p.apply, CUT_CHECK, stringResource(UiR.string.pb_apply_cut), green, JoinTags.CUT_APPLY, controller::applyCut)
}

/**
 * One plain glyph in its target at [at] (area px): an [IconButton], which has no container, only its press ripple. The
 * glyph is [BenchIcons.Drop]'s X or [BenchIcons.Accept]'s checkmark, the same strokes on the same 24-unit grid, drawn here
 * with [CUT_STROKE] units in place of the icons' 2 (1.4.3, the operator: "They are a bit thin. Let's try making them
 * bolder/thicker"), so they hold up over a busy picture; the shared icons elsewhere keep their weight.
 */
@Composable
private fun CutGlyph(at: RectD, strokes: List<FloatArray>, label: String, tint: Color, tag: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .offset { IntOffset(at.left.roundToInt(), at.top.roundToInt()) }
            .size(CUT_BUTTON_DP.dp)
            .testTag(tag),
    ) {
        Canvas(Modifier.size(CUT_GLYPH_DP.dp).semantics { contentDescription = label; role = Role.Image }) {
            val u = size.minDimension / 24f
            val path = Path()
            for (line in strokes) {
                path.moveTo(line[0] * u, line[1] * u)
                var i = 2
                while (i < line.size) { path.lineTo(line[i] * u, line[i + 1] * u); i += 2 }
            }
            drawPath(path, tint, style = Stroke(width = CUT_STROKE * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The X and the checkmark on the icons' 24-unit grid (pb_ic_close, pb_ic_check): each array one polyline, x, y pairs. */
private val CUT_X: List<FloatArray> = listOf(floatArrayOf(6f, 6f, 18f, 18f), floatArrayOf(18f, 6f, 6f, 18f))
private val CUT_CHECK: List<FloatArray> = listOf(floatArrayOf(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f))
/** The glyphs' stroke, in the 24-unit grid: 3.5 (about 4.1 dp at 28 dp), against the icons' 2 (2.3 dp). */
private const val CUT_STROKE: Float = 3.5f

/** The X and checkmark: 48 dp targets (at least 48 dp, §13.1) around 28 dp glyphs, 8 dp apart. */
private const val CUT_BUTTON_DP: Float = 48f
private const val CUT_GLYPH_DP: Float = 28f
private const val CUT_BUTTON_GAP_DP: Float = 8f
/**
 * The glyphs' red and green by theme, on the viewport's backdrop (E4E4E4 light, 0C0C0C dark): light C62828 (contrast 4.4:1)
 * and 2E7D32 (4.0:1); dark EF5350 (5.6:1) and 66BB6A (8.3:1).
 */
private const val CUT_RED_LIGHT: Long = 0xFFC62828
private const val CUT_GREEN_LIGHT: Long = 0xFF2E7D32
private const val CUT_RED_DARK: Long = 0xFFEF5350
private const val CUT_GREEN_DARK: Long = 0xFF66BB6A
/**
 * The back gesture takes drags that start at the left and right edges: keep it off the handles there, each handle's strip
 * from the screen edge to past its target, at most 180 dp a side (AGENTS.md; [HandlePlacement.exclusions]).
 */
@Composable
private fun BoxScope.EdgeExclusions(handles: List<JoinHandle>) {
    val d = LocalDensity.current
    val half = with(d) { (HandlePlacement.TOUCH_RADIUS_DP).dp.toPx() }.toDouble()
    val cap = with(d) { EXCLUSION_CAP_DP.dp.toPx() }.toDouble()
    val gestures = WindowInsets.systemGestures
    val zone = max(gestures.getLeft(d, LayoutDirection.Ltr), gestures.getRight(d, LayoutDirection.Ltr)).toDouble()
    // The window's left and right edges in this box's px (the box fills the viewport).
    var edges by remember { mutableStateOf(0.0 to Double.NaN) }
    // The viewport in its own px: only handles on screen spend the allowance (review round 1, finding 6).
    var view by remember { mutableStateOf<RectD?>(null) }
    Box(
        Modifier.matchParentSize().onGloballyPositioned { c ->
            val x = c.positionInWindow().x.toDouble()
            val w = c.findRootCoordinates().size.width.toDouble()
            val next = -x to (w - x)
            if (next != edges) edges = next
            val v = RectD(0.0, 0.0, c.size.width.toDouble(), c.size.height.toDouble())
            if (v != view) view = v
        },
    )
    val shown = view
    if (edges.second.isNaN() || zone <= 0.0 || shown == null) return
    for (r in HandlePlacement.exclusions(handles, edges.first, edges.second, zone, half, cap, shown)) {
        Box(
            Modifier
                .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                .size(with(d) { r.width.toFloat().toDp() }, with(d) { r.height.toFloat().toDp() })
                .systemGestureExclusion(),
        )
    }
}

/** The most of one side edge the handles take from the back gesture (the system allows 200 dp, AGENTS.md). */
private const val EXCLUSION_CAP_DP: Float = 180f

/** Turns the arbiter's events into the screen's actions. Main thread. */
internal class GestureController(private val vm: JoinViewModel, private val state: ViewportState) {
    var density: Float = 1f
    var onAdd: () -> Unit = {}
    var onLift: () -> Unit = {}

    /** A cut's drag moved (the loupe asks for its sharper copy); it ended or was cancelled (the loupe lets it go). */
    var onCutMove: () -> Unit = {}
    var onCutEnd: () -> Unit = {}
    private var kind: GestureKind? = null
    private var dragHandle: JoinHandle? = null

    /** The view at the start of a handle drag made while zoomed in: screen px per canvas px, the centre, the canvas. */
    private class Kept(val scale: Double, val centre: Vec2, val size: com.highsierralabs.photobench.core.model.IntSize)
    private var kept: Kept? = null

    /**
     * After a trim made while zoomed in commits, the canvas changes and the viewport refits to it; this puts the zoom back
     * (the same screen px per canvas px) and the centre at the same relative place. A layout button or an undo still refits.
     */
    fun keepZoom(frame: com.highsierralabs.photobench.core.model.IntSize) {
        val k = kept ?: return
        if (vm.cutDrag != null) return
        kept = null
        if (frame == k.size || frame.isEmpty || k.size.isEmpty) return
        val fitScale = state.contentToScreen.sx
        if (!(fitScale > 0.0)) return
        val vp = state.viewportSize
        state.zoomBy((k.scale / fitScale).toFloat(), Offset(vp.width / 2f, vp.height / 2f))
        val want = Vec2(k.centre.x * frame.width / k.size.width, k.centre.y * frame.height / k.size.height)
        val s = state.contentToScreen.sx
        val now = state.centre
        state.panBy(Offset(((now.x - want.x) * s).toFloat(), ((now.y - want.y) * s).toFloat()))
    }

    /** The handles as drawn now, in viewport px: the very list [drawJoin] draws ([shownHandles]), so a handle not drawn is not hit. */
    fun handles(): List<JoinHandle> = shownHandles(vm, vm.display, state.contentToScreen, density)

    /** How many handles have no room on screen now (0 while handles are not shown at all, or a cut is pending). */
    fun dropped(): Int {
        if (!handlesOn(vm) || vm.locked) return 0
        val d = vm.display
        return HandlePlacement.dropped(vm.shown, d.drawn, d.drawnToFrame then state.contentToScreen, density, vm.selectedIndex)
    }

    /**
     * The checkmark (JN-9): the cut goes in as one step. A cut accepted while zoomed in keeps the zoom across its commit
     * (the canvas changes and the viewport refits; [keepZoom] puts the zoom back), as a v1.1 trim made zoomed in did.
     */
    fun applyCut() {
        kept = if (state.isZoomed) Kept(state.contentToScreen.sx, state.centre, vm.layoutOf(vm.committed).canvas) else null
        vm.applyCut()
    }

    fun hit(at: Vec2): Hit {
        if (vm.panel != null) return Hit.Background
        HandlePlacement.nearest(handles(), at, (HandlePlacement.TOUCH_RADIUS_DP * density).toDouble())?.let { return Hit.Handle(it) }
        // A pending cut: only its handle answers; the rest of the canvas only pans the view (JN-9).
        if (vm.locked) return Hit.Background
        val i = cellUnder(at)
        if (i < 0) return Hit.Background
        val doc = vm.shown
        val fill = !vm.swapMode && i == vm.selectedIndex && doc.mode == GridMode.FILL && JoinReducer.hasModes(doc.grid)
        return Hit.Cell(i, fill)
    }

    private fun content(at: Vec2): Vec2 = state.screenToContent(Offset(at.x.toFloat(), at.y.toFloat()))

    /** The cell whose slot is under the viewport point, in the frame layout (no gesture is changing it at a tap). */
    private fun cellUnder(at: Vec2): Int {
        val c = content(at)
        return cellAt(vm.display.frame, c.x.toInt(), c.y.toInt())
    }

    private fun scale(): Double = state.contentToScreen.sx.takeIf { it > 0.0 } ?: 1.0

    fun dispatch(events: List<ArbiterEvent>) {
        for (e in events) when (e) {
            is ArbiterEvent.Start -> start(e)
            is ArbiterEvent.Drag -> drag(e.at)
            is ArbiterEvent.End -> end(e.at)
            ArbiterEvent.Cancel -> cancel()
            is ArbiterEvent.Tap -> tap(e.at)
            // The move hint, once; its timer is the view model's (v1.3 review, finding 4).
            is ArbiterEvent.Pan -> if (e.onCell && !state.isZoomed) vm.flashMoveHint()
        }
    }

    private fun start(e: ArbiterEvent.Start) {
        kind = e.kind
        vm.dragStartAt = e.at
        when (e.kind) {
            GestureKind.HANDLE -> {
                val h = (e.hit as Hit.Handle).handle
                // The floor (R2): the picture keeps at least KEEP_DP on screen at this zoom, and 10% of its side.
                // The same share HandlePlacement's show rule uses, so a handle that is shown has range (review round 1, 5).
                val keep = HandlePlacement.keepCanvasPx(density, scale())
                // The handle's point on the edge as it stands (its centre less the inset), in canvas px: the cut's anchor.
                val onEdge = h.centre - inward(h.edge) * (HandlePlacement.INSET_DP * density).toDouble()
                if (vm.beginCut(h, content(onEdge), keep, density)) {
                    dragHandle = h
                    vm.cutFinger = e.at
                } else {
                    kind = null
                }
            }
            GestureKind.FILL -> {
                val i = (e.hit as Hit.Cell).index
                if (!vm.beginFill(i)) kind = null
            }
            GestureKind.REORDER -> {
                val i = (e.hit as Hit.Cell).index
                vm.lift = Lift(i, e.at, i)
                onLift()
            }
        }
    }

    private fun drag(at: Vec2) {
        val d = at - vm.dragStartAt
        val s = scale()
        when (kind) {
            GestureKind.HANDLE -> {
                val h = dragHandle ?: return
                val delta = if (h.edge == Edge.LEFT || h.edge == Edge.RIGHT) d.x / s else d.y / s
                vm.cutFinger = at
                vm.dragCut(delta)
                onCutMove()
            }
            GestureKind.FILL -> vm.fillDrag?.let { vm.proposal = it.update(d.x / s, d.y / s) }
            GestureKind.REORDER -> vm.lift?.let { vm.lift = it.copy(at = at, target = cellUnder(at)) }
            null -> Unit
        }
    }

    private fun end(at: Vec2) {
        when (kind) {
            // JN-9: the lift leaves the cut pending (X and the checkmark), or nothing when it cuts nothing.
            GestureKind.HANDLE -> {
                // The release position counts (v1.2 review, finding 9): a lift back at the edge with no move there cuts nothing.
                dragHandle?.let { h ->
                    val d = at - vm.dragStartAt
                    val s = scale()
                    vm.dragCut(if (h.edge == Edge.LEFT || h.edge == Edge.RIGHT) d.x / s else d.y / s)
                }
                vm.endCut()
                onCutEnd()
            }
            GestureKind.FILL -> {
                val p = vm.proposal
                vm.fillDrag = null
                if (p != null) vm.commit(p) else vm.proposal = null
            }
            GestureKind.REORDER -> {
                val l = vm.lift
                vm.lift = null
                val target = cellUnder(at)
                if (l != null && target >= 0 && target != l.index) vm.move(l.index, target)
            }
            null -> Unit
        }
        kind = null
        dragHandle = null
    }

    private fun cancel() {
        if (kind == GestureKind.HANDLE) onCutEnd()
        vm.cancelGesture()
        kind = null
        dragHandle = null
    }

    private fun tap(at: Vec2) {
        // A pending cut: taps on the canvas change nothing (no selection, swap or add); the X or the checkmark decide.
        if (vm.locked) return
        if (vm.panel != null) {
            vm.selectSeam(nearestSeam(at))
            return
        }
        val i = cellUnder(at)
        if (vm.swapMode) {
            if (i >= 0) vm.swapWith(i) else vm.cancelSwap()
            return
        }
        if (i >= 0) {
            vm.select(i)
            return
        }
        val c = content(at)
        val frame = vm.display.frame
        val onEmpty = frame.emptySlots.any { c.x >= it.left && c.x < it.right && c.y >= it.top && c.y < it.bottom }
        if (onEmpty && JoinReducer.canAdd(vm.committed)) onAdd() else vm.select(null)
    }

    /** The seam nearest to a viewport point within 32 dp, as an index into vm.panelSeams(). */
    private fun nearestSeam(at: Vec2): Int? {
        val m = state.contentToScreen
        var best: Int? = null
        var bestD = 32.0 * density
        for ((k, s) in vm.panelSeams().withIndex()) {
            val a = m.mapPoint(Vec2(s.x0.toDouble(), s.y0.toDouble()))
            val b = m.mapPoint(Vec2(s.x1.toDouble(), s.y1.toDouble()))
            val d = if (s.vertical) {
                if (at.y < a.y || at.y > b.y) Double.MAX_VALUE else abs(at.x - a.x)
            } else {
                if (at.x < a.x || at.x > b.x) Double.MAX_VALUE else abs(at.y - a.y)
            }
            if (d < bestD) {
                bestD = d
                best = k
            }
        }
        return best
    }
}

/** Whether handles are shown at all: not in swap mode, with the trim panel open, or while a picture is lifted. */
internal fun handlesOn(vm: JoinViewModel): Boolean = !vm.swapMode && vm.panel == null && vm.lift == null

/**
 * The handles on screen, for the draw and the hit test alike (one list: v1.1 fixes, R1). frameToScreen: the viewport's map.
 * With a cut pending (JN-9) only its own handle, on the cut line.
 */
internal fun shownHandles(vm: JoinViewModel, d: Display, frameToScreen: Affine, density: Float): List<JoinHandle> {
    val cut = vm.cut
    if (cut != null) return listOfNotNull(CutGeometry.handle(d.drawn, cut, d.drawnToFrame then frameToScreen, density))
    return if (!handlesOn(vm)) emptyList() else HandlePlacement.place(vm.shown, d.drawn, d.drawnToFrame then frameToScreen, density, vm.selectedIndex)
}

private fun RectD.offset(): Offset = Offset(left.toFloat(), top.toFloat())
private fun RectD.size(): Size = Size(width.toFloat(), height.toFloat())

/** src (source px) onto dst (screen px). */
private fun srcToDst(src: RectD, dst: RectD): Affine {
    val sx = dst.width / src.width
    val sy = dst.height / src.height
    return Affine(sx, 0.0, dst.left - src.left * sx, 0.0, sy, dst.top - src.top * sy)
}

private fun DrawScope.drawPicture(preview: Preview?, src: RectD, dst: RectD) {
    if (dst.isEmpty || src.isEmpty) return
    if (preview == null) {
        drawRect(argbColor(JoinColours.PLACEHOLDER), dst.offset(), dst.size())
        return
    }
    clipRect(dst.left.toFloat(), dst.top.toFloat(), dst.right.toFloat(), dst.bottom.toFloat()) {
        drawIntoCanvas { preview.draw(it.nativeCanvas, srcToDst(src, dst)) }
    }
}

/** A colour that shows on the join's background (for the "+" of an empty slot). */
private fun contrastOn(argb: Int): Color {
    val l = 0.299 * Argb.red(argb) + 0.587 * Argb.green(argb) + 0.114 * Argb.blue(argb)
    return if (l > 140) Color(0xFF5F6368) else Color(0xFFDADCE0)
}

/**
 * The shade of a pending cut (JN-9) on the committed layout, from [frame] (after its `update` and `cut`); nothing when no
 * cut or no shade. Allocates nothing (finding 12).
 */
internal fun DrawScope.drawCutShade(frame: SceneFrame) {
    if (!frame.hasShade) return
    val s = frame.shade
    drawRect(argbColor(JoinColours.CUT_SHADE), Offset(s[0], s[1]), Size(s[2] - s[0], s[3] - s[1]))
}

/** Placement k of [frame]'s picture, or the placeholder while its preview loads; [skip] draws it as the lifted cell's hole. */
private fun DrawScope.drawFramePicture(vm: JoinViewModel, frame: SceneFrame, k: Int, doc: com.highsierralabs.photobench.core.model.JoinDoc, skip: Boolean) {
    val cell = doc.cells.getOrNull(frame.index[k]) ?: return
    val r = frame.rects
    val l = r[4 * k]
    val t = r[4 * k + 1]
    val rr = r[4 * k + 2]
    val b = r[4 * k + 3]
    if (!(rr > l && b > t)) return
    if (skip) {
        drawRect(argbColor(JoinColours.PLACEHOLDER).copy(alpha = 0.35f), Offset(l, t), Size(rr - l, b - t))
        return
    }
    val preview = vm.previews[cell.source.key]
    val map = frame.maps[k]
    if (preview == null || map == null) {
        drawRect(argbColor(JoinColours.PLACEHOLDER), Offset(l, t), Size(rr - l, b - t))
        return
    }
    clipRect(l, t, rr, b) {
        drawIntoCanvas { preview.draw(it.nativeCanvas, map) }
    }
}

/**
 * The join's pictures as the screen draws them, without any of the screen's chrome (no hairline, "+", handles, labels or
 * selection): the background over the canvas, then each picture. The loupe's scene (ED-11); it depends on nothing but
 * [frame]'s map, not on this scope's size. Allocates nothing (finding 12).
 */
internal fun DrawScope.drawJoinPictures(vm: JoinViewModel, frame: SceneFrame) {
    val doc = vm.shown
    val c = frame.canvas
    drawRect(argbColor(doc.background), Offset(c[0], c[1]), Size(c[2] - c[0], c[3] - c[1]))
    for (k in 0 until frame.count) drawFramePicture(vm, frame, k, doc, false)
}

private fun DrawScope.drawJoin(
    vm: JoinViewModel, d: Display, frameToScreen: Affine, density: Float, primary: Color, onPrimary: Color,
    frame: SceneFrame, label: CutLabelText,
) {
    val doc = vm.shown
    frame.update(d.drawn, d.drawnToFrame, frameToScreen)
    val toScreen = frame.toScreen
    val cv = frame.canvas
    drawRect(argbColor(doc.background), Offset(cv[0], cv[1]), Size(cv[2] - cv[0], cv[3] - cv[1]))
    // A hairline just outside the join (T11): a black gap or border on the dark backdrop, or a white one on the light, shows
    // where the join ends. Outside the canvas, so nothing of it is in the picture.
    run {
        val hw = 1f * density
        drawRect(
            Color(0x99808080), Offset(cv[0] - hw / 2, cv[1] - hw / 2),
            Size(cv[2] - cv[0] + hw, cv[3] - cv[1] + hw), style = Stroke(hw),
        )
    }
    val lift = vm.lift
    for (k in 0 until frame.count) drawFramePicture(vm, frame, k, doc, lift != null && lift.index == frame.index[k])
    // Empty slots: background with a "+" that adds a picture.
    if (JoinReducer.canAdd(doc)) {
        val plus = contrastOn(doc.background)
        for (s in d.drawn.emptySlots) {
            val r = toScreen.mapRect(s.toRectD())
            val arm = min(min(r.width, r.height) * 0.18, 20.0 * density).toFloat()
            val c = Offset(r.centerX.toFloat(), r.centerY.toFloat())
            val w = 3f * density
            drawLine(plus, c - Offset(arm, 0f), c + Offset(arm, 0f), w)
            drawLine(plus, c - Offset(0f, arm), c + Offset(0f, arm), w)
        }
    }
    // The cut (JN-9): the part it would remove, shaded on the committed layout from the cell's edge to the cut line.
    val cut = vm.cut
    if (cut != null && frame.cut(cut, 0.0, 0.0)) drawCutShade(frame)
    // The empty-space preview: hatched strips where bands were found.
    vm.panel?.let { panel -> drawBands(vm, panel, d.drawn, toScreen, density, primary) }
    // Selection, or the swap partner to choose.
    val sel = vm.selectedIndex
    if (sel != null && lift == null) {
        val k = slotOf(frame, sel)
        if (k >= 0) {
            val q = frame.rects
            val l = q[4 * k]
            val t = q[4 * k + 1]
            val rw = q[4 * k + 2] - l
            val rh = q[4 * k + 3] - t
            // White outside, the scheme's primary inside: reads on light and dark pictures alike.
            val w = 3f * density
            drawRect(Color.White, Offset(l + w / 2, t + w / 2), Size(rw - w, rh - w), style = Stroke(w))
            drawRect(primary, Offset(l + w * 1.5f, t + w * 1.5f), Size(rw - 3 * w, rh - 3 * w), style = Stroke(w))
        }
    }
    if (lift != null) {
        val byIndex = d.drawn.cells.associateBy { it.index }
        if (lift.target >= 0 && lift.target != lift.index) {
            byIndex[lift.target]?.let { p ->
                val r = toScreen.mapRect(p.slot.toRectD())
                val w = 4f * density
                drawRect(primary, Offset(r.left.toFloat() + w / 2, r.top.toFloat() + w / 2), Size(r.width.toFloat() - w, r.height.toFloat() - w), style = Stroke(w))
            }
        }
        byIndex[lift.index]?.let { p ->
            val cell = doc.cells.getOrNull(lift.index) ?: return@let
            val r = toScreen.mapRect(p.dst.toRectD())
            val w = r.width * 0.9
            val h = r.height * 0.9
            val box = RectD(lift.at.x - w / 2, lift.at.y - h / 2, lift.at.x + w / 2, lift.at.y + h / 2)
            val sh = 6.0 * density
            drawRect(Color.Black.copy(alpha = 0.35f), box.translate(sh, sh).offset(), box.size())
            drawPicture(vm.previews[cell.source.key], p.src, box)
        }
    }
    // Handles: pills hugging the edge they trim, as long as the edge allows; seam pills thinner than end and crop pills.
    val handles = shownHandles(vm, d, frameToScreen, density)
    val dragging = vm.cutDrag != null
    for (h in handles) {
        // A cut's own handle (the only one shown while it is pending) in the scheme's primary; longer while dragged.
        val active = cut != null && cut.cell == h.cell && cut.edge == h.edge
        val long = h.lengthPx.toFloat() + if (active && dragging) 8f * density else 0f
        val thin = (if (h.kind == HandleKind.SEAM && !active) 5.5f else HandlePlacement.PILL_THIN_DP) * density
        val size = if (h.alongVertical) Size(thin, long) else Size(long, thin)
        val tl = Offset(h.centre.x.toFloat() - size.width / 2, h.centre.y.toFloat() - size.height / 2)
        val fill = if (active) primary else if (h.kind == HandleKind.CROP) Color.White else Color(0xFFF1F3F4)
        drawRoundRect(Color.Black.copy(alpha = 0.55f), tl - Offset(density, density), Size(size.width + 2 * density, size.height + 2 * density), CornerRadius(thin))
        drawRoundRect(fill, tl, size, CornerRadius(thin / 2))
    }
    // A label with the cut's amount while its handle is dragged (after the lift the X and the checkmark sit there).
    if (cut != null && dragging) {
        var h: JoinHandle? = null
        for (i in handles.indices) if (handles[i].cell == cut.cell && handles[i].edge == cut.edge) h = handles[i]
        if (h != null) {
            label.set(cut.amount)
            // Clear of the loupe (stranger pass 3, S2): on the other side of the handle from the loupe's centre (last frame's;
            // above it when no loupe is drawn yet), past the pill's end.
            val ly = vm.loupeCentreY
            val reach = (if (h.alongVertical) h.lengthPx.toFloat() / 2f else HandlePlacement.PILL_THIN_DP * density / 2f) + 22f * density
            val below = !ly.isNaN() && ly < h.centre.y
            drawLabel(label, h.centre.x.toFloat(), h.centre.y.toFloat() + if (below) reach else -reach, density, primary, onPrimary)
        }
    }
}

/** The index in [frame] of the placement of cell [index], or -1. */
private fun slotOf(frame: SceneFrame, index: Int): Int {
    for (k in 0 until frame.count) if (frame.index[k] == index) return k
    return -1
}

/** The cut label's Paint, made once (v1.2 review finding 12: it was made every frame of a drag). Main thread. */
private val labelPaint: android.graphics.Paint by lazy(LazyThreadSafetyMode.NONE) {
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER }
}

private fun DrawScope.drawLabel(text: CutLabelText, cx: Float, cy: Float, density: Float, back: Color, fore: Color) {
    val paint = labelPaint
    paint.textSize = 14f * density
    paint.color = fore.toArgb()
    val w = paint.measureText(text.chars, 0, text.length) + 16f * density
    val h = 24f * density
    val x = cx.coerceIn(w / 2, size.width - w / 2)
    val y = cy.coerceIn(h / 2, size.height - h / 2)
    drawRoundRect(back, Offset(x - w / 2, y - h / 2), Size(w, h), CornerRadius(h / 2))
    drawIntoCanvas { c -> c.nativeCanvas.drawText(text.chars, 0, text.length, x, y + 5f * density, paint) }
}

private fun DrawScope.drawBands(vm: JoinViewModel, panel: EmptyPanel, drawn: JoinLayout, toScreen: Affine, density: Float, primary: Color) {
    val doc = vm.shown
    val hatch = argbColor(JoinColours.HATCH)
    val fill = argbColor(JoinColours.HATCH_FILL)
    for (b in panel.bands) {
        val p = drawn.cells.firstOrNull { it.index == b.cell } ?: continue
        val strip = b.sourceStrip(doc) ?: continue
        val dst = toScreen.mapRect(p.dst.toRectD())
        val r = srcToDst(p.src, dst).mapRect(strip).intersect(dst) ?: continue
        val l = r.left.toFloat(); val t = r.top.toFloat(); val rr = r.right.toFloat(); val bb = r.bottom.toFloat()
        clipRect(l, t, rr, bb) {
            drawRect(fill, Offset(l, t), Size(rr - l, bb - t))
            val step = 9f * density
            val w = 2.5f * density
            var k = -(bb - t)
            while (k < rr - l) {
                drawLine(hatch, Offset(l + k, bb), Offset(l + k + (bb - t), t), w)
                k += step
            }
        }
    }
    // The chosen seam.
    val seam = panel.seam?.let { vm.panelSeams().getOrNull(it) } ?: return
    val a = toScreen.mapPoint(Vec2(seam.x0.toDouble(), seam.y0.toDouble()))
    val b = toScreen.mapPoint(Vec2(seam.x1.toDouble(), seam.y1.toDouble()))
    drawLine(primary, Offset(a.x.toFloat(), a.y.toFloat()), Offset(b.x.toFloat(), b.y.toFloat()), 5f * density)
}
