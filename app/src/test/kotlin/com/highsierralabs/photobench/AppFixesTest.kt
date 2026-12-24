package com.highsierralabs.photobench

import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.core.meta.FileStripper
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.feature.editor.EditorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A-1: the stripper the app hands to ImagingFactory is core/meta's FileStripper (OUT-4). */
class StripperBindingTest {
    private class Recorded : RuntimeException()

    @Test
    fun theAppBindsFileStripper() {
        assertSame(FileStripper, AppWiring.stripper)
        // Through the same function the application calls: record what reaches ImagingFactory.create.
        var got: MetadataStripper? = null
        val painter = object : MarkPainter {
            override fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine) = Unit
            override fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long? = null
        }
        try {
            AppWiring.imagingParts(Unit, { _, _, s -> got = s; throw Recorded() }, { painter })
        } catch (_: Recorded) {
        }
        assertSame("the stripper handed to ImagingFactory.create", FileStripper, got)
    }
}

/** A-2: the licence is shown as unwrapped paragraphs in the normal text style. */
class LicenceTextTest {
    private val raw = File("src/main/res/raw/apache_license_2_0.txt").readText()

    @Test
    fun paragraphsAreUnwrapped() {
        val ps = Licence.paragraphs(raw)
        assertEquals("Apache License Version 2.0, January 2004 http://www.apache.org/licenses/", ps.first())
        assertTrue(ps.size > 25)
        assertTrue(ps.none { '\n' in it || '\r' in it || "  " in it })
        // A sentence the file breaks over two lines is one line here.
        assertTrue(ps.contains("\"License\" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document."))
        // Nothing lost: the same words in the same order.
        assertEquals(raw.split(Regex("\\s+")).filter { it.isNotEmpty() }, ps.joinToString(" ").split(' '))
    }
}

/** A-3: the help screen's two new lines (the name line reworded in the 1.1 fixes, stranger report 1.6). */
class HelpTextTest {
    private val strings = File("src/main/res/values/strings.xml").readText()
    private val about = File("src/main/kotlin/com/highsierralabs/photobench/AboutScreen.kt").readText()

    @Test
    fun theHelpSaysTheNameIsKeptAndWhereRemoveMetadataIs() {
        // What really happens (1.6): kept when the picture comes with a name; a Photo Picker picture has none, so the copy
        // gets a dated name and the save screen of an edit or a join lets you name it. The clean screen's notice (T09) uses
        // the same sense: "The file name is kept when the picture comes with one".
        val name = Regex("<string name=\"about_privacy_name\">(.*?)</string>").find(strings)!!.groupValues[1]
        assertEquals(
            "The file name is kept when the picture comes with one, as when it is shared in from another app. " +
                "A picture chosen in the Photo Picker comes with none, so its copy gets a dated name; " +
                "in an edit or a join, the save screen lets you name it. " +
                "Rename the copy if the name itself gives something away.",
            name,
        )
        val share = Regex("<string name=\"about_share_targets\">(.*?)</string>").find(strings)!!.groupValues[1]
        assertTrue(share, share.contains("one Photo Bench tile with a small arrow") && share.contains("Remove metadata is behind the arrow"))
        // Both are shown on the help screen.
        assertTrue(about.contains("R.string.about_privacy_name") && about.contains("R.string.about_share_targets"))
    }
}

/** v1.6, BL-7: the help screen names the Blur tool and says that only Solid is sure to hide a thing. */
class BlurHelpTest {
    @Test
    fun theHelpNamesTheBlurToolAndItsCaution() {
        val strings = File("src/main/res/values/strings.xml").readText()
        val blur = Regex("<string name=\"about_blur\">(.*?)</string>").find(strings)!!.groupValues[1]
        assertTrue(blur, blur.startsWith("The Blur tool ") && blur.endsWith("Only Solid is sure to hide it."))
        assertTrue(File("src/main/kotlin/com/highsierralabs/photobench/AboutScreen.kt").readText().contains("Para(R.string.about_blur)"))
    }
}

/** v1.3.4: the help screen says who made it and where the source is, and shows the MIT License the repository carries. */
class MadeByTest {
    private val strings = File("src/main/res/values/strings.xml").readText()
    private val about = File("src/main/kotlin/com/highsierralabs/photobench/AboutScreen.kt").readText()

