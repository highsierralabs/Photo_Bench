package com.highsierralabs.photobench.feature.save

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.createSavedStateHandle
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.contracts.shareIntent
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import com.highsierralabs.photobench.ui.common.R as CommonR
import kotlin.math.roundToInt

/** Test tags of the panel (device cases and the debug host read them). */
object SaveTags {
    const val PANEL = "pb.save.panel"
    const val CLOSE = "pb.save.close"
    const val FORMAT_JPEG = "pb.save.format.jpeg"
    const val FORMAT_PNG = "pb.save.format.png"
    const val PNG_LINE = "pb.save.pngLine"
    const val QUALITY = "pb.save.quality"
    const val QUALITY_VALUE = "pb.save.quality.value"
    const val TARGET = "pb.save.target"
    const val PRESET_PREFIX = "pb.save.preset."
    const val OTHER = "pb.save.other"
    const val OTHER_FIELD = "pb.save.other.field"
    const val OTHER_KB = "pb.save.other.kb"
    const val OTHER_MB = "pb.save.other.mb"
    const val DIMENSIONS = "pb.save.dimensions"
    const val CAP_NOTICE = "pb.save.capNotice"
    const val STATUS = "pb.save.status"
    const val OFFER = "pb.save.offer"
    const val PROGRESS = "pb.save.progress"
    const val SAVE = "pb.save.save"
    const val SAVE_SCALED = "pb.save.saveScaled"
    const val FIND_SIZE = "pb.save.findSize"
    const val STOP = "pb.save.stop"
    const val CANCEL = "pb.save.cancel"
    const val RETRY = "pb.save.retry"
    const val PNG_AS_JPEG = "pb.save.pngAsJpeg"
    const val PNG_SMALLER = "pb.save.pngSmaller"
    const val RESULT_NAME = "pb.save.result.name"
    const val RESULT_FACTS = "pb.save.result.facts"
    /** The line saying the asked name was taken and a number was added (M5). */
    const val RESULT_TAKEN = "pb.save.result.taken"
    /** The file name field (M5), the suffix beside it, and the message under it (a refusal or what an empty field saves as). */
    const val NAME = "pb.save.name"
    const val NAME_SUFFIX = "pb.save.name.suffix"
    const val NAME_MESSAGE = "pb.save.name.message"
    const val SHARE = "pb.save.share"
    const val DONE = "pb.save.done"
}

/**
 * The save panel (OUT-1 to OUT-3, OUT-6, PF-2): JPEG with a quality or PNG, the choice remembered; an optional maximum file
 * size whose size and quality are shown before saving; the cap notice; progress and a way to stop; the result and Share.
 *
 * Self-contained: it takes [Services][com.highsierralabs.photobench.contracts.Services] from LocalServices and keeps its own
 * ViewModel, so a host passes only the document and two callbacks. A column at most 480 dp wide. Given a bounded height
 * (for instance `Modifier.heightIn(max = ...)` inside a scrolling container) it scrolls its controls and keeps the button row
 * pinned at the bottom; given an unbounded one it lays everything out in one column.
 *
 * [onSaved] fires once per saved file; the panel then shows its result (Share, Done) until [onClose], which fires on Done, on
 * the close button and on back while nothing runs. While an estimate or a save runs, back stops it first.
 */
@Composable
fun SavePanel(doc: EditDoc, onSaved: (SavedPicture) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val context = LocalContext.current
    val vm: SaveViewModel = viewModel(key = VM_KEY) {
        SaveViewModel(createSavedStateHandle(), services.imaging, services.mediaSaver, PrefsSaveSettingsStore(context))
    }
    val c = vm.controller
    LaunchedEffect(c, doc) { c.setDocument(doc) }
    val latestOnSaved by rememberUpdatedState(onSaved)
    val latestOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(c) { c.savedEvents.collect { latestOnSaved(it) } }
    val activity = LocalActivity.current
    DisposableEffect(c) {
        onDispose { if (activity?.isChangingConfigurations != true) c.release() }
    }
    BackHandler { if (!c.back()) latestOnClose() }
    val state by c.state.collectAsState()
    SavePanelContent(
        state = state,
        c = c,
        onClose = {
            c.stop()
            latestOnClose()
        },
        onShare = { p -> context.startActivity(shareIntent(listOf(p.uri), p.mimeType)) },
        modifier = modifier,
    )
}

