package com.asmrplayer.ui.theme

import android.graphics.Color as AndroidColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Converts an [ExtractedColors] palette into a full Material 3 [ColorScheme].
 *
 * The dark/light direction is driven by [ExtractedColors.isDark]:
 *  - Dark theme:  background/surface are darkened, on-colors are lightened,
 *    containers are dark with light "on-container" text.
 *  - Light theme: background/surface are lightened, on-colors are darkened,
 *    containers are light with dark "on-container" text.
 *
 * Harmonious container/variant colors are produced by adjusting the lightness
 * (and sometimes saturation) of the extracted hues in HSL space, reusing the
 * helpers defined in [ColorExtractor.kt].
 */
fun createDynamicColorScheme(colors: ExtractedColors): ColorScheme =
    if (colors.isDark) buildDarkColorScheme(colors) else buildLightColorScheme(colors)

private fun buildDarkColorScheme(colors: ExtractedColors): ColorScheme {
    // Brand colors are nudged brighter so they read well on dark surfaces.
    val primary = lighten(colors.primaryColor, DARK_BRAND_LIFT)
    val secondary = lighten(colors.secondaryColor, DARK_BRAND_LIFT)
    val tertiary = lighten(colors.tertiaryColor, DARK_BRAND_LIFT)
    val error = colors.errorColor

    // Neutral surfaces keep the image's hue but are pinned to a controlled darkness.
    val background = setLightness(colors.backgroundColor, DARK_BACKGROUND_LIGHTNESS)
    val surface = setLightness(colors.backgroundColor, DARK_SURFACE_LIGHTNESS)
    val surfaceVariant = setLightness(colors.backgroundColor, DARK_SURFACE_VARIANT_LIGHTNESS)

    val inverseSurface = lighten(surface, INVERSE_SURFACE_LIFT)
    val outline = lighten(surface, DARK_OUTLINE_LIGHTNESS)
    val outlineVariant = lighten(surface, DARK_OUTLINE_VARIANT_LIGHTNESS)

    return darkColorScheme(
        primary = primary.toColor(),
        onPrimary = onColorFor(primary).toColor(),
        primaryContainer = darken(primary, DARK_CONTAINER_DROP).toColor(),
        onPrimaryContainer = lighten(primary, DARK_CONTAINER_ON_LIFT).toColor(),
        inversePrimary = darken(primary, INVERSE_PRIMARY_DROP).toColor(),

        secondary = secondary.toColor(),
        onSecondary = onColorFor(secondary).toColor(),
        secondaryContainer = darken(secondary, DARK_CONTAINER_DROP).toColor(),
        onSecondaryContainer = lighten(secondary, DARK_CONTAINER_ON_LIFT).toColor(),

        tertiary = tertiary.toColor(),
        onTertiary = onColorFor(tertiary).toColor(),
        tertiaryContainer = darken(tertiary, DARK_CONTAINER_DROP).toColor(),
        onTertiaryContainer = lighten(tertiary, DARK_CONTAINER_ON_LIFT).toColor(),

        background = background.toColor(),
        onBackground = onColorFor(background).toColor(),
        surface = surface.toColor(),
        onSurface = onColorFor(surface).toColor(),
        surfaceVariant = surfaceVariant.toColor(),
        onSurfaceVariant = lighten(surface, DARK_ON_SURFACE_VARIANT_LIFT).toColor(),
        surfaceTint = primary.toColor(),

        inverseSurface = inverseSurface.toColor(),
        inverseOnSurface = onColorFor(inverseSurface).toColor(),

        error = error.toColor(),
        onError = onColorFor(error).toColor(),
        errorContainer = darken(error, DARK_CONTAINER_DROP).toColor(),
        onErrorContainer = lighten(error, DARK_CONTAINER_ON_LIFT).toColor(),

        outline = outline.toColor(),
        outlineVariant = outlineVariant.toColor(),
        scrim = SCRIM.toColor(),

        surfaceBright = lighten(surface, SURFACE_BRIGHT_LIFT).toColor(),
        surfaceDim = darken(surface, SURFACE_DIM_DROP).toColor(),
        surfaceContainer = surface.toColor(),
        surfaceContainerHigh = lighten(surface, SURFACE_CONTAINER_HIGH_LIFT).toColor(),
        surfaceContainerHighest = lighten(surface, SURFACE_CONTAINER_HIGHEST_LIFT).toColor(),
        surfaceContainerLow = darken(surface, SURFACE_CONTAINER_LOW_DROP).toColor(),
        surfaceContainerLowest = darken(surface, SURFACE_CONTAINER_LOWEST_DROP).toColor()
    )
}

