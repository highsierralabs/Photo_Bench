package com.highsierralabs.photobench.ui.common

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.Vec2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/** The crop magnifier's starting values (ED-11, `architecture.md` §12.1). */
object LoupeDefaults {
    val Diameter: Dp = 120.dp

    /** From the finger to the loupe's centre, on the 45 degree up-left diagonal by default. */
    val FingerOffset: Dp = 90.dp
    const val MAGNIFICATION: Float = 3f

    /** A [LoupeDetail] asks for a new sharper copy at most this often while the finger moves. */
    const val DETAIL_REFRESH_MS: Long = 100
}

/**
 * The crop line or lines drawn through the loupe's centre (the focus): [Horizontal] for a top or bottom edge handle,
 * [Vertical] for a left or right one, [Corner] for a corner, whose two lines run from the centre along the crop's edges:
 * [towardX] +1 (right) or -1 (left), [towardY] +1 (down) or -1 (up). The top-left corner of a crop is Corner(+1, +1).
 */
sealed interface LoupeLine {
    data object Horizontal : LoupeLine
    data object Vertical : LoupeLine
    data class Corner(val towardX: Int, val towardY: Int) : LoupeLine {
        init {
            require(towardX == 1 || towardX == -1) { "towardX must be +1 or -1, got $towardX" }
            require(towardY == 1 || towardY == -1) { "towardY must be +1 or -1, got $towardY" }
        }
    }
}

/**
 * A crop magnifier's look and its drawing objects, made once by [rememberLoupe]; drawn with [drawLoupe]. Holds its paints
 * and two small bitmaps (the mask outside the circle and the ring) so a frame allocates nothing. Main thread.
 *
 * Why bitmaps and no circular clip (M10): on the emulator the first frame that drew under a circular clipPath took 120 to
 * 300 ms (each kind of draw under such a clip needs a new GPU program, compiled on first use), so the scene is drawn into a
 * layer under a rectangular clip (the programs the screen already uses), the corners are cut by one mask bitmap, and the
 * ring is a bitmap; [rememberLoupe] has the few new programs compiled ahead, off screen ([LoupeWarmUp]).
 */
