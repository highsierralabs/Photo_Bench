package com.highsierralabs.photobench.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputPlan
import com.highsierralabs.photobench.contracts.PictureSource
import com.highsierralabs.photobench.contracts.PreparedPicture
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.Purpose
import com.highsierralabs.photobench.contracts.RegionLayout
import com.highsierralabs.photobench.contracts.RenderedRegion
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.renderRegionByPainting
import kotlinx.coroutines.Job
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * T04's [Imaging] (T00 §4.4.3). One per process from [ImagingFactory]; the heavy lane is process-wide. BitmapFactory is the
 * one decoder, so EXIF orientation is applied once, here, from SourceRef.File.orientation.
 */
internal class AndroidImaging(
    private val context: Context,
    private val markPainter: MarkPainter,
    stripper: MetadataStripper,
    private val sessions: SessionStore,
    exportDir: File,
) : Imaging {
    private val exporter = Exporter(this, stripper, exportDir)
    private val coverTiles = CoverTiles(::loadPreview)
    private val coverPainter = CoverPainter()

    // ------------------------------------------------------------------ open

    override suspend fun open(uri: Uri, session: SessionId): OpenResult = withContext(Dispatchers.IO) { openNow(uri, session) }

    private suspend fun openNow(uri: Uri, session: SessionId): OpenResult {
        val cr = context.contentResolver
        val senderMime = runCatching { cr.getType(uri) }.getOrNull()
        val displayName = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.getOrNull()
        val input: InputStream = try {
            cr.openInputStream(uri)
        } catch (e: Exception) {
            null
        } ?: return OpenResult.Unreadable("the picture could not be opened; the app that sent it may have withdrawn access")
        var copy: File? = null
        try {
            input.use { s ->
                val head = ByteArray(32)
                var n = 0
                while (n < head.size) {
                    val r = s.read(head, n, head.size - n)
                    if (r < 0) break
                    n += r
                }
                val format = PictureFormat.sniff(head.copyOf(n))
                if (format == PictureFormat.OTHER) return OpenResult.Unsupported(senderMime, PictureFormat.OTHER, false)
                val f = newSourceFile(sessions.folder(session), extensionOf(format))
                copy = f
                FileOutputStream(f).use { out ->
                    out.write(head, 0, n)
                    val buf = ByteArray(COPY_BUFFER)
                    while (true) {
                        coroutineContext.ensureActive()
                        val r = s.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                    }
                }
                val stored = Bitmaps.storedBounds(f)
                if (stored.isEmpty) {
                    f.delete()
                    copy = null
                    return if (format == PictureFormat.HEIF) OpenResult.Unsupported(senderMime, PictureFormat.HEIF, true)
                    else OpenResult.Unreadable("the picture's data could not be decoded")
                }
                val orientation = OrientationMatrix.normalize(
                    runCatching { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrNull(),
                )
                val key = session.value + "/" + f.name
                coverTiles.forget(key)
                val ref = SourceRef.File(key, format, OrientationMatrix.uprightSize(orientation, stored), orientation, displayName, format.mimeType)
                copy = null // kept
                return OpenResult.Opened(ref, f.length())
            }
        } catch (e: IOException) {
            return OpenResult.Unreadable("the picture could not be read")
        } catch (e: SecurityException) {
            return OpenResult.Unreadable("the picture could not be read; access was refused")
        } finally {
            copy?.delete()
        }
    }

    private fun extensionOf(f: PictureFormat) = when (f) {
        PictureFormat.JPEG -> "jpg"
        PictureFormat.PNG -> "png"
        PictureFormat.WEBP -> "webp"
        PictureFormat.HEIF -> "heic"
        PictureFormat.OTHER -> "bin"
    }

    private fun newSourceFile(dir: File, ext: String): File {
        dir.mkdirs()
        var i = (dir.list()?.count { it.startsWith("src-") } ?: 0) + 1
        while (true) {
            val f = File(dir, "src-%02d.%s".format(i, ext))
            if (f.createNewFile()) return f
            i++
        }
    }

    // ------------------------------------------------------------------ files and sources

    /** The stored copy of ref under the session root. */
    fun fileOf(ref: SourceRef.File): File {
        require(ref.key.split('/').none { it == ".." || it.isEmpty() }) { "a source key is a relative path" }
        return File(sessions.root, ref.key)
    }

    override fun openInput(ref: SourceRef.File): InputStream = FileInputStream(fileOf(ref))

    override suspend fun source(ref: SourceRef): PictureSource = sourceOf(ref)

    fun sourceOf(ref: SourceRef): PictureSource = when (ref) {
        is SourceRef.File -> FilePictureSource(ref, fileOf(ref))
        is SourceRef.Join -> JoinPictureSource(ref, ::fileOf)
    }

    override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview {
        val long = source.size.longSide
        val scale = if (long <= 0) 1.0 else min(1.0, max(1, maxLongSide).toDouble() / long)
        return sourceOf(source).prepare(scale, Purpose.PREVIEW) as Preview
    }

    // ------------------------------------------------------------------ the painter (D-01)

    override fun paint(canvas: Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine) =
        paintDoc(canvas, doc, preview, coverTiles.forPaint(doc, preview), frame, frameToCanvas, transparentCanvas = false, forFile = false)

    /**
     * Every effect tile [doc] needs (v1.6), made or found before the caller's own decode: the export and the region renderer
     * hand them to [paintDoc], which has no way to make one from the picture it is given.
     */
    suspend fun ensureTiles(doc: EditDoc): TileSet = withContext(Dispatchers.Default) { coverTiles.ensure(doc) }

    /**
     * The one painter, for the screen (a preview) and the export (a full-resolution prepared picture): the picture, the
     * areas from [tiles] and the Solid ones above them (D-43), the marks. [transparentCanvas]: the canvas holds nothing yet
     * where the frame lies. A see-through tile (of a see-through picture) must take the picture's place, not lie over it; on
     * a canvas that already holds a backdrop that needs a layer. [forFile]: the picture is on its way to a saved file, where a
     * Solid also covers the px beside it that the resampling mixed something hidden into (M13.7). The screen and a region draw it
     * at its outline: they must never show more covered than the file covers.
     */
    fun paintDoc(
        canvas: Canvas, doc: EditDoc, picture: PreparedPicture, tiles: TileSet, frame: ToolFrame, frameToCanvas: Affine, transparentCanvas: Boolean,
        forFile: Boolean,
    ) {
        val sourceToFrame = if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)
        val sourceToCanvas = sourceToFrame then frameToCanvas
        val saved = canvas.save()
        if (frame == ToolFrame.OUTPUT) {
            val m = Bitmaps.scratch.get()!!
            val out = doc.outputPixelSize()
            frameToCanvas.copyInto(m)
            canvas.concat(m)
            canvas.clipRect(0f, 0f, out.width.toFloat(), out.height.toFloat())
            val inv = frameToCanvas.inverse()
            if (inv != null) {
                inv.copyInto(m)
                canvas.concat(m)
            }
        }
        val replacing = !tiles.allOpaque
        val layer = if (replacing && !transparentCanvas) canvas.saveLayer(null, null) else -1
        picture.draw(canvas, sourceToCanvas)
        coverPainter.drawGraded(canvas, doc, tiles, sourceToCanvas, replacing)
        if (layer >= 0) canvas.restoreToCount(layer)
        coverPainter.drawSolid(canvas, doc, sourceToCanvas, if (forFile) (picture as? Resampled)?.reach(sourceToCanvas) ?: 0.0 else 0.0)
        markPainter.draw(canvas, doc.marks, sourceToCanvas)
        canvas.restoreToCount(saved)
    }

    // ------------------------------------------------------------------ the region renderer (M11, ED-10, ED-11)

    /**
     * T00's contract (KDoc on [Imaging.renderRegion]) with region decodes: the part of the source (or of each join cell)
     * the bitmap shows, at the export's reduction chain for the scale ([RegionPlan], [RegionDecode]), drawn by [paintDoc]
     * under the layout's frame-to-bitmap map, so the pixels are the export's for that rectangle (D-01). No scale cap here:
     * the caller caps (T00's KDoc). The heavy lane only when one decoded strip would pass [Bitmaps.LANE_FREE_PX]. A file the
     * platform's region decoder cannot open falls back to the contract's default body (a known limit, plan §10) only when
     * that body's decode stays within [RegionPlanner.FALLBACK_PX]; otherwise the call fails with [RegionRefused] (review 7,
     * finding 10). The areas' tiles (v1.6) are made sure of first, from a reduced copy of the whole source, never from a
     * band's decode. A region built for a caller that is cancelled before it receives it is released here (finding 11).
     */
    override suspend fun renderRegion(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion {
        val made = java.util.concurrent.atomic.AtomicReference<RenderedRegion?>(null)
        try {
            val r = renderRegionNow(doc, frame, frameRect, scale, made)
            made.set(null) // delivered: no suspension between here and the caller
            return r
        } catch (t: Throwable) {
            // A result discarded on its way back across a dispatcher boundary (the caller cancelled) or any failure after
            // it was built: nobody else will release it.
            made.getAndSet(null)?.release()
            throw t
        }
    }

    private suspend fun renderRegionNow(
        doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double, made: java.util.concurrent.atomic.AtomicReference<RenderedRegion?>,
    ): RenderedRegion {
        val req = RegionPlanner.request(doc, frame, frameRect, scale)
        val layout = req.layout
        val sourceToBitmap = req.sourceToBitmap
        val visible = req.visible
        return try {
            withContext(Dispatchers.IO) {
                val tiles = ensureTiles(doc)
                val src = doc.source
                val space: android.graphics.ColorSpace
                val bands: List<RegionBand>
                when (src) {
                    is SourceRef.File -> {
                        space = Bitmaps.storedColorSpace(fileOf(src))
                        bands = RegionPlanner.fileBands(src, req) { p, check -> RegionDecode.decode(fileOf(src), src, p, check) }
                    }
                    is SourceRef.Join -> {
                        space = JoinPictureSource(src, ::fileOf).commonSpace()
                        val probe = JoinPicture(src, ::fileOf, space) {}
                        val samples = if (visible == null) emptyMap() else probe.coarseSamples(sourceToBitmap, visible)
                        val planner = { seen: RectD ->
                            // Each visible cell's part (a cell outside the band has no plan and is not decoded).
                            val plans = probe.regionPlans(sourceToBitmap, seen, samples)
                            RegionBand.Plan(plans.values.toList()) { check -> JoinPicture(src, ::fileOf, space, plans, check) }
                        }
                        bands = RegionBand.split(layout.size, visible, planner)
                    }
                }
                val work = suspend { renderBands(doc, tiles, frame, layout, space, bands, made) }
                if (bands.any { it.plan.heldPx > Bitmaps.LANE_FREE_PX }) HeavyLane.run { work() } else work()
            }
        } catch (e: RegionUnsupported) {
            if (RegionPlanner.fallbackDecodePx(doc, frame, frameRect, scale) > RegionPlanner.FALLBACK_PX) {
                android.util.Log.w("PhotoBench", "region decode unavailable for this picture; the request is too large for a preview")
                throw RegionRefused(e)
            }
            android.util.Log.w("PhotoBench", "region decode unavailable for this picture; rendering the region from a preview")
            renderRegionByPainting(doc, frame, frameRect, scale)
        }
    }

    /**
     * A fresh transparent bitmap of the layout, painted band by band by [paintDoc] (each band clipped to its own rows, with
     * the picture its plan builds, released before the next), so only one band's decode is held at once; freed on failure.
     */
    private suspend fun renderBands(
        doc: EditDoc, tiles: TileSet, frame: ToolFrame, layout: RegionLayout, space: android.graphics.ColorSpace, bands: List<RegionBand>,
        made: java.util.concurrent.atomic.AtomicReference<RenderedRegion?>,
    ): RenderedRegion =
        withContext(Dispatchers.Default) {
            val job = coroutineContext[Job]
            val check: () -> Unit = { job?.ensureActive() }
            var bitmap: Bitmap? = null
            try {
                check()
                val b = Bitmaps.create(layout.size.width, layout.size.height, true, space)
                bitmap = b
                val c = Canvas(b)
                try {
                    for (band in bands) {
                        check()
                        val p = band.plan.make(check)
                        try {
                            val saved = c.save()
                            c.clipRect(band.left, band.top, band.right, band.bottom)
                            paintDoc(c, doc, p, tiles, frame, layout.frameToBitmap, transparentCanvas = true, forFile = false)
                            c.restoreToCount(saved)
                        } finally {
                            p.release()
                        }
                    }
                } finally {
                    c.setBitmap(null)
                }
                check()
                RenderedRegion(b, frame, layout.frameRect, layout.scale).also {
                    made.set(it)
                    bitmap = null
                    RegionDecodeLog.built?.invoke(it)
                }
            } finally {
                bitmap?.recycle()
            }
        }

    private fun sourceToFrame(doc: EditDoc, frame: ToolFrame): Affine =
        if (frame == ToolFrame.OUTPUT) doc.sourceToOutput() else doc.geometry.sourceToTurned(doc.sourceSize)

    override fun plan(doc: EditDoc): OutputPlan = OutputPlans.of(doc)

    override suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit): ExportResult =
        exporter.export(doc, request, onProgress)

    // ------------------------------------------------------------------ pixel grids (T07)

    override suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels = withContext(Dispatchers.Default) {
        val up = ref.size
        val scale = min(1.0, max(1, maxLongSide).toDouble() / up.longSide)
        val w = max(1, (up.width * scale).roundToInt())
        val h = max(1, (up.height * scale).roundToInt())
        val pic = sourceOf(ref).prepare(scale, Purpose.EXPORT)
        val out = Bitmaps.create(w, h, true, Bitmaps.SRGB)
        try {
            val c = Canvas(out)
            pic.draw(c, Affine.scale(w.toDouble() / up.width, h.toDouble() / up.height))
            c.setBitmap(null)
            pic.release()
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            Pixels(w, h, px, up)
        } finally {
            pic.release()
            out.recycle()
        }
    }

    override suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels {
        val up = ref.size
        val r = IntRect(
            uprightRect.left.coerceIn(0, up.width), uprightRect.top.coerceIn(0, up.height),
            uprightRect.right.coerceIn(0, up.width), uprightRect.bottom.coerceIn(0, up.height),
        )
        require(!r.isEmpty) { "the region is empty inside the picture" }
        val work = suspend { withContext(Dispatchers.Default) { regionNow(ref, r) } }
        return if (r.width.toLong() * r.height > Bitmaps.LANE_FREE_PX) HeavyLane.run { work() } else work()
    }

    private fun regionNow(ref: SourceRef.File, r: IntRect): Pixels {
        val stored = OrientationMatrix.storedSize(ref.orientation, ref.size)
        val toStored = OrientationMatrix.uprightToStored(ref.orientation, stored)
        val sr = toStored.mapRect(r.toRectD())
        val rect = Rect(sr.left.roundToInt(), sr.top.roundToInt(), sr.right.roundToInt(), sr.bottom.roundToInt())
        val path = fileOf(ref).path
        val decoder = if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(path)
        else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(path, false)
        val region = try {
            decoder.decodeRegion(rect, android.graphics.BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
                ?: throw IOException("the region could not be decoded")
        } finally {
            decoder.recycle()
        }
        Bitmaps.dropGainmap(region)
        val out = Bitmaps.create(r.width, r.height, true, Bitmaps.SRGB)
        try {
            val map = Affine.translate(rect.left.toDouble(), rect.top.toDouble()) then
                OrientationMatrix.storedToUpright(ref.orientation, stored) then
                Affine.translate(-r.left.toDouble(), -r.top.toDouble())
            val c = Canvas(out)
            c.drawBitmap(region, map.toAndroid(), Paint())
            c.setBitmap(null)
            region.recycle()
            val px = IntArray(r.width * r.height)
            out.getPixels(px, 0, r.width, 0, 0, r.width, r.height)
            return Pixels(r.width, r.height, px, ref.size)
        } finally {
            region.recycle()
            out.recycle()
        }
    }

    private fun Affine.toAndroid(): android.graphics.Matrix = android.graphics.Matrix().also { copyInto(it) }

    /** Whether the output rectangle reaches outside the picture (blank corners): the PNG then needs alpha. */
    fun leavesBlank(doc: EditDoc): Boolean {
        val inv = doc.sourceToOutput().inverse() ?: return true
        val out = RectD.of(doc.outputPixelSize())
        val w = doc.sourceSize.width + 0.5
        val h = doc.sourceSize.height + 0.5
        val xs = doubleArrayOf(out.left, out.right, out.right, out.left)
        val ys = doubleArrayOf(out.top, out.top, out.bottom, out.bottom)
        for (i in 0 until 4) {
            val x = inv.mapX(xs[i], ys[i])
            val y = inv.mapY(xs[i], ys[i])
            if (x < -0.5 || y < -0.5 || x > w || y > h) return true
        }
        return false
    }

    companion object {
        const val COPY_BUFFER: Int = 1 shl 16
    }
}
