package com.highsierralabs.photobench.feature.editor

import android.app.Application
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.core.geometry.AspectPreset
import com.highsierralabs.photobench.core.geometry.CropHandle
import com.highsierralabs.photobench.core.geometry.GeometryOps
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.testing.ui.HostTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** What the host shows, for device cases and the bench (same process). */
object EditorHostProbe {
    @Volatile var vm: EditorViewModel? = null
    @Volatile var services: Services? = null
    val probe: EditorProbe = EditorProbe()

    /** Every Save and Back the editor raised. */
    val events: MutableList<EditorEvent> = java.util.Collections.synchronizedList(ArrayList())

    private var partsValue: ImagingParts? = null

    /** One per process (T04: ImagingFactory once per process). */
    @Synchronized
    fun parts(context: android.content.Context): ImagingParts =
        partsValue ?: ImagingFactory.create(context.applicationContext, HostMarkPainter, PassThroughStripper).also { partsValue = it }

    /** The eight handle points of the shown crop, in window px. */
    fun handlesInWindow(vm: EditorViewModel): Map<CropHandle, Vec2> {
        val b = vm.host.frameToScreen.mapRect(vm.shown.geometry.crop)
        val o = vm.viewportInWindow
        fun p(x: Double, y: Double) = Vec2(x + o.left, y + o.top)
        return mapOf(
            CropHandle.TOP_LEFT to p(b.left, b.top), CropHandle.TOP to p(b.centerX, b.top), CropHandle.TOP_RIGHT to p(b.right, b.top),
            CropHandle.RIGHT to p(b.right, b.centerY), CropHandle.BOTTOM_RIGHT to p(b.right, b.bottom), CropHandle.BOTTOM to p(b.centerX, b.bottom),
            CropHandle.BOTTOM_LEFT to p(b.left, b.bottom), CropHandle.LEFT to p(b.left, b.centerY),
        )
    }

    /** The crop box in window px. */
    fun boxInWindow(vm: EditorViewModel): RectD {
        val o = vm.viewportInWindow
        return vm.host.frameToScreen.mapRect(vm.shown.geometry.crop).translate(o.left.toDouble(), o.top.toDouble())
    }
}

/** Opens the host's picture once (it survives recreate() in this ViewModel). */
class HostSetup(app: Application, private val picture: String, private val size: IntSize, private val scene: String?, private val tool: String?) : ViewModel() {
    var services: Services? by mutableStateOf(null)
        private set
    var initial: EditorSnapshot? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch {
            try {
                val parts = EditorHostProbe.parts(app)
                val session = parts.sessions.create()
                val s = Services(parts.imaging, parts.mediaSaver, parts.sessions, FakePicturePicker(emptyList()), session)
                val fx = withContext(Dispatchers.Default) {
                    when {
                        picture.startsWith("file:") -> {
                            val f = File(picture.removePrefix("file:"))
                            val mime = if (f.name.lowercase(Locale.ROOT).endsWith(".png")) "image/png" else "image/jpeg"
                            FixtureUris.ofFile(app, "host-${f.name}", f, mime)
                        }
                        else -> {
                            val bmp = when (picture) {
                                "neutral" -> TestPictures.neutral(size.width, size.height)
                                // v1.2 (ED-11): columns numbered by colour, for the loupe's case.
                                "columns" -> ColumnCard.bitmap(size.width, size.height)
                                // v1.2 review repairs (3, 13): fine stripes over translucent white, for the loupe's detail.
                                "detail" -> DetailCard.bitmap(size.width, size.height)
                                else -> TestPictures.card(size.width, size.height)
                            }
                            try { FixtureUris.png(app, "host-$picture-${size.width}x${size.height}.png", bmp) } finally { bmp.recycle() }
                        }
                    }
                }
                val opened = parts.imaging.open(fx.uri, session)
                if (opened !is OpenResult.Opened) {
                    error = "The host picture did not open: $opened"
                    return@launch
                }
                val start = EditorSnapshot.start(opened.ref)
                val doc = sceneDoc(start.history.present, scene)
                services = s
                EditorHostProbe.services = s
                initial = EditorSnapshot(if (doc == null) start.history else start.history.push(doc), tool)
            } catch (e: Exception) {
                error = "The host could not start: ${e.javaClass.simpleName}"
            }
        }
    }

    companion object {
        /** pb.scene: straightened (+7.5 degrees, automatic crop), cropped (a hand-made crop in the middle), turned (one turn and +7.5). */
        fun sceneDoc(d: EditDoc, scene: String?): EditDoc? {
            val src = d.sourceSize
            return when (scene) {
                "straightened" -> d.copy(geometry = GeometryOps.snap(GeometryOps.straighten(d.geometry, src, 7.5, AspectPreset.FREE), src))
                "cropped" -> d.copy(
                    geometry = d.geometry.copy(
                        crop = RectD(src.width * 0.2, src.height * 0.2, src.width * 0.8, src.height * 0.8).let {
                            RectD(Math.floor(it.left), Math.floor(it.top), Math.floor(it.right), Math.floor(it.bottom))
                        },
                        cropAuto = false,
                    ),
                )
                "turned" -> {
                    val g = GeometryOps.turn(d.geometry, src, true)
                    d.copy(geometry = GeometryOps.snap(GeometryOps.straighten(g, src, 7.5, AspectPreset.FREE), src))
                }
                // v1.1 fixes (R1, R2): the stranger's steps (turn right, flip, 1:1, +0.5) with a text placed upright on that
                // picture and a filled circle reaching past its right edge.
                "marked" -> {
                    var g = GeometryOps.turn(d.geometry, src, true)
                    g = GeometryOps.flip(g, src, true)
                    g = GeometryOps.snap(GeometryOps.applyPreset(g, src, AspectPreset.R1_1), src)
                    g = GeometryOps.snap(GeometryOps.straighten(g, src, 0.5, AspectPreset.R1_1), src)
                    val doc = d.copy(geometry = g)
                    val out = doc.sourceToOutput()
                    val inv = out.inverse()!!
                    val s = inv.meanScale
                    val o = inv.mapPoint(Vec2(doc.outputPixelSize().width / 2.0, doc.outputPixelSize().height * 0.2))
                    val upright = com.highsierralabs.photobench.core.model.Affine(inv.sx / s, inv.kx / s, o.x, inv.ky / s, inv.sy / s, o.y)
                    val text = com.highsierralabs.photobench.core.model.Mark.Text(
                        1, upright, 0xFFFFFFFF.toInt(), 3.0, "Hello Bench", src.height / 8.0, com.highsierralabs.photobench.core.model.Backing.NONE,
                    )
                    val circle = com.highsierralabs.photobench.core.model.Mark.Circle(
                        2, com.highsierralabs.photobench.core.model.Affine.translate(src.width * 0.95, src.height * 0.5), 0xFFFFC0FF.toInt(), 4.0,
                        src.height * 0.35, true,
                    )
                    doc.copy(marks = listOf(text, circle))
                }
                else -> null
            }
        }
    }
}

