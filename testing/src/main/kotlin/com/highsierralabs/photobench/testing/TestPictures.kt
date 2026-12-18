package com.highsierralabs.photobench.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.Trim
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Generated pictures (plans/T00-foundation.md §4.6.2). Every bitmap is ARGB_8888, sRGB unless named otherwise, drawn
 * without anti-aliasing where a test probes colours, and owned by the caller (recycle it when done).
 */
object TestPictures {
    const val RED: Int = 0xFFFF0000.toInt()
    const val GREEN: Int = 0xFF00FF00.toInt()
    const val BLUE: Int = 0xFF0000FF.toInt()
    const val YELLOW: Int = 0xFFFFFF00.toInt()
    const val MID_GREY: Int = 0xFF808080.toInt()
    const val GRID_GREY: Int = 0xFF686868.toInt()
    const val ARROW: Int = 0xFF202020.toInt()

    /** Corner patch colours by corner: "tl", "tr", "br", "bl". */
    val CARD_CORNERS: Map<String, Int> = mapOf("tl" to RED, "tr" to GREEN, "br" to BLUE, "bl" to YELLOW)

    /** The 3x3 lattice of dots, in reading order. Distinct, saturated, none equal to a corner colour. */
    val CARD_DOTS: List<Int> = listOf(
        0xFFFF8000, 0xFF00FFFF, 0xFFFF00FF,
        0xFF8000FF, 0xFF80FF00, 0xFF00FF80,
        0xFFFF0080, 0xFF0080FF, 0xFF804000,
    ).map { it.toInt() }

