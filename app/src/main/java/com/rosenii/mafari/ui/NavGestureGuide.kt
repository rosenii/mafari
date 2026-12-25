/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.BuildConfig
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.data.BAR_POS_BOTTOM
import com.rosenii.mafari.data.BAR_POS_SPLIT_BOTTOM
import com.rosenii.mafari.data.BAR_POS_TOP
import com.rosenii.mafari.i18n.tr
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val GuidedStyles = listOf(BAR_POS_TOP, BAR_POS_BOTTOM, BAR_POS_SPLIT_BOTTOM)

private enum class Gesture { HORIZONTAL, UP, DOWN, FAST_UP, FAST_DOWN, LONG_PRESS }

/**
 * 决定何时弹出手势指引：
 * 1. 版本更新（含首次安装、引导结束后）第一次打开时弹一次，不受「不再显示」影响；
 * 2. 导航栏切换到 顶部 / 底部 / 悬浮三段式 时弹出（设置里切换或快速滑动换边都算），除非勾过「不再显示」。
 * [blocked]：新手引导进行中，不弹。
 */
@Composable
internal fun NavGestureGuideHost(settings: AppSettings, blocked: Boolean) {
    var shown by rememberSaveable { mutableStateOf<Int?>(null) }
    var lastPos by rememberSaveable { mutableIntStateOf(settings.barPosition) }

    LaunchedEffect(blocked) {
        if (!blocked && settings.gestureGuideVersion < BuildConfig.VERSION_CODE) {
            shown = settings.barPosition.takeIf { it in GuidedStyles } ?: BAR_POS_BOTTOM
        }
    }
    // 设置里手动点「手势指引」
    LaunchedEffect(settings.gestureGuideRequested) {
        if (!settings.gestureGuideRequested) return@LaunchedEffect
        settings.gestureGuideRequested = false
        shown = settings.barPosition.takeIf { it in GuidedStyles } ?: BAR_POS_BOTTOM
    }
    LaunchedEffect(settings.barPosition, blocked) {
        val pos = settings.barPosition
        if (pos == lastPos) return@LaunchedEffect
        lastPos = pos
        if (!blocked && !settings.gestureGuideHidden) shown = pos.takeIf { it in GuidedStyles }
    }

    val style = shown ?: return
    if (blocked) return
    NavGestureGuide(
        style = style,
        initialHidden = settings.gestureGuideHidden,
        onSelect = { shown = it },
        onDismiss = { hide ->
            settings.markGestureGuideSeen(BuildConfig.VERSION_CODE, hide)
            shown = null
        },
    )
}

@Composable
private fun NavGestureGuide(style: Int, initialHidden: Boolean, onSelect: (Int) -> Unit, onDismiss: (Boolean) -> Unit) {
    var dontShow by rememberSaveable { mutableStateOf(initialHidden) }
    BackHandler { onDismiss(dontShow) }
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            // 吃掉点击，避免穿透到下面的页面
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(text = tr("手势指引"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
        Spacer(Modifier.height(14.dp))
        GestureStyleTabs(style, onSelect)
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GestureCards(style)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { dontShow = !dontShow }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                state = if (dontShow) ToggleableState.On else ToggleableState.Off,
                onClick = { dontShow = !dontShow },
            )
            Spacer(Modifier.width(10.dp))
            Text(text = tr("切换样式时不再显示"), fontSize = 14.sp, color = colors.onSurface)
        }
        AppDialogButton(
            onClick = { onDismiss(dontShow) },
            modifier = Modifier.fillMaxWidth(),
            inPage = true,
            role = GlassDialogButtonRole.Primary,
        ) { Text(text = tr("知道了"), style = MiuixTheme.textStyles.button) }
    }
}

/** 使用指南里的手势指引步骤：默认停在当前导航栏样式上，切标签只预览、不改设置 */
@Composable
internal fun GestureGuideStep(settings: AppSettings) {
    var style by rememberSaveable(settings.barPosition) {
        mutableIntStateOf(settings.barPosition.takeIf { it in GuidedStyles } ?: BAR_POS_BOTTOM)
    }
    // 在引导里看过了，引导结束后不必再弹一次
    LaunchedEffect(Unit) { settings.markGestureGuideSeen(BuildConfig.VERSION_CODE, settings.gestureGuideHidden) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GestureStyleTabs(style) { style = it }
        GestureCards(style)
    }
}

