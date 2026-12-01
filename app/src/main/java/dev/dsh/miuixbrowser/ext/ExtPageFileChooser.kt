/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient

/**
 * 拓展页面（popup / options）里的 `<input type="file">`（例如 floccus 的「导入配置」）：
 * WebView 只有实现 [WebChromeClient.onShowFileChooser] 才会唤起系统选择器，否则点按没有任何反应。
 *
 * 拓展页面宿主没有 Activity，所以由 MainActivity 注册 ActivityResultLauncher 后通过 [install] 接上；
 * 同一时刻只保留一个待回调（WebView 在未回调时再次请求，先按取消收尾，避免悬空）。
 */
object ExtPageFileChooser {
    private var launcher: ((acceptTypes: Array<String>) -> Boolean)? = null
    private var pending: ValueCallback<Array<Uri>>? = null

    fun install(open: ((acceptTypes: Array<String>) -> Boolean)?) {
        launcher = open
        if (open == null) cancel()
    }

    /** WebChromeClient 回调入口；没有安装 launcher（例如非主 Activity 场景）时返回 false。 */
    fun open(params: WebChromeClient.FileChooserParams?, callback: ValueCallback<Array<Uri>>): Boolean {
        val l = launcher ?: return false
        pending?.let { runCatching { it.onReceiveValue(null) } }
        pending = callback
        val types = params?.acceptTypes?.filter { it.isNotBlank() }.orEmpty().toTypedArray()
        return try {
            if (!l(types)) {
                pending = null
                false
            } else {
                true
            }
        } catch (_: Throwable) {
            pending = null
            false
        }
    }

    /** 选择器返回：把结果交回 WebView；[uris] 为 null 表示取消。 */
    fun deliver(uris: Array<Uri>?) {
        val cb = pending
        pending = null
        runCatching { cb?.onReceiveValue(uris) }
    }

    fun cancel() = deliver(null)
}
