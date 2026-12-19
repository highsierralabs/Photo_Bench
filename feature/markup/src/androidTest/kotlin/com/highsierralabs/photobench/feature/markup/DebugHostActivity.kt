package com.highsierralabs.photobench.feature.markup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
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
import java.io.File
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * T06's debug host (plans/T06-markup.md §4): testing-ui's stand-in host around the markup tool, the real Imaging and this
 * module's CanvasMarkPainter. `node scripts/device.mjs host T06 --on phone2 --extra key=value ...`. Extras:
 * pb.picture = neutral (default) | dark | card | file:<device path>; pb.size = WxH (default 4000x3000); pb.geometry = none
 * (default) | rotated (a crop, a quarter turn and +7 degrees); pb.marks = none (default) | sample (one mark of each kind,
 * and two circles) | backings | circles (a cyan outline circle and a yellow filled one)
 * | cropped-ring (review finding 4: a ring of which only an arc is in the crop);
 * pb.zoom = <factor> zooms the viewport about its centre once (one-finger input cannot pinch);
 * pb.probe = true logs `PB_PROBE {json}` with the viewport and the picture on screen; pb.theme and pb.orientation are the
 * base's, as is the Recreate button.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        val model: HostModel = viewModel()
        val long = with(LocalConfiguration.current) { max(screenWidthDp, screenHeightDp) * context.resources.displayMetrics.density }.toInt()
        LaunchedEffect(Unit) { model.load(context.applicationContext, extras, long) }
        HostTheme(extras) {
            val loaded = model.loaded
            if (loaded == null) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(model.error ?: "Making the picture...", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                return@HostTheme
            }
            val state = rememberToolTestHostState { ToolTestHostState(loaded.doc, loaded.preview, loaded.imaging) }
            MarkupHostProbe.state = state
            ToolTestHost(markupTool(), state)
            val zoom = extras.string("pb.zoom")?.toFloatOrNull()
            if (zoom != null && zoom > 1f) {
                LaunchedEffect(state) {
                    snapshotFlow { state.viewport.viewportSize }.collect { v ->
                        if (!v.isEmpty && !state.viewport.isZoomed) {
                            state.viewport.zoomBy(zoom, androidx.compose.ui.geometry.Offset(v.width / 2f, v.height / 2f))
                        }
                    }
                }
            }
            if (extras.string("pb.probe") == "true") {
                LaunchedEffect(state) {
                    snapshotFlow { HostGeometry.probe(state) }.collect { Log.i("PB_PROBE", it) }
                }
            }
        }
    }
}

/** What the device cases read from the host (same process). */
object MarkupHostProbe {
    @Volatile var state: ToolTestHostState? = null
}

data class Loaded(val doc: EditDoc, val preview: Preview, val imaging: Imaging)

class HostModel : ViewModel() {
    var loaded: Loaded? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    private var started = false

    fun load(context: Context, extras: HostExtras, screenLong: Int) {
        if (started) return
        started = true
        viewModelScope.launch {
            runCatching {
                val parts = HostServices.parts(context)
                val ref = HostPictures.open(context, parts, extras.string("pb.picture") ?: "neutral", HostPictures.sizeOf(extras.string("pb.size")))
                val preview = parts.imaging.loadPreview(ref, max(2048, screenLong))
                var doc = EditDoc.unedited(ref)
                if (extras.string("pb.geometry") == "rotated") doc = HostMarks.rotated(doc)
                when (extras.string("pb.marks")) {
                    "sample" -> doc = doc.copy(marks = HostMarks.sample(doc))
                    "backings" -> doc = doc.copy(marks = HostMarks.backings(doc))
                    "circles" -> doc = doc.copy(marks = HostMarks.circles(doc))
                    "cropped-ring" -> doc = HostMarks.croppedRing(doc)
                    "long-text" -> doc = doc.copy(marks = HostMarks.longText(doc))
                }
                loaded = Loaded(doc, preview, parts.imaging)
            }.onFailure { error = "The picture could not be made: ${it.javaClass.simpleName} ${it.message}" }
        }
    }
}

/** One ImagingParts per process (T04), with this module's painter. */
object HostServices {
    @Volatile private var parts: ImagingParts? = null

    @Synchronized
    fun parts(context: Context): ImagingParts =
        parts ?: ImagingFactory.create(context.applicationContext, CanvasMarkPainter(), PassThroughStripper).also { parts = it }
}

