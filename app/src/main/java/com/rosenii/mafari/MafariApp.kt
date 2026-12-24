/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import android.os.Build
import android.app.Application

/**
 * 持有进程级容器 [container]，并在主进程里启动 [StartupCoordinator]（加密库预热等，见该类）。
 * GeckoView 会拉起子进程（内容进程 / 隔离进程），它们也会走 Application.onCreate，
 * 但子进程不需要这份库，所以启动编排只在主进程里做。
 */
class MafariApp : Application() {

    /** 进程内共享的设置 / 书签 / 历史 / 拓展存储（懒创建，见 [AppContainer]）。 */
    lateinit var container: AppContainer
        private set

    /** [Application.getProcessName] 是 API 28；更低版本读 /proc。 */
    private fun currentProcessName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching { java.io.File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault(packageName)
        }

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.rosenii.mafari.util.EarlyCrashLog.install(base)
    }

    override fun onCreate() {
        super.onCreate()
        com.rosenii.mafari.i18n.I18n.init(this)
        container = AppContainer(this)
        // 书源脚本：下载文件的临时目录 + java.webView / startBrowserAwait 用的上下文
        com.rosenii.mafari.books.data.legado.LegadoEngine.cacheDir = java.io.File(cacheDir, "legado")
        com.rosenii.mafari.books.data.legado.LegadoWeb.appContext = this
        if (currentProcessName() == packageName) {
            StartupCoordinator.onProcessCreate(this)
        }
    }
}
