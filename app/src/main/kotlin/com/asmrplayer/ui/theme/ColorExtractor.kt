package com.asmrplayer.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A set of colors derived from an image, ready to be mapped onto a Material 3
 * [androidx.compose.material3.ColorScheme].
 *
 * All color values are ARGB integers (see [android.graphics.Color]).
 */
data class ExtractedColors(
    val primaryColor: Int,
    val secondaryColor: Int,
    val tertiaryColor: Int,
    val backgroundColor: Int,
    val surfaceColor: Int,
    val onPrimary: Int,
    val onBackground: Int,
    val errorColor: Int,
    val isDark: Boolean
)

/**
 * Extracts a harmonious [ExtractedColors] palette from a [Bitmap], a content [Uri]
 * or an asset, using AndroidX Palette.
 *
 * Color manipulation is performed in the HSL color space (converted to/from ARGB
 * via [android.graphics.Color]) so that lightness/saturation can be adjusted
 * independently of hue.
 */
class ColorExtractor {

    /**
     * Extract colors from an already-decoded [bitmap].
     *
     * The bitmap is sampled down before analysis so very large images do not
     * cause jank or OOMs.
     */
    suspend fun extractFromBitmap(bitmap: Bitmap): ExtractedColors =
        withContext(Dispatchers.Default) {
            val analysisBitmap = downscaleForPalette(bitmap)
            val palette = try {
                Palette.from(analysisBitmap).generate()
            } catch (t: Throwable) {
                Log.w(TAG, "Palette generation failed, falling back to defaults", t)
                return@withContext ColorExtractor.DEFAULT
            }
            buildColors(palette)
        }

    /**
     * Extract colors from a content/media [uri] (e.g. "content://..." or "file://...").
     */
    suspend fun extractFromUri(context: Context, uri: String): ExtractedColors =
        withContext(Dispatchers.IO) {
            val parsed = runCatching { Uri.parse(uri) }.getOrNull()
                ?: return@withContext ColorExtractor.DEFAULT
            val bitmap = decodeSampledBitmap { context.contentResolver.openInputStream(parsed) }
            if (bitmap == null) {
                Log.w(TAG, "Could not decode bitmap from uri: $uri")
                return@withContext ColorExtractor.DEFAULT
            }
            extractFromBitmap(bitmap)
        }

    /**
     * Extract colors from an asset bundled with the app (e.g. "default_background.jpg").
     */
    suspend fun extractFromAssets(context: Context, assetPath: String): ExtractedColors =
        withContext(Dispatchers.IO) {
            val bitmap = decodeSampledBitmap {
                runCatching { context.assets.open(assetPath) }.getOrNull()
            }
            if (bitmap == null) {
                Log.w(TAG, "Could not decode bitmap from asset: $assetPath")
                return@withContext ColorExtractor.DEFAULT
            }
            extractFromBitmap(bitmap)
        }

