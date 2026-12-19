package com.highsierralabs.photobench.feature.markup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.ColourRow
import com.highsierralabs.photobench.ui.common.MarkPalette
import com.highsierralabs.photobench.ui.common.SizePicker
import com.highsierralabs.photobench.ui.common.SizePreview
import com.highsierralabs.photobench.ui.common.toolPointerInput
import com.highsierralabs.photobench.ui.common.R as CommonR
import kotlin.math.roundToInt

/** The markup tool (ED-5): T10 puts it in the editor's rail. Frame OUTPUT; icon from ui/common's set (D-24). */
fun markupTool(): EditorTool = MarkupTool

/** Test tags (resource ids) of the tool (plans/T06-markup.md §4). */
object MarkupTags {
    fun kind(k: MarkKind): String = "pb.markup.kind." + k.name.lowercase()
    const val COLOUR_PREFIX: String = "pb.markup.colour."
    const val WIDTH: String = "pb.markup.width"
    const val TEXT_SIZE: String = "pb.markup.textSize"
    fun backing(b: Backing): String = "pb.markup.backing." + b.name.lowercase()
    const val TEXT: String = "pb.markup.text"
    const val TEXT_HINT: String = "pb.markup.textHint"
    const val DONE: String = "pb.markup.done"
    const val DELETE: String = "pb.markup.delete"
    const val SELECTION: String = "pb.markup.selection"

    /** (ED-8) The fill row: `pb.markup.fill.outline`, `pb.markup.fill.filled`. */
    fun fill(filled: Boolean): String = "pb.markup.fill." + if (filled) "filled" else "outline"

    /** (ED-8) The selected circle's resize handle (a node over its touch area). */
    const val HANDLE: String = "pb.markup.handle"

    /** (ED-12) The selected text's rotate handle (a node over its touch area, labelled "Rotate text"). */
    const val ROTATE_HANDLE: String = "pb.markup.rotateHandle"
}

/** Where the overlay sits in the window, for the debug host's probe and the device cases (same process). */
internal object MarkupProbe {
    @Volatile var overlayOrigin: Offset = Offset.Zero
    @Volatile var session: MarkupSession? = null
}

/** (ED-8) A selected circle's handle this close to a side edge moves that side's back-gesture exclusion onto it. */
private const val HANDLE_EDGE_DP: Float = 64f

/** (v1.1 polish) The narrowest kind segment that shows its icon beside its label ("Circle" needs about 68 dp). */
private const val KIND_WITH_ICON_DP: Int = 72

/** The style chosen last in this process: each new session of the tool starts from it (M-5). */
internal val LastStyle = StyleMemory()

internal object MarkupTool : EditorTool {
    override val id: String = "markup"
    override val icon: Int = BenchIcons.Markup
    override val label: Int = R.string.pb_markup_tool
    override val frame: ToolFrame = ToolFrame.OUTPUT

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession {
        val holder = rememberSaveable(saver = MarkupStateHolder.Saver) { MarkupStateHolder(LastStyle.startState()) }
        val density = LocalDensity.current.density
        val session = remember(host, holder) { MarkupSession(host, holder) }
        session.density = density.toDouble()
        LaunchedEffect(session) {
            snapshotFlow { host.committed }.collect { session.interaction.onCommittedChanged(it) }
        }
        MarkupProbe.session = session
        return session
    }
}

/** The tool's saveable state (kind, style, selection, the text draft). */
@Stable
internal class MarkupStateHolder(initial: ToolState) : ToolStateStore {
    override var state: ToolState by mutableStateOf(initial)

    companion object {
        val Saver: Saver<MarkupStateHolder, Any> = Saver(
            save = { ToolStateCodec.encode(it.state) },
            restore = { MarkupStateHolder(ToolStateCodec.decode(it as ArrayList<*>) ?: ToolState()) },
        )
    }
}

/**
 * ToolState as a list of strings (numbers round-trip exactly), for a Bundle. Version 2 (v1.1) writes the circle fill after
 * the selection; a version 1 list still decodes, with fill off.
 */
internal object ToolStateCodec {
    fun encode(s: ToolState): ArrayList<String> {
        val o = arrayListOf(
            "2", s.kind.name, s.style.shapeColour.toString(), s.style.width.toString(), s.style.textColour.toString(),
            s.style.textSize.toString(), s.style.backing.name, s.selectedId?.toString() ?: "", s.style.circleFilled.toString(),
        )
        val d = s.draft
        if (d == null) {
            o += "0"
        } else {
            val m = d.mark
            val a = m.affine
            o += if (d.isNew) "new" else "edit"
            o += listOf(m.id.toString(), a.sx.toString(), a.kx.toString(), a.tx.toString(), a.ky.toString(), a.sy.toString(), a.ty.toString(),
                m.colour.toString(), m.strokeWidth.toString(), m.size.toString(), m.backing.name, m.content)
        }
        return o
    }

