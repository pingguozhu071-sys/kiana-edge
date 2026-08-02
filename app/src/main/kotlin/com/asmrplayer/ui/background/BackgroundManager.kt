package com.asmrplayer.ui.background

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrixColorFilter
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * 背景设置数据类。
 *
 * @param imageUri 用户选择的背景图片 URI，为 null 时使用默认资源背景
 * @param blurRadius 高斯模糊半径，范围 0-25
 * @param offsetX 水平偏移量，归一化 0-1
 * @param offsetY 垂直偏移量，归一化 0-1
 * @param scale 缩放比例，范围 0.5-3.0
 * @param brightness 亮度，范围 0-1（1 为原始亮度）
 * @param isBackgroundEnabled 是否启用背景
 * @param cropLeft 裁剪区域左边界，归一化 0-1
 * @param cropTop 裁剪区域上边界，归一化 0-1
 * @param cropRight 裁剪区域右边界，归一化 0-1
 * @param cropBottom 裁剪区域下边界，归一化 0-1
 * @param isCropped 是否已经过裁剪
 */
data class BackgroundSettings(
    val imageUri: String? = null,
    val blurRadius: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val brightness: Float = 1f,
    val isBackgroundEnabled: Boolean = true,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val isCropped: Boolean = false
) {
    /** 归一化的裁剪矩形 */
    val cropRect: RectF
        get() = RectF(cropLeft, cropTop, cropRight, cropBottom)
}

/**
 * 背景图片设置与渲染的管理器。
 *
 * 负责维护背景设置状态（通过 [StateFlow] 暴露）、异步加载位图（来自资源或内容 URI）、
 * 应用高斯模糊（API 31+ 使用 [RenderEffect]，低版本使用软件模糊回退）以及图片裁剪。
 *
 * @param context 应用上下文
 */
class BackgroundManager(private val context: Context) {

    private val _settings = MutableStateFlow(BackgroundSettings())
    val settings: StateFlow<BackgroundSettings> = _settings.asStateFlow()

    /** 当前已加载并展示的位图，可能来自资源、用户 URI 或裁剪结果 */
    private val _currentBitmap = MutableStateFlow<Bitmap?>(null)
    val currentBitmap: StateFlow<Bitmap?> = _currentBitmap.asStateFlow()

    companion object {
        private const val TAG = "BackgroundManager"
        private const val DEFAULT_ASSET = "default_background.jpg"
        /** 解码时的最大边长，用于避免 OOM */
        private const val MAX_DIMEN = 2048
        /** 模糊半径上限 */
        private const val MAX_BLUR = 25f
    }

    // ---------------------------------------------------------------------
    // 设置更新方法
    // ---------------------------------------------------------------------

    /** 启用或禁用背景 */
    fun setEnabled(enabled: Boolean) = update { it.copy(isBackgroundEnabled = enabled) }

    /** 设置模糊半径 (0-25) */
    fun setBlurRadius(radius: Float) =
        update { it.copy(blurRadius = radius.coerceIn(0f, MAX_BLUR)) }

    /** 设置水平偏移 (0-1) */
    fun setOffsetX(x: Float) = update { it.copy(offsetX = x.coerceIn(0f, 1f)) }

    /** 设置垂直偏移 (0-1) */
    fun setOffsetY(y: Float) = update { it.copy(offsetY = y.coerceIn(0f, 1f)) }

    /** 设置缩放 (0.5-3.0) */
    fun setScale(scale: Float) = update { it.copy(scale = scale.coerceIn(0.5f, 3.0f)) }

    /** 设置亮度 (0-1) */
    fun setBrightness(brightness: Float) =
        update { it.copy(brightness = brightness.coerceIn(0f, 1f)) }

    /** 设置背景图片 URI，null 表示使用默认背景 */
    fun setImageUri(uri: String?) = update { it.copy(imageUri = uri, isCropped = false) }

    /** 设置归一化裁剪区域 (0-1) */
    fun setCropArea(left: Float, top: Float, right: Float, bottom: Float) = update {
        it.copy(
            cropLeft = left.coerceIn(0f, 1f),
            cropTop = top.coerceIn(0f, 1f),
            cropRight = right.coerceIn(0f, 1f),
            cropBottom = bottom.coerceIn(0f, 1f),
            isCropped = true
        )
    }

