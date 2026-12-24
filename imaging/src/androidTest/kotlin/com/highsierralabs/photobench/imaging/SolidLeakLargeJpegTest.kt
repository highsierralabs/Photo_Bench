package com.highsierralabs.photobench.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntRect
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestArgs
import com.highsierralabs.photobench.testing.TestReport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A release check (BL-7, M13.5): nothing a Solid hides comes out in a blur beside it, on JPEGs of a phone photograph's size.
 * Opt-in, `--arg pb.leak=1`: with no other argument it is the release set (about 3 minutes); the plan says what each chooses.
 * 3072 x 4096 is the tight page: the smallest its decoder reduces, a base pixel 4 source px to a colour block's 16.
 *
 * The verdict: every row against "seen" is equal, px for px. "never" is printed only.
 *
 * Every row compares the page with one of two others through the same areas and the same way out:
 * - **seen**: the page's own decoded px with the Solids' colour over all they hide, as a PNG. It equals the page wherever the
 *   picture shows, the encoder's mixing included, so a difference is more than the file's visible px carry. A PNG is halved by the
 *   app where a JPEG may be halved by its decoder: there the two differ by that rounding too.
 * - **never**: a JPEG of the bare page, on which nothing was ever hidden. Same decode, so a difference is all of the hidden
 *   thing's trace, what the file's visible px carry (the floor, printed for each page) included.
 */
@RunWith(AndroidJUnit4::class)
class SolidLeakLargeJpegTest {
    private val ctx get() = T04.ctx
    private fun arg(name: String, default: String) = TestArgs.string("pb.leak.$name") ?: default
    private fun list(name: String, default: String) = arg(name, default).split('_')

    private var compared = 0
    private val wrong = ArrayList<String>()

    @After
    fun clean() {
        FixtureUris.clear(ctx)
        ImagingFactory.exportCache(ctx).listFiles()?.forEach { it.delete() }
    }

    private class Kind(val page: Int, val solid: Int, val hidden: Int)

    private val kinds = mapOf(
        "red" to Kind(0xFF808080.toInt(), 0xFFA0A0A0.toInt(), Color.RED),
        "blue" to Kind(0xFF808080.toInt(), 0xFFA0A0A0.toInt(), Color.BLUE),
        "white" to Kind(0xFF808080.toInt(), Color.BLACK, Color.WHITE),
        "black" to Kind(Color.WHITE, 0xFFE0E0E0.toInt(), Color.BLACK),
    )

    private fun effectOf(s: String): CoverEffect = s.drop(1).toInt().let {
        when (s[0]) { 'g' -> CoverEffect.Gaussian(it); 'p' -> CoverEffect.Pixelate(it); else -> CoverEffect.Frosted(it) }
    }

    private fun pathOf(outline: List<Vec2>) = Path().apply {
        outline.forEachIndexed { i, p -> if (i == 0) moveTo(p.x.toFloat(), p.y.toFloat()) else lineTo(p.x.toFloat(), p.y.toFloat()) }
        close()
    }

    /** Two upright Solids whose edges lie at odd places of the 16 px blocks, a turned bar and a freehand loop. */
    private fun solids(s: IntSize, colour: Int): List<Cover> {
        val e = CoverEffect.Solid(colour)
        fun on(v: Double, rest: Int) = floor(v / 16) * 16 + rest
        fun upright(id: Long, l: Double, t: Double, r: Double, b: Double) = Cover(id, CoverKind.BAR, Vec2((l + r) / 2, (t + b) / 2), (r - l) / 2, (b - t) / 2, 0.0, emptyList(), e)
        val loop = List(24) { i ->
            val a = i * Math.PI / 12
            val r = if (i % 2 == 0) 1.0 else 0.8
            Vec2(r * kotlin.math.cos(a), r * kotlin.math.sin(a))
        }
        val w = s.width.toDouble()
        val h = s.height.toDouble()
        return listOf(
            upright(1, on(.10 * w, 5), on(.08 * h, 3), on(.42 * w, 11), on(.25 * h, 13)),
            upright(2, on(.58 * w, 9), on(.10 * h, 7), on(.88 * w, 5), on(.24 * h, 1)),
            Cover(3, CoverKind.BAR, Vec2(.3 * w, .5 * h), .2 * w, .07 * h, 17.0, emptyList(), e),
            Cover(4, CoverKind.FREEHAND, Vec2(.68 * w, .75 * h), .2 * w, .12 * h, -20.0, loop, e),
        )
    }

