/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import com.rosenii.mafari.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「摘要一行 → 点开底部 sheet（顶部搜索框 + 列表，每次只画 [PAGE] 行，点底部「更多」再加载）」的状态。
 * 放在页面层 remember：sheet 因为弹出详情对话框而暂时收起、再回来时，搜索词和已加载的行数都还在。
 */
@Stable
class ListSheetState {
    var query by mutableStateOf("")
    var limit by mutableIntStateOf(PAGE)
    /** 搜索框是否已展开（仅 collapsibleSearch 的 sheet 用） */
    var searching by mutableStateOf(false)
    /** 当前分栏的 key（仅带分栏的 sheet 用）；null = 第一栏 */
    var tabKey by mutableStateOf<String?>(null)

    fun reset() {
        query = ""
        limit = PAGE
        searching = false
        tabKey = null
    }

    companion object {
        const val PAGE = 50
    }
}

@Composable
fun rememberListSheetState(): ListSheetState = remember { ListSheetState() }

/** 一页结果：[items] 是当前要显示的行，[total] 是匹配搜索词的总条数（用于判断还有没有「更多」）。 */
class ListPage<T>(val items: List<T>, val total: Int)

/** 内存里已有的完整列表：在后台线程过滤 + 截取前 [limit] 条。 */
suspend fun <T> filterPage(all: List<T>, query: String, limit: Int, matches: (T, String) -> Boolean): ListPage<T> =
    withContext(Dispatchers.Default) {
        val f = if (query.isEmpty()) all else all.filter { matches(it, query) }
        ListPage(if (f.size > limit) f.subList(0, limit).toList() else f, f.size)
    }

/**
 * 带搜索框、分页加载的列表 sheet。数据只在 sheet 打开时通过 [load] 读取，关闭后丢弃，页面本身不常驻列表。
 *
 * @param load 参数是 trim 后的小写搜索词和要显示的最大行数；在协程里调用，自己负责切到合适的线程
 *   （数据库查询用 IO，内存过滤用 [filterPage]）
 * @param reloadKey 变化时重新 [load]（比如底层数据被改动）
 * @param key 列表项的稳定 key；条目可能重复（如同一网址的多个标签）时传 null
 * @param collapsibleSearch true：搜索框默认收起，点右上角搜索按钮才出现；再点收起并清空搜索词
 * @param tabs 分栏（key 到标题），非空时在列表上方显示可横向滑动的 TabRow；选中项记在 [ListSheetState.tabKey]
 * @param row 每一行的内容，通常用 [ListSheetRow]
 */
@Composable
internal fun <T> SearchableListSheet(
    show: Boolean,
    title: String,
    state: ListSheetState,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    searchHint: String,
    emptyText: String,
    load: suspend (query: String, limit: Int) -> ListPage<T>,
    reloadKey: Any? = null,
    key: ((T) -> Any)? = null,
    collapsibleSearch: Boolean = false,
    tabs: List<Pair<String, String>> = emptyList(),
    /** 分栏标题前的设备类型图标（按分栏 key）；为空时用原来的玻璃分栏 */
    tabIcons: Map<String, com.rosenii.mafari.sync.fxa.DeviceKind> = emptyMap(),
    row: @Composable (T) -> Unit,
) {
    var page by remember { mutableStateOf<ListPage<T>?>(null) }
    var debounced by remember { mutableStateOf(state.query) }
    val latestLoad by rememberUpdatedState(load)

    // 搜索词防抖：打字时停 250ms 才触发查询；清空 / 重置立即生效
    LaunchedEffect(state.query, show) {
        if (!show) return@LaunchedEffect
        if (state.query.isNotEmpty() && state.query != debounced) delay(250)
        debounced = state.query
    }
    LaunchedEffect(show, debounced, state.limit, reloadKey) {
        if (!show) {
            // 等收起动画走完再释放结果
            delay(400)
            page = null
            return@LaunchedEffect
        }
        page = latestLoad(debounced.trim().lowercase(), state.limit)
    }

    AppBottomSheet(
        show = show,
        title = title,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
        scrollContent = true,
        endAction = if (collapsibleSearch) {
            {
                AppSmallButton(
                    onClick = {
                        if (state.searching) {
                            state.query = ""
                            state.limit = ListSheetState.PAGE
                        }
                        state.searching = !state.searching
                    },
                    size = SheetHeaderButtonSize,
                    inPage = false,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                        contentDescription = searchHint,
                        tint = if (state.searching) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SheetHeaderIconSize),
                    )
                }
            }
        } else null,
    ) {
        val p = page
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
        val insets = LocalBottomSheetInsets.current

        // 搜索框固定在头部下方；列表自己的底部内边距包含导航栏高度，滚动内容铺到导航栏下面再渐隐
        Column(modifier = Modifier.fillMaxWidth().padding(top = insets.top)) {
            if (!collapsibleSearch || state.searching) {
                TextField(
                    value = state.query,
                    onValueChange = {
                        state.query = it
                        state.limit = ListSheetState.PAGE
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    label = searchHint,
                    singleLine = true,
                )
            }
            if (tabs.isNotEmpty()) {
                val selected = tabs.indexOfFirst { it.first == state.tabKey }.coerceAtLeast(0)
                if (tabIcons.isNotEmpty()) {
                    DeviceTabRow(tabs, tabIcons, selected) {
                        state.tabKey = tabs[it].first
                        state.limit = ListSheetState.PAGE
                    }
                } else GlassScrollableTabRow(
                    tabs = tabs.map { it.second },
                    selectedIndex = selected,
                    onSelect = {
                        state.tabKey = tabs[it].first
                        state.limit = ListSheetState.PAGE
                    },
                    backdrop = null,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            if (p == null || p.items.isEmpty()) {
                Text(
                    text = when {
                        p == null -> tr("加载中…")
                        state.query.isBlank() -> emptyText
                        else -> tr("没有匹配的内容")
                    },
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .padding(bottom = insets.bottom),
                )
            } else {
                // 切换分栏时换一个列表状态，从顶部开始
                val listState = remember(state.tabKey) { LazyListState() }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = maxHeight + insets.bottom),
                    contentPadding = PaddingValues(bottom = insets.bottom + 12.dp),
                ) {
                    items(p.items, key = key) { row(it) }
                    if (p.total > p.items.size) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .squircleClip(12.dp)
                                    .clickable { state.limit += ListSheetState.PAGE }
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("更多（还有 {0} 项）", p.total - p.items.size),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [SearchableListSheet] 里的一行：标题 + 副标题。 */
@Composable
fun ListSheetRow(title: String, summary: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 带设备类型图标的横向分栏（miuix 的玻璃分栏只接受文字）。 */
@Composable
private fun DeviceTabRow(
    tabs: List<Pair<String, String>>,
    icons: Map<String, com.rosenii.mafari.sync.fxa.DeviceKind>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEachIndexed { i, (key, label) ->
            val color = if (i == selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (i == selected) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    )
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceKindIcon(icons[key] ?: com.rosenii.mafari.sync.fxa.DeviceKind.Unknown, 14.sp, color)
                Text(text = label, fontSize = 14.sp, color = color, maxLines = 1)
            }
        }
    }
}