@Stable
class Loupe(
    val diameterPx: Float,
    val magnification: Float,
    val offsetPx: Float,
    density: Float,
    /** Fills the loupe before the scene, where the scene draws nothing (the viewport's backdrop). ARGB. */
    val backdropArgb: Int,
) {
    init {
        require(diameterPx > 0f && magnification > 0f && offsetPx >= 0f) { "bad loupe: $diameterPx, $magnification, $offsetPx" }
    }

    /** The light line's width in px (the crop line drawn through the centre). */
    val lineWidthPx: Float = 1.5f * density

    /** The dark edge under it, in px. */
    val lineEdgePx: Float = 4f * density

    /** Set by [primeLoupe] once the host's scene has been drawn off screen. Main thread. */
    internal var primed: Boolean = false

    /** The bitmaps' side, px. */
    internal val side: Int = kotlin.math.ceil(diameterPx).toInt().coerceAtLeast(1)
    private fun stroke(argb: Int, width: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        color = argb
        strokeWidth = width
        strokeCap = android.graphics.Paint.Cap.BUTT
    }
    internal val lineDark = stroke(LINE_DARK, lineEdgePx)
    internal val lineLight = stroke(LINE_LIGHT, lineWidthPx)
    internal val ringDark = stroke(LINE_DARK, 4f * density)
    internal val ringLight = stroke(LINE_LIGHT, 2f * density)
    internal val bitmapPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    internal val cutPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
    }

    /** Opaque outside the circle, clear inside (antialiased edge): drawn DST_OUT over the layer, it cuts the corners. */
    internal val outside: android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
        val cv = android.graphics.Canvas(b)
        cv.drawColor(0xFF000000.toInt())
        cv.drawCircle(side / 2f, side / 2f, diameterPx / 2f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        })
        cv.setBitmap(null)
        b.prepareToDraw()
    }

    /** The ring, light on a dark edge. */
    internal val ring: android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
        val cv = android.graphics.Canvas(b)
        val rr = diameterPx / 2f - ringDark.strokeWidth / 2f
        cv.drawCircle(side / 2f, side / 2f, rr, ringDark)
        cv.drawCircle(side / 2f, side / 2f, rr, ringLight)
        cv.setBitmap(null)
        b.prepareToDraw()
    }

    /**
     * The loupe's draws on a native canvas, centred at (cx, cy), the scene scaled about (fx, fy). Shared by [drawLoupe]
     * and the warm-up, so the warm-up compiles exactly these draws.
     */
    internal inline fun drawOn(nc: android.graphics.Canvas, cx: Float, cy: Float, fx: Float, fy: Float, line: LoupeLine, content: () -> Unit) {
        val r = diameterPx / 2f
        val l = cx - side / 2f
        val t = cy - side / 2f
        val layer = nc.saveLayer(l, t, l + side, t + side, null)
        nc.clipRect(l, t, l + side, t + side)
        nc.drawColor(backdropArgb)
        val inner = nc.save()
        nc.translate(cx - fx * magnification, cy - fy * magnification)
        nc.scale(magnification, magnification)
        content()
        nc.restoreToCount(inner)
        nc.drawBitmap(outside, l, t, cutPaint)
        nc.restoreToCount(layer)
        // The lines end under the ring.
        val e = r - ringDark.strokeWidth / 2f
        for (pass in 0..1) {
            val p = if (pass == 0) lineDark else lineLight
            when (line) {
                LoupeLine.Horizontal -> nc.drawLine(cx - e, cy, cx + e, cy, p)
                LoupeLine.Vertical -> nc.drawLine(cx, cy - e, cx, cy + e, p)
                is LoupeLine.Corner -> {
                    // Each line starts half its own width behind the corner, so the two meet square.
                    val back = p.strokeWidth / 2f
                    nc.drawLine(cx - line.towardX * back, cy, cx + line.towardX * e, cy, p)
                    nc.drawLine(cx, cy - line.towardY * back, cx, cy + line.towardY * e, p)
                }
            }
        }
        nc.drawBitmap(ring, l, t, bitmapPaint)
    }

    companion object {
        /** The crop line's colour: white. */
        const val LINE_LIGHT: Int = 0xFFFFFFFF.toInt()

        /** Its edge: black at 70%, so the line reads on a white picture as on a black one. */
        const val LINE_DARK: Int = 0xB3000000.toInt()
    }
}

/** A [Loupe] at the given size and magnification, with the current backdrop. */
@Composable
fun rememberLoupe(
    diameter: Dp = LoupeDefaults.Diameter,
    magnification: Float = LoupeDefaults.MAGNIFICATION,
    offset: Dp = LoupeDefaults.FingerOffset,
): Loupe {
    val density = LocalDensity.current
    val backdrop = BenchColors.backdrop.toArgb()
    val loupe = remember(density, diameter, magnification, offset, backdrop) {
        with(density) { Loupe(diameter.toPx(), magnification, offset.toPx(), density.density, backdrop) }
    }
    LaunchedEffect(loupe) { LoupeWarmUp.run(loupe) }
    return loupe
}

/**
 * Compiles the loupe's GPU programs before the first drag (M10, PF-3): the loupe's own draws (a layer, its fill, a bitmap
 * drawn scaled, a translucent rectangle, the cut, the lines, the ring) recorded into a RenderNode and drawn once by a
 * HardwareRenderer into an ImageReader nobody shows. Every HardwareRenderer of the process draws on the one RenderThread
 * with one GPU context, so the programs it compiles are the ones the screen then finds compiled. Once per loupe size and
 * process, off the main thread; a failure only logs (the first drag is then slower, nothing else).
 */
internal object LoupeWarmUp {
    private val done = java.util.Collections.synchronizedSet(HashSet<Int>())

    /** How many warm-ups ran in this process (for this module's androidTest). */
    @Volatile var count: Int = 0
        private set

    /** False skips it (this module's bench measures the first drag without it). */
    @Volatile var enabled: Boolean = true

