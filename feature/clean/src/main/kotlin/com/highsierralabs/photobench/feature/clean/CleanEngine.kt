package com.highsierralabs.photobench.feature.clean

import android.net.Uri
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.meta.ByteSource
import com.highsierralabs.photobench.core.meta.Meta
import com.highsierralabs.photobench.core.meta.MetaFailure
import com.highsierralabs.photobench.core.meta.MetaResult
import com.highsierralabs.photobench.core.meta.StripMode
import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.MetaKind
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.InputStream

/** What an item turned out to be once read. */
internal enum class ItemKind {
    /** JPEG, PNG or WebP that core/meta can clean without re-encoding. */
    LOSSLESS,

    /** HEIC/HEIF this device decodes: offered a JPEG copy. */
    HEIC,

    /** Not JPEG, PNG, WebP or HEIF. */
    UNSUPPORTED,

    /** A HEIF this device cannot decode. */
    HEIC_UNDECODABLE,

    /** Truncated, damaged, or not openable. */
    UNREADABLE,

    /** A valid picture with a feature the stripper does not handle (it would need re-encoding). */
    NOT_LOSSLESS,
}

/** One item once read. [bytes] is the stored copy's length (0 when unknown). */
internal data class ItemInfo(
    val name: String?,
    val kind: ItemKind,
    val ref: SourceRef.File? = null,
    val report: MetaReport? = null,
    val bytes: Long = 0L,
)

/** A finished copy. [uri] is a string so it can live in a SavedStateHandle. */
internal data class CopyRecord(
    val uri: String,
    val name: String,
    val mimeType: String,
    val bytesIn: Long,
    val bytesOut: Long,
    val removed: Set<MetaKind>,
    val orientationKept: Int?,
    val jpegCopy: Boolean,
)

internal sealed interface CleanOutcome {
    data class Saved(val copy: CopyRecord) : CleanOutcome

    /** reason: plain words, no metadata value. */
    data class Failed(val reason: String) : CleanOutcome
}

/** A failure inside a clean, in plain words. */
internal class CleanFailure(val reason: String) : Exception(reason)

