package com.highsierralabs.photobench.feature.save

/** What the name field holds and what it means (plans/T08-save.md M5, OUT-7). Pure. */
internal sealed interface NameCheck {
    /** The trimmed text is the name. */
    data class Ok(val base: String) : NameCheck

    /** Nothing typed (after trimming): the default name is used. */
    data object Empty : NameCheck

    /** Not a name a file can have: [message] goes under the field and Save is disabled. */
    data class Refused(val message: String) : NameCheck
}

/**
 * The name field's text. [touched] is false until the user edits it; until then [text] follows [defaultBase] (a new
 * document gives a new default). The suffix is not part of the text: it follows the format choice.
 */
internal data class NameField(val text: String, val defaultBase: String, val touched: Boolean = false) {
    val check: NameCheck get() = SaveName.check(text)

    /** The base the save will ask for, or null when the text is refused. */
    val base: String?
        get() = when (val c = check) {
            is NameCheck.Ok -> c.base
            NameCheck.Empty -> defaultBase
            is NameCheck.Refused -> null
        }

    val refused: Boolean get() = check is NameCheck.Refused

    /** A new default (a new document): the untouched text follows it; an edited one stays. */
    fun withDefault(d: String): NameField = if (touched) copy(defaultBase = d) else NameField(d, d, false)

    /** The user's edit. */
    fun edited(t: String): NameField = if (t == text) this else copy(text = t, touched = true)

    companion object {
        fun of(defaultBase: String): NameField = NameField(defaultBase, defaultBase, false)
    }
}

/** The rules of the name field (architecture.md §11.1 "Rename"). */
internal object SaveName {
    /** The most characters a typed name may have, after trimming. */
    const val MAX_CHARS: Int = 120

    /**
     * The most UTF-8 bytes a typed name may have: imaging's saver cuts a longer base (`DisplayNames.MAX_BASE_BYTES`, the
     * cap on the base before " (n)" is added, which leaves room for the number and suffix under MediaStore's 255).
     */
    const val MAX_BYTES: Int = 200

    /** Characters a file name cannot hold (on the shared storage, and on any computer the file is copied to). */
    const val REFUSED: String = "/\\:*?\"<>|"

    fun check(text: String): NameCheck {
        val t = text.trim()
        if (t.isEmpty()) return NameCheck.Empty
        val bad = t.firstOrNull { it in REFUSED }
        if (bad != null) return NameCheck.Refused(SaveWording.nameRefusedChar(bad))
        if (t.any { Character.isISOControl(it) }) return NameCheck.Refused(SaveWording.NAME_CONTROL)
        if (t.startsWith('.')) return NameCheck.Refused(SaveWording.NAME_DOT)
        // The saver drops trailing dots and cuts a base over MAX_BYTES (review round 1, 3): refused, never rewritten.
        if (t.endsWith('.')) return NameCheck.Refused(SaveWording.NAME_TRAILING_DOT)
        if (t.length > MAX_CHARS) return NameCheck.Refused(SaveWording.nameTooLong(t.length))
        val bytes = t.toByteArray(Charsets.UTF_8).size
        if (bytes > MAX_BYTES) return NameCheck.Refused(SaveWording.nameTooManyBytes(bytes))
        return NameCheck.Ok(t)
    }
}
