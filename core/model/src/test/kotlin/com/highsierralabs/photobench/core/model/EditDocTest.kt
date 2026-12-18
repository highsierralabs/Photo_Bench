package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditDocTest {
    private val ref = SourceRef.File("s-1/src-01.jpg", PictureFormat.JPEG, IntSize(400, 300), 1, "a.jpg", "image/jpeg")
    private val line = Mark.Line(3, Affine.IDENTITY, Argb.BLACK, 2.0, Vec2(0.0, 0.0), Vec2(10.0, 0.0))

    @Test fun outputPixelSizeMemberAndCompanionAgree() {
        val doc = EditDoc(ref, Geometry(0, false, 0.0, RectD(0.0, 0.0, 333.0, 222.0)), 0.5, 0.5)
        assertEquals(IntSize(167, 111), doc.outputPixelSize())
        assertEquals(doc.outputPixelSize(), EditDoc.outputPixelSize(doc.geometry.outputSize(doc.sourceSize), 0.5, 0.5))
        assertEquals(IntSize(1, 1), EditDoc.outputPixelSize(IntSize(10, 10), 0.01, 0.01))
    }

    @Test fun sourceToOutputScalesAfterTheCrop() {
        val doc = EditDoc(ref, Geometry(0, false, 0.0, RectD(100.0, 50.0, 300.0, 250.0)), 2.0, 3.0)
        val p = doc.sourceToOutput().mapPoint(Vec2(110.0, 60.0))
        assertEquals(20.0, p.x, 1e-12); assertEquals(30.0, p.y, 1e-12)
    }

    @Test fun uneditedAndNextMarkId() {
        val u = EditDoc.unedited(ref)
        assertTrue(u.isUnedited)
        assertEquals(1L, u.nextMarkId())
        val marked = u.copy(marks = listOf(line, line.copy(id = 9)))
        assertFalse(marked.isUnedited)
        assertEquals(10L, marked.nextMarkId())
        assertFalse(u.copy(scaleX = 0.5).isUnedited)
        assertFalse(u.copy(geometry = u.geometry.copy(quarterTurns = 1, crop = RectD(0.0, 0.0, 300.0, 400.0))).isUnedited)
    }

    @Test fun joinRefSizeIsItsCanvas() {
        val layout = JoinLayout(IntSize(800, 300), IntSize(1600, 600), 0.5, true, emptyList(), emptyList())
        val join = SourceRef.Join(JoinDoc(listOf(JoinCell("a", ref)), JoinGrid(1, 2)), layout)
        assertEquals(IntSize(800, 300), join.size)
        assertEquals(IntSize(800, 300), EditDoc.unedited(join).outputPixelSize())
    }
}