/** The lossless clean, shared by the flow and the phone-suite class (T09 §5 M4): the same code path for both. */
internal object LosslessClean {
    /**
     * Streams [source] through Meta.strip(CLEAN) into a new row of [saver]. [totalBytes] (the input's length, 0 when
     * unknown) drives [onProgress] over both of the stripper's passes. A failed strip throws inside the saver's write,
     * so the row is removed. @throws CleanFailure, CancellationException
     */
    suspend fun run(
        source: ByteSource,
        totalBytes: Long,
        saver: MediaSaver,
        displayName: String,
        mimeType: String,
        size: IntSize?,
        onProgress: (Float) -> Unit,
    ): CopyRecord {
        var summaryRemoved: Set<MetaKind> = emptySet()
        var kept: Int? = null
        var bytesIn = totalBytes
        val saved = try {
            saver.saveStream(displayName, mimeType, size) { out ->
                val job = currentCoroutineContext()[Job]
                val counted = CountingSource(source, totalBytes * 2, job, onProgress)
                val r = withContext(Dispatchers.IO) { Meta.strip(counted, out, StripMode.CLEAN) }
                when (r) {
                    is MetaResult.Ok -> {
                        summaryRemoved = r.value.removed
                        kept = r.value.orientationKept
                        bytesIn = r.value.bytesIn
                    }
                    is MetaResult.Failed -> throw CleanFailure(reasonOf(r.failure))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CleanFailure) {
            throw e
        } catch (e: SaveException) {
            val inner = e.cause
            if (inner is CleanFailure) throw inner
            throw CleanFailure("it could not be written to Pictures/Photo Bench")
        }
        onProgress(1f)
        return CopyRecord(saved.uri.toString(), saved.displayName, saved.mimeType, bytesIn, saved.bytes, summaryRemoved, kept, jpegCopy = false)
    }

    fun reasonOf(f: MetaFailure): String = when (f) {
        MetaFailure.TRUNCATED -> "the file ends early"
        MetaFailure.MALFORMED -> "the file is damaged"
        MetaFailure.UNSUPPORTED_FEATURE -> "it is stored in a way this app cannot clean without re-encoding"
        MetaFailure.SOURCE_CHANGED -> "the picture changed while it was being read"
        MetaFailure.IO -> "it could not be read or written"
        MetaFailure.UNRECOGNISED, MetaFailure.NOT_LOSSLESS -> "it cannot be cleaned without re-encoding"
    }
}

/** A ByteSource whose streams report progress and stop when the job is cancelled. */
private class CountingSource(
    private val inner: ByteSource,
    private val total: Long,
    private val job: Job?,
    private val onProgress: (Float) -> Unit,
) : ByteSource {
    private var read = 0L
    private var lastReported = -1

    override fun open(): InputStream = object : FilterInputStream(inner.open()) {
        override fun read(): Int {
            check()
            val b = super.read()
            if (b >= 0) add(1)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            check()
            val n = super.read(b, off, len)
            if (n > 0) add(n.toLong())
            return n
        }

        override fun skip(n: Long): Long {
            check()
            val k = super.skip(n)
            if (k > 0) add(k)
            return k
        }
    }

    private fun check() {
        if (job != null && !job.isActive) throw CancellationException("stopped")
    }

    private fun add(n: Long) {
        read += n
        if (total <= 0) return
        val pct = ((read * 100) / total).toInt().coerceIn(0, 99)
        if (pct != lastReported) {
            lastReported = pct
            onProgress(pct / 100f)
        }
    }
}

/** Reads and cleans items (T09 §5 M1). The seam CleanQueue and the view model work through. */
internal interface CleanEngine {
    /** Opens (FromUri) and reports. Never throws but CancellationException. */
    suspend fun prepare(input: CleanInput): ItemInfo

    /** Reads the report of a ref already in the session (after a restore). */
    suspend fun report(ref: SourceRef.File, name: String?): ItemInfo

    /** One copy. Never throws but CancellationException. */
    suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome

    /** A run of cleans starts: pictures with no real name are numbered within it (C-2). */
    fun startRun() {}
}

/**
 * The real engine over the flow's services. Reads only the session copy that Imaging.open made; the sender's URI is opened
 * for reading once, by imaging. It has no code path that writes to an input or a session copy: its only writes are new
 * MediaStore rows through [saver].
 */
internal class RealCleanEngine(
    private val imaging: Imaging,
    private val saver: MediaSaver,
    private val session: SessionId,
    private val nameOf: (Uri) -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) : CleanEngine {
    private val names = RunNamer(now)

    override fun startRun() = names.startRun()

    override suspend fun prepare(input: CleanInput): ItemInfo = when (input) {
        is CleanInput.FromSession -> report(input.ref, input.ref.displayName)
        is CleanInput.FromUri -> {
            val opened = try {
                imaging.open(input.uri, session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                OpenResult.Unreadable("open failed")
            }
            when (opened) {
                is OpenResult.Opened -> report(opened.ref, opened.ref.displayName, opened.bytes)
                is OpenResult.Unsupported -> ItemInfo(
                    safeName(input.uri),
                    if (opened.detected == PictureFormat.HEIF && opened.deviceCannotDecode) ItemKind.HEIC_UNDECODABLE else ItemKind.UNSUPPORTED,
                )
                is OpenResult.Unreadable -> ItemInfo(safeName(input.uri), ItemKind.UNREADABLE)
            }
        }
    }

    private fun safeName(uri: Uri): String? = runCatching { nameOf(uri) }.getOrNull()

    override suspend fun report(ref: SourceRef.File, name: String?): ItemInfo = report(ref, name, 0L)

    private suspend fun report(ref: SourceRef.File, name: String?, knownBytes: Long): ItemInfo = withContext(Dispatchers.IO) {
        try {
            if (ref.format == PictureFormat.HEIF) {
                val tags = imaging.openInput(ref).use { HeicReport.read(it) }
                ItemInfo(name, ItemKind.HEIC, ref, HeicReport.report(tags), knownBytes)
            } else {
                var counted = 0L
                val source = ByteSource {
                    counted = 0L
                    object : FilterInputStream(imaging.openInput(ref)) {
                        override fun read(): Int = super.read().also { if (it >= 0) counted++ }
                        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) counted += it }
                        override fun skip(n: Long): Long = super.skip(n).also { if (it > 0) counted += it }
                    }
                }
                when (val r = Meta.report(source)) {
                    is MetaResult.Failed -> ItemInfo(name, if (r.failure == MetaFailure.UNRECOGNISED) ItemKind.UNSUPPORTED else ItemKind.UNREADABLE, ref)
                    is MetaResult.Ok -> {
                        val rep = r.value
                        val kind = when {
                            rep.cleanable -> ItemKind.LOSSLESS
                            rep.blocker == CleanBlocker.UNSUPPORTED_FEATURE -> ItemKind.NOT_LOSSLESS
                            else -> ItemKind.UNREADABLE
                        }
                        ItemInfo(name, kind, ref, rep, if (knownBytes > 0) knownBytes else counted)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ItemInfo(name, ItemKind.UNREADABLE, ref)
        }
    }

    override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome {
        val ref = info.ref ?: return CleanOutcome.Failed("it could not be read")
        return try {
            when (info.kind) {
                ItemKind.LOSSLESS -> {
                    val name = names.name(ref.displayName ?: info.name, ref.format)
                    // A turned picture's stored pixels are not its upright size: let MediaStore read them.
                    val size = if (ref.orientation == 1) ref.size else null
                    val copy = LosslessClean.run(ByteSource { imaging.openInput(ref) }, info.bytes, saver, name, ref.mimeType, size, onProgress)
                    CleanOutcome.Saved(copy)
                }
                ItemKind.HEIC -> if (!jpegCopy) CleanOutcome.Failed("no JPEG copy was asked for") else heicCopy(ref, info, onProgress)
                ItemKind.UNSUPPORTED, ItemKind.HEIC_UNDECODABLE, ItemKind.UNREADABLE, ItemKind.NOT_LOSSLESS ->
                    CleanOutcome.Failed("it cannot be cleaned")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CleanFailure) {
            CleanOutcome.Failed(e.reason)
        } catch (e: Exception) {
            CleanOutcome.Failed("something went wrong while it was cleaned")
        }
    }

    /** The HEIC fallback: a re-encode at Limits.HEIC_COPY_QUALITY through imaging's export (upright, stripped under EXPORT). */
    private suspend fun heicCopy(ref: SourceRef.File, info: ItemInfo, onProgress: (Float) -> Unit): CleanOutcome {
        val name = names.name(ref.displayName ?: info.name, PictureFormat.JPEG)
        val result = imaging.export(EditDoc.unedited(ref), ExportRequest.Quality(OutputFormat.JPEG, Limits.HEIC_COPY_QUALITY)) { p ->
            onProgress((p.fraction * 0.9f).coerceIn(0f, 0.9f))
        }
        return when (result) {
            is ExportResult.Encoded -> {
                val file = result.file
                try {
                    val saved = try {
                        saver.save(file, name)
                    } catch (e: SaveException) {
                        throw CleanFailure("it could not be written to Pictures/Photo Bench")
                    }
                    onProgress(1f)
                    val removed = info.report?.kinds.orEmpty()
                    CleanOutcome.Saved(CopyRecord(saved.uri.toString(), saved.displayName, saved.mimeType, info.bytes, saved.bytes, removed, null, jpegCopy = true))
                } finally {
                    file.delete()
                }
            }
            is ExportResult.Unreachable -> {
                result.offer?.file?.delete()
                CleanOutcome.Failed("the JPEG copy could not be made")
            }
            is ExportResult.Failed -> CleanOutcome.Failed("the JPEG copy could not be made")
        }
    }
}
