/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.sniff

import com.rosenii.mafari.util.readAtMost
import com.rosenii.mafari.util.Diag
import java.net.HttpURLConnection
import java.net.URL

/**
 * 用 YouTube 其他客户端的 innertube `player` 接口解析视频流（见 [YouTube]）。阻塞网络，必须在 IO 线程调用。
 * 按 [YouTube.CLIENTS] 的顺序逐个试，第一个拿到可播流的为准；全都不行返回 null（页面里照常播放，只是列表里没有这条）。
 */
object YouTubeResolver {

    /** 解析成功的一组条目 + 实际用到的客户端 UA（googlevideo 的流地址按它校验，播放时要带同一个 UA） */
    class Result(val items: List<SniffedMedia>, val title: String, val clientName: String)

    private val cache = object : LinkedHashMap<String, Pair<Long, Result>>(8, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, Result>>?) = size > 8
    }
    private const val TTL_MS = 10 * 60 * 1000L

    @Synchronized private fun cached(id: String): Result? =
        cache[id]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.second

    @Synchronized private fun remember(id: String, r: Result) { cache[id] = System.currentTimeMillis() to r }

    /** 手动「重新嗅探」：丢掉这个视频的缓存结果，下一次 [resolve] 重新请求 */
    @Synchronized fun invalidate(id: String) { cache.remove(id) }

    /**
     * 逐条探一下解析出来的地址能不能真的取到（原生请求，带上和播放器一样的 UA / Referer / Origin），
     * 只剔除明确失败的（HTTP 403 / 404 / 410，或 HLS 清单不是 #EXTM3U）：这类条目放进列表只会点了播不出来。
     * 网络错误 / 超时当作「不确定」保留。阻塞，必须在 IO 线程调用；各条并行，总耗时不超过 [PROBE_TOTAL_MS]。
     * [pageUa]：条目没带 UA（页内解析的）时播放器用的当前页 UA。
     */
    fun validate(items: List<SniffedMedia>, pageUa: String): List<SniffedMedia> {
        if (items.isEmpty()) return items
        val alive = arrayOfNulls<Boolean>(items.size)
        val threads = items.mapIndexed { i, m ->
            Thread({ alive[i] = runCatching { probeAlive(m, pageUa) }.getOrDefault(true) }, "yt-probe").also { it.isDaemon = true; it.start() }
        }
        val end = System.currentTimeMillis() + PROBE_TOTAL_MS
        threads.forEach { t -> t.join(maxOf(1L, end - System.currentTimeMillis())) }
        val kept = items.filterIndexed { i, _ -> alive[i] != false }
        if (kept.size != items.size) {
            Diag.log("youtube validate: dropped ${items.size - kept.size}/${items.size} unplayable (${items.filterIndexed { i, _ -> alive[i] == false }.joinToString { it.type + ":" + it.label.removePrefix("YouTube · ") }})")
        }
        return kept
    }

    private const val PROBE_TOTAL_MS = 7000L

    /** false = 明确取不到；true = 能取到或说不准 */
    private fun probeAlive(m: SniffedMedia, pageUa: String): Boolean {
        val c = URL(m.url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 4000
            c.readTimeout = 5000
            val ua = m.ua.ifBlank { pageUa }
            if (ua.isNotBlank()) c.setRequestProperty("User-Agent", ua)
            if (m.referer.isNotBlank()) c.setRequestProperty("Referer", m.referer)
            if (m.origin.isNotBlank()) c.setRequestProperty("Origin", m.origin)
            if (m.type != "hls") c.setRequestProperty("Range", "bytes=0-1")
            val code = c.responseCode
            if (code == 403 || code == 404 || code == 410) return false
            if (m.type == "hls" && code in 200..299) {
                val head = c.inputStream.use { it.readAtMost(64).toString(Charsets.UTF_8) }
                if (!head.trimStart().startsWith("#EXTM3U")) return false
            }
            return true
        } catch (_: Exception) {
            return true
        } finally {
            c.disconnect()
        }
    }

    /** [cookie]：页面里 youtube.com 的 Cookie（WebView 取得到，Gecko 传空）；只有 [YouTube.Client.withCookies] 的客户端会带 */
    fun resolve(videoId: String, cookie: String = "", visitorData0: String = ""): Result? {
        cached(videoId)?.let { Diag.log("youtube $videoId: cache hit (${it.clientName})"); return it }
        Diag.log("youtube $videoId: resolving")
        // 依次试各客户端；沿用第一次响应里的 visitorData（同一个访客身份）；都被拒且有页面 Cookie 时，免 PO Token 的几个再带 Cookie 试一轮
        var visitor = visitorData0
        val attempts = YouTube.CLIENTS.map { it to false } +
            if (cookie.isNotBlank()) YouTube.CLIENTS.filter { !it.withCookies }.map { it to true } else emptyList()
        // 只要还没拿到 HLS 就继续试下一个客户端：visionOS / Android VR 常常只返回 360p 合流 mp4，
        // 之前「第一个有流的为准」会让只有 iOS / 网页端才给的 HLS（自适应清晰度、能下载带声音的高清）永远出不来。
        val collected = ArrayList<SniffedMedia>()
        var title = ""
        var firstClient = ""
        for ((client, useCookie) in attempts) {
            val tag = client.name + if (useCookie && !client.withCookies) "+cookie" else ""
            val parsed = runCatching { fetch(videoId, client, if (useCookie || client.withCookies) cookie else "", visitor) }
                .onFailure { Diag.log("youtube $tag: ${it.message}") }
                .getOrNull() ?: continue
            if (parsed.visitorData.isNotBlank()) visitor = parsed.visitorData
            if (parsed.streams.isEmpty()) {
                Diag.log("youtube $tag: no streams (${parsed.reason})")
                continue
            }
            val items = toItems(videoId, parsed, client.userAgent)
            Diag.log("youtube $tag: ${items.size} streams (${items.joinToString { it.type + (if (it.label.isNotBlank()) ":" + it.label.removePrefix("YouTube · ") else "") }})")
            if (title.isEmpty()) title = parsed.title
            if (firstClient.isEmpty()) firstClient = client.name
            items.forEach { n -> if (collected.none { it.url == n.url }) collected += n }
            if (items.any { it.type == "hls" }) break
        }
        if (collected.isEmpty()) {
            Diag.log("youtube $videoId: all clients failed")
            return null
        }
        if (collected.none { it.type == "hls" }) Diag.log("youtube $videoId: no HLS from any client")
        // HLS 排最前（自适应 / 可选清晰度 / 下载带声音）；其余保持原顺序
        val ordered = collected.filter { it.type == "hls" } + collected.filter { it.type != "hls" }
        return Result(ordered, title, firstClient).also { if (ordered.any { it.type == "hls" }) remember(videoId, it) }
    }

    /** [ua] 空 = 播放时用当前页的 UA（页面自己的播放器响应 / 页内请求） */
    fun toItems(videoId: String, parsed: YouTube.Parsed, ua: String): List<SniffedMedia> = parsed.streams.map { s ->
        SniffedMedia(
            url = s.url, type = s.type, host = MediaSniff.hostOf(s.url),
            size = s.size, durationMs = s.durationMs,
            referer = YouTube.ORIGIN + "/", origin = YouTube.ORIGIN,
            label = "YouTube · " + s.label,
            ua = ua,
            source = YouTube.SOURCE_PREFIX + videoId,
            manualOnly = true,
        )
    }

    fun remember(videoId: String, items: List<SniffedMedia>, title: String, name: String): Result =
        Result(items, title, name).also { remember(videoId, it) }

    private fun fetch(videoId: String, client: YouTube.Client, cookie: String, visitor: String): YouTube.Parsed {
        val c = URL(YouTube.PLAYER_ENDPOINT).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", client.userAgent)
            c.setRequestProperty("Origin", YouTube.ORIGIN)
            c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            c.setRequestProperty("X-YouTube-Client-Name", client.clientId.toString())
            c.setRequestProperty("X-YouTube-Client-Version", client.version)
            if (cookie.isNotBlank()) c.setRequestProperty("Cookie", cookie)
            if (visitor.isNotBlank()) c.setRequestProperty("X-Goog-Visitor-Id", visitor)
            c.outputStream.use { it.write(YouTube.playerBody(videoId, client, visitor).toByteArray(Charsets.UTF_8)) }
            if (c.responseCode !in 200..299) error("${client.name} HTTP ${c.responseCode}")
            val text = c.inputStream.use { it.readAtMost(4 * 1024 * 1024).toString(Charsets.UTF_8) }
            return YouTube.parse(text)
        } finally {
            c.disconnect()
        }
    }
}
