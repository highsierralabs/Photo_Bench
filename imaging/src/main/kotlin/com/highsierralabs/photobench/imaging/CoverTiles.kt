package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.toMatrix
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef
import java.nio.IntBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One area's effect (v1.6, D-42): a small bitmap in the picture's own colour space and the map from its px to source px.
 * Never changed once made, and never recycled by hand: a canvas being drawn on another thread may still hold it.
 */
internal class CoverTile(
    val cover: Cover,
    val bitmap: Bitmap,
    val toSource: Affine,
    val smooth: Boolean,
    /** No see-through pixel: drawn over the picture it hides it. False where the picture itself is see-through. */
    val opaque: Boolean,
    /** The Solid areas that were painted into the picture it was made from (M13.4). */
    val solids: Solids,
)

/**
 * Every Solid area of one document state, in list order, by their whole values: what a tile depends on besides the picture and
 * its own area (M13.4, BL-7). All of them, near the tile or not: a key too broad costs a rebuild, one too narrow shows what
 * a Solid hides. The hash is worked out once, since the areas may hold long outlines and every tile's key holds this.
 */
internal class Solids(val covers: List<Cover>) {
    private val hash = covers.hashCode()
    override fun hashCode(): Int = hash
    override fun equals(other: Any?): Boolean = this === other || (other is Solids && hash == other.hash && covers == other.covers)

    companion object {
        fun of(doc: EditDoc): Solids = Solids(doc.covers.filter { it.effect is CoverEffect.Solid })
    }
}

/** The tiles of one document's areas that have a strength, in [CoverGeometry.paintOrder]. */
internal class TileSet(val tiles: List<CoverTile?>) {
    val allOpaque: Boolean get() = tiles.all { it == null || it.opaque }

    companion object {
        val NONE = TileSet(emptyList())
    }
}

/** A source reduced for the tiles: raw pixels (premultiplied, in [space]), and the map from level 0's px to source px. */
internal class CoverBase(val pyramid: Pyramid, val toSource: Affine, val space: ColorSpace)

/**
 * The effect tiles and where they come from (v1.6, M13, D-42). A tile is made from the **base**, the whole picture halved to
 * a long side of at most [BASE_LONG_SIDE] px by a power of two that the source's size alone decides (a join, whose preview
 * can have any scale: brought to exactly that long side), so the screen's preview and the export's own decode, which may
 * differ in size, give the same tile; never from what a region render has decoded. Into a copy of the base the document's
 * Solid areas are painted first ([SolidPaint], BL-7), so nothing a Solid hides is in any tile; the base itself is kept as the
 * picture alone. Tiles are kept by the source, the area's whole value and all the Solids': a changed strength, place, size or
 * turn, of the area or of any Solid, is another tile. Any thread.
 *
 * [forPaint] is the screen's: it makes what is missing from the preview in hand, with no I/O. [ensure] is the export's and
 * the region renderer's, called before their own decode. Both hand over the tiles themselves, so nothing the store drops
 * meanwhile is missed.
 */
internal class CoverTiles(private val loadPreview: suspend (SourceRef, Int) -> Preview) {
    /** [basis]: 0 for the source's own base; else the long side of a preview too small to give it, whose tiles stay apart. */
    private data class Key(val source: SourceRef, val basis: Int, val solids: Solids, val cover: Cover)
    private data class PaintedKey(val source: SourceRef, val basis: Int, val solids: Solids)

    private val tiles = CoverStore<Key, CoverTile>(Limits.COVER_TILE_STORE_MAX, Limits.COVER_TILE_STORE_BYTES) { it.bitmap.byteCount.toLong() }
    private val bases = CoverStore<SourceRef, CoverBase>(MAX_BASES, Long.MAX_VALUE) { 0L }

    /** Bases with a document's Solids painted in: dragging a blur beside a Solid paints them once, not on every frame. */
    private val painted = CoverStore<PaintedKey, CoverBase>(MAX_BASES, Long.MAX_VALUE) { 0L }

    private fun graded(doc: EditDoc): List<Cover> =
        if (doc.covers.isEmpty()) emptyList() else CoverGeometry.paintOrder(doc.covers).filter { it.effect is CoverEffect.Graded }

