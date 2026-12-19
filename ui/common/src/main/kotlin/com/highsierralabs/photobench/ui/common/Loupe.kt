package com.highsierralabs.photobench.ui.common

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.flow.MutableStateFlow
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
 * A crop magnifier's look and its drawing objects, made once by [rememberLoupe]; drawn with [drawLoupe]. Holds a path and
 * paints so a frame allocates nothing. Main thread.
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

    internal val clip = android.graphics.Path()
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
    return remember(density, diameter, magnification, offset, backdrop) {
        with(density) { Loupe(diameter.toPx(), magnification, offset.toPx(), density.density, backdrop) }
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
        val nc = canvas.nativeCanvas
        val saved = nc.save()
        loupe.clip.rewind()
        loupe.clip.addCircle(c.x, c.y, r, android.graphics.Path.Direction.CW)
        nc.clipPath(loupe.clip)
        nc.drawColor(loupe.backdropArgb)
        nc.translate(c.x - focus.x * m, c.y - focus.y * m)
        nc.scale(m, m)
        scene()
        detail?.invoke(this)
        nc.restoreToCount(saved)

        val save2 = nc.save()
        nc.clipPath(loupe.clip)
        for (pass in 0..1) {
            val p = if (pass == 0) loupe.lineDark else loupe.lineLight
            when (line) {
                LoupeLine.Horizontal -> nc.drawLine(c.x - r, c.y, c.x + r, c.y, p)
                LoupeLine.Vertical -> nc.drawLine(c.x, c.y - r, c.x, c.y + r, p)
                is LoupeLine.Corner -> {
                    // Each line starts half its own width behind the corner, so the two meet square.
                    val back = p.strokeWidth / 2f
                    nc.drawLine(c.x - line.towardX * back, c.y, c.x + line.towardX * r, c.y, p)
                    nc.drawLine(c.x, c.y - line.towardY * back, c.x, c.y + line.towardY * r, p)
                }
            }
        }
        nc.restoreToCount(save2)
        nc.drawCircle(c.x, c.y, r - loupe.ringDark.strokeWidth / 2f, loupe.ringDark)
        nc.drawCircle(c.x, c.y, r - loupe.ringDark.strokeWidth / 2f, loupe.ringLight)
    }
    return c
}

/**
 * The loupe's optional sharper copy (ED-11: "detail drawn from the full-resolution picture where the screen's copy is not
 * sharp enough"): a region around the focus rendered by [Imaging.renderRegion] at the loupe's scale, at most every
 * [LoupeDefaults.DETAIL_REFRESH_MS] while the finger moves, the newest request winning; the host's coarse copy shows
 * meanwhile. Made by [rememberLoupeDetail], which releases it on leaving composition. Main thread.
 *
 * Use: on each move of a drag call [request]; in [drawLoupe]'s `detail` call [draw] with the same frame-to-screen map the
 * scene uses; on the lift (or a cancel) call [clear].
 */
@Stable
class LoupeDetail internal constructor(
    private val imaging: Imaging,
    private val scope: CoroutineScope,
    private val refreshMs: Long,
) {
    private data class Request(val doc: EditDoc, val frame: ToolFrame, val rect: RectD, val scale: Double)

    private var current by mutableStateOf<RenderedRegion?>(null)
    private var currentDoc: EditDoc? = null
    private val requests = MutableStateFlow<Request?>(null)
    private var job: Job? = null

    /** The sharper copy now held, or null. Snapshot-backed. */
    val region: RenderedRegion? get() = current

    /**
     * Asks for the detail around [focus] (frame units) of [doc]'s [frame], for a loupe of [loupe]'s size and magnification
     * over a screen that shows [frameToScreenScale] screen px per frame unit. Cheap: nothing is asked when the region held
     * already covers the loupe at that scale, or when the host's own copy is sharp enough ([hostScale], its bitmap px per
     * frame unit: `previewLongSide / doc.sourceSize.longSide / sourceToFrame.meanScale`; null means always ask). The scale
     * is capped at [maxScale] (1 = the frame's own pixels: in OUTPUT the saved picture's, in TURNED the source's). Pass a
     * document that does not change during the drag (the committed one: a crop's TURNED pixels do not depend on its crop).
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
        val scale = min(frameToScreenScale * loupe.magnification, maxScale)
        if (hostScale != null && scale <= hostScale * 1.05) return
        // Frame units the loupe shows from its centre to its edge.
        val reach = loupe.diameterPx / 2.0 / (frameToScreenScale * loupe.magnification)
        val held = current
        if (held != null && !held.isReleased && currentDoc == doc && held.frame == frame && held.scale >= scale * 0.99 &&
            held.frameRect.left <= focus.x - reach && held.frameRect.right >= focus.x + reach &&
            held.frameRect.top <= focus.y - reach && held.frameRect.bottom >= focus.y + reach
        ) return
        val m = 2.0 * reach
        requests.value = Request(doc, frame, RectD(focus.x - m, focus.y - m, focus.x + m, focus.y + m), scale)
        if (job == null) job = scope.launch { serve() }
    }

    private suspend fun serve() {
        requests.collect { r ->
            if (r == null) return@collect
            val t0 = SystemClock.uptimeMillis()
            val made = try {
                imaging.renderRegion(r.doc, r.frame, r.rect, r.scale)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("PB_LOUPE", "detail failed: ${e.javaClass.simpleName}")
                null
            }
            if (made != null) {
                val old = current
                current = made
                currentDoc = r.doc
                old?.release()
            }
            val wait = refreshMs - (SystemClock.uptimeMillis() - t0)
            if (wait > 0) delay(wait)
        }
    }

    /** Draws the held region under [frameToScreen] (filtered), inside [drawLoupe]'s `detail`. Nothing when none is held. */
    fun draw(scope: DrawScope, frameToScreen: Affine) {
        val r = current ?: return
        scope.drawIntoCanvas { r.draw(it.nativeCanvas, frameToScreen, true) }
    }

    /** Stops asking and releases what is held (on the lift, a cancel, or leaving). */
    fun clear() {
        job?.cancel()
        job = null
        requests.value = null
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

/** A [LoupeDetail] over [imaging], released when it leaves composition. */
@Composable
fun rememberLoupeDetail(imaging: Imaging, refreshMs: Long = LoupeDefaults.DETAIL_REFRESH_MS): LoupeDetail {
    val scope = rememberCoroutineScope()
    val detail = remember(imaging, refreshMs) { LoupeDetail(imaging, scope, refreshMs) }
    DisposableEffect(detail) { onDispose { detail.clear() } }
    return detail
}
