package com.highsierralabs.photobench.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.highsierralabs.photobench.core.model.Argb
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Mark colours (T06 §10): white, black, red, orange, yellow, green, blue, pink. */
val MarkPalette: List<Int> = listOf(
    Argb.WHITE, Argb.BLACK,
    0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFFD81B60.toInt(),
)

/** Join backgrounds: white, black, mid grey, paper, ink blue, then MarkPalette's six colours. */
val BackgroundPalette: List<Int> = listOf(
    Argb.WHITE, Argb.BLACK, 0xFF808080.toInt(), 0xFFF5F0E6.toInt(), 0xFF1A1A2E.toInt(),
) + MarkPalette.drop(2)

/** The colours of a Solid area (BL-5, v1.6): black (a new one's) first, then white, mid grey and [MarkPalette]'s six; all opaque. */
val CoverPalette: List<Int> = listOf(Argb.BLACK, Argb.WHITE, 0xFF808080.toInt()) + MarkPalette.drop(2)

/** The string resource naming a colour of [MarkPalette], [BackgroundPalette] or [CoverPalette]; null for any other colour. */
@StringRes
internal fun colourNameRes(argb: Int): Int? = when (argb) {
    Argb.WHITE -> R.string.pb_colour_white
    Argb.BLACK -> R.string.pb_colour_black
    0xFF808080.toInt() -> R.string.pb_colour_grey
    0xFFF5F0E6.toInt() -> R.string.pb_colour_paper
    0xFF1A1A2E.toInt() -> R.string.pb_colour_navy
    0xFFE53935.toInt() -> R.string.pb_colour_red
    0xFFFB8C00.toInt() -> R.string.pb_colour_orange
    0xFFFDD835.toInt() -> R.string.pb_colour_yellow
    0xFF43A047.toInt() -> R.string.pb_colour_green
    0xFF1E88E5.toInt() -> R.string.pb_colour_blue
    0xFFD81B60.toInt() -> R.string.pb_colour_pink
    else -> null
}

