package com.highsierralabs.photobench.feature.clean

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.meta.ByteSource
import com.highsierralabs.photobench.core.meta.Meta
import com.highsierralabs.photobench.core.meta.MetaResult
import com.highsierralabs.photobench.core.model.MetaReport
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.fixtures.ContainerWalker
import com.highsierralabs.photobench.core.model.fixtures.FabricatedMeta
import com.highsierralabs.photobench.testing.CleanCheck
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.ShareReceiverActivity
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** OUT-5's two gate cases on the phone AVD (T09 §6). */
@RunWith(AndroidJUnit4::class)
class CleanFlowTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val session: SessionId = TestServices.newSession(context)
    private lateinit var vm: CleanViewModel
    private val temp = ArrayList<File>()

    @Before
    fun setUp() {
        MediaStoreFixtures.deleteWithPrefix(context)
        // v1.3.2: the notes are dismissible and remembered; this case expects them shown.
        context.getSharedPreferences(PrefsNoticeStore.FILE, android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        MediaStoreFixtures.deleteWithPrefix(context)
        runBlocking { TestServices.parts(context).sessions.delete(session) }
        FixtureUris.clear(context)
        temp.forEach { it.delete() }
        runCatching { Intents.release() }
    }

    private fun start(inputs: List<Uri>) {
        val services = TestServices.services(context, session)
        compose.setContent {
            PhotoBenchTheme {
                vm = viewModel(factory = CleanViewModel.factory(services, inputs.map { CleanInput.FromUri(it) }))
                CleanScreen(vm, onDone = {})
            }
        }
        compose.waitUntil(30_000) { ::vm.isInitialized && !vm.state.value.reading }
        compose.waitForIdle()
    }

    private fun reportOf(bytes: ByteArray): MetaReport = (Meta.report(ByteSource.of(bytes)) as MetaResult.Ok).value

    private fun textOf(tag: String): String {
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(tag))
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
    }

    private fun cleanAndWait(expectCopies: Int) {
        compose.onNodeWithTag(CleanTags.CLEAN).assertIsEnabled().performClick()
        compose.waitUntil(5_000) { vm.state.value.running || vm.state.value.copies.isNotEmpty() }
        compose.waitUntil(60_000) { !vm.state.value.running }
        compose.waitForIdle()
        val failed = vm.state.value.items.mapNotNull { i -> (i.run as? RunState.Failed)?.let { "${i.name}: ${it.reason}" } }
        assertEquals("copies made (failed: $failed)", expectCopies, vm.state.value.copies.size)
    }

    private fun copyOf(c: CopyRecord): File = SavedFiles.copyToCache(context, Uri.parse(c.uri)).also { temp += it }

    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun sessionFile(ref: SourceRef.File) = File(TestServices.parts(context).sessions.root, ref.key)

    @Test
    fun cleansJpegPngWebpAndShares() {
        val set = CleanFixtures.mixed()
        val served = CleanFixtures.serve(context, set)
        val before = served.map { sha(context.contentResolver.openInputStream(it.uri)!!.use { s -> s.readBytes() }) }
        start(served.map { it.uri })

        // The report each card shows, against core/meta's report of the same bytes and the fixture's own list of kinds.
        val formats = listOf(PictureFormat.JPEG, PictureFormat.JPEG, PictureFormat.PNG, PictureFormat.WEBP)
        val metas = listOf(FabricatedMeta.ULTRA_HDR_LIKE, FabricatedMeta.ULTRA_HDR_LIKE.copy(orientation = 6), FabricatedMeta.FULL, FabricatedMeta.FULL)
        for (i in set.indices) {
            val report = reportOf(set[i].bytes)
            val expected = metas[i].expectedKindsFor(formats[i])
            assertTrue("card $i: report lacks ${expected - report.kinds}", report.kinds.containsAll(expected))
            val shown = textOf(CleanTags.report(i))
            // v1.1 fixes 1.9: the card's words are narrowed by the same listing the viewer shows (core/meta's MetaLister).
            val bytes = set[i].bytes
            val detail = MetaDetail.of(com.highsierralabs.photobench.core.meta.MetaLister.list({ bytes.inputStream() }, formats[i]))
            assertEquals("card $i", MetaWording.carries(report, detail), shown)
            for (k in expected) assertTrue("card $i lacks '${MetaWording.words(k, detail = detail)}'", shown.contains(MetaWording.words(k, detail = detail)))
        }
        // C-1: the kept orientation is on its own line, not in the "Carries" sentence.
        val sideways = textOf(CleanTags.report(1)).split("\n")
        assertEquals(MetaWording.KEPT_ORIENTATION, sideways.last())
        assertTrue(sideways.first(), sideways.first().startsWith("Carries: ") && !sideways.first().contains("orientation"))
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.HDR_NOTICE))
        compose.onNodeWithTag(CleanTags.HDR_NOTICE).assertIsDisplayed()
        // C-3: the copies keep these real names, and the notice area says so.
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.NAME_NOTICE))
        compose.onNodeWithTag(CleanTags.NAME_NOTICE).assertIsDisplayed()

        cleanAndWait(4)
        val copies = vm.state.value.copies
        assertEquals(4, copies.size)
        val names = listOf("pbtest_ultra_hdr_clean.jpg", "pbtest_ultra_hdr_sideways_clean.jpg", "pbtest_everything_clean.png", "pbtest_everything_clean.webp")
        assertEquals(names, copies.map { it.name })
        assertEquals(4, MediaStoreFixtures.rowsWithPrefix(context).size)

        for ((i, c) in copies.withIndex()) {
            val copy = copyOf(c)
            val input = set[i].bytes
            when (formats[i]) {
                PictureFormat.JPEG -> {
                    assertEquals("${c.name}: scan data", ContainerWalker.imageDataHash(input), ContainerWalker.imageDataHash(copy))
                    assertEquals("${c.name}: bytes after the primary EOI", 0L, ContainerWalker.walk(copy).trailingBytes)
                }
                else -> {
                    val inFile = File.createTempFile("pbtest_in", ".bin", context.cacheDir).also { it.writeBytes(input); temp += it }
                    val a = SavedFiles.decode(inFile)
                    val b = SavedFiles.decode(copy)
                    assertEquals("${c.name}: pixels", 0.0, PixelProbe.meanAbsDiff(a, b), 0.0)
                    a.recycle(); b.recycle()
                }
            }
            // The colour profile is kept when the input had one (the WebP fixture carries none).
            val inputIcc = File.createTempFile("pbtest_icc", ".bin", context.cacheDir).also { it.writeBytes(input); temp += it }.let { ContainerWalker.hasIcc(it) }
            CleanCheck.assertClean(copy, expectIcc = inputIcc, allowOrientation = i == 1)
            TestReport.line("${c.name}: ${input.size} -> ${copy.length()} bytes, clean, colour profile ${if (inputIcc) "kept" else "none in the input"}")
        }
        // The sideways copy keeps its orientation field (D-19), and says so.
        assertEquals(6, copies[1].orientationKept)
        // C-4: one short line per copy, the report hidden; Details shows the report and the full result again.
        assertTrue(textOf(CleanTags.state(1)), textOf(CleanTags.state(1)).endsWith(MetaWording.ALL_LISTED_BUT_ORIENTATION))
        compose.onNodeWithTag(CleanTags.report(1)).assertDoesNotExist()
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.details(1)))
        compose.onNodeWithTag(CleanTags.details(1)).performClick()
        compose.waitForIdle()
        assertTrue(textOf(CleanTags.state(1)).contains(MetaWording.ALL_BUT_ORIENTATION))
        assertTrue(textOf(CleanTags.report(1)).endsWith(MetaWording.KEPT_ORIENTATION))

        // Originals and session copies untouched.
        val after = served.map { sha(context.contentResolver.openInputStream(it.uri)!!.use { s -> s.readBytes() }) }
        assertEquals(before, after)
        for ((i, ref) in vm.refs.value.withIndex()) assertEquals("session copy $i", before[i], sha(sessionFile(ref).readBytes()))

        // Share: the chooser around ACTION_SEND_MULTIPLE with the four URIs and the read grant.
        Intents.init()
        Intents.intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
        compose.onNodeWithTag(CleanTags.SHARE).performClick()
        compose.waitForIdle()
        val chooser = Intents.getIntents().last { it.action == Intent.ACTION_CHOOSER }
        Intents.release()
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull(send)
        send!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        @Suppress("DEPRECATION")
        val streams = send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        assertEquals(copies.map { Uri.parse(it.uri) }, streams)
        assertEquals(4, send.clipData?.itemCount)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("image/*", send.type)

        ShareReceiverActivity.reset()
        context.startActivity(Intent(send).setClassName(context, ShareReceiverActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val deadline = System.currentTimeMillis() + 10_000
        while (ShareReceiverActivity.received.value == null && System.currentTimeMillis() < deadline) Thread.sleep(50)
        val got = ShareReceiverActivity.received.value
        assertNotNull("the receiver got nothing", got)
        assertEquals(copies.map { SavedFiles.sha256(copyOf(it)) }, got!!.sha256s)
    }

    @Test
    fun heicUnreadableUnsupportedAndEmpty() {
        val heic = CleanFixtures.heic()
        if (heic == null) TestReport.line("QUALIFY skipped: HEIC part (${com.highsierralabs.photobench.testing.Fixtures.heicUnavailableReason})")
        val set = listOfNotNull(heic, CleanFixtures.truncated(), CleanFixtures.gif(), CleanFixtures.plain())
        val served = CleanFixtures.serve(context, set)
        start(served.map { it.uri })
        val o = if (heic != null) 1 else 0

        if (heic != null) {
            val lines = textOf(CleanTags.report(0))
            assertTrue(lines, lines.contains(MetaWording.HEIC_OFFER))
            assertTrue(lines, lines.contains(MetaWording.HEIC_NONE_LISTED) || lines.contains(MetaWording.HEIC_MORE))
            TestReport.line("QUALIFY HEIC fixture carries no EXIF (MediaMuxer writes none): the HEIC report's kinds are not exercised on the device")
            // Off until ticked. v1.3.3: the plain JPEG, which carries nothing, starts unticked too, so Clean counts none yet.
            assertEquals(emptyList<Int>(), vm.state.value.toClean)
            compose.onNodeWithTag(CleanTags.jpegCopy(0)).performClick()
            compose.waitForIdle()
        }
        assertEquals(MetaWording.UNREADABLE, textOf(CleanTags.report(o)))
        assertEquals(MetaWording.UNSUPPORTED, textOf(CleanTags.report(o + 1)))
        assertEquals(MetaWording.NOTHING, textOf(CleanTags.report(o + 2)))
        // v1.3.3: a picture with nothing to remove starts unticked among several; the user ticks it to have its copy.
        compose.onNodeWithTag(CleanTags.LIST).performScrollToNode(hasTestTag(CleanTags.include(o + 2)))
        compose.onNodeWithTag(CleanTags.include(o + 2)).assertIsOff().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CleanTags.include(o + 2)).assertIsOn()
        // The truncated JPEG carries gain-map data but is skipped: no Ultra HDR notice.
        compose.onNodeWithTag(CleanTags.HDR_NOTICE).assertDoesNotExist()

        cleanAndWait(1 + o)
        val copies = vm.state.value.copies
        assertEquals(1 + o, copies.size)
        // The two bad files produced no row.
        assertEquals(1 + o, MediaStoreFixtures.rowsWithPrefix(context).size)

        val plain = copies.last()
        assertEquals("pbtest_plain_clean.jpg", plain.name)
        val plainCopy = copyOf(plain)
        assertEquals(ContainerWalker.imageDataHash(set.last().bytes), ContainerWalker.imageDataHash(plainCopy))
        CleanCheck.assertClean(plainCopy, expectIcc = true)

        if (heic != null) {
            val h = copies.first()
            assertEquals("pbtest_IMG_0001_clean.jpg", h.name)
            assertEquals("image/jpeg", h.mimeType)
            val copy = copyOf(h)
            val head = copy.inputStream().use { s -> ByteArray(3).also { s.read(it) } }
            assertArrayEquals("${h.name} is not a JPEG inside", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()), head)
            val src = File.createTempFile("pbtest_heic", ".heic", context.cacheDir).also { it.writeBytes(heic.bytes); temp += it }
            val a = SavedFiles.decode(src)
            val b = SavedFiles.decode(copy)
            assertEquals(a.width, b.width)
            assertEquals(a.height, b.height)
            // Upright: the card's red corner is top left in both.
            val red = com.highsierralabs.photobench.testing.TestPictures.RED
            assertTrue("top-left corner not red", PixelProbe.matches(PixelProbe.colourAt(b, 6, 6), red, 60))
            assertTrue("pixels differ", PixelProbe.meanAbsDiff(a, b) < 12.0)
            a.recycle(); b.recycle()
            CleanCheck.assertClean(copy, expectIcc = null)
            TestReport.line("${h.name}: ${heic.bytes.size} -> ${copy.length()} bytes, JPEG copy, clean")
        }
    }
}
