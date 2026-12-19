package com.highsierralabs.photobench.feature.editor

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.highsierralabs.photobench.ui.common.toolPlacement
import com.highsierralabs.photobench.ui.common.ToolPlacement
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.R as CommonR

/** The resize tool (ED-1), in the OUTPUT frame: the result is shown before Apply, which commits the (capped) scale. */
object ResizeTool : EditorTool {
    const val ID: String = "resize"
    override val id: String = ID
    override val icon: Int = BenchIcons.Resize
    override val label: Int = R.string.pb_editor_tool_resize
    override val frame: ToolFrame = ToolFrame.OUTPUT

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession = remember(host) { ResizeSession(host) }
}

/** The first row of percentage presets. */
internal val REDUCE_PRESETS: List<Int> = listOf(25, 50, 75, 100)

/** (v1.4) The second row of percentage presets, for enlarging, under the first. */
internal val ENLARGE_PRESETS: List<Int> = listOf(125, 150, 175, 200)

/** (v1.4) The % field's width beside the two rows of presets. */
private val PERCENT_FIELD_WIDTH = 72.dp

/** (v1.4) The presets' touch height: 40 dp, so the two rows sit snug (8 dp apart). */
private val PRESET_TOUCH_HEIGHT = 40.dp

private val FormSaver = listSaver<ResizeForm, Any>(
    save = { listOf(it.base.width, it.base.height, it.widthText, it.heightText, it.percentText, it.lastTyped.name, it.locked, it.shown?.width ?: -1, it.shown?.height ?: -1) },
    restore = {
        ResizeForm(
            IntSize(it[0] as Int, it[1] as Int), it[2] as String, it[3] as String, it[4] as String,
            ResizeField.valueOf(it[5] as String), it[6] as Boolean,
            (it[7] as Int).takeIf { w -> w > 0 }?.let { w -> IntSize(w, it[8] as Int) },
        )
    },
)

internal class ResizeSession(private val host: ToolHost) : ToolSession {

    @Composable
    override fun Overlay(modifier: Modifier) {
        // No gesture of its own: the viewport pans and zooms.
        Box(modifier)
    }

