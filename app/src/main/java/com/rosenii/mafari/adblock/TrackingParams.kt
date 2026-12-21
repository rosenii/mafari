/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.adblock

/**
 * 网址里的「点击 ID / 营销跟踪参数」清理（utm_*、fbclid、gclid …）。
 *
 * 只认一份保守的名单：这些参数只用来给广告 / 统计平台识别「是谁点了这条链接」，去掉不影响页面内容；
 * 不碰 `ref` / `source` / `spm` 这类可能影响页面行为的通用名字，也不动 `#` 之后的片段（OAuth 的 token 在那里）。
 * 纯字符串处理，不依赖 Android，便于单元测试。
 */
object TrackingParams {
    private val EXACT = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "ttclid",
        "li_fat_id", "igshid", "igsh", "mc_eid", "mc_cid", "_hsenc", "_hsmi", "__hssc", "__hstc", "__hsfp",
        "hsctatracking", "mkt_tok", "vero_id", "oly_enc_id", "oly_anon_id", "rb_clickid", "s_cid", "_ga", "_gl",
        "wickedid", "ef_id", "epik", "irclickid", "sscid", "_openstat",
    )

    private fun isTracking(name: String): Boolean {
        val n = name.lowercase()
        return n in EXACT || (n.length > 4 && n.startsWith("utm_"))
    }

    /** 返回清理后的网址；没有可清理的参数（或不是 http(s)）返回 null。 */
    fun strip(url: String): String? {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val q = url.indexOf('?')
        if (q < 0) return null
        val hash = url.indexOf('#')
        // `#` 在 `?` 之前：问号属于片段，不是查询串
        if (hash in 0 until q) return null
        val queryEnd = if (hash < 0) url.length else hash
        val query = url.substring(q + 1, queryEnd)
        if (query.isEmpty()) return null
        val kept = ArrayList<String>()
        var removed = false
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val name = pair.substringBefore('=')
            if (isTracking(name)) removed = true else kept.add(pair)
        }
        if (!removed) return null
        val sb = StringBuilder(url.length)
        sb.append(url, 0, q)
        if (kept.isNotEmpty()) sb.append('?').append(kept.joinToString("&"))
        if (hash >= 0) sb.append(url, hash, url.length)
        return sb.toString()
    }
}
