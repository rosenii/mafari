/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.adblock

import dev.dsh.miuixbrowser.script.UserScript
import dev.dsh.miuixbrowser.util.SafeRegex

/**
 * 去广告引擎（纯 Kotlin，不依赖 Android）。
 *
 * 支持 Adblock Plus / uBlock Origin / AdGuard 订阅源里最常用的那部分语法：
 * - 网络规则：`||domain^`、`|http://`、路径通配、`*` 与 `^` 通配、`@@` 例外、
 *   `$third-party / $domain= / $script,image,... / $important`
 * - 站点控制：`$elemhide / $generichide / $specifichide / $genericblock / $document`（例外规则上）
 * - `$badfilter`：禁用同 canonical 的规则（选项顺序无关，跨订阅生效）
 * - 元素隐藏：`##selector`、`site.com##selector`、`~site.com`、`#@#` 例外
 * - 扩展元素隐藏：`#?#` / `#$#`（`:has-text()`、`:contains()`、`:remove()`、`:style()`、
 *   `:upward()`、`:nth-ancestor()`、`:matches-css()`、`:matches-attr()`），`#@?#` / `#@$#` 例外；
 *   扩展规则由页面里的 [CosmeticRuntime] 逐元素执行，不拼进 CSS
 * - 脚本注入：`##+js(name, ...)`，只执行 [AdParser.SAFE_SCRIPTLETS] 白名单里的实现
 * - hosts 格式：`0.0.0.0 ads.example.com`
 *
 * 支持安全子集内的正则规则 `/.../`（拒绝反向引用 / 环视 / 嵌套量词）。
 * `$redirect=name`：只返回内置空资源（noop），不支持 uBO 资源库里的自定义重定向。
 * 不支持（解析时直接跳过，不会误伤）：`$removeparam / $csp / $replace`、
 * `#%#`（任意 JS）、`##^`（HTML 过滤）、`:xpath()`。
 */

/** 请求资源类型位（WebView 的 shouldInterceptRequest 不给类型，由 [AdMatch.inferType] 推断） */
object AdType {
    const val SCRIPT = 1
    const val IMAGE = 2
    const val STYLESHEET = 4
    const val XHR = 8
    const val SUBDOC = 16
    const val FONT = 32
    const val MEDIA = 64
    const val OTHER = 128
    const val ALL = 255
}

/** 一条网络规则（已编译成可直接匹配的形态）。 */
class NetRule(
    @JvmField val segs: Array<String>,
    @JvmField val hostAnchor: Boolean,
    @JvmField val startAnchor: Boolean,
    @JvmField val endAnchor: Boolean,
    /** 0 表示不限类型；否则是 [AdType] 位掩码 */
    @JvmField val types: Int,
    /** 0 不限；1 只匹配第三方；-1 只匹配第一方 */
    @JvmField val party: Int,
    @JvmField val include: Array<String>?,
    @JvmField val exclude: Array<String>?,
    @JvmField val important: Boolean,
    /** 正则规则（`/.../`）；非 null 时走 [AdMatch.matchGeneral] 的正则分支，不进 token 索引 */
    @JvmField val regex: java.util.regex.Pattern? = null,
    /** `$redirect=name`：命中后返回内置空资源，而不是 204；null = 普通拦截 */
    @JvmField val redirect: String? = null,
)

/** 解析后的网络规则 + 建索引用的键。 */
class ParsedNet(
    @JvmField val rule: NetRule,
    /** `||example.com^` 这类可按域名索引的规则的域名键 */
    @JvmField val hostKey: String?,
    /** 其他规则按最长完整 token 索引 */
    @JvmField val token: String?,
    /** [AdControl] 位掩码；非 0 表示这是站点控制规则，不进入网络索引 */
    @JvmField val control: Int = 0,
    /** 规范化后的规则文本（去重 / `$badfilter` 用）；无法规范化时为 null */
    @JvmField val canonical: String? = null,
    /** 这条规则只是 `$badfilter` 声明，用来禁用同一 canonical 的规则 */
    @JvmField val badFilter: Boolean = false,
)

/** 元素隐藏规则。include == null 表示通用规则（所有站点）。 */
class CosRule(
    @JvmField val selector: String,
    @JvmField val include: Array<String>?,
    @JvmField val exclude: Array<String>?,
)

/** 站点级控制位（Adblock Plus 的 `$elemhide` / `$generichide` / `$specifichide` / `$genericblock` / `$document`）。 */
object AdControl {
    const val ELEMHIDE = 1
    const val GENERICHIDE = 2
    const val SPECIFICHIDE = 4
    const val GENERICBLOCK = 8
    const val DOCUMENT = 16
}

/** 例外规则上的站点级控制：命中 [host]（含父域名）时生效。 */
class ControlRule(
    @JvmField val host: String,
    @JvmField val flags: Int,
)

/** 脚本注入规则（`##+js(...)`）。只允许 [AdParser.SAFE_SCRIPTLETS] 里的实现。 */
class ScriptletRule(
    @JvmField val name: String,
    @JvmField val args: List<String>,
    @JvmField val include: Array<String>?,
    @JvmField val exclude: Array<String>?,
) {
    /** 去重键：同名同参数算一条。 */
    fun key(): String = name + '\u0000' + args.joinToString("\u0000")
}

/** 一个站点最终要应用的扩展隐藏 + 脚本注入规则（由 [AdEngine.cosmeticRulesFor] 生成）。 */
class CosmeticRules(
    @JvmField val css: String,
    @JvmField val ext: List<String>,
    @JvmField val scriptlets: List<ScriptletRule>,
) {
    companion object {
        val EMPTY = CosmeticRules("", emptyList(), emptyList())
    }
}

/** 单个订阅源解析后的结果，可按订阅缓存，开关订阅时只需重新合并。 */
class ParsedList(
    @JvmField val title: String,
    @JvmField val block: ArrayList<ParsedNet>,
    @JvmField val allow: ArrayList<ParsedNet>,
    @JvmField val hide: ArrayList<CosRule>,
    @JvmField val unhide: ArrayList<CosRule>,
    @JvmField val skipped: Int,
    /** 扩展元素隐藏（`#?#` / `#$#`） */
    @JvmField val extHide: ArrayList<CosRule> = ArrayList(),
    /** 扩展元素隐藏例外（`#@?#` / `#@$#`） */
    @JvmField val extUnhide: ArrayList<CosRule> = ArrayList(),
    /** `##+js(...)` */
    @JvmField val scriptlets: ArrayList<ScriptletRule> = ArrayList(),
    /** `$elemhide` 等站点控制 */
    @JvmField val controls: ArrayList<ControlRule> = ArrayList(),
    /** `$badfilter` 声明（canonical 文本），合并时禁用对应规则 */
    @JvmField val badFilters: ArrayList<String> = ArrayList(),
) {
    val ruleCount: Int
        get() = block.size + allow.size + hide.size + unhide.size + extHide.size + extUnhide.size + scriptlets.size +
            controls.size + badFilters.size
}

/* ------------------------------------------------------------------ */
/* 解析                                                                */
/* ------------------------------------------------------------------ */

object AdParser {

