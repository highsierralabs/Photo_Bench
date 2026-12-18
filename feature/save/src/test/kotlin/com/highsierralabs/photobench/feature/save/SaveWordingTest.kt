package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.core.model.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class SaveWordingTest {
    @Test
    fun theDownscaleOfferSaysWhy() {
        // S-3: "it fits at quality 80" alone gave no reason for the smaller size.
        assertEquals(
            "Scaled to 974 x 649 it fits at quality 80: 49.3 KB (49,267 bytes). A smaller picture at good quality.",
            SaveWording.offer(IntSize(974, 649), 80, 49_267),
        )
        // The device cases still read the dimensions, quality and bytes from it.
        val m = SaveCaseRegex.OFFER.find(SaveWording.offer(IntSize(8400, 6300), null, 1_970_001))!!
        assertEquals(listOf("8,400", "6,300", "80", "1,970,001"), m.groupValues.drop(1))
    }
}

/** The device cases' pattern for the offer line (SaveCaseSupport.OFFER), kept equal by hand. */
private object SaveCaseRegex {
    val OFFER = Regex("""Scaled to ([\d,]+) x ([\d,]+) it fits at quality (\d+): .+ \(([\d,]+) bytes\)\.""")
}
