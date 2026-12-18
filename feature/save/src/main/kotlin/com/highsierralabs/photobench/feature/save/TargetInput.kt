package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.core.model.Limits
import java.math.BigDecimal
import java.math.RoundingMode

/** The unit of a typed target. Decimal: 1 KB = 1,000 bytes, 1 MB = 1,000,000 bytes (plans/T08-save.md §2). */
internal enum class SizeUnit(val bytes: Long, val label: String) { KB(1_000, "KB"), MB(1_000_000, "MB") }

/** Typed and preset targets (OUT-3). Pure. */
internal object TargetInput {
    const val MIN_BYTES: Long = 10_000
    const val MAX_BYTES: Long = 100_000_000

    val presets: List<Long> get() = Limits.TARGET_PRESETS_BYTES

    /** The preset shown first when nothing was remembered. */
    const val DEFAULT_BYTES: Long = 2_000_000

    /** Digits and at most one decimal point, nothing else (what the field lets through). */
    fun isAllowedText(text: String): Boolean = text.all { it.isDigit() || it == '.' } && text.count { it == '.' } <= 1

    /**
     * Bytes for a typed value, rounded down (so "never larger than the target" holds for the number the user typed), or null
     * when the text is not a number or the result is outside 10 KB to 100 MB.
     */
    fun parse(text: String, unit: SizeUnit): Long? {
        val t = text.trim()
        if (t.isEmpty() || !isAllowedText(t) || t == ".") return null
        val v = runCatching { BigDecimal(t) }.getOrNull() ?: return null
        val bytes = v.multiply(BigDecimal(unit.bytes)).setScale(0, RoundingMode.FLOOR)
        if (bytes < BigDecimal(MIN_BYTES) || bytes > BigDecimal(MAX_BYTES)) return null
        return bytes.toLong()
    }

    /** The text and unit that show a remembered byte count in the field: whole KB below 1 MB, else MB. */
    fun textFor(bytes: Long): Pair<String, SizeUnit> =
        if (bytes < SizeUnit.MB.bytes) {
            BigDecimal(bytes).divide(BigDecimal(SizeUnit.KB.bytes)).stripTrailingZeros().toPlainString() to SizeUnit.KB
        } else {
            BigDecimal(bytes).divide(BigDecimal(SizeUnit.MB.bytes)).stripTrailingZeros().toPlainString() to SizeUnit.MB
        }

    /** "500 KB", "2 MB": the chip label and the target as said in sentences. */
    fun label(bytes: Long): String {
        val (text, unit) = textFor(bytes)
        return "$text ${unit.label}"
    }
}
