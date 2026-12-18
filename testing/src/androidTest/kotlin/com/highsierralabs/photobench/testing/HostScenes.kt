package com.highsierralabs.photobench.testing

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import java.io.File

/** What CleanCheck finds in each fixture, kinds only (the host's dirty-files scene). */
internal object DirtyFilesReport {
    fun files(): List<Pair<String, ByteArray>> = listOf(
        "plain JPEG" to Fixtures.plainJpeg(),
        "Ultra HDR-like JPEG" to Fixtures.ultraHdrLikeJpeg(),
        "JPEG with every kind" to Fixtures.withMeta(Fixtures.plainJpeg(), FixtureFormat.JPEG, FabricatedMeta.FULL),
        "PNG with every kind" to Fixtures.pngWithEverything(),
        "WebP with every kind" to Fixtures.webpWithEverything(),
    )

    fun lines(context: Context): List<String> = buildList {
        for ((label, bytes) in files()) {
            val f = File(context.cacheDir, "pbtest-host-${label.replace(' ', '-')}")
            f.writeBytes(bytes)
            val found = CleanCheck.findings(f)
            add("$label (${bytes.size} bytes): ${if (found.isEmpty()) "clean" else "${found.size} findings"}")
            found.forEach { add("    $it") }
            f.delete()
        }
    }
}

@Composable
internal fun DirtyFilesScene() {
    val context = LocalContext.current
    val lines = remember { DirtyFilesReport.lines(context) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Dirty fixtures: what CleanCheck finds (kinds only)", style = MaterialTheme.typography.titleMedium)
        for (l in lines) Text(l, style = MaterialTheme.typography.bodySmall)
    }
}

/** The eight oriented JPEG fixtures decoded without orientation: the stored pixels. */
@Composable
internal fun OrientationsScene() {
    val images = remember {
        (1..8).map { n ->
            val bytes = Fixtures.orientedJpeg(n, 300, 200)
            n to BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Oriented fixtures, stored pixels (orientation not applied)", style = MaterialTheme.typography.titleSmall)
        for (row in images.chunked(2)) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((n, img) in row) {
                    Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("orientation $n", style = MaterialTheme.typography.labelMedium)
                        Image(img, "orientation $n", contentScale = ContentScale.Fit, filterQuality = FilterQuality.None,
                            modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
