package com.highsierralabs.photobench.feature.clean

import kotlinx.coroutines.CancellationException

/** Cleans one item, by its index in the flow. */
internal fun interface CleanStep {
    suspend fun clean(index: Int, onProgress: (Float) -> Unit): CleanOutcome
}

/** What the queue tells its owner. Called on the queue's coroutine. */
internal interface CleanQueueListener {
    fun started(index: Int)
    fun progress(index: Int, fraction: Float)
    fun finished(index: Int, outcome: CleanOutcome)

    /** The item was running when the run was stopped; its copy was removed by the saver. */
    fun stopped(index: Int)
}

/**
 * Runs items in input order, one at a time (T09 §5 M3). A failure, or an exception from the step, does not stop the rest;
 * cancelling the coroutine that runs it (Stop) cancels the current item only and starts nothing more; items in [done] (a
 * restored run) are skipped. Pure Kotlin.
 */
internal class CleanQueue(private val step: CleanStep) {
    suspend fun run(indices: List<Int>, done: Set<Int>, listener: CleanQueueListener) {
        for (i in indices) {
            if (i in done) continue
            listener.started(i)
            val outcome = try {
                step.clean(i) { f -> listener.progress(i, f) }
            } catch (e: CancellationException) {
                listener.stopped(i)
                throw e
            } catch (e: Exception) {
                CleanOutcome.Failed("something went wrong while it was cleaned")
            }
            listener.finished(i, outcome)
        }
    }
}
