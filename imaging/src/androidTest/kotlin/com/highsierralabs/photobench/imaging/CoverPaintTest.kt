package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Path
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.toMatrix
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.CellPlacement
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The blur tool's areas as painted (v1.6, plans/T04-imaging.md M13): BL-5, BL-6 and BL-7, one case each, read from the saved
 * file's pixels. The planted faults and what each case printed are in the plan.
 */
@RunWith(AndroidJUnit4::class)
class CoverPaintTest {
    private val ctx get() = T04.ctx

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private suspend fun open(parts: ImagingParts, session: SessionId, name: String, b: Bitmap): SourceRef.File {
        val r = parts.imaging.open(FixtureUris.png(ctx, name, b).uri, session)
        b.recycle()
        return (r as OpenResult.Opened).ref
    }

    private suspend fun export(parts: ImagingParts, doc: EditDoc, format: OutputFormat = OutputFormat.PNG): Bitmap {
        val e = T04.encoded(parts.imaging.export(doc, ExportRequest.Quality(format)))
        return SavedFiles.decode(e.file.file).also { e.file.delete() }
    }

    /** The document as the screen paints it, from a preview, k canvas px per output px, over [backdrop]. */
    private suspend fun screen(parts: ImagingParts, doc: EditDoc, k: Double, previewSide: Int, backdrop: Int = Color.TRANSPARENT): Bitmap {
        val out = doc.outputPixelSize()
        val b = Bitmap.createBitmap((out.width * k).toInt(), (out.height * k).toInt(), Bitmap.Config.ARGB_8888)
        b.eraseColor(backdrop)
        val p = parts.imaging.loadPreview(doc.source, previewSide)
        val c = Canvas(b)
        parts.imaging.paint(c, doc, p, ToolFrame.OUTPUT, Affine.scale(k))
        c.setBitmap(null)
        p.release()
        return b
    }

