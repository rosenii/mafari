/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.rosenii.mafari.browser.BrowserTab
import com.rosenii.mafari.util.Diag
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/** 取样条高度：网页最顶部极窄的一条 */
private val StripHeight = 2.dp

/** 加载完成后再等一会儿截图，让首屏绘制稳定 */
private const val CaptureDelayMs = 350L

/** 取样条横向降采样倍数（反正要模糊，不需要全分辨率） */
private const val StripDownscale = 4

/** 加载完成、停在顶部时截一次网页顶部极窄条；本次加载内已经截过就不再截。 */
@Composable
internal fun StatusStripCaptureEffect(tab: BrowserTab) {
    val stripPx = with(LocalDensity.current) { StripHeight.roundToPx() }
    LaunchedEffect(tab.id, tab.url, tab.loading, tab.statusStretchSpent, tab.displayDark) {
        if (tab.url.isEmpty() || tab.isGecko || tab.loading || tab.statusStretchSpent) return@LaunchedEffect
        delay(CaptureDelayMs)
        if (tab.scrollOffsetY > StatusInsetPolicy.RETURN_TOP_PX) return@LaunchedEffect
        val view = tab.webViewOrNull ?: return@LaunchedEffect
        val key = "${view.width}/${tab.displayDark}"
        if (tab.statusStrip != null && tab.statusStripKey == key) return@LaunchedEffect
        val strip = captureTopStrip(view, stripPx) ?: return@LaunchedEffect
        tab.statusBaked = null
        tab.statusStrip = strip
        tab.statusStripKey = key
    }
}

/** 画可视区顶部（跳过网页进度条所在的几像素后）[heightPx] 高的一条（View.draw 必须在主线程；位图很小，开销可忽略）。画不出不透明内容返回 null */
private fun captureTopStrip(view: WebView, heightPx: Int): ImageBitmap? = runCatching {
    // view.scale：当前每个 CSS px 占多少屏幕像素（含缩放），进度条会跟着页面缩放变粗
    @Suppress("DEPRECATION")
    val skipPx = STATUS_SAMPLE_SKIP_CSS_PX * view.scale
    if (view.width <= 0 || view.height <= heightPx + skipPx) return null
    val bitmap = Bitmap.createBitmap((view.width / StripDownscale).coerceAtLeast(1), heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(bitmap.width.toFloat() / view.width, 1f)
    canvas.translate(-view.scrollX.toFloat(), -(view.scrollY + skipPx))
    view.draw(canvas)
    if (android.graphics.Color.alpha(bitmap.getPixel(bitmap.width / 2, 0)) < 250) null else bitmap.asImageBitmap()
}.onFailure { Diag.log("status strip capture failed: ${it.message}") }.getOrNull()

/**
 * 状态栏静态填充：取样条纵向拉满「状态栏 + 渐隐段」，过一次 miuix 渐进模糊，结果读回成位图 [BrowserTab.statusBaked]，
 * 之后只贴这张图，不再跑着色器。状态栏下沿以下用透明度渐隐接回网页。读回失败时保留静态源上的模糊（取样仍只有一次）。
 */
@Composable
internal fun StatusSnapshotBand(tab: BrowserTab, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val topPx = WindowInsets.statusBars.getTop(density).toFloat()
    val total = topPx + with(density) { StatusBarRampExtra.toPx() }
    if (total <= 0f) return
    val band = modifier
        .fillMaxWidth()
        .height(with(density) { total.toDp() })
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black,
                    (topPx / total).coerceIn(0f, 1f) to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    val baked = tab.statusBaked
    if (baked != null) {
        Image(baked, contentDescription = null, modifier = band, contentScale = ContentScale.FillBounds)
        return
    }
    val strip = tab.statusStrip ?: return
    key(strip) {
        val source = rememberLayerBackdrop()
        val layer = rememberGraphicsLayer()
        Box(modifier = band) {
            // 只录制模糊结果（渐隐蒙版在外层，不烘进图里）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    },
            ) {
                Image(
                    strip,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().layerBackdrop(source),
                    contentScale = ContentScale.FillBounds,
                )
                TopProgressiveBlurBand(
                    backdrop = source,
                    alpha = { 1f },
                    modifier = Modifier.matchParentSize(),
                    barHeight = 0.dp,
                    rampExtra = StatusBarRampExtra,
                    heightFactor = 1f,
                    tint = Color.Unspecified,
                )
            }
        }
        LaunchedEffect(Unit) {
            repeat(3) { withFrameNanos { } }
            runCatching {
                val image = layer.toImageBitmap()
                // 读回结果必须是不透明的，否则说明这台设备读不回着色器内容
                val probe = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
                val ok = android.graphics.Color.alpha(probe.getPixel(probe.width / 2, 1)) >= 250
                probe.recycle()
                if (ok && tab.statusStrip === strip) tab.statusBaked = image
            }.onFailure { Diag.log("status bake failed: ${it.message}") }
        }
    }
}
