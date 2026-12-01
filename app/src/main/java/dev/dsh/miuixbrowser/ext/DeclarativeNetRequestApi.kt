/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import android.net.Uri
import dev.dsh.miuixbrowser.util.SafeRegex
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * MV3 declarativeNetRequest dynamic rules. The implementation deliberately supports a safe,
 * useful subset (block / redirect / allow, URL and resource-type conditions); unsupported
 * conditions are rejected rather than silently broadening a rule.
 */
class DeclarativeNetRequestApi(private val dataDir: (String) -> File, private val extensions: () -> List<InstalledExtension>) {
    internal data class Rule(
        val json: JSONObject,
        val id: Int,
        val priority: Int,
        val action: String,
        /** regexFilter 已编译；null = 用 urlFilter */
        val regex: java.util.regex.Pattern? = null,
        val caseSensitive: Boolean = false,
        /** 规则来源：dynamic / session / 静态 ruleset id（getMatchedRules 的 rulesetId） */
        val source: String = "dynamic",
    )

    private class StaticSet(val id: String, val rules: List<Rule>)
    private class StaticState(val sets: List<StaticSet>, val enabled: MutableSet<String>)

    private val cache = ConcurrentHashMap<String, List<Rule>>()
    private val staticCache = ConcurrentHashMap<String, StaticState>()
    /** MV3 session rules：内存态，浏览器进程结束 / 拓展停用即清空（与 Chrome 一致）。 */
    private val session = ConcurrentHashMap<String, List<Rule>>()

    /** getMatchedRules 用的最近匹配记录（按 tab 存，容量有上限） */
    private class Matched(val extId: String, val ruleId: Int, val rulesetId: String, val tabId: Int, val time: Long)
    private val matched = java.util.concurrent.ConcurrentHashMap<Int, java.util.ArrayDeque<Matched>>()

    fun register(router: ApiRouter) {
        router.register("declarativeNetRequest.getDynamicRules") { ctx, _ ->
            JSONArray(load(ctx.ext).map { JSONObject(it.json.toString()) })
        }
        router.register("declarativeNetRequest.updateDynamicRules") { ctx, args ->
            val update = args.optJSONObject(0) ?: JSONObject()
            val current = load(ctx.ext).associateBy { it.id }.toMutableMap()
            applyRuleUpdate(current, update)
            save(ctx.ext, current.values.sortedWith(compareByDescending<Rule> { it.priority }.thenBy { it.id }))
            JSONObject().put("rules", current.size)
        }
        router.register("declarativeNetRequest.getEnabledRulesets") { ctx, _ ->
            JSONArray(enabledRulesetIds(ctx.ext))
        }
        router.register("declarativeNetRequest.updateEnabledRulesets") { ctx, args ->
            val o = args.optJSONObject(0) ?: JSONObject()
            updateEnabledRulesets(ctx.ext, ids(o.optJSONArray("enableRulesetIds")), ids(o.optJSONArray("disableRulesetIds")))
            null
        }
        router.register("declarativeNetRequest.getSessionRules") { ctx, _ ->
            JSONArray(sessionRules(ctx.ext).map { JSONObject(it.json.toString()) })
        }
        router.register("declarativeNetRequest.updateSessionRules") { ctx, args ->
            updateSessionRules(ctx.ext, args.optJSONObject(0) ?: JSONObject())
            null
        }
        router.register("declarativeNetRequest.getAvailableRulesets") { ctx, _ ->
            // 当前实现：manifest 声明的静态 ruleset 都可启用（不做安装期规则数量校验）
            JSONArray(ctx.ext.spec.dnrRulesets.map { it.id })
        }
        router.register("declarativeNetRequest.isRegexSupported") { _, args ->
            val f = args.argOrNull(0) as? JSONObject
                ?: throw bad("isRegexSupported 需要 IsRegexSupportedOptions 对象")
            val regex = f.optString("regex")
            if (regex.isBlank()) throw bad("regex 不能为空")
            val caseSensitive = f.optBoolean("isCaseSensitive", false)
            val supported = SafeRegex.isSafe(regex) && SafeRegex.compile(regex, caseSensitive) != null
            JSONObject().put("isSupported", supported).also { o ->
                if (!supported) o.put("reason", "unsupported")
            }
        }
        router.register("declarativeNetRequest.getMatchedRules") { ctx, args ->
            val f = args.argOrNull(0) as? JSONObject ?: JSONObject()
            val onlyTab = if (f.has("tabId")) f.optInt("tabId") else null
            JSONObject().put("rules", matchedRules(ctx.ext.spec.id, onlyTab, f.optLong("minTimeStamp", 0L)))
        }
    }

