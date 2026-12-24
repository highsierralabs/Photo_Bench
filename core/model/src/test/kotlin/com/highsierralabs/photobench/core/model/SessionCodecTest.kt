package com.highsierralabs.photobench.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class SessionCodecTest {
    private val file = SourceRef.File("s-20261217-0001/src-01.jpg", PictureFormat.JPEG, IntSize(4000, 3000), 6, "IMG \"1\".jpg", "image/jpeg")
    private val file2 = SourceRef.File("s-20261217-0001/src-02.png", PictureFormat.PNG, IntSize(640, 480), 1, null, "image/png")
    private val aff = Affine(0.1, 1e-300, -3.5, 2.0 / 3.0, 1.0, 1234.5678)
    private val marks = listOf(
        Mark.Line(1, aff, Argb.of(255, 1, 2, 3), 0.1, Vec2(0.0, 0.0), Vec2(1.0 / 3.0, -2.0)),
        Mark.Arrow(2, Affine.IDENTITY, Argb.WHITE, 4.0, Vec2(1.0, 2.0), Vec2(3.0, 4.0)),
        Mark.Freehand(3, Affine.mirrorX(400.0), Argb.BLACK, 2.5, listOf(Vec2(0.0, 0.0), Vec2(1.1, 2.2), Vec2(3.3, 4.4))),
        Mark.Text(4, Affine.rotateDegrees(12.5, 10.0, 10.0), 0x7F00FF00, 1.0, "quote \" slash \\ new\nline emoji 😀 tab\t", 24.0, Backing.OUTLINE),
    )
    private val doc = EditDoc(file, Geometry(1, true, -7.3, RectD(10.1, 20.2, 2990.0, 3990.0), cropAuto = false), 0.75, 0.5, marks)
    private val joinDoc = JoinDoc(
        listOf(JoinCell("c1", file, Trim(1, 2, 3, 4), FillOffset(-0.5, 1.0)), JoinCell("c2", file2)),
        JoinGrid(1, 2), GridMode.FIT, 12, Argb.of(255, 10, 20, 30), true,
    )
    private val layout = JoinLayout(
        IntSize(5000, 3000), IntSize(10000, 6000), 0.5, true,
        listOf(CellPlacement(0, "c1", IntRect(0, 0, 2500, 3000), IntRect(0, 10, 2500, 2990), RectD(1.0, 2.0, 3997.0, 2996.0))),
        listOf(IntRect(2500, 0, 5000, 3000)),
    )
    private val joinRef = SourceRef.Join(joinDoc, layout)

    @Test fun editDocRoundTripsEveryMarkKind() {
        assertEquals(doc, SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(doc)))
    }

    @Test fun doublesRoundTripBitForBit() {
        val d = SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(doc))
        val a = (d.marks[0] as Mark.Line).affine
        assertEquals(java.lang.Double.doubleToRawLongBits(0.1), java.lang.Double.doubleToRawLongBits(a.sx))
        assertEquals(java.lang.Double.doubleToRawLongBits(1e-300), java.lang.Double.doubleToRawLongBits(a.kx))
        assertEquals(java.lang.Double.doubleToRawLongBits(2.0 / 3.0), java.lang.Double.doubleToRawLongBits(a.ky))
        assertEquals(false, d.geometry.cropAuto)
    }

    @Test fun joinDocAndJoinRefRoundTrip() {
        assertEquals(joinDoc, SessionCodec.decodeJoinDoc(SessionCodec.encodeJoinDoc(joinDoc)))
        val withJoin = EditDoc.unedited(joinRef)
        assertEquals(withJoin, SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(withJoin)))
        assertEquals(joinRef, SessionCodec.decodeSourceRef(SessionCodec.encodeSourceRef(joinRef)))
    }

    @Test fun eachSourceRefAlone() {
        for (r in listOf<SourceRef>(file, file2, joinRef)) assertEquals(r, SessionCodec.decodeSourceRef(SessionCodec.encodeSourceRef(r)))
    }

    @Test fun historiesAndStateRoundTrip() {
        val h = History.restore(listOf(EditDoc.unedited(file)), doc, listOf(doc.copy(marks = emptyList())))
        assertEquals(h, SessionCodec.decodeEditHistory(SessionCodec.encodeEditHistory(h)))
        val jh = History.of(joinDoc).push(joinDoc.copy(gap = 0))
        assertEquals(jh, SessionCodec.decodeJoinHistory(SessionCodec.encodeJoinHistory(jh)))
        val state = SessionState("editor", h, jh, listOf(file, file2), mapOf("tool" to "crop", "q\"uote" to "a\\b"))
        assertEquals(state, SessionCodec.decode(SessionCodec.encode(state)))
        val empty = SessionState("home")
        assertEquals(empty, SessionCodec.decode(SessionCodec.encode(empty)))
    }

    private fun growingHistory(n: Int): History<EditDoc> {
        var d = EditDoc.unedited(file)
        var h = History.of(d)
        for (i in 1..n) {
            d = d.copy(
                geometry = d.geometry.copy(crop = RectD(0.0, 0.0, 4000.0 - i, 3000.0)),
                marks = d.marks + Mark.Freehand(i.toLong(), Affine.IDENTITY, Argb.BLACK, 2.0, List(50) { Vec2(it * 1.5, i + it * 0.25) }),
            )
            h = h.push(d)
        }
        return h
    }

    @Test fun aLongSessionGrowsLinearly() {
        val h100 = SessionCodec.encodeEditHistory(growingHistory(100))
        val h200 = SessionCodec.encodeEditHistory(growingHistory(200))
        assertEquals(growingHistory(200), SessionCodec.decodeEditHistory(h200))
        val ratio = h200.length.toDouble() / h100.length
        assertTrue("200 states are $ratio times 100 states (${h100.length} -> ${h200.length})", ratio < 2.2)
    }

    @Test fun badInputIsASessionFormatException() {
        val good = SessionCodec.encodeEditDoc(doc)
        val bad = listOf(
            good.substring(0, good.length / 2),
            good.replace("photobench-session", "other-format"),
            good.replace("\"version\":1", "\"version\":2"),
            good.replace("\"scaleX\":0.75,", ""),
            good.replace("\"scaleX\":0.75", "\"scaleX\":\"wide\""),
            good.replace("\"kind\":\"editDoc\"", "\"kind\":\"joinDoc\""),
            "", "[]", "{", "null",
        )
        for (b in bad) {
            assertThrows("input: ${b.take(60)}", SessionFormatException::class.java) { SessionCodec.decodeEditDoc(b) }
        }
        val e = assertThrows(SessionFormatException::class.java) { SessionCodec.decodeEditDoc(good.replace("\"scaleX\":0.75,", "")) }
        assertTrue(e.message!!, e.message!!.contains("scaleX"))
    }

    @Test fun fiveHundredRandomCorruptionsNeverThrowAnythingElse() {
        val good = SessionCodec.encode(SessionState("editor", History.of(doc.copy(covers = areas)).push(EditDoc.unedited(joinRef)), History.of(joinDoc), listOf(file)))
        val rnd = Random(20261217)
        val alphabet = "{}[]\",:0123456789.-eEtrufalsn \\x"
        repeat(500) { i ->
            val chars = StringBuilder(good)
            repeat(1 + rnd.nextInt(4)) {
                val at = rnd.nextInt(chars.length)
                when (rnd.nextInt(3)) {
                    0 -> chars.setCharAt(at, alphabet[rnd.nextInt(alphabet.length)])
                    1 -> chars.deleteCharAt(at)
                    else -> chars.insert(at, alphabet[rnd.nextInt(alphabet.length)])
                }
            }
            val text = if (i % 10 == 0) chars.substring(0, rnd.nextInt(chars.length)) else chars.toString()
            try {
                SessionCodec.decode(text)
            } catch (e: SessionFormatException) {
                // expected
            } catch (e: Throwable) {
                fail("corruption $i threw ${e.javaClass.name}: ${e.message}")
            }
        }
    }

    // ------------------------------------------------------------------ v1.1: circles (T00 M9)

    private val ring = Mark.Circle(5, Affine.rotateDegrees(33.3, 1.0 / 3.0, 7.0), Argb.of(200, 9, 8, 7), 0.1, 1.0 / 7.0, filled = false)
    private val disc = Mark.Circle(6, Affine.mirrorX(400.0), Argb.WHITE, 12.0, 1e-300, filled = true)

    @Test fun circlesRoundTripBitForBit() {
        for (c in listOf(ring, disc)) {
            val d = doc.copy(marks = listOf(c))
            val back = SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(d))
            assertEquals(d, back)
            val b = back.marks.single() as Mark.Circle
            assertEquals(java.lang.Double.doubleToRawLongBits(c.radius), java.lang.Double.doubleToRawLongBits(b.radius))
            assertEquals(c.filled, b.filled)
        }
        val all = doc.copy(marks = marks + ring + disc)
        assertEquals(all, SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(all)))
        val h = History.of(doc).push(all).push(all.copy(marks = all.marks.map { if (it == ring) ring.copy(radius = 2.5, filled = true) else it }))
        assertEquals(h, SessionCodec.decodeEditHistory(SessionCodec.encodeEditHistory(h)))
        val state = SessionState("editor", h, null, listOf(file))
        assertEquals(state, SessionCodec.decode(SessionCodec.encode(state)))
    }

    @Test fun aBadCircleIsASessionFormatException() {
        val good = SessionCodec.encodeEditDoc(doc.copy(marks = listOf(disc)))
        assertTrue(good, good.contains("\"type\":\"circle\""))
        val bad = listOf(
            good.replace(",\"filled\":true", ""),
            good.replace("\"radius\":1.0E-300,", ""),
            good.replace("\"radius\":1.0E-300", "\"radius\":0.0"),
            good.replace("\"radius\":1.0E-300", "\"radius\":-2.0"),
            good.replace("\"filled\":true", "\"filled\":1"),
        )
        for (b in bad) {
            assertTrue("the replacement took: $b", b != good)
            assertThrows(b, SessionFormatException::class.java) { SessionCodec.decodeEditDoc(b) }
        }
        val e = assertThrows(SessionFormatException::class.java) { SessionCodec.decodeEditDoc(bad[0]) }
        assertTrue(e.message!!, e.message!!.contains("filled"))
    }

    /** A session as version 1.0.0 wrote it (every 1.0 mark kind, a two-state history, a clean list, an extra). */
    private val v10Session =
        """{"format":"photobench-session","version":1,"kind":"state","marks":[""" +
            """{"type":"line","id":1,"affine":[1.0,0.0,10.0,0.0,1.0,20.0],"colour":-16777216,"strokeWidth":2.5,"start":[0.0,0.0],"end":[3.0,4.0]},""" +
            """{"type":"arrow","id":2,"affine":[2.0,0.0,0.0,0.0,2.0,0.0],"colour":-1,"strokeWidth":4.0,"start":[1.0,2.0],"end":[30.0,40.0]},""" +
            """{"type":"freehand","id":3,"affine":[1.0,0.0,0.0,0.0,1.0,0.0],"colour":-65536,"strokeWidth":1.5,"points":[0.0,0.0,1.5,2.5,3.0,1.0]},""" +
            """{"type":"text","id":4,"affine":[1.0,0.0,500.0,0.0,1.0,600.0],"colour":-16711936,"strokeWidth":1.0,"content":"Hi\nthere","size":24.0,"backing":"BOX"}],""" +
            """"markLists":[{"base":-1,"add":[]},{"base":-1,"add":[0,1,2,3]}],""" +
            """"sources":[{"type":"file","key":"s-20261218-0001/src-01.jpg","format":"JPEG","size":[4000,3000],"orientation":1,"displayName":"a.jpg","mimeType":"image/jpeg"}],""" +
            """"value":{"screen":"editor","editor":{"past":[""" +
            """{"source":0,"geometry":{"quarterTurns":0,"flip":false,"angleDeg":0.0,"crop":[0.0,0.0,4000.0,3000.0],"cropAuto":true},"scaleX":1.0,"scaleY":1.0,"marks":0}],""" +
            """"present":{"source":0,"geometry":{"quarterTurns":1,"flip":false,"angleDeg":2.5,"crop":[100.0,200.0,2900.0,3800.0],"cropAuto":false},"scaleX":0.5,"scaleY":0.5,"marks":1},""" +
            """"future":[]},"join":null,"clean":[0],"extras":{"tool":"markup"}}}"""

    @Test fun aSessionWrittenBy10DecodesUnchanged() {
        val src = SourceRef.File("s-20261218-0001/src-01.jpg", PictureFormat.JPEG, IntSize(4000, 3000), 1, "a.jpg", "image/jpeg")
        val opened = EditDoc.unedited(src)
        val edited = EditDoc(
            src, Geometry(1, false, 2.5, RectD(100.0, 200.0, 2900.0, 3800.0), cropAuto = false), 0.5, 0.5,
            listOf(
                Mark.Line(1, Affine(1.0, 0.0, 10.0, 0.0, 1.0, 20.0), Argb.BLACK, 2.5, Vec2(0.0, 0.0), Vec2(3.0, 4.0)),
                Mark.Arrow(2, Affine.scale(2.0), Argb.WHITE, 4.0, Vec2(1.0, 2.0), Vec2(30.0, 40.0)),
                Mark.Freehand(3, Affine.IDENTITY, Argb.of(255, 255, 0, 0), 1.5, listOf(Vec2(0.0, 0.0), Vec2(1.5, 2.5), Vec2(3.0, 1.0))),
                Mark.Text(4, Affine.translate(500.0, 600.0), Argb.of(255, 0, 255, 0), 1.0, "Hi\nthere", 24.0, Backing.BOX),
            ),
        )
        val expected = SessionState("editor", History.of(opened).push(edited), null, listOf(src), mapOf("tool" to "markup"))
        val decoded = SessionCodec.decode(v10Session)
        assertEquals(expected, decoded)
        assertEquals("opened", opened, decoded.editor!!.first)
        // 1.1 writes a session without circles byte for byte as 1.0 did.
        assertEquals(v10Session, SessionCodec.encode(expected))
    }

    // ------------------------------------------------------------------ v1.6: areas (T00 M16)

    private val lasso = Cover(1, CoverKind.FREEHAND, Vec2(1.0 / 3.0, 700.1), 0.1, 1e3 / 7, -179.9,
        listOf(Vec2(-1.0, -1.0), Vec2(1.0, 1.0 / 3.0), Vec2(-0.0, 1.0)), CoverEffect.Gaussian(1))
    private val areas = listOf(
        lasso,
        Cover(2, CoverKind.CIRCLE, Vec2(-5.0, 6.0), 12.5, 12.5, 180.0, emptyList(), CoverEffect.Pixelate(100)),
        Cover(3, CoverKind.OVAL, Vec2(100.0, 6.0), 30.0, 12.5, 0.0, emptyList(), CoverEffect.Frosted(50)),
        Cover(4, CoverKind.SQUARE, Vec2(100.0, 6.0), 30.0, 30.0, 45.0, emptyList(), CoverEffect.Solid(Argb.BLACK)),
        Cover(5, CoverKind.BAR, Vec2(100.0, 6.0), 30.0, 3.0, 12.25, emptyList(), CoverEffect.Solid(Argb.of(255, 1, 2, 3))),
        Cover(6, CoverKind.STAR, Vec2(100.0, 6.0), 30.0, 30.0, 0.0, emptyList(), CoverEffect.Gaussian(77)),
    )

    @Test fun areasRoundTripBitForBit() {
        val d = doc.copy(covers = areas)
        val back = SessionCodec.decodeEditDoc(SessionCodec.encodeEditDoc(d))
        assertEquals(d, back)
        assertEquals(java.lang.Double.doubleToRawLongBits(1e3 / 7), java.lang.Double.doubleToRawLongBits(back.covers[0].halfHeight))
        assertEquals(java.lang.Double.doubleToRawLongBits(-0.0), java.lang.Double.doubleToRawLongBits(back.covers[0].outline[2].x))
        // A history where areas come, change and go, beside documents with none.
        val h = History.of(doc).push(doc.copy(covers = areas.take(1))).push(d).push(d.copy(covers = areas.drop(1)))
            .push(d.copy(covers = listOf(lasso.copy(centre = Vec2.ZERO)) + areas.drop(1))).push(doc).push(d).undo()
        assertEquals(h, SessionCodec.decodeEditHistory(SessionCodec.encodeEditHistory(h)))
        val state = SessionState("editor", h, null, listOf(file))
        assertEquals(state, SessionCodec.decode(SessionCodec.encode(state)))
    }

    @Test fun eachAreaAndListIsWrittenOnce() {
        val a = doc.copy(covers = areas)
        val b = a.copy(scaleX = 0.25)
        val text = SessionCodec.encodeEditHistory(History.of(a).push(b).push(a.copy(covers = areas + lasso.copy(id = 9))))
        assertEquals(areas.size + 1, Regex("\"halfWidth\"").findAll(text).count())
        assertEquals("the longer list is the first plus one", 1, Regex("\"base\":0,\"add\":\\[6]").findAll(text.substringAfter("coverLists")).count())
    }

    /** A session of 1.0 to 1.5 has no area field at all: it reads back with none, and one without areas is written as it was. */
    @Test fun aSessionFromBeforeAreasHasNone() {
        assertTrue(!v10Session.contains("cover"))
        val s = SessionCodec.decode(v10Session)
        for (d in s.editor!!.past + s.editor.present) assertEquals(emptyList<Cover>(), d.covers)
        assertEquals(v10Session, SessionCodec.encode(s))
        assertTrue(!SessionCodec.encodeEditDoc(doc).contains("cover"))
    }

    @Test fun aBadAreaIsASessionFormatException() {
        val good = SessionCodec.encodeEditDoc(doc.copy(covers = listOf(areas[4], areas[0])))
        val bad = mapOf(
            good.replace("\"kind\":\"BAR\"", "\"kind\":\"HEART\"") to "covers[0].kind",
            good.replace("\"kind\":\"BAR\"", "\"kind\":\"CIRCLE\"") to "covers[0]",
            good.replace("\"halfHeight\":3.0,", "") to "covers[0].halfHeight",
            good.replace("\"halfHeight\":3.0", "\"halfHeight\":-3.0") to "covers[0]",
            good.replace("\"angle\":12.25", "\"angle\":360.0") to "covers[0]",
            good.replace("\"type\":\"solid\"", "\"type\":\"smear\"") to "covers[0].effect.type",
            good.replace("\"colour\":-16711165}", "\"colour\":7}") to "covers[0]",
            good.replace("\"strength\":1}", "\"strength\":0}") to "covers[1]",
            good.replace("\"outline\":[-1.0,-1.0,", "\"outline\":[-1.0,") to "covers[1].outline",
            good.replace("\"covers\":0", "\"covers\":7") to "value.covers",
            good.replace("\"coverLists\"", "\"otherLists\"") to "value.covers",
        )
        for ((b, field) in bad) {
            assertTrue("the replacement for $field took", b != good)
            val e = assertThrows(field, SessionFormatException::class.java) { SessionCodec.decodeEditDoc(b) }
            assertTrue("${e.message} names $field", e.message!!.contains("\"$field\""))
        }
        assertEquals(11, bad.size)
    }

    @Test fun encodeRefusesNaN() {
        // The value types refuse NaN themselves where they check; a layout's scale does not, so the codec must.
        assertThrows(IllegalArgumentException::class.java) {
            SessionCodec.encodeSourceRef(SourceRef.Join(joinDoc, layout.copy(scale = Double.NaN)))
        }
    }
}