    private fun picture(w: Int, h: Int, draw: (Canvas, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), Paint()) }

    /** Squares of [side] px in random colours: any shift shows, at the scale of every effect. */
    private fun patchwork(w: Int, h: Int, side: Int, seed: Int): Bitmap = picture(w, h) { c, p ->
        val rnd = Random(seed)
        for (y in 0 until h step side) for (x in 0 until w step side) {
            p.color = rnd.nextInt() or (0xFF shl 24)
            c.drawRect(x.toFloat(), y.toFloat(), (x + side).toFloat(), (y + side).toFloat(), p)
        }
    }

    private fun channels(c: Int) = intArrayOf(c ushr 24, (c shr 16) and 255, (c shr 8) and 255, c and 255)
    private fun far(a: Int, b: Int): Int = channels(a).zip(channels(b)) { x, y -> abs(x - y) }.max()

    private class Diff(values: List<Int>) {
        private val sorted = values.sorted()
        val n = sorted.size
        val mean = sorted.average()
        val p95 = sorted[(n * 95) / 100]
        override fun toString() = "mean %.2f p95 %d max %d over %d points".format(mean, p95, sorted.last(), n)
    }

    /** How far the columns' means spread inside [r]: the contrast of upright stripes, blind to a grain that averages out. */
    private fun stripeContrast(b: Bitmap, r: IntRect): Double {
        val px = IntArray(r.width * r.height)
        b.getPixels(px, 0, r.width, r.left, r.top, r.width, r.height)
        val cols = DoubleArray(r.width) { x -> (0 until r.height).sumOf { (px[it * r.width + x] shr 8 and 255).toDouble() } / r.height }
        val m = cols.average()
        return sqrt(cols.sumOf { (it - m) * (it - m) } / cols.size)
    }

    @Test
    fun effectsOverStripes() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val ref = open(parts, session, "stripes.png", picture(1200, 800) { c, p ->
                c.drawColor(Color.rgb(30, 30, 30))
                p.color = Color.rgb(220, 220, 220)
                for (x in 0 until 1200 step 120) c.drawRect(x.toFloat(), 0f, x + 60f, 800f, p)
            })
            val inside = IntRect(360, 220, 840, 580) // four stripes and four gaps
            fun doc(e: CoverEffect) = EditDoc.unedited(ref).copy(
                covers = listOf(Cover(1, CoverKind.BAR, Vec2(600.0, 400.0), 300.0, 200.0, 0.0, emptyList(), e)),
            )
            val plain = export(parts, EditDoc.unedited(ref)).let { b -> stripeContrast(b, inside).also { b.recycle() } }
            for (kind in listOf<(Int) -> CoverEffect.Graded>({ CoverEffect.Gaussian(it) }, { CoverEffect.Pixelate(it) }, { CoverEffect.Frosted(it) })) {
                var last = plain
                for (strength in listOf(1, 50, 100)) {
                    val e = kind(strength)
                    // The screen first, on the same imaging, as the app does: the file must follow the change.
                    screen(parts, doc(e), 0.5, 2048).recycle()
                    val b = export(parts, doc(e))
                    val now = stripeContrast(b, inside)
                    TestReport.line("BL5 $e: contrast %.1f of %.1f".format(now, plain))
                    assertTrue("$e leaves the contrast at $now, $last before", now < last * 0.985)
                    last = now
                    assertEquals("$e changed a pixel outside", Color.rgb(220, 220, 220), b.getPixel(250, 400))
                    if (e is CoverEffect.Pixelate) {
                        val cell = CoverGeometry.scale(e, 1200).cellPx
                        for (j in -2..1) for (i in -3..2) { // blocks meet at the area's centre
                            val x = 600 + i * cell
                            val y = 400 + j * cell
                            val want = b.getPixel((x + cell / 2).toInt(), (y + cell / 2).toInt())
                            for (at in listOf(x + 2 to y + 2, x + cell - 3 to y + 2, x + cell - 3 to y + cell - 3)) {
                                assertEquals("$e block ($i, $j) is not flat", want, b.getPixel(at.first.toInt(), at.second.toInt()))
                            }
                        }
                    }
                    b.recycle()
                }
                assertTrue("the strongest leaves $last of $plain", last < plain * 0.55)
            }
        } finally {
            parts.sessions.delete(session)
        }
    }

    /** A point in the middle of each of [cover]'s cells (at most [most] a side), source px, more than [inset] px inside. */
    private fun cellCentres(cover: Cover, source: IntSize, inset: Double, most: Int = 40): List<Vec2> {
        val g = TileGrid.of(cover, source, CoverGeometry.scale(cover.effect as CoverEffect.Graded, source.longSide))
        val toSource = g.toSource(cover)
        val smaller = cover.copy(halfWidth = cover.halfWidth - inset, halfHeight = cover.halfHeight - inset)
        val si = max(1, g.nx / most)
        val sj = max(1, g.ny / most)
        return (0 until g.ny step sj).flatMap { j -> (0 until g.nx step si).map { i -> toSource.mapPoint(Vec2(i + 0.5, j + 0.5)) } }
            .filter { CoverGeometry.contains(smaller, it) }
    }

    /** [a] against [b] (scales [ka], [kb] of the output) at [points], source px; those off the output are left out. */
    private fun compare(doc: EditDoc, points: List<Vec2>, a: Bitmap, ka: Double, b: Bitmap, kb: Double, dx: Double = 0.0): Diff {
        val m = doc.sourceToOutput()
        val out = RectD(3.0, 3.0, doc.outputPixelSize().width - 3.0, doc.outputPixelSize().height - 3.0)
        fun at(x: Bitmap, k: Double, p: Vec2) = x.getPixel(floor(p.x * k).toInt(), floor(p.y * k).toInt())
        return Diff(points.map { m.mapPoint(it) }.filter { out.contains(it.x, it.y) && out.contains(it.x + dx, it.y) }
            .map { far(at(a, ka, it), at(b, kb, Vec2(it.x + dx, it.y))) })
    }

    private fun fourAreas(s: IntSize): List<Cover> {
        val r = minOf(s.width, s.height) * 0.14
        fun at(x: Double, y: Double) = Vec2(s.width * x, s.height * y)
        return listOf(
            Cover(1, CoverKind.CIRCLE, at(0.36, 0.36), r, r, 0.0, emptyList(), CoverEffect.Gaussian(30)),
            Cover(2, CoverKind.BAR, at(0.64, 0.36), r * 1.2, r * 0.8, 25.0, emptyList(), CoverEffect.Pixelate(30)),
            Cover(3, CoverKind.OVAL, at(0.36, 0.66), r * 1.2, r, -40.0, emptyList(), CoverEffect.Frosted(30)),
            Cover(4, CoverKind.SQUARE, at(0.64, 0.66), r * 0.7, r * 0.7, 10.0, emptyList(), CoverEffect.Solid(Color.WHITE)),
        )
    }

    /** The areas on the screen, in a region and in the file, for one document; [parts] has a store with nothing in it. */
    private suspend fun threeAgree(what: String, parts: ImagingParts, doc: EditDoc) {
        val shown = screen(parts, doc, 0.5, 2400)
        val file = export(T04.parts(), doc) // its tiles from its own decode, not the screen's
        val out = doc.outputPixelSize()
        val rect = RectD(floor(out.width * 0.2), floor(out.height * 0.2), floor(out.width * 0.75), floor(out.height * 0.75))
        val region = T04.parts().imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, 1.0)
        val sameRect = Bitmap.createBitmap(file, rect.left.toInt(), rect.top.toInt(), region.size.width, region.size.height)
        for (c in doc.covers.filter { it.effect is CoverEffect.Graded }) {
            val points = cellCentres(c, doc.sourceSize, 6.0)
            val d = compare(doc, points, shown, 0.5, file, 1.0)
            val control = compare(doc, points, shown, 0.5, file, 1.0, dx = CoverGeometry.scale(c.effect as CoverEffect.Graded, doc.sourceSize.longSide).cellPx)
            TestReport.line("BL6 $what ${c.effect}, screen against file: $d; control, one cell aside: $control")
            assertTrue("$what ${c.effect}: the file differs from the screen: $d", d.n > 50 && d.mean <= 2.0 && d.p95 <= 8)
            assertTrue("$what ${c.effect}: one cell aside passes too: $control", control.mean > 2.0 || control.p95 > 8)
        }
        val a = IntArray(sameRect.width * sameRect.height)
        val b = IntArray(a.size)
        sameRect.getPixels(a, 0, sameRect.width, 0, 0, sameRect.width, sameRect.height)
        region.bitmap.getPixels(b, 0, sameRect.width, 0, 0, sameRect.width, sameRect.height)
        val d = Diff(a.indices.map { far(a[it], b[it]) })
        TestReport.line("BL6 $what region against file: $d")
        assertTrue("$what: a region differs from the file: $d", d.mean <= 1.0 && d.p95 <= 4)
        // The Solid area where the geometry puts its centre, on both.
        val solid = doc.covers.first { it.effect is CoverEffect.Solid }
        val want = doc.sourceToOutput().mapPoint(solid.centre)
        val box = IntRect((want.x - 60).toInt(), (want.y - 60).toInt(), (want.x + 60).toInt(), (want.y + 60).toInt())
        assertEquals("$what: the Solid area", 120 * 120, PixelProbe.countOf(file, Color.WHITE, 0, box))
        val seen = PixelProbe.centroidOf(shown, Color.WHITE, 0)!!
        assertTrue("$what: the Solid area is at $seen of the half-size screen, not ${want * 0.5}", (seen - want * 0.5).length < 1.5)
        region.release()
        for (x in listOf(shown, file, sameRect)) x.recycle()
    }

    @Test
    fun screenRegionAndFileAgree() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            val ref = open(parts, session, "patches.png", patchwork(2400, 1600, 40, 3))
            fun turned(quarters: Int, flip: Boolean): EditDoc {
                val g = Geometry(quarters, flip, 7.3, RectD(0.0, 0.0, 1.0, 1.0), false)
                return EditDoc(ref, g.copy(crop = T04.inscribedCrop(g.turnedFrameSize(ref.size), 7.3)), covers = fourAreas(ref.size))
            }
            threeAgree("straightened", parts, turned(0, false))
            threeAgree("flipped and turned", parts, turned(1, true))

            // A join of two pictures, an area across the seam (D-04).
            val other = open(parts, session, "patches2.png", patchwork(1200, 1600, 40, 5))
            val canvas = IntSize(2400, 1600)
            val left = IntRect(0, 0, 1200, 1600)
            val right = IntRect(1200, 0, 2400, 1600)
            val layout = JoinLayout(
                canvas, canvas, 1.0, false,
                listOf(CellPlacement(0, "a", left, left, RectD(0.0, 0.0, 1200.0, 1600.0)), CellPlacement(1, "b", right, right, RectD(0.0, 0.0, 1200.0, 1600.0))),
                emptyList(),
            )
            val join = SourceRef.Join(JoinDoc(listOf(JoinCell("a", ref), JoinCell("b", other)), JoinGrid(1, 2)), layout)
            val across = Cover(5, CoverKind.CIRCLE, Vec2(1200.0, 800.0), 200.0, 200.0, 0.0, emptyList(), CoverEffect.Pixelate(20))
            threeAgree("join", parts, EditDoc.unedited(join).copy(covers = fourAreas(canvas) + across))

            // The blur shows this part of the picture and no other: a picture stored on its side, against a Gaussian of the
            // upright card worked out here at full size.
            val onSide = (T04.openBytes(parts, session, "side.jpg", Fixtures.orientedJpeg(6, 1200, 800), "image/jpeg") as OpenResult.Opened).ref
            val effect = CoverEffect.Gaussian(1)
            val area = Cover(1, CoverKind.BAR, Vec2(300.0, 200.0), 110.0, 90.0, 20.0, emptyList(), effect)
            val file = export(parts, EditDoc.unedited(onSide).copy(covers = listOf(area)))
            val card = TestPictures.card(1200, 800)
            val sigma = CoverGeometry.scale(effect, 1200).sigmaPx
            val reach = (3 * sigma).toInt()
            val d = Diff(cellCentres(area, onSide.size, 4.0, 12).map { p ->
                val sum = DoubleArray(4)
                var w = 0.0
                for (y in -reach..reach) for (x in -reach..reach) {
                    val k = exp(-(x * x + y * y) / (2 * sigma * sigma))
                    channels(card.getPixel(p.x.toInt() + x, p.y.toInt() + y)).forEachIndexed { i, v -> sum[i] += v * k }
                    w += k
                }
                far(Color.argb((sum[0] / w).toInt(), (sum[1] / w).toInt(), (sum[2] / w).toInt(), (sum[3] / w).toInt()), file.getPixel(p.x.toInt(), p.y.toInt()))
            })
            TestReport.line("BL6 a turned JPEG's blur against a full-size Gaussian of the upright picture: $d")
            assertTrue("the blur is not of the picture under it: $d", d.mean <= 4.0 && d.p95 <= 10)
            card.recycle()
            file.recycle()
        } finally {
            parts.sessions.delete(session)
        }
    }

    @Test
    fun coveredMeansCovered() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            // A Solid area on black and white noise, a blur made before it and one made after it across it, a mark on top.
            val ref = open(parts, session, "contrast.png", TestPictures.noise(1200, 900, 9))
            val colour = 0xFF2E7D32.toInt()
            val solid = Cover(2, CoverKind.BAR, Vec2(600.0, 450.0), 260.0, 150.0, 15.0, emptyList(), CoverEffect.Solid(colour))
            val g = Geometry(0, false, 7.3, RectD(0.0, 0.0, 1.0, 1.0), false)
            val doc = EditDoc(
                ref, g.copy(crop = T04.inscribedCrop(ref.size, 7.3)),
                covers = listOf(
                    Cover(1, CoverKind.CIRCLE, Vec2(420.0, 420.0), 120.0, 120.0, 0.0, emptyList(), CoverEffect.Pixelate(50)),
                    solid,
                    Cover(3, CoverKind.CIRCLE, Vec2(800.0, 480.0), 160.0, 160.0, 0.0, emptyList(), CoverEffect.Gaussian(50)),
                ),
                marks = listOf(Mark.Line(1, Affine.translate(600.0, 450.0), Color.MAGENTA, 20.0, Vec2(-30.0, 0.0), Vec2(30.0, 0.0))),
            )
            val toLocal = doc.sourceToOutput().inverse()!! then CoverGeometry.localToSource(solid).inverse()!!
            val markAt = doc.sourceToOutput().mapPoint(Vec2(600.0, 450.0))
            for (format in OutputFormat.entries) {
                val b = export(parts, doc, format)
                var checked = 0
                val worst = IntArray(2)
                for (y in 0 until b.height) for (x in 0 until b.width) {
                    val p = toLocal.mapPoint(Vec2(x + 0.5, y + 0.5))
                    val inset = minOf(solid.halfWidth - abs(p.x), solid.halfHeight - abs(p.y))
                    if (inset <= 2.0 || (Vec2(x + 0.5, y + 0.5) - markAt).length < 70) continue
                    checked++
                    val at = if (inset > 24) 1 else 0 // clear of the encoder's blocks that hold the edge
                    worst[at] = max(worst[at], far(b.getPixel(x, y), colour))
                }
                TestReport.line("BL7 $format: worst ${worst[0]} near the edge, ${worst[1]} within, of $checked px inside the Solid area")
                assertTrue("only $checked px looked at", checked > 100_000)
                val allowed = if (format == OutputFormat.PNG) 0 to 0 else 60 to 3
                assertTrue("$format: a pixel inside the Solid area is ${worst.toList()} off its colour", worst[0] <= allowed.first && worst[1] <= allowed.second)
                val mark = b.getPixel(markAt.x.toInt(), markAt.y.toInt())
                assertTrue("$format: the mark is under the area", far(mark, Color.MAGENTA) <= 12)
                b.recycle()
            }

            // A loop drawn round twice, the second turn inside the first: its middle is wound twice, and is inside all the same.
            val wrong = ArrayList<String>()
            val turns = List(48) { i -> Vec2(kotlin.math.cos(i * Math.PI / 12), kotlin.math.sin(i * Math.PI / 12)) * (if (i < 24) 1.0 else 0.6) }
            val twice = Cover(1, CoverKind.FREEHAND, Vec2(600.0, 450.0), 260.0, 200.0, 20.0, turns, CoverEffect.Solid(colour))
            val twiceDoc = EditDoc.unedited(ref).copy(covers = listOf(twice))
            val toUnit = CoverGeometry.unitToSource(twice).inverse()!!
            val region = T04.parts().imaging.renderRegion(twiceDoc, ToolFrame.OUTPUT, RectD(0.0, 0.0, 1200.0, 900.0), 1.0)
            for ((name, b) in listOf("paint" to screen(parts, twiceDoc, 1.0, 2048), "region" to region.bitmap, "PNG" to export(parts, twiceDoc))) {
                var checked = 0
                var off = 0
                for (y in 0 until b.height) for (x in 0 until b.width) {
                    val p = Vec2(x + 0.5, y + 0.5)
                    if (toUnit.mapPoint(p).length >= 0.58) continue // the inner turn's sides come to 0.595: 3 px clear of its edge
                    if (checked++ % 97 == 0) assertTrue("$p is not inside by the model's rule", CoverGeometry.contains(twice, p))
                    if (b.getPixel(x, y) != colour) off++
                }
                val line = "BL7 a loop drawn twice, Solid, $name: $off of $checked px wound twice are not its colour"
                TestReport.line(line)
                if (off > 0 || checked < 50_000) wrong += line
                if (name != "region") b.recycle()
            }
            region.release()
            wrong += seams(parts, session)

            // A see-through picture: its blurred stripes are see-through too, and must not lie over the stripes themselves.
            val glass = open(parts, session, "glass.png", picture(800, 600) { c, p ->
                p.color = Color.argb(200, 0, 0, 0)
                for (x in 0 until 800 step 16) c.drawRect(x.toFloat(), 0f, x + 8f, 600f, p)
            })
            val blurred = EditDoc.unedited(glass).copy(
                covers = listOf(Cover(1, CoverKind.SQUARE, Vec2(400.0, 300.0), 150.0, 150.0, 0.0, emptyList(), CoverEffect.Gaussian(50))),
            )
            val twiceBlurred = blurred.copy(covers = listOf(twice.copy(centre = Vec2(400.0, 300.0), halfWidth = 250.0, angle = 0.0, effect = CoverEffect.Gaussian(50))))
            assertTrue((260 until 540).all { CoverGeometry.contains(twiceBlurred.covers[0], Vec2(it + 0.5, 300.5)) })
            val twiceRegion = T04.parts().imaging.renderRegion(twiceBlurred, ToolFrame.OUTPUT, RectD(0.0, 0.0, 800.0, 600.0), 1.0)
            // Black at half the stripes' 200 / 255, over nothing, over white, and over the screen's own grey.
            val pictures = listOf(
                Triple("PNG", export(parts, blurred), Color.argb(100, 0, 0, 0)),
                Triple("JPEG", export(parts, blurred, OutputFormat.JPEG), Color.rgb(155, 155, 155)),
                Triple("screen", screen(parts, blurred, 1.0, 2048, Color.rgb(200, 200, 200)), Color.rgb(122, 122, 122)),
                Triple("a loop drawn twice, PNG", export(parts, twiceBlurred), Color.argb(100, 0, 0, 0)),
                Triple("a loop drawn twice, region", twiceRegion.bitmap.copy(Bitmap.Config.ARGB_8888, false), Color.argb(100, 0, 0, 0)),
                Triple("a loop drawn twice, screen", screen(parts, twiceBlurred, 1.0, 2048, Color.rgb(200, 200, 200)), Color.rgb(122, 122, 122)),
            )
            twiceRegion.release()
            for ((name, b, want) in pictures) {
                val worst = (260 until 540).maxOf { x -> far(b.getPixel(x, 300), want) }
                TestReport.line("BL7 see-through picture, $name: worst $worst off %08x".format(want))
                if (worst > 8) wrong += "$name: the stripes show through their blur, $worst off"
                b.recycle()
            }
            assertTrue(wrong.joinToString("\n"), wrong.isEmpty())

            // A wide-gamut picture keeps its colour inside an area.
            val p3 = ColorSpace.get(ColorSpace.Named.DISPLAY_P3)
            val wide = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888, true, p3).also { it.eraseColor(Color.pack(1f, 0.1f, 0f, 1f, p3)) }
            val wideRef = open(parts, session, "wide.png", wide)
            for (e in listOf(CoverEffect.Gaussian(50), CoverEffect.Pixelate(50), CoverEffect.Frosted(50))) {
                val b = export(parts, EditDoc.unedited(wideRef).copy(covers = listOf(Cover(1, CoverKind.CIRCLE, Vec2(300.0, 200.0), 100.0, 100.0, 0.0, emptyList(), e))))
                assertEquals(p3, b.colorSpace)
                val inside = b.getColor(300, 200)
                val outside = b.getColor(20, 20)
                assertTrue("$e: $inside inside, $outside outside", (0..2).all { abs(inside.getComponent(it) - outside.getComponent(it)) < 0.006f })
                b.recycle()
            }
        } finally {
            parts.sessions.delete(session)
        }
    }

    // ---------------------------------------------------------------- M13.4: what a Solid hides, beside it

    private fun pathOf(c: Cover): Path = Path().apply {
        CoverGeometry.sourceOutline(c).forEachIndexed { i, p -> if (i == 0) moveTo(p.x.toFloat(), p.y.toFloat()) else lineTo(p.x.toFloat(), p.y.toFloat()) }
        close()
    }

    /** Px of [doc]'s output at its full size: whether inside a blurred area and more than [clear] px from every Solid, those of [others] too. */
    private fun beside(doc: EditDoc, clear: Double, others: EditDoc = doc): (Int, Int) -> Boolean {
        val s = doc.outputPixelSize()
        val b = Bitmap.createBitmap(s.width, s.height, Bitmap.Config.ALPHA_8)
        val c = Canvas(b)
        c.concat(doc.sourceToOutput().toMatrix())
        val p = Paint()
        for (x in doc.covers) if (x.effect is CoverEffect.Graded) c.drawPath(pathOf(x), p)
        p.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        p.style = Paint.Style.FILL_AND_STROKE
        p.strokeWidth = (2 * clear + 1).toFloat()
        for (x in doc.covers + others.covers) if (x.effect is CoverEffect.Solid) c.drawPath(pathOf(x), p)
        c.setBitmap(null)
        val px = ByteArray(b.rowBytes * b.height)
        b.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px))
        val row = b.rowBytes
        b.recycle()
        return { x, y -> x in 0 until s.width && y in 0 until s.height && px[y * row + x] != 0.toByte() }
    }

    /**
     * The px of [b] (px of [doc]'s output from ([left], [top]), [k] to one) that lie in a blurred area more than two px
     * clear of the Solids. On a white page whose only dark parts lie under Solids of [colour], none can be darker in any
     * channel than that colour; and beside white ones none can be anything but white, exactly: a mean of equal values is that
     * value, and a hidden black seen through an edge one reduced px wide comes to a level or two. Returns what is wrong, or null.
     */
    private fun leak(what: String, doc: EditDoc, colour: Int, b: Bitmap, k: Double, left: Int = 0, top: Int = 0): String? {
        val inside = beside(doc, 2 / k)
        val floor = channels(colour)
        var n = 0
        var bad = 0
        var worst = 0
        var tinted = 0
        val row = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in 0 until b.width) if (inside(left + ((x + 0.5) / k).toInt(), top + ((y + 0.5) / k).toInt())) {
                n++
                val c = channels(row[x])
                val under = (0..3).maxOf { floor[it] - c[it] }
                if (under > 2) bad++
                if (row[x] != Color.WHITE) tinted++
                worst = max(worst, under)
            }
        }
        val line = "BL7 beside a Solid, $what: $bad of $n px darker than its colour, the worst by $worst; $tinted not white"
        TestReport.line(line)
        return if (n > 5_000 && bad == 0 && (tinted > 0) != (colour == Color.WHITE)) null else line
    }

    /** Three light Solids of [colour] (a turned bar, a star, a freehand outline), a strong area of each effect across the edge of each. */
    private fun solidsAndBlurs(colour: Int): List<Cover> {
        val solid = CoverEffect.Solid(colour)
        val loop = List(24) { i -> // a wavy loop
            val a = i * Math.PI / 12
            val r = if (i % 2 == 0) 1.0 else 0.8
            Vec2(r * kotlin.math.cos(a), r * kotlin.math.sin(a))
        }
        return listOf(
            Cover(1, CoverKind.BAR, Vec2(420.0, 500.0), 280.0, 170.0, 17.0, emptyList(), solid),
            Cover(2, CoverKind.STAR, Vec2(1200.0, 1050.0), 330.0, 330.0, 8.0, emptyList(), solid),
            Cover(3, CoverKind.FREEHAND, Vec2(1980.0, 500.0), 280.0, 230.0, -20.0, loop, solid),
            Cover(4, CoverKind.CIRCLE, Vec2(620.0, 640.0), 220.0, 220.0, 0.0, emptyList(), CoverEffect.Frosted(99)),
            Cover(5, CoverKind.BAR, Vec2(1200.0, 900.0), 420.0, 170.0, 5.0, emptyList(), CoverEffect.Pixelate(50)),
            Cover(6, CoverKind.SQUARE, Vec2(1800.0, 650.0), 230.0, 230.0, 30.0, emptyList(), CoverEffect.Gaussian(50)),
            Cover(7, CoverKind.CIRCLE, Vec2(1400.0, 1250.0), 200.0, 200.0, 0.0, emptyList(), CoverEffect.Gaussian(1)),
            Cover(8, CoverKind.CIRCLE, Vec2(280.0, 330.0), 150.0, 150.0, 0.0, emptyList(), CoverEffect.Pixelate(1)),
            Cover(9, CoverKind.CIRCLE, Vec2(2140.0, 380.0), 180.0, 180.0, 0.0, emptyList(), CoverEffect.Frosted(1)),
        )
    }

    @Test
    fun nothingFromUnderASolidComesOutBesideIt() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            // White, and black under each Solid right up to its edge (0.7 px in): the reduced copy's px that lie across the edge hold some.
            val colour = 0xFFFFE0B2.toInt()
            val covers = solidsAndBlurs(colour)
            val ref = open(parts, session, "hidden.png", picture(2400, 1600) { c, p ->
                c.drawColor(Color.WHITE)
                for (s in covers) if (s.effect is CoverEffect.Solid) {
                    val k = 1 - 0.7 / minOf(s.halfWidth, s.halfHeight)
                    c.drawPath(pathOf(s.copy(halfWidth = s.halfWidth * k, halfHeight = s.halfHeight * k)), p.apply { color = Color.BLACK })
                }
            })
            val wrong = ArrayList<String>()
            wrong += underTheEdges(parts, session)
            suspend fun look(what: String, doc: EditDoc, colour: Int) {
                val s = doc.outputPixelSize()
                for ((name, effect) in listOf("Frosted" to CoverEffect.Frosted::class, "Pixelate" to CoverEffect.Pixelate::class, "Gaussian" to CoverEffect.Gaussian::class)) {
                    val one = doc.copy(covers = doc.covers.filter { it.effect is CoverEffect.Solid || effect.isInstance(it.effect) })
                    screen(T04.parts(), one, 0.5, 2048).let { wrong += listOfNotNull(leak("$what, $name, paint", one, colour, it, 0.5)); it.recycle() }
                    val l = s.width / 10
                    val t = s.height / 10
                    val r = T04.parts().imaging.renderRegion(one, ToolFrame.OUTPUT, RectD(l.toDouble(), t.toDouble(), s.width * 0.9, s.height * 0.9), 1.0)
                    wrong += listOfNotNull(leak("$what, $name, region", one, colour, r.bitmap, 1.0, l, t))
                    r.release()
                    export(T04.parts(), one).let { wrong += listOfNotNull(leak("$what, $name, PNG", one, colour, it, 1.0)); it.recycle() }
                }
            }
            // Then white Solids on the white page: beside them everything must stay white, so the least trace of the black shows.
            fun white(all: List<Cover>) = all.map { if (it.effect is CoverEffect.Solid) it.copy(effect = CoverEffect.Solid(Color.WHITE)) else it }
            look("a file", EditDoc.unedited(ref).copy(covers = covers), colour)
            look("a file, white Solids", EditDoc.unedited(ref).copy(covers = white(covers)), Color.WHITE)

            // A join: its cells and its reduced copy are made by filtered draws at scales that are not halvings.
            val canvas = IntSize(1800, 600)
            val whole = RectD(0.0, 0.0, 2400.0, 1600.0)
            val left = IntRect(0, 0, 900, 600)
            val right = IntRect(900, 0, 1800, 600)
            val layout = JoinLayout(canvas, canvas, 1.0, false, listOf(CellPlacement(0, "a", left, left, whole), CellPlacement(1, "b", right, right, whole)), emptyList())
            val join = SourceRef.Join(JoinDoc(listOf(JoinCell("a", ref), JoinCell("b", ref)), JoinGrid(1, 2)), layout)
            fun placed(c: Cover, dx: Double) = c.copy(
                id = c.id + dx.toLong(), centre = Vec2(c.centre.x * 0.375 + dx, c.centre.y * 0.375), halfWidth = c.halfWidth * 0.375, halfHeight = c.halfHeight * 0.375,
            )
            val both = covers.map { placed(it, 0.0) } + covers.map { placed(it, 900.0) }
            look("a join", EditDoc.unedited(join).copy(covers = both), colour)
            look("a join, white Solids", EditDoc.unedited(join).copy(covers = white(both)), Color.WHITE)

            val before = android.os.SystemClock.elapsedRealtime()
            // The Solid's place in the reduced copy: a file stored turned or mirrored, and a document that turns and flips. The Solid
            // lies off the centre and both diagonals, so that painted anywhere but in its own place it misses the black.
            val one = Cover(1, CoverKind.BAR, Vec2(1020.0, 300.0), 110.0, 50.0, 12.0, emptyList(), CoverEffect.Solid(Color.WHITE))
            val page = listOf(one) + listOf(CoverEffect.Gaussian(50), CoverEffect.Pixelate(50), CoverEffect.Frosted(50)).mapIndexed { i, e ->
                Cover(2L + i, CoverKind.BAR, Vec2(950.0, 400.0), 180.0, 150.0, 0.0, emptyList(), e)
            }
            val upright = IntSize(1200, 800)
            // Upright px to stored px, by EXIF's own definition of each value.
            val toStored = mapOf(
                1 to Affine.IDENTITY, 2 to Affine(-1.0, 0.0, 1200.0, 0.0, 1.0, 0.0), 5 to Affine(0.0, 1.0, 0.0, 1.0, 0.0, 0.0), 6 to Affine(0.0, 1.0, 0.0, -1.0, 0.0, 1200.0),
            )
            for ((orientation, m) in toStored) {
                val stored = if (orientation >= 5) upright.swapped() else upright
                val drawn = picture(stored.width, stored.height) { c, p ->
                    c.drawColor(Color.WHITE)
                    c.concat(m.toMatrix())
                    c.drawPath(pathOf(one.copy(halfWidth = one.halfWidth - 0.7, halfHeight = one.halfHeight - 0.7)), p.apply { color = Color.BLACK })
                }
                val png = Fixtures.encode(drawn, FixtureFormat.PNG)
                drawn.recycle()
                val bytes = if (orientation == 1) png else Fixtures.withMeta(png, FixtureFormat.PNG, FabricatedMeta.NONE.copy(exif = true, orientation = orientation))
                val file = (T04.openBytes(parts, session, "stored$orientation.png", bytes, "image/png") as OpenResult.Opened).ref
                assertEquals("stored with orientation $orientation", upright, file.size)
                val doc = EditDoc.unedited(file).copy(covers = page)
                if (orientation > 1) look("stored with orientation $orientation", doc, Color.WHITE)
                else look("flipped and turned", doc.copy(geometry = Geometry(1, true, 0.0, RectD(0.0, 0.0, 800.0, 1200.0), true)), Color.WHITE)
            }
            val placed = android.os.SystemClock.elapsedRealtime()
            TestReport.line("BL7 beside a Solid: the turned pages took ${(placed - before) / 1000.0} s")

            // Every effect at its weakest, middle and strongest.
            for (strength in listOf(1, 50, 100)) {
                look("a file at $strength", EditDoc.unedited(ref).copy(covers = covers.map { at(it, strength) }), colour)
                look("a file at $strength, white Solids", EditDoc.unedited(ref).copy(covers = white(covers).map { at(it, strength) }), Color.WHITE)
            }
            val pngs = android.os.SystemClock.elapsedRealtime()
            for (long in listOf(900, 1600, 2400, 4000)) for (quality in listOf(92, 50)) wrong += jpegPage(parts, session, long, quality, colour, 100)
            TestReport.line("BL7 beside a Solid: the strengths took ${(pngs - placed) / 1000.0} s, the JPEG pages ${(android.os.SystemClock.elapsedRealtime() - pngs) / 1000.0} s")
            assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }

    private fun at(c: Cover, strength: Int): Cover = when (c.effect) {
        is CoverEffect.Gaussian -> c.copy(effect = CoverEffect.Gaussian(strength))
        is CoverEffect.Pixelate -> c.copy(effect = CoverEffect.Pixelate(strength))
        is CoverEffect.Frosted -> c.copy(effect = CoverEffect.Frosted(strength))
        else -> c
    }

    /**
     * The scene as a JPEG, [long] px long. The encoder spreads the hidden black over its blocks, so the page itself is grey in
     * places beside a Solid, blur or no blur. What may come out is told from what may not by a second page: the same decoded px
     * with the Solids' colour over all they hide, so the two are equal wherever the picture shows and differ only underneath.
     */
    private suspend fun jpegPage(parts: ImagingParts, session: SessionId, long: Int, quality: Int, colour: Int, strength: Int): List<String> {
        val f = long / 2400.0
        val size = IntSize(long, (1600 * f).toInt())
        // An upright Solid too, its edges in the middle of the encoder's 8 px blocks, one area of each effect across its corner.
        fun off(v: Double) = floor(v * f / 8) * 8
        val box = RectD(off(120.0) + 3, off(1150.0) + 5, off(560.0) + 4, off(1450.0) + 3)
        val upright = Cover(20, CoverKind.BAR, Vec2(box.centerX, box.centerY), box.width / 2, box.height / 2, 0.0, emptyList(), CoverEffect.Solid(colour))
        val across = listOf(CoverEffect.Gaussian(1), CoverEffect.Pixelate(1), CoverEffect.Frosted(1)).mapIndexed { i, e ->
            Cover(21L + i, CoverKind.BAR, Vec2(box.right, box.top), 150 * f, 150 * f, 0.0, emptyList(), e)
        }
        val covers = solidsAndBlurs(colour).map { it.copy(centre = it.centre * f, halfWidth = it.halfWidth * f, halfHeight = it.halfHeight * f) } + upright + across
        val solids = covers.filter { it.effect is CoverEffect.Solid }
        val drawn = picture(size.width, size.height) { c, p ->
            c.drawColor(Color.WHITE)
            p.color = Color.BLACK
            for (s in solids) {
                val k = 1 - 0.7 / minOf(s.halfWidth, s.halfHeight)
                c.drawPath(pathOf(s.copy(halfWidth = s.halfWidth * k, halfHeight = s.halfHeight * k)), p)
            }
        }
        val bytes = java.io.ByteArrayOutputStream().also { drawn.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        drawn.recycle()
        val name = "page-$long-q$quality"
        val ref = (T04.openBytes(parts, session, "$name.jpg", bytes, "image/jpeg") as OpenResult.Opened).ref
        val shown = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inMutable = true })
        val c = Canvas(shown)
        for (s in solids) c.drawPath(pathOf(s), Paint().apply { color = colour })
        c.setBitmap(null)
        val doc = EditDoc.unedited(ref).copy(covers = covers)
        val besideAny = beside(doc.copy(covers = solids + Cover(99, CoverKind.BAR, Vec2(size.width / 2.0, size.height / 2.0), size.width / 2.0, size.height / 2.0, 0.0, emptyList(), CoverEffect.Gaussian(1))), 0.0)
        var darkest = 255
        val row = IntArray(size.width)
        for (y in 0 until size.height) {
            shown.getPixels(row, 0, size.width, 0, y, size.width, 1)
            for (x in row.indices) if (besideAny(x, y)) darkest = minOf(darkest, channels(row[x]).min())
        }
        val clean = open(parts, session, "$name-clean.png", shown)
        val side = if (long == 4000) 2000 else 2048 // 2000: the only size here at which the preview is the decoder's own half
        val p = parts.imaging.loadPreview(ref, side)
        val base = CoverTiles.baseOf(ref, p)!!
        p.release()
        TestReport.line(
            "BL7 $name: ${size.width}x${size.height}, preview decoded at 1/${ReductionPlan.plan(size, ref.format, minOf(1.0, side.toDouble() / long)).sampleSize}, " +
                "base ${base.pyramid.levels[0].width}x${base.pyramid.levels[0].height}, reduced by ${base.toSource.sx}; the page's own darkest beside a Solid $darkest",
        )
        val wrong = ArrayList<String>()
        val k = if (long == 900) 1.0 else 0.5
        for (effect in listOf(CoverEffect.Frosted::class, CoverEffect.Pixelate::class, CoverEffect.Gaussian::class)) {
            val one = doc.copy(covers = covers.filter { it.effect is CoverEffect.Solid || effect.isInstance(it.effect) }.map { at(it, strength) })
            val same = one.copy(source = clean)
            val what = "$name, ${effect.simpleName} $strength"
            val a = screen(T04.parts(), one, k, side)
            val b = screen(T04.parts(), same, k, side)
            wrong += listOfNotNull(leakAgainst("$what, paint", one, colour, a, b, k, exact = long != 4000))
            val rect = RectD(0.0, 0.0, size.width.toDouble(), size.height.toDouble())
            val ra = T04.parts().imaging.renderRegion(one, ToolFrame.OUTPUT, rect, 1.0)
            val rb = T04.parts().imaging.renderRegion(same, ToolFrame.OUTPUT, rect, 1.0)
            wrong += listOfNotNull(leakAgainst("$what, region", one, colour, ra.bitmap, rb.bitmap, 1.0))
            ra.release()
            rb.release()
            val fa = export(T04.parts(), one)
            val fb = export(T04.parts(), same)
            wrong += listOfNotNull(leakAgainst("$what, PNG", one, colour, fa, fb, 1.0))
            for (x in listOf(a, b, fa, fb)) x.recycle()
        }
        return wrong
    }

    /**
     * As [leak], for a page that is not pure white: each px of [b] against the same px of [clean], where nothing is hidden. [exact]:
     * both came by the same steps, so they may not differ at all; else (a JPEG halved by its decoder, a PNG by the app) by the 2 levels.
     */
    private fun leakAgainst(what: String, doc: EditDoc, colour: Int, b: Bitmap, clean: Bitmap, k: Double, exact: Boolean = true): String? {
        val inside = beside(doc, 2 / k)
        val floor = channels(colour)
        var n = 0
        var bad = 0
        var worst = 0
        var lighter = 0
        var differ = 0
        var ringing = 0
        val rowB = IntArray(b.width)
        val rowC = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(rowB, 0, b.width, 0, y, b.width, 1)
            clean.getPixels(rowC, 0, b.width, 0, y, b.width, 1)
            for (x in 0 until b.width) if (inside(((x + 0.5) / k).toInt(), ((y + 0.5) / k).toInt())) {
                n++
                if (rowB[x] != rowC[x]) {
                    differ++
                    val got = channels(rowB[x])
                    val may = channels(rowC[x])
                    // Either way: under a dark Solid the hidden thing may be the lighter one.
                    val under = (0..3).maxOf { may[it] - got[it] }
                    val over = (0..3).maxOf { got[it] - may[it] }
                    if (max(under, over) > 2) bad++
                    worst = max(worst, under)
                    lighter = max(lighter, over)
                }
                val c = channels(rowC[x])
                if ((0..3).any { floor[it] - c[it] > 2 }) ringing++
            }
        }
        val line = "BL7 beside a Solid, $what: $bad of $n px off from with nothing hidden, the worst darker by $worst, lighter by $lighter; $differ differ; $ringing below the colour by the page's ringing"
        TestReport.line(line)
        return if (n > 5_000 && bad == 0 && (differ == 0 || !exact)) null else line
    }

    @Test
    fun aTileNeverOutlivesAChangeToASolid() = runBlocking {
        val parts = T04.parts()
        val session = parts.sessions.create()
        try {
            // Two dark patches, a blur of each effect across both, a Solid on the first.
            val ref = open(parts, session, "two.png", picture(1200, 800) { c, p ->
                c.drawColor(Color.WHITE)
                p.color = Color.BLACK
                c.drawRect(300f, 200f, 400f, 600f, p)
                p.color = Color.rgb(20, 20, 120)
                c.drawRect(800f, 200f, 900f, 600f, p)
            })
            val solid = Cover(1, CoverKind.BAR, Vec2(350.0, 400.0), 205.0, 55.0, 90.0, emptyList(), CoverEffect.Solid(0xFFFFE0B2.toInt()))
            val moved = solid.copy(centre = Vec2(850.0, 400.0))
            val under = solid.copy(id = 3, halfWidth = 200.0, halfHeight = 50.0, effect = CoverEffect.Solid(Color.GREEN))
            val wrong = ArrayList<String>()
            for (e in listOf(CoverEffect.Gaussian(50), CoverEffect.Pixelate(50), CoverEffect.Frosted(50))) {
                val blur = Cover(2, CoverKind.BAR, Vec2(600.0, 400.0), 360.0, 120.0, 0.0, emptyList(), e)
                fun doc(vararg s: Cover) = EditDoc.unedited(ref).copy(covers = s.toList() + blur)
                val one = T04.parts() // the app's: it keeps its tiles from state to state, and has a preview's base and the export's
                var before = doc(solid)
                screen(one, before, 1.0, 2048).recycle()
                for ((what, now) in listOf(
                    "moved" to doc(moved), "resized" to doc(moved.copy(halfHeight = 75.0)), "turned" to doc(moved.copy(halfHeight = 75.0, angle = 110.0)),
                    "recoloured" to doc(moved.copy(effect = CoverEffect.Solid(Color.GREEN))), "deleted" to doc(), "added again" to doc(solid),
                    "a second above it" to doc(solid, moved), "with a green one under it" to doc(under, solid), "with the green one above" to doc(solid, under),
                )) {
                    val shown = screen(one, now, 1.0, 2048)
                    val rect = RectD(0.0, 0.0, 1200.0, 800.0)
                    val region = one.imaging.renderRegion(now, ToolFrame.OUTPUT, rect, 1.0)
                    val file = export(one, now)
                    val fresh = export(T04.parts(), now)
                    val old = export(T04.parts(), before)
                    val inside = beside(now, 3.0, before)
                    val n = (280 until 520 step 2).sumOf { y -> (240 until 960 step 2).count { x -> inside(x, y) } }
                    fun against(b: Bitmap): Int {
                        var worst = 0
                        for (y in 280 until 520 step 2) for (x in 240 until 960 step 2) if (inside(x, y)) worst = max(worst, far(b.getPixel(x, y), fresh.getPixel(x, y)))
                        return worst
                    }
                    val line = "BL7 a Solid $what, $e: against a fresh instance's file, paint ${against(shown)}, region ${against(region.bitmap)}, " +
                        "file ${against(file)}; the state before is ${against(old)} away; $n points"
                    TestReport.line(line)
                    if (against(shown) > 2 || against(region.bitmap) > 2 || against(file) > 2 || against(old) <= 2 || n < 10_000) wrong += line
                    region.release()
                    for (b in listOf(shown, file, fresh, old)) b.recycle()
                    before = now
                }
            }
            wrong += storeAfterReset(parts, ref)
            assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        } finally {
            parts.sessions.delete(session)
        }
    }

    // ---------------------------------------------------------------- M13.7: review round 1

    /**
     * Two Solids that overlap by a hair over a white page: a px whose centre is inside either may be partly covered by each, and in
     * the saved file must be exactly one's colour all the same. By paint and by region printed, not judged: those draw each Solid
     * smooth and no more, so they show less covered than the file there, never more. Left out: a centre nearer an edge than [HAIR].
     */
    private suspend fun seams(parts: ImagingParts, session: SessionId): List<String> {
        val page = open(parts, session, "seam.png", picture(2048, 2048) { c, _ -> c.drawColor(Color.WHITE) })
        val wrong = ArrayList<String>()
        val mid = Vec2(1024.0, 1024.0)
        for ((overlap, xs, side) in listOf(Triple("2 px", 769.0 to 1279.0, 513), Triple("half a px", 768.75 to 1280.25, 2048))) {
            for ((name, angle, other) in listOf(Triple("black", 0.0, Color.BLACK), Triple("black, turned", 20.0, Color.BLACK), Triple("black and red, turned", 20.0, Color.rgb(200, 0, 0)))) {
                fun square(id: Long, x: Double, colour: Int) =
                    Cover(id, CoverKind.SQUARE, Affine.rotateDegrees(angle, mid.x, mid.y).mapPoint(Vec2(x, 1024.0)), 256.0, 256.0, angle, emptyList(), CoverEffect.Solid(colour))
                val pair = listOf(square(1, xs.first, Color.BLACK), square(2, xs.second, other))
                val toLocal = pair.map { CoverGeometry.localToSource(it).inverse()!! }
                run {
                    val doc = EditDoc.unedited(page).copy(scaleX = side / 2048.0, scaleY = side / 2048.0, covers = pair)
                    val back = doc.sourceToOutput().inverse()!!
                    val region = T04.parts().imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(0.0, 0.0, side.toDouble(), side.toDouble()), 1.0)
                    for ((path, b) in listOf("paint" to screen(parts, doc, 1.0, 2048), "region" to region.bitmap, "PNG" to export(parts, doc))) {
                        var checked = 0
                        var off = 0
                        var worst = 0
                        var deepest = 0.0
                        for (y in side / 4 until side * 3 / 4) for (x in side * 2 / 5 until side * 3 / 5) { // the seam, and well to each side
                            val p = back.mapPoint(Vec2(x + 0.5, y + 0.5))
                            val depth = toLocal.maxOf { m -> m.mapPoint(p).let { 256 - max(abs(it.x), abs(it.y)) } } * side / 2048
                            if (depth <= 0) continue
                            val c = b.getPixel(x, y)
                            val off1 = c != Color.BLACK && c != other
                            if (off1) deepest = max(deepest, depth)
                            if (depth <= HAIR) continue
                            checked++
                            if (off1) off++
                            worst = max(worst, minOf(far(c, Color.BLACK), far(c, other)))
                        }
                        val line = "BL7 two Solids over each other by $overlap, $name, $side px, $path${if (path == "PNG") "" else " (not judged)"}: " +
                            "$off of $checked px inside are not a Solid's colour, the worst $worst off, the deepest %.4f px in".format(deepest)
                        TestReport.line(line)
                        if (path == "PNG" && (off > 0 || checked < 10_000)) wrong += line
                        if (path != "region") b.recycle()
                    }
                    region.release()
                }
            }
        }

        // Two long edges that nearly meet and nearly stand upright: the whole-px fill can miss a px farther inside than HAIR, by more
        // the longer the edge. A known limit, not held to HAIR. Measured (M13.7): 5,800 px long, 390 px inside show the page, the worst
        // 143 levels, the deepest 0.0750 px in; 2,900 px long, 84 and 0.0362 px; the long pair laid level, none. So such an edge is
        // filled to within about eight hundredths of a px. Judged: nothing deeper than 0.25 px, where an ordinary seam's px lie.
        val all = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("pb.edges") == "1"
        val others = listOf("2,900 px long, nearly upright", "5,800 px long, nearly level")
        for (variant in listOf("5,800 px long, nearly upright") + if (all) others else emptyList()) {
            val level = variant.endsWith("level")
            val end = if (variant.startsWith("2")) 2950.0 else 5850.0
            val tall = IntSize(3072, end.toInt() + 150)
            val size = if (level) tall.swapped() else tall
            fun placed(x: Double, y: Double) = if (level) Vec2(tall.height - y, x) else Vec2(x, y) // a quarter turn, clockwise
            val quads = listOf(
                listOf(placed(1000.0, 50.0), placed(2000.0, 50.0), placed(2010.0, end), placed(1000.0, end)),
                listOf(placed(2019.0, 50.0), placed(3000.0, 50.0), placed(3000.0, end), placed(2009.0, end)),
            )
            val areas = quads.mapIndexed { i, q ->
                val centre = Vec2((q.minOf { it.x } + q.maxOf { it.x }) / 2, (q.minOf { it.y } + q.maxOf { it.y }) / 2)
                val hw = (q.maxOf { it.x } - q.minOf { it.x }) / 2
                val hh = (q.maxOf { it.y } - q.minOf { it.y }) / 2
                Cover(i + 1L, CoverKind.FREEHAND, centre, hw, hh, 0.0, q.map { Vec2((it.x - centre.x) / hw, (it.y - centre.y) / hh) }, CoverEffect.Solid(Color.BLACK))
            }
            for ((area, q) in areas zip quads) {
                val outline = CoverGeometry.sourceOutline(area)
                assertTrue("$variant: the outline is $outline", outline.size == 4 && outline.zip(q).all { (p, w) -> (p - w).length < 1e-6 })
            }
            val long = open(parts, session, "long-${size.width}x${size.height}.png", picture(size.width, size.height) { c, _ -> c.drawColor(Color.WHITE) })
            val b = export(parts, EditDoc.unedited(long).copy(covers = areas))
            // How far inside one convex area, the nearest edge's distance; both are wound clockwise on the screen.
            fun inside(q: List<Vec2>, p: Vec2) = q.indices.minOf { i ->
                val d = q[(i + 1) % 4] - q[i]
                (d.x * (p.y - q[i].y) - d.y * (p.x - q[i].x)) / d.length
            }
            var checked = 0
            var off = 0
            var deep = 0
            var worst = 0
            var deepest = 0.0
            for (along in 50 until end.toInt()) for (across in 1990 until 2030) {
                val p = placed(across + 0.5, along + 0.5)
                val depth = quads.maxOf { inside(it, p) }
                if (depth <= 0) continue
                checked++
                val c = b.getPixel(p.x.toInt(), p.y.toInt())
                if (c == Color.BLACK) continue
                off++
                if (depth > HAIR) deep++
                worst = max(worst, far(c, Color.BLACK))
                deepest = max(deepest, depth)
            }
            val at = placed(2009.5, if (end > 5000) 5590.5 else 2820.5)
            val line = "BL7 two Solids along an edge $variant, PNG: $off of $checked px inside are not their colour, $deep of them more than 1/32 px in, " +
                "the worst $worst off, the deepest %.4f px in; px (${at.x.toInt()}, ${at.y.toInt()}), %.4f px in one and %.4f in the other, is %08x"
                    .format(deepest, inside(quads[0], at), inside(quads[1], at), b.getPixel(at.x.toInt(), at.y.toInt()))
            TestReport.line(line)
            if (deepest > 0.25 || checked < 50_000) wrong += line
            b.recycle()
        }
        return wrong
    }

    /**
     * The px of [b] (source px under [toB]) that are not what the same page gives with nothing hidden, [clean]. How many, how
     * far off, and how far outside the Solids' outlines, px of [b].
     */
    private fun trace(what: String, doc: EditDoc, toB: Affine, b: Bitmap, clean: Bitmap) {
        val lines = doc.covers.map { c -> CoverGeometry.sourceOutline(c).map { toB.mapPoint(it) } }
        val back = toB.inverse()!!
        var n = 0
        var inside = 0
        var worst = 0
        var reach = 0.0
        var deepest = 0.0
        val row = IntArray(b.width)
        val want = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            clean.getPixels(want, 0, b.width, 0, y, b.width, 1)
            for (x in row.indices) {
                if (row[x] == want[x]) continue
                n++
                worst = max(worst, far(row[x], want[x]))
                val p = Vec2(x + 0.5, y + 0.5)
                val edge = lines.minOf { l -> l.indices.minOf { i -> distance(p, l[i], l[(i + 1) % l.size]) } }
                if (doc.covers.any { CoverGeometry.contains(it, back.mapPoint(p)) }) {
                    inside++
                    deepest = max(deepest, edge)
                } else {
                    reach = max(reach, edge)
                }
            }
        }
        TestReport.line(
            "BL7 under a Solid's edge, $what (a known limit, not judged): $n of ${b.width * b.height} px differ ($inside inside, up to %.4f px in), ".format(deepest) +
                "the worst by $worst, up to %.2f px outside".format(reach),
        )
    }

    private fun distance(p: Vec2, a: Vec2, b: Vec2): Double {
        val d = b - a
        val t = (((p.x - a.x) * d.x + (p.y - a.y) * d.y) / max(1e-12, d.x * d.x + d.y * d.y)).coerceIn(0.0, 1.0)
        return (p - (a + d * t)).length
    }

    /**
     * [doc] on a page and on [clean], the same page with nothing hidden, by the three ways out; [more]: at other scales too.
     *
     * [leaks]: how the two differ. Printed, none of it judged: a picture drawn resampled mixes px a Solid hides into the px beside
     * it, a known limit put before the operator (M13.7: growing the Solids over those px was built, and taken out again).
     *
     * Judged: how far the Solids themselves are drawn.
     */
    private suspend fun edges(what: String, doc: EditDoc, clean: SourceRef, more: Boolean, leaks: Boolean): List<String> {
        val same = doc.copy(source = clean)
        val m = doc.sourceToOutput()
        val s = doc.outputPixelSize()
        val wrong = ArrayList<String>()
        val screens = listOf(1.0 to 2048) + if (more) listOf(1.7 to 2048, 0.6 to 700, 0.3 to 2048) else emptyList()
        val whole = RectD(0.0, 0.0, s.width.toDouble(), s.height.toDouble())
        val part = RectD(3.3, 2.6, s.width - 4.0, s.height - 5.0)
        val regions = listOf(whole to 1.0) + if (more) listOf(part to 1.0, part to 0.83) else emptyList()
        if (leaks) {
            val a = export(T04.parts(), doc)
            val b = export(T04.parts(), same)
            trace("$what, PNG", doc, m, a, b)
            a.recycle()
            b.recycle()
        }
        if (leaks) for ((k, side) in screens) {
            val a = screen(T04.parts(), doc, k, side, Color.WHITE)
            val b = screen(T04.parts(), same, k, side, Color.WHITE)
            trace("$what, paint at $k from $side", doc, m then Affine.scale(k), a, b)
            a.recycle()
            b.recycle()
        }
        if (leaks) for ((rect, k) in regions) {
            val a = T04.parts().imaging.renderRegion(doc, ToolFrame.OUTPUT, rect, k)
            val b = T04.parts().imaging.renderRegion(same, ToolFrame.OUTPUT, rect, k)
            trace("$what, region from ${rect.left} at $k", doc, m then Affine.translate(-rect.left, -rect.top) then Affine.scale(k), a.bitmap, b.bitmap)
            a.release()
            b.release()
        }

        // How far the Solids themselves are drawn, black on the white page: on the screen and in a region at most 1.25 of their px past the
        // outline, and at the file's own scale no px that the file does not cover as much: what looks covered is. The 1.25 is chosen
        // between two measurements (M13.7): 1.04, the smooth edge of a join shown at 0.3; and 4.33, the fault this is for, a Solid
        // drawn larger on the screen than its outline.
        val black = same.copy(covers = doc.covers.map { it.copy(effect = CoverEffect.Solid(Color.BLACK)) })
        val saved = export(T04.parts(), black)
        val out = drawnOut(black, m, saved)
        fun shown(way: String, toB: Affine, b: Bitmap, sameGrid: Boolean) {
            val far = drawnOut(black, toB, b)
            val more = if (sameGrid) moreCovered(b, saved) else 0
            val k = toB.meanScale
            val line = "BL7 how far a Solid is drawn, $what, $way: %.2f px past its outline (%.2f source px); the file %.2f (%.2f source px); ".format(far, far / k, out, out / m.meanScale) +
                if (sameGrid) "$more px more covered than in the file" else "another scale than the file's"
            TestReport.line(line)
            if (far > 1.25 || more > 0) wrong += line
        }
        for ((k, side) in screens) screen(T04.parts(), black, k, side, Color.WHITE).let { shown("paint at $k", m then Affine.scale(k), it, k == 1.0); it.recycle() }
        for ((rect, k) in regions) {
            val r = T04.parts().imaging.renderRegion(black, ToolFrame.OUTPUT, rect, k)
            shown("region from ${rect.left} at $k", m then Affine.translate(-rect.left, -rect.top) then Affine.scale(k), r.bitmap, rect == whole)
            r.release()
        }
        saved.recycle()
        return wrong
    }

    /** The farthest centre of a px a black Solid touches on a white page, px of [b] outside the outline. */
    private fun drawnOut(doc: EditDoc, toB: Affine, b: Bitmap): Double {
        val lines = doc.covers.map { c -> CoverGeometry.sourceOutline(c).map { toB.mapPoint(it) } }
        val row = IntArray(b.width)
        val touched = Array(b.height) { y -> b.getPixels(row, 0, b.width, 0, y, b.width, 1); BooleanArray(b.width) { row[it] and 0xFFFFFF != 0xFFFFFF } }
        fun at(x: Int, y: Int) = y !in touched.indices || x !in row.indices || touched[y][x]
        var far = 0.0
        for (y in touched.indices) for (x in row.indices) {
            // Only the rim: a px with a touched one on every side is nearer than one of them, or inside.
            if (!touched[y][x] || (at(x - 1, y) && at(x + 1, y) && at(x, y - 1) && at(x, y + 1))) continue
            val p = Vec2(x + 0.5, y + 0.5)
            if (doc.covers.none { CoverGeometry.contains(it, toB.inverse()!!.mapPoint(p)) }) {
                far = max(far, lines.minOf { l -> l.indices.minOf { i -> distance(p, l[i], l[(i + 1) % l.size]) } })
            }
        }
        return far
    }

    /** Px that are darker in [shown] than in [file] by more than 3 levels: black Solids on white, one px grid. */
    private fun moreCovered(shown: Bitmap, file: Bitmap): Int {
        assertEquals(file.width to file.height, shown.width to shown.height)
        val a = IntArray(shown.width)
        val b = IntArray(shown.width)
        var n = 0
        for (y in 0 until shown.height) {
            shown.getPixels(a, 0, a.size, 0, y, a.size, 1)
            file.getPixels(b, 0, b.size, 0, y, b.size, 1)
            for (x in a.indices) {
                if (Color.green(b[x]) - Color.green(a[x]) > 3) n++
            }
        }
        return n
    }

    /**
     * What is hidden lies hard against the inside of every Solid's edge: the px whose centres are inside, and no other, are black
     * (drawn without anti-aliasing, which a bare Paint() has from Android 12). `--arg pb.edges=1`: every scale by every way out, and every leak printed.
     */
    private suspend fun underTheEdges(parts: ImagingParts, session: SessionId): List<String> {
        val began = android.os.SystemClock.elapsedRealtime()
        val wrong = ArrayList<String>()
        val all = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("pb.edges") == "1"
        val hide = CoverEffect.Solid(Color.WHITE)
        // The reviewer's page: a stripe two px wide just inside a square's left edge.
        val stripe = open(parts, session, "stripe.png", picture(4320, 4320) { c, p ->
            c.drawColor(Color.WHITE)
            p.color = Color.BLACK
            c.drawRect(1622f, 1800f, 1624f, 2400f, p)
        })
        val bare = open(parts, session, "bare.png", picture(4320, 4320) { c, _ -> c.drawColor(Color.WHITE) })
        val square = listOf(Cover(1, CoverKind.SQUARE, Vec2(2160.0, 2160.0), 540.0, 540.0, 0.0, emptyList(), hide))
        wrong += edges("the stripe to 512", EditDoc.unedited(stripe).copy(scaleX = 512 / 4320.0, scaleY = 512 / 4320.0, covers = square), bare, all, true)

        val covers = listOf(
            Cover(1, CoverKind.SQUARE, Vec2(250.0, 250.0), 150.0, 150.0, 0.0, emptyList(), hide),
            Cover(2, CoverKind.BAR, Vec2(700.3, 200.6), 200.2, 90.7, 0.0, emptyList(), hide),
            Cover(3, CoverKind.BAR, Vec2(300.0, 650.0), 180.0, 110.0, 17.0, emptyList(), hide),
            Cover(4, CoverKind.STAR, Vec2(750.0, 620.0), 200.0, 200.0, 8.0, emptyList(), hide),
            Cover(5, CoverKind.CIRCLE, Vec2(1040.0, 650.0), 110.4, 110.4, 0.0, emptyList(), hide),
        )
        fun page() = picture(1200, 900) { c, p ->
            c.drawColor(Color.WHITE)
            p.color = Color.BLACK
            p.isAntiAlias = false
            for (s in covers) c.drawPath(pathOf(s), p)
        }
        val ref = open(parts, session, "edges.png", page())
        val white = open(parts, session, "edges-bare.png", picture(1200, 900) { c, _ -> c.drawColor(Color.WHITE) })
        val plain = EditDoc.unedited(ref).copy(covers = covers)
        fun scaled(d: EditDoc, x: Double, y: Double = x) = d.copy(scaleX = x, scaleY = y)
        val straightened = plain.copy(geometry = Geometry(0, false, 3.3, T04.inscribedCrop(ref.size, 3.3), false))
        val turned = plain.copy(geometry = Geometry(1, true, 0.0, RectD(0.0, 0.0, 900.0, 1200.0), true))
        wrong += edges("full size", plain, white, true, all)
        wrong += edges("to 0.37", scaled(plain, 0.37), white, all, true)
        wrong += edges("to 0.5", scaled(plain, 0.5), white, all, all)
        wrong += edges("to 0.2", scaled(plain, 0.2), white, all, all)
        wrong += edges("to 1.5", scaled(plain, 1.5), white, all, all)
        wrong += edges("to 0.6 by 0.35", scaled(plain, 0.6, 0.35), white, all, all)
        wrong += edges("straightened", straightened, white, all, all)
        wrong += edges("straightened to 0.37", scaled(straightened, 0.37), white, all, all)
        wrong += edges("flipped and turned to 0.37", scaled(turned, 0.37), white, all, all)

        // A join: two cells of that page, each drawn at 0.45.
        val whole = RectD(0.0, 0.0, 1200.0, 900.0)
        val left = IntRect(0, 0, 540, 405)
        val right = IntRect(540, 0, 1080, 405)
        val canvas = IntSize(1080, 405)
        val layout = JoinLayout(canvas, canvas, 1.0, false, listOf(CellPlacement(0, "a", left, left, whole), CellPlacement(1, "b", right, right, whole)), emptyList())
        fun joined(page: SourceRef.File) = SourceRef.Join(JoinDoc(listOf(JoinCell("a", page), JoinCell("b", page)), JoinGrid(1, 2)), layout)
        val both = listOf(0.0, 540.0).flatMap { dx ->
            covers.map { it.copy(id = it.id + dx.toLong(), centre = Vec2(it.centre.x * 0.45 + dx, it.centre.y * 0.45), halfWidth = it.halfWidth * 0.45, halfHeight = it.halfHeight * 0.45) }
        }
        wrong += edges("a join", EditDoc.unedited(joined(ref)).copy(covers = both), joined(white), all, all)
        wrong += edges("a join to 0.6", scaled(EditDoc.unedited(joined(ref)).copy(covers = both), 0.6), joined(white), all, all)

        // A JPEG against its own decoded px with the Solids over them. A lossy file spreads what is hidden over its
        // own blocks, so its visible px beside a Solid already hold some, and no painter can make it equal.
        if (all) {
            val bytes = page().let { b -> java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray().also { b.recycle() } }
            val jpeg = (T04.openBytes(parts, session, "edges.jpg", bytes, "image/jpeg") as OpenResult.Opened).ref
            val shown = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inMutable = true })
            Canvas(shown).apply { for (s in covers) drawPath(pathOf(s), Paint().apply { color = Color.WHITE; isAntiAlias = false }); setBitmap(null) }
            val clean = open(parts, session, "edges-clean.png", shown)
            for (k in listOf(1.0, 0.7, 0.5, 0.37, 0.2)) {
                val doc = scaled(plain, k)
                val a = export(T04.parts(), doc.copy(source = jpeg))
                val b = export(T04.parts(), doc.copy(source = clean))
                trace("a JPEG to $k, PNG", doc, doc.sourceToOutput(), a, b)
                a.recycle()
                b.recycle()
            }
        }
        TestReport.line("BL7 under a Solid's edge: took ${(android.os.SystemClock.elapsedRealtime() - began) / 1000.0} s")
        return wrong
    }

    private companion object {
        /**
         * Px: a centre this near an outline may fall on either side of it, for the canvas rounds outlines. Measured in saved files
         * (M13.7): px inside that a whole-px fill missed lay at most 0.0011 px in on the two squares, 0.0208 on the shapes of [edges].
         */
        const val HAIR = 1.0 / 32
    }

    /** M13.7: the store comes back to its limits when the document stops needing its tiles (finding 13). */
    private suspend fun storeAfterReset(parts: ImagingParts, ref: SourceRef.File): List<String> {
        val tiles = CoverTiles { _, _ -> error("not asked for") }
        val held = CoverTiles::class.java.getDeclaredField("tiles").apply { isAccessible = true }.get(tiles) as CoverStore<*, *>
        val p = parts.imaging.loadPreview(ref, 2048)
        val many = EditDoc.unedited(ref).copy(covers = List(20) { Cover(it + 1L, CoverKind.CIRCLE, Vec2(100.0 + 50 * it, 400.0), 40.0, 40.0, 0.0, emptyList(), CoverEffect.Pixelate(50)) })
        val wrong = ArrayList<String>()
        for ((what, next) in listOf("Reset" to many.copy(covers = emptyList()), "all but three deleted" to many.copy(covers = many.covers.take(3)))) {
            tiles.forPaint(many, p)
            val before = held.size
            tiles.forPaint(next, p)
            val line = "BL8 the tile store holds $before tiles for 20 areas and ${held.size} after $what, of at most 16"
            TestReport.line(line)
            if (before != 20 || held.size > 16) wrong += line
        }
        p.release()
        return wrong
    }
}