    suspend fun run(loupe: Loupe) {
        if (!enabled || android.os.Build.VERSION.SDK_INT < 29 || !done.add(loupe.side)) return
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            try {
                val t0 = android.os.SystemClock.uptimeMillis()
                draw(loupe)
                count++
                Log.i("PB_LOUPE", "warm-up ${android.os.SystemClock.uptimeMillis() - t0} ms")
            } catch (e: Exception) {
                Log.w("PB_LOUPE", "warm-up failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /** How many host scenes were primed in this process (for this module's androidTest). */
    @Volatile var primedCount: Int = 0
        private set

    @androidx.annotation.RequiresApi(29)
    fun prime(loupe: Loupe, host: DrawScope, scene: DrawScope.() -> Unit) {
        try {
            val side = loupe.side + 2
            val node = android.graphics.RenderNode("pb-loupe-prime")
            node.setPosition(0, 0, side, side)
            val rc = node.beginRecording(side, side)
            val c = side / 2f + 0.37f
            val fx = host.size.width / 2f
            val fy = host.size.height / 2f
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                host, host.layoutDirection, androidx.compose.ui.graphics.Canvas(rc), host.size,
            ) {
                for (line in listOf(LoupeLine.Vertical, LoupeLine.Horizontal, LoupeLine.Corner(1, 1))) {
                    loupe.drawOn(rc, c, c, fx, fy, line) { scene() }
                }
            }
            node.endRecording()
            // After the frame being drawn now, so the two renderers do not sync at once.
            android.os.Handler(android.os.Looper.getMainLooper()).post { render(node, side) { primedCount++ } }
        } catch (e: Exception) {
            Log.w("PB_LOUPE", "prime failed: ${e.javaClass.simpleName}")
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun render(node: android.graphics.RenderNode, side: Int, done: () -> Unit) {
        val t0 = android.os.SystemClock.uptimeMillis()
        val reader = android.media.ImageReader.newInstance(
            side, side, android.graphics.PixelFormat.RGBA_8888, 1,
            android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE,
        )
        val renderer = android.graphics.HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            reader.acquireLatestImage()?.close()
            done()
            Log.i("PB_LOUPE", "primed ${android.os.SystemClock.uptimeMillis() - t0} ms")
        } catch (e: Exception) {
            Log.w("PB_LOUPE", "prime failed: ${e.javaClass.simpleName}")
        } finally {
            renderer.destroy()
            reader.close()
            node.discardDisplayList()
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun draw(loupe: Loupe) {
        val side = loupe.side + 2
        val reader = android.media.ImageReader.newInstance(
            side, side, android.graphics.PixelFormat.RGBA_8888, 1,
            android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE,
        )
        val renderer = android.graphics.HardwareRenderer()
        // What hosts draw inside the loupe (the editor's picture and shade, the join's cells, a sharper copy): bitmaps with
        // and without mip maps, filtered, with and without antialiasing (T04's paint), straight and slightly turned, under
        // no clip, a rectangle, a turned quadrilateral, and a rectangle cut out; translucent rectangles and paths.
        val mip = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF808080.toInt())
            setHasMipMap(true)
        }
        val plain = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF606060.toInt()) }
        val filterAa = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        val shade = android.graphics.Paint().apply { color = 0x8C000000.toInt() }
        val shadeAa = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() }
        val straight = android.graphics.Matrix().apply { setScale(1.7f, 1.7f); postTranslate(3.3f, 2.1f) }
        val turned = android.graphics.Matrix().apply { setScale(1.7f, 1.7f); postRotate(1.5f); postTranslate(5.3f, 1.1f) }
        val quad = android.graphics.Path().apply { moveTo(4.2f, 3.1f); lineTo(90.7f, 6.3f); lineTo(87.4f, 92.9f); lineTo(1.3f, 89.6f); close() }
        try {
            val node = android.graphics.RenderNode("pb-loupe-warmup")
            node.setPosition(0, 0, side, side)
            val nc = node.beginRecording(side, side)
            nc.drawColor(0xFF000000.toInt())
            val c = side / 2f + 0.37f
            for (line in listOf(LoupeLine.Vertical, LoupeLine.Horizontal, LoupeLine.Corner(1, 1))) {
                loupe.drawOn(nc, c, c, c + 1.3f, c - 0.7f, line) {
                    for (m in listOf(straight, turned)) {
                        nc.drawBitmap(mip, m, loupe.bitmapPaint)
                        nc.drawBitmap(mip, m, filterAa)
                        nc.drawBitmap(plain, m, loupe.bitmapPaint)
                        nc.drawBitmap(plain, m, filterAa)
                        for (clip in 0..2) {
                            val k = nc.save()
                            when (clip) {
                                0 -> nc.clipRect(2.3f, 1.7f, 70.6f, 66.2f)
                                1 -> nc.clipPath(quad)
                                else -> nc.clipRect(10.4f, 9.6f, 40.2f, 44.7f, android.graphics.Region.Op.DIFFERENCE)
                            }
                            nc.drawBitmap(mip, m, filterAa)
                            nc.drawBitmap(mip, m, loupe.bitmapPaint)
                            nc.drawBitmap(plain, m, loupe.bitmapPaint)
                            nc.drawRect(3.5f, 2.5f, 60.5f, 50.5f, shade)
                            nc.drawPath(quad, shadeAa)
                            nc.restoreToCount(k)
                        }
                    }
                    nc.drawRect(0f, 0f, side / 3f, side.toFloat(), shade)
                }
            }
            node.endRecording()
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            reader.acquireLatestImage()?.close()
            node.discardDisplayList()
        } finally {
            renderer.destroy()
            reader.close()
            mip.recycle()
            plain.recycle()
        }
    }
}

