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
 * Every colour role of one scheme as ARGB ints, so the JVM contrast test reads the same values the theme uses. [backdrop]
 * is behind the picture in a viewport and is not a Material role.
 */
class BenchRoles(
    val primary: Int, val onPrimary: Int, val primaryContainer: Int, val onPrimaryContainer: Int,
    val secondary: Int, val onSecondary: Int, val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int, val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val background: Int, val onBackground: Int, val surface: Int, val onSurface: Int,
    val surfaceVariant: Int, val onSurfaceVariant: Int,
    val inverseSurface: Int, val inverseOnSurface: Int, val inversePrimary: Int,
    val error: Int, val onError: Int, val errorContainer: Int, val onErrorContainer: Int,
    val outline: Int, val outlineVariant: Int, val scrim: Int,
    val surfaceDim: Int, val surfaceBright: Int,
    val surfaceContainerLowest: Int, val surfaceContainerLow: Int, val surfaceContainer: Int,
    val surfaceContainerHigh: Int, val surfaceContainerHighest: Int,
    val backdrop: Int,
)

/**
 * The app's colours. [Light] and [Dark] are the fixed neutral scheme (D-15, architecture.md §5): greys with a faint cool
 * cast, no wallpaper colour, so the frame does not tint the judgment of a picture. The error roles stay red: they never sit
 * behind a picture.
 *
 * [PastelLight] and [PastelDark] (v1.5, [ColourStyle.PASTEL]) are the same design with colour: lavender for the primary
 * roles, mint for the secondary ones (a chosen chip, a tonal button), peach for the tertiary ones. Each surface keeps the
 * neutral scheme's own lightness and takes a faint lavender tint; the backdrop behind a picture and the error roles are
 * the neutral scheme's, unchanged. Worked out in OKLCH (the plan's Decision log has the numbers).
 */
object BenchPalette {
    val Light = BenchRoles(
        primary = 0xFF3D4752.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        primaryContainer = 0xFFD9DEE4.toInt(), onPrimaryContainer = 0xFF1D242B.toInt(),
        secondary = 0xFF5B6570.toInt(), onSecondary = 0xFFFFFFFF.toInt(),
        secondaryContainer = 0xFFE1E4E8.toInt(), onSecondaryContainer = 0xFF1F252B.toInt(),
        tertiary = 0xFF55606B.toInt(), onTertiary = 0xFFFFFFFF.toInt(),
        tertiaryContainer = 0xFFDDE1E6.toInt(), onTertiaryContainer = 0xFF1C2329.toInt(),
        background = 0xFFF6F6F6.toInt(), onBackground = 0xFF1B1C1E.toInt(),
        surface = 0xFFFFFFFF.toInt(), onSurface = 0xFF1B1C1E.toInt(),
        surfaceVariant = 0xFFE3E5E8.toInt(), onSurfaceVariant = 0xFF44484D.toInt(),
        inverseSurface = 0xFF303235.toInt(), inverseOnSurface = 0xFFF1F1F2.toInt(),
        inversePrimary = 0xFFC4CBD3.toInt(),
        error = 0xFFB3261E.toInt(), onError = 0xFFFFFFFF.toInt(),
        errorContainer = 0xFFF9DEDC.toInt(), onErrorContainer = 0xFF410E0B.toInt(),
        outline = 0xFF8A9199.toInt(), outlineVariant = 0xFFC6CACF.toInt(),
        scrim = 0xFF000000.toInt(),
        surfaceDim = 0xFFDCDCDD.toInt(), surfaceBright = 0xFFFFFFFF.toInt(),
        surfaceContainerLowest = 0xFFFFFFFF.toInt(), surfaceContainerLow = 0xFFF7F7F8.toInt(),
        surfaceContainer = 0xFFF0F1F2.toInt(), surfaceContainerHigh = 0xFFEAEBEC.toInt(),
        surfaceContainerHighest = 0xFFE4E5E7.toInt(),
        backdrop = 0xFFE4E4E4.toInt(),
    )

