package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.geometry.Resize
import com.highsierralabs.photobench.core.geometry.ResizeRequest
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ResizeFormTest {
    private val form = ResizeForm.from(START) // 3000 x 2000

    @Test
    fun lockedWidthDerivesHeight() {
        val f = form.typeWidth("1000")
        assertEquals("667", f.heightText)
        assertEquals("Result: 1,000 x 667 px", f.resultLine)
        assertEquals("From 3,000 x 2,000", f.fromLine)
        assertEquals(IntSize(1000, 667), f.applyTo(START)!!.outputPixelSize())
    }

    @Test
    fun lockedHeightDerivesWidth() {
        val f = form.typeHeight("500")
        assertEquals("750", f.widthText)
        assertEquals("25", f.percentText)
        assertEquals(IntSize(750, 500), f.applyTo(START)!!.outputPixelSize())
    }

    @Test
    fun percentDerivesBoth() {
        val f = form.choosePercent(50)
        assertEquals("1500", f.widthText)
        assertEquals("1000", f.heightText)
        assertEquals("Result: 1,500 x 1,000 px", f.resultLine)
        val g = form.typePercent("33.3")
        assertEquals(IntSize(999, 666), g.applyTo(START)!!.outputPixelSize())
    }

    @Test
    fun unlockedKeepsBoth() {
        val f = form.withLock(false).typeWidth("800").typeHeight("800")
        assertEquals("800", f.widthText)
        assertEquals("800", f.heightText)
        val d = f.applyTo(START)!!
        assertEquals(IntSize(800, 800), d.outputPixelSize())
        assertTrue(d.scaleX != d.scaleY)
        // Locking again derives the height from the side typed last.
        val relocked = f.withLock(true)
        assertEquals("1200", relocked.widthText)
    }

    /** E-4: a percentage chosen with the lock off scales both sides and leaves the lock off, after Apply too. */
    @Test
    fun percentLeavesTheLockAsChosen() {
        val off = form.withLock(false).choosePercent(50)
        assertFalse(off.locked)
        assertEquals("Result: 1,500 x 1,000 px", off.resultLine)
        val d = off.applyTo(START)!!
        assertEquals(d.scaleX, d.scaleY, 0.0)
        val next = ResizeForm.from(d, keepLock = off.locked)
        assertFalse("the next form turned the lock back on", next.locked)
        assertEquals("50", next.percentText)
        assertTrue("with the lock on it stays on", ResizeForm.from(d, keepLock = true).locked)
    }

    @Test
    fun typedDimensionsSurviveOutputSize() {
        val rnd = Random(7)
        repeat(400) {
            val bw = rnd.nextInt(17, 9000)
            val bh = rnd.nextInt(17, 9000)
            val doc = START.copy(geometry = START.geometry.copy(crop = RectD(0.0, 0.0, bw.toDouble(), bh.toDouble()).let {
                if (bw <= 3000 && bh <= 2000) it else RectD(0.0, 0.0, minOf(bw, 3000).toDouble(), minOf(bh, 2000).toDouble())
            }, cropAuto = false))
            val f0 = ResizeForm.from(doc)
            val w = rnd.nextInt(1, 6000)
            val locked = f0.typeWidth(w.toString())
            val d1 = locked.applyTo(doc)!!
            if (!locked.result!!.capped) {
                assertEquals(w, d1.outputPixelSize().width)
                assertEquals(locked.heightText.toInt(), d1.outputPixelSize().height)
            } else {
                assertEquals(IntSize(locked.result!!.width, locked.result!!.height), d1.outputPixelSize())
            }
            val h = rnd.nextInt(1, 6000)
            val free = f0.withLock(false).typeWidth(w.toString()).typeHeight(h.toString())
            assertEquals(IntSize(w, h), free.applyTo(doc)!!.outputPixelSize())
        }
    }

    @Test
    fun capNoticeWhenOverCap() {
        // 3000 x 2000 at 300% is 9000 x 6000 = 54 MP: under. At 400%: 12000 x 8000 = 96 MP, 1.5 times the 64 MP cap.
        assertNull(form.choosePercent(300).capNotice)
        val f = form.typePercent("400")
        val r = Resize.compute(form.base, ResizeRequest.ByPercent(400.0))
        assertTrue(r.capped)
        assertEquals(
            Formats.capNotice(IntSize(12000, 8000), IntSize(r.width, r.height), CapSubject.PICTURE),
            f.capNotice,
        )
        val d = f.applyTo(START)!!
        assertEquals(IntSize(r.width, r.height), d.outputPixelSize())
        assertTrue(d.outputPixelSize().pixels <= Limits.PIXEL_CAP)
        assertEquals("Result: ${Formats.dimensions(r.width, r.height)} px", f.resultLine)
    }

    @Test
    fun invalidTextDisablesApply() {
        for (f in listOf(form.typeWidth(""), form.typeWidth("0"), form.typePercent(""), form.typePercent("0"), form.typePercent("2000"),
            form.withLock(false).typeHeight(""))) {
            assertFalse("Apply enabled for $f", f.canApply)
            assertNull(f.applyTo(START))
            assertNotNull(f.error)
        }
        val m = Resize.maxAtAspect(form.base)
        assertEquals("Enter a width from 1 to ${Formats.dimensions(m.width, 1).substringBefore(" x")}", form.typeWidth("").error)
        assertTrue(form.typePercent("x").error!!.startsWith("Enter a percentage"))
        // Letters are dropped as typed.
        assertEquals("120", form.typeWidth("1a2b0").widthText)
    }

    /** v1.4, review round 1, number 6: a second Apply of an applied 150% on 1,001 x 2,000 changed nothing on screen yet made 1,502 x 3,001. */
    @Test
    fun anAppliedPresetIsNotAppliedAgainWithAPixelMore() {
        val doc0 = com.highsierralabs.photobench.core.model.EditDoc.unedited(com.highsierralabs.photobench.core.model.SourceRef.File("s/x.jpg", com.highsierralabs.photobench.core.model.PictureFormat.JPEG, IntSize(1001, 2000), 1, "x.jpg", "image/jpeg"))
        val first = ResizeForm.from(doc0).choosePercent(150)
        assertEquals("Result: 1,502 x 3,000 px", first.resultLine)
        val doc1 = first.applyTo(doc0)!!
        assertEquals(IntSize(1502, 3000), doc1.outputPixelSize())
        val again = ResizeForm.from(doc1)
        assertFalse("an untouched form offers Apply", again.canApply)
        assertEquals("the untouched form says the document's size", "Result: 1,502 x 3,000 px", again.resultLine)
        // Touching it again works as before.
        assertTrue(again.choosePercent(100).canApply)
    }
}
