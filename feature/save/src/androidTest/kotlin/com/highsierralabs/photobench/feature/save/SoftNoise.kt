package com.highsierralabs.photobench.feature.save

import android.graphics.Bitmap
import kotlin.random.Random

/**
 * A picture whose JPEG size spans a wide range with quality: a smooth diagonal gradient with seeded noise of +-amplitude on
 * each channel. testing's TestPictures.noise (full-range noise) is 1.96 MB at quality 42 at 6 MP (observed), so 500 KB and
 * 1 MB cannot be reached on it at full size; quantisation removes this low-amplitude noise at low qualities.
 */
object SoftNoise {
    fun make(width: Int, height: Int, amplitude: Int = 28, seed: Long = 7): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val rnd = Random(seed)
        val row = IntArray(width)
        val span = (width + height).toDouble()
        for (y in 0 until height) {
            for (x in 0 until width) {
                val base = 60 + (130 * (x + y) / span).toInt()
                fun ch(off: Int) = (base + off + rnd.nextInt(-amplitude, amplitude + 1)).coerceIn(0, 255)
                row[x] = (0xFF shl 24) or (ch(10) shl 16) or (ch(0) shl 8) or ch(-10)
            }
            b.setPixels(row, 0, width, 0, y, width, 1)
        }
        return b
    }
}
