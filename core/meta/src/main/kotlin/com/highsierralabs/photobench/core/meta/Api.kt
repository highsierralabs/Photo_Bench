package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.PictureFormat
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * A re-openable source of bytes. Every call to [open] returns a fresh stream positioned at offset 0; the caller closes it.
 * A strip opens it twice (pass 1 walks, pass 2 copies), so the bytes must not change between the two calls; if they do,
 * the strip fails with [MetaFailure.SOURCE_CHANGED].
 */
fun interface ByteSource {
    /** A fresh stream at offset 0. */
    fun open(): InputStream

    companion object {
        /** A source over a byte array, for tests and small inputs. The array is not copied: do not change it while in use. */
        fun of(bytes: ByteArray): ByteSource = ByteSource { ByteArrayInputStream(bytes) }

        /** A source over a file, opened again on each call. Nothing of the file is held in memory. */
        fun of(file: File): ByteSource = ByteSource { FileInputStream(file) }
    }
}

/** How a strip treats orientation. */
enum class StripMode {
    /** OUT-5: a picture whose EXIF orientation is 2..8 keeps a minimal block with that one tag (D-07, D-19). */
    CLEAN,

    /** OUT-4 for the app's own encodes: nothing is ever added; the output is never longer than the input. */
    EXPORT,
}

/** Why a call failed. A [MetaResult.Failed] detail names an offset, a marker or a chunk type, never a metadata value. */
enum class MetaFailure {
    /** Not a JPEG, PNG, WebP or HEIF file (`PictureFormat.sniff` said OTHER). */
    UNRECOGNISED,

    /** A recognised format this module cannot clean without re-encoding (HEIF). */
    NOT_LOSSLESS,

    /** The file ends before its image does (JPEG primary EOI, PNG IEND, WebP declared RIFF size). */
    TRUNCATED,

    /** The structure is broken: a bad length, a bad CRC on a kept chunk, a marker where data must be, unreadable EXIF in CLEAN. */
    MALFORMED,

    /** A valid structure this module does not handle: hierarchical or JPEG-LS frames, unknown markers, unknown critical PNG chunks. */
    UNSUPPORTED_FEATURE,

    /** Pass 2 read different bytes from pass 1. What was written must be discarded. */
    SOURCE_CHANGED,

    /** The source or the output threw an IOException. What was written must be discarded. */
    IO,
}

/** The result of every public call: no exception escapes but OutOfMemoryError. */
sealed interface MetaResult<out T> {
    /** Success. */
    data class Ok<T>(val value: T) : MetaResult<T>

    /** Failure; [detail] names an offset, a marker or a chunk type, never a metadata value. */
    data class Failed(val failure: MetaFailure, val detail: String) : MetaResult<Nothing>
}

/**
 * What a strip did. [removed] is the kinds the input carried and the copy does not; [orientationKept] is the orientation
 * value written into the copy's minimal EXIF block (CLEAN mode, 2..8 only), null otherwise.
 */
data class StripSummary(
    val format: PictureFormat,
    val bytesIn: Long,
    val bytesOut: Long,
    val removed: Set<MetaKind>,
    val orientationKept: Int?,
)

/** Thrown inside a walk; turned into [MetaResult.Failed] at the public boundary. */
internal class MetaException(val failure: MetaFailure, val detail: String) : RuntimeException(detail)

internal fun fail(failure: MetaFailure, detail: String): Nothing = throw MetaException(failure, detail)
