/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.kyant.backdrop.Backdrop as LiquidBackdrop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.browser.BrowserState
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.i18n.tr
import kotlin.math.max
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 标签页 sheet（从 BrowserScreen 拆出）：自动定位、头部、列表三块。
 * 状态仍由 BrowserScreen 持有（tabsPage / 列表状态 / 清空确认），这里只收参数和回调。
 */

/** 打开标签页列表时定位到当前标签：已完整可见就不动，否则才滚过去；之后切换标签再动画滚动。 */
@Composable
internal fun TabsAutoScroll(
    sheetOpen: Boolean,
    tabsPage: Int,
    state: BrowserState,
    tabsStyle: Int,
    listState: LazyListState,
    settings: AppSettings,
) {
    var tabsOpenScrolled by remember { mutableStateOf(false) }
    // 列表第一项可能是「其他设备的标签页」框（lite / 没有时没有这一项）：标签行的下标整体后移一位。
    // 用 rememberUpdatedState 而不是放进 LaunchedEffect 的 key：同步完成后框才出现时，不会重新滚动打断用户
    val bannerOffset by rememberUpdatedState(if (syncedTabsFromOtherDevices(settings).isEmpty()) 0 else 1)
    LaunchedEffect(sheetOpen, tabsPage, state.activeIndex, tabsStyle) {
        if (!sheetOpen) {
            tabsOpenScrolled = false
            return@LaunchedEffect
        }
        val pageIncognito = tabsPage == 1
        val visible = state.tabs.withIndex().filter { it.value.incognito == pageIncognito }
        val pos = visible.indexOfFirst { it.index == state.activeIndex }
        if (pos >= 0) {
            val row = (if (tabsStyle == 1) pos / 2 else pos) + bannerOffset
            if (!tabsOpenScrolled) {
                // 刚打开：弹层还在滑入，直接定位，不在动画期间再跑一段滚动动画。
                // 先回到顶部（列表状态跨次打开保留），当前标签所在行已经完整可见就不动，
                // 否则标签多时一打开就被「滚到当前标签」顶进头部下面，第一行被头部盖住
                tabsOpenScrolled = true
                runCatching {
                    listState.scrollToItem(0)
                    withFrameNanos { }
                    val info = listState.layoutInfo
                    val target = info.visibleItemsInfo.firstOrNull { it.index == row }
                    val viewportEnd = info.viewportEndOffset - info.afterContentPadding
                    val fullyVisible = target != null && target.offset + target.size <= viewportEnd
                    if (!fullyVisible) listState.scrollToItem(row)
                }
            } else {
                runCatching { listState.animateScrollToItem(row) }
            }
        }
    }
}

