/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.appContainer
import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.browser.rememberRemoteIcon
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.gecko.findActivity
import com.rosenii.mafari.sync.fxa.FxaBookmarkBridge
import com.rosenii.mafari.sync.fxa.FxaGeckoLogin
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.sync.fxa.FxaUi
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Mozilla 帐户管理页（资料、密码、已连接设备等）。 */
private const val FXA_MANAGE_URL = "https://accounts.firefox.com/settings"

/** 设置 → 数据 → Firefox帐户同步。未登录时直接进入内嵌的 Mozilla 账号登录页（页面内 WebView，回调由 [FxaSync.interceptRedirect] 截获）。 */
@Composable
fun FxaScreen(
    onBack: () -> Unit,
    currentTitle: String = "",
    currentUrl: String = "",
    onOpenUrl: (String) -> Unit = {},
    blurEnabled: Boolean = true,
) {
    val context = LocalContext.current
    val appSettings = remember { context.appContainer.settings }
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val liquid = if (glass) liquidBackdrop else null
    val bd = if (glass) backdrop else null
    val scrollBehavior = MiuixScrollBehavior()
    val topScrolled = rememberTopBarScrolled(scrollBehavior)
    // Firefox 同步只在打开本页时才初始化（幂等）
    remember { FxaSync.init(context.applicationContext) }
    val ui = FxaSync.ui
    var loginUrl by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var webCanBack by remember { mutableStateOf(false) }
    // 登录页用哪个内核：默认内核是 Gecko（且本包带 Gecko、设备支持）就用 Gecko，否则 WebView
    val useGecko = remember { EngineSupport.defaultIsGecko(context) }
    var geckoLogin by remember { mutableStateOf<FxaGeckoLogin?>(null) }
    // 正在取登录地址：此时不画账号列表，避免「列表 → 登录页」闪一下
    var starting by remember { mutableStateOf(false) }

    fun startLogin() {
        scope.launch {
            starting = true
            val url = FxaSync.beginLogin()
            if (url != null) loginUrl = url
            else Toast.makeText(context, FxaSync.lastMessage ?: tr("无法登录"), Toast.LENGTH_SHORT).show()
            starting = false
        }
    }
    // 回调被截获、登录完成：收起登录页
    DisposableEffect(Unit) {
        FxaSync.onRedirectHandled = { loginUrl = null }
        onDispose {
            FxaSync.onRedirectHandled = null
            FxaSync.cancelLogin()
            webView?.destroy()
            geckoLogin?.close()
        }
    }
    // 未登录时点进来就直接是登录页
    LaunchedEffect(Unit) {
        if (FxaSync.ui is FxaUi.SignedOut || FxaSync.ui is FxaUi.NeedsReauth) startLogin()
    }
    LaunchedEffect(FxaSync.ui) { if (FxaSync.ui is FxaUi.SignedIn) { FxaSync.refreshDevices(); FxaSync.refreshSynced(); FxaSync.syncTabs() } }
    // 列表 sheet 是否打开、打开的是哪一类「已同步内容」；搜索词 / 已加载行数放在页面层，切分类时重置
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetCat by remember { mutableStateOf(FxaSync.Category.Bookmarks) }
    val listState = rememberListSheetState()
    // 待确认删除的条目；confirmDelete 单独控制显隐，弹窗收起动画期间内容不消失
    var pendingDelete by remember { mutableStateOf<Triple<FxaSync.Category, FxaSync.SyncedItem, com.rosenii.mafari.sync.fxa.RemoteDevice?>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // 书签分组的展开状态：每次打开 sheet 重置（默认折叠）
    var expanded by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    // 打开密码列表（站点 + 用户名）期间禁止截屏 / 录屏，与「密码」页一致
    val secure = sheetOpen && sheetCat == FxaSync.Category.Passwords
    DisposableEffect(secure) {
        val window = if (secure) context.findActivity()?.window else null
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
    // 帐户管理页与登录页共用内嵌视图；关掉后回到本页，并刷新可能在网页里改过的设备列表
    val managing = loginUrl == FXA_MANAGE_URL
    fun closeManage() {
        loginUrl = null
        FxaSync.refreshDevices()
        FxaSync.refreshSynced()
    }
    val handleBack = { if (managing) closeManage() else onBack() }
    // 后注册的优先：网页能后退时先后退，退到头再关管理页
    BackHandler(enabled = managing) { closeManage() }
    BackHandler(enabled = loginUrl != null && webCanBack) { if (useGecko) geckoLogin?.goBack() else webView?.goBack() }

    CompositionLocalProvider(LocalLiquidBackdrop provides liquid) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                PageGlassTopBar(
                    title = tr("Firefox帐户同步"),
                    backdrop = backdrop,
                    glass = glass,
                    scrollBehavior = scrollBehavior,
                    onBack = handleBack,
                    backButton = { LiquidGlassBackButton(backdrop = liquid, surfaceVisible = topScrolled, onClick = handleBack) },
                )
            },
        ) { innerPadding ->
            val url = loginUrl
            val surface = MiuixTheme.colorScheme.surface
            if (url == null && (starting || ui is FxaUi.Authenticating)) {
                // 取登录地址 / 回调已截获、等待登录完成：只画底色，不闪账号列表
                Box(Modifier.fillMaxSize().background(surface))
                return@Scaffold
            }
            if (url != null && useGecko) {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                        .padding(top = innerPadding.calculateTopPadding()),
                    factory = { ctx ->
                        FxaGeckoLogin(ctx, url, surface.toArgb()) { webCanBack = it }.also { geckoLogin = it }.hostView
                    },
                    onRelease = {
                        geckoLogin?.close()
                        geckoLogin = null
                        webCanBack = false
                    },
                )
                return@Scaffold
            }
            if (url != null) {
                // 玻璃顶栏要取样的 backdrop 图层只挂在后面这块纯色底上，不能挂在 WebView 上：
                // WebView 由系统独立硬件合成，被 layerBackdrop 反复录制进图层会整页闪烁（截图还是空白）
                Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(surface))
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding()),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // 页面加载前 WebView 默认白底，深色模式下会白闪：用主题底色
                            setBackgroundColor(surface.toArgb())
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean =
                                    FxaSync.interceptRedirect(r.url.toString())
                                override fun onPageStarted(v: WebView, u: String?, f: android.graphics.Bitmap?) {
                                    if (FxaSync.interceptRedirect(u)) v.stopLoading()
                                }
                                override fun doUpdateVisitedHistory(v: WebView, u: String?, isReload: Boolean) {
                                    webCanBack = v.canGoBack()
                                }
                            }
                            webView = this
                            loadUrl(url)
                        }
                    },
                    onRelease = {
                        it.destroy()
                        if (webView === it) webView = null
                        webCanBack = false
                    },
                )
                return@Scaffold
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .kyantLayerBackdrop(liquidBackdrop)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .pageBackground(),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
            ) {
                item { SmallTitle(text = tr("帐户")) }
                item {
                    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                        when (ui) {
                            is FxaUi.Loading -> ArrowPreference(title = tr("正在读取帐户状态…"), summary = FxaSync.lastMessage, onClick = {})
                            is FxaUi.SignedOut, is FxaUi.NeedsReauth, is FxaUi.Authenticating -> ArrowPreference(
                                title = if (ui is FxaUi.NeedsReauth) tr("登录已失效，重新登录") else tr("登录 Mozilla 帐户"),
                                summary = if (ui is FxaUi.Authenticating) tr("正在等待登录完成…") else tr("同步您的Firefox数据"),
                                onClick = { startLogin() },
                            )
                            is FxaUi.SignedIn -> {
                                // ① 帐户信息：左侧头像（自定义头像异步加载，没有则用主色头像图标）
                                ArrowPreference(
                                    title = ui.displayName?.takeIf { it.isNotBlank() } ?: ui.email.ifBlank { tr("已登录") },
                                    summary = ui.email.takeIf { it.isNotBlank() && ui.displayName != null },
                                    startAction = { FxaAvatar(ui.avatarUrl) },
                                    onClick = { loginUrl = FXA_MANAGE_URL },
                                )
                                // ② 立即同步（蓝底）/ 退出登录（红字，底色随高级材质）左右并排
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AppDialogButton(
                                        onClick = { FxaSync.syncNow() },
                                        enabled = !FxaSync.syncing,
                                        modifier = Modifier.weight(1f),
                                        role = GlassDialogButtonRole.Primary,
                                        inPage = true,
                                    ) {
                                        Text(
                                            text = if (FxaSync.syncing) tr("同步中…") else tr("立即同步"),
                                            style = MiuixTheme.textStyles.button,
                                            maxLines = 1,
                                        )
                                    }
                                    AppDialogButton(
                                        onClick = { FxaSync.logout() },
                                        modifier = Modifier.weight(1f),
                                        inPage = true,
                                    ) {
                                        Text(
                                            text = tr("退出登录"),
                                            style = MiuixTheme.textStyles.button,
                                            color = MiuixTheme.colorScheme.error,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                // ③ 自动同步
                                AppDropdownPreference(
                                    backdrop = bd,
                                    title = tr("自动同步"),
                                    items = FxaSync.AUTO_LABELS,
                                    selectedIndex = FxaSync.autoMode.coerceIn(0, FxaSync.AUTO_LABELS.lastIndex),
                                    onSelectedIndexChange = { FxaSync.updateAutoMode(it) },
                                )
                            }
                        }
                    }
                }
                // ④ 帐户栏 summary：同步状态 + 上次成功同步时间
                if (ui is FxaUi.SignedIn) {
                    item {
                        val status = when {
                            FxaSync.syncing -> tr("同步中…")
                            FxaSync.lastMessage != null -> FxaSync.lastMessage!!
                            FxaSync.lastSuccess > 0 -> tr("已同步")
                            else -> tr("尚未同步")
                        }
                        val last = if (FxaSync.lastSuccess > 0) {
                            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(FxaSync.lastSuccess))
                        } else tr("暂无")
                        FxaHintText(tr("同步状态：{0}\n上次成功同步：{1}", status, last))
                    }
                }
                // ⑤ 已同步的内容
                if (ui is FxaUi.SignedIn) {
                    item { SmallTitle(text = tr("已同步的内容")) }
                    item {
                        // 两列宫格卡片；行高取两张卡片中较高者，保证左右对齐
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FxaSync.Category.entries.chunked(2).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    row.forEach { cat ->
                                        FxaSyncedCard(
                                            category = cat,
                                            count = FxaSync.synced[cat]?.count,
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = { listState.reset(); expanded = emptyMap(); sheetCat = cat; sheetOpen = true },
                                        )
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                // ⑥ 同步高级选项
                if (ui is FxaUi.SignedIn) {
                    item { SmallTitle(text = tr("同步高级选项")) }
                    item {
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                            AppSwitchPreference(
                                title = tr("标签列表显示其他设备的标签页"),
                                summary = tr("在标签列表顶部显示「来自其他设备的标签页」框；长按该框选「不再显示」后可在这里重新打开。"),
                                checked = !appSettings.syncedTabsBannerHidden,
                                onCheckedChange = { appSettings.updateSyncedTabsBannerHidden(!it) },
                            )
                            AppSwitchPreference(
                                title = tr("绝对双向同步"),
                                summary = tr("开启后本机与云端的书签、历史记录、密码保持一致：新增自动上传，删除双向传递。误删会影响另一端，请备份后开启。"),
                                checked = FxaSync.absoluteSync,
                                onCheckedChange = { FxaSync.updateAbsoluteSync(it) },
                            )
                        }
                    }
                }
                if (ui is FxaUi.SignedIn) {
                    if (FxaSync.receivedTabs.isNotEmpty()) {
                        item { SmallTitle(text = tr("收到的标签页")) }
                        item {
                            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                                FxaSync.receivedTabs.forEach { t ->
                                    ArrowPreference(
                                        title = t.title.ifBlank { t.url },
                                        summary = tr("来自 {0}", t.from),
                                        startAction = { DeviceKindIcon(t.kind, 17.sp) },
                                        onClick = { FxaSync.dismissReceived(t); onOpenUrl(t.url) },
                                    )
                                }
                            }
                        }
                    }
                    if (FxaSync.devices.isNotEmpty() && currentUrl.startsWith("http")) {
                        item { SmallTitle(text = tr("发送当前页到…")) }
                        item {
                            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                                FxaSync.devices.forEach { d ->
                                    ArrowPreference(
                                        title = d.name,
                                        startAction = { DeviceKindIcon(d.kind, 17.sp) },
                                        summary = currentTitle.ifBlank { currentUrl },
                                        onClick = {
                                            FxaSync.sendTab(d, currentTitle, currentUrl)
                                            Toast.makeText(context, tr("正在发送…"), Toast.LENGTH_SHORT).show()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    var copied by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    top.yukonga.miuix.kmp.basic.Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        ArrowPreference(
                            title = tr("复制诊断日志"),
                            summary = if (copied) tr("已复制") else tr("掉登录时复制后反馈；已隐藏邮箱和令牌"),
                            onClick = {
                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("fxa", com.rosenii.mafari.sync.fxa.FxaDiag.read()))
                                copied = true
                            },
                        )
                    }
                }
                item {
                    FxaHintText(
                        if (FxaSync.absoluteSync) {
                            tr("使用 Firefox 官方 Sync 协议同步书签、历史记录、标签页和密码，账号数据端到端加密。\n\n【绝对双向同步 · 已开启】书签、历史记录、密码与云端保持一致。\n· 本机新增自动上传。\n· 任一端删除，另一端下次同步时跟着删除。\n· 开启后第一轮只对齐内容，不删除。\n· 一次删除过多时，本机会暂不跟随，以防误删。\n· 书签的重命名、移动不同步。\n· Firefox 的书签显示在「{0}」分组，本地书签推送到「移动设备书签」。\n· 密码仍只存放在本机加密库，这里只列站点和用户名；备注不会同步。\n· 在「已同步的内容」里手动删除的条目，本机和云端一起删除。\n· 退出登录不影响本机密码。", FxaBookmarkBridge.PULL_ROOT)
                        } else {
                            tr("使用 Firefox 官方 Sync 协议同步书签、历史记录、标签页和密码，账号数据端到端加密。\n\n【非绝对双向同步】书签、历史记录、密码只增不删。\n· 新增内容互相同步，密码修改以时间较新者为准。\n· 任一端删除，不会删除另一端。\n· 书签的重命名、移动不同步。\n· Firefox 的书签显示在「{0}」分组，本地书签推送到「移动设备书签」。\n· 密码仍只存放在本机加密库，这里只列站点和用户名；备注不会同步。\n· 在「已同步的内容」里手动删除的条目，本机和云端一起删除。\n· 退出登录不影响本机密码。", FxaBookmarkBridge.PULL_ROOT)
                        },
                    )
                }
            }

            // 已同步内容列表：打开才读取；搜索防抖 + 后台过滤；每页 50 条，点底部「更多」继续
            val cat = sheetCat
            // 本次打开期间缓存已读出的条目（搜索 / 加载更多不重复读）；sheet 关闭后随 remember 的 key 变化丢弃
            val stamp = when (cat) {
                FxaSync.Category.Bookmarks -> FxaSync.bookmarksStamp
                FxaSync.Category.History -> FxaSync.historyStamp
                else -> 0
            }
            val deleteStamp = FxaSync.deleteStamp
            val cache = remember(sheetOpen, sheetCat, stamp, deleteStamp) { arrayOfNulls<List<FxaSync.SyncedItem>>(1) }
            // 「其他设备的标签页」按设备分栏：最近用过标签的设备排在前面
            val tabsSheet = cat == FxaSync.Category.Tabs
            val remoteDevices = FxaSync.remoteDevices
            val devices = remember(remoteDevices) {
                remoteDevices.filter { it.tabs.isNotEmpty() }
                    .sortedByDescending { d -> d.tabs.maxOf { it.lastUsed } }
            }
            LaunchedEffect(sheetOpen, tabsSheet) { if (sheetOpen && tabsSheet) FxaSync.reloadRemoteTabs() }
            // 打开书签 / 历史列表时同样即时拉一次
            LaunchedEffect(sheetOpen, cat) {
                if (sheetOpen && (cat == FxaSync.Category.Bookmarks || cat == FxaSync.Category.History)) FxaSync.reloadRemoteTabs()
            }
            val historySheet = cat == FxaSync.Category.History
            SearchableListSheet<FxaSync.SyncedItem>(
                show = sheetOpen,
                title = cat.label,
                state = listState,
                backdrop = bd,
                onDismiss = { sheetOpen = false },
                searchHint = tr("搜索{0}", cat.label),
                emptyText = tr("暂无"),
                reloadKey = when {
                    tabsSheet -> devices to listState.tabKey
                    cat == FxaSync.Category.Bookmarks -> Triple(cat, expanded, stamp to deleteStamp)
                    historySheet -> Triple(cat, stamp to deleteStamp, listState.tabKey)
                    else -> Triple(cat, stamp, deleteStamp)
                },
                // 书签展开 / 收起时靠稳定 key 保持滚动位置
                key = if (cat == FxaSync.Category.Bookmarks) {
                    { it.key ?: "x-${System.identityHashCode(it)}" }
                } else null,
                tabIcons = if (tabsSheet) devices.associate { it.id to it.kind } else emptyMap(),
                collapsibleSearch = tabsSheet || cat == FxaSync.Category.History,
                tabs = if (tabsSheet) {
                    devices.mapIndexed { i, d -> d.id to d.name.ifBlank { tr("设备 {0}", i + 1) } }
                } else if (historySheet) {
                    HistoryPeriod.entries.map { it.name to it.label }
                } else emptyList(),
                load = { q, limit ->
                    if (cat == FxaSync.Category.Bookmarks) {
                        val rows = fxaBookmarkRows(context, q, expanded)
                        ListPage(rows, rows.size) // LazyColumn 本身按需绘制，树不分页
                    } else if (cat == FxaSync.Category.Passwords) {
                        FxaSync.passwordsPage(q, limit)
                    } else {
                        val all = if (tabsSheet) {
                            val device = devices.firstOrNull { it.id == listState.tabKey } ?: devices.firstOrNull()
                            device?.tabs.orEmpty()
                                .sortedByDescending { it.lastUsed }
                                .map { FxaSync.SyncedItem(it.title.ifBlank { it.url }, it.url, it.url, iconUrl = it.url) }
                        } else {
                            val loaded = cache[0] ?: FxaSync.loadItems(cat).also { cache[0] = it }
                            if (historySheet) {
                                val period = HistoryPeriod.entries.firstOrNull { it.name == listState.tabKey } ?: HistoryPeriod.Today
                                val now = System.currentTimeMillis()
                                loaded.filter { HistoryPeriod.of(it.time, now) == period }
                            } else loaded
                        }
                        filterPage(all, q, limit) { e, query ->
                            e.title.lowercase().contains(query) || (e.summary?.lowercase()?.contains(query) == true)
                        }
                    }
                },
            ) { entry ->
                FxaSyncedRow(
                    entry = entry,
                    onToggle = { folder -> expanded = expanded + (folder.path to !folder.open) },
                    onOpen = {
                        sheetOpen = false
                        onOpenUrl(it)
                    },
                    onDelete = {
                        val device = if (tabsSheet) {
                            devices.firstOrNull { it.id == listState.tabKey } ?: devices.firstOrNull()
                        } else null
                        pendingDelete = Triple(cat, entry, device)
                        confirmDelete = true
                    },
                )
            }
            AppGlassDialog(
                show = confirmDelete,
                title = if (pendingDelete?.first == FxaSync.Category.Tabs) tr("关闭标签页") else tr("删除"),
                backdrop = bd,
                onDismissRequest = { confirmDelete = false },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    pendingDelete?.let { (c, item, device) ->
                        Text(
                            text = if (c == FxaSync.Category.Tabs) {
                                tr("将让「{0}」关闭标签页「{1}」，对方联网同步后生效。", device?.name.orEmpty(), item.title)
                            } else {
                                tr("将从本机和 Firefox 云端删除「{0}」，其他设备同步后也会删除，此操作无法撤销。", item.title)
                            },
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LiquidGlassPillButton(
                            text = tr("取消"),
                            onClick = { confirmDelete = false },
                            backdrop = liquid,
                            modifier = Modifier.weight(1f),
                        )
                        LiquidGlassPillButton(
                            text = if (pendingDelete?.first == FxaSync.Category.Tabs) tr("关闭") else tr("删除"),
                            onClick = {
                                // 动画期间再点一次不重复执行
                                if (confirmDelete) pendingDelete?.let { (c, item, device) ->
                                    val app = context.applicationContext
                                    FxaSync.deleteSynced(c, item, device) { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
                                }
                                confirmDelete = false
                            },
                            backdrop = liquid,
                            modifier = Modifier.weight(1f),
                            role = LiquidRole.Destructive,
                        )
                    }
                }
            }
        }
    }
}

/** 历史记录弹窗的时间分栏，按本地时区的自然日划分，互不重叠。 */
private enum class HistoryPeriod(val label: String) {
    Today(tr("今天")), Yesterday(tr("昨天")), Week(tr("近 7 天")), Older(tr("更早"));

    companion object {
        fun of(time: Long, now: Long): HistoryPeriod {
            val day = java.util.Calendar.getInstance().apply {
                timeInMillis = now
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            if (time >= day.timeInMillis) return Today
            day.add(java.util.Calendar.DAY_OF_MONTH, -1)
            if (time >= day.timeInMillis) return Yesterday
            day.add(java.util.Calendar.DAY_OF_MONTH, -5) // 含今天共 7 天
            return if (time >= day.timeInMillis) Week else Older
        }
    }
}

/** 「已同步的内容」宫格卡片：图标、分类名、条数。[count] 为 null 表示仍在读取；没有内容时置灰且不可点。 */
@Composable
private fun FxaSyncedCard(
    category: FxaSync.Category,
    count: Int?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val canOpen = count != null && count > 0
    val (icon, tint) = when (category) {
        FxaSync.Category.Bookmarks -> AppIcons.Bookmark to Color(0xFFFF6B00)
        FxaSync.Category.History -> AppIcons.History to Color(0xFF1FCC3A)
        FxaSync.Category.Tabs -> AppIcons.Tabs to Color(0xFF3482FF)
        FxaSync.Category.Passwords -> AppIcons.Lock to Color(0xFF8C9DB0)
    }
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(16.dp),
        showIndication = canOpen,
        onClick = if (canOpen) onClick else null,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (canOpen) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = category.label,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = if (canOpen) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = when {
                count == null -> tr("读取中…")
                count == 0 -> tr("暂无")
                else -> tr("共 {0} 项", count)
            },
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** 帐户行左侧的头像：设置过自定义头像（https）则圆形显示，加载完成前 / 默认头像时用主色头像图标。 */
@Composable
private fun FxaAvatar(avatarUrl: String?) {
    val url = avatarUrl?.takeIf { it.startsWith("https://") }.orEmpty()
    val bitmap = rememberRemoteIcon(url)
    Box(Modifier.padding(end = 12.dp).size(40.dp), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = tr("Firefox 帐户头像"),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(CircleShape),
            )
        } else {
            Icon(
                imageVector = AppIcons.Account,
                contentDescription = tr("Firefox 帐户头像"),
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

/** 页面底部说明文字：与拓展页等其它页面的说明文字同一规格（13sp、次级文字色、左右 24dp）。 */
@Composable
private fun FxaHintText(text: String) {
    top.yukonga.miuix.kmp.basic.Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
    )
}
