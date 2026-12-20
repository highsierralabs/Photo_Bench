package com.highsierralabs.photobench

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.BenchScaffold
import com.highsierralabs.photobench.ui.common.ColourStyle
import com.highsierralabs.photobench.ui.common.ToolPlacement

/** Whether any picture chooser exists: the Photo Picker (or its backport), or a document picker for images (M2, §10). */
internal fun pickerAvailable(context: Context): Boolean =
    ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context) ||
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").resolveActivity(context.packageManager) != null

/** The first screen: three ways in and the help screen (IN-1, IN-2, OUT-5). */
@Composable
fun HomeScreen(app: AppViewModel) {
    val context = LocalContext.current
    val picker = (context.applicationContext as PhotoBenchApp).picker
    val one = picker.rememberLauncher(1) { app.onPickedOne(it) }
    val several = picker.rememberLauncher(Limits.JOIN_MAX_CELLS) { app.onPickedSeveral(it) }
    val clean = picker.rememberLauncher(PicturePicker.NO_LIMIT) { app.onPickedClean(it) }
    val launch = { l: () -> Unit -> if (pickerAvailable(context)) l() else app.noPicker() }
    val busy = app.busy

    BenchScaffold(
        modifier = Modifier.testTag(AppTags.HOME_ROOT),
        topBar = {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                ColoursButton(context.applicationContext as PhotoBenchApp)
                IconButton(onClick = { app.openAbout() }, modifier = Modifier.testTag(AppTags.HELP)) {
                    Icon(painterResource(BenchIcons.Info), stringResource(R.string.home_help))
                }
            }
        },
        picture = {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The launcher icon, drawn here (painterResource cannot draw an adaptive icon).
                Box(Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxSize()) {}
                    Icon(
                        painterResource(BenchIcons.Crop),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.home_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.home_share_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
            }
        },
        controls = { placement ->
            // v1.4: four ways in. A short window (phone landscape) gets compact rows, so all four fit without a scroll.
            val compact = LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 8.dp else if (placement == ToolPlacement.UNDER) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
            ) {
                if (busy != null) {
                    Column(Modifier.fillMaxWidth().testTag(AppTags.BUSY)) {
                        Text(busy, style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                }
                // v1.4 (GL-1): the gallery, above "Edit a picture"; it needs no picker of its own.
                Action(BenchIcons.Gallery, R.string.home_open_gallery, R.string.home_open_gallery_sub, AppTags.OPEN_GALLERY, busy == null, compact) { app.openGallery() }
                Action(BenchIcons.Crop, R.string.home_open_one, R.string.home_open_one_sub, AppTags.OPEN_ONE, busy == null, compact) { launch { one.launch() } }
                Action(BenchIcons.LayoutGrid, R.string.home_open_several, R.string.home_open_several_sub, AppTags.OPEN_SEVERAL, busy == null, compact) {
                    launch { several.launch() }
                }
                Action(BenchIcons.Clean, R.string.home_remove_metadata, R.string.home_remove_metadata_sub, AppTags.REMOVE_METADATA, busy == null, compact) {
                    launch { clean.launch() }
                }
            }
        },
    )
}

/**
 * (v1.5) The colours the app wears: a button on the home's bar and a menu of the two styles. The choice applies at once,
 * to every screen, and is kept; light or dark still follows the system.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ColoursButton(pb: PhotoBenchApp) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(AppTags.COLOURS)) {
            Icon(painterResource(BenchIcons.Palette), stringResource(R.string.home_colours))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.semantics { testTagsAsResourceId = true }) {
            ColoursChoice(pb, ColourStyle.NEUTRAL, R.string.home_colours_neutral, R.string.home_colours_neutral_sub, AppTags.COLOURS_NEUTRAL) { open = false }
            ColoursChoice(pb, ColourStyle.PASTEL, R.string.home_colours_pastel, R.string.home_colours_pastel_sub, AppTags.COLOURS_PASTEL) { open = false }
        }
    }
}

@Composable
private fun ColoursChoice(pb: PhotoBenchApp, style: ColourStyle, title: Int, subtitle: Int, tag: String, close: () -> Unit) {
    val chosen = pb.colourStyle == style
    DropdownMenuItem(
        text = {
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        leadingIcon = { RadioButton(selected = chosen, onClick = null) },
        onClick = {
            pb.chooseColours(style)
            close()
        },
        modifier = Modifier.testTag(tag).semantics {
            role = Role.RadioButton
            selected = chosen
        },
    )
}

/** Below this window height (dp) the home's rows are compact (v1.4: four rows in phone landscape). */
private const val COMPACT_HEIGHT_DP = 480

@Composable
private fun Action(icon: Int, title: Int, subtitle: Int, tag: String, enabled: Boolean, compact: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = if (compact) 6.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(if (compact) 36.dp else 44.dp).clip(RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxSize()) {}
                Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (compact) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
