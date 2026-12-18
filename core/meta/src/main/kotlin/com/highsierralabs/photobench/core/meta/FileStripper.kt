package com.highsierralabs.photobench.core.meta

import com.highsierralabs.photobench.core.model.CleanBlocker
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.StripPolicy
import com.highsierralabs.photobench.core.model.StripResult
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * The contract's seam (core/model [MetadataStripper]), file to file, for T04's export; T10 passes it to
 * ImagingFactory.create. `strip(input, output, policy)` is [Meta.strip] of `ByteSource.of(input)` into a buffered stream
 * on output, in EXPORT or CLEAN mode for [StripPolicy.EXPORT] or [StripPolicy.CLEAN_COPY]. The output file is created
 * only when pass 2 starts writing, and is deleted on every refusal. Failures map to [CleanBlocker]: UNRECOGNISED and
 * NOT_LOSSLESS to NOT_LOSSLESS; TRUNCATED, MALFORMED and UNSUPPORTED_FEATURE to themselves; SOURCE_CHANGED and IO to
 * MALFORMED with a detail that says which ("source changed ...", "io: <exception class>"). Never throws but
 * OutOfMemoryError; call it on a worker thread.
 */
object FileStripper : MetadataStripper {
    override fun strip(input: File, output: File, policy: StripPolicy): StripResult {
        val same = try {
            input.canonicalFile == output.canonicalFile
        } catch (e: IOException) {
            false
        }
        if (same) return StripResult.Refused(CleanBlocker.MALFORMED, "input and output are the same file")
        return stripFrom(ByteSource.of(input), output, policy)
    }

    /** [strip] from any source (the tests feed it one that changes between the passes). */
    internal fun stripFrom(source: ByteSource, output: File, policy: StripPolicy): StripResult {
        val mode = if (policy == StripPolicy.CLEAN_COPY) StripMode.CLEAN else StripMode.EXPORT
        val sink = LazyFile(output)
        var r: MetaResult<StripSummary> = try {
            Meta.strip(source, sink, mode)
        } catch (e: RuntimeException) {
            MetaResult.Failed(MetaFailure.MALFORMED, "internal: ${e.javaClass.simpleName}")
        }
        try {
            sink.close()
        } catch (e: IOException) {
            if (r is MetaResult.Ok) r = MetaResult.Failed(MetaFailure.IO, "io: ${e.javaClass.simpleName}")
        }
        return when (val res = r) {
            is MetaResult.Ok -> {
                val s = res.value
                if (!output.isFile) {
                    StripResult.Refused(CleanBlocker.MALFORMED, "io: output not written")
                } else {
                    StripResult.Stripped(s.format, s.removed, s.orientationKept, s.bytesOut)
                }
            }
            is MetaResult.Failed -> {
                output.delete()
                StripResult.Refused(blockerOf(res.failure), res.detail)
            }
        }
    }

    private fun blockerOf(f: MetaFailure): CleanBlocker = when (f) {
        MetaFailure.UNRECOGNISED, MetaFailure.NOT_LOSSLESS -> CleanBlocker.NOT_LOSSLESS
        MetaFailure.TRUNCATED -> CleanBlocker.TRUNCATED
        MetaFailure.UNSUPPORTED_FEATURE -> CleanBlocker.UNSUPPORTED_FEATURE
        MetaFailure.MALFORMED, MetaFailure.SOURCE_CHANGED, MetaFailure.IO -> CleanBlocker.MALFORMED
    }

    /** Opens the file (64 KiB buffered) on the first write, so a refusal in pass 1 creates nothing. */
    private class LazyFile(private val file: File) : OutputStream() {
        private var out: OutputStream? = null
        private fun o(): OutputStream = out ?: BufferedOutputStream(FileOutputStream(file), 1 shl 16).also { out = it }
        override fun write(b: Int) = o().write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = o().write(b, off, len)
        override fun flush() {
            out?.flush()
        }
        override fun close() {
            out?.close()
        }
    }
}
