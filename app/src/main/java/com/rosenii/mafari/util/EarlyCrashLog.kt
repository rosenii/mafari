/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.util.Date

/**
 * 进程最早阶段（Application.attachBaseContext）安装的崩溃记录，用于排查点开图标就闪退。
 * 写到 Android/media/<包名>/：crash.txt 是 Java 异常；last_exit.txt 是上一次进程的退出原因（Android 11+，
 * 含原生崩溃）；Android 12+ 的原生崩溃另存 tombstone.bin。
 */
object EarlyCrashLog {
    fun install(context: Context) {
        val dir = runCatching { context.externalMediaDirs.firstOrNull() }.getOrNull() ?: context.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                dir.mkdirs()
                File(dir, "crash.txt").writeText(
                    "time=${Date()}\nsdk=${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                        "thread=${thread.name}\n" + Diag.redactUrls(error.stackTraceToString()).take(16_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
        runCatching { saveLastExit(context, dir) }
    }

    private fun saveLastExit(context: Context, dir: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
        if (exits.isEmpty()) return
        dir.mkdirs()
        File(dir, "last_exit.txt").writeText(
            exits.joinToString("\n") {
                "time=${Date(it.timestamp)} process=${it.processName} reason=${it.reason} " +
                    "status=${it.status} ${it.description.orEmpty()}"
            },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            exits.firstOrNull { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
                ?.traceInputStream?.use { input ->
                    File(dir, "tombstone.bin").outputStream().use { input.copyTo(it) }
                }
        }
    }
}