private fun buildLightColorScheme(colors: ExtractedColors): ColorScheme {
    // Brand colors are nudged darker so they stay legible on light surfaces.
    val primary = darken(colors.primaryColor, LIGHT_BRAND_DROP)
    val secondary = darken(colors.secondaryColor, LIGHT_BRAND_DROP)
    val tertiary = darken(colors.tertiaryColor, LIGHT_BRAND_DROP)
    val error = darken(colors.errorColor, LIGHT_BRAND_DROP)

    // Neutral surfaces keep the image's hue but are pinned to a controlled lightness.
    val background = setLightness(colors.backgroundColor, LIGHT_BACKGROUND_LIGHTNESS)
    val surface = setLightness(colors.backgroundColor, LIGHT_SURFACE_LIGHTNESS)
    val surfaceVariant = setLightness(colors.backgroundColor, LIGHT_SURFACE_VARIANT_LIGHTNESS)

    val inverseSurface = darken(surface, INVERSE_SURFACE_DROP)
    val outline = darken(surface, LIGHT_OUTLINE_DROP)
    val outlineVariant = darken(surface, LIGHT_OUTLINE_VARIANT_DROP)

    return lightColorScheme(
        primary = primary.toColor(),
        onPrimary = onColorFor(primary).toColor(),
        primaryContainer = lighten(primary, LIGHT_CONTAINER_LIFT).toColor(),
        onPrimaryContainer = darken(primary, LIGHT_CONTAINER_ON_DROP).toColor(),
        inversePrimary = lighten(primary, INVERSE_PRIMARY_LIFT).toColor(),

        secondary = secondary.toColor(),
        onSecondary = onColorFor(secondary).toColor(),
        secondaryContainer = lighten(secondary, LIGHT_CONTAINER_LIFT).toColor(),
        onSecondaryContainer = darken(secondary, LIGHT_CONTAINER_ON_DROP).toColor(),

        tertiary = tertiary.toColor(),
        onTertiary = onColorFor(tertiary).toColor(),
        tertiaryContainer = lighten(tertiary, LIGHT_CONTAINER_LIFT).toColor(),
        onTertiaryContainer = darken(tertiary, LIGHT_CONTAINER_ON_DROP).toColor(),

        background = background.toColor(),
        onBackground = onColorFor(background).toColor(),
        surface = surface.toColor(),
        onSurface = onColorFor(surface).toColor(),
        surfaceVariant = surfaceVariant.toColor(),
        onSurfaceVariant = darken(surface, LIGHT_ON_SURFACE_VARIANT_DROP).toColor(),
        surfaceTint = primary.toColor(),

        inverseSurface = inverseSurface.toColor(),
        inverseOnSurface = onColorFor(inverseSurface).toColor(),

        error = error.toColor(),
        onError = onColorFor(error).toColor(),
        errorContainer = lighten(error, LIGHT_CONTAINER_LIFT).toColor(),
        onErrorContainer = darken(error, LIGHT_CONTAINER_ON_DROP).toColor(),

        outline = outline.toColor(),
        outlineVariant = outlineVariant.toColor(),
        scrim = SCRIM.toColor(),

        surfaceBright = lighten(surface, SURFACE_BRIGHT_LIFT_LIGHT).toColor(),
        surfaceDim = darken(surface, SURFACE_DIM_DROP_LIGHT).toColor(),
        surfaceContainer = surface.toColor(),
        surfaceContainerHigh = darken(surface, SURFACE_CONTAINER_HIGH_DROP_LIGHT).toColor(),
        surfaceContainerHighest = darken(surface, SURFACE_CONTAINER_HIGHEST_DROP_LIGHT).toColor(),
        surfaceContainerLow = lighten(surface, SURFACE_CONTAINER_LOW_LIFT_LIGHT).toColor(),
        surfaceContainerLowest = lighten(surface, SURFACE_CONTAINER_LOWEST_LIFT_LIGHT).toColor()
    )
}