private const val VM_KEY = "pb.save.panel"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavePanelContent(
    state: SaveUiState,
    c: SaveController,
    onClose: () -> Unit,
    onShare: (SavedPicture) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.widthIn(max = 480.dp).fillMaxWidth().testTag(SaveTags.PANEL)) {
        val bounded = constraints.hasBoundedHeight
        // Given an exact height (a side panel), the controls take what the footer leaves, so the buttons sit at the bottom.
        val exact = bounded && constraints.minHeight == constraints.maxHeight
        // Typing the name in a short panel (a side panel above the keyboard in landscape, M5): only the footer is shown (the
        // status line, the field and the buttons), and it scrolls, so the message under the field and Save stay reachable
        // where the keyboard leaves less room than they need. Done closes the keyboard and brings the whole panel back. The
        // field keeps its place in the composition in both forms, so it keeps the focus and the keyboard.
        var nameFocused by remember { mutableStateOf(false) }
        val typing = nameFocused && WindowInsets.isImeVisible
        val compact = typing && bounded && maxHeight < COMPACT_BELOW
        val bodyScroll = rememberScrollState()
        val compactScroll = rememberScrollState()
        // M6: in the compact form the plain Save (quality mode, or Fits) sits beside the field, and the footer is centred in
        // what the keyboard leaves, so Save is whole without a scroll and the field is not pressed under the status bar.
        // Other actions (Stop, the offers, the PNG choices) stay in their row below, reached by a scroll where they must.
        val p = state.phase
        val inlineSave = compact && ((p is SavePhase.Editing && !state.inputs.targetOn) || p is SavePhase.Fits)
        val outer = when {
            compact -> Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(compactScroll).heightIn(min = maxHeight)
            exact -> Modifier.fillMaxWidth().fillMaxHeight()
            else -> Modifier.fillMaxWidth()
        }
        Column(outer, verticalArrangement = if (compact) Arrangement.Center else Arrangement.Top) {
            if (!compact) {
                Header(onClose)
                val body: @Composable ColumnScope.() -> Unit = {
                    if (state.phase is SavePhase.Saved) Result(state.phase) else Controls(state, c)
                }
                if (bounded) {
                    Column(
                        Modifier.fillMaxWidth().weight(1f, fill = exact).verticalScroll(bodyScroll)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = body,
                    )
                } else {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                }
                HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            // The footer never scrolls away: the cap notice, what the save will be (or why it cannot), progress, the buttons.
            if (state.phase !is SavePhase.Saved) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!compact) CapNotice(state)
                    Status(state, c)
                    NameRow(state, c, inlineSave) { nameFocused = it }
                }
            }
            // Comes after the field, so leaving it out never moves the field in the composition (it keeps the focus).
            if (!inlineSave) Actions(state, c, onClose, onShare)
        }
    }
}

/** Below this height a panel being typed into shows only its footer (M5). */
private val COMPACT_BELOW = 300.dp

/**
 * The file name (M5, OUT-7): the base as text, the suffix beside it from the format choice. Prefilled with the default and
 * following it until edited; a refused name says why under the field (and Save is disabled); an empty one shows nothing
 * inside the field (no placeholder, v1.3) and says under it what it will be saved as. Done on the keyboard closes it and saves, as Save would (M6): `SaveController.save` does nothing
 * unless the plain Save is on offer and the name is valid, so a refused name, a search or an offer only closes the
 * keyboard. A file name wants no suggestions, autocorrect or capitals ([NoSuggestions]); spaces and emoji stay possible.
 * [inlineSave]: the compact form's Save beside the field.
 */
