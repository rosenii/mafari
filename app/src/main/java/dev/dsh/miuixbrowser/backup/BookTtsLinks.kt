/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.backup

import android.content.Context
import dev.dsh.miuixbrowser.books.data.BookFeedImport
import dev.dsh.miuixbrowser.books.data.BookShelf
import dev.dsh.miuixbrowser.books.data.FeedStore
import dev.dsh.miuixbrowser.books.data.RemoteBookMeta
import dev.dsh.miuixbrowser.books.data.RemoteBooks
import dev.dsh.miuixbrowser.books.data.RemoteChapterMeta
import dev.dsh.miuixbrowser.books.data.legado.LegadoBook
import dev.dsh.miuixbrowser.books.data.legado.LegadoSourceStore
import dev.dsh.miuixbrowser.net.HttpFetcher
import dev.dsh.miuixbrowser.tts.SpeechEngineImportUrl
import dev.dsh.miuixbrowser.tts.SpeechEngineStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 备份里的「书籍和 TTS 引擎」：只存订阅链接和来自书源的书目定位，不存正文 / 规则 / 音频。
 * 恢复时按链接重新下载书源、订阅源、朗读引擎，并按书源重新拉取远端书的详情 / 目录。
 */
object BookTtsLinks {
    const val UNIT = "sources/links"

    class Result(val restored: Int, val skipped: Int, val failed: Int)

    /** 当前没有可备份的链接时返回 null；否则返回明文 JSON（外层由备份信封加密）。 */
    fun export(context: Context): String? {
        SpeechEngineStore.load(context)
        LegadoSourceStore.load(context)
        FeedStore.load(context)
        BookShelf.load(context)

        val tts = JSONArray()
        val seenTts = HashSet<String>()
        for (e in SpeechEngineStore.engines) {
            val key = e.groupKey
            if (!key.startsWith("url:")) continue
            val url = key.removePrefix("url:").trim()
            if (url.isEmpty() || !seenTts.add(url)) continue
            tts.put(JSONObject().put("url", url).put("name", e.groupName))
        }

        val bookSources = JSONArray()
        val seenSources = HashSet<String>()
        for (sub in LegadoSourceStore.subs.values) {
            val key = sub.key
            if (!key.startsWith("url:")) continue
            val url = key.removePrefix("url:").trim()
            if (url.isEmpty() || !seenSources.add(url)) continue
            bookSources.put(JSONObject().put("url", url).put("name", sub.name))
        }

        val feeds = JSONArray()
        val seenFeeds = HashSet<String>()
        for (f in FeedStore.feeds) {
            val url = f.url?.trim().orEmpty()
            if (url.isEmpty() || !seenFeeds.add(url)) continue
            feeds.put(JSONObject().put("url", url).put("name", f.name))
        }

        val books = JSONArray()
        val seenBooks = HashSet<String>()
        for (b in BookShelf.books) {
            if (!b.remote) continue
            val meta = RemoteBooks.read(context, b.id) ?: continue
            if (meta.sourceUrl.isBlank() || meta.bookUrl.isBlank()) continue
            val key = meta.sourceUrl + "\n" + meta.bookUrl
            if (!seenBooks.add(key)) continue
            books.put(
                JSONObject()
                    .put("sourceUrl", meta.sourceUrl)
                    .put("bookUrl", meta.bookUrl)
                    .put("title", b.title)
                    .put("author", b.author),
            )
        }

        if (tts.length() == 0 && bookSources.length() == 0 && feeds.length() == 0 && books.length() == 0) return null
        return JSONObject()
            .put("tts", tts)
            .put("bookSources", bookSources)
            .put("feeds", feeds)
            .put("books", books)
            .toString()
    }

