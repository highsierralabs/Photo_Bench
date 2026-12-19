package com.highsierralabs.photobench.ui.common

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.toComposeMatrix
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FakeImaging
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostExtras
import kotlin.math.abs

/** The preview scene's documents and what it shows, for the device case (same process). */
object PreviewSceneProbe {
    /** Survives recreate() as a view model would (not saved state): a rotation keeps the page open. */
    var open by mutableStateOf(false)
    @Volatile var closed: Int = 0
    @Volatile var imaging: FakeImaging? = null
    @Volatile var doc: EditDoc? = null
    @Volatile var picture: Bitmap? = null

    fun ref(size: IntSize) = SourceRef.File("s-test/src-01.png", PictureFormat.PNG, size, 1, null, "image/png")

    /** A 1200 x 800 card turned a quarter clockwise (800 x 1200) and cropped to 600 x 950: the output is not the source. */
    fun edited(): Pair<EditDoc, Bitmap> {
        val b = TestPictures.card(1200, 800)
        return EditDoc(ref(IntSize(1200, 800)), Geometry(1, false, 0.0, RectD(100.0, 150.0, 700.0, 1100.0), false)) to b
    }

    /** A 2000 x 2000 one-pixel checker, unedited: fit is 0.54 on the phone, so 100% and 4x are zooms in. */
    fun checker(): Pair<EditDoc, Bitmap> = EditDoc.unedited(ref(IntSize(2000, 2000))) to TestPictures.checkerboard(2000)

    /** A light picture (the close button over white). */
    fun light(): Pair<EditDoc, Bitmap> = EditDoc.unedited(ref(IntSize(1600, 1200))) to TestPictures.colourCard(1600, 1200, 0xFFF4F4F4.toInt())
}

/**
 * The Preview page over testing's FakeImaging (`pb.doc=edited|checker|light|card`, `pb.open=true` to open at once): a
 * screen with a Preview button, as the editor and the join screen will have.
 */
@Composable
fun PreviewScene(extras: HostExtras) {
    val kind = extras.string("pb.doc") ?: "edited"
    val made = remember(kind) {
        val (doc, bitmap) = when (kind) {
            "checker" -> PreviewSceneProbe.checker()
            "light" -> PreviewSceneProbe.light()
            "card" -> EditDoc.unedited(PreviewSceneProbe.ref(IntSize(4000, 3000))) to TestPictures.card(4000, 3000)
            else -> PreviewSceneProbe.edited()
        }
        val imaging = FakeImaging({ bitmap })
        PreviewSceneProbe.imaging = imaging
        PreviewSceneProbe.doc = doc
        PreviewSceneProbe.picture = bitmap
        Triple(doc, imaging, bitmap)
    }
    val (doc, imaging) = made
    // `pb.zoom=<scale>[,<x>,<y>]`: open at that scale (screen px per output px) about a screen point, for screenshots.
    val zoomArg = extras.string("pb.zoom")?.split(',')?.mapNotNull { it.toDoubleOrNull() }
    remember(zoomArg) {
        PreviewDebug.startView = zoomArg?.takeIf { it.isNotEmpty() }?.let { a ->
            { z: PreviewZoom ->
                val at = if (a.size >= 3) Vec2(a[1], a[2]) else Vec2(z.viewport.width / 2.0, z.viewport.height / 2.0)
                z.zoomAbout(z.fit(), a[0] / z.fitScale, at)
            }
        }
    }
    remember { if (extras.string("pb.open") == "true") PreviewSceneProbe.open = true }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Preview scene ($kind)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { PreviewSceneProbe.open = true }, modifier = Modifier.testTag("pb.t13.preview")) {
                Icon(painterResource(BenchIcons.Preview), stringResource(R.string.pb_preview))
            }
            Spacer(Modifier.width(112.dp))
        }
        Text("Output ${Formats.dimensions(doc.outputPixelSize())}, closed ${PreviewSceneProbe.closed} times", modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            FilledTonalButton(onClick = { PreviewSceneProbe.open = true }) { Text(stringResource(R.string.pb_preview)) }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (res in listOf(BenchIcons.Preview, BenchIcons.Drop, BenchIcons.Accept)) Icon(painterResource(res), null, Modifier.size(24.dp))
        }
    }
    if (PreviewSceneProbe.open) {
        PreviewPage(doc, imaging) {
            PreviewSceneProbe.open = false
            PreviewSceneProbe.closed++
            Log.i("PB_PROBE", "preview closed")
        }
    }
}

