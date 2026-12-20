package com.highsierralabs.photobench

import com.highsierralabs.photobench.ui.common.ColourStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.5: the words the colours choice is stored under. They are on users' phones: a rename would lose a choice. */
class ColourStylesTest {
    @Test fun theStoredWordsAreFixed() {
        assertEquals("neutral", ColourStyles.word(ColourStyle.NEUTRAL))
        assertEquals("pastel", ColourStyles.word(ColourStyle.PASTEL))
    }

    @Test fun everyStyleComesBackFromItsWord() {
        for (s in ColourStyle.entries) assertEquals(s, ColourStyles.parse(ColourStyles.word(s)))
    }

    @Test fun nothingStoredOrAnUnknownWordIsNeutral() {
        for (w in listOf(null, "", "Pastel", "PASTEL", "sepia", " pastel")) assertEquals("\"$w\"", ColourStyle.NEUTRAL, ColourStyles.parse(w))
    }
}
