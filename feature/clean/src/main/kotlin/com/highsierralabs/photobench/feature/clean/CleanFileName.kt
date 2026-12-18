package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.PictureFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The wished name of a copy (T09 §5 M1): `<base>_clean.<ext>`. MediaSaver resolves a clash and returns the stored name.
 * Pure, any thread.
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

    /**
     * [format] is the copy's format: the input's for a lossless clean, JPEG for a HEIC's JPEG copy. [nowMillis] names a
     * picture that came with no display name.
     */
    fun of(displayName: String?, format: PictureFormat, nowMillis: Long): String {
        val given = displayName?.trim().orEmpty()
        val dot = given.lastIndexOf('.')
        val ext = if (dot >= 0) given.substring(dot + 1) else ""
        val hasPictureExt = ext.isNotEmpty() && ext.lowercase() in PICTURE_EXTENSIONS
        val rawBase = if (hasPictureExt) given.substring(0, dot) else given
        val safe = buildString {
            for (ch in rawBase) append(if (ch.isLetterOrDigit() || ch == ' ' || ch in "-_.()") ch else '_')
        }.trim().take(MAX_BASE).trim()
        val base = safe.ifEmpty { "Photo_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date(nowMillis)) }
        val outExt = if (hasPictureExt && sameFormat(ext, format)) ext else canonical(format)
        return base + Limits.CLEAN_SUFFIX + "." + outExt
    }
}
