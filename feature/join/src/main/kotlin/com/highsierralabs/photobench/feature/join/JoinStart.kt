package com.highsierralabs.photobench.feature.join

import android.net.Uri
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef

/** One input that did not open: result is the Unsupported or Unreadable result, for IN-4's message. */
data class RefusedInput(val uri: Uri, val result: OpenResult)

/** doc: null when fewer than two opened (opened then holds the one that did, for the editor). */
data class JoinStartResult(val doc: JoinDoc?, val opened: List<SourceRef.File>, val refused: List<RefusedInput>)

object JoinStart {
    /**
     * Opens each URI with imaging.open(uri, session) in order (IN-3), at most Limits.JOIN_MAX_CELLS opened, and builds a JoinDoc
     * with layoutsFor(n).first(), ids "c1".."cn" and JoinDoc's defaults (gap 0, white, no border); the grid mode is fill, or
     * tight when fill would leave empty slots (7 in a 3x3: J-3).
     */
    suspend fun fromUris(imaging: Imaging, session: SessionId, uris: List<Uri>): JoinStartResult {
        val opened = ArrayList<SourceRef.File>()
        val refused = ArrayList<RefusedInput>()
        for (u in uris) {
            if (opened.size >= Limits.JOIN_MAX_CELLS) break
            when (val r = imaging.open(u, session)) {
                is OpenResult.Opened -> opened += r.ref
                else -> refused += RefusedInput(u, r)
            }
        }
        val doc = if (opened.size >= Limits.JOIN_MIN_CELLS) {
            val grid = layoutsFor(opened.size).first()
            JoinDoc(opened.mapIndexed { i, ref -> JoinCell("c${i + 1}", ref) }, grid, mode = JoinReducer.defaultMode(grid, opened.size))
        } else {
            null
        }
        return JoinStartResult(doc, opened, refused)
    }

    /** IN-4's message in T10's wording; name is the display name (or "This picture"). */
    internal fun refusalMessage(name: String?, result: OpenResult): String {
        val who = name?.takeIf { it.isNotBlank() } ?: "This picture"
        return when (result) {
            is OpenResult.Unreadable -> "$who can't be read."
            else -> "$who can't be opened. Photo Bench opens JPEG, PNG, WebP and HEIC pictures."
        }
    }
}
