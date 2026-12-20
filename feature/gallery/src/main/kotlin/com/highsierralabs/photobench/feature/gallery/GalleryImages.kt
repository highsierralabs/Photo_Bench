package com.highsierralabs.photobench.feature.gallery

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Pictures for the screen (GL-4, GL-7): thumbnails from the documents provider, held in a byte-bounded memory cache for the
 * life of the process, and screen-size decodes for the viewer. Nothing is written to disk.
 */
internal object GalleryImages {
    /**
     * GL-7: thumbnails in memory only, bounded in bytes (§14.2: 32 MB to start). One entry a picture (1.4.1): the
     * thumbnail last loaded for it with the tile width it was asked for, so a level change shows the one held (sharp
     * enough when it was asked for a bigger tile, a smaller one until the sharper one arrives) instead of an empty tile.
     */
    val thumbs: ByteLru<String, Thumb> = ByteLru(GalleryRules.THUMB_CACHE_BYTES) { it.bitmap.allocationByteCount.toLong() }

    /**
     * A thumbnail, the tile width in px it was asked for and whether for a full-frame tile (what it was asked for, not its
     * size: no reload loop).
     */
    class Thumb(val bitmap: Bitmap, val px: Int, val fullFrame: Boolean = false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(4)

    fun thumbKey(uri: Uri, modified: Long): String = "$uri@$modified"

    /**
     * The tile's picture at about px by px: the provider's thumbnail where it offers one, else a sampled decode of the file
     * in memory. Null when neither works. Cancelling the caller (the tile left the screen) cancels the provider's call. The
     * work runs on the thumbnail workers and the result comes back on the main thread ([onWorker]): the caller is a tile's
     * effect, which must not be resumed from a worker.
     */
    suspend fun thumbnail(cr: ContentResolver, uri: Uri, entry: GalleryEntry, px: Int, fullFrame: Boolean = false, aspect: Float? = null): Bitmap? = thumbnailWith(
        useProvider = entry.supportsThumbnail,
        fetch = { signal ->
            // 1.4.1: a full-frame tile wants the picture's width at the tile's (GridLevels.thumbRequest, thumbRetry).
            val asked = GridLevels.thumbRequest(px, fullFrame, aspect)
            val b = DocumentsContract.getDocumentThumbnail(cr, uri, Point(asked, asked), signal)
            val again = b?.let { GridLevels.thumbRetry(px, fullFrame, asked, it.width, it.height) }
            val got = if (again == null) b else (DocumentsContract.getDocumentThumbnail(cr, uri, Point(again, again), signal) ?: b)
            got?.let { shrunk(it, px, fullFrame) }
        },
        fallback = { decodeFitting(cr, uri, px, px, cover = true) },
    )

    /** The thumbnail scaled down to what its tile shows (GridLevels.thumbShrink), or itself. */
    private fun shrunk(b: Bitmap, px: Int, fullFrame: Boolean): Bitmap {
        val (w, h) = GridLevels.thumbShrink(px, fullFrame, b.width, b.height) ?: return b
        val s = Bitmap.createScaledBitmap(b, w, h, true)
        if (s !== b) b.recycle()
        return s
    }

    /** [thumbnail] with the provider call and the fallback given (device cases hand in a slow provider). */
    internal suspend fun thumbnailWith(useProvider: Boolean, fetch: (CancellationSignal) -> Bitmap?, fallback: () -> Bitmap?): Bitmap? =
        onWorker(thumbDispatcher) {
            val signal = CancellationSignal()
            coroutineScope {
                // Review 13 #9: the provider call blocks this thread, so the signal is cancelled from a watcher that runs
                // where the cancellation happens (Unconfined), the moment the tile's coroutine is cancelled; a completion
                // handler would only run after the blocked call returned.
                val watcher = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        signal.cancel()
                    }
                }
                try {
                    val fromProvider = if (useProvider) {
                        try {
                            fetch(signal)
                        } catch (e: OperationCanceledException) {
                            throw CancellationException("tile left the screen")
                        } catch (e: Exception) {
                            null
                        }
                    } else null
                    ensureActive()
                    (fromProvider ?: fallback())?.also { dropGainmap(it) }
                } finally {
                    watcher.cancel()
                }
            }
        }

    /**
     * The picture decoded to fit inside maxW x maxH (never enlarged), EXIF orientation applied by ImageDecoder, any gain map
     * dropped. With cover, it is decoded to cover the box instead (for a square tile). Null when it cannot be decoded.
     */
    fun decodeFitting(cr: ContentResolver, uri: Uri, maxW: Int, maxH: Int, cover: Boolean = false): Bitmap? = try {
        val source = ImageDecoder.createSource(cr, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            GalleryRules.decodeTarget(info.size.width, info.size.height, maxW, maxH, cover)?.let { (tw, th) -> decoder.setTargetSize(tw, th) }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.also { dropGainmap(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** The viewer's page: decoded off the main thread at screen size. */
    suspend fun forScreen(cr: ContentResolver, uri: Uri, w: Int, h: Int): Bitmap? = onWorker(Dispatchers.IO) { decodeFitting(cr, uri, w, h) }

    /** As imaging does (AGENTS.md: a decoded Pixel photo carries a gain map). */
    fun dropGainmap(b: Bitmap) {
        if (Build.VERSION.SDK_INT >= 34 && b.hasGainmap()) runCatching { b.gainmap = null }
    }
}