    internal fun matchedRules(extId: String, tabId: Int?, minTime: Long): JSONArray {
        val out = JSONArray()
        synchronized(matched) {
            val queues = if (tabId != null) listOfNotNull(matched[tabId]) else matched.values.toList()
            for (q in queues) for (m in q) {
                if (m.extId != extId || m.time < minTime) continue
                out.put(
                    JSONObject()
                        .put("ruleId", m.ruleId)
                        .put("rulesetId", m.rulesetId)
                        .put("tabId", m.tabId)
                        .put("timeStamp", m.time),
                )
            }
        }
        return out
    }

    /** 标签关闭时清掉匹配记录，避免长会话里按 tab id 累积。 */
    fun forgetTab(tabId: Int) { matched.remove(tabId) }

    private fun record(tabId: Int, ext: InstalledExtension, rule: Rule) {
        val q = matched.computeIfAbsent(tabId) { java.util.ArrayDeque() }
        synchronized(matched) {
            q.addLast(Matched(ext.spec.id, rule.id, rule.source, tabId, System.currentTimeMillis()))
            while (q.size > MAX_MATCHED_PER_TAB) q.pollFirst()
        }
    }

    /** updateDynamicRules / updateSessionRules 共用的增量语义：先校验整批，再一次性提交。 */
    private fun applyRuleUpdate(current: MutableMap<Int, Rule>, update: JSONObject) {
        val remove = update.optJSONArray("removeRuleIds") ?: JSONArray()
        val add = update.optJSONArray("addRules") ?: JSONArray()
        for (i in 0 until remove.length()) current.remove(remove.optInt(i))
        val parsed = (0 until add.length()).map { i -> parseRule(add.optJSONObject(i) ?: throw bad("addRules[$i] 必须是对象")) }
        parsed.forEach { if (it.id in current) throw bad("规则 ID 已存在：${it.id}") else current[it.id] = it }
        if (current.size > MAX_RULES) throw bad("规则最多 $MAX_RULES 条")
    }

    internal fun sessionRules(ext: InstalledExtension): List<Rule> = session[ext.spec.id] ?: emptyList()

    internal fun updateSessionRules(ext: InstalledExtension, update: JSONObject) {
        val current = sessionRules(ext).associateBy { it.id }.toMutableMap()
        applyRuleUpdate(current, update)
        session[ext.spec.id] = current.values
            .map { it.copy(source = "session") }
            .sortedWith(compareByDescending<Rule> { it.priority }.thenBy { it.id })
    }

    fun forget(extId: String) {
        cache.remove(extId)
        staticCache.remove(extId)
        session.remove(extId)
        synchronized(matched) { matched.values.forEach { q -> q.removeIf { it.extId == extId } } }
    }

    /** 当前启用的静态 ruleset id（按 manifest 顺序）。 */
    internal fun enabledRulesetIds(ext: InstalledExtension): List<String> {
        val st = staticState(ext)
        return st.sets.filter { it.id in st.enabled }.map { it.id }
    }