    val Dark = BenchRoles(
        primary = 0xFFC4CBD3.toInt(), onPrimary = 0xFF1D242B.toInt(),
        primaryContainer = 0xFF3D4752.toInt(), onPrimaryContainer = 0xFFDDE3EA.toInt(),
        secondary = 0xFFAEB6BF.toInt(), onSecondary = 0xFF1F252B.toInt(),
        secondaryContainer = 0xFF41474E.toInt(), onSecondaryContainer = 0xFFDDE2E8.toInt(),
        tertiary = 0xFFB9C1CA.toInt(), onTertiary = 0xFF232A31.toInt(),
        tertiaryContainer = 0xFF3A4249.toInt(), onTertiaryContainer = 0xFFDCE2E8.toInt(),
        background = 0xFF121212.toInt(), onBackground = 0xFFE3E3E3.toInt(),
        surface = 0xFF1C1C1C.toInt(), onSurface = 0xFFE3E3E3.toInt(),
        surfaceVariant = 0xFF3A3D41.toInt(), onSurfaceVariant = 0xFFC4C7CB.toInt(),
        inverseSurface = 0xFFE3E3E3.toInt(), inverseOnSurface = 0xFF2B2C2E.toInt(),
        inversePrimary = 0xFF3D4752.toInt(),
        error = 0xFFF2B8B5.toInt(), onError = 0xFF601410.toInt(),
        errorContainer = 0xFF8C1D18.toInt(), onErrorContainer = 0xFFF9DEDC.toInt(),
        outline = 0xFF6E757C.toInt(), outlineVariant = 0xFF44484D.toInt(),
        scrim = 0xFF000000.toInt(),
        surfaceDim = 0xFF121212.toInt(), surfaceBright = 0xFF383838.toInt(),
        surfaceContainerLowest = 0xFF0E0E0E.toInt(), surfaceContainerLow = 0xFF1A1A1A.toInt(),
        surfaceContainer = 0xFF1E1E1E.toInt(), surfaceContainerHigh = 0xFF282828.toInt(),
        surfaceContainerHighest = 0xFF333333.toInt(),
        backdrop = 0xFF0C0C0C.toInt(),
    )

    val PastelLight = BenchRoles(
        primary = 0xFF5B4E94.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        primaryContainer = 0xFFDBD7FF.toInt(), onPrimaryContainer = 0xFF271B4E.toInt(),
        secondary = 0xFF25624B.toInt(), onSecondary = 0xFFFFFFFF.toInt(),
        secondaryContainer = 0xFFBAF0D7.toInt(), onSecondaryContainer = 0xFF052B1E.toInt(),
        tertiary = 0xFF814C24.toInt(), onTertiary = 0xFFFFFFFF.toInt(),
        tertiaryContainer = 0xFFFFDBC3.toInt(), onTertiaryContainer = 0xFF3C1D05.toInt(),
        background = 0xFFF6F5FD.toInt(), onBackground = 0xFF1C1B23.toInt(),
        surface = 0xFFFFFFFF.toInt(), onSurface = 0xFF1C1B23.toInt(),
        surfaceVariant = 0xFFE4E3F2.toInt(), onSurfaceVariant = 0xFF474655.toInt(),
        inverseSurface = 0xFF323139.toInt(), inverseOnSurface = 0xFFF1F0F6.toInt(),
        inversePrimary = 0xFFC6BEFB.toInt(),
        error = 0xFFB3261E.toInt(), onError = 0xFFFFFFFF.toInt(),
        errorContainer = 0xFFF9DEDC.toInt(), onErrorContainer = 0xFF410E0B.toInt(),
        outline = 0xFF8F8DA2.toInt(), outlineVariant = 0xFFC9C8D7.toInt(),
        scrim = 0xFF000000.toInt(),
        surfaceDim = 0xFFDCDBE5.toInt(), surfaceBright = 0xFFFFFFFF.toInt(),
        surfaceContainerLowest = 0xFFFFFFFF.toInt(), surfaceContainerLow = 0xFFF7F6FD.toInt(),
        surfaceContainer = 0xFFF1F0F9.toInt(), surfaceContainerHigh = 0xFFEAEAF5.toInt(),
        surfaceContainerHighest = 0xFFE4E3F1.toInt(),
        backdrop = 0xFFE4E4E4.toInt(),
    )

