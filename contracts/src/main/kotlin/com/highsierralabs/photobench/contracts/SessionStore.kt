package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SessionState

/** [a-z0-9-]+, also the folder name. */
@JvmInline
value class SessionId(val value: String) {
    init {
        require(value.isNotEmpty() && value.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) { "a session id is [a-z0-9-]+" }
    }
}

/**
 * Sessions live in noBackupFilesDir/sessions/<id>/ (the orchestrator's decision: the system may clear the cache, which would
 * break PL-4). Every suspend function is main-safe.
 */
interface SessionStore {
    /** What SourceRef.File.key is relative to. */
    val root: java.io.File

    /** The folder exists afterwards. */
    suspend fun create(): SessionId

    /** Any thread; no I/O. */
    fun folder(id: SessionId): java.io.File

    /** Atomic; T10 is the one writer. */
    suspend fun write(id: SessionId, state: SessionState)

    /** Null when missing or unreadable (the reason logged, never the content). */
    suspend fun read(id: SessionId): SessionState?

    suspend fun latest(): SessionId?

    /** The state and every copied original. */
    suspend fun delete(id: SessionId)

    /** And the export cache; returns how many sessions went. */
    suspend fun deleteOlderThan(maxAgeDays: Int = Limits.SESSION_MAX_AGE_DAYS): Int
}
