/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.script

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * 篡改猴（Tampermonkey）/ 脚本猫（ScriptCat）/ 暴力猴（Violentmonkey）「导出 → zip」备份包的解析（纯逻辑，无 Android 依赖，有单测）。
 * 脚本猫的导出沿用篡改猴的文件结构（它自己也能直接导入篡改猴的 zip），两者共用同一套解析；
 * 暴力猴的结构不同（见 [VmMeta]）：脚本源码仍是 `<名字>.user.js`，但启用状态 / 来源 / GM 数据都在根目录一个叫 `violentmonkey` 的 JSON 文件里。
 *
 * 包里每个脚本对应最多三个文件（同一个名字前缀）：
 *  - `<名字>.user.js`        脚本源码（必有）
 *  - `<名字>.options.json`   `{"settings":{"enabled":true,...},"meta":{"file_url":"...",...}}`：是否启用、来源地址
 *  - `<名字>.storage.json`   `{"data":{"键":值,...}}`：GM_setValue 存的数据。值有两种写法：
 *      原生 JSON（字符串 / 数字 / 对象…），或带类型前缀的字符串（`sabc` 字符串、`n12` 数字、`btrue` 布尔、`o{"a":1}` 其它，
 *      篡改猴 / 脚本猫的导出都是这种），见 [decodeStorage]
 *  - 暴力猴：根目录 `violentmonkey`（JSON，无扩展名）：
 *      `scripts.<名字>.config.enabled`（1 / 0）、`config.removed`（1 = 已在回收站，不导入）、`custom.lastInstallURL`（来源）；
 *      `values.<脚本标识>.<键>` = 'o' + JSON 文本（和篡改猴同一套类型前缀，见 [decodeStorage]）。
 *      有同名 `.options.json` 时以它为准。
 *  - `<名字>.user.js-<md5>-<资源名>` 脚本 @require / @resource 的缓存文件：忽略
 * 只有 .user.js 的 zip（手工打包的脚本合集）也能导入，缺的信息按默认处理。
 */
object TampermonkeyBackup {

    class Entry(
        val name: String,
        val code: String,
        val enabled: Boolean,
        /** 来源地址（用于之后更新 / 去重）；没有为空 */
        val sourceUrl: String,
        /** GM_setValue 数据：键 → JSON 文本（和 GM_setValue 在库里存的格式一致，即 JSON.stringify 的结果） */
        val storage: Map<String, String>,
    )

    class Parsed(val scripts: List<Entry>, val skipped: Int)

    private const val MAX_ENTRIES = 3000
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 96L * 1024 * 1024
    /** 与 GmStore 的单值上限一致（200 万字符） */
    private const val MAX_VALUE_CHARS = 2_000_000

    fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
            (bytes[2] == 3.toByte() || bytes[2] == 5.toByte() || bytes[2] == 7.toByte())