@Composable
private fun NameRow(state: SaveUiState, c: SaveController, inlineSave: Boolean, onFocus: (Boolean) -> Unit) {
    val n = state.name
    val check = n.check
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val locked = state.controlsLocked
    LaunchedEffect(locked) { if (locked) focus.clearFocus() }
    NoSuggestions {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        OutlinedTextField(
            value = n.text,
            onValueChange = { c.setName(it) },
            label = { Text(SaveWording.NAME_LABEL) },
            // No placeholder (v1.3, M8): a cleared field shows nothing inside it; the line under it names the default.
            singleLine = true,
            isError = check is NameCheck.Refused,
            supportingText = when (check) {
                is NameCheck.Refused -> ({ Text(check.message, modifier = Modifier.testTag(SaveTags.NAME_MESSAGE)) })
                NameCheck.Empty -> ({ Text(SaveWording.nameEmpty(n.defaultBase + state.suffix), modifier = Modifier.testTag(SaveTags.NAME_MESSAGE)) })
                is NameCheck.Ok -> null
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = {
                focus.clearFocus()
                keyboard?.hide()
                c.save()
            }),
            enabled = !locked,
            modifier = Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) }.testTag(SaveTags.NAME),
        )
        Text(
            state.suffix,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp, top = 24.dp).testTag(SaveTags.NAME_SUFFIX),
        )
        if (inlineSave) {
            // Level with the field's outline (it starts 8 dp down, under the label, and is 56 dp tall).
            SaveButton(enabled = !state.name.refused, modifier = Modifier.padding(start = 8.dp, top = 16.dp)) { c.save() }
        }
    }
    }
}

