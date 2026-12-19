package com.highsierralabs.photobench.feature.gallery

/**
 * The gallery's pure parts (T14, architecture.md §14.2): what a folder's children are, which are kept, their order, the
 * folder path below the chosen folder, the selection and its Join rule, the listing cache's replace rule, and a byte-bounded
 * LRU for the thumbnails. No Android type here, so all of it is JVM-tested.
 */

/** One child of a folder as the documents provider lists it. [modified] is ms since the epoch (0 when unknown). */
internal data class GalleryEntry(
    val id: String,
    val name: String,
    val mime: String,
    val modified: Long,
    val isFolder: Boolean,
    val supportsThumbnail: Boolean = false,
)

/** A folder's listing as the grid shows it: folders first by name, then pictures newest first. */
internal data class FolderListing(val folders: List<GalleryEntry>, val pictures: List<GalleryEntry>) {
    val isEmpty: Boolean get() = folders.isEmpty() && pictures.isEmpty()

    fun picture(id: String): GalleryEntry? = pictures.firstOrNull { it.id == id }

    fun indexOfPicture(id: String): Int = pictures.indexOfFirst { it.id == id }

    companion object {
        val EMPTY = FolderListing(emptyList(), emptyList())
    }
}

internal object GalleryRules {
    /** The documents provider's MIME type for a directory (DocumentsContract.Document.MIME_TYPE_DIR). */
    const val DIR_MIME: String = "vnd.android.document/directory"

    /** GL-3: the picture types shown, by MIME type (IN-4's set). */
    val PICTURE_TYPES: Set<String> = setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")

    /** GL-5: a join takes 2 to 9 pictures (JN-1). */
    const val JOIN_MIN: Int = 2
    const val JOIN_MAX: Int = 9

    /** The thumbnail cache's bound (§14.2, starting value). */
    const val THUMB_CACHE_BYTES: Long = 32L * 1024 * 1024

    /** The viewer's zoom limit, as a multiple of fit (§14.2, starting value). */
    const val MAX_ZOOM: Float = 3f

    /**
     * The size to decode a w x h picture at for a maxW x maxH box (never enlarged): fitting inside it, or with cover
     * covering it (a square tile). Null when the picture is decoded as it is. A cover decode is also held to at most
     * [COVER_MAX_AREA] times the box's area (review 13 #7: a 512 x 60,000 picture would otherwise be decoded whole for a
     * 512 px tile), so an extreme aspect ratio gives a thin, bounded strip.
     */
    fun decodeTarget(w: Int, h: Int, maxW: Int, maxH: Int, cover: Boolean): Pair<Int, Int>? {
        if (w <= 0 || h <= 0) return null
        val sx = maxW.toDouble() / w
        val sy = maxH.toDouble() / h
        val s = kotlin.math.min(1.0, if (cover) kotlin.math.max(sx, sy) else kotlin.math.min(sx, sy))
        val cap = COVER_MAX_AREA * maxW.toDouble() * maxH
        if (cover && w * s * (h * s) > cap) {
            val b = kotlin.math.sqrt(cap / (w.toDouble() * h))
            return kotlin.math.max(1, kotlin.math.floor(w * b).toInt()) to kotlin.math.max(1, kotlin.math.floor(h * b).toInt())
        }
        if (s >= 1.0) return null
        return kotlin.math.max(1, kotlin.math.round(w * s).toInt()) to kotlin.math.max(1, kotlin.math.round(h * s).toInt())
    }

    /** A cover decode holds at most this many times the box's pixels (4 MB for a 512 px tile). */
    const val COVER_MAX_AREA: Double = 4.0

    /** Review 13 #5: at most this many selected ids go into saved state; a bigger selection is not restored. */
    const val SAVED_SELECTION_MAX: Int = 500

    fun isPicture(mime: String?): Boolean {
        val m = mime?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return m in PICTURE_TYPES
    }

    fun isFolder(mime: String?): Boolean = mime == DIR_MIME

    /** Keeps folders and pictures of the kept types; folders by name (case-insensitive), pictures newest first. */
    fun arrange(children: List<GalleryEntry>): FolderListing {
        val folders = children.filter { it.isFolder }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        val pictures = children
            .filter { !it.isFolder && isPicture(it.mime) }
            .sortedWith(compareByDescending<GalleryEntry> { it.modified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id })
        return FolderListing(folders, pictures)
    }