/**
 * T05's debug host: the real editor (EditorScreen with editorOwnTools()) over real Imaging from T04's factory with a
 * session it creates. `node scripts/device.mjs host T05 --on phone [--extra key=value ...]`. Extras: pb.picture = card
 * (default) | neutral | columns (v1.2: columns numbered by colour, [ColumnCard]) | file:<device path>; pb.size = WxH (default 3000x2000); pb.tool = geometry | resize; pb.scene =
 * straightened | cropped | turned | marked; pb.tools = 4 (v1.6: the app's four tools, [fourTools]); pb.hostRoom = true (the editor below the Recreate button); pb.probe = true logs one `PB_PROBE {json}` line per layout change (window px); pb.theme and
 * pb.orientation are the base's.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val app = LocalContext.current.applicationContext as Application
        val size = extras.string("pb.size")?.split('x')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { IntSize(it[0], it[1]) }
            ?: IntSize(3000, 2000)
        val setup = viewModel(key = "pb.editorHost") {
            HostSetup(app, extras.string("pb.picture") ?: "card", size, extras.string("pb.scene"), extras.string("pb.tool"))
        }
        HostTheme(extras) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                val services = setup.services
                val initial = setup.initial
                if (services == null || initial == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val e = setup.error
                        if (e == null) CircularProgressIndicator() else Text(e)
                    }
                    return@Surface
                }
                val vm = viewModel<EditorViewModel>(key = "pb.editor", factory = EditorViewModel.factory(services, initial))
                EditorHostProbe.vm = vm
                // v1.3 review repairs (finding 6): pb.widthDp = N hosts the editor in a box N dp wide (centred);
                // pb.fontScale = f sets the font scale the editor sees.
                val base = LocalDensity.current
                val fontScale = extras.string("pb.fontScale")?.toFloatOrNull() ?: base.fontScale
                CompositionLocalProvider(LocalServices provides services, LocalDensity provides Density(base.density, fontScale)) {
                    // pb.hostRoom = true moves the editor down below the base's Recreate button, so a screenshot shows the
                    // whole top bar (Save included) at the window's full width (v1.1, M7).
                    val room = if (extras.string("pb.hostRoom") == "true") {
                        Modifier.padding(top = 64.dp)
                    } else {
                        Modifier
                    }
                    val width = extras.string("pb.widthDp")?.toIntOrNull()?.let { Modifier.requiredWidth(it.dp) } ?: Modifier
                    // propagateMinConstraints as the Surface around it, so without pb.widthDp nothing changes.
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart, propagateMinConstraints = true) {
                        EditorScreen(vm, if (extras.string("pb.tools") == "4") fourTools() else editorOwnTools(), onEvent = { EditorHostProbe.events += it }, modifier = room.then(width), probe = EditorHostProbe.probe)
                    }
                }
                if (extras.string("pb.probe") == "true") {
                    LaunchedEffect(vm) {
                        snapshotFlow { probeLine(vm) }.distinctUntilChanged().collect { Log.i("PB_PROBE", it) }
                    }
                }
            }
        }
    }

    private fun probeLine(vm: EditorViewModel): String {
        val v = vm.viewportInWindow
        val h = EditorHostProbe.handlesInWindow(vm)
        val d = EditorHostProbe.probe.dialInWindow
        fun f(x: Double) = String.format(Locale.ROOT, "%.1f", x)
        val handles = h.entries.joinToString(",") { (k, p) -> "\"${k.name}\":[${f(p.x)},${f(p.y)}]" }
        return "{\"viewport\":[${f(v.left.toDouble())},${f(v.top.toDouble())},${f(v.right.toDouble())},${f(v.bottom.toDouble())}]," +
            "\"handles\":{$handles},\"dial\":[${f(d.center.x.toDouble())},${f(d.center.y.toDouble())}]," +
            "\"zoom\":${f(vm.viewport.zoom.toDouble())},\"tool\":\"${vm.toolId}\",\"history\":${vm.session.history.size}," +
            "\"angle\":${vm.shown.geometry.angleDeg},\"crop\":\"${vm.shown.geometry.crop}\"}"
    }
}