    /** An area across an edge or corner of each. */
    private fun areas(s: IntSize, solids: List<Cover>, e: CoverEffect): List<Cover> {
        val half = .07 * s.longSide
        fun at(i: Int, x: Double, y: Double) = Cover(10L + i, CoverKind.SQUARE, Vec2(x, y), half, half, 0.0, emptyList(), e)
        val (a, b, c, d) = solids
        return listOf(
            at(0, a.centre.x + a.halfWidth, a.centre.y + a.halfHeight), at(1, b.centre.x + b.halfWidth, b.centre.y + b.halfHeight),
            at(2, c.centre.x + c.halfWidth, c.centre.y), at(3, d.centre.x, d.centre.y + d.halfHeight),
        )
    }

    /** The px of a picture ([k] of its px to a source px, from source px ([left], [top])) that a measurement looks at. */
    private inner class Look(val size: IntSize, val k: Double, val left: Int, val top: Int, val edges: List<List<Vec2>>, paintMask: (Canvas, Paint) -> Unit) {
        val at: IntArray

        init {
            val b = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ALPHA_8)
            val c = Canvas(b)
            c.scale(k.toFloat(), k.toFloat())
            c.translate(-left.toFloat(), -top.toFloat())
            paintMask(c, Paint())
            c.setBitmap(null)
            val row = b.rowBytes
            val px = ByteArray(row * b.height)
            b.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px))
            b.recycle()
            var n = 0
            for (y in 0 until size.height) for (x in 0 until size.width) if (px[y * row + x] != 0.toByte()) n++
            at = IntArray(n)
            n = 0
            for (y in 0 until size.height) for (x in 0 until size.width) if (px[y * row + x] != 0.toByte()) at[n++] = y * size.width + x
        }

        fun read(b: Bitmap): IntArray {
            check(b.width == size.width && b.height == size.height) { "${b.width}x${b.height}, not $size" }
            val out = IntArray(at.size)
            val row = IntArray(b.width)
            var y = -1
            for (i in at.indices) {
                val p = at[i]
                if (p / b.width != y) { y = p / b.width; b.getPixels(row, 0, b.width, 0, y, b.width, 1) }
                out[i] = row[p % b.width]
            }
            return out
        }

        /** Source px from px [i]'s centre to the nearest outline of a Solid. */
        fun distance(i: Int): Double {
            val x = left + (at[i] % size.width + .5) / k
            val y = top + (at[i] / size.width + .5) / k
            var best = Double.MAX_VALUE
            for (poly in edges) {
                var a = poly.last()
                for (b in poly) {
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val t = (((x - a.x) * dx + (y - a.y) * dy) / max(1e-12, dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                    val ex = x - a.x - t * dx
                    val ey = y - a.y - t * dy
                    best = min(best, ex * ex + ey * ey)
                    a = b
                }
            }
            return sqrt(best)
        }

        /** Prints the row; [which] says what it is compared with, and only "seen" counts for the verdict. */
        fun report(what: String, which: String, got: IntArray, clean: IntArray) {
            var differ = 0
            var over = 0
            var far = 0.0
            var farOver = 0.0
            val up = IntArray(3)
            val down = IntArray(3)
            val bands = IntArray(5) // the worst within 2, 4, 8, 16 source px, and beyond
            for (i in got.indices) if (got[i] != clean[i]) {
                differ++
                var most = 0
                for (c in 0..2) {
                    val d = ((got[i] shr (16 - 8 * c)) and 255) - ((clean[i] shr (16 - 8 * c)) and 255)
                    if (d > 0) up[c] = max(up[c], d) else down[c] = max(down[c], -d)
                    most = max(most, kotlin.math.abs(d))
                }
                val dist = distance(i)
                far = max(far, dist)
                if (most > 2) { over++; farOver = max(farOver, dist) }
                val band = if (dist <= 2) 0 else if (dist <= 4) 1 else if (dist <= 8) 2 else if (dist <= 16) 3 else 4
                bands[band] = max(bands[band], most)
            }
            val line = "LEAK $what | against $which | $differ of ${got.size} differ, $over by more than 2 | up ${up.joinToString("/")} down ${down.joinToString("/")} | " +
                "farthest %.1f, by more than 2 %.1f | worst within 2,4,8,16, beyond: ${bands.joinToString("/")}".format(far, farOver)
            TestReport.line(line)
            if (which == "seen") {
                compared++
                if (differ > 0 || got.size < 100_000) wrong += line
            }
        }
    }

    /** The subsampling the file's own frame header gives, as each component's sampling factors. */
    private fun sampling(b: ByteArray): String {
        var i = 2
        while (i + 4 < b.size) {
            val m = b[i + 1].toInt() and 255
            val n = ((b[i + 2].toInt() and 255) shl 8) or (b[i + 3].toInt() and 255)
            if (m in 0xC0..0xC2) return (0 until b[i + 9]).joinToString(" ") { "%02x".format(b[i + 11 + 3 * it]) }
            i += 2 + n
        }
        return "?"
    }

    @Test
    fun nothingFromUnderASolidComesOutBesideItOnLargeJpegs() = runBlocking {
        assumeTrue("run only on request (--arg pb.leak=1)", TestArgs.string("pb.leak") == "1")
        val began = SystemClock.elapsedRealtime()
        val session = T04.parts().sessions.create()
        try {
            for (size in list("page", "3072x4096_3072x4080_6144x8160")) {
                val (w, h) = size.split('x').map { it.toInt() }
                for (hidden in list("hidden", "red_blue_white")) page(session, IntSize(w, h), hidden, arg("turned", "0") == "1")
            }
        } finally {
            T04.parts().sessions.delete(session)
            TestReport.line("LEAK ${wrong.size} of $compared rows differ from \"seen\"; took ${(SystemClock.elapsedRealtime() - began) / 1000} s")
        }
        assertTrue("no row was compared with \"seen\"", compared > 0)
        assertTrue("${wrong.size} of $compared rows are not the page with nothing hidden:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    private suspend fun page(session: SessionId, size: IntSize, hidden: String, turned: Boolean) {
        val kind = kinds.getValue(hidden)
        val solids = solids(size, kind.solid)
        val outlines = solids.map { CoverGeometry.sourceOutline(it) }
        val stored = if (turned) IntSize(size.height, size.width) else size
        val meta = FabricatedMeta.NONE.copy(exif = true, orientation = 6)
        fun Canvas.fromUpright() { if (turned) { translate(0f, stored.height.toFloat()); rotate(-90f) } }

        // The page; the bare page; the page as it shows, with nothing under the Solids.
        fun jpeg(hide: Boolean): ByteArray {
            val b = Bitmap.createBitmap(stored.width, stored.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(kind.page)
            c.fromUpright()
            if (hide) for (s in solids) {
                val f = 1 - 0.7 / min(s.halfWidth, s.halfHeight)
                c.drawPath(pathOf(CoverGeometry.sourceOutline(s.copy(halfWidth = s.halfWidth * f, halfHeight = s.halfHeight * f))), Paint().apply { color = kind.hidden })
            }
            c.setBitmap(null)
            val out = java.io.ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 92, out)
            b.recycle()
            return if (turned) Fixtures.withMeta(out.toByteArray(), FixtureFormat.JPEG, meta) else out.toByteArray()
        }
        suspend fun open(name: String, bytes: ByteArray, mime: String): SourceRef.File =
            File(ctx.cacheDir, "pbtest_$name").let { f -> f.writeBytes(bytes); T04.openFile(T04.parts(), session, name, f, mime).also { f.delete() } }

        val bytes = jpeg(true)
        val against = list("against", "seen")
        val refs = LinkedHashMap<String, SourceRef.File>()
        val page = open("page.jpg", bytes, "image/jpeg")
        check(page.size == size) { "${page.size}" }
        val name = "${size.width}x${size.height}${if (turned) " sideways" else ""} $hidden"
        val shown = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inMutable = true })
        val side = arg("side", "2048").toInt()
        val sample = { long: Int -> ReductionPlan.plan(stored, PictureFormat.JPEG, min(1.0, long.toDouble() / size.longSide)).sampleSize }
        TestReport.line("LEAK $name | sampling ${sampling(bytes)} | growth ${SolidPaint.GROW} | the preview of $side decoded at 1/${sample(side)}, the tiles of an export or region at 1/${sample(2048)}")
        if (!turned && arg("floor", "0") == "1") {
            // The floor: the page's own px outside every Solid (no area at all), against the bare page.
            val ring = Look(size, 1.0, 0, 0, outlines) { c, p ->
                p.style = Paint.Style.STROKE
                p.strokeWidth = 80f
                for (o in outlines) c.drawPath(pathOf(o), p)
                p.style = Paint.Style.FILL
                p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                for (o in outlines) c.drawPath(pathOf(o), p)
            }
            ring.report("$name | the floor, within 40 px", "the bare page", ring.read(shown), IntArray(ring.at.size) { kind.page })
        }
        if ("seen" in against) {
            val c = Canvas(shown)
            c.fromUpright()
            for (o in outlines) c.drawPath(pathOf(o), Paint().apply { color = kind.solid })
            c.setBitmap(null)
            val png = java.io.ByteArrayOutputStream().also { shown.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            shown.recycle()
            refs["seen"] = open("seen.png", if (turned) Fixtures.withMeta(png, FixtureFormat.PNG, meta) else png, "image/png")
        } else shown.recycle()
        if ("never" in against) refs["never"] = open("never.jpg", jpeg(false), "image/jpeg")
        T04.gc()

        val half = areas(size, solids, CoverEffect.Gaussian(1))
        fun mask(k: Double): (Canvas, Paint) -> Unit = { c, p ->
            // Not an area's own edge: its anti-aliased px show the page itself through.
            for (a in half) c.drawPath(pathOf(CoverGeometry.sourceOutline(a.copy(halfWidth = a.halfWidth - 2 / k, halfHeight = a.halfHeight - 2 / k))), p)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            p.style = Paint.Style.FILL_AND_STROKE
            p.strokeWidth = ((4 + 1) / k).toFloat() // 2 px of the result, and the half of one its centre may be off
            for (o in outlines) c.drawPath(pathOf(o), p)
        }
        if (!turned) for (of in list("base", "2048").map { it.toInt() }) {
            // What every tile is made from, the reduced copy with the Solids painted in: nothing is averaged away yet.
            suspend fun reduced(ref: SourceRef.File): CoverBase {
                val p = T04.parts().imaging.loadPreview(ref, of)
                return CoverTiles.paintedBase(CoverTiles.baseOf(ref, p)!!, Solids.of(EditDoc.unedited(ref).copy(covers = solids))).also { p.release() }
            }
            fun argb(b: CoverBase) = b.pyramid.levels[0].px.let { px -> IntArray(px.size) { i -> Integer.rotateRight(Integer.reverseBytes(px[i]), 8) } }
            val b = reduced(page)
            val got = argb(b)
            val look = Look(IntSize(b.pyramid.levels[0].width, b.pyramid.levels[0].height), 1 / b.toSource.sx, 0, 0, outlines) { c, p -> c.drawPaint(p) }
            for ((which, ref) in refs) look.report("$name | the painted base, decoded at 1/${sample(of)}, 1 px to ${b.toSource.sx} | growth ${SolidPaint.GROW}", which, got, argb(reduced(ref)))
        }
        for (path in list("paths", "paint_region_export") - "none") {
            val k = if (path == "paint") 2040.0 / size.longSide else 1.0
            val first = half[0]
            val rect = if (path != "region") IntRect(0, 0, size.width, size.height)
            else IntRect(
                (first.centre.x - first.halfWidth).toInt(), (first.centre.y - first.halfHeight).toInt(),
                (first.centre.x + first.halfWidth).toInt(), (first.centre.y + first.halfHeight).toInt(),
            )
            val look = Look(IntSize((rect.width * k).toInt(), (rect.height * k).toInt()), k, rect.left, rect.top, outlines, mask(k))
            for (e in list("effects", "g100_p50_f1")) {
                suspend fun through(ref: SourceRef.File): IntArray {
                    val doc = EditDoc.unedited(ref).copy(covers = solids + areas(size, solids, effectOf(e)))
                    val parts = T04.parts() // a fresh one: no tile and no base from another row
                    return when (path) {
                        "paint" -> {
                            val b = Bitmap.createBitmap(look.size.width, look.size.height, Bitmap.Config.ARGB_8888)
                            val p = parts.imaging.loadPreview(ref, side)
                            val c = Canvas(b)
                            parts.imaging.paint(c, doc, p, ToolFrame.OUTPUT, Affine.scale(k))
                            c.setBitmap(null)
                            p.release()
                            look.read(b).also { b.recycle() }
                        }
                        "region" -> {
                            val r = parts.imaging.renderRegion(doc, ToolFrame.OUTPUT, RectD(rect.left.toDouble(), rect.top.toDouble(), rect.right.toDouble(), rect.bottom.toDouble()), 1.0)
                            look.read(r.bitmap).also { r.release() }
                        }
                        else -> {
                            val x = T04.encoded(parts.imaging.export(doc, if (arg("export", "png") == "png") ExportRequest.Quality(OutputFormat.PNG) else ExportRequest.Quality(OutputFormat.JPEG, 100)))
                            val b = SavedFiles.decode(x.file.file)
                            x.file.delete()
                            look.read(b).also { b.recycle() }
                        }
                    }.also { T04.gc() }
                }
                val t = SystemClock.elapsedRealtime()
                val got = through(page)
                for ((which, ref) in refs) look.report("$name | $e | $path | growth ${SolidPaint.GROW}", which, got, through(ref))
                TestReport.line("LEAK   (${SystemClock.elapsedRealtime() - t} ms)")
            }
        }
    }
}
