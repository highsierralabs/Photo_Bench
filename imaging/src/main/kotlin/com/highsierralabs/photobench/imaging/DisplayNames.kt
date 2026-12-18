package com.highsierralabs.photobench.imaging

/** The stored name of a saved picture (pure): sanitised, the extension from the MIME type, free among the names taken. */
object DisplayNames {
    const val MAX_BASE: Int = 120
    const val DEFAULT_BASE: String = "picture"

    private val KNOWN_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")

    fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/heic", "image/heif" -> "heic"
        else -> "img"
    }

    /** The wish without path separators, control characters or a known picture extension, at most [MAX_BASE] characters. */
    fun base(wish: String): String {
        var s = wish.substringAfterLast('/').substringAfterLast('\\')
        val dot = s.lastIndexOf('.')
        if (dot >= 0 && s.substring(dot + 1).lowercase() in KNOWN_EXTENSIONS) s = s.substring(0, dot)
        s = buildString { for (c in s) if (!c.isISOControl() && c != '/' && c != '\\' && c != '\u0000') append(c) }
        s = s.trim().trimEnd('.')
        if (s.length > MAX_BASE) {
            var cut = MAX_BASE
            if (Character.isHighSurrogate(s[cut - 1])) cut-- // never split a surrogate pair
            s = s.substring(0, cut).trimEnd()
        }
        return s.ifEmpty { DEFAULT_BASE }
    }

    fun sanitise(wish: String, mimeType: String): String = base(wish) + "." + extensionFor(mimeType)

    /** name, then name_2, name_3, ... before the extension, the first not in taken (compared ignoring case). */
    fun firstFree(name: String, taken: Collection<String>): String {
        val lower = taken.mapTo(HashSet()) { it.lowercase() }
        if (name.lowercase() !in lower) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (true) {
            val candidate = "${base}_$n$ext"
            if (candidate.lowercase() !in lower) return candidate
            n++
        }
    }
}
