package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import kotlin.math.min

/**
 * T04's debug host, for looking only (`node scripts/device.mjs host T04 --on phone --extra pb.scene=<s>`). Scenes:
 * `card` (default): a test card opened through open, painted at screen size by paint in the OUTPUT frame with BoxMarkPainter,
 * a document with a crop, a quarter turn, +7.3 degrees and four marks; `frame`: the same in the TURNED frame; `export`: the
 * screen painting beside the document exported as PNG.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        val parts = remember { ImagingFactory.create(context, BoxMarkPainter, PassThroughStripper) }
        var services by remember { mutableStateOf<Services?>(null) }
        var doc by remember { mutableStateOf<EditDoc?>(null) }
        var preview by remember { mutableStateOf<Preview?>(null) }
        var exported by remember { mutableStateOf<Bitmap?>(null) }
        val scene = extras.string("pb.scene") ?: "card"
        LaunchedEffect(Unit) {
            val session = parts.sessions.create()
            services = Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session)
            val card = TestPictures.card(1200, 800)
            val fx = FixtureUris.png(context, "host-card.png", card)
            card.recycle()
            val ref = (parts.imaging.open(fx.uri, session) as OpenResult.Opened).ref
            val d = hostDoc(ref)
            preview = parts.imaging.loadPreview(ref, 2048)
            doc = d
            if (scene == "export") {
                val r = parts.imaging.export(d, ExportRequest.Quality(OutputFormat.PNG))
                if (r is com.highsierralabs.photobench.contracts.ExportResult.Encoded) {
                    exported = SavedFiles.decode(r.file.file)
                    r.file.delete()
                }
            }
        }
        DisposableEffect(Unit) { onDispose { preview?.release() } }
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                val s = services
                if (s == null) return@Surface
                CompositionLocalProvider(LocalServices provides s) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("T04 host: $scene", style = MaterialTheme.typography.titleMedium)
                        val d = doc
                        val p = preview
                        if (d != null && p != null) {
                            val frame = if (scene == "frame") ToolFrame.TURNED else ToolFrame.OUTPUT
                            if (scene == "export") {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Painted(Modifier.weight(1f).fillMaxSize(), s, d, p, frame)
                                    exported?.let {
                                        Image(it.asImageBitmap(), "export", Modifier.weight(1f).fillMaxSize().background(Color(0xFF303030)), contentScale = ContentScale.Fit)
                                    } ?: Text("exporting...", Modifier.weight(1f))
                                }
                                Text("left: paint (screen, from the preview); right: export (PNG, full resolution)")
                            } else {
                                Painted(Modifier.weight(1f).fillMaxSize(), s, d, p, frame)
                                Text("${frame.name}: ${d.outputPixelSize()} from ${d.sourceSize}, 4 box marks")
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Painted(modifier: Modifier, s: Services, doc: EditDoc, preview: Preview, frame: ToolFrame) {
        Box(modifier.background(Color(0xFF303030))) {
            Canvas(Modifier.fillMaxSize()) {
                val f: IntSize = if (frame == ToolFrame.OUTPUT) doc.outputPixelSize() else doc.geometry.turnedFrameSize(doc.sourceSize)
                val k = min(size.width / f.width, size.height / f.height).toDouble()
                val frameToCanvas = Affine.scale(k) then Affine.translate((size.width - f.width * k) / 2, (size.height - f.height * k) / 2)
                drawIntoCanvas { s.imaging.paint(it.nativeCanvas, doc, preview, frame, frameToCanvas) }
            }
        }
    }

    companion object {
        /** A crop inside the straightened, quarter-turned card, and four marks. */
        fun hostDoc(ref: SourceRef): EditDoc {
            val frame = ref.size.swapped()
            val g = Geometry(1, false, 7.3, RectD(120.0, 150.0, frame.width - 60.0, frame.height - 200.0), false)
            val colours = listOf(0xFFFFFFFF.toInt(), 0xFF00FFFF.toInt(), 0xFFFF00FF.toInt(), 0xFF000000.toInt())
            val marks = (0 until 4).map { i ->
                val c = Vec2(ref.size.width * (0.3 + 0.4 * (i % 2)), ref.size.height * (0.3 + 0.4 * (i / 2)))
                Mark.Line(i + 1L, Affine.translate(c.x, c.y), colours[i], 30.0, Vec2(-50.0, 0.0), Vec2(50.0, 0.0))
            }
            return EditDoc(ref, g, marks = marks)
        }
    }
}
