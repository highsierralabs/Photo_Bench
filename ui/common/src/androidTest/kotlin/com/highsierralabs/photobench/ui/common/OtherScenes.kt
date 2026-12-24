package com.highsierralabs.photobench.ui.common

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.toComposeMatrix
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostExtras

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DemoTopBar(title: String) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = { IconButton(onClick = {}) { Icon(painterResource(BenchIcons.Back), stringResource(R.string.pb_back)) } },
        actions = {
            IconButton(onClick = {}) { Icon(painterResource(BenchIcons.Undo), stringResource(R.string.pb_undo)) }
            IconButton(onClick = {}) { Icon(painterResource(BenchIcons.Redo), stringResource(R.string.pb_redo)) }
            // Room for the debug host's Recreate button, which sits over this corner.
            Spacer(Modifier.width(112.dp))
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        windowInsets = WindowInsets(0),
    )
}

private val demoTools = listOf(
    "Crop" to BenchIcons.Crop, "Straighten" to BenchIcons.Straighten, "Resize" to BenchIcons.Resize,
    "Markup" to BenchIcons.Markup, "Save" to BenchIcons.Save,
)

/** A card in BenchScaffold with a rail of five tools and pickers as controls. `pb.cardsize=WxH` (default 1200x800). */
@Composable
fun ScaffoldScene(extras: HostExtras) {
    val size = extras.string("pb.cardsize")?.split('x')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: listOf(1200, 800)
    val card = remember { TestPictures.card(size[0], size[1]).asImageBitmap() }
    val viewport = rememberViewportState()
    var tool by rememberSaveable { mutableIntStateOf(3) }
    var colour by rememberSaveable { mutableIntStateOf(MarkPalette[2]) }
    var width by rememberSaveable { mutableFloatStateOf(4f) }
    BenchScaffold(
        topBar = { DemoTopBar("Edit") },
        picture = {
            ZoomableViewport(viewport, IntSize(size[0], size[1]), Modifier.fillMaxSize(), draw = { m ->
                withTransform({ transform(m.toComposeMatrix()) }) { drawImage(card, filterQuality = FilterQuality.Low) }
            })
        },
        rail = { placement ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = if (placement == ToolPlacement.UNDER) Arrangement.SpaceEvenly else Arrangement.SpaceBetween,
            ) {
                demoTools.forEachIndexed { i, (label, icon) ->
                    val on = i == tool
                    Column(
                        Modifier.width(64.dp).padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconButton(
                            onClick = { tool = i },
                            modifier = Modifier.size(48.dp).background(
                                if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(16.dp),
                            ),
                        ) { Icon(painterResource(icon), label) }
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        controls = {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                ColourRow(MarkPalette, colour, { colour = it })
                Spacer(Modifier.height(8.dp))
                SizePicker(width, 1f..24f, listOf(2f, 4f, 8f, 16f), { width = it }, {}, colour = colour)
            }
        },
    )
}

@Composable
private fun SceneColumn(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp, end = 120.dp))
        content()
    }
}

