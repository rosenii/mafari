/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.books.data.legado

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 已导入的 Legado 书源，持久化在 `bookshelf/legado_sources.json`（每条是书源原始的 JSON）。
 *
 * 以前书源只放在进程内存里，重启 App 就要重新导入；现在导入时落盘，启动时读回来。
 * 同一 [LegadoSource.url] 只保留一条（重新导入会更新规则，但保留用户的启用 / 停用状态）。
 * 只在主线程改状态；写盘很小（几百 KB 以内），和设置页的写法一致。
 */
/** 书源属于哪份订阅：[key] 为 `url:<订阅地址>` / `file:<文件名>`，[name] 是订阅文件夹显示名。 */
class SourceSub(val key: String, val name: String)

object LegadoSourceStore {
    private const val DIR = "bookshelf"
    private const val FILE = "legado_sources.json"
    private const val SUBS_FILE = "legado_source_subs.json"
    private val lock = Any()

    /** 当前书源（按导入顺序）。界面直接读这个状态。 */
    var sources by mutableStateOf<List<LegadoSource>>(emptyList())
        private set

    /** 书源地址 → 所属订阅（没有记录 = 手动 / 旧版本导入，不属于任何订阅文件夹）。 */
    var subs by mutableStateOf<Map<String, SourceSub>>(emptyMap())
        private set

    private var loaded = false

    private fun file(context: Context) = File(File(context.filesDir, DIR).also { it.mkdirs() }, FILE)

    /** 读盘（只第一次真正读）。在 IO 线程调用；读完后再回主线程用 [sources]。 */
    fun load(context: Context) {
        synchronized(lock) {
            if (loaded) return
            sources = read(context)
            subs = readSubs(context)
            loaded = true
        }
    }

    /** 已加载过就立即返回，避免重复读盘。 */
    fun ensureLoaded(context: Context) {
        if (loaded) return
        load(context)
    }

    fun find(url: String): LegadoSource? = sources.firstOrNull { it.url == url }

    /**
     * 导入一批书源：同一个地址的覆盖规则并重新启用；返回新增（之前没有）的条数。
     * 在 IO 线程解析，回主线程调用。
     */
    fun add(context: Context, list: List<LegadoSource>, subKey: String = "", subName: String = ""): Int {
        if (list.isEmpty()) return 0
        synchronized(lock) {
            ensureLoadedLocked(context)
            val incoming = list.associateBy { it.url }
            var added = 0
            val merged = ArrayList<LegadoSource>(sources.size + incoming.size)
            val seen = HashSet<String>()
            for (old in sources) {
                val n = incoming[old.url]
                if (n != null) {
                    // 重新导入同一书源：换新规则，但保留用户关掉它的选择
                    merged.add(n.withSwitches(enabled = old.enabled, explore = old.exploreEnabled))
                    seen.add(old.url)
                } else {
                    merged.add(old)
                }
            }
            for ((url, n) in incoming) {
                if (url in seen) continue
                merged.add(n)
                added++
            }
            sources = merged
            if (subKey.isNotEmpty()) {
                // 更新既有订阅时沿用已有显示名，避免被本次调用的空名字 / 默认名覆盖（用户重命名后点「更新」会变回去）
                val existing = subs.values.firstOrNull { it.key == subKey }?.name.orEmpty()
                val finalName = subName.ifBlank { existing }
                subs = subs + list.associate { it.url to SourceSub(subKey, finalName) }
            }
            write(context)
            writeSubs(context)
            return added
        }
    }

    /** 删除一个书源；[url] 不存在时什么也不做。 */
    fun remove(context: Context, url: String) {
        synchronized(lock) {
            ensureLoadedLocked(context)
            if (sources.none { it.url == url }) return
            sources = sources.filterNot { it.url == url }
            subs = subs - url
            write(context)
            writeSubs(context)
        }
    }

    /** 删除全部书源。 */
    fun clear(context: Context) {
        synchronized(lock) {
            ensureLoadedLocked(context)
            sources = emptyList()
            subs = emptyMap()
            write(context)
            writeSubs(context)
        }
    }

    /** 删除整份订阅导入的全部书源。 */
    fun removeSub(context: Context, subKey: String) {
        if (subKey.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked(context)
            val gone = subs.filterValues { it.key == subKey }.keys
            if (gone.isEmpty()) return
            sources = sources.filterNot { it.url in gone }
            subs = subs - gone
            write(context)
            writeSubs(context)
        }
    }

