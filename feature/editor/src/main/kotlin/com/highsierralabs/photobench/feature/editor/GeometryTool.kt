package com.highsierralabs.photobench.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.highsierralabs.photobench.ui.common.Loupe
import com.highsierralabs.photobench.ui.common.LoupeDetail
import com.highsierralabs.photobench.ui.common.LoupeLine
import com.highsierralabs.photobench.ui.common.drawLoupe
import com.highsierralabs.photobench.ui.common.primeLoupe
import com.highsierralabs.photobench.ui.common.rememberLoupe
import com.highsierralabs.photobench.ui.common.rememberLoupeDetail
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.R as CommonR
import com.highsierralabs.photobench.ui.common.toolPointerInput
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The crop, rotate, flip and straighten tool (ED-2, ED-3, ED-4), in the TURNED frame. */
object GeometryTool : EditorTool {
    const val ID: String = "geometry"
    override val id: String = ID
    override val icon: Int = BenchIcons.Crop
    override val label: Int = R.string.pb_editor_tool_geometry
    override val frame: ToolFrame = ToolFrame.TURNED

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession {
        val preset = rememberSaveable { mutableStateOf(AspectPreset.FREE.name) }
        return remember(host) { GeometrySession(host, preset) }
    }

    /** The chip's test-tag suffix for each preset. */
    fun tagOf(p: AspectPreset): String = when (p) {
        AspectPreset.FREE -> "free"
        AspectPreset.ORIGINAL -> "original"
        AspectPreset.R1_1 -> "1x1"
        AspectPreset.R4_3 -> "4x3"
        AspectPreset.R3_4 -> "3x4"
        AspectPreset.R3_2 -> "3x2"
        AspectPreset.R2_3 -> "2x3"
        AspectPreset.R16_9 -> "16x9"
        AspectPreset.R9_16 -> "9x16"
    }

    fun labelOf(p: AspectPreset): String = when (p) {
        AspectPreset.FREE -> "Free"
        AspectPreset.ORIGINAL -> "Original"
        AspectPreset.R1_1 -> "1:1"
        AspectPreset.R4_3 -> "4:3"
        AspectPreset.R3_4 -> "3:4"
        AspectPreset.R3_2 -> "3:2"
        AspectPreset.R2_3 -> "2:3"
        AspectPreset.R16_9 -> "16:9"
        AspectPreset.R9_16 -> "9:16"
    }
}

/** Handle targets are 48 dp (plan §10). */
internal val HANDLE_TARGET = 48.dp

internal class GeometrySession(private val host: ToolHost, private val presetName: MutableState<String>) : ToolSession {
    var preset: AspectPreset
        get() = AspectPreset.valueOf(presetName.value)
        set(v) { presetName.value = v.name }

    /** A crop drag is live: the thirds grid shows. */
    var dragging by mutableStateOf(false)
        private set

    /** The dial or a nudge is live: the fine grid shows. */
    var straightening by mutableStateOf(false)
        private set

    /** Counts nudges let go: each one keeps the fine grid up for [GRID_AFTER_NUDGE_MS] more (pre-review fix E-2). */
    private var nudgesDone by mutableIntStateOf(0)

    /** The fine grid stays after a nudge. */
    private var gridLingers by mutableStateOf(false)

    /** A nudge (press, or a held repeat) was let go. */
    fun nudged() {
        nudgesDone++
    }

    private var drag: CropDragSession? = null

    // ---- the crop magnifier (v1.2, ED-11) ----

    /** The editor's picture and painter; null under another host (no loupe there). */
    private val pictures: EditorPictureHost? = host as? EditorPictureHost

    /** The handle whose drag shows the loupe (an edge or a corner), or null. Read in the draw phase only. */
    private var loupeHandle by mutableStateOf<CropHandle?>(null)
    private val fingerX = mutableFloatStateOf(0f)
    private val fingerY = mutableFloatStateOf(0f)

