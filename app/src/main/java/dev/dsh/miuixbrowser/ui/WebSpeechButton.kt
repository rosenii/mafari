/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ui

import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.dsh.miuixbrowser.browser.BrowserTab
import dev.dsh.miuixbrowser.i18n.tr
import dev.dsh.miuixbrowser.tts.SpeechEngineStore
import dev.dsh.miuixbrowser.tts.SpeechPlayer
import dev.dsh.miuixbrowser.tts.SpeechState
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 网页朗读按钮：右下角圆形玻璃按钮，点开是共用的朗读面板。
 * 正文优先用阅读模式脚本提取，失败再退回页面 innerText（WebView / Gecko 都支持）。
 * 播放器与面板由 BrowserScreen 统一持有，这样「更多 → 朗读」也能打开同一个面板。
 */
@Composable
internal fun WebSpeechButton(
    speech: SpeechPlayer,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    liquid: com.kyant.backdrop.Backdrop?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassButton(
        onClick = onOpen,
        backdrop = liquid,
        modifier = modifier,
        size = 46.dp,
    ) {
        // 朗读中显示「||」，其余时候是耳机
        val speaking = speech.state == SpeechState.SPEAKING || speech.state == SpeechState.PREPARING
        Icon(
            imageVector = if (speaking) MiuixIcons.Symbol.Pause.toImageVector() else MiuixIcons.Symbol.Earphones.toImageVector(),
            contentDescription = tr("朗读网页"),
            modifier = Modifier.size(24.dp),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
