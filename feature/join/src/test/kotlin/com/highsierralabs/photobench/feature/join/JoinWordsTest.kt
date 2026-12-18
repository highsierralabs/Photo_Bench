package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.JoinGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T07's fixes before review: the panel's words (J-5) and the one-shot message (J-4). */
class JoinWordsTest {
    @Test
    fun emptySpacePanelSaysWhatAPersonSees() {
        val doc = TestDocs.doc(3, JoinGrid(1, 3))
        val l = layout(doc)
        val bands = listOf(
            FoundBand(0, Edge.RIGHT, 3, 0.5, 6),
            FoundBand(1, Edge.LEFT, 2, 0.5, 4),
            FoundBand(1, Edge.RIGHT, 2, 0.5, 4),
        )
        assertEquals("Blank margins found at 2 joins.", EmptySpaceFinder.summary(doc, l, bands, 12))
        assertEquals("Blank margins found at 1 join.", EmptySpaceFinder.summary(doc, l, bands.take(1), 12))
        assertEquals("No blank margins found at sensitivity 20.", EmptySpaceFinder.summary(doc, l, emptyList(), 20))
        assertEquals("Tap a join to trim only that one.", EmptySpaceFinder.seamHint(chosen = false))
        assertEquals("One join chosen.", EmptySpaceFinder.seamHint(chosen = true))
        assertTrue(EmptySpaceFinder.SCOPE_NOTE.contains("between pictures") && EmptySpaceFinder.SCOPE_NOTE.contains("not the outer edges"))
        for (s in listOf(EmptySpaceFinder.summary(doc, l, bands, 12), EmptySpaceFinder.seamHint(false))) {
            assertTrue("no jargon in '$s'", listOf("band", "seam", "tolerance").none { s.lowercase().contains(it) })
        }
    }

    @Test
    fun aMessageIsShownOnce() {
        val m = MessageSlot()
        val id0 = m.id
        m.say("Layout changed to 2 x 3 for 5 pictures")
        assertEquals(id0 + 1, m.id)
        assertEquals("Layout changed to 2 x 3 for 5 pictures", m.take())
        // The screen comes back from the editor: its effect runs again with the same id and finds nothing.
        assertNull(m.take())
        // The same text twice is two messages.
        m.say("A join needs at least two pictures")
        m.say("A join needs at least two pictures")
        assertEquals(id0 + 3, m.id)
        assertEquals("A join needs at least two pictures", m.take())
        assertNull(m.take())
    }
}