/**
 * One swatch per colour (48 dp target, 36 dp disc with a hairline so white and black both show on either scheme); the
 * selected one is ringed and checked. Swatch i is tagged "<tagPrefix><i>"; each is a radio button to accessibility, announced
 * by its colour's name and place ("Red, 3 of 8", then ", selected" when it is; "Colour" for a colour with no name). Wraps
 * onto more lines when the width runs out. With [enabled] false (version 1.2, M10: the join while a cut is pending) the
 * swatches take no tap, are disabled to accessibility and are drawn at 38% (Material's disabled alpha). [minCell] is the
 * narrowest a swatch may get before the row wraps (T11: 36 dp lets nine fit the side panel inside its margins).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColourRow(
    palette: List<Int>,
    selected: Int?,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "pb.colour.",
    enabled: Boolean = true,
    minCell: Dp = 40.dp,
) {
    val ring = MaterialTheme.colorScheme.onSurface
    val hairline = MaterialTheme.colorScheme.outline
    val selectedWord = stringResource(R.string.pb_colour_selected)
    BoxWithConstraints(modifier) {
        // One line when every swatch gets at least minCell of width (at 40 dp: 8 colours on a phone, or in the 360 dp side panel);
        // otherwise they wrap at 48 dp.
        val n = palette.size.coerceAtLeast(1)
        val fitted = if (constraints.hasBoundedWidth) maxWidth / n else 48.dp
        val oneLine = fitted >= minCell
        val cell = if (oneLine) minOf(fitted, 56.dp) else 48.dp
        val disc = minOf(36.dp, cell - 8.dp)
        val swatches: @Composable () -> Unit = {
            palette.forEachIndexed { i, argb ->
                val isSelected = selected == argb
                val name = stringResource(colourNameRes(argb) ?: R.string.pb_colour_unnamed)
                val label = stringResource(R.string.pb_colour_swatch, name, i + 1, palette.size)
                Box(
                    Modifier
                        .width(cell).height(48.dp)
                        .alpha(if (enabled) 1f else DISABLED_ALPHA)
                        .clip(CircleShape)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = { onPick(argb) })
                        .semantics { contentDescription = if (isSelected) "$label, $selectedWord" else label }
                        .testTag("$tagPrefix$i"),
                    contentAlignment = Alignment.Center,
                ) {
                    val c = argbColor(argb)
                    if (isSelected) Box(Modifier.size(disc + 8.dp).border(2.5.dp, ring, CircleShape))
                    Box(
                        Modifier.size(if (isSelected) disc - 4.dp else disc).clip(CircleShape).background(c)
                            .border(1.dp, hairline.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                painterResource(BenchIcons.Check), contentDescription = null, modifier = Modifier.size(18.dp),
                                tint = if (c.luminance() > 0.45f) Color.Black else Color.White,
                            )
                        }
                    }
                }
            }
        }
        if (oneLine) Row(content = { swatches() }) else FlowRow(content = { swatches() })
    }
}

private const val DISABLED_ALPHA = 0.38f

enum class SizePreview { STROKE, LETTER }

/**
 * A preview of a stroke or a letter at the chosen size in colour, a slider over rangeDp and preset chips. onChange while the
 * slider moves, onChangeFinished when it is let go and after a chip. Tags: "<tag>.slider", "<tag>.preset.<i>", "<tag>.preview".
 * The preview grows with the value (on a mid-grey card, so white and black both show).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SizePicker(
    valueDp: Float,
    rangeDp: ClosedFloatingPointRange<Float>,
    presetsDp: List<Float>,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "pb.size",
    preview: SizePreview = SizePreview.STROKE,
    colour: Int = Argb.BLACK,
) {
    val c = argbColor(colour)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val boxH = valueDp.coerceIn(rangeDp.start, rangeDp.endInclusive).let { (if (preview == SizePreview.LETTER) it * 1.3f else it + 24f).coerceIn(48f, 132f) }
            Box(
                Modifier.width(if (preview == SizePreview.LETTER) (valueDp * 1.6f).coerceIn(96f, 140f).dp else 96.dp).height(boxH.dp).clip(RoundedCornerShape(12.dp)).background(if (BenchColors.isDark) PreviewCardDark else PreviewCard).testTag("$tag.preview"),
                contentAlignment = Alignment.Center,
            ) {
                when (preview) {
                    SizePreview.STROKE -> Canvas(Modifier.width(72.dp).height(boxH.dp)) {
                        val w = valueDp.dp.toPx()
                        drawLine(c, Offset(w / 2f + 4.dp.toPx(), size.height / 2f), Offset(size.width - w / 2f - 4.dp.toPx(), size.height / 2f), strokeWidth = w, cap = StrokeCap.Round)
                    }
                    SizePreview.LETTER -> Text("Aa", color = c, fontSize = valueDp.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    "${stringResource(R.string.pb_size_label)} ${sizeText(valueDp)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = valueDp.coerceIn(rangeDp.start, rangeDp.endInclusive),
                    onValueChange = onChange,
                    onValueChangeFinished = onChangeFinished,
                    valueRange = rangeDp,
                    modifier = Modifier.fillMaxWidth().testTag("$tag.slider"),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presetsDp.forEachIndexed { i, p ->
                FilterChip(
                    selected = abs(p - valueDp) < 0.05f,
                    onClick = { onChange(p); onChangeFinished() },
                    label = { Text(sizeText(p)) },
                    modifier = Modifier.testTag("$tag.preset.$i"),
                )
            }
        }
    }
}

private val PreviewCard = Color(0xFF8C8C8C)
private val PreviewCardDark = Color(0xFF6A6A6A)

private fun sizeText(v: Float): String =
    if (abs(v - v.roundToInt()) < 0.05f) v.roundToInt().toString() else String.format(Locale.ROOT, "%.1f", v)
