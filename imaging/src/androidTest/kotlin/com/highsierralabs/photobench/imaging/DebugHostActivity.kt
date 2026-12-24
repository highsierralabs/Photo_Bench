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
import androidx.compose.ui.graphics.FilterQuality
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
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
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
 * screen painting beside the document exported as PNG; `covers` (v1.6): the same pair for a page of text with an area of each
 * effect; `glass`: that page with a see-through background; `frost`: a face and lines of text, plain and under Frosted 1, 50,
 * 100 and Gaussian 50, painted; `frostpair`: that page beside its export; `solids` (M13.4): a pale Solid over a black patch
 * and an area of each effect across its edge, a row each, paint beside export; `edge` (M13.7): turned and round Solids on the page of
 * text, painted at fit above, and below the end of one, enlarged: the region Preview shows at its closest (one px a saved px), over the export's own px.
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
        var close by remember { mutableStateOf<Bitmap?>(null) }
        val scene = extras.string("pb.scene") ?: "card"
        LaunchedEffect(Unit) {
            val session = parts.sessions.create()
            services = Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session)
            val frost = scene.startsWith("frost")
            val areas = scene == "covers" || scene == "glass" || scene == "frostpair" || scene == "solids" || scene == "edge"
            val card = if (scene == "solids") hiddenPatches() else if (frost) faces() else if (areas) page(scene == "glass") else TestPictures.card(1200, 800)
            val fx = FixtureUris.png(context, "host-card.png", card)
            card.recycle()
            val ref = (parts.imaging.open(fx.uri, session) as OpenResult.Opened).ref
            val d = if (scene == "edge") edgeDoc(ref) else if (scene == "solids") solidsDoc(ref) else if (frost) frostDoc(ref) else if (areas) coversDoc(ref) else hostDoc(ref)
            if (scene == "edge") close = parts.imaging.renderRegion(d, ToolFrame.OUTPUT, EDGE, 1.0).bitmap
            preview = parts.imaging.loadPreview(ref, 2048)
            doc = d
            if (scene == "export" || areas) {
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
                            if (scene == "edge") {
                                Painted(Modifier.weight(1.2f).fillMaxSize(), s, d, p, frame)
                                close?.let { Image(it.asImageBitmap(), "region", Modifier.weight(1f).fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None) }
                                exported?.let {
                                    val part = remember(it) { Bitmap.createBitmap(it, EDGE.left.toInt(), EDGE.top.toInt(), EDGE.width.toInt(), EDGE.height.toInt()) }
                                    Image(part.asImageBitmap(), "export", Modifier.weight(1f).fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
                                }
                                Text("paint at fit; the region Preview shows at its closest; the same px of the export")
                            } else if (scene == "export" || scene == "covers" || scene == "glass" || scene == "frostpair" || scene == "solids") {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Painted(Modifier.weight(1f).fillMaxSize(), s, d, p, frame)
                                    exported?.let {
                                        Image(it.asImageBitmap(), "export", Modifier.weight(1f).fillMaxSize().background(Color(0xFF303030)), contentScale = ContentScale.Fit)
                                    } ?: Text("exporting...", Modifier.weight(1f))
                                }
                                Text("left: paint (screen, from the preview); right: export (PNG, full resolution)")
                            } else {
                                Painted(Modifier.weight(1f).fillMaxSize(), s, d, p, frame)
                                Text("${frame.name}: ${d.outputPixelSize()} from ${d.sourceSize}, ${d.marks.size} box marks")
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
        /** Lines of text of three sizes over a gradient, or over nothing. */
        fun page(clear: Boolean): Bitmap {
            val b = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            if (!clear) {
                p.shader = android.graphics.LinearGradient(0f, 0f, 1200f, 1600f, 0xFFFFE0B2.toInt(), 0xFF80CBC4.toInt(), android.graphics.Shader.TileMode.CLAMP)
                c.drawPaint(p)
                p.shader = null
            }
            for (i in 0 until 26) {
                p.color = if (i % 3 == 0) 0xFFB71C1C.toInt() else 0xFF1A237E.toInt()
                p.textSize = 26f + 14f * (i % 3)
                c.drawText("CODE ${809214 + 137 * i}  Jordan Example  17 Sample Lane  0123456789", 20f, 60f + 60f * i, p)
            }
            return b
        }

        private val FROST_ROWS = listOf(null, CoverEffect.Frosted(1), CoverEffect.Frosted(50), CoverEffect.Frosted(100), CoverEffect.Gaussian(50))
        private const val ROW = 320f

        /** A row for each of [FROST_ROWS]: a face 300 px across (a quarter of the width), and text 24 px tall (1.5% of the long side). */
        fun faces(): Bitmap {
            val b = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            c.drawColor(0xFFF4F1E8.toInt())
            for (i in FROST_ROWS.indices) {
                val y = i * ROW
                p.color = 0xFF6FA0D8.toInt()
                c.drawRect(0f, y, 400f, y + ROW, p)
                p.color = 0xFFEBBE9F.toInt()
                c.drawCircle(200f, y + 160f, 150f, p)
                p.color = 0xFF202020.toInt()
                for (x in listOf(145f, 255f)) c.drawCircle(x, y + 130f, 20f, p)
                p.color = 0xFFB02828.toInt()
                c.drawOval(140f, y + 205f, 260f, y + 245f, p)
                p.color = 0xFF1A1A1A.toInt()
                p.textSize = 33f // capitals 24 px tall
                listOf("CODE ${809214 + 137 * i}  Jordan Example", "17 Sample Lane, Exampleton", "0123 4567 8901 2345", "PIN 4826  exp 09/31").forEachIndexed { n, t ->
                    c.drawText(t, 440f, y + 70f + 65f * n, p)
                }
            }
            return b
        }

        fun frostDoc(ref: SourceRef): EditDoc = EditDoc.unedited(ref).copy(covers = FROST_ROWS.flatMapIndexed { i, e ->
            val y = i * ROW + 160.0
            if (e == null) emptyList() else listOf(
                Cover(2L * i, CoverKind.CIRCLE, Vec2(200.0, y), 155.0, 155.0, 0.0, emptyList(), e),
                Cover(2L * i + 1, CoverKind.BAR, Vec2(800.0, y), 385.0, 140.0, 0.0, emptyList(), e),
            )
        })

        private val SOLID_ROWS = listOf(CoverEffect.Frosted(99), CoverEffect.Pixelate(60), CoverEffect.Gaussian(70))

        /** A white page with a black patch in each of three rows. */
        fun hiddenPatches(): Bitmap {
            val b = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            c.drawColor(0xFFFFFFFF.toInt())
            val p = android.graphics.Paint().apply { color = 0xFF000000.toInt() }
            for (i in SOLID_ROWS.indices) c.drawRect(204f, 104f + 520 * i, 596f, 456f + 520 * i, p)
            return b
        }

        /** In each row a pale green Solid over the patch and an effect across its right edge, reaching onto the white. */
        fun solidsDoc(ref: SourceRef): EditDoc = EditDoc.unedited(ref).copy(covers = SOLID_ROWS.flatMapIndexed { i, e ->
            val y = 280.0 + 520 * i
            listOf(
                Cover(2L * i + 1, CoverKind.BAR, Vec2(400.0, y), 200.0, 180.0, 0.0, emptyList(), CoverEffect.Solid(0xFFA5D6A7.toInt())),
                Cover(2L * i + 2, CoverKind.BAR, Vec2(700.0, y), 260.0, 210.0, 0.0, emptyList(), e),
            )
        })

        /** What `edge` shows close to, output px: the end of the turned bar's top side. */
        private val EDGE = RectD(620.0, 330.0, 740.0, 390.0)

        fun edgeDoc(ref: SourceRef): EditDoc = EditDoc.unedited(ref).copy(covers = listOf(
            Cover(1, CoverKind.BAR, Vec2(450.0, 400.0), 260.0, 120.0, 12.0, emptyList(), CoverEffect.Solid(0xFF000000.toInt())),
            Cover(2, CoverKind.STAR, Vec2(850.0, 1000.0), 230.0, 230.0, 8.0, emptyList(), CoverEffect.Solid(0xFF1565C0.toInt())),
            Cover(3, CoverKind.CIRCLE, Vec2(350.0, 1000.0), 170.0, 170.0, 0.0, emptyList(), CoverEffect.Solid(0xFFFFFFFF.toInt())),
        ))

        fun coversDoc(ref: SourceRef): EditDoc {
            fun area(id: Long, kind: CoverKind, x: Double, y: Double, hw: Double, hh: Double, angle: Double, e: CoverEffect) =
                Cover(id, kind, Vec2(x, y), hw, hh, angle, emptyList(), e)
            return EditDoc(
                ref, Geometry(0, false, 5.0, RectD(110.0, 110.0, 1090.0, 1490.0), false),
                marks = listOf(Mark.Line(1, Affine.translate(850.0, 1150.0), 0xFFFFEB3B.toInt(), 20.0, Vec2(-80.0, 0.0), Vec2(80.0, 0.0))),
                covers = listOf(
                    area(1, CoverKind.CIRCLE, 350.0, 400.0, 190.0, 190.0, 0.0, CoverEffect.Gaussian(1)),
                    area(2, CoverKind.BAR, 830.0, 400.0, 210.0, 150.0, 20.0, CoverEffect.Pixelate(1)),
                    area(3, CoverKind.OVAL, 380.0, 850.0, 230.0, 150.0, -15.0, CoverEffect.Frosted(1)),
                    area(4, CoverKind.STAR, 850.0, 1150.0, 230.0, 230.0, 0.0, CoverEffect.Solid(0xFF000000.toInt())),
                    area(5, CoverKind.SQUARE, 850.0, 850.0, 170.0, 170.0, 0.0, CoverEffect.Frosted(100)),
                    area(6, CoverKind.CIRCLE, 380.0, 1200.0, 190.0, 190.0, 0.0, CoverEffect.Gaussian(50)),
                ),
            )
        }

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
