/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * 地址栏全屏搜索页的内容开关（设置 → 浏览 → 搜索建议）。
 * 总开关关闭时，引擎建议 / 最近访问 / 书签 / 快捷输入全部隐藏，但仍可直接输入并搜索。
 */
internal object SearchUiSettings {
    private const val FILE = "mafari_search_ui"
    private const val KEY_MASTER = "master"
    private const val KEY_ENGINE = "engine"
    private const val KEY_RECENT = "recent"
    private const val KEY_BOOKMARKS = "bookmarks"
    private const val KEY_QUICK_INPUT = "quick_input"

    private var loaded = false

    var master by mutableStateOf(true)
        private set
    var engine by mutableStateOf(true)
        private set
    var recent by mutableStateOf(true)
        private set
    var bookmarks by mutableStateOf(true)
        private set
    var quickInput by mutableStateOf(true)
        private set

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        master = p.getBoolean(KEY_MASTER, true)
        engine = p.getBoolean(KEY_ENGINE, true)
        recent = p.getBoolean(KEY_RECENT, true)
        bookmarks = p.getBoolean(KEY_BOOKMARKS, true)
        quickInput = p.getBoolean(KEY_QUICK_INPUT, true)
        loaded = true
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_MASTER, master)
            .putBoolean(KEY_ENGINE, engine)
            .putBoolean(KEY_RECENT, recent)
            .putBoolean(KEY_BOOKMARKS, bookmarks)
            .putBoolean(KEY_QUICK_INPUT, quickInput)
            .apply()
    }

    fun setMaster(context: Context, on: Boolean) { load(context); master = on; save(context) }
    fun setEngine(context: Context, on: Boolean) { load(context); engine = on; save(context) }
    fun setRecent(context: Context, on: Boolean) { load(context); recent = on; save(context) }
    fun setBookmarks(context: Context, on: Boolean) { load(context); bookmarks = on; save(context) }
    fun setQuickInput(context: Context, on: Boolean) { load(context); quickInput = on; save(context) }

    fun summary(): String {
        if (!master) return tr("已关闭")
        val on = buildList {
            if (engine) add(tr("引擎建议"))
            if (recent) add(tr("最近访问"))
            if (bookmarks) add(tr("书签"))
            if (quickInput) add(tr("快捷输入"))
        }
        return if (on.isEmpty()) tr("全部关闭") else on.joinToString(" · ")
    }
}

/** 设置 → 浏览 → 搜索建议：通过材质抽象层的 AppBottomSheet 弹出。 */
@Composable
internal fun SearchSuggestionSettingsSheet(
    show: Boolean,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    remember { SearchUiSettings.load(context) }
    AppBottomSheet(
        show = show,
        title = tr("搜索建议"),
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                insideMargin = PaddingValues(0.dp),
            ) {
                AppSwitchPreference(
                    title = tr("搜索建议"),
                    summary = tr("地址栏输入时显示搜索建议、最近访问、书签和快捷输入"),
                    checked = SearchUiSettings.master,
                    onCheckedChange = { SearchUiSettings.setMaster(context, it) },
                )
            }
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 10.dp),
                insideMargin = PaddingValues(0.dp),
            ) {
                AppSwitchPreference(
                    title = tr("引擎建议"),
                    summary = tr("从当前搜索引擎获取补全词"),
                    checked = SearchUiSettings.master && SearchUiSettings.engine,
                    enabled = SearchUiSettings.master,
                    onCheckedChange = { SearchUiSettings.setEngine(context, it) },
                )
                AppSwitchPreference(
                    title = tr("最近访问"),
                    summary = tr("显示匹配当前输入的浏览历史"),
                    checked = SearchUiSettings.master && SearchUiSettings.recent,
                    enabled = SearchUiSettings.master,
                    onCheckedChange = { SearchUiSettings.setRecent(context, it) },
                )
                AppSwitchPreference(
                    title = tr("书签内容"),
                    summary = tr("显示匹配当前输入的书签"),
                    checked = SearchUiSettings.master && SearchUiSettings.bookmarks,
                    enabled = SearchUiSettings.master,
                    onCheckedChange = { SearchUiSettings.setBookmarks(context, it) },
                )
                AppSwitchPreference(
                    title = tr("快捷输入"),
                    summary = tr("地址栏上方的 https://、www.、.com、.cn、/、?、. 玻璃胶囊"),
                    checked = SearchUiSettings.master && SearchUiSettings.quickInput,
                    enabled = SearchUiSettings.master,
                    onCheckedChange = { SearchUiSettings.setQuickInput(context, it) },
                )
            }
        }
    }
}
