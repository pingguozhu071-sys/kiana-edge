package com.asmrplayer.ui.theme

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = DarkError,
    onError = DarkOnError,
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }

/**
 * Process-wide holder for the theme derived from the current background artwork.
 *
 * Both the extracted [ExtractedColors] and the resulting [ColorScheme] are backed
 * by [mutableStateOf], so any [Composable] that reads them recomposes whenever a
 * new palette is applied via [update] (or cleared via [clear]).
 *
 * When [isActive] is false the app falls back to the static dark/light schemes
 * (or Material You on Android 12+) inside [ASMRPlayerTheme].
 */
object DynamicThemeState {

    private val extractedColorsState = mutableStateOf<ExtractedColors?>(null)
    private val colorSchemeState = mutableStateOf<ColorScheme?>(null)

    /** The most recently extracted colors, or `null` when no image is active. */
    val extractedColors: ExtractedColors? get() = extractedColorsState.value

    /** The [ColorScheme] built from [extractedColors], or `null` when inactive. */
    val colorScheme: ColorScheme? get() = colorSchemeState.value

    /** `true` while a dynamically extracted palette is driving the theme. */
    val isActive: Boolean get() = extractedColorsState.value != null

    /** `true` when the active palette describes a dark image. */
    val isDark: Boolean get() = extractedColorsState.value?.isDark ?: false

    /**
     * Replaces the active dynamic palette, rebuilding the [ColorScheme].
     * Safe to call from any coroutine; Compose observers recompose automatically.
     */
    fun update(colors: ExtractedColors) {
        extractedColorsState.value = colors
        colorSchemeState.value = createDynamicColorScheme(colors)
    }

    /** Drops the dynamic palette, restoring the static fallback themes. */
    fun clear() {
        extractedColorsState.value = null
        colorSchemeState.value = null
    }
}

/**
 * Extracts colors from [bitmap] and applies them as the app's dynamic theme.
 *
 * Runs the (potentially slow) palette work on a background dispatcher; call from
 * a coroutine scope such as `viewModelScope` or `rememberCoroutineScope()`.
 *
 * @return the [ExtractedColors] that were applied.
 */
suspend fun updateThemeFromBitmap(bitmap: Bitmap): ExtractedColors {
    val colors = ColorExtractor().extractFromBitmap(bitmap)
    DynamicThemeState.update(colors)
    return colors
}

/** Extracts colors from a content [uri] and applies them as the dynamic theme. */
suspend fun updateThemeFromUri(context: Context, uri: String): ExtractedColors {
    val colors = ColorExtractor().extractFromUri(context, uri)
    DynamicThemeState.update(colors)
    return colors
}

/** Extracts colors from an app [assetPath] (e.g. "default_background.jpg"). */
suspend fun updateThemeFromAssets(context: Context, assetPath: String): ExtractedColors {
    val colors = ColorExtractor().extractFromAssets(context, assetPath)
    DynamicThemeState.update(colors)
    return colors
}

@Composable
fun ASMRPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    // Dynamic palette (from artwork) takes priority over everything else.
    val dynamicScheme = DynamicThemeState.colorScheme
    val dynamicColors = DynamicThemeState.extractedColors
    val effectiveDark = dynamicColors?.isDark ?: darkTheme

    val colorScheme = when {
        dynamicScheme != null -> dynamicScheme
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        effectiveDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !effectiveDark
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ASMRRTypography,
        content = content
    )
}
