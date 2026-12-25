/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.util.readAtMost
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.sync.fxa.FxaUi
import com.rosenii.mafari.MafariAutofillService
import com.rosenii.mafari.browser.PasswordCsv
import com.rosenii.mafari.browser.PasswordEntry
import com.rosenii.mafari.crypto.BiometricGate
import com.rosenii.mafari.crypto.EncryptionInfoDialog
import com.rosenii.mafari.crypto.EncryptionLockButton
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.PasswordDb
import com.rosenii.mafari.data.PasswordPrefs
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.gecko.findActivity
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.util.Diag
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.provider.Settings
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 导入结果弹窗的内容。 */
private class ImportReport(val title: String, val lines: List<String>, val success: Boolean)

/** 本应用是否是当前选中的系统自动填充服务（该接口只回答「调用方自己的服务是否启用」）。 */
private fun isAutofillServiceOn(context: Context): Boolean =
    runCatching { context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true }.getOrDefault(false)

/** 打开系统的「选择自动填充服务」确认页，预选本应用；个别 ROM 没有这个页面时给出手动路径。 */
private fun openAutofillSettings(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + context.packageName))
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, tr("请在系统设置里搜索「自动填充服务」并选择 Mafari 密码"), Toast.LENGTH_LONG).show()
    }
}

/**
 * 设置 → 隐私与安全 → 密码。
 *
 * 功能：从其他浏览器 / 密码管理器导出的 CSV 导入、加密存储（见 [PasswordDb]）、Firefox 同步（gecko / sync_lite 版，见 [FxaPasswordBridge]）。
 * 「保存密码 / 自动填充 / 填充前验证身份」三个开关见 [PasswordPrefs]：Gecko 标签页走 Gecko 自己的登录存储（[GeckoLogins] / [GeckoPromptHandler]），
 * 系统 WebView 标签页（以及 Gecko 的系统自动填充桥）走本应用的系统自动填充服务（[MafariAutofillService]，需在系统设置里选中，入口在本页第一行）。
 * 查看 / 复制密码要先通过系统验证（生物识别或锁屏密码）；本页显示期间禁止截屏 / 录屏。
 */
