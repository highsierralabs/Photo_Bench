package com.highsierralabs.photobench.imaging

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.contracts.Purpose
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/** A prepared picture the export can ask about before it allocates its output. */
internal interface ExportablePicture : PreparedPicture, Resampled {
    val hasAlpha: Boolean
    val colorSpace: ColorSpace
}

/** A single stored file (M1 to M3): prepare decodes it by the reduction chain for the scale. */
internal class FilePictureSource(private val ref: SourceRef.File, private val file: File) : PictureSource {
    override val size: IntSize get() = ref.size

    override suspend fun prepare(scale: Double, purpose: Purpose): PreparedPicture {
        val job = coroutineContext[Job]
        val stored = OrientationMatrix.storedSize(ref.orientation, ref.size)
        val decode = suspend {
            withContext(Dispatchers.Default) {
                Bitmaps.decodeReduced(file, ref, scale, purpose == Purpose.PREVIEW) { job?.ensureActive() }
            }
        }
        val pic = if (Bitmaps.needsLane(ref.format, stored, scale)) HeavyLane.run { decode() } else decode()
        return FilePicture(pic)
    }
}

/** Draws nothing (M11: a region that shows none of the picture still gets its marks). */
internal class EmptyPicture(override val sourceSize: IntSize) : PreparedPicture {
    override fun draw(canvas: Canvas, sourceToCanvas: Affine) = Unit
    override fun release() = Unit
}

/** Adds what the export asks to a decoded bitmap picture. */
internal class FilePicture(private val inner: BitmapPicture) : ExportablePicture, com.highsierralabs.photobench.contracts.Preview {
    override val sourceSize: IntSize get() = inner.sourceSize
    override val hasAlpha: Boolean get() = inner.hasAlpha
    override val colorSpace: ColorSpace get() = inner.colorSpace
    val bitmapPicture: BitmapPicture get() = inner
    override fun draw(canvas: Canvas, sourceToCanvas: Affine) = inner.draw(canvas, sourceToCanvas)
    override fun reach(sourceToCanvas: Affine): Double = inner.reach(sourceToCanvas)
    override fun release() = inner.release()
}

/**
 * A join as a picture (M5, D-04) without a flattened file. Its draw fills the join canvas with the background under the
 * matrix, then draws each [com.highsierralabs.photobench.core.model.CellPlacement] in order: that cell's file decoded at
 * the scale its dst needs under the matrix, its src rectangle drawn into its dst rectangle clipped to dst, and recycled
 * before the next cell; so an export holds its output and one cell. Cancellation is checked between cells.
 */
internal class JoinPictureSource(private val ref: SourceRef.Join, private val resolve: (SourceRef.File) -> File) : PictureSource {
    override val size: IntSize get() = ref.size

    override suspend fun prepare(scale: Double, purpose: Purpose): PreparedPicture {
        val job = coroutineContext[Job]
        val lazy = withContext(Dispatchers.IO) { JoinPicture(ref, resolve, commonSpace()) { job?.ensureActive() } }
        if (purpose == Purpose.EXPORT) return lazy
        // A preview: the cells composed once into one bitmap of the join at this scale.
        val canvasSize = ref.layout.canvas
        val k = minOf(1.0, scale)
        val pw = max(1, (canvasSize.width * k).roundToInt())
        val ph = max(1, (canvasSize.height * k).roundToInt())
        val toPreview = Affine.scale(pw.toDouble() / canvasSize.width, ph.toDouble() / canvasSize.height)
        val compose = suspend {
            withContext(Dispatchers.Default) {
                val b = Bitmaps.create(pw, ph, lazy.hasAlpha, lazy.colorSpace)
                try {
                    val c = Canvas(b)
                    lazy.draw(c, toPreview)
                    c.setBitmap(null)
                } catch (e: Throwable) {
                    b.recycle()
                    throw e
                }
                b.setHasMipMap(true)
                FilePicture(BitmapPicture(canvasSize, b, Affine.scale(canvasSize.width.toDouble() / pw, canvasSize.height.toDouble() / ph), lazy.reach(toPreview)))
            }
        }
        // A cell whose decode is full-size takes the heavy lane, as FilePictureSource does (review R11). A join export never
        // comes here (it returns lazy above, inside the export's own hold of the lane).
        return if (lazy.needsLane(toPreview)) HeavyLane.run { compose() } else compose()
    }

    /** The cells' common colour space (bounds decodes only), else sRGB (architecture.md §5). */
    fun commonSpace(): ColorSpace {
        var common: ColorSpace? = null
        for (p in ref.layout.cells) {
            val cell = ref.doc.cells.getOrNull(p.index) ?: continue
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(resolve(cell.source).path, o)
            val cs = o.outColorSpace?.takeIf { it.model == ColorSpace.Model.RGB } ?: Bitmaps.SRGB
            if (common == null) common = cs else if (common != cs) return Bitmaps.SRGB
        }
        return common ?: Bitmaps.SRGB
    }
}

/**
 * [regions] (M11, the region renderer): null draws every cell from its whole file (the export, the preview); otherwise,
 * keyed by the cell's position in `layout.cells`, the part of each visible cell's file to decode ([regionPlans]), and a
 * cell with no entry is not decoded (it is outside the region; the background is still drawn).
 */
