/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.text.format.Formatter
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.sniff.MediaSniff
import com.rosenii.mafari.sniff.SniffedMedia
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 点地址栏媒体图标打开的「发现视频」列表（NATIVE_PLAYER.md 阶段四；不会主动弹出）：列出本页发现的视频地址，点一条就用原生播放器打开，
 * 其余地址作为可切换的源一起交给播放页。对话框走材质抽象层，和其它应用内弹窗一致。
 *
 * 右上角「重新嗅探」：[onRescan] 由调用方清掉解析来源的条目并重新解析 / 重扫页面；[busy] 期间图标转圈、不可再点。
 * [items] 为空时（页面已换）自动收起；点过重新嗅探后即使暂时没有结果也保持打开（显示进度 / 「没有发现视频」）。
 * 收起动画期间保留最后一次的内容，避免列表先消失。
 */
@Composable
internal fun SniffDialog(
    show: Boolean,
    items: List<SniffedMedia>,
    backdrop: Backdrop?,
    busy: Boolean,
    onRescan: () -> Unit,
    onPlay: (SniffedMedia) -> Unit,
    onDismiss: () -> Unit,
) {
    val keep = remember { arrayOf<List<SniffedMedia>>(emptyList()) }
    if (items.isNotEmpty()) keep[0] = items
    // 本次打开期间点过重新嗅探：之后列表空了也不收起，也不再显示旧内容
    var rescanned by remember(show) { mutableStateOf(false) }
    val shown = if (items.isEmpty() && !busy && !rescanned) keep[0] else items
    AppGlassDialog(
        show = show && (items.isNotEmpty() || busy || rescanned),
        // 标题行自己画：右上角要放重新嗅探按钮
        title = null,
        summary = null,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tr("发现视频"),
                        style = MiuixTheme.textStyles.headline1,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = tr("用原生播放器打开，支持画中画和后台播放"),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                val angle = if (busy) {
                    val t = rememberInfiniteTransition(label = "rescan")
                    t.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                        label = "rescanAngle",
                    ).value
                } else 0f
                AppSmallButton(
                    onClick = { rescanned = true; onRescan() },
                    enabled = !busy,
                    size = 34.dp,
                    inPage = false,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = tr("重新嗅探"),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(18.dp).rotate(angle),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (shown.isEmpty()) {
                    Text(
                        text = if (busy) tr("正在重新嗅探…") else tr("没有发现视频"),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    )
                } else shown.forEach { m -> SniffRow(m, onClick = { onPlay(m) }) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = tr("忽略"), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun SniffRow(m: SniffedMedia, onClick: () -> Unit) {
    val context = LocalContext.current
    val detail = buildString {
        append(m.type.uppercase())
        append(" · ")
        append(m.host)
        if (m.label.isNotBlank()) append(" · ").append(m.label)
        if (m.size > 0) append(" · ").append(Formatter.formatFileSize(context, m.size))
        // 时长：页面 <video> 报的或后台探出来的；还没出结果就先不显示，出来后这一行自动补上
        if (m.durationMs == MediaSniff.DURATION_LIVE) append(" · ").append(tr("直播"))
        else MediaSniff.formatDuration(m.durationMs)?.let { append(" · ").append(it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            imageVector = AppIcons.Tv,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = MediaSniff.displayName(m),
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = detail,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