    /**
     * Core algorithm that maps a [Palette] onto [ExtractedColors].
     *
     *  - dominant   -> primary
     *  - vibrant    -> secondary
     *  - darkVibrant-> tertiary
     *  - luminance of the dominant swatch decides [ExtractedColors.isDark]
     *  - on-colors are black/white chosen for contrast
     *  - background uses darkMuted (or a darkened dominant)
     *  - surface is a slightly lighter version of the background
     *  - null swatches fall back to the dominant color
     */
    private fun buildColors(palette: Palette): ExtractedColors {
        val dominantSwatch = palette.dominantSwatch
        val vibrantSwatch = palette.vibrantSwatch
        val darkVibrantSwatch = palette.darkVibrantSwatch
        val lightVibrantSwatch = palette.lightVibrantSwatch
        val mutedSwatch = palette.mutedSwatch
        val darkMutedSwatch = palette.darkMutedSwatch
        val lightMutedSwatch = palette.lightMutedSwatch

        val dominant = dominantSwatch?.rgb
            ?: vibrantSwatch?.rgb
            ?: darkVibrantSwatch?.rgb
            ?: ColorExtractor.DEFAULT.primaryColor

        // primary <- dominant
        val primary = dominant

        // secondary <- vibrant (fall back through the other vibrant/muted swatches)
        val secondary = vibrantSwatch?.rgb
            ?: lightVibrantSwatch?.rgb
            ?: mutedSwatch?.rgb
            ?: lightMutedSwatch?.rgb
            ?: dominant

        // tertiary <- darkVibrant (fall back through related swatches)
        val tertiary = darkVibrantSwatch?.rgb
            ?: lightVibrantSwatch?.rgb
            ?: darkMutedSwatch?.rgb
            ?: mutedSwatch?.rgb
            ?: dominant

        // Determine whether the image is overall dark or light.
        val dominantLuminance = luminanceOf(dominant)
        val isDark = dominantLuminance < DARK_THRESHOLD

        // background <- darkMuted, otherwise a darkened version of the dominant color.
        val background = darkMutedSwatch?.rgb
            ?: darken(dominant, if (isDark) DARK_BACKGROUND_FALLBACK else LIGHT_BACKGROUND_FALLBACK)

        // surface <- a slightly lighter version of the background.
        val surface = lighten(background, SURFACE_LIGHTEN_DELTA)

        // on-colors: black or white depending on the underlying color's luminance.
        val onPrimary = onColorFor(primary)
        val onBackground = onColorFor(background)

        // error: a vivid red, tuned for the detected theme so it stays legible.
        val error = hslToColor(
            h = ERROR_HUE,
            s = ERROR_SATURATION,
            l = if (isDark) ERROR_LIGHTNESS_DARK else ERROR_LIGHTNESS_LIGHT
        )

        return ExtractedColors(
            primaryColor = primary,
            secondaryColor = secondary,
            tertiaryColor = tertiary,
            backgroundColor = background,
            surfaceColor = surface,
            onPrimary = onPrimary,
            onBackground = onBackground,
            errorColor = error,
            isDark = isDark
        )
    }