@Composable
private fun GestureStyleTabs(style: Int, onSelect: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GuidedStyles.forEach { item ->
            val selected = item == style
            val name = when (item) {
                BAR_POS_TOP -> tr("顶部")
                BAR_POS_BOTTOM -> tr("底部")
                else -> tr("悬浮三段式")
            }
            Box(
                modifier = Modifier
                    .weight(if (item == BAR_POS_SPLIT_BOTTOM) 1.6f else 1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) colors.primary else colors.surfaceContainer)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = name,
                    fontSize = 13.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    color = if (selected) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun GestureCards(style: Int) {
    val top = style == BAR_POS_TOP
    when (style) {
        BAR_POS_SPLIT_BOTTOM -> {
            GestureCard(Gesture.HORIZONTAL, false, tr("左右滑动地址胶囊"), tr("切换标签页"), split = true)
            GestureCard(Gesture.UP, false, tr("上滑地址胶囊"), tr("打开标签页列表"), split = true)
            GestureCard(Gesture.DOWN, false, tr("下滑地址胶囊"), tr("隐藏导航栏，用返回手势呼出"), split = true)
            GestureCard(Gesture.LONG_PRESS, false, tr("长按地址胶囊"), tr("打开自定义起始页"), split = true)
        }
        else -> {
            GestureCard(Gesture.HORIZONTAL, top, tr("左右滑动导航栏"), tr("收起为最小化"))
            GestureCard(
                if (top) Gesture.UP else Gesture.DOWN, top,
                if (top) tr("上滑导航栏") else tr("下滑导航栏"),
                tr("隐藏导航栏，用返回手势呼出"),
            )
            GestureCard(
                if (top) Gesture.FAST_DOWN else Gesture.FAST_UP, top,
                if (top) tr("快速下滑") else tr("快速上滑"),
                if (top) tr("切换至「底部」") else tr("切换至「顶部」"),
            )
        }
    }
}

@Composable
private fun GestureCard(gesture: Gesture, barOnTop: Boolean, title: String, desc: String, split: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GestureDemo(gesture, barOnTop, split)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(text = desc, fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
        }
    }
}

/** 0..1：t 在 [a, b] 内的缓动进度 */
private fun phase(t: Float, a: Float, b: Float): Float = FastOutSlowInEasing.transform(((t - a) / (b - a)).coerceIn(0f, 1f))

private class DemoColors(val screen: Color, val ink: Color, val bar: Color, val sheet: Color, val accent: Color)

/**
 * 手机示意动画：按下 → 拖动 → 松手 → 结果，和真实手势的反馈一致
 * （最小化 / 隐藏在拖动途中就触发；换边、切标签、开列表在松手后触发）。
 */
@Composable
private fun GestureDemo(gesture: Gesture, barOnTop: Boolean, split: Boolean) {
    val switching = split && gesture == Gesture.HORIZONTAL
    val progress = rememberInfiniteTransition(label = "gesture").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (switching) 5600 else 3000, easing = LinearEasing), RepeatMode.Restart),
        label = "gestureProgress",
    )
    val scheme = MiuixTheme.colorScheme
    val colors = DemoColors(
        screen = scheme.surface,
        ink = scheme.onSurface,
        bar = scheme.onSurface.copy(alpha = 0.22f),
        sheet = scheme.surfaceContainer,
        accent = scheme.primary,
    )
    Canvas(Modifier.size(width = 92.dp, height = 168.dp)) {
        // 切标签：前半段左滑到下一个，后半段右滑回来，首尾自然衔接
        val back = switching && progress.value >= 0.5f
        val t = if (switching) (progress.value * 2f) % 1f else progress.value
        val corner = CornerRadius(14.dp.toPx())
        val outline = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, corner)) }
        // 单向动画在结尾淡出、开头淡入，避免画面跳回
        val alpha = if (switching) 1f else phase(t, 0f, 0.07f) * (1f - phase(t, 0.92f, 1f))
        drawRoundRect(colors.screen, cornerRadius = corner)
        clipPath(outline) { drawScene(gesture, barOnTop, split, back, t, alpha, colors) }
        drawRoundRect(colors.ink.copy(alpha = 0.3f), cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
    }
}

