package com.highsierralabs.photobench.core.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A size in whole pixels. Both sides are zero or more. */
data class IntSize(val width: Int, val height: Int) {
    init {
        require(width >= 0 && height >= 0) { "IntSize needs sides >= 0, got ${width}x$height" }
    }

    /** width times height, without overflow. */
    val pixels: Long get() = width.toLong() * height.toLong()
    val isEmpty: Boolean get() = width == 0 || height == 0
    val longSide: Int get() = max(width, height)

    fun swapped(): IntSize = IntSize(height, width)

    override fun toString(): String = "${width}x$height"
}

/** A rectangle of whole pixels, half-open: [left, right) x [top, bottom). */
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = right <= left || bottom <= top

    fun toRectD(): RectD = RectD(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())

    companion object {
        fun of(size: IntSize): IntRect = IntRect(0, 0, size.width, size.height)
    }
}

/** A point or a vector in y-down pixel space. */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2): Vec2 = Vec2(x + o.x, y + o.y)
    operator fun minus(o: Vec2): Vec2 = Vec2(x - o.x, y - o.y)
    operator fun times(k: Double): Vec2 = Vec2(x * k, y * k)
    val length: Double get() = sqrt(x * x + y * y)

    companion object {
        val ZERO: Vec2 = Vec2(0.0, 0.0)
    }
}

/** Half-open [left, right) x [top, bottom). */
data class RectD(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val centerX: Double get() = (left + right) / 2.0
    val centerY: Double get() = (top + bottom) / 2.0
    val isEmpty: Boolean get() = !(right > left) || !(bottom > top)

    fun contains(x: Double, y: Double): Boolean = x >= left && x < right && y >= top && y < bottom

    /** The overlap, or null when the two do not overlap in an area. */
    fun intersect(o: RectD): RectD? {
        val l = max(left, o.left)
        val t = max(top, o.top)
        val r = min(right, o.right)
        val b = min(bottom, o.bottom)
        return if (r > l && b > t) RectD(l, t, r, b) else null
    }

    fun translate(dx: Double, dy: Double): RectD = RectD(left + dx, top + dy, right + dx, bottom + dy)

    companion object {
        fun of(size: IntSize): RectD = RectD(0.0, 0.0, size.width.toDouble(), size.height.toDouble())
    }
}

/** Colours as ARGB Int (0xAARRGGBB, sRGB, not premultiplied). */
object Argb {
    fun of(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun alpha(c: Int): Int = (c ushr 24) and 0xFF
    fun red(c: Int): Int = (c ushr 16) and 0xFF
    fun green(c: Int): Int = (c ushr 8) and 0xFF
    fun blue(c: Int): Int = c and 0xFF

    const val WHITE: Int = -1
    const val BLACK: Int = -16777216
}
