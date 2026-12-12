/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.download.Downloader
import com.rosenii.mafari.download.HlsDownload
import com.rosenii.mafari.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 点「下载」时的 HLS 画质选择。入口 [download]：先取主清单看有哪些画质——
 *  - 不是主清单 / 只有一档 / 取不到：不打扰，直接按默认（H.264 里码率最高的）下载；
 *  - 有多档：把选项放进 [pending]，由 [HlsQualityDialog] 弹出；选定后带着所选流下载，取消则什么都不下。
 *
 * 状态是进程内全局的：浏览器页面的悬浮播放器和独立的原生播放器页都从这里发起，各自在自己的界面里放一个 [HlsQualityDialog]。
 */
object HlsQualityPicker {
    internal class Pending(val title: String, val options: List<HlsDownload.Option>, val onPick: (HlsDownload.Option) -> Unit)

    internal var pending by mutableStateOf<Pending?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    fun download(
        context: Context,
        url: String,
        userAgent: String?,
        name: String,
        referer: String?,
        withCookies: Boolean,
        gecko: Boolean,
    ) {
        val app = context.applicationContext
        // 清单取得慢时给个提示，免得点了下载没反应
        val hint = Runnable { Toast.makeText(app, tr("正在读取清晰度…"), Toast.LENGTH_SHORT).show() }
        main.postDelayed(hint, 700)
        scope.launch {
            val options = runCatching { HlsDownload.probeOptions(url, userAgent, referer, withCookies, gecko) }.getOrDefault(emptyList())
            main.post {
                main.removeCallbacks(hint)
                if (options.size < 2) {
                    Downloader.startHls(app, url, userAgent, name, referer, withCookies, gecko)
                    Toast.makeText(app, tr("已加入下载"), Toast.LENGTH_SHORT).show()
                } else {
                    pending = Pending(name, options) { opt ->
                        pending = null
                        Downloader.startHls(app, url, userAgent, name, referer, withCookies, gecko, opt.key)
                        Toast.makeText(app, tr("已加入下载"), Toast.LENGTH_SHORT).show() // 选完画质真正入队后才提示
                    }
                }
            }
        }
    }

    internal fun cancel() {
        pending = null
    }
}

/** 弹窗走材质抽象层（[AppGlassDialog]），和其它应用内弹窗一致。收起动画期间保留最后一次的内容 */
@Composable
internal fun HlsQualityDialog(backdrop: Backdrop?, onDismissFinished: (() -> Unit)? = null) {
    val p = HlsQualityPicker.pending
    val keep = remember { arrayOfNulls<HlsQualityPicker.Pending>(1) }
    if (p != null) keep[0] = p
    val shown = keep[0]
    // 推荐项：H.264 里分辨率最高的一档（和不选画质时的默认一致）；清单没写编码（多数非 YouTube 站点）时取分辨率 / 码率最高的一档
    val recommended = shown?.options?.let { opts ->
        (opts.filter { it.codec == "H.264" }.ifEmpty { opts.filter { it.codec == "?" } }.ifEmpty { opts })
            .maxByOrNull { it.height * 1_000_000_000L + it.bandwidth }
    }?.key
    AppGlassDialog(
        show = p != null,
        title = tr("选择下载画质"),
        summary = tr("H.264 兼容性最好；VP9 / AV1 画质更高，音视频由 App 自行合并"),
        backdrop = backdrop,
        onDismissRequest = { HlsQualityPicker.cancel() },
        onDismissFinished = onDismissFinished,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                shown?.options?.forEach { o ->
                    QualityRow(o, recommended = o.key == recommended, onClick = { shown.onPick(o) })
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppDialogButton(onClick = { HlsQualityPicker.cancel() }, modifier = Modifier.weight(1f)) {
                    Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun QualityRow(o: HlsDownload.Option, recommended: Boolean, onClick: () -> Unit) {
    val title = when {
        o.height > 0 -> "${o.height}p" + if (o.fps > 30) " ${o.fps}fps" else ""
        // 没有分辨率信息（不少站点只给码率）：用码率当标题，免得几行都叫「默认」分不出来
        o.bandwidth > 0 -> "%.1f Mbps".format(o.bandwidth / 1_000_000.0)
        else -> tr("默认")
    }
    val detail = buildString {
        if (o.codec != "?") append(o.codec) // 清单没写 CODECS 时不显示问号
        if (o.bandwidth > 0 && o.height > 0) { if (isNotEmpty()) append(" · "); append("%.1f Mbps".format(o.bandwidth / 1_000_000.0)) }
        if (recommended) { if (isNotEmpty()) append(" · "); append(tr("推荐")) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurface, maxLines = 1)
            Text(text = detail, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1)
        }
    }
}
