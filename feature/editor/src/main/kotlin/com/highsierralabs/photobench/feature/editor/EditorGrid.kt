package com.highsierralabs.photobench.feature.editor

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.highsierralabs.photobench.ui.common.ToolPlacement

/**
 * (v1.4.2) The editor's grid over the picture: 3 x 3, 4 x 4 or the golden ratio, the same fractions across and down.
 * [tag] is the stored value and the chooser's test-tag suffix.
 */
enum class GridPattern(val tag: String, val fractions: FloatArray) {
    THIRDS("3x3", floatArrayOf(1f / 3f, 2f / 3f)),
    QUARTERS("4x4", floatArrayOf(0.25f, 0.5f, 0.75f)),

    /** The phi grid: lines at 1 - 1/phi and 1/phi, so each outer part is to the middle one as 1 is to phi - 1. */
    GOLDEN("golden", floatArrayOf(1f - INV_PHI, INV_PHI));

    companion object {
        fun ofTag(tag: String?): GridPattern? = entries.firstOrNull { it.tag == tag }
    }
}

private const val INV_PHI: Float = 0.618034f

/** What is stored: whether the grid shows while editing, and the pattern (kept while the grid is off). */
data class GridSetting(val shown: Boolean = false, val pattern: GridPattern = GridPattern.THIRDS)

interface GridStore {
    fun load(): GridSetting
    fun save(setting: GridSetting)
}

/** The setting in the app's own preferences file, like the gallery's view (no permission, nothing leaves the device). */
class PrefsGridStore(context: Context) : GridStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun load(): GridSetting =
        GridSetting(prefs.getBoolean(KEY_SHOWN, false), GridPattern.ofTag(prefs.getString(KEY_PATTERN, null)) ?: GridPattern.THIRDS)

    override fun save(setting: GridSetting) {
        prefs.edit().putBoolean(KEY_SHOWN, setting.shown).putString(KEY_PATTERN, setting.pattern.tag).apply()
    }

    companion object {
        const val FILE: String = "pb_editor_view"
        const val KEY_SHOWN: String = "grid_shown"
        const val KEY_PATTERN: String = "grid_pattern"
    }
}

/**
 * The grid setting the editor screen and the crop view read (in the draw phase). "None" hides the grid while editing and
 * keeps the pattern: a crop drag always shows a grid, the last one chosen (3 x 3 until another is).
 */
@Stable
class EditorGrid(private val store: GridStore? = null) {
    private var setting by mutableStateOf(store?.load() ?: GridSetting())

    /** The grid shows over the picture while editing. */
    val shown: Boolean get() = setting.shown

    /** The pattern a drawn grid uses, shown or not. */
    val pattern: GridPattern get() = setting.pattern

    /** The chooser's value: null for "None". */
    val choice: GridPattern? get() = if (setting.shown) setting.pattern else null

    /** [p] null is "None". */
    fun choose(p: GridPattern?) {
        val next = if (p == null) setting.copy(shown = false) else GridSetting(true, p)
        if (next == setting) return
        setting = next
        store?.save(next)
    }
}

/** The editor screen provides its grid; a tool hosted without one gets a grid that is off, 3 x 3 for a crop drag. */
val LocalEditorGrid = compositionLocalOf { EditorGrid() }

/** The chooser's test tags: `pb.editor.grid.none`, `pb.editor.grid.3x3`, `.4x4`, `.golden`. */
object GridTags {
    const val ROW: String = "pb.editor.grid"
    fun choice(p: GridPattern?): String = "$ROW.${p?.tag ?: "none"}"
}

private val GridLight = Color(0xFFFFFFFF)
private val GridShade = Color(0x59000000)

/** One grid line: a 1 dp white hair over a 1 dp shadow beside it, so it reads on light and dark pictures alike. */
internal fun DrawScope.gridLine(a: Offset, b: Offset, vertical: Boolean, alpha: Float) {
    val hair = 1.dp.toPx()
    val dx = if (vertical) hair else 0f
    val dy = if (vertical) 0f else hair
    drawLine(GridShade, Offset(a.x + dx, a.y + dy), Offset(b.x + dx, b.y + dy), hair)
    drawLine(GridLight.copy(alpha = alpha), a, b, hair)
}

/** [pattern]'s lines inside the rectangle l, t, r, b (screen px). No allocation. */
internal fun DrawScope.drawGridLines(l: Float, t: Float, r: Float, b: Float, pattern: GridPattern, alpha: Float = GRID_ALPHA) {
    if (r - l < 1f || b - t < 1f) return
    for (f in pattern.fractions) {
        val x = l + (r - l) * f
        gridLine(Offset(x, t), Offset(x, b), vertical = true, alpha = alpha)
    }
    for (f in pattern.fractions) {
        val y = t + (b - t) * f
        gridLine(Offset(l, y), Offset(r, y), vertical = false, alpha = alpha)
    }
}

internal const val GRID_ALPHA: Float = 0.7f

/**
 * The chooser under every tool's controls and the no-tool panel: "Grid", then None, 3 x 3, 4 x 4 and Golden as compact
 * chips of one width (40 dp touch height, as the resize presets).
 */
@Composable
internal fun GridChooser(grid: EditorGrid, placement: ToolPlacement) {
    val choices = listOf(null, GridPattern.THIRDS, GridPattern.QUARTERS, GridPattern.GOLDEN)
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = if (placement == ToolPlacement.UNDER) Alignment.Center else Alignment.CenterStart) {
        Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().testTag(GridTags.ROW), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pb_grid), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val current = grid.choice
                    for (p in choices) {
                        val description = stringResource(descriptionOf(p))
                        CompactChip(
                            label = stringResource(labelOf(p)),
                            selected = p == current,
                            modifier = Modifier.weight(1f).testTag(GridTags.choice(p)).semantics { contentDescription = description },
                        ) { grid.choose(p) }
                    }
                }
            }
        }
    }
}

private fun labelOf(p: GridPattern?): Int = when (p) {
    null -> R.string.pb_grid_none
    GridPattern.THIRDS -> R.string.pb_grid_thirds
    GridPattern.QUARTERS -> R.string.pb_grid_quarters
    GridPattern.GOLDEN -> R.string.pb_grid_golden
}

private fun descriptionOf(p: GridPattern?): Int = when (p) {
    null -> R.string.pb_grid_none_description
    GridPattern.THIRDS -> R.string.pb_grid_thirds_description
    GridPattern.QUARTERS -> R.string.pb_grid_quarters_description
    GridPattern.GOLDEN -> R.string.pb_grid_golden_description
}

/**
 * (v1.4) A compact chip: a filter chip's look (outline, the secondary container when chosen) with 2 dp inside its edges
 * instead of the chip's 8 dp, so four in a row fit the side panel in phone landscape. Selectable for TalkBack. The label
 * steps down to fit (8 sp at the least).
 */
@Composable
internal fun CompactChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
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