/** Converts an ARGB integer into a Compose [Color]. */
private fun Int.toColor(): Color = Color(
    red = AndroidColor.red(this) / 255f,
    green = AndroidColor.green(this) / 255f,
    blue = AndroidColor.blue(this) / 255f,
    alpha = AndroidColor.alpha(this) / 255f
)

// HSL lightness/saturation tuning constants ---------------------------------

private const val SCRIM = 0xFF000000.toInt()

// Brand adjustments
private const val DARK_BRAND_LIFT = 0.05f
private const val LIGHT_BRAND_DROP = 0.05f

// Neutral surface lightness pins
private const val DARK_BACKGROUND_LIGHTNESS = 0.06f
private const val DARK_SURFACE_LIGHTNESS = 0.10f
private const val DARK_SURFACE_VARIANT_LIGHTNESS = 0.16f
private const val LIGHT_BACKGROUND_LIGHTNESS = 0.96f
private const val LIGHT_SURFACE_LIGHTNESS = 0.98f
private const val LIGHT_SURFACE_VARIANT_LIGHTNESS = 0.92f

// Containers
private const val DARK_CONTAINER_DROP = 0.22f
private const val DARK_CONTAINER_ON_LIFT = 0.55f
private const val LIGHT_CONTAINER_LIFT = 0.60f
private const val LIGHT_CONTAINER_ON_DROP = 0.30f

// On-surface variants & outlines
private const val DARK_ON_SURFACE_VARIANT_LIFT = 0.45f
private const val DARK_OUTLINE_LIGHTNESS = 0.30f
private const val DARK_OUTLINE_VARIANT_LIGHTNESS = 0.15f
private const val LIGHT_ON_SURFACE_VARIANT_DROP = 0.30f
private const val LIGHT_OUTLINE_DROP = 0.25f
private const val LIGHT_OUTLINE_VARIANT_DROP = 0.12f

// Inverse colors
private const val INVERSE_SURFACE_LIFT = 0.40f
private const val INVERSE_SURFACE_DROP = 0.40f
private const val INVERSE_PRIMARY_DROP = 0.30f
private const val INVERSE_PRIMARY_LIFT = 0.30f

// Surface containers (dark)
private const val SURFACE_BRIGHT_LIFT = 0.10f
private const val SURFACE_DIM_DROP = 0.05f
private const val SURFACE_CONTAINER_HIGH_LIFT = 0.04f
private const val SURFACE_CONTAINER_HIGHEST_LIFT = 0.07f
private const val SURFACE_CONTAINER_LOW_DROP = 0.03f
private const val SURFACE_CONTAINER_LOWEST_DROP = 0.06f

// Surface containers (light)
private const val SURFACE_BRIGHT_LIFT_LIGHT = 0.04f
private const val SURFACE_DIM_DROP_LIGHT = 0.04f
private const val SURFACE_CONTAINER_HIGH_DROP_LIGHT = 0.03f
private const val SURFACE_CONTAINER_HIGHEST_DROP_LIGHT = 0.06f
private const val SURFACE_CONTAINER_LOW_LIFT_LIGHT = 0.02f
private const val SURFACE_CONTAINER_LOWEST_LIFT_LIGHT = 0.05f
