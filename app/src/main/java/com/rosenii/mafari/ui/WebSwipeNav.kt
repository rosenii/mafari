/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * 网页左右滑动翻页：手指横滑确认是翻页手势后，网页内容视图跟手平移（像 iOS Safari）；
 * 松手时拖过距离、或甩动速度够快就翻页（向右 = 后退，向左 = 前进），否则弹回。
 *
 * 触摸在「确认是翻页手势」之前只观察、不消费，网页自己的点击 / 滚动不受影响；确认之后消费掉后续事件
 * （网页收到取消），避免一边翻页一边点到链接或横向滚动。
 *
 * 为了不误触，进入「翻页」状态必须同时满足（否则当普通触摸）：
 *  - 单指，起点离屏幕左右边缘 [EDGE_DP] 以上（边缘留给系统返回手势）；
 *  - 按下后 [ENGAGE_MS] 毫秒内横向移动超过 [ENGAGE_DP]，且方向够平（纵向 ≤ 横向的 [ENGAGE_SLOPE]）——
 *    排除长按选字、慢慢拖滑块、上下滚动时的斜滑；
 *  - 这个方向上真有页可翻（没有上一页 / 下一页就不响应）；
 *  - 网页本身在这个方向上还能横向滚动时不进入（宽页面、横向滚动容器要先滚到头；滚动过程中页面位置变了也不进入）。
 * 进入之后：拖过 [COMMIT_DP] / 屏幕宽度的 [COMMIT_FRACTION]，或拖过 [FLING_MIN_DP] 且速度不低于 [FLING_SPEED_DP]/秒才翻页；
 * 中途第二根手指落下则取消。
 *
 * @param enabled 每次按下时读一次：开关、页面状态（主页 / 编辑地址 / 弹层 / 阅读模式 / 全屏）由调用方判断
 * @param canNavigate back=true 问「有没有上一页」，false 问「有没有下一页」
 * @param navigate 真正翻页
 * @param pageKey 翻页后用它的变化判断新页面已经切过来（取网址），最多等 [NAV_WAIT_MS] 毫秒
 * @param onThreshold 拖动中第一次越过翻页距离时回调（震动提示：现在松手会翻页）
 */
internal fun Modifier.webSwipeNav(
    key: Any?,
    scope: CoroutineScope,
    enabled: () -> Boolean,
    contentView: () -> android.view.View,
    canNavigate: (back: Boolean) -> Boolean,
    navigate: (back: Boolean) -> Unit,
    pageKey: () -> Any?,
    onThreshold: () -> Unit,
): Modifier = pointerInput(key) {
    val edge = EDGE_DP.dp.toPx()
    val maxDy = MAX_DY_DP.dp.toPx()
    val engageDist = ENGAGE_DP.dp.toPx()
    val flingMin = FLING_MIN_DP.dp.toPx()
    val flingSpeed = FLING_SPEED_DP.dp.toPx()
    var anim: Job? = null // 松手后的动画（弹回 / 翻页）；动画没结束时不接新的手势

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val width = size.width.toFloat()
        val startX = down.position.x
        val startY = down.position.y
        // 不满足起手条件也要把这一次触摸读完，下一次按下才从头判断；
        // 没启用时不去碰 contentView（主页等状态下取它可能触发内核懒创建）
        var failed = anim?.isActive == true || !enabled() || startX < edge || startX > width - edge
        val v = if (failed) null else contentView()
        val canScrollLeft = v?.canScrollHorizontally(-1) ?: false
        val canScrollRight = v?.canScrollHorizontally(1) ?: false
        val startScrollX = v?.scrollX ?: 0
        val commitDist = max(COMMIT_DP.dp.toPx(), width * COMMIT_FRACTION)
        val t0 = down.uptimeMillis
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)

        var dir = 0 // 0=还没确认 +1=向右滑（后退）-1=向左滑（前进）
        var originX = 0f
        var eff = 0f
        var aborted = false
        var thresholdFired = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
            val multi = event.changes.count { it.pressed } > 1
            tracker.addPosition(ch.uptimeMillis, ch.position)
            val x = ch.position.x
            val y = ch.position.y
            if (dir == 0) {
                if (!failed) {
                    val dx = x - startX
                    val dy = y - startY
                    val adx = abs(dx)
                    val ady = abs(dy)
                    val late = ch.uptimeMillis - t0 > ENGAGE_MS
                    if (multi || ady > maxDy || (late && adx < engageDist)) {
                        failed = true
                    } else if (adx >= engageDist) {
                        val back = dx > 0f
                        val blocked = if (back) canScrollLeft else canScrollRight
                        if (late || ady > adx * ENGAGE_SLOPE || blocked ||
                            abs((v?.scrollX ?: 0) - startScrollX) > 2 || !canNavigate(back)
                        ) {
                            failed = true
                        } else {
                            dir = if (back) 1 else -1
                            originX = x
                        }
                    }
                }
            }
            if (dir != 0) {
                ch.consume() // 确认翻页后网页不再收到这次触摸（收到取消）
                if (multi) aborted = true
                eff = ((x - originX) * dir).coerceIn(0f, width * 0.9f)
                v?.translationX = eff * dir
                if (!thresholdFired && eff >= commitDist) {
                    thresholdFired = true
                    onThreshold()
                }
            }
            if (!ch.pressed) break
        }
        if (dir == 0 || v == null) return@awaitEachGesture

        val speed = tracker.calculateVelocity().x * dir // px/s，朝翻页方向为正
        val commit = !aborted && (eff >= commitDist || (eff >= flingMin && speed >= flingSpeed))
        anim = scope.launch { finishSwipe(v, commit, dir == 1, width, navigate, pageKey) }
    }
}

/** 松手后的动画：不翻页就弹回；翻页就先把当前页滑出去、切页、等新页面就位，再让新页面从反方向滑进来。 */
private suspend fun finishSwipe(
    v: android.view.View,
    commit: Boolean,
    back: Boolean,
    width: Float,
    navigate: (back: Boolean) -> Unit,
    pageKey: () -> Any?,
) {
    try {
        if (!commit) {
            animateX(v, 0f, BOUNCE_MS)
            return
        }
        val out = if (back) width else -width
        animateX(v, out, SLIDE_OUT_MS)
        val before = pageKey()
        navigate(back)
        var waited = 0L
        while (pageKey() == before && waited < NAV_WAIT_MS) {
            delay(16)
            waited += 16
        }
        v.translationX = -out * 0.3f
        animateX(v, 0f, SLIDE_IN_MS)
    } finally {
        v.translationX = 0f // 任何情况（取消 / 离开界面）都不能把内容视图留在偏移位置
    }
}

private suspend fun animateX(v: android.view.View, to: Float, ms: Int) {
    val from = v.translationX
    if (from == to) return
    Animatable(from).animateTo(to, tween(ms, easing = FastOutSlowInEasing)) { v.translationX = value }
}

private const val EDGE_DP = 28
private const val MAX_DY_DP = 56
private const val ENGAGE_DP = 20
private const val ENGAGE_MS = 350L
private const val ENGAGE_SLOPE = 0.4f
private const val COMMIT_DP = 96
private const val COMMIT_FRACTION = 0.25f
private const val FLING_MIN_DP = 56
private const val FLING_SPEED_DP = 900
private const val BOUNCE_MS = 180
private const val SLIDE_OUT_MS = 120
private const val SLIDE_IN_MS = 200
private const val NAV_WAIT_MS = 300L
