package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Pixels
import com.highsierralabs.photobench.core.model.Trim
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R6 (JN-7): in fill mode a band wholly outside the part of the picture a cell shows is neither offered nor applied. */
class HiddenMarginTest {
    private fun join(firstW: Int, firstH: Int): JoinDoc = JoinDoc(
        listOf(
            JoinCell("c1", TestDocs.ref(0, firstW, firstH)),
            JoinCell("c2", TestDocs.ref(1, 400, 400)),
            JoinCell("c3", TestDocs.ref(2, 400, 400)),
            JoinCell("c4", TestDocs.ref(3, 400, 400)),
        ),
        JoinGrid(2, 2), GridMode.FILL,
    )

    private fun grids(doc: JoinDoc, first: Pixels): Map<String, Pixels> =
        doc.cells.mapIndexed { i, c -> c.id to if (i == 0) first else TestPictures.noise(400, 400) }.toMap()

    private suspend fun applyAll(doc: JoinDoc, grids: Map<String, Pixels>, bands: List<FoundBand>): JoinDoc {
        val byKey = doc.cells.associate { it.source.key to grids.getValue(it.id) }
        val found = EmptySpaceFinder.refine(doc, bands, Limits.EMPTY_TOLERANCE, load = { ref, r -> TestPictures.crop(byKey.getValue(ref.key), r) })
        return JoinReducer.applyBands(doc, found)
    }

    @Test
    fun aMarginOutsideTheFillWindowIsNotOfferedNorApplied() = runTest {
        val doc = join(400, 100)
        val g = grids(doc, TestPictures.noise(400, 100, whiteFrom = 300))
        val l = layout(doc)
        val src = l.cells.first { it.index == 0 }.src
        assertTrue("precondition: the shown part ends before the margin, src=$src", src.right <= 300.0)
        val bands = EmptySpaceFinder.detect(doc, l, g, Limits.EMPTY_TOLERANCE)
        assertTrue("a band no one can see is offered: $bands", bands.none { it.cell == 0 && it.edge == Edge.RIGHT })
        assertEquals("No blank margins found at sensitivity ${Limits.EMPTY_TOLERANCE}.", EmptySpaceFinder.summary(doc, l, bands, Limits.EMPTY_TOLERANCE))
        assertEquals(Trim(), applyAll(doc, g, bands).cells[0].trim)
    }

    @Test
    fun aPartlyVisibleMarginStaysAsItWas() = runTest {
        val doc = join(400, 100)
        val g = grids(doc, TestPictures.noise(400, 100, whiteFrom = 200))
        val l = layout(doc)
        val src = l.cells.first { it.index == 0 }.src
        assertTrue("precondition: the shown part reaches into the margin, src=$src", src.right > 200.0 && src.left < 200.0)
        val bands = EmptySpaceFinder.detect(doc, l, g, Limits.EMPTY_TOLERANCE)
        val b = bands.single { it.cell == 0 && it.edge == Edge.RIGHT }
        assertEquals(200, b.sourcePx)
        assertEquals(200, applyAll(doc, g, bands).cells[0].trim.right)
    }
}
