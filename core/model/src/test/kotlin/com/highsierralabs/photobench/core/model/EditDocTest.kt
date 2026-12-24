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

    // R4b (ED-7): the picture covers the whole output rectangle 0,0 .. outputPixelSize(), however the size rounds.
    private fun fileRef(w: Int, h: Int) = SourceRef.File("s-1/src-02.png", PictureFormat.PNG, IntSize(w, h), 1, "b.png", "image/png")

    private fun assertCornersOnOutput(doc: EditDoc) {
        val out = doc.outputPixelSize()
        val crop = doc.geometry.crop
        val m = doc.sourceToOutput()
        val inv = doc.geometry.sourceToOutput(doc.sourceSize).inverse()!!
        val near = inv.mapPoint(Vec2(0.0, 0.0))
        val far = inv.mapPoint(Vec2(crop.width, crop.height))
        val a = m.mapPoint(near)
        val b = m.mapPoint(far)
        val ctx = "${doc.sourceSize} crop $crop at ${doc.scaleX} x ${doc.scaleY}: out $out, corners $a .. $b"
        assertEquals(ctx, 0.0, a.x, 1e-9); assertEquals(ctx, 0.0, a.y, 1e-9)
        assertEquals(ctx, out.width.toDouble(), b.x, 1e-9); assertEquals(ctx, out.height.toDouble(), b.y, 1e-9)
    }

    @Test fun resizedPictureFillsTheRoundedOutput() {
        val odd = EditDoc.unedited(fileRef(1023, 1023)).copy(scaleX = 0.25, scaleY = 0.25)
        assertEquals(IntSize(256, 256), odd.outputPixelSize())
        assertCornersOnOutput(odd)
        val unequal = EditDoc.unedited(fileRef(1001, 777)).copy(scaleX = 0.5, scaleY = 0.3333)
        assertEquals(IntSize(501, 259), unequal.outputPixelSize())
        assertCornersOnOutput(unequal)
        // A crop and a quarter turn before the scale.
        val src = IntSize(1001, 777)
        val turned = EditDoc(fileRef(1001, 777), Geometry(1, true, 0.0, RectD(3.0, 5.0, 680.0, 998.0)), 0.37, 0.61)
        assertEquals(src, turned.sourceSize)
        assertCornersOnOutput(turned)
    }

    @Test fun unscaledMapIsTheGeometrysOwn() {
        val src = IntSize(1001, 777)
        for (g in listOf(Geometry.identity(src), Geometry(1, true, 0.0, RectD(3.0, 5.0, 680.0, 998.0)), Geometry(3, false, 0.0, RectD(0.0, 0.0, 777.0, 1001.0)))) {
            val doc = EditDoc(fileRef(1001, 777), g)
            // Exact (eps 0); approxEquals only so that a -0.0 against a +0.0 does not count.
            assertTrue(g.toString(), g.sourceToOutput(src).approxEquals(doc.sourceToOutput(), 0.0))
        }
        val whole = EditDoc(fileRef(1000, 800), Geometry.identity(IntSize(1000, 800)), 0.5, 0.25)
        assertTrue((whole.geometry.sourceToOutput(whole.sourceSize) then Affine.scale(0.5, 0.25)).approxEquals(whole.sourceToOutput(), 0.0))
    }

    /** A crop whose sides are not whole (outputSize rounds them): the picture still covers the whole output. */
    @Test fun fractionalCropFillsTheRoundedOutput() {
        val src = IntSize(1001, 777)
        for ((g, s) in listOf(
            Geometry(0, false, 0.0, RectD(0.25, 0.0, 199.75, 10.4)) to 1.0, // 199.5 x 10.4 -> 200 x 10
            Geometry(0, false, 0.0, RectD(10.0, 20.0, 410.6, 320.3)) to 0.5, // 400.6 x 300.3 -> 401 x 300 -> 201 x 150
            Geometry(0, false, 2.5, RectD(40.3, 41.7, 940.1, 700.2)) to 0.3333,
        )) {
            assertCornersOnOutput(EditDoc(fileRef(1001, 777), g, s, s))
            assertEquals(src, EditDoc(fileRef(1001, 777), g).sourceSize)
        }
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

    /** v1.6: an area is an edit, with ids of its own. */
    @Test fun anAreaIsAnEdit() {
        val u = EditDoc.unedited(ref)
        assertEquals(emptyList<Cover>(), u.covers)
        assertEquals(1L, u.nextCoverId())
        val area = Cover(4, CoverKind.CIRCLE, Vec2(50.0, 50.0), 10.0, 10.0, 0.0, emptyList(), CoverEffect.Solid(Argb.BLACK))
        val covered = u.copy(covers = listOf(area, area.copy(id = 2)))
        assertFalse(covered.isUnedited)
        assertEquals(5L, covered.nextCoverId())
        assertEquals(1L, covered.nextMarkId())
        assertEquals(1L, u.copy(marks = listOf(line)).nextCoverId())
        assertTrue(covered.copy(covers = emptyList()).isUnedited)
    }

    @Test fun joinRefSizeIsItsCanvas() {
        val layout = JoinLayout(IntSize(800, 300), IntSize(1600, 600), 0.5, true, emptyList(), emptyList())
        val join = SourceRef.Join(JoinDoc(listOf(JoinCell("a", ref)), JoinGrid(1, 2)), layout)
        assertEquals(IntSize(800, 300), join.size)
        assertEquals(IntSize(800, 300), EditDoc.unedited(join).outputPixelSize())
    }
}
