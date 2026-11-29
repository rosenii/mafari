/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.tts

import android.content.Context
import dev.dsh.miuixbrowser.net.HttpFetcher

/**
 * 从网页上的 Legado 语音源链接（`legado://import/httpTTS?src=…`）导入订阅。
 * 与朗读面板里的「导入订阅」共用同一套解析 / 去重逻辑，但可以在任意协程里调用。
 */
object SpeechEngineImportUrl {
    class Result(
        val groupKey: String,
        val groupName: String,
        val engines: Int,
        val added: Int,
        val skipped: Int,
        val unsupported: List<String>,
    )

    /** 阻塞调用，放在 IO 线程。失败抛异常（消息可直接展示）。 */
    fun importFromUrl(context: Context, url: String): Result {
        val u = url.trim()
        require(u.startsWith("http://", true) || u.startsWith("https://", true)) {
            dev.dsh.miuixbrowser.i18n.tr("请输入 http / https 链接")
        }
        SpeechEngineStore.load(context)
        val text = HttpFetcher
            .get(u, HttpFetcher.Options(maxBytes = 4 * 1024 * 1024, readTimeoutMs = 20_000))
            .bytes.toString(Charsets.UTF_8)
        val parsed = SpeechEngineImport.parse(text)
        val groupKey = "url:$u"
        val defaultName = u.substringAfter("://").trimEnd('/').take(60)
        val groupName = parsed.title.ifBlank { defaultName }
        val added = SpeechEngineStore.importAll(context, parsed.engines, groupKey, groupName)
        return Result(groupKey, groupName, parsed.engines.size, added, parsed.skipped, parsed.unsupported)
    }
}
