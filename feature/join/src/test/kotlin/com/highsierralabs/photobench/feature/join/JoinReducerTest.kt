package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layoutsFor
import com.highsierralabs.photobench.core.model.FillOffset
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinReducerTest {
    private val four = TestDocs.doc(4, JoinGrid(2, 2))
    private fun ids(d: JoinDoc) = d.cells.map { it.id }

    /** Applying then undoing restores the previous value exactly. */
    private fun undoable(before: JoinDoc, after: JoinDoc) {
        assertNotEquals("the action changed nothing", before, after)
        val h = History.of(before).push(after)
        assertEquals(before, h.undo().present)
        assertEquals(after, h.undo().redo().present)
    }

    @Test
    fun moveShiftsTheOnesBetween() {
        val d = JoinReducer.move(four, 0, 2)
        assertEquals(listOf("c2", "c3", "c1", "c4"), ids(d))
        assertEquals(listOf("c4", "c1", "c2", "c3"), ids(JoinReducer.move(four, 3, 0)))
        assertSame(four, JoinReducer.move(four, 1, 1))
        undoable(four, d)
    }

    @Test
    fun swapExchangesTwo() {
        val d = JoinReducer.swap(four, 1, 3)
        assertEquals(listOf("c1", "c4", "c3", "c2"), ids(d))
        undoable(four, d)
    }

    @Test
    fun addAppendsWithNewIdsAndSwitchesLayout() {
        val r = JoinReducer.add(four, listOf(TestDocs.ref(10, 300, 300)))
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), ids(r.doc))
        assertEquals("2x2 no longer fits 5", layoutsFor(5).first(), r.doc.grid)
        assertEquals(layoutsFor(5).first(), r.layoutSwitchedTo)
        undoable(four, r.doc)
        // The same picture twice gets two ids.
        val twice = JoinReducer.add(four, listOf(TestDocs.ref(10, 300, 300), TestDocs.ref(10, 300, 300)))
        assertEquals(6, twice.doc.cells.map { it.id }.toSet().size)
        // A grid still offered stays.
        val three = TestDocs.doc(3, JoinGrid(2, 2))
        val r4 = JoinReducer.add(three, listOf(TestDocs.ref(11, 300, 300)))
        assertEquals(JoinGrid(2, 2), r4.doc.grid)
        assertNull(r4.layoutSwitchedTo)
    }

    @Test
    fun addDisabledAtNine() {
        val nine = TestDocs.doc(9, JoinGrid(3, 3))
        assertFalse(JoinReducer.canAdd(nine))
        // J-6: a disabled Add says why.
        assertEquals("9 pictures is the most", JoinReducer.addLimitNote(nine))
        assertNull(JoinReducer.addLimitNote(TestDocs.doc(8, JoinGrid(3, 3))))
        assertSame(nine, JoinReducer.add(nine, listOf(TestDocs.ref(20, 10, 10))).doc)
        val eight = TestDocs.doc(8, JoinGrid(3, 3))
        assertEquals(9, JoinReducer.add(eight, (0 until 4).map { TestDocs.ref(30 + it, 10, 10) }).doc.cells.size)
    }

    @Test
    fun removeDisabledAtTwo() {
        val two = TestDocs.doc(2, JoinGrid(1, 2))
        assertFalse(JoinReducer.canRemove(two))
        assertSame(two, JoinReducer.remove(two, 0).doc)
        val r = JoinReducer.remove(four, 1)
        assertEquals(listOf("c1", "c3", "c4"), ids(r.doc))
        assertNull("2x2 is offered for 3", r.layoutSwitchedTo)
        undoable(four, r.doc)
        val five = TestDocs.doc(5, JoinGrid(2, 3))
        val r2 = JoinReducer.remove(JoinReducer.remove(five, 0).doc, 0)
        assertEquals(3, r2.doc.cells.size)
        // v1.1 fixes (R3): 2x3 is not offered for 3, and a grid stays a grid: 2x2 (it was the first offered, a row of 3).
        assertEquals(JoinGrid(2, 2), r2.layoutSwitchedTo)
    }

    @Test
    fun replaceKeepsThePlaceAndResetsTrims() {
        val trimmed = JoinReducer.applyTrims(four, mapOf(2 to Trim(5, 6, 7, 8))).let {
            it.copy(cells = it.cells.toMutableList().also { c -> c[2] = c[2].copy(fill = FillOffset(0.5, -0.5)) })
        }
        val d = JoinReducer.replace(trimmed, 2, TestDocs.ref(40, 333, 222))
        assertEquals(4, d.cells.size)
        assertEquals("s-test/src-40.jpg", d.cells[2].source.key)
        assertEquals(Trim(), d.cells[2].trim)
        assertEquals(FillOffset(), d.cells[2].fill)
        assertFalse("a new id", d.cells[2].id in ids(trimmed))
        assertEquals(ids(trimmed).filterIndexed { i, _ -> i != 2 }, ids(d).filterIndexed { i, _ -> i != 2 })
        undoable(trimmed, d)
    }

    @Test
    fun layoutOnlyFromOffered() {
        assertSame(four, JoinReducer.setLayout(four, JoinGrid(3, 3)))
        val d = JoinReducer.setLayout(four, JoinGrid(1, 4))
        assertEquals(JoinGrid(1, 4), d.grid)
        undoable(four, d)
    }

    @Test
    fun modeGapBackgroundBorder() {
        undoable(four, JoinReducer.setMode(four, GridMode.TIGHT))
        undoable(four, JoinReducer.setGap(four, 40))
        assertEquals(Limits.JOIN_MAX_GAP, JoinReducer.setGap(four, 5000).gap)
        assertEquals(0, JoinReducer.setGap(four, -3).gap)
        undoable(four, JoinReducer.setBackground(four, 0xFF000000.toInt()))
        undoable(four, JoinReducer.setBorder(four, true))
    }

    @Test
    fun trimsBandsAndResetCrop() {
        val d = JoinReducer.applyTrims(four, mapOf(0 to Trim(1, 2, 3, 4), 9 to Trim(9, 9, 9, 9)))
        assertEquals(Trim(1, 2, 3, 4), d.cells[0].trim)
        undoable(four, d)
        val b = JoinReducer.applyBands(d, mapOf(0 to mapOf(Edge.RIGHT to 10, Edge.TOP to 5)))
        assertEquals(Trim(1, 7, 13, 4), b.cells[0].trim)
        undoable(d, b)
        // Bands never leave less than one px.
        val huge = JoinReducer.applyBands(four, mapOf(0 to mapOf(Edge.LEFT to 5000, Edge.RIGHT to 5000)))
        assertTrue(huge.cells[0].trim.left + huge.cells[0].trim.right <= 1199)
        val reset = JoinReducer.resetCrop(b, 0)
        assertEquals(Trim(), reset.cells[0].trim)
        undoable(b, reset)
    }

    /** J-3: a layout with empty slots starts tight; the user can still choose fill or fit; a restored doc keeps its mode. */
    @Test
    fun layoutWithEmptySlotsStartsTight() {
        // What JoinStart builds: the first layout for n, in its default mode.
        for (n in 2..9) {
            val g = layoutsFor(n).first()
            val empty = JoinReducer.hasModes(g) && n < g.rows * g.cols
            assertEquals("$n pictures in ${JoinReducer.layoutName(g)}", if (empty) GridMode.TIGHT else GridMode.FILL, JoinReducer.defaultMode(g, n))
        }
        assertEquals(GridMode.TIGHT, JoinReducer.defaultMode(JoinGrid(3, 3), 7))
        assertEquals(GridMode.FILL, JoinReducer.defaultMode(JoinGrid(2, 2), 4))
        // Adding a fifth to a 2x2 switches to 2x3 with an empty slot: tight.
        val five = JoinReducer.add(four, listOf(TestDocs.ref(10, 300, 300))).doc
        assertEquals(JoinGrid(2, 3), five.grid)
        assertEquals(GridMode.TIGHT, five.mode)
        // The user chooses fill there: a sixth (no empty slot) keeps fill; removing back to five opens a new empty slot, so
        // the default applies again.
        val chosen = JoinReducer.setMode(five, GridMode.FILL)
        assertEquals(GridMode.FILL, chosen.mode)
        val six = JoinReducer.add(chosen, listOf(TestDocs.ref(11, 300, 300))).doc
        assertEquals(GridMode.FILL, six.mode)
        assertEquals(GridMode.TIGHT, JoinReducer.remove(six, 0).doc.mode)
        // Seven to eight in a 3x3 (both with empty slots, same grid): the user's fill stays.
        val sevenFill = TestDocs.doc(7, JoinGrid(3, 3), GridMode.FILL)
        assertEquals(GridMode.FILL, JoinReducer.add(sevenFill, listOf(TestDocs.ref(12, 300, 300))).doc.mode)
        // A tight that was the default goes back to fill when the slots fill up (8 -> 9), and fit is kept.
        val eightTight = TestDocs.doc(8, JoinGrid(3, 3), GridMode.TIGHT)
        assertEquals(GridMode.FILL, JoinReducer.add(eightTight, listOf(TestDocs.ref(13, 300, 300))).doc.mode)
        val eightFit = TestDocs.doc(8, JoinGrid(3, 3), GridMode.FIT)
        assertEquals(GridMode.FIT, JoinReducer.add(eightFit, listOf(TestDocs.ref(14, 300, 300))).doc.mode)
        // Choosing a layout with empty slots (4 in 2x3) makes it tight; back to 2x2 (full) is fill again.
        val wide = JoinReducer.setLayout(four, JoinGrid(2, 3))
        assertEquals(GridMode.TIGHT, wide.mode)
        assertEquals(GridMode.FILL, JoinReducer.setLayout(wide, JoinGrid(2, 2)).mode)
        undoable(four, wide)
        // A doc saved before J-3 (7 in a 3x3 fill, restored from disk) keeps its mode: nothing but a change of grid or
        // count touches the mode, and History.of does not.
        val restored = History.of(sevenFill)
        assertEquals(GridMode.FILL, restored.present.mode)
        for (d in listOf(
            JoinReducer.move(sevenFill, 0, 3), JoinReducer.swap(sevenFill, 1, 2), JoinReducer.setGap(sevenFill, 40),
            JoinReducer.setBorder(sevenFill, true), JoinReducer.setBackground(sevenFill, 0xFF000000.toInt()),
            JoinReducer.replace(sevenFill, 0, TestDocs.ref(15, 300, 300)), JoinReducer.resetCrop(sevenFill, 0),
            JoinReducer.setLayout(sevenFill, JoinGrid(3, 3)),
        )) assertEquals(GridMode.FILL, d.mode)
    }

    /** v1.1 fixes, R3 (stranger report 2, item 1.2): a count change keeps the user's layout family where one is offered. */
    @Test
    fun countChangeKeepsTheFamily() {
        val col3 = TestDocs.doc(3, JoinGrid(3, 1))
        val col2 = JoinReducer.remove(col3, 1)
        assertEquals("a column of 3 less one is a column of 2", JoinGrid(2, 1), col2.doc.grid)
        assertNull("no note: the family is kept", col2.layoutSwitchedTo)
        val back = JoinReducer.add(col2.doc, listOf(TestDocs.ref(20, 300, 300)))
        assertEquals("a column of 2 plus one is a column of 3", JoinGrid(3, 1), back.doc.grid)
        assertNull(back.layoutSwitchedTo)
        val row3 = JoinReducer.add(TestDocs.doc(2, JoinGrid(1, 2)), listOf(TestDocs.ref(21, 300, 300)))
        assertEquals(JoinGrid(1, 3), row3.doc.grid)
        assertEquals(JoinGrid(1, 2), JoinReducer.remove(row3.doc, 0).doc.grid)
        // A grid stays a grid: 3x3 with 7, less one, is the first grid for 6; 2x3 with 4, less one, is 2x2.
        val six = JoinReducer.remove(TestDocs.doc(7, JoinGrid(3, 3), GridMode.TIGHT), 0)
        assertEquals(JoinGrid(2, 3), six.doc.grid)
        assertEquals(JoinGrid(2, 3), six.layoutSwitchedTo)
        assertEquals(JoinGrid(2, 2), JoinReducer.remove(TestDocs.doc(4, JoinGrid(2, 3), GridMode.TIGHT), 0).doc.grid)
        // No layout of the family for the new count: the first offered, with the note. A column of 4 plus one: 2x3.
        val five = JoinReducer.add(TestDocs.doc(4, JoinGrid(4, 1)), listOf(TestDocs.ref(22, 300, 300)))
        assertEquals(layoutsFor(5).first(), five.doc.grid)
        assertEquals(layoutsFor(5).first(), five.layoutSwitchedTo)
        // A 2x2 of 3 less one: no grid for 2, so a row (the first for 2), said in the note.
        val two = JoinReducer.remove(TestDocs.doc(3, JoinGrid(2, 2)), 0)
        assertEquals(JoinGrid(1, 2), two.doc.grid)
        assertEquals(JoinGrid(1, 2), two.layoutSwitchedTo)
    }

    @Test
    fun gapMaximumAndText() {
        val m = JoinReducer.maxGap(four)
        assertTrue(m in 64..Limits.JOIN_MAX_GAP)
        assertEquals("1.2% (96 px)", gapText(96, 8000))
        assertEquals("0.0% (0 px)", gapText(0, 8000))
    }
}