object HostPictures {
    fun sizeOf(s: String?): IntSize {
        val m = s?.let { Regex("(\\d+)x(\\d+)").matchEntire(it) } ?: return IntSize(4000, 3000)
        return IntSize(m.groupValues[1].toInt(), m.groupValues[2].toInt())
    }

    /** The picture as a JPEG in the test package's cache, made once per kind and size. */
    suspend fun file(context: Context, kind: String, size: IntSize): File = withContext(Dispatchers.Default) {
        val f = File(context.cacheDir, "t06-host-$kind-${size.width}x${size.height}.jpg")
        if (f.length() > 0) return@withContext f
        val b = when (kind) {
            "card" -> TestPictures.card(size.width, size.height)
            "dark" -> darkened(TestPictures.neutral(size.width, size.height))
            else -> TestPictures.neutral(size.width, size.height)
        }
        val bytes = Fixtures.encode(b, FixtureFormat.JPEG, 95)
        b.recycle()
        val tmp = File(f.path + ".part")
        tmp.writeBytes(bytes)
        tmp.renameTo(f)
        f
    }

    private fun darkened(b: Bitmap): Bitmap {
        val c = Canvas(b)
        c.drawColor(Color.argb(200, 0, 0, 0))
        c.setBitmap(null)
        return b
    }

    suspend fun open(context: Context, parts: ImagingParts, picture: String, size: IntSize): SourceRef.File {
        val session = parts.sessions.create()
        val fx = if (picture.startsWith("file:")) {
            val src = File(picture.removePrefix("file:"))
            FixtureUris.ofFile(context, "t06-" + src.name, src, if (src.name.endsWith(".png")) "image/png" else "image/jpeg")
        } else {
            val f = file(context, picture, size)
            FixtureUris.ofFile(context, f.name, f, "image/jpeg")
        }
        val r = parts.imaging.open(fx.uri, session)
        check(r is OpenResult.Opened) { "the picture did not open: $r" }
        return r.ref
    }
}

/** Documents the host and the device cases start from. */
object HostMarks {
    const val RED: Int = 0xFFFF0000.toInt()
    const val GREEN: Int = 0xFF00FF00.toInt()
    const val BLUE: Int = 0xFF0000FF.toInt()
    const val MAGENTA: Int = 0xFFFF00FF.toInt()

    /** A crop inside the picture turned a quarter and +7 degrees: the largest centred crop of the frame's aspect, less 2 px. */
    fun rotated(d: EditDoc): EditDoc {
        val g0 = Geometry(1, false, 7.0, RectD(0.0, 0.0, 1.0, 1.0), false)
        val f = g0.turnedFrameSize(d.sourceSize)
        val w = f.width.toDouble()
        val h = f.height.toDouble()
        val t = Math.toRadians(7.0)
        val k = min(w / (w * cos(t) + h * sin(t)), h / (w * sin(t) + h * cos(t)))
        val cw = floor(w * k) - 2
        val ch = floor(h * k) - 2
        val l = floor((w - cw) / 2)
        val tp = floor((h - ch) / 2)
        return d.copy(geometry = g0.copy(crop = RectD(l, tp, l + cw, tp + ch)))
    }

    /** Upright in the output at output point q (output px are source px in size at scale 1). */
    fun place(d: EditDoc, q: Vec2): Affine = SizeConversion.placement(d.sourceToOutput(), q)!!

    /** A red boxed two-line text, a green arrow, a blue line and a magenta freehand loop, in that order. */
    fun sample(d: EditDoc, ids: Long = d.nextMarkId()): List<Mark> {
        val o = d.outputPixelSize()
        val w = o.width.toDouble()
        val h = o.height.toDouble()
        fun at(x: Double, y: Double) = Vec2(x * w, y * h)
        val text = Mark.Text(ids, place(d, at(0.5, 0.2)), RED, 1.0, "Photo Bench\n1234", 0.055 * w, Backing.BOX)
        val arrow = Mark.Arrow(ids + 1, place(d, at(0.12, 0.45)), GREEN, 0.012 * w, Vec2.ZERO, Vec2(0.32 * w, 0.1 * h))
        val line = Mark.Line(ids + 2, place(d, at(0.15, 0.85)), BLUE, 0.01 * w, Vec2.ZERO, Vec2(0.5 * w, -0.12 * h))
        val r = 0.12 * w
        val loop = (0..48).map { i ->
            val a = i / 48.0 * 2 * Math.PI
            Vec2(r * sin(a) * (1 + 0.15 * cos(3 * a)), -r * (1 - cos(a)) * 0.8)
        }
        val free = Mark.Freehand(ids + 3, place(d, at(0.7, 0.72)), MAGENTA, 0.012 * w, loop)
        return listOf(text, arrow, line, free) + circles(d, ids + 4)
    }