    private fun string(name: String) = Regex("<string name=\"$name\">(.*?)</string>").find(strings)!!.groupValues[1]

    @Test
    fun theHelpNamesItsMakerItsSourceAndItsLicence() {
        assertEquals("Kris E. Granholm (highsierralabs)", string("about_made_by"))
        assertEquals("Source code: github.com/highsierralabs/Photo_Bench", string("about_source"))
        assertEquals("Photo Bench is free software under the MIT License.", string("about_app_licence"))
        for (s in listOf("about_made_by", "about_source", "about_app_licence")) assertTrue(s, about.contains("R.string.$s"))
    }

    @Test
    fun theAppsLicenceIsTheRepositorysLicense() {
        val shipped = File("src/main/res/raw/mit_license.txt").readText()
        assertEquals("the app shows the LICENSE file's text", File("../LICENSE").readText(), shipped)
        val ps = Licence.paragraphs(shipped)
        assertEquals(listOf("MIT License", "Copyright (c) 2026 Kris E. Granholm"), ps.take(2))
        assertTrue(ps.last().startsWith("THE SOFTWARE IS PROVIDED \"AS IS\""))
    }
}

/** A-5: information lines time out after about 4 s; errors stay until dismissed. */
class MessageTimeoutTest {
    @Test
    fun informationGoesErrorsStay() {
        val note = AppMessage.info("A join needs at least two pictures; this one opened on its own.")
        val refusal = AppMessage.error("x.gif can't be opened. Photo Bench opens JPEG, PNG, WebP and HEIC pictures.")
        assertEquals(4_000L, AppMessages.timeoutMs(listOf(note)))
        assertEquals(emptyList<AppMessage>(), AppMessages.afterTimeout(listOf(note)))
        assertNull(AppMessages.timeoutMs(listOf(refusal)))
        assertEquals(4_000L, AppMessages.timeoutMs(listOf(refusal, note)))
        assertEquals(listOf(refusal), AppMessages.afterTimeout(listOf(refusal, note)))
        assertNull(AppMessages.timeoutMs(emptyList()))
    }
}

/** A-7: the whole undo history (several steps back, one forward) survives the session file. */
class HistoryRoundTripTest {
    private fun ref(name: String) = SourceRef.File("s-1/$name.jpg", PictureFormat.JPEG, IntSize(400, 300), 1, "$name.jpg", "image/jpeg")
    private fun doc(n: Int): EditDoc = EditDoc.unedited(ref("p")).let { if (n == 1) it else it.copy(scaleX = 1.0 / n, scaleY = 1.0 / n) }
    private fun join(vararg ids: String) = JoinDoc(ids.map { JoinCell(it, ref(it)) }, JoinGrid(1, ids.size))

    private fun <T : Any> assertSameHistory(what: String, a: History<T>, b: History<T>) {
        assertEquals("$what: past size", a.past.size, b.past.size)
        for (i in a.past.indices) assertEquals("$what: past $i", a.past[i], b.past[i])
        assertEquals("$what: present", a.present, b.present)
        assertEquals("$what: future size", a.future.size, b.future.size)
        for (i in a.future.indices) assertEquals("$what: future $i", a.future[i], b.future[i])
    }

    @Test
    fun editorAndJoinHistoriesComeBackEntryByEntry() {
        // Five documents, one undone: four steps back (three or more past entries) and one forward.
        val e = (2..5).fold(History.of(doc(1))) { h, n -> h.push(doc(n)) }.undo()
        val j = History.of(join("a", "b", "c")).push(join("b", "a", "c")).push(join("b", "c", "a")).push(join("c", "b", "a")).push(join("a", "c", "b")).undo()
        assertTrue(e.past.size >= 3 && e.future.size == 1 && j.past.size >= 3 && j.future.size == 1)
        val f = FlowState(listOf(Route.JOIN, Route.EDITOR), Origin.HOME, EditorSnapshot(e, "geometry"), 2, j, 1)
        val back = SessionMapping.fromState(SessionCodec.decode(SessionCodec.encode(SessionMapping.toState(f))))!!
        assertSameHistory("editor", e, back.editor!!.history)
        assertSameHistory("join", j, back.join!!)
        assertEquals("geometry", back.editor!!.toolId)
        assertFalse(back.editor!!.history.past.isEmpty())
    }
}
