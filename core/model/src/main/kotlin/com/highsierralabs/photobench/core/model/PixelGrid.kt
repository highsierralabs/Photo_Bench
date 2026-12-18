package com.highsierralabs.photobench.core.model

/** ARGB pixels read a line at a time. Not thread-safe. */
interface PixelGrid {
    val width: Int
    val height: Int

    /** Copies length pixels of row y from x0 into out[0 until length]. */
    fun readRow(y: Int, x0: Int, length: Int, out: IntArray)

    /** Copies length pixels of column x from y0 into out[0 until length]. */
    fun readColumn(x: Int, y0: Int, length: Int, out: IntArray)
}

/** Upright pixels, row-major; sourceSize is the full-resolution upright size (reduction factor = width / sourceSize.width). */
class Pixels(override val width: Int, override val height: Int, val argb: IntArray, val sourceSize: IntSize) : PixelGrid {
    init {
        require(width >= 0 && height >= 0 && argb.size == width * height) { "argb must hold width * height pixels" }
    }

    override fun readRow(y: Int, x0: Int, length: Int, out: IntArray) {
        require(y in 0 until height && x0 >= 0 && x0 + length <= width) { "row read out of bounds" }
        System.arraycopy(argb, y * width + x0, out, 0, length)
    }

    override fun readColumn(x: Int, y0: Int, length: Int, out: IntArray) {
        require(x in 0 until width && y0 >= 0 && y0 + length <= height) { "column read out of bounds" }
        var i = y0 * width + x
        for (k in 0 until length) {
            out[k] = argb[i]
            i += width
        }
    }
}
