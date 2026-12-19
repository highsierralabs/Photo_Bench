package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M11: what the region renderer decodes of a stored file (pure). */
class RegionPlanTest {
    private val big = IntSize(8160, 6120)

    @Test
    fun screenRegionAtActualSizeIsTheRegionPlusAMargin() {
        val need = RectD(1000.3, 2000.0, 2080.3, 4400.0) // 1080 x 2400 upright px, scale 1
        val p = RegionPlan.of(PictureFormat.JPEG, 1, big, need, 1.0)!!
        assertEquals(1, p.sampleSize); assertEquals(0, p.halvings)
        assertEquals(1, p.stripCount)
        // Grown by 2 px, aligned outward to 16 (JPEG blocks).
        assertEquals(IntRect(992, 1984, 2096, 4416), p.rect)
        assertTrue(p.totalDecodePx <= 1.1 * 1080 * 2400)
    }

    @Test
    fun alignedToTheReductionAndInsideThePicture() {
        for (scale in listOf(0.7, 0.4, 0.2, 0.1, 0.03)) {
            for (format in listOf(PictureFormat.JPEG, PictureFormat.PNG)) {
                val need = RectD(-50.0, 333.0, 5000.5, 9000.0)
                val p = RegionPlan.of(format, 1, big, need, scale)!!
                val r = p.reduction
                val align = if (format == PictureFormat.JPEG) maxOf(r, 16) else r
                assertTrue("$format $scale ${p.rect}", p.rect.left % align == 0 && p.rect.top % align == 0)
                assertTrue(p.rect.right == big.width || p.rect.right % align == 0)
                assertTrue(p.rect.bottom == big.height || p.rect.bottom % align == 0)
                assertTrue(p.rect.left >= 0 && p.rect.top >= 0 && p.rect.right <= big.width && p.rect.bottom <= big.height)
                // The needed part (inside the picture) is covered, with its margin.
                val m = RegionPlan.MARGIN_REDUCED_PX * r
                assertTrue(p.rect.left <= maxOf(0, -50 - m) && p.rect.top <= 333 - m)
                assertTrue(p.rect.right >= minOf(big.width, 5001 + m) && p.rect.bottom == big.height)
            }
        }
    }

    @Test
    fun stripsAreWholeBlocksWithinTheBudget() {
        val p = RegionPlan.of(PictureFormat.PNG, 1, big, RectD.of(big), 0.1)!!
        assertEquals(1, p.sampleSize)
        assertTrue(p.halvings >= 1)
        assertEquals(0, p.stripRows % p.reduction)
        assertTrue("one strip ${p.largestDecodePx} px", p.largestDecodePx <= RegionPlan.STRIP_PX)
        assertTrue(p.stripCount > 1)
        // The strips tile the rectangle with no gap or overlap.
        var top = p.rect.top
        for (i in 0 until p.stripCount) {
            val s = p.strip(i)
            assertEquals(top, s.top); assertEquals(p.rect.left, s.left); assertEquals(p.rect.right, s.right)
            top = s.bottom
        }
        assertEquals(p.rect.bottom, top)
        assertEquals(p.rect.width.toLong() * p.rect.height, p.totalDecodePx)
    }

    @Test
    fun jpegAtFitIsSampledByEight() {
        val p = RegionPlan.of(PictureFormat.JPEG, 1, big, RectD.of(big), 2400.0 / 8160)!!
        assertEquals(2, p.sampleSize) // 0.294: the largest power of two not above 1 / s
        val fit = RegionPlan.of(PictureFormat.JPEG, 1, big, RectD.of(big), 0.1)!!
        assertEquals(8, fit.sampleSize)
        assertTrue(fit.totalDecodePx <= big.pixels / 64 + 4096)
    }

    @Test
    fun orientationMapsTheUprightPartToStoredPx() {
        // Orientation 6 (90 clockwise): upright 6120 x 8160 from stored 8160 x 6120; upright (x, y) <- stored (y, sh - x).
        val upright = big.swapped()
        val need = RectD(100.0, 200.0, 300.0, 600.0)
        val p = RegionPlan.of(PictureFormat.PNG, 6, upright, need, 1.0)!!
        assertEquals(big, p.stored)
        // Stored x is upright y (200..600), stored y is sh - upright x (6120-300 .. 6120-100), each grown by 2.
        assertEquals(IntRect(198, 5818, 602, 6022), p.rect)
    }

    @Test
    fun largeRequestsAreCutIntoBandsWithinTheBudget() {
        // The whole 50 MP picture at 0.58 (Preview's whole picture at MAX_SIDE): no halving, so one plan would hold it all.
        val s = 0.58
        val size = IntSize((8160 * s).toInt(), (6120 * s).toInt())
        val whole = RegionPlan.of(PictureFormat.JPEG, 1, big, RectD.of(big), s)!!
        assertEquals(0, whole.halvings)
        assertTrue(whole.heldPx > RegionPlan.BAND_PX)
        val planner = { seen: RectD ->
            val need = RectD(seen.left / s, seen.top / s, seen.right / s, seen.bottom / s)
            RegionBand.Plan(listOfNotNull(RegionPlan.of(PictureFormat.JPEG, 1, big, need, s))) { error("not drawn in a JVM test") }
        }
        val visible = RectD(0.0, 10.5, size.width.toDouble(), size.height - 3.0)
        val bands = RegionBand.split(size, visible, planner)
        assertTrue("${bands.size} bands", bands.size > 1)
        for (b in bands) assertTrue("$b", b.plan.heldPx <= RegionPlan.BAND_PX)
        // Whole pixels, no overlap, covering the visible rows (since review 7 bands are cut across columns too).
        assertTrue(bands.minOf { it.top } <= 10 && bands.maxOf { it.bottom } >= size.height - 3)
        for (i in bands.indices) for (j in i + 1 until bands.size) {
            val a = bands[i]; val b = bands[j]
            assertTrue("$a overlaps $b", a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top)
        }
        val rowsCovered = bands.sumOf { (minOf(it.bottom, size.height - 3) - maxOf(it.top, 10)).coerceAtLeast(0).toLong() * (it.right - it.left) }
        assertEquals(size.width.toLong() * (size.height - 3 - 10), rowsCovered)
        // A small request is one band; nothing visible is no band.
        assertEquals(1, RegionBand.split(IntSize(1080, 2400), RectD(0.0, 0.0, 1080.0, 2400.0), { seen: RectD ->
            RegionBand.Plan(listOfNotNull(RegionPlan.of(PictureFormat.JPEG, 1, big, seen, 1.0))) { error("unused") }
        }).size)
        assertTrue(RegionBand.split(size, null, planner).isEmpty())
    }

    @Test
    fun aPartOutsideThePictureIsNull() {
        assertNull(RegionPlan.of(PictureFormat.JPEG, 1, big, RectD(9000.0, 0.0, 9500.0, 100.0), 1.0))
        assertNull(RegionPlan.of(PictureFormat.JPEG, 1, big, RectD(-500.0, -500.0, -10.0, -10.0), 1.0))
    }
}
