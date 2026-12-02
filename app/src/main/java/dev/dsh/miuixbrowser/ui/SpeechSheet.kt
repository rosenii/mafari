/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ui

import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.DropdownEntry
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.dsh.miuixbrowser.books.ui.ReaderSliderRow
import dev.dsh.miuixbrowser.tts.SpeechEngine
import dev.dsh.miuixbrowser.tts.SpeechEngineStore
import dev.dsh.miuixbrowser.i18n.tr
import dev.dsh.miuixbrowser.net.HttpFetcher
import dev.dsh.miuixbrowser.tts.SpeechPlayer
import dev.dsh.miuixbrowser.tts.SpeechState
import dev.dsh.miuixbrowser.tts.SpeechEngineImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Speaker
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import kotlinx.coroutines.Job
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/** 语音引擎编辑表单的临时状态；底部保存按钮在滚动区外，也能读到这里的值。 */
private class EngineDraft(engine: SpeechEngine?) {
    var name by mutableStateOf(engine?.name.orEmpty())
    var url by mutableStateOf(engine?.url.orEmpty())
    var method by mutableStateOf(engine?.method ?: "GET")
    var headers by mutableStateOf(engine?.headers.orEmpty())
    var body by mutableStateOf(engine?.body.orEmpty())
    var voice by mutableStateOf(engine?.voice.orEmpty())
    var model by mutableStateOf(engine?.model.orEmpty())

    fun fillOpenAi() {
        if (name.isBlank()) name = tr("AI 语音")
        url = "https://api.openai.com/v1/audio/speech"
        method = "POST"
        headers = """{"Authorization":"Bearer 你的 API Key","Content-Type":"application/json"}"""
        body = """{"model":"{{model}}","input":"{{speakTextJson}}","voice":"{{voice}}"}"""
        if (voice.isBlank()) voice = "alloy"
        if (model.isBlank()) model = "tts-1"
    }

    fun toEngine(id: String) = SpeechEngine(
        id = id,
        name = name,
        url = url,
        method = method,
        headers = headers,
        body = body,
        voice = voice,
        model = model,
    )
}

/**
 * 朗读面板：滚动区只放内容，底部播放 / 停止、返回、保存 / 取消固定在 footer，
 * 不会被上方内容顶下去；sheet 高度随内容自适应，最高 640dp。
 * 标题栏两侧是圆形图标按钮（走 AppSmallButton 抽象层，跟随高级材质）：
 * 听书页右上角 = 语音引擎设置；引擎设置页左上角 = 添加引擎、右上角 = 导入订阅。
 */
