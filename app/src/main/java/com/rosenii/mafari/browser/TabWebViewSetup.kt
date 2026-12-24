/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import com.rosenii.mafari.books.data.BookImportLink
import com.rosenii.mafari.adblock.AdBlock
import com.rosenii.mafari.appContainer
import com.rosenii.mafari.adblock.AdBlockBridge
import com.rosenii.mafari.adblock.RequestLog
import com.rosenii.mafari.crypto.TrustedChannel
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.DESKTOP_UA
import com.rosenii.mafari.data.PrivacyStats
import com.rosenii.mafari.data.TabDb
import com.rosenii.mafari.data.TabThumbs
import com.rosenii.mafari.download.Downloader
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.GeckoTabOps
import com.rosenii.mafari.engine.TabEngineOps
import com.rosenii.mafari.engine.WebViewTabOps
import com.rosenii.mafari.engine.gecko.GeckoGm
import com.rosenii.mafari.engine.gecko.GeckoReader
import com.rosenii.mafari.engine.gecko.GeckoSitePerms
import com.rosenii.mafari.engine.gecko.GeckoTabEngine
import com.rosenii.mafari.engine.webview.FingerprintInjector
import com.rosenii.mafari.engine.webview.FpFallbackBridge
import com.rosenii.mafari.engine.webview.WebOrigin
import com.rosenii.mafari.engine.webview.WebViewDebug
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.script.GmBridge
import com.rosenii.mafari.script.ScriptResources
import com.rosenii.mafari.script.UserScript
import com.rosenii.mafari.script.UserscriptEngine
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.util.Diag
import com.rosenii.mafari.util.ErrorPages
import com.rosenii.mafari.util.ErrorSpec
import com.rosenii.mafari.util.LocalHtml
import com.rosenii.mafari.util.isSameSite
import com.rosenii.mafari.util.isUserScriptUrl
import com.rosenii.mafari.util.toUrl

/**
 * WebView 内核标签的初始化（从 BrowserTab 拆出）：JS 桥、WebSettings、WebViewClient / WebChromeClient、
 * 下载 / 下拉刷新 / 长按监听。写成 [BrowserTab] 的扩展函数，所以函数体里直接访问标签的成员；
 * 它用到的状态（页面主机名、SSL 例外、权限模式等）仍存放在 [BrowserTab] 里，已放宽为 internal。
 * 由 BrowserTab 的 init 在所有属性初始化完毕后调用（仅 WebView 内核）。
 */
/**
 * 给非无痕的 WebView 标签接上拓展的 NavigationListener（只接一次）。拓展就绪前（[com.rosenii.mafari.ext.ExtStartupGate]）
 * 拓展系统不存在，什么都不做；就绪后由 [BrowserTab.applyWebExtensions] 补接。主线程调用。
 */
internal fun BrowserTab.attachWebNavigationIfNeeded() {
    if (incognito || webNavAttached) return
    val system = appContext.appContainer.webExtensionsOrNull ?: return
    webNavAttached = true
    runCatching { system.attachNavigationListener(webView, id) }
        .onFailure { Diag.log("webnav: NavigationListener attach failed ${it.message}") }
}

/**
 * 缓解偶发的整页文字模糊（推测：硬件层里留着低清的旧画面）。
 * 等当前内容可绘制后让 WebView 重绘硬件层，稍后再补一次（高清栅格可能晚到）。
 */
private fun redrawWebLayer(view: WebView) {
    view.postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
        override fun onComplete(requestId: Long) {
            view.invalidate()
            view.postDelayed({ view.invalidate() }, 500L)
        }
    })
}