    /** Screen to frame px for the drag in progress (fixed during it: a second finger cancels). */
    private var dragInverse: com.highsierralabs.photobench.core.model.Affine? = null

    /** Set from the overlay's composition. */
    internal var loupe: Loupe? by mutableStateOf(null)
    internal var detail: LoupeDetail? = null

    /** The straightened picture's outline on screen, rebuilt in each draw (no allocation). */
    private val outline = Path()

    /** The box as drawn this frame, for the loupe's scene. */
    private var frameBox = RectD(0.0, 0.0, 0.0, 0.0)

    /** The loupe's scene, made once (PF-3). */
    private val loupeScene: DrawScope.() -> Unit = { drawLoupeScene() }

    private fun startLoupe(handle: CropHandle, p: Offset) {
        if (pictures == null || handle == CropHandle.MOVE) return
        fingerX.floatValue = p.x
        fingerY.floatValue = p.y
        loupeHandle = handle
    }

    private fun moveLoupe(p: Offset) {
        val h = loupeHandle ?: return
        fingerX.floatValue = p.x
        fingerY.floatValue = p.y
        val det = detail ?: return
        val l = loupe ?: return
        val pics = pictures ?: return
        val inv = dragInverse ?: return
        val crop = host.shown.geometry.crop
        val f = inv.mapPoint(Vec2(p.x.toDouble(), p.y.toDouble()))
        val fx = when (h) {
            CropHandle.LEFT, CropHandle.TOP_LEFT, CropHandle.BOTTOM_LEFT -> crop.left
            CropHandle.RIGHT, CropHandle.TOP_RIGHT, CropHandle.BOTTOM_RIGHT -> crop.right
            else -> f.x.coerceIn(crop.left, crop.right)
        }
        val fy = when (h) {
            CropHandle.TOP, CropHandle.TOP_LEFT, CropHandle.TOP_RIGHT -> crop.top
            CropHandle.BOTTOM, CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM_RIGHT -> crop.bottom
            else -> f.y.coerceIn(crop.top, crop.bottom)
        }
        // The committed document: a crop's TURNED pixels do not depend on its crop, so the copy stays good for the drag.
        det.request(host.committed, ToolFrame.TURNED, Vec2(fx, fy), host.frameToScreen.meanScale, l, hostScale = pics.previewScale)
        CropLoupeProbe.detailRequests++
    }

    private fun stopLoupe() {
        loupeHandle = null
        detail?.clear()
    }

    /**
     * The loupe for the handle being dragged, in the overlay's draw phase: focus on the shown crop line at the finger (the
     * edge's point level with the finger, kept on the edge; or the corner), placed by T13's [drawLoupe].
     */
    private fun DrawScope.drawCropLoupe(box: RectD) {
        val h = loupeHandle
        val l = loupe
        if (h == null || l == null || pictures?.preview == null || box.isEmpty) {
            CropLoupeProbe.showing = false
            // No finger down: have the GPU programs of this exact scene compiled off screen once, before the first drag
            // (T13's primeLoupe: the first call does it, every later one returns at once). Only with a picture and a box, so
            // the scene it records draws what a drag will draw (picture, shade).
            if (h == null && l != null && pictures?.preview != null && !box.isEmpty) {
                frameBox = box
                primeLoupe(l, loupeScene)
            }
            return
        }
        val fx = fingerX.floatValue
        val fy = fingerY.floatValue
        val left = box.left.toFloat()
        val top = box.top.toFloat()
        val right = box.right.toFloat()
        val bottom = box.bottom.toFloat()
        val focusX = when (h) {
            CropHandle.LEFT, CropHandle.TOP_LEFT, CropHandle.BOTTOM_LEFT -> left
            CropHandle.RIGHT, CropHandle.TOP_RIGHT, CropHandle.BOTTOM_RIGHT -> right
            else -> fx.coerceIn(left, right)
        }
        val focusY = when (h) {
            CropHandle.TOP, CropHandle.TOP_LEFT, CropHandle.TOP_RIGHT -> top
            CropHandle.BOTTOM, CropHandle.BOTTOM_LEFT, CropHandle.BOTTOM_RIGHT -> bottom
            else -> fy.coerceIn(top, bottom)
        }
        val line = when (h) {
            CropHandle.LEFT, CropHandle.RIGHT -> LoupeLine.Vertical
            CropHandle.TOP, CropHandle.BOTTOM -> LoupeLine.Horizontal
            CropHandle.TOP_LEFT -> CORNER_TOP_LEFT
            CropHandle.TOP_RIGHT -> CORNER_TOP_RIGHT
            CropHandle.BOTTOM_RIGHT -> CORNER_BOTTOM_RIGHT
            else -> CORNER_BOTTOM_LEFT
        }
        frameBox = box
        val c = drawLoupe(l, Offset(fx, fy), Offset(focusX, focusY), line, scene = loupeScene)
        CropLoupeProbe.centreX = c.x
        CropLoupeProbe.centreY = c.y
        CropLoupeProbe.focusX = focusX
        CropLoupeProbe.focusY = focusY
        CropLoupeProbe.fingerX = fx
        CropLoupeProbe.fingerY = fy
        CropLoupeProbe.showing = true
    }