/**
 * The name field's keyboard shows no suggestions (M6): Compose 1.11.4's `KeyboardOptions` has no switch for
 * `TYPE_TEXT_FLAG_NO_SUGGESTIONS`, so the request to the input method is intercepted and the flag added to its EditorInfo.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NoSuggestions(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = object : PlatformTextInputInterceptor {
            override suspend fun interceptStartInputMethod(request: PlatformTextInputMethodRequest, nextHandler: PlatformTextInputSession): Nothing {
                val noSuggestions = object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
                        request.createInputConnection(outAttributes).also {
                            outAttributes.inputType = outAttributes.inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        }
                }
                nextHandler.startInputMethod(noSuggestions)
            }
        },
        content = content,
    )
}

@Composable
private fun CapNotice(state: SaveUiState) {
    val plan = state.plan ?: return
    if (!plan.capped) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(BenchIcons.Info), contentDescription = null, modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(8.dp))
            Text(
                Formats.capNotice(plan.uncapped, plan.size, if (state.isJoin) CapSubject.JOIN else CapSubject.PICTURE),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag(SaveTags.CAP_NOTICE),
            )
        }
    }
}

@Composable
private fun Header(onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(SaveWording.TITLE, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onClose, modifier = Modifier.testTag(SaveTags.CLOSE)) {
            Icon(painterResource(BenchIcons.Close), contentDescription = stringResource(CommonR.string.pb_close))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Controls(state: SaveUiState, c: SaveController) {
    val i = state.inputs
    val enabled = !state.controlsLocked
    val output = state.plan?.size

    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = i.format == OutputFormat.JPEG,
            onClick = { c.setFormat(OutputFormat.JPEG) },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
            enabled = enabled,
            modifier = Modifier.testTag(SaveTags.FORMAT_JPEG),
        ) { Text("JPEG") }
        SegmentedButton(
            selected = i.format == OutputFormat.PNG,
            onClick = { c.setFormat(OutputFormat.PNG) },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            enabled = enabled,
            modifier = Modifier.testTag(SaveTags.FORMAT_PNG),
        ) { Text("PNG") }
    }

    if (i.format == OutputFormat.PNG) {
        Text(SaveWording.pngLine(output), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(SaveTags.PNG_LINE))
    }

    // The switch comes before what it replaces (T11): turning it on swaps the quality slider for the sizes below it, so the
    // switch stays under the finger.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(SaveWording.LIMIT, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = i.targetOn,
            onCheckedChange = { c.setTargetOn(it) },
            enabled = enabled,
            modifier = Modifier.testTag(SaveTags.TARGET).semantics { contentDescription = SaveWording.LIMIT },
        )
    }

    if (i.targetOn) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (bytes in TargetInput.presets) {
                FilterChip(
                    selected = i.preset == bytes,
                    onClick = { c.choosePreset(bytes) },
                    label = { Text(TargetInput.label(bytes)) },
                    enabled = enabled,
                    modifier = Modifier.testTag(SaveTags.PRESET_PREFIX + bytes),
                )
            }
            FilterChip(
                selected = i.preset == null,
                onClick = { c.chooseOther() },
                label = { Text(SaveWording.OTHER) },
                enabled = enabled,
                modifier = Modifier.testTag(SaveTags.OTHER),
            )
        }
        if (i.preset == null) {
            // Chosen, the field scrolls into view: under the picture it would start below the visible part.
            val otherView = remember { BringIntoViewRequester() }
            LaunchedEffect(Unit) { otherView.bringIntoView() }
            Row(Modifier.bringIntoViewRequester(otherView), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = i.otherText,
                    onValueChange = { c.setOtherText(it) },
                    label = { Text("Maximum size") },
                    singleLine = true,
                    isError = i.otherInvalid,
                    supportingText = if (i.otherInvalid) ({ Text(SaveWording.OTHER_RANGE) }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    enabled = enabled,
                    modifier = Modifier.width(176.dp).testTag(SaveTags.OTHER_FIELD),
                )
                Spacer(Modifier.width(12.dp))
                SingleChoiceSegmentedButtonRow(Modifier.width(128.dp)) {
                    SegmentedButton(
                        selected = i.otherUnit == SizeUnit.KB,
                        onClick = { c.setOtherUnit(SizeUnit.KB) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        enabled = enabled,
                        icon = {},
                        modifier = Modifier.testTag(SaveTags.OTHER_KB),
                    ) { Text("KB") }
                    SegmentedButton(
                        selected = i.otherUnit == SizeUnit.MB,
                        onClick = { c.setOtherUnit(SizeUnit.MB) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        enabled = enabled,
                        icon = {},
                        modifier = Modifier.testTag(SaveTags.OTHER_MB),
                    ) { Text("MB") }
                }
            }
        }
    }

    if (i.format == OutputFormat.JPEG && !i.targetOn) {
        Column {
            Text(SaveWording.quality(i.quality), style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag(SaveTags.QUALITY_VALUE))
            Slider(
                value = i.quality.toFloat(),
                onValueChange = { c.setQuality(it.roundToInt()) },
                valueRange = QUALITY_MIN.toFloat()..Limits.QUALITY_MAX.toFloat(),
                // Continuous and rounded: 89 steps would draw 89 tick marks.
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag(SaveTags.QUALITY)
                    .semantics { contentDescription = "JPEG quality"; stateDescription = "${i.quality}" },
            )
        }
    }

    if (output != null) {
        Text(SaveWording.dimensions(output), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(SaveTags.DIMENSIONS))
    }

}

@Composable
private fun Status(state: SaveUiState, c: SaveController) {
    val i = state.inputs
    val target = i.targetBytes ?: TargetInput.DEFAULT_BYTES
    val size = state.plan?.size
    when (val p = state.phase) {
        is SavePhase.Editing -> if (p.stopped && i.targetOn && i.format == OutputFormat.JPEG) StatusText(SaveWording.STOPPED)
        is SavePhase.Estimating -> {
            StatusText(SaveWording.estimating(p.kind, target, p.step, p.of, p.lastQuality, p.lastBytes, p.fraction))
            Progress(if (p.step == 0 && p.fraction == 0f) null else p.fraction)
        }
        is SavePhase.Fits -> StatusText(SaveWording.fits(p.bytes, p.encoded.format, p.encoded.quality, p.encoded.size), strong = true)
        is SavePhase.Unreachable -> {
            if (p.format == OutputFormat.PNG) {
                StatusText(SaveWording.pngUnreachable(target, p.floorBytes))
            } else {
                if (size != null) StatusText(SaveWording.unreachable(target, size, p.floorBytes))
                val offer = p.offer
                if (offer != null && p.offerBytes != null) {
                    Text(SaveWording.offer(offer.size, offer.quality, p.offerBytes), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag(SaveTags.OFFER))
                } else {
                    Text(SaveWording.NO_SMALLER, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(SaveTags.OFFER))
                }
            }
        }
        SavePhase.PngTarget -> StatusText(SaveWording.PNG_TARGET)
        is SavePhase.Saving -> {
            StatusText(SaveWording.saving(p.step, i.format))
            Progress(p.fraction)
        }
        is SavePhase.Failed -> Text(p.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag(SaveTags.STATUS))
        is SavePhase.Saved -> Unit
    }
}

@Composable
private fun StatusText(text: String, strong: Boolean = false) {
    Text(
        text,
        style = if (strong) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
        color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(SaveTags.STATUS),
    )
}

@Composable
private fun Progress(fraction: Float?) {
    if (fraction == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth().testTag(SaveTags.PROGRESS))
    } else {
        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().testTag(SaveTags.PROGRESS))
    }
}

@Composable
private fun Result(p: SavePhase.Saved) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 4.dp)) {
        Icon(painterResource(BenchIcons.Check), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(SaveWording.savedName(p.picture), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(SaveTags.RESULT_NAME))
            Text(SaveWording.savedFacts(p.picture), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(SaveTags.RESULT_FACTS))
            SaveWording.takenName(p.asked, p.picture)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(SaveTags.RESULT_TAKEN))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(state: SaveUiState, c: SaveController, onClose: () -> Unit, onShare: (SavedPicture) -> Unit) {
    val i = state.inputs
    val target = i.targetBytes ?: TargetInput.DEFAULT_BYTES
    // A refused name disables every button that saves (M5); the controller refuses too.
    val nameOk = !state.name.refused
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (val p = state.phase) {
            is SavePhase.Editing -> {
                if (i.targetOn && i.format == OutputFormat.JPEG && p.stopped) {
                    OutlinedButton(onClick = { c.findSize() }, enabled = i.targetBytes != null, modifier = Modifier.testTag(SaveTags.FIND_SIZE)) {
                        Text(SaveWording.FIND_SIZE)
                    }
                }
                SaveButton(enabled = !i.targetOn && nameOk) { c.save() }
            }
            is SavePhase.Estimating -> {
                OutlinedButton(onClick = { c.stop() }, modifier = Modifier.testTag(SaveTags.STOP)) { Text(SaveWording.STOP) }
                SaveButton(enabled = false) {}
            }
            is SavePhase.Fits -> SaveButton(enabled = nameOk) { c.save() }
            is SavePhase.Unreachable -> {
                if (p.offer != null) {
                    Button(onClick = { c.saveScaled() }, enabled = nameOk, modifier = Modifier.testTag(SaveTags.SAVE_SCALED)) {
                        Icon(painterResource(BenchIcons.Save), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(SaveWording.SAVE_SCALED)
                    }
                } else if (p.format == OutputFormat.PNG) {
                    Button(onClick = { c.setFormat(OutputFormat.JPEG) }, modifier = Modifier.testTag(SaveTags.PNG_AS_JPEG)) {
                        Text(SaveWording.pngAsJpeg(target))
                    }
                } else {
                    SaveButton(enabled = false) {}
                }
            }
            // The explanation's two offers are the actions here.
            SavePhase.PngTarget -> {
                OutlinedButton(onClick = { c.pngSmaller() }, enabled = i.targetBytes != null, modifier = Modifier.testTag(SaveTags.PNG_SMALLER)) {
                    Text(SaveWording.PNG_SMALLER)
                }
                Button(onClick = { c.pngAsJpeg() }, modifier = Modifier.testTag(SaveTags.PNG_AS_JPEG)) {
                    Text(SaveWording.pngAsJpeg(target))
                }
            }
            is SavePhase.Saving -> OutlinedButton(onClick = { c.stop() }, modifier = Modifier.testTag(SaveTags.CANCEL)) {
                Text(stringResource(CommonR.string.pb_cancel))
            }
            is SavePhase.Failed -> Button(onClick = { c.retry() }, modifier = Modifier.testTag(SaveTags.RETRY)) { Text(SaveWording.TRY_AGAIN) }
            is SavePhase.Saved -> {
                FilledTonalButton(onClick = { onShare(p.picture) }, modifier = Modifier.testTag(SaveTags.SHARE)) {
                    Icon(painterResource(BenchIcons.Share), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(CommonR.string.pb_share))
                }
                Button(onClick = onClose, modifier = Modifier.testTag(SaveTags.DONE)) {
                    Icon(painterResource(BenchIcons.Check), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(CommonR.string.pb_done))
                }
            }
        }
    }
}

@Composable
private fun SaveButton(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.testTag(SaveTags.SAVE).semantics { role = Role.Button }) {
        Icon(painterResource(BenchIcons.Save), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(CommonR.string.pb_save))
    }
}
