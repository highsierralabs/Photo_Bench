package com.highsierralabs.photobench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.ui.common.BenchIcons

/**
 * The help screen (M5): what the app does, the privacy facts, the limits (Ultra HDR), who made it and its own MIT
 * License (v1.3.4), the libraries' licence and the version.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    var showLicence by rememberSaveable { mutableStateOf(false) }
    var showAppLicence by rememberSaveable { mutableStateOf(false) }
    // Back from the licence text returns to the help screen, where the user came from (A-2); registered after the
    // screen's own handler, so it wins while the text is open.
    BackHandler(enabled = showLicence) { showLicence = false }
    BackHandler(enabled = showAppLicence) { showAppLicence = false }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().testTag(AppTags.ABOUT_ROOT).semantics { testTagsAsResourceId = true }) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(painterResource(BenchIcons.Back), stringResource(com.highsierralabs.photobench.ui.common.R.string.pb_back)) }
                Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleLarge)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Column(Modifier.widthIn(max = 640.dp)) {
                    Section(R.string.about_what_heading) {
                        Para(R.string.about_what)
                        // v1.6, BL-7: what the Blur tool is, and that only Solid is sure to hide a thing.
                        Para(R.string.about_blur)
                    }
                    Section(R.string.about_privacy_heading) {
                        Para(R.string.about_privacy_network)
                        Para(R.string.about_privacy_sees)
                        Para(R.string.about_privacy_copies)
                        Para(R.string.about_privacy_metadata)
                        Para(R.string.about_privacy_name)
                    }
                    Section(R.string.about_limits_heading) {
                        Para(R.string.about_limits_hdr)
                        Para(R.string.about_limits_heic)
                        Para(R.string.about_limits_orientation)
                    }
                    Section(R.string.about_share_heading) {
                        Para(R.string.about_share_targets)
                    }
                    // v1.3.4: plain text, not links: the app has no network permission and opens nothing outside itself.
                    Section(R.string.about_made_heading) {
                        Column(Modifier.testTag(AppTags.MADE_BY)) {
                            Para(R.string.about_made_by)
                            Para(R.string.about_source)
                            Para(R.string.about_app_licence)
                        }
                        TextButton(onClick = { showAppLicence = !showAppLicence }, modifier = Modifier.testTag(AppTags.APP_LICENCE_TOGGLE)) {
                            Text(stringResource(if (showAppLicence) R.string.about_app_licence_hide else R.string.about_app_licence_show))
                        }
                        if (showAppLicence) {
                            val paragraphs = remember {
                                Licence.paragraphs(context.resources.openRawResource(R.raw.mit_license).bufferedReader().use { it.readText() })
                            }
                            Column(Modifier.testTag(AppTags.APP_LICENCE)) {
                                for (p in paragraphs) Text(p, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                            }
                        }
                    }
                    Section(R.string.about_licences_heading) {
                        Para(R.string.about_licences)
                        TextButton(onClick = { showLicence = !showLicence }, modifier = Modifier.testTag(AppTags.LICENCE_TOGGLE)) {
                            Text(stringResource(if (showLicence) R.string.about_licence_hide else R.string.about_licence_show))
                        }
                        if (showLicence) {
                            // The normal text style, one unwrapped paragraph each, in the screen's own scroll (A-2).
                            val paragraphs = remember {
                                Licence.paragraphs(context.resources.openRawResource(R.raw.apache_license_2_0).bufferedReader().use { it.readText() })
                            }
                            Column(Modifier.testTag(AppTags.LICENCE)) {
                                for (p in paragraphs) Text(p, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.about_version, version),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(heading: Int, body: @Composable () -> Unit) {
    Text(
        stringResource(heading),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 6.dp),
    )
    body()
}

@Composable
private fun Para(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
}
