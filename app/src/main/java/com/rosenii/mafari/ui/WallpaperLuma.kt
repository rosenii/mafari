/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * 壁纸明暗感知：首页文字颜色不再只看 App 的深浅色模式，而是看**屏幕上实际显示的壁纸**有多亮。
 * 壁纸偏深 → 文字用白色（深色配色），壁纸偏亮 → 文字用深色（浅色配色），与 App 模式无关。
 */
internal object WallpaperLuma {
    /** 平均感知亮度（0 黑 ~ 1 白）低于它就当作深色壁纸 */
    const val DARK_THRESHOLD = 0.5f
    private const val SAMPLE = 24

    /**
     * 显示出来的壁纸的平均亮度：缩到 24×24 取均值，再依次叠上亮度层 [overlay] 和（未走缓存时才有的）压暗 / 提亮层 [scrim]，
     * 与 [BrowserWallpaperLayer] 实际绘制的一致。
     */
    fun mean(bitmap: ImageBitmap, overlay: Color?, scrim: Color?): Float {
        val raw = bitmap.asAndroidBitmap()
        // 硬件位图读不了像素，先拷一份软件位图
        val src = if (raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) ?: return 1f else raw
        val small = Bitmap.createScaledBitmap(src, SAMPLE, SAMPLE, true)
        val px = IntArray(SAMPLE * SAMPLE)
        small.getPixels(px, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE)
        if (small !== src) small.recycle()
        if (src !== raw) src.recycle()
        var sum = 0.0
        for (c in px) {
            val r = ((c shr 16) and 0xFF) / 255.0
            val g = ((c shr 8) and 0xFF) / 255.0
            val b = (c and 0xFF) / 255.0
            sum += 0.299 * r + 0.587 * g + 0.114 * b
        }
        var y = (sum / px.size).toFloat()
        for (layer in listOf(overlay, scrim)) {
            if (layer == null) continue
            val ly = 0.299f * layer.red + 0.587f * layer.green + 0.114f * layer.blue
            y = y * (1f - layer.alpha) + ly * layer.alpha
        }
        return y
    }
}

/** 当前显示的壁纸是否偏深；没有壁纸返回 null（此时沿用 App 深浅色模式）。后台线程算，算完前先沿用 App 模式。 */
@Composable
internal fun rememberWallpaperIsDark(bitmap: ImageBitmap?, overlay: Color?, scrim: Color?): Boolean? {
    val dark by produceState<Boolean?>(initialValue = null, bitmap, overlay, scrim) {
        value = if (bitmap == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { WallpaperLuma.mean(bitmap, overlay, scrim) < WallpaperLuma.DARK_THRESHOLD }.getOrNull()
            }
        }
    }
    return dark
}

/**
 * 按壁纸明暗重设一层主题：壁纸明暗与 App 当前模式不一致时，内部整体换成相反的配色
 * （文字 / 卡片描边 / 玻璃着色等凡是读 MiuixTheme 或 [isAppDarkTheme] 的都跟着变），一致或没有壁纸时原样透传。
 */
@Composable
internal fun WallpaperAwareTheme(wallpaperDark: Boolean?, content: @Composable () -> Unit) {
    val appDark = isAppDarkTheme()
    if (wallpaperDark == null || wallpaperDark == appDark) {
        content()
        return
    }
    val controller = remember(wallpaperDark) {
        ThemeController(if (wallpaperDark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
    }
    MiuixTheme(controller = controller) { content() }
}