    const val CYAN: Int = 0xFF00FFFF.toInt()
    const val YELLOW: Int = 0xFFFFFF00.toInt()

    /** (ED-8) A cyan outline circle at the top left and a yellow filled circle at the right, in that order. */
    fun circles(d: EditDoc, ids: Long = d.nextMarkId()): List<Mark> {
        val o = d.outputPixelSize()
        val w = o.width.toDouble()
        val h = o.height.toDouble()
        val ring = Mark.Circle(ids, place(d, Vec2(0.16 * w, 0.2 * h)), CYAN, 0.012 * w, 0.08 * w, false)
        val disc = Mark.Circle(ids + 1, place(d, Vec2(0.84 * w, 0.42 * h)), YELLOW, 0.012 * w, 0.07 * w, true)
        return listOf(ring, disc)
    }

    /**
     * (Review round 1, finding 4) A cyan outline circle at the picture's centre, radius 0.4 of its shorter side, with the
     * picture cropped to the square from 0.7 to 0.9 of each side: only an arc of the ring is in the crop, and none of its
     * four axis places is.
     */
    /**
     * (review-10, finding 2; for looking only) One long red line of text across the picture's middle, nearly as wide as the
     * picture: zoomed in (`pb.zoom=4`) and panned, the middles of all four sides of its outline can be off the screen.
     */
    fun longText(d: EditDoc): List<Mark> {
        val o = d.outputPixelSize()
        val w = o.width.toDouble()
        return listOf(Mark.Text(d.nextMarkId(), place(d, Vec2(0.5 * w, 0.5 * o.height)), RED, 1.0, "ABCDEFGHIJKLMNOPQ", 0.07 * w, Backing.OUTLINE))
    }

    fun croppedRing(d: EditDoc): EditDoc {
        val w = d.sourceSize.width.toDouble()
        val h = d.sourceSize.height.toDouble()
        val c = d.copy(geometry = d.geometry.copy(crop = RectD(0.7 * w, 0.7 * h, 0.9 * w, 0.9 * h), cropAuto = false))
        val ring = Mark.Circle(c.nextMarkId(), Affine.translate(0.5 * w, 0.5 * h), CYAN, 0.006 * w, 0.4 * minOf(w, h), false)
        return c.copy(marks = listOf(ring))
    }

    /** Texts in each backing (rows) in white, yellow and red (columns), at the default 28 dp on a phone at fit. */
    fun backings(d: EditDoc): List<Mark> {
        val o = d.outputPixelSize()
        val w = o.width.toDouble()
        val h = o.height.toDouble()
        val size = 0.045 * maxOf(w, h)
        val colours = listOf(0xFFFFFFFF.toInt(), 0xFFFDD835.toInt(), 0xFFE53935.toInt())
        var id = d.nextMarkId()
        val out = ArrayList<Mark>()
        listOf(Backing.NONE to "Plain", Backing.OUTLINE to "Outline", Backing.BOX to "Box").forEachIndexed { r, (b, word) ->
            colours.forEachIndexed { c, colour ->
                out += Mark.Text(id++, place(d, Vec2((0.2 + 0.3 * c) * w, (0.2 + 0.3 * r) * h)), colour, 1.0, word, size, b)
            }
        }
        return out
    }
}

object HostGeometry {
    /** The output rectangle on the screen (window px), from the host's matrices and the overlay's window origin. */
    fun pictureOnScreen(state: ToolTestHostState): RectD {
        val o = MarkupProbe.overlayOrigin
        val r = state.frameToScreen.mapRect(RectD.of(state.session.shown.outputPixelSize()))
        return r.translate(o.x.toDouble(), o.y.toDouble())
    }

    fun probe(state: ToolTestHostState): String {
        val o = MarkupProbe.overlayOrigin
        val v = state.viewport.viewportSize
        val p = pictureOnScreen(state)
        fun n(x: Double) = Math.round(x).toString()
        return "{\"viewport\":[${n(o.x.toDouble())},${n(o.y.toDouble())},${n(o.x.toDouble() + v.width)},${n(o.y.toDouble() + v.height)}]," +
            "\"picture\":[${n(p.left)},${n(p.top)},${n(p.right)},${n(p.bottom)}],\"zoom\":${state.viewport.zoom}," +
            "\"marks\":${state.session.committed.marks.size},\"history\":${state.historySize}}"
    }
}
