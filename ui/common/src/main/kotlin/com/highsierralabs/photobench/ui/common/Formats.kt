package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import java.math.BigDecimal
import java.math.RoundingMode

enum class CapSubject { PICTURE, JOIN }

/**
 * Shared wording for sizes (T07 7, T08 6). English, digits grouped with commas and a full stop as the decimal mark whatever
 * the device locale, so screens and tests read the same text. Pure, any thread.
 */
object Formats {

    /** Decimal (1 KB = 1000 bytes), three significant digits: "999 bytes", "1.00 KB", "500 KB", "1.94 MB", "12.3 MB". */
    fun bytes(n: Long): String {
        if (n < 1000) return if (n == 1L) "1 byte" else "$n bytes"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = n / 1000.0
        var u = 0
        while (true) {
            val text = threeSignificant(value)
            if (text.toDouble() < 1000.0 || u == units.lastIndex) return "$text ${units[u]}"
            value /= 1000.0
            u++
        }
    }

    /** "1,941,233 bytes" ("1 byte"). */
    fun bytesExact(n: Long): String = if (n == 1L) "1 byte" else "${grouped(n)} bytes"

    /** "8,160 x 6,120". */
    fun dimensions(width: Int, height: Int): String = "${grouped(width.toLong())} x ${grouped(height.toLong())}"

    fun dimensions(size: IntSize): String = dimensions(size.width, size.height)

    /** Whole from 10 MP up ("50 MP", "12 MP", "300 MP"), one decimal below ("8.2 MP", "0.3 MP"). */
    fun megapixels(width: Int, height: Int): String {
        val mp = width.toLong() * height.toLong() / 1_000_000.0
        val oneDecimal = BigDecimal(mp).setScale(1, RoundingMode.HALF_UP)
        return if (oneDecimal >= BigDecimal.TEN) {
            "${grouped(BigDecimal(mp).setScale(0, RoundingMode.HALF_UP).toLong())} MP"
        } else {
            "${oneDecimal.toPlainString()} MP"
        }
    }

    fun megapixels(size: IntSize): String = megapixels(size.width, size.height)

    /**
     * "This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit." The subject
     * PICTURE says "This picture"; the limit is Limits.PIXEL_CAP.
     */
    fun capNotice(natural: IntSize, output: IntSize, subject: CapSubject = CapSubject.PICTURE): String {
        val what = when (subject) {
            CapSubject.PICTURE -> "picture"
            CapSubject.JOIN -> "join"
        }
        val cap = Limits.PIXEL_CAP
        val capText = if (cap % 1_000_000L == 0L) grouped(cap / 1_000_000L) else BigDecimal(cap / 1_000_000.0).setScale(1, RoundingMode.HALF_UP).toPlainString()
        return "This $what is ${dimensions(natural)} (${megapixels(natural.width, natural.height)}). " +
            "It will be saved at ${dimensions(output)} to stay under the $capText MP limit."
    }

    private fun grouped(n: Long): String {
        val digits = kotlin.math.abs(n).toString()
        val sb = StringBuilder()
        for ((i, ch) in digits.withIndex()) {
            if (i > 0 && (digits.length - i) % 3 == 0) sb.append(',')
            sb.append(ch)
        }
        return if (n < 0) "-$sb" else sb.toString()
    }

    private fun threeSignificant(v: Double): String {
        val scale = when {
            v >= 100.0 -> 0
            v >= 10.0 -> 1
            else -> 2
        }
        val r = BigDecimal(v).setScale(scale, RoundingMode.HALF_UP)
        // Rounding can carry into the next magnitude (99.96 -> 100.0): show it with the scale of that magnitude.
        val again = when {
            r >= BigDecimal(100) -> r.setScale(0, RoundingMode.HALF_UP)
            r >= BigDecimal.TEN -> r.setScale(1, RoundingMode.HALF_UP)
            else -> r
        }
        return again.toPlainString()
    }
}