@SuppressLint("SetJavaScriptEnabled")
internal fun BrowserTab.setupWebView() {
    com.rosenii.mafari.engine.webview.WebViewSpeculative.noteWebViewCreated()
    // 显式开启 WebView 的硬件层：WebView 内容进 GPU 离屏层后，被 layerBackdrop 录制并送入 RuntimeShader
    // 时不再整页闪烁 / 崩溃，底栏、弹窗才能在网页态下采样 WebView 使用高级材质（miuix-glass / 液态玻璃）。
    webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    // 原生滚动回调（API 23+）：底栏收起 / 展开由滚动事件唤醒，不再靠定时轮询
    webView.setOnScrollChangeListener { _, _, _, _, _ -> scrollSignal.trySend(Unit) }
    // 隔离世界中枢必须最先装：后面的翻译 / 元素标记 / 顶底栏桥优先装在它里面
    val coreOk = core?.install() == true
    // 元素隐藏桥：优先 WebMessageListener（host 由系统按来源给出）；不支持时退回旧的同步桥
    val cosmeticAllowed = { !incognito || adblockInIncognito }
    if (!com.rosenii.mafari.engine.webview.CosmeticBridge.install(webView, cosmeticAllowed)) {
        runCatching { webView.addJavascriptInterface(AdBlockBridge(cosmeticAllowed), "MafariAdblock") }
    }
    // MafariBlob：对象由 addJavascriptInterface 注入所有框架；mafari_blob_cache.js 在 document-start（页面脚本之前）取走并删除，
    // 之后只能经口令事件取用（见 TabBlob）。不支持 document-start 脚本的旧 WebView 上它仍留在 window 上。
    runCatching { webView.addJavascriptInterface(blob.bridge, "MafariBlob") }
    // 页内翻译：页面脚本经它把待译文本交给原生（只在翻译进行中受理）。单向消息，优先 WebMessageListener
    // （只受理主框架 http(s) 来源）；系统 WebView 不支持时退回 addJavascriptInterface
    if (!(coreOk && core!!.addOneWay("MafariTr", TabTranslate.MAX_WEB_MESSAGE_CHARS) { translate.onWebMessage(it) }) &&
        !com.rosenii.mafari.engine.webview.OneWayBridge.install(webView, "MafariTr", TabTranslate.MAX_WEB_MESSAGE_CHARS) { translate.onWebMessage(it) }
    ) {
        runCatching { webView.addJavascriptInterface(translate.webBridge(), "MafariTr") }
    }
    installMediaSniff()
    barWatcherActive = PageBarWatcher.install(this)
    // 仅降级路径：WebView 不支持 DOCUMENT_START_SCRIPT 时才安装无参的指纹桥；主路径不向页面暴露任何指纹接口
    val fp = fpInjector ?: return
    if (!fp.docStartSupported) {
        runCatching { webView.addJavascriptInterface(FpFallbackBridge(fp), "MafariFp") }
    }
    // 落在未预注册 origin 时的兜底：重载走带请求头的 loadUrl；STOP 策略在页面上给出提示
    fp.loader = { target -> loadUrl(target) }
    fp.onUnprotectedBlocked = { target ->
        loading = false
        errorText = tr("指纹保护：{0} 未能在加载前注册保护，已停止加载", runCatching { Uri.parse(target).host }.getOrNull().orEmpty())
    }
    // 密码填充 / 保存：和 Gecko 标签同一套应用内弹窗（见 WebLoginChannel）。装上后关掉本 WebView 的系统自动填充，
    // 否则系统的下拉 / 保存提示会和应用弹窗同时出现；不支持（WebView 太旧）时保持系统自动填充不变
    runCatching {
        val ok = WebLoginChannel(object : WebLoginChannel.Host {
            override val appContext: Context get() = this@setupWebView.appContext
            override val incognito: Boolean get() = this@setupWebView.incognito
            override fun activity() = geckoActivity()
            override fun currentUrl() = url
            override fun showPrompt(p: LoginPrompt): Boolean {
                val ui = onLoginPrompt ?: return false
                ui(p)
                return true
            }
        }).install(webView)
        if (ok) webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }.onFailure { Diag.log("web login channel failed: ${it.message}") }
    TabBlob.cleanStaleFiles(appContext)
    runCatching {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // 社区通用：缓存 createObjectURL 的 Blob，extractBlob 直接读，避免 fetch blob: 失败
            runCatching {
                // 全文只读一次（启动预热线程已提前读好，见 StartupWarmup），每个标签不再在主线程上打开 asset
                val cacheJs = (InjectAssets.read(appContext, "mafari_blob_cache.js") ?: error("mafari_blob_cache.js missing"))
                    .replace("/*@MAFARI_BLOB_EVT@*/", com.rosenii.mafari.engine.webview.PageSecrets.blobEvent)
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(webView, cacheJs, setOf("*"))
            }.onFailure { Diag.log("blob cache install failed: ${it.message}") }
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(webView, AdBlock.documentStartScript(), setOf("*"))
            // 指纹保护不在这里注册：它按 origin 注册（fpInjector?.prepare），配置内联在各 origin 自己的脚本里
            adblockDocStart = true
        }
        AdBlock.installServiceWorkerHook()
    }.onFailure { Diag.log("adblock: document-start install failed ${it.message}") }
    runCatching {
        // 原生能力实现（xhr / 下载 / 通知 / 文件流 / Cookie）：隔离世界通道 GmChannel 与旧桥共用这一个实例，先建出来交给 tab.gmBridge。
        // 旧桥 MafariGM（页面世界里的 JS 接口，所有框架可见）只在系统 WebView 不支持隔离世界、或通道装不上时才挂上，
        // 见 TabScripts.ensureLegacyBridge：支持的设备上页面世界里没有任何原生入口。
        val gmBridge = GmBridge(
            appContext,
            { webView },
            { id, target, active -> onGmOpenTab?.invoke(id, target, active) },
            { link, name, onResult ->
                val gm = onGmDownload
                if (gm != null) {
                    gm(link, name, onResult)
                } else {
                    onDownload?.invoke(
                        link,
                        null,
                        if (name.isBlank()) null else "attachment; filename=\"$name\"",
                        null,
                    )
                    onResult?.invoke(false, "unsupported")
                }
            },
            { id -> onGmCloseTab?.invoke(id) },
            { resolveActivity() },
            )
        this.gmBridge = gmBridge
        if (!com.rosenii.mafari.script.GmChannel.isSupported()) scripts.ensureLegacyBridge()
    }
    // 不再向网站发送 X-Requested-With（其值是本应用包名，会暴露「在 App 内置浏览器里」）
    runCatching {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
    }
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        loadWithOverviewMode = true
        useWideViewPort = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
        textZoom = WebViewDebug.pageZoom
        mediaPlaybackRequiresUserGesture = false
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        cacheMode = WebSettings.LOAD_DEFAULT
        // 「用 Mafari 打开 HTML 文件」要加载 file:// 副本（targetSdk ≥ 30 默认关）。具体放行范围由
        // shouldInterceptRequest / shouldOverrideUrlLoading / WebViewNavigate 里的 LocalHtml 校验限定在副本目录内；
        // file 页面读其他 file / 跨源（FromFileURLs）仍然明确关闭
        allowFileAccess = true
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        userAgentString = userAgentString.replace("; wv", "")
    }
    // 图标由应用自己的 FaviconLoader 取，不读 WebView 的图标：别让 WebView 每次导航再下载一遍
    com.rosenii.mafari.engine.webview.WebViewNetSavings.disableFaviconDownload(webView)
    // 先固定系统默认 UA（之后 applyUserAgent 会覆盖 settings.userAgentString）
    runCatching { defaultUserAgent.length }
    // 打开 WebView 的 WebAuthn（Passkey）支持。
    // 注意：之前这里传的是 SUPPORT_NONE，等于主动关闭了 Passkey。
    // 浏览器需要对任意网站的 origin 生效 → 优先 FOR_BROWSER；
    // 若 WebView / 系统不接受（读回仍是 NONE），退回 FOR_APP。
    runCatching {
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_AUTHENTICATION)) {
            val settings = webView.settings
            androidx.webkit.WebSettingsCompat.setWebAuthenticationSupport(
                settings,
                androidx.webkit.WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER,
            )
            var mode = androidx.webkit.WebSettingsCompat.getWebAuthenticationSupport(settings)
            if (mode == androidx.webkit.WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE) {
                androidx.webkit.WebSettingsCompat.setWebAuthenticationSupport(
                    settings,
                    androidx.webkit.WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP,
                )
                mode = androidx.webkit.WebSettingsCompat.getWebAuthenticationSupport(settings)
            }
            Diag.log("passkey: WebAuthn support mode=$mode")
        } else {
            Diag.log("passkey: WEB_AUTHENTICATION not supported by this WebView")
        }
    }.onFailure { Diag.log("passkey: enable failed ${it.message}") }
    // 默认浅色底；深浅色由 applyDisplayTheme 按应用主题覆盖
    webView.setBackgroundColor(0xFFFFFFFF.toInt())
    // 按 WebView 所在 Profile 的 CookieManager 设（无痕标签有自己的，不能顺手把默认 Profile 的开关也改了）
    com.rosenii.mafari.engine.webview.IncognitoProfile.cookieManagerFor(webView).apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, true)
    }

    // 非无痕标签：主文档的 committed / completed / webRequest 响应交给 NavigationListener（系统 WebView 支持时）。
    // 必须在首次加载前注册；不支持就保持下面 WebViewClient 的近似路径。
    // 拓展晚加载：冷启动期间拓展系统视为不存在（见 ExtStartupGate），这里不会创建它；就绪后由 applyWebExtensions 补接。
    attachWebNavigationIfNeeded()

    var lastVisitedHistoryUrl: String? = url
    webView.webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView, rawUrl: String?, favicon: Bitmap?) {
            val pageUrl = com.rosenii.mafari.net.ech.EchLocal.toReal(rawUrl)
            core?.invalidate() // 旧文档的隔离世界回复通道作废，等新文档的 hello
            // 换了地址就不再沿用上一个地址的 5xx 重试计数（重试本身重新加载同一地址，不会清零）
            if (httpRetryUrl != null && !ErrorPages.sameUrl(pageUrl, httpRetryUrl)) {
                httpRetryUrl = null
                httpRetryCount = 0
            }
            if (!incognito) WebViewDebug.logPage("start", pageUrl)
            if (!incognito && !pageUrl.isNullOrBlank()) {
                val ext = appContext.appContainer.webExtensionsOrNull
                // loadUrl() 等程序化导航可能不会经过 shouldOverrideUrlLoading；这里补齐 beforeNavigate。
                ext?.onWebNavigationStarted(id, pageUrl)
                lastVisitedHistoryUrl = pageUrl
            }
            requestLog.clear() // 换页：本页请求重新统计
            webSniffs.clear() // 换页：本页嗅探到的视频重新统计
            pageAdBlocked.set(0)
            // 错误页 / 其它 data: 页面不改写地址栏：失败的网址要保留，刷新才能重试它
            val dataPageOverError = webErrorFor != null && pageUrl?.startsWith("data:", ignoreCase = true) == true
            if (!parked && !dataPageOverError) pageUrl?.let { url = it }
            // 错误页自己的加载（紧跟在显示之后）不算；之后再导航（包括错误页上的「重试」链接）就不再是错误页了
            if (!pageUrl.isNullOrBlank() && !pageUrl.startsWith("data:", ignoreCase = true) &&
                !pageUrl.startsWith("about:", ignoreCase = true)
            ) {
                if (pageUrl.startsWith("http://", ignoreCase = true) || pageUrl.startsWith("https://", ignoreCase = true)) lastWebUrl = pageUrl
                // 重新加载同一个失败地址时不在这里清：WebView 还停在错误页的 data: 项上，等新页面真正显示（onPageCommitVisible）再清
                if (!ErrorPages.sameUrl(pageUrl, webErrorFor) &&
                    android.os.SystemClock.uptimeMillis() - webErrorShownAt > 1_000L
                ) webErrorFor = null
            }
            pageHost = runCatching { Uri.parse(pageUrl).host }.getOrNull().orEmpty()
            reader.reset()
    translate.onNavigation()
            applyMediaGesture()
            // 新文档：上一页的顶栏探测结果和状态栏截图作废（否则旧的「带顶栏」会锁到新页面上）
            pageHasTopBar = false
            topBarMisses = 0
            statusKeepLatched = false
            topBarChecked = false
            statusFrozenColor = null
            clearStatusSnapshot()
            loading = true
            errorText = null
            syncNav()
            syncUserScripts()
            if (!adblockDocStart) view.evaluateJavascript(AdBlock.documentStartScript(), null)
            // 主路径：补注册（只对之后的加载生效）；降级路径：补跑脚本
            fpInjector?.onPageStarted(pageUrl)
        }

        override fun onPageCommitVisible(view: WebView, rawUrl: String?) {
            redrawWebLayer(view)
            val pageUrl = com.rosenii.mafari.net.ech.EchLocal.toReal(rawUrl)
            // 新页面已经取代错误页显示出来：之后的刷新才可以直接 reload()
            if (webErrorFor != null && !pageUrl.isNullOrBlank() && !pageUrl.startsWith("data:", ignoreCase = true) &&
                android.os.SystemClock.uptimeMillis() - webErrorShownAt > 1_000L
            ) webErrorFor = null
            if (!incognito && !pageUrl.isNullOrBlank()) {
                appContext.appContainer.webExtensionsOrNull?.onWebRequestMainFrameResponseStarted(id, pageUrl)
                appContext.appContainer.webExtensionsOrNull?.onWebNavigationCommitted(id, pageUrl)
            }
        }

        override fun onPageFinished(view: WebView, rawUrl: String?) {
            redrawWebLayer(view)
            val pageUrl = com.rosenii.mafari.net.ech.EchLocal.toReal(rawUrl)
            if (!incognito) WebViewDebug.logPage("finish", pageUrl)
            // 拓展晚加载：第一个网页加载完成后才开始（已开闸则是空操作）
            if (!com.rosenii.mafari.ext.ExtStartupGate.ready && !pageUrl.isNullOrBlank() && !pageUrl.startsWith("about:")) {
                com.rosenii.mafari.ext.ExtStartupGate.scheduleOpen(
                    appContext,
                    com.rosenii.mafari.StartupCoordinator.EXT_AFTER_PAGE_FINISHED_DELAY_MS,
                    "first page finished",
                )
            }
            if (!incognito && !pageUrl.isNullOrBlank()) {
                appContext.appContainer.webExtensionsOrNull?.onWebNavigationCompleted(id, pageUrl)
                appContext.appContainer.webExtensionsOrNull?.onWebRequestMainFrameCompleted(id, pageUrl)
            }
            if (!pageUrl.isNullOrBlank()) lastVisitedHistoryUrl = pageUrl
            // 原生播放器正在播放：新文档里的拦截标记已丢，重新套上
            if (PageMediaGate.nativePlaying) refreshMediaBlock()
            val dataPageOverError = webErrorFor != null && pageUrl?.startsWith("data:", ignoreCase = true) == true
            if (!parked && !dataPageOverError) pageUrl?.let { url = it }
            loading = false
            progress = 1f
            syncNav()
            val visited = if (dataPageOverError) url else (pageUrl ?: url)
            if (!parked && !dataPageOverError && !visited.isNullOrEmpty()) onVisited?.invoke(visited, title)

            scripts.injectMissing(view)
            if (!adblockDocStart) view.evaluateJavascript(AdBlock.documentStartScript(), null)
            // 重定向 / 跳转后以最终地址为准更新页面主机名，去广告的第三方判定、白名单、$domain 都依赖它
            updatePageHost(pageUrl)
            inspector.install(view)
            // 阅读模式：页面加载完后检测能否进入
            if (!parked) reader.onWebPageSettled(pageUrl ?: url, 400L)
            // 「始终翻译此页面」
            if (!parked) translate.autoStartIfNeeded()
        }

        override fun doUpdateVisitedHistory(view: WebView, rawUrl: String?, isReload: Boolean) {
            val pageUrl = com.rosenii.mafari.net.ech.EchLocal.toReal(rawUrl)
            val previousUrl = lastVisitedHistoryUrl ?: url
            if (!pageUrl.isNullOrBlank() && previousUrl != pageUrl) {
                val oldUri = runCatching { Uri.parse(previousUrl) }.getOrNull()
                val newUri = runCatching { Uri.parse(pageUrl) }.getOrNull()
                val sameOrigin = oldUri != null && newUri != null &&
                    oldUri.scheme == newUri.scheme && oldUri.authority == newUri.authority
                val onlyFragmentChanged = sameOrigin && oldUri?.path == newUri?.path && oldUri?.query == newUri?.query &&
                    oldUri?.fragment != newUri?.fragment
                // WebView 没有暴露 pushState / replaceState 专用回调；只在同文档、非加载期报告近似事件。
                if (!incognito && !loading && !isReload && sameOrigin) {
                    if (onlyFragmentChanged) {
                        appContext.appContainer.webExtensionsOrNull?.onWebNavigationFragment(id, pageUrl)
                    } else {
                        appContext.appContainer.webExtensionsOrNull?.onWebNavigationHistoryState(id, pageUrl)
                    }
                }
            }
            if (!pageUrl.isNullOrBlank()) lastVisitedHistoryUrl = pageUrl
            // 服务端重定向的最终落点只有这里看得到：未预注册就按策略兜底
            fpInjector?.onCommitted(pageUrl)
            if (!parked) pageUrl?.let { url = it }
            updatePageHost(pageUrl)
            syncNav()
            // 单页应用站内跳转（pushState）：文档没换，需要重新判断阅读模式
            if (!parked && !isReload && !loading) reader.onWebPageSettled(pageUrl, 800L)
        }

        override fun shouldInterceptRequest(view: WebView, rawRequest: WebResourceRequest): WebResourceResponse? {
            com.rosenii.mafari.net.ech.EchLocal.redirectMainFrame(rawRequest)?.let { return it }
            val request = com.rosenii.mafari.net.ech.EchLocal.realRequest(rawRequest)
            // file:// 只放行本应用拷出的 HTML 副本（含其子资源），其余一律 403
            if (request.url.scheme.equals("file", ignoreCase = true) && !LocalHtml.isOpenedFile(appContext, request.url)) {
                return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
            }
            if (com.rosenii.mafari.sniff.MediaSniff.enabled && !request.isForMainFrame) sniffRequest(request)
            // 顶层页面地址给 DNR 的 initiatorDomains / topDomains 用；取标签自己记录的 url，不信任页面自报
            val extensionBlocking = if (!incognito) {
                appContext.appContainer.webExtensionsOrNull?.onWebRequestBefore(id, request, if (request.isForMainFrame) null else url)
            } else null
            return extensionBlocking ?: webExtensionResource(request) ?:
            if (incognito && !adblockInIncognito) null
            else AdBlock.intercept(request, pageHost, blockTrackers, if (incognito || !AdBlock.requestLogOn) null else requestLog)
                ?.also { pageAdBlocked.incrementAndGet() }
        }

        /**
         * 网页请求 `runtime.getURL()` 给出的拓展地址：只放行 web_accessible_resources。
         * 先做廉价的主机名判断，只有真的是拓展域名才去碰（可能尚未初始化的）拓展系统；无痕标签不跑拓展。
         * 页面网址取标签自己记录的 [url]，不在 IO 线程上调用 WebView 的方法，也不信任页面自报。
         */
        private fun webExtensionResource(request: WebResourceRequest): WebResourceResponse? {
            if (incognito) return null
            val host = request.url.host ?: return null
            if (!com.rosenii.mafari.ext.ExtensionOrigins.isExtensionHost(host)) return null
            return appContext.appContainer.webExtensionsOrNull?.webAccessibleResponse(request.url.toString(), url)
        }

        override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
            val errUrl = error.url.orEmpty()
            val host = runCatching { Uri.parse(errUrl).host }.getOrNull().orEmpty()
            val fp = certFingerprint(error.certificate)
            val mask = sslErrorMask(error)
            // ECH 本地代理自签的证书（列表内站点）
            val der = certDer(error.certificate)
            if (der != null && com.rosenii.mafari.net.ech.EchProxy.accepts(appContext, host, mask, der)) {
                handler.proceed()
                return
            }
            // 用户在错误页里明确选择过「继续访问」：只放行当时那张证书（指纹一致）且错误类型没有变多
            if (host.isNotEmpty() && fp != null && SslExceptions.allows(host, fp, mask, incognito)) {
                handler.proceed()
                return
            }
            handler.cancel()
            if (!incognito && (ErrorPages.sameUrl(errUrl, url) || ErrorPages.sameUrl(errUrl, com.rosenii.mafari.net.ech.EchLocal.toReal(view.url)))) {
                appContext.appContainer.webExtensionsOrNull?.onWebNavigationError(id, errUrl, "net::ERR_CERT_INVALID (${error.primaryError})")
                appContext.appContainer.webExtensionsOrNull?.onWebRequestMainFrameFailed(id, errUrl, "net::ERR_CERT_INVALID (${error.primaryError})")
            }
            Diag.log("webview ssl error primary=${error.primaryError} url=$errUrl page=$url")
            // 主框架：直接在这里渲染引导页。取消之后系统不一定还会回调 onReceivedError，
            // 只靠它的话页面会停在空白；子资源（图片 / 脚本）的证书错误只取消，不动页面
            if (ErrorPages.sameUrl(errUrl, url) || ErrorPages.sameUrl(errUrl, com.rosenii.mafari.net.ech.EchLocal.toReal(view.url))) {
                pendingSsl = if (host.isNotEmpty() && fp != null) PendingSsl(errUrl, host, fp, mask) else null
                val spec = ErrorPages.fromSslError(error.primaryError)
                errorText = "SSL ${error.primaryError}"
                sslPageShownFor = errUrl
                sslPageShownAt = android.os.SystemClock.uptimeMillis()
                view.post { if (!closed && !destroyed) showWebViewErrorPage(view, errUrl, spec) }
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                val failing = request.url.toString()
                if (!incognito) {
                    val message = "${error.errorCode}: ${error.description ?: "net::ERR_FAILED"}"
                    appContext.appContainer.webExtensionsOrNull?.onWebNavigationError(id, failing, message)
                    appContext.appContainer.webExtensionsOrNull?.onWebRequestMainFrameFailed(id, failing, message)
                }
                val shownBySsl = ErrorPages.sameUrl(failing, sslPageShownFor) &&
                    android.os.SystemClock.uptimeMillis() - sslPageShownAt < 5_000
                if (!shownBySsl) {
                    errorText = error.description?.toString()
                    showWebViewErrorPage(view, failing, ErrorPages.fromWebView(error.errorCode, error.description?.toString()))
                }
            }
            if (!incognito) WebViewDebug.logLoadError(request, error)
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            // 只接管空响应体的 4xx / 5xx；带正文的是网站自己的错误页，照常展示
            if (request.isForMainFrame && ErrorPages.shouldReplaceHttpError(errorResponse.statusCode, errorResponse.responseHeaders)) {
                // Cloudflare 等 CDN 边缘节点偶发的空响应 5xx（限流 / 节点切换 / 挑战中途）：刷新一下通常就好，
                // 先静默重试最多 2 次（间隔递增），仍失败才显示错误页
                val failing = request.url.toString()
                if (ErrorPages.isTransientCdnError(errorResponse.statusCode, errorResponse.responseHeaders) &&
                    request.method == "GET"
                ) {
                    if (!ErrorPages.sameUrl(httpRetryUrl, failing)) {
                        httpRetryUrl = failing
                        httpRetryCount = 0
                    }
                    if (httpRetryCount < 2) {
                        val delay = if (httpRetryCount == 0) 700L else 1800L
                        httpRetryCount++
                        mainHandler.postDelayed({
                            if (!closed && !destroyed && ErrorPages.sameUrl(url, failing)) {
                                runCatching { view.loadUrl(failing) }
                            }
                        }, delay)
                        return
                    }
                }
                showWebViewErrorPage(view, request.url.toString(), ErrorPages.fromHttp(errorResponse.statusCode, errorResponse.reasonPhrase))
            }
            if (!incognito) WebViewDebug.logHttpError(request, errorResponse)
        }

        /**
         * 渲染进程崩溃 / 被系统回收（后台标签内存吃紧时最常见）。必须返回 true：返回 false 或不处理，
         * 系统会连应用进程一起杀掉。这个 WebView 已经不能再用，不在回调里就地销毁，
         * 而是稍后交给 [BrowserState] 建新标签顶替（前台标签显示崩溃页，后台标签等切过去再加载）。
         */
        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
            if (renderGone) return true
            renderGone = true
            val crashed = detail.didCrash()
            Diag.log("webview render process gone tab=$id crashed=$crashed page=$url")
            loading = false
            mainHandler.post { if (!closed && !destroyed) onRenderGone?.invoke(crashed) }
            return true
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            // 本地来源内的跳转直接放行，避免对换算后的网址再发起加载造成循环
            if (com.rosenii.mafari.net.ech.EchLocal.isLocal(request.url.toString())) return false
            val target = request.url.toString()
            if (ErrorPages.isProceedUrl(target)) {
                // 只认「用户在当前正显示的证书错误页上点击」：主框架 + 有用户手势 + 当前页就是那个失败地址
                if (request.isForMainFrame && request.hasGesture() && ErrorPages.sameUrl(com.rosenii.mafari.net.ech.EchLocal.toReal(view.url), proceedTarget)) {
                    proceedAfterCertWarning(view)
                } else {
                    Diag.log("webview: ignored proceed link (mainFrame=${request.isForMainFrame} gesture=${request.hasGesture()})")
                }
                return true
            }
            if (EngineSupport.SYNC_BUNDLED && FxaSync.interceptRedirect(target)) return true
            if (isUserScriptUrl(target)) {
                onUserScriptLink?.invoke(target)
                return true
            }
            val scheme = request.url.scheme ?: return false
            // 「一键导入到开源阅读」：用户点击才截（页面自己无手势地拉起，仍走下面「打开其他应用」权限）
            if (scheme == "legado" || scheme == "yuedu") {
                val req = if (request.isForMainFrame && request.hasGesture()) BookImportLink.parseRequest(target) else null
                if (req != null) {
                    onBookImportLink?.invoke(req)
                    return true
                }
            }
            if (scheme == "http" || scheme == "https") {
                val proceed = { openRedirectInNewTab(target) }
                if (interceptRedirect(request, external = false, onAllowed = proceed)) return true
            }
            // 只在 Mafari 确认放行当前标签导航后发送 beforeNavigate；被重定向到新标签 / 外部应用的请求不发送。
            if (!incognito && request.isForMainFrame && !request.isRedirect && (scheme == "http" || scheme == "https")) {
                appContext.appContainer.webExtensionsOrNull?.onWebNavigationBefore(
                    id, target, if (request.hasGesture()) "link" else "generated",
                )
            }
            // 主框架导航放行前，先为目标 origin 注册指纹保护脚本（注入只作用于注册之后才开始加载的文档）
            if (request.isForMainFrame && (scheme == "http" || scheme == "https")) fpInjector?.prepare(target)
            // 清理跟踪参数：仅主框架 GET、非重定向；lastStripUrl 防止清理后的网址再次触发
            if (AdBlock.stripTracking && request.isForMainFrame && request.method == "GET" && !request.isRedirect &&
                (scheme == "http" || scheme == "https")
            ) {
                val cleaned = com.rosenii.mafari.adblock.TrackingParams.strip(target)
                if (cleaned != null && cleaned != lastStripUrl) {
                    lastStripUrl = cleaned
                    if (dntEnabled) lastDntUrl = cleaned
                    view.loadUrl(cleaned, if (dntEnabled) extraRequestHeaders() else emptyMap())
                    return true
                }
            }
            // DNT / Sec-GPC：点击链接产生的主框架 GET 导航也带上请求头
            if (dntEnabled && (scheme == "http" || scheme == "https") && request.isForMainFrame &&
                request.method == "GET" && !request.isRedirect &&
                // requestHeaders 是平台类型，个别 WebView 版本 / 局域网地址（如路由器 192.168.x.x）的导航会返回 null，
                // 直接 ["DNT"] 会编译成对 null 调 Map.get() 而闪退，必须先判空
                request.requestHeaders?.get("DNT") == null && target != lastDntUrl
            ) {
                lastDntUrl = target
                view.loadUrl(target, extraRequestHeaders())
                return true
            }
            if (scheme == "file" && !LocalHtml.isOpenedFile(appContext, request.url)) return true
            return when (scheme) {
                "http", "https", "file", "about", "data", "javascript" -> false
                else -> {
                    // 支付宝 / 微信 / 淘宝等外部协议交给系统处理（点击与自动唤起一律受「打开其他应用」权限控制）
                    val open = { launchExternalApp(request.url) }
                    if (!interceptRedirect(request, external = true, onAllowed = open)) open()
                    // 无论放行还是拒绝，当前页面都原地不动（拒绝后停留在网页）
                    true
                }
            }
        }
    }

    // 长按元素：同上，单向消息优先走 WebMessageListener
    if (!(coreOk && core!!.addOneWay("MafariElement", TabElementInspector.MAX_MESSAGE_CHARS) { inspector.onMessage(it) }) &&
        !com.rosenii.mafari.engine.webview.OneWayBridge.install(webView, "MafariElement", TabElementInspector.MAX_MESSAGE_CHARS) { inspector.onMessage(it) }
    ) {
        runCatching { webView.addJavascriptInterface(inspector.bridge, "MafariElement") }
    }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            progress = newProgress / 100f
            loading = newProgress < 100
        }

        override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
            if (AdBlock.consumeFingerprintReport(message.message())) return true
            if (!incognito) WebViewDebug.logConsole(message)
            return super.onConsoleMessage(message)
        }

        override fun onReceivedTitle(view: WebView, pageTitle: String?) {
            if (!pageTitle.isNullOrBlank()) title = pageTitle
        }

        override fun onShowFileChooser(
            view: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?,
        ): Boolean {
            if (filePathCallback == null || fileChooserParams == null) return false
            // 诊断：确认 WebView 是否真的把 showSaveFilePicker 交给了 onShowFileChooser（mode=3 为保存）
            Diag.log("onShowFileChooser mode=${fileChooserParams.mode} hint=${fileChooserParams.filenameHint} accept=${fileChooserParams.acceptTypes?.joinToString()}")
            if (fileChooserParams.mode == FileChooserParams.MODE_SAVE) {
                runCatching { android.widget.Toast.makeText(appContext, tr("收到保存请求: {0}", fileChooserParams.filenameHint), android.widget.Toast.LENGTH_SHORT).show() }
            }
            // WebView 可能在上一次未回调时再次请求，先取消上一次
            cancelFileChooser()
            pendingFileCallback = filePathCallback
            this@setupWebView.onShowFileChooser.invoke(fileChooserParams, filePathCallback)
            return true
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null || callback == null) return
            if (customView != null) {
                callback.onCustomViewHidden()
                return
            }
            customView = view
            customViewCallback = callback
            armFullscreenResume()
            lockLandscape()
            this@setupWebView.onShowCustomView?.invoke(view, callback)
            resumeAfterFullscreenSwitch()
        }

        override fun onHideCustomView() {
            val cb = customViewCallback
            customView = null
            customViewCallback = null
            armFullscreenResume()
            restoreOrientation()
            this@setupWebView.onHideCustomView?.invoke()
            // 界面摘掉 View 后必须通知 WebView
            cb?.onCustomViewHidden()
            resumeAfterFullscreenSwitch()
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message,
        ): Boolean = handleCreateWindow(view, isUserGesture, resultMsg)

        override fun onPermissionRequest(request: PermissionRequest) {
            webView.post { handleWebPermission(request) }
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String,
            callback: GeolocationPermissions.Callback,
        ) {
            webView.post {
                val host = Uri.parse(origin).host ?: origin
                decide(
                    // 例外网站优先于全局设置
                    GeckoSitePerms.override(host, GeckoSitePerms.LOCATION) ?: locationMode,
                    host,
                    tr("获取你的位置"),
                    arrayOf(
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                    anyOk = true,
                    permKey = GeckoSitePerms.LOCATION,
                ) { allow -> callback.invoke(origin, allow, false) }
            }
        }
    }

    webView.setDownloadListener { rawLink, userAgent, contentDisposition, mimeType, _ ->
        val link = com.rosenii.mafari.net.ech.EchLocal.toReal(rawLink) ?: rawLink
        // 一些站点把 .user.js 以附件形式返回，会走到下载回调；这里改成「导入脚本」
        when {
            isUserScriptUrl(link) -> onUserScriptLink?.invoke(link)
            // blob：HTTP 下载器拉不到，走页面内抽取
            link.startsWith("blob:", ignoreCase = true) -> {
                val ask = onBlobAsk
                if (com.rosenii.mafari.download.Downloader.blobConfirmFirst && ask != null) {
                    ask(link, userAgent, contentDisposition, mimeType) // 先弹保存确认，确认后才读取
                } else {
                    extractBlob(link, userAgent, contentDisposition, mimeType)
                }
            }
            // data URL 附件：直接交给界面落盘
            link.startsWith("data:", ignoreCase = true) -> {
                val dataMime = link.substringAfter("data:").substringBefore(',').substringBefore(';')
                    .ifBlank { null }
                val name = Downloader.withExtension(
                    Downloader.fileNameFrom(link, contentDisposition),
                    mimeType?.takeIf { it.isNotBlank() } ?: dataMime,
                )
                onBlobReady?.invoke(link, name, mimeType ?: dataMime, null)
            }
            else -> onDownload?.invoke(link, userAgent, contentDisposition, mimeType)
        }
    }

    // 约 2.5cm 的拉动距离，避免误触
    val pullThresholdPx = webView.context.resources.displayMetrics.xdpi / 2.54f * 4f
    var touchDownY = 0f
    var pulled = 0f
    webView.setOnTouchListener { _, event ->
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                touchDownY = event.y
                inspector.lastTouchX = event.x
                inspector.lastTouchY = event.y
                pulled = 0f
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (url.isNotEmpty() && webView.scrollY <= 0 && event.y > touchDownY) {
                    pulled = event.y - touchDownY
                    pullProgress = (pulled / pullThresholdPx).coerceIn(0f, 1f)
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (url.isNotEmpty() && pulled > pullThresholdPx && webView.scrollY <= 0) {
                    onPullRefresh?.invoke()
                }
                pulled = 0f
                pullProgress = 0f
            }
        }
        false
    }

    webView.setOnLongClickListener {
        val result = webView.hitTestResult
        val extra = result.extra
        when {
            result.type == WebView.HitTestResult.SRC_ANCHOR_TYPE && !extra.isNullOrEmpty() -> {
                onLongPressLink?.invoke(extra)
                true
            }
            (result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                result.type == WebView.HitTestResult.IMAGE_TYPE) && !extra.isNullOrEmpty() -> {
                // 图片链接的 extra 是图片地址（可能是 data: base64），链接地址要另外异步取
                val handler = android.os.Handler(android.os.Looper.getMainLooper()) { msg ->
                    dispatchImageLongPress(extra, msg.data.getString("url"), msg.data.getString("title"))
                    true
                }
                webView.requestFocusNodeHref(handler.obtainMessage())
                true
            }
            // 文字/空白区域交还给系统长按选词与页面内 JS 判定
            else -> false
        }
    }
}


