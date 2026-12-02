/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.books.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.URLDecoder

/**
 * 网页上的书源 / 语音源「一键导入」链接（协议名沿用通用书源生态的约定，仅用于兼容解析）：
 * - `legado://import/bookSource?src=…`
 * - `legado://import/httpTTS?src=…`（朗读引擎订阅）
 * - 旧写法 `yuedu://booksource/importonline?src=…`
 *
 * 浏览器截下这类链接，不再唤起别的应用：书源交给书架导入，语音源直接在浏览器里导入。
 * 只认 src 是 http(s) 地址的写法；订阅源（rssSource）、src 直接内嵌 JSON、或其他类型的链接不处理，照旧走「打开其他应用」。
 */
object BookImportLink {
    enum class Kind { BOOK_SOURCE, TTS }

    /** 一次导入请求：订阅地址 + 类型（书源 / 语音源）。 */
    class Request(val url: String, val kind: Kind)

    private val KINDS = mapOf(
        "legado://import/booksource" to Kind.BOOK_SOURCE,
        "legado://import/httptts" to Kind.TTS,
        "yuedu://booksource/importonline" to Kind.BOOK_SOURCE,
    )

    /** 是书源 / 语音源导入链接就返回请求对象，否则 null。 */
    fun parseRequest(link: String): Request? {
        val raw = link.trim()
        val head = raw.substringBefore('?').trimEnd('/').lowercase()
        val kind = KINDS[head] ?: return null
        val query = raw.substringAfter('?', "").substringBefore('#')
        val src = query.split('&').firstOrNull { it.startsWith("src=", ignoreCase = true) }
            ?.substringAfter('=')?.takeIf { it.isNotEmpty() } ?: return null
        val url = runCatching { URLDecoder.decode(src, "UTF-8") }.getOrNull()?.trim() ?: return null
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        return Request(url, kind)
    }

    /** 兼容旧调用：只取导入地址。 */
    fun parse(link: String): String? = parseRequest(link)?.url
}

/** 被截下的导入请求：浏览主界面写入，书架页打开后取走并开始导入。语音源直接在浏览器里导入。 */
object BookImportInbox {
    var pending by mutableStateOf<BookImportLink.Request?>(null)
}
