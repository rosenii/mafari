/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * GitHub 访问线路：**先直连**，直连不通时才退到用户自己填写的镜像前缀（并发探测，先通者优先）。
 * 镜像规则：`前缀 + 完整 https URL`（与 gh-proxy / ghfast 等一致）。
 *
 * 镜像列表由用户在「设置 → 更多 → 数据 → 镜像加速」里填写，应用不再内置任何第三方镜像；列表为空时只直连。
 *
 * 约定：镜像只在「用户主动触发」的操作里作为回退使用（手动检查更新、点「下载」、加载 GitHub 上的脚本图标），
 * 后台自动检测一律只直连，不会在用户不知情时向第三方镜像发请求。
 */
object GitHubAccelerate {

    /** 用户填写的镜像前缀（已规范化，均以 `https://` 开头、以 `/` 结尾）。由 AppSettings 加载 / 修改时写入。 */
    @Volatile
    var userPrefixes: List<String> = emptyList()

    /** 全部线路：空串 = 直连，后面是用户的镜像前缀 */
    private val MIRRORS: List<String> get() = listOf("") + userPrefixes

    /**
     * 把用户输入规范化成镜像前缀：去空白；缺协议补 `https://`；拒绝 http（镜像一律 https）和带空格 / 无主机名的输入；
     * 末尾补 `/`。不合法返回 null。
     */
    fun normalizePrefix(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return null
        if (s.startsWith("http://", ignoreCase = true)) return null
        if (!s.startsWith("https://", ignoreCase = true)) {
            if (s.contains("://")) return null
            s = "https://$s"
        }
        val host = runCatching { java.net.URI(s).host }.getOrNull()
        if (host.isNullOrEmpty() || !host.contains('.')) return null
        // 形如 https://x.com/?url= 的带查询前缀不补斜杠
        if (!s.endsWith("/") && !s.contains('?')) s += "/"
        return "https://" + s.substring("https://".length)
    }

    /**
     * 解析多行 / 逗号分隔的输入，返回 (规范化去重后的前缀, 不合法的原始行)。
     */
    fun parsePrefixes(text: String): Pair<List<String>, List<String>> {
        val ok = LinkedHashSet<String>()
        val bad = ArrayList<String>()
        text.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val n = normalizePrefix(line)
            if (n != null) ok.add(n) else bad.add(line)
        }
        return ok.toList() to bad
    }

    /** 把绝对 URL 映射到某条线；prefix 为空则原样返回 */
    fun map(url: String, prefix: String): String =
        if (prefix.isEmpty()) url else prefix + url

    /**
     * 多线并发请求，最先返回非 null 的结果胜出（连通者优先）。
     * [timeoutMs] 为整体等待上限。
     */
    fun <T> raceFirst(timeoutMs: Long, fetchers: List<() -> T?>): T? {
        if (fetchers.isEmpty()) return null
        val pool = Executors.newFixedThreadPool(fetchers.size.coerceAtMost(8))
        val completion = ExecutorCompletionService<T?>(pool)
        try {
            fetchers.forEach { f ->
                completion.submit(java.util.concurrent.Callable {
                    runCatching { f() }.getOrNull()
                })
            }
            val deadline = System.nanoTime() + timeoutMs * 1_000_000
            while (true) {
                val leftMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (leftMs <= 0) break
                val future = completion.poll(leftMs, TimeUnit.MILLISECONDS) ?: break
                val value = runCatching { future.get() }.getOrNull()
                if (value != null) return value
            }
            return null
        } finally {
            pool.shutdownNow()
        }
    }

    /** 对候选 URL 做连通探测（GET + Range，兼容不支持 HEAD 的镜像） */
    fun probe(url: String, timeoutMs: Int = 4000): Boolean = runCatching {
        HttpFetcher.requireHttps(url) // 镜像与直连一律 https
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("User-Agent", "mafari")
            setRequestProperty("Accept", "*/*")
        }
        try {
            val code = connection.responseCode
            code in 200..299 || code == 206
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)

    /**
     * 并发探测直连与全部加速前缀，返回第一条可连通的映射 URL；全失败返回 null。
     * [rawUrl] 为完整 https 地址（api 或 release 资源）。
     */
    fun resolveReachable(rawUrl: String, timeoutMs: Long = 6000): String? {
        val candidates = MIRRORS.map { prefix -> map(rawUrl, prefix) }
        val fetchers: List<() -> String?> = candidates.map { mapped ->
            { if (probe(mapped)) mapped else null }
        }
        return raceFirst(timeoutMs, fetchers)
    }

    /** 映射后的下载 URL：直连可达就用直连；不通才并发探测镜像，全失败退回直连 */
    fun pickDownloadUrl(rawUrl: String): String {
        if (probe(rawUrl, 4000)) return rawUrl
        val mirrors = MIRRORS.filter { it.isNotEmpty() }.map { map(rawUrl, it) }
        val hit = raceFirst(6000, mirrors.map { m -> { if (probe(m)) m else null } })
        return hit ?: rawUrl
    }

    /**
     * 先直连，失败（返回 null）且 [allowMirrors] 为 true 时才并发尝试镜像。
     * [fetch] 拿到的是已映射好的完整 URL。
     */
    fun <T> directThenMirrors(url: String, allowMirrors: Boolean, directTimeoutMs: Long, mirrorTimeoutMs: Long, fetch: (String) -> T?): T? {
        val direct = raceFirst(directTimeoutMs, listOf { fetch(url) })
        if (direct != null || !allowMirrors) return direct
        val mirrors = MIRRORS.filter { it.isNotEmpty() }.map { prefix -> { fetch(map(url, prefix)) } }
        return raceFirst(mirrorTimeoutMs, mirrors)
    }
}