    /** getEnabledRulesets 的写入口；未知 id 抛 BAD_REQUEST。 */
    internal fun updateEnabledRulesets(ext: InstalledExtension, enable: Collection<String>, disable: Collection<String>) {
        val st = staticState(ext)
        val known = st.sets.map { it.id }.toSet()
        val unknown = (enable.asSequence() + disable.asSequence()).firstOrNull { it !in known }
        if (unknown != null) throw bad("未知的 ruleset id：$unknown")
        st.enabled.removeAll(disable.toSet())
        st.enabled.addAll(enable)
        persistEnabled(ext, st.enabled)
    }

    /** Called on WebView's request interception thread. */
    fun intercept(tabId: Int, request: WebResourceRequest, initiatorUrl: String? = null): WebResourceResponse? {
        val winner = findRule(request.url.toString(), tabId, requestType(request), request.method.uppercase(), initiatorUrl) ?: return null
        val (ext, rule) = winner
        if (rule.action == "allow") return null
        val action = rule.json.optJSONObject("action") ?: return null
        if (rule.action == "block") return emptyResponse(204)
        if (rule.action == "upgradeScheme") {
            val target = upgradeTarget(request.url.toString()) ?: return null
            if (!PermissionChecker.hasHostAccess(ext, target)) return null
            return WebResourceResponse("text/plain", "UTF-8", 302, "Found", mapOf("Location" to target), ByteArrayInputStream(ByteArray(0)))
        }
        if (rule.action == "redirect") {
            val redirect = action.optJSONObject("redirect") ?: return null
            val target = redirect.optString("url")
            if (target.isBlank()) return null
            val parsed = runCatching { Uri.parse(target) }.getOrNull() ?: return null
            if (parsed.scheme !in setOf("http", "https") || parsed.host.isNullOrBlank()) return null
            val hostAllowed = PermissionChecker.hasHostAccess(ext, target) || "declarativeNetRequestWithHostAccess" in PermissionChecker.effectivePermissions(ext)
            if (!hostAllowed) return null
            return WebResourceResponse("text/plain", "UTF-8", 302, "Found", mapOf("Location" to target), ByteArrayInputStream(ByteArray(0)))
        }
        return null
    }

    /**
     * 选出优先级最高的动态 / 静态规则。抽成纯函数方便测试（intercept 只负责把 WebResourceRequest 转成参数）。
     */
    internal fun findRule(url: String, tabId: Int, type: String, method: String, initiatorUrl: String? = null): Pair<InstalledExtension, Rule>? {
        val all = extensions().asSequence()
            .filter { it.enabled && PermissionChecker.effectivePermissions(it).any { p -> p == "declarativeNetRequest" || p == "declarativeNetRequestWithHostAccess" } }
            .flatMap { ext -> (load(ext) + staticRules(ext) + sessionRules(ext)).asSequence().map { ext to it } }
            .toList()
        // allowAllRequests：匹配的是「文档」而不是子资源。子资源用顶层页面地址当文档地址。
        val documentUrl = if (type == "main_frame") url else initiatorUrl
        if (documentUrl != null) {
            val allowAll = all.firstOrNull { (ext, rule) ->
                rule.action == "allowAllRequests" && matches(rule, documentUrl, tabId, "main_frame", method, ext, initiatorUrl)
            }
            if (allowAll != null) {
                record(tabId, allowAll.first, allowAll.second)
                return null
            }
        }
        val winner = all.asSequence()
            .filter { it.second.action != "allowAllRequests" }
            .filter { (ext, rule) -> matches(rule, url, tabId, type, method, ext, initiatorUrl) }
            .sortedWith(compareByDescending<Pair<InstalledExtension, Rule>> { it.second.priority }.thenBy { actionRank(it.second.action) })
            .firstOrNull()
        if (winner != null) record(tabId, winner.first, winner.second)
        return winner
    }

