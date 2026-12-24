package com.highsierralabs.photobench.imaging

/**
 * A small in-memory store (v1.6, M13), safe from any thread: at most [maxCount] values or [maxBytes], the longest unused
 * dropped first. [trim] never drops the keys it is given, so a document with more areas than the store holds is not worked out
 * again on every frame; the store then holds that document's tiles and no others.
 */
internal class CoverStore<K : Any, V : Any>(private val maxCount: Int, private val maxBytes: Long, private val bytesOf: (V) -> Long) {
    private val map = LinkedHashMap<K, V>(16, 0.75f, true) // in order of last use
    private var bytes = 0L

    @Synchronized fun get(key: K): V? = map[key]

    @Synchronized fun put(key: K, value: V) {
        map.put(key, value)?.let { bytes -= bytesOf(it) }
        bytes += bytesOf(value)
    }

    /** Down to the limits, [keep] aside. Call it after the values of one piece of work are all in. */
    @Synchronized fun trim(keep: Set<K>) {
        if (map.size <= maxCount && bytes <= maxBytes) return
        val it = map.entries.iterator()
        while (it.hasNext() && (map.size > maxCount || bytes > maxBytes)) {
            val e = it.next()
            if (e.key in keep) continue
            bytes -= bytesOf(e.value)
            it.remove()
        }
    }

    @Synchronized fun removeIf(test: (K) -> Boolean) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (test(e.key)) {
                bytes -= bytesOf(e.value)
                it.remove()
            }
        }
    }

    @get:Synchronized val size: Int get() = map.size
    @get:Synchronized val heldBytes: Long get() = bytes
}