    private fun plain(): Paint = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }

    /**
     * Four corner patches (8% of the short side, at least 2 px): TL red, TR green, BR blue, BL yellow; an up-arrow at the
     * centre; a 3x3 lattice of distinct saturated dots; a fine grey grid on mid grey; no white anywhere.
     */
    fun card(width: Int, height: Int): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawCard(Canvas(b), width, height)
        return b
    }

    private fun drawCard(c: Canvas, width: Int, height: Int) {
        val p = plain()
        c.drawColor(MID_GREY)
        val short = min(width, height)
        val step = max(8, short / 32)
        p.color = GRID_GREY
        var x = 0
        while (x < width) { c.drawRect(x.toFloat(), 0f, (x + 1).toFloat(), height.toFloat(), p); x += step }
        var y = 0
        while (y < height) { c.drawRect(0f, y.toFloat(), width.toFloat(), (y + 1).toFloat(), p); y += step }
        val patch = max(2, (short * 0.08).toInt()).toFloat()
        val w = width.toFloat(); val h = height.toFloat()
        p.color = RED; c.drawRect(0f, 0f, patch, patch, p)
        p.color = GREEN; c.drawRect(w - patch, 0f, w, patch, p)
        p.color = BLUE; c.drawRect(w - patch, h - patch, w, h, p)
        p.color = YELLOW; c.drawRect(0f, h - patch, patch, h, p)
        val r = max(1f, short * 0.03f)
        for (i in 0 until 9) {
            val cx = w * (0.25f + 0.25f * (i % 3))
            val cy = h * (0.25f + 0.25f * (i / 3))
            if (i == 4) continue // the centre holds the arrow
            p.color = CARD_DOTS[i]
            c.drawRect(cx - r, cy - r, cx + r, cy + r, p)
        }
        // The centre dot sits below the arrow, so all nine are present.
        p.color = CARD_DOTS[4]
        c.drawRect(w / 2 - r, h * 0.5f + short * 0.16f - r, w / 2 + r, h * 0.5f + short * 0.16f + r, p)
        val a = short * 0.12f
        val path = Path().apply {
            moveTo(w / 2, h / 2 - a)
            lineTo(w / 2 + a * 0.6f, h / 2 - a * 0.2f)
            lineTo(w / 2 + a * 0.2f, h / 2 - a * 0.2f)
            lineTo(w / 2 + a * 0.2f, h / 2 + a)
            lineTo(w / 2 - a * 0.2f, h / 2 + a)
            lineTo(w / 2 - a * 0.2f, h / 2 - a * 0.2f)
            lineTo(w / 2 - a * 0.6f, h / 2 - a * 0.2f)
            close()
        }
        p.color = ARROW
        c.drawPath(path, p)
    }

    /** A low-contrast grey gradient (about 0x70 to 0x90). */
    fun neutral(width: Int, height: Int): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val v = 0x70 + (0x20 * (x + y).toLong() / max(1, width + height - 2)).toInt()
                row[x] = Argb.of(255, v, v, v)
            }
            b.setPixels(row, 0, width, 0, y, width, 1)
        }
        return b
    }

    fun colourCard(width: Int, height: Int, colour: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.eraseColor(colour) }

    /** fill everywhere, with a band of bandColour bandPx wide along each named edge ("left", "top", "right", "bottom"). */
    fun ruledCard(width: Int, height: Int, fill: Int, bandColour: Int, bandPx: Int, edges: Set<String>): Bitmap {
        val b = colourCard(width, height, fill)
        val c = Canvas(b)
        val p = plain().apply { color = bandColour }
        val w = width.toFloat(); val h = height.toFloat(); val k = bandPx.toFloat()
        if ("left" in edges) c.drawRect(0f, 0f, k, h, p)
        if ("top" in edges) c.drawRect(0f, 0f, w, k, p)
        if ("right" in edges) c.drawRect(w - k, 0f, w, h, p)
        if ("bottom" in edges) c.drawRect(0f, h - k, w, h, p)
        return b
    }

    /** content with margins of colour around it; noiseAmplitude > 0 adds +-amplitude per channel to the margin, seeded. */
    fun withMargins(content: Bitmap, margins: Trim, colour: Int, noiseAmplitude: Int = 0, seed: Long = 1): Bitmap {
        val w = content.width + margins.left + margins.right
        val h = content.height + margins.top + margins.bottom
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (noiseAmplitude <= 0) {
            b.eraseColor(colour)
        } else {
            val rnd = Random(seed)
            val row = IntArray(w)
            fun jitter(v: Int) = (v + rnd.nextInt(-noiseAmplitude, noiseAmplitude + 1)).coerceIn(0, 255)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    row[x] = Argb.of(Argb.alpha(colour), jitter(Argb.red(colour)), jitter(Argb.green(colour)), jitter(Argb.blue(colour)))
                }
                b.setPixels(row, 0, w, 0, y, w, 1)
            }
        }
        Canvas(b).drawBitmap(content, margins.left.toFloat(), margins.top.toFloat(), null)
        return b
    }

    /** vertical = true: bars of barPx above and below; false: bars left and right. */
    fun letterboxed(content: Bitmap, barPx: Int, vertical: Boolean, colour: Int = Argb.BLACK): Bitmap =
        if (vertical) withMargins(content, Trim(0, barPx, 0, barPx), colour)
        else withMargins(content, Trim(barPx, 0, barPx, 0), colour)

    /** Random opaque RGB per pixel, seeded; a JPEG at 92 is several MB at 6 MP. */
    fun noise(width: Int, height: Int, seed: Long = 1): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val rnd = Random(seed)
        val row = IntArray(width)
        for (y in 0 until height) {
            for (x in 0 until width) row[x] = rnd.nextInt() or (0xFF shl 24)
            b.setPixels(row, 0, width, 0, y, width, 1)
        }
        return b
    }

    /** 1 px black and white squares, size x size; (0, 0) is black. */
    fun checkerboard(size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val even = IntArray(size) { if (it % 2 == 0) Argb.BLACK else Argb.WHITE }
        val odd = IntArray(size) { if (it % 2 == 0) Argb.WHITE else Argb.BLACK }
        for (y in 0 until size) b.setPixels(if (y % 2 == 0) even else odd, 0, size, 0, y, size, 1)
        return b
    }

    /** The card with its right half fully transparent (alpha 0). */
    fun alphaCard(width: Int, height: Int): Bitmap {
        val b = card(width, height)
        val clear = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) }
        Canvas(b).drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), clear)
        return b
    }

    /** The card in a Display P3 bitmap. */
    fun p3Card(width: Int, height: Int): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        val src = card(width, height)
        Canvas(b).drawBitmap(src, 0f, 0f, null)
        src.recycle()
        return b
    }

    /**
     * The card of upright size width x height, stored pre-turned: applying EXIF orientation n (1..8) to the returned
     * pixels shows the card upright. For n in 5..8 the stored bitmap is height x width.
     */
    fun orientedCard(width: Int, height: Int, orientation: Int): Bitmap {
        require(orientation in 1..8) { "orientation must be 1..8" }
        val upright = card(width, height)
        if (orientation == 1) return upright
        val sideways = orientation >= 5
        val sw = if (sideways) height else width
        val sh = if (sideways) width else height
        val toDisplay = storedToDisplay(orientation, sw.toFloat(), sh.toFloat())
        val toStored = Matrix().also { check(toDisplay.invert(it)) }
        val stored = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        Canvas(stored).apply { setMatrix(toStored) }.drawBitmap(upright, 0f, 0f, Paint().apply { isFilterBitmap = false })
        upright.recycle()
        return stored
    }

    /** The map EXIF orientation n applies to stored pixels (stored size sw x sh) to show them upright. */
    internal fun storedToDisplay(n: Int, sw: Float, sh: Float): Matrix = Matrix().apply {
        when (n) {
            1 -> Unit
            2 -> setValues(floatArrayOf(-1f, 0f, sw, 0f, 1f, 0f, 0f, 0f, 1f))   // mirror horizontal
            3 -> setValues(floatArrayOf(-1f, 0f, sw, 0f, -1f, sh, 0f, 0f, 1f))  // 180
            4 -> setValues(floatArrayOf(1f, 0f, 0f, 0f, -1f, sh, 0f, 0f, 1f))   // mirror vertical
            5 -> setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))    // transpose: (x, y) -> (y, x)
            6 -> setValues(floatArrayOf(0f, -1f, sh, 1f, 0f, 0f, 0f, 0f, 1f))   // 90 clockwise: (x, y) -> (sh - y, x)
            7 -> setValues(floatArrayOf(0f, -1f, sh, -1f, 0f, sw, 0f, 0f, 1f))  // transverse: (x, y) -> (sh - y, sw - x)
            8 -> setValues(floatArrayOf(0f, 1f, 0f, -1f, 0f, sw, 0f, 0f, 1f))   // 270 clockwise: (x, y) -> (y, sw - x)
        }
    }
}
