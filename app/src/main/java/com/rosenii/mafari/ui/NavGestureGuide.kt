/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.activity.compose.BackHandler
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
            GestureCard(Gesture.HORIZONTAL, false, tr("左右滑动地址胶囊"), tr("切换标签页"))
            GestureCard(Gesture.UP, false, tr("上滑地址胶囊"), tr("打开标签页列表"))
            GestureCard(Gesture.LONG_PRESS, false, tr("长按地址胶囊"), tr("打开自定义起始页"))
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
private fun GestureCard(gesture: Gesture, barOnTop: Boolean, title: String, desc: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GestureDemo(gesture, barOnTop)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(text = desc, fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
        }
    }
}

/** 小屏幕示意：一条地址胶囊 + 循环演示的指尖圆点 */
@Composable
private fun GestureDemo(gesture: Gesture, barOnTop: Boolean) {
    val t by rememberInfiniteTransition(label = "gesture").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "gestureProgress",
    )
    val accent = MiuixTheme.colorScheme.primary
    val frame = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    Canvas(Modifier.size(width = 108.dp, height = 84.dp)) {
        val radius = CornerRadius(12.dp.toPx())
        drawRoundRect(color = frame, cornerRadius = radius, style = Stroke(1.5.dp.toPx()))
        val barH = 16.dp.toPx()
        val barY = if (barOnTop) 8.dp.toPx() else size.height - barH - 8.dp.toPx()
        drawRoundRect(
            color = frame,
            topLeft = Offset(14.dp.toPx(), barY),
            size = Size(size.width - 28.dp.toPx(), barH),
            cornerRadius = CornerRadius(barH / 2),
        )
        val start = Offset(size.width / 2, barY + barH / 2)
        val fast = gesture == Gesture.FAST_UP || gesture == Gesture.FAST_DOWN
        // 快速滑动：移动时间只有普通滑动的三分之一左右
        val p = ((t - 0.15f) / if (fast) 0.18f else 0.55f).coerceIn(0f, 1f)
        val travel = 42.dp.toPx()
        val finger = when (gesture) {
            Gesture.HORIZONTAL -> start + Offset(kotlin.math.sin(t * 2f * Math.PI.toFloat()) * 32.dp.toPx(), 0f)
            Gesture.UP, Gesture.FAST_UP -> start - Offset(0f, travel * p)
            Gesture.DOWN, Gesture.FAST_DOWN -> start + Offset(0f, travel * p)
            Gesture.LONG_PRESS -> start
        }
        // 底部栏下滑 / 顶部栏上滑朝屏幕外走：从靠内一点起手，圆点不出框
        val shift = when {
            !barOnTop && gesture == Gesture.DOWN -> -travel + 6.dp.toPx()
            barOnTop && gesture == Gesture.UP -> travel - 6.dp.toPx()
            else -> 0f
        }
        val from = start + Offset(0f, shift)
        val to = finger + Offset(0f, shift)
        if (gesture == Gesture.LONG_PRESS) {
            drawCircle(accent.copy(alpha = 1f - t), radius = 8.dp.toPx() + 16.dp.toPx() * t, center = start, style = Stroke(2.dp.toPx()))
        } else if (gesture != Gesture.HORIZONTAL) {
            drawLine(accent.copy(alpha = 0.35f), from, to, strokeWidth = (if (fast) 10.dp else 4.dp).toPx(), cap = StrokeCap.Round)
        }
        drawCircle(accent, radius = 8.dp.toPx(), center = to)
    }
}
