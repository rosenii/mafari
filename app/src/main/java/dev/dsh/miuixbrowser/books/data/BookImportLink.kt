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
 * 网页上的「一键导入到开源阅读（Legado）」链接：
 * - `legado://import/bookSource?src=…` / `legado://import/rssSource?src=…`
 * - 旧写法 `yuedu://booksource/importonline?src=…` / `yuedu://rsssource/importonline?src=…`
 *
 * 浏览器截下这类链接，不再唤起别的应用，而是把 `src` 里的订阅地址交给书架导入。
 * 只认 src 是 http(s) 地址的写法；src 直接内嵌 JSON、或导入替换规则 / 主题等其他类型的链接不处理，照旧走「打开其他应用」。
 */
object BookImportLink {
    private val KINDS = setOf(
        "legado://import/booksource", "legado://import/rsssource",
        "yuedu://booksource/importonline", "yuedu://rsssource/importonline",
    )

    /** 是书源 / 订阅源导入链接就返回其中的 http(s) 订阅地址，否则 null。 */
    fun parse(link: String): String? {
        val raw = link.trim()
        val head = raw.substringBefore('?').trimEnd('/').lowercase()
        if (head !in KINDS) return null
        val query = raw.substringAfter('?', "").substringBefore('#')
        val src = query.split('&').firstOrNull { it.startsWith("src=", ignoreCase = true) }
            ?.substringAfter('=')?.takeIf { it.isNotEmpty() } ?: return null
        val url = runCatching { URLDecoder.decode(src, "UTF-8") }.getOrNull()?.trim() ?: return null
        return url.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }
}

/** 被截下的导入请求：浏览主界面写入，书架页打开后取走并开始导入。 */
object BookImportInbox {
    var pending by mutableStateOf<String?>(null)
}
