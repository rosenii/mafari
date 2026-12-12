/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * 网页上的左右滑动手势：向右滑 = 后退，向左滑 = 前进。只观察触摸、不消费，网页自己的滚动 / 点击不受影响。
 *
 * 为了不误触，必须同时满足（任何一条不满足就当普通触摸）：
 *  - 单指，起点离屏幕左右边缘 [EDGE_DP] 以上（边缘留给系统返回手势）；
 *  - 横向位移够长：不少于 [MIN_DIST_DP]，且不少于屏幕宽度的 [MIN_WIDTH_FRACTION]；
 *  - 方向够平：纵向位移不超过横向的 [MAX_SLOPE]，过程中纵向离开起点超过 [MAX_DY_DP] 就作废（斜着滑 / 上下滚动）；
 *  - 够快：从按下到抬起不超过 [MAX_MS] 毫秒（排除长按选字、慢慢拖滑块 / 进度条）；
 *  - 网页本身在这个方向上还能横向滚动时不触发（宽页面、横向滚动容器要先滚到头；滚动过程中页面位置变了也作废）。
 *
 * @param enabled 每次按下时读一次：开关、页面状态（主页 / 编辑地址 / 弹层 / 阅读模式 / 全屏）由调用方判断
 */
internal fun Modifier.webSwipeNav(
    key: Any?,
    enabled: () -> Boolean,
    contentView: () -> android.view.View,
    onBack: () -> Boolean,
    onForward: () -> Boolean,
    onTriggered: () -> Unit,
): Modifier = pointerInput(key) {
    val edge = EDGE_DP.dp.toPx()
    val maxDy = MAX_DY_DP.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val width = size.width.toFloat()
        val startX = down.position.x
        val startY = down.position.y
        // 不满足起手条件也要把这一次触摸读完，下一次按下才从头判断；
        // 没启用时不去碰 contentView（主页等状态下取它可能触发内核懒创建）
        var failed = !enabled() || startX < edge || startX > width - edge
        val v = if (failed) null else contentView()
        val canScrollLeft = v?.canScrollHorizontally(-1) ?: false
        val canScrollRight = v?.canScrollHorizontally(1) ?: false
        val startScrollX = v?.scrollX ?: 0
        val t0 = down.uptimeMillis
        var endX = startX
        var endY = startY
        var endT = t0
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } > 1) failed = true // 双指缩放等
            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
            endX = ch.position.x
            endY = ch.position.y
            endT = ch.uptimeMillis
            if (abs(endY - startY) > maxDy) failed = true
            if (endT - t0 > MAX_MS) failed = true
            if (!ch.pressed) break
        }
        if (failed) return@awaitEachGesture
        val dx = endX - startX
        val dy = endY - startY
        val minDist = max(MIN_DIST_DP.dp.toPx(), width * MIN_WIDTH_FRACTION)
        if (abs(dx) < minDist || abs(dy) > abs(dx) * MAX_SLOPE) return@awaitEachGesture
        if (v == null || abs(v.scrollX - startScrollX) > 2) return@awaitEachGesture
        val back = dx > 0f // 手指向右 = 内容要往左滚 = 看上一页
        if (back && canScrollLeft) return@awaitEachGesture
        if (!back && canScrollRight) return@awaitEachGesture
        if (if (back) onBack() else onForward()) onTriggered()
    }
}

private const val EDGE_DP = 28
private const val MIN_DIST_DP = 110
private const val MIN_WIDTH_FRACTION = 0.28f
private const val MAX_DY_DP = 56
private const val MAX_SLOPE = 0.35f
private const val MAX_MS = 450L
