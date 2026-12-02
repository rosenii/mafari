/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.books.ui

import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.DropdownEntry
import dev.dsh.miuixbrowser.ui.*
import dev.dsh.miuixbrowser.browser.ShortcutHelper
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets

import android.graphics.Bitmap
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import dev.dsh.miuixbrowser.books.data.Book
import dev.dsh.miuixbrowser.data.AppSettings
import dev.dsh.miuixbrowser.books.data.BookCategory
import dev.dsh.miuixbrowser.books.data.BookFeed
import dev.dsh.miuixbrowser.books.data.BookFeedImport
import dev.dsh.miuixbrowser.books.data.BookImportInbox
import dev.dsh.miuixbrowser.books.data.FeedBook
import dev.dsh.miuixbrowser.books.data.FeedStore
import dev.dsh.miuixbrowser.books.data.LoadedFeed
import dev.dsh.miuixbrowser.books.data.SavedFeed
import dev.dsh.miuixbrowser.books.data.legado.LegadoRssArticle
import dev.dsh.miuixbrowser.books.data.legado.LegadoRssSource
import dev.dsh.miuixbrowser.books.data.legado.LegadoRssStore
import dev.dsh.miuixbrowser.books.data.legado.LegadoSource
import dev.dsh.miuixbrowser.books.data.legado.LegadoSourceStore
import dev.dsh.miuixbrowser.books.data.BookSort
import dev.dsh.miuixbrowser.books.data.BookShelf
import dev.dsh.miuixbrowser.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import dev.dsh.miuixbrowser.ui.AppIcons
import top.yukonga.miuix.kmp.icon.MiuixIcons
import dev.dsh.miuixbrowser.ui.menuIcon
import top.yukonga.miuix.kmp.icon.symbol.AddFolder
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Rename
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.symbol.toImageVector

/** 封面比例（宽 : 高 = 3 : 4）。 */
private const val COVER_RATIO = 0.75f

/** 列表模式下封面宽度；高度按 3:4 算出，右侧文字区和它等高。 */
private val LIST_COVER_WIDTH = 72.dp

/** 解码好的封面的小缓存（按 书 id + 封面修订号），滚动回来时不用再读盘。 */
private val coverCache = android.util.LruCache<String, ImageBitmap>(32)

/** 排序图标：三条逐渐变短的横线（miuix 图标库里没有现成的排序图标）。 */
private val SortIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Sort",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 6f); horizontalLineTo(21f); verticalLineTo(8f); horizontalLineTo(3f); close()
            moveTo(3f, 11f); horizontalLineTo(15f); verticalLineTo(13f); horizontalLineTo(3f); close()
            moveTo(3f, 16f); horizontalLineTo(9f); verticalLineTo(18f); horizontalLineTo(3f); close()
        }
    }.build()
}

private fun sortLabel(sort: BookSort): String = when (sort) {
    BookSort.ADDED -> tr("添加时间")
    BookSort.TITLE -> tr("书名")
    BookSort.AUTHOR -> tr("作者")
    BookSort.PROGRESS -> tr("阅读进度")
}

