/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import com.rosenii.mafari.browser.FaviconLoader
import com.rosenii.mafari.browser.rememberFavicon
import com.rosenii.mafari.util.hostOf
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 标签列表里标题旁的网站图标。[size] 传标题字号，图标随系统字体缩放一起变化。
 * 非 http(s) 页面、还没取到图标时显示占位图标，保证标题对齐。
 * [incognito]：只用内存里已有的图标，不为无痕页面发请求、不写磁盘缓存。
 */
@Composable
internal fun TabSiteIcon(url: String, size: TextUnit, modifier: Modifier = Modifier, incognito: Boolean = false) {
    val web = if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else ""
    val icon = if (incognito) {
        remember(web) { FaviconLoader.peek(hostOf(web)) }
    } else {
        rememberFavicon(web)
    }
    val side = with(LocalDensity.current) { size.toDp() }
    val sized = modifier.size(side)
    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, modifier = sized.clip(RoundedCornerShape(side / 4)))
    } else {
        Icon(
            imageVector = MiuixIcons.Symbol.File.toImageVector(),
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = sized,
        )
    }
}
