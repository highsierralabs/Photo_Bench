package com.highsierralabs.photobench.feature.gallery

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs [block] on [dispatcher] and hands its result back to the caller from the main thread.
 *
 * A composition's own coroutines (LaunchedEffect, produceState) must never be resumed from a worker thread. In the app the
 * composition's dispatcher posts every resumption to the main thread, but under compose-ui-test the composition's
 * interceptors (`FrameDeferringContinuationInterceptor`, `ApplyingContinuationInterceptor`) send the snapshot apply
 * notifications on the thread that resumes them, and the Recomposer then ran `recordComposerModifications` on our thumbnail
 * worker while the main thread applied changes: "calling recordModificationsOf and applyChanges concurrently is not
 * supported", "Detected multithreaded access to SnapshotStateObserver", and the gate's ComposePausableCompositionException
 * (T14 plan, §8.2). The inner withContext finishes on the worker; the outer one brings the result back on the main thread,
 * so the caller is always resumed from there. In the app this costs one more main-thread hop.
 */
internal suspend fun <T> onWorker(dispatcher: CoroutineDispatcher, block: suspend CoroutineScope.() -> T): T =
    withContext(Dispatchers.Main) { withContext(dispatcher, block) }
