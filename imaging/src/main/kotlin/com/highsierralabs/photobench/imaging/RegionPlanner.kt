package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.contracts.RegionLayout
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import kotlin.math.max

/**
 * The region renderer's planning (M11, pure): where a request's bitmap sits, what of it the picture paints, and for a
 * single file the bands it is painted in, each with the part of the file it decodes. [AndroidImaging.renderRegion] runs
 * it; a JVM test runs it on any document without a device.
 */
internal object RegionPlanner {
    /** A request: its [layout], the map from source px to bitmap px, and the part of the bitmap the frame shows. */
    class Request(val layout: RegionLayout, val sourceToBitmap: Affine, val visible: RectD?)

    fun request(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): Request {
        val layout = RenderedRegion.layout(frameRect, scale)
        val sourceToFrame = if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)
        val sourceToBitmap = sourceToFrame then layout.frameToBitmap
        val bounds = RectD(0.0, 0.0, layout.size.width.toDouble(), layout.size.height.toDouble())
        val visible = if (frame == ToolFrame.OUTPUT) layout.frameToBitmap.mapRect(RectD.of(doc.outputPixelSize())).intersect(bounds) else bounds
        return Request(layout, sourceToBitmap, visible)
    }

    /**
     * The bands of a single-file request: each band's plan is the part of [src] its pixels show, decoded by [decode] when
     * the band is painted (a band that shows none of the picture paints an [EmptyPicture], so its marks still draw). Every
     * band decodes at one sample, [coarseSample]'s for the whole request, so bands meet without a seam.
     */
    fun fileBands(src: SourceRef.File, req: Request, decode: (RegionPlan, () -> Unit) -> PreparedPicture): List<RegionBand> {
        val inv = req.sourceToBitmap.inverse()
        val s = ReductionPlan.axisScale(req.sourceToBitmap)
        val v = req.visible
        val minSample = if (inv == null || v == null) 1
        else coarseSample(src.format, src.orientation, src.size, inv.mapRect(v), s, v.width * v.height)
        val planner = { seen: RectD ->
            val p = inv?.let { RegionPlan.of(src, it.mapRect(seen), s, minSample = minSample) }
            RegionBand.Plan(listOfNotNull(p)) { check -> if (p == null) EmptyPicture(src.size) else decode(p, check) }
        }
        return RegionBand.split(req.layout.size, req.visible, planner)
    }

    /**
     * How much more than the export's chain would decode for a uniform scale a request may decode before its sample is
     * raised (review 7, finding 10). 4 covers a straighten's bounding box (2 at 45 degrees) and the margins.
     */
    const val COARSE_SLACK: Double = 4.0

    /** The coarsest sample [coarseSample] gives. */
    const val MAX_COARSE_SAMPLE: Int = 256

    /**
     * The decoder's sample for a request's part [need] (upright px) of a file at [scale] (the larger axis, as the export),
     * painting [resultPx] result px: the export's own, unless the part would then decode more than max([RegionPlan.BAND_PX],
     * [COARSE_SLACK] x what a uniform scale decodes for that many result px), which happens only where one result pixel
     * spans far more source pixels across one axis than the other (a resize with the aspect unlocked); then doubled until
     * it does not (at most [MAX_COARSE_SAMPLE]). Such a request's pixels are coarser than the export's across its long axis.
     */
    fun coarseSample(format: PictureFormat, orientation: Int, upright: IntSize, need: RectD, scale: Double, resultPx: Double): Int {
        var p = RegionPlan.of(format, orientation, upright, need, scale) ?: return 1
        val d = scale * p.sampleSize // result px per decoded px across the larger axis
        val budget = max(RegionPlan.BAND_PX.toDouble(), COARSE_SLACK * resultPx / (d * d))
        var m = p.sampleSize
        while (p.totalDecodePx > budget && m < MAX_COARSE_SAMPLE) {
            m *= 2
            p = RegionPlan.of(format, orientation, upright, need, scale, minSample = m) ?: return m
        }
        return m
    }

    /** The most the fallback may decode at once (review 7, finding 10): the heavy lane's free size, 16 MP. */
    const val FALLBACK_PX: Long = Bitmaps.LANE_FREE_PX

    /**
     * What the fallback (the contract's default body, [com.highsierralabs.photobench.contracts.renderRegionByPainting])
     * decodes at once for this request: the preview it loads (its long side as that body computes it), for a file the
     * decode at the reduction chain's sample, for a join the composed preview plus its largest cell's decode.
     */
    fun fallbackDecodePx(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): Long {
        val layout = RenderedRegion.layout(frameRect, scale)
        val sourceToFrame = if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)
        val sourceLong = doc.sourceSize.longSide
        val needed = kotlin.math.ceil(sourceLong * sourceToFrame.meanScale * layout.scale - 1e-6)
        val longSide = if (needed.isFinite()) needed.toInt().coerceIn(1, kotlin.math.max(1, sourceLong)) else kotlin.math.max(1, sourceLong)
        val k = if (sourceLong <= 0) 1.0 else kotlin.math.min(1.0, longSide.toDouble() / sourceLong)
        return when (val src = doc.source) {
            is SourceRef.File -> sampledPx(src, k)
            is SourceRef.Join -> {
                val canvas = src.layout.canvas
                val pw = kotlin.math.max(1L, kotlin.math.round(canvas.width * k).toLong())
                val ph = kotlin.math.max(1L, kotlin.math.round(canvas.height * k).toLong())
                val cell = src.layout.cells.maxOfOrNull { p ->
                    val c = src.doc.cells.getOrNull(p.index)
                    if (c == null || p.dst.isEmpty || p.src.isEmpty) 0L
                    else sampledPx(c.source, ReductionPlan.axisScale(Affine.rectToRect(p.src, p.dst.toRectD()) then Affine.scale(k)))
                } ?: 0L
                pw * ph + cell
            }
        }
    }

    /** Decoded px of a whole file at [scale] by the reduction chain (before its halvings). */
    private fun sampledPx(ref: SourceRef.File, scale: Double): Long {
        val stored = OrientationMatrix.storedSize(ref.orientation, ref.size)
        val sample = ReductionPlan.plan(stored, ref.format, scale).sampleSize
        return ((stored.width + sample - 1) / sample).toLong() * ((stored.height + sample - 1) / sample)
    }
}
