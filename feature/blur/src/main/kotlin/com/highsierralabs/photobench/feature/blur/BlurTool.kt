package com.highsierralabs.photobench.feature.blur

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.ColourRow
import com.highsierralabs.photobench.ui.common.CoverPalette
import com.highsierralabs.photobench.ui.common.ToolPlacement
import com.highsierralabs.photobench.ui.common.toolPlacement
import com.highsierralabs.photobench.ui.common.toolPointerInput
import com.highsierralabs.photobench.ui.common.R as CommonR
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** The blur tool (BL-1 to BL-8): T10 puts it in the editor's row of tools. Frame OUTPUT, as Markup's. */
fun blurTool(): EditorTool = BlurTool

/** Test tags (resource ids) of the tool; plans/T15-blur.md "As built" lists them. */
object BlurTags {
    fun kind(k: CoverKind): String = "pb.blur.kind." + k.name.lowercase(Locale.ROOT)
    fun effect(e: EffectKind): String = "pb.blur.effect." + e.name.lowercase(Locale.ROOT)
    const val STRENGTH: String = "pb.blur.strength"
    const val COLOUR_PREFIX: String = "pb.blur.colour."
    const val SIZE: String = "pb.blur.size"
    const val LENGTH: String = "pb.blur.length"
    const val DELETE: String = "pb.blur.delete"
    const val DONE: String = "pb.blur.done"

    /** BL-7's line. */
    const val CAUTION: String = "pb.blur.caution"
    const val HINT: String = "pb.blur.hint"

    /** The line shown over the picture for a moment. */
    const val NOTICE: String = "pb.blur.notice"

    /** A node over the selected area's bounds on the screen; there only while an area is selected. */
    const val SELECTION: String = "pb.blur.selection"

    /** A node over the rotate handle's touch area, centred on its knob. */
    const val ROTATE_HANDLE: String = "pb.blur.rotateHandle"
}

/** Where the overlay sits in the window, and the session while it is in the composition, for the debug host and the device cases (same process). */
internal object BlurProbe {
    @Volatile var overlayOrigin: Offset = Offset.Zero
    @Volatile var session: BlurSession? = null
}

/** The kind, effect, strength and colour chosen last in this process. */
internal val LastBlur = BlurMemory()

internal object BlurTool : EditorTool {
    override val id: String = "blur"
    override val icon: Int = BenchIcons.Blur
    override val label: Int = R.string.pb_blur_tool
    override val frame: ToolFrame = ToolFrame.OUTPUT

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession {
        val holder = rememberSaveable(saver = BlurStateHolder.Saver, key = "pb.blur.state") { BlurStateHolder(LastBlur.last) }
        val density = LocalDensity.current.density
        val session = remember(host, holder) { BlurSession(host, holder) }
        session.density = density.toDouble()
        LaunchedEffect(session) {
            snapshotFlow { host.committed }.collect { session.interaction.onCommittedChanged(it) }
        }
        // A rotation in the middle of a gesture or a slide: the host outlives this session, and so would its proposal.
        DisposableEffect(session) {
            BlurProbe.session = session
            onDispose {
                session.finishPending()
                // The session reaches the editor's view model; a newer session's place in the probe is left alone.
                if (BlurProbe.session === session) BlurProbe.session = null
            }
        }
        return session
    }
}

@Stable
internal class BlurStateHolder(initial: BlurState) : BlurStateStore {
    override var state: BlurState by mutableStateOf(initial)

    companion object {
        val Saver: Saver<BlurStateHolder, Any> = Saver(
            save = { BlurStateCodec.encode(it.state) },
            restore = { BlurStateHolder(BlurStateCodec.decode(it as ArrayList<*>) ?: BlurState()) },
        )
    }
}

/** Each area's outline in source px, worked out again only when the area changes (CoverGeometry keeps nothing). */
private class OutlineCache {
    private val kept = HashMap<Long, Pair<Cover, List<Vec2>>>()

    fun of(c: Cover): List<Vec2> {
        val k = kept[c.id]
        if (k != null && k.first == c) return k.second
        return CoverGeometry.sourceOutline(c).also { kept[c.id] = c to it }
    }

    fun keepOnly(covers: List<Cover>) {
        if (kept.size > covers.size) kept.keys.retainAll(covers.mapTo(HashSet()) { it.id })
    }
}

