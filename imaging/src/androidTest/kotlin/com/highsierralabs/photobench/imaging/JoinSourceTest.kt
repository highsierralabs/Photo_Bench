package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JN-1, JN-3, JN-4 (1 of 3 with T07's): a join drawn as a picture source puts each cell's src rectangle into its dst
 * rectangle, clipped there, over the background, at the layout's canvas size. Layouts are made by hand (T03 computes the
 * real ones). Planted fault: each cell's whole picture drawn into dst, ignoring src.
 */
@RunWith(AndroidJUnit4::class)
class JoinSourceTest {
    private val ctx get() = T04.ctx
    private val magenta = 0xFFFF00FF.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private suspend fun open(parts: ImagingParts, session: SessionId, name: String, b: Bitmap): SourceRef.File {
        val r = parts.imaging.open(FixtureUris.png(ctx, name, b).uri, session) as OpenResult.Opened
        b.recycle()
        return r.ref
    }

    private suspend fun export(parts: ImagingParts, doc: JoinDoc, layout: JoinLayout): Bitmap {
        val e = T04.encoded(parts.imaging.export(EditDoc.unedited(SourceRef.Join(doc, layout)), ExportRequest.Quality(OutputFormat.PNG)))
        val b = SavedFiles.decode(e.file.file)
        e.file.delete()
        assertEquals("canvas size", layout.canvas, IntSize(b.width, b.height))
        return b
    }

    private fun at(b: Bitmap, x: Int, y: Int, want: Int, what: String) {
        val got = PixelProbe.colourAt(b, x, y)
        assertTrue("$what at ($x, $y): %08x, expected %08x".format(got, want), PixelProbe.matches(got, want, 6))
    }

    /** The cell colour at dst's centre, and not 2 px outside any of its edges (inside the canvas). */
    private fun cellIn(b: Bitmap, dst: IntRect, colour: Int, what: String) {
        at(b, (dst.left + dst.right) / 2, (dst.top + dst.bottom) / 2, colour, what)
        val cx = (dst.left + dst.right) / 2; val cy = (dst.top + dst.bottom) / 2
        for ((x, y) in listOf(dst.left - 2 to cy, dst.right + 1 to cy, cx to dst.top - 2, cx to dst.bottom + 1)) {
            if (x < 0 || y < 0 || x >= b.width || y >= b.height) continue
            assertFalse("$what spills to ($x, $y)", PixelProbe.matches(PixelProbe.colourAt(b, x, y), colour, 6))
        }
    }

    @Test
    fun cellsLandInTheirRectangles() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val red = open(parts, session, "red.png", TestPictures.colourCard(300, 200, TestPictures.RED))
            val green = open(parts, session, "green.png", TestPictures.colourCard(200, 400, TestPictures.GREEN))
            val blue = open(parts, session, "blue.png", TestPictures.colourCard(300, 300, TestPictures.BLUE))
            val yellow = open(parts, session, "yellow.png", TestPictures.colourCard(400, 200, TestPictures.YELLOW))

            // 1. A row of three with a 20 px gap, common height 200 (green scaled to 100 x 200), white background.
            run {
                val dsts = listOf(IntRect(0, 0, 300, 200), IntRect(320, 0, 420, 200), IntRect(440, 0, 740, 200))
                val refs = listOf(red, green, blue)
                val cells = refs.mapIndexed { i, r -> JoinCell("r$i", r) }
                val placements = refs.mapIndexed { i, r -> CellPlacement(i, "r$i", dsts[i], dsts[i], RectD.of(r.size)) }
                val doc = JoinDoc(cells, JoinGrid(1, 3), GridMode.FILL, gap = 20, background = white)
                val layout = JoinLayout(IntSize(740, 200), IntSize(740, 200), 1.0, false, placements, emptyList())
                val b = export(parts, doc, layout)
                listOf(TestPictures.RED, TestPictures.GREEN, TestPictures.BLUE).forEachIndexed { i, c -> cellIn(b, dsts[i], c, "row cell $i") }
                at(b, 310, 100, white, "row gap 1"); at(b, 430, 100, white, "row gap 2")
                b.recycle()
                // The editor's preview of the join (JN-5): one composed bitmap, drawn at half size.
                val pv = parts.imaging.loadPreview(SourceRef.Join(doc, layout), 370)
                assertEquals(layout.canvas, pv.sourceSize)
                val half = Bitmap.createBitmap(370, 100, Bitmap.Config.ARGB_8888)
                pv.draw(android.graphics.Canvas(half), com.highsierralabs.photobench.core.model.Affine.scale(0.5))
                pv.release()
                at(half, 75, 50, TestPictures.RED, "preview cell 0"); at(half, 185, 50, TestPictures.GREEN, "preview cell 1")
                at(half, 295, 50, TestPictures.BLUE, "preview cell 2"); at(half, 155, 50, white, "preview gap")
                half.recycle()
                TestReport.line("JN row of three with a gap: cells and gaps in place")
            }