    /** An entry is null only when [preview] has been released and nothing was kept: there is no picture to show either. */
    fun forPaint(doc: EditDoc, preview: Preview): TileSet {
        val covers = graded(doc)
        if (covers.isEmpty()) return TileSet.NONE.also { tiles.trim(emptySet()) } // the last document may have needed more than the limits
        val solids = Solids.of(doc)
        val found = covers.map { tiles.get(Key(doc.source, 0, solids, it)) }
        if (null !in found) return TileSet(found).also { tiles.trim(covers.mapTo(HashSet()) { Key(doc.source, 0, solids, it) }) }
        var base = bases.get(doc.source)
        val basis = if (base != null) 0 else basisOf(doc.source, preview)
        val keys = covers.map { Key(doc.source, basis, solids, it) }
        val out = keys.mapIndexed { i, key ->
            found[i] ?: tiles.get(key) ?: run {
                val b = base ?: baseOf(doc.source, preview)?.also {
                    base = it
                    if (basis == 0) keepBase(doc.source, it)
                } ?: return@run null
                tileOf(key.cover, doc.sourceSize, withSolids(b, doc.source, basis, solids), solids).also { tiles.put(key, it) }
            }
        }
        tiles.trim(keys.toHashSet())
        return TileSet(out)
    }

    /** Every tile [doc] needs, or an exception. Decodes (a preview, released again) only when the source has no base here. */
    suspend fun ensure(doc: EditDoc): TileSet {
        val covers = graded(doc)
        if (covers.isEmpty()) return TileSet.NONE
        val solids = Solids.of(doc)
        val keys = covers.map { Key(doc.source, 0, solids, it) }
        var base = bases.get(doc.source)
        val out = keys.map { key ->
            tiles.get(key) ?: run {
                val b = base ?: loadBase(doc.source).also { base = it }
                tileOf(key.cover, doc.sourceSize, withSolids(b, doc.source, 0, solids), solids).also { tiles.put(key, it) }
            }
        }
        tiles.trim(keys.toHashSet())
        return TileSet(out)
    }

    private fun withSolids(base: CoverBase, source: SourceRef, basis: Int, solids: Solids): CoverBase {
        if (solids.covers.isEmpty()) return base
        val key = PaintedKey(source, basis, solids)
        return painted.get(key) ?: paintedBase(base, solids).also {
            painted.put(key, it)
            painted.trim(setOf(key))
        }
    }

    /** Forgets everything made from the stored file [key] (a new file may take a deleted one's name). */
    fun forget(key: String) {
        fun uses(s: SourceRef): Boolean = when (s) {
            is SourceRef.File -> s.key == key
            is SourceRef.Join -> s.doc.cells.any { it.source.key == key }
        }
        tiles.removeIf { uses(it.source) }
        bases.removeIf { uses(it) }
        painted.removeIf { uses(it.source) }
    }

    private fun keepBase(source: SourceRef, base: CoverBase) {
        bases.put(source, base)
        bases.trim(setOf(source))
    }

    private suspend fun loadBase(source: SourceRef): CoverBase {
        val p = loadPreview(source, Limits.PREVIEW_LONG_SIDE)
        try {
            return checkNotNull(baseOf(source, p)) { "a preview just loaded has no pixels" }.also { keepBase(source, it) }
        } finally {
            p.release()
        }
    }