@Composable
fun PasswordScreen(onBack: () -> Unit, onOpenFxa: () -> Unit = {}, blurEnabled: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 本页要显示 / 使用 Firefox 登录状态：冷启动不初始化同步，这里按需后台预热（已预热则无操作；没登录过的用户不会初始化）
    LaunchedEffect(Unit) { if (EngineSupport.SYNC_BUNDLED) FxaSync.warmUp(context) }

    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val liquid = if (glass) liquidBackdrop else null
    val bd = if (glass) backdrop else null
    val scrollBehavior = MiuixScrollBehavior()
    val topScrolled = rememberTopBarScrolled(scrollBehavior)

    var count by remember { mutableStateOf<Int?>(null) } // 密码总条数；null = 还在加载。列表条目只在打开 sheet 时按页查询
    var refresh by remember { mutableIntStateOf(0) }
    var listOpen by remember { mutableStateOf(false) }
    val listState = rememberListSheetState()
    var showLockInfo by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var detail by remember { mutableStateOf<PasswordDb.Item?>(null) }
    var shownPassword by remember { mutableStateOf<String?>(null) }
    var linkedApps by remember { mutableStateOf<List<String>>(emptyList()) } // 详情里：这条账号关联的原生 App 包名
    var confirmDelete by remember { mutableStateOf<PasswordDb.Item?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var fxaSyncing by remember { mutableStateOf(false) }
    var saveOn by remember { mutableStateOf(PasswordPrefs.saveEnabled(context)) }
    var fillOn by remember { mutableStateOf(PasswordPrefs.fillEnabled(context)) }
    var verifyOn by remember { mutableStateOf(PasswordPrefs.verifyBeforeFill(context)) }
    // 本应用是否已被选为系统自动填充服务；从系统设置回来（ON_RESUME）时刷新
    var serviceOn by remember { mutableStateOf(isAutofillServiceOn(context)) }
    DisposableEffect(context) {
        val lifecycle = (context.findActivity() as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) serviceOn = isAutofillServiceOn(context)
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    // 本页显示期间禁止截屏 / 录屏（页面上会出现站点、用户名，点开还会出现明文密码）
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    // 同步（Firefox 密码）拉下来 / 推出去后本地记录会变：PasswordDb.version 变化也重新读取
    LaunchedEffect(refresh, PasswordDb.version) {
        count = withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.count(it) } ?: 0 }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            report = withContext(Dispatchers.IO) { runImport(context, uri) }
            importing = false
            refresh++
        }
    }

    /** 验证身份后解开单条密码交给 [block]。 */
    fun withSecret(guid: String, block: (PasswordEntry) -> Unit) {
        BiometricGate.authenticate(context, tr("验证身份"), tr("验证后才能查看或复制密码")) { ok ->
            if (!ok) return@authenticate
            scope.launch {
                val e = withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.reveal(context, it, guid) } }
                if (e == null) Toast.makeText(context, tr("无法解密这条密码（密钥已失效或数据损坏）"), Toast.LENGTH_LONG).show() else block(e)
            }
        }
    }

    /** 点同步行右侧刷新：同步并 toast 结果。 */
    fun syncFirefox() {
        if (!EngineSupport.SYNC_BUNDLED || fxaSyncing) return
        scope.launch {
            fxaSyncing = true
            val msg = FxaSync.syncAndReport()
            fxaSyncing = false
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            refresh++
        }
    }

    // 详情打开 / 关联变化（PasswordDb.version 随 linkApp / unlinkApp 递增）时重新读关联的 App
    val detailGuid = detail?.guid
    LaunchedEffect(detailGuid, PasswordDb.version) {
        linkedApps = if (detailGuid == null) emptyList()
        else withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.linkedApps(it, detailGuid) }.orEmpty() }
    }

    val total = count ?: 0

    CompositionLocalProvider(LocalLiquidBackdrop provides liquid) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                PageGlassTopBar(
                    title = tr("密码"),
                    backdrop = backdrop,
                    glass = glass,
                    scrollBehavior = scrollBehavior,
                    onBack = onBack,
                    backButton = { LiquidGlassBackButton(backdrop = liquid, surfaceVisible = topScrolled, onClick = onBack) },
                    actions = { EncryptionLockButton(onClick = { showLockInfo = true }, liquid = liquid, topScrolled = topScrolled) },
                )
            },
        ) { innerPadding ->
            EncryptionInfoDialog(
                show = showLockInfo,
                onDismiss = { showLockInfo = false },
                backdrop = backdrop,
                liquid = liquid,
                scope = tr("密码：SQLCipher 整库 AES-256，密码与备注再用加密套件逐条加密"),
            )
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                        .kyantLayerBackdrop(liquidBackdrop)
                        .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .pageBackground(),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                ) {
                    // ① 自动填充：系统服务入口 + 三个开关（两个内核共用，开关同时作用于 Gecko 内置填充和系统自动填充服务）
                    item {
                        SmallTitle(text = tr("自动填充"))
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                            ArrowPreference(
                                title = tr("系统自动填充服务"),
                                summary = if (serviceOn) tr("已启用 · 系统 WebView 与 Gecko 网页的登录框都可填充")
                                else tr("未启用 · 点此在系统设置里选择「Mafari 密码」，即可全局使用本密码填充服务"),
                                onClick = { openAutofillSettings(context) },
                            )
                            AppSwitchPreference(
                                title = tr("保存密码"),
                                summary = tr("登录后询问是否保存或更新 · 无痕标签页不保存"),
                                checked = saveOn,
                                onCheckedChange = {
                                    saveOn = it
                                    PasswordPrefs.set(context, PasswordPrefs.KEY_SAVE, it)
                                },
                            )
                            AppSwitchPreference(
                                title = tr("自动填充"),
                                summary = tr("点登录框时选择已保存的账号并填入"),
                                checked = fillOn,
                                onCheckedChange = {
                                    fillOn = it
                                    PasswordPrefs.set(context, PasswordPrefs.KEY_FILL, it)
                                },
                            )
                            AppSwitchPreference(
                                title = tr("填充前验证身份"),
                                summary = tr("填入密码前先通过生物识别或锁屏密码"),
                                checked = verifyOn,
                                onCheckedChange = {
                                    verifyOn = it
                                    PasswordPrefs.set(context, PasswordPrefs.KEY_VERIFY, it)
                                },
                                enabled = fillOn,
                            )
                        }
                    }

                    // ② 导入与同步
                    item {
                        SmallTitle(text = tr("导入与同步"))
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                            ArrowPreference(
                                title = if (importing) tr("正在导入…") else tr("从 CSV 文件导入"),
                                summary = tr("Chrome · Edge · Firefox · Safari · Bitwarden · 1Password · LastPass · KeePass 导出的密码文件"),
                                onClick = {
                                    if (!importing) picker.launch(arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/plain", "application/vnd.ms-excel", "*/*"))
                                },
                            )
                            if (EngineSupport.SYNC_BUNDLED) {
                                val fxa = FxaSync.ui
                                val signedIn = fxa as? FxaUi.SignedIn
                                if (signedIn != null) {
                                    // 已登录：右侧是刷新图标，点它同步 Firefox 密码并 toast 结果
                                    BasicComponent(
                                        title = tr("Firefox 同步"),
                                        summary = tr("已登录") + signedIn.email.takeIf { it.isNotBlank() }?.let { "•$it" }.orEmpty(),
                                        endActions = {
                                            Icon(
                                                imageVector = AppIcons.Refresh,
                                                contentDescription = tr("同步 Firefox 密码"),
                                                modifier = Modifier.size(22.dp),
                                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (fxaSyncing || FxaSync.syncing) 0.4f else 1f),
                                            )
                                        },
                                        onClick = { syncFirefox() },
                                        enabled = !fxaSyncing && !FxaSync.syncing,
                                    )
                                } else {
                                    ArrowPreference(
                                        title = tr("Firefox 同步"),
                                        summary = tr("未登录，点击前往Firefox帐户同步页登录"),
                                        onClick = onOpenFxa,
                                    )
                                }
                            }
                        }
                    }

                    // ③ 管理：已保存的密码（点开底部 sheet，搜索 + 分页）+ 清空
                    item {
                        SmallTitle(text = tr("管理"))
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp), insideMargin = PaddingValues(0.dp)) {
                            ArrowPreference(
                                title = tr("已保存的密码"),
                                summary = when {
                                    count == null -> tr("读取中…")
                                    total == 0 -> tr("还没有保存的密码，可从其他浏览器或密码管理器导出 CSV 后导入")
                                    else -> tr("共 {0} 项，点击查看", total)
                                },
                                enabled = total > 0,
                                onClick = { listState.reset(); listOpen = true },
                            )
                            if (total > 0) {
                                ArrowPreference(
                                    title = tr("清除所有密码"),
                                    summary = tr("删除本机保存的全部 {0} 条密码，不可恢复", total),
                                    onClick = { confirmClear = true },
                                )
                            }
                        }
                    }
                    item {
                        Text(
                            text = tr("密码保存在本机的加密数据库里，数据库密钥由系统密钥库保护，密码字段还会再经加密套件逐条加密；") +
                                tr("查看或复制密码前需要通过系统验证。导入用的 CSV 文件里是明文密码，导入完成后请及时删除。"),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }

                // ---- 已保存的密码列表（弹出单条详情 / 删除确认时先收起，避免 sheet 与对话框叠在一起；关掉后自动回到列表）
                SearchableListSheet<PasswordDb.Item>(
                    show = listOpen && detail == null && confirmDelete == null,
                    title = tr("已保存的密码"),
                    state = listState,
                    backdrop = bd,
                    onDismiss = { listOpen = false },
                    searchHint = tr("搜索网站或用户名"),
                    emptyText = tr("还没有保存的密码"),
                    reloadKey = PasswordDb.version,
                    key = { it.guid },
                    // 搜索 + LIMIT 都在数据库里做，不读整表
                    load = { q, limit ->
                        withContext(Dispatchers.IO) {
                            val db = AppDatabase.get(context)
                            if (db == null) ListPage(emptyList(), 0)
                            else ListPage(PasswordDb.search(db, q, limit), PasswordDb.count(db, q))
                        }
                    },
                ) { item ->
                    ListSheetRow(
                        title = originTitle(context, item.origin) + (item.httpRealm?.let { " · $it" } ?: ""),
                        summary = item.username.ifEmpty { tr("（无用户名）") },
                        onClick = {
                            shownPassword = null
                            detail = item
                        },
                    )
                }

                // ---- 导入结果
                val r = report
                AppGlassDialog(show = r != null, title = r?.title, backdrop = bd, onDismissRequest = { report = null }) {
                    Column(Modifier.fillMaxWidth()) {
                        r?.lines?.forEach {
                            Text(text = it, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(bottom = 4.dp))
                        }
                        if (r?.success == true) {
                            Text(
                                text = tr("CSV 文件里是明文密码，请现在就删除它（也包括下载目录和云盘里的副本）。"),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        AppDialogButton(
                            onClick = { report = null },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            role = GlassDialogButtonRole.Primary,
                        ) { Text(text = tr("好"), style = MiuixTheme.textStyles.button) }
                    }
                }

                // ---- 单条详情
                val d = detail
                AppGlassDialog(
                    show = d != null,
                    title = d?.let { originTitle(context, it.origin) },
                    summary = d?.let { it.origin.removePrefix(PasswordDb.APP_ORIGIN_PREFIX) },
                    backdrop = bd,
                    onDismissRequest = { detail = null; shownPassword = null },
                ) {
                    if (d != null) Column(Modifier.fillMaxWidth()) {
                        // 用户名：右侧复制（不需要验证）
                        DetailLine(
                            label = tr("用户名"),
                            value = d.username.ifEmpty { tr("（无）") },
                        ) {
                            if (d.username.isNotEmpty()) DetailIconButton(AppIcons.Copy, tr("复制用户名")) { copySecret(context, tr("用户名"), d.username) }
                        }
                        // 密码：右侧「眼睛 + 复制」，显示和复制都要先通过生物验证；眼睛闭合 = 已隐藏，睁开 = 已显示，点一下切换
                        DetailLine(
                            label = tr("密码"),
                            value = shownPassword ?: "••••••••••",
                        ) {
                            DetailIconButton(if (shownPassword != null) AppIcons.Eye else AppIcons.EyeOff, if (shownPassword != null) tr("隐藏密码") else tr("显示密码")) {
                                if (shownPassword != null) shownPassword = null
                                else withSecret(d.guid) { shownPassword = it.password }
                            }
                            DetailIconButton(AppIcons.Copy, tr("复制密码")) {
                                withSecret(d.guid) { copySecret(context, tr("密码"), it.password, sensitive = true) }
                            }
                        }
                        if (d.timePasswordChanged > 0) DetailLine(tr("修改时间"), formatTime(d.timePasswordChanged))
                        // 关联的原生 App（在 App 里选「选择账号…」时建立）：这里可以逐个解除
                        linkedApps.forEach { pkg ->
                            DetailLine(label = tr("关联的应用"), value = MafariAutofillService.appLabel(context, pkg)) {
                                DetailTextAction(tr("解除")) {
                                    scope.launch { withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.unlinkApp(it, d.guid, pkg) } } }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppDialogButton(
                                onClick = { confirmDelete = d },
                                modifier = Modifier.weight(1f),
                            ) { Text(text = tr("删除"), style = MiuixTheme.textStyles.button, color = MiuixTheme.colorScheme.error) }
                            AppDialogButton(
                                onClick = { detail = null; shownPassword = null },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Primary,
                            ) { Text(text = tr("完成"), style = MiuixTheme.textStyles.button) }
                        }
                    }
                }

                // ---- 删除确认
                val del = confirmDelete
                AppGlassDialog(
                    show = del != null,
                    title = tr("删除这条密码？"),
                    summary = del?.let { originTitle(context, it.origin) + " · " + it.username.ifEmpty { tr("（无用户名）") } },
                    backdrop = bd,
                    onDismissRequest = { confirmDelete = null },
                ) {
                    ConfirmButtons(
                        confirmText = tr("删除"),
                        onCancel = { confirmDelete = null },
                        onConfirm = {
                            val g = del?.guid
                            confirmDelete = null
                            detail = null
                            shownPassword = null
                            if (g != null) scope.launch {
                                withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.delete(it, g) } }
                                refresh++
                            }
                        },
                    )
                }

                // ---- 清空确认
                AppGlassDialog(
                    show = confirmClear,
                    title = tr("清除所有密码？"),
                    summary = tr("本机保存的全部 {0} 条密码将被删除，不可恢复", total),
                    backdrop = bd,
                    onDismissRequest = { confirmClear = false },
                ) {
                    ConfirmButtons(
                        confirmText = tr("全部清除"),
                        onCancel = { confirmClear = false },
                        onConfirm = {
                            confirmClear = false
                            scope.launch {
                                withContext(Dispatchers.IO) { AppDatabase.get(context)?.let { PasswordDb.clear(it) } }
                                refresh++
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 详情里的一行：左边标签 + 值，[actions] 放在右侧（图标按钮）。 */
@Composable
private fun DetailLine(label: String, value: String, actions: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text = label, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(text = value, fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        actions?.invoke()
    }
}

/** 来源的显示名：网站显示域名，原生 App 的账号（androidapp://）显示 App 名。 */
private fun originTitle(context: Context, origin: String): String =
    if (PasswordDb.isAppOrigin(origin)) MafariAutofillService.appLabel(context, origin.removePrefix(PasswordDb.APP_ORIGIN_PREFIX))
    else PasswordCsv.displayHost(origin)

/** 值右侧的文字操作（和 [DetailIconButton] 同一主题色，40dp 高点击区）。 */
@Composable
private fun DetailTextAction(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.height(40.dp).squircleClip(12.dp).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, fontSize = 14.sp, color = MiuixTheme.colorScheme.primary)
    }
}

/** 值右侧的图标按钮（40dp 点击区）。 */
@Composable
private fun DetailIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(22.dp), tint = MiuixTheme.colorScheme.primary)
    }
}