@Stable
internal class BlurSession(private val host: ToolHost, private val holder: BlurStateHolder) : ToolSession {
    var density: Double = 1.0
    val interaction = BlurInteraction(host, holder, LastBlur) { density }
    private val outlines = OutlineCache()

    override fun finishPending() = interaction.finishPending()

    private fun v(o: Offset) = Vec2(o.x.toDouble(), o.y.toDouble())
    private fun o(p: Vec2) = Offset(p.x.toFloat(), p.y.toFloat())

    // ------------------------------------------------------------------ over the picture

    private fun pathOf(points: List<Vec2>, m: Affine, closed: Boolean): Path = Path().apply {
        points.forEachIndexed { i, p ->
            val x = m.mapX(p.x, p.y).toFloat()
            val y = m.mapY(p.x, p.y).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        if (closed) close()
    }

    /** A light line on a dark one, so that it shows on any picture. */
    private fun DrawScope.outline(path: Path, width: Float, dash: PathEffect? = null, strength: Float = 1f) {
        drawPath(path, Shadow.copy(alpha = Shadow.alpha * strength), style = Stroke(width * 2.4f, join = StrokeJoin.Round))
        drawPath(path, Ring.copy(alpha = strength), style = Stroke(width, join = StrokeJoin.Round, pathEffect = dash))
    }

    private fun DrawScope.drawOverlay() {
        val ix = interaction
        val s = host.sourceToScreen
        val covers = host.shown.covers
        outlines.keepOnly(covers)
        val selected = if (ix.isDrawing) null else ix.selectedShown()
        for (c in covers) if (c.id != selected?.id) outline(pathOf(outlines.of(c), s, true), 1.dp.toPx(), strength = 0.65f)
        if (selected != null) {
            val line = 1.75.dp.toPx()
            val points = outlines.of(selected)
            outline(pathOf(points, s, true), line, PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))
            ix.knobOn(selected)?.let { knob ->
                val foot = o(BlurGeometry.nearestOnOutline(points.map { s.mapPoint(it) }, knob))
                val c = o(knob)
                val r = BlurInteraction.KNOB_DP.toFloat().dp.toPx()
                drawLine(Shadow, foot, c, strokeWidth = line * 2.2f)
                drawLine(Ring, foot, c, strokeWidth = line)
                drawCircle(Shadow, radius = r + line * 1.2f, center = c)
                drawCircle(Ring, radius = r, center = c)
            }
        }
        val drawn = ix.drawnOutline()
        if (drawn != null && drawn.size >= 2) {
            // How it will close: the straight way back to where it began.
            val back = Path().apply { moveTo(o(drawn.last()).x, o(drawn.last()).y); lineTo(o(drawn.first()).x, o(drawn.first()).y) }
            outline(back, 1.25.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())), 0.8f)
            val path = pathOf(drawn, Affine.IDENTITY, false)
            val line = 2.5.dp.toPx()
            drawPath(path, Shadow, style = Stroke(line * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Ring, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    /**
     * The part of a side edge where a drag is this tool's and not the back gesture's; the system honours at most 200 dp a
     * side, so it goes where it is needed most: round the rotate handle when that is near the edge, else over the selected
     * area where it reaches the edge, else over the middle of the picture.
     */
    private fun edgeStrip(w: Float, h: Float, px: Float, left: Boolean): Rect {
        val ix = interaction
        fun strip(cy: Float, half: Float, wide: Float): Rect {
            val y = cy.coerceIn(0f, h)
            return if (left) Rect(0f, y - half, wide, y + half) else Rect(w - wide, y - half, w, y + half)
        }
        val knob = ix.handle()?.let { o(it) }
        if (knob != null) {
            val gap = if (left) knob.x else w - knob.x
            if (gap <= 64 * px) return strip(knob.y, 90 * px, maxOf(40 * px, gap + BlurInteraction.TOUCH_DP.toFloat() * px))
        }
        val picture = ix.pictureOnScreen()
        val c = ix.selectedCover()
        val b = if (c != null) host.sourceToScreen.mapRect(CoverGeometry.bounds(c)) else null
        val near = b != null && (if (left) b.left < 40 * px else b.right > w - 40 * px)
        val top = (if (near) b!!.top else picture.top).toFloat().coerceIn(0f, h)
        val bottom = (if (near) b!!.bottom else picture.bottom).toFloat().coerceIn(0f, h)
        return strip((top + bottom) / 2, minOf((bottom - top) / 2, 100 * px), 40 * px)
    }

    /** A node placed in the layout phase over [rect] (px, in the overlay), so moving it composes nothing. */
    private fun Modifier.over(rect: (w: Float, h: Float) -> Rect?): Modifier = layout { m, c ->
        val w = if (c.hasBoundedWidth) c.maxWidth else 0
        val h = if (c.hasBoundedHeight) c.maxHeight else 0
        val r = rect(w.toFloat(), h.toFloat()) ?: Rect.Zero
        val p = m.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(0), r.height.roundToInt().coerceAtLeast(0)))
        layout(w, h) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
    }

