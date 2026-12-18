package com.highsierralabs.photobench

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.feature.clean.CleanTags
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.feature.markup.MarkKind
import com.highsierralabs.photobench.feature.markup.MarkupTags
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.PhonePhotos
import com.highsierralabs.photobench.testing.PhoneSuite
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.MarkPalette
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.anyOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

private fun imaging() = (E2E.ctx.applicationContext as PhotoBenchApp).parts.imaging

private fun editorDoc(): EditDoc = E2E.app().flowForTest!!.editor!!.history.present

private fun pictureIn(v: android.graphics.Rect, fx: Double, fy: Double) = Vec2(v.left + v.width() * fx, v.top + v.height() * fy)

/** The bounding box of the pixels of b that are not the viewport's backdrop. */
private fun pictureBox(b: Bitmap): android.graphics.Rect {
    var l = b.width; var t = b.height; var r = -1; var bt = -1
    for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) {
        val p = b.getPixel(x, y)
        if (!PixelProbe.matches(p, E2E.BACKDROP_LIGHT, 3) && !PixelProbe.matches(p, E2E.BACKDROP_DARK, 3)) {
            if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
        }
    }
    return android.graphics.Rect(l, t, r + 1, bt + 1)
}

/**
 * IN-1 and IN-2 (1 of 1 each): the picker contract launched from the home, its result stubbed with Espresso-Intents (the
 * system picker's own screen cannot be automated). Planted faults: the handler opens the session's first picture instead of
 * the returned one (IN-1); the URIs sorted by name before opening (IN-2).
 */
@RunWith(AndroidJUnit4::class)
class PickerTest {
    private var before: Set<Long> = emptySet()
    private val pickers = anyOf(
        hasAction(MediaStore.ACTION_PICK_IMAGES), hasAction("androidx.activity.result.contract.action.PICK_IMAGES"),
        hasAction("com.google.android.gms.provider.action.PICK_IMAGES"), hasAction(Intent.ACTION_OPEN_DOCUMENT), hasAction(Intent.ACTION_GET_CONTENT),
    )

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
        Intents.init()
    }

    @After fun tearDown() {
        Intents.release()
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    private fun pickOne(colour: Int, name: String): Int {
        val uri = E2E.card(name, colour)
        Intents.intending(pickers).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        E2E.tap(AppTags.OPEN_ONE)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        val b = E2E.capture(EditorTags.VIEWPORT)
        val c = b.getPixel(b.width / 2, b.height / 2)
        TestReport.line("T10 picker one ($name): viewport centre ${Integer.toHexString(c)}")
        E2E.finishAll()
        return c
    }

    @Smoke
    @Test
    fun pickOneOpensEditorWithThatPicture() {
        val red = pickOne(TestPictures.RED, "pick_red")
        assertTrue("the editor shows the picked red card", PixelProbe.matches(red, TestPictures.RED, 40))
        val green = pickOne(TestPictures.GREEN, "pick_green")
        assertTrue("a second pick shows the green card", PixelProbe.matches(green, TestPictures.GREEN, 40))
    }

    @Test
    fun pickSeveralOpensJoinInOrder() {
        // Named a, b, c but picked blue (c), red (a), green (b).
        val a = E2E.card("pick_a", TestPictures.RED)
        val b = E2E.card("pick_b", TestPictures.GREEN)
        val c = E2E.card("pick_c", TestPictures.BLUE)
        val clip = ClipData.newRawUri(null, c).apply { addItem(ClipData.Item(a)); addItem(ClipData.Item(b)) }
        val data = Intent().apply { clipData = clip; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        Intents.intending(pickers).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, data))
        E2E.start(E2E.home())
        E2E.waitForRoute(Route.HOME)
        E2E.tap(AppTags.OPEN_SEVERAL)
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.tap(JoinT.layout(1, 3))
        E2E.settle(800)
        val order = E2E.colourOrder(E2E.capture(JoinT.VIEWPORT), listOf(TestPictures.RED, TestPictures.GREEN, TestPictures.BLUE))
        TestReport.line("T10 picker several: order ${order.map { Integer.toHexString(it) }}")
        assertEquals(listOf(TestPictures.BLUE, TestPictures.RED, TestPictures.GREEN), order)
    }
}

