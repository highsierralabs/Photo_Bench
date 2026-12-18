package com.highsierralabs.photobench.imaging

import android.content.Context
import android.util.Log
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.MetadataStripper
import java.io.File

/** What [ImagingFactory.create] returns; a caller builds the contract's Services from it per flow. */
data class ImagingParts(val imaging: Imaging, val mediaSaver: MediaSaver, val sessions: SessionStore)

/**
 * T04's own API (plans/T04-imaging.md §4). One ImagingParts per process: the heavy lane is process-wide and the export
 * cache is one folder, so a second create returns objects that share them. T10 passes T06's CanvasMarkPainter and T02's
 * FileStripper; debug hosts and device cases pass testing's fakes where the real one is not theirs.
 */
object ImagingFactory {
    /** Sessions: noBackupFilesDir/sessions/ (D-14 as corrected). */
    fun sessionRoot(context: Context): File = File(context.applicationContext.noBackupFilesDir, "sessions")

    /** Encoded files waiting to be saved: cacheDir/export/. */
    fun exportCache(context: Context): File = File(context.applicationContext.cacheDir, "export")

    fun create(context: Context, markPainter: MarkPainter, stripper: MetadataStripper): ImagingParts {
        val app = context.applicationContext ?: context
        val sessions = FileSessionStore(sessionRoot(app), exportCache(app), log = { Log.w(TAG, it) })
        val imaging = AndroidImaging(app, markPainter, stripper, sessions, exportCache(app))
        return ImagingParts(imaging, MediaStoreSaver(app), sessions)
    }

    private const val TAG = "PB_IMAGING"
}
