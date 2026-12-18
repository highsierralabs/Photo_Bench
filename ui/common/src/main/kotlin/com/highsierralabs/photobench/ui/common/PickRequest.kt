package com.highsierralabs.photobench.ui.common

/** What the system picker is asked for. */
internal sealed interface PickRequest {
    data object Single : PickRequest
    data class Multiple(val max: Int) : PickRequest
}

/**
 * 1 -> Single; 2 or more -> Multiple(min(maxItems, systemMax)), never below 2 (PickMultipleVisualMedia refuses fewer);
 * below 1 -> IllegalArgumentException. Pure.
 */
internal fun pickRequestFor(maxItems: Int, systemMax: Int): PickRequest {
    require(maxItems >= 1) { "maxItems must be at least 1, got $maxItems" }
    if (maxItems == 1) return PickRequest.Single
    return PickRequest.Multiple(maxOf(2, minOf(maxItems, systemMax)))
}

/** The first maxItems, in order (a fallback picker may ignore the limit). Generic so it is testable without android.net.Uri. */
internal fun <T> keepFirst(uris: List<T>, maxItems: Int): List<T> = if (uris.size <= maxItems) uris else uris.subList(0, maxItems).toList()
