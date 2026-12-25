/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.browser.MenuSyncState
import com.rosenii.mafari.adblock.AdBlock
import com.rosenii.mafari.browser.AppRoute
import com.rosenii.mafari.browser.BrowserState
import com.rosenii.mafari.browser.BrowserTab
import com.rosenii.mafari.download.DownloadState
import com.rosenii.mafari.download.Downloader
import com.rosenii.mafari.browser.EngineKind
import com.rosenii.mafari.browser.MenuAction
import com.rosenii.mafari.browser.MenuOrderStore
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.data.Favorite
import com.rosenii.mafari.engine.gecko.GeckoExtensionStore
import com.rosenii.mafari.appContainer
import com.rosenii.mafari.util.hostOf
import android.content.Intent
import android.net.Uri

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.Image
import androidx.compose.ui.text.AnnotatedString

import kotlin.math.max
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/** 底部弹层：标签页 / 更多菜单 / 链接 / 图片 / 页面元素（保持组合直到离场动画结束）。 */
@Composable
internal fun BrowserUiState.BrowserSheetHost(
    settings: AppSettings,
    context: android.content.Context,
    state: BrowserState,
    menuOrder: MenuOrderStore,
    liquidBackdrop: com.kyant.backdrop.Backdrop,
    glassAvailable: Boolean,
    glassBackdrop: LayerBackdrop,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    tab: BrowserTab,
    tabsListState: androidx.compose.foundation.lazy.LazyListState,
    pushPage: (AppRoute) -> Unit,
    runMenuAction: (MenuAction) -> Unit,
    speechActive: Boolean = false,
) {
        val activeSheet = sheet
        if (activeSheet != Sheet.None) {
            lastActiveSheet = activeSheet
        }
        LaunchedEffect(activeSheet) {
            if (activeSheet != Sheet.None) sheetHostActive = true
        }
        // 系统分享面板点了「发送到设备」：和长按链接等弹窗走同一个弹层
        val incomingSendTab = PendingSendTab.incoming
        LaunchedEffect(incomingSendTab) {
            if (incomingSendTab != null) {
                PendingSendTab.take()
                sheet = Sheet.SendTab
            }
        }
        // 每次打开标签列表弹窗都立即刷新「其他设备的标签页」
        LaunchedEffect(activeSheet == Sheet.Tabs) {
            if (activeSheet == Sheet.Tabs) syncedTabsRefreshNow()
        }
BrowserChunk {
            AppBottomSheet(
                show = activeSheet != Sheet.None,
                title = when (lastActiveSheet) {
                    Sheet.Link -> hostOf(linkUrl)
                    // 带链接的图片（搜索结果的缩略图 / 图标等）按链接显示标题
                    Sheet.Image -> if (imageLinkUrl.isEmpty()) {
                        tr("图片")
                    } else {
                        imageLinkText.let { if (it.length > 24) it.take(24) + "…" else it }.ifEmpty { hostOf(imageLinkUrl) }
                    }
                    Sheet.Element -> tr("页面元素")
                    Sheet.SendTab -> tr("发送到设备")
                    Sheet.Menu -> null // 更多菜单不显示标题
                    Sheet.Tabs -> null // 标签页自定义头部（渐进模糊 + 添加/删除）
                    else -> null
                },
                // 头部同一行：新建 | 标签页/无痕浏览页 切换 | 删除（整行放在 startAction，自己铺满宽度）
                startAction = if (lastActiveSheet == Sheet.Tabs) {
                    {
                        TabsSheetHeader(
                            state = state,
                            tabsPage = tabsPage,
                            onTabsPageChange = { tabsPage = it },
                            liquid = if (glassAvailable && settings.blurEnabled) liquidBackdrop else null,
                            softBackdrop = if (glassAvailable && settings.blurEnabled) glassBackdrop else null,
                            onClose = { sheet = Sheet.None },
                            onClearAll = { showClearTabsConfirm = true },
                        )
                    }
                } else {
                    null
                },
                endAction = null,
                // 标签列表：sheet 两侧不留白，卡片自己靠边（头部、列表行的留白在 BrowserTabsSheet 里自己加）
                contentHorizontalPadding = if (lastActiveSheet == Sheet.Tabs) 0.dp else top.yukonga.miuix.kmp.layout.BottomSheetDefaults.insideMargin.width,
                // 标签列表 / 更多菜单自带滚动容器，自己把头部和导航栏高度做成内边距（铺到头部和导航栏下面再渐隐）
                scrollContent = true,
                // 所有弹层统一采样页面模糊。卡顿的根因不在弹层自己的模糊，而在页面每帧被重复回放，
                // 已由上方的离屏缓存 / 整页冻结解决，所以更多菜单、标签列表可以恢复模糊。
                backdrop = if (glassAvailable && settings.blurEnabled) glassBackdrop else null,
                // 更多菜单 / 标签列表在有模糊采样时不压暗；Gecko 网页态（无法采样）没有模糊，必须压暗以区分层次
                enableWindowDim = (lastActiveSheet != Sheet.Menu && lastActiveSheet != Sheet.Tabs) ||
                    !(glassAvailable && settings.blurEnabled),
                onDismissRequest = { sheet = Sheet.None },
                onDismissFinished = { if (sheet == Sheet.None) sheetHostActive = false },
            ) {
                val sheetInsets = LocalBottomSheetInsets.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            // 链接 / 图片 / 元素菜单不滚动：整体推到头部下方、导航栏上方；标签列表和更多菜单在各自的滚动容器里处理
                            if (lastActiveSheet == Sheet.Tabs || lastActiveSheet == Sheet.Menu) {
                                Modifier
                            } else {
                                Modifier.padding(top = sheetInsets.top, bottom = sheetInsets.bottom + 8.dp)
                            },
                        ),
                ) {
                when (lastActiveSheet) {
                Sheet.Tabs -> TabsSheetBody(
                    state = state,
                    settings = settings,
                    tabsPage = tabsPage,
                    listState = tabsListState,
                    blurBackdrop = if (settings.blurEnabled && glassAvailable) glassBackdrop else null,
                    onClose = { sheet = Sheet.None },
                    onSyncedBannerLongPress = { showSyncedTabsMenu = true },
                    onOpenSyncCenter = {
                        sheet = Sheet.None
                        pushPage(AppRoute.FxaPage)
                    },
                )

                Sheet.Menu -> {
                    // 编辑状态和滚动状态提到这里：「完成」要画在滚动区外面的右上角（菜单自动下滚后也一直看得见）
                    val menuEditing = remember { mutableStateOf(false) }
                    // 「更多」菜单平时最高占屏幕 44%；进入编辑（长按图标）后弹层向上顶高到最多 86%，把隐藏区完整露出来，
                    // 实在还装不下才可滚动
                    val menuMaxH by androidx.compose.animation.core.animateDpAsState(
                        targetValue = (LocalConfiguration.current.screenHeightDp * (if (menuEditing.value) 0.86f else 0.44f)).dp,
                        animationSpec = androidx.compose.animation.core.tween(260),
                        label = "menuMaxH",
                    )
                    val menuScroll = rememberScrollState()
                    Box(modifier = Modifier.heightIn(max = menuMaxH + sheetInsets.top + sheetInsets.bottom)) {
                    Box(
                        modifier = Modifier
                            .verticalScroll(menuScroll)
                            // 先滚动后加内边距：内边距在滚动内容里面，菜单能滚到头部和导航栏下面
                            .padding(top = sheetInsets.top, bottom = sheetInsets.bottom + 8.dp),
                    ) {
                    MenuGrid(
                        editingHost = menuEditing,
                        scrollState = menuScroll,
                        labelFor = { action ->
                            if (action == MenuAction.Desktop) {
                                if (tab.desktopMode) tr("移动版") else tr("桌面版")
                            } else if (action == MenuAction.Sync && MenuSyncState.syncing) {
                                tr("同步中")
                            } else {
                                action.label
                            }
                        },
                        badgeFor = { action ->
                            when (action) {
                                MenuAction.Downloads ->
                                    Downloader.tasks.count { it.state == DownloadState.RUNNING }
                                MenuAction.ScriptMenu -> scriptRunCount
                                // 本页拦截数：菜单打开 / 重组时读一次计数器，不轮询
                                MenuAction.AdBlock -> if (AdBlock.enabled && !tab.isGecko) tab.pageAdBlocked.get() else 0
                                MenuAction.GeckoExtensions -> if (settings.geckoMode) {
                                    GeckoExtensionStore.items.count {
                                        it.enabled && (!tab.incognito || it.allowedInPrivate)
                                    }
                                } else if (tab.incognito) {
                                    0 // 无痕标签不装 WebView 拓展
                                } else {
                                    context.appContainer.webExtensionsOrNull?.let { webViewEnabledExtCount(it) } ?: 0
                                }
                                else -> 0
                            }
                        },
                        // 置灰：依赖 WebView 专有 API 的功能在 Gecko 下不可用（拓展、脚本在两种内核下都可用）
                        lockedFor = { action ->
                            when (action) {
                                // 去广告依赖 WebView 的请求拦截：Gecko 标签下置灰
                                MenuAction.AdBlock -> tab.isGecko
                                else -> false
                            }
                        },
                        order = menuOrder.order,
                        hidden = menuOrder.hidden,
                        onAction = { action ->
                            // 同步 / 去广告 / 清理缓存：菜单保持打开，图标和文字就地变化
                            if (action != MenuAction.Sync && action != MenuAction.AdBlock && action != MenuAction.CleanCache) sheet = Sheet.None
                            runMenuAction(action)
                        },
                        onMove = { action, toHidden, toIndex -> menuOrder.place(action, toHidden, toIndex) },
                        // 长按 0.65 秒（图标不动）：直接进入管理页；单击保持原有操作
                        longPressActions = setOf(MenuAction.ScriptMenu, MenuAction.Favorite, MenuAction.Bookmarks, MenuAction.GeckoExtensions, MenuAction.Downloads),
                        onLongPressAction = { action ->
                            when (action) {
                                MenuAction.ScriptMenu -> {
                                    sheet = Sheet.None
                                    pushPage(AppRoute.Extensions)
                                }
                                MenuAction.Favorite -> {
                                    sheet = Sheet.None
                                    pushPage(AppRoute.Library(0))
                                }
                                // 长按「书签」：弹出新建书签弹窗，自动填入当前页标题和网址
                                MenuAction.Bookmarks -> {
                                    sheet = Sheet.None
                                    bookmarkPrefillName = tab.title.ifBlank { hostOf(tab.url) }
                                    bookmarkPrefillUrl = tab.url
                                    showBookmarkCreate = true
                                }
                                // 长按「下载」：把当前网页保存到本地（Download/mafari）
                                MenuAction.Downloads -> {
                                    sheet = Sheet.None
                                    saveCurrentPage(context, tab)
                                }
                                MenuAction.GeckoExtensions -> {
                                    sheet = Sheet.None
                                    pushPage(if (settings.geckoMode) AppRoute.GeckoExtensions else AppRoute.WebViewExtensions)
                                }
                                else -> Unit
                            }
                        },
                        incognitoActive = tab.incognito,
                        requestsActive = AdBlock.requestLogEnabled,
                        adBlockActive = AdBlock.enabled && !tab.isGecko,
                        syncActive = MenuSyncState.syncing,
                        // 译文显示中（翻译进行中 / 已完成）为主题色；切到原文时不高亮
                        translateActive = tab.translate.iconVisible && !tab.translate.showingOriginal,
                        speechActive = speechActive,
                        scriptsActive = settings.scriptsEnabled,
                        extensionsActive = if (settings.geckoMode) {
                            GeckoExtensionStore.items.any { it.enabled && (!tab.incognito || it.allowedInPrivate) }
                        } else {
                            !tab.incognito && (context.appContainer.webExtensionsOrNull?.let { webViewEnabledExtCount(it) } ?: 0) > 0
                        },
                    )
                    }
                    if (menuEditing.value) {
                        MenuEditDoneButton(
                            onClick = { menuEditing.value = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = sheetInsets.top + 2.dp, end = 8.dp),
                        )
                    }
                    }
                }

                Sheet.Link -> {
                    SheetRow(title = tr("打开链接")) {
                        sheet = Sheet.None
                        tab.loadUrl(linkUrl)
                    }
                    SheetRow(title = tr("在新标签页打开")) {
                        sheet = Sheet.None
                        state.newTab(linkUrl, tab.incognito, fromLink = true)
                    }
                    SheetRow(title = tr("在后台标签页打开")) {
                        sheet = Sheet.None
                        if (state.openInBackground(linkUrl, tab.incognito)) {
                            android.widget.Toast.makeText(context, tr("已在后台打开"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    SheetRow(title = tr("复制链接")) {
                        sheet = Sheet.None
                        clipboard.setText(AnnotatedString(linkUrl))
                    }
                    SheetRow(title = tr("在外部浏览器打开")) {
                        sheet = Sheet.None
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl))) }
                    }
                    // 标记广告依赖 WebView 的页面内 JS 取元素：Gecko 下不提供
                    if (settings.pageEnhancements && settings.adMarkLongPress && !tab.isGecko) {
                        SheetRow(
                            title = tr("标记为广告"),
                            subtitle = tr("选中这个广告位，可记住规则下次自动隐藏"),
                        ) {
                            sheet = Sheet.None
                            tab.markAdAtTouch {
                                android.widget.Toast.makeText(context, tr("没找到可标记的元素"), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    ExtContextMenuRows(kind = "link", targetUrl = linkUrl, tab = tab, dismiss = { sheet = Sheet.None })
                }

                Sheet.Image -> {
                    val inlineImage = imageUrl.startsWith("data:", ignoreCase = true)
                    val blobImage = imageUrl.startsWith("blob:", ignoreCase = true)
                    // 图片本身是链接：链接操作放前面（长按搜索结果多半是想操作链接），图片操作跟在后面
                    if (imageLinkUrl.isNotEmpty()) {
                        SheetRow(title = tr("打开链接"), subtitle = hostOf(imageLinkUrl)) {
                            sheet = Sheet.None
                            tab.loadUrl(imageLinkUrl)
                        }
                        SheetRow(title = tr("在新标签页打开")) {
                            sheet = Sheet.None
                            state.newTab(imageLinkUrl, tab.incognito, fromLink = true)
                        }
                        SheetRow(title = tr("在后台标签页打开")) {
                            sheet = Sheet.None
                            if (state.openInBackground(imageLinkUrl, tab.incognito)) {
                                android.widget.Toast.makeText(context, tr("已在后台打开"), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                        SheetRow(title = tr("复制链接")) {
                            sheet = Sheet.None
                            clipboard.setText(AnnotatedString(imageLinkUrl))
                        }
                        SheetRow(title = tr("在外部浏览器打开")) {
                            sheet = Sheet.None
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(imageLinkUrl))) }
                        }
                        ExtContextMenuRows(kind = "link", targetUrl = imageLinkUrl, tab = tab, dismiss = { sheet = Sheet.None })
                    }
                    SheetRow(
                        title = tr("保存图片"),
                        subtitle = when {
                            inlineImage -> tr("内嵌图片")
                            blobImage -> tr("页面内图片")
                            else -> hostOf(imageUrl)
                        },
                    ) {
                        sheet = Sheet.None
                        when {
                            inlineImage -> {
                                val name = "image_" + System.currentTimeMillis() + ".png"
                                val ok = Downloader.saveDataUri(context, imageUrl, name)
                                android.widget.Toast.makeText(
                                    context,
                                    if (ok) tr("已保存到 {0}", com.rosenii.mafari.util.SharedStorage.downloadLocation) else tr("保存失败"),
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                            blobImage -> tab.extractBlob(imageUrl, null, null, "image/*")
                            else -> pendingDownload = DownloadRequest(
                                url = imageUrl,
                                userAgent = if (tab.engineKind == EngineKind.WEBVIEW) {
                                    runCatching { tab.webView.settings.userAgentString }.getOrNull()
                                } else {
                                    null
                                },
                                fileName = Downloader.fileNameFrom(imageUrl, null),
                                mime = null,
                                referer = tab.url,
                                withCookies = !tab.incognito,
                                geckoCookies = tab.engineKind == EngineKind.GECKO,
                            )
                        }
                    }
                    if (!inlineImage && !blobImage) {
                        SheetRow(title = tr("复制图片地址")) {
                            sheet = Sheet.None
                            clipboard.setText(AnnotatedString(imageUrl))
                        }
                        SheetRow(title = tr("在新标签页打开图片")) {
                            sheet = Sheet.None
                            state.newTab(imageUrl, tab.incognito, fromLink = true)
                        }
                    }
                    // 标记广告依赖 WebView 的页面内 JS 取元素：Gecko 下不提供
                    if (settings.pageEnhancements && settings.adMarkLongPress && !tab.isGecko) {
                        SheetRow(
                            title = tr("标记为广告"),
                            subtitle = tr("选中这个广告位，可记住规则下次自动隐藏"),
                        ) {
                            sheet = Sheet.None
                            tab.markAdAtTouch {
                                android.widget.Toast.makeText(context, tr("没找到可标记的元素"), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    // 同时适用于链接和图片的拓展菜单项上面已经列过，这里不重复
                    ExtContextMenuRows(
                        kind = "image", targetUrl = imageUrl, tab = tab, dismiss = { sheet = Sheet.None },
                        shownForLink = imageLinkUrl,
                    )
                }

                Sheet.Element -> {
                    val hit = elementHit
                    if (hit != null) {
                        if (hit.imageUrl.isNotBlank()) {
                            SheetRow(title = tr("保存图片"), subtitle = hostOf(hit.imageUrl)) {
                                sheet = Sheet.None
                                pendingDownload = DownloadRequest(
                                    url = hit.imageUrl,
                                    userAgent = if (tab.engineKind == EngineKind.WEBVIEW) {
                                        runCatching { tab.webView.settings.userAgentString }.getOrNull()
                                    } else {
                                        null
                                    },
                                    fileName = Downloader.fileNameFrom(hit.imageUrl, null),
                                    mime = null,
                                    referer = tab.url,
                                    withCookies = !tab.incognito,
                                    geckoCookies = tab.engineKind == EngineKind.GECKO,
                                )
                            }
                        }
                        SheetRow(
                            title = tr("标记为广告并移除"),
                            subtitle = tr("记住这条规则，下次访问该站点自动隐藏"),
                        ) {
                            sheet = Sheet.None
                            if (!AdBlock.addUserCosmetic(hostOf(tab.url), hit.selector)) {
                                // 选择器不安全 / 站点名不合法时规则没有保存，不能让人以为下次会自动隐藏
                                android.widget.Toast.makeText(context, tr("这个元素无法生成规则，本次仅移除"), android.widget.Toast.LENGTH_SHORT).show()
                            }
                            tab.evaluateCore(removeElementJs(hit.selector), pageFallback = true)
                        }
                        SheetRow(title = tr("仅移除该元素")) {
                            sheet = Sheet.None
                            tab.evaluateCore(removeElementJs(hit.selector), pageFallback = true)
                        }
                    }
                }

                Sheet.SendTab -> SendTabContent(
                    open = sheet == Sheet.SendTab,
                    onClose = { if (sheet == Sheet.SendTab) sheet = Sheet.None },
                )

                Sheet.None -> Unit
                }
                }
            }
}
}

/**
 * WebView 拓展通过 contextMenus 注册的菜单项：追加在原生长按菜单（链接 / 图片）的最后，
 * 副标题标出所属拓展。[kind] 是 "link" 或 "image"，[targetUrl] 是被长按的链接 / 图片地址。
 */
@Composable
private fun ExtContextMenuRows(
    kind: String,
    targetUrl: String,
    tab: BrowserTab,
    dismiss: () -> Unit,
    shownForLink: String = "",
) {
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val extSystem = appContext.appContainer.webExtensionsOrNull ?: return
    val pageUrl = tab.url
    val matches = remember(kind, targetUrl, pageUrl, extSystem, shownForLink) {
        runCatching {
            val shown = if (shownForLink.isEmpty()) {
                emptySet()
            } else {
                extSystem.contextMenuItems("link", pageUrl, shownForLink)
                    .flatMap { (ext, items) -> items.map { ext.spec.id to it.id } }.toSet()
            }
            extSystem.contextMenuItems(kind, pageUrl, targetUrl)
                .map { (ext, items) -> ext to items.filterNot { (ext.spec.id to it.id) in shown } }
        }.getOrDefault(emptyList())
    }
    matches.forEach { (ext, items) ->
        items.forEach { item ->
            SheetRow(title = item.title, subtitle = ext.spec.name) {
                dismiss()
                val info = org.json.JSONObject()
                    .put(if (kind == "link") "linkUrl" else "srcUrl", targetUrl)
                    .put("pageUrl", pageUrl)
                    .put("frameUrl", pageUrl)
                val tabInfo = org.json.JSONObject().put("id", tab.id).put("url", pageUrl)
                extSystem.onContextMenuClicked(ext.spec.id, item.id, info, tabInfo)
            }
        }
    }
}