@Composable
private fun ConfirmButtons(confirmText: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppDialogButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
        }
        AppDialogButton(onClick = onConfirm, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Destructive) {
            Text(text = confirmText, style = MiuixTheme.textStyles.button)
        }
    }
}

/** 读文件 → 解析 → 加密写库。在 IO 线程执行；任何异常都转成人能看懂的提示（提示里不带文件内容）。 */
private fun runImport(context: Context, uri: android.net.Uri): ImportReport {
    return try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readAtMost(PasswordCsv.MAX_BYTES + 1) }
            ?: return ImportReport(tr("导入失败"), listOf(tr("无法读取所选文件")), false)
        if (bytes.size > PasswordCsv.MAX_BYTES) {
            return ImportReport(tr("导入失败"), listOf(tr("文件超过 {0} MB，不像是密码文件", PasswordCsv.MAX_BYTES / 1024 / 1024)), false)
        }
        val parsed = PasswordCsv.parse(PasswordCsv.decode(bytes))
        val db = AppDatabase.get(context) ?: return ImportReport(tr("导入失败"), listOf(tr("加密数据库不可用，无法保存密码")), false)
        val stats = PasswordDb.importEntries(context, db, parsed.entries)
        val lines = ArrayList<String>()
        lines.add(tr("识别为：{0}", parsed.format))
        lines.add(tr("新增 {0} 条", stats.added) + if (stats.updated > 0) tr("，更新 {0} 条", stats.updated) else "")
        if (stats.unchanged > 0) lines.add(tr("{0} 条已存在，未改动", stats.unchanged))
        if (parsed.skipped > 0) lines.add(tr("{0} 行被跳过（缺少网址 / 密码、网址不是 http(s)、或重复）", parsed.skipped))
        if (parsed.totalRows == 0) lines.add(tr("文件里没有数据行"))
        ImportReport(tr("导入完成"), lines, true)
    } catch (e: PasswordCsv.FormatException) {
        ImportReport(tr("无法导入"), listOf(e.message ?: tr("文件格式不对")), false)
    } catch (e: Exception) {
        Diag.log("password import failed: ${e.javaClass.simpleName}")
        ImportReport(tr("导入失败"), listOf(tr("保存时出错，已全部撤销，没有导入任何密码")), false)
    }
}

/** 复制到剪贴板；[sensitive] 时标记为敏感内容，系统不在剪贴板预览里明文显示。 */
private fun copySecret(context: Context, label: String, text: String, sensitive: Boolean = false) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    cm.setPrimaryClip(clip)
    Toast.makeText(context, tr("已复制{0}", label), Toast.LENGTH_SHORT).show()
}

private fun formatTime(ms: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))
