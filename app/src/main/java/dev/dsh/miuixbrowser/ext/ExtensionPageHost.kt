/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.ValueCallback
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import dev.dsh.miuixbrowser.download.Downloader
import androidx.webkit.WebViewFeature
import dev.dsh.miuixbrowser.engine.webview.WebViewDebug
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * 拓展自己的页面（后台页 / popup / options）的宿主：每个页面一个独立 WebView，用 WebViewAssetLoader 把拓展的虚拟 origin
 * 映射到解包目录，所以不同拓展同源策略天然隔离。页面里的 browser / chrome 由 [ExtensionInjection.buildPage] 注入。
 *
 * 信任模型与 [WebViewExtensionHost] 相同，区别在 Sender：这里是 EXTENSION_PAGE，且 origin 必须等于该拓展的虚拟 origin
 * （由 [PermissionChecker] 核对，取自 WebMessageListener 回调）。contextId 由本类分配，页面无法自称。
 *
 * 所有 WebView 操作都在主线程；调用方负责在主线程调用 [createPage] / [startBackground] 等。
 * 需要真机验证的点：WebViewAssetLoader 对自定义域名的接管；未挂到窗口的隐藏 WebView 里定时器是否被系统节流。
 */
/** 只给 popup / options 页面用的最小视口兜底，避免 100svh/100vh 为 0 时内容区坍缩。 */
/** 拓展页面里的 blob:/data: 下载（file-saver / floccus 导出等）：拦下 <a download>，读成 data URL 交给原生落盘。 */
private const val EXT_BLOB_DOWNLOAD_JS = """(function(){try{
  if (window.__mafariBlobDownloadHook) return;
  window.__mafariBlobDownloadHook = true;
  function save(name, dataUrl){
    try { if (window.MafariExtDownload) window.MafariExtDownload.save(name || 'download', dataUrl); } catch (e) {}
  }
  function handle(a){
    var href = a.href || '';
    var name = a.getAttribute('download') || '';
    if (/^data:/i.test(href)) {
      save(name, href);
      return true;
    }
    if (!/^blob:/i.test(href)) return false;
    fetch(href).then(function(r){ return r.blob(); }).then(function(b){
      var fr = new FileReader();
      fr.onload = function(){ save(name, String(fr.result || '')); };
      fr.readAsDataURL(b);
    }).catch(function(){});
    return true;
  }
  document.addEventListener('click', function(e){
    var t = e.target;
    var a = t && t.closest ? t.closest('a[download]') : null;
    if (!a) return;
    if (handle(a)) { e.preventDefault(); e.stopPropagation(); }
  }, true);
}catch(e){}})()"""

private const val VIEWPORT_FALLBACK_JS = """(function(){try{
  function px(){ return (window.innerHeight || (document.documentElement && document.documentElement.clientHeight) || 0); }
  function apply(){
    var h = px();
    if (h <= 0) return;
    try { document.documentElement.style.setProperty('height', h + 'px', 'important'); } catch (e) {}
    if (document.body) {
      try { document.body.style.setProperty('min-height', h + 'px', 'important'); } catch (e) {}
    }
    var st = document.getElementById('__mafari_vp');
    if (!st) {
      st = document.createElement('style');
      st.id = '__mafari_vp';
      st.textContent = 'html{height:' + h + 'px !important}html,body{min-height:' + h + 'px !important}';
      (document.head || document.documentElement).appendChild(st);
    } else {
      st.textContent = 'html{height:' + h + 'px !important}html,body{min-height:' + h + 'px !important}';
    }
  }
  apply();
  setTimeout(apply, 0);
  setTimeout(apply, 200);
  document.addEventListener('DOMContentLoaded', apply, {once:true});
  window.addEventListener('load', apply, {once:true});
  window.addEventListener('resize', apply);
  // 诊断：只记点击目标的 id/class 与页签容器状态，不记页面文本
  setTimeout(function(){
    try { console.log('[mafari] frame top=' + (window === window.top) + ' api=' + ((typeof browser !== 'undefined') || (typeof chrome !== 'undefined'))); } catch (e) {}
  }, 300);
  document.addEventListener('click', function(e){
    var t = e.target || {};
    setTimeout(function(){
      try {
        var b = document.body;
        console.log('[mafari] click ' + (t.id || t.className || t.tagName) +
          ' cur=' + document.querySelectorAll('.curouter').length +
          ' block=' + document.querySelectorAll('.curouter.block').length +
          ' bodyH=' + (b ? Math.round(b.getBoundingClientRect().height) : 0));
      } catch (x) {}
    }, 300);
  }, true);
}catch(e){}})()"""