    /** 阻塞调用，放在 IO 线程。单条失败不影响其它链接，返回成功 / 跳过 / 失败数量。 */
    fun restore(context: Context, text: String): Result {
        val root = runCatching { JSONObject(text) }.getOrElse { return Result(0, 0, 1) }
        SpeechEngineStore.load(context)
        LegadoSourceStore.load(context)
        FeedStore.load(context)
        BookShelf.load(context)

        var restored = 0
        var skipped = 0
        var failed = 0

        fun array(name: String): JSONArray = root.optJSONArray(name) ?: JSONArray()

        // 1) 朗读引擎订阅
        val tts = array("tts")
        for (i in 0 until tts.length()) {
            val o = tts.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (url.isEmpty()) continue
            if (SpeechEngineStore.engines.any { it.groupKey == "url:$url" }) {
                skipped++
                continue
            }
            val ok = runCatching { SpeechEngineImportUrl.importFromUrl(context, url) }.isSuccess
            if (ok) restored++ else failed++
        }

        // 2) 书源订阅（同一地址已在书源库里的跳过）
        val bookSources = array("bookSources")
        for (i in 0 until bookSources.length()) {
            val o = bookSources.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (url.isEmpty()) continue
            if (LegadoSourceStore.subs.values.any { it.key == "url:$url" }) {
                skipped++
                continue
            }
            val ok = runCatching {
                val lf = BookFeedImport.loadFromUrl(url)
                require(lf.feed.sources.isNotEmpty()) { "not a book source" }
                LegadoSourceStore.add(context, lf.feed.sources, "url:$url", o.optString("name"))
            }.isSuccess
            if (ok) restored++ else failed++
        }

        // 3) 通用订阅源（JSON / OPDS）
        val feeds = array("feeds")
        for (i in 0 until feeds.length()) {
            val o = feeds.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (url.isEmpty()) continue
            if (FeedStore.feeds.any { it.url == url }) {
                skipped++
                continue
            }
            val ok = runCatching {
                val lf = BookFeedImport.loadFromUrl(url)
                require(lf.feed.sources.isEmpty() && lf.feed.rssSources.isEmpty()) { "not a generic feed" }
                FeedStore.add(context, lf, url)
            }.isSuccess
            if (ok) restored++ else failed++
        }

        // 4) 来自 Legado 书源的远端书：按 sourceUrl / bookUrl 重新拉详情与目录，正文仍按章按需下载
        val books = array("books")
        for (i in 0 until books.length()) {
            val o = books.optJSONObject(i) ?: continue
            val sourceUrl = o.optString("sourceUrl").trim()
            val bookUrl = o.optString("bookUrl").trim()
            val title = o.optString("title")
            val author = o.optString("author")
            if (sourceUrl.isEmpty() || bookUrl.isEmpty()) continue
            val duplicate = BookShelf.books.any { b ->
                if (!b.remote) return@any false
                RemoteBooks.read(context, b.id)?.let { it.sourceUrl == sourceUrl && it.bookUrl == bookUrl } == true
            }
            if (duplicate) {
                skipped++
                continue
            }
            val ok = runCatching {
                val source = LegadoSourceStore.find(sourceUrl) ?: error("book source missing")
                val engine = source.engine
                val info = engine.loadInfo(LegadoBook(title, author, bookUrl))
                val chapters = engine.loadChapters(info)
                require(chapters.isNotEmpty()) { "empty toc" }
                val cover = info.coverUrl?.let {
                    runCatching {
                        HttpFetcher.get(
                            it,
                            HttpFetcher.Options(maxBytes = 2 * 1024 * 1024, readTimeoutMs = 20_000),
                        ).bytes
                    }.getOrNull()
                }
                val meta = RemoteBookMeta(
                    sourceUrl = sourceUrl,
                    bookUrl = info.bookUrl,
                    name = info.name.ifBlank { title },
                    author = info.author.ifBlank { author },
                    coverUrl = info.coverUrl,
                    intro = info.intro,
                    kind = info.kind,
                    tocUrl = info.tocUrl,
                    chapters = chapters.map { RemoteChapterMeta(it.title, it.url) },
                )
                require(BookShelf.addRemoteBook(context, meta.name, meta.author, cover, meta)) { "add book failed" }
            }.isSuccess
            if (ok) restored++ else failed++
        }

        return Result(restored, skipped, failed)
    }
}
