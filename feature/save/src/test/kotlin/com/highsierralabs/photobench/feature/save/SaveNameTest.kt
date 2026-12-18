package com.highsierralabs.photobench.feature.save

import android.net.TestUri
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.IntSize
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime

/** The name field (plans/T08-save.md M5, OUT-7): its rules, and how the controller uses it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SaveNameTest {
    @get:Rule val tmp = TemporaryFolder()

    private val now = LocalDateTime.of(2026, 12, 18, 8, 30, 15)

    private fun refused(text: String): String {
        val c = SaveName.check(text)
        assertTrue("\"$text\" should be refused, was $c", c is NameCheck.Refused)
        return (c as NameCheck.Refused).message
    }

    // ------------------------------------------------------------------ the rules

    @Test
    fun eachRefusedCharacterIsRefusedAndNamed() {
        assertEquals(9, SaveName.REFUSED.length)
        for (ch in "/\\:*?\"<>|") {
            val m = refused("holiday${ch}2026")
            assertTrue("the message names $ch: $m", m.contains("($ch)"))
            assertTrue(refused("${ch}x").isNotEmpty())
            assertTrue(refused("x$ch").isNotEmpty())
        }
        assertEquals("A file name cannot hold a colon (:).", refused("a:b"))
    }

    @Test
    fun controlCharactersAreRefused() {
        for (ch in listOf('\u0000', '\u0007', '\t', '\n', '\r', '\u001b', '\u007f', '\u0085')) {
            assertEquals("control 0x%x".format(ch.code), SaveWording.NAME_CONTROL, refused("a${ch}b"))
        }
    }

    @Test
    fun aLeadingDotIsRefusedAlsoAfterSpaces() {
        assertEquals(SaveWording.NAME_DOT, refused(".hidden"))
        assertEquals(SaveWording.NAME_DOT, refused("   .hidden"))
        assertEquals(SaveWording.NAME_DOT, refused(".."))
        // A dot inside is a name.
        assertEquals(NameCheck.Ok("my.holiday"), SaveName.check("my.holiday"))
        assertEquals(NameCheck.Ok("a. b"), SaveName.check("a. b"))
    }

    @Test
    fun aTrailingDotIsRefusedBecauseTheSaverWouldDropIt() {
        // review round 1, 3: "v2." was accepted and stored as v2.jpg.
        assertEquals(SaveWording.NAME_TRAILING_DOT, refused("v2."))
        assertEquals(SaveWording.NAME_TRAILING_DOT, refused("v2. "))
        assertEquals(SaveWording.NAME_TRAILING_DOT, refused("v2 ."))
        assertEquals(SaveWording.NAME_TRAILING_DOT, refused("v2..."))
        assertEquals("A file name cannot end with a dot.", SaveWording.NAME_TRAILING_DOT)
    }

    @Test
    fun atMost200Utf8Bytes() {
        // review round 1, 3: 70 CJK characters (210 bytes) passed the 120-character rule and were cut to 66.
        assertEquals(200, SaveName.MAX_BYTES)
        assertEquals(SaveWording.nameTooManyBytes(210), refused("日".repeat(70)))
        assertEquals(NameCheck.Ok("日".repeat(66)), SaveName.check("日".repeat(66)))
        assertEquals(NameCheck.Ok("é".repeat(100)), SaveName.check("é".repeat(100)))
        assertEquals(SaveWording.nameTooManyBytes(202), refused("é".repeat(101)))
        // Four bytes a letter outside the BMP (two chars each).
        assertEquals(SaveWording.nameTooManyBytes(204), refused("🌄".repeat(51)))
        // The character rule still speaks first for plain letters.
        assertEquals("At most 120 characters (this is 121).", refused("a".repeat(121)))
        assertEquals(
            "Too long for a file name: 210 bytes, at most 200 (a letter outside A to Z takes 2 to 4 bytes).",
            SaveWording.nameTooManyBytes(210),
        )
    }

    @Test
    fun aLongNonLatinSourceGivesADefaultThatPasses() {
        for (src in listOf("日".repeat(150) + ".jpg", "é".repeat(150) + ".jpg", "a日".repeat(80) + ".png")) {
            val b = saveBaseName(src, false, now)
            assertTrue("default \"$b\" for $src passes, was ${SaveName.check(b)}", SaveName.check(b) == NameCheck.Ok(b))
            assertTrue(b.endsWith("_edited"))
        }
    }

    @Test
    fun atMost120Characters() {
        val ok = "a".repeat(120)
        assertEquals(NameCheck.Ok(ok), SaveName.check(ok))
        assertEquals("At most 120 characters (this is 121).", refused("a".repeat(121)))
        // Counted after trimming.
        assertEquals(NameCheck.Ok(ok), SaveName.check("  $ok  "))
    }

    @Test
    fun spacesAreTrimmedAndAnEmptyFieldSavesUnderTheDefault() {
        assertEquals(NameCheck.Ok("Lake Tahoe"), SaveName.check(" Lake Tahoe "))
        assertEquals(NameCheck.Empty, SaveName.check(""))
        assertEquals(NameCheck.Empty, SaveName.check("    "))
        val f = NameField.of("IMG_1_edited").edited("   ")
        assertEquals("IMG_1_edited", f.base)
        assertEquals("Lake", NameField.of("IMG_1_edited").edited(" Lake ").base)
        assertNull(NameField.of("IMG_1_edited").edited("a|b").base)
        assertEquals("Left empty, it is saved as IMG_1_edited.jpg", SaveWording.nameEmpty("IMG_1_edited" + ".jpg"))
    }

    @Test
    fun everyDefaultPassesTheRules() {
        for (src in listOf("PXL_20261201_123456789.jpg", "..x.jpg", ". .jpg", "a:b*c?.png", "x".repeat(300), null, "281.jpg", ".jpg")) {
            for (join in listOf(false, true)) {
                val b = saveBaseName(src, join, now)
                assertTrue("default \"$b\" for $src passes", SaveName.check(b) == NameCheck.Ok(b))
                assertEquals(saveFileName(src, join, OutputFormat.JPEG, now), "$b.jpg")
            }
        }
        assertEquals("x_edited", saveBaseName("..x.jpg", false, now))
        assertEquals("Join_20261218_083015", saveBaseName("a.jpg", true, now))
    }

    // ------------------------------------------------------------------ the controller

    private class Rig(val c: SaveController, val imaging: GatedImaging, val saver: RecordingSaver)

    private fun TestScope.rig(): Rig {
        val imaging = GatedImaging(tmp.root)
        val saver = RecordingSaver()
        val c = SaveController(backgroundScope, imaging, saver, MemorySaveSettingsStore(), now = { now })
        c.setDocument(Docs.file())
        runCurrent()
        return Rig(c, imaging, saver)
    }

    private val Rig.name: NameField get() = c.state.value.name

    @Test
    fun prefilledWithTheDefaultAndTheSuffixFollowsTheFormat() = runTest {
        val r = rig()
        assertEquals("PXL_20261201_123456789_edited", r.name.text)
        assertFalse(r.name.touched)
        assertEquals(".jpg", r.c.state.value.suffix)
        r.c.setFormat(OutputFormat.PNG)
        assertEquals(".png", r.c.state.value.suffix)
        assertEquals("a format change leaves the text alone", "PXL_20261201_123456789_edited", r.name.text)
        r.c.setName("Tahoe")
        r.c.setFormat(OutputFormat.JPEG)
        assertEquals("Tahoe", r.name.text)
        assertEquals(".jpg", r.c.state.value.suffix)
    }

    @Test
    fun untouchedFollowsTheDefaultAndEditedStays() = runTest {
        val r = rig()
        r.c.setDocument(Docs.file(name = "IMG_2001.jpg", size = IntSize(800, 600)))
        runCurrent()
        assertEquals("IMG_2001_edited", r.name.text)
        r.c.setDocument(Docs.file(name = null))
        assertEquals("Photo_20261218_083015_edited", r.name.text)
        r.c.setName("Mine")
        r.c.setDocument(Docs.file(name = "IMG_3003.jpg"))
        assertEquals("Mine", r.name.text)
        assertEquals("IMG_3003_edited", r.name.defaultBase)
        // Cleared is still touched: it stays empty and saves under the default.
        r.c.setName("")
        r.c.setDocument(Docs.file(name = "IMG_4004.jpg"))
        assertEquals("", r.name.text)
        assertEquals("IMG_4004_edited", r.name.base)
        // The panel released (closed): the next opening starts from the default again.
        r.c.release()
        r.c.setDocument(Docs.file(name = "IMG_5005.jpg"))
        assertEquals("IMG_5005_edited", r.name.text)
        assertFalse(r.name.touched)
    }

    @Test
    fun theSaverIsHandedTheShownNamePlusSuffix() = runTest {
        val r = rig()
        r.c.setName("  Lake Tahoe  ")
        r.c.setFormat(OutputFormat.PNG)
        runCurrent()
        r.c.save()
        runCurrent()
        r.imaging.last.gate.complete(ExportResult.Encoded(r.imaging.encoded(10, OutputFormat.PNG, null)))
        runCurrent()
        assertEquals("Lake Tahoe.png", r.saver.saves.single().displayName)
        val saved = r.c.state.value.phase as SavePhase.Saved
        assertEquals("Lake Tahoe.png", saved.asked)
        assertNull("the name was free: no taken line", SaveWording.takenName(saved.asked, saved.picture))
        // The field is locked once saved.
        r.c.setName("other")
        assertEquals("  Lake Tahoe  ", r.name.text)
    }

    @Test
    fun anEmptyFieldSavesUnderTheDefault() = runTest {
        val r = rig()
        r.c.setName("   ")
        r.c.save()
        runCurrent()
        r.imaging.last.gate.complete(ExportResult.Encoded(r.imaging.encoded(10, quality = 92)))
        runCurrent()
        assertEquals("PXL_20261201_123456789_edited.jpg", r.saver.saves.single().displayName)
    }

    @Test
    fun aRefusedNameSavesNothing() = runTest {
        val r = rig()
        r.c.setName("a:b")
        assertTrue(r.name.refused)
        r.c.save()
        runCurrent()
        assertTrue("no export for a refused name", r.imaging.calls.isEmpty())
        // Fits and Unreachable's offer refuse too.
        r.c.setTargetOn(true)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        r.imaging.last.gate.complete(ExportResult.Encoded(r.imaging.encoded(100, quality = 80)))
        runCurrent()
        assertTrue(r.c.state.value.phase is SavePhase.Fits)
        r.c.save()
        runCurrent()
        assertTrue(r.c.state.value.phase is SavePhase.Fits)
        assertTrue(r.saver.saves.isEmpty())
        r.c.choosePreset(500_000)
        advanceTimeBy(SaveController.DEBOUNCE_MS + 1); runCurrent()
        r.imaging.last.gate.complete(ExportResult.Unreachable(900_000, ExportResult.Encoded(r.imaging.encoded(400_000, quality = 80, size = IntSize(2000, 1500)))))
        runCurrent()
        assertTrue(r.c.state.value.phase is SavePhase.Unreachable)
        r.c.saveScaled()
        runCurrent()
        assertTrue(r.saver.saves.isEmpty())
        // Fixed, the held offer is saved under the name.
        r.c.setName("ab")
        r.c.saveScaled()
        runCurrent()
        assertEquals("ab.jpg", r.saver.saves.single().displayName)
    }

    @Test
    fun theResultSaysWhenTheNameWasTaken() {
        // The saver's and MediaStore's numbered form: "name (n).ext".
        fun pic(stored: String) = SavedPicture(TestUri("content://media/test/1"), stored, 10, IntSize(1, 1), "image/jpeg")
        val p = pic("Lake (1).jpg")
        assertEquals("Lake.jpg was taken, so a number was added.", SaveWording.takenName("Lake.jpg", p))
        assertEquals("Lake (1).jpg was taken, so a number was added.", SaveWording.takenName("Lake (1).jpg", pic("Lake (1) (12).jpg")))
        assertNull(SaveWording.takenName("Lake (1).jpg", p))
        assertNull(SaveWording.takenName(null, p))
    }

    @Test
    fun aChangeThatIsNotANumberIsNotCalledTaken() {
        // review round 1, 3: "v2..jpg" stored as v2.jpg in an empty folder was reported as a numbered clash.
        fun pic(stored: String) = SavedPicture(TestUri("content://media/test/1"), stored, 10, IntSize(1, 1), "image/jpeg")
        assertEquals(SaveWording.nameChanged("v2..jpg"), SaveWording.takenName("v2..jpg", pic("v2.jpg")))
        assertEquals(SaveWording.nameChanged("Lake.jpg"), SaveWording.takenName("Lake.jpg", pic("Lake_2.jpg")))
        assertEquals(SaveWording.nameChanged("Lake.jpg"), SaveWording.takenName("Lake.jpg", pic("Lake (x).jpg")))
        assertEquals(SaveWording.nameChanged("Lake.jpg"), SaveWording.takenName("Lake.jpg", pic("Lake (1).png")))
        assertEquals("Lake.jpg could not be stored as typed.", SaveWording.nameChanged("Lake.jpg"))
    }

    @Test
    fun theNameIsNotKeptForProcessDeath() {
        // The SavedStateHandle keeps SaveInputs only; the name is a separate field of the state (PL-4).
        val fields = SaveInputs::class.java.declaredFields.map { it.name }
        assertFalse("SaveInputs carries no name: $fields", fields.any { it.contains("name", ignoreCase = true) })
    }
}
