package com.highsierralabs.photobench.feature.save

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetInputTest {
    @Test
    fun presetsAreDecimalBytes() {
        assertEquals(listOf(500_000L, 1_000_000L, 2_000_000L, 5_000_000L, 10_000_000L), TargetInput.presets)
        assertEquals(listOf("500 KB", "1 MB", "2 MB", "5 MB", "10 MB"), TargetInput.presets.map { TargetInput.label(it) })
    }

    @Test
    fun typedValues() {
        assertEquals(1_500_000L, TargetInput.parse("1.5", SizeUnit.MB))
        assertEquals(750_000L, TargetInput.parse("750", SizeUnit.KB))
        assertEquals(10_000L, TargetInput.parse("10", SizeUnit.KB))
        assertEquals(100_000_000L, TargetInput.parse("100", SizeUnit.MB))
        assertEquals("rounded down", 12_340L, TargetInput.parse("12.3409", SizeUnit.KB))
        assertEquals(500_000L, TargetInput.parse(".5", SizeUnit.MB))
    }

    @Test
    fun refused() {
        assertNull(TargetInput.parse("0", SizeUnit.MB))
        assertNull(TargetInput.parse("abc", SizeUnit.MB))
        assertNull(TargetInput.parse("200", SizeUnit.MB))
        assertNull(TargetInput.parse("5", SizeUnit.KB))
        assertNull(TargetInput.parse("", SizeUnit.MB))
        assertNull(TargetInput.parse(".", SizeUnit.MB))
        assertNull(TargetInput.parse("1.2.3", SizeUnit.MB))
        assertNull(TargetInput.parse("-1", SizeUnit.MB))
        assertNull(TargetInput.parse("100.000001", SizeUnit.MB))
        assertFalse(TargetInput.isAllowedText("1,5"))
        assertFalse(TargetInput.isAllowedText("1.5.1"))
        assertTrue(TargetInput.isAllowedText("1.5"))
    }

    @Test
    fun rememberedValuesShowInTheField() {
        assertEquals("1.5" to SizeUnit.MB, TargetInput.textFor(1_500_000))
        assertEquals("750" to SizeUnit.KB, TargetInput.textFor(750_000))
        assertEquals("12.345" to SizeUnit.KB, TargetInput.textFor(12_345))
        val i = SaveInputs.from(SaveSettings(targetOn = true, targetBytes = 1_500_000))
        assertNull(i.preset)
        assertEquals(1_500_000L, i.targetBytes)
        assertEquals(2_000_000L, SaveInputs.from(SaveSettings(targetBytes = 2_000_000)).preset)
    }
}
