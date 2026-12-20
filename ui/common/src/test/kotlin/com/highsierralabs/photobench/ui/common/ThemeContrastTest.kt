package com.highsierralabs.photobench.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Every on-colour pair of all four schemes (neutral and pastel, light and dark) at least 4.5:1 (WCAG 2 relative luminance,
 * computed here from the ARGB values the theme uses).
 */
class ThemeContrastTest {
    private val schemes = listOf(
        "light" to BenchPalette.Light, "dark" to BenchPalette.Dark,
        "pastel light" to BenchPalette.PastelLight, "pastel dark" to BenchPalette.PastelDark,
    )

    private fun channel(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(argb: Int): Double =
        0.2126 * channel((argb ushr 16) and 0xFF) + 0.7152 * channel((argb ushr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)

    private fun ratio(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** The largest difference between two of a colour's channels: 0 for a grey. */
    private fun spread(c: Int): Int {
        val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
        return max(r, max(g, b)) - min(r, min(g, b))
    }

    private fun hex(c: Int) = "%06X".format(c and 0xFFFFFF)

    private fun pairs(p: BenchRoles): List<Triple<String, Int, Int>> = with(p) {
        listOf(
            Triple("onPrimary/primary", onPrimary, primary),
            Triple("onPrimaryContainer/primaryContainer", onPrimaryContainer, primaryContainer),
            Triple("onSecondary/secondary", onSecondary, secondary),
            Triple("onSecondaryContainer/secondaryContainer", onSecondaryContainer, secondaryContainer),
            Triple("onTertiary/tertiary", onTertiary, tertiary),
            Triple("onTertiaryContainer/tertiaryContainer", onTertiaryContainer, tertiaryContainer),
            Triple("onBackground/background", onBackground, background),
            Triple("onSurface/surface", onSurface, surface),
            Triple("onSurfaceVariant/surfaceVariant", onSurfaceVariant, surfaceVariant),
            Triple("inverseOnSurface/inverseSurface", inverseOnSurface, inverseSurface),
            // The message bar's Dismiss is inversePrimary on inverseSurface.
            Triple("inversePrimary/inverseSurface", inversePrimary, inverseSurface),
            Triple("onError/error", onError, error),
            Triple("onErrorContainer/errorContainer", onErrorContainer, errorContainer),
            Triple("primary/background", primary, background),
            Triple("onSurfaceVariant/background", onSurfaceVariant, background),
        ) + listOf(surfaceDim, surfaceBright, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
            .flatMap { listOf(Triple("onSurface/container", onSurface, it), Triple("onSurfaceVariant/container", onSurfaceVariant, it), Triple("primary/container", primary, it)) }
    }

    @Test fun everyOnColourPairAtLeast4_5() {
        val bad = ArrayList<String>()
        for ((scheme, p) in schemes) {
            for ((name, fg, bg) in pairs(p)) {
                val r = ratio(fg, bg)
                if (r < 4.5) bad += "$scheme $name ${hex(fg)} on ${hex(bg)} = %.2f".format(r)
            }
        }
        assertTrue("pairs under 4.5:1: $bad", bad.isEmpty())
    }

    @Test fun neutral() {
        // No hue tint strong enough to colour a picture's judgment: every surface's channels within 12 of each other.
        for (p in listOf(BenchPalette.Light, BenchPalette.Dark)) {
            for (c in listOf(p.background, p.surface, p.backdrop, p.surfaceContainerLow)) assertTrue("${hex(c)} is tinted", spread(c) <= 12)
        }
    }

    @Test fun pastelHasColourButNotBehindThePicture() {
        for ((dark, p) in listOf(false to BenchPalette.PastelLight, true to BenchPalette.PastelDark)) {
            val neutral = ColourStyle.NEUTRAL.roles(dark)
            // Behind a picture the pastel style is the neutral one: the same grey, so the frame does not tint a judgment.
            assertEquals("backdrop", neutral.backdrop, p.backdrop)
            // The errors stay the neutral scheme's red.
            assertEquals(listOf(neutral.error, neutral.onError, neutral.errorContainer, neutral.onErrorContainer), listOf(p.error, p.onError, p.errorContainer, p.onErrorContainer))
            // The accents a user sees most are plainly coloured: buttons and sliders, a chosen chip, the home's tiles.
            for ((name, c) in listOf("primary" to p.primary, "secondaryContainer" to p.secondaryContainer, "primaryContainer" to p.primaryContainer)) {
                assertTrue("pastel $name ${hex(c)} is nearly grey", spread(c) >= 36)
            }
            // The three accent families are different hues, not one colour three times.
            assertTrue("primary and secondary are one hue", hueOf(p.primary).let { h -> angle(h, hueOf(p.secondaryContainer)) > 60 && angle(h, hueOf(p.tertiaryContainer)) > 60 })
            // The surfaces carry a tint a user can tell from the neutral style's, and stay quiet.
            for (c in listOf(p.background, p.surfaceContainerHigh)) assertTrue("surface ${hex(c)} tint ${spread(c)}", spread(c) in 4..16)
        }
    }

    @Test fun rolesOfAStyle() {
        assertTrue(ColourStyle.NEUTRAL.roles(false) === BenchPalette.Light && ColourStyle.NEUTRAL.roles(true) === BenchPalette.Dark)
        assertTrue(ColourStyle.PASTEL.roles(false) === BenchPalette.PastelLight && ColourStyle.PASTEL.roles(true) === BenchPalette.PastelDark)
    }

    /** HSV hue in degrees. */
    private fun hueOf(c: Int): Double {
        val r = ((c ushr 16) and 0xFF) / 255.0; val g = ((c ushr 8) and 0xFF) / 255.0; val b = (c and 0xFF) / 255.0
        val mx = max(r, max(g, b)); val d = mx - min(r, min(g, b))
        if (d == 0.0) return 0.0
        val h = when (mx) {
            r -> ((g - b) / d) % 6.0
            g -> (b - r) / d + 2.0
            else -> (r - g) / d + 4.0
        } * 60.0
        return (h + 360.0) % 360.0
    }

    private fun angle(a: Double, b: Double): Double = Math.abs(a - b).let { min(it, 360.0 - it) }
}