    /** 重置全部设置为默认值 */
    fun reset() {
        _settings.value = BackgroundSettings()
    }

    /** 重置为默认背景图片（保留启用状态） */
    fun resetToDefault() {
        _settings.update { current ->
            BackgroundSettings(isBackgroundEnabled = current.isBackgroundEnabled)
        }
        _currentBitmap.value = null
    }

    /** 更新当前展示的位图（例如来自裁剪结果） */
    fun setCurrentBitmap(bitmap: Bitmap?) {
        _currentBitmap.value = bitmap
    }

    private fun update(block: (BackgroundSettings) -> BackgroundSettings) {
        _settings.update(block)
    }

    // ---------------------------------------------------------------------
    // 位图加载
    // ---------------------------------------------------------------------

    /**
     * 异步加载位图。优先使用 [uri] 参数，其次使用设置中的 [BackgroundSettings.imageUri]，
     * 都为空时加载默认资源背景。
     *
     * @param uri 指定的图片 URI，为 null 时回退到设置中的 imageUri 或默认资源
     * @return 加载成功的位图，失败返回 null
     */
    suspend fun loadBitmap(uri: String? = _settings.value.imageUri): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                when {
                    !uri.isNullOrEmpty() -> loadFromUri(Uri.parse(uri))
                    else -> loadFromAsset(DEFAULT_ASSET)
                }
            } catch (e: Exception) {
                Log.e(TAG, "加载背景图片失败", e)
                null
            }
        }

    private fun loadFromAsset(name: String): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(name).use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = calcSampleSize(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.assets.open(name).use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            Log.e(TAG, "资源图片加载失败: $name", e)
            null
        }
    }

    private fun loadFromUri(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val sample = calcSampleSize(bounds.outWidth, bounds.outHeight)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** 根据最大边长计算采样率，避免加载超大图片导致 OOM */
    private fun calcSampleSize(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        while (width / sample > MAX_DIMEN || height / sample > MAX_DIMEN) {
            sample *= 2
        }
        return sample
    }

    // ---------------------------------------------------------------------
    // 裁剪
    // ---------------------------------------------------------------------

    /**
     * 按归一化矩形裁剪位图。
     *
     * @param bitmap 源位图
     * @param rect 归一化裁剪区域 (0-1)
     * @return 裁剪后的位图
     */
    fun cropBitmap(bitmap: Bitmap, rect: RectF): Bitmap {
        val left = (rect.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val top = (rect.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val right = (rect.right * bitmap.width).toInt().coerceIn(left + 1, bitmap.width)
        val bottom = (rect.bottom * bitmap.height).toInt().coerceIn(top + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }

    /**
     * 根据当前设置的裁剪区域裁剪当前位图，并把结果设为当前展示位图。
     *
     * @return 裁剪后的位图，失败返回 null
     */
    suspend fun applyCrop(): Bitmap? {
        val src = _currentBitmap.value ?: loadBitmap() ?: return null
        val cropped = withContext(Dispatchers.Default) {
            cropBitmap(src, _settings.value.cropRect)
        }
        _currentBitmap.value = cropped
        _settings.update { it.copy(isCropped = true) }
        return cropped
    }

    // ---------------------------------------------------------------------
    // 模糊
    // ---------------------------------------------------------------------

    /**
     * 创建硬件模糊 [RenderEffect]（仅 API 31+ 可用）。
     * 用于在 Compose 中通过 `graphicsLayer { renderEffect = ... }` 应用。
     *
     * @param radius 模糊半径
     * @return [RenderEffect]，低版本或半径为 0 时返回 null
     */
    fun createBlurRenderEffect(radius: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val r = radius.coerceIn(0f, MAX_BLUR)
        if (r <= 0f) return null
        return RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
    }

    /**
     * 软件高斯模糊（API < 31 的回退方案，或在需要直接处理位图时使用）。
     * 使用缩小 + 多次盒形模糊（近似高斯）+ 放大的方式以提升性能。
     *
     * @param bitmap 源位图
     * @param radius 模糊半径 (0-25)
     * @return 模糊后的位图
     */
    fun applyGaussianBlur(bitmap: Bitmap, radius: Float): Bitmap {
        val r = radius.toInt().coerceIn(0, MAX_BLUR.toInt())
        if (r <= 0) return bitmap

        val width = bitmap.width
        val height = bitmap.height
        if (width <= 1 || height <= 1) return bitmap

        // 缩小以提升模糊性能
        val downScale = 8f.coerceAtMost(width / 32f.coerceAtLeast(1f))
            .coerceAtMost(height / 32f.coerceAtLeast(1f))
            .coerceAtLeast(1f)
        val scaledW = (width / downScale).toInt().coerceAtLeast(1)
        val scaledH = (height / downScale).toInt().coerceAtLeast(1)
        var scaled = Bitmap.createScaledBitmap(bitmap, scaledW, scaledH, false)

        // 多次盒形模糊以近似高斯
        repeat(3) {
            scaled = boxBlur(scaled, r)
        }

        // 放大回原始尺寸
        return Bitmap.createScaledBitmap(scaled, width, height, true)
    }

    /** 可分离盒形模糊：先水平后垂直 */
    private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val tmp = IntArray(w * h)
        boxBlurHorizontal(pixels, tmp, w, h, radius)
        val out = IntArray(w * h)
        boxBlurVertical(tmp, out, w, h, radius)

        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        output.setPixels(out, 0, w, 0, 0, w, h)
        return output
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var a = 0; var rr = 0; var gg = 0; var bb = 0
            for (i in -r..r) {
                val x = i.coerceIn(0, w - 1)
                val p = src[row + x]
                a += (p ushr 24) and 0xFF
                rr += (p ushr 16) and 0xFF
                gg += (p ushr 8) and 0xFF
                bb += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = ((a / div) shl 24) or
                    ((rr / div) shl 16) or
                    ((gg / div) shl 8) or
                    (bb / div)
                val xAdd = (x + r + 1).coerceIn(0, w - 1)
                val xSub = (x - r).coerceIn(0, w - 1)
                val pAdd = src[row + xAdd]
                val pSub = src[row + xSub]
                a += ((pAdd ushr 24) and 0xFF) - ((pSub ushr 24) and 0xFF)
                rr += ((pAdd ushr 16) and 0xFF) - ((pSub ushr 16) and 0xFF)
                gg += ((pAdd ushr 8) and 0xFF) - ((pSub ushr 8) and 0xFF)
                bb += (pAdd and 0xFF) - (pSub and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var a = 0; var rr = 0; var gg = 0; var bb = 0
            for (i in -r..r) {
                val y = i.coerceIn(0, h - 1)
                val p = src[y * w + x]
                a += (p ushr 24) and 0xFF
                rr += (p ushr 16) and 0xFF
                gg += (p ushr 8) and 0xFF
                bb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((a / div) shl 24) or
                    ((rr / div) shl 16) or
                    ((gg / div) shl 8) or
                    (bb / div)
                val yAdd = (y + r + 1).coerceIn(0, h - 1)
                val ySub = (y - r).coerceIn(0, h - 1)
                val pAdd = src[yAdd * w + x]
                val pSub = src[ySub * w + x]
                a += ((pAdd ushr 24) and 0xFF) - ((pSub ushr 24) and 0xFF)
                rr += ((pAdd ushr 16) and 0xFF) - ((pSub ushr 16) and 0xFF)
                gg += ((pAdd ushr 8) and 0xFF) - ((pSub ushr 8) and 0xFF)
                bb += (pAdd and 0xFF) - (pSub and 0xFF)
            }
        }
    }

    // ---------------------------------------------------------------------
    // 亮度
    // ---------------------------------------------------------------------

    /**
     * 构建亮度颜色矩阵（5x4，按行展开为长度 20 的数组）。
     * 亮度作为 RGB 的缩放系数：1.0 为原始亮度，0 为全黑。
     */
    fun brightnessColorMatrix(brightness: Float): FloatArray {
        val b = brightness.coerceIn(0f, 1f)
        return floatArrayOf(
            b, 0f, 0f, 0f, 0f,
            0f, b, 0f, 0f, 0f,
            0f, 0f, b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    /** 创建 [ColorMatrixColorFilter]（兼容所有 API 版本的亮度处理） */
    fun createBrightnessColorFilter(brightness: Float): ColorMatrixColorFilter =
        ColorMatrixColorFilter(brightnessColorMatrix(brightness))
}