            // 2. A 2x2 fit grid, 300 px slots, gap and border 10, magenta background; each picture letterboxed in its slot.
            // Cells 0 and 1 are test cards with coloured corners (planted-fault gap, 2026-12-17): a cell mapped into its whole
            // slot and clipped to dst shows its middle at dst's corners, not its corner patches.
            run {
                fun slot(i: Int) = IntRect(10 + (i % 2) * 310, 10 + (i / 2) * 310, 310 + (i % 2) * 310, 310 + (i / 2) * 310)
                val wideCard = open(parts, session, "card-wide.png", TestPictures.card(400, 200))
                val tallCard = open(parts, session, "card-tall.png", TestPictures.card(200, 400))
                val refs = listOf(wideCard, tallCard, blue, red)
                val dsts = listOf(
                    IntRect(10, 10 + 75, 310, 310 - 75), // 400x200 -> 300x150
                    IntRect(320 + 75, 10, 620 - 75, 310), // 200x400 -> 150x300
                    slot(2), // 300x300
                    IntRect(320, 320 + 50, 620, 620 - 50), // 300x200 -> 300x200
                )
                val cells = refs.mapIndexed { i, r -> JoinCell("g$i", r) }
                val placements = refs.mapIndexed { i, r -> CellPlacement(i, "g$i", slot(i), dsts[i], RectD.of(r.size)) }
                val doc = JoinDoc(cells, JoinGrid(2, 2), GridMode.FIT, gap = 10, background = magenta, border = true)
                val b = export(parts, doc, JoinLayout(IntSize(630, 630), IntSize(630, 630), 1.0, false, placements, emptyList()))
                cellIn(b, dsts[2], TestPictures.BLUE, "fit cell 2")
                cellIn(b, dsts[3], TestPictures.RED, "fit cell 3")
                // The letterboxed cards: each corner patch just inside dst's corner, background just outside dst.
                for (i in 0..1) {
                    val d = dsts[i]
                    val k = 3
                    at(b, d.left + k, d.top + k, TestPictures.CARD_CORNERS.getValue("tl"), "fit card $i top-left corner")
                    at(b, d.right - 1 - k, d.top + k, TestPictures.CARD_CORNERS.getValue("tr"), "fit card $i top-right corner")
                    at(b, d.right - 1 - k, d.bottom - 1 - k, TestPictures.CARD_CORNERS.getValue("br"), "fit card $i bottom-right corner")
                    at(b, d.left + k, d.bottom - 1 - k, TestPictures.CARD_CORNERS.getValue("bl"), "fit card $i bottom-left corner")
                    if (i == 0) {
                        at(b, d.left + k, d.top - k, magenta, "above fit card 0"); at(b, d.left + k, d.bottom - 1 + k, magenta, "below fit card 0")
                    } else {
                        at(b, d.left - k, d.top + k, magenta, "left of fit card 1"); at(b, d.right - 1 + k, d.top + k, magenta, "right of fit card 1")
                    }
                }
                at(b, 4, 4, magenta, "border"); at(b, 315, 160, magenta, "gap"); at(b, 160, 40, magenta, "letterbox above cell 0")
                at(b, 340, 160, magenta, "letterbox left of cell 1"); at(b, 625, 625, magenta, "border corner")
                b.recycle()
                TestReport.line("JN 2x2 fit grid: cells letterboxed, border, gap and background in place")
            }

