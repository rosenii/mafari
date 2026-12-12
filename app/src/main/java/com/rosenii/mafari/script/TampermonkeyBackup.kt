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
 * 篡改猴（Tampermonkey）「导出 → zip」备份包的解析（纯逻辑，无 Android 依赖，有单测）。
 *
 * 包里每个脚本对应最多三个文件（同一个名字前缀）：
 *  - `<名字>.user.js`        脚本源码（必有）
 *  - `<名字>.options.json`   `{"settings":{"enabled":true,...},"meta":{"file_url":"...",...}}`：是否启用、来源地址
 *  - `<名字>.storage.json`   `{"data":{"键":值,...}}`：GM_setValue 存的数据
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

        val out = ArrayList<Entry>()
        for ((path, data) in files) {
            val stem = when {
                path.endsWith(".user.js", true) -> path.dropLast(".user.js".length)
                path.endsWith(".js", true) -> path.dropLast(".js".length)
                else -> continue
            }
            val code = data.toString(Charsets.UTF_8).removePrefix("﻿")
            if (!code.contains("==UserScript==")) { skipped++; continue }

            val options = files["$stem.options.json"]?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }
            val enabled = options?.optJSONObject("settings")?.let { if (it.has("enabled")) it.optBoolean("enabled", true) else true } ?: true
            val meta = options?.optJSONObject("meta")
            val sourceUrl = sequenceOf(
                meta?.optString("file_url").orEmpty(),
                header(code, "downloadURL"),
            ).firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }.orEmpty()

            val storage = LinkedHashMap<String, String>()
            files["$stem.storage.json"]?.let { raw ->
                val data0 = runCatching { JSONObject(raw.toString(Charsets.UTF_8)).optJSONObject("data") }.getOrNull()
                data0?.keys()?.forEach { k ->
                    val s = jsonText(data0.opt(k))
                    if (s.length <= MAX_VALUE_CHARS) storage[k] = s
                }
            }

            val name = header(code, "name").ifBlank { stem.substringAfterLast('/') }
            out += Entry(name, code, enabled, sourceUrl, storage)
        }
        return Parsed(out, skipped)
    }

    /** 元数据头里的第一条 `// @key value` */
    private fun header(code: String, key: String): String {
        val block = code.substringAfter("==UserScript==", "").substringBefore("==/UserScript==")
        return Regex("(?m)^\\s*//\\s*@" + key + "\\s+(.+)$").find(block)?.groupValues?.get(1)?.trim().orEmpty()
    }

    /** JSON 值 → JSON.stringify 一致的文本（字符串带引号，对象 / 数组 / 数字 / 布尔原样，null → "null"） */
    private fun jsonText(v: Any?): String = when (v) {
        null, JSONObject.NULL -> "null"
        is String -> JSONObject.quote(v)
        is JSONObject, is JSONArray -> v.toString()
        else -> v.toString() // Number / Boolean
    }
}