/**
 * JN-5 (1 of 1): three cards shared, the default row, Next; in the editor the 1:1 preset and a black line drawn by a drag;
 * saved as PNG through the sheet. The file: square, the size imaging plans for the document, the middle card's colour at the
 * centre, the line's colour where the document puts it, clean. Planted fault: onNext hands the editor the first cell's
 * SourceRef.File instead of SourceRef.Join(doc, layout(doc)).
 */
@RunWith(AndroidJUnit4::class)
class JoinToEditorTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Smoke
    @Test
    fun cropAndMarkOnAJoinExportAsExpected() {
        val r = E2E.card("j2e_r", TestPictures.RED)
        val g = E2E.card("j2e_g", TestPictures.GREEN)
        val b = E2E.card("j2e_b", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(r, g, b)))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("geometry"))
        E2E.tap("pb.geometry.preset.1x1")
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.LINE))
        E2E.tap(MarkupTags.COLOUR_PREFIX + 1)
        E2E.settle(600)
        val shot = E2E.capture(EditorTags.VIEWPORT)
        val box = pictureBox(shot)
        val v = E2E.bounds(EditorTags.VIEWPORT)
        val p0 = Vec2(v.left + box.left + box.width() * 0.2, v.top + box.top + box.height() * 0.25)
        val p1 = Vec2(v.left + box.left + box.width() * 0.8, v.top + box.top + box.height() * 0.25)
        InputInjector.drag(listOf(p0, p1), 500, 60)
        E2E.settle(800)
        val doc = editorDoc()
        assertTrue("the editor's source is the join", doc.source is SourceRef.Join)
        val line = doc.marks.single() as Mark.Line
        val id = SaveFlow.save(png = true)
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(id))
        val size = SavedFiles.sizeOf(file)
        val planned = imaging().plan(doc).size
        TestReport.line("T10 join to editor: saved ${size.width}x${size.height}, planned ${planned.width}x${planned.height}")
        assertEquals("square", size.width, size.height)
        assertEquals("the size the document plans", planned, size)
        val bmp = SavedFiles.decode(file)
        assertTrue("the middle card's colour at the centre", PixelProbe.matches(bmp.getPixel(bmp.width / 2, bmp.height / 2), TestPictures.GREEN, 40))
        val toOut = line.affine then doc.sourceToOutput()
        for (t in listOf(0.25, 0.5, 0.75)) {
            val p = toOut.mapPoint(line.start + (line.end - line.start) * t)
            val n = PixelProbe.countOf(bmp, MarkPalette[1], 60, com.highsierralabs.photobench.core.model.IntRect(p.x.toInt() - 6, p.y.toInt() - 6, p.x.toInt() + 6, p.y.toInt() + 6))
            assertTrue("the line's colour at $p ($n px)", n > 10)
        }
        CleanCheck.assertClean(file, expectIcc = null)
        file.delete()
    }
}

/**
 * OUT-4 (2 of 3, with T04's phone case and the @PhoneSuite case below): a JPEG carrying every kind of metadata, content
 * credentials, gain-map metadata, an EXIF thumbnail and a trailing image, shared in and saved unedited as JPEG from the
 * editor: clean, with an ICC profile; shared to "Remove metadata" and cleaned: the copy is clean, its scan equals the
 * source's, the source's bytes are unchanged. Planted fault: the app builds imaging with a pass-through stripper.
 */
