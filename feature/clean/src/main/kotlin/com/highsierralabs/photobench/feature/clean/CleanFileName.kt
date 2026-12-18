package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PictureFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The wished name of a copy (T09 §5 M1): `<base>_clean.<ext>`. MediaSaver resolves a clash and returns the stored name.
 * Pure, any thread.
 *
 * A picture that arrives with no real name (no display name, nothing usable in it, or a base of digits only: the Photo
 * Picker hides file names and gives a bare number such as `277.jpg`) is named `Photo_<yyyyMMdd>_<HHmmss>_clean.<ext>`
 * from the time given, in local time: the same base as feature/save's `Photo_<yyyyMMdd>_<HHmmss>` (pre-review fix C-2).
 * A real name is kept as it is (OUT-5).
 */
internal object CleanFileName {
    const val MAX_BASE: Int = 100

    /** Extensions that name a picture type: stripped from the base (any other dot stays part of the name). */
    private val PICTURE_EXTENSIONS = setOf("jpg", "jpeg", "jpe", "jfif", "png", "webp", "heic", "heif", "hif", "avif", "gif", "bmp", "tif", "tiff", "dng")

    private fun sameFormat(ext: String, format: PictureFormat): Boolean = when (format) {
        PictureFormat.JPEG -> ext.lowercase() in setOf("jpg", "jpeg", "jpe")
        PictureFormat.PNG -> ext.lowercase() == "png"
        PictureFormat.WEBP -> ext.lowercase() == "webp"
        PictureFormat.HEIF, PictureFormat.OTHER -> false
    }

    private fun canonical(format: PictureFormat): String = when (format) {
        PictureFormat.JPEG -> "jpg"
        PictureFormat.PNG -> "png"
        PictureFormat.WEBP -> "webp"
        PictureFormat.HEIF -> "heic"
        PictureFormat.OTHER -> "bin"
    }

    /** The name split into its safe base (possibly empty) and its picture extension (empty when it has none). */
    private fun split(displayName: String?): Pair<String, String> {
        val given = displayName?.trim().orEmpty()
        val dot = given.lastIndexOf('.')
        val ext = if (dot >= 0) given.substring(dot + 1) else ""
        val hasPictureExt = ext.isNotEmpty() && ext.lowercase() in PICTURE_EXTENSIONS
        val rawBase = if (hasPictureExt) given.substring(0, dot) else given
        val safe = buildString {
            for (ch in rawBase) append(if (ch.isLetterOrDigit() || ch == ' ' || ch in "-_.()") ch else '_')
        }.trim().take(MAX_BASE).trim()
        return safe to (if (hasPictureExt) ext else "")
    }

    /** True when the name tells nothing: null, nothing usable, or a base of digits only (the Photo Picker's `277.jpg`). */
    fun isBare(displayName: String?): Boolean {
        val base = split(displayName).first
        return base.isEmpty() || base.all { it in '0'..'9' }
    }

    /**
     * [format] is the copy's format: the input's for a lossless clean, JPEG for a HEIC's JPEG copy. [nowMillis] names a
     * picture that came with no real name; [ordinal] (1, 2, 3, ...) numbers such pictures within one run: the second is
     * `Photo_<stamp>_clean_2.<ext>`.
     */
    fun of(displayName: String?, format: PictureFormat, nowMillis: Long, ordinal: Int = 1): String {
        val (safe, ext) = split(displayName)
        val outExt = if (ext.isNotEmpty() && sameFormat(ext, format)) ext else canonical(format)
        if (!isBare(displayName)) return safe + Limits.CLEAN_SUFFIX + "." + outExt
        val base = "Photo_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date(nowMillis))
        val n = if (ordinal > 1) "_$ordinal" else ""
        return base + Limits.CLEAN_SUFFIX + n + "." + outExt
    }
}

/**
 * Names the copies of one run (C-2): pictures with a real name keep it; pictures with none share the run's time stamp
 * (taken when the run starts, from the injected clock) and are numbered `_2`, `_3`, ... after the first. Used on the
 * queue's one worker at a time.
 */
internal class RunNamer(private val now: () -> Long) {
    private var stamp: Long? = null
    private var bare = 0

    /** A new run: a new stamp, numbering from 1 again. */
    fun startRun() {
        stamp = now()
        bare = 0
    }

    fun name(displayName: String?, format: PictureFormat): String {
        if (!CleanFileName.isBare(displayName)) return CleanFileName.of(displayName, format, now())
        val t = stamp ?: now().also { stamp = it }
        bare++
        return CleanFileName.of(displayName, format, t, bare)
    }
}