/** What the loupe scene shows, for the device case (same process). Viewport px unless named. */
object LoupeSceneProbe {
    const val CARD_W = 960
    const val CARD_H = 640
    const val COLUMN = 24

    /** Column i's colour: red 30 + 5i says which column it is (40 columns). */
    fun columnColour(i: Int): Int = (0xFF shl 24) or ((30 + 5 * i) shl 16) or ((255 - 5 * i) shl 8) or (if (i % 2 == 0) 128 else 228)

    /** The column a colour names, or -1. */
    fun columnOf(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val i = Math.round((r - 30) / 5.0).toInt()
        if (i !in 0 until CARD_W / COLUMN) return -1
        val want = columnColour(i)
        fun ch(v: Int, s: Int) = (v shr s) and 0xFF
        return if (abs(ch(argb, 16) - ch(want, 16)) <= 2 && abs(ch(argb, 8) - ch(want, 8)) <= 2 && abs(ch(argb, 0) - ch(want, 0)) <= 2) i else -1
    }

    fun card(): Bitmap {
        val b = Bitmap.createBitmap(CARD_W, CARD_H, Bitmap.Config.ARGB_8888)
        val row = IntArray(CARD_W) { columnColour(it / COLUMN) }
        for (y in 0 until CARD_H) b.setPixels(row, 0, CARD_W, 0, y, CARD_W, 1)
        return b
    }

    @Volatile var state: ViewportState? = null
    @Volatile var origin: Offset = Offset.Zero
    @Volatile var lineX: Double = 384.0
    @Volatile var lineY: Double = 256.0
    @Volatile var holding: Boolean = false
    @Volatile var finger: Offset = Offset.Zero
    @Volatile var focus: Offset = Offset.Zero
    @Volatile var centre: Offset = Offset.Unspecified
    @Volatile var loupe: Loupe? = null
    @Volatile var kind: String = ""
    @Volatile var imaging: FakeImaging? = null
    @Volatile var detailHeld: Boolean = false
}

/**
 * The loupe over a card whose columns are numbered by colour, in a ZoomableViewport, with a vertical crop line at content
 * x = 384 and a horizontal one at y = 256. A drag that starts on a line moves it with the finger and shows the loupe while
 * the finger is down (the vertical line: an edge; the horizontal: an edge; their crossing: a corner). Logs `PB_PROBE loupe`.
 */