/**
 * 设置 → 浏览 → 书架。
 *
 * 复用其他二级页面的框架（玻璃大标题顶栏 + 右上角按钮）。顶栏三个按钮：搜索（写法同历史页：顶栏下方展开输入框，按书名 / 作者过滤）、
 * 排序（添加时间 / 书名 / 作者 / 阅读进度，升降序）、更多（选择 / 网格 / 列表 / 创建分组 / 导入）。
 * 网格 / 列表和排序方式存在 [AppSettings]（与阅读器排版同一套 SharedPreferences）。分组用顶栏下方一行可横滑的标签切换；
 * 「选择」进入多选，底部「移动到分组 / 删除」；长按封面（非选择模式）弹出编辑窗口。「从订阅源导入」读取通用 JSON 小说订阅源（链接或本地文件，弹窗与脚本页共用），勾选后下载入架。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookshelfScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenBook: (String) -> Unit = {},
    blurEnabled: Boolean = true,
) {
    val context = LocalContext.current
    val legalPrefs = remember { context.getSharedPreferences("bookshelf_legal", android.content.Context.MODE_PRIVATE) }
    var legalAccepted by remember { mutableStateOf(legalPrefs.getBoolean("accepted_v1", false)) }
    if (!legalAccepted) {
        BookshelfLegalNotice(
            onBack = onBack,
            onAccept = {
                legalPrefs.edit().putBoolean("accepted_v1", true).apply()
                legalAccepted = true
            },
        )
        return
    }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val liquid = if (glass) liquidBackdrop else null
    val bd = if (glass) backdrop else null
    val scrollBehavior = MiuixScrollBehavior()
    val topScrolled = rememberTopBarScrolled(scrollBehavior)

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BookShelf.load(context)
            FeedStore.load(context)
            LegadoSourceStore.load(context)
        }
        loaded = true
    }
    val books = BookShelf.books
    val categories = BookShelf.categories

    // 搜索：写法同历史页（searching 开关 + query，输入框放顶栏 bottomContent）
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    // 当前分组（null = 全部）；分组被删掉后自动回到「全部」
    var currentCategory by remember { mutableStateOf<String?>(null) }
    val activeCategory = currentCategory?.takeIf { id -> categories.any { it.id == id } }

    val grid = settings.bookshelfGrid
    val sort = settings.bookshelfSort
    val desc = settings.bookshelfSortDesc

    val shown = remember(books, query, activeCategory, sort, desc) {
        BookShelf.visible(books, query, activeCategory, sort, desc)
    }

    // 多选
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 只算还在书架里的（被别处删掉的书不再计数）
    val selectedIds = remember(selected, books) {
        val alive = books.mapTo(HashSet()) { it.id }
        selected.filterTo(HashSet()) { it in alive }
    }
    val allSelected = shown.isNotEmpty() && shown.all { it.id in selectedIds }
    fun exitSelect() { selecting = false; selected = emptySet() }
    fun toggle(id: String) { selected = if (id in selected) selected - id else selected + id }
    BackHandler(enabled = selecting) { exitSelect() }

    // 排序菜单（级联）：网格 / 列表；「按 xxx 排序」→ 排序依据；升序 / 降序。选中项带 ✓，点叶子项后菜单自动收起
    val sortEntries = listOf(
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = tr("网格"), selected = grid,
                    icon = menuIcon(MiuixIcons.Symbol.GridView.toImageVector()),
                    onClick = { settings.updateBookshelfGrid(true) },
                ),
                DropdownItem(
                    text = tr("列表"), selected = !grid,
                    icon = menuIcon(MiuixIcons.Symbol.ListView.toImageVector()),
                    onClick = { settings.updateBookshelfGrid(false) },
                ),
            ),
        ),
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = tr("按{0}排序", sortLabel(sort)),
                    icon = menuIcon(MiuixIcons.Symbol.Sort1.toImageVector()),
                    children = BookSort.entries.map { opt ->
                        DropdownItem(text = sortLabel(opt), selected = opt == sort, onClick = { settings.updateBookshelfSort(opt, desc) })
                    },
                ),
            ),
        ),
        DropdownEntry(
            listOf(
                DropdownItem(
                    text = tr("升序"), selected = !desc,
                    icon = menuIcon(MiuixIcons.Symbol.ArrowDown.toImageVector(), rotation = 180f),
                    onClick = { settings.updateBookshelfSort(sort, false) },
                ),
                DropdownItem(
                    text = tr("降序"), selected = desc,
                    icon = menuIcon(MiuixIcons.Symbol.ArrowDown.toImageVector()),
                    onClick = { settings.updateBookshelfSort(sort, true) },
                ),
            ),
        ),
    )
    var importing by remember { mutableStateOf(false) }

    // 从订阅源导入：输入弹窗 → 解析出的书目（勾选）→ 逐本下载（带进度、可取消）
    var feedDialog by remember { mutableStateOf(false) }
    var feedLoading by remember { mutableStateOf(false) }
    var feedPick by remember { mutableStateOf<BookFeed?>(null) }
    var feedPickShow by remember { mutableStateOf(false) }
    var feedSel by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var feedRunning by remember { mutableStateOf(false) }
    var feedProgress by remember { mutableStateOf("") }
    var feedJob by remember { mutableStateOf<Job?>(null) }
    // Legado 书源：导入书源文件后在这个弹窗里搜索 / 发现、勾选、下载
    var legadoShow by remember { mutableStateOf(false) }
    /** 打开书源弹窗时要默认选中的书源地址（从订阅源管理里点进来的） */
    var legadoFocus by remember { mutableStateOf<String?>(null) }
    // Legado 订阅源（RSS / JSON / 网页）：文章列表、勾选后逐篇取正文入架
    var rssShow by remember { mutableStateOf(false) }
    var rssFocus by remember { mutableStateOf<String?>(null) }
    // 订阅源管理：通用订阅源的刷新 / 删除，Legado 书源的启停 / 删除
    var feedMgrShow by remember { mutableStateOf(false) }
    var feedMgrTab by remember { mutableStateOf(0) }
    var refreshingFeedId by remember { mutableStateOf<String?>(null) }
    var deleteFeed by remember { mutableStateOf<SavedFeed?>(null) }
    var deleteSource by remember { mutableStateOf<LegadoSource?>(null) }
    // 书源订阅分组（同语音引擎订阅）：展开状态 / 正在更新 / 长按编辑 / 删除确认
    val srcGroupOpen = remember { mutableStateMapOf<String, Boolean>() }
    val updatingSubs = remember { mutableStateMapOf<String, Boolean>() }
    var editSubKey by remember { mutableStateOf<String?>(null) }
    var editSubName by remember { mutableStateOf("") }
    var editSubUrl by remember { mutableStateOf("") }
    var deleteSub by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteRss by remember { mutableStateOf<LegadoRssSource?>(null) }
    val savedFeeds = FeedStore.feeds
    val legadoSources = LegadoSourceStore.sources
    val rssSources: List<LegadoRssSource> = emptyList()
    val shelfKeys = remember(books) { books.mapTo(HashSet()) { it.title.trim() to it.author.trim() } }

    // 编辑窗口 / 删除确认：书和显示状态分开存，关闭动画期间内容不会突然消失
    var editBook by remember { mutableStateOf<Book?>(null) }
    var editShow by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf("") }
    var editAuthor by remember { mutableStateOf("") }
    var pendingCover by remember { mutableStateOf<Bitmap?>(null) }
    var confirmShow by remember { mutableStateOf(false) }

    // 分组：创建 / 重命名共用一个输入窗口；移动、批量删除、删分组各一个窗口
    var nameShow by remember { mutableStateOf(false) }
    var nameRename by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf("") }
    var moveAfterCreate by remember { mutableStateOf(false) }
    var moveShow by remember { mutableStateOf(false) }
    var deleteManyShow by remember { mutableStateOf(false) }
    var deleteCatShow by remember { mutableStateOf(false) }
    val activeCategoryName = categories.firstOrNull { it.id == activeCategory }?.name.orEmpty()

    fun submitName() {
        val text = nameText
        val renameId = activeCategory
        val rename = nameRename
        val ids = selectedIds.toSet()
        val moving = moveAfterCreate
        scope.launch {
            if (rename) {
                val ok = renameId != null && withContext(Dispatchers.IO) { BookShelf.renameCategory(context, renameId, text) }
                if (ok) nameShow = false else toast(tr("分组名不能为空，也不能与已有分组重名"))
            } else {
                val c = withContext(Dispatchers.IO) { BookShelf.createCategory(context, text) }
                if (c == null) {
                    toast(tr("分组名不能为空，也不能与已有分组重名"))
                } else {
                    nameShow = false
                    if (moving) {
                        withContext(Dispatchers.IO) { BookShelf.setCategory(context, ids, c.id) }
                        moveAfterCreate = false
                        exitSelect()
                        toast(tr("已移入「{0}」", c.name))
                    } else {
                        currentCategory = c.id
                    }
                }
            }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { BookShelf.importUris(context, uris) }
            importing = false
            toast(
                when {
                    r.added > 0 && r.skipped == 0 -> tr("已导入 {0} 本", r.added)
                    r.added > 0 -> tr("已导入 {0} 本，{1} 个文件无法导入（仅支持 TXT / EPUB）", r.added, r.skipped)
                    else -> tr("无法导入所选文件（仅支持 TXT / EPUB）")
                },
            )
        }
    }

    /** 取订阅源并解析（[load] 在 IO 线程跑）；成功后保存订阅并弹出书目勾选窗，已在书架的书默认不勾。 */
    fun loadFeed(remoteUrl: String?, fileName: String? = null, load: () -> LoadedFeed) {
        if (feedLoading) return
        feedLoading = true
        if (remoteUrl != null) toast(tr("正在下载…"))
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(load) }
            feedLoading = false
            r.onSuccess { lf ->
                val f = lf.feed
                if (f.sources.isNotEmpty()) {
                    // Legado 书源文件没有现成的书目：保存书源，直接打开搜索 / 发现
                    // 记下来自哪份订阅（链接 / 文件），书源管理里按订阅分组、可更新
                    val subKey = when {
                        remoteUrl != null -> "url:" + remoteUrl.trim()
                        fileName != null -> "file:$fileName"
                        else -> ""
                    }
                    val subName = when {
                        remoteUrl != null -> remoteUrl.trim().substringAfter("://").trimEnd('/').take(60)
                        else -> fileName.orEmpty()
                    }
                    val added = runCatching { withContext(Dispatchers.IO) { LegadoSourceStore.add(context, f.sources, subKey, subName) } }
                        .onFailure { toast(tr("保存书源失败：{0}", it.message.orEmpty())) }
                        .getOrDefault(0)
                    toast(tr("已导入 {0} 个书源（新增 {1} 个）", f.sources.size, added))
                    legadoFocus = f.sources.firstOrNull()?.url
                    legadoShow = true
                    return@onSuccess
                }
                // 通用订阅源保存下来，下次不用再找链接
                runCatching { withContext(Dispatchers.IO) { FeedStore.add(context, lf, remoteUrl) } }
                    .onFailure { toast(tr("保存订阅源失败：{0}", it.message.orEmpty())) }
                feedPick = f
                feedSel = f.books.indices.filter { (f.books[it].title.trim() to f.books[it].author.trim()) !in shelfKeys }.toSet()
                feedPickShow = true
            }.onFailure { toast(it.message ?: tr("下载失败，检查链接")) }
        }
    }

    fun openSavedFeed(feed: SavedFeed) {
        feedMgrShow = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { FeedStore.read(context, feed.id) } }
            r.onSuccess { f ->
                feedPick = f
                feedSel = f.books.indices.filter { (f.books[it].title.trim() to f.books[it].author.trim()) !in shelfKeys }.toSet()
                feedPickShow = true
            }.onFailure { toast(it.message ?: tr("读取订阅源失败，请重新导入")) }
        }
    }

    fun refreshSavedFeed(feed: SavedFeed) {
        val url = feed.url ?: return
        if (refreshingFeedId != null) return
        refreshingFeedId = feed.id
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { BookFeedImport.loadFromUrl(url) }.mapCatching { lf ->
                    require(lf.feed.sources.isEmpty()) { tr("这个地址是书源，请从「书源」里重新导入") }
                    FeedStore.refresh(context, feed.id, lf) ?: error(tr("订阅源已被删除"))
                    lf.feed
                }
            }
            refreshingFeedId = null
            r.onSuccess { f ->
                feedPick = f
                feedSel = f.books.indices.filter { (f.books[it].title.trim() to f.books[it].author.trim()) !in shelfKeys }.toSet()
                feedMgrShow = false
                feedPickShow = true
                toast(tr("已刷新，共 {0} 本", f.books.size))
            }.onFailure { toast(it.message ?: tr("刷新失败，检查链接")) }
        }
    }

    // 网页上截下的「一键导入到开源阅读」链接：书架加载好后取走，按订阅地址导入（书源 / 订阅源 / 书目通用）
    val inboxRequest = BookImportInbox.pending
    LaunchedEffect(inboxRequest, loaded, feedLoading) {
        if (inboxRequest != null && loaded && !feedLoading) {
            BookImportInbox.pending = null
            loadFeed(remoteUrl = inboxRequest.url) { BookFeedImport.loadFromUrl(inboxRequest.url) }
        }
    }

    val feedFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "file"
        loadFeed(remoteUrl = null, fileName = name) { BookFeedImport.loadFromUri(context, uri) }
    }

    /** 更新书源订阅：URL 订阅按原地址重新拉取（同订阅只更新 / 新增书源）；本地文件导入的没有来源可拉。 */
    fun updateSourceSub(key: String, currentName: String = "") {
        if (!key.startsWith("url:")) {
            toast(tr("本地文件导入的书源订阅无法在线更新，请重新导入"))
            return
        }
        if (updatingSubs[key] == true) return
        updatingSubs[key] = true
        val url = key.removePrefix("url:")
        val name = currentName.trim().ifBlank {
            LegadoSourceStore.subs.values.firstOrNull { it.key == key }?.name.orEmpty()
        }
        toast(tr("正在更新书源订阅…"))
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val lf = BookFeedImport.loadFromUrl(url)
                    require(lf.feed.sources.isNotEmpty()) { tr("这个地址里没有书源") }
                    lf.feed.sources.size to LegadoSourceStore.add(context, lf.feed.sources, key, name)
                }
            }
            updatingSubs.remove(key)
            r.onSuccess { (n, added) -> toast(tr("已更新 {0} 个书源（新增 {1} 个）", n, added)) }
                .onFailure { toast(it.message ?: tr("更新失败，检查链接")) }
        }
    }

    /** 逐本下载入架；可取消，取消后已入架的保留。 */
    fun startFeedImport(picks: List<FeedBook>) {
        feedPickShow = false
        feedProgress = ""
        feedRunning = true
        importing = true
        feedJob = scope.launch {
            var ok = 0
            var fail = 0
            var lastErr: String? = null
            var cancelled = false
            try {
                for ((i, b) in picks.withIndex()) {
                    feedProgress = tr("《{0}》（{1}/{2}）", b.title, i + 1, picks.size)
                    val r = BookFeedImport.importBook(context, b) { done, total ->
                        feedProgress = tr("《{0}》（{1}/{2}）· 章节 {3}/{4}", b.title, i + 1, picks.size, done, total)
                    }
                    val err = r.exceptionOrNull()
                    if (err is CancellationException) throw err
                    if (err == null) ok++ else { fail++; lastErr = err.message }
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                feedRunning = false
                importing = false
                feedJob = null
                toast(
                    when {
                        cancelled -> tr("已取消，已导入 {0} 本", ok)
                        fail == 0 -> tr("已导入 {0} 本", ok)
                        ok == 0 -> tr("导入失败：{0}", lastErr.orEmpty())
                        else -> tr("已导入 {0} 本，{1} 本失败：{2}", ok, fail, lastErr.orEmpty())
                    },
                )
            }
        }
    }

    /** Legado 订阅源文章：逐篇取正文入架；可取消，取消后已入架的保留。 */
    fun startRssImport(source: LegadoRssSource, picks: List<LegadoRssArticle>) {
        rssShow = false
        feedProgress = ""
        feedRunning = true
        importing = true
        feedJob = scope.launch {
            var ok = 0
            var fail = 0
            var sourceCount = 0
            var lastErr: String? = null
            var cancelled = false
            try {
                for ((i, a) in picks.withIndex()) {
                    feedProgress = tr("《{0}》（{1}/{2}）", a.title, i + 1, picks.size)
                    // 书源索引：链接是 .json 书源文件时直接并入书源库，而不是当成文章正文
                    val isBookSourceLink = source.ruleContent.isNullOrBlank() &&
                        (a.link.endsWith(".json", true) || a.link.contains("/sources/"))
                    if (isBookSourceLink) {
                        val r = runCatching { BookFeedImport.importRssBookSource(context, a.link) }
                        val err = r.exceptionOrNull()
                        if (err is CancellationException) throw err
                        if (err == null) { ok++; sourceCount += r.getOrDefault(0) } else { fail++; lastErr = err.message }
                    } else {
                        val r = BookFeedImport.importRssArticle(context, source, a)
                        val err = r.exceptionOrNull()
                        if (err is CancellationException) throw err
                        if (err == null) ok++ else { fail++; lastErr = err.message }
                    }
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                feedRunning = false
                importing = false
                feedJob = null
                toast(
                    when {
                        cancelled -> tr("已取消，已导入 {0} 项", ok)
                        fail == 0 && sourceCount > 0 -> tr("已导入 {0} 个书源", sourceCount)
                        fail == 0 -> tr("已导入 {0} 篇", ok)
                        ok == 0 -> tr("导入失败：{0}", lastErr.orEmpty())
                        else -> tr("已导入 {0} 项，{1} 项失败：{2}", ok, fail, lastErr.orEmpty())
                    },
                )
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { BookShelf.decodeCoverFromUri(context, uri) }
            if (bmp == null) toast(tr("无法读取这张图片")) else pendingCover = bmp
        }
    }

    // 点按 / 长按：选择模式下都是勾选；否则点按打开、长按编辑
    fun onBookClick(book: Book) { if (selecting) toggle(book.id) else onOpenBook(book.id) }
    fun onBookLongClick(book: Book) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (selecting) {
            toggle(book.id)
        } else {
            editBook = book
            editTitle = book.title
            editAuthor = book.author
            pendingCover = null
            editShow = true
        }
    }

    CompositionLocalProvider(LocalLiquidBackdrop provides liquid) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    PageGlassTopBar(
                        title = if (selecting) tr("已选 {0} 本", selectedIds.size) else tr("书架"),
                        backdrop = backdrop,
                        glass = glass,
                        scrollBehavior = scrollBehavior,
                        onBack = { if (selecting) exitSelect() else onBack() },
                        backButton = {
                            LiquidGlassBackButton(
                                backdrop = liquid,
                                surfaceVisible = topScrolled,
                                onClick = { if (selecting) exitSelect() else onBack() },
                            )
                        },
                        actions = {
                            if (selecting) {
                                AppTextButton(
                                    text = if (allSelected) tr("取消全选") else tr("全选"),
                                    onClick = {
                                        val ids = shown.map { it.id }
                                        selected = if (allSelected) selected - ids.toSet() else selected + ids
                                    },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            } else {
                                LiquidGlassButton(
                                    onClick = {
                                        searching = !searching
                                        if (!searching) query = ""
                                    },
                                    backdrop = liquid,
                                    surfaceVisible = topScrolled,
                                    modifier = Modifier.padding(end = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                        contentDescription = tr("搜索"),
                                        modifier = Modifier.size(22.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                // 排序：级联菜单（抽象层的 AppIconCascadingMenu）——「按 xxx 排序」是子菜单触发行，点开后在原地展开排序依据
                                AppIconCascadingMenu(
                                    entries = sortEntries,
                                    liquid = liquid,
                                    backdrop = bd,
                                    surfaceVisible = topScrolled,
                                    modifier = Modifier.padding(end = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = SortIcon,
                                        contentDescription = tr("排序"),
                                        modifier = Modifier.size(22.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                AppIconCascadingMenu(
                                    entries = listOf(
                    DropdownEntry(
                        buildList {
                            add(DropdownItem(
                                text = tr("选择"),
                                icon = menuIcon(MiuixIcons.Symbol.SelectAll.toImageVector()),
                                enabled = books.isNotEmpty(),
                                onClick = {
                                                                        selected = emptySet()
                                    selecting = true
                                },
                            ))
                            add(DropdownItem(
                                text = tr("创建分组"),
                                icon = menuIcon(MiuixIcons.Symbol.AddFolder.toImageVector()),
                                onClick = {
                                                                        moveAfterCreate = false
                                    nameRename = false
                                    nameText = ""
                                    nameShow = true
                                },
                            ))
                            if (activeCategory != null) {
                                add(DropdownItem(
                                    text = tr("重命名当前分组"),
                                    icon = menuIcon(MiuixIcons.Symbol.Rename.toImageVector()),
                                    onClick = {
                                                                                nameRename = true
                                        nameText = activeCategoryName
                                        nameShow = true
                                    },
                                ))
                                add(DropdownItem(
                                    text = tr("删除当前分组"),
                                    icon = menuIcon(MiuixIcons.Symbol.Delete.toImageVector()),
                                    onClick = {
                                                                                deleteCatShow = true
                                    },
                                ))
                            }
                            add(DropdownItem(
                                text = tr("订阅源"),
                                icon = menuIcon(MiuixIcons.Symbol.Link.toImageVector()),
                                enabled = !importing && !feedLoading,
                                onClick = {
                                                                        feedMgrShow = true
                                },
                            ))
                            if (legadoSources.any { it.enabled }) {
                                add(DropdownItem(
                                    text = tr("书源搜索 / 发现"),
                                    icon = menuIcon(MiuixIcons.Symbol.Search.toImageVector()),
                                    enabled = !importing && !feedLoading,
                                    onClick = {
                                                                                legadoFocus = null
                                        legadoShow = true
                                    },
                                ))
                            }
                            add(DropdownItem(
                                text = tr("添加书架至桌面"),
                                icon = menuIcon(MiuixIcons.Symbol.HomeScreen.toImageVector()),
                                onClick = { ShortcutHelper.addBookshelfToDesktop(context, scope) },
                            ))
                            add(DropdownItem(
                                text = if (importing) tr("正在导入…") else tr("从本地导入"),
                                icon = menuIcon(MiuixIcons.Symbol.Import.toImageVector()),
                                enabled = !importing,
                                onClick = {
                                                                        importPicker.launch(arrayOf("text/plain", "application/epub+zip", "*/*"))
                                },
                            ))
                        },
                    ),
                ),
                                    liquid = liquid,
                                    backdrop = bd,
                                    surfaceVisible = topScrolled,
                                    modifier = Modifier.padding(end = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                        contentDescription = tr("更多"),
                                        modifier = Modifier.size(22.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                        bottomContent = {
                            Column {
                                if (searching) {
                                    TextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        label = tr("搜索书名或作者"),
                                        singleLine = true,
                                    )
                                }
                                if (categories.isNotEmpty()) {
                                    CategoryChips(
                                        categories = categories,
                                        selectedId = activeCategory,
                                        onSelect = { currentCategory = it },
                                    )
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                val listPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    // 选择模式下底部有操作栏，多留一截不挡住最后一行
                    bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                        (if (selecting) 72.dp else 0.dp),
                )
                val contentModifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .kyantLayerBackdrop(liquidBackdrop)
                    .scrollEndHaptic()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .pageBackground()
                val emptyHint: String? = when {
                    !loaded -> null
                    books.isEmpty() -> tr("书架是空的。点右上角「更多」→「从本地导入」添加 TXT / EPUB 小说，或在「订阅源」里按书源搜索。")
                    shown.isEmpty() && query.isNotBlank() -> tr("没有找到相关书籍")
                    shown.isEmpty() && activeCategory != null ->
                        tr("这个分组里还没有书。点右上角「更多」→「选择」勾选书籍，再「移动到分组」。")
                    else -> null
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (grid) {
                        LazyVerticalGrid(
                            // 一行固定 3 本（封面 3:4，随屏宽缩放）
                            columns = GridCells.Fixed(3),
                            modifier = contentModifier,
                            contentPadding = listPadding,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (emptyHint != null) {
                                item(span = { GridItemSpan(maxLineSpan) }) { EmptyHint(emptyHint) }
                            }
                            items(shown, key = { it.id }) { book ->
                                BookItem(
                                    book = book,
                                    selecting = selecting,
                                    checked = book.id in selectedIds,
                                    onClick = { onBookClick(book) },
                                    onLongClick = { onBookLongClick(book) },
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = contentModifier,
                            contentPadding = listPadding,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (emptyHint != null) item { EmptyHint(emptyHint) }
                            items(shown, key = { it.id }) { book ->
                                BookRow(
                                    book = book,
                                    selecting = selecting,
                                    checked = book.id in selectedIds,
                                    onClick = { onBookClick(book) },
                                    onLongClick = { onBookLongClick(book) },
                                )
                            }
                        }
                    }

                    // 选择模式的底部操作栏：移动到分组 / 删除
                    if (selecting) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LiquidGlassPillButton(
                                text = tr("移动到分组"),
                                onClick = { moveShow = true },
                                backdrop = liquid,
                                modifier = Modifier.weight(1f),
                                enabled = selectedIds.isNotEmpty(),
                            )
                            LiquidGlassPillButton(
                                text = tr("删除"),
                                onClick = { deleteManyShow = true },
                                backdrop = liquid,
                                modifier = Modifier.weight(1f),
                                enabled = selectedIds.isNotEmpty(),
                                role = LiquidRole.Destructive,
                            )
                        }
                    }
                }

                // 弹窗 / sheet 必须放在 Scaffold 的内容里：miuix 的 Overlay 弹层由 Scaffold 的弹层宿主渲染，放在 Scaffold 外面会一直不显示
                // ---- 编辑窗口：左下角删除、右下角保存（删除先弹确认框，此时编辑窗口先收起）
                AppGlassDialog(
                    show = editShow && !confirmShow,
                    title = tr("编辑书籍"),
                    backdrop = bd,
                    onDismissRequest = { editShow = false },
                ) {
                    val b = editBook
                    if (b != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(130.dp)
                                    .aspectRatio(COVER_RATIO)
                                    .squircleClip(12.dp)
                                    .clickable { coverPicker.launch(arrayOf("image/*")) },
                            ) {
                                BookCover(book = b, override = pendingCover, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(12.dp))
                            TextField(
                                value = editTitle,
                                onValueChange = { editTitle = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = tr("书名"),
                                singleLine = true,
                            )
                            Spacer(Modifier.height(8.dp))
                            TextField(
                                value = editAuthor,
                                onValueChange = { editAuthor = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = tr("作者"),
                                singleLine = true,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AppDialogButton(
                                    onClick = { confirmShow = true },
                                    modifier = Modifier.weight(1f),
                                    role = GlassDialogButtonRole.Destructive,
                                ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                                AppDialogButton(
                                    onClick = {
                                        val title = editTitle
                                        val author = editAuthor
                                        val cover = pendingCover
                                        editShow = false
                                        scope.launch {
                                            withContext(Dispatchers.IO) { BookShelf.update(context, b.id, title, author = author, newCover = cover) }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    role = GlassDialogButtonRole.Primary,
                                ) { Text(text = tr("保存"), style = MiuixTheme.textStyles.button) }
                            }
                        }
                    }
                }

                // ---- 删除确认
                AppGlassDialog(
                    show = confirmShow,
                    title = tr("删除这本书？"),
                    summary = tr("《{0}》会从书架移除，书的文件和封面也会一并删除，无法恢复。", editBook?.title.orEmpty()),
                    backdrop = bd,
                    onDismissRequest = { confirmShow = false },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { confirmShow = false }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val id = editBook?.id
                                confirmShow = false
                                editShow = false
                                if (id != null) scope.launch { withContext(Dispatchers.IO) { BookShelf.delete(context, id) } }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 批量删除确认（选择模式）
                AppGlassDialog(
                    show = deleteManyShow,
                    title = tr("删除选中的 {0} 本书？", selectedIds.size),
                    summary = tr("书的文件和封面也会一并删除，无法恢复。"),
                    backdrop = bd,
                    onDismissRequest = { deleteManyShow = false },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { deleteManyShow = false }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val ids = selectedIds.toSet()
                                deleteManyShow = false
                                exitSelect()
                                scope.launch { withContext(Dispatchers.IO) { BookShelf.deleteMany(context, ids) } }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 创建 / 重命名分组
                AppGlassDialog(
                    show = nameShow,
                    title = if (nameRename) tr("重命名分组") else tr("创建分组"),
                    backdrop = bd,
                    onDismissRequest = {
                        nameShow = false
                        moveAfterCreate = false
                    },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TextField(
                            value = nameText,
                            onValueChange = { nameText = it.take(20) },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr("分组名称"),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppDialogButton(
                                onClick = {
                                    nameShow = false
                                    moveAfterCreate = false
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(text = tr("取消"), style = MiuixTheme.textStyles.button) }
                            AppDialogButton(
                                onClick = { submitName() },
                                modifier = Modifier.weight(1f),
                                enabled = nameText.isNotBlank(),
                                role = GlassDialogButtonRole.Primary,
                            ) { Text(text = tr("确定"), style = MiuixTheme.textStyles.button) }
                        }
                    }
                }

                // ---- 从订阅源导入：输入链接 / 选本地文件（与脚本页同一个弹窗）
                ImportDialog(
                    show = feedDialog,
                    backdrop = bd,
                    onDismiss = { feedDialog = false },
                    onImport = { url ->
                        feedDialog = false
                        loadFeed(remoteUrl = url) { BookFeedImport.loadFromUrl(url) }
                    },
                    onPickFile = {
                        feedDialog = false
                        feedFilePicker.launch(arrayOf("application/json", "text/*", "application/octet-stream", "*/*"))
                    },
                    title = tr("添加订阅源"),
                    summary = tr("支持 JSON / OPDS 小说订阅源和书源：输入链接或选择本地文件。订阅源会保存下来，之后可随时刷新和重新挑书；书源要先搜索或发现"),
                    urlLabel = tr("订阅源 / 书源地址（http / https）"),
                )

                // ---- 订阅源书目：勾选要导入的书（bottom sheet，底部只保留导入按钮）
                val pickFeed = feedPick
                AppBottomSheet(
                    show = feedPickShow,
                    title = pickFeed?.name?.ifBlank { null } ?: tr("订阅源"),
                    backdrop = bd,
                    onDismissRequest = { feedPickShow = false },
                    scrollContent = true,
                ) {
                    val insets = LocalBottomSheetInsets.current
                    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp)) {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .heightIn(max = 470.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(top = insets.top),
                        ) {
                            if (pickFeed != null) {
                                val total = pickFeed.books.size
                                Text(
                                    text = tr("共 {0} 本，勾选要导入的书（已在书架的默认不选）", total),
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(6.dp))
                                LazyColumn(modifier = Modifier.fillMaxWidth().height(56.dp * minOf(total, 6))) {
                                    items(total) { i ->
                                        val b = pickFeed.books[i]
                                        FeedRow(
                                            title = b.title,
                                            author = b.author,
                                            checked = i in feedSel,
                                            onShelf = (b.title.trim() to b.author.trim()) in shelfKeys,
                                            onClick = { feedSel = if (i in feedSel) feedSel - i else feedSel + i },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                AppTextButton(
                                    text = if (feedSel.size == total) tr("取消全选") else tr("全选"),
                                    onClick = { feedSel = if (feedSel.size == total) emptySet() else (0 until total).toSet() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        AppDialogButton(
                            onClick = {
                                if (pickFeed != null && feedSel.isNotEmpty()) {
                                    startFeedImport(feedSel.sorted().map { pickFeed.books[it] })
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = insets.bottom + 12.dp),
                            enabled = pickFeed != null && feedSel.isNotEmpty(),
                            role = GlassDialogButtonRole.Primary,
                        ) {
                            Text(text = tr("导入 {0} 本", feedSel.size), style = MiuixTheme.textStyles.button)
                        }
                    }
                }

                // ---- Legado 书源：搜索 / 发现
                LegadoBrowseDialog(
                    show = legadoShow,
                    backdrop = bd,
                    sources = legadoSources.filter { it.enabled },
                    shelfKeys = shelfKeys,
                    initialSourceUrl = legadoFocus,
                    onDismiss = { legadoShow = false },
                    onImport = { picks ->
                        legadoShow = false
                        startFeedImport(picks)
                    },
                )

                // ---- Legado 订阅源（RSS / JSON / 网页）：文章列表 → 勾选导入
                // ---- 订阅源管理：通用订阅源（打开 / 刷新 / 删除）+ Legado 书源（启停 / 删除）
                AppBottomSheet(
                    show = feedMgrShow,
                    title = tr("订阅源"),
                    backdrop = bd,
                    onDismissRequest = { feedMgrShow = false },
                    scrollContent = true,
                ) {
                    val insets = LocalBottomSheetInsets.current
                    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 660.dp)) {
                        Text(
                            text = tr("{0} 个订阅源 · {1} 个书源", savedFeeds.size, legadoSources.size),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = insets.top, bottom = 8.dp),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .heightIn(max = 520.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CategoryChip(text = tr("订阅源 {0}", savedFeeds.size), selected = feedMgrTab == 0) { feedMgrTab = 0 }
                            CategoryChip(text = tr("书源 {0}", legadoSources.size), selected = feedMgrTab == 1) { feedMgrTab = 1 }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (feedMgrTab == 0) {
                            if (savedFeeds.isEmpty()) {
                                Text(
                                    text = tr("还没有订阅源。点下方「添加」导入 JSON / OPDS 订阅源或书源。"),
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                )
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxWidth().height(56.dp * minOf(savedFeeds.size, 5))) {
                                    items(savedFeeds, key = { it.id }) { f ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().height(56.dp)
                                                .clickable { openSavedFeed(f) },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = f.name,
                                                    fontSize = 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MiuixTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = listOf(
                                                        f.kind.uppercase(),
                                                        tr("{0} 本", f.bookCount),
                                                        DateFormat.getDateFormat(context).format(Date(f.updatedAt)),
                                                    ).joinToString(" · "),
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                )
                                            }
                                            if (refreshingFeedId == f.id) {
                                                Text(text = tr("刷新中…"), fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                            } else if (f.canRefresh) {
                                                Text(
                                                    text = tr("刷新"),
                                                    fontSize = 13.sp,
                                                    color = MiuixTheme.colorScheme.primary,
                                                    modifier = Modifier.clickable { refreshSavedFeed(f) }.padding(horizontal = 8.dp, vertical = 8.dp),
                                                )
                                            }
                                            Text(
                                                text = tr("删除"),
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.clickable { deleteFeed = f }.padding(horizontal = 6.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (feedMgrTab == 1) {
                            if (legadoSources.isEmpty()) {
                                Text(
                                    text = tr("还没有书源。点下方「添加」导入书源文件或链接。"),
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                )
                            } else {
                                val subsMap = LegadoSourceStore.subs
                                val loose = legadoSources.filter { subsMap[it.url] == null }
                                val grouped = legadoSources.filter { subsMap[it.url] != null }.groupBy { subsMap.getValue(it.url).key }
                                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 64.dp * 5)) {
                                    items(loose, key = { "s:" + it.url }) { src ->
                                        LegadoSourceRow(
                                            src, indent = 0.dp,
                                            onToggle = { on -> scope.launch { withContext(Dispatchers.IO) { LegadoSourceStore.setEnabled(context, src.url, on) } } },
                                            onOpen = { legadoFocus = src.url; feedMgrShow = false; legadoShow = true },
                                            onDelete = { deleteSource = src },
                                        )
                                    }
                                    grouped.forEach { (key, list) ->
                                        val gName = subsMap[list.first().url]?.name.orEmpty().ifBlank { tr("书源订阅") }
                                        val open = srcGroupOpen[key] ?: (grouped.size == 1 && loose.isEmpty())
                                        item(key = "g:$key") {
                                            EngineGroupHeader(
                                                name = gName,
                                                count = list.size,
                                                open = open,
                                                onClick = { srcGroupOpen[key] = !open },
                                                onLongClick = {
                                                    editSubKey = key
                                                    editSubName = gName
                                                    editSubUrl = if (key.startsWith("url:")) key.removePrefix("url:") else ""
                                                },
                                                onUpdate = { updateSourceSub(key, gName) },
                                                updating = updatingSubs[key] == true,
                                            )
                                        }
                                        if (open) {
                                            items(list, key = { "s:" + it.url }) { src ->
                                                LegadoSourceRow(
                                                    src, indent = 16.dp,
                                                    onToggle = { on -> scope.launch { withContext(Dispatchers.IO) { LegadoSourceStore.setEnabled(context, src.url, on) } } },
                                                    onOpen = { legadoFocus = src.url; feedMgrShow = false; legadoShow = true },
                                                    onDelete = { deleteSource = src },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (rssSources.isEmpty()) {
                                Text(
                                    text = tr("还没有订阅源。点下方「添加」导入带 sourceUrl / ruleArticles 的订阅源文件或链接。"),
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                )
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxWidth().height(64.dp * minOf(rssSources.size, 5))) {
                                    items(rssSources, key = { it.url }) { src ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().height(64.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            MiuixSwitch(
                                                checked = src.enabled,
                                                onCheckedChange = { on ->
                                                    scope.launch { withContext(Dispatchers.IO) { LegadoRssStore.setEnabled(context, src.url, on) } }
                                                },
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f).padding(start = 8.dp)
                                                    .clickable {
                                                        rssFocus = src.url
                                                        feedMgrShow = false
                                                        rssShow = true
                                                    },
                                            ) {
                                                Text(
                                                    text = src.name,
                                                    fontSize = 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (src.enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                )
                                                Text(
                                                    text = listOfNotNull(
                                                        src.group.ifBlank { null },
                                                        if (src.canBrowse) tr("可浏览") else null,
                                                        if (!src.enabled) tr("已停用") else null,
                                                    ).joinToString(" · ").ifBlank { src.url },
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                )
                                            }
                                            Text(
                                                text = tr("删除"),
                                                fontSize = 13.sp,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.clickable { deleteRss = src }.padding(horizontal = 6.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                        }
                        AppDialogButton(
                            onClick = {
                                feedMgrShow = false
                                feedDialog = true
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = insets.bottom + 12.dp),
                            role = GlassDialogButtonRole.Primary,
                        ) { Text(text = tr("添加"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 删除订阅源确认
                AppGlassDialog(
                    show = deleteFeed != null,
                    title = tr("删除这个订阅源？"),
                    summary = deleteFeed?.let { tr("「{0}」会从列表移除，已下载到书架的书不受影响。", it.name) },
                    backdrop = bd,
                    onDismissRequest = { deleteFeed = null },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { deleteFeed = null }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val f = deleteFeed
                                deleteFeed = null
                                if (f != null) scope.launch { withContext(Dispatchers.IO) { FeedStore.remove(context, f.id) } }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 编辑书源订阅（长按订阅行）：名称 / 订阅地址，只有 删除 和 保存
                val editKey = editSubKey
                AppGlassDialog(
                    show = editKey != null,
                    title = tr("编辑订阅"),
                    backdrop = bd,
                    onDismissRequest = { editSubKey = null },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TextField(
                            value = editSubName,
                            onValueChange = { editSubName = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr("订阅源名称"),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(6.dp))
                        TextField(
                            value = editSubUrl,
                            onValueChange = { editSubUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = tr("订阅地址"),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppDialogButton(
                                onClick = {
                                    val k = editKey
                                    val n = editSubName
                                    editSubKey = null
                                    if (k != null) deleteSub = k to n
                                },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Destructive,
                            ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                            AppDialogButton(
                                onClick = {
                                    val k = editKey ?: return@AppDialogButton
                                    val u = editSubUrl.trim()
                                    if (u.isNotEmpty() && !u.startsWith("http://", true) && !u.startsWith("https://", true)) {
                                        toast(tr("订阅地址需以 http:// 或 https:// 开头"))
                                    } else if (u.isEmpty() && k.startsWith("url:")) {
                                        toast(tr("订阅地址不能为空"))
                                    } else {
                                        val newName = editSubName
                                        editSubKey = null
                                        scope.launch {
                                            val newKey = withContext(Dispatchers.IO) { LegadoSourceStore.editSub(context, k, newName, u) }
                                            if (newKey != k) {
                                                srcGroupOpen[k]?.let { srcGroupOpen[newKey] = it }
                                                srcGroupOpen.remove(k)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Primary,
                            ) { Text(text = tr("保存"), style = MiuixTheme.textStyles.button) }
                        }
                    }
                }

                // ---- 删除书源订阅确认
                val pendingSubDelete = deleteSub
                AppGlassDialog(
                    show = pendingSubDelete != null,
                    title = tr("删除订阅「{0}」？", pendingSubDelete?.second.orEmpty()),
                    summary = tr("将删除这个订阅导入的全部书源，已下载到书架的书不受影响。"),
                    backdrop = bd,
                    onDismissRequest = { deleteSub = null },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { deleteSub = null }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val d = deleteSub
                                deleteSub = null
                                if (d != null) scope.launch { withContext(Dispatchers.IO) { LegadoSourceStore.removeSub(context, d.first) } }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 删除书源确认
                AppGlassDialog(
                    show = deleteSource != null,
                    title = tr("删除这个书源？"),
                    summary = deleteSource?.let { tr("「{0}」会从书源列表移除，已下载到书架的书不受影响。", it.name) },
                    backdrop = bd,
                    onDismissRequest = { deleteSource = null },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { deleteSource = null }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val src = deleteSource
                                deleteSource = null
                                if (src != null) {
                                    if (legadoFocus == src.url) legadoFocus = null
                                    scope.launch { withContext(Dispatchers.IO) { LegadoSourceStore.remove(context, src.url) } }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 导入进度（可取消）
                AppGlassDialog(
                    show = feedRunning,
                    title = tr("正在导入…"),
                    summary = feedProgress,
                    backdrop = bd,
                    onDismissRequest = {},
                ) {
                    AppDialogButton(onClick = { feedJob?.cancel() }, modifier = Modifier.fillMaxWidth()) {
                        Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                    }
                }

                // ---- 删除分组确认（书不会被删）
                AppGlassDialog(
                    show = deleteCatShow,
                    title = tr("删除分组「{0}」？", activeCategoryName),
                    summary = tr("分组里的书不会被删除，仍可在「全部」里找到。"),
                    backdrop = bd,
                    onDismissRequest = { deleteCatShow = false },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { deleteCatShow = false }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                val id = activeCategory
                                deleteCatShow = false
                                currentCategory = null
                                if (id != null) scope.launch { withContext(Dispatchers.IO) { BookShelf.deleteCategory(context, id) } }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 移动到分组：列出所有分组 + 「移出分组」；一个分组都没有时引导去创建
                AppGlassDialog(
                    show = moveShow,
                    title = tr("移动到分组"),
                    summary = if (categories.isEmpty()) tr("还没有分组，先创建一个。") else null,
                    backdrop = bd,
                    onDismissRequest = { moveShow = false },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (categories.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 每行 48dp（含「移出分组」那一行）；超过 6 行就固定高度、内部滚动
                                    .height(48.dp * minOf(categories.size + 1, 6))
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                categories.forEach { c ->
                                    MoveRow(text = c.name) {
                                        val ids = selectedIds.toSet()
                                        moveShow = false
                                        exitSelect()
                                        scope.launch { withContext(Dispatchers.IO) { BookShelf.setCategory(context, ids, c.id) } }
                                        toast(tr("已移入「{0}」", c.name))
                                    }
                                }
                                MoveRow(text = tr("移出分组"), dim = true) {
                                    val ids = selectedIds.toSet()
                                    moveShow = false
                                    exitSelect()
                                    scope.launch { withContext(Dispatchers.IO) { BookShelf.setCategory(context, ids, "") } }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppDialogButton(onClick = { moveShow = false }, modifier = Modifier.weight(1f)) {
                                Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                            }
                            AppDialogButton(
                                onClick = {
                                    moveShow = false
                                    moveAfterCreate = true
                                    nameRename = false
                                    nameText = ""
                                    nameShow = true
                                },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Primary,
                            ) { Text(text = tr("新建分组"), style = MiuixTheme.textStyles.button) }
                        }
                    }
                }
            }


        }
    }
}



@Composable
private fun PopupSplitCell(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressedColor = GlassPopupDefaults.itemPressedColor()
    Box(
        modifier = modifier
            .padding(horizontal = GlassPopupDefaults.ItemPressInset)
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(GlassPopupDefaults.ItemPressRadius))
            .background(if (pressed) pressedColor else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text + if (selected) "  ✓" else "",
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

/** 空状态 / 无结果的提示文字。 */
@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 48.dp),
    )
}

/** 顶栏下方的分组标签：「全部」+ 各分组，可横向滑动。 */
@Composable
private fun CategoryChips(categories: List<BookCategory>, selectedId: String?, onSelect: (String?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CategoryChip(text = tr("全部"), selected = selectedId == null) { onSelect(null) }
        categories.forEach { c -> CategoryChip(text = c.name, selected = selectedId == c.id) { onSelect(c.id) } }
    }
}

@Composable
internal fun CategoryChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 14.sp,
        maxLines = 1,
        color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** 「移动到分组」窗口里的一行。 */
@Composable
private fun MoveRow(text: String, dim: Boolean = false, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = if (dim) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(horizontal = 4.dp),
    )
}

/** 订阅源书目窗口里的一行：勾选圆点 + 书名 / 作者（已在书架的标出来）。[onLongClick] 用于打开详情。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedRow(
    title: String,
    author: String,
    checked: Boolean,
    onShelf: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val sub = listOf(author, if (onShelf) tr("已在书架") else "").filter { it.isNotEmpty() }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) MiuixTheme.colorScheme.primary else Color.Transparent)
                .border(1.5.dp, if (checked) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Text(text = "✓", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (sub.isNotEmpty()) {
                Text(
                    text = sub,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/** 选择模式下的勾选圆点。 */
@Composable
private fun SelectMark(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) MiuixTheme.colorScheme.primary else Color.Black.copy(alpha = 0.3f))
            .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Text(text = "✓", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

/** 列表模式的一行：左边封面，右边书名 / 作者，底部是格式标签和阅读进度；点按打开，长按编辑。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(book: Book, selecting: Boolean, checked: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) MiuixTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(LIST_COVER_WIDTH)
                .aspectRatio(COVER_RATIO)
                .squircleClip(10.dp),
        ) {
            BookCover(book = book, override = null, modifier = Modifier.fillMaxSize())
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .height(LIST_COVER_WIDTH / COVER_RATIO)
                .padding(start = 14.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
        ) {
            Text(
                text = book.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = book.author.ifBlank { tr("佚名") },
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = bookFormatLabel(book),
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                val label = progressLabel(book)
                if (label != null) {
                    Text(text = label, fontSize = 12.sp, color = MiuixTheme.colorScheme.primary)
                }
            }
        }
        if (selecting) SelectMark(checked = checked, modifier = Modifier.padding(end = 6.dp))
    }
}

/** 书架网格里的一格：大封面 + 书名 + 作者；点按打开，长按编辑（选择模式下点按 / 长按都是勾选）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookItem(book: Book, selecting: Boolean, checked: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_RATIO)
                .squircleClip(12.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            BookCover(book = book, override = null, modifier = Modifier.fillMaxSize())
            // 作者嵌在封面下部：底部一层渐变暗幕托住白字，亮封面 / 浅色封面上也看得清；
            // 阅读进度百分比与作者同一行、靠右（没开始读的书不显示）
            val label = progressLabel(book)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                    .padding(start = 10.dp, end = 8.dp, top = 22.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = book.author.ifBlank { tr("佚名") },
                    fontSize = 12.sp,
                    color = Color.White,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (label != null) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            // 选择模式：选中的封面压暗，左上角显示勾选圆点；平时左上角是文件类型角标（txt / epub / pdf）
            if (selecting) {
                if (checked) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)))
                SelectMark(checked = checked, modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
            } else {
                val format = bookFormatLabel(book)
                if (format.isNotEmpty()) {
                    Text(
                        text = format,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            // 封面底边一条细进度条（没开始读的书不显示）
            if (label != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.3f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(book.progress.coerceIn(0f, 1f))
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
            }
        }
        Text(
            text = book.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** 封面左上角的文件类型：TXT / EPUB / PDF；远端书（书源）没有本地文件，显示「书源」。 */
private fun bookFormatLabel(book: Book): String =
    if (book.remote) tr("书源") else book.fileName.substringAfterLast('.', "").uppercase()

/** 封面角标文字：没开始读返回 null；读完「已读完」；否则向下取整的百分比（至少 1%，99% 以内）。 */
private fun progressLabel(book: Book): String? = when {
    book.progress >= 0.999f -> tr("已读完")
    book.progress > 0f -> "${(book.progress * 100).toInt().coerceIn(1, 99)}%"
    else -> null
}

/**
 * 封面图。[override] 非空时显示它（编辑窗口里刚选、还没保存的新封面）；没有封面的书画一张按书名着色的占位封面。
 */
@Composable
private fun BookCover(book: Book, override: Bitmap?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = book.id + ":" + book.coverRev
    val stored by produceState<ImageBitmap?>(initialValue = coverCache.get(key), key, book.hasCover) {
        value = if (book.hasCover) coverCache.get(key) else null
        if (value == null && book.hasCover) {
            val bmp = withContext(Dispatchers.IO) { BookShelf.loadCover(context, book.id, 480)?.asImageBitmap() }
            if (bmp != null) coverCache.put(key, bmp)
            value = bmp
        }
    }
    val picked = remember(override) { override?.asImageBitmap() }
    val image = picked ?: stored
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = book.title,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        val (top, bottom) = PLACEHOLDER_COLORS[Math.floorMod(book.title.hashCode(), PLACEHOLDER_COLORS.size)]
        Box(
            modifier = modifier.background(Brush.verticalGradient(listOf(top, bottom))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = book.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}

private val PLACEHOLDER_COLORS = listOf(
    Color(0xFF5B8DEF) to Color(0xFF3A5FC4),
    Color(0xFFE5806B) to Color(0xFFC25544),
    Color(0xFF4FB6A0) to Color(0xFF2E8873),
    Color(0xFF9B7FD6) to Color(0xFF6D52AE),
    Color(0xFFE0A23B) to Color(0xFFB87A1A),
    Color(0xFF6C7A89) to Color(0xFF47535F),
)


/** 书源管理里的一行书源：启停开关 + 名称 / 标签，点按打开，右侧删除；订阅文件夹里的书源用 [indent] 右移一点。 */
@Composable
private fun LegadoSourceRow(
    src: LegadoSource,
    indent: androidx.compose.ui.unit.Dp,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = indent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiuixSwitch(checked = src.enabled, onCheckedChange = onToggle)
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp).clickable(onClick = onOpen)) {
            Text(
                text = src.name,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (src.enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = listOfNotNull(
                    src.group.ifBlank { null },
                    if (src.canSearch) tr("可搜索") else null,
                    if (src.canExplore) tr("可发现") else null,
                    if (!src.enabled) tr("已停用") else null,
                ).joinToString(" · ").ifBlank { src.url },
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = tr("删除"),
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.clickable(onClick = onDelete).padding(horizontal = 6.dp, vertical = 8.dp),
        )
    }
}


/** 打开书架前的强制版权 / 法律风险告知；未勾选同意不能进入。 */
@Composable
private fun BookshelfLegalNotice(onBack: () -> Unit, onAccept: () -> Unit) {
    BackHandler(enabled = true) { onBack() }
    var agreed by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.systemBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 20.dp),
    ) {
        Text(
            text = "书源功能版权及法律风险告知",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "本浏览器支持通用书源及相关网页内容解析功能，仅提供通用技术工具，不提供或运营小说书源资源库。",
            fontSize = 15.sp,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text("请在使用前阅读以下说明：", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        listOf(
            "1. 书源由用户自行导入、配置和管理，用户应确保书源来源合法，并具有相应内容的访问和使用权限。",
            "2. 用户应遵守相关网站的服务条款、著作权法律法规及其他适用规定。",
            "3. 未经著作权人许可，不得利用本功能抓取、复制、传播、分发或商业化使用受著作权保护的作品。",
            "4. 不得利用本功能绕过正版平台的付费限制、访问控制或其他技术保护措施。",
            "5. 不得利用本功能批量获取、传播或经营未经授权的小说及其他受保护内容。",
            "6. 如发现涉嫌侵权的书源或内容，请停止使用，并通过版权投诉渠道反馈。",
            "7. 浏览器运营方有权根据法律法规及有效版权投诉，对涉嫌侵权的相关功能、书源或内容采取必要的限制措施。",
        ).forEach {
            Text(it, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("责任说明知情同意书：", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(
            "用户应对其自行导入的书源、配置的规则以及实际使用行为依法承担相应责任。",
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text("本提示不构成对任何侵权行为的授权。", fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().squircleClip(12.dp).clickable { agreed = !agreed }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                state = if (agreed) ToggleableState.On else ToggleableState.Off,
                onClick = { agreed = !agreed },
            )
            Spacer(Modifier.width(10.dp))
            Text("我已阅读并同意遵守上述使用规范和法律责任划分。", fontSize = 15.sp, color = MiuixTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(18.dp))
        AppDialogButton(
            onClick = onAccept,
            enabled = agreed,
            inPage = true,
            modifier = Modifier.fillMaxWidth(),
            role = GlassDialogButtonRole.Primary,
            minHeight = 48.dp,
        ) { Text("同意并继续", style = MiuixTheme.textStyles.button) }
        Spacer(Modifier.height(10.dp))
        AppTextButton(text = "返回", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}
