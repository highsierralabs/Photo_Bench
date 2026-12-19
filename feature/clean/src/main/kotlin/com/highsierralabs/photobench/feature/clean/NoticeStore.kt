package com.highsierralabs.photobench.feature.clean

import android.content.Context
import android.content.SharedPreferences

/**
 * The notes at the top of the Remove metadata page that the user has dismissed (v1.3.2, the operator's request of
 * 2026-12-19): once dismissed, a note is not shown again, in this flow or any later one. One key a note: the Ultra HDR
 * note, and the file-name note in all three of its wordings.
 */
internal enum class CleanNotice(val key: String) { ULTRA_HDR("hdr"), FILE_NAME("name") }

internal interface NoticeStore {
    fun dismissed(): Set<CleanNotice>
    fun dismiss(notice: CleanNotice)

    /** Remembers for the life of the object only: the default for tests that do not care. */
    class InMemory(initial: Set<CleanNotice> = emptySet()) : NoticeStore {
        private val set = initial.toMutableSet()
        override fun dismissed(): Set<CleanNotice> = set.toSet()
        override fun dismiss(notice: CleanNotice) { set += notice }
    }
}

/**
 * The store over SharedPreferences, file `clean_notices`, private mode. The app's backup is off (D-22), so it never leaves
 * the device; clearing the app's storage brings the notes back.
 */
internal class PrefsNoticeStore(private val prefs: SharedPreferences) : NoticeStore {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    override fun dismissed(): Set<CleanNotice> = CleanNotice.entries.filter { prefs.getBoolean(it.key, false) }.toSet()

    override fun dismiss(notice: CleanNotice) {
        prefs.edit().putBoolean(notice.key, true).apply()
    }

    companion object {
        const val FILE: String = "clean_notices"
    }
}
