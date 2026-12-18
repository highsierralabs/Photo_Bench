package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Version 1.1 polish (stranger-2 item 11): a screen reader announced the swatches only as "Colour 3 of 8". Each swatch now
 * says which colour it is first ("Red, 3 of 8"), "selected" after that when it is, and a colour with no name keeps "Colour".
 * Read from the semantics tree, which is what TalkBack reads.
 */
@RunWith(AndroidJUnit4::class)
class ColourLabelTest {
    @get:Rule val rule = createComposeRule()

    private fun label(tag: String): String =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")

    @Test
    fun swatchesAreAnnouncedByColourName() {
        val odd = 0xFF123456.toInt()
        rule.setContent {
            PhotoBenchTheme(darkTheme = false) {
                Column(Modifier.width(400.dp)) {
                    ColourRow(MarkPalette, MarkPalette[2], {})
                    ColourRow(BackgroundPalette, null, {}, tagPrefix = "pb.bg.")
                    ColourRow(listOf(odd), odd, {}, tagPrefix = "pb.odd.")
                }
            }
        }
        rule.waitForIdle()
        val mark = listOf("White", "Black", "Red", "Orange", "Yellow", "Green", "Blue", "Pink")
        val back = listOf("White", "Black", "Grey", "Paper white", "Dark navy", "Red", "Orange", "Yellow", "Green", "Blue", "Pink")
        for (i in mark.indices) {
            val want = "${mark[i]}, ${i + 1} of ${mark.size}" + if (i == 2) ", selected" else ""
            val got = label("pb.colour.$i")
            TestReport.line("T13 colour label mark $i: $got")
            assertEquals("mark swatch $i", want, got)
        }
        for (i in back.indices) {
            val got = label("pb.bg.$i")
            TestReport.line("T13 colour label background $i: $got")
            assertEquals("background swatch $i", "${back[i]}, ${i + 1} of ${back.size}", got)
        }
        assertEquals("a colour with no name", "Colour, 1 of 1, selected", label("pb.odd.0"))
        assertEquals("every name tells its swatch from the rest of its palette", back.size, back.toSet().size)
    }
}
