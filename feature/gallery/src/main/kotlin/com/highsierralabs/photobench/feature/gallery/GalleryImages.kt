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
    /** GL-7: thumbnails in memory only, bounded in bytes (§14.2: 32 MB to start). */
    val thumbs: ByteLru<String, Bitmap> = ByteLru(GalleryRules.THUMB_CACHE_BYTES) { it.allocationByteCount.toLong() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(4)

    fun thumbKey(uri: Uri, px: Int, modified: Long): String = "$uri@$px@$modified"

    /**
     * The tile's picture at about px by px: the provider's thumbnail where it offers one, else a sampled decode of the file
     * in memory. Null when neither works. Cancelling the caller (the tile left the screen) cancels the provider's call. The
     * work runs on the thumbnail workers and the result comes back on the main thread ([onWorker]): the caller is a tile's
     * effect, which must not be resumed from a worker.
     */
    suspend fun thumbnail(cr: ContentResolver, uri: Uri, entry: GalleryEntry, px: Int): Bitmap? = thumbnailWith(
        useProvider = entry.supportsThumbnail,
        fetch = { signal -> DocumentsContract.getDocumentThumbnail(cr, uri, Point(px, px), signal) },
        fallback = { decodeFitting(cr, uri, px, px, cover = true) },
    )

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
