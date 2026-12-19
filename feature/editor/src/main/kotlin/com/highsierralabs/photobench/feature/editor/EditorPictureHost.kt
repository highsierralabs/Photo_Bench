package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview

/**
 * (v1.2, ED-11) What the editor's own [com.highsierralabs.photobench.contracts.ToolHost] also gives this module's tools: the
 * painter and the screen's preview, so the geometry tool's loupe can draw what the crop view draws. Internal: the contract
 * is unchanged, and a tool under another host (testing-ui's stand-in) simply has no loupe. Every value is snapshot-backed.
 */
internal interface EditorPictureHost {
    val imaging: Imaging

    /** The screen's preview, or null while it loads. */
    val preview: Preview?

    /** The preview's px per upright source px (at most 1). */
    val previewScale: Double
}

/**
 * (v1.2, ED-11) Where the geometry tool's loupe was last drawn, for this module's device cases (window px are the test's
 * business: these are the overlay's own px). Plain fields, written in the draw phase; no allocation.
 */
internal object CropLoupeProbe {
    @Volatile var showing: Boolean = false
    @Volatile var centreX: Float = 0f
    @Volatile var centreY: Float = 0f
    @Volatile var focusX: Float = 0f
    @Volatile var focusY: Float = 0f
    @Volatile var fingerX: Float = 0f
    @Volatile var fingerY: Float = 0f
    @Volatile var detailRequests: Int = 0
}
