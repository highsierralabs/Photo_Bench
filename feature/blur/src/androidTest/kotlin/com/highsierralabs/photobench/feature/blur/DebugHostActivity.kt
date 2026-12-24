package com.highsierralabs.photobench.feature.blur

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FakeImaging
import com.highsierralabs.photobench.testing.FakeMarkPainter
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.testing.ui.HostTheme
import com.highsierralabs.photobench.testing.ui.ToolTestHost
import com.highsierralabs.photobench.testing.ui.ToolTestHostState
import com.highsierralabs.photobench.testing.ui.rememberToolTestHostState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * T15's debug host: the blur tool in testing-ui's stand-in host, over the real `imaging`. `node scripts/device.mjs host T15 --on phone2 --extra key=value ...`. Extras:
 * pb.imaging = real (default) | fake (`testing`'s FakeImaging, which fills each area flat);
 * pb.picture = neutral (default) | card | stripes (black and white, 1/40 of the long side each);
 * pb.size = WxH (default 1600x1200);
 * pb.geometry = none (default) | turned (a quarter turn, +7 degrees and a crop) | flipped;
 * pb.covers = none (default) | sample (one area of each kind); pb.zoom = <factor> zooms once about the centre;
 * pb.probe = true logs `PB_PROBE {json}`; pb.theme, pb.style and pb.orientation are the base's.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val model: HostModel = viewModel()
        val context = LocalContext.current.applicationContext
        LaunchedEffect(Unit) { model.load(context, extras) }
        HostTheme(extras) {
            val loaded = model.loaded
            if (loaded == null) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(model.error ?: "Making the picture...", style = MaterialTheme.typography.bodyLarge) }
                }
                return@HostTheme
            }
            val state = rememberToolTestHostState { ToolTestHostState(loaded.doc, loaded.preview, loaded.imaging) }
            BlurHostProbe.state = state
            ToolTestHost(blurTool(), state)
            val zoom = extras.string("pb.zoom")?.toFloatOrNull()
            if (zoom != null && zoom > 1f) {
                LaunchedEffect(state) {
                    snapshotFlow { state.viewport.viewportSize }.collect { v ->
                        if (!v.isEmpty && !state.viewport.isZoomed) state.viewport.zoomBy(zoom, Offset(v.width / 2f, v.height / 2f))
                    }
                }
            }
            if (extras.string("pb.probe") == "true") {
                LaunchedEffect(state) { snapshotFlow { HostGeometry.probe(state) }.collect { Log.i("PB_PROBE", it) } }
            }
        }
    }
}

/** What the device cases read from the host (same process). */
object BlurHostProbe {
    @Volatile var state: ToolTestHostState? = null
}

/** One ImagingParts per process (T04). */
private object HostServices {
    private var parts: ImagingParts? = null

    @Synchronized
    fun parts(context: Context): ImagingParts =
        parts ?: ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper).also { parts = it }
}

class Loaded(val doc: EditDoc, val preview: Preview, val imaging: Imaging)

class HostModel : ViewModel() {
    var loaded: Loaded? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    private var started = false

    fun load(context: Context, extras: HostExtras) {
        if (started) return
        started = true
        viewModelScope.launch {
            runCatching { open(context, extras) }.onFailure { error = "The picture could not be made: ${it.javaClass.simpleName} ${it.message}" }
        }
    }

