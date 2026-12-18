package com.highsierralabs.photobench.feature.clean

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CleanQueueTest {
    private fun copy(i: Int) = CopyRecord("u$i", "n$i", "image/jpeg", 10, 9, emptySet(), null, false)

    private class Log : CleanQueueListener {
        val events = ArrayList<String>()
        override fun started(index: Int) { events += "start $index" }
        override fun progress(index: Int, fraction: Float) {}
        override fun finished(index: Int, outcome: CleanOutcome) {
            events += "end $index " + if (outcome is CleanOutcome.Saved) "saved" else "failed"
        }
        override fun stopped(index: Int) { events += "stopped $index" }
    }

    @Test
    fun orderKept() = runTest {
        val log = Log()
        CleanQueue { i, _ -> CleanOutcome.Saved(copy(i)) }.run(listOf(0, 2, 1), emptySet(), log)
        assertEquals(listOf("start 0", "end 0 saved", "start 2", "end 2 saved", "start 1", "end 1 saved"), log.events)
    }

    @Test
    fun failureInTheMiddleAndTheRestDone() = runTest {
        val log = Log()
        CleanQueue { i, _ ->
            when (i) {
                1 -> CleanOutcome.Failed("the file ends early")
                2 -> throw IllegalStateException("boom")
                else -> CleanOutcome.Saved(copy(i))
            }
        }.run(listOf(0, 1, 2, 3), emptySet(), log)
        assertEquals(
            listOf("start 0", "end 0 saved", "start 1", "end 1 failed", "start 2", "end 2 failed", "start 3", "end 3 saved"),
            log.events,
        )
    }

    @Test
    fun stopKeepsFinishedAndRemovesTheCurrent() = runTest {
        val log = Log()
        val inSecond = CompletableDeferred<Unit>()
        val removed = ArrayList<Int>()
        val job = launch {
            CleanQueue { i, _ ->
                if (i == 0) return@CleanQueue CleanOutcome.Saved(copy(i))
                inSecond.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    removed += i // what MediaSaver does with the pending row on cancellation
                }
            }.run(listOf(0, 1, 2), emptySet(), log)
        }
        inSecond.await()
        job.cancel()
        job.join()
        assertEquals(listOf("start 0", "end 0 saved", "start 1", "stopped 1"), log.events)
        assertEquals(listOf(1), removed)
    }

    @Test
    fun restoredQueueDoesNotRedoFinished() = runTest {
        val log = Log()
        val ran = ArrayList<Int>()
        CleanQueue { i, _ -> ran += i; CleanOutcome.Saved(copy(i)) }.run(listOf(0, 1, 2), setOf(0, 2), log)
        assertEquals(listOf(1), ran)
    }

    @Test
    fun savedStateRecordsRoundTrip() {
        val c = CopyRecord("content://media/external/images/media/7", "a b (1)_clean.jpg", "image/jpeg", 1000, 900,
            setOf(com.highsierralabs.photobench.core.model.MetaKind.LOCATION, com.highsierralabs.photobench.core.model.MetaKind.XMP), 6, false)
        assertEquals(3 to c, CleanViewModel.decodeCopy(CleanViewModel.encodeCopy(3, c)))
        val h = c.copy(orientationKept = null, jpegCopy = true, removed = emptySet())
        assertEquals(0 to h, CleanViewModel.decodeCopy(CleanViewModel.encodeCopy(0, h)))
        assertEquals(2 to "the file ends early", CleanViewModel.decodeFailure("2\nthe file ends early"))
    }
}
