package com.highsierralabs.photobench.feature.clean

import android.net.Uri
import com.highsierralabs.photobench.core.model.SourceRef

/** One picture handed to the "Remove metadata" flow (T09 §4). */
sealed interface CleanInput {
    /** From the picker or the share target: copied into the flow's session by Imaging.open before it is read. */
    data class FromUri(val uri: Uri) : CleanInput

    /** From the editor's button: the picture is already in the session. */
    data class FromSession(val ref: SourceRef.File) : CleanInput
}