    private const val MAX_SELECTOR = 400
    /** 扩展选择器比 CSS 选择器长（可能带多个伪操作），上限放宽一些 */
    private const val MAX_EXT_SELECTOR = 600
    private const val NUL = '\u0000'

    /** 内容看起来是不是规则列表（Adblock 语法或 hosts 格式）。 */
    fun looksLikeFilterList(text: String): Boolean {
        val head = text.take(8000)
        if (head.contains("==UserScript==")) return false
        if (head.contains("[Adblock", ignoreCase = true) || head.contains("[uBlock", ignoreCase = true)) return true
        var score = 0
        var lines = 0
        for (raw in text.lineSequence()) {
            if (++lines > 800) break
            val line = raw.trim()
            when {
                line.startsWith("! Title:") || line.startsWith("! Version:") || line.startsWith("! Homepage:") -> score += 3
                line.startsWith("||") && (line.contains('^') || line.contains('$')) -> score += 1
                line.startsWith("@@||") -> score += 1
                line.contains("##") && !line.startsWith("//") && !line.startsWith("<") -> score += 1
                line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") -> score += 1
            }
            if (score >= 8) return true
        }
        return score >= 8
    }

    /**
     * `+js()` 允许执行的脚本名。原生只实现这几个有明确、受限语义的脚本，绝不 eval 订阅里的任意代码；
     * 其它名字按不支持跳过。
     */
    val SAFE_SCRIPTLETS = setOf(
        "abort-on-property-read",
        "abort-on-property-write",
        "set-constant",
        "remove-attr",
        "remove-class",
        "prevent-fetch",
        "prevent-xhr",
        "no-settimeout-if",
        "no-setinterval-if",
        "json-prune",
        "addeventlistener-defuser",
    )