@Composable
fun LoupeScene() {
    val cardBitmap = remember { LoupeSceneProbe.card() }
    val card: ImageBitmap = remember { cardBitmap.asImageBitmap() }
    // The sharper copy through the region renderer (FakeImaging: the same card, so the same colours).
    val imaging = remember { FakeImaging({ cardBitmap }) }
    val doc = remember { EditDoc.unedited(PreviewSceneProbe.ref(IntSize(LoupeSceneProbe.CARD_W, LoupeSceneProbe.CARD_H))) }
    val detail = rememberLoupeDetail(imaging)
    LoupeSceneProbe.imaging = imaging
    val state = rememberViewportState()
    val loupe = rememberLoupe()
    LoupeSceneProbe.state = state
    LoupeSceneProbe.loupe = loupe
    var lineX by remember { mutableStateOf(LoupeSceneProbe.lineX) }
    var lineY by remember { mutableStateOf(LoupeSceneProbe.lineY) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var kind by remember { mutableStateOf<LoupeLine?>(null) }

    fun DrawScope.drawCard(m: Affine) {
        withTransform({ transform(m.toComposeMatrix()) }) { drawImage(card, filterQuality = FilterQuality.Low) }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        Text(
            "loupe  ${kind?.let { it.toString() } ?: "drag a line"}",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
        ZoomableViewport(
            state = state,
            contentSize = IntSize(LoupeSceneProbe.CARD_W, LoupeSceneProbe.CARD_H),
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("pb.t13.loupe")
                .onGloballyPositioned { LoupeSceneProbe.origin = it.positionInWindow() },
            draw = { m -> drawCard(m) },
        ) {
            val grab = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
            Canvas(
                Modifier.fillMaxSize().toolPointerInput(
                    key = Unit,
                    claim = { p ->
                        val m = state.contentToScreen
                        val sx = m.mapX(lineX, lineY).toFloat()
                        val sy = m.mapY(lineX, lineY).toFloat()
                        val nearX = abs(p.x - sx) <= grab
                        val nearY = abs(p.y - sy) <= grab
                        kind = when {
                            nearX && nearY -> LoupeLine.Corner(1, 1)
                            nearX -> LoupeLine.Vertical
                            nearY -> LoupeLine.Horizontal
                            else -> null
                        }
                        kind != null
                    },
                    onTap = { kind = null },
                    onDragStart = { p -> finger = p },
                    onDrag = { p, _ ->
                        val c = state.screenToContent(p)
                        when (kind) {
                            LoupeLine.Vertical -> lineX = c.x.coerceIn(0.0, LoupeSceneProbe.CARD_W.toDouble())
                            LoupeLine.Horizontal -> lineY = c.y.coerceIn(0.0, LoupeSceneProbe.CARD_H.toDouble())
                            is LoupeLine.Corner -> {
                                lineX = c.x.coerceIn(0.0, LoupeSceneProbe.CARD_W.toDouble())
                                lineY = c.y.coerceIn(0.0, LoupeSceneProbe.CARD_H.toDouble())
                            }
                            null -> Unit
                        }
                        finger = p
                        val fy = if (kind is LoupeLine.Vertical) c.y else lineY
                        val fx = if (kind is LoupeLine.Horizontal) c.x else lineX
                        detail.request(doc, ToolFrame.OUTPUT, Vec2(fx, fy), state.contentToScreen.sx, loupe)
                        LoupeSceneProbe.lineX = lineX
                        LoupeSceneProbe.lineY = lineY
                    },
                    onDragEnd = { finger = null; kind = null; detail.clear() },
                    onCancel = { finger = null; kind = null; detail.clear() },
                ),
            ) {
                val m = state.contentToScreen
                val sx = m.mapX(lineX, lineY).toFloat()
                val sy = m.mapY(lineX, lineY).toFloat()
                // The crop lines on the screen itself (thin, white).
                drawLine(Color.White, Offset(sx, 0f), Offset(sx, size.height), 2.dp.toPx())
                drawLine(Color.White, Offset(0f, sy), Offset(size.width, sy), 2.dp.toPx())
                val f = finger
                val k = kind
                if (f != null && k != null) {
                    val focus = when (k) {
                        LoupeLine.Vertical -> Offset(sx, f.y)
                        LoupeLine.Horizontal -> Offset(f.x, sy)
                        is LoupeLine.Corner -> Offset(sx, sy)
                    }
                    val c = drawLoupe(loupe, f, focus, k, detail = { detail.draw(this, m) }) { drawCard(m) }
                    LoupeSceneProbe.detailHeld = detail.region != null
                    LoupeSceneProbe.finger = f
                    LoupeSceneProbe.focus = focus
                    LoupeSceneProbe.centre = c
                    LoupeSceneProbe.kind = k.toString()
                    LoupeSceneProbe.holding = true
                    Log.i(
                        "PB_PROBE",
                        "loupe %s finger=%.1f,%.1f focus=%.1f,%.1f centre=%.1f,%.1f lineX=%.2f".format(
                            java.util.Locale.ROOT, k, f.x, f.y, focus.x, focus.y, c.x, c.y, lineX,
                        ),
                    )
                } else {
                    LoupeSceneProbe.holding = false
                    LoupeSceneProbe.centre = Offset.Unspecified
                }
            }
        }
    }
}
