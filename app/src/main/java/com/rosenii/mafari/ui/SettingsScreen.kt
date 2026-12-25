/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import top.yukonga.miuix.kmp.icon.symbol.XiaomiOneFingerLink
import top.yukonga.miuix.kmp.icon.symbol.Moments
import androidx.compose.ui.res.vectorResource
import com.rosenii.mafari.R
import com.rosenii.mafari.util.advancedMaterialSupported
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import com.rosenii.mafari.appContainer
import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.browser.HOME_QUICK_ROWS_MAX
import com.rosenii.mafari.data.BLUR_FROST
import com.rosenii.mafari.data.BLUR_LIQUID
import com.rosenii.mafari.data.BLUR_MIUIX
import com.rosenii.mafari.data.BLUR_OFF
import com.rosenii.mafari.data.HOME_FAV_ROWS_MAX
import com.rosenii.mafari.data.HOME_GROUP_ROWS_MAX
import com.rosenii.mafari.data.HOME_PRIVACY
import com.rosenii.mafari.data.GlassParams
import com.rosenii.mafari.data.LiquidParams
import com.rosenii.mafari.data.HOME_RECENT
import com.rosenii.mafari.data.HOME_DOWNLOADS
import com.rosenii.mafari.util.looksLikeUrl
import com.rosenii.mafari.BuildConfig
import com.rosenii.mafari.adblock.AdBlock
import com.rosenii.mafari.browser.CacheCleaner
import com.rosenii.mafari.browser.DefaultBrowser
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.data.DESKTOP_UA
import com.rosenii.mafari.data.ENGINE_GECKO
import com.rosenii.mafari.data.HOME_MODE_CUSTOM
import com.rosenii.mafari.data.HOME_MODE_NEW_TAB
import com.rosenii.mafari.data.PasswordDb
import com.rosenii.mafari.data.RestoreMode
import com.rosenii.mafari.data.SEARCH_ENGINES
import com.rosenii.mafari.net.GitHubAccelerate
import com.rosenii.mafari.data.rememberSearchIcon
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.sync.fxa.FxaUi
import com.rosenii.mafari.engine.gecko.GeckoDebug
import com.rosenii.mafari.engine.gecko.GeckoProtection
import com.rosenii.mafari.engine.gecko.GeckoRuntimeHolder
import com.rosenii.mafari.engine.gecko.GeckoSitePerms
import android.content.Intent
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.SunProtectionAdvised
import top.yukonga.miuix.kmp.icon.symbol.Wallpaper
import top.yukonga.miuix.kmp.icon.symbol.PaperTexture
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.AiWriting
import top.yukonga.miuix.kmp.icon.symbol.Custom
import top.yukonga.miuix.kmp.icon.symbol.BottomSplitScreen1
import top.yukonga.miuix.kmp.icon.symbol.Desktop
import top.yukonga.miuix.kmp.icon.symbol.IcMultiSplitScreen
import top.yukonga.miuix.kmp.icon.symbol.ComputerBackupRestore
import top.yukonga.miuix.kmp.icon.symbol.IcReference
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.HapticIntensity
import top.yukonga.miuix.kmp.icon.symbol.ZoomRing
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.IdCard
import top.yukonga.miuix.kmp.icon.symbol.PrivacyProtectionWatermark
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.Repair2
import top.yukonga.miuix.kmp.icon.symbol.Install
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.MarkAllAsRead
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Compass
import top.yukonga.miuix.kmp.icon.symbol.FullScreen
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/** 「高级材质」下拉的顺序（下标 ↔ blurMode）。 */
private val blurModes = listOf(BLUR_MIUIX, BLUR_FROST, BLUR_LIQUID, BLUR_OFF)

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onApplyUserAgent: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookshelf: () -> Unit = {},
    onOpenScripts: () -> Unit,
    onOpenExtensions: () -> Unit = {},
    onOpenGeckoProtection: () -> Unit = {},
    onOpenGeckoDebug: () -> Unit = {},
    onOpenWebViewDebug: () -> Unit = {},
    onOpenAdBlock: () -> Unit,
    onOpenMediaSniff: () -> Unit = {},
    onOpenPrivacyEnhance: () -> Unit,
    onOpenCookies: () -> Unit = {},
    onOpenPasswords: () -> Unit = {},
    onOpenBookmarks: () -> Unit,
    onOpenBackup: () -> Unit = {},
    onOpenFxa: () -> Unit = {},
    onOpenAutoClean: () -> Unit = {},
    onOpenAbout: () -> Unit,
    /** 「使用指南」：重新打开新用户引导（由 BrowserScreen 实现：退回浏览主界面并盖上引导）。 */
    onOpenGuide: () -> Unit = {},
    onPageEnhancementsChange: (Boolean) -> Unit = {},
    blurEnabled: Boolean = true,
) {
    val context = LocalContext.current
    remember(context) { SearchUiSettings.load(context) }
    // 「设为默认浏览器」：从系统角色弹窗 / 系统设置页回来后刷新状态
    var isDefaultBrowser by remember { mutableStateOf(DefaultBrowser.isDefault(context)) }
    var defaultRequestAt by remember { mutableStateOf(0L) }
    val defaultBrowserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefaultBrowser = DefaultBrowser.isDefault(context)
        // 用户多次拒绝后系统不再弹角色窗口，会立刻返回取消：直接带去系统「默认应用」设置页
        if (!isDefaultBrowser && android.os.SystemClock.elapsedRealtime() - defaultRequestAt < 500) {
            runCatching { context.startActivity(DefaultBrowser.settingsIntent()) }
        }
    }
    DisposableEffect(context) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) isDefaultBrowser = DefaultBrowser.isDefault(context)
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    // 「密码」行的摘要：已保存条数（只数行数，不解密）；从密码页返回时重新统计
    var passwordCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(PasswordDb.version) {
        passwordCount = withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.count(it) } }
    }
    var showUa by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSearchSuggestion by remember { mutableStateOf(false) }
    var showAddEngine by remember { mutableStateOf(false) }
    var showMirror by remember { mutableStateOf(false) }
    var showWallpaper by remember { mutableStateOf(false) }
    var showWallpaperEffects by remember { mutableStateOf(false) }
    var showAppIcon by remember { mutableStateOf(false) }
    var showGlassParams by remember { mutableStateOf(false) }
    var showPermSheet by remember { mutableStateOf(false) }
    var showPermExceptions by remember { mutableStateOf(false) }
    var exceptionSite by remember { mutableStateOf<String?>(null) }
    // Gecko 网站权限（自动播放 / 持久存储 / 跨站 Cookie / DRM / 例外网站…）的存储
    LaunchedEffect(Unit) { GeckoSitePerms.load(context) }
    var showDonate by remember { mutableStateOf(false) }
    val uboInstalled = remember {
        context.appContainer.webExtensionsOrNull?.repo?.list()?.any {
            it.enabled && (it.spec.id.contains("uBlock0", true) || it.spec.name.contains("uBlock Origin", true))
        } == true
    }
    var showHomeSheet by remember { mutableStateOf(false) }
    var showHomeUrlDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var reclaimable by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { reclaimable = withContext(Dispatchers.IO) { CacheCleaner.reclaimableBytes(context) } }
    // 壁纸：系统照片选择器（Photo Picker），不需要文件权限，只授权用户选中的那张图
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) settings.importWallpaper(uri)
    }

    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val popupVisuals = appPopupVisuals()
    // 底栏分页：每页各自记住滚动位置和大标题折叠状态
    var tab by rememberSaveable { mutableStateOf(SETTINGS_TAB_GENERAL) }
    val scrollStates = List(SETTINGS_TAB_COUNT) { rememberScrollState() }
    val scrollBehaviors = List(SETTINGS_TAB_COUNT) { MiuixScrollBehavior() }
    val scrollBehavior = scrollBehaviors[tab]
    // 搜索：全屏界面 + 点结果后定位到对应行
    var searchExpanded by remember { mutableStateOf(false) }
    var pendingAnchor by rememberSaveable { mutableStateOf<String?>(null) }
    val anchors = remember { SettingsAnchors() }
    val pageAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    val density = LocalDensity.current
    LaunchedEffect(pendingAnchor) {
        val id = pendingAnchor ?: return@LaunchedEffect
        anchors.reveal(id, scrollStates[tab], scrollBehaviors[tab], with(density) { 12.dp.toPx() })
        pendingAnchor = null
    }
    val topScrolled = rememberTopBarScrolled(scrollBehavior)

    CompositionLocalProvider(
        LocalLiquidBackdrop provides if (glass) liquidBackdrop else null,
        LocalSettingsAnchors provides anchors,
    ) {
    // 根层铺不透明页面底色：开 / 关搜索时页面与搜索层都是半透明的，否则会透出导航栈里的上一页而闪烁
    Box(Modifier.fillMaxSize().pageBackground()) {
    Scaffold(
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pageAlpha.value },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            PageGlassTopBar(
                title = tr("设置"),
                backdrop = backdrop,
                glass = glass,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                backButton = {
                    LiquidGlassBackButton(
                        backdrop = if (glass) liquidBackdrop else null,
                        surfaceVisible = topScrolled,
                        onClick = onBack,
                    )
                },
                actions = {
                    LiquidGlassButton(
                        onClick = { showDonate = true },
                        backdrop = if (glass) liquidBackdrop else null,
                        surfaceVisible = topScrolled,
                    ) { CoffeeCupIcon(Modifier.size(20.dp), MiuixTheme.colorScheme.onSurface) }
                },
            )
        },
        bottomBar = {
            SettingsBottomBar(
                selectedIndex = tab,
                onSelect = { tab = it },
                onSearch = { searchExpanded = true },
                backdrop = if (glass) backdrop else null,
            )
        },
    ) { innerPadding ->
        val topInset = innerPadding.calculateTopPadding()
        anchors.topInsetPx = with(density) { topInset.toPx() }
        anchors.bottomInsetPx = with(density) { innerPadding.calculateBottomPadding().toPx() }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { anchors.viewport = it }
                    .layerBackdrop(backdrop)
                    .kyantLayerBackdrop(liquidBackdrop)
                    .scrollEndHaptic()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .pageBackground()
                    .verticalScroll(scrollStates[tab])
                    .padding(top = topInset)
                    // 沉浸：内容可滚到悬浮底栏下方，仅在末尾留出底栏高度（已含手势小白条）
                    .padding(bottom = 12.dp + innerPadding.calculateBottomPadding()),
            ) {
                key(tab) {
                    if (tab == SETTINGS_TAB_GENERAL) {
                        SmallTitle(text = tr("外观"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            var languageSel by remember { mutableStateOf(com.rosenii.mafari.i18n.I18n.selected) }
                            SettingsAnchor("语言") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("语言"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Translate.toImageVector(), IconPurple),
                                    items = listOf(tr("跟随系统"), "English", "简体中文", "繁體中文"),
                                    selectedIndex = languageSel.coerceIn(0, 3),
                                    onSelectedIndexChange = { idx ->
                                        if (idx != languageSel) {
                                            languageSel = idx
                                            com.rosenii.mafari.i18n.I18n.save(context, idx)
                                            Toast.makeText(context, tr("语言已切换，正在重启…"), Toast.LENGTH_SHORT).show()
                                            scope.launch {
                                                kotlinx.coroutines.delay(500)
                                                com.rosenii.mafari.backup.BackupManager.restartApp(context)
                                            }
                                        }
                                    },
                                )
                            }
                            SettingsAnchor("显示模式") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("显示模式"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.SunProtectionAdvised.toImageVector(), IconOrange),
                                    items = listOf(tr("跟随系统"), tr("浅色模式"), tr("深色模式")),
                                    selectedIndex = settings.themeMode.coerceIn(0, 2),
                                    onSelectedIndexChange = { settings.updateThemeMode(it) },
                                )
                            }
                            SettingsAnchor("壁纸") {
                                SettingsRow(
                                    title = tr("壁纸"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Wallpaper.toImageVector(), IconGreen),
                                    summary = if (settings.wallpaper.isBlank()) tr("未设置") else tr("已设置"),
                                    onClick = { showWallpaper = true },
                                )
                            }
                            SettingsAnchor("应用图标") {
                                SettingsRow(
                                    title = tr("应用图标"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.PaperTexture.toImageVector(), IconBlue),
                                    summary = AppIconManager.CHOICES[settings.appIcon.coerceIn(0, AppIconManager.CHOICE_COUNT - 1)].label,
                                    onClick = { showAppIcon = true },
                                )
                            }
                            // 低于 Android 13 没有高级材质可选
                            if (advancedMaterialSupported) {
                                SettingsAnchor("高级材质") {
                                    AppDropdownPreference(
                                        backdrop = if (glass) backdrop else null,
                                        title = tr("高级材质"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Background.toImageVector(), IconPurple),
                                        items = listOf(tr("柔光玻璃"), tr("磨砂"), tr("液态玻璃"), tr("纯色")),
                                        selectedIndex = blurModes.indexOf(settings.blurMode).coerceAtLeast(0),
                                        onSelectedIndexChange = {
                                            val changed = blurModes[it] != settings.blurMode
                                            settings.updateBlurMode(blurModes[it])
                                            if (changed) GeckoDebug.useTextureForMaterial(context, settings)
                                        },
                                    )
                                }
                            }
                            if (settings.blurMode == BLUR_MIUIX || settings.blurMode == BLUR_LIQUID) {
                                SettingsAnchor("自定义材质参数") {
                                    SettingsRow(
                                        title = tr("自定义材质参数"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.AiWriting.toImageVector(), IconYellow),
                                        summary = if (settings.blurMode == BLUR_LIQUID) liquidParamsSummary(settings) else glassParamsSummary(settings),
                                        onClick = { showGlassParams = true },
                                    )
                                }
                            }
                        }

                        SmallTitle(text = tr("布局"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            SettingsAnchor("地址栏显示") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("地址栏显示"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Custom.toImageVector(), IconGray),
                                    items = listOf(tr("网站标题"), tr("主域名"), tr("完整网址")),
                                    selectedIndex = settings.addressDisplay.coerceIn(0, 2),
                                    onSelectedIndexChange = { settings.updateAddressDisplay(it) },
                                )
                            }
                            SettingsAnchor("标签栏样式") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("标签栏样式"),
                                    startAction = settingsIcon(AppIcons.Tabs, IconBlue),
                                    items = listOf(tr("文字显示"), tr("卡片显示")),
                                    selectedIndex = settings.tabsStyle.coerceIn(0, 1),
                                    onSelectedIndexChange = { settings.updateTabsStyle(it) },
                                )
                            }
                            SettingsAnchor("导航栏样式") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("导航栏样式"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.BottomSplitScreen1.toImageVector(), IconBlue),
                                    // 顶部 / 底部：随页面滚动自动隐藏；固定在底部 / 顶部：始终显示，不再自动隐藏
                                    items = listOf(tr("顶部"), tr("底部"), tr("始终最小化"), tr("固定在底部"), tr("固定在顶部"), tr("悬浮三段式")),
                                    // 选项顺序与 BAR_POS_* 数值一致（0..5）
                                    selectedIndex = settings.barPosition.coerceIn(0, 5),
                                    onSelectedIndexChange = { settings.updateBarPosition(it) },
                                )
                            }
                            SettingsAnchor("手势指引") {
                                SettingsRow(
                                    title = tr("手势指引"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Moments.toImageVector(), IconYellow),
                                    summary = tr("导航栏手势怎么用"),
                                    onClick = { settings.gestureGuideRequested = true },
                                )
                            }
                            SettingsAnchor("定制主页") {
                                SettingsRow(
                                    title = tr("定制主页"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Desktop.toImageVector(), IconPurple),
                                    summary = homeContentSummary(settings),
                                    onClick = { showHomeSheet = true },
                                )
                            }
                            SettingsAnchor("同站链接新标签页打开") {
                                AppSwitchPreference(
                                    title = tr("同站链接新标签页打开"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.IcMultiSplitScreen.toImageVector(), IconGray),
                                    checked = settings.sameSiteNewTab,
                                    onCheckedChange = { settings.updateSameSiteNewTab(it) },
                                )
                            }
                            // WebView 专属（Gecko 对应的是下面的「原生沉浸」）
                            EngineRow(visible = !settings.geckoMode) {
                                SettingsAnchor("沉浸式浏览体验") {
                                    AppSwitchPreference(
                                        title = tr("沉浸式浏览体验"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.FullScreen.toImageVector(), IconGreen),
                                        checked = settings.webImmersive,
                                        onCheckedChange = { settings.updateWebImmersive(it) },
                                    )
                                }
                            }
                            // 与「Gecko 调试」里的原生沉浸是同一个开关（Gecko 专属）
                            EngineRow(visible = settings.geckoMode) {
                                SettingsAnchor("原生沉浸") {
                                    AppSwitchPreference(
                                        title = tr("原生沉浸"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.FullScreen.toImageVector(), IconGreen),
                                        summary = tr("状态栏、导航栏全沉浸浏览"),
                                        checked = GeckoDebug.nativeImmersive,
                                        onCheckedChange = { GeckoDebug.updateNativeImmersive(it) },
                                    )
                                }
                            }
                        }
                    }
                    if (tab == SETTINGS_TAB_BROWSING) {
                        SmallTitle(text = tr("浏览"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            SettingsAnchor("自定义起始页") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("自定义起始页"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.ComputerBackupRestore.toImageVector(), IconYellow),
                                    items = listOf(tr("默认主页"), tr("新建标签页"), tr("指定页面")),
                                    selectedIndex = settings.homeMode.coerceIn(0, 2),
                                    onSelectedIndexChange = {
                                        // 指定页面要先填网址，确认后才切换模式；其它两项立即生效
                                        if (it == HOME_MODE_CUSTOM) showHomeUrlDialog = true else settings.updateHomeMode(it)
                                    },
                                )
                            }
                            if (settings.homeMode == HOME_MODE_CUSTOM) {
                                SettingsAnchor("指定页面地址") {
                                    SettingsRow(
                                        title = tr("指定页面地址"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.ComputerBackupRestore.toImageVector(), IconYellow),
                                        summary = settings.homeCustomUrl.ifBlank { tr("未设置") },
                                        onClick = { showHomeUrlDialog = true },
                                    )
                                }
                            }
                            SettingsAnchor("重启恢复标签页") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("重启恢复标签页"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.IcReference.toImageVector(), IconGreen),
                                    items = listOf(tr("恢复为退出前的标签列表状态"), tr("恢复标签并打开新标签页"), tr("直接打开新标签页")),
                                    selectedIndex = settings.restoreTabsMode.coerceIn(0, 2),
                                    onSelectedIndexChange = { settings.updateRestoreTabsMode(it) },
                                )
                            }
                            SettingsAnchor("外部链接打开方式") {
                                AppDropdownPreference(
                                    backdrop = if (glass) backdrop else null,
                                    title = tr("外部链接打开方式"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Link.toImageVector(), IconBlue),
                                    items = listOf(tr("Mafari内打开"), tr("custom tab"), tr("其他浏览器")),
                                    selectedIndex = settings.linkOpenMode.coerceIn(0, 2),
                                    onSelectedIndexChange = { settings.updateLinkOpenMode(it) },
                                )
                            }
                            SettingsAnchor("网页滑动手势") {
                                AppSwitchPreference(
                                    title = tr("网页滑动手势"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.HapticIntensity.toImageVector(), IconYellow),
                                    summary = tr("右滑后退、左滑前进（需明显长滑）"),
                                    checked = settings.webSwipeNav,
                                    onCheckedChange = { settings.updateWebSwipeNav(it) },
                                )
                            }
                            SettingsAnchor("书签与历史") {
                                SettingsRow(
                                    title = tr("书签与历史"),
                                    startAction = settingsIcon(AppIcons.Bookmark, IconOrange),
                                    onClick = onOpenBookmarks,
                                )
                            }
                            SettingsAnchor("下载") {
                                SettingsRow(
                                    title = tr("下载"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Download.toImageVector(), IconGray),
                                    onClick = onOpenDownloads,
                                )
                            }
                            SettingsAnchor("书架") {
                                SettingsRow(
                                    title = tr("书架"),
                                    startAction = settingsIcon(AppIcons.Bookshelf, IconBrown),
                                    onClick = onOpenBookshelf,
                                )
                            }
                            SettingsAnchor("搜索引擎") {
                                SettingsRow(
                                    title = tr("搜索引擎"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Search.toImageVector(), IconViolet),
                                    summary = settings.allSearchEngines.getOrNull(settings.searchIndex)?.name ?: tr("自定义"),
                                    onClick = { showSearch = true },
                                )
                            }
                            SettingsAnchor("搜索建议") {
                                SettingsRow(
                                    title = tr("搜索建议"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.XiaomiOneFingerLink.toImageVector(), IconGreen),
                                    summary = SearchUiSettings.summary(),
                                    onClick = { showSearchSuggestion = true },
                                )
                            }
                            SettingsAnchor("UA 标识管理") {
                                SettingsRow(
                                    title = tr("UA 标识管理"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.ZoomRing.toImageVector(), IconRed),
                                    summary = uaSummary(settings.userAgent),
                                    onClick = { showUa = true },
                                )
                            }
                        }
                    }
                    if (tab == SETTINGS_TAB_ADVANCED) {
                        SmallTitle(text = tr("隐私与安全"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            SettingsAnchor("密码") {
                                SettingsRow(
                                    title = tr("密码"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Key.toImageVector(), IconYellow),
                                    summary = passwordSummary(passwordCount),
                                    onClick = onOpenPasswords,
                                )
                            }
                            SettingsAnchor("Cookie 管理") {
                                SettingsRow(
                                    title = tr("Cookie 管理"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.IdCard.toImageVector(), IconRed),
                                    summary = COOKIE_MODE_NAMES[settings.cookieMode.coerceIn(0, 3)] +
                                        (if (settings.cookieClearOnLaunch > 0) tr(" · 启动时清理") else ""),
                                    onClick = onOpenCookies,
                                )
                            }
                            SettingsAnchor("网站权限管理") {
                                SettingsRow(
                                    title = tr("网站权限管理"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.PrivacyProtectionWatermark.toImageVector(), IconGreen),
                                    onClick = { showPermSheet = true },
                                )
                            }
                            // 隐私增强保护：WebView 专属（Gecko 对应的是并列的「Gecko 高级保护」）
                            EngineRow(visible = !settings.geckoMode) {
                                SettingsAnchor("隐私增强保护") {
                                    SettingsRow(
                                        title = tr("隐私增强保护"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.PrivacySecurity.toImageVector(), IconPurple),
                                        summary = privacyEnhanceSummary(settings),
                                        onClick = onOpenPrivacyEnhance,
                                    )
                                }
                            }
                            EngineRow(visible = settings.geckoMode) {
                                SettingsAnchor("Gecko 高级保护") {
                                    SettingsRow(
                                        title = tr("Gecko 高级保护"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.PrivacySecurity.toImageVector(), IconPurple),
                                        summary = GeckoProtection.activeCount().let {
                                            if (it == 0) tr("反追踪 · 指纹保护 · 安全 DNS")
                                            else tr("已开启 {0} 项保护", it)
                                        },
                                        onClick = onOpenGeckoProtection,
                                    )
                                }
                            }
                        }

                        SmallTitle(text = tr("高级"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            // 已是系统默认浏览器时整行隐藏（从系统弹窗 / 设置页回来或回到前台时 isDefaultBrowser 会刷新，自动出现 / 消失）
                            EngineRow(visible = !isDefaultBrowser) {
                                SettingsAnchor("设为默认浏览器") {
                                    SettingsRow(
                                        title = tr("设为默认浏览器"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Compass.toImageVector(), IconBlue),
                                        summary = tr("让其他应用的链接用 Mafari 打开"),
                                        onClick = {
                                            val ok = runCatching {
                                                defaultRequestAt = android.os.SystemClock.elapsedRealtime()
                                                defaultBrowserLauncher.launch(DefaultBrowser.requestIntent(context))
                                            }.isSuccess
                                            if (!ok) Toast.makeText(context, tr("无法打开系统设置，请在 系统设置 → 应用 → 默认应用 里选择 Mafari"), Toast.LENGTH_LONG).show()
                                        },
                                    )
                                }
                            }
                            // 内核切换只在带 Gecko 的版本里出现；无内核版只有系统 WebView
                            if (EngineSupport.GECKO_BUNDLED) {
                                SettingsAnchor("浏览器内核") {
                                    AppDropdownPreference(
                                        backdrop = if (glass) backdrop else null,
                                        title = tr("浏览器内核"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Processor.toImageVector(), IconGray),
                                        summary = if (settings.browserEngine == ENGINE_GECKO) {
                                            tr("Gecko · 新建标签页生效")
                                        } else {
                                            tr("系统 WebView · 新建标签页生效")
                                        },
                                        items = listOf(tr("WebView（系统）"), "GeckoView（Nightly）"),
                                        selectedIndex = settings.browserEngine.coerceIn(0, 1),
                                        onSelectedIndexChange = { index ->
                                            if (index == ENGINE_GECKO && !EngineSupport.geckoAvailable()) {
                                                Toast.makeText(context, tr("当前设备不是 arm64-v8a，无法使用 Gecko 内核"), Toast.LENGTH_SHORT).show()
                                            } else if (index != settings.browserEngine) {
                                                settings.updateBrowserEngine(index)
                                                // 切 Gecko：记住当前状态并关闭去广告 / 隐私增强保护（脚本两种内核通用，保持不变）；切回 WebView：恢复切换前状态
                                                if (index == ENGINE_GECKO) {
                                                    settings.suspendForGecko()
                                                    // 关掉 WebView 拓展的后台页（隐藏 WebView），WebView 侧不再常驻
                                                    com.rosenii.mafari.StartupCoordinator.onEngineSwitchedToGecko(context)
                                                    GeckoDebug.useTextureForMaterial(context, settings)
                                                } else {
                                                    settings.resumeFromGecko()
                                                    // 补做 Gecko 默认时跳过的 WebView 侧工作（去广告编译、拓展后台页）
                                                    com.rosenii.mafari.StartupCoordinator.onEngineSwitchedToWebView(context)
                                                }
                                                Toast.makeText(
                                                    context,
                                                    tr("新建的标签页将使用 {0} 内核", if (index == ENGINE_GECKO) "Gecko" else "WebView"),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        },
                                    )
                                }
                            }
                            // 网页增强是 WebView 的总开关（脚本 + 去广告 + 拓展）；Gecko 下脚本只受脚本菜单里的开关控制
                            EngineRow(visible = !settings.geckoMode) {
                                SettingsAnchor("网页增强") {
                                    AppSwitchPreference(
                                        title = tr("网页增强"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Repair2.toImageVector(), IconGray),
                                        summary = tr("一键启停脚本、去广告、拓展、嗅探"),
                                        checked = settings.pageEnhancements,
                                        onCheckedChange = {
                                            settings.updatePageEnhancements(it)
                                            onPageEnhancementsChange(it)
                                            AdBlock.updateEnabled(it)
                                        },
                                    )
                                }
                            }
                            // 拓展两种内核都有入口（Gecko：Firefox 扩展；WebView：自研运行时，实验性）；网页增强 / 去广告依赖 WebView 专有 API；脚本管理两种内核通用
                            SettingsAnchor("拓展") {
                                SettingsRow(
                                    title = tr("拓展"),
                                    startAction = settingsIcon(AppIcons.Puzzle, IconGreen),
                                    summary = if (settings.geckoMode) tr("管理 Firefox 扩展") else if (!settings.pageEnhancements) tr("网页增强已关闭 · 拓展未运行") else tr("管理 WebView 拓展（实验性）"),
                                    onClick = onOpenExtensions,
                                )
                            }
                            EngineRow(visible = !settings.geckoMode) {
                                SettingsAnchor("去广告") {
                                    SettingsRow(
                                        title = tr("去广告"),
                                        startAction = settingsIcon(AppIcons.AdShield, IconRed),
                                        summary = when {
                                            AdBlock.enabled -> tr("已开启 · {0} 个订阅", AdBlock.subs.count { it.enabled })
                                            uboInstalled -> tr("已由 uBlock Origin 接管")
                                            else -> tr("已关闭")
                                        },
                                        onClick = onOpenAdBlock,
                                    )
                                }
                            }
                            SettingsAnchor("脚本管理") {
                                SettingsRow(
                                    title = tr("脚本管理"),
                                    startAction = settingsIcon(AppIcons.Script, IconBlue),
                                    summary = tr("用户脚本 / 油猴脚本"),
                                    onClick = onOpenScripts,
                                )
                            }
                            SettingsAnchor("媒体嗅探与播放") {
                                SettingsRow(
                                    title = tr("媒体嗅探与播放"),
                                    startAction = settingsIcon(AppIcons.Tv, IconPurple),
                                    summary = when {
                                        !settings.mediaMaster -> tr("已关闭")
                                        !settings.geckoMode && !settings.pageEnhancements -> tr("网页增强已关闭 · 未运行")
                                        else -> tr("嗅探 · 悬浮播放 · 画中画 · HLS 转 MP4")
                                    },
                                    onClick = onOpenMediaSniff,
                                )
                            }
                            EngineRow(visible = settings.geckoMode) {
                                SettingsAnchor("实验性与调试") {
                                    SettingsRow(
                                        title = tr("实验性与调试"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Install.toImageVector(), IconGray),
                                        summary = tr("渲染信息 · 沉浸模式 · 系统字体"),
                                        onClick = onOpenGeckoDebug,
                                    )
                                }
                            }
                            EngineRow(visible = !settings.geckoMode) {
                                SettingsAnchor("实验性与调试") {
                                    SettingsRow(
                                        title = tr("实验性与调试"),
                                        startAction = settingsIcon(MiuixIcons.Symbol.Install.toImageVector(), IconGray),
                                        summary = tr("内核信息 · 运行日志 · 远程调试"),
                                        onClick = onOpenWebViewDebug,
                                    )
                                }
                            }
                        }
                    }
                    if (tab == SETTINGS_TAB_MORE) {
                        SmallTitle(text = tr("数据"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            if (EngineSupport.SYNC_BUNDLED) {
                                LaunchedEffect(Unit) { FxaSync.warmUp(context) }
                                SettingsAnchor("Firefox帐户同步") {
                                    val fxa = FxaSync.ui
                                    SettingsRow(
                                        title = tr("Firefox帐户同步"),
                                        startAction = settingsIcon(ImageVector.vectorResource(R.drawable.ic_fox), IconOrange),
                                        summary = when (fxa) {
                                            is FxaUi.SignedIn -> tr("已登录") + fxa.email.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                                            is FxaUi.NeedsReauth -> tr("登录已失效，点击重新登录")
                                            else -> tr("登录Mozilla账号，同步您的Firefox数据")
                                        },
                                        onClick = onOpenFxa,
                                    )
                                }
                            }
                            SettingsAnchor("备份与同步") {
                                SettingsRow(
                                    title = tr("备份与同步"),
                                    startAction = settingsIcon(AppIcons.SyncCloud, IconBlue),
                                    summary = tr("加密备份导出 · 从备份恢复"),
                                    onClick = onOpenBackup,
                                )
                            }
                            SettingsAnchor("清理缓存") {
                                SettingsRow(
                                    title = tr("清理缓存"),
                                    startAction = settingsIcon(AppIcons.CleanCache, IconRed),
                                    summary = (if (settings.autoCleanLaunchAppCache) tr("冷启动自动清理 · 可清理 ") else tr("可清理 ")) +
                                        android.text.format.Formatter.formatFileSize(context, reclaimable),
                                    onClick = {
                                        scope.launch {
                                            val freed = CacheCleaner.cleanAll(context)
                                            reclaimable = withContext(Dispatchers.IO) { CacheCleaner.reclaimableBytes(context) }
                                            Toast.makeText(
                                                context,
                                                if (freed > 0) tr("已清理 ") + android.text.format.Formatter.formatFileSize(context, freed) else tr("没有可清理的缓存"),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    },
                                )
                            }
                            SettingsAnchor("自动清理") {
                                SettingsRow(
                                    title = tr("自动清理"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.MarkAllAsRead.toImageVector(), IconYellow),
                                    summary = autoCleanSummary(settings),
                                    onClick = onOpenAutoClean,
                                )
                            }
                            SettingsAnchor("镜像加速") {
                                SettingsRow(
                                    title = tr("镜像加速"),
                                    startAction = settingsIcon(AppIcons.Globe, IconOrange),
                                    summary = if (settings.githubMirrors.isEmpty()) tr("未设置 · 仅直连 GitHub")
                                    else tr("已添加 {0} 条 · 直连不通时回退", settings.githubMirrors.size),
                                    onClick = { showMirror = true },
                                )
                            }
                        }

                        SmallTitle(text = tr("关于"))
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            SettingsAnchor("使用指南") {
                                SettingsRow(
                                    title = tr("使用指南"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.MemoryFunction.toImageVector(), IconViolet),
                                    summary = tr("重新查看新用户引导"),
                                    onClick = onOpenGuide,
                                )
                            }
                            SettingsAnchor("捐赠") {
                                SettingsRow(
                                    title = tr("捐赠"),
                                    startAction = settingsIcon(IconBrown) { CoffeeCupIcon(Modifier.size(20.dp), Color.White) },
                                    summary = DONATE_SUMMARY,
                                    onClick = { showDonate = true },
                                )
                            }
                            SettingsAnchor("关于 Mafari") {
                                SettingsRow(
                                    title = tr("关于 Mafari"),
                                    startAction = settingsIcon(MiuixIcons.Symbol.Info.toImageVector(), IconGray),
                                    summary = tr("版本 ") + BuildConfig.VERSION_NAME,
                                    onClick = onOpenAbout,
                                )
                            }
                        }
                    }
                }
            }

            DonateSheet(show = showDonate, backdrop = if (glass) backdrop else null, onDismiss = { showDonate = false })

            // UA 选择放在设置页自己的 Scaffold 里：浏览主界面的覆盖层会被二级页面盖住
            UaDialog(
                show = showUa,
                initial = settings.userAgent,
                // 采样设置页自己的采样层（不采 browserBackdrop，主页可能含壁纸）；关闭模糊时回退不透明色
                backdrop = if (glass) backdrop else null,
                onDismiss = { showUa = false },
                onConfirm = {
                    settings.updateUserAgent(it)
                    onApplyUserAgent(it)
                    showUa = false
                },
            )

            SearchSheet(
                show = showSearch,
                current = settings.searchIndex,
                engines = settings.allSearchEngines,
                backdrop = if (glass) backdrop else null,
                onDismiss = { showSearch = false },
                onPick = {
                    settings.updateSearch(it)
                    showSearch = false
                },
                onDelete = { settings.removeCustomEngine(it) },
                onAddCustom = {
                    showSearch = false
                    showAddEngine = true
                },
            )

            SearchSuggestionSettingsSheet(
                show = showSearchSuggestion,
                backdrop = if (glass) backdrop else null,
                onDismiss = { showSearchSuggestion = false },
            )

            AddEngineDialog(
                show = showAddEngine,
                backdrop = if (glass) backdrop else null,
                onDismiss = { showAddEngine = false },
                onSave = { name, address ->
                    if (settings.addCustomEngine(name, address)) {
                        showAddEngine = false
                        true
                    } else {
                        false
                    }
                },
            )

            MirrorDialog(
                show = showMirror,
                current = settings.githubMirrors,
                backdrop = if (glass) backdrop else null,
                onDismiss = { showMirror = false },
                onSave = {
                    settings.updateGithubMirrors(it)
                    showMirror = false
                },
            )

            AppIconSheet(
                show = showAppIcon,
                backdrop = if (glass) backdrop else null,
                selected = settings.appIcon,
                followTheme = settings.appIconFollowTheme,
                onDismiss = { showAppIcon = false },
                onSelect = {
                    if (it != settings.appIcon) {
                        settings.updateAppIcon(it)
                        AppIconManager.pendingUserChange = true
                        Toast.makeText(context, tr("返回桌面后图标将更新"), Toast.LENGTH_SHORT).show()
                    }
                },
                onFollowChange = {
                    settings.updateAppIconFollowTheme(it)
                    AppIconManager.pendingUserChange = true
                    Toast.makeText(context, tr("返回桌面后图标将更新"), Toast.LENGTH_SHORT).show()
                },
            )

            AppBottomSheet(
                show = showWallpaper,
                title = tr("壁纸"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showWallpaper = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    WallpaperDialogRow(
                        title = tr("选择壁纸"),
                        onClick = {
                            showWallpaper = false
                            picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    WallpaperDialogRow(
                        title = tr("清除壁纸"),
                        titleColor = MiuixTheme.colorScheme.error,
                        onClick = {
                            showWallpaper = false
                            settings.updateWallpaper("")
                        },
                    )
                    WallpaperDialogRow(
                        title = tr("壁纸效果"),
                        summary = tr("模糊度 {0} · 亮度 {1}", settings.wallpaperBlurRadius.toInt(), "%.2f".format(settings.wallpaperBrightness)),
                        onClick = {
                            showWallpaper = false
                            showWallpaperEffects = true
                        },
                    )
                    WallpaperDialogRow(
                        title = tr("全局应用"),
                        summary = tr("壁纸同时用作二级页面背景"),
                        onClick = { settings.updateWallpaperGlobal(!settings.wallpaperGlobal) },
                    ) {
                        AppSwitch(
                            checked = settings.wallpaperGlobal,
                            onCheckedChange = { settings.updateWallpaperGlobal(it) },
                        )
                    }
                }
            }

            AppBottomSheet(
                show = showWallpaperEffects,
                title = tr("壁纸效果"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showWallpaperEffects = false },
                scrollContent = true,
            ) {
                val sheetInsets = LocalBottomSheetInsets.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = sheetInsets.top, bottom = sheetInsets.bottom + 20.dp, start = 20.dp, end = 20.dp),
                ) {
                    val preview = rememberWallpaper(settings.wallpaper, settings.wallpaperVersion)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(220.dp)
                            .aspectRatio(9f / 16f)
                            .squircleClip(24.dp)
                            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (preview != null) {
                            Image(
                                bitmap = preview,
                                contentDescription = tr("壁纸预览"),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (settings.wallpaperBlur) {
                                            Modifier.blur(settings.wallpaperBlurRadius.dp)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                            WallpaperBlurCache.brightnessOverlay(settings.wallpaperBrightness)?.let { c ->
                                Box(Modifier.fillMaxSize().background(c))
                            }
                        } else {
                            Text(tr("尚未选择壁纸"), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("模糊壁纸"), fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurface)
                            Text(
                                tr("主页壁纸做高斯模糊，减少干扰"),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        AppSwitch(
                            checked = settings.wallpaperBlur,
                            onCheckedChange = { settings.updateWallpaperBlur(it) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(tr("模糊度"), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                    Slider(
                        value = settings.wallpaperBlurRadius,
                        onValueChange = { settings.updateWallpaperBlurRadius(it) },
                        onValueChangeFinished = { settings.bumpWallpaperVersion() },
                        valueRange = 0f..40f,
                        enabled = settings.wallpaperBlur,
                    )
                    Text("${settings.wallpaperBlurRadius.toInt()} dp", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(12.dp))
                    Text(tr("亮度"), fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                    Slider(
                        value = settings.wallpaperBrightness,
                        onValueChange = { settings.updateWallpaperBrightness(it) },
                        valueRange = 0.5f..1.5f,
                    )
                    Text("%.2f".format(settings.wallpaperBrightness), fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.height(16.dp))
                    AppDialogButton(
                        onClick = {
                            settings.updateWallpaperBlurRadius(28f)
                            settings.updateWallpaperBrightness(1f)
                            settings.bumpWallpaperVersion()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        minHeight = 44.dp,
                    ) {
                        Text(tr("恢复默认"), fontSize = 16.sp, style = MiuixTheme.textStyles.button)
                    }
                }
            }

            GlassParamsSheet(
                show = showGlassParams && settings.blurMode == BLUR_MIUIX,
                settings = settings,
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showGlassParams = false },
            )

            LiquidParamsSheet(
                show = showGlassParams && settings.blurMode == BLUR_LIQUID,
                settings = settings,
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showGlassParams = false },
            )

            AppBottomSheet(
                show = showHomeSheet,
                title = tr("定制主页"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showHomeSheet = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                    AppDropdownPreference(
                        title = tr("LOGO 标识"),
                        items = listOf(tr("显示"), tr("隐藏")),
                        selectedIndex = if (settings.homeShowLogo) 0 else 1,
                        onSelectedIndexChange = { settings.updateHomeShowLogo(it == 0) },
                        backdrop = if (glass) backdrop else null,
                        visuals = popupVisuals,
                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    )
                    AppDropdownPreference(
                        title = tr("快捷菜单"),
                        items = (1..HOME_QUICK_ROWS_MAX).map { tr("显示{0}行", it) } + tr("不显示"),
                        selectedIndex = if (settings.homeQuickRows == 0) HOME_QUICK_ROWS_MAX else settings.homeQuickRows - 1,
                        onSelectedIndexChange = { settings.updateHomeQuickRows(if (it >= HOME_QUICK_ROWS_MAX) 0 else it + 1) },
                        backdrop = if (glass) backdrop else null,
                        visuals = popupVisuals,
                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    )
                    AppDropdownPreference(
                        title = tr("个人收藏"),
                        items = (1..HOME_FAV_ROWS_MAX).map { tr("显示{0}行", it) } + tr("不显示"),
                        selectedIndex = if (settings.homeFavRows == 0) HOME_FAV_ROWS_MAX else settings.homeFavRows - 1,
                        onSelectedIndexChange = { settings.updateHomeFavRows(if (it >= HOME_FAV_ROWS_MAX) 0 else it + 1) },
                        backdrop = if (glass) backdrop else null,
                        visuals = popupVisuals,
                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    )
                    AppDropdownPreference(
                        title = tr("书签分组"),
                        items = (1..HOME_GROUP_ROWS_MAX).map { tr("显示{0}行", it) } + tr("不显示"),
                        selectedIndex = if (settings.homeGroupRows == 0) HOME_GROUP_ROWS_MAX else settings.homeGroupRows - 1,
                        onSelectedIndexChange = { settings.updateHomeGroupRows(if (it >= HOME_GROUP_ROWS_MAX) 0 else it + 1) },
                        backdrop = if (glass) backdrop else null,
                        visuals = popupVisuals,
                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    )
                    listOf(
                        HOME_PRIVACY to tr("隐私报告"),
                        HOME_RECENT to tr("最近浏览"),
                        HOME_DOWNLOADS to tr("下载项"),
                    ).forEach { (kind, label) ->
                        AppDropdownPreference(
                            title = label,
                            items = listOf(tr("显示"), tr("隐藏")),
                            selectedIndex = if (settings.isHomeShown(kind)) 0 else 1,
                            onSelectedIndexChange = { settings.updateHomeShow(kind, it == 0) },
                            backdrop = if (glass) backdrop else null,
                            visuals = popupVisuals,
                            insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                    Text(
                        text = tr("在首页长按「隐私报告」「最近浏览」「下载项」卡片可上下拖动排序（个人收藏作为整体，长按「收藏」标题行拖动；快捷菜单每行 6 个，可放底部菜单里的功能按钮（依赖当前网页的功能除外），长按进入编辑，可拖动排序、点 × 移除、点「+」添加，同样长按「快捷菜单」标题行拖动排序；收藏超出所选行数时，最后一格显示「更多」，点击进入书签页；书签分组每行 5 个，点击分组磁贴会在图标下方弹出窗口查看其中的书签与子分组）；长按后卡片右上角会出现 ×，点击可从首页移除；无痕标签页的首页不显示最近浏览。"),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }

            // 自定义起始页 → 指定页面：输入网址
            var homeUrlText by remember(showHomeUrlDialog) { mutableStateOf(settings.homeCustomUrl) }
            AppGlassDialog(
                show = showHomeUrlDialog,
                title = tr("指定页面"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showHomeUrlDialog = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = tr("启动应用、点击主页按钮、新建标签页时都会打开这个页面（无痕标签页除外）。请输入完整网址，例如 https://www.baidu.com"),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    TextField(
                        value = homeUrlText,
                        onValueChange = { homeUrlText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = tr("网址"),
                        singleLine = true,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppDialogButton(
                            onClick = { showHomeUrlDialog = false },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val text = homeUrlText.trim()
                                if (text.isEmpty() || !looksLikeUrl(text)) {
                                    Toast.makeText(context, tr("请输入有效的网址"), Toast.LENGTH_SHORT).show()
                                } else {
                                    settings.updateHomeCustomUrl(text)
                                    settings.updateHomeMode(HOME_MODE_CUSTOM)
                                    showHomeUrlDialog = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
                        ) {
                            Text(text = tr("保存"), style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }

            AppBottomSheet(
                show = showPermSheet,
                title = tr("网站权限管理"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = { showPermSheet = false },
                scrollContent = true,
            ) {
                val sheetInsets = LocalBottomSheetInsets.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = sheetInsets.top, bottom = sheetInsets.bottom + 28.dp),
                ) {
                    val permOptions = listOf(tr("每次使用时询问"), tr("总是允许"), tr("总是拒绝"))
                    val permBackdrop = if (glass) backdrop else null
                    if (settings.geckoMode) {
                        // Gecko：与 Firefox「网站设置」一致的一组权限
                        PermDropdown(
                            tr("自动播放"), GeckoSitePerms.autoplay,
                            listOf(tr("允许音频和视频"), tr("仅阻止音频"), tr("阻止音频和视频")),
                            { GeckoSitePerms.updateAutoplay(it) }, permBackdrop, popupVisuals,
                        )
                        PermDropdown(tr("摄像头"), settings.cameraPermission, permOptions, settings::updateCameraPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("位置"), settings.locationPermission, permOptions, settings::updateLocationPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("麦克风"), settings.micPermission, permOptions, settings::updateMicPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("通知"), settings.notificationPermission, permOptions, settings::updateNotificationPermission, permBackdrop, popupVisuals)
                        GeckoSitePerms.GLOBAL_ITEMS.forEach { item ->
                            PermDropdown(
                                item.label, GeckoSitePerms.mode(item.key), permOptions,
                                { GeckoSitePerms.setMode(item.key, it) }, permBackdrop, popupVisuals,
                            )
                        }
                        PermDropdown(tr("网页重定向"), settings.redirectPermission, permOptions, settings::updateRedirectPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("打开其他应用"), settings.externalAppPermission, permOptions, settings::updateExternalAppPermission, permBackdrop, popupVisuals)
                        ArrowPreference(
                            title = tr("例外网站"),
                            summary = GeckoSitePerms.hostsFor(GeckoSitePerms.EXCEPTION_ITEMS).let {
                                if (it.isEmpty()) tr("没有例外") else tr("{0} 个网站", it.size)
                            },
                            onClick = {
                                exceptionSite = null
                                showPermSheet = false
                                showPermExceptions = true
                            },
                        )
                    } else {
                        PermDropdown(tr("摄像头"), settings.cameraPermission, permOptions, settings::updateCameraPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("麦克风"), settings.micPermission, permOptions, settings::updateMicPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("定位"), settings.locationPermission, permOptions, settings::updateLocationPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("网站通知"), settings.notificationPermission, permOptions, settings::updateNotificationPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("剪贴板读写"), settings.clipboardPermission, permOptions, settings::updateClipboardPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("网站媒体发声"), settings.mediaAutoplay, permOptions, settings::updateMediaAutoplay, permBackdrop, popupVisuals)
                        PermDropdown(tr("网页重定向"), settings.redirectPermission, permOptions, settings::updateRedirectPermission, permBackdrop, popupVisuals)
                        PermDropdown(tr("打开其他应用"), settings.externalAppPermission, permOptions, settings::updateExternalAppPermission, permBackdrop, popupVisuals)
                        ArrowPreference(
                            title = tr("例外网站"),
                            summary = GeckoSitePerms.hostsFor(GeckoSitePerms.WEBVIEW_ITEMS).let {
                                if (it.isEmpty()) tr("没有例外") else tr("{0} 个网站", it.size)
                            },
                            onClick = {
                                exceptionSite = null
                                showPermSheet = false
                                showPermExceptions = true
                            },
                        )
                    }
                }
            }

            // 例外网站：按站点覆盖上面的全局设置（弹窗里勾选「记住此网站的选择」时产生）
            AppBottomSheet(
                show = showPermExceptions,
                title = exceptionSite ?: tr("例外网站"),
                backdrop = if (glass) backdrop else null,
                onDismissRequest = {
                    if (exceptionSite != null) exceptionSite = null else showPermExceptions = false
                },
                scrollContent = true,
            ) {
                val sheetInsets = LocalBottomSheetInsets.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = sheetInsets.top, bottom = sheetInsets.bottom + 28.dp),
                ) {
                    val site = exceptionSite
                    val permBackdrop = if (glass) backdrop else null
                    // 两个引擎共用一份例外存储，各自只显示 / 修改自己认的项
                    val excItems = if (settings.geckoMode) GeckoSitePerms.EXCEPTION_ITEMS else GeckoSitePerms.WEBVIEW_ITEMS
                    if (site == null) {
                        val hosts = GeckoSitePerms.hostsFor(excItems)
                        if (hosts.isEmpty()) {
                            Text(
                                text = tr("还没有例外网站。网站申请权限时，在弹窗里打开「记住此网站的选择」，它就会出现在这里。"),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            )
                        } else {
                            hosts.forEach { host ->
                                ArrowPreference(
                                    title = host,
                                    summary = GeckoSitePerms.summaryOf(host, excItems),
                                    onClick = { exceptionSite = host },
                                )
                            }
                            ArrowPreference(
                                title = tr("清除全部例外"),
                                onClick = { GeckoSitePerms.clearExceptions(excItems) },
                            )
                        }
                    } else {
                        val current = GeckoSitePerms.exceptions[site].orEmpty()
                        val options = listOf(tr("跟随默认"), tr("总是允许"), tr("总是拒绝"))
                        excItems.forEach { item ->
                            PermDropdown(
                                item.label, current[item.key] ?: 0, options,
                                { GeckoSitePerms.setException(site, item.key, it.takeIf { v -> v > 0 }) },
                                permBackdrop, popupVisuals,
                            )
                        }
                        ArrowPreference(
                            title = tr("删除此网站的全部例外"),
                            onClick = {
                                GeckoSitePerms.removeSite(site, excItems)
                                exceptionSite = null
                            },
                        )
                    }
                }
            }
        }
    }
    SettingsSearchOverlay(
        expanded = searchExpanded,
        index = if (!searchExpanded) emptyList() else buildSettingsIndex(
            gecko = settings.geckoMode,
            geckoBundled = EngineSupport.GECKO_BUNDLED,
            advancedMaterial = advancedMaterialSupported,
            customMaterial = settings.blurMode == BLUR_MIUIX || settings.blurMode == BLUR_LIQUID,
            customHomeUrl = settings.homeMode == HOME_MODE_CUSTOM,
            canBeDefault = !isDefaultBrowser,
            materialParams = if (settings.blurMode == BLUR_LIQUID) {
                LiquidParams.TOGGLES.map { it.name } + LiquidParams.FIELDS.map { it.name }
            } else {
                GlassParams.TOGGLES.map { it.name } + GlassParams.FIELDS.map { it.name }
            },
            actions = SettingsSearchActions(
                wallpaper = { showWallpaper = true },
                wallpaperEffects = { showWallpaperEffects = true },
                appIcon = { showAppIcon = true },
                glassParams = { showGlassParams = true },
                home = { showHomeSheet = true },
                search = { showSearch = true },
                permissions = { showPermSheet = true },
                passwords = onOpenPasswords,
                cookies = onOpenCookies,
                privacyEnhance = onOpenPrivacyEnhance,
                geckoProtection = onOpenGeckoProtection,
                adBlock = onOpenAdBlock,
                mediaSniff = onOpenMediaSniff,
                geckoDebug = onOpenGeckoDebug,
                webViewDebug = onOpenWebViewDebug,
                backup = onOpenBackup,
                autoClean = onOpenAutoClean,
                about = onOpenAbout,
            ),
        ),
        glass = glass,
        onDismiss = { searchExpanded = false },
        onPick = { entry ->
            searchExpanded = false
            tab = entry.tab
            pendingAnchor = entry.anchor
            entry.open?.invoke()
        },
    )
    }
    }
}

/** 壁纸弹窗里的一行：标题统一 16sp、说明统一 12sp，右侧可放开关。 */
@Composable
private fun WallpaperDialogRow(
    title: String,
    onClick: () -> Unit,
    titleColor: Color = MiuixTheme.colorScheme.onSurface,
    summary: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, color = titleColor)
            if (summary != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * 应用图标选择弹层：上面一行是可选图标（选中项带主题色描边和对勾），
 * 下面是「随显示模式切换深浅色」开关。深色配对关系见 [AppIconManager.darkPartner]，这里不展示。
 */
@Composable
private fun AppIconSheet(
    show: Boolean,
    backdrop: Backdrop?,
    selected: Int,
    followTheme: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
    onFollowChange: (Boolean) -> Unit,
) {
    AppBottomSheet(
        show = show,
        title = tr("应用图标"),
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AppIconManager.CHOICES.forEachIndexed { index, option ->
                    val active = index == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .squircleClip(14.dp)
                            .clickable { onSelect(index) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.84f)
                                .widthIn(max = 64.dp)
                                .aspectRatio(1f)
                                .squircleBorder(
                                    width = if (active) 2.dp else 0.dp,
                                    color = if (active) MiuixTheme.colorScheme.primary else Color.Transparent,
                                    cornerRadius = 18.dp,
                                )
                                .padding(3.dp)
                                .squircleClip(15.dp),
                        ) {
                            Image(
                                painter = painterResource(option.preview),
                                contentDescription = option.label,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (active) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                                    contentDescription = tr("已选中"),
                                    tint = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            Text(
                                text = option.label,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (active) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            AppSwitchPreference(
                title = tr("跟随显示模式"),
                summary = tr("自动切换深浅色图标，退出应用时更新"),
                checked = followTheme,
                onCheckedChange = onFollowChange,
            )
        }
    }
}

/** 网站权限弹层里的一行下拉 */
@Composable
private fun PermDropdown(
    label: String,
    current: Int,
    options: List<String>,
    onChange: (Int) -> Unit,
    backdrop: Backdrop?,
    visuals: GlassPopupVisuals,
) {
    AppDropdownPreference(
        title = label,
        items = options,
        selectedIndex = current.coerceIn(0, options.lastIndex),
        onSelectedIndexChange = onChange,
        backdrop = backdrop,
        visuals = visuals,
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    )
}

/** 按内核显示 / 隐藏一行：切换内核时带展开 / 收起动画 */
@Composable
private fun EngineRow(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) { Column { content() } }
}

private fun privacyEnhanceSummary(settings: AppSettings): String {
    val fp = AdBlock.let { listOf(it.fpCanvas, it.fpWebgl, it.fpAudio, it.fpFonts).count { on -> on } }
    val n = (if (settings.sendDnt) 1 else 0) + (if (settings.webrtcDisabled) 1 else 0) + (if (fp > 0) 1 else 0)
    return if (n == 0) tr("禁止跟踪 · 指纹保护 · 禁用 WebRTC") else tr("已开启 {0} / 3 项", n)
}

@Composable
private fun SettingsRow(
    title: String,
    summary: String? = null,
    onClick: () -> Unit,
    startAction: @Composable (() -> Unit)? = null,
) {
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = onClick,
        startAction = startAction,
    )
}

/* ---------------- 一级目录彩色圆角矩形图标（仿 HyperOS 设置页） ---------------- */
private val IconPurple = Color(0xFF8E7CFF)   // 浅紫
private val IconOrange = Color(0xFFFF9500)
private val IconGreen = Color(0xFF34C759)
private val IconBlue = Color(0xFF3482FF)
private val IconYellow = Color(0xFFFFB800)
private val IconGray = Color(0xFF8E8E93)
private val IconBrown = Color(0xFFA67C52)
private val IconViolet = Color(0xFFAF52DE)   // 紫
private val IconRed = Color(0xFFFF453A)

/** 32dp 彩色圆角矩形底 + 白色 20dp 图标；[glyph] 可传自绘内容（如咖啡杯）。 */
private fun settingsIcon(icon: ImageVector, bg: Color): @Composable () -> Unit = {
    SettingsIconBox(bg) {
        Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun settingsIcon(bg: Color, glyph: @Composable () -> Unit): @Composable () -> Unit = {
    SettingsIconBox(bg, glyph)
}

@Composable
private fun SettingsIconBox(bg: Color, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .squircleClip(9.dp)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun webViewVersion(): String? {
    val context = LocalContext.current
    return remember(context) {
        runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName }.getOrNull()
    }
}

private fun passwordSummary(count: Int?): String =
    if (count != null && count > 0) tr("已保存 {0} 个 · 加密存储", count) else tr("CSV 导入 · 加密存储 · 自动填充")

private fun uaSummary(ua: String): String = when {
    ua.isBlank() -> tr("跟随系统")
    ua == DESKTOP_UA -> tr("桌面 Chrome")
    else -> ua.take(28) + if (ua.length > 28) "…" else ""
}

@Composable
private fun SearchSheet(
    show: Boolean,
    current: Int,
    engines: List<com.rosenii.mafari.data.SearchEngine>,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onAddCustom: () -> Unit,
) {
    AppBottomSheet(
        show = show,
        title = tr("搜索引擎"),
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            engines.forEachIndexed { index, engine ->
                val isCustom = index >= SEARCH_ENGINES.size
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(index) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = rememberSearchIcon(engine.iconUrl)
                    if (icon != null) {
                        Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = engine.name,
                        fontSize = 16.sp,
                        color = if (index == current) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (isCustom) {
                        Text(
                            text = tr("删除"),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.error,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onDelete(index) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (index == current) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                            contentDescription = tr("已选中"),
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            // 末尾固定一行「自定义」：点击弹出添加框，保存后固化进上面的引擎列表
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAddCustom() }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "+", fontSize = 18.sp, color = MiuixTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = tr("自定义"),
                    fontSize = 16.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 添加自定义搜索引擎：引擎名 + 引擎地址（用 %s 代表关键词）；[onSave] 返回 false 表示输入不合法，弹窗保持打开 */
@Composable
private fun AddEngineDialog(
    show: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onDismiss: () -> Unit,
    onSave: (name: String, address: String) -> Boolean,
) {
    var name by remember(show) { mutableStateOf("") }
    var address by remember(show) { mutableStateOf("") }
    var error by remember(show) { mutableStateOf(false) }
    AppGlassDialog(
        show = show,
        title = tr("自定义搜索引擎"),
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = name,
                onValueChange = { name = it; error = false },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                label = tr("引擎名"),
                singleLine = true,
            )
            TextField(
                value = address,
                onValueChange = { address = it; error = false },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                label = tr("引擎地址（用 %s 代表关键词）"),
                singleLine = true,
            )
            Text(
                text = if (error) tr("请填写引擎名，地址需包含 %s（例如 https://www.google.com/search?q=%s）") else tr("例如 https://www.google.com/search?q=%s"),
                fontSize = 12.sp,
                color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                ) {
                    Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                }
                AppDialogButton(
                    onClick = { if (!onSave(name, address)) error = true },
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                ) {
                    Text(text = tr("保存"), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/**
 * 镜像加速：用户自填 GitHub 镜像前缀，一行一个（规则：前缀 + 完整 https 地址，如 https://example.com/）。
 * 有不合法的行时不保存，弹窗保持打开并列出问题行；留空保存 = 清空，只直连。
 */
@Composable
private fun MirrorDialog(
    show: Boolean,
    current: List<String>,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    var text by remember(show) { mutableStateOf(current.joinToString("\n")) }
    var bad by remember(show) { mutableStateOf<List<String>>(emptyList()) }
    AppGlassDialog(
        show = show,
        title = tr("镜像加速"),
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = text,
                onValueChange = { text = it; bad = emptyList() },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                label = tr("镜像前缀（一行一个）"),
                singleLine = false,
                minLines = 4,
            )
            Text(
                text = if (bad.isNotEmpty()) {
                    tr("以下内容不合法（需为 https 地址）：") + bad.take(3).joinToString("、") + if (bad.size > 3) "…" else ""
                } else {
                    tr("规则：前缀 + 完整 https 地址，例如 https://example.com/。直连 GitHub 不通时，检查更新、下载安装包、加载 GitHub 脚本图标才会并发尝试这些镜像；留空则只直连。")
                },
                fontSize = 12.sp,
                color = if (bad.isNotEmpty()) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                ) {
                    Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                }
                AppDialogButton(
                    onClick = {
                        val (ok, invalid) = GitHubAccelerate.parsePrefixes(text)
                        if (invalid.isEmpty()) onSave(ok) else bad = invalid
                    },
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                ) {
                    Text(text = tr("保存"), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

private fun homeContentSummary(settings: AppSettings): String {
    val shown = buildList {
        if (settings.homeShowFavorites) add(tr("收藏{0}行", settings.homeFavRows))
        if (settings.homeShowGroups) add(tr("书签分组{0}行", settings.homeGroupRows))
        if (settings.homeShowPrivacy) add(tr("隐私报告"))
        if (settings.homeShowRecent) add(tr("最近浏览"))
        if (settings.homeShowDownloads) add(tr("下载项"))
    }
    // 起始页模式已移到「设置 → 浏览」，这里只概括首页内容
    return if (shown.isEmpty()) (if (settings.homeShowLogo) tr("首页只显示标志") else tr("首页无内容")) else if (shown.size > 3) tr("已显示 {0} 项内容", shown.size) else shown.joinToString(" · ")
}


/** 设置页右上角「捐赠」圆钮里的自绘咖啡杯 */
@Composable
private fun CoffeeCupIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val u = size.minDimension
        val sw = u * 0.075f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        val left = u * 0.16f
        val top = u * 0.34f
        val cupW = u * 0.50f
        val cupH = u * 0.40f
        drawRoundRect(
            color = color,
            topLeft = Offset(left, top),
            size = Size(cupW, cupH),
            cornerRadius = CornerRadius(u * 0.07f),
            style = stroke,
        )
        drawArc(
            color = color,
            startAngle = -75f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(left + cupW * 0.88f, top + u * 0.06f),
            size = Size(u * 0.26f, u * 0.22f),
            style = stroke,
        )
        drawLine(color, Offset(u * 0.10f, u * 0.84f), Offset(u * 0.78f, u * 0.84f), sw, StrokeCap.Round)
        val steam = Path().apply {
            moveTo(u * 0.28f, u * 0.26f)
            cubicTo(u * 0.38f, u * 0.16f, u * 0.22f, u * 0.10f, u * 0.32f, u * 0.02f)
            moveTo(u * 0.50f, u * 0.26f)
            cubicTo(u * 0.60f, u * 0.16f, u * 0.44f, u * 0.10f, u * 0.54f, u * 0.02f)
        }
        drawPath(steam, color, style = stroke)
    }
}
