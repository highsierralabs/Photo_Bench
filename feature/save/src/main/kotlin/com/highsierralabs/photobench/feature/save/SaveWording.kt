package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.ui.common.Formats

/** The panel's own sentences (English, like ui/common's Formats). Pure. */
internal object SaveWording {
    const val TITLE = "Save a copy"
    const val LIMIT = "Limit file size"
    const val OTHER = "Other"
    const val OTHER_RANGE = "Between 10 KB and 100 MB"
    const val PNG_EXACT = "PNG keeps every pixel exactly."
    const val PNG_SLOW = "PNG keeps every pixel exactly. At this size it is slow (about 15 s) and large."
    const val PNG_TARGET = "A PNG keeps every pixel, so its size cannot be squeezed to a limit."
    const val PNG_SMALLER = "Make it smaller and keep PNG"
    const val STOPPED = "Stopped. Find size runs the search again."
    const val NO_SMALLER = "No smaller size fits either."
    const val FIND_SIZE = "Find size"
    const val STOP = "Stop"
    const val SAVE_SCALED = "Save scaled"
    const val TRY_AGAIN = "Try again"
    const val SAVE_PATH = "Pictures/Photo Bench"

    /** Above this the PNG line warns that it is slow and large (plans/T08-save.md §10). */
    const val PNG_SLOW_PIXELS: Long = 20_000_000

    fun pngLine(output: IntSize?): String = if (output != null && output.pixels > PNG_SLOW_PIXELS) PNG_SLOW else PNG_EXACT

    fun quality(q: Int): String = "Quality $q"

    fun pngAsJpeg(target: Long): String = "Save as JPEG under ${TargetInput.label(target)}"

    fun dimensions(size: IntSize): String = "${Formats.dimensions(size)} (${Formats.megapixels(size)})"

    fun estimating(kind: EstimateKind, target: Long, step: Int, of: Int, lastQuality: Int?, lastBytes: Long?, fraction: Float): String {
        val t = TargetInput.label(target)
        return when (kind) {
            EstimateKind.QUALITY -> {
                val head = "Finding the highest quality under $t"
                if (step <= 0) "$head..."
                else if (lastQuality != null && lastBytes != null) "$head: step $step of $of (quality $lastQuality gave ${Formats.bytes(lastBytes)})"
                else "$head: step $step of $of"
            }
            EstimateKind.DOWNSCALE -> {
                val head = "$t cannot be reached at full size. Finding a smaller size that fits"
                if (lastBytes != null) "$head: step $step of $of (the last try gave ${Formats.bytes(lastBytes)})" else "$head: step $step of $of"
            }
            EstimateKind.PNG -> {
                val head = "Making a PNG under $t"
                when {
                    step > 0 && lastBytes != null -> "$head: step $step of $of (the last try gave ${Formats.bytes(lastBytes)})"
                    step > 0 -> "$head: step $step of $of"
                    fraction > 0f -> "$head: trying the full size (${(fraction * 100).toInt()}%)"
                    else -> "$head..."
                }
            }
        }
    }

    /** "It will be 1.94 MB (1,941,233 bytes) at quality 87, 4,000 x 3,000." */
    fun fits(bytes: Long, format: OutputFormat, quality: Int?, size: IntSize): String {
        val how = if (format == OutputFormat.PNG || quality == null) "as PNG" else "at quality $quality"
        return "It will be ${Formats.bytes(bytes)} (${Formats.bytesExact(bytes)}) $how, ${Formats.dimensions(size)}."
    }

    /** "2 MB cannot be reached at 12,000 x 9,000: at the lowest quality (40) it is 3.10 MB." */
    fun unreachable(target: Long, size: IntSize, floorBytes: Long): String =
        "${TargetInput.label(target)} cannot be reached at ${Formats.dimensions(size)}: at the lowest quality (${Limits.QUALITY_FLOOR}) it is ${Formats.bytes(floorBytes)}."

