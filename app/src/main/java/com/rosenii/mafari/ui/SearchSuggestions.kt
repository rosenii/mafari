/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.data.SearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * 地址栏全屏搜索页的搜索引擎建议。
 *
 * 只请求当前搜索引擎公开的补全接口，不携带 Cookie / 账号信息；网络失败、超时、接口格式变化都返回空列表，
 * 不影响本地历史建议和直接搜索。
 */
internal enum class SuggestionProvider { BAIDU, BING, GOOGLE, DUCKDUCKGO, UNKNOWN }

internal fun suggestionProviderFor(engine: SearchEngine): SuggestionProvider {
    val name = engine.name.lowercase(Locale.ROOT)
    val host = runCatching {
        URI(engine.template.replace("%s", "x")).host.orEmpty().lowercase(Locale.ROOT)
    }.getOrDefault("")
    return when {
        "baidu" in name || host == "baidu.com" || host.endsWith(".baidu.com") -> SuggestionProvider.BAIDU
        "必应" in name || "bing" in name || host == "bing.com" || host.endsWith(".bing.com") -> SuggestionProvider.BING
        "google" in name || host.contains("google.") -> SuggestionProvider.GOOGLE
        "duckduckgo" in name || host == "duckduckgo.com" || host.endsWith(".duckduckgo.com") -> SuggestionProvider.DUCKDUCKGO
        else -> SuggestionProvider.UNKNOWN
    }
}

/**
 * 把接口返回的 JSON / JSONP 转成去重后的建议词。
 * - 百度 sugrec: `{"g":[{"q":"..."}]}`
 * - Bing / Google / DuckDuckGo: `["query",["suggestion",...]]`
 */
internal fun parseSearchSuggestions(body: String, limit: Int = 10): List<String> {
    val text = body.trim()
    if (text.isEmpty() || limit <= 0) return emptyList()
    val raw = ArrayList<Any?>()
    runCatching {
        when {
            text.startsWith("[") -> {
                val arr = JSONArray(text)
                val list = arr.optJSONArray(1) ?: arr.optJSONArray(0)
                if (list != null) for (i in 0 until list.length()) raw.add(list.opt(i))
            }
            text.startsWith("{") -> {
                val obj = JSONObject(text)
                val list = obj.optJSONArray("g")
                if (list != null) for (i in 0 until list.length()) raw.add(list.opt(i))
            }
            else -> {
                // 兼容 JSONP：window.baidu.sug({...}) / callback([...])
                val start = text.indexOf('(')
                val end = text.lastIndexOf(')')
                if (start in 0 until end) {
                    return parseSearchSuggestions(text.substring(start + 1, end), limit)
                }
            }
        }
    }.onFailure {
        // 接口返回 HTML / 截断 JSON 时当没有建议，不影响直接搜索
        return emptyList()
    }
    val out = LinkedHashSet<String>()
    for (item in raw) {
        val value = when (item) {
            is String -> item
            is JSONObject -> item.optString("q").ifBlank { item.optString("phrase") }
            else -> ""
        }.trim()
        if (value.isNotEmpty()) out.add(value)
        if (out.size >= limit) break
    }
    return out.toList()
}

internal object SearchSuggestions {
    suspend fun fetch(engine: SearchEngine?, query: String): List<String> {
        val q = query.trim()
        if (engine == null || q.isEmpty() || q.length > 200) return emptyList()
        val provider = suggestionProviderFor(engine)
        val url = endpoint(provider, q) ?: return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                parseSearchSuggestions(httpGet(url))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    private fun endpoint(provider: SuggestionProvider, query: String): String? {
        val q = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        return when (provider) {
            SuggestionProvider.BAIDU ->
                "https://www.baidu.com/sugrec?pre=1&p=3&ie=utf-8&json=1&prod=pc&wd=$q"
            SuggestionProvider.BING ->
                "https://api.bing.com/osjson.aspx?query=$q"
            SuggestionProvider.GOOGLE ->
                "https://suggestqueries.google.com/complete/search?client=firefox&q=$q"
            SuggestionProvider.DUCKDUCKGO ->
                "https://duckduckgo.com/ac/?q=$q&type=list"
            SuggestionProvider.UNKNOWN -> null
        }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2_500
            readTimeout = 2_500
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept", "application/json,text/javascript,*/*;q=0.8")
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36",
            )
        }
        try {
            if (conn.responseCode !in 200..299) return ""
            val limit = 64 * 1024
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            conn.inputStream.use { input ->
                while (total < limit) {
                    val n = input.read(buf, 0, minOf(buf.size, limit - total))
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
            }
            return out.toString("UTF-8")
        } finally {
            runCatching { conn.disconnect() }
        }
    }
}
