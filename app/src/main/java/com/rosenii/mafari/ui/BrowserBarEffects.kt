/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.browser.BrowserTab
import com.rosenii.mafari.browser.pollPageTopBar
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect


/** 底栏自动隐藏：随网页滚动方向收起 / 展开，Gecko 视频全屏时收起，主页与「固定」模式下强制显示；
 *  从 BrowserScreen 拆出，逻辑未改。 */
/**
 * 旧的呼出逻辑开关：用户在栏上主动下滑隐藏后，原先可以靠「页面上滑 / 回到顶部 / 在栏上反向拖动」把栏叫回来。
 * 现在改为只有系统返回手势能呼出，这些旧路径先关掉但代码保留；改成 true 即可恢复旧行为。
 */
internal const val BAR_LEGACY_RECALL = false

/** 栏收起 / 展开、状态栏留白变化之后的稳定期（毫秒）：期间页面因视口变化重排产生的滚动事件不参与判定 */
internal const val BAR_SETTLE_MS = 350L

@Composable
internal fun BrowserUiState.BarAutoHideEffects(
    tab: BrowserTab,
    barFixed: Boolean,
    /** 固定（停靠）栏所在的边；悬浮样式为 null */
    dockedEdge: BarEdge?,
    /** 停靠栏占掉网页区域的高度（像素；底栏含导航栏）。读取函数：取值依赖当前窗口 insets */
    dockedBarPx: () -> Int,
    /** 悬浮三段式：滑动页面时栏缩成小胶囊（[barCompact]），而不是隐藏；此时页面深入栏下（[barOverlap] 跟随 [barCompact]） */
    compactOnScroll: Boolean = false,
) {
    // Gecko 视频全屏：应用自己的顶栏 / 底栏一并收起，退出全屏后恢复
    LaunchedEffect(tab.id, tab.geckoFullscreen) {
        barHidden = tab.geckoFullscreen
    }

    // 回到主页（页面被盖住 / 没有页面）时底栏必须显示：主页自己没有滚动采样，
    // 之前页面滑动收起底栏后的 barHidden 会一直残留，导致主页上唤不出底栏
    LaunchedEffect(tab.id, tab.url.isEmpty()) {
        if (tab.url.isEmpty()) barHidden = false
    }
    // 兜底：主页上 barHidden 任何时候变成 true（比如在底栏上向下拖）都立刻复位。
    // 主页没有滚动手势能把底栏唤回来，收起后底栏会从组合树里移除，再也点不到、拖不到。
    LaunchedEffect(barHidden, tab.url.isEmpty(), tab.geckoFullscreen) {
        if (barHidden && tab.url.isEmpty() && !tab.geckoFullscreen) barHidden = false
    }

    // 栏只要不再隐藏（返回手势呼出、换标签、回到主页、切到固定样式等），「用户主动隐藏」标记随之清掉
    LaunchedEffect(barHidden) {
        if (!barHidden) barUserHidden = false
    }

    // 切到「固定」立即把已收起的底栏显示出来（视频全屏除外）；离开固定样式则页面不再深入栏下
    LaunchedEffect(barFixed) {
        if (barFixed) {
            barHidden = tab.geckoFullscreen
        } else {
            barOverlap = false
        }
    }

    // 离开 悬浮三段式：缩小状态复位
    LaunchedEffect(compactOnScroll) {
        if (!compactOnScroll) barCompact = false
    }

    LaunchedEffect(tab.id, barFixed, dockedEdge, compactOnScroll) {
        if (compactOnScroll) barCompact = false // 换标签：先展开，再按新标签的滚动重新判定
        var last = 0
        var lastShow = 0
        var scrollDownAccum = 0f
        var scrollUpAccum = 0f
        // 栏状态翻转 / 状态栏留白变化会改变视口，页面随之重排并抛出一串滚动事件；这段时间内的事件只更新基准，
        // 不参与收起 / 展开判定，避免「栏收起 → 页面重排 → 判定反转 → 栏展开 → ……」的来回闪烁
        var settleUntil = 0L
        var wasHidden = barHidden
        var wasCompact = barCompact
        var wasKeep = tab.statusKeepLatched
        // 状态栏拉伸的回顶稳定判定 + 熔断（见 StatusInsetPolicy.nextSpent）
        var atTopSince = 0L
        var lastRearmAt = 0L
        var locked = false
        var waitRearm = false
        var lastUrl = tab.url
        var probeWanted = false
        var probeBudget = 3
        while (true) {
            runCatching {
                val hasPage = tab.url.isNotEmpty()
                pageAtTop = StatusInsetPolicy.atTop(pageAtTop, tab.scrollOffsetY, hasPage)
                // 状态栏「拉伸取样」一次性锁存：加载完成后第一次离开顶部用掉，此后只有页面重新加载才重新武装
                val now = android.os.SystemClock.uptimeMillis()
                // 换页（地址变了）才重新武装：只有 loading 抖动、或页面内跳转时页面已滑到中段，不重新拉伸
                val navigated = tab.url != lastUrl && (tab.loading || pageAtTop)
                lastUrl = tab.url
                if (!hasPage || navigated) {
                    locked = false
                    lastRearmAt = 0L
                    tab.statusKeepLatched = false
                    tab.topBarChecked = false
                    tab.statusFrozenColor = null
                    tab.clearStatusSnapshot()
                } else if (tab.pageHasTopBar) {
                    // 加载完成后读一次当前探测结果（探测脚本只在变化时回报，加载期间的回报会被上面清掉）
                    tab.statusKeepLatched = true
                }
                atTopSince = if (pageAtTop) (if (atTopSince == 0L) now else atTopSince) else 0L
                // 抖动过（locked）不再永久熔断，只是要在顶部停得更久才恢复：回到顶部最终一定恢复留白
                val quietNeed = if (locked) StatusInsetPolicy.REARM_LOCKED_QUIET_MS else StatusInsetPolicy.REARM_QUIET_MS
                val quiet = atTopSince != 0L && now - atTopSince >= quietNeed && now >= settleUntil
                val spent = StatusInsetPolicy.nextSpent(tab.statusStretchSpent, tab.loading, hasPage, pageAtTop, quiet, navigated = navigated)
                if (spent != tab.statusStretchSpent) {
                    if (spent) {
                        // 重新武装后很快又被用掉：页面在顶部附近反复抖动，之后恢复要停得更久
                        if (lastRearmAt != 0L && now - lastRearmAt < StatusInsetPolicy.BREAKER_WINDOW_MS) locked = true
                    } else if (hasPage && !tab.loading) {
                        lastRearmAt = now
                    }
                    tab.statusStretchSpent = spent
                    settleUntil = now + BAR_SETTLE_MS
                }
                // 已用掉、页面回到了顶部但还没稳定够久：到点自己醒来再判一次（回顶后不一定还有滚动事件）
                waitRearm = spent && pageAtTop && !quiet
                // 已用掉、本次还没探测到页面顶栏：滑动停下后补几次快速探测（页面顶栏常在上滑时才露出来，
                // 内置探测脚本要等滚动停稳 + 空闲才跑，慢且偶尔漏）
                probeWanted = spent && !tab.statusKeepLatched && !tab.isGecko && !tab.loading && hasPage
                // 状态栏留白随顶栏显隐变化也会改变视口，同样进入稳定期
                if (wasHidden != barHidden || wasCompact != barCompact || wasKeep != tab.statusKeepLatched) {
                    wasKeep = tab.statusKeepLatched
                    wasHidden = barHidden
                    wasCompact = barCompact
                    settleUntil = android.os.SystemClock.uptimeMillis() + BAR_SETTLE_MS
                }
                val settling = android.os.SystemClock.uptimeMillis() < settleUntil
                if (tab.geckoFullscreen) {
                    barHidden = true
                    return@runCatching
                }
                // 悬浮三段式：栏固定显示，但随滚动方向在「完整三段式」和「标题小胶囊」之间切换；
                // 缩小时页面深入栏下（网页铺满屏幕），展开时让出栏的位置。阈值与自动隐藏一致
                if (barFixed && compactOnScroll) {
                    // 用户主动下滑隐藏后保持隐藏，只有系统返回手势能呼出（见 BrowserScreen 的 BackHandler）
                    if (!barUserHidden || BAR_LEGACY_RECALL) barHidden = false
                    if (tab.url.isEmpty()) {
                        barCompact = false
                        barHidden = false // 主页没有任何手势能唤出栏：无论如何不保持隐藏
                        barOverlap = false
                        last = 0
                        lastShow = 0
                        scrollDownAccum = 0f
                        scrollUpAccum = 0f
                        return@runCatching
                    }
                    val offset = tab.scrollOffsetY.coerceAtLeast(0)
                    if (settling && offset > 12) {
                        last = offset
                        scrollDownAccum = 0f
                        scrollUpAccum = 0f
                        lastShow = offset
                        barOverlap = barCompact
                        return@runCatching
                    }
                    val dy = offset - last
                    when {
                        offset <= 12 -> {
                            barCompact = false
                            lastShow = offset
                            scrollDownAccum = 0f
                            scrollUpAccum = 0f
                        }
                        dy > 0 -> {
                            scrollUpAccum = 0f
                            scrollDownAccum += dy
                            if (!tab.loading && scrollDownAccum >= 100f && offset - lastShow >= 96f) {
                                barCompact = true
                                scrollDownAccum = 0f
                                scrollUpAccum = 0f
                            }
                        }
                        dy < 0 -> {
                            scrollDownAccum = 0f
                            scrollUpAccum += -dy
                            if (barCompact && scrollUpAccum >= 120f) {
                                barCompact = false
                                lastShow = offset
                                scrollUpAccum = 0f
                            } else if (!barCompact) {
                                lastShow = offset
                            }
                        }
                    }
                    last = offset
                    barOverlap = barCompact
                    return@runCatching
                }
                // 固定模式：不做滚动隐藏；但页面要随滚动位置深入 / 退出栏下（判定见 BarOverlap）。
                // 主页（没有滚动）、视频全屏以外才判定；换页后偏移被重置，回到顶部自然恢复
                if (barFixed) {
                    barHidden = false
                    barOverlap = if (dockedEdge == null || tab.url.isEmpty()) {
                        false
                    } else {
                        BarOverlap.next(
                            edge = dockedEdge,
                            overlapped = barOverlap,
                            scrollY = tab.scrollOffsetY,
                            remaining = tab.scrollRemainingY,
                            barPx = dockedBarPx(),
                        )
                    }
                    return@runCatching
                }
                // 主页（页面被盖住）上：引擎里的页面可能还在惯性滚动 / 回调滚动事件，
                // 不能让它把底栏重新收起，否则主页上没有任何手势能唤出底栏
                if (tab.url.isEmpty()) {
                    barHidden = false
                    last = tab.scrollOffsetY.coerceAtLeast(0)
                    lastShow = last
                    scrollDownAccum = 0f
                    scrollUpAccum = 0f
                    return@runCatching
                }
                val offset = tab.scrollOffsetY.coerceAtLeast(0)
                if (settling && offset > 12) {
                    last = offset
                    scrollDownAccum = 0f
                    scrollUpAccum = 0f
                    lastShow = offset
                    return@runCatching
                }
                val dy = offset - last
                when {
                    offset <= 12 -> {
                        // 旧的呼出逻辑（回到顶部显示）：用户主动隐藏后禁用，见 BAR_LEGACY_RECALL
                        if (!barUserHidden || BAR_LEGACY_RECALL) barHidden = false
                        lastShow = offset
                        scrollDownAccum = 0f
                        scrollUpAccum = 0f
                    }
                    dy > 0 -> {
                        scrollUpAccum = 0f
                        scrollDownAccum += dy
                        // 向下累计约 100px 且离开顶部足够远才隐藏，降低误触
                        // 页面加载中（重排、滚动位置还在跳）不收起栏
                        if (!tab.loading && scrollDownAccum >= 100f && offset - lastShow >= 96f) {
                            barHidden = true
                            scrollDownAccum = 0f
                            scrollUpAccum = 0f
                        }
                    }
                    dy < 0 -> {
                        scrollDownAccum = 0f
                        // 隐藏后须向上累计约 120px 才恢复，避免轻微回弹就弹出
                        scrollUpAccum += -dy
                        // 旧的呼出逻辑（上滑显示）：用户主动隐藏后禁用，见 BAR_LEGACY_RECALL
                        if (barHidden && scrollUpAccum >= 120f && (!barUserHidden || BAR_LEGACY_RECALL)) {
                            barHidden = false
                            lastShow = offset
                            scrollUpAccum = 0f
                        } else if (!barHidden) {
                            lastShow = offset
                        }
                    }
                }
                last = offset
            }
            // 纯事件驱动：只在引擎滚动事件（CONFLATED 合并，只取最新位置）或下面补发的信号到来时处理一次。
            // 底栏阈值按 dy 累计，与采样间隔无关，所以不再需要 80ms 定时采样，也不再有静止时的超时唤醒。
            if (waitRearm || (probeWanted && probeBudget > 0)) {
                val timeout = if (probeWanted && probeBudget > 0) 200L else StatusInsetPolicy.REARM_QUIET_MS
                val got = kotlinx.coroutines.withTimeoutOrNull(timeout) { tab.scrollSignal.receive() }
                if (got != null) {
                    probeBudget = 3
                } else if (probeWanted && probeBudget > 0) {
                    probeBudget--
                    runCatching { tab.pollPageTopBar() }
                    if (tab.pageHasTopBar) tab.statusKeepLatched = true
                }
            } else {
                tab.scrollSignal.receive()
                probeBudget = 3
            }
        }
    }
    // 没有滚动事件、但偏移 / 状态可能已变的时刻补发一次信号：全屏切换、换页、加载状态变化（导航后偏移被重置）
    LaunchedEffect(tab.id, tab.geckoFullscreen, tab.url, tab.loading) {
        tab.scrollSignal.trySend(Unit)
    }
}