@RunWith(AndroidJUnit4::class)
class SavedFilesCarryNothingTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Smoke
    @Test
    fun editorSaveAndCleanCopyCarryNothing() {
        val bytes = Fixtures.ultraHdrLikeJpeg()
        val src = E2E.insert("uhdr.jpg", bytes, "image/jpeg")
        val srcHash = SavedFiles.sha256(SavedFiles.copyToCache(E2E.ctx, src))
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        val saved = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = false)))
        CleanCheck.assertClean(saved, expectIcc = true)
        TestReport.line("T10 OUT-4 editor save: ${saved.length()} bytes, clean")
        E2E.finishAll()

        val before2 = E2E.savedRows()
        E2E.start(E2E.share(listOf(src), alias = true))
        E2E.waitForRoute(Route.CLEAN)
        E2E.tap(CleanTags.CLEAN)
        val id = E2E.newRowAny(before2, 60_000)
        val copy = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(id))
        CleanCheck.assertClean(copy, expectIcc = null)
        assertEquals("the clean copy's scan is the source's", ContainerWalker.imageDataHash(bytes), ContainerWalker.imageDataHash(copy.readBytes()))
        assertEquals("the source is unchanged", srcHash, SavedFiles.sha256(SavedFiles.copyToCache(E2E.ctx, src)))
        TestReport.line("T10 OUT-4 clean copy: ${copy.length()} bytes, clean, scan identical")
        saved.delete(); copy.delete()
    }

    @PhoneSuite
    @Test
    fun realPhotosThroughTheAppCarryNothing() {
        assumeTrue("no photoDir: the real photos are the phone suite's", PhonePhotos.available)
        val imaging = imaging()
        val sessions = (E2E.ctx.applicationContext as PhotoBenchApp).parts.sessions
        for (name in PhonePhotos.names()) {
            PhonePhotos.copy(E2E.ctx, name).use { photo ->
                runBlocking {
                    val session = sessions.create()
                    try {
                        // The copy PhonePhotos made in the app's own cache (a shell cat, the photo folder is the shell's only);
                        // opened as a file URI: FixtureUris' authority is the test APK's, not the app's (T00 note 10).
                        val r0 = imaging.open(android.net.Uri.fromFile(photo.file), session)
                        if (r0 !is com.highsierralabs.photobench.contracts.OpenResult.Opened) {
                            TestReport.line("OUT4 ${PhonePhotos.describe(name)} FAIL open gave ${r0.javaClass.simpleName}")
                            throw AssertionError("${PhonePhotos.describe(name)} did not open: ${r0.javaClass.simpleName}")
                        }
                        val opened = r0
                        val plain = EditDoc.unedited(opened.ref)
                        val turned = plain.copy(geometry = plain.geometry.copy(quarterTurns = 1, crop = com.highsierralabs.photobench.core.model.RectD(0.0, 0.0, opened.ref.size.height * 0.8, opened.ref.size.width * 0.8), cropAuto = false))
                        for ((label, doc) in listOf("unedited" to plain, "turned and cropped" to turned)) {
                            val r = imaging.export(doc, com.highsierralabs.photobench.contracts.ExportRequest.Quality(com.highsierralabs.photobench.contracts.OutputFormat.JPEG))
                            val f = (r as com.highsierralabs.photobench.contracts.ExportResult.Encoded).file
                            try {
                                CleanCheck.assertClean(f.file, expectIcc = true)
                                val o = android.graphics.BitmapFactory.decodeFile(f.file.path)
                                assertTrue("decoded without a gain map", android.os.Build.VERSION.SDK_INT < 34 || !o.hasGainmap())
                                o.recycle()
                                TestReport.line("OUT4 ${PhonePhotos.describe(name)} $label: clean")
                            } finally {
                                f.delete()
                            }
                        }
                    } finally {
                        sessions.delete(session)
                    }
                }
            }
        }
    }
}

/**
 * ED-7 (3 of 3, with T05's and T06's): a 4000 x 3000 neutral picture shared in; through the UI a straighten of +1.0 degree
 * by ten nudges, the 4:3 preset, then a line, an arrow, a freehand stroke and a boxed text in four colours; the tool closed;
 * the viewport's picture and the saved PNG, reduced to the same size, differ by under 12 of 255 per channel and each mark
 * colour's centroid agrees within 1% of the width. Planted fault: imaging built with a painter that draws no marks.
 */