    @Composable
    override fun Overlay(modifier: Modifier) {
        val ix = interaction
        val px = LocalDensity.current.density
        // Read through derived states: the host's document changes on every frame of a drag, these do not.
        val selectedKind by remember(this) { derivedStateOf { ix.selectedCover()?.kind } }
        Box(
            modifier
                .onGloballyPositioned { BlurProbe.overlayOrigin = it.positionInWindow() }
                .toolPointerInput(
                    key = host,
                    claim = { ix.claim(v(it)) },
                    onTap = { ix.tap(v(it)) },
                    onDragStart = { ix.dragStart(v(it)) },
                    onDrag = { p, past -> ix.drag(v(p), past.map { v(it) }) },
                    onDragEnd = { ix.dragEnd() },
                    onCancel = { ix.cancel() },
                    startImmediately = ix.startImmediately,
                ),
        ) {
            Canvas(Modifier.fillMaxSize()) { drawOverlay() }
            val kind = selectedKind
            if (kind != null || holder.state.kind == CoverKind.FREEHAND) {
                Box(Modifier.over { w, h -> edgeStrip(w, h, px, left = true) }.systemGestureExclusion())
                Box(Modifier.over { w, h -> edgeStrip(w, h, px, left = false) }.systemGestureExclusion())
            }
            if (kind != null) {
                val area = stringResource(R.string.pb_blur_selected_area, stringResource(kindLabel(kind)))
                Box(
                    Modifier
                        .over { w, h ->
                            ix.selectedCover()?.let { c ->
                                val b = host.sourceToScreen.mapRect(CoverGeometry.bounds(c))
                                Rect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat()).intersect(Rect(0f, 0f, w, h))
                            }
                        }
                        .semantics { contentDescription = area }
                        .testTag(BlurTags.SELECTION),
                )
                val turn = stringResource(R.string.pb_blur_rotate)
                Box(
                    Modifier
                        .over { _, _ -> ix.handle()?.let { Rect(o(it), BlurInteraction.TOUCH_DP.toFloat() * px) } }
                        .semantics { contentDescription = turn }
                        .testTag(BlurTags.ROTATE_HANDLE),
                )
            }
            Notice(Modifier.align(Alignment.TopCenter))
        }
    }

    @Composable
    private fun Notice(modifier: Modifier) {
        val ix = interaction
        val count = ix.noticeCount
        LaunchedEffect(count) {
            if (count > 0) {
                delay(NOTICE_MS)
                ix.clearNotice()
            }
        }
        val text = when (ix.notice ?: return) {
            BlurNotice.TOO_SMALL -> R.string.pb_blur_notice_too_small
            BlurNotice.DRAW_ROUND -> R.string.pb_blur_notice_draw_round
        }
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = modifier
                .padding(12.dp)
                .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(BlurTags.NOTICE),
        )
    }

    // ------------------------------------------------------------------ the controls

    /**
     * One height in every state, so that the picture does not move when an area is placed or selected: the kinds, or Delete
     * and Done; the effects; Strength or the colours; BL-7's line; Size; Length and a line of hint, or a longer hint. With
     * nothing selected all below BL-7's line is one hint. Beside the picture in a short window (a phone on its side) the rows
     * are closer, so that Length, the last of them, is in sight without scrolling (T11).
     */
    @Composable
    override fun Controls(modifier: Modifier) {
        val ix = interaction
        val p by remember(this) { derivedStateOf { ix.panel() } }
        val short = shortBeside()
        val row = if (short) SHORT_ROW else ROW
        Column(modifier.padding(vertical = if (short) 1.dp else 2.dp)) {
            Box(Modifier.fillMaxWidth().height(if (short) SHORT_KIND_ROW else KIND_ROW).padding(horizontal = SIDE), contentAlignment = Alignment.Center) {
                if (p.selected) ActionRow(onDelete = { ix.delete() }, onDone = { ix.done() }) else FontScaleUpTo(1.05f) { KindRow(p.kind) { ix.setKind(it) } }
            }
            Box(Modifier.fillMaxWidth().height(row).padding(horizontal = SIDE), contentAlignment = Alignment.Center) {
                FontScaleUpTo(1.3f) { EffectRow(p.style.effect) { ix.setEffect(it) } }
            }
            if (p.style.effect == EffectKind.SOLID) {
                // In line with the rows above and below it; nine colours on one line in the 360 dp side panel too.
                ColourRow(
                    CoverPalette, p.style.colour, { ix.setColour(it) },
                    Modifier.fillMaxWidth().then(if (short) Modifier.height(row) else Modifier).padding(horizontal = SIDE),
                    tagPrefix = BlurTags.COLOUR_PREFIX, minCell = 36.dp,
                )
            } else {
                val range = (Limits.COVER_STRENGTH_MAX - Limits.COVER_STRENGTH_MIN).toDouble()
                SliderRow(
                    stringResource(R.string.pb_blur_strength), p.style.strength.toString(), (p.style.strength - Limits.COVER_STRENGTH_MIN) / range,
                    BlurTags.STRENGTH, { ix.setStrength(Limits.COVER_STRENGTH_MIN + (it * range).roundToInt()) }, { ix.sliderFinished() }, row,
                )
            }
            Text(
                stringResource(R.string.pb_blur_caution),
                // Set a little closer than bodySmall is, which keeps it on one line in the side panel.
                style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.1.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = SIDE + 4.dp, vertical = if (short) 1.dp else 2.dp).testTag(BlurTags.CAUTION),
            )
            if (!p.selected) {
                Hint(if (p.kind == CoverKind.FREEHAND) R.string.pb_blur_hint_freehand else R.string.pb_blur_hint_shape, 3, Modifier.height(row * 2 + if (short) 0.dp else HINT_ROW))
            } else {
                val (min, max) = p.sizeLeast to Limits.COVER_MAX_SIZE_SHARE
                SliderRow(
                    stringResource(R.string.pb_blur_size), outOf100(BlurGeometry.toSlider(p.sizeShare, min, max)), BlurGeometry.toSlider(p.sizeShare, min, max),
                    BlurTags.SIZE, { ix.setSize(BlurGeometry.fromSlider(it, min, max)) }, { ix.sliderFinished() }, row,
                )
                if (BlurGeometry.hasLength(p.kind)) {
                    val (lo, hi) = Limits.COVER_MIN_LENGTH to Limits.COVER_MAX_LENGTH
                    SliderRow(
                        stringResource(R.string.pb_blur_length), String.format(Locale.ROOT, "%.1fx", p.length), BlurGeometry.toSlider(p.length, lo, hi),
                        BlurTags.LENGTH, { ix.setLength((BlurGeometry.fromSlider(it, lo, hi) * 10).roundToInt() / 10.0) }, { ix.sliderFinished() }, row,
                    )
                    if (short) Spacer(Modifier.height(6.dp)) // the hint starts below the fold, not across it
                    Hint(R.string.pb_blur_hint_selected_short, 1, Modifier.height(HINT_ROW), MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.1.sp))
                } else {
                    Hint(R.string.pb_blur_hint_selected, 2, Modifier.height(row + if (short) 0.dp else HINT_ROW))
                }
            }
        }
    }

    /** The panel is beside the picture and the window is short: a phone on its side. The picture is then not above the panel,
     * so rows of another height do not move it. */
    @Composable
    private fun shortBeside(): Boolean {
        val window = LocalWindowInfo.current.containerSize
        return with(LocalDensity.current) {
            val h = window.height.toDp().value
            h < SHORT_WINDOW_DP && toolPlacement(window.width.toDp().value, h) == ToolPlacement.BESIDE
        }
    }

    @Composable
    private fun Hint(text: Int, lines: Int, modifier: Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
        Box(modifier.fillMaxWidth().padding(horizontal = SIDE + 4.dp), contentAlignment = Alignment.CenterStart) {
            Text(
                stringResource(text), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag(BlurTags.HINT),
            )
        }
    }

    /** "Name value" and a slider over 0..1 on one line. */
    @Composable
    private fun SliderRow(name: String, value: String, at: Double, tag: String, onChange: (Double) -> Unit, onFinished: () -> Unit, height: Dp) {
        val large = LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth().height(height).padding(horizontal = SIDE + 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$name $value", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(if (large > 1.3f) 104.dp * minOf(large, 1.5f) else 104.dp),
            )
            Slider(
                value = at.toFloat(),
                onValueChange = { onChange(it.toDouble()) },
                onValueChangeFinished = onFinished,
                modifier = Modifier.weight(1f).semantics { contentDescription = name; stateDescription = value }.testTag(tag),
            )
        }
    }

    /** The names in a row of equal buttons grow with the font only as far as they fit: past that a letter was cut off (T11). */
    @Composable
    private fun FontScaleUpTo(most: Float, content: @Composable () -> Unit) {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides if (d.fontScale > most) Density(d.density, most) else d, content = content)
    }

    @Composable
    private fun ActionRow(onDelete: () -> Unit, onDone: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f).testTag(BlurTags.DELETE)) {
                Icon(painterResource(BenchIcons.Delete), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(CommonR.string.pb_delete), maxLines = 1)
            }
            FilledTonalButton(onClick = onDone, modifier = Modifier.weight(1f).testTag(BlurTags.DONE)) {
                Icon(painterResource(BenchIcons.Check), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(CommonR.string.pb_done), maxLines = 1)
            }
        }
    }

    /** Six kinds, each an icon over its name: side by side the names do not fit a phone's width. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun KindRow(kind: CoverKind, onPick: (CoverKind) -> Unit) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            CoverKind.entries.forEachIndexed { i, k ->
                SegmentedButton(
                    selected = kind == k,
                    onClick = { onPick(k) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = CoverKind.entries.size, baseShape = RoundedCornerShape(16.dp)),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                    icon = {},
                    label = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(painterResource(kindIcon(k)), null, Modifier.size(20.dp))
                            Text(stringResource(kindLabel(k)), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag(BlurTags.kind(k)),
                )
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun EffectRow(effect: EffectKind, onPick: (EffectKind) -> Unit) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            EffectKind.entries.forEachIndexed { i, e ->
                SegmentedButton(
                    selected = effect == e,
                    onClick = { onPick(e) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = EffectKind.entries.size),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    icon = {},
                    label = { Text(stringResource(effectLabel(e)), maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag(BlurTags.effect(e)),
                )
            }
        }
    }

    private companion object {
        val Ring = Color.White
        val Shadow = Color(0xCC000000)
        val SIDE = 12.dp
        val ROW = 48.dp
        val KIND_ROW = 56.dp

        /** The line of hint under Length; the longer hints of the other states take it too. */
        val HINT_ROW = 20.dp

        // Beside the picture in a window under SHORT_WINDOW_DP high: 241 dp to the end of Length, of the 246 a 411 dp high phone has.
        const val SHORT_WINDOW_DP = 480f
        val SHORT_ROW = 44.dp
        val SHORT_KIND_ROW = 48.dp
        const val NOTICE_MS = 2500L

        /** Where a slider stands, 1 to 100, as Strength counts: a share of the picture's side read as a number with no "of what". */
        fun outOf100(at: Double): String = (1 + (at * 99).roundToInt()).toString()

        fun kindIcon(k: CoverKind): Int = when (k) {
            CoverKind.FREEHAND -> BenchIcons.Freehand
            CoverKind.CIRCLE -> BenchIcons.Circle
            CoverKind.OVAL -> BenchIcons.Oval
            CoverKind.SQUARE -> BenchIcons.Square
            CoverKind.BAR -> BenchIcons.Bar
            CoverKind.STAR -> BenchIcons.Star
        }

        fun kindLabel(k: CoverKind): Int = when (k) {
            CoverKind.FREEHAND -> R.string.pb_blur_kind_freehand
            CoverKind.CIRCLE -> R.string.pb_blur_kind_circle
            CoverKind.OVAL -> R.string.pb_blur_kind_oval
            CoverKind.SQUARE -> R.string.pb_blur_kind_square
            CoverKind.BAR -> R.string.pb_blur_kind_bar
            CoverKind.STAR -> R.string.pb_blur_kind_star
        }

        fun effectLabel(e: EffectKind): Int = when (e) {
            EffectKind.GAUSSIAN -> R.string.pb_blur_effect_gaussian
            EffectKind.PIXELATE -> R.string.pb_blur_effect_pixelate
            EffectKind.FROSTED -> R.string.pb_blur_effect_frosted
            EffectKind.SOLID -> R.string.pb_blur_effect_solid
        }
    }
}
