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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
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

    /** Review finding 3: white at 50% opacity everywhere, so over the black backdrop it reads 50% grey, as the PNG export keeps it. */
    fun translucent(): Pair<EditDoc, Bitmap> = EditDoc.unedited(ref(IntSize(1600, 1200))) to TestPictures.colourCard(1600, 1200, 0x80FFFFFF.toInt())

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
            "translucent" -> PreviewSceneProbe.translucent()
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
    @Volatile var imaging: com.highsierralabs.photobench.contracts.Imaging? = null

    /** A large JPEG for the "heavy" bench variant (its detail decoded from it, as T04's renderer does). */
    @Volatile var heavyJpeg: java.io.File? = null
    @Volatile var detailHeld: Boolean = false

    /**
     * The picture the region renderer serves for the loupe's detail: "card" (the same card as the base) or "blue50" (blue at
     * 50% opacity: unlike the base, so a check sees whether the detail reached the screen and replaced the base, review
     * findings 3 and 13).
     */
    @Volatile var detailPicture: String = "card"

    /** blue50's colour. */
    const val BLUE50: Int = 0x800000FF.toInt()

    /** LoupeHitchBench: "real" (drawLoupe), or only some of its draws: none, clip, clipscene, lines, ring. */
    @Volatile var variant: String = "real"
}

/** Parts of drawLoupe's drawing, for LoupeHitchBench (the same native calls; vertical line). */
private fun DrawScope.drawLoupeParts(variant: String, loupe: Loupe, finger: Offset, focus: Offset, scene: DrawScope.() -> Unit): Offset {
    val c = LoupePlacement.centre(size.width, size.height, finger, LoupeInsets.Zero, loupe.diameterPx, loupe.offsetPx)
    val r = loupe.diameterPx / 2f
    val m = loupe.magnification
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        when (variant) {
            "clip", "clipscene" -> {
                val saved = nc.save()
                BenchMask.path.rewind()
                BenchMask.path.addCircle(c.x, c.y, r, android.graphics.Path.Direction.CW)
                nc.clipPath(BenchMask.path)
                nc.drawColor(loupe.backdropArgb)
                if (variant == "clipscene") {
                    nc.translate(c.x - focus.x * m, c.y - focus.y * m)
                    nc.scale(m, m)
                    scene()
                }
                nc.restoreToCount(saved)
            }
            "mask", "masknoring" -> {
                val l = c.x - r; val t = c.y - r
                val layer = nc.saveLayer(l, t, c.x + r, c.y + r, null)
                val inner = nc.save()
                nc.clipRect(l, t, c.x + r, c.y + r)
                nc.drawColor(loupe.backdropArgb)
                nc.translate(c.x - focus.x * m, c.y - focus.y * m)
                nc.scale(m, m)
                scene()
                nc.restoreToCount(inner)
                nc.drawBitmap(BenchMask.outside(loupe), l, t, BenchMask.dstOut)
                nc.restoreToCount(layer)
                nc.drawLine(c.x, c.y - r, c.x, c.y + r, loupe.lineDark)
                nc.drawLine(c.x, c.y - r, c.x, c.y + r, loupe.lineLight)
                if (variant == "mask") nc.drawBitmap(BenchMask.ring(loupe), l, t, BenchMask.filter)
            }
            "lines" -> {
                nc.drawLine(c.x, c.y - r, c.x, c.y + r, loupe.lineDark)
                nc.drawLine(c.x, c.y - r, c.x, c.y + r, loupe.lineLight)
            }
            "ring" -> {
                nc.drawCircle(c.x, c.y, r - loupe.ringDark.strokeWidth / 2f, loupe.ringDark)
                nc.drawCircle(c.x, c.y, r - loupe.ringDark.strokeWidth / 2f, loupe.ringLight)
            }
            else -> Unit
        }
    }
    return c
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
    val imaging = remember {
        val fake = if (LoupeSceneProbe.detailPicture == "blue50") {
            val blue = TestPictures.colourCard(LoupeSceneProbe.CARD_W, LoupeSceneProbe.CARD_H, LoupeSceneProbe.BLUE50)
            FakeImaging({ blue })
        } else FakeImaging({ cardBitmap })
        val jpeg = LoupeSceneProbe.heavyJpeg
        if (LoupeSceneProbe.variant == "heavy" && jpeg != null) HeavyRegions(fake, jpeg) else fake
    }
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

    val editorLike = remember {
        if (LoupeSceneProbe.variant.startsWith("t05big") || LoupeSceneProbe.variant == "t05late" || LoupeSceneProbe.variant == "t05prime") {
            // As T04's preview of a 12 MP photo: 2048 x 1536, mip-mapped, drawn with FILTER | ANTI_ALIAS.
            val big = android.graphics.Bitmap.createScaledBitmap(cardBitmap, 2048, 1536, true).apply { setHasMipMap(true) }
            EditorLikeScene(big, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG), cardBitmap.width)
        } else EditorLikeScene(cardBitmap)
    }
    fun DrawScope.drawCard(m: Affine) {
        if (LoupeSceneProbe.variant.startsWith("t05")) { editorLike.draw(this, m); return }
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
                    val c = when (LoupeSceneProbe.variant) {
                        "real", "cold", "t05", "t05cold", "heavy", "t05big", "t05late", "t05prime" -> drawLoupe(loupe, f, focus, k, detail = { detail.draw(this, m) }) { drawCard(m) }
                        else -> drawLoupeParts(LoupeSceneProbe.variant, loupe, f, focus) { drawCard(m) }
                    }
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
                    if (LoupeSceneProbe.variant.endsWith("prime")) primeLoupe(loupe) { drawCard(m) }
                    LoupeSceneProbe.holding = false
                    LoupeSceneProbe.centre = Offset.Unspecified
                }
            }
        }
    }
}

