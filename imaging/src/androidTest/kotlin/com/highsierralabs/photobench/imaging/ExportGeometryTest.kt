package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.min

/**
 * ED-3 (1 of 3 with T05's): the exported card's corner patches and dots land where doc.sourceToOutput() sends them, and two
 * box marks land where the same matrix sends their centres, for turns, a flip, a turn after a flip, straighten with a crop
 * and a scale. Planted fault: the painter applying the flip after the quarter turns.
 */
@RunWith(AndroidJUnit4::class)
class ExportGeometryTest {
    private val ctx get() = T04.ctx
    private val size = IntSize(1200, 800)

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    /** Source px centres of what the card shows, and their colours: the four corner patches and eight dots. */
    private fun probes(): List<Pair<Vec2, Int>> {
        val w = size.width.toDouble(); val h = size.height.toDouble()
        val patch = (min(size.width, size.height) * 0.08).toInt().toDouble()
        val out = ArrayList<Pair<Vec2, Int>>()
        out += Vec2(patch / 2, patch / 2) to TestPictures.RED
        out += Vec2(w - patch / 2, patch / 2) to TestPictures.GREEN
        out += Vec2(w - patch / 2, h - patch / 2) to TestPictures.BLUE
        out += Vec2(patch / 2, h - patch / 2) to TestPictures.YELLOW
        for (i in 0 until 9) {
            if (i == 4) continue
            out += Vec2(w * (0.25 + 0.25 * (i % 3)), h * (0.25 + 0.25 * (i / 3))) to TestPictures.CARD_DOTS[i]
        }
        return out
    }

    private val markA = Mark.Line(1, Affine.translate(480.0, 330.0), 0xFFFFFFFF.toInt(), 30.0, Vec2(-20.0, 0.0), Vec2(20.0, 0.0))
    private val markB = Mark.Line(2, Affine.translate(700.0, 470.0) then Affine.rotateDegrees(20.0, 700.0, 470.0), 0xFF00007F.toInt(), 24.0, Vec2(-30.0, 0.0), Vec2(30.0, 0.0))

    private fun docs(ref: SourceRef): List<Pair<String, EditDoc>> {
        fun g(k: Int, flip: Boolean, angle: Double = 0.0): Geometry {
            val frame = if (k % 2 == 1) size.swapped() else size
            val crop = if (angle == 0.0) RectD.of(frame) else T04.inscribedCrop(frame, angle)
            return Geometry(k, flip, angle, crop, false)
        }
        val marks = listOf(markA, markB)
        return listOf(
            "turn0" to EditDoc(ref, g(0, false), marks = marks),
            "turn1" to EditDoc(ref, g(1, false), marks = marks),
            "turn2" to EditDoc(ref, g(2, false), marks = marks),
            "turn3" to EditDoc(ref, g(3, false), marks = marks),
            "flip" to EditDoc(ref, g(0, true), marks = marks),
            "flip+turn1" to EditDoc(ref, g(1, true), marks = marks),
            "straighten+10" to EditDoc(ref, g(0, false, 10.0), marks = marks),
            "scale0.37" to EditDoc(ref, g(0, false), 0.37, 0.37, marks),
        )
    }

    private fun check(name: String, doc: EditDoc, b: Bitmap) {
        assertEquals("$name size", doc.outputPixelSize(), IntSize(b.width, b.height))
        val m = doc.sourceToOutput()
        var seen = 0
        val margin = 4
        for ((p, colour) in probes()) {
            val q = m.mapPoint(p)
            val x = q.x.toInt(); val y = q.y.toInt()
            if (x < margin || y < margin || x >= b.width - margin || y >= b.height - margin) continue
            val got = PixelProbe.colourAt(b, x, y)
            assertTrue("$name: at ($x, $y) %08x, expected %08x".format(got, colour), PixelProbe.matches(got, colour, 24))
            seen++
        }
        assertTrue("$name: only $seen probes inside the output", seen >= 6)
        for (mark in listOf(markA, markB)) {
            val want = BoxMarkPainter.centreOn(mark, m)
            val got = PixelProbe.centroidOf(b, mark.colour, 8)
            assertNotNull("$name: mark ${mark.id} not drawn", got)
            val d = (got!! - want).length
            assertTrue("$name: mark ${mark.id} centroid $got, expected $want (off by $d px)", d <= 0.01 * b.width)
        }
    }

    @Test
    fun cornersFollowTurnsFlipsStraightenAndScale() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val card = TestPictures.card(size.width, size.height)
            val fx = FixtureUris.png(ctx, "card.png", card)
            card.recycle()
            val r = parts.imaging.open(fx.uri, session) as com.highsierralabs.photobench.contracts.OpenResult.Opened
            for ((name, doc) in docs(r.ref)) {
                val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG)))
                val b = SavedFiles.decode(e.file.file)
                try {
                    check(name, doc, b)
                } finally {
                    b.recycle()
                    e.file.delete()
                }
                TestReport.line("ED3 $name ${doc.outputPixelSize()} corners, dots and marks in place")
            }
        } finally {
            parts.sessions.delete(session)
        }
    }
}
