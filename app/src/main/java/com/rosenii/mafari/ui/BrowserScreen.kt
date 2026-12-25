/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.util.advancedMaterialSupported
import com.rosenii.mafari.ext.ExtensionPermissionPrompt
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.app.AlertDialog
import com.rosenii.mafari.appContainer
import com.rosenii.mafari.browser.AppRoute
import com.rosenii.mafari.browser.AppShortcuts
import com.rosenii.mafari.browser.BrowserState
import com.rosenii.mafari.browser.BrowserStateTabBridge
import com.rosenii.mafari.browser.BrowserTab
import com.rosenii.mafari.browser.DefaultBrowser
import com.rosenii.mafari.browser.MenuAction
import com.rosenii.mafari.browser.MenuOrderStore
import com.rosenii.mafari.browser.pollPageBottomBar
import com.rosenii.mafari.browser.pollPageTopBar
import com.rosenii.mafari.browser.runPageBarProbe
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.data.BAR_POS_FIXED_BOTTOM
import com.rosenii.mafari.data.BAR_POS_FIXED_TOP
import com.rosenii.mafari.data.BAR_POS_MINIMIZED
import com.rosenii.mafari.data.BAR_POS_SPLIT_BOTTOM
import com.rosenii.mafari.data.BAR_POS_TOP
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.gecko.GeckoDebug
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.util.Diag
import com.rosenii.mafari.util.hostOf
import android.app.Activity
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import com.rosenii.mafari.tts.SpeechPlayer
import com.rosenii.mafari.tts.SpeechState
import com.rosenii.mafari.tts.SpeechEngineStore
import android.widget.Toast
import com.rosenii.mafari.i18n.tr
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.DropdownEntry
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun BrowserScreen(
    settings: AppSettings,
    initialUrl: String? = null,
    onInitialUrlConsumed: () -> Unit = {},
    openDownloads: Boolean = false,
    onOpenDownloadsConsumed: () -> Unit = {},
    openBookshelf: Boolean = false,
    onOpenBookshelfConsumed: () -> Unit = {},
    shortcutAction: String? = null,
    onShortcutConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val state = remember {
        BrowserState(context, settings.userAgent).also {
            // 启动时把设置里保存的 UA 应用到所有标签（之前只有在设置里点确定才会应用，重启后一律回到系统默认 UA）
            it.applyUserAgent(settings.userAgent)
            // 火狐同步：本机标签（非无痕）随同步上传
            if (EngineSupport.SYNC_BUNDLED) FxaSync.localTabs = { it.tabs.filter { t -> !t.incognito }.map { t -> t.title to t.url } }
        }
    }
    remember { com.rosenii.mafari.browser.ReceivedTabSources.load(context) }
    // 标签列表落盘（tabs 表，见 TabDb）：标签增减 / 换页 / 标题 / 顺序 / 切换变化时才触发，
    // 每次保存后至少隔 0.8 秒再处理下一次（snapshotFlow 自带合并，只取最新）；退到后台时 MainActivity 会立刻再存一次
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.tabRows() }.collect { rows ->
            state.saveTabs(rows)
            // 火狐同步：标签开 / 关 / 换页后，把标签页同步到云端（内部会防抖、去重，没登录时直接返回）
            if (EngineSupport.SYNC_BUNDLED) FxaSync.onLocalTabsChanged()
            kotlinx.coroutines.delay(800)
        }
    }
    // 其他设备发来的标签页：直接新建标签打开并提示。冷启动时先到的也留在列表里，这里一并处理
    if (EngineSupport.SYNC_BUNDLED) LaunchedEffect(state) {
        val handled = HashSet<FxaSync.Incoming>() // 打不开的留在帐户页「收到的标签页」里，不反复重试
        androidx.compose.runtime.snapshotFlow { FxaSync.receivedTabs }.collect { list ->
            for (t in list) {
                if (!handled.add(t)) continue
                if (!t.url.startsWith("http://", true) && !t.url.startsWith("https://", true)) continue
                val before = state.tabs.size
                state.newTab(t.url, incognito = false)
                val message = if (state.tabs.size > before) {
                    state.tabs.getOrNull(state.activeIndex)?.let {
                        com.rosenii.mafari.browser.ReceivedTabSources.put(context, it.dbKey, t.from, t.kind)
                    }
                    FxaSync.dismissReceived(t)
                    tr("已打开来自「{0}」的标签页", t.from)
                } else {
                    tr("收到来自「{0}」的标签页，但无法新建标签", t.from)
                }
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    // WebView 拓展的 tabs / scripting 要操作真实标签：界面建好后把标签桥接接到拓展系统上，界面销毁时摘掉。
    // 摘桥接时按身份比对：界面重建时旧界面晚到的 onDispose 不会把新界面刚接上的桥接摘掉
    // 拓展晚加载：闸门开启前（冷启动首页加载期间）不创建拓展系统、不接标签桥接；就绪后 key 变化会重新进来
    val extReady = com.rosenii.mafari.ext.ExtStartupGate.readyState.value
    DisposableEffect(state, context, settings.browserEngine, settings.pageEnhancements, extReady) {
        if (!extReady) return@DisposableEffect onDispose { }
        // Gecko 默认且没建过 WebView：不创建 WebView 拓展系统（注册二十多个 API + 一个后台线程）。切到 WebView 后 key 变化会重新进来
        // 网页增强关着：拓展整体不运行，不创建拓展系统；重新打开时 key 变化会重新进来
        if (!settings.pageEnhancements) return@DisposableEffect onDispose { }
        if (settings.geckoMode && !EngineSupport.webViewTouched) return@DisposableEffect onDispose { }
        val extSystem = context.appContainer.webExtensions
        // scripting.executeScript 的 ISOLATED 世界：借标签页宿主里该拓展的隔离世界桥执行（见 WebViewExtensionHost.executeInIsolatedWorld）
        val bridge = BrowserStateTabBridge(state) { extId, tabId, js, done ->
            extSystem.tabHost.executeInIsolatedWorld(extId, tabId, js, done)
        }
        extSystem.attachTabs(bridge)
        val permissionPrompt = ExtensionPermissionPrompt { ext, permissions, origins ->
            withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { continuation ->
                    val details = buildList {
                        permissions.sorted().forEach { add("• $it") }
                        origins.map { it.raw }.sorted().forEach { add("• $it") }
                    }.joinToString("\n")
                    val dialog = AlertDialog.Builder(context)
                        .setTitle("请求拓展权限")
                        .setMessage("${ext.spec.name} 请求以下可选权限：\n\n$details\n\n仅在你确认后才会授予。")
                        .setNegativeButton("拒绝") { _, _ -> if (continuation.isActive) continuation.resume(false) }
                        .setPositiveButton("允许") { _, _ -> if (continuation.isActive) continuation.resume(true) }
                        .create()
                    dialog.setOnCancelListener { if (continuation.isActive) continuation.resume(false) }
                    continuation.invokeOnCancellation { dialog.dismiss() }
                    dialog.show()
                }
            }
        }
        extSystem.permissionPrompt = permissionPrompt
        onDispose {
            if (extSystem.permissionPrompt === permissionPrompt) extSystem.permissionPrompt = null
            extSystem.detachTabs(bridge)
            bridge.close()
        }
    }
    val favorites = remember { context.appContainer.favorites }
    // 首页收藏栏：只取「个人收藏」分组（读取 items 让列表变化时自动重组）
    val homeFavEntries = favorites.homeEntries()
    // 首页「书签分组」：按已存的文件夹 id 解析出当前路径（改名后 id 不变）；已被删掉的文件夹自动略过。
    // 读 folderRev / items 让文件夹改名、删除、书签增减时自动重组
    val homeGroups = run {
        favorites.folderRev
        favorites.homeGroupIds.mapNotNull { id ->
            favorites.folderPath(id)?.let { path ->
                HomeGroup(id, path, favorites.itemsInTree(path).take(4).map { it.url })
            }
        }
    }
    remember { Diag.log("BrowserScreen composed, favorites=" + favorites.items.size) }
    val menuOrder = remember { MenuOrderStore(context) }
    // 首次安装 / 升级后的用户引导：当前步骤放在这里（引导里点进二级页面再回来，仍停在原步骤）
    var onboardingStep by rememberSaveable { mutableIntStateOf(0) }
    // 设置 → 关于 → 使用指南：已经看过引导的人主动重看（不写完成标记、不依赖 settings.onboardingPending）
    var onboardingReplay by rememberSaveable { mutableStateOf(false) }
    // 首页「快捷菜单」点击功能时转发给下面的 runMenuAction（它要等脚本菜单等函数声明之后才能定义）
    val quickRunner = remember { MenuActionRunner() }
    // 模糊壁纸：读/写磁盘缓存里已模糊好的小图，不再实时渲染模糊（首帧同步读缓存，命中时没有未模糊→模糊的闪动）
    val blurredWallpaper = rememberBlurredWallpaper(
        settings.wallpaper,
        settings.wallpaperBlur,
        settings.wallpaperVersion,
        settings.wallpaperBlurRadius,
    )
    // 模糊图已就绪时屏幕上只会用到它：不再解一份屏幕分辨率的整图（约 10MB），「有壁纸」的判断也直接用模糊图
    val wallpaperFromCache = settings.wallpaperBlur && blurredWallpaper != null
    val fullWallpaper = rememberWallpaper(settings.wallpaper, settings.wallpaperVersion, enabled = !wallpaperFromCache)
    val wallpaperBitmap = if (wallpaperFromCache) blurredWallpaper else fullWallpaper
    // 壁纸显示层的位置 / 尺寸与预模糊图：首页卡片据此直接贴图当玻璃底（见 HomeBitmapGlass.kt）
    val wallpaperLayout = remember { WallpaperLayout() }
    val wallpaperSource = remember(blurredWallpaper, wallpaperFromCache) {
        if (wallpaperFromCache && blurredWallpaper != null) WallpaperSource(wallpaperLayout, blurredWallpaper) else null
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val wallpaperBackdrop = rememberLayerBackdrop()
    val browserSurfaceColor = MiuixTheme.colorScheme.surface
    val browserBackdrop = rememberLayerBackdrop {
        // 给采集层补一层不透明底色，避免网页透明区域出现模糊采样伪影。
        drawRect(browserSurfaceColor)
        drawContent()
    }
    // 首页的玻璃取样源：有壁纸时统一取壁纸（不再采样含卡片的整页内容，避免重复模糊）；无壁纸时回退整页采集层
    val homeBackdrop = if (wallpaperBitmap != null) wallpaperBackdrop else browserBackdrop
    // liquid glass 的取样源（Kyant）：首页卡片只取未模糊的壁纸；底栏取整页采集层（见 barLiquidBackdrop）
    val wallpaperLiquidBackdrop = rememberKyantBackdrop()
    // Kyant 液态玻璃的采集层（只给标签页 sheet 头部的左右按钮用）
    val liquidBackdrop = rememberKyantBackdrop {
        drawRect(browserSurfaceColor)
        drawContent()
    }
    // 底栏 / 缩小后的圆形搜索钮：取样「下层背景」（壁纸 + 滚动中的首页内容）的整页采集层，
    // 不再只采壁纸，这样内容从底栏下方滑过时能看到折射与玻璃效果。
    val barLiquidBackdrop = liquidBackdrop
    // 采集层缓存成离屏纹理：否则每个取样方（底栏 / 每个收藏卡片 / 顶部渐进模糊 / 弹层）
    // 每一帧都会把整页内容（含壁纸 28dp 模糊）重新回放一遍再叠自己的模糊，弹层动画期间必然掉帧。
    // 缓存后内容只在真正变化（滚动、加载）时重绘，取样方只读纹理。
    SideEffect {
        wallpaperBackdrop.graphicsLayer.compositingStrategy = LayerCompositingStrategy.Offscreen
        browserBackdrop.graphicsLayer.compositingStrategy = LayerCompositingStrategy.Offscreen
    }

    // 从其他应用点进来的链接：回到浏览页并新开标签（须在 popToBrowser 定义之后）
    // 由 MainActivity 传入；这里只负责导航与加载
    val extensions = remember { context.appContainer.extensions }
    BrowserStartupJobs(settings, context, extensions)
    // 首次打开：询问是否设为系统默认浏览器。无论选了设置、取消还是点外面关掉都只问这一次；已经是默认就不问
    // 共享界面状态（弹层 / 对话框 / 文件选择等）放在 BrowserUiState（BrowserUiState.kt），这里按原名委托访问
    val ui = remember { BrowserUiState() }
    var showDefaultBrowserPrompt by ui::showDefaultBrowserPrompt
    val defaultBrowserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    LaunchedEffect(Unit) {
        if (settings.defaultBrowserPrompted) return@LaunchedEffect
        // 引导里自带「设为默认浏览器」一步，引导完成 / 跳过时会一并标记已询问，这里不再重复弹
        if (settings.onboardingPending) return@LaunchedEffect
        if (DefaultBrowser.isDefault(context)) {
            settings.markDefaultBrowserPrompted()
        } else {
            kotlinx.coroutines.delay(800) // 等首页画出来再弹，不和启动抢
            showDefaultBrowserPrompt = true
        }
    }
    val history = remember { context.appContainer.history }
    val tab = state.activeTab
    // 网页朗读：悬浮按钮和「更多 → 朗读」共用同一个播放器 / 面板；换标签时释放旧播放器
    val webSpeech = remember(tab.id) { SpeechPlayer(context, scope) }
    DisposableEffect(webSpeech) {
        onDispose {
            if (ui.speechSheetShow) ui.speechSheetShow = false
            webSpeech.release()
        }
    }
    LaunchedEffect(tab.id) {
        withContext(Dispatchers.IO) { SpeechEngineStore.load(context) }
    }

    fun playWebSpeech() {
        tab.extractReadableText { text ->
            val clean = text.trim()
            if (clean.isEmpty()) {
                Toast.makeText(context, tr("没有读到网页正文"), Toast.LENGTH_SHORT).show()
            } else {
                webSpeech.start(SpeechEngineStore.current(), clean, SpeechEngineStore.speed) { }
            }
        }
    }
    // 页面加载期间也禁用 MIUIX 采集，避免 URL 尚未更新时误把 WebView 帧送进 RuntimeShader。
    // 回主页时 WebView 要先真正隐藏，再开启 MIUIX 背景采集：
    // 隐藏发生在 LaunchedEffect（下一帧）里，若同一帧就开始采集，
    // 会把还可见的 WebView 录进 layerBackdrop 并送进 RuntimeShader，导致原生崩溃。
    var webViewHidden by remember(tab.id) { mutableStateOf(false) }
    val homeBlurAvailable = tab.url.isEmpty() && !tab.loading && webViewHidden
    // WebView 内核：WebView 已显式开启硬件层（见 BrowserTab.initWebView），录进 layerBackdrop 不再闪烁/崩溃，
    // 所以网页态下底栏 / 弹窗也可以采样整页（含 WebView）使用高级材质。
    // Gecko 内核：SurfaceView 后端由系统合成器直接送显，采样不到，继续用假玻璃回退；
    // 选了 TextureView 后端（设置 → Gecko 调试 → 渲染方式）的标签，画面在 View 层级里，和 WebView 一样可以采样。
    val webGlassAvailable = advancedMaterialSupported && tab.url.isNotEmpty() && (!tab.isGecko || tab.geckoTextureGlass)
    // 玻璃能否采样：主页（Compose 内容）或 WebView 网页态
    val glassAvailable = advancedMaterialSupported && (homeBlurAvailable || webGlassAvailable)
    // 底栏 / 弹窗统一用的 MIUIX 采样层：网页态必须取整页采集层（壁纸层此时没有绘制），主页沿用 homeBackdrop
    val glassBackdrop = if (webGlassAvailable) browserBackdrop else homeBackdrop
    // 新建标签页（首页）的滚动状态：每个标签独立，供顶部渐进模糊带跟随滚动淡入
    val startScroll = remember(tab.id) { ScrollState(0) }
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current

    var sheet by ui::sheet
    var linkUrl by ui::linkUrl
    var imageUrl by ui::imageUrl
    var imageLinkUrl by ui::imageLinkUrl
    var elementHit by ui::elementHit
    var address by ui::address
    var editing by ui::editing
    var barHidden by ui::barHidden
    /** 底栏被左右滑动缩小为圆形搜索钮 */
    val barMinimizedState = remember { mutableStateOf(settings.barPosition == BAR_POS_MINIMIZED) }
    var barMinimized by barMinimizedState
    // 「布局 → 导航栏样式」：顶部 / 底部 / 始终最小化（圆钮是常态，展开后一段时间无操作自动缩回）
    // 位置选项 → 「边 + 样式」（悬浮胶囊 / 停靠平铺…，见 BarStyle.kt）：下面所有与栏有关的布局都向它查询
    val barLayout = BarStyles.resolve(settings.barPosition)
    val alwaysMin = settings.barPosition == BAR_POS_MINIMIZED
    // 固定在顶部 / 底部 / 悬浮三段式：不随滚动自动隐藏，也不响应滑动收起 / 缩成圆钮 / 换边；栏停靠在屏幕边缘，网页从栏的另一侧展开
    val barFixed = settings.barPosition == BAR_POS_FIXED_TOP || settings.barPosition == BAR_POS_FIXED_BOTTOM ||
        settings.barPosition == BAR_POS_SPLIT_BOTTOM
    var showQuickPicker by ui::showQuickPicker
    var showGroupPicker by ui::showGroupPicker
    // 书签分组弹窗：显示开关与路径 / 锚点分开存，关闭动画期间内容不会突然消失
    var showGroupPopup by ui::showGroupPopup
    var showFavEditor by ui::showFavEditor
    var showBookmarkCreate by ui::showBookmarkCreate
    // 二级页面返回栈：官方 miuix-nav NavDisplay。栈底是浏览主界面。
    val backStack = remember { navBackStackOf(AppRoute.Browser) }
    fun pushPage(route: AppRoute) {
        if (backStack.lastOrNull() != route) backStack.add(route)
    }
    fun popPage() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    fun popToBrowser() {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** 应用内打开链接：切回浏览主界面并加载（设置/关于/书签等非网页页共用） */
    fun openInBrowser(url: String) {
        if (url.isBlank()) return
        popToBrowser()
        state.openOrReuse(url, navigateIfDeepLink = true)
    }

    // 外部 ACTION_VIEW / 应用内待打开链接：切回浏览页并加载
    LaunchedEffect(initialUrl) {
        if (!initialUrl.isNullOrBlank()) {
            openInBrowser(initialUrl)
            onInitialUrlConsumed()
        }
    }

    // 菜单面板右上角蓝标：当前页面运行的脚本数
    // 菜单「同步」进行中：图标变主题色、文字变「同步中」，防止重复点击
    // 地址栏左侧脚本图标：当前标签页面运行的脚本数（加载完成后查询，见下方 LaunchedEffect）
    // 地址栏左侧下载图标：进行中显示进度环，完成后右上角绿点（点开下载页后清除）
    val addressDownload = SharedAddressDownloadState
    LaunchedEffect(addressDownload) { addressDownload.track() }
    var showFind by ui::showFind
    // 离场动画期间保留最近一次打开的弹层内容
    // 弹层从打开到离场动画结束的整段时间为 true：期间把（主页）整页冻结成一张纹理
    var sheetHostActive by ui::sheetHostActive
    // 标签列表当前栏：0 = 标签页，1 = 无痕浏览页
    var tabsPage by ui::tabsPage
    // 文件选择 + 视频全屏 + 网页权限询问
    var fileChooserChoice by ui::fileChooserChoice
    var customView by ui::customView

    ui.AppUpdateEffects(settings, context)

    // 网页上的「一键导入到开源阅读」链接被截下后：切到书架页，由书架自己取走并导入
    val bookImportPending = com.rosenii.mafari.books.data.BookImportInbox.pending
    LaunchedEffect(bookImportPending) {
        if (bookImportPending != null) pushPage(AppRoute.Bookshelf)
    }

    LaunchedEffect(openDownloads) {
        if (openDownloads) {
            pushPage(AppRoute.Downloads)
            sheet = Sheet.None
            onOpenDownloadsConsumed()
        }
    }

    LaunchedEffect(openBookshelf) {
        if (openBookshelf) {
            pushPage(AppRoute.Bookshelf)
            sheet = Sheet.None
            onOpenBookshelfConsumed()
        }
    }

    // 网页增强总开关 → 所有标签页
    LaunchedEffect(settings.pageEnhancements, state.tabs.size) {
        state.tabs.forEach { it.pageEnhancements = settings.pageEnhancements }
    }

    // 网页缩放（WebView 调试 → 网页缩放）→ 所有 WebView 标签页
    LaunchedEffect(com.rosenii.mafari.engine.webview.WebViewDebug.pageZoom, state.tabs.size) {
        val z = com.rosenii.mafari.engine.webview.WebViewDebug.pageZoom
        state.tabs.forEach { t -> if (!t.isGecko) runCatching { t.webView.settings.textZoom = z } }
    }

    // 手动标记广告开关 → 所有标签页
    LaunchedEffect(settings.adMarkLongPress, state.tabs.size) {
        state.tabs.forEach { it.adMarkLongPress = settings.adMarkLongPress }
    }

    LaunchedEffect(tab.id) {
        // 拓展 contextMenus 的菜单项不再另弹对话框顶替原生菜单：始终打开原生长按菜单，
        // 拓展项由 BrowserSheetHost 追加在原生项后面（见 ExtContextMenuRows）
        tab.onLongPressLink = { link ->
            linkUrl = link
            sheet = Sheet.Link
        }
        tab.onLongPressImage = { url, link, text ->
            ui.imageLinkText = text
            imageUrl = url
            imageLinkUrl = link
            sheet = Sheet.Image
        }
        tab.onElementLongPress = { hit ->
            elementHit = hit
            sheet = Sheet.Element
        }
        editing = false
        barHidden = false
        barMinimized = settings.barPosition == BAR_POS_MINIMIZED
    }
    // 切换到「始终最小化」立即缩成圆钮；切走则恢复完整底栏
    LaunchedEffect(alwaysMin) { barMinimized = alwaysMin }
    // 始终最小化：展开后（点圆钮输入网址 / 滑动展开）在不输入、没有弹层时，约 4 秒无导航变化就自动缩回
    LaunchedEffect(alwaysMin, barMinimized, editing, sheet, tab.url, tab.loading) {
        if (alwaysMin && !barMinimized && !editing && sheet == Sheet.None) {
            delay(4_000)
            barMinimized = true
        }
    }
    // URL 发生变化时先清掉上一页标题，避免新页面加载期间地址栏继续显示旧标题。
    // WebChromeClient.onReceivedTitle 更新 tab.title 后，下面的同步逻辑会立即显示新标题。
    var addressTitleUrl by remember(tab.id) { mutableStateOf(tab.url) }
    LaunchedEffect(tab.id, tab.url) {
        if (addressTitleUrl != tab.url) {
            addressTitleUrl = tab.url
            // 真正导航加载时旧标题会残留；同文档 history.pushState 则保留当前标题。
            tab.title = if (tab.loading) "" else tab.currentPageTitle()
        }
    }

    // 非编辑态的地址栏文字直接由当前标签状态推导（不经过 LaunchedEffect，避免滞后一帧或漏更新）；
    // 编辑态才使用用户正在输入的 address。
    val displayAddress = if (editing) {
        address
    } else {
        when (settings.addressDisplay) {
            0 -> if (tab.url.isBlank()) "" else tab.title.ifBlank { tab.url }
            1 -> if (tab.url.isBlank()) "" else hostOf(tab.url)
            else -> tab.url
        }
    }
    // 用户是否真的改过输入框里的文字
    val addressDirtyState = remember(tab.id) { mutableStateOf(false) }
    var addressDirty by addressDirtyState
    LaunchedEffect(editing) { if (!editing) addressDirty = false }

    // 页面导航导致 URL 变化时：若用户没有在输入，退出编辑态让地址栏跟随网页
    LaunchedEffect(tab.id, tab.url) {
        if (editing && !addressDirty) {
            editing = false
            focus.clearFocus()
        }
    }

    // 键盘收起（返回键 / 手势）后退出编辑态，否则地址栏会一直停在旧内容上
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val softKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeBottom > 0) {
        val visible = imeBottom > 0
        if (imeWasVisible && !visible && editing) {
            editing = false
            focus.clearFocus()
        }
        imeWasVisible = visible
    }

    // 回到主页时隐藏 WebView：alpha=0 仍会吃触摸，必须 INVISIBLE + 禁用，
    // 否则主页看起来是首页，点击却落到下层网页。
    LaunchedEffect(tab.id, tab.url) {
        val onHome = tab.url.isEmpty()
        if (!onHome) webViewHidden = false
        tab.contentView.apply {
            alpha = if (onHome) 0f else 1f
            visibility = if (onHome) {
                tab.hiddenVisibility
            } else {
                android.view.View.VISIBLE
            }
            isEnabled = !onHome
            isClickable = !onHome
            isFocusable = !onHome
            isFocusableInTouchMode = !onHome
        }
        // WebView 已经隐藏，主页现在才允许采集
        if (onHome) webViewHidden = true
    }

    // 文件选择 / 拍照 / 扫码 / 权限申请的启动器（BrowserLaunchers.kt）
    val launchers = ui.rememberBrowserLaunchers(settings, context, state, clipboard)

    ui.BindTabCallbacks(
        settings = settings,
        context = context,
        tab = tab,
        launchers = launchers,
        scope = scope,
        haptic = haptic,
        extensions = extensions,
        history = history,
    )

    // 固定（停靠）栏：滑动时页面深入栏下，滑回页面顶部 / 底部恢复（判定见 BarOverlap，状态在 ui.barOverlap）。
    // dockedBarPx 是栏占掉网页区域的像素高度，底栏要把导航栏算进去：恢复瞬间网页区域按这个高度缩小，判定要据此留迟滞。
    val barDensity = androidx.compose.ui.platform.LocalDensity.current
    val navBarInsets = WindowInsets.navigationBars
    val dockedBarPx: () -> Int = {
        val body = with(barDensity) { barLayout.style.metrics.height.roundToPx() }
        if (barLayout.reservesBottom) body + navBarInsets.getBottom(barDensity) else body
    }
    ui.BarAutoHideEffects(
        tab = tab,
        barFixed = barFixed,
        dockedEdge = if (barFixed) barLayout.edge else null,
        dockedBarPx = dockedBarPx,
        compactOnScroll = settings.barPosition == BAR_POS_SPLIT_BOTTOM,
    )

    val statusBarHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }
    // 停靠在顶部的栏占掉网页区域顶部一段：网页从「状态栏 + 栏」下面开始，而不是被悬浮的栏盖住
    val dockedTopBody = if (barLayout.reservesTop) barLayout.style.metrics.height else 0.dp
    val topReserved = statusBarHeight + dockedTopBody
    // 悬浮三段式：栏不隐藏（barHidden 恒为 false），而是缩成小胶囊（barCompact，阈值与自动隐藏一致）；
    // 缩小时与默认导航栏样式的「沉浸浏览」一致：顶部状态栏留白随滑动收起，网页铺到屏幕顶，上滑展开后恢复
    val immersiveScrolled = barHidden || (barLayout.style.splitPills && ui.barCompact && tab.url.isNotEmpty())
    // 「沉浸式浏览体验」只管 WebView 标签；关闭后网页始终从状态栏（及顶部停靠栏）下面开始
    val immersive = tab.isGecko || settings.webImmersive
    // 网页态状态栏背景（渐进模糊带）生效的条件：仅 WebView、非顶部停靠栏样式（停靠栏自己的底板已铺到状态栏下）
    val statusBandActive = immersive && webGlassAvailable && settings.blurEnabled && !barLayout.reservesTop
    // 固定顶栏保护：与模糊开关无关（关掉模糊时网页同样不该顶进状态栏）
    val topBarGuard = tab.url.isNotEmpty() && !barLayout.reservesTop
    // 页面自己带固定顶栏时，上滑沉浸不让网页铺到状态栏下，状态栏区域保持加载完成时的填充；没有时才收起留白、让网页铺到屏幕顶
    if (topBarGuard) {
        LaunchedEffect(tab.id, tab.url) {
            if (tab.url.isEmpty()) {
                tab.pageHasTopBar = false
                return@LaunchedEffect
            }
            if (tab.isGecko || tab.barWatcherActive) return@LaunchedEffect // 页面内事件驱动脚本在回报（PageBarWatcher.kt）
            // 自适应调度（不支持事件驱动时的退路）：加载 / 滚动 / 后台时不跑，稳定后每 5 秒一次（见 PageBarProbe.kt）
            tab.runPageBarProbe { tab.pollPageTopBar() }
        }
    }
    // statusKeepLatched = 页面固定顶栏当前是否在（带消失延迟）：顶栏在就给状态栏留白，顶栏随滑动收走后恢复铺满
    val keepStatusInset = topBarGuard && (tab.statusKeepLatched || !tab.topBarChecked)
    // 加载完成后原生主动检测（不依赖页面脚本「变化才回报」）；单页应用的顶栏渲染晚，所以隔几次再看
    if (topBarGuard) {
        LaunchedEffect(tab.id, tab.url, tab.loading) {
            if (tab.loading) return@LaunchedEffect
            for ((i, wait) in longArrayOf(300L, 1200L, 2500L).withIndex()) {
                delay(wait)
                if (!tab.isGecko) tab.pollPageTopBar()
                if (tab.pageHasTopBar) tab.statusKeepLatched = true
                if (tab.statusKeepLatched || i >= 1) tab.topBarChecked = true
                if (tab.statusKeepLatched) break
            }
            com.rosenii.mafari.util.Diag.log("top bar: ${tab.statusKeepLatched}")
        }
    }
    if (topBarGuard) {
        // 跟随顶栏的实际显隐：出现立即让出状态栏；消失要持续一小段时间才铺满（期间又出现则本协程被取消）
        LaunchedEffect(tab.id, tab.pageHasTopBar) {
            if (tab.pageHasTopBar) {
                tab.statusKeepLatched = true
            } else if (tab.statusKeepLatched) {
                delay(StatusInsetPolicy.TOP_BAR_GONE_MS)
                tab.statusKeepLatched = false
            }
        }
    }
    val stretchArmed = !tab.statusStretchSpent
    // 页面加载完成、还没滑动时取一次页面顶边底色：带顶栏的页面滑动后状态栏条用它固定铺，不实时取样滚动中的网页
    if (statusBandActive) {
        LaunchedEffect(tab.id, tab.url, tab.loading, tab.pageHasTopBar, tab.statusStretchSpent) {
            if (tab.url.isEmpty() || tab.loading || tab.isGecko || tab.statusStretchSpent) return@LaunchedEffect
            delay(350)
            tab.evaluateCore(STATUS_COLOR_JS, pageFallback = true) { raw ->
                StatusInsetPolicy.parseColor(raw)?.let { tab.statusFrozenColor = it }
            }
        }
    }
    // 加载完成且停在顶部时，截一次网页顶部极窄条作为状态栏填充源（StatusSnapshot.kt）
    if (statusBandActive && !tab.isGecko) {
        StatusStripCaptureEffect(tab)
    }
    // 页面加载完成后第一次离开顶部，就让网页铺到屏幕顶（不管栏是收起还是下滑后重新展开），状态栏的渐进模糊直接采样网页，
    // 范围包含整个状态栏；「留白 + 拉伸取样」只在页面（重新）加载完成后、未滑动时用一次，滑回顶部也不恢复（见 StatusInsetPolicy）
    val topInsetCollapsed = immersive && StatusInsetPolicy.collapsed(
        immersiveScrolled = immersiveScrolled,
        keepStatusInset = keepStatusInset,
        statusBandActive = statusBandActive,
        hasPage = tab.url.isNotEmpty(),
        stretchArmed = stretchArmed,
    )
    // 「拉伸取样」只在页面加载完成后的初始状态使用一次；离开顶部后（下滑唤出状态栏等）直接采样下层网页、不拉伸。
    // 页面自带固定顶栏时顶边静止，仍用拉伸
    // 顶栏停靠且页面已深入栏下：留白归零，网页铺到屏幕顶（栏的玻璃盖在网页上）
    val topInsetTarget = if (topInsetCollapsed || (immersive && barLayout.reservesTop && ui.barOverlap)) 0.dp else topReserved
    val animatedTopPadding by animateDpAsState(
        targetValue = topInsetTarget,
        // 非「固定在顶部」的栏：收起（网页铺满到状态栏）必须立即完成。用弹簧的话，过渡期间状态栏位置会露出一截底色，
        // 小幅度滑动时就表现成「状态栏背景冒出来」。只有回到最顶部（留白放回、拉伸层立刻盖住）才用弹簧
        animationSpec = if (topInsetTarget == 0.dp && !barLayout.reservesTop) {
            snap()
        } else {
            spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "statusInset",
    )
    // 弹簧会过冲到负值，padding 不允许负数
    // Gecko：留白随底栏收起而变化会让 GeckoView 在滑动途中逐帧重新布局 / 调整视口（掉帧主因），
    // 默认固定为状态栏高度；「Gecko 调试 → 状态栏留白随滚动收起」打开后才恢复动画。
    val fixedContentTop = tab.isGecko && !GeckoDebug.nativeImmersive
    // 只在布局阶段读取动画值（见 TopInset.kt）：滚动收起 / 回落的每一帧不再触发整个 BrowserScreen 重组
    val contentTopPx: androidx.compose.ui.unit.Density.() -> Int = {
        if (fixedContentTop) topReserved.roundToPx() else animatedTopPadding.coerceAtLeast(0.dp).roundToPx()
    }
    // Gecko 原生沉浸（仅网页状态；主页仍按普通留白排版）：GeckoView 占满内容区、尺寸恒定，
    // 状态栏留白用 offset 平移出来（只改位置、不触发 Gecko 重新布局），并把被推出屏幕的高度告诉 Gecko。
    val nativeInset = tab.isGecko && GeckoDebug.nativeImmersive && tab.url.isNotEmpty()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Gecko 原生沉浸的「最大可收起高度」：状态栏 + 停靠在顶部的栏
    val statusBarPx = with(density) { topReserved.roundToPx() }
    LaunchedEffect(tab.id, nativeInset, statusBarPx) {
        if (!nativeInset) {
            tab.geckoApplyImmersive(0, 0)
        } else {
            androidx.compose.runtime.snapshotFlow {
                with(density) { animatedTopPadding.coerceAtLeast(0.dp).roundToPx() }
            }.collect { tab.geckoApplyImmersive(statusBarPx, it) }
        }
    }

    val hide by animateFloatAsState(
        targetValue = if (barHidden && sheet == Sheet.None) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        label = "bottomBar",
    )
    // 弹簧动画每帧都会改 hide；直接在组合里比较 hide < 0.995f 会让整个 BrowserScreen 逐帧重组。
    // 包进 derivedStateOf 后只有「显示 / 不显示」这个结果翻转时才重组，位移 / 透明度仍在绘制阶段读取。
    val barVisible by remember { androidx.compose.runtime.derivedStateOf { !barHidden || hide < 0.995f } }
    // 停靠在底部的栏占掉网页区域底部一段（不含导航栏，导航栏在内容层另算）；栏收起时随 hide 归零。
    // 只在布局阶段读取 hide，避免弹簧动画逐帧重组。
    val dockedBottomBody = if (barLayout.reservesBottom) barLayout.style.metrics.height else 0.dp
    // 底栏停靠且页面已深入栏下：网页区域伸到屏幕底（栏 + 导航栏那一段都交给网页）。
    // WebView 随弹簧逐帧伸缩；Gecko 调整视口代价大（见上面 fixedContentTop 的说明），只在翻转时一次到位。
    // 悬浮三段式：只有「网页自己带固定在底部的整宽栏」且三段式处于展开状态时才让出栏的位置，
    // 页面的底部导航停在三段式上方不被遮挡；页面没有底栏、首页、或缩成小胶囊（向下滑动）时，内容铺满到屏幕底。
    // WebView 自适应检测（加载 / 滚动 / 后台时暂停，见 PageBarProbe.kt），Gecko 由内容脚本回报（见 PageBottomBar.kt / scroll-metrics.js）
    if (barLayout.style.splitPills) {
        LaunchedEffect(tab.id, tab.url, tab.isGecko) {
            if (tab.url.isEmpty() || tab.isGecko || tab.barWatcherActive) return@LaunchedEffect
            tab.runPageBarProbe { tab.pollPageBottomBar() }
        }
    }
    val bottomOverlapTarget = barLayout.reservesBottom &&
        (ui.barOverlap || (barLayout.style.splitPills && (tab.url.isEmpty() || !tab.pageHasBottomBar)))
    val bottomOverlapAnim by animateFloatAsState(
        targetValue = if (bottomOverlapTarget) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        label = "barOverlap",
    )
    // 网页区域为底栏保留的比例：1 = 全部保留（页面在栏上面结束），0 = 完全深入栏下。只在布局阶段读取
    val bottomReserveFactor: () -> Float = {
        val overlap = if (tab.isGecko) (if (bottomOverlapTarget) 1f else 0f) else bottomOverlapAnim
        1f - overlap.coerceIn(0f, 1f)
    }
    val contentBottomPx: androidx.compose.ui.unit.Density.() -> Int = {
        (dockedBottomBody.toPx() * (1f - hide) * bottomReserveFactor()).toInt()
    }

    // 二级页面的返回（含预见性返回）由 NavDisplay 接管；这里只处理浏览主界面自己的返回。
    BackHandler(enabled = backStack.size <= 1 && !settings.onboardingPending && !onboardingReplay) {
        when {
            // 视频全屏优先退出
            customView != null -> {
                tab.exitCustomView()
                customView = null
            }
            fileChooserChoice != null -> {
                fileChooserChoice?.callback?.onReceiveValue(null)
                fileChooserChoice = null
            }
            showFind -> {
                tab.clearFind()
                showFind = false
            }
            showBookmarkCreate -> showBookmarkCreate = false
            showFavEditor -> showFavEditor = false
            showGroupPopup -> showGroupPopup = false
            showGroupPicker -> showGroupPicker = false
            showQuickPicker -> showQuickPicker = false
            sheet != Sheet.None -> sheet = Sheet.None
            // 栏被用户主动下滑隐藏：系统返回手势先把栏呼出来（弹层 / 查找等已在上面先处理）
            ui.barUserHidden && barHidden -> {
                ui.barUserHidden = false
                barHidden = false
            }
            // 阅读模式：返回先退出阅读模式
            tab.readerActive -> tab.exitReader()
            tab.canGoBack -> tab.goBack()
            // 唯一的空白无痕标签：关掉只会再冒出一个空白无痕标签（无痕模式要手动切换才退出），返回直接退出应用
            tab.incognito && tab.isBlank && state.tabs.count { it.incognito } == 1 -> (context as? Activity)?.finish()
            state.tabs.size > 1 -> state.closeTab(state.activeIndex)
            else -> (context as? Activity)?.finish()
        }
    }

    // 二级页面（设置 / 关于 / 下载 / 书签历史等）共用的依赖，页面内容在 BrowserPages.kt
    val nav = BrowserNav(
        settings = settings,
        state = state,
        favorites = favorites,
        history = history,
        extensions = extensions,
        pushPage = ::pushPage,
        popPage = ::popPage,
        popToBrowser = ::popToBrowser,
        openInBrowser = ::openInBrowser,
        onOpenGuide = {
            // 先退回浏览主界面（引导只在 backStack 只剩主界面时摆放），再从第一步开始
            popToBrowser()
            onboardingStep = 0
            onboardingReplay = true
        },
    )
    // 「全局应用」：二级页面用壁纸当背景（见 GlobalWallpaper.kt）；没壁纸 / 开关关闭时为 null
    val wallpaperOverlay = remember(settings.wallpaperBrightness) {
        WallpaperBlurCache.brightnessOverlay(settings.wallpaperBrightness)
    }
    // 首页文字明暗跟着壁纸走：深壁纸白字、浅壁纸深字（不再只看 App 深浅色模式）
    // 只在开启模糊、缓存图还没生成好时补明暗层；不开模糊时壁纸原样显示
    val wallpaperScrim = settings.wallpaperBlur && !wallpaperFromCache
    val wallpaperDark = rememberWallpaperIsDark(
        wallpaperBitmap,
        wallpaperOverlay,
        if (wallpaperScrim) WallpaperBlurCache.scrimColor(isAppDarkTheme()) else null,
    )
    val globalWallpaper = remember(settings.wallpaperGlobal, wallpaperBitmap, wallpaperScrim, wallpaperOverlay) {
        if (settings.wallpaperGlobal && wallpaperBitmap != null) {
            GlobalWallpaper(wallpaperBitmap, scrim = wallpaperScrim, overlay = wallpaperOverlay)
        } else null
    }
    Box(modifier = Modifier.fillMaxSize()) {
    // 二级页面卡片玻璃的采样层：一张只画页面背景的静态层，垫在导航栈下面
    val cardGlass = rememberGlassActive(settings.blurEnabled)
    val cardBackdrop = rememberLayerBackdrop()
    CompositionLocalProvider(
        LocalGlobalWallpaper provides globalWallpaper,
        LocalCardBackdrop provides if (cardGlass) cardBackdrop else null,
    ) {
    if (cardGlass) {
        Box(Modifier.fillMaxSize().layerBackdrop(cardBackdrop).pageBackground())
    }
    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = { popPage() },
        effects = NavDisplayEffects(
            cornerClipRadius = rememberNavSystemCornerRadius(),
            backdropColor = MiuixTheme.colorScheme.surface,
        ),
    ) {
    entry<AppRoute.Browser> {
    CompositionLocalProvider(
        LocalLiquidBackdrop provides if (glassAvailable && settings.blurEnabled) liquidBackdrop else null,
        // 壁纸模糊开启且模糊图已读出：首页取样源已是预模糊图，卡片不再叠加实时模糊
        LocalWallpaperPreBlurred provides (settings.wallpaperBlur && blurredWallpaper != null && wallpaperBitmap != null),
        LocalWallpaperSource provides wallpaperSource,
    ) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 弹层动画期间页面本身没有任何变化，但整窗每帧都会重绘；把页面（含底栏、收藏卡片、
            // 顶部模糊带等所有玻璃取样方）冻结成一张离屏纹理，每帧只做一次贴图合成，
            // 不再重复执行这些模糊着色器。仅主页（无 WebView）启用，避免 WebView 进离屏层。
            .graphicsLayer {
                compositingStrategy = if (homeBlurAvailable && sheetHostActive) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
            }
            .background(MiuixTheme.colorScheme.surface),
    ) {
        // 采集网页 / 首页内容，供外部的 MIUIX 玻璃底栏取样。底栏本身不能放进采集层。
        Box(
            modifier = Modifier
                .fillMaxSize()
                // MIUIX backdrop 在主页采集 Compose 内容；WebView 内核的网页态也采集（WebView 已显式开启硬件层，
                // 不会再与 RuntimeShader 组合闪烁 / 崩溃）。Gecko 内核：TextureView 后端同样采集，SurfaceView 后端不采集，继续用假玻璃。
                .then(
                    if (glassAvailable) {
                        Modifier.layerBackdrop(browserBackdrop).then(
                            // Kyant 整页层只有液态玻璃模式才有人读（miuix 模式下 activeLiquidBackdrop / 各按钮都忽略它），
                            // 不是该模式就不录制，省掉每帧对整个首页的第二份录制
                            if (settings.liquidGlass) Modifier.kyantLayerBackdrop(liquidBackdrop) else Modifier,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {

        // ---- 首页壁纸：铺满全屏，盖住状态栏 ----
        BrowserWallpaperLayer(
            tab = tab,
            wallpaperBitmap = wallpaperBitmap,
            wallpaperFromCache = wallpaperFromCache,
            wallpaperScrim = wallpaperScrim,
            blurredWallpaper = blurredWallpaper,
            wallpaperLayout = wallpaperLayout,
            wallpaperOverlay = wallpaperOverlay,
            wallpaperBackdrop = wallpaperBackdrop,
            liquidRecord = if (settings.liquidGlass && settings.blurEnabled) Modifier.kyantLayerBackdrop(wallpaperLiquidBackdrop) else Modifier,
        )

        // ---- 网页内容：从状态栏下面开始，不再压到状态栏 ----
        ui.BrowserContentLayer(
            settings = settings,
            state = state,
            tab = tab,
            context = context,
            favorites = favorites,
            history = history,
            homeFavEntries = homeFavEntries,
            homeGroups = homeGroups,
            wallpaperBitmap = wallpaperBitmap,
            wallpaperDark = wallpaperDark,
            wallpaperBackdrop = wallpaperBackdrop,
            wallpaperLiquidBackdrop = wallpaperLiquidBackdrop,
            startScroll = startScroll,
            barLayout = barLayout,
            quickRunner = quickRunner,
            nativeInset = nativeInset,
            contentTopPx = contentTopPx,
            contentBottomPx = contentBottomPx,
            bottomReserveFactor = bottomReserveFactor,
            animatedTopPadding = { animatedTopPadding },
            pushPage = ::pushPage,
            onHomePullCancel = {
                if (editing && !addressDirty) {
                    editing = false
                    focus.clearFocus()
                    softKeyboard?.hide()
                }
            },
            // 首页下拉：与「搜索」快捷方式一致——展开底栏、进入地址编辑并弹键盘（已在编辑 / 有弹层时忽略）
            onHomePullDown = {
                if (!editing && sheet == Sheet.None && tab.url.isEmpty()) {
                    barHidden = false
                    barMinimized = false
                    address = ""
                    addressDirty = false
                    editing = true
                }
            },
        )
        } // backdrop capture layer ends before the floating toolbar

        // ---- 网页态的状态栏背景：高级材质，以网页最顶部一条区域为采样层（仅 WebView；Gecko 保持原样）----
        // 只有两种形态、硬切换（无透明度动画）：加载完成未滑动（一次性，刷新前不再回来）/ 页面带固定顶栏 → 采样「拉伸的网页顶边」；
        // 其余所有时刻（上滑下滑都一样）网页铺满到状态栏，直接采样下层网页（不镜像不拉伸）的渐进模糊，半径 13。
        // 停靠在顶部的栏自己的底板已经铺到状态栏下，不叠加
        if (statusBandActive) {
            val frozenColor = tab.statusFrozenColor
            val useSnapshot = StatusInsetPolicy.useSnapshot(tab.url.isNotEmpty(), topInsetCollapsed, stretchArmed, keepStatusInset)
            if (useSnapshot && (tab.statusBaked != null || tab.statusStrip != null)) {
                // 未滑动 / 回到顶部 / 带固定顶栏：贴加载完成时做好的那一张
                StatusSnapshotBand(tab)
            } else if (!stretchArmed && keepStatusInset && !topInsetCollapsed && frozenColor != null) {
                // 带顶栏但还没来得及截图就滑走了：退回固定色
                FrozenStatusStrip(frozenColor)
            } else {
                StatusBarMaterialBand(
                    backdrop = browserBackdrop,
                    stretched = StatusInsetPolicy.stretched(stretchArmed, keepStatusInset, topInsetCollapsed),
                    sampleSkipPx = {
                        @Suppress("DEPRECATION")
                        tab.webViewOrNull?.let { STATUS_SAMPLE_SKIP_CSS_PX * it.scale } ?: StatusSampleSkip.toPx()
                    },
                )
            }
        }

        // ---- 悬浮三段式沉到底部、网页在它上面结束时，那一行的背景：miuix 渐进模糊（direction = Bottom）----
        // 行高 = 栏高 + 导航栏，随「让位比例 / 栏收起」动画；采样镜像后的网页底部内容；仅 WebView
        if (webGlassAvailable && settings.blurEnabled && barLayout.style.splitPills && barLayout.reservesBottom) {
            val navBarsForBand = WindowInsets.navigationBars
            BottomBarProgressiveBand(
                backdrop = browserBackdrop,
                heightPx = { (navBarsForBand.getBottom(this) * bottomReserveFactor().coerceIn(0f, 1f)).toInt() + contentBottomPx() },
                alpha = { bottomReserveFactor().coerceIn(0f, 1f) * (1f - hide).coerceIn(0f, 1f) },
            )
        }

        // ---- 新建标签页：顶部渐进模糊（与子页面顶栏同款 miuix 渐进模糊）----
        // 放在采集层之外，只采样首页内容；仅在内容滚到状态栏下方时淡入。
        if (homeBlurAvailable && settings.blurEnabled &&
            top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()
        ) {
            val startFadePx = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
            Box(modifier = Modifier.fillMaxSize()) {
                TopProgressiveBlurBand(
                    backdrop = browserBackdrop,
                    alpha = { startScroll.value / startFadePx },
                    modifier = Modifier.matchParentSize(),
                    barHeight = 8.dp,
                    // 有壁纸时不叠主题色，避免白雾盖住壁纸；无壁纸时跟随主题 surface
                    tint = if (wallpaperBitmap != null) Color.Unspecified
                    else MiuixTheme.colorScheme.surface.copy(alpha = 0.3f),
                )
            }
        }


        // ---- 地址栏输入中：底栏以外的区域是「收键盘」热区 ----
        // 透明遮罩盖在网页之上、底栏之下：点击只退出编辑并收起键盘，不会落到网页上
        // （避免误触链接 / 按钮）；同时吞掉拖动，输入时不让网页跟着滚动。
        // 下拉刷新指示器：放在采集层之外，圆形底板才能用高级材质采样页面内容
        Box(modifier = Modifier.fillMaxSize()) {
            PullSpinnerHost(
                tab = tab,
                backdrop = glassBackdrop,
                liquid = if (settings.liquidGlass) barLiquidBackdrop else null,
                blurEnabled = settings.blurEnabled,
                textureBlurEnabled = glassAvailable,
            )
        }
        // ---- 加载进度条：与下拉刷新指示器同一层（采集层与所有渐进模糊带之外、在它们之上），不会被模糊采样 ----
        ui.BrowserProgressOverlay(
            tab = tab,
            barLayout = barLayout,
            contentTopPx = contentTopPx,
            inBar = !alwaysMin && !ui.barHidden && (barLayout.docked || !barMinimized),
        )

        // ---- 网页朗读：阅读模式或正在朗读时出现，右下角、底栏 / 导航栏上方，停止后隐藏 ----
        val speechFloating = webSpeech.state == SpeechState.SPEAKING ||
            webSpeech.state == SpeechState.PREPARING ||
            webSpeech.state == SpeechState.PAUSED
        if ((tab.readerActive || speechFloating) && customView == null && !ui.editing) {
            val bottomReserve = with(LocalDensity.current) { contentBottomPx().toDp() }
            CompositionLocalProvider(LocalPageGlassBackdrop provides glassBackdrop) {
                WebSpeechButton(
                    speech = webSpeech,
                    backdrop = glassBackdrop,
                    liquid = if (settings.liquidGlass) barLiquidBackdrop else null,
                    onOpen = { ui.speechSheetShow = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = bottomReserve + 72.dp),
                )
            }
        }
        // 朗读面板：阅读模式悬浮按钮和网页态「更多 → 朗读」共用；在首页也能渲染，但入口不会打开它
        SpeechSheet(
            show = ui.speechSheetShow,
            backdrop = glassBackdrop,
            onDismiss = { ui.speechSheetShow = false },
            player = webSpeech,
            chapterTitle = tab.title.ifBlank { tr("网页正文") },
            onPlay = { playWebSpeech() },
            onPause = { webSpeech.pause() },
            onStop = { webSpeech.stop() },
            canPlay = tab.url.isNotBlank(),
        )
        BrowserFloatingBar(
            ui = ui,
            settings = settings,
            state = state,
            tab = tab,
            context = context,
            clipboard = clipboard,
            focus = focus,
            haptic = haptic,
            barLayout = barLayout,
            alwaysMin = alwaysMin,
            barFixed = barFixed,
            displayAddress = displayAddress,
            glassAvailable = glassAvailable,
            glassBackdrop = glassBackdrop,
            barLiquidBackdrop = barLiquidBackdrop,
            barMinimizedState = barMinimizedState,
            addressDirtyState = addressDirtyState,
            hide = { hide },
            barVisible = { barVisible },
            quickRunner = quickRunner,
            pushPage = ::pushPage,
        )

        // ---- 地址栏搜索引擎快捷切换菜单：恢复为最初的普通玻璃弹层，避免新级联菜单点击即消失 ----
        LaunchedEffect(ui.editing) { if (!ui.editing) ui.engineMenuShow = false }
        // 输入时键盘会盖住屏幕下半部分，而弹层只看窗口高度（不含键盘），会误判下方放得下而向下弹被键盘遮住。
        // 所以图标不在屏幕上部（底栏 / 悬浮栏）时一律向上弹：anchor.top 取页面之外的远值，弹层判定下方放不下而翻到上方，
        // 并以 anchor.bottom（图标上沿再留 8dp）为底边；停靠在顶部的栏才向下弹
        val engineAnchor = ui.engineMenuAnchor
        val engineScreenH = LocalConfiguration.current.screenHeightDp * LocalDensity.current.density
        val engineGap = with(LocalDensity.current) { 8.dp.toPx() }
        AppGlassPopup(
            show = ui.engineMenuShow && ui.editing,
            onDismissRequest = { ui.engineMenuShow = false },
            anchorBounds = if (engineAnchor.center.y > engineScreenH * 0.3f) {
                androidx.compose.ui.geometry.Rect(engineAnchor.left, 1e7f, engineAnchor.right, engineAnchor.top - engineGap)
            } else {
                engineAnchor
            },
            backdrop = if (glassAvailable) glassBackdrop else null,
            alignStart = true,
            sizing = top.yukonga.miuix.kmp.glass.GlassPopupSizing(minWidth = 140.dp, maxWidth = 240.dp),
        ) {
            settings.allSearchEngines.forEachIndexed { index, engine ->
                top.yukonga.miuix.kmp.glass.GlassPopupItem(
                    text = if (index == settings.searchIndex) engine.name + "  ✓" else engine.name,
                    onClick = {
                        settings.updateSearch(index)
                        ui.engineMenuShow = false
                    },
                )
            }
        }

        // 隐藏状态不放置透明热区：底部网页区域完全交给 WebView 处理点击、长按和滚动。
        // 通过 WebView 的 scrollY 方向判断下拉恢复，不通过点击底部区域恢复。

    // 菜单功能的执行：底部「更多」菜单和首页「快捷菜单」共用（实现在 BrowserMenuActions.kt）
    fun runMenuAction(action: MenuAction) {
        ui.performMenuAction(action, state, favorites, context, scope, clipboard, launchers, ::pushPage)
    }
    quickRunner.run = { runMenuAction(it) }

    // 长按应用图标的快捷方式（搜索 / 设置 / 扫一扫 / 书签 / 历史，见 AppShortcuts）：先回到浏览主界面、收起弹层，再执行
    LaunchedEffect(shortcutAction) {
        val id = shortcutAction ?: return@LaunchedEffect
        popToBrowser()
        sheet = Sheet.None
        when (id) {
            // 搜索：展开底栏并进入地址编辑（全选当前网址 + 弹键盘，与点地址栏一致）
            AppShortcuts.SEARCH -> {
                barHidden = false
                barMinimized = false
                address = state.activeTab.url
                addressDirty = false
                editing = true
            }
            AppShortcuts.SETTINGS -> runMenuAction(MenuAction.Settings)
            AppShortcuts.SCAN -> runMenuAction(MenuAction.Scan)
            AppShortcuts.BOOKSHELF -> runMenuAction(MenuAction.Bookshelf)
            AppShortcuts.BOOKMARKS -> runMenuAction(MenuAction.Bookmarks)
            AppShortcuts.HISTORY -> runMenuAction(MenuAction.History)
        }
        onShortcutConsumed()
    }

    // 脚本总开关 / 启用范围 / 脚本菜单与地址栏脚本图标的状态同步（BrowserMenuActions.kt）
    ui.ScriptStateEffects(settings, state, context)

    // 标签页列表：打开时自动滚到当前标签并高亮（逻辑在 BrowserTabsSheet.kt）
    val tabsListState = rememberLazyListState()
    TabsAutoScroll(
        sheetOpen = sheet == Sheet.Tabs,
        tabsPage = tabsPage,
        state = state,
        tabsStyle = settings.tabsStyle,
        listState = tabsListState,
        settings = settings,
    )

    // ---- 底部弹层（BrowserSheetHost.kt）----
    ui.BrowserSheetHost(
        settings = settings,
        context = context,
        state = state,
        menuOrder = menuOrder,
        liquidBackdrop = liquidBackdrop,
        glassAvailable = glassAvailable,
        glassBackdrop = glassBackdrop,
        clipboard = clipboard,
        tab = tab,
        tabsListState = tabsListState,
        pushPage = ::pushPage,
        runMenuAction = ::runMenuAction,
        speechActive = webSpeech.state == SpeechState.SPEAKING ||
            webSpeech.state == SpeechState.PREPARING ||
            webSpeech.state == SpeechState.PAUSED,
    )

    // ---- 对话框 / 弹窗（BrowserDialogHost.kt）----
    ui.BrowserDialogHost(
        settings = settings,
        context = context,
        state = state,
        favorites = favorites,
        homeGroups = homeGroups,
        scope = scope,
        liquidBackdrop = liquidBackdrop,
        extensions = extensions,
        defaultBrowserLauncher = defaultBrowserLauncher,
        tab = tab,
        glassAvailable = glassAvailable,
        glassBackdrop = glassBackdrop,
        pushPage = ::pushPage,
        openInBrowser = ::openInBrowser,
        launchers = launchers,
        box = this@Box,
    )
    }
    // 引导进行中进入二级页面（备份 / Firefox 同步）：浏览主页被推到下面，转场里不能露出首页，用纯色盖住
    if (settings.onboardingPending || onboardingReplay) {
        Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
    }
    }
    }
    }
    entry<AppRoute.Settings> { nav.SubPage(AppRoute.Settings) }
    entry<AppRoute.About> { nav.SubPage(AppRoute.About) }
    entry<AppRoute.PrivacyPolicyPage> { nav.SubPage(AppRoute.PrivacyPolicyPage) }
    entry<AppRoute.Downloads> { nav.SubPage(AppRoute.Downloads) }
    entry<AppRoute.Bookshelf> { nav.SubPage(AppRoute.Bookshelf) }
    entry<AppRoute.Reader> { route -> nav.SubPage(route) }
    entry<AppRoute.AdBlockPage> { nav.SubPage(AppRoute.AdBlockPage) }
    entry<AppRoute.MediaSniffPage> { nav.SubPage(AppRoute.MediaSniffPage) }
    entry<AppRoute.PlayerGesturePage> { nav.SubPage(AppRoute.PlayerGesturePage) }
    entry<AppRoute.CookiePage> { nav.SubPage(AppRoute.CookiePage) }
    entry<AppRoute.PasswordPage> { nav.SubPage(AppRoute.PasswordPage) }
    entry<AppRoute.FxaPage> { nav.SubPage(AppRoute.FxaPage) }
    entry<AppRoute.BackupPage> { nav.SubPage(AppRoute.BackupPage) }
    entry<AppRoute.AutoCleanPage> { nav.SubPage(AppRoute.AutoCleanPage) }
    entry<AppRoute.PrivacyEnhancePage> { nav.SubPage(AppRoute.PrivacyEnhancePage) }
    entry<AppRoute.Extensions> { nav.SubPage(AppRoute.Extensions) }
    entry<AppRoute.GeckoProtectionPage> { nav.SubPage(AppRoute.GeckoProtectionPage) }
    entry<AppRoute.WebViewDebugPage> { nav.SubPage(AppRoute.WebViewDebugPage) }
    entry<AppRoute.GeckoDebugPage> { nav.SubPage(AppRoute.GeckoDebugPage) }
    entry<AppRoute.GeckoExtensions> { nav.SubPage(AppRoute.GeckoExtensions) }
    entry<AppRoute.WebViewExtensions> { nav.SubPage(AppRoute.WebViewExtensions) }
    entry<AppRoute.Library> { route -> nav.SubPage(route) }
    }
    }
    // 用户引导：盖在最上层。进入二级页面（备份 / Firefox 同步）时只是「不摆放」（visible = false），并不撤出组合：
    // 当前步骤、滚动位置和背景动画都留着，返回时第一帧就是完整的引导页，不会再闪出下面的浏览器首页
    if (settings.onboardingPending || onboardingReplay) {
        OnboardingScreen(
            visible = backStack.size <= 1,
            settings = settings,
            menuOrder = menuOrder,
            step = onboardingStep,
            onStepChange = { onboardingStep = it },
            onOpenBackup = { pushPage(AppRoute.BackupPage) },
            onOpenFxa = { pushPage(AppRoute.FxaPage) },
            onFinish = {
                if (settings.onboardingPending) settings.markOnboardingDone()
                onboardingReplay = false
                onboardingStep = 0
            },
        )
    }
    // 导航栏手势指引：盖在所有页面之上（在设置里切换样式时也能立刻看到）
    NavGestureGuideHost(settings = settings, blocked = settings.onboardingPending || onboardingReplay)
    }
}