    val PastelDark = BenchRoles(
        primary = 0xFFC6BEFB.toInt(), onPrimary = 0xFF271D4A.toInt(),
        primaryContainer = 0xFF554C84.toInt(), onPrimaryContainer = 0xFFEFEEFE.toInt(),
        secondary = 0xFFA3E1C5.toInt(), onSecondary = 0xFF0A2B1E.toInt(),
        secondaryContainer = 0xFF356350.toInt(), onSecondaryContainer = 0xFFD7FCEA.toInt(),
        tertiary = 0xFFF6C6A6.toInt(), onTertiary = 0xFF391F0C.toInt(),
        tertiaryContainer = 0xFF744E34.toInt(), onTertiaryContainer = 0xFFFFEEE4.toInt(),
        background = 0xFF121118.toInt(), onBackground = 0xFFE3E2EA.toInt(),
        surface = 0xFF1C1B22.toInt(), onSurface = 0xFFE3E2EA.toInt(),
        surfaceVariant = 0xFF3C3B48.toInt(), onSurfaceVariant = 0xFFC6C5D5.toInt(),
        inverseSurface = 0xFFE3E2EA.toInt(), inverseOnSurface = 0xFF2C2B33.toInt(),
        inversePrimary = 0xFF5B4E94.toInt(),
        error = 0xFFF2B8B5.toInt(), onError = 0xFF601410.toInt(),
        errorContainer = 0xFF8C1D18.toInt(), onErrorContainer = 0xFFF9DEDC.toInt(),
        outline = 0xFF737185.toInt(), outlineVariant = 0xFF474653.toInt(),
        scrim = 0xFF000000.toInt(),
        surfaceDim = 0xFF121118.toInt(), surfaceBright = 0xFF383741.toInt(),
        surfaceContainerLowest = 0xFF0E0D13.toInt(), surfaceContainerLow = 0xFF1A1920.toInt(),
        surfaceContainer = 0xFF1E1D25.toInt(), surfaceContainerHigh = 0xFF282730.toInt(),
        surfaceContainerHighest = 0xFF33323C.toInt(),
        backdrop = 0xFF0C0C0C.toInt(),
    )
}

/** Which colours the app wears (v1.5). Each has a light and a dark scheme; the system's setting chooses between them. */
enum class ColourStyle {
    /** The neutral greys (D-15), the default. */
    NEUTRAL,

    /** The same design in pastels. */
    PASTEL;

    /** This style's roles for a light or a dark scheme. */
    fun roles(dark: Boolean): BenchRoles = when (this) {
        NEUTRAL -> if (dark) BenchPalette.Dark else BenchPalette.Light
        PASTEL -> if (dark) BenchPalette.PastelDark else BenchPalette.PastelLight
    }
}

/** core/model ARGB (0xAARRGGBB, sRGB) to Compose. */
fun argbColor(argb: Int): Color = Color(argb)

/** Every Material 3 colour role set from [this] (no baseline purple left). */
private fun BenchRoles.scheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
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

val BenchLightColors: ColorScheme = BenchPalette.Light.scheme(dark = false)
val BenchDarkColors: ColorScheme = BenchPalette.Dark.scheme(dark = true)
val BenchPastelLightColors: ColorScheme = BenchPalette.PastelLight.scheme(dark = false)
val BenchPastelDarkColors: ColorScheme = BenchPalette.PastelDark.scheme(dark = true)

/** The Material 3 scheme of [style], light or dark. */
fun benchColorScheme(style: ColourStyle, dark: Boolean): ColorScheme = when (style) {
    ColourStyle.NEUTRAL -> if (dark) BenchDarkColors else BenchLightColors
    ColourStyle.PASTEL -> if (dark) BenchPastelDarkColors else BenchPastelLightColors
}

private val LocalBenchDark = staticCompositionLocalOf { false }
private val LocalColourStyle = staticCompositionLocalOf { ColourStyle.NEUTRAL }

object BenchColors {
    val BackdropLight: Color = Color(BenchPalette.Light.backdrop)
    val BackdropDark: Color = Color(BenchPalette.Dark.backdrop)

    /** Behind the picture in a viewport, for the scheme [PhotoBenchTheme] chose (light and neutral outside one). */
    val backdrop: Color
        @Composable get() = Color(LocalColourStyle.current.roles(LocalBenchDark.current).backdrop)

    /** True inside a dark [PhotoBenchTheme]. */
    val isDark: Boolean
        @Composable get() = LocalBenchDark.current

    /** The style the enclosing [PhotoBenchTheme] chose ([ColourStyle.NEUTRAL] outside one). */
    val style: ColourStyle
        @Composable get() = LocalColourStyle.current
}

/**
 * Material 3 with one of the app's fixed schemes; no dynamic colour (D-15). [style] defaults to the enclosing theme's, so a
 * screen that forces dark for one page (the gallery's viewer) keeps the user's colours.
 */
@Composable
fun PhotoBenchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    style: ColourStyle = BenchColors.style,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBenchDark provides darkTheme, LocalColourStyle provides style) {
        MaterialTheme(colorScheme = benchColorScheme(style, darkTheme), content = content)
    }
}
