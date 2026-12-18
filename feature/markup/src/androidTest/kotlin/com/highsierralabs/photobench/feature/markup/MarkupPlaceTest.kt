package com.highsierralabs.photobench.feature.markup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.testing.ui.MultiTouch
import com.highsierralabs.photobench.ui.common.MarkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-5 (1 of 3): each kind placed through the UI. Arrow green, a drag; Line blue, a drag; Draw magenta, a slow zigzag of many
 * moves; Text red, a tap, "Hi", Done. After each, exactly one new history entry and the colour on the screen where the mark
 * was drawn. Then a line drag cut off by a second finger: no entry and no new blue pixels. Planted fault: the line kind's
 * release cancels its proposal instead of committing it.
 */
@RunWith(AndroidJUnit4::class)
class MarkupPlaceTest {
    @Test
    fun eachKindPlacedThroughTheUi() {
        Dev.launch().use { sc ->
            var h = Dev.history(sc)
            assertEquals(1, h)
            fun oneMore(what: String) {
                val now = Dev.history(sc)
                assertEquals("$what: one history entry", h + 1, now)
                h = now
            }
            fun seen(what: String, colour: Int, at: Vec2, min: Int = 40) {
                val n = Dev.countOnScreen(colour, Dev.rectAround(at, 40.0))
                TestReport.line("T06 place $what: $n pixels of its colour round $at")
                assertTrue("$what: its colour is not on the screen where it was drawn ($n px)", n >= min)
            }

            // Arrow, green.
            Dev.tapTag(MarkupTags.kind(MarkKind.ARROW))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.GREEN_I)
            val a0 = Dev.inPicture(sc, 0.15, 0.2)
            val a1 = Dev.inPicture(sc, 0.45, 0.35)
            InputInjector.drag(listOf(a0, a1), 400, 60)
            Dev.settle()
            oneMore("arrow")
            seen("arrow", MarkPalette[Dev.GREEN_I], (a0 + a1) * 0.5)

            // Line, blue.
            Dev.tapTag(MarkupTags.kind(MarkKind.LINE))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.BLUE_I)
            val l0 = Dev.inPicture(sc, 0.55, 0.15)
            val l1 = Dev.inPicture(sc, 0.9, 0.4)
            InputInjector.drag(listOf(l0, l1), 400, 60)
            Dev.settle()
            oneMore("line")
            seen("line", MarkPalette[Dev.BLUE_I], (l0 + l1) * 0.5)

            // Draw, magenta: a slow zigzag of many moves.
            Dev.tapTag(MarkupTags.kind(MarkKind.FREEHAND))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.MAGENTA_I)
            val zig = (0..8).map { i -> Dev.inPicture(sc, 0.1 + i * 0.05, if (i % 2 == 0) 0.6 else 0.8) }
            InputInjector.drag(zig, 1800, 60)
            Dev.settle()
            oneMore("freehand")
            val f = Dev.onMain(sc) { it.session.committed.marks.last() }
            assertTrue("the stroke is a freehand mark", f is Mark.Freehand)
            seen("freehand", MarkPalette[Dev.MAGENTA_I], zig[4])

            // Text, red: a tap, "Hi", Done.
            Dev.tapTag(MarkupTags.kind(MarkKind.TEXT))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.RED_I)
            // Pre-review fix M-1: a tap on the backdrop below the picture places nothing.
            Dev.tapAt(Dev.inPicture(sc, 0.5, 1.0) + Vec2(0.0, 60.0))
            assertEquals("a tap off the picture began a text", null, Dev.onMain(sc) { it.session.proposal })
            assertEquals(h, Dev.history(sc))
            val t = Dev.inPicture(sc, 0.7, 0.75)
            Dev.tapAt(t)
            assertEquals("a tap begins a text, not a history entry", h, Dev.history(sc))
            Dev.find(MarkupTags.TEXT).text = "Hi"
            Dev.settle()
            assertEquals("typing proposes, it does not commit", h, Dev.history(sc))
            Dev.tapTag(MarkupTags.DONE)
            Dev.settle()
            oneMore("text")
            val tm = Dev.onMain(sc) { it.session.committed.marks.last() }
            assertTrue(tm is Mark.Text && tm.content == "Hi")
            // The picture moves back when the text controls close: read where the text is now.
            seen("text", MarkPalette[Dev.RED_I], Dev.markOnWindow(sc, tm), min = 20)

            // A line cut off by a second finger: nothing committed, no new blue.
            Dev.tapTag(MarkupTags.kind(MarkKind.LINE))
            Dev.tapTag(MarkupTags.COLOUR_PREFIX + Dev.BLUE_I)
            val blueBefore = Dev.countOnScreen(MarkPalette[Dev.BLUE_I])
            val c0 = Dev.inPicture(sc, 0.2, 0.45)
            val c1 = Dev.inPicture(sc, 0.4, 0.5)
            val dx = Vec2(120.0, 0.0)
            val b0 = Dev.inPicture(sc, 0.6, 0.5)
            MultiTouch.dragThenSecondFinger(c0, c1, b0, c1 + dx, b0 + dx, 300, 300)
            Dev.settle()
            Dev.onMain(sc) { it.viewport.fit() }
            Dev.settle()
            assertEquals("a cut-off line committed", h, Dev.history(sc))
            assertEquals("a cut-off line left its proposal", null, Dev.onMain(sc) { it.session.proposal })
            val blueAfter = Dev.countOnScreen(MarkPalette[Dev.BLUE_I])
            TestReport.line("T06 place second finger: blue before $blueBefore, after $blueAfter")
            assertTrue("blue pixels appeared ($blueBefore -> $blueAfter)", blueAfter <= blueBefore + 20)
            assertEquals(4, Dev.onMain(sc) { it.session.committed.marks.size })
        }
    }
}