/** The mask variant's bitmaps (bench only). */
private object BenchMask {
    val path = android.graphics.Path()
    val dstOut = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
    }
    val filter = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var o: android.graphics.Bitmap? = null
    private var g: android.graphics.Bitmap? = null
    fun outside(l: Loupe): android.graphics.Bitmap = o ?: run {
        val d = kotlin.math.ceil(l.diameterPx).toInt()
        val b = android.graphics.Bitmap.createBitmap(d, d, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b)
        cv.drawColor(0xFF000000.toInt())
        cv.drawCircle(l.diameterPx / 2f, l.diameterPx / 2f, l.diameterPx / 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        })
        b.prepareToDraw(); o = b; b
    }
    fun ring(l: Loupe): android.graphics.Bitmap = g ?: run {
        val d = kotlin.math.ceil(l.diameterPx).toInt()
        val b = android.graphics.Bitmap.createBitmap(d, d, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(b)
        val r = l.diameterPx / 2f
        cv.drawCircle(r, r, r - l.ringDark.strokeWidth / 2f, l.ringDark)
        cv.drawCircle(r, r, r - l.ringDark.strokeWidth / 2f, l.ringLight)
        b.prepareToDraw(); g = b; b
    }
}

/**
 * What T05's crop view draws (bench only): the picture clipped to its slightly straightened outline, drawn as a bitmap with
 * a matrix, then a translucent shade over the outline outside the crop box (clipRect DIFFERENCE).
 */
private class EditorLikeScene(
    private val bitmap: android.graphics.Bitmap,
    private val paint: android.graphics.Paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
    contentWidth: Int = bitmap.width,
) {
    private val k = contentWidth.toFloat() / bitmap.width
    private val outline = android.graphics.Path()
    private val composeOutline = androidx.compose.ui.graphics.Path()
    private val matrix = android.graphics.Matrix()

    fun draw(scope: DrawScope, m: Affine) = with(scope) {
        val w = bitmap.width * k; val h = bitmap.height * k
        val a = Math.toRadians(1.5); val cs = kotlin.math.cos(a); val sn = kotlin.math.sin(a)
        fun px(x: Float, y: Float): Offset {
            val dx = x - w / 2; val dy = y - h / 2
            val rx = w / 2 + dx * cs - dy * sn; val ry = h / 2 + dx * sn + dy * cs
            return Offset(m.mapX(rx, ry).toFloat(), m.mapY(rx, ry).toFloat())
        }
        val q = listOf(px(0f, 0f), px(w, 0f), px(w, h), px(0f, h))
        outline.rewind(); outline.moveTo(q[0].x, q[0].y); for (i in 1..3) outline.lineTo(q[i].x, q[i].y); outline.close()
        composeOutline.rewind(); composeOutline.moveTo(q[0].x, q[0].y); for (i in 1..3) composeOutline.lineTo(q[i].x, q[i].y); composeOutline.close()
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val saved = nc.save()
            nc.clipPath(outline)
            matrix.setValues(floatArrayOf(m.sx.toFloat(), m.kx.toFloat(), m.tx.toFloat(), m.ky.toFloat(), m.sy.toFloat(), m.ty.toFloat(), 0f, 0f, 1f))
            matrix.preScale(k, k)
            nc.drawBitmap(bitmap, matrix, paint)
            nc.restoreToCount(saved)
        }
        val l = m.mapX(100.0, 80.0).toFloat(); val t = m.mapY(100.0, 80.0).toFloat()
        val r = m.mapX(860.0, 560.0).toFloat(); val b = m.mapY(860.0, 560.0).toFloat()
        clipRect(l, t, r, b, androidx.compose.ui.graphics.ClipOp.Difference) { drawPath(composeOutline, Color(0x8C000000)) }
    }
}

/**
 * A region renderer that decodes the region from a large JPEG with BitmapRegionDecoder on IO at a sample size, then
 * scales it into the region's bitmap, as T04's does (bench only; the colours are the JPEG's, not the card's).
 */
private class HeavyRegions(private val fake: FakeImaging, private val jpeg: java.io.File) : com.highsierralabs.photobench.contracts.Imaging by fake {
    override suspend fun renderRegion(
        doc: EditDoc, frame: com.highsierralabs.photobench.contracts.ToolFrame, frameRect: RectD, scale: Double,
    ): com.highsierralabs.photobench.contracts.RenderedRegion = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val layout = com.highsierralabs.photobench.contracts.RenderedRegion.layout(frameRect, scale)
        val dec = android.graphics.BitmapRegionDecoder.newInstance(jpeg.path)!!
        try {
            val kx = dec.width.toDouble() / doc.sourceSize.width
            val r = android.graphics.Rect(
                (frameRect.left * kx).toInt().coerceIn(0, dec.width - 1), (frameRect.top * kx).toInt().coerceIn(0, dec.height - 1),
                (frameRect.right * kx).toInt().coerceIn(1, dec.width), (frameRect.bottom * kx).toInt().coerceIn(1, dec.height),
            )
            val part = dec.decodeRegion(r, android.graphics.BitmapFactory.Options().apply { inSampleSize = 1 })
            val out = android.graphics.Bitmap.createBitmap(layout.size.width, layout.size.height, android.graphics.Bitmap.Config.ARGB_8888)
            val cv = android.graphics.Canvas(out)
            cv.drawBitmap(part, null, android.graphics.RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            cv.setBitmap(null)
            part.recycle()
            com.highsierralabs.photobench.contracts.RenderedRegion(out, frame, layout.frameRect, layout.scale)
        } finally {
            dec.recycle()
        }
    }
}
