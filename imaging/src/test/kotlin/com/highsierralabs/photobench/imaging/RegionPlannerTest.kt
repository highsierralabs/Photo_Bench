package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Review 7, finding 10: the region renderer's memory bound for every input (pure planning, the reviewer's two inputs).
 * What is asserted is what the bands would decode ([RegionPlan.totalDecodePx], [RegionBand.Plan.heldPx]), not a timing.
 */
class RegionPlannerTest {
    private fun file(w: Int, h: Int, format: PictureFormat = PictureFormat.JPEG) =
        SourceRef.File("s/src-01.jpg", format, IntSize(w, h), 1, null, format.mimeType)

    private fun bands(doc: EditDoc, frameRect: RectD, scale: Double): Pair<RegionPlanner.Request, List<RegionBand>> {
        val req = RegionPlanner.request(doc, ToolFrame.OUTPUT, frameRect, scale)
        return req to RegionPlanner.fileBands(doc.source as SourceRef.File, req) { _, _ -> error("not decoded in a JVM test") }
    }

    private fun total(bands: List<RegionBand>): Long = bands.sumOf { b -> b.plan.parts.sumOf { it.totalDecodePx } }

    /** The bands cover the visible part of the bitmap exactly once (no gap, no overlap). */
    private fun assertTiles(req: RegionPlanner.Request, bands: List<RegionBand>) {
        val v = req.visible!!
        val l = floor(v.left).toInt(); val t = floor(v.top).toInt(); val r = ceil(v.right).toInt(); val b = ceil(v.bottom).toInt()
        val seen = HashSet<Long>()
        var covered = 0L
        for (band in bands) {
            for (y in max(t, band.top) until min(b, band.bottom)) for (x in max(l, band.left) until min(r, band.right)) {
                assertTrue("pixel ($x, $y) painted twice", seen.add(y.toLong() * 1_000_000 + x))
                covered++
            }
        }
        assertEquals("visible pixels painted", (r - l).toLong() * (b - t), covered)
    }

    @Test
    fun straightened45AtScale055IsTiledAndBounded() {
        // A 6144 x 8160 picture straightened 45 degrees with the automatic crop (T01's largest area: at 45 degrees a square of
        // side 6144 / sqrt 2 about the centre), shown at 0.55 in a landscape 2400 x 1080 Preview, centred.
        val src = file(6144, 8160)
        val half = 0.5 * 6144 / cos(Math.toRadians(45.0)) // 2172.2
        val crop = RectD(ceil(3072 - half), ceil(4080 - half), floor(3072 + half), floor(4080 + half))
        val doc = EditDoc(src, Geometry(0, false, 45.0, crop, true))
        val out = doc.outputPixelSize()
        val scale = 0.55
        val fw = 2400 / scale; val fh = 1080 / scale
        val frameRect = RectD(out.width / 2.0 - fw / 2, out.height / 2.0 - fh / 2, out.width / 2.0 + fw / 2, out.height / 2.0 + fh / 2)
        val (req, bands) = bands(doc, frameRect, scale)
        assertEquals(IntSize(2400, 1080), req.layout.size)
        val v = req.visible!!
        val footprint = v.width * v.height / (scale * scale) // source px the visible bitmap shows
        val decoded = total(bands)
        val held = bands.maxOf { it.plan.heldPx }
        println("REGION 45deg at 0.55 in 2400x1080: ${bands.size} bands, decoded $decoded px in all (footprint ${footprint.toLong()} px), at most $held px a band")
        assertTrue("a band holds $held px decoded", held <= RegionPlan.BAND_PX)
        assertTrue("decoded $decoded px in all for a footprint of ${footprint.toLong()} px", decoded <= 3.0 * footprint)
        // A straighten keeps the export's sample (1 at 0.55): the pixels stay the export's.
        assertTrue(bands.all { b -> b.plan.parts.all { it.sampleSize == 1 } })
        assertTiles(req, bands)
    }

    @Test
    fun unlockedResizeTo2400x1IsSampledCoarser() {
        // A 4000 x 12500 picture resized with the aspect unlocked to 2400 x 1, shown at actual size.
        val src = file(4000, 12500)
        val doc = EditDoc(src, Geometry.identity(src.size), 2400.0 / 4000, 1.0 / 12500)
        assertEquals(IntSize(2400, 1), doc.outputPixelSize())
        val (req, bands) = bands(doc, RectD(0.0, 0.0, 2400.0, 1.0), 1.0)
        val decoded = total(bands)
        val held = bands.maxOf { it.plan.heldPx }
        println("REGION 2400x1 from 4000x12500 at 1: ${bands.size} bands, decoded $decoded px in all, at most $held px a band, sample ${bands.minOf { b -> b.plan.parts.minOf { it.sampleSize } }}")
        assertTrue("a band holds $held px decoded", held <= RegionPlan.BAND_PX)
        assertTrue("decoded $decoded px in all for a 2400 px result (the source is ${src.size.pixels} px)", decoded <= RegionPlan.BAND_PX)
        assertTiles(req, bands)
    }

    @Test
    fun aUniformRequestKeepsTheExportsSample() {
        // The case the export's chain is built for: a screen at actual size and the whole picture at a phone's fit.
        val src = file(6144, 8160)
        val doc = EditDoc.unedited(src)
        val (_, screen) = bands(doc, RectD(1000.0, 2000.0, 2080.0, 4400.0), 1.0)
        assertTrue(screen.all { b -> b.plan.parts.all { it.sampleSize == 1 && it.halvings == 0 } })
        val fit = 2400.0 / 8160
        val (_, whole) = bands(doc, RectD.of(src.size), fit)
        val export = ReductionPlan.plan(src.size, PictureFormat.JPEG, fit)
        assertTrue(whole.all { b -> b.plan.parts.all { it.reduction == export.reduction && it.sampleSize == export.sampleSize } })
        // A 50 MP PNG at a landscape phone's fit (0.13): sample 1 and halvings, as the export (ED-1), however many px.
        val png = file(6144, 8160, PictureFormat.PNG)
        val (_, pngFit) = bands(EditDoc.unedited(png), RectD.of(png.size), 1080.0 / 8160)
        assertTrue(pngFit.all { b -> b.plan.parts.all { it.sampleSize == 1 } })
    }

    @Test
    fun fallbackIsBoundedOrRefused() {
        // The fallback (a picture the region decoder cannot open) decodes through a preview: a 50 MP HEIF at actual size
        // would decode all 50 MP; it is refused. At a phone's fit it decodes a sampled copy, within the bound.
        val heif = file(6144, 8160, PictureFormat.HEIF)
        val doc = EditDoc.unedited(heif)
        val near = RegionPlanner.fallbackDecodePx(doc, ToolFrame.OUTPUT, RectD(1000.0, 2000.0, 1300.0, 2300.0), 1.0)
        assertTrue("a 300 px loupe at 1 would decode $near px through the fallback", near > RegionPlanner.FALLBACK_PX)
        val fit = RegionPlanner.fallbackDecodePx(doc, ToolFrame.OUTPUT, RectD.of(heif.size), 2400.0 / 8160)
        assertTrue("the fit would decode $fit px through the fallback", fit <= RegionPlanner.FALLBACK_PX)
    }
}
