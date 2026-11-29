/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.books.data

/**
 * 正文净化：HTML 实体、隐藏字符、广告网址 / 站点水印。
 *
 * 只做「读起来明显是广告」的清理，不按关键词乱删正文：
 * - 先解实体（`&nbsp;` `&ensp;` `&ldquo;` … 以及数字实体）
 * - 去掉零宽字符、控制字符、重复空格
 * - 整行是网址 / 域名，或短行里出现「请记住本站 / 最新网址 / 无弹窗」这类站点水印，丢掉整行
 * - 正文中间的广告网址和【…网址…】块删掉，保留原句
 */
object TextCleaner {
    private val NAMED = mapOf(
        "nbsp" to " ", "ensp" to " ", "emsp" to " ", "thinsp" to "",
        "zwnj" to "", "zwj" to "", "lrm" to "", "rlm" to "", "shy" to "",
        "middot" to "·", "bull" to "•", "hellip" to "…", "mdash" to "—", "ndash" to "–",
        "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’",
        "laquo" to "«", "raquo" to "»", "copy" to "©", "reg" to "®", "trade" to "™",
        "times" to "×", "divide" to "÷", "deg" to "°", "para" to "¶", "sect" to "§",
        "euro" to "€", "pound" to "£", "yen" to "¥", "cent" to "¢",
    )

