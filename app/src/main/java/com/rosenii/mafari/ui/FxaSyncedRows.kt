/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import com.rosenii.mafari.i18n.tr
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.data.FavoritesStore
import com.rosenii.mafari.sync.fxa.FxaBookmarkBridge
import com.rosenii.mafari.sync.fxa.FxaSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 同步下来的书签 → 按当前展开状态拍平的行。分组与排序规则和书签页一致
 * （沿用书签页选的排序方式；分组在前、书签在后，置顶书签排本层最前）。
 * 「火狐同步」根分组本身不显示，它的子分组就是第一层。搜索时全部展开。
 */
internal suspend fun fxaBookmarkRows(
    context: Context,
    query: String,
    expanded: Map<String, Boolean>,
): List<FxaSync.SyncedItem> {
    val pulled = FxaSync.pulledBookmarks()
    return withContext(Dispatchers.Main) {
        val store = FavoritesStore.current ?: return@withContext emptyList()
        val mode = BookmarkSortMode.fromId(
            context.getSharedPreferences("mafari", Context.MODE_PRIVATE).getString("bookmark_sort_mode", null),
        )
        val root = buildBookmarkTree(store, query, mode, pulled)
            .firstOrNull { it.path == FxaBookmarkBridge.PULL_ROOT }
            ?: return@withContext emptyList()
        // 只有一个分组时默认展开（同书签页）
        val singleFolder = root.children.count { it.total > 0 } <= 1
        val out = ArrayList<FxaSync.SyncedItem>()
        fun walk(node: BmNode, level: Int) {
            node.children.forEach { child ->
                if (child.total == 0) return@forEach
                val open = query.isNotEmpty() || (expanded[child.path] ?: (level == 0 && singleFolder))
                out += FxaSync.SyncedItem(
                    title = child.name,
                    summary = null,
                    url = null,
                    key = "f-${child.path}",
                    level = level,
                    folder = FxaSync.SyncedFolder(child.path, child.children.count { it.total > 0 }, child.total, open),
                )
                if (open) walk(child, level + 1)
            }
            node.items.forEach { f ->
                out += FxaSync.SyncedItem(
                    title = f.name.ifBlank { f.url },
                    summary = f.url,
                    url = f.url,
                    iconUrl = f.url,
                    key = "b-${f.id}",
                    level = level,
                )
            }
        }
        walk(root, 0)
        out
    }
}

/** 已同步内容 sheet 的一行：书签分组（与书签页同款），或带站点图标的条目。 */
@Composable
internal fun FxaSyncedRow(
    entry: FxaSync.SyncedItem,
    onToggle: (FxaSync.SyncedFolder) -> Unit,
    onOpen: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val folder = entry.folder
    if (folder != null) {
        BookmarkFolderRow(
            name = entry.title,
            folderCount = folder.folderCount,
            bookmarkCount = folder.bookmarkCount,
            open = folder.open,
            level = entry.level,
            onClick = { onToggle(folder) },
        )
        return
    }
    val iconUrl = entry.iconUrl
    if (iconUrl == null) {
        ListSheetRow(title = entry.title, summary = entry.summary, onClick = { entry.url?.let(onOpen) })
        return
    }
    val url = entry.url
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (12 + entry.level * 14).dp, end = 12.dp)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(16.dp)
                // 密码行没有 url，不可点
                .then(if (url != null) Modifier.clickable { onOpen(url) } else Modifier)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HistorySiteIcon(iconUrl)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.summary?.let {
                    Text(
                        text = it,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier = Modifier.padding(start = 6.dp).size(36.dp).squircleClip(10.dp).clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                    contentDescription = tr("删除"),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