    /**
     * What the crop view draws, without the box line, the handles and the grid: the picture clipped to its outline as the
     * screen paints it, the sharper copy over it where one is held, then the shade outside the box.
     */
    private fun DrawScope.drawLoupeScene() {
        val pics = pictures ?: return
        val preview = pics.preview ?: return
        val m = host.frameToScreen
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val saved = nc.save()
            nc.clipPath(outline.asAndroidPath())
            pics.imaging.paint(nc, host.shown, preview, ToolFrame.TURNED, m)
            detail?.draw(this, m)
            nc.restoreToCount(saved)
        }
        drawCropShade(frameBox, outline)
    }

    /** The box when the drag began: the back-gesture exclusion stays there while a finger is down (no per-frame update). */
    private var dragStartBox = RectD(0.0, 0.0, 0.0, 0.0)

    private fun exclusionBox(): RectD = if (dragging) dragStartBox else boxOnScreen()
    private var dragDoc: EditDoc? = null

    private var turnStart: EditDoc? = null
    private var turnStartTenths = 0
    private var turnTenths = 0

    private val src get() = host.sourceSize

    /** The crop box on screen (viewport px). */
    fun boxOnScreen(): RectD = host.frameToScreen.mapRect(host.shown.geometry.crop)

    // ---- crop drags ----

    fun hitAt(p: Offset, targetPx: Double): CropHandle? = CropHitTest.hit(Vec2(p.x.toDouble(), p.y.toDouble()), boxOnScreen(), targetPx)

    fun beginDrag(p: Offset, targetPx: Double) {
        val handle = hitAt(p, targetPx) ?: return
        val inv = host.frameToScreen.inverse() ?: return
        val doc = host.shown
        dragDoc = doc
        dragStartBox = boxOnScreen()
        dragInverse = inv
        drag = CropDragSession(doc.geometry, src, handle, Vec2(p.x.toDouble(), p.y.toDouble()), inv, preset)
        dragging = true
        startLoupe(handle, p)
    }

    fun dragTo(p: Offset) {
        val d = drag ?: return
        val doc = dragDoc ?: return
        host.propose(doc.copy(geometry = d.move(Vec2(p.x.toDouble(), p.y.toDouble()))))
        moveLoupe(p)
    }

    fun endDrag() {
        val d = drag
        val doc = dragDoc
        drag = null
        dragDoc = null
        dragInverse = null
        dragging = false
        stopLoupe()
        if (d == null || doc == null) return
        host.commit(doc.copy(geometry = d.release()))
    }

    fun cancelDrag() {
        val had = drag != null
        drag = null
        dragDoc = null
        dragInverse = null
        dragging = false
        stopLoupe()
        if (had) host.cancel()
    }

    // ---- straighten ----

    /** The shown angle in tenths; notifies readers only when it changes (not on every crop-drag frame). */
    private val tenthsState = derivedStateOf { StraightenDial.tenthsOf(host.shown.geometry.angleDeg) }
    val shownTenths: Int get() = tenthsState.value
    private val atZeroState = derivedStateOf { tenthsState.value == 0 }

    fun beginTurn() {
        val doc = host.shown
        turnStart = doc
        turnStartTenths = StraightenDial.tenthsOf(doc.geometry.angleDeg)
        turnTenths = turnStartTenths
        straightening = true
    }

    fun dialTo(dxPx: Float, pxPerDegree: Float) = turnTo(StraightenDial.dragToTenths(turnStartTenths, dxPx, pxPerDegree))

    fun nudgeStep(steps: Int) = turnTo(StraightenDial.nudge(turnTenths, steps))

    private fun turnTo(tenths: Int) {
        val doc = turnStart ?: return
        turnTenths = tenths
        host.propose(doc.copy(geometry = straightened(doc.geometry, tenths)))
    }

    fun endTurn() {
        val doc = turnStart
        turnStart = null
        straightening = false
        if (doc == null) return
        if (turnTenths == turnStartTenths) {
            host.cancel()
            return
        }
        host.commit(doc.copy(geometry = GeometryOps.snap(straightened(doc.geometry, turnTenths), src)))
    }

    fun cancelTurn() {
        val had = turnStart != null
        turnStart = null
        straightening = false
        if (had) host.cancel()
    }

    private fun straightened(start: Geometry, tenths: Int): Geometry = GeometryOps.straighten(start, src, StraightenDial.degrees(tenths), preset)

    fun resetAngle() {
        val doc = host.committed
        if (doc.geometry.angleDeg == 0.0) return
        host.commit(doc.copy(geometry = GeometryOps.snap(straightened(doc.geometry, 0), src)))
    }

    // ---- one-step actions ----

    fun choosePreset(p: AspectPreset) {
        preset = p
        val doc = host.committed
        host.commit(doc.copy(geometry = GeometryOps.snap(GeometryOps.applyPreset(doc.geometry, src, p), src)))
    }

    /**
     * A quarter turn. The two scale factors apply to the output's axes after the geometry, so they trade places with the
     * turn (equal factors, the locked case, are unchanged): the turned picture is the same picture turned (R5, ED-3).
     */
    fun turn(clockwise: Boolean) {
        val doc = host.committed
        preset = preset.turned()
        host.commit(doc.copy(geometry = GeometryOps.turn(doc.geometry, src, clockwise), scaleX = doc.scaleY, scaleY = doc.scaleX))
    }

    fun flip(horizontal: Boolean) {
        val doc = host.committed
        host.commit(doc.copy(geometry = GeometryOps.flip(doc.geometry, src, horizontal)))
    }

    /**
     * "Reset crop": the crop, turns, flip and angle back to the start, one step. Every mark keeps its place on the picture; a
     * text mark also comes back upright and unmirrored at its own size, as markup placed it (R1 of the v1.1 fixes, see
     * [CropReset]); the other marks stay as paint on the picture (D-25).
     */
    fun resetAll() {
        preset = AspectPreset.FREE
        host.commit(CropReset.of(host.committed))
    }

    override fun finishPending() = Unit

    // ---- UI ----

    @Composable
    override fun Overlay(modifier: Modifier) {
        val density = LocalDensity.current
        val targetPx = with(density) { HANDLE_TARGET.toPx() }.toDouble()
        val pics = pictures
        if (pics != null) {
            val l = rememberLoupe()
            val d = rememberLoupeDetail(pics.imaging)
            SideEffect {
                loupe = l
                detail = d
            }
        }
        LaunchedEffect(nudgesDone) {
            if (nudgesDone == 0) return@LaunchedEffect
            gridLingers = true
            delay(GRID_AFTER_NUDGE_MS)
            gridLingers = false
        }
        Box(
            modifier
                .fillMaxSize()
                .toolPointerInput(
                    key = this,
                    claim = { p -> hitAt(p, targetPx) != null },
                    onTap = { },
                    onDragStart = { p -> beginDrag(p, targetPx) },
                    onDrag = { p, _ -> dragTo(p) },
                    onDragEnd = { endDrag() },
                    onCancel = { cancelDrag() },
                ),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val m = host.sourceToScreen
                val sz = host.sourceSize
                val w = sz.width.toDouble()
                val h = sz.height.toDouble()
                // One path for the session, rebuilt each frame (PF-3: no allocation here).
                outline.reset()
                outline.moveTo(m.mapX(0.0, 0.0).toFloat(), m.mapY(0.0, 0.0).toFloat())
                outline.lineTo(m.mapX(w, 0.0).toFloat(), m.mapY(w, 0.0).toFloat())
                outline.lineTo(m.mapX(w, h).toFloat(), m.mapY(w, h).toFloat())
                outline.lineTo(m.mapX(0.0, h).toFloat(), m.mapY(0.0, h).toFloat())
                outline.close()
                val box = boxOnScreen()
                drawCropOverlay(box, outline, dragging, straightening || gridLingers)
                // ED-11: the loupe over everything while a handle is dragged.
                drawCropLoupe(box)
            }
            // The left and right screen edges belong to the back gesture: the box's side edges (the corner and edge targets)
            // are excluded from it, three rects a side within the system's 200 dp per edge.
            for (h in EDGE_PARTS) {
                Box(
                    Modifier
                        .layout { measurable, _ ->
                            val r = exclusionRect(exclusionBox(), h, HANDLE_TARGET.toPx() / 2.0, EXCLUSION_CAP.toPx().toDouble())
                            val w = r.width.roundToInt().coerceAtLeast(0)
                            val ht = r.height.roundToInt().coerceAtLeast(0)
                            val p = measurable.measure(Constraints.fixed(w, ht))
                            layout(w, ht) { p.place(0, 0) }
                        }
                        .offset {
                            val r = exclusionRect(exclusionBox(), h, HANDLE_TARGET.toPx() / 2.0, EXCLUSION_CAP.toPx().toDouble())
                            IntOffset(r.left.roundToInt(), r.top.roundToInt())
                        }
                        .systemGestureExclusion(),
                )
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Controls(modifier: Modifier) {
        val probe = LocalEditorProbe.current
        BoxWithConstraints(modifier) {
        // The ruler's row is the width less 4 dp a side (E-3); "0°" goes in the action row only when the nudges sit beside it.
        val beside = StraightenDial.nudgesBeside((maxWidth - 8.dp).value)
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Wrapped, not scrolled (T11): a scrolled row hid 9:16 past the edge with nothing to say it was there.
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val current = preset
                for (p in AspectPreset.entries) {
                    FilterChip(
                        selected = p == current,
                        onClick = { choosePreset(p) },
                        label = { Text(GeometryTool.labelOf(p)) },
                        modifier = Modifier.testTag("pb.geometry.preset.${GeometryTool.tagOf(p)}"),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                val ruler: @Composable (Modifier) -> Unit = { m ->
                    StraightenRuler(
                        modifier = m
                            .fillMaxWidth()
                            .height(40.dp)
                            .testTag("pb.geometry.dial")
                            .onGloballyPositioned { if (probe != null) probe.dialInWindow = it.boundsInWindow() },
                    )
                }
                if (beside) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        NudgeButton("-0.1", stringResource(R.string.pb_geometry_nudge_minus), "pb.geometry.nudgeMinus", -1)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            AngleLabel()
                            ruler(Modifier)
                        }
                        NudgeButton("+0.1", stringResource(R.string.pb_geometry_nudge_plus), "pb.geometry.nudgePlus", 1)
                    }
                } else {
                    // Too narrow for the buttons beside a ruler that shows -15 and +15 (phone landscape's side panel): the
                    // buttons and the angle above, the ruler the whole width under them (E-3).
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            NudgeButton("-0.1", stringResource(R.string.pb_geometry_nudge_minus), "pb.geometry.nudgeMinus", -1)
                            // The narrow panel's action row has no room for "0°" beside "Reset crop": it sits by the angle.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AngleLabel()
                                ZeroAngleButton()
                            }
                            NudgeButton("+0.1", stringResource(R.string.pb_geometry_nudge_plus), "pb.geometry.nudgePlus", 1)
                        }
                        ruler(Modifier)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ActionIcon(BenchIcons.RotateLeft, stringResource(R.string.pb_geometry_rotate_left), "pb.geometry.rotateLeft") { turn(false) }
                ActionIcon(BenchIcons.RotateRight, stringResource(R.string.pb_geometry_rotate_right), "pb.geometry.rotateRight") { turn(true) }
                ActionIcon(BenchIcons.FlipHorizontal, stringResource(R.string.pb_geometry_flip_h), "pb.geometry.flipH") { flip(true) }
                ActionIcon(BenchIcons.FlipVertical, stringResource(R.string.pb_geometry_flip_v), "pb.geometry.flipV") { flip(false) }
                if (beside) ZeroAngleButton()
                // Not the top bar's Reset (everything, ED-9): this one is the crop and turn only (v1.1 polish, report 2.3).
                val resetDescription = stringResource(R.string.pb_geometry_reset_all)
                TextButton(
                    onClick = { resetAll() },
                    modifier = Modifier.testTag("pb.geometry.reset").semantics { contentDescription = resetDescription },
                ) {
                    Icon(painterResource(BenchIcons.Reset), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.pb_geometry_reset_crop))
                }
            }
        }
        }
    }

    /**
     * "0°": sets the angle back to 0 and nothing more (it does not find the horizon: report 2.4, was "Level" after E-1);
     * disabled while the angle is 0.
     */
    @Composable
    private fun ZeroAngleButton() {
        val description = stringResource(R.string.pb_geometry_reset_angle)
        TextButton(
            onClick = { resetAngle() },
            enabled = !atZeroState.value,
            modifier = Modifier.testTag("pb.geometry.resetAngle").semantics { contentDescription = description },
        ) {
            Text(stringResource(R.string.pb_geometry_level))
        }
    }

    @Composable
    private fun ActionIcon(icon: Int, description: String, tag: String, onClick: () -> Unit) {
        IconButton(onClick = onClick, modifier = Modifier.testTag(tag)) {
            Icon(painterResource(icon), description)
        }
    }

    /** One step on press, then repeats every 80 ms after 400 ms; one commit on release. */
    @Composable
    private fun NudgeButton(text: String, description: String, tag: String, step: Int) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(width = 56.dp, height = 40.dp)
                .testTag(tag)
                .semantics {
                    role = Role.Button
                    contentDescription = description
                    onClick { beginTurn(); nudgeStep(step); endTurn(); nudged(); true }
                }
                .pointerInput(step) {
                    detectTapGestures(onPress = {
                        beginTurn()
                        nudgeStep(step)
                        coroutineScope {
                            val repeat = launch {
                                delay(400)
                                while (true) {
                                    nudgeStep(step)
                                    delay(80)
                                }
                            }
                            tryAwaitRelease()
                            repeat.cancel()
                        }
                        endTurn()
                        nudged()
                    })
                },
        ) {
            Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.labelLarge) }
        }
    }

    @Composable
    private fun AngleLabel() {
        // Its own scope: a dial drag recomposes this text only.
        Text(StraightenDial.label(shownTenths), style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("pb.geometry.angle"))
    }

    /** The ruler: one tick a degree, a longer one every 5, labels every 15; it follows the finger. Reads the angle in draw. */
    @Composable
    private fun StraightenRuler(modifier: Modifier) {
        val density = LocalDensity.current
        val pxPerDegree = with(density) { StraightenDial.DP_PER_DEGREE.dp.toPx() }
        val measurer = rememberTextMeasurer()
        val tickColour = MaterialTheme.colorScheme.onSurfaceVariant
        val accent = MaterialTheme.colorScheme.primary
        val labelStyle = TextStyle(color = tickColour, fontSize = 10.sp)
        var startX by remember { mutableStateOf(0f) }
        Canvas(
            modifier
                .toolPointerInput(
                    key = this,
                    claim = { true },
                    onTap = { },
                    onDragStart = { p -> startX = p.x; beginTurn() },
                    onDrag = { p, _ -> dialTo(p.x - startX, pxPerDegree) },
                    onDragEnd = { endTurn() },
                    onCancel = { cancelTurn() },
                ),
        ) {
            val cx = size.width / 2f
            val value = shownTenths / 10f
            val small = 8.dp.toPx()
            val long = 14.dp.toPx()
            val base = size.height
            for (d in -45..45) {
                val x = cx + (d - value) * pxPerDegree
                if (x < -20f || x > size.width + 20f) continue
                val isLong = d % 5 == 0
                drawLine(
                    color = tickColour.copy(alpha = if (isLong) 0.9f else 0.5f),
                    start = Offset(x, base - (if (isLong) long else small)),
                    end = Offset(x, base),
                    strokeWidth = if (isLong) 1.5.dp.toPx() else 1.dp.toPx(),
                )
                if (d % 15 == 0) {
                    val layout = measurer.measure(if (d > 0) "+$d" else "$d", labelStyle)
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, 0f))
                }
            }
            drawLine(accent, Offset(cx, base - 22.dp.toPx()), Offset(cx, base), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }

    companion object {
        /** Left and right side, parts 0 (top), 1 (middle), 2 (bottom). */
        private val EDGE_PARTS = listOf(0, 1, 2, 3, 4, 5)
        private val EXCLUSION_CAP = 180.dp

        /** How long the fine grid stays after a nudge is let go (E-2). */
        const val GRID_AFTER_NUDGE_MS: Long = 1000

        /** The loupe's corner lines, along the crop's two edges from each corner (made once). */
        private val CORNER_TOP_LEFT = LoupeLine.Corner(1, 1)
        private val CORNER_TOP_RIGHT = LoupeLine.Corner(-1, 1)
        private val CORNER_BOTTOM_RIGHT = LoupeLine.Corner(-1, -1)
        private val CORNER_BOTTOM_LEFT = LoupeLine.Corner(1, -1)

        /**
         * Part [part] of the exclusion along one side edge of [b]: the side's targets span top - half .. bottom + half; within
         * [cap] that span is cut in three; beyond it, the two corner targets and the middle of what the cap leaves.
         */
        fun exclusionRect(b: RectD, part: Int, half: Double, cap: Double): RectD {
            val x = if (part < 3) b.left else b.right
            val top = b.top - half
            val bottom = b.bottom + half
            val span = bottom - top
            val i = part % 3
            val (y0, y1) = if (span <= cap) {
                (top + span * i / 3.0) to (top + span * (i + 1) / 3.0)
            } else {
                when (i) {
                    0 -> top to (top + 2 * half)
                    2 -> (bottom - 2 * half) to bottom
                    else -> {
                        val m = (cap - 4 * half).coerceAtLeast(0.0) / 2.0
                        (b.centerY - m) to (b.centerY + m)
                    }
                }
            }
            return RectD(x - half, y0, x + half, y1)
        }
    }
}

