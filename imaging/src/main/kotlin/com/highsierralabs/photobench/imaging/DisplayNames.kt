package com.highsierralabs.photobench.imaging

/**
 * The stored name of a saved picture (pure): sanitised, the extension from the MIME type, free among the names taken.
 *
 * The sanitising mirrors what MediaStore was seen to do to a display name on API 36 (T04 M10, Surprises) and what
 * Android 10's FileUtils.buildValidFatFilename and MediaProvider.sanitizeDisplayName do (read from the platform source):
 * the characters " * : < > ? | become '_', and a leading dot gets a '_' in front. So the name this module asks for is the
 * name MediaStore stores, and the numbering below sees the same names MediaStore does. Path separators cut the wish to
 * its last segment; control characters are dropped.
 */
object DisplayNames {
    const val MAX_BASE: Int = 120
    /** The base's UTF-8 length cap: MediaStore cuts a name over 255 bytes in the middle; 200 leaves room for " (NN).webp". */
    const val MAX_BASE_BYTES: Int = 200
    const val DEFAULT_BASE: String = "picture"

    private val KNOWN_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")
    private const val REWRITTEN = "\"*:<>?|"
    private val PENDING_PREFIX = Regex("^\\.pending-\\d+-")

    fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/heic", "image/heif" -> "heic"
        else -> "img"
    }

    /**
     * The wish without path separators, control characters or a known picture extension, with MediaStore's rewrites
     * applied (" * : < > ? | to '_', a leading dot prefixed by '_'), at most [MAX_BASE] characters and [MAX_BASE_BYTES]
     * UTF-8 bytes.
     */
    fun base(wish: String): String {
        var s = wish.substringAfterLast('/').substringAfterLast('\\')
        val dot = s.lastIndexOf('.')
        if (dot >= 0 && s.substring(dot + 1).lowercase() in KNOWN_EXTENSIONS) s = s.substring(0, dot)
        s = buildString {
            for (c in s) when {
                c.isISOControl() || c == '/' || c == '\\' -> {}
                c in REWRITTEN -> append('_')
                else -> append(c)
            }
        }
        s = s.trim().trimEnd('.')
        if (s.length > MAX_BASE) s = cutAt(s, MAX_BASE)
        while (s.toByteArray(Charsets.UTF_8).size > MAX_BASE_BYTES) s = cutAt(s, s.length - 1)
        if (s.startsWith('.')) s = "_$s"
        return s.ifEmpty { DEFAULT_BASE }
    }

    /** s cut to at most n characters, never splitting a surrogate pair, trailing spaces and dots dropped. */
    private fun cutAt(s: String, n: Int): String {
        var cut = n
        if (cut in 1 until s.length && Character.isHighSurrogate(s[cut - 1])) cut--
        return s.substring(0, cut).trimEnd().trimEnd('.')
    }

    fun sanitise(wish: String, mimeType: String): String = base(wish) + "." + extensionFor(mimeType)

    /**
     * name, then "name (1)", "name (2)", ... before the extension (MediaStore's own form, so a name numbered here and one
     * numbered by MediaStore look alike), the first not in taken (compared ignoring case, as MediaStore does).
     */
    fun firstFree(name: String, taken: Collection<String>): String {
        val lower = taken.mapTo(HashSet()) { it.lowercase() }
        if (name.lowercase() !in lower) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (true) {
            val candidate = "$base ($n)$ext"
            if (candidate.lowercase() !in lower) return candidate
            n++
        }
    }

    /**
     * The file name in a row's DATA path, with the ".pending-<expiry>-" prefix API 30 and up give a pending row's file
     * removed; null when there is no path.
     */
    fun fileNameOf(dataPath: String?): String? =
        dataPath?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }?.replace(PENDING_PREFIX, "")
}