/**
 * Draws the crop magnifier (ED-11) in this DrawScope (the host's own canvas, in its own px) and returns its centre.
 *
 * - Placed by [LoupePlacement.centre] for [finger] in this scope's size less [insets].
 * - Inside a circle of [Loupe.diameterPx]: the backdrop, then [scene] and then [detail], both drawn in this scope's
 *   coordinates (the host draws exactly what it draws on screen there: picture and shade, handles left out), scaled by
 *   [Loupe.magnification] about [focus], so the focus lands on the centre. [focus] is the point of the crop line at the
 *   finger: for an edge handle the point of the edge level with the finger, for a corner the corner.
 * - Then the crop line or lines ([line]) through the centre, white on a dark edge, and a ring.
 *
 * No allocation here (the lambdas are the host's); call it each frame the finger is down, from the host's draw phase.
 */
fun DrawScope.drawLoupe(
    loupe: Loupe,
    finger: Offset,
    focus: Offset,
    line: LoupeLine,
    insets: LoupeInsets = LoupeInsets.Zero,
    detail: (DrawScope.() -> Unit)? = null,
    scene: DrawScope.() -> Unit,
): Offset {
    val c = LoupePlacement.centre(size.width, size.height, finger, insets, loupe.diameterPx, loupe.offsetPx)
    val r = loupe.diameterPx / 2f
    val m = loupe.magnification
    drawIntoCanvas { canvas ->
        loupe.drawOn(canvas.nativeCanvas, c.x, c.y, focus.x, focus.y, line) {
            scene()
            detail?.invoke(this)
        }
    }
    return c
}

/**
 * Compiles the GPU programs of the host's own [scene] inside the loupe before the first drag (M10, PF-3): call it from the
 * host's draw phase while no finger is down (every frame is fine: after the first call it returns at once and allocates
 * nothing), with the same scene lambda the host gives [drawLoupe]. The first call records the loupe over that scene into a
 * RenderNode and has a HardwareRenderer draw it into an ImageReader nobody shows, after the current frame; the screen's
 * RenderThread compiles the programs then (a one-time stall while the tool opens, not during a drag). [rememberLoupe]
 * already compiles the loupe's own draws and a common set of host draws; this covers the host's exact ones (its clips,
 * paints and bitmaps inside the loupe's layer). API 29 and up; a failure only logs.
 */
fun DrawScope.primeLoupe(loupe: Loupe, scene: DrawScope.() -> Unit) {
    if (loupe.primed) return
    loupe.primed = true
    if (android.os.Build.VERSION.SDK_INT < 29) return
    LoupeWarmUp.prime(loupe, this, scene)
}