internal class JoinPicture(
    private val ref: SourceRef.Join,
    private val resolve: (SourceRef.File) -> File,
    override val colorSpace: ColorSpace,
    private val regions: Map<Int, RegionPlan>? = null,
    private val check: () -> Unit,
) : ExportablePicture {
    override val sourceSize: IntSize get() = ref.size
    override val hasAlpha: Boolean get() = Argb.alpha(ref.doc.background) < 255
    @Volatile private var released = false
    private val background = Paint().apply { color = ref.doc.background; style = Paint.Style.FILL; isAntiAlias = false }

    override fun draw(canvas: Canvas, sourceToCanvas: Affine) {
        if (released) return
        val m = Bitmaps.scratch.get()!!
        val layout = ref.layout
        canvas.save()
        sourceToCanvas.copyInto(m)
        canvas.concat(m)
        canvas.drawRect(0f, 0f, layout.canvas.width.toFloat(), layout.canvas.height.toFloat(), background)
        canvas.restore()
        for ((pos, p) in layout.cells.withIndex()) {
            check()
            if (released) return
            val cell = ref.doc.cells.getOrNull(p.index) ?: continue
            if (p.dst.isEmpty || p.src.isEmpty) continue
            val cellToJoin = cellToJoin(p)
            val pic = if (regions == null) {
                Bitmaps.decodeReduced(resolve(cell.source), cell.source, cellScale(cellToJoin, sourceToCanvas), false, check)
            } else {
                val plan = regions[pos] ?: continue
                RegionDecode.decode(resolve(cell.source), cell.source, plan, check)
            }
            try {
                canvas.save()
                sourceToCanvas.copyInto(m)
                canvas.concat(m)
                canvas.clipRect(p.dst.left.toFloat(), p.dst.top.toFloat(), p.dst.right.toFloat(), p.dst.bottom.toFloat())
                pic.draw(canvas, cellToJoin)
                canvas.restore()
            } finally {
                pic.release()
            }
        }
    }

    override fun release() {
        released = true
    }

    /** The farthest of the cells': every band of a region must say the same, whichever cells it shows. */
    override fun reach(sourceToCanvas: Affine): Double = ref.layout.cells.withIndex().maxOfOrNull { (pos, p) ->
        val s = ref.doc.cells.getOrNull(p.index)?.source
        if (s == null || p.dst.isEmpty || p.src.isEmpty) return@maxOfOrNull 0.0
        val stored = OrientationMatrix.storedSize(s.orientation, s.size)
        val cellToCanvas = cellToJoin(p) then sourceToCanvas
        val r = max(ReductionPlan.plan(stored, s.format, ReductionPlan.axisScale(cellToCanvas)).reduction, regions?.get(pos)?.reduction ?: 1)
        Resampling.reach(Affine.scale(r.toDouble()) then OrientationMatrix.storedToUpright(s.orientation, stored) then cellToCanvas, Resampling.held(r))
    } ?: 0.0

    /** Whether any cell's decode under sourceToCanvas would be full-size (Bitmaps.needsLane at the scale draw uses). */
    fun needsLane(sourceToCanvas: Affine): Boolean = ref.layout.cells.any { p ->
        val cell = ref.doc.cells.getOrNull(p.index)
        if (cell == null || p.dst.isEmpty || p.src.isEmpty) return@any false
        val s = cell.source
        Bitmaps.needsLane(s.format, OrientationMatrix.storedSize(s.orientation, s.size), cellScale(cellToJoin(p), sourceToCanvas))
    }

    /**
     * M11: for each cell whose dst meets [visible] (canvas px) under [sourceToCanvas], the part of its file to decode: dst
     * and visible intersected, mapped back into the cell's upright px, inside its src; at the scale draw uses.
     */
    fun regionPlans(sourceToCanvas: Affine, visible: RectD, minSamples: Map<Int, Int> = emptyMap()): Map<Int, RegionPlan> {
        val out = HashMap<Int, RegionPlan>()
        for ((pos, p) in ref.layout.cells.withIndex()) {
            val cell = ref.doc.cells.getOrNull(p.index) ?: continue
            if (p.dst.isEmpty || p.src.isEmpty) continue
            val cellToCanvas = cellToJoin(p) then sourceToCanvas
            val seen = sourceToCanvas.mapRect(p.dst.toRectD()).intersect(visible) ?: continue
            val inv = cellToCanvas.inverse() ?: continue
            val need = inv.mapRect(seen).intersect(p.src) ?: continue
            RegionPlan.of(cell.source, need, ReductionPlan.axisScale(cellToCanvas), minSample = minSamples[pos] ?: 1)?.let { out[pos] = it }
        }
        return out
    }

    /**
     * Review 7, finding 10: each visible cell's sample for the whole request ([RegionPlanner.coarseSample] over its part
     * of [visible]), so every band decodes a cell at one sample.
     */
    fun coarseSamples(sourceToCanvas: Affine, visible: RectD): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        for ((pos, p) in ref.layout.cells.withIndex()) {
            val cell = ref.doc.cells.getOrNull(p.index) ?: continue
            if (p.dst.isEmpty || p.src.isEmpty) continue
            val cellToCanvas = cellToJoin(p) then sourceToCanvas
            val seen = sourceToCanvas.mapRect(p.dst.toRectD()).intersect(visible) ?: continue
            val inv = cellToCanvas.inverse() ?: continue
            val need = inv.mapRect(seen).intersect(p.src) ?: continue
            val s = cell.source
            out[pos] = RegionPlanner.coarseSample(s.format, s.orientation, s.size, need, ReductionPlan.axisScale(cellToCanvas), seen.width * seen.height)
        }
        return out
    }

    private fun cellToJoin(p: com.highsierralabs.photobench.core.model.CellPlacement): Affine = Affine.rectToRect(p.src, p.dst.toRectD())

    private fun cellScale(cellToJoin: Affine, sourceToCanvas: Affine): Double = ReductionPlan.axisScale(cellToJoin then sourceToCanvas)
}
