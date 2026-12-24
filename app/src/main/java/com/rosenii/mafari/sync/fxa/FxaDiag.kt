/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.sync.fxa

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 帐户恢复诊断日志：写在应用私有目录，跨进程被杀保留，由用户在帐户页手动复制。
 * 写入前抹掉邮箱和长串（令牌 / 密钥 / 设备 ID）；不记录请求头、请求体和查询参数。
 */
internal object FxaDiag {
    private const val MAX_CHARS = 40_000
    private val email = Regex("[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,}")
    private val secret = Regex("(?<![A-Za-z0-9_.-])(?=[A-Za-z0-9_-]*[0-9])[A-Za-z0-9_-]{20,}")

    @Volatile private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "fxa_diag.log")
        add("———— 进程启动 pid=${android.os.Process.myPid()}")
    }

    @Synchronized
    fun add(message: String) {
        val f = file ?: return
        runCatching {
            val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val clean = secret.replace(email.replace(message, "<邮箱>"), "<已隐藏>").take(600)
            f.appendText("$time $clean\n")
            if (f.length() > MAX_CHARS * 2) f.writeText(f.readText().takeLast(MAX_CHARS))
        }
    }

    @Synchronized
    fun read(): String = runCatching { file?.readText()?.takeLast(MAX_CHARS) }.getOrNull().orEmpty()
}