@RunWith(AndroidJUnit4::class)
class WysiwygTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Test
    fun screenAgreesWithTheSavedFile() {
        val src = E2E.insert("wysiwyg.jpg", Fixtures.encode(TestPictures.neutral(4000, 3000), FixtureFormat.JPEG, 95), "image/jpeg")
        E2E.start(E2E.share(listOf(src)))
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("geometry"))
        repeat(10) { E2E.tap("pb.geometry.nudgePlus") }
        E2E.tap("pb.geometry.preset.4x3")
        E2E.tap(EditorTags.tool("markup"))
        val v = E2E.bounds(EditorTags.VIEWPORT)
        val colours = mapOf(MarkKind.LINE to 6, MarkKind.ARROW to 5, MarkKind.FREEHAND to 7, MarkKind.TEXT to 2)
        fun kind(k: MarkKind) {
            E2E.tap(MarkupTags.kind(k))
            E2E.tap(MarkupTags.COLOUR_PREFIX + colours.getValue(k))
        }
        val box0 = pictureBox(E2E.capture(EditorTags.VIEWPORT))
        val pv = android.graphics.Rect(v.left + box0.left, v.top + box0.top, v.left + box0.right, v.top + box0.bottom)
        kind(MarkKind.LINE)
        InputInjector.drag(listOf(pictureIn(pv, 0.1, 0.2), pictureIn(pv, 0.4, 0.3)), 400, 60); E2E.settle(600)
        kind(MarkKind.ARROW)
        InputInjector.drag(listOf(pictureIn(pv, 0.6, 0.2), pictureIn(pv, 0.9, 0.35)), 400, 60); E2E.settle(600)
        kind(MarkKind.FREEHAND)
        InputInjector.drag((0..6).map { i -> pictureIn(pv, 0.1 + i * 0.05, if (i % 2 == 0) 0.65 else 0.8) }, 1200, 60); E2E.settle(600)
        kind(MarkKind.TEXT)
        E2E.tap(MarkupTags.backing(com.highsierralabs.photobench.core.model.Backing.BOX))
        E2E.tapAt(pictureIn(pv, 0.7, 0.7))
        E2E.find(MarkupTags.TEXT).text = "Hi"
        E2E.settle(400)
        E2E.tap(MarkupTags.DONE)
        assertEquals("four marks", 4, editorDoc().marks.size)
        E2E.device.pressBack() // closes the tool, the editor stays
        E2E.settle(1200)
        E2E.assertTop(Route.EDITOR)

        val shot = E2E.capture(EditorTags.VIEWPORT)
        val box = pictureBox(shot)
        val screen = Bitmap.createBitmap(shot, box.left, box.top, box.width(), box.height())
        val file = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = true)))
        val saved = SavedFiles.decode(file, maxLongSide = maxOf(box.width(), box.height()) * 2)
        val w = 240
        val h = (w * screen.height.toDouble() / screen.width).toInt()
        val a = PixelProbe.reduceTo(screen, w, h)
        val b = PixelProbe.reduceTo(saved, w, h)
        val mad = PixelProbe.meanAbsDiff(a, b)
        TestReport.line("T10 ED-7: screen ${screen.width}x${screen.height}, saved reduced from ${saved.width}x${saved.height}, mean abs diff $mad")
        assertTrue("screen and file differ by $mad of 255", mad < 12.0)
        // Centroids at the screen's own size, where a stroke is several pixels wide.
        val full = PixelProbe.reduceTo(saved, screen.width, screen.height)
        for ((k, i) in colours) {
            val sc = PixelProbe.centroidOf(screen, MarkPalette[i], 30)
            val fc = PixelProbe.centroidOf(full, MarkPalette[i], 30)
            TestReport.line("T10 ED-7 $k: ${PixelProbe.countOf(screen, MarkPalette[i], 30)} px on the screen, ${PixelProbe.countOf(full, MarkPalette[i], 30)} in the file")
            assertNotNull("$k on the screen", sc); assertNotNull("$k in the file", fc)
            val d = maxOf(abs(sc!!.x - fc!!.x), abs(sc.y - fc.y)) / screen.width
            TestReport.line("T10 ED-7 $k: centroid screen $sc file $fc, ${"%.4f".format(d)} of the width")
            assertTrue("$k centroids differ by $d of the width", d <= 0.01)
        }
        file.delete()
    }
}

