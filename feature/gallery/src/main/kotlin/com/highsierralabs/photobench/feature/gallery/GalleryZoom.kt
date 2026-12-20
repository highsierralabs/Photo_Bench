package com.highsierralabs.photobench.feature.gallery

/**
 * Pinch to change the grid's columns (T14, 1.4.1): the levels, the step rule, the full-frame switch and the memory of each
 * picture's aspect. Pure, so all of it is JVM-tested; the screen supplies pixels and pointer spans.
 */
internal object GridLevels {
    /**
     * The levels as tile widths in dp, smallest tiles first. A level is a minimum tile width, laid out as 1.4.0's
     * `GridCells.Adaptive` did (as many columns as fit), so a level gives about the same tile size in portrait and
     * landscape and more columns in landscape. On a 411 dp phone in portrait they give 6, 5, 4, 3, 3, 2 and 1 columns;
     * on a 448 dp one 6, 5, 4, 4, 3, 2 and 1. A step skips a level that gives the same count as the one it leaves, so
     * both widths step through 1 to 6 columns. 104 dp is 1.4.0's own minimum: the starting level is the 1.4.0 grid.
     */
    val TILE_DP: IntArray = intArrayOf(62, 74, 92, 104, 120, 160, 240)

    /** The starting level, 1.4.0's `GridCells.Adaptive(104.dp)`. */
    const val DEFAULT_TILE_DP: Int = 104

    /** At this many columns or fewer the tiles show whole pictures in their own aspect (full frame). */
    const val FULL_FRAME_MAX_COLUMNS: Int = 3

    /**
     * `GridCells.Adaptive`'s count: (available + gap) / (tile + gap), at least one. [availablePx] is the grid's width less
     * its content padding.
     */
    fun columns(availablePx: Int, tilePx: Int, gapPx: Int): Int =
        if (tilePx + gapPx <= 0) 1 else kotlin.math.max(1, (availablePx + gapPx) / (tilePx + gapPx))

    /** The width of one tile when [columns] share [availablePx] with [gapPx] between them. */
    fun tileWidth(availablePx: Int, columns: Int, gapPx: Int): Float =
        kotlin.math.max(1f, (availablePx - gapPx * (columns - 1)).toFloat() / kotlin.math.max(1, columns))

    fun fullFrame(columns: Int): Boolean = columns <= FULL_FRAME_MAX_COLUMNS

    /** A stored width mapped onto the list: the nearest level (the smaller on a tie); the default when nothing is stored. */
    fun nearest(dp: Int?): Int {
        if (dp == null || dp <= 0) return DEFAULT_TILE_DP
        return TILE_DP.minWithOrNull(compareBy<Int> { kotlin.math.abs(it - dp) }.thenBy { it }) ?: DEFAULT_TILE_DP
    }

    /**
     * The next level in [direction] (+1: bigger tiles, fewer columns; -1: smaller tiles, more columns) whose column count,
     * by [columnsOf] at the window's current width, differs from [tileDp]'s. Null at the end of the list or when no level
     * further on changes the count (the step is clamped).
     */
    fun next(tileDp: Int, direction: Int, columnsOf: (Int) -> Int): Int? {
        require(direction == 1 || direction == -1)
        val from = TILE_DP.indexOf(nearest(tileDp))
        val now = columnsOf(TILE_DP[from])
        var i = from + direction
        while (i in TILE_DP.indices) {
            val c = columnsOf(TILE_DP[i])
            if (c != now) return TILE_DP[i]
            i += direction
        }
        return null
    }

    /**
     * The aspect (width / height) a full-frame tile is given: the picture's own, 1:1 until it is known, held to 1:3 .. 3:1
     * so a panorama or a long screenshot does not make a tile many screens tall (it is drawn whole, letterboxed, inside).
     */
    fun shownAspect(aspect: Float?): Float {
        val a = aspect ?: return 1f
        if (a.isNaN() || a <= 0f) return 1f
        return a.coerceIn(MIN_ASPECT, MAX_ASPECT)
    }

    const val MIN_ASPECT: Float = 1f / 3f
    const val MAX_ASPECT: Float = 3f

    /**
     * A folder tile's aspect for a tile [tileWidthDp] wide: square in the square grid (its rows), and in full frame square up
     * to [FOLDER_MAX_HEIGHT_DP] tall, a band of that height beyond (a 400 dp square would fill a phone's screen, and two of
     * them its whole height in landscape).
     */
    fun folderAspect(tileWidthDp: Float, fullFrame: Boolean): Float =
        if (!fullFrame || tileWidthDp <= FOLDER_MAX_HEIGHT_DP) 1f else tileWidthDp / FOLDER_MAX_HEIGHT_DP

    const val FOLDER_MAX_HEIGHT_DP: Float = 140f

    /** The thumbnail size asked for a tile [tileWidthPx] wide: rounded up to 64 px so it survives a small change (D-T14-5). */
    fun thumbPx(tileWidthPx: Float): Int = kotlin.math.max(64, (kotlin.math.ceil(tileWidthPx / 64f) * 64f).toInt())

