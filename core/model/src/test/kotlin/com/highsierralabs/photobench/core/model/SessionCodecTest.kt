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
        val good = SessionCodec.encode(SessionState("editor", History.of(doc).push(EditDoc.unedited(joinRef)), History.of(joinDoc), listOf(file)))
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

    @Test fun encodeRefusesNaN() {
        // The value types refuse NaN themselves where they check; a layout's scale does not, so the codec must.
        assertThrows(IllegalArgumentException::class.java) {
            SessionCodec.encodeSourceRef(SourceRef.Join(joinDoc, layout.copy(scale = Double.NaN)))
        }
    }
}
