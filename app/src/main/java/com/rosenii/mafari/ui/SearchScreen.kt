/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.data.Favorite
import com.rosenii.mafari.data.FavoritesStore
import com.rosenii.mafari.data.HistoryEntry
import com.rosenii.mafari.data.HistoryStore
import com.rosenii.mafari.data.SearchEngine
import com.rosenii.mafari.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 点击地址栏、键盘弹出后的全屏搜索页。
 *
 * 页面只负责建议列表；地址栏、键盘避让和快捷输入胶囊由底栏承接，
 * 这样输入框的光标 / 选区 / 输入法组合串不会被第二份输入框打断。
 */
@Composable
internal fun FullScreenSearch(
    query: String,
    engine: SearchEngine?,
    history: HistoryStore,
    favorites: FavoritesStore,
    topBarSpace: Dp = 0.dp,
    bottomBarSpace: Dp = 0.dp,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    /** false = 首页下拉跟手预览：不挂任何触摸节点，让手指拖动继续交给首页，动画可随时打断 */
    interactive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    remember { SearchUiSettings.load(context) }
    val master = SearchUiSettings.master
    val showEngine = master && SearchUiSettings.engine
    val showRecent = master && SearchUiSettings.recent
    val showBookmarks = master && SearchUiSettings.bookmarks
    val surface = MiuixTheme.colorScheme.surface
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    var historyItems by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var bookmarkItems by remember { mutableStateOf<List<Favorite>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(query, engine?.name, engine?.template, showEngine, showRecent, showBookmarks) {
        val q = query.trim()
        val lower = q.lowercase()

        historyItems = if (showRecent) {
            withContext(Dispatchers.IO) { history.query(q, if (q.isEmpty()) 8 else 3) }
        } else {
            emptyList()
        }

        if (showBookmarks) {
            // 快照列表在主线程取，过滤放到后台，避免和书签写入并发
            val all = favorites.items.toList()
            bookmarkItems = if (lower.isEmpty()) {
                all.take(8)
            } else {
                withContext(Dispatchers.IO) {
                    all.asSequence()
                        .filter { it.name.contains(lower, ignoreCase = true) || it.url.contains(lower, ignoreCase = true) }
                        .take(5)
                        .toList()
                }
            }
        } else {
            bookmarkItems = emptyList()
        }

        suggestions = emptyList()
        loading = showEngine && engine != null && q.isNotEmpty()
        if (loading) {
            delay(140)
            suggestions = SearchSuggestions.fetch(engine, q)
        }
        loading = false
    }

    val previewSuggestions = if (interactive) suggestions else suggestions.take(5)
    val previewRecent = if (interactive) historyItems else historyItems.take(3)
    val previewBookmarks = if (interactive) bookmarkItems else bookmarkItems.take(3)
    val hasSuggestions = showEngine && engine != null && (previewSuggestions.isNotEmpty() || loading)
    val hasRecent = showRecent && previewRecent.isNotEmpty()
    val hasBookmarks = showBookmarks && previewBookmarks.isNotEmpty()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surface)
            // 全屏搜索页盖在网页上：空白处也要吃掉点击，避免穿透到底下的 WebView 误点链接
            .then(if (interactive) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .navigationBarsPadding()
                // 给地址栏和快捷胶囊让位：标题与列表的可视区域都不进栏下面
                .padding(top = topBarSpace, bottom = bottomBarSpace),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 10.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (showEngine && engine != null) tr("{0}建议", engine.name) else tr("搜索"),
                    fontSize = 14.sp,
                    color = summaryColor,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .then(
                            if (interactive) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onDismiss,
                                )
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                        contentDescription = tr("关闭"),
                        tint = onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (interactive) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            ) {
                if (hasSuggestions) {
                    previewSuggestions.forEach { text ->
                        SearchRow(
                            title = text,
                            interactive = interactive,
                            onClick = { onPick(text) },
                        )
                    }
                    if (loading && previewSuggestions.isEmpty()) {
                        SearchLoadingRow()
                    }
                }
                if (hasRecent) {
                    if (hasSuggestions) SearchDivider()
                    SectionLabel(tr("最近访问"))
                    previewRecent.forEach { entry ->
                        SearchRow(
                            title = entry.title.ifBlank { entry.url },
                            subtitle = entry.url,
                            interactive = interactive,
                            onClick = { onPick(entry.url) },
                        )
                    }
                }
                if (hasBookmarks) {
                    if (hasSuggestions || hasRecent) SearchDivider()
                    SectionLabel(tr("书签"))
                    previewBookmarks.forEach { entry ->
                        SearchRow(
                            title = entry.name.ifBlank { entry.url },
                            subtitle = entry.url,
                            interactive = interactive,
                            onClick = { onPick(entry.url) },
                        )
                    }
                }
                if (query.isNotBlank()) {
                    if (hasSuggestions || hasRecent || hasBookmarks) SearchDivider()
                    DirectSearchRow(
                        query = query.trim(),
                        engine = engine,
                        interactive = interactive,
                        onClick = { onPick(query.trim()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun SearchDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .height(1.dp)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
    )
}

@Composable
private fun SearchRow(
    title: String,
    subtitle: String? = null,
    interactive: Boolean = true,
    onClick: () -> Unit,
) {
    val surfaceVariant = MiuixTheme.colorScheme.surfaceContainer
    val iconTint = MiuixTheme.colorScheme.onSurfaceContainerVariant
    val titleColor = MiuixTheme.colorScheme.onSurface
    val subtitleColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = titleColor,
                maxLines = 2,
            )
            if (!subtitle.isNullOrBlank() && subtitle != title) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = subtitleColor,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun DirectSearchRow(query: String, engine: SearchEngine?, interactive: Boolean = true, onClick: () -> Unit) {
    val primary = MiuixTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Search.toImageVector(),
            contentDescription = null,
            tint = primary,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = if (engine != null) tr("使用 {0} 搜索 “{1}”", engine.name, query) else tr("搜索 “{0}”", query),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = primary,
            maxLines = 2,
        )
    }
}

@Composable
private fun SearchLoadingRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = tr("正在获取搜索建议…"),
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/**
 * 地址栏上方常用后缀胶囊：https://、www.、.com、.cn、/、?、.
 * 使用材质抽象层的 AppChip，跟随柔光玻璃 / 液态玻璃 / 磨砂 / 纯色设置。
 */
@Composable
internal fun SearchSuffixChips(
    onInsert: (String) -> Unit,
    liquidBackdrop: com.kyant.backdrop.Backdrop?,
    modifier: Modifier = Modifier,
) {
    val suffixes = remember { listOf("https://", "www.", ".com", ".cn", "/", "?", ".") }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        suffixes.forEach { suffix ->
            AppChip(
                text = suffix,
                onClick = { onInsert(suffix) },
                backdrop = liquidBackdrop,
            )
        }
    }
}