class ExtensionPageHost(
    private val appContext: Context,
    private val repo: ExtensionRepository,
    private val runtime: ExtensionRuntime,
    private val broker: MessageBroker,
    private val shim: () -> String,
    private val log: (String) -> Unit = {},
) : EventSink {

    enum class PageKind { BACKGROUND, POPUP, OPTIONS, OFFSCREEN }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loaders = HashMap<String, WebViewAssetLoader>()
    private val pages = HashMap<String, ExtensionPage>() // contextId → page（主线程访问）
    private val backgrounds = HashMap<String, ExtensionPage>() // extId → 后台页（主线程访问）
    private val offscreenPages = HashMap<String, ExtensionPage>() // extId → 单个 offscreen document（主线程访问）
    private val pagesSnapshot = java.util.concurrent.CopyOnWriteArrayList<ExtensionPage>() // emit 用，任意线程读


    /** 后台页就绪 / 消失的通知（主线程回调）。就绪 = onPageFinished 且握手完成，缺一不可：只有握手后才有回复通道可投递 */
    @Volatile var backgroundListener: BackgroundListener? = null

    /** 页面上下文销毁时通知 API 子系统清理按 context 注册的监听器。 */
    @Volatile var onPageDestroyed: ((extId: String, contextId: String) -> Unit)? = null

    /**
     * 拓展页面里点了外链（http / https，且带用户手势）时回调 (extId, url)，由 UI 层用普通标签打开。
     * 页面自己永远不会被导航到别的站点；没设置回调时外链被直接丢弃。
     */
    @Volatile var externalLinkHandler: ((extId: String, url: String) -> Unit)? = null

    /**
     * 拓展调用 `runtime.openOptionsPage()`（path = null，用 manifest 的设置页）或用 tabs.create / tabs.update 打开自己的页面（path = 相对拓展根）时（主线程）回调，由 UI 层用拓展页面 Sheet 打开设置页。
     * 设置页必须跑在 [PageKind.OPTIONS] 的拓展页面里（有桥、有拓展 origin）；放进普通标签只会因为不是
     * web_accessible_resources 而 404。没设置回调时 openOptionsPage 退回旧的开标签行为。
     */
    @Volatile var openOptionsHandler: ((extId: String, path: String?) -> Unit)? = null

    fun isSupported(): Boolean = runCatching {
        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }.getOrDefault(false)

    /** 一个拓展页面。同时是消息投递的目标：握手后有了回复通道才注册进 [MessageBroker] */
    inner class ExtensionPage internal constructor(
        override val contextId: String,
        override val extId: String,
        val pageKind: PageKind,
        val webView: WebView,
    ) : MessageEndpoint {
        override val kind: SenderKind = SenderKind.EXTENSION_PAGE
        override val portPriority: Int = when (pageKind) {
            PageKind.BACKGROUND -> 100
            PageKind.POPUP -> 50
            PageKind.OPTIONS -> 10
            PageKind.OFFSCREEN -> 90
        }
        override val contextType: String = when (pageKind) {
            PageKind.BACKGROUND -> "BACKGROUND"
            PageKind.POPUP -> "POPUP"
            PageKind.OPTIONS -> "TAB"
            PageKind.OFFSCREEN -> "OFFSCREEN_DOCUMENT"
        }
        @Volatile internal var currentUrl: String? = null
        override val documentUrl: String? get() = currentUrl
        override val documentOrigin: String get() = ExtensionOrigins.originFor(extId)

        @Volatile internal var reply: JavaScriptReplyProxy? = null
        /** 这个页面里出现过的所有 frame（主框架 + iframe）的回复通道，事件广播用；有上限避免异常页面堆积 */
        internal val frameReplies = java.util.concurrent.CopyOnWriteArrayList<JavaScriptReplyProxy>()
        /** 本页面的 Port 消息回复通道：portId 在 caller / target 两侧相同，必须按页面分开存，不能全局共用 */
        internal val portReplies = java.util.concurrent.ConcurrentHashMap<String, JavaScriptReplyProxy>()

        /** 页面调用 `window.close()`（popup 常用来关闭自己）时在主线程回调；后台页不设置，等于忽略 */
        @Volatile var onCloseRequested: (() -> Unit)? = null

        /**
         * popup / options 加载后报告内容高度（CSS px，1 CSS px = 1 dp，未计双指缩放）。
         * 面板宽度始终填满 sheet；高度取「内容高度」和 sheet 默认高度里较大的一个（UI 侧再夹到上限），
         * 这样短 popup 不会把 sheet 缩到只剩一小条，长 popup 又能完整展开。
         */
        @Volatile var onContentHeight: ((heightDp: Int) -> Unit)? = null
        internal var registered = false
        internal var finished = false // 主框架 onPageFinished 过（主线程访问）
        internal val readySignal = CompletableDeferred<Unit>()
        internal var readyNotified = false // 已通知过 backgroundListener（主线程访问）

        override fun deliver(cid: String, message: Any?, sender: JSONObject): Boolean {
            val r = reply ?: return false
            val text = JSONObject()
                .put("type", "message")
                .put("cid", cid)
                .put("message", message ?: JSONObject.NULL)
                .put("sender", sender)
                .toString()
            post(r, text)
            return true
        }

        override fun deliverPort(type: String, portId: String, name: String, sender: JSONObject, message: Any?): Boolean {
            val payload = JSONObject().put("type", type).put("portId", portId).put("name", name).put("sender", sender)
            if (type == "portMessage") payload.put("message", message ?: JSONObject.NULL)
            val text = payload.toString()
            // portId 在 caller / target 两侧相同；页面可能有 iframe，消息必须让所有 frame 都尝试一次，
            // 没有该 port 的 frame 会忽略（只打一条 unknown port 日志），有 port 的 frame 正常处理。
            val receivers = LinkedHashSet<JavaScriptReplyProxy>()
            reply?.let { receivers.add(it) }
            frameReplies.forEach { receivers.add(it) }
            if (receivers.isEmpty()) return false
            if (type == "portConnect") portReplies[portId] = reply ?: return false
            for (r in receivers) post(r, text)
            return true
        }

        fun destroy() {
            main.post { destroyNow(this) }
        }
    }

    // ───────────────────────── 创建 / 销毁 ─────────────────────────

    /** 为拓展的某个页面建一个 WebView 并开始加载。[path] 相对拓展根。不支持或安装桥失败时返回 null */
    @SuppressLint("SetJavaScriptEnabled")
    fun createPage(ext: InstalledExtension, pageKind: PageKind, path: String): ExtensionPage? {
        if (!isSupported()) return null
        val id = ext.spec.id
        val plan = ExtensionInjection.buildPage(
            ext, shim(), background = pageKind == PageKind.BACKGROUND, offscreen = pageKind == PageKind.OFFSCREEN,
        )
        plan.warnings.forEach { warning -> log("ext $id injection warning: $warning") }
        val webView = WebView(appContext)
        // 原生 Profile 隔离存储：必须先于 settings / 加载 / evaluateJavascript
        val isolated = ExtensionProfiles.apply(webView, id)
        log("ext $id ${pageKind.name.lowercase()} profile=" + if (isolated) ExtensionProfiles.nameFor(id) else "default（系统 WebView 不支持 MULTI_PROFILE）")
        val page = ExtensionPage(UUID.randomUUID().toString(), id, pageKind, webView)
        try {
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(false)
                // 和普通标签页用同一套排版 / 缩放设置：popup 的 viewport 生效、内容比面板宽时按
                // overview 缩放，并允许双指 / 双击缩放（拓展的功能菜单是给人看的页面，不是后台页）。
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                textZoom = WebViewDebug.pageZoom
            }
            val loader = loaderFor(ext)
            val origin = ExtensionOrigins.originFor(id)
            webView.setWebViewClient(object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    loader.shouldInterceptRequest(request.url)

                // 拓展页面不允许自己导航到别的站点（外链交给 UI 层用标签打开）
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val target = request.url.toString()
                    if (target.startsWith("$origin/")) return false
                    val web = target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true)
                    if (web && request.hasGesture()) externalLinkHandler?.invoke(id, target)
                    return true
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    log("ext $id ${pageKind.name.lowercase()} load error ${error.errorCode} ${error.description}: ${request.url}")
                    if (request.isForMainFrame && !page.readySignal.isCompleted) {
                        page.readySignal.completeExceptionally(ApiException(ErrorCodes.INTERNAL, "扩展页面加载失败：${error.description}"))
                    }
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                    log("ext $id ${pageKind.name.lowercase()} http ${errorResponse.statusCode}: ${request.url}")
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    log("ext $id ${pageKind.name.lowercase()} render process gone (crashed=${detail.didCrash()})")
                    destroyNow(page)
                    return true
                }

                override fun onPageCommitVisible(view: WebView, url: String?) {
                    if (url != null && url.startsWith("$origin/")) {
                        log("ext $id ${pageKind.name.lowercase()} commit-visible url=$url viewport=${view.width}x${view.height}")
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    if (url != null && url.startsWith("$origin/")) {
                        page.currentUrl = url
                        page.finished = true
                        log("ext $id ${pageKind.name.lowercase()} page-finished url=$url viewport=${view.width}x${view.height}")
                        // 记录 DOM 与 Resource Timing 摘要，帮助区分资源加载失败和拓展自身初始化卡住。
                        // 不读取页面正文，不改变页面状态。
                        view.evaluateJavascript(
                            "(function(){try{var e=performance.getEntriesByType('resource')||[];var bad=e.filter(function(x){return x.responseStatus>=400});" +
                                "var b=document.body,k=[];if(b){for(var i=0;i<b.children.length&&i<8;i++){var c=b.children[i],r=c.getBoundingClientRect();" +
                                "k.push((c.tagName||'')+'#'+(c.id||'')+'.'+String(c.className||'').slice(0,40)+':'+Math.round(r.height||0)+'/'+c.children.length);}}" +
                                "return JSON.stringify({state:document.readyState,body:!!b,bodyChildren:b?b.children.length:0,bodyH:b?Math.round(b.getBoundingClientRect().height):0," +
                                "docH:document.documentElement?document.documentElement.scrollHeight:0,innerH:window.innerHeight||0,htmlH:document.documentElement?Math.round(document.documentElement.getBoundingClientRect().height):0,vp:!!document.getElementById('__mafari_vp'),iframes:document.querySelectorAll('iframe').length," +
                                "textLen:b?(b.innerText||'').length:0,kids:k,resources:e.length,failed:bad.slice(0,20).map(function(x){return {name:x.name,status:x.responseStatus||0}})});}catch(x){return JSON.stringify({probeError:String(x)})}})()",
                        ) { result ->
                            log("ext $id ${pageKind.name.lowercase()} dom-probe=${result?.take(1800) ?: "null"}")
                        }
                        maybeNotifyReady(page)
                        if (pageKind == PageKind.POPUP || pageKind == PageKind.OPTIONS) {
                            // 内容里的树 / 列表常常是 onPageFinished 之后异步渲染的，分两次量：先量首屏，再量数据到位后的最终尺寸
                            view.postDelayed({ measureContent(view, page) }, 400)
                            view.postDelayed({ measureContent(view, page) }, 1500)
                        }
                    }
                }
            })
            webView.webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?,
                ): Boolean {
                    if (filePathCallback == null) return false
                    log("ext $id ${pageKind.name.lowercase()} file chooser: mode=${fileChooserParams?.mode} accept=${fileChooserParams?.acceptTypes?.joinToString()}")
                    return ExtPageFileChooser.open(fileChooserParams, filePathCallback)
                }

                override fun onCloseWindow(window: WebView?) {
                    page.onCloseRequested?.invoke()
                }

                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    if (newProgress == 100) {
                        log("ext $id ${page.pageKind.name.lowercase()} progress=100 url=${view.url}")
                    }
                }

                // 拓展页面的 console 输出对调试拓展至关重要；截断避免刷屏
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    log("ext $id ${page.pageKind.name.lowercase()} console.${m.messageLevel().name.lowercase()}: " +
                        "${m.message().take(500)} (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})")
                    return true
                }
            }
            WebViewCompat.addWebMessageListener(webView, plan.bridgeName, plan.originRules) { _, message, sourceOrigin, isMainFrame, reply ->
                onPageMessage(page, message, sourceOrigin.toString(), isMainFrame, reply)
            }
            WebViewCompat.addDocumentStartJavaScript(webView, plan.script, plan.originRules)
            webView.addJavascriptInterface(ExtDownloadBridge(), "MafariExtDownload")
            if (pageKind == PageKind.OPTIONS || pageKind == PageKind.POPUP) {
                WebViewCompat.addDocumentStartJavaScript(webView, EXT_BLOB_DOWNLOAD_JS, setOf("*"))
            }
            if (pageKind == PageKind.OPTIONS) {
                // 管理页常用 100vh/100svh + 绝对定位内容区。部分 WebView 在页面起步时把
                // svh/vh 算成 0，body 高度坍缩，内容区（position:absolute;top:0;bottom:0）也跟着为 0。
                // 用一个最小视口兜底：只设 min-height，不覆盖页面自己的 height。
                WebViewCompat.addDocumentStartJavaScript(webView, VIEWPORT_FALLBACK_JS, setOf("*"))
            }
        } catch (e: Exception) {
            log("ext $id: page install failed ${e.message}")
            runCatching { webView.destroy() }
            return null
        }
        pages[page.contextId] = page
        pagesSnapshot.add(page)
        val url = ExtensionOrigins.urlFor(id, path)
        if (pageKind == PageKind.BACKGROUND || pageKind == PageKind.OFFSCREEN) {
            // 后台页和 offscreen document 都是隐藏的扩展运行上下文，不依赖 UI 挂载。
            webView.onResume()
            webView.resumeTimers()
            webView.loadUrl(url)
        } else {
            // popup / options 是给人看的：必须等 WebView 挂上窗口再开始加载。
            // 还没挂窗口就加载，页面起步时视口是 0×0 且不可见，requestAnimationFrame 不会触发；
            // 而拓展（如 uBO）的 popup 要等若干帧之后才把 body 的 loading（opacity:0）去掉，结果就是一块空白。
            // 仅 attached 不够：Compose/BottomSheet 可能先 attach、后完成测量布局。
            // uBO 等 popup 会在若干 requestAnimationFrame 后解除 loading/opacity 隐藏；
            // 若首帧时 viewport 仍为 0×0，页面可能一直停留在白屏状态。
            var started = false
            var layoutListener: View.OnLayoutChangeListener? = null
            fun startWhenVisibleAndLaidOut() {
                if (started || pages[page.contextId] !== page || !webView.isAttachedToWindow) return
                if (webView.width <= 0 || webView.height <= 0) return
                started = true
                layoutListener?.let(webView::removeOnLayoutChangeListener)
                webView.onResume()
                webView.resumeTimers()
                log("ext $id ${pageKind.name.lowercase()} load $url viewport=${webView.width}x${webView.height}")
                webView.loadUrl(url)
            }
            val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                startWhenVisibleAndLaidOut()
            }
            layoutListener = listener
            webView.addOnLayoutChangeListener(listener)
            if (webView.isAttachedToWindow) {
                startWhenVisibleAndLaidOut()
            } else {
                webView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        startWhenVisibleAndLaidOut()
                    }

                    override fun onViewDetachedFromWindow(v: View) {}
                })
            }
        }
        return page
    }

    /** 启动拓展的后台页（隐藏 WebView）。没有后台、已在运行或不支持时返回 null */
    fun startBackground(ext: InstalledExtension): ExtensionPage? {
        val id = ext.spec.id
        if (backgrounds.containsKey(id)) return null
        val entry = ExtensionPages.backgroundEntry(ext) ?: return null
        val page = createPage(ext, PageKind.BACKGROUND, entry.path) ?: return null
        backgrounds[id] = page
        broker.expectBackground(id)
        // 未挂窗口的 WebView 默认可能被暂停：显式恢复。是否仍被节流需要真机验证
        page.webView.onResume()
        page.webView.resumeTimers()
        return page
    }

    fun stopBackground(extId: String) {
        backgrounds.remove(extId)?.let { destroyNow(it) }
    }

    /** MV3 offscreen document：每个扩展最多一个；调用方必须在主线程。 */
    fun createOffscreen(ext: InstalledExtension, path: String): ExtensionPage? {
        if (offscreenPages.containsKey(ext.spec.id)) return null
        val page = createPage(ext, PageKind.OFFSCREEN, path) ?: return null
        offscreenPages[ext.spec.id] = page
        return page
    }

    fun hasOffscreen(extId: String): Boolean = offscreenPages[extId]?.let { pages[it.contextId] === it } == true

    fun closeOffscreen(extId: String): Boolean {
        val page = offscreenPages.remove(extId) ?: return false
        destroyNow(page)
        return true
    }

    /** 启动所有已启用、引擎含 WEBVIEW、有后台的拓展 */
    fun startAllBackgrounds() {
        for (ext in repo.list()) {
            if (ext.enabled && EngineKind.WEBVIEW in ext.engines) startBackground(ext)
        }
    }

    /** 拓展停用 / 卸载 / 更新前：销毁它所有页面并清掉投递目标与连接 */
    fun shutdown(extId: String) {
        backgrounds.remove(extId)
        offscreenPages.remove(extId)
        pages.values.filter { it.extId == extId }.forEach { destroyNow(it) }
        broker.unregisterExtension(extId)
        loaders.remove(ExtensionOrigins.hostFor(extId))
    }

    /** popup / options 量一次内容尺寸，回调给 UI；页面已销毁时忽略 */
    private fun measureContent(view: WebView, page: ExtensionPage) {
        if (pages[page.contextId] !== page || page.onContentHeight == null) return
        view.evaluateJavascript(
            "(function(){try{var b=document.body;if(!b)return '';" +
                "var r=b.getBoundingClientRect();" +
                "var h=Math.ceil(Math.max(r.height||0,b.scrollHeight||0));" +
                "return ''+h;}catch(e){return ''}})()",
        ) { result ->
            val raw = result?.trim()?.trim('"') ?: return@evaluateJavascript
            val h = raw.toIntOrNull() ?: return@evaluateJavascript
            log("ext ${page.extId} ${page.pageKind.name.lowercase()} content-height=$h")
            if (h in 1..8000) page.onContentHeight?.invoke(h)
        }
    }

    /** 后台页同时满足「加载完」和「已握手」才算就绪；通知只发一次（页面自己 reload 不重发） */
    private fun maybeNotifyReady(page: ExtensionPage) {
        if (!page.finished || page.reply == null || pages[page.contextId] !== page) return
        page.readySignal.complete(Unit)
        if (page.pageKind != PageKind.BACKGROUND || page.readyNotified) return
        page.readyNotified = true
        backgroundListener?.let { runCatching { it.onBackgroundReady(page.extId) } }
    }

    private fun destroyNow(page: ExtensionPage) {
        if (page.readyNotified) {
            page.readyNotified = false
            backgroundListener?.let { runCatching { it.onBackgroundGone(page.extId) } }
        }
        pages.remove(page.contextId)
        pagesSnapshot.remove(page)
        page.portReplies.clear()
        page.frameReplies.clear()
        if (!page.readySignal.isCompleted) {
            page.readySignal.completeExceptionally(ApiException(ErrorCodes.UNSUPPORTED, "扩展页面上下文已关闭"))
        }
        if (backgrounds[page.extId] === page) backgrounds.remove(page.extId)
        if (offscreenPages[page.extId] === page) offscreenPages.remove(page.extId)
        broker.unregister(page.contextId)
        runCatching { onPageDestroyed?.invoke(page.extId, page.contextId) }
        page.reply = null
        page.onCloseRequested = null
        page.onContentHeight = null
        runCatching {
            page.webView.stopLoading()
            // popup 的 WebView 可能还挂在 Sheet 的视图树上：先摘下来再销毁，否则系统会报「destroy while still attached」
            (page.webView.parent as? ViewGroup)?.removeView(page.webView)
            page.webView.destroy()
        }
    }

    inner class ExtDownloadBridge {
        @JavascriptInterface
        fun save(name: String?, dataUrl: String?) {
            val data = dataUrl ?: return
            if (!data.startsWith("data:", ignoreCase = true)) return
            val fileName = (name ?: "download").replace('/', '_').replace('\\', '_').take(120).ifBlank { "download" }
            val ok = runCatching { Downloader.saveDataUri(appContext, data, fileName) }.getOrDefault(false)
            main.post { log("ext blob download: $fileName ok=$ok") }
        }
    }

    private fun loaderFor(ext: InstalledExtension): WebViewAssetLoader {
        val id = ext.spec.id
        return loaders.getOrPut(ExtensionOrigins.hostFor(id)) {
            WebViewAssetLoader.Builder()
                .setDomain(ExtensionOrigins.hostFor(id))
                .setHttpAllowed(false)
                .addPathHandler("/", PathHandler(repo, id))
                .build()
        }
    }

    private fun errorResponse(status: Int, reason: String, message: String): WebResourceResponse =
        WebResourceResponse(
            "text/plain", "utf-8", status, reason,
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
            ByteArrayInputStream(message.toByteArray(Charsets.UTF_8)),
        )

    private inner class PathHandler(private val repo: ExtensionRepository, private val id: String) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            // 每次请求都重新取：拓展停用 / 更新后立刻生效。拓展 origin 下的未知资源必须明确 404，
            // 不能返回 null 让 WebView 再把虚拟域名当普通网络主机尝试请求。
            val ext = repo.get(id)?.takeIf { it.enabled }
            if (ext == null) {
                log("ext $id resource gone (disabled or uninstalled): /$path")
                return errorResponse(410, "Gone", "Extension is disabled or unavailable")
            }
            val res = ExtensionPages.open(ext, path)
            if (res == null) {
                log("ext $id resource MISS 404: /$path")
                return errorResponse(404, "Not Found", "Extension resource not found")
            }
            val stream = res.file?.inputStream() ?: ByteArrayInputStream(res.bytes ?: ByteArray(0))
            val textual = res.mime.startsWith("text/") || res.mime == "application/json" || res.mime == "application/xml" || res.mime.endsWith("+xml")
            val length = res.file?.length() ?: (res.bytes?.size?.toLong() ?: 0L)
            log("ext $id resource HIT 200: /$path mime=${res.mime} bytes=$length")
            return WebResourceResponse(
                res.mime,
                if (textual || res.mime == "application/javascript") "utf-8" else null,
                200,
                "OK",
                mapOf("Cache-Control" to "no-store"),
                stream,
            )
        }
    }

    // ───────────────────────── 消息 ─────────────────────────

    private fun onPageMessage(
        page: ExtensionPage,
        message: WebMessageCompat,
        origin: String,
        isMainFrame: Boolean,
        reply: JavaScriptReplyProxy,
    ) {
        if (message.type != WebMessageCompat.TYPE_STRING) return
        val text = message.data ?: return

        // 回复通道只认主框架：投递目标是「页面」，不是页面里的某个 iframe
        if (page.frameReplies.size < 8) page.frameReplies.addIfAbsent(reply)
        if (isMainFrame) {
            page.reply = reply
            if (!page.registered) {
                log("ext ${page.extId} ${page.pageKind.name.lowercase()} bridge-ready origin=$origin")
                page.registered = true
                broker.register(page)
                if (page.pageKind == PageKind.BACKGROUND) broker.backgroundReady(page.extId)
            }
            maybeNotifyReady(page)
        }

        val req = try {
            ApiProtocol.parseRequest(text)
        } catch (e: ApiException) {
            post(reply, ApiProtocol.error(ApiProtocol.bestEffortId(text), e.code, e.message ?: ""))
            return
        }
        if (req.extId != page.extId) {
            post(reply, ApiProtocol.error(req.id, ErrorCodes.BAD_REQUEST, "extId 与连接不符"))
            return
        }
        // 回调在主线程：主框架直接取 WebView 当前网址（popup / options / 后台页都是 origin 下的真实路径）；子框架只能给 origin/
        val url = (if (isMainFrame) page.webView.url?.takeIf { it.startsWith("$origin/") } else null) ?: (origin.trimEnd('/') + "/")
        val sender = Sender(SenderKind.EXTENSION_PAGE, origin, isMainFrame, null, page.contextId, url)
        log("ext ${page.extId} ${page.pageKind.name.lowercase()} api-> ${req.api} id=${req.id} frame=${if (isMainFrame) "main" else "iframe"}")
        scope.launch {
            val response = runtime.handle(text, sender)
            val result = runCatching { JSONObject(response) }.getOrNull()
            val error = result?.optJSONObject("error")
            if (error != null) {
                log("ext ${page.extId} ${page.pageKind.name.lowercase()} api<- ${req.api} error=${error.optString("code")}")
            } else {
                log("ext ${page.extId} ${page.pageKind.name.lowercase()} api<- ${req.api} ok=${result?.optBoolean("ok", false) == true}")
            }
            if (req.api == "runtime.connect" && result?.optBoolean("ok") == true) {
                val pid = result.optString("result")
                if (pid.isNotEmpty()) {
                    page.portReplies[pid] = reply
                    log("ext ${page.extId} ${page.pageKind.name.lowercase()} runtime.connect port=${pid.take(8)} frame=${if (isMainFrame) "main" else "iframe"}")
                }
            }
            post(reply, response)
        }
    }

    private fun post(reply: JavaScriptReplyProxy, text: String) {
        main.post { runCatching { reply.postMessage(text) } }
    }

    /** 向某个拓展所有在线页面推送事件（storage.onChanged 等） */
    fun emitEvent(extId: String, event: String, payload: JSONObject) = emit(extId, event, payload)

    override fun emit(extId: String, event: String, payload: JSONObject) {
        val text = JSONObject().put("event", event).put("payload", payload).toString()
        for (p in pagesSnapshot) {
            if (p.extId != extId) continue
            if (p.frameReplies.isEmpty()) p.reply?.let { post(it, text) }
            else for (r in p.frameReplies) post(r, text)
        }
    }
}