    companion object {
        /**
         * The base's long side, px. The finest grid (the frost's grain, 1/400 of the long side) then still has at least 1.28
         * base px a cell.
         */
        const val BASE_LONG_SIDE: Int = 1024
        private const val MAX_BASES = 2

        private fun bitmapPicture(p: PreparedPicture): BitmapPicture? = (p as? FilePicture)?.bitmapPicture ?: p as? BitmapPicture

        /** 0 when [p] is fine enough for the source's own base, else its long side in px. */
        private fun basisOf(source: SourceRef, p: Preview): Int {
            val bp = bitmapPicture(p) ?: return 0 // drawn at the full preview size by baseOf
            val b = bp.bitmap ?: return 0
            val long = max(b.width, b.height)
            val enough = if (source is SourceRef.Join) BASE_LONG_SIDE else BASE_LONG_SIDE / 2 + 1
            return if (long >= enough || bp.bitmapToUpright.meanScale <= 1.0001) 0 else long
        }

        /** Null when [p] has been released. */
        fun baseOf(source: SourceRef, p: Preview): CoverBase? {
            val exact = source is SourceRef.Join
            val bp = bitmapPicture(p)
            if (bp != null) {
                val b = bp.bitmap ?: return null
                return if (b.isRecycled) null else baseOf(b, bp.bitmapToUpright, false, exact)
            }
            // A preview of another make: drawn once at the size a preview has.
            val s = p.sourceSize
            val k = min(1.0, Limits.PREVIEW_LONG_SIDE.toDouble() / max(1, s.longSide))
            val b = Bitmaps.create(max(1, (s.width * k).toInt()), max(1, (s.height * k).toInt()), true, Bitmaps.SRGB)
            val sx = b.width.toDouble() / s.width
            val sy = b.height.toDouble() / s.height
            val c = Canvas(b)
            p.draw(c, Affine.scale(sx, sy))
            c.setBitmap(null)
            return baseOf(b, Affine.scale(1 / sx, 1 / sy), true, exact)
        }

        /**
         * [bitmap] halved until its long side is within [BASE_LONG_SIDE], then every halving after that, read out. [exact]:
         * the last step to that long side is one filtered draw by less than 2 instead.
         */
        private fun baseOf(bitmap: Bitmap, bitmapToSource: Affine, owned: Boolean, exact: Boolean): CoverBase {
            var cur = bitmap
            var own = owned
            fun halve() {
                cur = Bitmaps.halve(cur, recycleSource = own)
                own = true
            }
            try {
                var toSource = bitmapToSource
                while (max(cur.width, cur.height) > BASE_LONG_SIDE) {
                    val long = max(cur.width, cur.height)
                    if (exact && long < 2 * BASE_LONG_SIDE) {
                        val k = BASE_LONG_SIDE.toDouble() / long
                        val next = Bitmaps.create(max(1, (cur.width * k).roundToInt()), max(1, (cur.height * k).roundToInt()), cur.hasAlpha(), Bitmaps.rgbSpace(cur))
                        val step = Affine.scale(next.width.toDouble() / cur.width, next.height.toDouble() / cur.height)
                        Canvas(next).apply { drawBitmap(cur, step.toMatrix(), Paint(Paint.FILTER_BITMAP_FLAG)); setBitmap(null) }
                        if (own) cur.recycle()
                        cur = next
                        own = true
                        toSource = step.inverse()!! then toSource
                    } else {
                        halve()
                        toSource = Affine.scale(2.0) then toSource
                    }
                }
                if (cur.config != Bitmap.Config.ARGB_8888) {
                    val copy = Bitmaps.create(cur.width, cur.height, cur.hasAlpha(), Bitmaps.rgbSpace(cur))
                    Canvas(copy).apply { drawBitmap(cur, 0f, 0f, null); setBitmap(null) }
                    if (own) cur.recycle()
                    cur = copy
                    own = true
                }
                val space = Bitmaps.rgbSpace(cur)
                val levels = ArrayList<Raster>()
                levels += read(cur)
                while (max(cur.width, cur.height) > SMALLEST_LEVEL) {
                    halve()
                    levels += read(cur)
                }
                return CoverBase(Pyramid(levels), toSource, space)
            } finally {
                if (own) cur.recycle()
            }
        }

        private const val SMALLEST_LEVEL = 8

        /** The bitmap's own bytes: getPixels would convert to sRGB and clip a wider gamut. */
        private fun read(b: Bitmap): Raster {
            val px = IntArray(b.width * b.height)
            b.copyPixelsToBuffer(IntBuffer.wrap(px))
            if (!b.hasAlpha()) for (i in px.indices) px[i] = px[i] or OPAQUE
            return Raster(b.width, b.height, px)
        }

        /** The alpha byte of a raw ARGB_8888 pixel (stored R, G, B, A) read as a little-endian Int, which every Android ABI is. */
        private const val OPAQUE: Int = -0x1000000

        /** A copy of [base] with [solids] painted in, each in its own colour as a canvas in the base's colour space gives it. */
        fun paintedBase(base: CoverBase, solids: Solids): CoverBase {
            val areas = solids.covers.map { SolidPaint.Solid(CoverGeometry.sourceOutline(it), pixelOf((it.effect as CoverEffect.Solid).colour, base.space)) }
            return CoverBase(SolidPaint.painted(base.pyramid, base.toSource.inverse()!!, areas), base.toSource, base.space)
        }

        private fun pixelOf(colour: Int, space: ColorSpace): Int {
            val b = Bitmaps.create(1, 1, false, space)
            Canvas(b).apply { drawPaint(Paint().apply { color = colour }); setBitmap(null) }
            return read(b).px[0].also { b.recycle() }
        }

        /** [base]: the one [solids] are painted into ([paintedBase]), or the picture's own when there are none. */
        fun tileOf(cover: Cover, source: IntSize, base: CoverBase, solids: Solids): CoverTile {
            val (grid, raster) = CoverGrid.build(cover, source, base.pyramid, base.toSource)
            val opaque = raster.px.all { it ushr 24 == 255 }
            val b = Bitmaps.create(raster.width, raster.height, !opaque, base.space)
            b.copyPixelsFromBuffer(IntBuffer.wrap(raster.px))
            return CoverTile(cover, b, grid.toSource(cover), cover.effect is CoverEffect.Gaussian, opaque, solids)
        }
    }
}
