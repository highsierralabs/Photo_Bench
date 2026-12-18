package com.highsierralabs.photobench.ui.common

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every on-colour pair of both schemes at least 4.5:1 (WCAG 2 relative luminance, computed here from the ARGB constants). */
class ThemeContrastTest {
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

    private fun pairs(p: Any): List<Triple<String, Int, Int>> = when (p) {
        BenchPalette.Light -> with(BenchPalette.Light) {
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
                Triple("onError/error", onError, error),
                Triple("onErrorContainer/errorContainer", onErrorContainer, errorContainer),
            ) + listOf(surfaceDim, surfaceBright, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
                .flatMap { listOf(Triple("onSurface/container", onSurface, it), Triple("onSurfaceVariant/container", onSurfaceVariant, it), Triple("primary/container", primary, it)) }
        }
        else -> with(BenchPalette.Dark) {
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
                Triple("onError/error", onError, error),
                Triple("onErrorContainer/errorContainer", onErrorContainer, errorContainer),
            ) + listOf(surfaceDim, surfaceBright, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
                .flatMap { listOf(Triple("onSurface/container", onSurface, it), Triple("onSurfaceVariant/container", onSurfaceVariant, it), Triple("primary/container", primary, it)) }
        }
    }

    @Test fun everyOnColourPairAtLeast4_5() {
        val bad = ArrayList<String>()
        for ((scheme, p) in listOf("light" to BenchPalette.Light, "dark" to BenchPalette.Dark)) {
            for ((name, fg, bg) in pairs(p)) {
                val r = ratio(fg, bg)
                if (r < 4.5) bad += "$scheme $name %06X on %06X = %.2f".format(fg and 0xFFFFFF, bg and 0xFFFFFF, r)
            }
        }
        assertTrue("pairs under 4.5:1: $bad", bad.isEmpty())
    }

    @Test fun neutral() {
        // No hue tint strong enough to colour a picture's judgment: every surface's channels within 12 of each other.
        for (c in listOf(BenchPalette.Light.background, BenchPalette.Light.surface, BenchPalette.Light.backdrop, BenchPalette.Light.surfaceContainerLow,
            BenchPalette.Dark.background, BenchPalette.Dark.surface, BenchPalette.Dark.backdrop, BenchPalette.Dark.surfaceContainerLow)) {
            val r = (c ushr 16) and 0xFF; val g = (c ushr 8) and 0xFF; val b = c and 0xFF
            assertTrue("%06X is tinted".format(c and 0xFFFFFF), max(r, max(g, b)) - min(r, min(g, b)) <= 12)
        }
    }
}
