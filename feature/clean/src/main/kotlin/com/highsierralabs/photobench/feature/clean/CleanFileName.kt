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
        return fitBytes(safe) to (if (hasPictureExt) ext else "")
    }

    /**
     * The saver (imaging's DisplayNames.base) cuts a stored base, `_clean` and a run's ` (n)` included, to 120 characters and
     * 200 UTF-8 bytes from the end. The base is cut first so that base + `_clean` + ` (9999)` fits and `_clean` is never cut
     * (review round 1, finding 3). [MAX_BASE] + 13 characters is under 120.
     */
    private const val SAVER_MAX_BASE_BYTES = 200
    private const val NUMBER_ROOM = " (9999)"
    const val MAX_BASE_BYTES: Int = SAVER_MAX_BASE_BYTES - Limits.CLEAN_SUFFIX.length - NUMBER_ROOM.length

    private fun fitBytes(s: String): String {
        var out = s
        while (out.toByteArray(Charsets.UTF_8).size > MAX_BASE_BYTES) {
            var cut = out.length - 1
            if (cut > 0 && Character.isHighSurrogate(out[cut - 1])) cut--
            out = out.substring(0, cut)
        }
        return out.trim()
    }

    /** True when the name tells nothing: null, nothing usable, or a base of digits only (the Photo Picker's `277.jpg`). */
    fun isBare(displayName: String?): Boolean {
        val base = split(displayName).first
        return base.isEmpty() || base.all { it in '0'..'9' }
    }

    /**
     * [format] is the copy's format: the input's for a lossless clean, JPEG for a HEIC's JPEG copy. [nowMillis] names a
     * picture that came with no real name. Within one run [RunNamer] numbers names that would repeat, as the saver
     * numbers a taken name (`name (1).ext`).
     */
    fun of(displayName: String?, format: PictureFormat, nowMillis: Long): String {
        val (safe, ext) = split(displayName)
        val outExt = if (ext.isNotEmpty() && sameFormat(ext, format)) ext else canonical(format)
        if (!isBare(displayName)) return safe + Limits.CLEAN_SUFFIX + "." + outExt
        val base = "Photo_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date(nowMillis))
        return base + Limits.CLEAN_SUFFIX + "." + outExt
    }

    /**
     * [name], or `base (1).ext`, `base (2).ext`, ... (before the extension), the first not in [taken], compared ignoring
     * case: the rule imaging's saver applies to a name already in Pictures/Photo Bench (DisplayNames.firstFree), so a
     * name numbered here and one numbered by the saver look alike (v1.1 fixes 2.9).
     */
    fun firstFree(name: String, taken: Collection<String>): String {
        val lower = taken.mapTo(HashSet()) { it.lowercase() }
        if (name.lowercase() !in lower) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while ("$base ($n)$ext".lowercase() in lower) n++
        return "$base ($n)$ext"
    }
}

/**
 * Names the copies of one run (C-2): pictures with a real name keep it; pictures with none share the run's time stamp
 * (taken when the run starts, from the injected clock). A name the run already gave is numbered as the saver numbers a
 * taken one (`Photo_<stamp>_clean (1).jpg`, `IMG_1_clean (1).jpg`), so every wished name of a run is unique (v1.1 fixes
 * 2.9). Used on the queue's one worker at a time.
 */
internal class RunNamer(private val now: () -> Long) {
    private var stamp: Long? = null
    private val given = ArrayList<String>()

    /** A new run: a new stamp, no names given yet. */
    fun startRun() {
        stamp = now()
        given.clear()
    }

    fun name(displayName: String?, format: PictureFormat): String {
        val wish = if (!CleanFileName.isBare(displayName)) CleanFileName.of(displayName, format, now())
        else CleanFileName.of(displayName, format, stamp ?: now().also { stamp = it })
        return CleanFileName.firstFree(wish, given).also { given += it }
    }
}