@Composable
internal fun SpeechSheet(
    show: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    onDismiss: () -> Unit,
    player: SpeechPlayer,
    chapterTitle: String,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    /** 当前页面有可朗读正文；首页 / 空页面时为 false，「开始朗读」置灰 */
    canPlay: Boolean = true,
    /** 打开时停在哪一页：0 = 听书，1 = 语音引擎设置（阅读器「更多 → 听书引擎」直达） */
    startPage: Int = 0,
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(startPage) }
    var editing by remember { mutableStateOf<SpeechEngine?>(null) }
    var adding by remember { mutableStateOf(false) }
    var importShow by remember { mutableStateOf(false) }
    // 订阅文件夹的展开状态（同书签页：默认收起，只有一个时默认展开）与整组删除确认
    val groupOpen = remember { mutableStateMapOf<String, Boolean>() }
    var deleteGroup by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 长按订阅行：编辑弹窗（名称 / 订阅地址）
    var editGroupKey by remember { mutableStateOf<String?>(null) }
    var editGroupName by remember { mutableStateOf("") }
    var editGroupUrl by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun toast(msg: String, long: Boolean = false) {
        android.widget.Toast.makeText(
            context, msg, if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    /**
     * [fileName] 不为空 = 来自本地文件；否则以 http(s) 开头按订阅地址取，其余当作粘贴的 JSON。
     * [groupName] 用于「更新」：沿用用户改过的订阅名，不要被订阅文件里的标题覆盖。
     */
    fun importEngines(raw: String, fileName: String? = null, groupName: String? = null): Job {
        return scope.launch {
            toast(tr("正在读取语音引擎订阅…"))
            val trimmed = raw.trim()
            val isUrl = fileName == null && (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true))
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    if (isUrl) {
                        HttpFetcher.get(trimmed, HttpFetcher.Options(maxBytes = 4 * 1024 * 1024, readTimeoutMs = 20_000)).bytes.toString(Charsets.UTF_8)
                    } else raw
                }
            }
            // 联网失败如实提示（超时 / HTTP 状态码），不要变成「订阅内容为空」
            val text = fetched.getOrElse {
                toast(it.message?.takeIf { m -> m.isNotBlank() } ?: tr("导入失败"), long = true)
                return@launch
            }
            // 同一份订阅 → 同一个文件夹：地址 / 文件名 / 粘贴内容的哈希作 key，重复导入会更新而不是新建
            val hash = Integer.toHexString(trimmed.hashCode())
            val groupKey: String
            val defaultName: String
            when {
                isUrl -> { groupKey = "url:$trimmed"; defaultName = trimmed.substringAfter("://").trimEnd('/').take(60) }
                fileName != null -> { groupKey = "file:$fileName"; defaultName = fileName }
                else -> { groupKey = "paste:$hash"; defaultName = tr("粘贴导入") + " " + hash.takeLast(4) }
            }
            runCatching { SpeechEngineImport.parse(text) }.onSuccess { res ->
                // 更新既有订阅：优先用用户重命名后的名字，其次才是订阅文件里的标题
                val existing = SpeechEngineStore.engines.firstOrNull { it.groupKey == groupKey }?.groupName.orEmpty()
                val name = groupName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: existing.takeIf { it.isNotBlank() }
                    ?: res.title.ifBlank { defaultName }
                val added = SpeechEngineStore.importAll(context, res.engines, groupKey, name)
                groupOpen[groupKey] = true
                val sb = StringBuilder(tr("已导入 {0} 个语音引擎（新增 {1} 个）", res.engines.size, added))
                if (res.skipped > 0) sb.append(tr("，跳过 {0} 个", res.skipped))
                if (res.unsupported.isNotEmpty()) {
                    sb.append("\n").append(tr("暂不支持 JS 规则：{0}", res.unsupported.take(3).joinToString("、")))
                }
                toast(sb.toString(), long = true)
                editing = null
                adding = false
            }.onFailure {
                toast(it.message ?: tr("导入失败"), long = true)
            }
        }
    }

    // 正在更新的订阅，防止连点重复请求
    val updating = remember { mutableStateMapOf<String, Boolean>() }

    /** 更新订阅：URL 订阅按原地址重新拉取（同一 groupKey，只更新 / 新增，不会新建文件夹）；本地文件 / 粘贴导入没有来源可拉。 */
    fun updateGroup(key: String, currentName: String = "") {
        if (!key.startsWith("url:")) {
            toast(tr("本地文件 / 粘贴导入的订阅无法在线更新，请重新导入"))
            return
        }
        if (updating[key] == true) return
        updating[key] = true
        importEngines(key.removePrefix("url:"), groupName = currentName).invokeOnCompletion { updating.remove(key) }
    }

    val engineFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (text, name) = withContext(Dispatchers.IO) {
                val body = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty() }.getOrDefault("")
                val display = runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()
                body to (display?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "file")
            }
            if (text.isBlank()) {
                toast(tr("导入失败"))
            } else importEngines(text, name)
        }
    }
    LaunchedEffect(show) {
        if (show) {
            page = startPage
            editing = null
            adding = false
        }
    }
    val formDraft = remember(page, editing?.id, adding) {
        if (page == 1 && (editing != null || adding)) EngineDraft(editing) else null
    }

    AppBottomSheet(
        show = show,
        title = if (page == 0) tr("朗读") else tr("语音引擎"),
        // 听书页：右上角设置；管理页（非表单）：左上角添加、右上角导入
        startAction = if (page == 1 && formDraft == null) {
            {
                AppSmallButton(onClick = { adding = true; editing = null }, size = SheetHeaderButtonSize, inPage = false) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                        contentDescription = tr("添加引擎"),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SheetHeaderIconSize),
                    )
                }
            }
        } else null,
        endAction = if (page == 0) {
            {
                AppSmallButton(onClick = { page = 1; editing = null; adding = false }, size = SheetHeaderButtonSize, inPage = false) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Settings.toImageVector(),
                        contentDescription = tr("语音引擎设置"),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SheetHeaderIconSize),
                    )
                }
            }
        } else if (formDraft == null) {
            {
                AppSmallButton(onClick = { importShow = true }, size = SheetHeaderButtonSize, inPage = false) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Download.toImageVector(),
                        contentDescription = tr("导入订阅"),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(SheetHeaderIconSize),
                    )
                }
            }
        } else null,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
        enableWindowDim = false,
        scrollContent = true,
    ) {
        val insets = LocalBottomSheetInsets.current
        val state = player.state
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = insets.top),
            ) {
                if (page == 0) {
                    Text(
                        text = chapterTitle.ifBlank { tr("当前章节") },
                        fontSize = 15.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when (state) {
                            SpeechState.IDLE -> tr("未开始朗读")
                            SpeechState.PREPARING -> tr("准备中…")
                            SpeechState.SPEAKING -> tr("正在朗读")
                            SpeechState.PAUSED -> tr("已暂停")
                            SpeechState.ERROR -> player.error ?: tr("朗读失败")
                        },
                        fontSize = 12.sp,
                        color = if (state == SpeechState.ERROR) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(10.dp))

                    val engines = SpeechEngineStore.engines
                    val current = engines.firstOrNull { it.id == SpeechEngineStore.selectedId } ?: engines.firstOrNull()
                    fun leaf(e: SpeechEngine) = DropdownItem(
                        text = e.displayName,
                        icon = menuIcon(MiuixIcons.Symbol.Speaker.toImageVector()),
                        selected = e.id == current?.id,
                        onClick = { SpeechEngineStore.select(context, e.id) },
                    )
                    // 级联菜单：系统语音 / 手动添加的引擎直接列在第一层，每个订阅分组是一个子菜单触发行，点开后展开该分组的引擎
                    val engineEntries = listOf(
                        DropdownEntry(engines.filter { it.groupKey.isEmpty() }.map(::leaf)),
                        DropdownEntry(
                            engines.filter { it.groupKey.isNotEmpty() }.groupBy { it.groupKey }.values.map { list ->
                                DropdownItem(
                                    text = list.first().groupName.ifBlank { tr("语音订阅") },
                                    icon = menuIcon(MiuixIcons.Symbol.Folder.toImageVector()),
                                    summary = list.firstOrNull { it.id == current?.id }?.displayName,
                                    children = list.map(::leaf),
                                )
                            },
                        ),
                    )
                    AppCascadingDropdownPreference(
                        entries = engineEntries,
                        title = tr("语音引擎"),
                        valueText = current?.displayName.orEmpty(),
                        backdrop = backdrop,
                        // 与下面的「自动下一章」和语速滑块共用 sheet 的左右留白，不要再叠加组件默认内边距
                        insideMargin = PaddingValues(0.dp),
                    )
                    SheetSwitchRow(
                        checked = SpeechEngineStore.autoNext,
                        onCheckedChange = { SpeechEngineStore.setAutoNext(context, it) },
                        title = tr("自动下一章"),
                    )
                    ReaderSliderRow(
                        name = tr("语速"),
                        value = SpeechEngineStore.speed,
                        range = 0.5f..10f,
                        step = 0.1f,
                        show = { tr("{0}×", String.format(java.util.Locale.US, "%.1f", it)) },
                        onCommit = {
                            SpeechEngineStore.setSpeed(context, it)
                            player.setSpeed(it)
                        },
                    )
                } else if (formDraft != null) {
                    EngineForm(formDraft, backdrop)
                } else {
                    val all = SpeechEngineStore.engines
                    val loose = all.filter { it.groupKey.isEmpty() }
                    val groups = all.filter { it.groupKey.isNotEmpty() }.groupBy { it.groupKey }
                    for (e in loose) {
                        EngineRow(
                            e,
                            indent = 0.dp,
                            onEdit = { editing = it },
                            onDelete = { SpeechEngineStore.remove(context, it.id) },
                        )
                    }
                    // 每份订阅导入的引擎放进各自的文件夹：点一下展开 / 收起（同书签页分组行）
                    groups.forEach { (key, list) ->
                        val gName = list.first().groupName.ifBlank { tr("语音订阅") }
                        val open = groupOpen[key] ?: (groups.size == 1)
                        EngineGroupHeader(
                            name = gName,
                            count = list.size,
                            open = open,
                            onClick = { groupOpen[key] = !open },
                            onLongClick = {
                                editGroupKey = key
                                editGroupName = gName
                                editGroupUrl = if (key.startsWith("url:")) key.removePrefix("url:") else ""
                            },
                            onUpdate = { updateGroup(key, gName) },
                            updating = updating[key] == true,
                        )
                        if (open) {
                            for (e in list) {
                                EngineRow(
                                    e,
                                    indent = 16.dp,
                                    onEdit = { editing = it },
                                    onDelete = { SpeechEngineStore.remove(context, it.id) },
                                )
                            }
                        }
                    }
                }
            }

            // ---- 固定 footer：始终贴在 sheet 底部
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = insets.bottom + 12.dp)) {
                if (page == 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(
                            onClick = {
                                when (state) {
                                    SpeechState.SPEAKING, SpeechState.PREPARING -> onPause()
                                    SpeechState.PAUSED -> player.resume()
                                    else -> onPlay()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary,
                            enabled = canPlay || state != SpeechState.IDLE,
                        ) {
                            Text(
                                text = when (state) {
                                    SpeechState.SPEAKING, SpeechState.PREPARING -> tr("暂停")
                                    SpeechState.PAUSED -> tr("继续")
                                    else -> tr("开始朗读")
                                },
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                        AppDialogButton(onClick = onStop, modifier = Modifier.weight(1f), enabled = state != SpeechState.IDLE) {
                            Text(text = tr("停止"), style = MiuixTheme.textStyles.button)
                        }
                    }
                } else if (formDraft != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(
                            onClick = { editing = null; adding = false },
                            modifier = Modifier.weight(1f),
                        ) { Text(text = tr("取消"), style = MiuixTheme.textStyles.button) }
                        AppDialogButton(
                            onClick = {
                                SpeechEngineStore.upsert(context, formDraft.toEngine(editing?.id.orEmpty()))
                                editing = null
                                adding = false
                            },
                            modifier = Modifier.weight(1f),
                            enabled = formDraft.name.isNotBlank() && formDraft.url.isNotBlank(),
                            role = GlassDialogButtonRole.Primary,
                        ) { Text(text = tr("保存"), style = MiuixTheme.textStyles.button) }
                    }
                }
            }
        }
    }

    val editKey = editGroupKey
    AppGlassDialog(
        show = editKey != null,
        title = tr("编辑订阅"),
        backdrop = backdrop,
        onDismissRequest = { editGroupKey = null },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = editGroupName,
                onValueChange = { editGroupName = it },
                modifier = Modifier.fillMaxWidth(),
                label = tr("订阅源名称"),
                singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            TextField(
                value = editGroupUrl,
                onValueChange = { editGroupUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = tr("订阅地址"),
                singleLine = true,
            )
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppDialogButton(
                    onClick = {
                        val k = editKey
                        val n = editGroupName
                        editGroupKey = null
                        if (k != null) deleteGroup = k to n
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Destructive,
                ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
                AppDialogButton(
                    onClick = {
                        val k = editKey ?: return@AppDialogButton
                        val u = editGroupUrl.trim()
                        if (u.isNotEmpty() && !u.startsWith("http://", true) && !u.startsWith("https://", true)) {
                            toast(tr("订阅地址需以 http:// 或 https:// 开头"))
                        } else if (u.isEmpty() && k.startsWith("url:")) {
                            toast(tr("订阅地址不能为空"))
                        } else {
                            val newKey = SpeechEngineStore.editGroup(context, k, editGroupName, u)
                            if (newKey != k) {
                                groupOpen[k]?.let { groupOpen[newKey] = it }
                                groupOpen.remove(k)
                            }
                            editGroupKey = null
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) { Text(text = tr("保存"), style = MiuixTheme.textStyles.button) }
            }
        }
    }

    val pendingDelete = deleteGroup
    AppGlassDialog(
        show = pendingDelete != null,
        title = tr("删除订阅「{0}」？", pendingDelete?.second.orEmpty()),
        summary = tr("将删除这个订阅导入的全部语音引擎。"),
        backdrop = backdrop,
        onDismissRequest = { deleteGroup = null },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppDialogButton(onClick = { deleteGroup = null }, modifier = Modifier.weight(1f)) {
                Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
            }
            AppDialogButton(
                onClick = {
                    pendingDelete?.let { SpeechEngineStore.removeGroup(context, it.first) }
                    deleteGroup = null
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button) }
        }
    }

    ImportDialog(
        show = importShow,
        backdrop = backdrop,
        onDismiss = { importShow = false },
        onImport = { text ->
            importShow = false
            importEngines(text)
        },
        onPickFile = {
            importShow = false
            engineFilePicker.launch(arrayOf("application/json", "text/*", "*/*"))
        },
        title = tr("导入语音引擎订阅"),
        summary = tr("粘贴在线朗读引擎订阅 JSON，或输入订阅地址 / 选择本地文件"),
        urlLabel = tr("订阅地址或 JSON 内容"),
    )
}

/** 自定义语音引擎字段（保存 / 取消在 [SpeechSheet] 的固定 footer 里）。 */
@Composable
private fun EngineForm(draft: EngineDraft, backdrop: top.yukonga.miuix.kmp.blur.Backdrop?) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = tr("请求地址 / 请求体里可用：{{speakText}}、{{speakTextUrl}}、{{speakTextUrl2}}、{{speakTextJson}}、{{speakSpeed}}、{{voice}}、{{model}}"),
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        TextField(value = draft.name, onValueChange = { draft.name = it }, modifier = Modifier.fillMaxWidth(), label = tr("名称"), singleLine = true)
        Spacer(Modifier.height(6.dp))
        TextField(value = draft.url, onValueChange = { draft.url = it }, modifier = Modifier.fillMaxWidth(), label = tr("请求地址"), singleLine = true)
        Spacer(Modifier.height(6.dp))
        AppDropdownPreference(
            onSelectedIndexChange = { i -> draft.method = if (i == 1) "POST" else "GET" },
            items = listOf("GET", "POST"),
            selectedIndex = if (draft.method.equals("POST", true)) 1 else 0,
            title = tr("请求方式"),
            backdrop = backdrop,
        )
        TextField(value = draft.headers, onValueChange = { draft.headers = it }, modifier = Modifier.fillMaxWidth(), label = tr("请求头（JSON 或每行 Key: Value）"), singleLine = false)
        Spacer(Modifier.height(6.dp))
        TextField(value = draft.body, onValueChange = { draft.body = it }, modifier = Modifier.fillMaxWidth(), label = tr("请求体（POST 用）"), singleLine = false, minLines = 2)
        Spacer(Modifier.height(6.dp))
        TextField(value = draft.voice, onValueChange = { draft.voice = it }, modifier = Modifier.fillMaxWidth(), label = tr("音色 voice（可选）"), singleLine = true)
        Spacer(Modifier.height(6.dp))
        TextField(value = draft.model, onValueChange = { draft.model = it }, modifier = Modifier.fillMaxWidth(), label = tr("模型 model（可选）"), singleLine = true)
        Spacer(Modifier.height(8.dp))
        AppTextButton(text = tr("填入 OpenAI 兼容语音模板"), onClick = { draft.fillOpenAi() }, modifier = Modifier.fillMaxWidth())
    }
}

