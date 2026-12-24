/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui


import com.rosenii.mafari.browser.BrowserTab
import com.rosenii.mafari.browser.LoginPrompt
import com.rosenii.mafari.browser.ScriptMenuCommand
import android.net.Uri

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect


/**
 * BrowserScreen 的共享界面状态（弹层 / 对话框 / 文件选择 / 脚本菜单等）。
 * 原先是 BrowserScreen 里的一长串局部 `var x by remember { mutableStateOf(..) }`；
 * 抽成一个类后，拆出去的各个 composable 可以直接以它为 receiver 读写，不必逐个传 getter / setter。
 * BrowserScreen 里用 `var x by ui::x` 继续按原名访问，既有代码不用改。
 */
internal class BrowserUiState {
    // 首次打开：询问是否设为系统默认浏览器。无论选了设置、取消还是点外面关掉都只问这一次；已经是默认就不问
    var showDefaultBrowserPrompt by mutableStateOf(false)
    var sheet by mutableStateOf(Sheet.None)
    var linkUrl by mutableStateOf("")
    var imageUrl by mutableStateOf("")
    /** 长按的图片所在的链接；不在链接里为空串 */
    var imageLinkUrl by mutableStateOf("")
    var imageLinkText by mutableStateOf("")
    var elementHit by mutableStateOf<BrowserTab.ElementHit?>(null)
    var address by mutableStateOf("")
    var editing by mutableStateOf(false)
    /** 首页下拉呼出搜索页的跟手进度（0..1），由 HomeScreen 的嵌套滚动驱动；editing 为 true 后以全屏搜索页为准 */
    var searchPullProgress by mutableFloatStateOf(0f)
    /** 地址栏输入时点左侧搜索引擎图标弹出的快捷切换菜单（用抽象的 AppGlassMenu 画在 BrowserScreen 里）：是否显示 + 图标在根坐标里的位置 */
    var engineMenuShow by mutableStateOf(false)
    var engineMenuAnchor by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var barHidden by mutableStateOf(false)
    /** 固定（停靠）导航栏：页面是否已深入栏下（滑动中为 true；回到页面顶部 / 底部恢复为 false），判定见 [BarOverlap] */
    var barOverlap by mutableStateOf(false)
    /** 悬浮三段式导航栏：页面向下滑动后缩成只显示标题的小胶囊（上滑 / 回到顶部 / 点它恢复）；其他样式恒为 false */
    var barCompact by mutableStateOf(false)
    /** 栏是用户在栏上主动下滑隐藏的（不是滚动自动隐藏）：此时只有系统返回手势能呼出，滚动 / 反向拖动都不再唤出（见 BAR_LEGACY_RECALL） */
    var barUserHidden by mutableStateOf(false)
    /** 页面滚动位置是否在顶部（离开阈值 12px、回到阈值 6px 的滞后判定，或没有页面，见 StatusInsetPolicy.atTop）：状态栏拉伸取样只在这个状态下使用 */
    var pageAtTop by mutableStateOf(true)
    var favEditing by mutableStateOf(false)
    var groupEditing by mutableStateOf(false)
    var quickEditing by mutableStateOf(false)
    var showQuickPicker by mutableStateOf(false)
    var showGroupPicker by mutableStateOf(false)
    // 书签分组弹窗：显示开关与路径 / 锚点分开存，关闭动画期间内容不会突然消失
    var showGroupPopup by mutableStateOf(false)
    var groupPopupPath by mutableStateOf("")
    var groupPopupAnchor by mutableStateOf(Rect.Zero)
    var showFavEditor by mutableStateOf(false)
    var showBookmarkCreate by mutableStateOf(false)
    var bookmarkPrefillName by mutableStateOf("")
    var bookmarkPrefillUrl by mutableStateOf("")
    var pendingScript by mutableStateOf<String?>(null)
    var scriptSheetShow by mutableStateOf(false)
    var translateSheetShow by mutableStateOf(false)
    /** 朗读 / 语音引擎面板（网页态「更多 → 朗读」和阅读模式悬浮按钮共用） */
    var speechSheetShow by mutableStateOf(false)
    var geckoExtSheetShow by mutableStateOf(false)
    var webViewExtSheetShow by mutableStateOf(false)
    var requestSheetShow by mutableStateOf(false)
    // 嗅探到网页视频时的提示（见 SniffDialog）
    var sniffDialogShow by mutableStateOf(false)
    /** 「发现视频」弹窗右上角「重新嗅探」：每点一次 +1，触发 YouTube 重新解析 + 页面脚本重扫；[sniffBusy] 期间按钮转圈 */
    var sniffRescanTick by mutableIntStateOf(0)
    var sniffBusy by mutableStateOf(false)
    /** YouTube 解析（页内 / 原生）进行中 */
    var sniffYtBusy by mutableStateOf(false)
    var scriptMenuItems by mutableStateOf<List<ScriptMenuCommand>>(emptyList())
    var runningScripts by mutableStateOf<List<RunningScript>>(emptyList())
    // 脚本菜单副标题里的运行环境（隔离世界 / 页面内）
    var scriptBridgeMode by mutableStateOf(com.rosenii.mafari.script.ScriptBridgeMode.ISOLATED)
    // 菜单面板右上角蓝标：当前页面运行的脚本数
    var scriptRunCount by mutableIntStateOf(0)
    // 菜单「同步」进行中：图标变主题色、文字变「同步中」，防止重复点击
    // 地址栏左侧脚本图标：当前标签页面运行的脚本数（加载完成后查询，见下方 LaunchedEffect）
    var addressScriptCount by mutableIntStateOf(0)
    var pendingDownload by mutableStateOf<DownloadRequest?>(null)
    var showFind by mutableStateOf(false)
    var editingFavIndex by mutableStateOf(-1)
    // 离场动画期间保留最近一次打开的弹层内容
    var lastActiveSheet by mutableStateOf(Sheet.None)
    // 弹层从打开到离场动画结束的整段时间为 true：期间把（主页）整页冻结成一张纹理
    var sheetHostActive by mutableStateOf(false)
    var showClearTabsConfirm by mutableStateOf(false)
    // 长按「来自其他设备的标签页」框弹出的「不再显示 / 清空标签页」
    var showSyncedTabsMenu by mutableStateOf(false)
    var showShareDialog by mutableStateOf(false)
    // 标签列表当前栏：0 = 标签页，1 = 无痕浏览页
    var tabsPage by mutableIntStateOf(0)
    // 文件选择 + 视频全屏 + 网页权限询问
    var fileChooserChoice by mutableStateOf<FileChooserChoice?>(null)
    var customView by mutableStateOf<android.view.View?>(null)
    var cameraOutputUri by mutableStateOf<Uri?>(null)
    var webPermPrompt by mutableStateOf<WebPermPrompt?>(null)
    var loginPrompt by mutableStateOf<LoginPrompt?>(null)
    var androidPermDone by mutableStateOf<(() -> Unit)?>(null)
    // 启动自动检查更新：每个进程只查一次；有新版本且未被忽略时弹底部提示
    var updateRelease by mutableStateOf<AppRelease?>(null)
    var lastUpdateRelease by mutableStateOf<AppRelease?>(null)
}
