/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.rosenii.mafari.engine.webview.OneWayBridge
import com.rosenii.mafari.util.Diag

/**
 * 事件驱动的页面顶栏 / 底栏探测（WebView）。
 *
 * 以前是原生每隔几百毫秒到几秒 evaluateJavascript 一次探测脚本，不管页面有没有变化，探测要读样式和布局，会拖慢网页。
 * 现在探测脚本（[PageTopBar.DETECT_JS] / [PageBottomBar.DETECT_JS]，判据没变）作为文档开始脚本注入页面，只在「可能变了」时跑：
 *  - 页面加载完成 / 窗口尺寸变化（旋转、软键盘）；
 *  - 滚动**停下来**之后（滚动过程中完全不跑）；
 *  - DOM 里有元素增删、或元素的 style / class / hidden 属性变了（栏出现 / 消失 / 切换）；
 *  - 过渡 / 动画结束（栏滑入滑出）。
 * 这些事件都只是置一个「待探测」标记，真正的探测合并到浏览器空闲时（requestIdleCallback）执行，且两次之间至少隔 400ms；
 * 页面后台（document.hidden）时不跑。结果只在变化时通过 [BRIDGE] 回报一次：`"TB"`，T / B 各为 0 或 1（顶栏 / 底栏）。
 * 页面没有任何变化时，这套探测的开销为零。
 */
internal object PageBarWatcher {
    const val BRIDGE = "MafariBars"

    /** 注入的完整脚本：把两段探测 IIFE 包成函数，由调度器按需调用 */
    val SCRIPT: String = "(function(){\n" +
        // 桥对象所有框架都先取走再删；脚本在隔离世界里运行时，页面世界看不到它，这里的 delete 只是保险
        "var MB = window.$BRIDGE; try { delete window.$BRIDGE; } catch (e) {}\n" +
        "if (window.top !== window || !MB) return;\n" +
        "var topFn = function(){ return " + PageTopBar.DETECT_JS + "; };\n" +
        "var botFn = function(){ return " + PageBottomBar.DETECT_JS + "; };\n" +
        """
var last = '', timer = 0, idle = 0, dirty = false, lastRun = 0, scrollT = 0;
function run() {
  timer = 0; idle = 0;
  if (!dirty) return;
  dirty = false;
  if (document.hidden) { dirty = true; return; }
  lastRun = Date.now();
  var t = false, b = false;
  try { t = !!topFn(); } catch (e) {}
  try { b = !!botFn(); } catch (e) {}
  var s = (t ? '1' : '0') + (b ? '1' : '0');
  if (s !== last) { last = s; try { MB.postMessage(s); } catch (e) {} }
}
function schedule(delay) {
  dirty = true;
  if (timer || idle) return;
  var wait = Math.max(delay || 0, 400 - (Date.now() - lastRun));
  timer = setTimeout(function () {
    timer = 0;
    if (window.requestIdleCallback) idle = requestIdleCallback(run, { timeout: 1500 });
    else { idle = 1; setTimeout(run, 50); }
  }, wait > 0 ? wait : 0);
}
// 滚动：只在停下 200ms 后才标记，过程中不探测
window.addEventListener('scroll', function () {
  clearTimeout(scrollT);
  scrollT = setTimeout(function () { schedule(0); }, 200);
}, { passive: true, capture: true });
window.addEventListener('resize', function () { schedule(100); }, { passive: true });
window.addEventListener('load', function () { schedule(300); });
document.addEventListener('DOMContentLoaded', function () { schedule(300); });
document.addEventListener('transitionend', function () { schedule(100); }, true);
document.addEventListener('animationend', function () { schedule(100); }, true);
document.addEventListener('visibilitychange', function () { if (!document.hidden) schedule(0); });
function observe() {
  var root = document.documentElement;
  if (!root) { document.addEventListener('readystatechange', observe, { once: true }); return; }
  // 回调只置标记（很便宜）；childList 在大页面上很频繁，所以合并到空闲时再探测
  new MutationObserver(function () { schedule(300); })
    .observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class', 'hidden'] });
}
observe();
schedule(300);
})();
"""

    /**
     * 安装消息桥 + 文档开始脚本。成功返回 true（此时原生不再轮询）；不支持时返回 false，调用方退回 [runPageBarProbe] 的自适应轮询。
     * 优先装进 Mafari 私有的隔离世界（桥和脚本都只存在于那里，页面世界什么都看不到）；不支持隔离世界时退回页面世界，
     * 脚本在 document-start 取走桥并从 window 删除。
     */
    fun install(tab: BrowserTab): Boolean = runCatching {
        val core = tab.core
        if (core != null && core.available &&
            core.addOneWay(BRIDGE, 8) { tab.onPageBarsMessage(it) } &&
            core.addDocumentStart(SCRIPT)
        ) return true
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        if (!OneWayBridge.install(tab.webView, BRIDGE, 8) { tab.onPageBarsMessage(it) }) return false
        WebViewCompat.addDocumentStartJavaScript(tab.webView, SCRIPT, setOf("*"))
        true
    }.onFailure { Diag.log("page bar watcher install failed: ${it.message}") }.getOrDefault(false)
}

/** 页面回报（主线程；来源 / 主框架 / 长度已在 [OneWayBridge] 校验）："TB"。 */
internal fun BrowserTab.onPageBarsMessage(msg: String) {
    if (msg.length != 2) return
    val top = msg[0] == '1'
    val bottom = msg[1] == '1'
    if (pageHasTopBar != top) pageHasTopBar = top
    if (pageHasBottomBar != bottom) pageHasBottomBar = bottom
}
