package com.highsierralabs.photobench.feature.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanItemTest {
    private fun item(i: Int, name: String?, kind: ItemKind = ItemKind.LOSSLESS) =
        CleanItem(i, "Picture ${i + 1}", ItemInfo(name, kind), false, RunState.Idle)

    @Test
    fun aBareNumberIsShownAsPictureN() {
        // C-2: the Photo Picker gives "277.jpg"; the list says "Picture 1" (the thumbnail tells which).
        assertEquals("Picture 1", item(0, "277.jpg").name)
        assertEquals("Picture 3", item(2, null).name)
        assertEquals("PXL_20261201_123456789.jpg", item(1, "PXL_20261201_123456789.jpg").name)
        assertEquals("IMG_1234.jpg", item(0, "IMG_1234.jpg").name)
    }

    @Test
    fun theNameNoticeShowsWhenACopyKeepsARealName() {
        // C-3: only when at least one picture that will be copied has a real name.
        assertFalse(CleanUiState(listOf(item(0, "277.jpg"), item(1, "278.jpg"))).anyRealName)
        assertTrue(CleanUiState(listOf(item(0, "277.jpg"), item(1, "IMG_1.jpg"))).anyRealName)
        // A picture that will be skipped keeps no name anywhere.
        assertFalse(CleanUiState(listOf(item(0, "277.jpg"), item(1, "notes.gif", ItemKind.UNSUPPORTED))).anyRealName)
        assertTrue(CleanUiState(listOf(item(0, "IMG_0001.HEIC", ItemKind.HEIC))).anyRealName)
    }
}