            // 3. Fill cells whose src windows are the left and the right half of one ruled card (bands on its left and top).
            run {
                val ruled = open(parts, session, "ruled.png", TestPictures.ruledCard(400, 300, TestPictures.MID_GREY, TestPictures.RED, 20, setOf("left", "top")))
                val cells = listOf(JoinCell("a", ruled), JoinCell("b", ruled))
                val left = IntRect(0, 0, 200, 300)
                val right = IntRect(210, 0, 410, 300)
                val placements = listOf(
                    CellPlacement(0, "a", left, left, RectD(0.0, 0.0, 200.0, 300.0)),
                    CellPlacement(1, "b", right, right, RectD(200.0, 0.0, 400.0, 300.0)),
                )
                val doc = JoinDoc(cells, JoinGrid(1, 2), GridMode.FILL, gap = 10, background = white)
                val b = export(parts, doc, JoinLayout(IntSize(410, 300), IntSize(410, 300), 1.0, false, placements, emptyList()))
                at(b, 15, 150, TestPictures.RED, "left band, 20 px wide in the left window")
                at(b, 25, 150, TestPictures.MID_GREY, "past the left band")
                at(b, 100, 15, TestPictures.RED, "top band in the left window")
                at(b, 215, 150, TestPictures.MID_GREY, "the right window has no left band")
                at(b, 300, 15, TestPictures.RED, "top band in the right window")
                at(b, 205, 150, white, "gap")
                b.recycle()
                TestReport.line("JN fill windows: the ruled card's bands where src puts them")
            }

            // 4. R4 (review round 1, 2026-12-18): an odd-sided PNG cell reduced by 4 (1023 px into 255) fills its dst to
            // the last column and row: no background hairline at its right or bottom edge.
            run {
                val odd = open(parts, session, "odd.png", TestPictures.colourCard(1023, 1023, TestPictures.RED).also { it.setHasAlpha(false) })
                val d = IntRect(10, 10, 265, 265)
                val doc = JoinDoc(listOf(JoinCell("o", odd)), JoinGrid(1, 1), GridMode.FIT, gap = 10, background = white, border = true)
                val layout = JoinLayout(IntSize(275, 275), IntSize(275, 275), 1.0, false, listOf(CellPlacement(0, "o", d, d, RectD.of(odd.size))), emptyList())
                val b = export(parts, doc, layout)
                for (i in d.top until d.bottom) at(b, d.right - 1, i, TestPictures.RED, "odd cell's right column")
                for (i in d.left until d.right) at(b, i, d.bottom - 1, TestPictures.RED, "odd cell's bottom row")
                at(b, d.right, 100, white, "border right of the odd cell")
                b.recycle()
                TestReport.line("JN odd-sided cell reduced by 4: right column and bottom row painted")
            }

            // 5. R11 (review round 1, 2026-12-18): a join preview whose cell needs a full decode above the lane-free size
            // (a 4096 x 4096 PNG, 16.8 MP) waits for the heavy lane while something else holds it.
            run {
                val big = open(parts, session, "big.png", TestPictures.colourCard(4096, 4096, TestPictures.BLUE).also { it.setHasAlpha(false) })
                val d = IntRect(0, 0, 4096, 4096)
                val doc = JoinDoc(listOf(JoinCell("b", big)), JoinGrid(1, 1), GridMode.FILL, gap = 0, background = white)
                val join = SourceRef.Join(doc, JoinLayout(IntSize(4096, 4096), IntSize(4096, 4096), 1.0, false, listOf(CellPlacement(0, "b", d, d, RectD.of(big.size))), emptyList()))
                val held = CompletableDeferred<Unit>()
                val letGo = CompletableDeferred<Unit>()
                val holder = launch(Dispatchers.Default) { HeavyLane.run { held.complete(Unit); letGo.await() } }
                held.await()
                val pv = async(Dispatchers.Default) { parts.imaging.loadPreview(join, 512) }
                delay(4000)
                val finishedWhileHeld = pv.isCompleted
                letGo.complete(Unit)
                holder.join()
                pv.await().release()
                TestReport.line("PF1 join preview of a 16.8 MP PNG cell while the heavy lane is held: finished=$finishedWhileHeld")
                assertFalse("the join preview decoded a 16.8 MP PNG cell while the heavy lane was held", finishedWhileHeld)
            }
        } finally {
            parts.sessions.delete(session)
        }
    }
}
