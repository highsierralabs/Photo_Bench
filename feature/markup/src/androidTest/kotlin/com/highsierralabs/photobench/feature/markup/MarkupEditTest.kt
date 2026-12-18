package com.highsierralabs.photobench.feature.markup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Backing
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.ui.ToolTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-5 (2 of 3): select, move, restyle, edit and delete through the UI. From a document with a line and an arrow crossing
 * (the arrow on top) and a text: a tap on the crossing selects the arrow (the selection outline round it); a 200 px drag
 * moves it (its colour at the new place, not the old); blue recolours it; the 16 dp preset thickens it; the text edited to
 * "Hello world" widens; Box puts contrast-colour pixels round it; the line deleted is gone and an undo brings it back. Each
 * action exactly one history entry. Planted fault: the hit-test returns the bottom-most mark (the line moves instead).
 */
@RunWith(AndroidJUnit4::class)
class MarkupEditTest {
    private val orange = 0xFFFB8C00.toInt()
    private val green = 0xFF43A047.toInt()
    private val blue = 0xFF1E88E5.toInt()
    private val red = 0xFFE53935.toInt()
    private val boxGrey = 0xFFDBDBDB.toInt() // white at 72% over the neutral picture

    @Test
    fun selectMoveRestyleEditDelete() {
        Dev.launch().use { sc ->
            // The document: a line, an arrow crossing it at its middle, a text; 4 dp strokes, the text 28 dp, no backing.
            val ids = Dev.onMain(sc) { st ->
                val d = st.session.committed
                val o = d.outputPixelSize()
                val w = o.width.toDouble()
                val h = o.height.toDouble()
                val s = SizeConversion.sourcePerScreen(st.sourceToScreen)
                val px = Dev.instr.targetContext.resources.displayMetrics.density.toDouble()
                val sw = 4 * px * s
                val line = Mark.Line(1, HostMarks.place(d, Vec2(0.15 * w, 0.3 * h)), orange, sw, Vec2.ZERO, Vec2(0.4 * w, 0.4 * h))
                val arrow = Mark.Arrow(2, HostMarks.place(d, Vec2(0.15 * w, 0.7 * h)), green, sw, Vec2.ZERO, Vec2(0.4 * w, -0.4 * h))
                val text = Mark.Text(3, HostMarks.place(d, Vec2(0.75 * w, 0.3 * h)), red, 1.0, "Hi", 28 * px * s, Backing.NONE)
                st.commitDirect(d.copy(marks = listOf(line, arrow, text)))
                listOf(line.id, arrow.id, text.id)
            }
            Dev.settle()
            var h = Dev.history(sc)
            fun oneMore(what: String) {
                val now = Dev.history(sc)
                assertEquals("$what: one history entry", h + 1, now)
                h = now
            }
            fun mark(id: Long): Mark = Dev.onMain(sc) { Dev.mark(it, id) } ?: throw AssertionError("mark $id is not in the document")
            fun mid(m: Mark): Vec2 = when (m) {
                is Mark.Line -> Dev.markOnWindow(sc, m, (m.start + m.end) * 0.5)
                is Mark.Arrow -> Dev.markOnWindow(sc, m, (m.start + m.end) * 0.5)
                is Mark.Text, is Mark.Freehand, is Mark.Circle -> Dev.markOnWindow(sc, m)
            }
            fun near(c: Int, at: Vec2, r: Double = 30.0) = Dev.countOnScreen(c, Dev.rectAround(at, r))

            // A tap on the crossing selects the arrow, the topmost.
            val crossing = mid(mark(ids[1]))
            Dev.tapAt(crossing)
            assertEquals("the tap on the crossing did not select the arrow", ids[1], Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            val sel = Dev.find(MarkupTags.SELECTION).visibleBounds
            assertTrue("the selection outline is not round the arrow: $sel", sel.contains(crossing.x.toInt(), crossing.y.toInt()) && sel.width() > 100)
            assertEquals("a selection is not an entry", h, Dev.history(sc))

            // A 200 px drag moves it: green at the new place, not the old.
            val from = mid(mark(ids[1]))
            assertEquals("selecting moved the picture", crossing.y, from.y, 1.0)
            InputInjector.drag(listOf(from, from + Vec2(100.0, 0.0), from + Vec2(200.0, 0.0)), 500, 60)
            Dev.settle()
            oneMore("move")
            assertEquals("the drag drew a mark instead of moving the arrow", 3, Dev.onMain(sc) { it.session.committed.marks.size })
            val moved = mid(mark(ids[1]))
            assertEquals(from.x + 200, moved.x, 3.0)
            val gNew = near(green, moved)
            val gOld = near(green, from)
            TestReport.line("T06 edit move: green at the new place $gNew, at the old $gOld")
            assertTrue("the arrow is not at its new place ($gNew)", gNew > 40)
            assertTrue("green is left at the old place ($gOld)", gOld < 5)
            assertTrue("the line moved instead", near(orange, from) > 40)

            // Blue recolours it.
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.BLUE_I)
            oneMore("colour")
            val bThin = Dev.countOnScreen(blue)
            assertTrue("the arrow is not blue ($bThin)", near(blue, moved) > 40 && near(green, moved) < 5)

            // 16 dp thickens it.
            Dev.tapTag(MarkupTags.WIDTH + ".preset.4")
            oneMore("width")
            val bThick = Dev.countOnScreen(blue)
            TestReport.line("T06 edit width: blue $bThin -> $bThick")
            assertTrue("the width did not grow ($bThin -> $bThick)", bThick > bThin * 2)

            // Tap the text, set "Hello world", Done: it widens.
            Dev.tapAt(mid(mark(ids[2])))
            assertEquals(ids[2], Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            fun redWidth(): Int {
                val b = Screen.capture()
                try {
                    return PixelProbe.boundsOf(b, red, 40, Dev.rectAround(mid(mark(ids[2])), 400.0))?.width ?: 0
                } finally {
                    b.recycle()
                }
            }
            val w0 = redWidth()
            Dev.find(MarkupTags.TEXT).text = "Hello world"
            Dev.settle()
            Dev.tapTag(MarkupTags.DONE)
            Dev.settle(700)
            oneMore("edit")
            assertEquals("Hello world", (mark(ids[2]) as Mark.Text).content)
            val w1 = redWidth()
            TestReport.line("T06 edit text: red width $w0 -> $w1")
            assertTrue("the text did not widen ($w0 -> $w1)", w1 > w0 * 2)

            // Box: contrast-colour pixels round it.
            val g0 = near(boxGrey, mid(mark(ids[2])), 150.0)
            Dev.tapAt(mid(mark(ids[2])))
            Dev.tapTag(MarkupTags.backing(Backing.BOX))
            oneMore("box")
            val g1 = near(boxGrey, mid(mark(ids[2])), 150.0)
            TestReport.line("T06 edit box: box-grey pixels $g0 -> $g1")
            assertTrue("no box round the text ($g0 -> $g1)", g1 > g0 + 1000)
            Dev.tapTag(MarkupTags.DONE)

            // Select the line, Delete: gone; Undo: back.
            val lineAt = Dev.markOnWindow(sc, mark(ids[0]), (mark(ids[0]) as Mark.Line).end * 0.2)
            Dev.tapAt(lineAt)
            assertEquals(ids[0], Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
            Dev.tapTag(MarkupTags.DELETE)
            oneMore("delete")
            assertNull(Dev.onMain(sc) { Dev.mark(it, ids[0]) })
            assertTrue("the line is still on the screen", near(orange, lineAt) < 5)
            Dev.tapTag(ToolTestTags.UNDO)
            Dev.settle()
            assertNotNull("undo did not bring the line back", Dev.onMain(sc) { Dev.mark(it, ids[0]) })
            assertTrue("the line is not back on the screen", near(orange, lineAt) > 40)
            assertNull("the selection survived the undo of its deletion", Dev.onMain(sc) { MarkupProbe.session!!.interaction.state.selectedId })
        }
    }
}