private val Light = Color(0xFFFFFFFF)
private val Shade = Color(0x99000000)
private val Scrim = Color(0x80000000)

/** A 50% scrim over the picture outside the box (the backdrop around the picture is left as it is). */
internal fun DrawScope.drawCropShade(b: RectD, picture: Path) {
    if (b.isEmpty) return
    clipRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), ClipOp.Difference) { drawPath(picture, Scrim) }
}

/** The dimmed outside, the box, the corner marks and edge bars, and the thirds or fine grid. */
internal fun DrawScope.drawCropOverlay(b: RectD, picture: Path, thirds: Boolean, fine: Boolean) {
    if (b.isEmpty) return
    val l = b.left.toFloat()
    val t = b.top.toFloat()
    val r = b.right.toFloat()
    val btm = b.bottom.toFloat()
    drawCropShade(b, picture)

    val hair = 1.dp.toPx()
    if (thirds || fine) {
        val lines = if (fine) {
            // Every 1/8 of the shorter side, upright.
            val step = minOf(r - l, btm - t) / 8f
            val xs = generateSequence(l + step) { it + step }.takeWhile { it < r - 0.5f }.toList()
            val ys = generateSequence(t + step) { it + step }.takeWhile { it < btm - 0.5f }.toList()
            xs to ys
        } else {
            listOf(l + (r - l) / 3f, l + 2f * (r - l) / 3f) to listOf(t + (btm - t) / 3f, t + 2f * (btm - t) / 3f)
        }
        val gridColour = Light.copy(alpha = if (fine) 0.55f else 0.7f)
        for (x in lines.first) {
            drawLine(Shade.copy(alpha = 0.35f), Offset(x + hair, t), Offset(x + hair, btm), hair)
            drawLine(gridColour, Offset(x, t), Offset(x, btm), hair)
        }
        for (y in lines.second) {
            drawLine(Shade.copy(alpha = 0.35f), Offset(l, y + hair), Offset(r, y + hair), hair)
            drawLine(gridColour, Offset(l, y), Offset(r, y), hair)
        }
    }

    // The box: 2 dp white with a 1 dp dark outline on each side.
    drawRect(Shade, Offset(l, t), Size(r - l, btm - t), style = Stroke(4.dp.toPx()))
    drawRect(Light, Offset(l, t), Size(r - l, btm - t), style = Stroke(2.dp.toPx()))

    // Corner L-marks (24 dp, 4 dp thick) and edge bars, just outside the box line.
    val arm = minOf(24.dp.toPx(), (r - l) / 2.5f, (btm - t) / 2.5f)
    val thick = 4.dp.toPx()
    val o = thick / 2f - hair
    fun mark(a: Offset, bb: Offset) {
        drawLine(Shade, a, bb, thick + 2 * hair, cap = StrokeCap.Square)
        drawLine(Light, a, bb, thick, cap = StrokeCap.Square)
    }
    mark(Offset(l - o, t - o), Offset(l - o + arm, t - o)); mark(Offset(l - o, t - o), Offset(l - o, t - o + arm))
    mark(Offset(r + o, t - o), Offset(r + o - arm, t - o)); mark(Offset(r + o, t - o), Offset(r + o, t - o + arm))
    mark(Offset(r + o, btm + o), Offset(r + o - arm, btm + o)); mark(Offset(r + o, btm + o), Offset(r + o, btm + o - arm))
    mark(Offset(l - o, btm + o), Offset(l - o + arm, btm + o)); mark(Offset(l - o, btm + o), Offset(l - o, btm + o - arm))
    val bar = minOf(24.dp.toPx(), (r - l) / 4f, (btm - t) / 4f) / 2f
    val mx = (l + r) / 2f
    val my = (t + btm) / 2f
    mark(Offset(mx - bar, t - o), Offset(mx + bar, t - o))
    mark(Offset(mx - bar, btm + o), Offset(mx + bar, btm + o))
    mark(Offset(l - o, my - bar), Offset(l - o, my + bar))
    mark(Offset(r + o, my - bar), Offset(r + o, my + bar))
}
