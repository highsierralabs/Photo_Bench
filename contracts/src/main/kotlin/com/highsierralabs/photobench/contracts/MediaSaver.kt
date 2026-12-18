package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.IntSize

data class SavedPicture(val uri: android.net.Uri, val displayName: String, val bytes: Long, val size: IntSize?, val mimeType: String)

class SaveException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Saves through MediaStore under Limits.SAVE_RELATIVE_PATH (OUT-1). Main-safe and cancellable. */
interface MediaSaver {
    /**
     * A new pending row under Limits.SAVE_RELATIVE_PATH, written, published. displayName is a wish: never overwrites; returns the name
     * MediaStore stored. The row is removed on any failure or cancellation. @throws SaveException
     */
    suspend fun save(file: EncodedFile, displayName: String): SavedPicture

    /** The same, streaming: write fills the row; a throw or a cancellation inside write removes the row. @throws SaveException */
    suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (java.io.OutputStream) -> Unit): SavedPicture
}