/** 管理页里的一行引擎：名称，右侧编辑、删除；订阅文件夹里的引擎用 [indent] 右移一点。 */
@Composable
private fun EngineRow(e: SpeechEngine, indent: androidx.compose.ui.unit.Dp, onEdit: (SpeechEngine) -> Unit, onDelete: (SpeechEngine) -> Unit) {
    if (e.system) {
        // 系统语音：版式与订阅文件夹标题一致（左侧 36dp 圆形图标 + 17sp 半粗体名称），图标只是标识，不可点
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppSmallButton(onClick = {}, size = 36.dp, inPage = false) {
                Icon(
                    imageVector = AppIcons.SystemVoice,
                    contentDescription = tr("系统"),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = e.displayName,
                fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = indent, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).clickable {
                if (!e.system) onEdit(e)
            },
        ) {
            Text(
                text = e.displayName,
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!e.system) {
            RowActionIcon(
                imageVector = MiuixIcons.Symbol.Edit.toImageVector(),
                contentDescription = tr("编辑"),
                tint = MiuixTheme.colorScheme.primary,
                onClick = { onEdit(e) },
            )
            RowActionIcon(
                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                contentDescription = tr("删除"),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                onClick = { onDelete(e) },
            )
        }
    }
}

/**
 * 订阅文件夹标题：与书签页的分组标题同款（左侧更新按钮 + 名称 + 数量，右侧 36dp 圆形按钮 + 旋转的箭头，整行点击展开 / 收起，长按管理）。
 * 左右不再额外留白：sheet 本身已有边距，要和上面其它行对齐。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun EngineGroupHeader(
    name: String,
    count: Int,
    open: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onUpdate: () -> Unit,
    updating: Boolean = false,
) {
    // ChevronBackward 默认朝左：收起时转 180° 朝右（›），展开时转 270° 朝下
    val angle by androidx.compose.animation.core.animateFloatAsState(if (open) 270f else 180f, label = "engineGroupArrow")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左侧：更新订阅（圆形按钮，走抽象层跟随高级材质）
        AppSmallButton(onClick = onUpdate, size = 36.dp, enabled = !updating, inPage = false) {
            Icon(
                imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                contentDescription = tr("更新订阅"),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = name,
            fontSize = 17.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // 数量紧挨着右侧的展开按钮
        Text(
            text = "$count",
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.width(2.dp))
        // 在 sheet 里（不在页面采样层内）：inPage = false
        AppSmallButton(onClick = onClick, size = 36.dp, inPage = false) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                contentDescription = if (open) tr("收起") else tr("展开"),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = angle },
            )
        }
    }
}

/** sheet 里的开关行：左右不加组件默认内边距，与引擎下拉行、语速滑块的左右边距一致。 */
@Composable
private fun SheetSwitchRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, title: String, summary: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onSurface)
            if (summary != null) {
                Text(text = summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        Spacer(Modifier.width(12.dp))
        AppSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
