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
 * - No display name, nothing left of it, or a base of digits only (the Photo Picker hides file names and gives a bare
 *   number such as `281.jpg`): `Photo_yyyyMMdd_HHmmss_edited.<ext>`, the time of saving in local time ([now]).
 *   The same base form as feature/clean's names for such pictures.
 *
 * Collisions are the MediaSaver's to resolve: it never overwrites and returns the name it stored.
 */
fun saveFileName(sourceDisplayName: String?, isJoin: Boolean, format: OutputFormat, now: LocalDateTime): String =
    "${saveBaseName(sourceDisplayName, isJoin, now)}.${format.extension}"

/**
 * [saveFileName] without its suffix: the default the name field is prefilled with (M5, OUT-7). It always passes
 * [SaveName]'s rules (no refused character, no leading dot, at most 107 characters).
 */
internal fun saveBaseName(sourceDisplayName: String?, isJoin: Boolean, now: LocalDateTime): String {
    if (isJoin) return "Join_${STAMP.format(now)}"
    val base = sourceDisplayName?.let { baseOf(it) }
    if (base.isNullOrBlank() || base.all { it in '0'..'9' }) return "Photo_${STAMP.format(now)}_edited"
    return "$base$EDITED"
}

private const val EDITED = "_edited"

/** The name without its last extension, made safe and cut to [MAX_BASE_CHARS]; null when nothing usable is left. */
internal fun baseOf(displayName: String): String? {
    val name = displayName.substringAfterLast('/').trim()
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else if (dot == 0) "" else name
    val safe = buildString {
        for (ch in stem) append(if (ch.isLetterOrDigit() || ch == ' ' || ch in "-_.()") ch else '_')
    }
    var cut = if (safe.length > MAX_BASE_CHARS) safe.substring(0, MAX_BASE_CHARS) else safe
    // With "_edited" within the name field's byte cap, which is the saver's (review round 1, 3). `safe` holds no
    // surrogate (a surrogate is not a letter or digit), so dropping the last char never splits one.
    while (cut.toByteArray(Charsets.UTF_8).size > SaveName.MAX_BYTES - EDITED.length) cut = cut.dropLast(1)
    // A leading dot would hide the file and is refused in the name field (M5): never part of a default.
    val trimmed = cut.trim().trimStart('.').trim()
    return trimmed.ifEmpty { null }
}