    private fun load(ext: InstalledExtension): List<Rule> = cache[ext.spec.id] ?: synchronized(cache) {
        cache[ext.spec.id] ?: run {
            val f = File(dataDir(ext.spec.id), "declarative_net_request_dynamic.json")
            val rules = runCatching {
                val a = JSONArray(if (f.isFile) f.readText(Charsets.UTF_8) else "[]")
                (0 until a.length()).mapNotNull { i -> runCatching { parseRule(a.getJSONObject(i)) }.getOrNull() }
            }.getOrDefault(emptyList())
            rules.also { cache[ext.spec.id] = it }
        }
    }

    private fun staticRules(ext: InstalledExtension): List<Rule> {
        val st = staticState(ext)
        if (st.enabled.isEmpty()) return emptyList()
        return st.sets.filter { it.id in st.enabled }.flatMap { set -> set.rules.map { it.copy(source = set.id) } }
    }

    private fun staticState(ext: InstalledExtension): StaticState = staticCache[ext.spec.id] ?: synchronized(staticCache) {
        staticCache[ext.spec.id] ?: run {
            val sets = ext.spec.dnrRulesets.map { spec ->
                StaticSet(spec.id, loadRuleset(ext, spec.path) ?: emptyList())
            }
            val persisted = readEnabled(ext)
            val enabled = if (persisted == null) {
                ext.spec.dnrRulesets.filter { it.enabled }.map { it.id }.toCollection(LinkedHashSet())
            } else {
                persisted.filter { id -> sets.any { it.id == id } }.toCollection(LinkedHashSet())
            }
            StaticState(sets, enabled).also { staticCache[ext.spec.id] = it }
        }
    }