private fun DrawScope.drawScene(
    gesture: Gesture, barOnTop: Boolean, split: Boolean, back: Boolean,
    t: Float, alpha: Float, colors: DemoColors,
) {
    fun d(v: Float) = v.dp.toPx()
    val w = size.width
    val h = size.height
    fun ink(a: Float) = colors.ink.copy(alpha = a * alpha)
    fun pill(color: Color, cx: Float, cy: Float, width: Float, height: Float) =
        drawRoundRect(color, Offset(cx - width / 2, cy - height / 2), Size(width, height), CornerRadius(minOf(width, height) / 2))

    val long = gesture == Gesture.LONG_PRESS
    val horizontal = gesture == Gesture.HORIZONTAL
    val fast = gesture == Gesture.FAST_UP || gesture == Gesture.FAST_DOWN
    val dragStart = 0.2f
    val dragEnd = if (fast) 0.28f else 0.46f
    val drag = if (long) 0f else phase(t, dragStart, dragEnd)
    val released = if (long) 0.56f else dragEnd
    // 结果进度：拖动途中触发的手势早于松手
    val result = when {
        long -> phase(t, 0.46f, 0.64f)
        !split && horizontal -> phase(t, 0.34f, 0.52f)
        !split && !fast -> phase(t, 0.36f, 0.58f)
        else -> phase(t, released, released + 0.22f)
    }

    // ---- 网页 ----
    fun page(dx: Float, second: Boolean) {
        val left = d(10f) + dx
        drawRoundRect(if (second) colors.accent.copy(alpha = 0.3f * alpha) else ink(0.14f), Offset(left, d(24f)), Size(w - d(20f), d(36f)), CornerRadius(d(6f)))
        repeat(6) { i ->
            val ratio = if ((i + if (second) 1 else 0) % 3 == 2) 0.55f else 1f
            drawRoundRect(ink(0.1f), Offset(left, d(70f + i * 11f)), Size((w - d(20f)) * ratio, d(5f)), CornerRadius(d(2.5f)))
        }
    }
    if (split && horizontal) {
        if (back) {
            page(w * result, true)
            page(w * result - w, false)
        } else {
            page(-w * result, false)
            page(w - w * result, true)
        }
    } else {
        page(0f, false)
    }
    pill(ink(0.3f), w / 2, d(8f), d(18f), d(4f)) // 听筒 / 状态栏

    // ---- 导航栏 ----
    val barH = d(18f)
    val homeY = if (barOnTop) d(27f) else h - d(17f)
    val otherY = if (barOnTop) h - d(17f) else d(27f)
    val edge = if (barOnTop) -1f else 1f // 朝屏幕边缘的方向
    val travel = d(if (horizontal) 30f else 34f)
    val dir = if (horizontal) (if (back) 1f else -1f) else 0f
    val vertical = when (gesture) {
        Gesture.UP, Gesture.FAST_UP -> -1f
        Gesture.DOWN, Gesture.FAST_DOWN -> 1f
        else -> 0f
    }
    val hides = (!split && !fast && vertical == edge) || (split && gesture == Gesture.DOWN)
    val follow = if (split) drag * (1f - phase(t, released, released + 0.08f)) * 0.35f else 0f
    var barY = homeY + if (hides) edge * d(40f) * result else 0f
    if (fast) barY = homeY + (otherY - homeY) * result
    val barColor = colors.bar.copy(alpha = colors.bar.alpha * alpha)
    val pressScale = if (long) 1f - 0.18f * phase(t, 0.32f, 0.46f) * (1f - result) else 1f

    if (split) {
        val px = w / 2 + dir * travel * follow
        val py = barY + if (gesture == Gesture.UP) -travel * follow else 0f
        val side = dir * travel * follow * 0.35f
        pill(barColor, d(14f) + side, barY, barH, barH)
        pill(barColor, w - d(14f) + side, barY, barH, barH)
        pill(barColor, px, py, d(42f) * pressScale, barH * pressScale)
        pill(ink(0.45f), px, py, d(22f) * pressScale, d(3f))
    } else {
        val m = if (horizontal) result else 0f // 收成搜索圆钮
        val width = d(76f) + (barH - d(76f)) * m
        pill(barColor, w / 2, barY, width, barH)
        val a = 0.45f * (1f - m)
        listOf(-30f, -20f, 20f, 30f).forEach { x -> drawCircle(ink(a), d(2f), Offset(w / 2 + d(x) * (1f - m), barY)) }
        pill(ink(a), w / 2, barY, d(24f) * (1f - m * 0.6f), d(3f))
        if (m > 0f) {
            drawCircle(ink(0.6f * m), d(3.5f), Offset(w / 2 - d(1f), barY - d(1f)), style = Stroke(d(1.3f)))
            drawLine(ink(0.6f * m), Offset(w / 2 + d(1.5f), barY + d(1.5f)), Offset(w / 2 + d(4f), barY + d(4f)), d(1.3f), StrokeCap.Round)
        }
    }

    // ---- 结果页面 ----
    if (gesture == Gesture.UP && split && result > 0f) { // 标签页列表从底部升起
        val top = h - h * 0.8f * result
        drawRoundRect(colors.sheet.copy(alpha = alpha), Offset(0f, top), Size(w, h), CornerRadius(d(12f)))
        pill(ink(0.3f), w / 2, top + d(7f), d(20f), d(3f))
        repeat(4) { i ->
            drawRoundRect(
                if (i == 0) colors.accent.copy(alpha = 0.45f * alpha) else ink(0.14f),
                Offset(d(8f) + (i % 2) * d(41f), top + d(15f) + (i / 2) * d(54f)),
                Size(d(35f), d(48f)), CornerRadius(d(6f)),
            )
        }
    }
    if (long && result > 0f) { // 起始页淡入
        drawRect(colors.sheet.copy(alpha = result * alpha))
        pill(ink(0.18f * result), w / 2, d(46f), d(64f), d(14f))
        repeat(8) { i ->
            val s = d(13f) * (0.6f + 0.4f * result)
            val cx = d(17f) + (i % 4) * d(19.5f)
            val cy = d(74f) + (i / 4) * d(24f)
            drawRoundRect(colors.accent.copy(alpha = 0.55f * result * alpha), Offset(cx - s / 2, cy - s / 2), Size(s, s), CornerRadius(d(4f)))
        }
    }

    // ---- 手指 ----
    val press = phase(t, 0.1f, 0.2f)
    val lift = phase(t, released, released + 0.1f)
    val fingerAlpha = press * (1f - lift) * alpha
    if (fingerAlpha <= 0f) return
    val startY = when {
        hides && !split -> homeY - edge * d(12f) // 朝边缘滑：起点靠内一点，终点不出屏
        else -> homeY
    }
    val start = Offset(w / 2 - dir * travel / 2, startY - if (hides && split) d(8f) else 0f)
    val reach = if (hides) d(18f) else travel
    val tip = start + Offset(dir * travel * drag, vertical * reach * drag)
    if (drag > 0f) {
        drawLine(colors.accent.copy(alpha = 0.3f * fingerAlpha), start, tip, d(if (fast) 11f else 7f), StrokeCap.Round)
    }
    if (long) {
        val hold = phase(t, 0.2f, 0.46f)
        drawArc(
            colors.accent.copy(alpha = fingerAlpha), -90f, 360f * hold, false,
            topLeft = tip - Offset(d(14f), d(14f)), size = Size(d(28f), d(28f)), style = Stroke(d(2.5f), cap = StrokeCap.Round),
        )
    }
    val r = d(10f) * (1.35f - 0.35f * press + 0.3f * lift)
    drawCircle(colors.accent.copy(alpha = 0.35f * fingerAlpha), r, tip)
    drawCircle(colors.accent.copy(alpha = 0.9f * fingerAlpha), r, tip, style = Stroke(d(1.5f)))
}
