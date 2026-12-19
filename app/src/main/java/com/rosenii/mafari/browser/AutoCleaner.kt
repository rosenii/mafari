/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import android.content.Context
import com.rosenii.mafari.appContainer
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.data.HistoryDao
import com.rosenii.mafari.download.DownloadState
import com.rosenii.mafari.download.Downloader
import com.rosenii.mafari.util.Diag
import java.util.Calendar

/**
 * 设置 → 数据 → 自动清理。
 *
 * 退出时清理（浏览记录 / 下载记录 / Cookies）按档位 [OFF] / [SESSION] / [HOURS6] / [TODAY] 决定清理范围：
 * - 本次：从本次启动（一次「会话」）开始之后产生的记录；
 * - 近 6 小时：此刻往前 6 小时内的记录；
 * - 当天：今天 0 点以来的记录。
 * 已下载文件按下载创建时间判断范围，连文件带记录一起删。
 * Cookie 没有时间信息（WebView / Gecko 都不提供），所以 Cookies 与网站缓存数据只分「关闭 / 清除」，非关闭档都清除全部。
 *
 * 「退出」= 主界面确实结束（返回退出 / 最近任务划掉，见 MainActivity.onDestroy）。进程被系统直接杀掉时
 * 收不到 onDestroy，所以会话开始时先记下「退出清理还没做」，下次启动补做一次（范围按上次会话算）。
 *
 * 启动时清理（应用缓存 / 已下载文件 / 网站缓存数据）每个进程一次。
 */
object AutoCleaner {

    const val OFF = 0
    const val SESSION = 1
    const val HOURS6 = 2
    const val TODAY = 3

    private const val PREFS = "mafari_autoclean"
    private const val KEY_SESSION_START = "session_start"
    private const val KEY_EXIT_PENDING = "exit_pending"
    private const val SIX_HOURS_MS = 6 * 60 * 60_000L

    @Volatile private var sessionActive = false
    @Volatile private var sessionStart = 0L
    @Volatile private var launchDone = false

    /** 上次会话没来得及做退出清理（进程被杀）时，在这里留着下次启动补做 */
    @Volatile private var carriedStart = 0L
    @Volatile private var carriedPending = false

    /** 档位对应的起点（毫秒时间戳）；关闭返回 null。记录时间 >= 起点的会被清掉。 */
    fun cutoffFor(mode: Int, sessionStart: Long, now: Long = System.currentTimeMillis()): Long? = when (mode) {
        SESSION -> sessionStart
        HOURS6 -> now - SIX_HOURS_MS
        TODAY -> Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        else -> null
    }

    /** MainActivity 创建时调用（可重复，每个会话只记一次）：记下会话起点，并标记「退出清理待做」 */
    fun beginSession(context: Context) {
        if (sessionActive) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!launchDone && prefs.getBoolean(KEY_EXIT_PENDING, false)) {
            carriedPending = true
            carriedStart = prefs.getLong(KEY_SESSION_START, 0L)
        }
        sessionStart = System.currentTimeMillis()
        sessionActive = true
        prefs.edit().putLong(KEY_SESSION_START, sessionStart).putBoolean(KEY_EXIT_PENDING, true).apply()
    }

    /**
     * 冷启动清理，每个进程一次，在 [Downloader.init] 之后调用（需要读到下载任务）。
     * 先补做上次被杀时漏掉的退出清理，再做启动时清理里依赖下载列表的「已下载文件」。
     * 应用缓存 / 网站缓存数据在更早的冷启动阶段已处理（见 CacheCleaner / CookieControl）。
     */
    fun runAfterStartup(context: Context, settings: AppSettings) {
        if (launchDone) return
        launchDone = true
        val app = context.applicationContext
        val pending = carriedPending
        val prevStart = carriedStart
        Thread {
            runCatching {
                if (pending) {
                    Diag.log("auto clean: catching up missed exit cleanup")
                    cleanOnExit(app, settings, prevStart, viaColdStart = true)
                }
                if (settings.autoCleanLaunchDownloads) deleteDownloadedFiles(app)
            }.onFailure { Diag.log("auto clean: startup failed: ${it.message}") }
        }.start()
    }

    /** 主界面确实结束时调用（MainActivity.onDestroy，isFinishing && !isChangingConfigurations） */
    fun onExit(context: Context, settings: AppSettings) {
        if (!sessionActive) return
        sessionActive = false
        val app = context.applicationContext
        val start = sessionStart
        // 进程随时可能被收掉：放在后台线程做，但主线程最多等一小会儿，尽量在进程结束前做完
        val t = Thread { runCatching { cleanOnExit(app, settings, start, viaColdStart = false) } }
        t.start()
        runCatching { t.join(EXIT_WAIT_MS) }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_EXIT_PENDING, false).apply()
    }

    private const val EXIT_WAIT_MS = 1500L

    private fun cleanOnExit(app: Context, settings: AppSettings, start: Long, viaColdStart: Boolean) {
        val now = System.currentTimeMillis()

        cutoffFor(settings.autoCleanExitHistory, start, now)?.let { cutoff ->
            if (viaColdStart) {
                // 界面还会用到：走历史库自己的写线程，清完会刷新首页「最近访问」
                app.appContainer.history.clearWithin((now - cutoff).coerceAtLeast(0L))
            } else {
                AppDatabase.get(app)?.let { db -> runCatching { HistoryDao.clearWithin(db, cutoff) } }
            }
        }

        // 已下载文件：连文件带记录一起删（先于「下载记录」处理）
        cutoffFor(settings.autoCleanExitFiles, start, now)?.let { cutoff ->
            Downloader.init(app)
            Downloader.tasks.toList()
                .filter { it.state == DownloadState.DONE && it.id / 1000 >= cutoff }
                .forEach { Downloader.delete(app, it.id, deleteFile = true) }
        }

        cutoffFor(settings.autoCleanExitDownloads, start, now)?.let { cutoff ->
            Downloader.init(app)
            // 任务 id = 创建时刻毫秒 × 1000 + 序号（见 Downloader.newId）。只清已结束的记录，不删文件；进行中 / 暂停的保留以便续传
            Downloader.tasks.toList()
                .filter { (it.state == DownloadState.DONE || it.state == DownloadState.FAILED) && it.id / 1000 >= cutoff }
                .forEach { Downloader.delete(app, it.id, deleteFile = false) }
        }

        val cookies = settings.autoCleanExitCookies != OFF
        val storage = settings.autoCleanExitSiteData != OFF
        if (cookies || storage) {
            if (viaColdStart) {
                // 补做：此时 Gecko 运行时可能还没建，走启动清理的挂起机制
                CookieControl.runLaunchClear(settings, cookies = cookies, storage = storage)
            } else {
                CookieControl.clearOnExit(app, cookies, storage)
            }
        }
    }

    /** 启动时：删除所有已完成下载的文件及记录（进行中 / 暂停 / 失败的任务不动） */
    private fun deleteDownloadedFiles(app: Context) {
        Downloader.init(app)
        Downloader.tasks.toList()
            .filter { it.state == DownloadState.DONE }
            .forEach { Downloader.delete(app, it.id, deleteFile = true) }
    }
}