    /** Typed numbers are not applied implicitly: Apply is the step the result line is shown for (ED-1). */
    override fun finishPending() = Unit

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Controls(modifier: Modifier) {
        val doc = host.committed
        val base = doc.geometry.outputSize(doc.sourceSize)
        // The lock as the user last set it: a new form keeps it (E-4).
        // The stranger's pass on 1.4: the panel sits under the picture in portrait and beside it in landscape, a different
        // place in the composition, so a rotation lost what was chosen and not applied. Explicit keys keep it (PL-4).
        var lockChoice by rememberSaveable(key = "pb.resize.lockChoice") { mutableStateOf(doc.scaleX == doc.scaleY) }
        // A new crop or an applied scale starts the form again from the document.
        var form by rememberSaveable(base, doc.scaleX, doc.scaleY, stateSaver = FormSaver, key = "pb.resize.form") { mutableStateOf(ResizeForm.from(doc, lockChoice)) }
        // After Apply the picture looks the same (the fit hides a uniform scale): say what happened until the next typing (report 2.6).
        // It is the document Apply made, so the line shows only while that is the committed document, and goes for good when the
        // document becomes anything else: Reset, Undo, Redo or another commit (review round 1, number 10). Dropping it, not just
        // hiding it, keeps a Redo back to that document from bringing the line back.
        var applied by remember { mutableStateOf<EditDoc?>(null) }
        LaunchedEffect(doc) { if (applied != doc) applied = null }
        val config = LocalConfiguration.current
        val beside = toolPlacement(config.screenWidthDp.toFloat(), config.screenHeightDp.toFloat()) == ToolPlacement.BESIDE
        fun edit(next: ResizeForm) {
            form = next
            applied = null
        }
        // Tighter than before (report 3.1): the panel fits phone landscape's side panel without scrolling.
        Column(modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // T11: what it will be and Apply first, so Apply is in view in phone landscape's side panel (it was below the
            // fold); "Original size" beside the lock; the percent chips wrapped instead of scrolled (100% was cut off).
            val result = form.resultLine
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(ResizeForm.fromLineFor(doc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val done = ResizeForm.appliedLineFor(applied, doc)
                    Text(
                        done ?: result ?: (form.error ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                        color = when {
                            done != null -> MaterialTheme.colorScheme.primary
                            result == null -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.testTag("pb.resize.result"),
                    )
                }
                Button(
                    onClick = {
                        form.applyTo(host.committed)?.let {
                            host.commit(it)
                            applied = it
                        }
                    },
                    enabled = form.canApply && form.applyTo(doc) != doc,
                    modifier = Modifier.testTag("pb.resize.apply"),
                ) { Text(stringResource(CommonR.string.pb_apply)) }
            }
            if (!beside) CapNotice(form)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(form.widthText, stringResource(R.string.pb_resize_width), "pb.resize.width", Modifier.weight(1f)) { edit(form.typeWidth(it)) }
                Text("x", style = MaterialTheme.typography.bodyLarge)
                NumberField(form.heightText, stringResource(R.string.pb_resize_height), "pb.resize.height", Modifier.weight(1f)) { edit(form.typeHeight(it)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = form.locked, onCheckedChange = { edit(form.withLock(it)); lockChoice = it }, modifier = Modifier.testTag("pb.resize.lock"))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pb_resize_lock), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        host.commit(host.committed.copy(scaleX = 1.0, scaleY = 1.0))
                        applied = null
                    },
                    enabled = doc.scaleX != 1.0 || doc.scaleY != 1.0,
                    modifier = Modifier.testTag("pb.resize.reset"),
                ) { Text(stringResource(R.string.pb_resize_reset)) }
            }
            // v1.4 (the operator's request and their note on the first try, 2026-12-19): the % field on the left, and beside it
            // two rows of presets, 25 to 100% and 125 to 200%, snug one above the other, each chip a column's width so the
            // rows line up. The chips' touch height is 40 dp, not Material's 48 dp, so the rows sit 8 dp apart (report 3.1:
            // the panel must stay short for phone landscape). A result over the pixel cap is capped at the save, with the cap
            // notice above (as when typed).
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Labelled "%" (a 72 dp field broke "Percent" over two lines); TalkBack still hears "Percent". It widens with a
                // larger font (up to 1.6 times), so "100" is whole at a font scale of 2.
                val percentName = stringResource(R.string.pb_resize_percent)
                NumberField(
                    form.percentText, "%", "pb.resize.percent",
                    Modifier.width(PERCENT_FIELD_WIDTH * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)).semantics { contentDescription = percentName }, decimal = true,
                ) {
                    edit(form.typePercent(it))
                }
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides PRESET_TOUCH_HEIGHT) {
                    Column(Modifier.weight(1f)) {
                        for (row in listOf(REDUCE_PRESETS, ENLARGE_PRESETS)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (p in row) {
                                    PresetChip("$p%", form.percentText == p.toString(), Modifier.weight(1f).testTag("pb.resize.percent.$p")) {
                                        edit(form.choosePercent(p))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // The stranger's pass on 1.4: beside the picture the panel grows downward, so a notice above the presets moved them
            // under the finger; there it goes below them. Under the picture the panel grows upward, so above them it moves nothing.
            if (beside) CapNotice(form)
        }
    }

    @Composable
    private fun CapNotice(form: ResizeForm) {
        form.capNotice?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("pb.resize.capNotice"),
            )
        }
    }

    /**
     * (v1.4) A preset: a filter chip's look (outline, the secondary container when chosen) with 2 dp inside its edges
     * instead of the chip's 8 dp, so four columns of "200%" fit the side panel in phone landscape. Selectable for TalkBack.
     */
    @Composable
    private fun PresetChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            selected = selected,
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            color = if (selected) scheme.secondaryContainer else scheme.surface.copy(alpha = 0f),
            contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
            border = if (selected) null else BorderStroke(1.dp, scheme.outline),
            modifier = modifier,
        ) {
            Box(Modifier.height(32.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                // Review round 1, number 13: at a large font scale "200%" is wider than the chip; the label steps down to fit.
                val style = MaterialTheme.typography.labelLarge
                BasicText(
                    label,
                    style = style.copy(color = LocalContentColor.current),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                )
            }
        }
    }

    @Composable
    private fun NumberField(value: String, label: String, tag: String, modifier: Modifier, decimal: Boolean = false, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = modifier.testTag(tag),
        )
    }
}
