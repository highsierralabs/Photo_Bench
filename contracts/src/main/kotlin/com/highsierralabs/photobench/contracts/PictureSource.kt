package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.IntSize

enum class Purpose { PREVIEW, EXPORT }

/** A picture decoded for one scale, ready to draw. */
interface PreparedPicture {
    /** Upright full-resolution size. */
    val sourceSize: IntSize

    /** Any thread that owns the canvas; no allocation per call. sourceToCanvas maps upright source px to canvas px. */
    fun draw(canvas: android.graphics.Canvas, sourceToCanvas: Affine)

    /** Frees its bitmaps; draw after release draws nothing. Any thread. */
    fun release()
}

/** For the screen (mip-mapped, gain map dropped). */
interface Preview : PreparedPicture

/** Anything that can draw itself at a scale (D-04): a single file or a join. */
interface PictureSource {
    val size: IntSize

    /** scale = output px per source px. Main-safe and cancellable. */
    suspend fun prepare(scale: Double, purpose: Purpose): PreparedPicture
}