/**
 * PF-1 (3 of 3, with T04's gate and phone cases): an 8160 x 6120 JPEG through the app: opened, turned, the 4:3 preset and an
 * arrow, saved as JPEG at the default quality (the size imaging plans) and again under a 2 MB target; nine copies joined
 * 3 x 3 and saved (the join's capped canvas); the picture cleaned. No out-of-memory error; the app's native heap peak
 * reported. Planted fault: the app hands the editor the natural (uncapped) layout of the join.
 */
@RunWith(AndroidJUnit4::class)
class LargePassTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Test
    fun fiftyMegapixelThroughTheApp() {
        val large: File = Fixtures.large8160x6120Jpeg()
        val bytes = large.readBytes()
        val heap = NativeHeapProbe.start()
        try {
            val one = E2E.insert("large.jpg", bytes, "image/jpeg")
            E2E.start(E2E.share(listOf(one)))
            E2E.waitForRoute(Route.EDITOR, 60_000)
            E2E.waitForPicture(EditorTags.VIEWPORT, 60_000)
            E2E.tap(EditorTags.tool("geometry"))
            E2E.tap("pb.geometry.rotateRight")
            E2E.tap("pb.geometry.preset.4x3")
            E2E.tap(EditorTags.tool("markup"))
            E2E.tap(MarkupTags.kind(MarkKind.ARROW))
            val v = E2E.bounds(EditorTags.VIEWPORT)
            InputInjector.drag(listOf(pictureIn(v, 0.4, 0.4), pictureIn(v, 0.6, 0.55)), 400, 60)
            E2E.settle(800)
            val doc = editorDoc()
            val f1 = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = false)))
            assertEquals("the size imaging plans", imaging().plan(doc).size, SavedFiles.sizeOf(f1))
            TestReport.line("PF1 app: editor save ${SavedFiles.sizeOf(f1)} ${f1.length()} bytes")
            f1.delete()
            SaveFlow.close()
            val f2 = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = false, targetBytes = 2_000_000)))
            TestReport.line("PF1 app: target save ${f2.length()} bytes")
            assertTrue("at most 2,000,000 bytes", f2.length() <= 2_000_000)
            f2.delete()
            E2E.finishAll()

            val nine = (1..9).map { E2E.insert("large_$it.jpg", bytes, "image/jpeg") }
            E2E.start(E2E.share(nine))
            E2E.waitForRoute(Route.JOIN, 120_000)
            E2E.waitForPicture(JoinT.VIEWPORT, 60_000)
            E2E.tap(JoinT.NEXT)
            E2E.waitForRoute(Route.EDITOR, 60_000)
            val jdoc = editorDoc()
            // The layout the app put inside the editor's source (JN-5): core/join's capped one.
            val canvas = (jdoc.source as SourceRef.Join).layout.canvas
            assertEquals("the app hands the editor the capped layout", layout((jdoc.source as SourceRef.Join).doc).canvas, canvas)
            val f3 = SavedFiles.copyToCache(E2E.ctx, E2E.rowUri(SaveFlow.save(png = false)))
            TestReport.line("PF1 app: 3x3 join saved ${SavedFiles.sizeOf(f3)}, canvas $canvas")
            assertEquals("the join's capped canvas", canvas, SavedFiles.sizeOf(f3))
            assertTrue(canvas.pixels <= com.highsierralabs.photobench.core.model.Limits.PIXEL_CAP)
            f3.delete()
            E2E.finishAll()

            val b4 = E2E.savedRows()
            E2E.start(E2E.share(listOf(one), alias = true))
            E2E.waitForRoute(Route.CLEAN, 60_000)
            E2E.tap(CleanTags.CLEAN)
            E2E.newRowAny(b4, 120_000)
        } finally {
            heap.stop()
        }
        val peakMb = (heap.peak - heap.baseline) / 1_000_000.0
        TestReport.metric("pf1_app_native_peak_above_baseline", peakMb, "MB")
        assertTrue("native heap peak $peakMb MB above the baseline", peakMb < 900)
    }
}