    /**
     * A readable name for a tree from its document id when the provider's own name cannot be read (the grant is gone):
     * "primary:Pictures/Holiday" gives "Holiday"; a volume's root ("primary:") gives null.
     */
    fun nameFromTreeDocumentId(id: String?): String? {
        if (id.isNullOrEmpty()) return null
        val path = id.substringAfter(':', id).trimEnd('/')
        if (path.isEmpty()) return null
        return path.substringAfterLast('/')
    }
}

/** A step below the chosen folder: the folder's document id and its name. */
internal data class Crumb(val id: String, val name: String)

/**
 * The open folder as a path below the chosen folder (GL-3: Back climbs to the chosen folder, never above it). Empty is the
 * chosen folder itself.
 */
internal data class FolderPath(val crumbs: List<Crumb> = emptyList()) {
    val atRoot: Boolean get() = crumbs.isEmpty()

    fun into(folder: Crumb): FolderPath = FolderPath(crumbs + folder)

    /** One step up; the chosen folder stays where it is. */
    fun up(): FolderPath = if (crumbs.isEmpty()) this else FolderPath(crumbs.dropLast(1))

    /** The document id of the open folder, given the chosen folder's. */
    fun currentId(rootId: String): String = crumbs.lastOrNull()?.id ?: rootId

    fun ids(): ArrayList<String> = ArrayList(crumbs.map { it.id })

    fun names(): ArrayList<String> = ArrayList(crumbs.map { it.name })

    companion object {
        /** From the saved arrays; mismatched or missing arrays give the chosen folder. */
        fun of(ids: List<String>?, names: List<String>?): FolderPath {
            if (ids == null || names == null || ids.size != names.size) return FolderPath()
            return FolderPath(ids.zip(names) { i, n -> Crumb(i, n) })
        }
    }
}

/** GL-5: the pictures selected, in the order picked. */
internal data class Selection(val ids: List<String> = emptyList()) {
    val size: Int get() = ids.size
    val active: Boolean get() = ids.isNotEmpty()

    /** Adds id at the end, or removes it (the later ones move up a number). */
    fun toggle(id: String): Selection = if (id in ids) Selection(ids - id) else Selection(ids + id)

    /** 1-based number in the order picked, or null. */
    fun numberOf(id: String): Int? = ids.indexOf(id).takeIf { it >= 0 }?.plus(1)

    val canJoin: Boolean get() = size in GalleryRules.JOIN_MIN..GalleryRules.JOIN_MAX
    val tooManyToJoin: Boolean get() = size > GalleryRules.JOIN_MAX
    val canClean: Boolean get() = size >= 1

    /** Keeps only the ids that still exist, in the same order. */
    fun keepOnly(existing: Set<String>): Selection = Selection(ids.filter { it in existing })
}

/**
 * GL-7: every folder read in this process, kept in memory for the life of the process. A new read replaces the kept one
 * only when it differs, so the grid does not redraw for a quiet re-read that found nothing new.
 */
internal class ListingCache {
    private val map = HashMap<String, FolderListing>()

    @Synchronized
    fun get(tree: String, folderId: String): FolderListing? = map[key(tree, folderId)]

    /** Stores listing; true when it replaced nothing or something different. */
    @Synchronized
    fun offer(tree: String, folderId: String, listing: FolderListing): Boolean {
        val k = key(tree, folderId)
        if (map[k] == listing) return false
        map[k] = listing
        return true
    }

    @Synchronized
    fun forget(tree: String) {
        val prefix = "$tree\u0000"
        map.keys.removeAll { it.startsWith(prefix) }
    }

    @Synchronized
    fun clear() = map.clear()

    private fun key(tree: String, folderId: String) = "$tree\u0000$folderId"
}

/**
 * A least-recently-used map bounded by the sum of [sizeOf] over its values (GL-7's thumbnail cache: memory only). A value
 * bigger than the bound is not kept.
 */
internal class ByteLru<K, V>(val maxBytes: Long, private val sizeOf: (V) -> Long) {
    private val map = LinkedHashMap<K, V>(64, 0.75f, true)
    var bytes: Long = 0
        private set

    @Synchronized
    operator fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V) {
        map.remove(key)?.let { bytes -= sizeOf(it) }
        val s = sizeOf(value)
        if (s > maxBytes) return
        map[key] = value
        bytes += s
        val it = map.entries.iterator()
        while (bytes > maxBytes && it.hasNext()) {
            val e = it.next()
            bytes -= sizeOf(e.value)
            it.remove()
        }
    }

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun clear() {
        map.clear()
        bytes = 0
    }
}