    private val NAMED_ENTITY = Regex("&([a-zA-Z][a-zA-Z0-9]{1,8});")
    // 本地 TXT 动辄几十万行：这些正则在 line() 里逐行复用，不能在每一行里重新构造。
    private val HEX_ENTITY = Regex("&#x([0-9a-fA-F]+);?")
    private val DEC_ENTITY = Regex("&#(\\d+);?")
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\uFEFF]")
    private val CONTROL = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")
    private val SPACES = Regex("\\s+")
    private val TAIL_AD = Regex("(?i)[（(【\\[]?\\s*(?:本章未完|章节未完|请记住本站|最新网址|最新地址|加入书签|投推荐票)[^）)】\\]]*[）)】\\]]?\\s*$")
    private val URL = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"'，。！？；：、（）【】《》]+")
    private val DOMAIN = Regex(
        "(?i)(?<![\\w@./-])(?:[a-z0-9](?:[a-z0-9-]{0,62})\\.)+" +
            "(?:com|net|org|cn|cc|info|me|xyz|top|vip|la|io|co|tv|biz|site|club|app|link|wang|shop|mobi)" +
            "(?::\\d+)?(?:/[^\\s<>\"'，。！？；：、（）【】《》]*)?",
    )
    private val BRACKET_AD = Regex("【[^】]{0,48}(?:https?://|www\\.|\\.com|\\.net|\\.cn|网址|广告|域名)[^】]{0,48}】", RegexOption.IGNORE_CASE)

    /** 短行里出现这些词，基本是站点水印；长段落里出现不算（避免误删正文）。 */
    private val AD_HINTS = listOf(
        "请记住本站", "记住本站", "本站地址", "最新网址", "最新地址", "手机版阅读", "手机阅读网址",
        "章节未完", "本章未完", "点击下一页", "翻页继续", "加入书签", "投推荐票", "推荐票",
        "天才一秒记住", "一秒记住", "无弹窗", "更新最快", "全文阅读", "请收藏", "首发地址",
        "笔趣阁", "顶点小说", "新笔趣阁", "书趣阁", "飘天文学", "无名小说网", "88小说",
        "微信公众号", "书友群", "QQ群", "群号", "本站域名",
    )

    /** 解 HTML 实体（命名 + 十进制 / 十六进制数字）。 */
    fun decode(s: String): String {
        var out = s
        if (out.indexOf('&') >= 0) {
            out = out.replace(HEX_ENTITY) { m ->
                runCatching { String(Character.toChars(m.groupValues[1].toInt(16))) }.getOrDefault(m.value)
            }
            out = out.replace(DEC_ENTITY) { m ->
                runCatching { String(Character.toChars(m.groupValues[1].toInt())) }.getOrDefault(m.value)
            }
            out = NAMED_ENTITY.replace(out) { m ->
                NAMED[m.groupValues[1].lowercase()] ?: m.value
            }
            out = out.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
        }
        return out
    }

    /**
     * 净化一行 / 一段。返回 null 表示整行都是广告 / 水印，直接丢掉。
     */
    fun line(raw: String): String? {
        var s = decode(raw)
            .replace('\u00A0', ' ').replace('\u3000', ' ')
            .replace(INVISIBLE, "")
            .replace(CONTROL, "")
            .trim()
        if (s.isEmpty()) return null

        // 整行就是网址 / 域名：丢
        val noUrl = URL.replace(s, " ").let { DOMAIN.replace(it, " ") }
        if (noUrl.isBlank()) return null

        // 【www.xxx.com】这种插在正文里的广告块
        s = BRACKET_AD.replace(s, " ")
        s = URL.replace(s, " ").let { DOMAIN.replace(it, " ") }
        s = s.replace(SPACES, " ").trim()
        if (s.isEmpty()) return null

        // 站点水印：短行命中就丢
        if (s.length <= 120 && AD_HINTS.any { s.contains(it, ignoreCase = true) }) return null

        // 去掉句尾常见的「（本章未完…）」「请记住本站…」尾巴
        s = s.replace(TAIL_AD, "").trim()
        if (s.isEmpty()) return null
        // 只剩标点 / 分隔符的坏行
        if (s.none { it.isLetterOrDigit() || it.code in 0x4E00..0x9FFF }) return null
        return s
    }

    // ---- 残留的 HTML 标记（转义没消干净的 <br>）
    private val LT_FORMS = Regex("&lt;|&#0*60;|&#x0*3c;|\\\\u003c|\\\\x3c", RegexOption.IGNORE_CASE)
    private val GT_FORMS = Regex("&gt;|&#0*62;|&#x0*3e;|\\\\u003e|\\\\x3e", RegexOption.IGNORE_CASE)
    private val ENTITY_LAYER = Regex("&amp;(?=#?[a-zA-Z0-9]+;)", RegexOption.IGNORE_CASE)
    private val SCRIPT_BLOCK = Regex("<(script|style)\\b[\\s\\S]*?</\\1\\s*>", RegexOption.IGNORE_CASE)
    private val BR_TAG = Regex("<\\s*/?\\s*br\\b[^<>]*>", RegexOption.IGNORE_CASE)
    private val BLOCK_TAG = Regex(
        "<\\s*/?\\s*(?:p|div|h[1-6]|li|tr|ul|ol|table|blockquote|section|article)\\b[^<>]*>",
        RegexOption.IGNORE_CASE,
    )
    private val INLINE_TAG = Regex(
        "<\\s*/?\\s*(?:span|a|b|i|u|s|em|strong|font|small|big|sub|sup|center|ruby|rt|rp|img|image|label|code)\\b[^<>]*>",
        RegexOption.IGNORE_CASE,
    )

    /**
     * 把各种写法的转义标记还原成真正的 `<` `>`：`&lt;` `&amp;lt;`（任意层）`&#60;` `&#x3c;` `\\u003c` `<\\/p>`。
     * 最多还原 3 层，没有变化就停。
     */
    fun unescapeMarkup(input: String): String {
        var s = input
        repeat(3) {
            val n = ENTITY_LAYER.replace(s, "&")
                .let { LT_FORMS.replace(it, "<") }
                .let { GT_FORMS.replace(it, ">") }
                .replace("<\\/", "</")
            if (n == s) return s
            s = n
        }
        return s
    }

    /** 一段文本里残留的 `<br>` / 块级标签 → 换行，行内标签去掉；返回拆开后的各行（未净化）。 */
    fun splitMarkup(raw: String): List<String> {
        var s = unescapeMarkup(raw)
        if (s.indexOf('<') >= 0) {
            s = SCRIPT_BLOCK.replace(s, "")
            s = BR_TAG.replace(s, "\n")
            s = BLOCK_TAG.replace(s, "\n")
            s = INLINE_TAG.replace(s, "")
        }
        return s.split('\n')
    }

    private fun maybeMarkup(s: String): Boolean = s.indexOf('<') >= 0 || s.indexOf('&') >= 0 || s.indexOf('\\') >= 0

    // ---- 增强净化：只在用户手动触发时对「当前章」使用，比 [paragraphs] 更激进
    class EnhanceResult(val lines: List<String>, val removed: Int, val merged: Int)

    private val GENERIC_TAG = Regex("</?[a-zA-Z][^<>]{0,200}>|<!--[\\s\\S]*?-->")
    private val BBCODE = Regex("\\[/?(?:b|i|u|s|url|img|color|size|font|quote|center)(?:=[^\\]]*)?]", RegexOption.IGNORE_CASE)
    private val EXTRA_AD = listOf(
        Regex("[求投给].{0,6}(?:月票|推荐票|打赏|收藏|订阅|催更|礼物|评价票)"),
        Regex("(?:关注|扫描|扫码|添加|加).{0,8}(?:公众号|微信|二维码|书友群|读者群|QQ)", RegexOption.IGNORE_CASE),
        Regex("(?:下载|安装).{0,6}(?:app|客户端)", RegexOption.IGNORE_CASE),
        Regex("(?:txt|电子书|小说)(?:全集)?下载", RegexOption.IGNORE_CASE),
        Regex("本书(?:来自|由).{0,24}(?:整理|上传|制作|收集)"),
        Regex("更多(?:精彩|章节|小说|好书).{0,12}(?:请|欢迎|访问|关注|推荐)"),
        Regex("(?:手机|移动)(?:用户)?请?(?:访问|浏览|阅读|登录)"),
        Regex("^[（(【\\[]?\\s*(?:本章完|本章结束|未完待续|待续)\\s*[）)】\\]]?$"),
        Regex("^(?:上一[章页篇]|下一[章页篇]|返回目录|目录|返回书页|加入书[架签]|章节报错|返回)(?:[\\s|｜/、]*(?:上一[章页篇]|下一[章页篇]|返回目录|目录|返回书页|加入书[架签]|章节报错|返回))*$"),
    )
    private const val TERMINALS = "。！？!?”」』）)…~.\"'’；;:："

    /** 全角字母 / 数字 / 点 / 斜杠 / 冒号 → 半角，只用于判断「是不是网址 / 广告」，不改正文。 */
    private fun halfWidth(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            sb.append(
                when (c.code) {
                    in 0xFF10..0xFF19, in 0xFF21..0xFF3A, in 0xFF41..0xFF5A -> (c.code - 0xFEE0).toChar()
                    0xFF0E, 0x3002 -> if (c.code == 0xFF0E) '.' else c
                    0xFF0F -> '/'
                    0xFF1A -> ':'
                    else -> c
                },
            )
        }
        return sb.toString()
    }

    /**
     * 增强净化：在 [paragraphs] 的基础上进一步处理——
     * ① 残留的 HTML 标签（含未知标签、HTML 注释）/ BBCode 全部去掉，`<br>` 与块级标签变成换行；
     * ② 全角写法的网址（ｗｗｗ．ｘｘｘ．ｃｏｍ）、求票 / 求收藏 / 关注公众号 / 下载 APP / 上一章下一章导航等短行直接删除；
     * ③ 连续重复的行只留一行；
     * ④ 整章被硬换行切成很多短行（每行不到一句话）时，按句末标点合并回完整段落。
     */
    fun enhance(input: List<String>): EnhanceResult {
        var removed = 0
        val kept = ArrayList<String>()
        for (raw in input) {
            for (piece in splitMarkup(raw)) {
                if (piece.isBlank()) continue
                val stripped = BBCODE.replace(GENERIC_TAG.replace(piece, ""), "")
                val t = line(stripped)
                if (t == null) { removed++; continue }
                val probe = halfWidth(t)
                val ad = line(probe) == null ||
                    (t.length <= 80 && EXTRA_AD.any { it.containsMatchIn(probe) })
                if (ad) { removed++; continue }
                if (kept.lastOrNull() == t) { removed++; continue }
                kept.add(t)
            }
        }
        // 硬换行合并
        val n = kept.size
        if (n < 6) return EnhanceResult(kept, removed, 0)
        val notEnded = kept.count { it.last() !in TERMINALS }
        val sorted = kept.map { it.length }.sorted()
        val median = sorted[n / 2]
        if (notEnded * 2 < n || median !in 12..100) return EnhanceResult(kept, removed, 0)
        val merged = ArrayList<String>()
        val cur = StringBuilder()
        for (l in kept) {
            if (cur.isNotEmpty()) {
                val prev = cur.last()
                val glue = if (prev.code < 128 && prev.isLetterOrDigit() && l.first().code < 128 && l.first().isLetterOrDigit()) " " else ""
                cur.append(glue).append(l)
            } else cur.append(l)
            if (cur.last() in TERMINALS || cur.length > 600) {
                merged.add(cur.toString())
                cur.setLength(0)
            }
        }
        if (cur.isNotEmpty()) merged.add(cur.toString())
        return EnhanceResult(merged, removed, kept.size - merged.size)
    }

    /** 一批段落：先把残留的（含转义的）`<br>` 等标记拆成独立行，再逐段净化并丢掉空段。 */
    fun paragraphs(list: List<String>): List<String> =
        list.flatMap { if (maybeMarkup(it)) splitMarkup(it) else listOf(it) }.mapNotNull { line(it) }
}
