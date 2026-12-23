/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.browser.AutoCleaner
import com.rosenii.mafari.browser.BrowserState
import com.rosenii.mafari.browser.CookieControl
import com.rosenii.mafari.browser.ShortcutHelper
import com.rosenii.mafari.data.FavoritesStore
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.gecko.GeckoDebug
import com.rosenii.mafari.ext.ExtPageFileChooser
import com.rosenii.mafari.engine.gecko.GeckoViewLifecycle
import com.rosenii.mafari.script.ExtensionStore
import com.rosenii.mafari.ui.AppIconManager
import com.rosenii.mafari.browser.AppShortcuts
import com.rosenii.mafari.ui.BrowserScreen
import com.rosenii.mafari.ui.LocalBlurMode
import com.rosenii.mafari.ui.StartupSkeleton
import com.rosenii.mafari.util.Diag
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {

    /** 局域网访问权限（Android 17 / targetSdk 37 起必需）：DLNA 投屏搜索前调用，结果回调在主线程 */
    private var localNetCallback: ((Boolean) -> Unit)? = null
    private val localNetLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cb = localNetCallback
        localNetCallback = null
        cb?.invoke(ok)
    }

    /** 拓展页面（floccus 的「导入配置」等）拉起的系统文件选择器 */
    private val extFileLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        ExtPageFileChooser.deliver(uris?.toTypedArray())
    }

    fun withLocalNetworkPermission(onResult: (Boolean) -> Unit) {
        val perm = "android.permission.ACCESS_LOCAL_NETWORK"
        // 低于 Android 17 没有这个权限，也不拦截局域网访问
        if (Build.VERSION.SDK_INT < 37 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
            return
        }
        localNetCallback = onResult
        localNetLauncher.launch(perm)
    }

    /** 从其他应用点链接进来时要打开的地址 */
    private val incomingUrl = mutableStateOf<String?>(null)

    /** 点下载通知进来时要求打开下载页 */
    private val openDownloads = mutableStateOf(false)

    /** 长按应用图标的快捷方式要执行的动作（见 [AppShortcuts]）；BrowserScreen 执行完置空 */
    private val shortcutAction = mutableStateOf<String?>(null)

    /** 桌面「书架」独立入口要求直接打开书架 */
    private val openBookshelf = mutableStateOf(false)

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val EXTRA_OPEN_BOOKSHELF = "open_bookshelf"
    }

    private fun consumeOpenBookshelf(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_BOOKSHELF, false) == true) {
            openBookshelf.value = true
            intent.removeExtra(EXTRA_OPEN_BOOKSHELF)
        }
    }

    private fun consumeShortcut(intent: Intent?) {
        if (intent?.action != AppShortcuts.ACTION) return
        val id = intent.getStringExtra(AppShortcuts.EXTRA_ACTION) ?: return
        // 取走后抹掉，Activity 被系统重建时 intent 还是这一条，不能再执行一次
        intent.removeExtra(AppShortcuts.EXTRA_ACTION)
        shortcutAction.value = id
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        GmNotifications.consumeClick(intent)
        consumeOpenDownloads(intent)
        consumeViewIntent(intent)
        consumeOpenBookshelf(intent)
        consumeShortcut(intent)
    }

    private fun consumeOpenDownloads(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) == true) {
            openDownloads.value = true
            intent.removeExtra(EXTRA_OPEN_DOWNLOADS)
        }
    }

    private fun consumeViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        val scheme = data.scheme?.lowercase() ?: return
        // 「打开方式」里的 HTML 文件：HtmlOpenActivity 拷成本地副本后交过来。MainActivity 是导出的，
        // 所以只认本应用拷出来的副本，其余 file:// 一律忽略；本地文件不受「链接打开方式」影响
        if (scheme == "file") {
            if (com.rosenii.mafari.util.LocalHtml.isOpenedFile(this, data)) incomingUrl.value = data.toString()
            return
        }
        if (scheme != "http" && scheme != "https") return
        // 桌面快捷方式（Gecko）：固定在应用内打开，不受「链接打开方式」影响
        if (intent.getBooleanExtra(ShortcutHelper.EXTRA_FROM_SHORTCUT, false)) {
            intent.removeExtra(ShortcutHelper.EXTRA_FROM_SHORTCUT)
            incomingUrl.value = data.toString()
            return
        }
        val settings = appContainer.settings
        when (settings.linkOpenMode) {
            // 1（自定义标签页）由 LinkDispatchActivity 在入口处就分流了；能走到这里的都在应用内打开
            2 -> forwardToOtherBrowser(data)
            else -> incomingUrl.value = data.toString()
        }
    }

    /** 设置里选了「交给其他浏览器」时，弹出选择器并排除自己 */
    private fun forwardToOtherBrowser(uri: Uri) {
        runCatching {
            val view = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
            val chooser = Intent.createChooser(view, tr("打开链接")).apply {
                putExtra(
                    Intent.EXTRA_EXCLUDE_COMPONENTS,
                    arrayOf(
                        ComponentName(this@MainActivity, MainActivity::class.java),
                        ComponentName(this@MainActivity, LinkDispatchActivity::class.java),
                    ),
                )
            }
            startActivity(chooser)
        }
    }

    /** 图标切换推迟到离开应用时再生效，避免正在前台的入口被停用导致界面被系统关掉 */
    // Gecko 前后台切换：退到后台前抓帧、停止后盖图、切回后撤图，避免切回应用时网页黑几秒
    override fun onPause() {
        if (EngineSupport.GECKO_BUNDLED) GeckoViewLifecycle.onPause()
        super.onPause()
    }

    /** 离开主界面是因为本应用自己打开了别的页面（文件选择、分享等），不算退到后台 */
    private var openedOtherActivity = false

    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int, options: Bundle?) {
        openedOtherActivity = true
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun onResume() {
        super.onResume()
        openedOtherActivity = false
        if (EngineSupport.GECKO_BUNDLED) {
            GeckoViewLifecycle.onResume()
            GeckoDebug.refreshSystemFont()
        }
    }

    // 系统内存吃紧：收紧后台 Gecko 引擎的数量（回收的标签再切回时从库里恢复）
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 10 = RUNNING_LOW，15 = RUNNING_CRITICAL，>= 40 = 应用进了后台 LRU 列表；20（界面不可见）每次退后台都会来，不算
        if (EngineSupport.GECKO_BUNDLED && (level == 10 || level == 15 || level >= 40)) BrowserState.trimCurrent()
    }

    // 画中画：按 Home / 切任务时，若脚本播放器正在全屏播放，进入系统画中画（见 script/MediaHost.kt）
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        com.rosenii.mafari.script.MediaHost.onUserLeaveHint(this)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.rosenii.mafari.script.MediaHost.onPipModeChanged(this, isInPictureInPictureMode)
    }

    override fun onStop() {
        // 刚进画中画时个别系统会先回调一次 onStop：这不是退到后台，别暂停。关闭画中画小窗（✕）走的是真正的 onStop，照常暂停
        val keepPlaying = com.rosenii.mafari.script.MediaHost.keepPlayingOnStop()
        if (!keepPlaying) {
            if (EngineSupport.GECKO_BUNDLED) GeckoViewLifecycle.onStop()
            // 退到后台：所有标签的媒体都暂停（两种内核）
            BrowserState.pauseMediaCurrent()
        }
        // 换过图标：切到后台 / 进多任务时就应用。之后进程可能直接被杀，等不到 onDestroy。
        // 停用旧 alias 时系统可能移除本任务，所以只在用户手动改过图标后做这一次
        if (AppIconManager.pendingUserChange && !keepPlaying && !openedOtherActivity &&
            !isChangingConfigurations && !isFinishing
        ) {
            AppIconManager.pendingUserChange = false
            runCatching { AppIconManager.sync(this) }
        }
        super.onStop()
        FavoritesStore.flushCurrent()
        ExtensionStore.flushCurrent()
        BrowserState.flushCurrent()
        // WebView 的 Cookie 是异步落盘的；进程随后可能被系统回收，退后台前确保登录 Cookie 已经写入磁盘
        CookieControl.flush(applicationContext)
        // 深浅色引起的图标切换不在上面做：停用 alias 会让最近任务卡片消失，等任务确实结束时再换（见 onDestroy）
    }

    // 系统深浅色切换（显示模式为跟随系统时）：这里不能碰桌面图标。
    // 之前在后台收到切换就立刻启用 / 停用图标 alias，系统（尤其是 MIUI / HyperOS）会因为「当前任务的入口组件被停用」
    // 而直接结束应用任务，表现为系统自动切换深浅色后软件闪退。图标改为只在主界面真正结束（onDestroy，isFinishing）时同步，
    // 下次退出应用后自然换成与当前深浅色匹配的图标；退到后台（onStop）同样不能换，否则最近任务里的卡片会消失。
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashLogger()
        // 拓展页面里的 <input type="file">：没有 launcher 时点按没有任何反应（floccus 导入配置）
        ExtPageFileChooser.install { types ->
            runCatching { extFileLauncher.launch(filePickerMimes(types)) }.isSuccess
        }
        // 系统重建 Activity（savedInstanceState != null）时 intent 还是当初那条，不能再重复打开一次链接
        if (savedInstanceState == null) {
            consumeOpenDownloads(intent)
            consumeViewIntent(intent)
            consumeOpenBookshelf(intent)
            consumeShortcut(intent)
        }
        StartupCoordinator.onActivityCreate(this)

        // 全屏沉浸：内容画到状态栏和手势小白条下面，小白条保留可见。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }


        setContent {
            val context = LocalContext.current
            val settings = remember { context.appContainer.settings }
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            val mode = when (settings.themeMode) {
                1 -> ColorSchemeMode.Light
                2 -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            }
            val themeController = remember(mode) { ThemeController(mode) }
            MiuixTheme(controller = themeController) {
                com.rosenii.mafari.ui.GlassLook.update(settings.blurMode, settings.glassParams)
                CompositionLocalProvider(
                    LocalBlurMode provides settings.blurMode,
                    com.rosenii.mafari.ui.LocalGlassParams provides settings.glassParams,
                    com.rosenii.mafari.ui.LocalLiquidParams provides settings.liquidParams,
                ) {
                    // 首帧先画一个与主题底色一致的占位面：BrowserScreen 首次组合要同步读加密库（标签 / 书签 / 脚本），
                    // 库还没打开时直接组合会把主线程卡住 1~2 秒，系统启动画面（白屏）也就一直收不起来。
                    // 库在后台线程等好之后再组合 BrowserScreen；库早已就绪（如界面重建）则直接组合，不闪占位。
                    val contentReady = remember { mutableStateOf(StartupCoordinator.isContentReady()) }
                    if (contentReady.value) {
                        BrowserScreen(
                            settings = settings,
                            initialUrl = incomingUrl.value,
                            onInitialUrlConsumed = { incomingUrl.value = null },
                            openDownloads = openDownloads.value,
                            onOpenDownloadsConsumed = { openDownloads.value = false },
                            openBookshelf = openBookshelf.value,
                            onOpenBookshelfConsumed = { openBookshelf.value = false },
                            shortcutAction = shortcutAction.value,
                            onShortcutConsumed = { shortcutAction.value = null },
                        )
                    } else {
                        remember { Diag.log("placeholder composed (db not ready yet)") }
                        StartupSkeleton()
                    }
                    LaunchedEffect(Unit) {
                        if (!contentReady.value) {
                            StartupCoordinator.awaitContentReady(context)
                            contentReady.value = true
                            Diag.log("gate open: db ready, composing BrowserScreen")
                        }
                        // Firefox 同步预热排在界面真正出来之后（此前是首帧后 3 秒，现在首帧提前了，不能再和加密库打开抢资源）
                        StartupCoordinator.onContentShown(this@MainActivity)
                        // 通知权限：首屏稳定之后再申请（系统弹窗不再叠在启动画面上，也不占冷启动主线程）
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            kotlinx.coroutines.delay(1_500L)
                            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
                            }
                        }
                    }
                }
            }
        }
    }

    /** 把未捕获异常写到应用外部目录，方便没有 adb 时排查。 */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val dir = externalMediaDirs.firstOrNull() ?: getExternalFilesDir(null) ?: filesDir
                dir.mkdirs()
                val file = java.io.File(dir, "crash.txt")
                file.writeText(
                    buildString {
                        appendLine("time=" + java.util.Date())
                        appendLine("thread=" + thread.name)
                        appendLine(com.rosenii.mafari.util.Diag.redactUrls(error.toString()))
                        com.rosenii.mafari.util.Diag.redactUrls(error.stackTraceToString()).lines().take(80).forEach { appendLine(it) }
                    },
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    override fun onDestroy() {
        ExtPageFileChooser.install(null)
        // 用户在最近任务里划掉卡片 / 返回退出 → 主界面确实在结束，此时任务已在被移除，换桌面图标不会再影响后台卡片。
        // 换配置重建、系统回收后台 Activity（isFinishing = false）都不动。
        if (isFinishing && !isChangingConfigurations) runCatching { AppIconManager.sync(this) }
        // 自动清理 → 退出时清理：主界面确实结束才做（换配置重建不算）
        if (isFinishing && !isChangingConfigurations) runCatching { AutoCleaner.onExit(this, appContainer.settings) }
        super.onDestroy()
    }

    /** 拓展给的 accept 类型可能是扩展名或 MIME；统一成系统选择器认识的 MIME。 */
    private fun filePickerMimes(accept: Array<String>): Array<String> {
        val mapped = accept.mapNotNull { raw ->
            val t = raw.trim().lowercase()
            when {
                t.isEmpty() || t == "*/*" -> null
                t.startsWith(".") -> when (t) {
                    ".json" -> "application/json"
                    ".txt" -> "text/plain"
                    ".html", ".htm" -> "text/html"
                    ".xml" -> "text/xml"
                    ".zip" -> "application/zip"
                    else -> null
                }
                '/' in t -> t
                else -> null
            }
        }.distinct()
        return mapped.toTypedArray().ifEmpty { arrayOf("*/*") }
    }
}