    private suspend fun open(context: Context, extras: HostExtras) {
        val m = Regex("(\\d+)x(\\d+)").matchEntire(extras.string("pb.size") ?: "1600x1200")!!
        val kind = extras.string("pb.picture") ?: "neutral"
        val asked = IntSize(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        val imaging: Imaging
        val ref: SourceRef.File
        if (extras.string("pb.imaging") == "fake") {
            val picture = withContext(Dispatchers.Default) { picture(kind, asked) }
            imaging = FakeImaging({ picture })
            ref = SourceRef.File("t15/fake.jpg", PictureFormat.JPEG, asked, 1, null, "image/jpeg")
        } else {
            val parts = HostServices.parts(context)
            val fixture = withContext(Dispatchers.Default) {
                FixtureUris.png(context, "t15-$kind-${asked.width}x${asked.height}.png", picture(kind, asked))
            }
            val r = parts.imaging.open(fixture.uri, parts.sessions.create())
            check(r is OpenResult.Opened) { "the picture did not open: $r" }
            imaging = parts.imaging
            ref = r.ref
        }
        val size = ref.size
        var doc = EditDoc.unedited(ref)
        doc = when (extras.string("pb.geometry")) {
            "turned" -> doc.copy(geometry = turned(size))
            "flipped" -> doc.copy(geometry = doc.geometry.copy(flip = true))
            else -> doc
        }
        if (extras.string("pb.covers") == "sample") doc = doc.copy(covers = sample(size))
        loaded = Loaded(doc, imaging.loadPreview(ref, 2048), imaging)
    }

    private fun picture(kind: String, size: IntSize): Bitmap = when (kind) {
        "card" -> TestPictures.card(size.width, size.height)
        "stripes" -> TestPictures.colourCard(size.width, size.height, Argb.WHITE).also { b ->
            val c = Canvas(b)
            val p = Paint().apply { color = Argb.BLACK }
            val w = max(size.width, size.height) / 40f
            for (i in 0..19) c.drawRect(2 * i * w, 0f, (2 * i + 1) * w, size.height.toFloat(), p)
            c.setBitmap(null)
        }
        else -> TestPictures.neutral(size.width, size.height)
    }

    /** A quarter turn, +7 degrees and a crop well inside the turned frame. */
    private fun turned(size: IntSize): Geometry {
        val g = Geometry(1, false, 7.0, RectD(0.0, 0.0, 1.0, 1.0), false)
        val f = g.turnedFrameSize(size)
        return g.copy(crop = RectD(f.width / 5.0, f.height / 5.0, f.width * 0.8, f.height * 0.8))
    }

    private fun sample(size: IntSize): List<Cover> {
        val w = size.width.toDouble()
        val h = size.height.toDouble()
        val r = minOf(w, h) * 0.12
        fun shape(id: Long, k: CoverKind, x: Double, y: Double, long: Double, angle: Double, e: CoverEffect) =
            Cover(id, k, Vec2(x * w, y * h), r * long, r, angle, emptyList(), e)
        val blob = listOf(Vec2(-1.0, -0.4), Vec2(-0.2, -1.0), Vec2(0.5, -0.5), Vec2(1.0, 0.3), Vec2(0.1, 1.0), Vec2(-0.6, 0.6))
        return listOf(
            shape(1, CoverKind.CIRCLE, 0.2, 0.25, 1.0, 0.0, CoverEffect.Gaussian(50)),
            shape(2, CoverKind.OVAL, 0.5, 0.25, 1.5, 0.0, CoverEffect.Pixelate(50)),
            shape(3, CoverKind.SQUARE, 0.8, 0.25, 1.0, 20.0, CoverEffect.Frosted(50)),
            shape(4, CoverKind.BAR, 0.3, 0.55, 3.0, -15.0, CoverEffect.Solid(Argb.BLACK)),
            shape(5, CoverKind.STAR, 0.75, 0.6, 1.0, 0.0, CoverEffect.Solid(0xFFFDD835.toInt())),
            Cover(6, CoverKind.FREEHAND, Vec2(0.4 * w, 0.82 * h), 2 * r, r, 0.0, blob, CoverEffect.Solid(Argb.WHITE)),
        )
    }
}

object HostGeometry {
    /** The output rectangle on the screen (window px), from the host's matrices and the overlay's window origin. */
    fun pictureOnScreen(state: ToolTestHostState): RectD {
        val o = BlurProbe.overlayOrigin
        return state.frameToScreen.mapRect(RectD.of(state.session.shown.outputPixelSize())).translate(o.x.toDouble(), o.y.toDouble())
    }

    fun probe(state: ToolTestHostState): String {
        val p = pictureOnScreen(state)
        fun n(x: Double) = Math.round(x).toString()
        return "{\"picture\":[${n(p.left)},${n(p.top)},${n(p.right)},${n(p.bottom)}],\"zoom\":${state.viewport.zoom}," +
            "\"covers\":${state.session.committed.covers.size},\"history\":${state.historySize}}"
    }
}
