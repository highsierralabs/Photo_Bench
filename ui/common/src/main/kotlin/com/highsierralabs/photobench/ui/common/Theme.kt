package com.highsierralabs.photobench.ui.common

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The fixed neutral scheme (D-15, architecture.md §5): greys with a faint cool cast, no wallpaper colour, so the frame does
 * not tint the judgment of a picture. ARGB ints, so the JVM contrast test reads the same values the theme uses. The error
 * roles stay red: they never sit behind a picture.
 */
object BenchPalette {
    object Light {
        const val primary = 0xFF3D4752.toInt(); const val onPrimary = 0xFFFFFFFF.toInt()
        const val primaryContainer = 0xFFD9DEE4.toInt(); const val onPrimaryContainer = 0xFF1D242B.toInt()
        const val secondary = 0xFF5B6570.toInt(); const val onSecondary = 0xFFFFFFFF.toInt()
        const val secondaryContainer = 0xFFE1E4E8.toInt(); const val onSecondaryContainer = 0xFF1F252B.toInt()
        const val tertiary = 0xFF55606B.toInt(); const val onTertiary = 0xFFFFFFFF.toInt()
        const val tertiaryContainer = 0xFFDDE1E6.toInt(); const val onTertiaryContainer = 0xFF1C2329.toInt()
        const val background = 0xFFF6F6F6.toInt(); const val onBackground = 0xFF1B1C1E.toInt()
        const val surface = 0xFFFFFFFF.toInt(); const val onSurface = 0xFF1B1C1E.toInt()
        const val surfaceVariant = 0xFFE3E5E8.toInt(); const val onSurfaceVariant = 0xFF44484D.toInt()
        const val inverseSurface = 0xFF303235.toInt(); const val inverseOnSurface = 0xFFF1F1F2.toInt()
        const val inversePrimary = 0xFFC4CBD3.toInt()
        const val error = 0xFFB3261E.toInt(); const val onError = 0xFFFFFFFF.toInt()
        const val errorContainer = 0xFFF9DEDC.toInt(); const val onErrorContainer = 0xFF410E0B.toInt()
        const val outline = 0xFF8A9199.toInt(); const val outlineVariant = 0xFFC6CACF.toInt()
        const val scrim = 0xFF000000.toInt()
        const val surfaceDim = 0xFFDCDCDD.toInt(); const val surfaceBright = 0xFFFFFFFF.toInt()
        const val surfaceContainerLowest = 0xFFFFFFFF.toInt(); const val surfaceContainerLow = 0xFFF7F7F8.toInt()
        const val surfaceContainer = 0xFFF0F1F2.toInt(); const val surfaceContainerHigh = 0xFFEAEBEC.toInt()
        const val surfaceContainerHighest = 0xFFE4E5E7.toInt()
        const val backdrop = 0xFFE4E4E4.toInt()
    }

    object Dark {
        const val primary = 0xFFC4CBD3.toInt(); const val onPrimary = 0xFF1D242B.toInt()
        const val primaryContainer = 0xFF3D4752.toInt(); const val onPrimaryContainer = 0xFFDDE3EA.toInt()
        const val secondary = 0xFFAEB6BF.toInt(); const val onSecondary = 0xFF1F252B.toInt()
        const val secondaryContainer = 0xFF41474E.toInt(); const val onSecondaryContainer = 0xFFDDE2E8.toInt()
        const val tertiary = 0xFFB9C1CA.toInt(); const val onTertiary = 0xFF232A31.toInt()
        const val tertiaryContainer = 0xFF3A4249.toInt(); const val onTertiaryContainer = 0xFFDCE2E8.toInt()
        const val background = 0xFF121212.toInt(); const val onBackground = 0xFFE3E3E3.toInt()
        const val surface = 0xFF1C1C1C.toInt(); const val onSurface = 0xFFE3E3E3.toInt()
        const val surfaceVariant = 0xFF3A3D41.toInt(); const val onSurfaceVariant = 0xFFC4C7CB.toInt()
        const val inverseSurface = 0xFFE3E3E3.toInt(); const val inverseOnSurface = 0xFF2B2C2E.toInt()
        const val inversePrimary = 0xFF3D4752.toInt()
        const val error = 0xFFF2B8B5.toInt(); const val onError = 0xFF601410.toInt()
        const val errorContainer = 0xFF8C1D18.toInt(); const val onErrorContainer = 0xFFF9DEDC.toInt()
        const val outline = 0xFF6E757C.toInt(); const val outlineVariant = 0xFF44484D.toInt()
        const val scrim = 0xFF000000.toInt()
        const val surfaceDim = 0xFF121212.toInt(); const val surfaceBright = 0xFF383838.toInt()
        const val surfaceContainerLowest = 0xFF0E0E0E.toInt(); const val surfaceContainerLow = 0xFF1A1A1A.toInt()
        const val surfaceContainer = 0xFF1E1E1E.toInt(); const val surfaceContainerHigh = 0xFF282828.toInt()
        const val surfaceContainerHighest = 0xFF333333.toInt()
        const val backdrop = 0xFF0C0C0C.toInt()
    }
}

/** core/model ARGB (0xAARRGGBB, sRGB) to Compose. */
fun argbColor(argb: Int): Color = Color(argb)

val BenchLightColors: ColorScheme = with(BenchPalette.Light) {
    lightColorScheme(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
        error = Color(error), onError = Color(onError),
        errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
        outline = Color(outline), outlineVariant = Color(outlineVariant), scrim = Color(scrim),
        surfaceBright = Color(surfaceBright), surfaceDim = Color(surfaceDim),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainerLowest = Color(surfaceContainerLowest),
    )
}

val BenchDarkColors: ColorScheme = with(BenchPalette.Dark) {
    darkColorScheme(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
        error = Color(error), onError = Color(onError),
        errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
        outline = Color(outline), outlineVariant = Color(outlineVariant), scrim = Color(scrim),
        surfaceBright = Color(surfaceBright), surfaceDim = Color(surfaceDim),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainerLowest = Color(surfaceContainerLowest),
    )
}

private val LocalBenchDark = staticCompositionLocalOf { false }

object BenchColors {
    val BackdropLight: Color = Color(BenchPalette.Light.backdrop)
    val BackdropDark: Color = Color(BenchPalette.Dark.backdrop)

    /** Behind the picture in a viewport, for the scheme [PhotoBenchTheme] chose (light outside one). */
    val backdrop: Color
        @Composable get() = if (LocalBenchDark.current) BackdropDark else BackdropLight

    /** True inside a dark [PhotoBenchTheme]. */
    val isDark: Boolean
        @Composable get() = LocalBenchDark.current
}

/** Material 3 with the fixed neutral scheme; no dynamic colour (D-15). */
@Composable
fun PhotoBenchTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBenchDark provides darkTheme) {
        MaterialTheme(colorScheme = if (darkTheme) BenchDarkColors else BenchLightColors, content = content)
    }
}