/**
 * The loupe's optional sharper copy (ED-11: "detail drawn from the full-resolution picture where the screen's copy is not
 * sharp enough"): a region around the focus rendered by [Imaging.renderRegion] at the loupe's scale, at most every
 * [LoupeDefaults.DETAIL_REFRESH_MS] while the finger moves; the host's coarse copy shows meanwhile. Made by
 * [rememberLoupeDetail], which releases it on leaving composition. Main thread.
 *
 * The newest focus always ends with a matching region (review finding 5): a render that would not cover the newest focus
 * is cancelled when a newer request comes, and a finished one that does not cover it is dropped when the region held does
 * (or followed by a request for it when neither does).
 *
 * Use: on each move of a drag call [request]; in [drawLoupe]'s `detail` call [draw] with the same frame-to-screen map the
 * scene uses, right after the scene's picture and before its shade (inside the picture's clip, if it has one): the region
 * replaces the picture where it covers it ([RegionPainter], over the loupe's backdrop); on the lift (or a cancel) call
 * [clear].
 */
@Stable
class LoupeDetail internal constructor(
    private val imaging: Imaging,
    private val scope: CoroutineScope,
    private val refreshMs: Long,
) {
    private data class Request(val doc: EditDoc, val frame: ToolFrame, val rect: RectD, val scale: Double)

    /** What the newest focus needs: the loupe's square around [focus] at [scale]. */
    private class Need(val doc: EditDoc, val frame: ToolFrame, val focus: Vec2, val reach: Double, val scale: Double)

    private var current by mutableStateOf<RenderedRegion?>(null)
    private var currentDoc: EditDoc? = null
    private var want: Need? = null
    private var pending: Request? = null
    private var running: Request? = null
    private var job: Job? = null
    private var lastStart = Long.MIN_VALUE / 2
    private var backdropArgb: Int = 0xFF000000.toInt()
    private val painter = RegionPainter()

    /** The sharper copy now held, or null. Snapshot-backed. */
    val region: RenderedRegion? get() = current

    /**
     * Asks for the detail around [focus] (frame units) of [doc]'s [frame], for a loupe of [loupe]'s size and magnification
     * over a screen that shows [frameToScreenScale] screen px per frame unit. Cheap: nothing is asked when the region held
     * (or the one being rendered) already covers the loupe at that scale, or when the host's own copy is sharp enough
     * ([hostScale], its bitmap px per frame unit: `previewLongSide / doc.sourceSize.longSide / sourceToFrame.meanScale`;
     * null means always ask). The scale is capped at [maxScale] (1 = the frame's own pixels: in OUTPUT the saved picture's,
     * in TURNED the source's). Pass a document that does not change during the drag (the committed one: a crop's TURNED
     * pixels do not depend on its crop).
     */
    fun request(
        doc: EditDoc,
        frame: ToolFrame,
        focus: Vec2,
        frameToScreenScale: Double,
        loupe: Loupe,
        hostScale: Double? = null,
        maxScale: Double = 1.0,
    ) {
        if (!(frameToScreenScale > 0.0) || !frameToScreenScale.isFinite()) return
        backdropArgb = loupe.backdropArgb
        val scale = min(frameToScreenScale * loupe.magnification, maxScale)
        if (hostScale != null && scale <= hostScale * 1.05) return
        // Frame units the loupe shows from its centre to its edge.
        val reach = loupe.diameterPx / 2.0 / (frameToScreenScale * loupe.magnification)
        val need = Need(doc, frame, focus, reach, scale)
        want = need
        val held = current
        if (held != null && covers(held.frameRect, held.scale, held.frame, currentDoc, need)) {
            // Held already: anything asked for or being rendered is older and no longer needed.
            pending = null
            running?.let { r -> if (!covers(r.rect, r.scale, r.frame, r.doc, need)) cancelRunning() }
            return
        }
        running?.let { r ->
            if (covers(r.rect, r.scale, r.frame, r.doc, need)) {
                pending = null
                return
            }
            cancelRunning() // a newer request cancels an older one that would not cover it
        }
        pending = Request(doc, frame, detailRect(focus, 2.0 * reach, scale), scale)
        pump()
    }

    private fun covers(rect: RectD, scale: Double, frame: ToolFrame, doc: EditDoc?, n: Need): Boolean =
        doc == n.doc && frame == n.frame && scale >= n.scale * 0.99 &&
            rect.left <= n.focus.x - n.reach && rect.right >= n.focus.x + n.reach &&
            rect.top <= n.focus.y - n.reach && rect.bottom >= n.focus.y + n.reach

    private fun cancelRunning() {
        job?.cancel()
        job = null
        running = null
    }

    /** Starts the pending request when nothing renders; at most one start every [refreshMs]. */
    private fun pump() {
        if (running != null) return
        val r = pending ?: return
        pending = null
        running = r
        job = scope.launch {
            try {
                val wait = lastStart + refreshMs - SystemClock.uptimeMillis()
                if (wait > 0) delay(wait)
                lastStart = SystemClock.uptimeMillis()
                val made = try {
                    imaging.renderRegion(r.doc, r.frame, r.rect, r.scale)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("PB_LOUPE", "detail failed: ${e.javaClass.simpleName}")
                    null
                }
                if (made != null) take(made, r)
            } finally {
                if (running === r) {
                    running = null
                    job = null
                    pump()
                }
            }
        }
    }

    /** A finished render: kept unless it misses the newest focus while the held region covers it. */
    private fun take(made: RenderedRegion, r: Request) {
        val n = want
        val madeCovers = n != null && covers(made.frameRect, made.scale, made.frame, r.doc, n)
        val held = current
        if (n != null && !madeCovers && held != null && covers(held.frameRect, held.scale, held.frame, currentDoc, n)) {
            made.release()
            return
        }
        current = made
        currentDoc = r.doc
        held?.release()
        if (n != null && !madeCovers && pending == null) {
            pending = Request(n.doc, n.frame, detailRect(n.focus, 2.0 * n.reach, n.scale), n.scale)
        }
    }

    /**
     * Draws the held region under [frameToScreen] (filtered), inside [drawLoupe]'s `detail`, in place of the picture below it
     * where it covers it: its rectangle filled with the backdrop of the loupe last given to [request], then the region
     * (review finding 3). Nothing when none is held.
     */
    fun draw(scope: DrawScope, frameToScreen: Affine) {
        val r = current ?: return
        scope.drawIntoCanvas { painter.draw(it.nativeCanvas, r, frameToScreen, true, backdropArgb) }
    }

    /** Stops asking and releases what is held (on the lift, a cancel, or leaving). */
    fun clear() {
        cancelRunning()
        pending = null
        want = null
        val old = current
        current = null
        currentDoc = null
        old?.release()
    }

    companion object {
        /** frame units the loupe shows from its centre to its edge; exposed for hosts' tests. */
        fun reach(loupe: Loupe, frameToScreenScale: Double): Double =
            loupe.diameterPx / 2.0 / (max(1e-9, frameToScreenScale) * loupe.magnification)
    }
}

/**
 * The rectangle a [LoupeDetail] asks for: [focus] +- [half] (frame units), snapped outward to the region's pixel grid
 * (multiples of 1 / [scale]). Unsnapped, a region at the frame's own scale was resampled between the picture's pixels and
 * 1 px detail came out flat grey whenever the focus fell near half a pixel (M12).
 */
internal fun detailRect(focus: Vec2, half: Double, scale: Double): RectD {
    val g = 1.0 / scale
    fun lo(v: Double) = kotlin.math.floor(v / g + 1e-9) * g
    fun hi(v: Double) = kotlin.math.ceil(v / g - 1e-9) * g
    return RectD(lo(focus.x - half), lo(focus.y - half), hi(focus.x + half), hi(focus.y + half))
}

/** A [LoupeDetail] over [imaging], released when it leaves composition. */
@Composable
fun rememberLoupeDetail(imaging: Imaging, refreshMs: Long = LoupeDefaults.DETAIL_REFRESH_MS): LoupeDetail {
    val scope = rememberCoroutineScope()
    val detail = remember(imaging, refreshMs) { LoupeDetail(imaging, scope, refreshMs) }
    DisposableEffect(detail) { onDispose { detail.clear() } }
    return detail
}