    /**
     * Whether a tile asking for [wantPx] loads a thumbnail when one asked for [heldPx] is held (null: none held). A full-frame
     * tile also loads when the one held was asked for a square crop ([heldFullFrame] false) and is narrower than 90% of the
     * tile (a portrait picture's thumbnail for a crop is narrow); one asked for full frame is never asked again at that size.
     */
    fun thumbNeedsLoad(heldPx: Int?, wantPx: Int, fullFrame: Boolean = false, heldFullFrame: Boolean = false, heldWidth: Int = Int.MAX_VALUE): Boolean =
        heldPx == null || heldPx < wantPx || (fullFrame && !heldFullFrame && heldWidth < wantPx * 0.9f)

    /**
     * The size asked of the documents provider for a tile [px] wide. Its thumbnails keep their aspect with the long side at
     * about the size asked (on the phone AVD 266x400 for 384, 400x600 for 576, from an 800x1200 picture), so a square crop
     * asks for px as 1.4.0 did, and a full-frame tile of a picture known to be portrait asks for its long side at px wide.
     */
    fun thumbRequest(px: Int, fullFrame: Boolean, aspect: Float?): Int =
        if (!fullFrame || aspect == null || aspect.isNaN() || aspect >= 1f) px
        else kotlin.math.ceil(px / aspect.coerceAtLeast(MIN_ASPECT)).toInt()

    /**
     * A second, bigger request when a full-frame thumbnail came narrower than its tile ([w] < 90% of [px]) and the provider
     * shrank it (its long side reached [asked]: else it gave the whole picture and there is no more); null otherwise.
     */
    /**
     * The size to scale a w x h thumbnail down to before it is kept, or null to keep it as it is. The provider samples by
     * whole steps, so a camera photo's thumbnail can come at nearly twice the size asked in each direction (a 3072x4080
     * portrait asked 1451 for a 1088 px full-frame tile: 1536x2040, 12 MB, two of them would fill the 32 MB cache). The side
     * the tile shows at [px] (the width in full frame, the short side for a square crop) is brought to px when it is over
     * 1.25 x px (the photo above: 1088x1445, 6 MB).
     */
    fun thumbShrink(px: Int, fullFrame: Boolean, w: Int, h: Int): Pair<Int, Int>? {
        if (w <= 0 || h <= 0 || px <= 0) return null
        val side = if (fullFrame) w else kotlin.math.min(w, h)
        if (side <= px * 1.25f) return null
        val k = px.toDouble() / side
        return kotlin.math.max(1, kotlin.math.round(w * k).toInt()) to kotlin.math.max(1, kotlin.math.round(h * k).toInt())
    }

    fun thumbRetry(px: Int, fullFrame: Boolean, asked: Int, w: Int, h: Int): Int? {
        if (!fullFrame || w <= 0 || h <= 0 || w >= px * 0.9f) return null
        if (kotlin.math.max(w, h) < asked) return null
        val want = kotlin.math.ceil(px.toDouble() * h / w).toInt().coerceAtMost(kotlin.math.ceil(px / MIN_ASPECT).toInt())
        return if (want > asked) want else null
    }
}

/**
 * The pinch's step rule: one step each time the fingers' span crosses a ratio of where the last step happened ([spread]
 * up, [squeeze] down), so a slow pinch steps live while the fingers move. A step that cannot be taken (the end of the
 * levels) moves the reference to the current span instead, so a pinch that turns back responds at once.
 */
internal class PinchSteps(private val spread: Float = SPREAD, private val squeeze: Float = SQUEEZE) {
    private var base = 0f

    /** The span (any unit) when two fingers come down, or when the fingers on the screen change. */
    fun start(span: Float) {
        base = span
    }

    /**
     * The steps for a new span: positive for spreading (bigger tiles), negative for pinching in. [tryStep] is asked once a
     * step (+1 or -1) and says whether it was taken.
     */
    fun update(span: Float, tryStep: (Int) -> Boolean): Int {
        if (!(base > 0f) || !(span > 0f)) {
            if (span > 0f) base = span
            return 0
        }
        var n = 0
        while (span >= base * spread) {
            if (tryStep(1)) {
                base *= spread
                n++
            } else {
                base = span
                break
            }
        }
        while (span <= base * squeeze) {
            if (tryStep(-1)) {
                base *= squeeze
                n--
            } else {
                base = span
                break
            }
        }
        return n
    }

    companion object {
        const val SPREAD: Float = 1.25f
        const val SQUEEZE: Float = 0.8f
    }
}

/**
 * Each picture's aspect (width / height, upright) once its thumbnail has been seen, by document id and modified time, so a
 * full-frame tile keeps its shape when the grid scrolls back or the level changes. Memory only, for the life of the
 * process, bounded in entries.
 */
internal class AspectMemory(private val maxEntries: Int = 20_000) {
    private val map = object : LinkedHashMap<String, Float>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(id: String, modified: Long): Float? = map[key(id, modified)]

    @Synchronized
    fun put(id: String, modified: Long, width: Int, height: Int) {
        if (width > 0 && height > 0) map[key(id, modified)] = width.toFloat() / height
    }

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun clear() = map.clear()

    private fun key(id: String, modified: Long) = "$id@$modified"
}

/**
 * Where an item is put after a step so the point under the fingers stays on it: its top moves so that the same fraction of
 * its height lies under [focalY] (container px) at its new height. Returns the item's new top in container px.
 */
internal fun anchoredTop(focalY: Float, itemTop: Float, itemHeight: Float, newHeight: Float): Float {
    val f = if (itemHeight > 0f) ((focalY - itemTop) / itemHeight).coerceIn(0f, 1f) else 0f
    return focalY - f * newHeight
}