    /**
     * Decodes a (down-sampled) [Bitmap] from a stream that can be reopened via
     * [streamProvider]. Downsampling keeps memory usage low and palette
     * generation fast.
     */
    private fun decodeSampledBitmap(streamProvider: () -> InputStream?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        streamProvider()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                reqMax = DECODE_TARGET_DIMENSION
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return streamProvider()?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Returns [src] untouched when it is already small enough, otherwise a scaled copy. */
    private fun downscaleForPalette(src: Bitmap, maxDimension: Int = PALETTE_TARGET_DIMENSION): Bitmap {
        if (src.width <= maxDimension && src.height <= maxDimension) return src
        val scale = maxDimension.toFloat() / maxOf(src.width, src.height)
        val width = (src.width * scale).toInt().coerceAtLeast(1)
        val height = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, width, height, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqMax: Int): Int {
        var sampleSize = 1
        var maxDim = maxOf(width, height)
        while (maxDim / 2 >= reqMax) {
            sampleSize *= 2
            maxDim /= 2
        }
        return sampleSize
    }

    companion object {
        private const val TAG = "ColorExtractor"

        private const val DARK_THRESHOLD = 0.5f
        private const val SURFACE_LIGHTEN_DELTA = 0.05f
        private const val DARK_BACKGROUND_FALLBACK = 0.15f
        private const val LIGHT_BACKGROUND_FALLBACK = 0.30f

        private const val ERROR_HUE = 4f
        private const val ERROR_SATURATION = 0.78f
        private const val ERROR_LIGHTNESS_DARK = 0.55f
        private const val ERROR_LIGHTNESS_LIGHT = 0.50f

        private const val DECODE_TARGET_DIMENSION = 256
        private const val PALETTE_TARGET_DIMENSION = 200

        // Default palette (mirrors the app's dark theme) used when extraction fails.
        private const val DEFAULT_PRIMARY = 0xFF6C63FF.toInt()
        private const val DEFAULT_SECONDARY = 0xFFFF6584.toInt()
        private const val DEFAULT_TERTIARY = 0xFF4FD1C5.toInt()
        private const val DEFAULT_BACKGROUND = 0xFF0F0F1A.toInt()
        private const val DEFAULT_SURFACE = 0xFF1A1B2E.toInt()
        private const val DEFAULT_ERROR = 0xFFFFB4AB.toInt()

        /**
         * A sensible dark-theme fallback that mirrors the app's default palette.
         * Returned whenever an image cannot be decoded or analyzed.
         */
        val DEFAULT = ExtractedColors(
            primaryColor = DEFAULT_PRIMARY,
            secondaryColor = DEFAULT_SECONDARY,
            tertiaryColor = DEFAULT_TERTIARY,
            backgroundColor = DEFAULT_BACKGROUND,
            surfaceColor = DEFAULT_SURFACE,
            onPrimary = Color.WHITE,
            onBackground = Color.WHITE,
            errorColor = DEFAULT_ERROR,
            isDark = true
        )
    }
}

// ---------------------------------------------------------------------------
// HSL color helpers (ARGB <-> HSL via android.graphics.Color)
// ---------------------------------------------------------------------------

private const val ON_COLOR_THRESHOLD = 0.5f

/** Relative luminance of an ARGB color, in the range 0f..1f. */
internal fun luminanceOf(color: Int): Float = Color.luminance(color)

/** Returns black or white, whichever contrasts better with [color]. */
internal fun onColorFor(color: Int): Int =
    if (luminanceOf(color) > ON_COLOR_THRESHOLD) Color.BLACK else Color.WHITE

/**
 * Converts an ARGB [color] to HSL.
 * @return a [FloatArray] of `{ h (0..360), s (0..1), l (0..1) }`.
 */
internal fun colorToHsl(color: Int): FloatArray {
    val r = Color.red(color) / 255f
    val g = Color.green(color) / 255f
    val b = Color.blue(color) / 255f

    val maxChannel = maxOf(r, g, b)
    val minChannel = minOf(r, g, b)
    val l = (maxChannel + minChannel) / 2f

    var h = 0f
    var s = 0f
    if (maxChannel != minChannel) {
        val delta = maxChannel - minChannel
        s = if (l > 0.5f) delta / (2f - maxChannel - minChannel) else delta / (maxChannel + minChannel)
        when (maxChannel) {
            r -> h = ((g - b) / delta + if (g < b) 6f else 0f) * 60f
            g -> h = ((b - r) / delta + 2f) * 60f
            b -> h = ((r - g) / delta + 4f) * 60f
        }
    }
    return floatArrayOf(h, s, l)
}

/** Builds an opaque ARGB color from HSL components (`h` in degrees 0..360). */
internal fun hslToColor(h: Float, s: Float, l: Float): Int {
    val clampedL = l.coerceIn(0f, 1f)
    val chroma = (1f - abs(2f * clampedL - 1f)) * s.coerceIn(0f, 1f)
    val huePrime = (((h % 360f) + 360f) % 360f) / 60f
    val x = chroma * (1f - abs(huePrime % 2f - 1f))

    var r = 0f
    var g = 0f
    var b = 0f
    when {
        huePrime < 1f -> { r = chroma; g = x }
        huePrime < 2f -> { r = x; g = chroma }
        huePrime < 3f -> { g = chroma; b = x }
        huePrime < 4f -> { g = x; b = chroma }
        huePrime < 5f -> { r = x; b = chroma }
        else -> { r = chroma; b = x }
    }
    val m = clampedL - chroma / 2f
    return Color.argb(
        255,
        ((r + m) * 255f).roundToInt().coerceIn(0, 255),
        ((g + m) * 255f).roundToInt().coerceIn(0, 255),
        ((b + m) * 255f).roundToInt().coerceIn(0, 255)
    )
}

/** Returns [color] with its lightness shifted by [delta] (clamped to 0..1). */
internal fun adjustLightness(color: Int, delta: Float): Int {
    val hsl = colorToHsl(color)
    return hslToColor(hsl[0], hsl[1], (hsl[2] + delta).coerceIn(0f, 1f))
}

/** Returns [color] with its lightness set to an absolute [lightness] (0..1). */
internal fun setLightness(color: Int, lightness: Float): Int {
    val hsl = colorToHsl(color)
    return hslToColor(hsl[0], hsl[1], lightness.coerceIn(0f, 1f))
}

/** Darkens [color] by [amount] (0..1) in HSL space. */
internal fun darken(color: Int, amount: Float): Int = adjustLightness(color, -amount)

/** Lightens [color] by [amount] (0..1) in HSL space. */
internal fun lighten(color: Int, amount: Float): Int = adjustLightness(color, amount)
