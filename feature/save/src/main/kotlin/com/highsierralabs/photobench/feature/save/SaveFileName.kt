package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.OutputFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

/** The longest base kept from the source's name, in characters. */
internal const val MAX_BASE_CHARS: Int = 100

/**
 * The name a saved file is asked for (plans/T08-save.md M3). Pure.
 *
 * - A single picture with a display name: `<base>_edited.<ext>`, where `<base>` is the name without its extension, every
 *   character other than a letter, a digit, a space, `-`, `_`, `.`, `(` or `)` replaced by `_`, cut to 100 characters.
 * - A join: `Join_yyyyMMdd_HHmmss.<ext>`.
 * - No display name (or nothing left of it): `Photo_yyyyMMdd_HHmmss_edited.<ext>`.
 *
 * Collisions are the MediaSaver's to resolve: it never overwrites and returns the name it stored.
 */
fun saveFileName(sourceDisplayName: String?, isJoin: Boolean, format: OutputFormat, now: LocalDateTime): String {
    val ext = format.extension
    if (isJoin) return "Join_${STAMP.format(now)}.$ext"
    val base = sourceDisplayName?.let { baseOf(it) }
    if (base.isNullOrBlank()) return "Photo_${STAMP.format(now)}_edited.$ext"
    return "${base}_edited.$ext"
}

/** The name without its last extension, made safe and cut to [MAX_BASE_CHARS]; null when nothing usable is left. */
internal fun baseOf(displayName: String): String? {
    val name = displayName.substringAfterLast('/').trim()
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else if (dot == 0) "" else name
    val safe = buildString {
        for (ch in stem) append(if (ch.isLetterOrDigit() || ch == ' ' || ch in "-_.()") ch else '_')
    }
    val cut = if (safe.length > MAX_BASE_CHARS) safe.substring(0, MAX_BASE_CHARS) else safe
    val trimmed = cut.trim()
    return trimmed.ifEmpty { null }
}
