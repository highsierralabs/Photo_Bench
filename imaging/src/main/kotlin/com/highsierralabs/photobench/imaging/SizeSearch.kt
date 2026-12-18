package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.Limits
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One measured encode: its size after stripping and whatever holds it (a file in the export cache). */
class Measured<E>(val bytes: Long, val encode: E)

/**
 * The highest JPEG quality whose stripped encode fits a byte target (OUT-3, D-06), pure over [measure].
 *
 * Integers from [floor] to [max]; first probe [max] (fits: done, one encode), then midpoints between the highest quality
 * measured to fit (or floor - 1) and the lowest measured not to fit: at most 7 encodes for 40..100. The result is the fitting
 * encode with the highest quality measured, never re-encoded, so it never exceeds the target even if size were not monotonic
 * in quality. Every other encode is [discard]ed as soon as it is beaten or does not fit; a cancellation discards the held one.
 */
object SizeSearch {
    sealed interface Result<E> {
        data class Fit<E>(val quality: Int, val measured: Measured<E>, val encodes: Int) : Result<E>

        /** [floorBytes]: the stripped size at the floor. [measuredAt] holds every quality measured and its size. */
        data class Unreachable<E>(val floorBytes: Long, val encodes: Int, val measuredAt: Map<Int, Long>) : Result<E>
    }

    suspend fun <E> run(
        target: Long,
        measure: suspend (quality: Int) -> Measured<E>,
        discard: (E) -> Unit,
        onStep: (step: Int, of: Int, quality: Int, bytes: Long) -> Unit = { _, _, _, _ -> },
        floor: Int = Limits.QUALITY_FLOOR,
        max: Int = Limits.QUALITY_MAX,
    ): Result<E> {
        require(floor in 1..max) { "floor must be in 1..max" }
        val of = maxEncodes(floor, max)
        var best: Measured<E>? = null
        var bestQ = -1
        val sizes = LinkedHashMap<Int, Long>()
        var step = 0
        try {
            var lo = floor - 1 // highest quality known to fit, or floor - 1
            var hi = max + 1 // lowest quality known not to fit, or max + 1
            var q = max
            while (true) {
                val m = measure(q)
                step++
                sizes[q] = m.bytes
                onStep(step, of, q, m.bytes)
                if (m.bytes <= target) {
                    if (q > bestQ) {
                        best?.let { discard(it.encode) }
                        best = m
                        bestQ = q
                    } else {
                        discard(m.encode)
                    }
                    lo = q
                } else {
                    discard(m.encode)
                    hi = q
                }
                if (hi - lo <= 1) break
                q = (lo + hi) / 2
                if (q < floor) q = floor
            }
        } catch (e: Throwable) {
            best?.let { discard(it.encode) }
            throw e
        }
        val b = best
        return if (b != null) Result.Fit(bestQ, b, step) else Result.Unreachable(sizes[floor] ?: -1L, step, sizes)
    }

    /** 1 + ceil(log2(max - floor + 1)): 7 for 40..100. */
    fun maxEncodes(floor: Int, max: Int): Int {
        var n = 1
        var gap = max - floor + 1 // values below max still to separate, plus the virtual floor - 1
        while (gap > 1) { gap = (gap + 1) / 2; n++ }
        return n
    }
}

/**
 * The largest downscale whose encode fits a byte target (OUT-3's offer, PngTarget), pure over [measure] of a long side.
 *
 * First guess fullLong * sqrt(target / bytesAtFull) * 0.95; then a guess from the last size, clamped into the bracket
 * (largest long side known to fit, smallest known not to), else the midpoint; stops when the bracket is under
 * max(16 px, 1% of the full long side) or after [maxRenders]. The largest fitting encode is kept; null when none fits,
 * also when not even [MIN_LONG_SIDE] px fits.
 */
object ScaleSearch {
    const val MIN_LONG_SIDE: Int = 16

    class Fit<E>(val longSide: Int, val measured: Measured<E>, val renders: Int)

    fun firstGuess(fullLong: Int, target: Long, bytesAtFull: Long): Int {
        val k = sqrt(target.toDouble() / max(1L, bytesAtFull).toDouble()) * 0.95
        return (fullLong * k).toInt().coerceIn(MIN_LONG_SIDE, max(MIN_LONG_SIDE, fullLong - 1))
    }

    fun bracketDone(fit: Int, noFit: Int, fullLong: Int): Boolean = noFit - fit < max(MIN_LONG_SIDE, (fullLong * 0.01).roundToInt())

    suspend fun <E> run(
        fullLong: Int,
        target: Long,
        bytesAtFull: Long,
        measure: suspend (longSide: Int) -> Measured<E>,
        discard: (E) -> Unit,
        maxRenders: Int = 6,
        onStep: (step: Int, of: Int, longSide: Int, bytes: Long) -> Unit = { _, _, _, _ -> },
    ): Fit<E>? {
        if (fullLong <= MIN_LONG_SIDE) return null
        var best: Measured<E>? = null
        var fitL = 0 // largest known to fit
        var noFitL = fullLong // smallest known not to fit (the full size is assumed not to)
        var renders = 0
        var l = firstGuess(fullLong, target, bytesAtFull)
        try {
            while (renders < maxRenders) {
                val m = measure(l)
                renders++
                onStep(renders, maxRenders, l, m.bytes)
                if (m.bytes <= target) {
                    best?.let { discard(it.encode) }
                    best = m
                    fitL = l
                } else {
                    discard(m.encode)
                    noFitL = l
                    if (l <= MIN_LONG_SIDE) break
                }
                if (fitL > 0 && bracketDone(fitL, noFitL, fullLong)) break
                // A guess from the size just measured, kept strictly inside the bracket.
                val guess = (l * sqrt(target.toDouble() / max(1L, m.bytes).toDouble()) * (if (m.bytes <= target) 0.99 else 0.95)).toInt()
                val lowEnd = max(MIN_LONG_SIDE, fitL + 1)
                val highEnd = noFitL - 1
                if (highEnd < lowEnd) break
                l = if (guess in lowEnd..highEnd && guess != l) guess else if (fitL > 0) (fitL + noFitL) / 2 else max(MIN_LONG_SIDE, min(highEnd, l / 2))
                if (l < lowEnd || l > highEnd) break
            }
        } catch (e: Throwable) {
            best?.let { discard(it.encode) }
            if (e is CancellationException) throw e
            throw e
        }
        val b = best ?: return null
        return Fit(fitL, b, renders)
    }
}

/** PNG progress from bytes written against a one-sixteenth band estimate (pure). */
object PngProgressEstimate {
    const val BANDS: Int = 16
    const val CAP: Float = 0.95f

    fun total(bandBytes: Long): Long = bandBytes * BANDS

    fun fraction(written: Long, estimate: Long, done: Boolean): Float =
        if (done) 1f else if (estimate <= 0) 0f else min(CAP, (written.toDouble() / estimate.toDouble()).toFloat())

    /** PngTarget tries the full size only when the estimate is at most 0.9 of the target. */
    fun tryFullSize(estimate: Long, target: Long): Boolean = estimate <= target * 0.9
}