/** 头部同一行：新建 | 标签页/无痕浏览页 切换 | 删除。 */
@Composable
internal fun TabsSheetHeader(
    state: BrowserState,
    tabsPage: Int,
    onTabsPageChange: (Int) -> Unit,
    liquid: LiquidBackdrop?,
    /** 柔光玻璃的采样源（页面内容层）；非空且当前是柔光玻璃时，两个圆形按钮用柔光玻璃材质，否则沿用 [liquid] 的材质 */
    softBackdrop: LayerBackdrop? = null,
    onClose: () -> Unit,
    onClearAll: () -> Unit,
) {
    val soft = if (GlassLook.shading()) softBackdrop else null
    val pageCount = state.tabs.count { it.incognito == (tabsPage == 1) }
    // Row 而不是叠放的 Box：中间的分段切换占两侧按钮之外的剩余宽度（最宽 236dp 并居中），
    // 窄屏上只会收缩，不会再和两侧按钮重叠
    Row(
        // sheet 本身不再留左右边距，头部按钮自己离开屏幕边缘
        modifier = Modifier.fillMaxWidth().padding(horizontal = top.yukonga.miuix.kmp.layout.BottomSheetDefaults.insideMargin.width),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TabAddButton(
            canAdd = state.tabs.size < 99,
            backdrop = liquid,
            softBackdrop = soft,
            onClick = {
                state.newTab(incognito = tabsPage == 1)
                onClose()
            },
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            TabsSegmented(
                labels = listOf(tr("标签页"), tr("无痕浏览页")),
                selected = tabsPage,
                onSelect = onTabsPageChange,
            )
        }
        TabsHeaderButton(
            onClick = onClearAll,
            liquid = liquid,
            softBackdrop = soft,
            enabled = pageCount > 0,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                contentDescription = tr("全部删除"),
                modifier = Modifier.size(22.dp),
                tint = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 标签列表主体（懒加载网格 / 行）。 */
@Composable
internal fun TabsSheetBody(
    state: BrowserState,
    settings: AppSettings,
    tabsPage: Int,
    listState: LazyListState,
    blurBackdrop: LayerBackdrop?,
    onClose: () -> Unit,
    /** 去 Firefox 账户同步中心（关闭 sheet 并跳转） */
    onOpenSyncCenter: () -> Unit = {},
    /** 长按「来自其他设备的标签页」框 */
    onSyncedBannerLongPress: () -> Unit = {},
) {
    val sheetInsets = LocalBottomSheetInsets.current
    val haptic = LocalHapticFeedback.current
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    // 只显示当前栏的标签；index 仍是全局下标，选中/关闭时用
    val pageIncognito = tabsPage == 1
    val visibleTabs = state.tabs.withIndex().filter { it.value.incognito == pageIncognito }
    val cardStyle = settings.tabsStyle == 1
    // 懒加载：只组合/绘制可见行（最多 99 个标签时不再一次性全部组合）
    // 其他设备的标签页：没有同步 / 没有其他设备的标签页时为空，整个框不出现
    val syncedTabs = syncedTabsFromOtherDevices(settings)
    val hasBanner = syncedTabs.isNotEmpty()
    var bannerExpanded by remember { mutableStateOf(false) }
    // 框是同步完成后才出现的话，列表会为了保持当前位置把它挤到可视区上方：原本在顶部就回到顶部，让它露出来
    var bannerSeen by remember { mutableStateOf(hasBanner) }
    LaunchedEffect(hasBanner) {
        if (hasBanner && !bannerSeen) {
            withFrameNanos { } // 等列表按新的条目重新布局完，再判断位置
            if (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset == 0) listState.scrollToItem(0)
        }
        bannerSeen = hasBanner
        if (!hasBanner) bannerExpanded = false
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = screenH * 0.68f + sheetInsets.top + sheetInsets.bottom),
        contentPadding = PaddingValues(
            // 卡片样式靠两边（行内自带 3dp 边距）；列表样式保持原来的左右留白
            start = if (cardStyle) 0.dp else top.yukonga.miuix.kmp.layout.BottomSheetDefaults.insideMargin.width,
            end = if (cardStyle) 0.dp else top.yukonga.miuix.kmp.layout.BottomSheetDefaults.insideMargin.width,
            top = sheetInsets.top + 4.dp,
            bottom = sheetInsets.bottom + 8.dp,
        ),
        verticalArrangement = if (cardStyle) Arrangement.spacedBy(15.dp) else Arrangement.Top,
    ) {
        if (hasBanner) {
            item(key = "syncedTabsBanner", contentType = "syncedTabsBanner") {
                SyncedTabsBanner(
                    tabs = syncedTabs,
                    expanded = bannerExpanded,
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        // 展开时顺便从本地同步库重新读一次，保证看到的是最新的
                        if (!bannerExpanded) syncedTabsReload()
                        bannerExpanded = !bannerExpanded
                    },
                    onOpen = { item ->
                        // 在当前栏的模式下打开：标签页栏 → 普通标签，无痕栏 → 无痕标签
                        state.newTab(item.url, incognito = pageIncognito)
                        onClose()
                    },
                    onOpenSyncCenter = onOpenSyncCenter,
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSyncedBannerLongPress()
                    },
                    blurBackdrop = blurBackdrop,
                    modifier = Modifier
                        // 卡片样式的列表左右没有内边距，框自己和头部一样离开屏幕边缘；列表样式列表自己已留白
                        .padding(horizontal = if (cardStyle) top.yukonga.miuix.kmp.layout.BottomSheetDefaults.insideMargin.width else 0.dp)
                        // 卡片样式靠 spacedBy(15)，列表样式（Arrangement.Top）补一点和第一行的间距
                        .padding(bottom = if (cardStyle) 0.dp else 8.dp),
                )
            }
        }
        if (cardStyle) {
            items(
                items = visibleTabs.chunked(2),
                key = { row -> row.first().value.id },
                contentType = { "tabCardRow" },
            ) { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    rowItems.forEach { indexed ->
                        TabCard(
                            item = indexed.value,
                            highlight = indexed.index == state.activeIndex,
                            blurBackdrop = blurBackdrop,
                            modifier = Modifier.weight(1f),
                            onSelect = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                state.select(indexed.index)
                                onClose()
                            },
                            onClose = {
                                // 关掉最后一个标签：BrowserState 会按「自定义起始页」补一个新标签，收起列表直接回到它
                                val last = state.tabs.size == 1
                                state.closeTab(indexed.index)
                                if (last) onClose()
                            },
                        )
                    }
                    repeat(2 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            items(
                items = visibleTabs,
                key = { it.value.id },
                contentType = { "tabRow" },
            ) { (index, item) ->
                SheetRow(
                    title = buildString {
                        if (item.incognito) append(tr("无痕 · "))
                        append(item.title.ifBlank { tr("新标签页") })
                    },
                    subtitle = item.url.ifBlank { null },
                    highlight = index == state.activeIndex,
                    titleLeading = {
                        TabSiteIcon(
                            url = if (item.showsSavedPage) item.effectiveUrl else item.url,
                            size = 16.sp,
                            incognito = item.incognito,
                        )
                    },
                    trailing = {
                        BarButton(
                            icon = MiuixIcons.Symbol.Close1.toImageVector(),
                            description = tr("关闭"),
                            // 只剩一个标签时也能清除：清掉后按「自定义起始页」新建一个，并收起列表回到它
                            onClick = {
                                val last = state.tabs.size == 1
                                state.closeTab(index)
                                if (last) onClose()
                            },
                        )
                    },
                    onClick = {
                        state.select(index)
                        onClose()
                    },
                )
            }
        }
        if (visibleTabs.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (pageIncognito) tr("没有无痕浏览页") else tr("没有标签页"),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}
