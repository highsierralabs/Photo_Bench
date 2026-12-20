package com.highsierralabs.photobench.feature.gallery

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * What the gallery asks of the system, in strings (URIs as text) so the view model is JVM-tested with a fake (T14). The real
 * one is [AndroidGallerySource]: the persisted read grant and the documents provider. Every call may block: the view model
 * makes them on its background dispatcher, except [hasReadGrant], [takeGrant] and [releaseGrant], which are quick binder
 * calls.
 */
internal interface GallerySource {
    /** Where the folder picker opens (§14.2: DCIM), as a document URI, or null for the picker's own choice. */
    val pickerStart: String?

    /** Whether this app holds a persisted read grant on tree. */
    fun hasReadGrant(tree: String): Boolean

    /** Persists the picker's read grant on tree (GL-2). Throws SecurityException when the system refuses. */
    fun takeGrant(tree: String)

    /** Gives up the persisted grant on tree; nothing when there is none. */
    fun releaseGrant(tree: String)

    /** The chosen folder's own document id. */
    fun rootId(tree: String): String

    /** The folder's name as the provider gives it, or null when it cannot be read. */
    fun folderName(tree: String, folderId: String): String?

    /** The folder's children. Throws [FolderUnreadable] when the folder cannot be read (gone, renamed, grant revoked). */
    fun list(tree: String, folderId: String): List<GalleryEntry>

    /** The document URI the app opens a child with, through the tree's grant. */
    fun documentUri(tree: String, id: String): String
}

internal class FolderUnreadable(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The one thing the gallery stores (GL-7): the chosen folder's tree URI. */
internal interface FolderStore {
    fun read(): String?
    fun write(tree: String?)
}

/** The module's private preferences (backup is off for the app, D-22). */
internal class PrefsFolderStore(context: Context) : FolderStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): String? = prefs.getString(KEY, null)

    override fun write(tree: String?) {
        prefs.edit().apply { if (tree == null) remove(KEY) else putString(KEY, tree) }.apply()
    }

    companion object {
        const val FILE: String = "pb_gallery"
        const val KEY: String = "tree"
    }
}

/**
 * The grid's level (1.4.1): the tile width in dp the user last pinched to. Kept apart from [FolderStore] so the folder's
 * address stays the one thing in `pb_gallery` (GL-7); this is a view setting, not something about the folder's pictures.
 */
internal interface ViewStore {
    fun readTileDp(): Int?
    fun writeTileDp(dp: Int)

    /** For JVM tests: remembered while the object lives. */
    class InMemory(private var dp: Int? = null) : ViewStore {
        override fun readTileDp(): Int? = dp
        override fun writeTileDp(dp: Int) {
            this.dp = dp
        }
    }
}

/** The module's second private preferences file, one int (backup is off for the app, D-22). */
internal class PrefsViewStore(context: Context) : ViewStore {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readTileDp(): Int? = if (prefs.contains(KEY)) prefs.getInt(KEY, 0) else null

    override fun writeTileDp(dp: Int) {
        prefs.edit().putInt(KEY, dp).apply()
    }

    companion object {
        const val FILE: String = "pb_gallery_view"
        const val KEY: String = "tile_dp"
    }
}

internal class AndroidGallerySource(context: Context) : GallerySource {
    private val cr: ContentResolver = context.applicationContext.contentResolver

    override val pickerStart: String? = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE, "primary:DCIM").toString()

    override fun hasReadGrant(tree: String): Boolean =
        cr.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == tree }

    override fun takeGrant(tree: String) {
        cr.takePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun releaseGrant(tree: String) {
        val uri = Uri.parse(tree)
        if (cr.persistedUriPermissions.none { it.uri == uri }) return
        runCatching { cr.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    override fun rootId(tree: String): String = DocumentsContract.getTreeDocumentId(Uri.parse(tree))

    override fun folderName(tree: String, folderId: String): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), folderId)
        cr.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    override fun list(tree: String, folderId: String): List<GalleryEntry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(Uri.parse(tree), folderId)
        val cursor = try {
            cr.query(children, COLUMNS, null, null, null)
        } catch (e: Exception) {
            // FileNotFoundException (wrapped as IllegalArgumentException by some providers) or SecurityException.
            throw FolderUnreadable("listing refused: ${e.javaClass.simpleName}", e)
        } ?: throw FolderUnreadable("listing returned no cursor")
        return cursor.use { c ->
            val out = ArrayList<GalleryEntry>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val mime = c.getString(2) ?: ""
                val flags = if (c.isNull(4)) 0 else c.getInt(4)
                out += GalleryEntry(
                    id = id,
                    name = c.getString(1) ?: id.substringAfterLast('/'),
                    mime = mime,
                    modified = if (c.isNull(3)) 0L else c.getLong(3),
                    isFolder = GalleryRules.isFolder(mime),
                    supportsThumbnail = flags and Document.FLAG_SUPPORTS_THUMBNAIL != 0,
                )
            }
            out
        }
    }

    override fun documentUri(tree: String, id: String): String =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), id).toString()

    companion object {
        const val EXTERNAL_STORAGE: String = "com.android.externalstorage.documents"

        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )
    }
}
