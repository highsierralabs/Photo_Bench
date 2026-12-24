package com.highsierralabs.photobench

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.blur.BlurTags
import com.highsierralabs.photobench.feature.blur.EffectKind
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.CoverPalette
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/**
 * Version 1.6 (DC-07, architecture.md §15.4), the blur tool through the installed app: BL-1 (in the row of tools and it
 * opens, on a picture and on a join); one pass from a tap to the saved file, with OUT-4's read-back; BL-8 (1 of 2: a
 * configuration change; the killed process is in checks/restore-v11.mjs). The tool's gestures and controls are T15's cases,
 * the painter's are T04's. Planted faults: plans/T10-integration.md, M17.
 */
@RunWith(AndroidJUnit4::class)
class BlurThroughTheAppTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun doc(): EditDoc = E2E.app().flowForTest!!.editor!!.history.present

    private fun insertCard(name: String, w: Int, h: Int): Uri {
        val card = TestPictures.card(w, h)
        val bytes = Fixtures.withMeta(Fixtures.encode(card, FixtureFormat.PNG), FixtureFormat.PNG)
        card.recycle()
        return E2E.insert("$name.png", bytes, "image/png")
    }

    private fun openEditor(uri: Uri) {
        E2E.start(E2E.share(listOf(uri)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
    }

    /** A point of the viewport by its fractions; the picture is centred in it. */
    private fun inViewport(fx: Double, fy: Double): Vec2 = E2E.bounds(EditorTags.VIEWPORT).let { Vec2(it.left + it.width() * fx, it.top + it.height() * fy) }

    /** The four tools in the order the design gives, then Blur opened: its kinds, effects and line of caution. */
    private fun assertBlurInTheRowAndOpens(on: String) {
        val lefts = listOf("geometry", "markup", "blur", "resize").map { E2E.bounds(EditorTags.tool(it)).centerX() }
        TestReport.line("T10 BL-1 on $on: the tools' centres at x $lefts")
        assertEquals("$on: Crop & turn, Markup, Blur, Resize from left to right", lefts.sorted(), lefts)
        E2E.tap(EditorTags.tool("blur"))
        E2E.find(BlurTags.CAUTION)
        for (k in CoverKind.entries) E2E.find(BlurTags.kind(k))
        for (e in EffectKind.entries) E2E.find(BlurTags.effect(e))
        assertEquals("$on: the open tool", "blur", E2E.app().flowForTest!!.editor!!.toolId)
    }

    /** Places [kind] with [effect] by a tap at [at] and lets go of it. */
    private fun place(kind: CoverKind, effect: EffectKind, at: Vec2, colour: Int? = null): Cover {
        val had = doc().covers.size
        E2E.tap(BlurTags.kind(kind))
        E2E.tap(BlurTags.effect(effect))
        if (colour != null) E2E.tap(BlurTags.COLOUR_PREFIX + colour)
        E2E.tapAt(at)
        E2E.settle(600)
        val covers = doc().covers
        assertEquals("a tap placed a $kind", had + 1, covers.size)
        assertEquals(kind, covers.last().kind)
        return covers.last()
    }

    /** The largest difference of any channel of any pixel. */
    private fun maxDiff(a: Bitmap, b: Bitmap): Int {
        assertEquals("the same size", a.width to a.height, b.width to b.height)
        val pa = IntArray(a.width)
        val pb = IntArray(a.width)
        var m = 0
        for (y in 0 until a.height) {
            a.getPixels(pa, 0, a.width, 0, y, a.width, 1)
            b.getPixels(pb, 0, a.width, 0, y, a.width, 1)
            for (x in pa.indices) if (pa[x] != pb[x]) m = max(m, diff(pa[x], pb[x]))
        }
        return m
    }

    private fun diff(p: Int, q: Int): Int =
        maxOf(abs(Color.red(p) - Color.red(q)), abs(Color.green(p) - Color.green(q)), abs(Color.blue(p) - Color.blue(q)), abs(Color.alpha(p) - Color.alpha(q)))

    /** Saved as PNG through the sheet; the file, clean, decoded. */
    private fun saveAndRead(): Bitmap {
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = true)))
        try {
            CleanCheck.assertClean(file, expectIcc = null)
            return SavedFiles.decode(file)
        } finally {
            file.delete()
            SaveFlow.close()
        }
    }

    @Test
    fun blurIsInTheRowOnAPictureAndOnAJoin() {
        openEditor(E2E.card("v16_one", TestPictures.RED))
        assertBlurInTheRowAndOpens("a picture")
        E2E.finishAll()

        E2E.start(E2E.share(listOf(E2E.card("v16_a", TestPictures.RED), E2E.card("v16_b", TestPictures.BLUE))))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        assertBlurInTheRowAndOpens("a join")
        place(CoverKind.CIRCLE, EffectKind.GAUSSIAN, inViewport(0.5, 0.5))
        assertTrue("the area is on the join", doc().source is SourceRef.Join)
    }

    @Test
    fun aSolidAreaIsInTheSavedFile() {
        openEditor(insertCard("v16_solid", 1200, 900))
        E2E.tap(EditorTags.tool("blur"))
        val c = place(CoverKind.SQUARE, EffectKind.SOLID, inViewport(0.5, 0.5), colour = 3)
        val colour = CoverPalette[3]
        assertEquals("the colour chosen", CoverEffect.Solid(colour), c.effect)
        assertTrue("a tap in the middle of the viewport placed it at ${c.centre}", (c.centre - Vec2(600.0, 450.0)).length < 12.0)

        val saved = saveAndRead()
        val source = TestPictures.card(1200, 900)
        assertEquals("the saved size", 1200 to 900, saved.width to saved.height)
        val box = CoverGeometry.bounds(c)
        var inside = 0
        var outside = 0
        var wrongInside = 0
        var changedOutside = 0
        for (y in 0 until saved.height) for (x in 0 until saved.width) {
            val px = x + 0.5
            val py = y + 0.5
            if (px > box.left + 2 && px < box.right - 2 && py > box.top + 2 && py < box.bottom - 2) {
                inside++
                if (saved.getPixel(x, y) != colour) wrongInside++
            } else if (px < box.left - 2 || px > box.right + 2 || py < box.top - 2 || py > box.bottom + 2) {
                outside++
                if (diff(saved.getPixel(x, y), source.getPixel(x, y)) > 1) changedOutside++
            }
        }
        TestReport.line("T10 blur save: $inside px inside, $wrongInside not the colour; $outside px outside, $changedOutside changed")
        source.recycle()
        saved.recycle()
        assertTrue("the area is not a speck ($inside px)", inside > 10_000)
        assertEquals("pixels inside the area that are not its colour", 0, wrongInside)
        assertEquals("pixels outside the area that changed", 0, changedOutside)
    }

    @Test
    fun recreateKeepsTwoAreas() {
        openEditor(insertCard("v16_recreate", 1200, 900))
        E2E.tap(EditorTags.tool("blur"))
        place(CoverKind.SQUARE, EffectKind.SOLID, inViewport(0.3, 0.5), colour = 0)
        E2E.tap(BlurTags.DONE)
        place(CoverKind.STAR, EffectKind.PIXELATE, inViewport(0.7, 0.5))
        E2E.tap(BlurTags.DONE)
        val file1 = saveAndRead()
        val was = E2E.app().flowForTest!!.editor!!
        val screen1 = E2E.capture(EditorTags.VIEWPORT)

        val activity = E2E.resumed()!!
        E2E.onMain { activity.recreate() }
        E2E.settle(2500)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        val now = E2E.app().flowForTest?.editor
        assertNotNull("the editor is still open", now)
        TestReport.line("T10 BL-8 recreate: ${was.history.present.covers.size} areas before, ${now!!.history.present.covers.size} after; tool ${now.toolId}")
        assertEquals("areas after recreate", 2, now.history.present.covers.size)
        assertEquals("the editor's history", SessionCodec.encodeEditHistory(was.history), SessionCodec.encodeEditHistory(now.history))
        assertEquals("the open tool", "blur", now.toolId)
        val screen2 = E2E.capture(EditorTags.VIEWPORT)
        val onScreen = PixelProbe.meanAbsDiff(screen1, screen2)
        val file2 = saveAndRead()
        val inFile = maxDiff(file1, file2)
        TestReport.line("T10 BL-8 recreate: the screen differs by ${"%.3f".format(onScreen)} on average, the saved file by at most $inFile of 255")
        assertTrue("the picture on the screen ($onScreen)", onScreen < 1.0)
        assertTrue("the file saved after recreate ($inFile)", inFile <= 2)
        listOf(file1, file2, screen1, screen2).forEach { it.recycle() }
    }
}
