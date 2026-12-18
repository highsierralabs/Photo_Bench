package com.highsierralabs.photobench.feature.markup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth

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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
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
}

/** Where the overlay sits in the window, for the debug host's probe and the device cases (same process). */
internal object MarkupProbe {
    @Volatile var overlayOrigin: Offset = Offset.Zero
    @Volatile var session: MarkupSession? = null
}

internal object MarkupTool : EditorTool {
    override val id: String = "markup"
    override val icon: Int = BenchIcons.Markup
    override val label: Int = R.string.pb_markup_tool
    override val frame: ToolFrame = ToolFrame.OUTPUT

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession {
        val holder = rememberSaveable(saver = MarkupStateHolder.Saver) { MarkupStateHolder(ToolState()) }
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

/** ToolState as a list of strings (numbers round-trip exactly), for a Bundle. */
internal object ToolStateCodec {
    fun encode(s: ToolState): ArrayList<String> {
        val o = arrayListOf(
            "1", s.kind.name, s.style.shapeColour.toString(), s.style.widthDp.toString(), s.style.textColour.toString(),
            s.style.textSizeDp.toString(), s.style.backing.name, s.selectedId?.toString() ?: "",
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
        val v = l.map { it as String }
        require(v[0] == "1")
        val style = MarkupStyle(v[2].toInt(), v[3].toDouble(), v[4].toInt(), v[5].toDouble(), Backing.valueOf(v[6]))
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
        override val sourceToScreen: Affine get() = host.sourceToScreen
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
        onBeginText = { focusRequests++ },
    )

    /** The selected mark's (or the draft's) outline on screen, the four corners in viewport px. */
    fun selectionQuad(): List<Vec2>? {
        val m = interaction.selectedMark() ?: return null
        val pad = 4.0 * density
        val k = m.affine then host.sourceToScreen
        val local = if (m is Mark.Text && m.content.isEmpty()) {
            RectD(-0.3 * m.size, -0.625 * m.size, 0.3 * m.size, 0.625 * m.size)
        } else {
            painter.localBounds(m)
        }
        val perScreen = 1.0 / k.meanScale
        return MarkHitTest.quad(MarkGeometry.grow(local, pad * perScreen), k)
    }

    /** A strip along the overlay's left or right side, over the picture's height (at most 200 dp, centred on it). */
    fun edgeStrip(w: Float, h: Float, px: Float, left: Boolean): androidx.compose.ui.geometry.Rect {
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
                .then(
                    if (guardEdges) {
                        Modifier
                            .systemGestureExclusion { c -> edgeStrip(c.size.width.toFloat(), c.size.height.toFloat(), px, left = true) }
                            .systemGestureExclusion { c -> edgeStrip(c.size.width.toFloat(), c.size.height.toFloat(), px, left = false) }
                    } else {
                        Modifier
                    },
                )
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
        val s = host.sourceToScreen
        Column(modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            if (draft != null) {
                TextFieldRow(draft, ix, focusRequests)
            } else if (asText) {
                // A text's field before there is a text: says what to do, and keeps the height a text will need.
                OutlinedTextField(
                    value = "", onValueChange = {}, enabled = false, singleLine = true,
                    placeholder = { Text(stringResource(R.string.pb_markup_tap_for_text)) },
                    modifier = Modifier.fillMaxWidth().testTag(MarkupTags.TEXT_HINT),
                )
            }
            val colour = sel?.colour ?: if (asText) st.style.textColour else st.style.shapeColour
            ColourRow(MarkPalette, colour, { ix.pickColour(it) }, Modifier.fillMaxWidth(), tagPrefix = MarkupTags.COLOUR_PREFIX)
            if (!(imeUp && draft != null)) {
                if (asText) {
                    val dp = (sel as? Mark.Text)?.let { SizeConversion.localToDp(it.size, density, it.affine, s) } ?: st.style.textSizeDp
                    SizePicker(
                        valueDp = dp.toFloat(), rangeDp = 12f..96f, presetsDp = listOf(16f, 24f, 36f, 56f),
                        onChange = { ix.setTextSize(it.toDouble()) }, onChangeFinished = { ix.sizeFinished() },
                        modifier = Modifier.fillMaxWidth(), tag = MarkupTags.TEXT_SIZE, preview = SizePreview.LETTER, colour = colour,
                    )
                    val backing = (sel as? Mark.Text)?.backing ?: st.style.backing
                    BackingRow(backing) { ix.setBacking(it) }
                } else {
                    val dp = sel?.let { SizeConversion.localToDp(it.strokeWidth, density, it.affine, s) } ?: st.style.widthDp
                    SizePicker(
                        valueDp = dp.toFloat(), rangeDp = 2f..24f, presetsDp = listOf(2f, 4f, 8f, 12f, 16f),
                        onChange = { ix.setWidth(it.toDouble()) }, onChangeFinished = { ix.sizeFinished() },
                        modifier = Modifier.fillMaxWidth(), tag = MarkupTags.WIDTH, preview = SizePreview.STROKE, colour = colour,
                    )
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
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            kinds.forEachIndexed { i, (k, icon, label) ->
                SegmentedButton(
                    selected = kind == k,
                    onClick = { onPick(k) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = kinds.size),
                    icon = { Icon(painterResource(icon), null, Modifier.size(18.dp)) },
                    label = { Text(stringResource(label), maxLines = 1) },
                    modifier = Modifier.testTag(MarkupTags.kind(k)),
                )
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