    fun parse(text: String): ParsedList {
        var title = ""
        val block = ArrayList<ParsedNet>()
        val allow = ArrayList<ParsedNet>()
        val hide = ArrayList<CosRule>()
        val unhide = ArrayList<CosRule>()
        val extHide = ArrayList<CosRule>()
        val extUnhide = ArrayList<CosRule>()
        val scriptlets = ArrayList<ScriptletRule>()
        val controls = ArrayList<ControlRule>()
        val badFilters = ArrayList<String>()
        var skipped = 0

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val c0 = line[0]
            if (c0 == '!') {
                if (title.isEmpty() && line.startsWith("! Title:")) title = line.substring(8).trim()
                continue
            }
            if (c0 == '[') continue
            if (c0 == '#' && (line.length == 1 || line[1] == ' ')) continue // hosts 文件里的注释

            val cos = cosmeticSplit(line)
            if (cos != null) {
                when (cos.kind) {
                    0 -> { skipped++; continue }
                    5 -> {
                        val rule = buildScriptlet(cos.domains, cos.selector)
                        if (rule == null) skipped++ else scriptlets.add(rule)
                        continue
                    }
                    3, 4 -> {
                        if (!isSafeExtendedSelector(cos.selector)) { skipped++; continue }
                        val rule = buildCos(cos.domains, cos.selector)
                        if (rule == null) { skipped++; continue }
                        if (cos.kind == 3) extHide.add(rule) else extUnhide.add(rule)
                        continue
                    }
                }
                if (!isSafeSelector(cos.selector)) { skipped++; continue }
                val rule = buildCos(cos.domains, cos.selector)
                if (rule == null) { skipped++; continue }
                if (cos.kind == 1) hide.add(rule) else unhide.add(rule)
                continue
            }

            if (c0.isDigit()) {
                val host = hostsLineDomain(line)
                if (host != null) {
                    block.add(hostBlockRule(host))
                    continue
                }
            }

            val net = parseNet(line)
            if (net == null) { skipped++; continue }
            if (net.first.badFilter) {
                net.first.canonical?.let { badFilters.add(it) } ?: skipped++
                continue
            }
            if (net.first.control != 0) {
                // 只有例外规则上的控制选项有意义；非例外规则（如 $document 的拦截）无法实现，按不支持处理
                if (!net.second) { skipped++; continue }
                val hosts = when {
                    net.first.hostKey != null -> listOf(net.first.hostKey!!)
                    // @@*$elemhide,domain=site.com 这类没有 ||host^ 的写法：用 $domain 里的正向域名
                    net.first.rule.include != null -> net.first.rule.include!!.toList()
                    else -> emptyList()
                }
                if (hosts.isEmpty()) { skipped++; continue }
                for (h in hosts) controls.add(ControlRule(h, net.first.control))
                continue
            }
            if (net.second) allow.add(net.first) else block.add(net.first)
        }
        return ParsedList(title, block, allow, hide, unhide, skipped, extHide, extUnhide, scriptlets, controls, badFilters)
    }

    /* ---------------- 元素隐藏 ---------------- */

    private class CosPart(val kind: Int, val domains: String, val selector: String)

    /**
     * 解析一条元素隐藏行。kind：1 = 隐藏，2 = 例外，3 = 扩展隐藏，4 = 扩展例外，
     * 5 = `+js()` 脚本注入，0 = 不支持。不是元素隐藏规则返回 null。
     */
    private fun cosmeticSplit(line: String): CosPart? {
        val idx = line.indexOf('#')
        if (idx < 0) return null
        // 域名部分不会含有 / ? 等网络规则才有的字符，先排除明显的网络规则
        for (i in 0 until idx) {
            val ch = line[i]
            if (ch == '/' || ch == '?' || ch == '$' || ch == '^' || ch == '|') return null
        }
        val domains = line.substring(0, idx)
        return when {
            line.startsWith("##", idx) -> {
                val sel = line.substring(idx + 2).trim()
                when {
                    sel.isEmpty() -> CosPart(0, "", "")
                    sel.startsWith("+js(") && sel.endsWith(")") ->
                        CosPart(5, domains, sel.substring(4, sel.length - 1).trim())
                    sel.startsWith("^") -> CosPart(0, "", "") // HTML 过滤
                    hasExtendedSyntax(sel) -> CosPart(3, domains, sel)
                    else -> CosPart(1, domains, sel)
                }
            }
            line.startsWith("#@#", idx) -> {
                val sel = line.substring(idx + 3).trim()
                when {
                    sel.isEmpty() || sel.startsWith("+js(") -> CosPart(0, "", "")
                    hasExtendedSyntax(sel) -> CosPart(4, domains, sel)
                    else -> CosPart(2, domains, sel)
                }
            }
            line.startsWith("#@?#", idx) -> CosPart(4, domains, line.substring(idx + 4).trim())
            line.startsWith("#?#", idx) -> CosPart(3, domains, line.substring(idx + 3).trim())
            line.startsWith("#@$#", idx) -> styleToExtended(domains, line.substring(idx + 4).trim(), exception = true)
            line.startsWith("#$#", idx) -> styleToExtended(domains, line.substring(idx + 3).trim(), exception = false)
            // #%# / #@%# 是任意 JS，绝不执行；#$?# 等变体同样不支持
            else -> CosPart(0, "", "")
        }
    }

    /** AdGuard 的 `#$#selector { declarations }` 改写成扩展规则 `selector:style(declarations)`。 */
    private fun styleToExtended(domains: String, body: String, exception: Boolean): CosPart {
        val open = body.indexOf('{')
        val close = body.lastIndexOf('}')
        if (open <= 0 || close <= open) return CosPart(0, "", "")
        val selector = body.substring(0, open).trim()
        val decls = body.substring(open + 1, close).trim()
        if (selector.isEmpty() || decls.isEmpty()) return CosPart(0, "", "")
        return CosPart(if (exception) 4 else 3, domains, "$selector:style($decls)")
    }

    private val EXTENDED = arrayOf(
        ":-abp-", ":has-text(", ":contains(", ":xpath(", ":matches-css", ":matches-media", ":matches-path",
        ":matches-attr", ":matches-property", ":nth-ancestor(", ":upward(", ":min-text-length(", ":others(",
        ":remove(", ":style(", ":-ms-", ":watch-attr(", ":if(", ":if-not(", ":not(:has-text", ":-js-",
        "::-", ":is-visible", ":-moz-",
    )

    private fun hasExtendedSyntax(selector: String): Boolean = EXTENDED.any { selector.contains(it) }

    /**
     * 订阅源是第三方内容，选择器最终会拼进一段 CSS 注入页面，必须确保它不能「逃出」选择器：
     * 不允许 { } ; 注释，括号 / 方括号 / 引号必须配平。
     */
    fun isSafeSelector(selector: String): Boolean {
        if (selector.isEmpty() || selector.length > MAX_SELECTOR) return false
        var paren = 0
        var bracket = 0
        var quote = NUL
        var i = 0
        while (i < selector.length) {
            val ch = selector[i]
            if (quote != NUL) {
                if (ch == '\\') { i += 2; continue }
                if (ch == quote) quote = NUL
                i++
                continue
            }
            when (ch) {
                '"', '\'' -> quote = ch
                '\\' -> { i += 2; continue }
                '{', '}', ';', '<' -> return false
                '(' -> paren++
                ')' -> { paren--; if (paren < 0) return false }
                '[' -> bracket++
                ']' -> { bracket--; if (bracket < 0) return false }
                '/' -> if (i + 1 < selector.length && selector[i + 1] == '*') return false
            }
            i++
        }
        return quote == NUL && paren == 0 && bracket == 0
    }

    /**
     * 扩展选择器不会拼进 CSS（由页面运行时逐元素执行），但仍要限制长度与危险字符，
     * 防止规则里夹带花括号 / 注释 / 模板字符串。`:style()` 的声明里允许 `;`。
     */
    fun isSafeExtendedSelector(selector: String): Boolean {
        if (selector.isEmpty() || selector.length > MAX_EXT_SELECTOR) return false
        var paren = 0
        var bracket = 0
        var quote = NUL
        var i = 0
        while (i < selector.length) {
            val ch = selector[i]
            if (quote != NUL) {
                if (ch == '\\') { i += 2; continue }
                if (ch == quote) quote = NUL
                i++
                continue
            }
            when (ch) {
                '"', '\'' -> quote = ch
                '\\' -> { i += 2; continue }
                '{', '}', '<', '>' -> return false
                '`' -> return false
                '(' -> paren++
                ')' -> { paren--; if (paren < 0) return false }
                '[' -> bracket++
                ']' -> { bracket--; if (bracket < 0) return false }
                '/' -> if (i + 1 < selector.length && selector[i + 1] == '*') return false
            }
            i++
        }
        return quote == NUL && paren == 0 && bracket == 0
    }

    /** 域名部分 → (include, exclude)；无法解析返回 null。include 为空表示通用规则。 */
    private fun domainsOf(domainPart: String): Pair<Array<String>?, Array<String>?>? {
        if (domainPart.isBlank()) return Pair(null, null)
        val inc = ArrayList<String>()
        val exc = ArrayList<String>()
        var unsupported = false
        for (entry in domainPart.split(',')) {
            val d = entry.trim().lowercase()
            if (d.isEmpty()) continue
            val neg = d.startsWith("~")
            val name = if (neg) d.substring(1) else d
            // 实体（google.*）、正则、通配都不支持
            if (name.contains('*') || name.startsWith("/") || !name.contains('.') && name != "localhost") {
                unsupported = true
                continue
            }
            if (neg) exc.add(name) else inc.add(name)
        }
        if (inc.isEmpty() && exc.isEmpty()) return null
        if (inc.isEmpty() && unsupported) return null
        return Pair(
            if (inc.isEmpty()) null else inc.toTypedArray(),
            if (exc.isEmpty()) null else exc.toTypedArray(),
        )
    }

    private fun buildCos(domainPart: String, selector: String): CosRule? {
        val d = domainsOf(domainPart) ?: return null
        return CosRule(selector, d.first, d.second)
    }

    private fun buildScriptlet(domainPart: String, body: String): ScriptletRule? {
        val parts = splitScriptletArgs(body)
        val name = parts.firstOrNull()?.trim()?.lowercase().orEmpty()
        if (name !in SAFE_SCRIPTLETS) return null
        val args = parts.drop(1).map { it.trim() }
        if (args.size > 4 || args.any { it.length > 200 }) return null
        val d = domainsOf(domainPart) ?: return null
        return ScriptletRule(name, args, d.first, d.second)
    }

    /** 按逗号切参数，尊重引号与反斜杠转义（uBO 的 `+js(name, 'a,b')`）。 */
    private fun splitScriptletArgs(body: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quote = NUL
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            if (quote != NUL) {
                if (ch == '\\' && i + 1 < body.length) {
                    sb.append(body[i + 1])
                    i += 2
                    continue
                }
                if (ch == quote) quote = NUL else sb.append(ch)
                i++
                continue
            }
            when (ch) {
                '"', '\'' -> quote = ch
                ',' -> {
                    out.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    /* ---------------- hosts ---------------- */

    private fun hostsLineDomain(line: String): String? {
        val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        if (parts[0] != "0.0.0.0" && parts[0] != "127.0.0.1" && parts[0] != "::1") return null
        val host = parts[1].lowercase()
        if (!host.contains('.') || host == "localhost" || host.endsWith(".localdomain")) return null
        if (host.any { !(it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' || it == '_') }) return null
        return host
    }

    private fun hostBlockRule(host: String): ParsedNet = ParsedNet(
        NetRule(arrayOf("$host^"), true, false, false, 0, 0, null, null, false),
        hostKey = host,
        token = null,
    )

    /** 规范化规则文本：选项排序、忽略大小写、去掉 `badfilter` 自身；用于 `$badfilter` 精确匹配。 */
    private fun canonicalOf(body: String, exception: Boolean, optStr: String): String {
        val opts = optStr.split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it != "badfilter" }
            .sorted()
        return buildString {
            if (exception) append("@@")
            append(body.lowercase())
            if (opts.isNotEmpty()) append('$').append(opts.joinToString(","))
        }
    }

    /* ---------------- 网络规则 ---------------- */

    /** 返回 (规则, 是否例外)；不支持的返回 null。 */
    private fun parseNet(line0: String): Pair<ParsedNet, Boolean>? {
        var line = line0
        var exception = false
        if (line.startsWith("@@")) {
            exception = true
            line = line.substring(2)
        }
        if (line.isEmpty()) return null

        var optStr = ""
        val dollar = line.lastIndexOf('$')
        if (dollar >= 0) {
            val candidate = line.substring(dollar + 1)
            // 选项里不会出现 / 和空格；正则规则里的 $ 属于正则本身
            if (!candidate.contains('/') && !candidate.contains(' ')) {
                optStr = candidate
                line = line.substring(0, dollar)
            }
        }
        if (line.isEmpty()) return null

        // 正则规则（/.../）不支持
        val opts = parseOptions(optStr) ?: return null
        val canonical = canonicalOf(line, exception, optStr)

        // 正则规则：/.../；不在安全子集内直接跳过（不误伤）
        val regex = if (line.length >= 2 && line[0] == '/' && line[line.length - 1] == '/') {
            val body = line.substring(1, line.length - 1)
            if (body.isEmpty()) return null
            SafeRegex.compile(body, caseSensitive = opts.matchCase) ?: return null
        } else null
        if (regex != null) {
            val types = opts.finalTypes() ?: return null
            val rule = NetRule(
                segs = emptyArray(),
                hostAnchor = false,
                startAnchor = false,
                endAnchor = false,
                types = types,
                party = opts.party,
                include = opts.include?.toTypedArray(),
                exclude = opts.exclude?.toTypedArray(),
                important = opts.important,
                regex = regex,
                redirect = opts.redirect,
            )
            return Pair(ParsedNet(rule, hostKey = null, token = null, control = opts.control), exception)
        }

        var hostAnchor = false
        var startAnchor = false
        var endAnchor = false
        var body = line
        if (body.startsWith("||")) {
            hostAnchor = true
            body = body.substring(2)
        } else if (body.startsWith("|")) {
            startAnchor = true
            body = body.substring(1)
        }
        if (body.endsWith("|")) {
            endAnchor = true
            body = body.substring(0, body.length - 1)
        }
        body = body.lowercase()
        if (body.isEmpty()) return null
        if (hostAnchor && body.startsWith("*")) return null

        // 压缩连续的 *，去掉首尾的 *
        val sb = StringBuilder(body.length)
        var prevStar = false
        for (ch in body) {
            if (ch == '*') {
                if (!prevStar) sb.append(ch)
                prevStar = true
            } else {
                sb.append(ch)
                prevStar = false
            }
        }
        body = sb.toString()
        if (body.startsWith("*")) {
            body = body.substring(1)
            startAnchor = false
        }
        if (body.endsWith("*")) {
            body = body.substring(0, body.length - 1)
            endAnchor = false
        }
        if (body.isEmpty()) return null

        val segs = body.split('*').filter { it.isNotEmpty() }
        if (segs.isEmpty()) return null

        // 太短、没有锚点的规则会误伤大量请求
        val literal = body.count { it != '*' && it != '^' }
        if (!hostAnchor && !startAnchor && literal < 4) return null
        if (hostAnchor && literal < 4) return null

        val types = opts.finalTypes() ?: return null
        val rule = NetRule(
            segs = segs.toTypedArray(),
            hostAnchor = hostAnchor,
            startAnchor = startAnchor,
            endAnchor = endAnchor,
            types = types,
            party = opts.party,
            include = opts.include?.toTypedArray(),
            exclude = opts.exclude?.toTypedArray(),
            important = opts.important,
            redirect = opts.redirect,
        )
        val hostKey = if (hostAnchor) hostKeyOf(segs[0], segs.size == 1, endAnchor) else null
        val token = if (hostKey == null) bestToken(segs, hostAnchor || startAnchor, endAnchor) else null
        return Pair(ParsedNet(rule, hostKey, token, opts.control, canonical, opts.badFilter), exception)
    }

    /** `||example.com^` / `||example.com/path` 的域名键；域名后必须有终止符，避免 `||example.com` 命中 example.community */
    private fun hostKeyOf(first: String, single: Boolean, endAnchor: Boolean): String? {
        var end = -1
        for (i in first.indices) {
            val ch = first[i]
            if (ch == '/' || ch == '^' || ch == ':' || ch == '?') { end = i; break }
        }
        if (end < 0) {
            // 整条规则就是 ||example.com| 这种
            if (single && endAnchor) end = first.length else return null
        }
        if (end <= 0) return null
        val key = first.substring(0, end)
        if (!key.contains('.')) return null
        for (ch in key) {
            if (!(ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '-' || ch == '_')) return null
        }
        return key
    }

    /** 几乎每个 URL 都有的 token，拿来建索引等于没建 */
    private val COMMON_TOKENS = setOf("http", "https", "www", "com", "net", "org", "html", "htm", "php", "cgi")

    private fun isTokenChar(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9'

    /** 取规则里最长的、两侧都有明确边界的 token，用来给规则建倒排索引。 */
    private fun bestToken(segs: List<String>, firstAnchored: Boolean, endAnchor: Boolean): String? {
        var best: String? = null
        for ((si, seg) in segs.withIndex()) {
            var i = 0
            while (i < seg.length) {
                if (!isTokenChar(seg[i])) { i++; continue }
                var j = i
                while (j < seg.length && isTokenChar(seg[j])) j++
                val leftOk = i > 0 || (si == 0 && firstAnchored)
                val rightOk = j < seg.length || (si == segs.lastIndex && endAnchor)
                val len = j - i
                if (leftOk && rightOk && len >= 3 && len <= 40 && (best == null || len > best.length)) {
                    val t = seg.substring(i, j)
                    if (t !in COMMON_TOKENS) best = t
                }
                i = j
            }
        }
        return best
    }

    private class Opts {
        var types = 0
        var negTypes = 0
        var party = 0
        var include: ArrayList<String>? = null
        var exclude: ArrayList<String>? = null
        var important = false
        var control = 0
        var badFilter = false
        var matchCase = false
        var redirect: String? = null

        /** 返回 null 表示这条规则永远不会匹配（类型被排除光了） */
        fun finalTypes(): Int? {
            if (types == 0 && negTypes == 0) return 0
            val base = if (types == 0) AdType.ALL else types
            val result = base and negTypes.inv() and AdType.ALL
            return if (result == 0) null else result
        }
    }

    private fun typeBits(name: String): Int = when (name) {
        "script" -> AdType.SCRIPT
        "image" -> AdType.IMAGE
        "stylesheet", "css" -> AdType.STYLESHEET
        "xmlhttprequest", "xhr", "fetch" -> AdType.XHR
        "subdocument", "frame" -> AdType.SUBDOC
        "font" -> AdType.FONT
        "media" -> AdType.MEDIA
        "object", "object-subrequest", "other", "ping", "beacon", "websocket", "webrtc" -> AdType.OTHER
        "all" -> AdType.ALL
        else -> -1
    }

    /** 选项里出现我们实现不了的东西，整条规则丢弃，避免把「重定向 / 改写」规则当成「直接拦截」。 */
    private fun parseOptions(optStr: String): Opts? {
        val o = Opts()
        if (optStr.isEmpty()) return o
        for (raw in optStr.split(',')) {
            var opt = raw.trim().lowercase()
            if (opt.isEmpty()) continue
            var neg = false
            if (opt.startsWith("~")) {
                neg = true
                opt = opt.substring(1)
            }
            val eq = opt.indexOf('=')
            val name = if (eq >= 0) opt.substring(0, eq) else opt
            val value = if (eq >= 0) opt.substring(eq + 1) else ""
            when (name) {
                "third-party", "3p", "strict3p" -> o.party = if (neg) -1 else 1
                "first-party", "1p", "strict1p" -> o.party = if (neg) 1 else -1
                "important" -> o.important = true
                "badfilter" -> o.badFilter = true
                "redirect", "redirect-rule" -> {
                    val name = value.trim()
                    if (name.isEmpty() || name.length > 128) return null
                    if (name.any { !(it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' || it == '/') }) return null
                    o.redirect = name
                }
                "match-case" -> o.matchCase = true
                "empty", "mp4" -> Unit
                "elemhide", "ehide" -> o.control = o.control or AdControl.ELEMHIDE
                "generichide", "ghide" -> o.control = o.control or AdControl.GENERICHIDE
                "specifichide", "shide" -> o.control = o.control or AdControl.SPECIFICHIDE
                "genericblock" -> o.control = o.control or AdControl.GENERICBLOCK
                "document", "doc" -> o.control = o.control or AdControl.DOCUMENT
                "domain", "from" -> {
                    if (value.isEmpty()) return null
                    for (d in value.split('|')) {
                        val dn = d.trim()
                        if (dn.isEmpty()) continue
                        val dneg = dn.startsWith("~")
                        val dname = if (dneg) dn.substring(1) else dn
                        if (dname.contains('*') || dname.startsWith("/")) return null
                        if (dneg) {
                            (o.exclude ?: ArrayList<String>().also { o.exclude = it }).add(dname)
                        } else {
                            (o.include ?: ArrayList<String>().also { o.include = it }).add(dname)
                        }
                    }
                }
                else -> {
                    val bits = typeBits(name)
                    if (bits < 0) return null
                    if (neg) o.negTypes = o.negTypes or bits else o.types = o.types or bits
                }
            }
        }
        return o
    }
}

/* ------------------------------------------------------------------ */
/* 匹配                                                                */
/* ------------------------------------------------------------------ */

/** 一次请求的匹配上下文。[url] 必须是小写。 */
class ReqCtx(
    @JvmField val url: String,
    @JvmField val host: String,
    @JvmField val hostStart: Int,
    @JvmField val pageHost: String,
    @JvmField val type: Int,
) {
    // 0 = 未计算，1 = 第三方，2 = 同站。只有带 $third-party / $~third-party 的规则才会读取，
    // 其余请求不再为每个子资源计算两次可注册域名。
    private var party = 0

    val thirdParty: Boolean
        get() {
            if (party == 0) party = if (AdMatch.isThirdParty(host, pageHost)) 1 else 2
            return party == 1
        }
}

object AdMatch {

    /** 正则规则只对不超过这个长度的 URL 生效（与 DNR 同一口径） */
    const val MAX_REGEX_URL = 4096

    private val SLD = setOf("com", "net", "org", "gov", "edu", "co", "ac", "or", "ne", "go")

    fun domainMatches(host: String, domain: String): Boolean =
        host == domain || (host.length > domain.length && host.endsWith(domain) && host[host.length - domain.length - 1] == '.')

    /** 近似的可注册域名（不引入完整公共后缀表）：处理 com.cn / co.uk 这类二级后缀。 */
    fun registrable(host: String): String {
        if (host.isEmpty() || host[0] == '[') return host
        if (host.all { it.isDigit() || it == '.' }) return host
        // 请求热路径：用 lastIndexOf 定位末尾几段，避免 split / takeLast / joinToString 产生的临时对象
        val d1 = host.lastIndexOf('.')
        if (d1 < 0) return host
        val d2 = host.lastIndexOf('.', d1 - 1)
        if (d2 < 0) return host // 只有两段
        val lastLen = host.length - d1 - 1
        if (lastLen == 2 && host.substring(d2 + 1, d1) in SLD) {
            val d3 = host.lastIndexOf('.', d2 - 1)
            return if (d3 < 0) host else host.substring(d3 + 1)
        }
        return host.substring(d2 + 1)
    }

    /**
     * host 不是公共后缀本身（粗略判断，与 [registrable] 同一套启发式）：至少两段，且不是 co.uk 这一类。
     * 用于拒绝 `*.com` / `*.co.uk` 这样的过宽通配符规则。
     */
    fun isRegistrableOrDeeper(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size < 2 || parts.any { it.isEmpty() }) return false
        val last = parts[parts.size - 1]
        val second = parts[parts.size - 2]
        if (parts.size == 2 && last.length == 2 && second in SLD) return false
        return true
    }

    fun isThirdParty(host: String, pageHost: String): Boolean {
        if (pageHost.isEmpty() || host.isEmpty()) return false
        return registrable(host) != registrable(pageHost)
    }

    /** 从小写 URL 里取主机名的起止位置，没有找到返回 null。 */
    fun hostRange(url: String): IntArray? {
        val scheme = url.indexOf("://")
        if (scheme < 0) return null
        var start = scheme + 3
        var end = url.length
        for (i in start until url.length) {
            val ch = url[i]
            if (ch == '/' || ch == '?' || ch == '#') { end = i; break }
        }
        val at = url.lastIndexOf('@', end - 1)
        if (at >= start) start = at + 1
        // 去掉端口
        if (end > start && url[start] != '[') {
            val colon = url.lastIndexOf(':', end - 1)
            if (colon >= start) end = colon
        }
        if (end <= start) return null
        return intArrayOf(start, end)
    }

    /** 由 Accept 头与 URL 扩展名推断资源类型；拿不到线索时返回「脚本 / XHR / 其他」。 */
    fun inferType(url: String, accept: String?): Int {
        val a = accept?.lowercase().orEmpty()
        if (a.startsWith("image/")) return AdType.IMAGE
        if (a.contains("text/css")) return AdType.STYLESHEET
        if (a.contains("text/html")) return AdType.SUBDOC
        var pathEnd = url.indexOf('?')
        if (pathEnd < 0) pathEnd = url.indexOf('#')
        if (pathEnd < 0) pathEnd = url.length
        val slash = url.lastIndexOf('/', pathEnd - 1)
        val dot = url.lastIndexOf('.', pathEnd - 1)
        if (dot > slash && dot > 0) {
            when (url.substring(dot + 1, pathEnd)) {
                "js", "mjs" -> return AdType.SCRIPT
                "css" -> return AdType.STYLESHEET
                "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "bmp", "avif", "apng" -> return AdType.IMAGE
                "woff", "woff2", "ttf", "otf", "eot" -> return AdType.FONT
                "mp4", "webm", "m3u8", "mp3", "ogg", "m4a", "flv", "mpd", "m4s" -> return AdType.MEDIA
                "html", "htm" -> return AdType.SUBDOC
            }
        }
        return AdType.SCRIPT or AdType.XHR or AdType.OTHER
    }

    /** ^ 匹配的分隔符：除字母、数字、_ - . % 之外的任意字符 */
    private fun isSep(c: Char): Boolean =
        !(c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-' || c == '.' || c == '%')

    /** 段 [seg] 必须从 url[pos] 开始完整匹配（支持 ^），返回结束位置，失败 -1。 */
    private fun matchSegAt(url: String, pos: Int, seg: String): Int {
        var u = pos
        val n = seg.length
        var i = 0
        while (i < n) {
            val pc = seg[i]
            if (pc == '^') {
                if (u == url.length) {
                    // ^ 可以在 URL 末尾匹配「空」，但它必须是段里的最后一个字符
                    return if (i == n - 1) u else -1
                }
                if (!isSep(url[u])) return -1
                u++
            } else {
                if (u >= url.length || url[u] != pc) return -1
                u++
            }
            i++
        }
        return u
    }

    /** 从 [from] 起向后找 [seg] 的最左匹配，返回匹配结束位置。 */
    private fun findSegEnd(url: String, from: Int, seg: String): Int {
        if (seg.indexOf('^') < 0) {
            val idx = url.indexOf(seg, from)
            return if (idx < 0) -1 else idx + seg.length
        }
        var s = from
        while (s <= url.length) {
            val e = matchSegAt(url, s, seg)
            if (e >= 0) return e
            s++
        }
        return -1
    }

    /** 带末尾锚点（|）的最后一段：必须正好贴着 URL 末尾。 */
    private fun matchSegSuffix(url: String, from: Int, seg: String): Int {
        val s0 = url.length - seg.length
        for (cand in intArrayOf(s0, s0 + 1)) {
            if (cand < from || cand > url.length) continue
            if (matchSegAt(url, cand, seg) == url.length) return url.length
        }
        return -1
    }

    private fun matchRuleAt(rule: NetRule, url: String, start: Int, anchoredStart: Boolean): Boolean {
        val segs = rule.segs
        val last = segs.size - 1
        var pos = start
        for (k in 0..last) {
            val seg = segs[k]
            val mustEnd = rule.endAnchor && k == last
            val e: Int = if (k == 0 && anchoredStart) {
                val m = matchSegAt(url, pos, seg)
                if (m >= 0 && mustEnd && m != url.length) -1 else m
            } else if (mustEnd) {
                matchSegSuffix(url, pos, seg)
            } else {
                findSegEnd(url, pos, seg)
            }
            if (e < 0) return false
            pos = e
        }
        return true
    }

    private fun constraintsOk(rule: NetRule, ctx: ReqCtx): Boolean {
        if (rule.types != 0 && (rule.types and ctx.type) == 0) return false
        if (rule.party == 1 && !ctx.thirdParty) return false
        if (rule.party == -1 && ctx.thirdParty) return false
        val inc = rule.include
        if (inc != null) {
            var hit = false
            for (d in inc) if (domainMatches(ctx.pageHost, d)) { hit = true; break }
            if (!hit) return false
        }
        val exc = rule.exclude
        if (exc != null) {
            for (d in exc) if (domainMatches(ctx.pageHost, d)) return false
        }
        return true
    }

    /** 域名索引命中后：host 的后缀从 [suffixOffset] 开始对上了规则的域名键。 */
    fun matchIndexed(rule: NetRule, ctx: ReqCtx, suffixOffset: Int): Boolean {
        if (!constraintsOk(rule, ctx)) return false
        return matchRuleAt(rule, ctx.url, ctx.hostStart + suffixOffset, true)
    }

    fun matchGeneral(rule: NetRule, ctx: ReqCtx): Boolean {
        if (!constraintsOk(rule, ctx)) return false
        // 超长 URL 不做正则匹配：限制回溯输入，避免少数异常长 URL 拖慢整页
        rule.regex?.let { return ctx.url.length <= MAX_REGEX_URL && it.matcher(ctx.url).find() }
        val url = ctx.url
        if (rule.hostAnchor) {
            val hostEnd = ctx.hostStart + ctx.host.length
            var cand = ctx.hostStart
            while (cand < hostEnd) {
                if (matchRuleAt(rule, url, cand, true)) return true
                val dot = url.indexOf('.', cand)
                if (dot < 0 || dot >= hostEnd) break
                cand = dot + 1
            }
            return false
        }
        return matchRuleAt(rule, url, 0, rule.startAnchor)
    }
}

/* ------------------------------------------------------------------ */
/* 编译后的规则集                                                      */
/* ------------------------------------------------------------------ */

/** FNV-1a 64：token 的查找键，避免每次请求 substring 分配。 */
private fun tokenHash(s: CharSequence, start: Int, end: Int): Long {
    var h = -3750763034362895579L // 14695981039346656037 的有符号形式
    var i = start
    while (i < end) {
        h = h xor s[i].code.toLong()
        h *= 1099511628211L
        i++
    }
    return h
}

/**
 * 只用于 Long 键的开放寻址表：网络热路径上不能用 `HashMap<Long, _>`（每次 get 都会装箱）。
 * 构建期只增不改，运行期只读；容量按 2 的幂扩容。
 */
private class LongBucketMap<V> {
    private var keys = LongArray(16)
    private var values = arrayOfNulls<Any?>(16)
    private var size = 0

    fun isNotEmpty(): Boolean = size > 0

    fun get(key: Long): V? {
        val mask = keys.size - 1
        var idx = mix(key) and mask
        while (true) {
            val v = values[idx] ?: return null
            if (keys[idx] == key) {
                @Suppress("UNCHECKED_CAST")
                return v as V
            }
            idx = (idx + 1) and mask
        }
    }

    fun getOrPut(key: Long, factory: () -> V): V {
        val mask = keys.size - 1
        var idx = mix(key) and mask
        while (true) {
            val v = values[idx]
            if (v == null) {
                keys[idx] = key
                val created = factory()
                values[idx] = created
                size++
                if (size * 4 >= keys.size * 3) resize()
                return created
            }
            if (keys[idx] == key) {
                @Suppress("UNCHECKED_CAST")
                return v as V
            }
            idx = (idx + 1) and mask
        }
    }

    private fun resize() {
        val oldKeys = keys
        val oldValues = values
        val capacity = oldKeys.size * 2
        keys = LongArray(capacity)
        values = arrayOfNulls(capacity)
        val mask = capacity - 1
        for (i in oldValues.indices) {
            val v = oldValues[i] ?: continue
            val key = oldKeys[i]
            var idx = mix(key) and mask
            while (values[idx] != null) idx = (idx + 1) and mask
            keys[idx] = key
            values[idx] = v
        }
    }

    private fun mix(k: Long): Int {
        var x = k
        x = x xor (x ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 33)
        return (x and Long.MAX_VALUE).toInt()
    }
}

private class TokenBucket(@JvmField val token: String) {
    @JvmField val rules = ArrayList<NetRule>(2)
}

private class NetIndex {
    val byHost = HashMap<String, ArrayList<NetRule>>()
    private val byTokenHash = LongBucketMap<ArrayList<TokenBucket>>()
    val fallback = ArrayList<NetRule>()
    var size = 0
    var maxTokenBucket = 0
        private set

    fun add(p: ParsedNet) {
        size++
        val key = p.hostKey
        val token = p.token
        when {
            key != null -> byHost.getOrPut(key) { ArrayList(2) }.add(p.rule)
            token != null -> {
                val buckets = byTokenHash.getOrPut(tokenHash(token, 0, token.length)) { ArrayList(1) }
                var bucket = buckets.firstOrNull { it.token == token }
                if (bucket == null) {
                    bucket = TokenBucket(token)
                    buckets.add(bucket)
                }
                bucket.rules.add(p.rule)
                if (bucket.rules.size > maxTokenBucket) maxTokenBucket = bucket.rules.size
            }
            else -> fallback.add(p.rule)
        }
    }

    fun find(ctx: ReqCtx): NetRule? {
        if (size == 0) return null
        // 1. 域名索引：从完整主机名逐级向上
        val host = ctx.host
        var off = 0
        while (off < host.length) {
            val list = byHost[if (off == 0) host else host.substring(off)]
            if (list != null) {
                for (r in list) if (AdMatch.matchIndexed(r, ctx, off)) return r
            }
            val dot = host.indexOf('.', off)
            if (dot < 0) break
            off = dot + 1
        }
        // 2. token 倒排索引
        if (byTokenHash.isNotEmpty()) {
            val url = ctx.url
            var i = 0
            val n = url.length
            while (i < n) {
                val c = url[i]
                if (c in 'a'..'z' || c in '0'..'9') {
                    var j = i + 1
                    while (j < n && (url[j] in 'a'..'z' || url[j] in '0'..'9')) j++
                    val len = j - i
                    if (len in 3..40) {
                        val buckets = byTokenHash.get(tokenHash(url, i, j))
                        if (buckets != null) {
                            for (b in buckets) {
                                if (b.token.length == len && url.regionMatches(i, b.token, 0, len)) {
                                    for (r in b.rules) if (AdMatch.matchGeneral(r, ctx)) return r
                                }
                            }
                        }
                    }
                    i = j
                } else i++
            }
        }
        // 3. 无 token 的兜底规则
        for (r in fallback) if (AdMatch.matchGeneral(r, ctx)) return r
        return null
    }
}

/** 合并了所有启用订阅的引擎，构建后只读，可在任意线程并发使用。 */
class AdEngine(lists: List<ParsedList>) {

    private val block = NetIndex()
    private val allow = NetIndex()

    private val genericHide = LinkedHashSet<String>()
    private val genericHideExcluded = ArrayList<CosRule>()
    private val specificHide = HashMap<String, ArrayList<CosRule>>()
    private val unhideGeneric = HashSet<String>()
    private val unhideSpecific = HashMap<String, HashSet<String>>()
    private var genericCss = ""

    private val extGeneric = LinkedHashSet<String>()
    private val extGenericExcluded = ArrayList<CosRule>()
    private val extSpecific = HashMap<String, ArrayList<CosRule>>()
    private val extUnhideGeneric = HashSet<String>()
    private val extUnhideSpecific = HashMap<String, HashSet<String>>()

    private val scGeneric = ArrayList<ScriptletRule>()
    private val scGenericExcluded = ArrayList<ScriptletRule>()
    private val scSpecific = HashMap<String, ArrayList<ScriptletRule>>()

    /** 站点控制位：host（含父域名）→ [AdControl] 掩码 */
    private val controls = HashMap<String, Int>()

    private class PolicySnapshot(@JvmField val host: String, @JvmField val flags: Int)
    /** 同一页面的大量请求共用 pageHost：先读这个无锁快照，避免每请求都进 LRU 的 synchronized */
    @Volatile private var lastPolicy: PolicySnapshot? = null

    private val rulesCache = object : LinkedHashMap<String, CosmeticRules>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CosmeticRules>?): Boolean = size > 64
    }
    private val policyCache = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 64
    }

    val networkRuleCount: Int
    val cosmeticRuleCount: Int
    /** 没有 token / 域名索引、每次请求都要逐条比较的规则数（含正则）；用于诊断列表是否过重 */
    val fallbackRuleCount: Int
    /** 最大的 token 桶：某个 token 命中时要比较的规则数上限 */
    val maxTokenBucket: Int

    init {
        // $badfilter 先合并成全局集合，再装索引（跨订阅也生效）
        val disabled = HashSet<String>()
        for (l in lists) disabled.addAll(l.badFilters)
        for (l in lists) {
            for (p in l.block) if (p.canonical == null || p.canonical !in disabled) block.add(p)
            for (p in l.allow) if (p.canonical == null || p.canonical !in disabled) allow.add(p)
            for (r in l.unhide) {
                val inc = r.include
                if (inc == null) unhideGeneric.add(r.selector)
                else for (d in inc) unhideSpecific.getOrPut(d) { HashSet() }.add(r.selector)
            }
            for (r in l.hide) {
                val inc = r.include
                when {
                    inc != null -> for (d in inc) specificHide.getOrPut(d) { ArrayList(2) }.add(r)
                    r.exclude != null -> genericHideExcluded.add(r)
                    else -> genericHide.add(r.selector)
                }
            }
            for (r in l.extUnhide) {
                val inc = r.include
                if (inc == null) extUnhideGeneric.add(r.selector)
                else for (d in inc) extUnhideSpecific.getOrPut(d) { HashSet() }.add(r.selector)
            }
            for (r in l.extHide) {
                val inc = r.include
                when {
                    inc != null -> for (d in inc) extSpecific.getOrPut(d) { ArrayList(2) }.add(r)
                    r.exclude != null -> extGenericExcluded.add(r)
                    else -> extGeneric.add(r.selector)
                }
            }
            for (sc in l.scriptlets) {
                val inc = sc.include
                when {
                    inc != null -> for (d in inc) scSpecific.getOrPut(d) { ArrayList(2) }.add(sc)
                    sc.exclude != null -> scGenericExcluded.add(sc)
                    else -> scGeneric.add(sc)
                }
            }
            for (c in l.controls) controls[c.host] = (controls[c.host] ?: 0) or c.flags
        }
        networkRuleCount = block.size + allow.size
        fallbackRuleCount = block.fallback.size + allow.fallback.size
        maxTokenBucket = maxOf(block.maxTokenBucket, allow.maxTokenBucket)
        cosmeticRuleCount = genericHide.size + genericHideExcluded.size + specificHide.values.sumOf { it.size } +
            extGeneric.size + extGenericExcluded.size + extSpecific.values.sumOf { it.size } +
            scGeneric.size + scGenericExcluded.size + scSpecific.values.sumOf { it.size } + controls.size
        genericCss = buildCss(genericSelectors(emptySet()))
    }

    /* ---------------- 站点控制 ---------------- */

    /** host 或其父域名上的控制位；没有返回 0。 */
    fun controlFor(host: String): Int {
        if (host.isEmpty() || controls.isEmpty()) return 0
        lastPolicy?.let { if (it.host == host) return it.flags }
        synchronized(policyCache) { policyCache[host]?.let { lastPolicy = PolicySnapshot(host, it); return it } }
        var acc = 0
        var off = 0
        while (off < host.length) {
            val key = if (off == 0) host else host.substring(off)
            acc = acc or (controls[key] ?: 0)
            val dot = host.indexOf('.', off)
            if (dot < 0) break
            off = dot + 1
        }
        synchronized(policyCache) { policyCache[host] = acc }
        lastPolicy = PolicySnapshot(host, acc)
        return acc
    }

    private fun isGeneric(rule: NetRule): Boolean = rule.include == null && rule.exclude == null

    private fun genericSelectors(extraUnhide: Set<String>): List<String> {
        val out = ArrayList<String>(minOf(genericHide.size, MAX_GENERIC))
        for (s in genericHide) {
            if (s in unhideGeneric || s in extraUnhide) continue
            out.add(s)
            if (out.size >= MAX_GENERIC) break
        }
        return out
    }

    /** 命中规则的处理方式：普通拦截（redirect=null）或返回内置空资源；[type] 已由匹配阶段推断。 */
    class BlockDecision(@JvmField val redirect: String?, @JvmField val type: Int)

    /** 请求是否应被拦截。[url] 小写；[accept] 为请求头里的 Accept。 */
    fun shouldBlock(url: String, pageHost: String, accept: String?): Boolean = decide(url, pageHost, accept) != null

    /** 返回命中规则；[BlockDecision.redirect] 非 null 时调用方应返回空资源而不是 204。 */
    fun decide(url: String, pageHost: String, accept: String?): BlockDecision? {
        if (block.size == 0) return null
        val pol = controlFor(pageHost)
        // $document：整页放行（网络 + 元素隐藏都由调用方按 controlFor 处理）
        if (pol and AdControl.DOCUMENT != 0) return null
        val range = AdMatch.hostRange(url) ?: return null
        val host = url.substring(range[0], range[1])
        val ctx = ReqCtx(
            url = url,
            host = host,
            hostStart = range[0],
            pageHost = pageHost,
            type = AdMatch.inferType(url, accept),
        )
        val hit = block.find(ctx) ?: return null
        // $genericblock：只保留带 $domain 的定向规则
        if (pol and AdControl.GENERICBLOCK != 0 && isGeneric(hit)) return null
        if (hit.important) return BlockDecision(hit.redirect, ctx.type)
        if (allow.find(ctx) != null) return null
        return BlockDecision(hit.redirect, ctx.type)
    }

    /** 某个站点要注入的元素隐藏 CSS，没有规则时返回空串。 */
    fun cssFor(host: String): String = cosmeticRulesFor(host).css

    /**
     * 某个站点要应用的完整 cosmetic 规则：原生 CSS + 扩展选择器 + 受限脚本。
     * 结果按 host 缓存；导航、SPA 与重复请求共用。
     */
    fun cosmeticRulesFor(host: String): CosmeticRules {
        if (host.isEmpty()) return CosmeticRules.EMPTY
        synchronized(rulesCache) { rulesCache[host]?.let { return it } }
        val built = computeRules(host)
        synchronized(rulesCache) { rulesCache[host] = built }
        return built
    }

    private fun computeRules(host: String): CosmeticRules {
        val pol = controlFor(host)
        if (pol and (AdControl.ELEMHIDE or AdControl.DOCUMENT) != 0) return CosmeticRules.EMPTY
        val allowGeneric = pol and AdControl.GENERICHIDE == 0
        val allowSpecific = pol and AdControl.SPECIFICHIDE == 0

        val specific = LinkedHashSet<String>()
        val ext = LinkedHashSet<String>()
        val localUnhide = HashSet<String>()
        val localExtUnhide = HashSet<String>()

        var off = 0
        while (off < host.length) {
            val key = if (off == 0) host else host.substring(off)
            if (allowSpecific) specificHide[key]?.forEach { r ->
                val exc = r.exclude
                if (exc == null || exc.none { AdMatch.domainMatches(host, it) }) specific.add(r.selector)
            }
            if (allowSpecific) extSpecific[key]?.forEach { r ->
                val exc = r.exclude
                if (exc == null || exc.none { AdMatch.domainMatches(host, it) }) ext.add(r.selector)
            }
            unhideSpecific[key]?.let { localUnhide.addAll(it) }
            extUnhideSpecific[key]?.let { localExtUnhide.addAll(it) }
            val dot = host.indexOf('.', off)
            if (dot < 0) break
            off = dot + 1
        }
        // 只带排除域名的通用规则（~site.com##.ad）仍属「通用」，由 $generichide 控制
        if (allowGeneric) {
            for (r in genericHideExcluded) {
                val exc = r.exclude ?: continue
                if (exc.none { AdMatch.domainMatches(host, it) }) specific.add(r.selector)
            }
            for (r in extGenericExcluded) {
                val exc = r.exclude ?: continue
                if (exc.none { AdMatch.domainMatches(host, it) }) ext.add(r.selector)
            }
        }
        specific.removeAll(localUnhide)
        specific.removeAll(unhideGeneric)
        ext.removeAll(localExtUnhide)
        ext.removeAll(extUnhideGeneric)

        val generic = if (!allowGeneric) {
            ""
        } else if (localUnhide.any { it in genericHide }) {
            buildCss(genericSelectors(localUnhide))
        } else {
            genericCss
        }
        val own = if (specific.isEmpty()) "" else buildCss(specific.toList())
        val css = when {
            own.isEmpty() -> generic
            generic.isEmpty() -> own
            else -> generic + "\n" + own
        }

        // 扩展选择器：通用部分（受 $generichide 控制）在前，站点定向在后；去重并限量
        val extOut = ArrayList<String>(minOf(ext.size, MAX_EXT_SELECTORS))
        if (allowGeneric) {
            for (s in extGeneric) {
                if (s in extUnhideGeneric || s in localExtUnhide) continue
                if (s !in ext) extOut.add(s)
                if (extOut.size >= MAX_EXT_SELECTORS) break
            }
        }
        for (s in ext) {
            if (extOut.size >= MAX_EXT_SELECTORS) break
            extOut.add(s)
        }

        val scripts = ArrayList<ScriptletRule>()
        val seen = HashSet<String>()
        fun addScript(sc: ScriptletRule) {
            if (!seen.add(sc.key()) || scripts.size >= MAX_SCRIPTLETS) return
            scripts.add(sc)
        }
        if (allowGeneric) {
            for (sc in scGeneric) addScript(sc)
            for (sc in scGenericExcluded) {
                val exc = sc.exclude ?: emptyArray<String>()
                if (exc.none { AdMatch.domainMatches(host, it) }) addScript(sc)
            }
        }
        if (allowSpecific) {
            var o = 0
            while (o < host.length) {
                scSpecific[if (o == 0) host else host.substring(o)]?.forEach { addScript(it) }
                val dot = host.indexOf('.', o)
                if (dot < 0) break
                o = dot + 1
            }
        }

        return CosmeticRules(css, extOut, scripts)
    }

    private companion object {
        const val MAX_GENERIC = 8000
        const val MAX_EXT_SELECTORS = 4000
        const val MAX_SCRIPTLETS = 300
        const val CHUNK = 40

        /**
         * CSS 选择器列表里只要有一个选择器非法，整条规则都会失效。
         * 分成小块各自成规则，坏选择器最多废掉一小块。
         */
        fun buildCss(selectors: List<String>): String {
            if (selectors.isEmpty()) return ""
            val sb = StringBuilder(selectors.size * 24)
            var i = 0
            while (i < selectors.size) {
                val end = minOf(i + CHUNK, selectors.size)
                if (sb.isNotEmpty()) sb.append('\n')
                for (k in i until end) {
                    if (k > i) sb.append(',')
                    sb.append(selectors[k])
                }
                sb.append("{display:none!important}")
                i = end
            }
            return sb.toString()
        }
    }
}
