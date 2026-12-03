/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.browser

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.delay

/** 探测间隔：页面刚变化时密一点（让留白尽快到位），稳定后拉长到 5 秒 */
private val PROBE_DELAYS_MS = longArrayOf(300, 800, 1500, 3000, 5000)

/**
 * 页面顶栏 / 底栏探测的轮询调度（退路：系统 WebView 不支持文档开始脚本 / 消息桥时才用，正常走 [PageBarWatcher] 事件驱动）。
 *
 * 探测脚本要读样式和布局（getComputedStyle / elementsFromPoint），页面正在加载、滚动、动画时会强制同步重排，拖慢网页。
 * 所以不再固定每 0.8 秒无条件跑，而是：
 *  - 页面加载中不跑（加载完才有意义），App 在后台不跑；
 *  - 页面正在滚动不跑（两次间隔内滚动位置变了就跳过，停下后再探测）；
 *  - 间隔逐步拉长：刚加载完 0.3 / 0.8 / 1.5 / 3 秒各测一次，之后每 5 秒一次。
 * 调用方放在以 tab.id / tab.url 为 key 的 LaunchedEffect 里：换页就从最密的间隔重新开始。
 */
internal suspend fun BrowserTab.runPageBarProbe(probe: suspend () -> Unit) {
    var step = 0
    var lastY = scrollOffsetY
    while (true) {
        delay(PROBE_DELAYS_MS[minOf(step, PROBE_DELAYS_MS.lastIndex)])
        if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) continue
        if (loading) {
            step = 0
            continue
        }
        val y = scrollOffsetY
        val scrolling = y != lastY
        lastY = y
        if (scrolling) continue
        probe()
        step++
    }
}