    fun decode(l: List<*>): ToolState? = runCatching {
        val all = l.map { it as String }
        require(all[0] == "1" || all[0] == "2")
        val filled = if (all[0] == "2") all[8].toBooleanStrict() else false
        // The draft's fields start at 8 in version 1 and at 9 in version 2.
        val v = if (all[0] == "2") all.subList(0, 8) + all.subList(9, all.size) else all
        val style = MarkupStyle(v[2].toInt(), v[3].toDouble(), v[4].toInt(), v[5].toDouble(), Backing.valueOf(v[6]), filled)
        val sel = v[7].takeIf { it.isNotEmpty() }?.toLong()
        val draft = if (v[8] == "0") null else {
            val a = Affine(v[10].toDouble(), v[11].toDouble(), v[12].toDouble(), v[13].toDouble(), v[14].toDouble(), v[15].toDouble())
            TextDraft(Mark.Text(v[9].toLong(), a, v[16].toInt(), v[17].toDouble(), v[20], v[18].toDouble(), Backing.valueOf(v[19])), v[8] == "new")
        }
        ToolState(MarkKind.valueOf(v[1]), style, sel, draft)
    }.getOrNull()
}

@Stable
internal class MarkupSession(private val host: ToolHost, private val holder: MarkupStateHolder) : ToolSession {
    var density: Double = 1.0
    val painter = CanvasMarkPainter()
    private var focusRequests by mutableIntStateOf(0)

    private val adapter = object : MarkupHost {
        override val committed: EditDoc get() = host.committed
        override val shown: EditDoc get() = host.shown
        override val sourceToScreen: Affine get() = host.sourceToScreen
        override val pictureOnScreen: RectD get() = host.frameToScreen.mapRect(RectD.of(host.committed.outputPixelSize()))
        override val sourceSize: IntSize get() = host.sourceSize
        override val viewportSize: IntSize get() = host.viewportSize
        override fun propose(doc: EditDoc) = host.propose(doc)
        override fun commit(doc: EditDoc) = host.commit(doc)
        override fun cancel() = host.cancel()
    }

    val interaction = MarkupInteraction(
        host = adapter,
        store = holder,
        density = { density },
        hitTest = { marks, s, at ->
            painter.hitTest(marks, s, at.x.toFloat(), at.y.toFloat(), (MarkupInteraction.STROKE_TOLERANCE_DP * density).toFloat())
        },
        localBounds = { painter.localBounds(it) },
        onBeginText = { focusRequests++ },
        memory = LastStyle,
    )

    /** The selected mark's (or the draft's) outline on screen, the four corners in viewport px. */
    fun selectionQuad(): List<Vec2>? = interaction.outlinedMark()?.let { interaction.selectionQuad(it) }

    /**
     * A strip along the overlay's left or right side, over the picture's height (at most 200 dp, centred on it). While a
     * selected circle's handle is within 64 dp of that side (ED-8), the strip is centred on the handle instead, 180 dp tall
     * and wide enough to hold the handle's touch area: the system honours at most 200 dp a side, so one strip, not two.
     * A selected text's rotate handle (ED-12) is treated the same way.
     */
    fun edgeStrip(w: Float, h: Float, px: Float, left: Boolean): androidx.compose.ui.geometry.Rect {
        val hd = interaction.anyHandle()
        if (hd != null) {
            val hx = hd.x.toFloat()
            val gap = if (left) hx else w - hx
            if (gap <= HANDLE_EDGE_DP * px) {
                val cy = hd.y.toFloat().coerceIn(0f, h)
                val half = 90f * px
                val sw = maxOf(40f * px, gap + MarkupInteraction.HANDLE_TOUCH_DP.toFloat() * px)
                return if (left) androidx.compose.ui.geometry.Rect(0f, cy - half, sw, cy + half)
                else androidx.compose.ui.geometry.Rect(w - sw, cy - half, w, cy + half)
            }
        }
        val r = host.frameToScreen.mapRect(RectD.of(host.shown.outputPixelSize()))
        val top = r.top.toFloat().coerceIn(0f, h)
        val bottom = r.bottom.toFloat().coerceIn(0f, h)
        val cy = (top + bottom) / 2
        val half = minOf((bottom - top) / 2, 100f * px)
        val sw = 40f * px
        return if (left) androidx.compose.ui.geometry.Rect(0f, cy - half, sw, cy + half)
        else androidx.compose.ui.geometry.Rect(w - sw, cy - half, w, cy + half)
    }