@Composable
fun PickersScene() {
    var mark by rememberSaveable { mutableIntStateOf(MarkPalette[0]) }
    var back by rememberSaveable { mutableIntStateOf(BackgroundPalette[4]) }
    var stroke by rememberSaveable { mutableFloatStateOf(6f) }
    var letter by rememberSaveable { mutableFloatStateOf(28f) }
    SceneColumn("Pickers") {
        Text("Mark colour", style = MaterialTheme.typography.labelLarge)
        ColourRow(MarkPalette, mark, { mark = it })
        Spacer(Modifier.height(12.dp))
        Text("Background", style = MaterialTheme.typography.labelLarge)
        ColourRow(BackgroundPalette, back, { back = it }, tagPrefix = "pb.bg.")
        Spacer(Modifier.height(12.dp))
        Text("Disabled (version 1.2: a join with a cut pending)", style = MaterialTheme.typography.labelLarge)
        ColourRow(MarkPalette, mark, {}, tagPrefix = "pb.dis.", enabled = false)
        Spacer(Modifier.height(16.dp))
        Text("Stroke", style = MaterialTheme.typography.labelLarge)
        SizePicker(stroke, 1f..24f, listOf(2f, 4f, 8f, 16f), { stroke = it }, {}, colour = mark)
        Spacer(Modifier.height(16.dp))
        Text("Text", style = MaterialTheme.typography.labelLarge)
        SizePicker(letter, 12f..96f, listOf(16f, 28f, 48f, 72f), { letter = it }, {}, tag = "pb.letter", preview = SizePreview.LETTER, colour = mark)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconsScene() {
    SceneColumn("Icons (${BenchIcons.all.size}) at 24 dp") {
        // The editor's top bar as T05 builds it (52 dp row, 48 dp IconButtons, default 24 dp Icons): Back, Undo, Redo, Reset all, Home (v1.3).
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            for (res in listOf(BenchIcons.Back, BenchIcons.Undo, BenchIcons.Redo, BenchIcons.ResetAll, BenchIcons.Home)) {
                IconButton(onClick = {}) { Icon(painterResource(res), null) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, res) in BenchIcons.all) {
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(painterResource(res), name) }
                    Text(name, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/** Version 1.6 (M18): the blur tool's icons at 24 dp beside their neighbours, and the Solid colour row, black selected. */
@Composable
fun BlurScene() {
    var solid by rememberSaveable { mutableIntStateOf(CoverPalette[0]) }
    SceneColumn("Blur (v1.6)") {
        val rows = listOf(
            listOf("Crop" to BenchIcons.Crop, "Markup" to BenchIcons.Markup, "Blur" to BenchIcons.Blur, "Resize" to BenchIcons.Resize),
            listOf("Freehand" to BenchIcons.Freehand, "Circle" to BenchIcons.Circle, "Oval" to BenchIcons.Oval),
            listOf("Square" to BenchIcons.Square, "Bar" to BenchIcons.Bar, "Star" to BenchIcons.Star),
        )
        for (row in rows) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for ((name, res) in row) {
                    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = {}) { Icon(painterResource(res), null) }
                        Text(name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Text("Solid colour", style = MaterialTheme.typography.labelLarge)
        ColourRow(CoverPalette, solid, { solid = it }, tagPrefix = "pb.cover.")
    }
}

@Composable
fun FormatsScene() {
    val lines = listOf(
        Formats.bytes(999), Formats.bytes(1_000), Formats.bytes(500_000), Formats.bytes(1_941_233), Formats.bytes(12_345_678),
        Formats.bytesExact(1_941_233),
        Formats.dimensions(8160, 6120) + "  (" + Formats.megapixels(8160, 6120) + ")",
        Formats.dimensions(4000, 3000) + "  (" + Formats.megapixels(4000, 3000) + ")",
        Formats.dimensions(600, 500) + "  (" + Formats.megapixels(600, 500) + ")",
        Formats.capNotice(IntSize(24480, 12240), Limits.capToPixels(IntSize(24480, 12240)), CapSubject.JOIN),
        Formats.capNotice(IntSize(9600, 7200), Limits.capToPixels(IntSize(9600, 7200))),
    )
    SceneColumn("Formats") {
        for (l in lines) Text(l, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScene() {
    var seg by remember { mutableIntStateOf(0) }
    var on by remember { mutableStateOf(true) }
    SceneColumn("Theme: ${if (BenchColors.isDark) "dark" else "light"}") {
        val cs = MaterialTheme.colorScheme
        val swatches = listOf(
            "background" to cs.background, "surface" to cs.surface, "surfaceContainerLow" to cs.surfaceContainerLow,
            "surfaceContainer" to cs.surfaceContainer, "surfaceContainerHigh" to cs.surfaceContainerHigh,
            "primary" to cs.primary, "primaryContainer" to cs.primaryContainer, "secondaryContainer" to cs.secondaryContainer,
            "outline" to cs.outline, "backdrop" to BenchColors.backdrop,
        )
        for ((n, c) in swatches) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Box(Modifier.size(width = 56.dp, height = 24.dp).background(c, RoundedCornerShape(6.dp)).border(1.dp, cs.outlineVariant, RoundedCornerShape(6.dp)))
                Text(n, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Save a copy", style = MaterialTheme.typography.titleMedium)
                Text("JPEG at quality 92, 1.94 MB. No metadata is kept.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        SingleChoiceSegmentedButtonRow {
            listOf("JPEG", "PNG").forEachIndexed { i, l ->
                SegmentedButton(selected = seg == i, onClick = { seg = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {}) { Text(stringResource(R.string.pb_save)) }
            FilledTonalButton(onClick = {}) { Text(stringResource(R.string.pb_share)) }
            OutlinedButton(onClick = {}) { Text(stringResource(R.string.pb_cancel)) }
            TextButton(onClick = {}) { Text(stringResource(R.string.pb_reset)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Switch(on, { on = it })
            Text("Remember the format", modifier = Modifier.padding(start = 12.dp))
        }
        Text("This picture is 9,600 x 7,200 (69 MP). It will be saved at 9,237 x 6,928.", color = cs.error, modifier = Modifier.padding(top = 8.dp))
    }
}

/** "Pick 1" and "Pick many" through SystemPicturePicker; logs `PB_PICKER result n=<count>` (counts only, never a URI). */
@Composable
fun PickerScene() {
    val picker = remember { SystemPicturePicker() }
    var last by rememberSaveable { mutableStateOf("nothing yet") }
    val one = picker.rememberLauncher(1) { last = "Pick 1: ${it.size} picture(s)"; Log.i("PB_PICKER", "result one n=${it.size}") }
    val many = picker.rememberLauncher(Limits.JOIN_MAX_CELLS) { last = "Pick many: ${it.size} picture(s)"; Log.i("PB_PICKER", "result many n=${it.size}") }
    val all = picker.rememberLauncher(PicturePicker.NO_LIMIT) { last = "Pick all: ${it.size} picture(s)"; Log.i("PB_PICKER", "result all n=${it.size}") }
    SceneColumn("Picker") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { one.launch() }) { Text("Pick 1") }
            Button(onClick = { many.launch() }) { Text("Pick many") }
            OutlinedButton(onClick = { all.launch() }) { Text("No limit") }
        }
        Text("System maximum: ${SystemPicturePicker.systemMaxItems()}", modifier = Modifier.padding(top = 12.dp))
        Text("Last result: $last", modifier = Modifier.padding(top = 4.dp))
    }
}
