package com.highsierralabs.photobench.feature.clean

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.core.model.MetaField
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.Formats

/**
 * The metadata viewer (OUT-8, T09 M5): a full page over the clean screen with the picture's name at the top, then every
 * group the listing has, in MetaGroup order, each field as label over value, XMP in monospace, and the blocks shown only as
 * present with their size. Read-only: the values are not selectable (selection would offer Copy) and nothing is logged.
 * Back (the system's or the button) closes it.
 */
@Composable
internal fun MetadataViewer(state: ViewerState, onClose: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onClose)
    Surface(modifier.fillMaxSize().testTag(CleanTags.VIEWER), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag(CleanTags.VIEWER_BACK)) {
                    Icon(painterResource(BenchIcons.Back), contentDescription = ViewerWording.CLOSE)
                }
                Column(Modifier.padding(start = 4.dp).weight(1f)) {
                    Text(ViewerWording.TITLE, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider()
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                // A wide window (phone landscape, tablet): label beside value, so a screen holds about twice the fields.
                val wide = maxWidth >= WIDE_LIST
                val listing = state.listing
                when {
                    state.failed -> Text(ViewerWording.FAILED, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(24.dp).testTag(CleanTags.VIEWER_NOTES))
                    listing == null -> Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text(ViewerWording.READING, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                    else -> {
                        val notes = ViewerWording.notes(listing, state.heic)
                        val sections = ViewerWording.sections(listing)
                        LazyColumn(
                            Modifier.widthIn(max = 720.dp).fillMaxSize().testTag(CleanTags.VIEWER_LIST),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (notes.isNotEmpty()) item {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                ) {
                                    Text(
                                        notes.joinToString("\n"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(12.dp).testTag(CleanTags.VIEWER_NOTES),
                                    )
                                }
                            }
                            for (section in sections) {
                                item { Heading(section.heading, CleanTags.viewerGroup(section.group.name)) }
                                items(section.fields) { f -> FieldRow(f, section.monospace, wide) }
                            }
                            if (listing.blocks.isNotEmpty()) {
                                item { Heading(ViewerWording.BLOCKS, CleanTags.VIEWER_BLOCKS) }
                                item {
                                    Text(
                                        ViewerWording.BLOCKS_NOTE,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                }
                                items(listing.blocks) { b ->
                                    Text(ViewerWording.blockLine(b, Formats::bytes), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, tag: String) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() }.testTag(tag),
        )
        HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** At this list width and over, a field's label sits beside its value (XMP's text stays under its label). */
private val WIDE_LIST = 560.dp

/** Label over value, or beside it on a wide list; read as one by TalkBack. Never selectable, never logged. */
@Composable
private fun FieldRow(field: MetaField, monospace: Boolean, wide: Boolean) {
    val style = if (monospace) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge
    if (wide && !monospace) {
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
            Text(
                field.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.36f).padding(end = 16.dp, top = 2.dp),
            )
            Text(field.value, style = style, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(0.64f))
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}) {
        Text(field.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // An XMP packet that holds nothing says so in plain words; its markup, if any, follows as it is in the file.
        val note = if (monospace) ViewerWording.xmpNote(field.value) else null
        if (note != null) Text(note, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (note != ViewerWording.XMP_NO_TEXT) Text(field.value, style = style, color = MaterialTheme.colorScheme.onSurface)
    }
}