    /** 读包内 ruleset（文件或目录，目录按文件名排序合并）；越界 / 损坏 / 超大时返回 null。 */
    private fun loadRuleset(ext: InstalledExtension, path: String): List<Rule>? {
        val root = runCatching { ext.rootDir.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { File(root, path).canonicalFile }.getOrNull() ?: return null
        if (target.path != root.path && !target.path.startsWith(root.path + File.separator)) return null
        val files = when {
            target.isDirectory -> target.listFiles { f -> f.isFile && f.name.endsWith(".json", true) }?.sortedBy { it.name } ?: return null
            target.isFile -> listOf(target)
            else -> return null
        }
        val out = ArrayList<Rule>()
        for (raw in files) {
            val f = runCatching { raw.canonicalFile }.getOrNull() ?: continue
            if (!f.path.startsWith(root.path + File.separator) || !f.isFile) continue
            if (f.length() > MAX_RULESET_BYTES) continue
            val arr = runCatching { JSONArray(f.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
            for (i in 0 until arr.length()) {
                val rule = runCatching { parseRule(arr.getJSONObject(i)) }.getOrNull() ?: continue
                out.add(rule)
                if (out.size >= MAX_STATIC_RULES) return out
            }
        }
        return out
    }

    private fun enabledFile(ext: InstalledExtension) = File(dataDir(ext.spec.id), "declarative_net_request_rulesets.json")

    private fun readEnabled(ext: InstalledExtension): Set<String>? {
        val f = enabledFile(ext)
        if (!f.isFile) return null
        return runCatching {
            val a = JSONArray(f.readText(Charsets.UTF_8))
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }.toSet()
        }.getOrNull()
    }

    private fun persistEnabled(ext: InstalledExtension, enabled: Set<String>) {
        val dir = dataDir(ext.spec.id)
        if (!dir.exists() && !dir.mkdirs()) throw ApiException(ErrorCodes.INTERNAL, "无法创建规则目录")
        val f = enabledFile(ext)
        val tmp = File(dir, f.name + ".tmp")
        runCatching {
            tmp.writeText(JSONArray(enabled.toList()).toString(), Charsets.UTF_8)
            if (f.exists() && !f.delete()) error("无法替换 ruleset 状态")
            if (!tmp.renameTo(f)) error("无法提交 ruleset 状态")
        }.onFailure {
            tmp.delete()
            throw ApiException(ErrorCodes.INTERNAL, "ruleset 状态保存失败：${it.message}")
        }
    }

    private fun ids(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }

    private fun save(ext: InstalledExtension, rules: List<Rule>) {
        val dir = dataDir(ext.spec.id)
        if (!dir.exists() && !dir.mkdirs()) throw ApiException(ErrorCodes.INTERNAL, "无法创建规则目录")
        val file = File(dir, "declarative_net_request_dynamic.json")
        val tmp = File(dir, file.name + ".tmp")
        val arr = JSONArray().also { a -> rules.forEach { a.put(it.json) } }
        try {
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (file.exists() && !file.delete()) throw IllegalStateException("无法替换规则文件")
            if (!tmp.renameTo(file)) throw IllegalStateException("无法提交规则文件")
            cache[ext.spec.id] = rules
        } catch (e: Exception) {
            tmp.delete()
            throw ApiException(ErrorCodes.INTERNAL, "动态规则保存失败：${e.message}")
        }
    }

    private fun parseRule(input: JSONObject): Rule {
        val id = input.optInt("id", -1)
        if (id <= 0) throw bad("rule.id 必须是正整数")
        val priority = input.optInt("priority", 1)
        if (priority < 1) throw bad("rule.priority 必须大于 0")
        val actionObj = input.optJSONObject("action") ?: throw bad("rule.action 缺失")
        val action = actionObj.optString("type")
        if (action !in setOf("block", "redirect", "allow", "allowAllRequests", "upgradeScheme")) throw ApiException(ErrorCodes.UNSUPPORTED, "暂不支持 DNR action：$action")
        if (action == "redirect") {
            val redirect = actionObj.optJSONObject("redirect") ?: throw bad("redirect action 缺少 redirect")
            val target = redirect.optString("url")
            val uri = runCatching { Uri.parse(target) }.getOrNull()
            if (uri?.scheme !in setOf("http", "https") || uri?.host.isNullOrBlank()) throw bad("redirect.url 必须是绝对 HTTP(S) URL")
        }
        val condition = input.optJSONObject("condition") ?: throw bad("rule.condition 缺失")
        val supportedConditions = setOf(
            "urlFilter", "resourceTypes", "excludedResourceTypes", "tabIds", "excludedTabIds", "requestMethods",
            "requestDomains", "excludedRequestDomains", "initiatorDomains", "excludedInitiatorDomains",
            "topDomains", "excludedTopDomains", "regexFilter", "isUrlFilterCaseSensitive",
        )
        val unsupported = condition.keys().asSequence().filter { it !in supportedConditions }.toList()
        if (unsupported.isNotEmpty()) throw ApiException(ErrorCodes.UNSUPPORTED, "暂不支持 DNR 条件：${unsupported.joinToString()}")
        val urlFilter = condition.optString("urlFilter")
        if (urlFilter.length > 2048) throw bad("urlFilter 过长")
        val domainKeys = listOf(
            "requestDomains", "excludedRequestDomains", "initiatorDomains",
            "excludedInitiatorDomains", "topDomains", "excludedTopDomains",
        )
        for (k in domainKeys) {
            if (!condition.has(k)) continue
            val a = condition.optJSONArray(k) ?: throw bad("$k 必须是字符串数组")
            if (a.length() == 0) throw bad("$k 不能为空")
            for (i in 0 until a.length()) if (a.optString(i).isBlank()) throw bad("$k 不能包含空域名")
        }
        val regexFilter = condition.optString("regexFilter")
        if (urlFilter.isNotBlank() && regexFilter.isNotBlank()) throw bad("urlFilter 与 regexFilter 只能二选一")
        if (action == "allowAllRequests") {
            val rt = condition.optJSONArray("resourceTypes")
            val ok = rt != null && rt.length() == 1 && rt.optString(0) == "main_frame"
            if (!ok) throw bad("allowAllRequests 的 condition.resourceTypes 必须恰好是 [\"main_frame\"]")
        }
        val hasDomains = domainKeys.any { (condition.optJSONArray(it)?.length() ?: 0) > 0 }
        if (urlFilter.isBlank() && regexFilter.isBlank() && !hasDomains) throw bad("condition 至少需要 urlFilter / regexFilter / 域名条件")
        val caseSensitive = condition.optBoolean("isUrlFilterCaseSensitive", false)
        var compiled: java.util.regex.Pattern? = null
        if (regexFilter.isNotBlank()) {
            if (!SafeRegex.isSafe(regexFilter)) {
                throw ApiException(ErrorCodes.UNSUPPORTED, "regexFilter 不在安全子集内（拒绝反向引用 / 环视 / 嵌套量词）")
            }
            compiled = SafeRegex.compile(regexFilter, caseSensitive) ?: throw bad("regexFilter 编译失败")
        }
        return Rule(JSONObject(input.toString()), id, priority, action, compiled, caseSensitive)
    }

    private fun matches(
        rule: Rule,
        url: String,
        tabId: Int,
        type: String,
        method: String,
        ext: InstalledExtension,
        initiatorUrl: String?,
    ): Boolean {
        val c = rule.json.optJSONObject("condition") ?: JSONObject()
        // 纯 JVM 单测里没有 android.net.Uri 实现，这里用 java.net.URI（Android 同样可用）
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull()
        val initiatorHost = initiatorUrl?.let { runCatching { java.net.URI(it).host?.lowercase() }.getOrNull() }
        val requestDomains = strings(c.optJSONArray("requestDomains"))
        if (requestDomains.isNotEmpty() && (host == null || requestDomains.none { domainIn(host, it) })) return false
        val excludedRequestDomains = strings(c.optJSONArray("excludedRequestDomains"))
        if (excludedRequestDomains.isNotEmpty() && host != null && excludedRequestDomains.any { domainIn(host, it) }) return false
        val initiatorDomains = strings(c.optJSONArray("initiatorDomains"))
        if (initiatorDomains.isNotEmpty() && (initiatorHost == null || initiatorDomains.none { domainIn(initiatorHost, it) })) return false
        val excludedInitiatorDomains = strings(c.optJSONArray("excludedInitiatorDomains"))
        if (excludedInitiatorDomains.isNotEmpty() && initiatorHost != null && excludedInitiatorDomains.any { domainIn(initiatorHost, it) }) return false
        val topDomains = strings(c.optJSONArray("topDomains"))
        if (topDomains.isNotEmpty() && (initiatorHost == null || topDomains.none { domainIn(initiatorHost, it) })) return false
        val excludedTopDomains = strings(c.optJSONArray("excludedTopDomains"))
        if (excludedTopDomains.isNotEmpty() && initiatorHost != null && excludedTopDomains.any { domainIn(initiatorHost, it) }) return false

        val tabs = c.optJSONArray("tabIds")
        if (tabs != null && (0 until tabs.length()).none { tabs.optInt(it) == tabId }) return false
        val excludedTabs = c.optJSONArray("excludedTabIds")
        if (excludedTabs != null && (0 until excludedTabs.length()).any { excludedTabs.optInt(it) == tabId }) return false
        val types = c.optJSONArray("resourceTypes")
        if (types != null && (0 until types.length()).none { types.optString(it) == type }) return false
        val excludedTypes = c.optJSONArray("excludedResourceTypes")
        if (excludedTypes != null && (0 until excludedTypes.length()).any { excludedTypes.optString(it) == type }) return false
        val methods = c.optJSONArray("requestMethods")
        if (methods != null && (0 until methods.length()).none { methods.optString(it).equals(method, true) }) return false
        if (rule.regex != null) {
            // 正则匹配加 URL 长度上限，进一步限制回溯开销
            if (url.length > MAX_REGEX_URL) return false
            if (!rule.regex.matcher(url).find()) return false
        } else {
            val filter = c.optString("urlFilter")
            if (filter.isNotBlank() && !matchesUrlFilter(filter, url, rule.caseSensitive)) return false
        }
        // With host access, DNR may apply only to the granted host; without it, broad block rules are permitted by manifest permission.
        if ("declarativeNetRequestWithHostAccess" in PermissionChecker.effectivePermissions(ext) && !PermissionChecker.hasHostAccess(ext, url)) return false
        // allow / allowAllRequests 会放宽拦截，Chrome 要求必须有目标站点的 host 权限，不能让低权限拓展替别的站点放行
        // Chrome 只对文档类请求做协议升级，避免把 POST 子资源 302 成 GET
        if (rule.action == "upgradeScheme" && type != "main_frame" && type != "sub_frame") return false
        val hostCheckUrl = if (rule.action == "upgradeScheme") upgradeTarget(url) ?: url else url
        if ((rule.action == "allow" || rule.action == "allowAllRequests" || rule.action == "upgradeScheme") &&
            !PermissionChecker.hasHostAccess(ext, hostCheckUrl)
        ) return false
        return true
    }

    /** Chrome 语义：host 等于 domain 或是它的子域名。 */
    private fun domainIn(host: String, domain: String): Boolean {
        val d = domain.lowercase().trim().trimStart('.')
        return d.isNotEmpty() && (host == d || host.endsWith(".$d"))
    }

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optString(it).lowercase().takeIf(String::isNotBlank) }

    private fun requestType(r: WebResourceRequest): String {
        if (r.isForMainFrame) return "main_frame"
        val accept = r.requestHeaders.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty().lowercase()
        val path = r.url.path.orEmpty().lowercase()
        return when {
            "image/" in accept -> "image"
            "text/css" in accept || path.endsWith(".css") -> "stylesheet"
            "javascript" in accept || path.endsWith(".js") -> "script"
            "application/json" in accept || "xmlhttprequest" in accept -> "xmlhttprequest"
            "text/html" in accept -> "sub_frame"
            else -> "other"
        }
    }

    private fun actionRank(action: String) = when (action) { "allow" -> 0; "block" -> 1; else -> 2 }
    private fun emptyResponse(code: Int) = WebResourceResponse("text/plain", "UTF-8", code, if (code == 204) "No Content" else "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    private fun bad(message: String) = ApiException(ErrorCodes.BAD_REQUEST, message)
    companion object {
        private const val MAX_RULES = 5000
        private const val MAX_REGEX_URL = 4096
        private const val MAX_MATCHED_PER_TAB = 500
        private const val MAX_STATIC_RULES = 30_000
        private const val MAX_RULESET_BYTES = 16L * 1024 * 1024

        /** upgradeScheme：纯字符串改写，方便单测（android.net.Uri 在 JVM 测试里不可用）。 */
        internal fun upgradeTarget(url: String): String? =
            if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else null

        /** DNR's common ||domain^, |prefix, suffix| and substring syntax. */
        internal fun matchesUrlFilter(filter: String, url: String, caseSensitive: Boolean = false): Boolean {
            val f = if (caseSensitive) filter else filter.lowercase()
            val u = if (caseSensitive) url else url.lowercase()
            if (f == "*") return true
            var pattern = f
            val domainAnchor = pattern.startsWith("||")
            if (domainAnchor) pattern = pattern.substring(2)
            val leftAnchor = !domainAnchor && pattern.startsWith("|")
            if (leftAnchor) pattern = pattern.substring(1)
            val rightAnchor = pattern.endsWith("|")
            if (rightAnchor) pattern = pattern.dropLast(1)
            val regex = buildString {
                append(if (domainAnchor) "^[a-z][a-z0-9+.-]*://([^/]*\\.)?" else if (leftAnchor) "^" else ".*")
                pattern.forEach { ch -> when (ch) {
                    '*' -> append(".*")
                    '^' -> append("(?:[^a-zA-Z0-9_.%-]|$)")
                    else -> append(Regex.escape(ch.toString()))
                } }
                if (rightAnchor) append("$") else append(".*")
            }
            val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            return runCatching { Regex(regex, options).matches(u) }.getOrDefault(false)
        }
    }
}
