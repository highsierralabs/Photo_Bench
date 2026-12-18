package com.highsierralabs.photobench.imaging

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * One process-wide lane for every operation that allocates a full-size bitmap (an export, a full decode of a PNG, WebP or
 * HEIF for a preview, a large region), so two never overlap (architecture.md §5: one full-size source and one full-size
 * output at a time). Re-entrant within one coroutine: an export that prepares its source does not wait on itself.
 */
internal object HeavyLane {
    private val mutex = Mutex()

    private class Held : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Held>
    }

    suspend fun <T> run(block: suspend () -> T): T {
        if (coroutineContext[Held] != null) return block()
        return mutex.withLock { withContext(Held()) { block() } }
    }
}
