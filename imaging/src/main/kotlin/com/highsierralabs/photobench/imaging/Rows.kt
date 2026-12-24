package com.highsierralabs.photobench.imaging

import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Splits work on a grid's rows over a few threads (v1.6, M13): an area over a whole picture is worked out again on every
 * frame of its drag, on the main thread, which then waits for the slowest part and no longer. Small grids stay on the caller.
 */
internal object Rows {
    private const val SMALL = 12_000
    private val parts = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
    private val pool = ThreadPoolExecutor(3, 3, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
        Thread(r, "pb-tiles").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    /** [block] over 0 until [rows] in ranges that do not overlap; returns when all are done. [cells]: the size of the work. */
    fun run(rows: Int, cells: Int, block: (from: Int, to: Int) -> Unit) {
        if (cells < SMALL || parts == 1 || rows < parts) return block(0, rows)
        val others = ArrayList<Future<*>>(parts - 1)
        for (k in 1 until parts) others += pool.submit { block(rows * k / parts, rows * (k + 1) / parts) }
        var failure: Throwable? = null
        try {
            block(0, rows / parts)
        } catch (t: Throwable) {
            failure = t
        }
        for (f in others) {
            try {
                f.get()
            } catch (e: ExecutionException) {
                failure = failure ?: e.cause ?: e
            }
        }
        failure?.let { throw it }
    }
}