    /**
     * 编辑订阅：改显示名；[newUrl] 非空则把订阅地址改成它（key 变为 `url:<地址>`，之后「更新」按新地址拉取）。返回新的 key。
     */
    fun editSub(context: Context, oldKey: String, newName: String, newUrl: String): String {
        if (oldKey.isEmpty()) return oldKey
        synchronized(lock) {
            ensureLoadedLocked(context)
            val members = subs.filterValues { it.key == oldKey }.keys
            if (members.isEmpty()) return oldKey
            val url = newUrl.trim()
            val newKey = if (url.isNotEmpty()) "url:$url" else oldKey
            val name = newName.trim().ifBlank { subs[members.first()]?.name.orEmpty() }
            subs = subs.mapValues { (u, s) -> if (u in members) SourceSub(newKey, name) else s }
            writeSubs(context)
            return newKey
        }
    }

    /** 启用 / 停用书源（总开关）。 */
    fun setEnabled(context: Context, url: String, enabled: Boolean) {
        synchronized(lock) {
            ensureLoadedLocked(context)
            sources = sources.map { if (it.url == url) it.withSwitches(enabled = enabled) else it }
            write(context)
        }
    }

    /** 启用 / 停用书源的「发现」入口。 */
    fun setExploreEnabled(context: Context, url: String, enabled: Boolean) {
        synchronized(lock) {
            ensureLoadedLocked(context)
            sources = sources.map { if (it.url == url) it.withSwitches(explore = enabled) else it }
            write(context)
        }
    }

    /** 可以直接参与搜索的书源；用于「全部书源」聚合搜索。 */
    fun searchable(): List<LegadoSource> = sources.filter { it.canSearch }

    private fun ensureLoadedLocked(context: Context) {
        if (loaded) return
        sources = read(context)
        subs = readSubs(context)
        loaded = true
    }

    private fun read(context: Context): List<LegadoSource> {
        val f = file(context)
        if (!f.isFile) return emptyList()
        return runCatching {
            val root = org.json.JSONTokener(f.readText().trim().trimStart('\uFEFF')).nextValue()
            val arr = root as? JSONArray ?: return@runCatching emptyList()
            val out = ArrayList<LegadoSource>(arr.length())
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val s = runCatching { LegadoSourceParser.parseOne(o) }.getOrNull() ?: continue
                if (!seen.add(s.url)) continue
                out.add(s)
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun subsFile(context: Context) = File(File(context.filesDir, DIR).also { it.mkdirs() }, SUBS_FILE)

    private fun readSubs(context: Context): Map<String, SourceSub> = runCatching {
        val f = subsFile(context)
        if (!f.isFile) return emptyMap()
        val o = JSONObject(f.readText())
        val out = HashMap<String, SourceSub>()
        for (k in o.keys()) {
            val e = o.optJSONObject(k) ?: continue
            val key = e.optString("k")
            if (key.isNotEmpty()) out[k] = SourceSub(key, e.optString("n"))
        }
        out
    }.getOrDefault(emptyMap())

    private fun writeSubs(context: Context) {
        runCatching {
            val o = JSONObject()
            for ((u, s) in subs) o.put(u, JSONObject().put("k", s.key).put("n", s.name))
            val f = subsFile(context)
            val tmp = File(f.parentFile, "$SUBS_FILE.tmp")
            tmp.writeText(o.toString())
            if (f.exists()) f.delete()
            if (!tmp.renameTo(f)) {
                f.writeText(o.toString())
                tmp.delete()
            }
        }
    }

    private fun write(context: Context) {
        val f = file(context)
        val arr = JSONArray()
        for (s in sources) {
            val o = runCatching { JSONObject(s.raw) }.getOrNull() ?: JSONObject()
                .put("bookSourceUrl", s.url)
                .put("bookSourceName", s.name)
            o.put("bookSourceUrl", s.url)
            o.put("bookSourceName", s.name)
            o.put("enabled", s.enabled)
            o.put("enabledExplore", s.exploreEnabled)
            arr.put(o)
        }
        val tmp = File(f.parentFile, "$FILE.tmp")
        runCatching {
            tmp.writeText(arr.toString())
            if (f.exists()) f.delete()
            if (!tmp.renameTo(f)) {
                f.writeText(arr.toString())
                tmp.delete()
            }
        }
    }
}