/**
 * 进 / 出视频全屏（含 YouTube 转横屏自动全屏）时，页面里正在播放的视频偶尔会被无用户操作地暂停（全屏 View 换宿主 / 窗口尺寸突变），
 * 用户得再点一次播放。这里在切换前记下「正在播放的视频」，切换后短时间内若它被暂停、且暂停前 600ms 内没有用户的触摸 / 按键，就补一次 play()。
 * 用户自己点暂停（有可信输入事件）不会被恢复；原生播放器在播 / 主页盖住页面（__mfPark）时也不恢复。
 */
private const val FS_ARM_JS =
    "(function(){try{var w=window;if(!w.__mfFsInit){w.__mfFsInit=true;w.__mfIn=0;" +
        "['touchstart','pointerdown','mousedown','keydown','click'].forEach(function(n){" +
        "document.addEventListener(n,function(e){if(e.isTrusted)w.__mfIn=Date.now()},true)});" +
        "document.addEventListener('pause',function(e){w.__mfPauseAt=Date.now();w.__mfPauseUser=(w.__mfPauseAt-w.__mfIn)<600},true)}" +
        "var v=[].slice.call(document.querySelectorAll('video')).filter(function(x){return !x.paused&&!x.ended})[0];" +
        "w.__mfFsVideo=v||null;w.__mfFsAt=Date.now();w.__mfPauseAt=0}catch(e){}})()"

private const val FS_RESUME_JS =
    "(function(){try{var w=window,v=w.__mfFsVideo;" +
        "if(v&&v.paused&&!v.ended&&!w.__mfPark&&w.__mfPauseAt>=w.__mfFsAt&&!w.__mfPauseUser&&Date.now()-w.__mfFsAt<5000){" +
        "var r=v.play();if(r&&r.catch)r.catch(function(){})}}catch(e){}})()"

private fun BrowserTab.armFullscreenResume() {
    if (PageMediaGate.nativePlaying) return
    runCatching { evaluateCore(FS_ARM_JS, pageFallback = false) }
}

private fun BrowserTab.resumeAfterFullscreenSwitch() {
    if (PageMediaGate.nativePlaying) return
    val wv = webViewOrNull ?: return
    // 全屏容器挂上 / 窗口尺寸稳定需要一小会儿：分几次检查（与 FS_ARM_JS 同一世界，读的是它记下的状态）
    longArrayOf(250, 800, 1800).forEach { d ->
        wv.postDelayed({
            if (!PageMediaGate.nativePlaying) runCatching { evaluateCore(FS_RESUME_JS, pageFallback = false) }
        }, d)
    }
}
