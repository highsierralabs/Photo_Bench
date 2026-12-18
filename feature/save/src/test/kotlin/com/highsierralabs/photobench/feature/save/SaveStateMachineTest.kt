package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.ExportPhase
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class SaveStateMachineTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Rig(val c: SaveController, val imaging: GatedImaging, val saver: RecordingSaver, val store: MemorySaveSettingsStore, val events: MutableList<SavedPicture>)

    private fun TestScope.rig(store: MemorySaveSettingsStore = MemorySaveSettingsStore()): Rig {
        val imaging = GatedImaging(tmp.root)
        val saver = RecordingSaver()
        val c = SaveController(backgroundScope, imaging, saver, store, now = { LocalDateTime.of(2026, 12, 17, 19, 45, 0) })
        val events = ArrayList<SavedPicture>()
        backgroundScope.launch { c.savedEvents.collect { events += it } }
        c.setDocument(Docs.file())
        runCurrent()
        return Rig(c, imaging, saver, store, events)
    }

    private val Rig.phase: SavePhase get() = c.state.value.phase

    /** Target mode on, past the debounce: one JpegTarget call waiting on its gate. */
    private fun TestScope.estimating(r: Rig) {
        r.c.setTargetOn(true)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1)
        runCurrent()
        assertTrue("expected an estimate, got ${r.phase}", r.phase is SavePhase.Estimating)
    }

    @Test
    fun qualityModeSavesOnce() = runTest {
        val r = rig()
        assertEquals(SavePhase.Editing(), r.phase)
        assertEquals(OutputFormat.JPEG, r.c.state.value.inputs.format)
        assertEquals(92, r.c.state.value.inputs.quality)
        r.c.save()
        runCurrent()
        assertTrue(r.phase is SavePhase.Saving)
        assertEquals(1, r.imaging.calls.size)
        assertEquals(ExportRequest.Quality(OutputFormat.JPEG, 92), r.imaging.last.request)
        r.imaging.last.onProgress(ExportProgress(ExportPhase.ENCODING, 0.5f))
        assertEquals(SaveStep.ENCODING, (r.phase as SavePhase.Saving).step)
        val enc = r.imaging.encoded(1234, quality = 92)
        r.imaging.last.gate.complete(ExportResult.Encoded(enc))
        runCurrent()
        assertEquals(1, r.saver.saves.size)
        assertEquals("PXL_20261201_123456789_edited.jpg", r.saver.saves[0].displayName)
        assertEquals(1234L, r.saver.saves[0].bytes)
        val saved = r.phase as SavePhase.Saved
        assertEquals(1234L, saved.picture.bytes)
        assertEquals(listOf(saved.picture), r.events)
        assertEquals(1, r.imaging.calls.size)
        assertFalse("the encode is deleted once saved", enc.file.exists())
        assertEquals(1, r.store.writes)
        assertEquals(SaveSettings(OutputFormat.JPEG, 92, false, TargetInput.DEFAULT_BYTES), r.store.value)
        // A second Save does nothing in Saved.
        r.c.save()
        runCurrent()
        assertEquals(1, r.saver.saves.size)
    }

    @Test
    fun targetModeEstimatesAfterDebounce() = runTest {
        val r = rig()
        r.c.setTargetOn(true)
        advanceTimeBy(SaveController.DEBOUNCE_MS - 1)
        runCurrent()
        assertTrue("no encode before the debounce", r.imaging.calls.isEmpty())
        assertEquals(SavePhase.Editing(), r.phase)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, r.imaging.calls.size)
        assertEquals(ExportRequest.JpegTarget(2_000_000), r.imaging.last.request)
        r.imaging.last.onProgress(ExportProgress(ExportPhase.SEARCHING, 3f / 7, 3, 7, 70, 2_400_000))
        val e = r.phase as SavePhase.Estimating
        assertEquals(EstimateKind.QUALITY, e.kind)
        assertEquals(3, e.step)
        assertEquals(70, e.lastQuality)
        // The second search (the scale) counts from 1 again: it is shown as the downscale.
        r.imaging.last.onProgress(ExportProgress(ExportPhase.SEARCHING, 1f / 6, 1, 6, 80, 2_200_000))
        assertEquals(EstimateKind.DOWNSCALE, (r.phase as SavePhase.Estimating).kind)
        // Quick changes inside the debounce make one estimate only.
        r.c.choosePreset(1_000_000)
        advanceTimeBy(100); runCurrent()
        r.c.choosePreset(5_000_000)
        advanceTimeBy(100); runCurrent()
        r.c.choosePreset(500_000)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        assertEquals(2, r.imaging.calls.size)
        assertEquals(ExportRequest.JpegTarget(500_000), r.imaging.last.request)
    }

    @Test
    fun changeDuringEstimateCancelsAndRestarts() = runTest {
        val r = rig()
        estimating(r)
        val first = r.imaging.last
        r.c.choosePreset(1_000_000)
        runCurrent()
        assertTrue("the running estimate is cancelled", first.cancelled)
        // Late progress of the cancelled run changes nothing.
        first.onProgress(ExportProgress(ExportPhase.SEARCHING, 0.5f, 4, 7, 60, 1_100_000))
        assertEquals(SavePhase.Editing(), r.phase)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        assertEquals(ExportRequest.JpegTarget(1_000_000), r.imaging.last.request)
        // A typed target restarts too; an invalid one runs nothing.
        val second = r.imaging.last
        r.c.chooseOther()
        runCurrent()
        assertFalse("Other with the same value is no change", second.cancelled)
        r.c.setOtherText("abc")
        assertEquals("letters are not let through", "1", r.c.state.value.inputs.otherText)
        r.c.setOtherText("1,5")
        assertEquals("a comma is the decimal point", "1.5", r.c.state.value.inputs.otherText)
        r.c.setOtherText("5")
        r.c.setOtherUnit(SizeUnit.KB)
        runCurrent()
        assertTrue(second.cancelled)
        assertTrue(r.c.state.value.inputs.otherInvalid)
        advanceTimeBy(5_000); runCurrent()
        assertEquals("5 KB is refused: no estimate", 2, r.imaging.calls.size)
        r.c.setOtherText("50")
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        assertEquals(ExportRequest.JpegTarget(50_000), r.imaging.last.request)
        // A new document restarts as well.
        val third = r.imaging.last
        r.c.setDocument(Docs.file(size = IntSize(800, 600)))
        runCurrent()
        assertTrue(third.cancelled)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        assertEquals(4, r.imaging.calls.size)
        assertEquals(IntSize(800, 600), r.imaging.last.doc.sourceSize)
    }

    @Test
    fun stopLeavesTargetModeOnWithFindSize() = runTest {
        val r = rig()
        estimating(r)
        val call = r.imaging.last
        assertTrue(r.c.back())
        runCurrent()
        assertTrue(call.cancelled)
        assertEquals(SavePhase.Editing(stopped = true), r.phase)
        assertTrue(r.c.state.value.inputs.targetOn)
        assertFalse("back with nothing running closes", r.c.back())
        advanceTimeBy(5_000); runCurrent()
        assertEquals("nothing restarts by itself", 1, r.imaging.calls.size)
        r.c.findSize()
        runCurrent()
        assertEquals(2, r.imaging.calls.size)
        assertTrue(r.phase is SavePhase.Estimating)
        r.c.stop()
        assertEquals(SavePhase.Editing(stopped = true), r.phase)
    }

    @Test
    fun fitsSavesTheHeldEncodeWithoutEncodingAgain() = runTest {
        val r = rig()
        estimating(r)
        val enc = r.imaging.encoded(1_941, quality = 87)
        r.imaging.last.gate.complete(ExportResult.Encoded(enc))
        runCurrent()
        val fits = r.phase as SavePhase.Fits
        assertSame(enc, fits.encoded)
        assertEquals(1_941L, fits.bytes)
        r.c.save()
        runCurrent()
        assertEquals("no second encode", 1, r.imaging.calls.size)
        assertEquals(1, r.saver.saves.size)
        assertEquals(enc.file, r.saver.saves[0].file)
        assertEquals(1_941L, r.saver.saves[0].bytes)
        assertEquals(87, r.saver.saves[0].quality)
        assertEquals(1_941L, (r.phase as SavePhase.Saved).picture.bytes)
        assertFalse(enc.file.exists())
        assertEquals(SaveSettings(OutputFormat.JPEG, 92, true, 2_000_000), r.store.value)
    }

    @Test
    fun unreachableSavesTheOffersEncode() = runTest {
        val r = rig()
        estimating(r)
        val offer = r.imaging.encoded(900, quality = 80, size = IntSize(2000, 1500))
        r.imaging.last.gate.complete(ExportResult.Unreachable(3_100, ExportResult.Encoded(offer)))
        runCurrent()
        val u = r.phase as SavePhase.Unreachable
        assertEquals(3_100L, u.floorBytes)
        assertSame(offer, u.offer)
        r.c.save() // Save is not the action here
        runCurrent()
        assertTrue(r.saver.saves.isEmpty())
        r.c.saveScaled()
        runCurrent()
        assertEquals(1, r.imaging.calls.size)
        assertEquals(offer.file, r.saver.saves.single().file)
        assertEquals(IntSize(2000, 1500), (r.phase as SavePhase.Saved).picture.size)
        // No offer: nothing to save scaled.
        val r2 = rig()
        estimating(r2)
        r2.imaging.last.gate.complete(ExportResult.Unreachable(3_100, null))
        runCurrent()
        assertNull((r2.phase as SavePhase.Unreachable).offer)
        r2.c.saveScaled()
        runCurrent()
        assertTrue(r2.saver.saves.isEmpty())
    }

    @Test
    fun pngWithTargetShowsExplanationAndNoEncode() = runTest {
        val r = rig()
        r.c.setFormat(OutputFormat.PNG)
        r.c.setTargetOn(true)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(SavePhase.PngTarget, r.phase)
        assertTrue("nothing is encoded", r.imaging.calls.isEmpty())
        r.c.save()
        runCurrent()
        assertTrue(r.imaging.calls.isEmpty())
        // "Make it smaller and keep PNG"
        r.c.pngSmaller()
        runCurrent()
        assertEquals(ExportRequest.PngTarget(2_000_000), r.imaging.last.request)
        r.imaging.last.onProgress(ExportProgress(ExportPhase.SEARCHING, 0.4f, 2, 5, null, 2_500_000))
        assertEquals(EstimateKind.PNG, (r.phase as SavePhase.Estimating).kind)
        r.c.stop()
        assertEquals(SavePhase.PngTarget, r.phase)
        r.c.pngSmaller()
        runCurrent()
        val png = r.imaging.encoded(1_500, OutputFormat.PNG, null, IntSize(2000, 1500))
        r.imaging.last.gate.complete(ExportResult.Encoded(png))
        runCurrent()
        assertSame(png, (r.phase as SavePhase.Fits).encoded)
        r.c.save()
        runCurrent()
        assertEquals(OutputFormat.PNG, r.saver.saves.single().format)
        assertTrue(r.saver.saves.single().displayName.endsWith("_edited.png"))
        // "Save as JPEG under ..." switches the format and estimates at once.
        val r2 = rig()
        r2.c.setFormat(OutputFormat.PNG)
        r2.c.setTargetOn(true)
        runCurrent()
        r2.c.pngAsJpeg()
        runCurrent()
        assertEquals(OutputFormat.JPEG, r2.c.state.value.inputs.format)
        assertEquals(ExportRequest.JpegTarget(2_000_000), r2.imaging.last.request)
    }

    @Test
    fun cancelDuringSaveReturnsToEditing() = runTest {
        val r = rig()
        r.c.save()
        runCurrent()
        val call = r.imaging.last
        assertTrue(r.c.back())
        runCurrent()
        assertTrue(call.cancelled)
        assertEquals(SavePhase.Editing(), r.phase)
        assertTrue(r.saver.saves.isEmpty())
        assertEquals(0, r.store.writes)
        // A held encode whose write is cancelled stays held: back to Fits, the file still there.
        estimating(r)
        val enc = r.imaging.encoded(1_000, quality = 90)
        r.imaging.last.gate.complete(ExportResult.Encoded(enc))
        runCurrent()
        r.saver.gate = CompletableDeferred()
        r.c.save()
        runCurrent()
        assertTrue(r.phase is SavePhase.Saving)
        r.c.stop()
        runCurrent()
        assertEquals(1, r.saver.cancelled)
        assertSame(enc, (r.phase as SavePhase.Fits).encoded)
        assertTrue(enc.file.exists())
        assertTrue(r.events.isEmpty())
    }

    @Test
    fun failureShowsMessageAndRetry() = runTest {
        val r = rig()
        r.c.save()
        runCurrent()
        r.imaging.last.gate.complete(ExportResult.Failed("There is not enough memory to save this picture at this size."))
        runCurrent()
        assertEquals(SavePhase.Failed("There is not enough memory to save this picture at this size."), r.phase)
        r.c.retry()
        assertEquals(SavePhase.Editing(), r.phase)
        // The saver throws: the message is shown, the encode deleted, nothing remembered.
        r.saver.fail = "MediaStore refused the row"
        r.c.save()
        runCurrent()
        val enc = r.imaging.encoded(500, quality = 92)
        r.imaging.last.gate.complete(ExportResult.Encoded(enc))
        runCurrent()
        assertEquals(SavePhase.Failed("MediaStore refused the row"), r.phase)
        assertFalse(enc.file.exists())
        assertEquals(0, r.store.writes)
        // An export that throws.
        r.c.retry()
        r.saver.fail = null
        r.c.save()
        runCurrent()
        r.imaging.last.gate.completeExceptionally(IllegalStateException("decoder gone"))
        runCurrent()
        assertEquals(SavePhase.Failed("decoder gone"), r.phase)
        // In target mode Try again estimates again.
        r.c.retry()
        r.c.setTargetOn(true)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        r.imaging.last.gate.complete(ExportResult.Failed("bad"))
        runCurrent()
        r.c.retry()
        runCurrent()
        assertTrue(r.phase is SavePhase.Estimating)
    }

    @Test
    fun heldEncodesAreDeletedOnChangeAndClose() = runTest {
        val r = rig()
        estimating(r)
        val a = r.imaging.encoded(1_000)
        r.imaging.last.gate.complete(ExportResult.Encoded(a))
        runCurrent()
        assertTrue(a.file.exists())
        r.c.choosePreset(5_000_000)
        assertFalse("a change deletes the held encode", a.file.exists())
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        val b = r.imaging.encoded(800, quality = 80, size = IntSize(1000, 750))
        r.imaging.last.gate.complete(ExportResult.Unreachable(4_000, ExportResult.Encoded(b)))
        runCurrent()
        r.c.setFormat(OutputFormat.PNG)
        assertFalse("an offer is deleted on change too", b.file.exists())
        r.c.setFormat(OutputFormat.JPEG)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        val c = r.imaging.encoded(700)
        r.imaging.last.gate.complete(ExportResult.Encoded(c))
        runCurrent()
        r.c.release()
        assertFalse("close deletes the held encode", c.file.exists())
        assertEquals(SavePhase.Editing(), r.phase)
        // A result that arrives after its run was superseded is deleted, not kept. (A released controller needs its document again.)
        r.c.setDocument(Docs.file())
        estimating(r)
        val late = r.imaging.last
        r.c.choosePreset(1_000_000)
        val d = r.imaging.encoded(600)
        late.gate.complete(ExportResult.Encoded(d))
        runCurrent()
        assertTrue(late.cancelled || !d.file.exists())
        assertTrue(r.saver.saves.isEmpty())
    }

    @Test
    fun savedEventsFireOncePerFile() = runTest {
        val r = rig()
        r.c.save()
        runCurrent()
        r.imaging.last.gate.complete(ExportResult.Encoded(r.imaging.encoded(10)))
        runCurrent()
        assertEquals(1, r.events.size)
        val events = mutableListOf<SavedPicture>()
        val j = launch { c(r).savedEvents.toList(events) }
        runCurrent()
        j.cancel()
        assertTrue("no replay to a second collector", events.isEmpty())
    }

    private fun c(r: Rig) = r.c
}
