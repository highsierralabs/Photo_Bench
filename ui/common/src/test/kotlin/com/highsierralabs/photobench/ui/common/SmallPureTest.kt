package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Limits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Locale

class ToolPlacementTest {
    @Test fun placements() {
        assertEquals(ToolPlacement.UNDER, toolPlacement(411f, 914f))
        assertEquals(ToolPlacement.BESIDE, toolPlacement(914f, 411f))
        assertEquals(ToolPlacement.UNDER, toolPlacement(599f, 400f))
        assertEquals(ToolPlacement.BESIDE, toolPlacement(600f, 400f))
        assertEquals(ToolPlacement.UNDER, toolPlacement(600f, 600f))
        assertEquals(ToolPlacement.BESIDE, toolPlacement(1280f, 800f))
        assertEquals(ToolPlacement.UNDER, toolPlacement(800f, 1280f))
    }
}

class PickRequestTest {
    @Test fun requests() {
        assertEquals(PickRequest.Single, pickRequestFor(1, 100))
        assertEquals(PickRequest.Multiple(2), pickRequestFor(2, 100))
        assertEquals(PickRequest.Multiple(9), pickRequestFor(9, 100))
        assertEquals(PickRequest.Multiple(100), pickRequestFor(PicturePicker.NO_LIMIT, 100))
        assertEquals(PickRequest.Multiple(100), pickRequestFor(500, 100))
        assertThrows(IllegalArgumentException::class.java) { pickRequestFor(0, 100) }
    }

    @Test fun keepFirstKeepsOrder() {
        val twelve = (1..12).map { "content://x/$it" }
        assertEquals((1..9).map { "content://x/$it" }, keepFirst(twelve, 9))
        assertEquals(twelve.take(3), keepFirst(twelve.take(3), 9))
    }
}

class FormatsTest {
    @Test fun bytes() {
        assertEquals("0 bytes", Formats.bytes(0))
        assertEquals("999 bytes", Formats.bytes(999))
        assertEquals("1.00 KB", Formats.bytes(1_000))
        assertEquals("500 KB", Formats.bytes(500_000))
        assertEquals("1.94 MB", Formats.bytes(1_941_233))
        assertEquals("12.3 MB", Formats.bytes(12_345_678))
        assertEquals("1.00 MB", Formats.bytes(999_999))
        assertEquals("100 KB", Formats.bytes(99_999))
    }

    @Test fun bytesExact() {
        assertEquals("1,941,233 bytes", Formats.bytesExact(1_941_233))
        assertEquals("999 bytes", Formats.bytesExact(999))
        assertEquals("1 byte", Formats.bytesExact(1))
    }

    @Test fun dimensions() {
        assertEquals("8,160 x 6,120", Formats.dimensions(8160, 6120))
        assertEquals("8,160 x 6,120", Formats.dimensions(IntSize(8160, 6120)))
        assertEquals("640 x 480", Formats.dimensions(640, 480))
    }

    @Test fun megapixels() {
        assertEquals("50 MP", Formats.megapixels(8192, 6120))      // 50,135,040 px
        assertEquals("12 MP", Formats.megapixels(4100, 3000))      // 12,300,000 px: whole from 10 up (decision log)
        assertEquals("8.2 MP", Formats.megapixels(4100, 2000))
        assertEquals("0.3 MP", Formats.megapixels(600, 500))       // 300,000 px
        assertEquals("12 MP", Formats.megapixels(4000, 3000))
    }

    @Test fun capNotice() {
        val cap = Limits.PIXEL_CAP / 1_000_000
        assertEquals(
            "This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the $cap MP limit.",
            Formats.capNotice(IntSize(24480, 12240), IntSize(11313, 5656), CapSubject.JOIN),
        )
        assertEquals(
            "This picture is 9,600 x 7,200 (69 MP). It will be saved at 9,237 x 6,928 to stay under the $cap MP limit.",
            Formats.capNotice(IntSize(9600, 7200), IntSize(9237, 6928)),
        )
    }

    @Test fun sameTextUnderGermanLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1.94 MB", Formats.bytes(1_941_233))
            assertEquals("1,941,233 bytes", Formats.bytesExact(1_941_233))
            assertEquals("8,160 x 6,120", Formats.dimensions(8160, 6120))
            assertEquals("8.2 MP", Formats.megapixels(4100, 2000))
            assertEquals("This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit.",
                Formats.capNotice(IntSize(24480, 12240), IntSize(11313, 5656), CapSubject.JOIN))
        } finally {
            Locale.setDefault(saved)
        }
    }
}

class CoverPaletteTest {
    @Test fun blackFirstThenWhiteGreyAndTheMarkColoursAllOpaqueAndNamed() {
        assertEquals(
            listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFFD81B60)
                .map { it.toInt() },
            CoverPalette,
        )
        assertEquals(CoverPalette.size, CoverPalette.map { colourNameRes(it)!! }.toSet().size)
    }
}