    /** 解析 zip；不是合法 zip 抛异常。里面没有任何脚本时 [Parsed.scripts] 为空。 */
    fun parse(bytes: ByteArray): Parsed {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var skipped = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                if (files.size >= MAX_ENTRIES) { skipped++; continue }
                val name = e.name.replace('\\', '/')
                if (name.startsWith("__MACOSX/") || name.substringAfterLast('/').startsWith("._")) continue
                val buf = java.io.ByteArrayOutputStream()
                val tmp = ByteArray(16 * 1024)
                var size = 0
                var tooBig = false
                while (true) {
                    val n = zin.read(tmp)
                    if (n < 0) break
                    size += n
                    if (size > MAX_ENTRY_BYTES || total + size > MAX_TOTAL_BYTES) { tooBig = true; break }
                    buf.write(tmp, 0, n)
                }
                if (tooBig) { skipped++; continue }
                total += size
                files[name] = buf.toByteArray()
            }
        }

        val vm = files["violentmonkey"]?.let { raw -> runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }.getOrNull() }
        val vmScripts = vm?.optJSONObject("scripts")
        val vmValues = vm?.optJSONObject("values")

        val out = ArrayList<Entry>()
        for ((path, data) in files) {
            // @require / @resource 缓存（名字里带 ".user.js-"）和脚本猫的订阅文件（.user.sub.js）不是脚本，不计入「跳过」
            if (path.contains(".user.js-", true) || path.endsWith(".user.sub.js", true)) continue
            val stem = when {
                path.endsWith(".user.js", true) -> path.dropLast(".user.js".length)
                path.endsWith(".js", true) -> path.dropLast(".js".length)
                else -> continue
            }
            val code = data.toString(Charsets.UTF_8).removePrefix("﻿")
            if (!code.contains("==UserScript==")) { skipped++; continue }

            val options = files["$stem.options.json"]?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }
            // 暴力猴：脚本名 = 文件名去掉 .user.js（重名时它自己加了 _1 _2 后缀），在 violentmonkey 文件的 scripts 里查
            val vmInfo = if (options == null) vmScripts?.optJSONObject(stem.substringAfterLast('/')) else null
            if (vmInfo?.optJSONObject("config")?.optInt("removed", 0) == 1) continue // 暴力猴回收站里的脚本
            val enabled = if (vmInfo != null) {
                vmInfo.optJSONObject("config")?.let { it.optInt("enabled", 1) != 0 } ?: true
            } else {
                sequenceOf(options?.optJSONObject("settings"), options?.optJSONObject("options"), options)
                    .firstOrNull { it != null && it.has("enabled") }?.optBoolean("enabled", true) ?: true
            }
            val meta = options?.optJSONObject("meta")
            val sourceUrl = sequenceOf(
                meta?.optString("file_url").orEmpty(),
                vmInfo?.optJSONObject("custom")?.optString("lastInstallURL").orEmpty(),
                header(code, "downloadURL"),
            ).firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }.orEmpty()

            val storage = LinkedHashMap<String, String>()
            files["$stem.storage.json"]?.let { raw ->
                val data0 = runCatching { JSONObject(raw.toString(Charsets.UTF_8)).optJSONObject("data") }.getOrNull()
                if (data0 != null) storage.putAll(decodeStorage(data0))
            }

            if (storage.isEmpty() && vmInfo != null) {
                vmValuesFor(vmValues, header(code, "name"), header(code, "namespace"))?.let { storage.putAll(decodeStorage(it)) }
            }

            val name = header(code, "name").ifBlank { stem.substringAfterLast('/') }
            out += Entry(name, code, enabled, sourceUrl, storage)
        }
        return Parsed(out, skipped)
    }

    /**
     * 暴力猴 `values` 里属于某个脚本的那一项。键是脚本标识：命名空间和名字按 JS `escape()` 编码后拼成（`<ns>:<name>:` 之类，
     * 不同版本末尾的分隔符不同），所以先按这个形式精确找，找不到再退而求其次：解码后同时含有名字和命名空间、且只有一项匹配的才算。
     */
    private fun vmValuesFor(values: JSONObject?, name: String, ns: String): JSONObject? {
        if (values == null || name.isBlank()) return null
        val base = (if (ns.isNotBlank()) jsEscape(ns) + ":" else "") + jsEscape(name)
        for (suffix in listOf(":", "\n", "")) values.optJSONObject(base + suffix)?.let { return it }
        val hits = values.keys().asSequence().filter { k ->
            val d = jsUnescape(k)
            d.contains(name) && (ns.isBlank() || d.contains(ns))
        }.toList()
        return hits.singleOrNull()?.let { values.optJSONObject(it) }
    }

    /** JS 全局 `escape()`：字母数字和 `@*_+-./` 不变，<256 的字符 %XX，其余 %uXXXX */
    internal fun jsEscape(s: String): String = buildString {
        for (c in s) when {
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "@*_+-./" -> append(c)
            c.code < 256 -> append('%').append("%02X".format(c.code))
            else -> append("%u").append("%04X".format(c.code))
        }
    }

    /** JS 全局 `unescape()`；格式不对的 % 原样保留 */
    internal fun jsUnescape(s: String): String = buildString {
        fun hex(from: Int, len: Int): Int? =
            if (from + len <= s.length && (from until from + len).all { s[it].isDigit() || s[it] in 'a'..'f' || s[it] in 'A'..'F' }) {
                s.substring(from, from + len).toInt(16)
            } else null
        var i = 0
        while (i < s.length) {
            if (s[i] == '%') {
                val u = if (i + 1 < s.length && s[i + 1] == 'u') hex(i + 2, 4) else null
                if (u != null) { append(u.toChar()); i += 6; continue }
                val b = hex(i + 1, 2)
                if (b != null) { append(b.toChar()); i += 3; continue }
            }
            append(s[i])
            i++
        }
    }

    /** 元数据头里的第一条 `// @key value` */
    private fun header(code: String, key: String): String {
        val block = code.substringAfter("==UserScript==", "").substringBefore("==/UserScript==")
        return Regex("(?m)^\\s*//\\s*@" + key + "\\s+(.+)$").find(block)?.groupValues?.get(1)?.trim().orEmpty()
    }

    /**
     * `storage.json` 的 `data` → 键 → JSON.stringify 文本。
     * 篡改猴 / 脚本猫导出的值是「类型前缀 + 内容」的字符串（`sabc`、`n12`、`btrue`、`o{"a":1}`）；
     * 但也可能是原生 JSON。只有当**所有值都是字符串且都能按前缀解出来**时才整份按前缀解码，
     * 否则整份按原生 JSON 处理——避免把原生字符串 "hi" 误当成前缀 `h`……（原生字符串以 s/n/b/o 开头但不合法时同理）。
     * 空字符串的键（脚本猫里表示「无值」）跳过；单值超过 [MAX_VALUE_CHARS] 的跳过。
     */
    fun decodeStorage(data: JSONObject): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val keys = data.keys().asSequence().toList()
        val typed = keys.isNotEmpty() && keys.all { k -> (data.opt(k) as? String)?.let { typedValue(it) } != null }
        for (k in keys) {
            val v = data.opt(k)
            val text = if (typed) typedValue(v as String)?.takeIf { (v as String).isNotEmpty() } ?: continue else jsonText(v)
            if (text.length <= MAX_VALUE_CHARS) out[k] = text
        }
        return out
    }

    /** 带类型前缀的值 → JSON 文本；格式不对返回 null。空字符串当作「合法但无值」返回空串（调用方跳过）。 */
    private fun typedValue(v: String): String? {
        if (v.isEmpty()) return ""
        val rest = v.substring(1)
        return when (v[0]) {
            's' -> JSONObject.quote(rest)
            'n' -> rest.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { d -> if (d == Math.rint(d) && Math.abs(d) < 1e15) d.toLong().toString() else d.toString() }
            'b' -> if (rest == "true" || rest == "false") rest else null
            'o' -> runCatching { org.json.JSONTokener(rest).nextValue() }.getOrNull()?.let { jsonText(it) }
            else -> null
        }
    }

    /** JSON 值 → JSON.stringify 一致的文本（字符串带引号，对象 / 数组 / 数字 / 布尔原样，null → "null"） */
    private fun jsonText(v: Any?): String = when (v) {
        null, JSONObject.NULL -> "null"
        is String -> JSONObject.quote(v)
        is JSONObject, is JSONArray -> v.toString()
        else -> v.toString() // Number / Boolean
    }
}