    /**
     * "Scaled to 8,400 x 6,300 it fits at quality 80: 1.97 MB (1,970,001 bytes). A smaller picture at good quality."
     * The last sentence says why the offer is a smaller picture rather than a lower quality (pre-review fix S-3).
     */
    fun offer(size: IntSize, quality: Int?, bytes: Long): String =
        "Scaled to ${Formats.dimensions(size)} it fits at quality ${quality ?: Limits.DOWNSCALE_OFFER_QUALITY}: ${Formats.bytes(bytes)} (${Formats.bytesExact(bytes)}). $OFFER_WHY"

    /** Why the offer scales the picture down (S-3). */
    const val OFFER_WHY = "A smaller picture at good quality."

    fun pngUnreachable(target: Long, smallestBytes: Long): String =
        if (smallestBytes > 0) "No PNG under ${TargetInput.label(target)} could be made, even scaled down: the smallest tried was ${Formats.bytes(smallestBytes)}."
        else "No PNG under ${TargetInput.label(target)} could be made, even scaled down."

    fun saving(step: SaveStep, format: OutputFormat): String = when (step) {
        SaveStep.DECODING -> "Reading the original"
        SaveStep.DRAWING -> "Drawing"
        SaveStep.ENCODING -> if (format == OutputFormat.PNG) "Encoding as PNG" else "Encoding as JPEG"
        SaveStep.STRIPPING -> "Removing metadata"
        SaveStep.WRITING -> "Writing to $SAVE_PATH"
    }

    fun savedName(p: SavedPicture): String = "Saved to $SAVE_PATH as ${p.displayName}"

    /**
     * When the stored name is not the one asked for, or null. "Taken" only when it is the asked name with " (n)" before
     * the suffix, the saver's and MediaStore's numbered form; any other difference is not called a clash (review round
     * 1, 3).
     */
    fun takenName(asked: String?, p: SavedPicture): String? = when {
        asked == null || asked == p.displayName -> null
        isNumbered(asked, p.displayName) -> "$asked was taken, so a number was added."
        else -> nameChanged(asked)
    }

    /** stored is asked with " (n)" before its suffix (DisplayNames.firstFree's form). */
    internal fun isNumbered(asked: String, stored: String): Boolean {
        val dot = asked.lastIndexOf('.')
        val base = if (dot > 0) asked.substring(0, dot) else asked
        val ext = if (dot > 0) asked.substring(dot) else ""
        return Regex(Regex.escape(base) + " \\([0-9]+\\)" + Regex.escape(ext)).matches(stored)
    }

    // The name field (M5, OUT-7).
    const val NAME_LABEL = "File name"
    const val NAME_CONTROL = "A file name cannot hold control characters."
    const val NAME_DOT = "A file name cannot start with a dot."

    /** "A file name cannot hold a colon (:)." */
    fun nameRefusedChar(c: Char): String {
        val what = when (c) {
            '/' -> "a slash"
            '\\' -> "a backslash"
            ':' -> "a colon"
            '*' -> "an asterisk"
            '?' -> "a question mark"
            '"' -> "a quotation mark"
            '<', '>' -> "an angle bracket"
            '|' -> "a vertical bar"
            else -> "the character"
        }
        return "A file name cannot hold $what ($c)."
    }

    fun nameTooLong(n: Int): String = "At most ${SaveName.MAX_CHARS} characters (this is $n)."

    /** The saver drops a trailing dot (review round 1, 3). */
    const val NAME_TRAILING_DOT = "A file name cannot end with a dot."

    /** "Too long for a file name: 210 bytes, at most 200 (...)." The saver cuts a longer base (review round 1, 3). */
    fun nameTooManyBytes(n: Int): String =
        "Too long for a file name: $n bytes, at most ${SaveName.MAX_BYTES} (a letter outside A to Z takes 2 to 4 bytes)."

    /** The stored name differs from the asked one in a way that is not a number added. */
    fun nameChanged(asked: String): String = "$asked could not be stored as typed."

    /** Under an empty field: what it will be saved as. */
    fun nameEmpty(defaultName: String): String = "Left empty, it is saved as $defaultName"

    fun savedFacts(p: SavedPicture): String = p.size?.let { "${Formats.bytes(p.bytes)}, ${Formats.dimensions(it)}" } ?: Formats.bytes(p.bytes)
}