    override fun finishPending() = interaction.finishPending()

    private fun v(o: Offset) = Vec2(o.x.toDouble(), o.y.toDouble())

    @Composable
    override fun Overlay(modifier: Modifier) {
        val st = holder.state
        val ix = interaction
        val ring = Color.White
        val shadow = Color(0xCC000000)
        val px = LocalDensity.current.density
        // While a drag means drawing or moving, the screen's side edges draw instead of going back (the back gesture would
        // otherwise take a stroke that starts there and close the screen). The system honours at most 200 dp a side.
        val guardEdges = st.kind != MarkKind.TEXT || st.selectedId != null
        Box(
            modifier
                .onGloballyPositioned { MarkupProbe.overlayOrigin = it.positionInWindow() }
                .toolPointerInput(
                    key = host,
                    claim = { ix.claim(v(it)) },
                    onTap = { ix.tap(v(it)) },
                    onDragStart = { ix.dragStart(v(it)) },
                    onDrag = { p, hist -> ix.drag(v(p), hist.map { v(it) }) },
                    onDragEnd = { ix.dragEnd() },
                    onCancel = { ix.cancel() },
                    startImmediately = st.kind == MarkKind.FREEHAND,
                ),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val q = selectionQuad() ?: return@Canvas
                val path = Path().apply {
                    moveTo(q[0].x.toFloat(), q[0].y.toFloat())
                    for (i in 1 until 4) lineTo(q[i].x.toFloat(), q[i].y.toFloat())
                    close()
                }
                val w = 1.5.dp.toPx()
                drawPath(path, shadow, style = Stroke(width = w * 2.2f))
                drawPath(path, ring, style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
                // A selected circle's resize handle (ED-8): a white disc in a dark ring, on its edge.
                val hd = ix.handle(live = true)
                if (hd != null) {
                    val c = Offset(hd.x.toFloat(), hd.y.toFloat())
                    val r = MarkupInteraction.HANDLE_DRAWN_DP.toFloat() * px
                    drawCircle(shadow, radius = r + w * 1.2f, center = c)
                    drawCircle(ring, radius = r, center = c)
                }
                // A selected text's rotate handle (ED-12): the same disc, on a stem out from the outline's edge.
                val rs = ix.rotateStem(live = true)
                if (rs != null) {
                    val foot = Offset(rs.first.x.toFloat(), rs.first.y.toFloat())
                    val c = Offset(rs.second.x.toFloat(), rs.second.y.toFloat())
                    val r = MarkupInteraction.HANDLE_DRAWN_DP.toFloat() * px
                    drawLine(shadow, foot, c, strokeWidth = w * 2.2f)
                    drawLine(ring, foot, c, strokeWidth = w)
                    drawCircle(shadow, radius = r + w * 1.2f, center = c)
                    drawCircle(ring, radius = r, center = c)
                }
            }
            // While a drag means drawing or moving, the screen's side edges draw instead of going back (the back gesture would
            // otherwise take a stroke that starts there and close the screen). Child boxes placed from state in the layout
            // phase, so the excluded rectangles follow a moving handle. The system honours at most 200 dp a side.
            if (guardEdges) {
                for (left in listOf(true, false)) {
                    Box(
                        Modifier
                            .layout { measurable, c ->
                                // The strip measured at its own size and placed where it belongs inside the overlay.
                                val mw = if (c.hasBoundedWidth) c.maxWidth else 0
                                val mh = if (c.hasBoundedHeight) c.maxHeight else 0
                                val r = edgeStrip(mw.toFloat(), mh.toFloat(), px, left)
                                val bw = r.width.roundToInt().coerceAtLeast(0)
                                val bh = r.height.roundToInt().coerceAtLeast(0)
                                val p = measurable.measure(Constraints.fixed(bw, bh))
                                layout(mw, mh) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
                            }
                            .systemGestureExclusion(),
                    )
                }
            }
            val hd = ix.handle()
            if (hd != null) {
                val d = LocalDensity.current
                val t = MarkupInteraction.HANDLE_TOUCH_DP.toFloat() * px
                Box(
                    Modifier
                        .offset { IntOffset((hd.x - t).roundToInt(), (hd.y - t).roundToInt()) }
                        .size(with(d) { (2 * t).toDp() })
                        .testTag(MarkupTags.HANDLE),
                )
            }
            val rh = ix.rotateHandle()
            if (rh != null) {
                val d = LocalDensity.current
                val t = MarkupInteraction.HANDLE_TOUCH_DP.toFloat() * px
                val label = stringResource(R.string.pb_markup_rotate_text)
                Box(
                    Modifier
                        .offset { IntOffset((rh.x - t).roundToInt(), (rh.y - t).roundToInt()) }
                        .size(with(d) { (2 * t).toDp() })
                        .semantics { contentDescription = label }
                        .testTag(MarkupTags.ROTATE_HANDLE),
                )
            }
            val q = selectionQuad()
            if (q != null) {
                val b = MarkHitTest.boundsOf(q)
                val d = LocalDensity.current
                Box(
                    Modifier
                        .offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                        .size(with(d) { b.width.toFloat().toDp() }, with(d) { b.height.toFloat().toDp() })
                        .testTag(MarkupTags.SELECTION),
                )
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable
    override fun Controls(modifier: Modifier) {
        val st = holder.state
        val ix = interaction
        val sel = ix.selectedMark()
        val asText = ix.editsText
        val draft = st.draft
        val imeUp = WindowInsets.isImeVisible
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        // Tight spacing (v1.1 polish, P 3.1): the rows carry their own 48 dp touch targets.
        Column(modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // The kinds while nothing is selected, Delete and Done in their place while something is: the same height, so
            // selecting a mark does not move the picture.
            if (sel != null) {
                ActionRow(
                    onDelete = { ix.delete(); focus.clearFocus(); keyboard?.hide() },
                    onDone = { ix.done(); focus.clearFocus(); keyboard?.hide() },
                )
            } else {
                KindRow(st.kind) { ix.setKind(it) }
            }
            // Every state has the same rows (T11): the field's slot holds a hint when there is no text, and a shape keeps a
            // backing row's height free, so changing kind or selecting a mark never changes the controls' height and the
            // picture does not move.
            if (draft != null) {
                TextFieldRow(draft, ix, focusRequests)
            } else if (!asText) {
                val hint = when {
                    sel is Mark.Circle -> R.string.pb_markup_hint_circle_selected
                    sel != null -> R.string.pb_markup_hint_selected
                    st.kind == MarkKind.ARROW -> R.string.pb_markup_hint_arrow
                    st.kind == MarkKind.LINE -> R.string.pb_markup_hint_line
                    st.kind == MarkKind.CIRCLE -> R.string.pb_markup_hint_circle
                    else -> R.string.pb_markup_hint_freehand
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        stringResource(hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                // A text's field before there is a text: says what to do, and keeps the height a text will need.
                OutlinedTextField(
                    value = "", onValueChange = {}, enabled = false, singleLine = true,
                    // One line whatever the width, so the controls keep the height a text's field will have.
                    placeholder = {
                        Text(
                            stringResource(R.string.pb_markup_tap_for_text), style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag(MarkupTags.TEXT_HINT),
                )
            }
            val colour = sel?.colour ?: if (asText) st.style.textColour else st.style.shapeColour
            ColourRow(MarkPalette, colour, { ix.pickColour(it) }, Modifier.fillMaxWidth(), tagPrefix = MarkupTags.COLOUR_PREFIX)
            if (!(imeUp && draft != null)) {
                // The backing or fill row sits above the size picker (v1.1 polish): in the landscape side panel it is then
                // above the fold, and the size presets, which the slider repeats, are what scrolling reaches.
                // Sizes are the picture's own units, whole numbers (M-4): the slider snaps to them.
                if (asText) {
                    val backing = (sel as? Mark.Text)?.backing ?: st.style.backing
                    BackingRow(backing) { ix.setBacking(it) }
                    val units = (sel as? Mark.Text)?.let { ix.sizeShown(it) } ?: st.style.textSize.roundToInt()
                    SizePicker(
                        valueDp = units.toFloat(), rangeDp = 12f..96f, presetsDp = listOf(16f, 24f, 36f, 56f),
                        onChange = { ix.setTextSize(it.roundToInt().toDouble()) }, onChangeFinished = { ix.sizeFinished() },
                        modifier = Modifier.fillMaxWidth(), tag = MarkupTags.TEXT_SIZE, preview = SizePreview.LETTER, colour = colour,
                    )
                } else {
                    // A circle's fill (ED-8), in the slot of the text's backing row: the same chips, the same height.
                    if (ix.editsCircle) FillRow((sel as? Mark.Circle)?.filled ?: st.style.circleFilled) { ix.setFilled(it) }
                    val units = sel?.let { ix.sizeShown(it) } ?: st.style.width.roundToInt()
                    SizePicker(
                        valueDp = units.toFloat(), rangeDp = 2f..24f, presetsDp = listOf(2f, 4f, 8f, 12f, 16f),
                        onChange = { ix.setWidth(it.roundToInt().toDouble()) }, onChangeFinished = { ix.sizeFinished() },
                        modifier = Modifier.fillMaxWidth(), tag = MarkupTags.WIDTH, preview = SizePreview.STROKE, colour = colour,
                    )
                    // The other shapes keep that row's height (a chip's touch target) free, at the end, so the controls keep
                    // one height whichever kind is chosen.
                    if (!ix.editsCircle) Spacer(Modifier.height(48.dp))
                }
            }
        }
    }

    @Composable
    private fun ActionRow(onDelete: () -> Unit, onDone: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f).testTag(MarkupTags.DELETE)) {
                Icon(painterResource(BenchIcons.Delete), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(CommonR.string.pb_delete), maxLines = 1)
            }
            FilledTonalButton(onClick = onDone, modifier = Modifier.weight(1f).testTag(MarkupTags.DONE)) {
                Icon(painterResource(BenchIcons.Check), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(CommonR.string.pb_done), maxLines = 1)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun KindRow(kind: MarkKind, onPick: (MarkKind) -> Unit) {
        val kinds = listOf(
            Triple(MarkKind.TEXT, BenchIcons.Text, R.string.pb_markup_kind_text),
            Triple(MarkKind.ARROW, BenchIcons.Arrow, R.string.pb_markup_kind_arrow),
            Triple(MarkKind.LINE, BenchIcons.Line, R.string.pb_markup_kind_line),
            Triple(MarkKind.FREEHAND, BenchIcons.Freehand, R.string.pb_markup_kind_freehand),
            Triple(MarkKind.CIRCLE, BenchIcons.Circle, R.string.pb_markup_kind_circle),
        )
        // (v1.1 polish, P 3.2) Narrow content padding, so icon and label fit a fifth of a phone's width with room to spare;
        // where a segment is narrower than that (the landscape side panel), labels only.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val icons = maxWidth / kinds.size >= KIND_WITH_ICON_DP.dp
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                kinds.forEachIndexed { i, (k, icon, label) ->
                    SegmentedButton(
                        selected = kind == k,
                        onClick = { onPick(k) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = kinds.size),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        // The icon inside the label with a 4 dp gap (the icon slot's own gap is 8 dp).
                        icon = {},
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (icons) {
                                    Icon(painterResource(icon), null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(stringResource(label), maxLines = 1, softWrap = false)
                            }
                        },
                        modifier = Modifier.testTag(MarkupTags.kind(k)),
                    )
                }
            }
        }
    }

    @Composable
    private fun BackingRow(backing: Backing, onPick: (Backing) -> Unit) {
        val items = listOf(
            Backing.NONE to R.string.pb_markup_backing_none,
            Backing.OUTLINE to R.string.pb_markup_backing_outline,
            Backing.BOX to R.string.pb_markup_backing_box,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((b, label) in items) {
                FilterChip(
                    selected = backing == b,
                    onClick = { onPick(b) },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.testTag(MarkupTags.backing(b)),
                )
            }
        }
    }

    @Composable
    private fun FillRow(filled: Boolean, onPick: (Boolean) -> Unit) {
        val items = listOf(
            Triple(false, BenchIcons.Circle, R.string.pb_markup_fill_outline),
            Triple(true, BenchIcons.CircleFilled, R.string.pb_markup_fill_filled),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((f, icon, label) in items) {
                FilterChip(
                    selected = filled == f,
                    onClick = { onPick(f) },
                    label = { Text(stringResource(label)) },
                    leadingIcon = { Icon(painterResource(icon), null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag(MarkupTags.fill(f)),
                )
            }
        }
    }

    @Composable
    private fun TextFieldRow(draft: TextDraft, ix: MarkupInteraction, focusRequests: Int) {
        val content = draft.mark.content
        var field by remember(draft.mark.id) { mutableStateOf(TextFieldValue(content, TextRange(content.length))) }
        if (field.text != content) field = TextFieldValue(content, TextRange(content.length))
        val fr = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        OutlinedTextField(
            value = field,
            onValueChange = { field = it; ix.editText(it.text) },
            modifier = Modifier.fillMaxWidth().focusRequester(fr).testTag(MarkupTags.TEXT),
            placeholder = { Text(stringResource(R.string.pb_markup_text_hint)) },
            minLines = 1,
            maxLines = 3,
        )
        LaunchedEffect(focusRequests) {
            if (focusRequests > 0 && draft.isNew) {
                runCatching { fr.requestFocus() }
                keyboard?.show()
            }
        }
    }
}
