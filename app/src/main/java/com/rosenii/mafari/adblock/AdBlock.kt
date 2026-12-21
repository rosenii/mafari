/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.adblock

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.engine.webview.WebOrigin
import com.rosenii.mafari.net.HttpFetcher
import com.rosenii.mafari.util.Diag
import com.rosenii.mafari.util.hostOf
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewFeature
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** 一个订阅源（URL 订阅，或从本地文件导入的规则，后者 [url] 为空）。 */
data class AdSub(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    /** 最近一次成功下载的时间，0 = 还没下载过 */
    val updatedAt: Long = 0L,
    val ruleCount: Int = 0,
    /** 最近一次更新失败的原因，空 = 正常 */
    val error: String = "",
)

/** 备份里的一条去广告订阅：只有链接、名称和开关（规则文本恢复后重新下载，不进备份）。 */
data class AdSubLink(val name: String, val url: String, val enabled: Boolean)

/** 旧版本存放在脚本列表里的去广告订阅，由 [ExtensionStore] 读出后交给 [AdBlock.migrateLegacy]。 */
data class LegacyAdSub(val name: String, val url: String, val enabled: Boolean)

/**
 * 去广告：订阅管理 + 网络拦截 + 元素隐藏。
 *
 * - 规则文件存放在 filesDir/adblock/，每个订阅一个文本文件；custom.txt 是用户自定义规则
 *   （手写的规则、长按「标记为广告」产生的规则都在里面）。
 * - 订阅变化后在后台线程重新合并成 [AdEngine]，构建期间旧引擎继续工作，完成后原子替换。
 * - 网络拦截走 WebView 的 shouldInterceptRequest（[intercept]）；元素隐藏由
 *   document-start 脚本通过 [AdBlockBridge] 取回本站点的 CSS 注入（所有框架）。
 */
object AdBlock {

    const val FP_CANVAS = 1
    const val FP_ALL = 15
    const val FP_UNPROTECTED_OBSERVE = 0
    const val FP_UNPROTECTED_RELOAD = 1
    const val FP_UNPROTECTED_STOP = 2
    const val FP_WEBGL = 2
    const val FP_AUDIO = 4
    const val FP_FONTS = 8

    private const val PREFS = "mafari_adblock"
    private const val MAX_BYTES = 24 * 1024 * 1024
    private const val CUSTOM_FILE = "custom.txt"

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    private var inited = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private val compileLock = Mutex()
    private val generation = AtomicInteger(0)
    private val subsLock = Any()

    private class CachedList(val stamp: Long, val list: ParsedList)

    private val parsedCache = ConcurrentHashMap<String, CachedList>()

    /* ---------- 界面状态 ---------- */

    val subs = mutableStateListOf<AdSub>()
    val allowHosts = mutableStateListOf<String>()

    /**
     * 指纹保护豁免列表：命中的站点（含子域名）不注入指纹保护。
     * 与 [allowHosts]（去广告豁免）是两个独立的概念，互不影响；只按「frame 自己的 host」判断，从不看顶层站点。
     */
    val fpExemptHosts = mutableStateListOf<String>()

    /**
     * 「落地在未预注册 origin」时的处理（见 FingerprintInjector.UnprotectedPolicy）：
     * 0 仅记录并补注册（对之后的加载生效）　1 停止并在保护下重新加载　2 停止加载。
     */
    var fpUnprotectedPolicy by mutableIntStateOf(FP_UNPROTECTED_RELOAD)
        private set

    var enabled by mutableStateOf(true)
        private set
    var cosmetic by mutableStateOf(true)
        private set

    /** 清理链接里的 utm_* / fbclid / gclid 等点击跟踪参数（WebView 标签；默认关闭以保持原有行为）。 */
    var stripTracking by mutableStateOf(false)
        private set

    /** 自动更新：0 手动 1 每天 2 每 3 天 3 每周 */
    /** 「请求」面板的统计开关：默认关闭（每个子资源请求都要多一次记账，页面多时有开销）；手动屏蔽不受它影响 */
    var requestLogEnabled by mutableStateOf(false)
        private set

    @Volatile var requestLogOn = false
        private set

    var autoUpdate by mutableIntStateOf(2)
        private set

    /* 指纹保护：默认全部关闭；每类一个开关（设置 → 隐私与安全），受站点白名单控制，独立于去广告总开关 */
    var fpCanvas by mutableStateOf(false)
        private set
    var fpWebgl by mutableStateOf(false)
        private set
    var fpAudio by mutableStateOf(false)
        private set
    var fpFonts by mutableStateOf(false)
        private set

    /** 当前引擎里生效的规则条数（含内置基础规则与自定义规则） */
    var loadedRules by mutableIntStateOf(0)
        private set
    var compiling by mutableStateOf(false)
        private set
    var customLines by mutableIntStateOf(0)
        private set

    /* ---------- 后台线程读取的快照 ---------- */

    @Volatile private var engine: AdEngine? = null

    /**
     * [engine] 是否已是「完整引擎」（订阅 + 自定义规则都合并过，或编译失败已定局）。
     * 冷启动时先装一个只含内置基础规则的引擎（见 [init]）：第一个页面的网络请求也能挡掉最常见的广告联盟，
     * 不必等完整规则编译完；元素隐藏仍等完整引擎（见 [cosmeticPending]），否则页面只拿到基础规则就不再来取了。
     */
    @Volatile private var engineSettled = false
    /** 引擎重建时递增；cosmetic payload 缓存按它作废 */
    private val payloadGen = AtomicInteger(0)
    /** 每个 frame 都会来取一次 payload：按 (generation, host) 缓存序列化结果，避免重复拼 JSON */
    private val payloadCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 128
    }
    /** assets/mafari_adblock.js 读入后的缓存 */
    @Volatile private var documentStartJs: String? = null
    /** 真正装上了带扩展隐藏 / 脚本注入的运行时（asset 读取失败时退回只有 CSS 的旧脚本） */
    @Volatile private var documentStartHasRuntime = false
    @Volatile private var subsShadow: List<AdSub> = emptyList()
    @Volatile private var fastEnabled = false
    @Volatile private var fastCosmetic = true
    @Volatile private var fastAllow: Set<String> = emptySet()
    @Volatile private var fastUserBlock: Set<String> = emptySet()
    @Volatile private var fastUserAllow: Set<String> = emptySet()
    @Volatile private var fpMask = 0
    @Volatile private var fastFpExempt: Set<String> = emptySet()

    /** 指纹保护设置 / 豁免列表的版本号：变化后各 [FingerprintInjector] 会撤销旧注册（旧脚本里内联着旧配置）。 */
    private val fpGen = AtomicInteger(0)
    val fingerprintGeneration: Int get() = fpGen.get()

    /** 本次启动的会话密钥：站点 seed 由它派生，同一站点本次启动内稳定，重启后变化；密钥本身不离开原生层。 */
    private val sessionSecret: ByteArray = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }

    private val blockedSession = AtomicLong(0)
    private var baseTotal = 0L

    /** 累计拦截的请求数（跨启动） */
    val blockedTotal: Long get() = baseTotal + blockedSession.get()

    private val _blockedFlow = MutableStateFlow(0L)

    /** 累计拦截数的变化流：拦截发生时才更新，UI 订阅它即可，不必定时轮询（StateFlow 自带合并 / 去重）。 */
    val blockedFlow: StateFlow<Long> get() = _blockedFlow

    /** 多个请求线程并发拦截时，后算出的小值可能后写入：只允许单调增大，UI 不会看到计数回退。 */
    private fun publishBlocked(value: Long) {
        while (true) {
            val cur = _blockedFlow.value
            if (value <= cur || _blockedFlow.compareAndSet(cur, value)) return
        }
    }

    @Synchronized
    fun init(context: Context) {
        if (inited) return
        inited = true
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        dir = File(appContext.filesDir, "adblock").also { it.mkdirs() }

        enabled = prefs.getBoolean("enabled", true)
        cosmetic = prefs.getBoolean("cosmetic", true)
        stripTracking = prefs.getBoolean("strip_tracking", false)
        autoUpdate = prefs.getInt("auto_update", 2).coerceIn(0, 3)
        baseTotal = prefs.getLong("blocked_total", 0L)
        requestLogEnabled = prefs.getBoolean("request_log", false)
        requestLogOn = requestLogEnabled
        _blockedFlow.value = baseTotal + blockedSession.get()
        fastEnabled = enabled
        fastCosmetic = cosmetic
        fpCanvas = prefs.getBoolean("fp_canvas", false)
        fpUnprotectedPolicy = prefs.getInt("fp_unprotected_policy", FP_UNPROTECTED_RELOAD).coerceIn(0, 2)
        fpWebgl = prefs.getBoolean("fp_webgl", false)
        fpAudio = prefs.getBoolean("fp_audio", false)
        fpFonts = prefs.getBoolean("fp_fonts", false)
        fpReads = prefs.getLong("fp_reads", 0L)
        fpSince = prefs.getLong("fp_since", 0L)
        refreshFpMask()

        subs.addAll(loadSubs())
        subsShadow = subs.toList()
        allowHosts.addAll(loadAllow())
        fastAllow = allowHosts.toSet()
        userBlocked.addAll(loadHostSet("user_block"))
        userAllowed.addAll(loadHostSet("user_allow"))
        fastUserBlock = userBlocked.toSet()
        fastUserAllow = userAllowed.toSet()
        loadFpExempt()

        migrateUserAdRules()
        customLines = countCustomLines()
        // 内置基础规则只有二十来行，现在就编译（毫秒级）：完整规则要等界面出来后才开始编译，这段空窗里的请求不至于零拦截
        if (engine == null) runCatching { engine = AdEngine(listOf(baseList)) }
        // 完整规则的编译不在 init 里触发：冷启动期间让出 CPU，由 [startCompile] 在界面出来后再开始
    }

    /** 是否已允许编译规则（界面出来后由 [startCompile] 打开；在此之前的 [requestRebuild] 都只记账不执行） */
    @Volatile private var compileAllowed = false
    @Volatile private var rebuildPending = false

    /** 网页增强关闭：丢掉已编译的规则与解析缓存（释放内存）；重新打开时由 [ensureEngine] 重建。 */
    fun releaseEngine() {
        generation.incrementAndGet() // 作废排队中的重建
        engine = null
        engineSettled = false
        parsedCache.clear()
        main.post { loadedRules = 0 }
    }

    /** 网页增强打开：还没允许编译就开始首次编译；已允许但引擎被释放了就重建。 */
    fun ensureEngine() {
        if (!compileAllowed) { startCompile(); return }
        if (engine == null) requestRebuild()
    }

    /** 启动完成后调用：开始首次规则编译，并补上此前被推迟的重建请求。幂等。 */
    fun startCompile() {
        if (compileAllowed) return
        compileAllowed = true
        rebuildPending = false
        requestRebuild()
    }

    /* ------------------------------------------------------------------ */
    /* 开关                                                                */
    /* ------------------------------------------------------------------ */

    fun updateEnabled(value: Boolean) {
        enabled = value
        fastEnabled = value
        prefs.edit().putBoolean("enabled", value).apply()
    }

    fun updateStripTracking(value: Boolean) {
        stripTracking = value
        prefs.edit().putBoolean("strip_tracking", value).apply()
    }

    fun updateCosmetic(value: Boolean) {
        cosmetic = value
        fastCosmetic = value
        prefs.edit().putBoolean("cosmetic", value).apply()
    }

    /** kind：[FP_CANVAS] / [FP_WEBGL] / [FP_AUDIO] / [FP_FONTS]；对新打开（或刷新）的页面生效。 */
    fun updateFpUnprotectedPolicy(policy: Int) {
        fpUnprotectedPolicy = policy.coerceIn(0, 2)
        prefs.edit().putInt("fp_unprotected_policy", fpUnprotectedPolicy).apply()
    }

    fun updateFingerprint(kind: Int, value: Boolean) {
        val wasOn = fpMask != 0
        when (kind) {
            FP_CANVAS -> { fpCanvas = value; prefs.edit().putBoolean("fp_canvas", value).apply() }
            FP_WEBGL -> { fpWebgl = value; prefs.edit().putBoolean("fp_webgl", value).apply() }
            FP_AUDIO -> { fpAudio = value; prefs.edit().putBoolean("fp_audio", value).apply() }
            FP_FONTS -> { fpFonts = value; prefs.edit().putBoolean("fp_fonts", value).apply() }
        }
        refreshFpMask()
        if (!wasOn && fpMask != 0) resetFpReport()
    }

    private fun refreshFpMask() {
        var m = 0
        if (fpCanvas) m = m or FP_CANVAS
        if (fpWebgl) m = m or FP_WEBGL
        if (fpAudio) m = m or FP_AUDIO
        if (fpFonts) m = m or FP_FONTS
        fpMask = m
        fpGen.incrementAndGet()
    }

    fun updateAutoUpdate(mode: Int) {
        autoUpdate = mode.coerceIn(0, 3)
        prefs.edit().putInt("auto_update", autoUpdate).apply()
    }

    /* ------------------------------------------------------------------ */
    /* 订阅管理                                                            */
    /* ------------------------------------------------------------------ */

    /** 从 URL 添加订阅：下载 → 校验是规则列表 → 保存。 */
    suspend fun subscribe(url: String, nameHint: String = ""): Result<AdSub> {
        val u = url.trim()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) {
            return Result.failure(IllegalArgumentException(tr("请输入 http(s) 开头的订阅地址")))
        }
        if (subsShadow.any { it.url.equals(u, ignoreCase = true) }) {
            return Result.failure(IllegalStateException(tr("已经订阅过这个地址")))
        }
        val fetched = withContext(Dispatchers.IO) { runCatching { fetchList(u) } }
        val f = fetched.getOrElse { return Result.failure(it) }
        val id = UUID.randomUUID().toString()
        val saved = withContext(Dispatchers.IO) { runCatching { writeList(id, f.text, f.parsed) } }
        saved.getOrElse { return Result.failure(it) }
        val sub = AdSub(
            id = id,
            name = f.parsed.title.ifBlank { nameHint.ifBlank { hostOf(u) } },
            url = u,
            enabled = true,
            updatedAt = System.currentTimeMillis(),
            ruleCount = f.parsed.ruleCount,
        )
        synchronized(subsLock) {
            subs.add(sub)
            persistSubs()
        }
        requestRebuild()
        return Result.success(sub)
    }

    /** 导入本地规则文件。没有来源地址，之后无法自动更新。 */
    suspend fun importLocal(name: String, text: String): Result<AdSub> {
        if (!AdParser.looksLikeFilterList(text)) {
            return Result.failure(IllegalArgumentException(tr("这不是有效的去广告规则列表")))
        }
        val parsed = withContext(Dispatchers.Default) { AdParser.parse(text) }
        if (parsed.ruleCount == 0) return Result.failure(IllegalArgumentException(tr("列表里没有可用规则")))
        val id = UUID.randomUUID().toString()
        val saved = withContext(Dispatchers.IO) { runCatching { writeList(id, text, parsed) } }
        saved.getOrElse { return Result.failure(it) }
        val sub = AdSub(
            id = id,
            name = parsed.title.ifBlank { name.ifBlank { tr("本地规则") } },
            url = "",
            enabled = true,
            updatedAt = System.currentTimeMillis(),
            ruleCount = parsed.ruleCount,
        )
        synchronized(subsLock) {
            subs.add(sub)
            persistSubs()
        }
        requestRebuild()
        return Result.success(sub)
    }

    /** 重新下载某个订阅，成功返回规则条数。 */
    suspend fun refresh(id: String): Result<Int> = refresh(id, rebuild = true)

    private suspend fun refresh(id: String, rebuild: Boolean): Result<Int> {
        val sub = subsShadow.firstOrNull { it.id == id }
            ?: return Result.failure(IllegalStateException(tr("订阅不存在")))
        if (sub.url.isBlank()) return Result.failure(IllegalStateException(tr("本地导入的规则没有更新地址")))
        val fetched = withContext(Dispatchers.IO) { runCatching { fetchList(sub.url) } }
        val f = fetched.getOrElse {
            updateSub(id) { s -> s.copy(error = it.message ?: tr("更新失败")) }
            return Result.failure(it)
        }
        val saved = withContext(Dispatchers.IO) { runCatching { writeList(id, f.text, f.parsed) } }
        saved.getOrElse {
            updateSub(id) { s -> s.copy(error = it.message ?: tr("保存失败")) }
            return Result.failure(it)
        }
        updateSub(id) { s ->
            s.copy(
                name = s.name.ifBlank { f.parsed.title },
                updatedAt = System.currentTimeMillis(),
                ruleCount = f.parsed.ruleCount,
                error = "",
            )
        }
        if (rebuild) requestRebuild()
        return Result.success(f.parsed.ruleCount)
    }

    /** 更新所有启用且有地址的订阅，返回 (成功数, 总数)。 */
    suspend fun refreshAll(): Pair<Int, Int> {
        val targets = subsShadow.filter { it.enabled && it.url.isNotBlank() }
        var ok = 0
        // 每个订阅各自成功后都重建一次引擎会白白重复十几次（每次都要重新合并索引）；全部下载完只重建一次
        for (t in targets) if (refresh(t.id, rebuild = false).isSuccess) ok++
        if (ok > 0) requestRebuild()
        return ok to targets.size
    }

    fun setSubEnabled(id: String, value: Boolean) {
        updateSub(id) { it.copy(enabled = value) }
        requestRebuild()
    }

    fun removeSub(id: String) {
        synchronized(subsLock) {
            subs.removeAll { it.id == id }
            persistSubs()
        }
        parsedCache.remove(id)
        runCatching { fileOf(id).delete() }
        requestRebuild()
    }

    /* ------------------------------------------------------------------ */
    /* 备份：订阅链接                                                       */
    /* ------------------------------------------------------------------ */

    /**
     * 备份用：当前所有「URL 订阅」的链接 / 名称 / 开关（JSON 数组）。本地文件导入的没有来源，不进；没有可备份的返回 null。
     * 直接读偏好文件，不依赖 [init] 是否已跑（后台自动备份时可能还没初始化）。
     */
    fun subsBackupJson(context: Context): String? {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("subs", null) ?: return null
        val out = JSONArray()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url").trim()
                if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
                out.put(JSONObject().put("name", o.optString("name")).put("url", url).put("enabled", o.optBoolean("enabled", true)))
            }
        }
        return if (out.length() == 0) null else out.toString()
    }

    /** 解析备份里的订阅链接；格式不对的条目直接跳过，同一链接只留一条。 */
    fun parseSubsBackup(text: String): List<AdSubLink> {
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val seen = HashSet<String>()
        val list = ArrayList<AdSubLink>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url").trim()
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
            if (!seen.add(url.lowercase())) continue
            list.add(AdSubLink(o.optString("name"), url, o.optBoolean("enabled", true)))
        }
        return list
    }

    /**
     * 恢复备份时只暂存订阅链接（恢复当下要重启进程，也不一定有网）；重启后由 [importPendingSubs] 在后台逐个下载。
     * 用 commit 同步落盘，防止紧接着的重启把它丢掉。
     */
    fun stagePendingSubs(context: Context, items: List<AdSubLink>) {
        if (items.isEmpty()) return
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val merged = LinkedHashMap<String, JSONObject>()
        runCatching {
            val old = JSONArray(sp.getString("pending_subs", null) ?: "[]")
            for (i in 0 until old.length()) old.getJSONObject(i).let { merged[it.optString("url").lowercase()] = it }
        }
        for (it in items) {
            merged[it.url.lowercase()] = JSONObject().put("name", it.name).put("url", it.url).put("enabled", it.enabled).put("tries", 0)
        }
        sp.edit().putString("pending_subs", JSONArray(merged.values.toList()).toString()).commit()
    }

    /**
     * 下载备份恢复出来的订阅：已订阅过的直接跳过，失败的下次启动再试（最多 3 次，避免失效链接永远重试）。
     * 返回这次成功订阅的个数。
     */
    suspend fun importPendingSubs(): Int {
        val raw = prefs.getString("pending_subs", null) ?: return 0
        val pending = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }.getOrNull()
        if (pending == null) {
            prefs.edit().remove("pending_subs").apply()
            return 0
        }
        val remain = JSONArray()
        var ok = 0
        for (o in pending) {
            val url = o.optString("url")
            if (subsShadow.any { it.url.equals(url, ignoreCase = true) }) continue
            val r = subscribe(url, o.optString("name"))
            val sub = r.getOrNull()
            if (sub != null) {
                ok++
                if (!o.optBoolean("enabled", true)) setSubEnabled(sub.id, false)
            } else {
                val tries = o.optInt("tries") + 1
                if (tries < 3) remain.put(o.put("tries", tries))
            }
        }
        if (remain.length() == 0) prefs.edit().remove("pending_subs").apply()
        else prefs.edit().putString("pending_subs", remain.toString()).apply()
        return ok
    }

    /** 按设置的间隔在后台自动更新订阅，启动时调用一次。 */
    suspend fun autoUpdateIfDue() {
        val days = when (autoUpdate) {
            1 -> 1
            2 -> 3
            3 -> 7
            else -> return
        }
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("last_auto", 0L) < days * 86_400_000L) return
        if (subsShadow.none { it.enabled && it.url.isNotBlank() }) return
        // 至少有一个订阅更新成功才记时间；没网时全部失败，下次启动再试，而不是白白等几天
        val (ok, _) = refreshAll()
        if (ok > 0) prefs.edit().putLong("last_auto", now).apply()
    }

    /** 旧版本脚本列表里的去广告订阅 → 迁移到这里，并在后台把规则下载回来。 */
    fun migrateLegacy(items: List<LegacyAdSub>) {
        if (items.isEmpty()) return
        val added = ArrayList<String>()
        synchronized(subsLock) {
            for (item in items) {
                if (item.url.isBlank() || subs.any { s -> s.url.equals(item.url, ignoreCase = true) }) continue
                val id = UUID.randomUUID().toString()
                subs.add(AdSub(id = id, name = item.name.ifBlank { hostOf(item.url) }, url = item.url, enabled = item.enabled))
                added.add(id)
            }
            if (added.isNotEmpty()) persistSubs()
        }
        if (added.isNotEmpty()) {
            scope.launch { added.forEach { runCatching { refresh(it) } } }
        }
    }

    /* ------------------------------------------------------------------ */
    /* 自定义规则 / 站点白名单                                              */
    /* ------------------------------------------------------------------ */

    fun readCustom(): String =
        runCatching { File(dir, CUSTOM_FILE).takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")

    fun saveCustom(text: String) {
        synchronized(this) {
            val f = File(dir, CUSTOM_FILE)
            if (text.isBlank()) f.delete() else f.writeText(text.trim() + "\n")
            customLines = countCustomLines()
        }
        requestRebuild()
    }

    /** 长按「标记为广告」：记成一条 `站点##选择器`。选择器不安全（可能逃出 CSS）时拒绝。 */
    fun addUserCosmetic(host: String, selector: String): Boolean {
        val h = host.trim().lowercase()
        val s = selector.trim()
        if (!AdParser.isSafeSelector(s)) return false
        if (h.isEmpty() || h.any { !(it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-') }) return false
        val line = "$h##$s"
        synchronized(this) {
            val f = File(dir, CUSTOM_FILE)
            val current = if (f.exists()) f.readText() else ""
            if (current.lineSequence().any { it.trim() == line }) return true
            f.writeText((current.trimEnd() + "\n" + line).trimStart() + "\n")
            customLines = countCustomLines()
        }
        requestRebuild()
        return true
    }

    fun allowSite(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("www.")
        if (h.isEmpty() || h.any { !(it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-') }) return false
        if (h in allowHosts) return true
        allowHosts.add(h)
        persistAllow()
        return true
    }

    fun disallowSite(host: String) {
        allowHosts.remove(host)
        persistAllow()
    }


    private fun hostAllowed(host: String): Boolean = hostIn(fastAllow, host)

    /** host 或其任一父域名在 [set] 中。 */
    private fun hostIn(set: Set<String>, host: String): Boolean {
        if (set.isEmpty() || host.isEmpty()) return false
        // 请求热路径每个子资源都会走到这里：已经是小写（绝大多数情况）就不再复制字符串
        var h = if (host.any { it in 'A'..'Z' }) host.lowercase() else host
        while (true) {
            if (h in set) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    /* ------------------------------------------------------------------ */
    /* WebView 接入                                                        */
    /* ------------------------------------------------------------------ */

    /** 拦截原因（[RequestLog] 里展示用）：订阅 / 自定义规则、跟踪域名列表、用户手动屏蔽 */
    const val R_RULE = 1
    const val R_TRACKER = 2
    const val R_USER = 3

    /** 浏览器自带防护拦截（仅 Gecko，只用于展示：不是本应用的规则，放行不了） */
    const val R_BROWSER = 4

    /** 手动屏蔽 / 放行名单变化时回调（Gecko 把名单推给内置扩展）；在调用线程执行 */
    @Volatile var userHostsListener: (() -> Unit)? = null

    /**
     * shouldInterceptRequest 里调用：命中返回空响应，否则返回 null 放行。
     * [log] 非空时按域名记一笔（本页请求面板用，无痕标签传 null）。
     *
     * 优先级：用户手动屏蔽 > 用户手动放行 > 站点白名单 > 订阅规则 / 跟踪域名。
     * 手动屏蔽连站点白名单也压得过（是用户明确下的指令）；去广告总开关关闭时一律不拦。
     */
    fun intercept(request: WebResourceRequest, pageHost: String, trackers: Boolean, log: RequestLog? = null): WebResourceResponse? {
        if (request.isForMainFrame) return null
        val uri = request.url
        val scheme = uri.scheme
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        if (!fastEnabled) { log?.record(host, 0); return null }
        // pageHost 来自 Uri.host，不保证小写；绝大多数情况已是小写，只在含大写时才复制字符串
        val page = if (pageHost.any { it in 'A'..'Z' }) pageHost.lowercase() else pageHost
        val accept = request.requestHeaders?.get("Accept")
        // 只做一次 URL 小写化；tracker / 规则匹配 / 类型推断共用
        val urlLower = uri.toString().lowercase()

        var reason = 0
        var redirectName: String? = null
        var matchedType = 0
        if (hostIn(fastUserBlock, host)) {
            reason = R_USER
        } else if (hostIn(fastUserAllow, host) || hostAllowed(page)) {
            log?.record(host, 0); return null
        } else {
            if (trackers && TrackerList.matches(host) && AdMatch.isThirdParty(host, page)) {
                reason = R_TRACKER
            } else {
                val decision = engine?.decide(urlLower, page, accept)
                if (decision != null) {
                    reason = R_RULE
                    redirectName = decision.redirect
                    matchedType = decision.type
                }
            }
        }
        if (reason == 0) { log?.record(host, 0); return null }
        log?.record(host, reason)

        noteBlocked()
        val type = if (matchedType != 0) matchedType else AdMatch.inferType(urlLower, accept)
        if (redirectName != null && redirectName!!.isNotBlank()) return redirectResponse(redirectName!!)
        return blockedResponse(type)
    }

    /** 累计拦截数 +1（持久化每 40 次落一次盘）。 */
    private fun noteBlocked() {
        val n = blockedSession.incrementAndGet()
        publishBlocked(baseTotal + n)
        if (n % 40L == 0L) prefs.edit().putLong("blocked_total", baseTotal + n).apply()
    }

    /**
     * window.open / target=_blank 打开的新窗口地址是否应拦截（只按 `$popup` 规则与「手动屏蔽」的域名判断）。
     * 新窗口不会经过 shouldInterceptRequest，不在这里拦的话弹窗广告会整个绕过去广告。
     * [openerHost] 是发起弹窗的页面主机名；站点白名单 / 手动放行 / 总开关与网络拦截同口径。命中时计入拦截数。
     */
    fun shouldBlockPopup(url: String, openerHost: String): Boolean {
        if (!fastEnabled) return false
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        val page = openerHost.lowercase()
        val blocked = when {
            hostIn(fastUserBlock, host) -> true
            hostIn(fastUserAllow, host) || hostAllowed(page) -> false
            else -> engine?.shouldBlockPopup(url.lowercase(), page) == true
        }
        if (blocked) noteBlocked()
        return blocked
    }

    /** 去广告与元素隐藏都开着、但引擎还没编译好（冷启动 / 重建中）：页面侧收到「稍后再试」会重新来取规则。 */
    fun cosmeticPending(): Boolean = fastEnabled && fastCosmetic && (engine == null || !engineSettled)

    @Volatile private var swHooked = false

    /**
     * Service Worker 发出的请求不会经过各标签的 shouldInterceptRequest（走的是另一条客户端通道），
     * 不挂这里的话，由 SW 代取的广告资源会整个绕过去广告。只需装一次；页面来源取请求头里的 Origin / Referer，
     * 取不到就当「无页面」（第三方 / `$domain` 规则保守地不命中，通用规则照常生效）。
     */
    fun installServiceWorkerHook() {
        if (swHooked) return
        swHooked = true
        runCatching {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) return
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) return
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(object : ServiceWorkerClientCompat() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                    val h = request.requestHeaders
                    val ref = h?.get("Origin") ?: h?.get("Referer")
                    val pageHost = runCatching { android.net.Uri.parse(ref).host }.getOrNull().orEmpty()
                    return intercept(request, pageHost, false, null)
                }
            })
        }
    }

    /** 元素隐藏 CSS（兼容旧调用方，只返回原生 CSS）。 */
    fun cosmeticCss(hostRaw: String?, topHostRaw: String?): String {
        if (!fastEnabled || !fastCosmetic) return ""
        val host = hostRaw?.trim()?.lowercase().orEmpty()
        if (host.isEmpty()) return ""
        val top = topHostRaw?.trim()?.lowercase().orEmpty()
        if (hostAllowed(host) || (top.isNotEmpty() && hostAllowed(top))) return ""
        return engine?.cssFor(host).orEmpty()
    }

    /**
     * 页面桥返回的完整 cosmetic 数据：没有扩展规则时仍是纯 CSS 字符串（体积最小、兼容旧脚本），
     * 有扩展选择器 / 脚本时返回 `{"css":…,"ext":[…],"sc":[[name,[args]]]}`。
     */
    fun cosmeticPayload(hostRaw: String?, topHostRaw: String?): String {
        if (!fastEnabled || !fastCosmetic) return ""
        val host = hostRaw?.trim()?.lowercase().orEmpty()
        if (host.isEmpty()) return ""
        val top = topHostRaw?.trim()?.lowercase().orEmpty()
        if (hostAllowed(host) || (top.isNotEmpty() && hostAllowed(top))) return ""
        val rules = engine?.cosmeticRulesFor(host) ?: return ""
        // 旧脚本（asset 读不到）不认识 JSON 协议，只回 CSS，避免把 JSON 当成选择器注入
        if (!documentStartHasRuntime) return rules.css
        if (rules.ext.isEmpty() && rules.scriptlets.isEmpty()) return rules.css
        val cacheKey = payloadGen.get().toString() + '\u0000' + host
        synchronized(payloadCache) { payloadCache[cacheKey]?.let { return it } }
        val o = JSONObject()
        if (rules.css.isNotEmpty()) o.put("css", rules.css)
        if (rules.ext.isNotEmpty()) o.put("ext", JSONArray(rules.ext))
        if (rules.scriptlets.isNotEmpty()) {
            val arr = JSONArray()
            for (sc in rules.scriptlets) {
                arr.put(JSONArray().put(sc.name).put(JSONArray(sc.args)))
            }
            o.put("sc", arr)
        }
        val json = o.toString()
        synchronized(payloadCache) { payloadCache[cacheKey] = json }
        return json
    }

    /**
     * document-start 注入的完整脚本（启动逻辑 + 扩展隐藏 / 受限脚本运行时）。
     * 资源读不到时退回只含 CSS 的旧脚本，功能降级但不影响页面加载。
     */
    fun documentStartScript(): String {
        documentStartJs?.let { return it }
        val fromAsset = runCatching {
            if (!::appContext.isInitialized) error("AdBlock 尚未初始化")
            appContext.assets.open("mafari_adblock.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
        val js = fromAsset ?: COSMETIC_JS
        documentStartHasRuntime = fromAsset != null
        documentStartJs = js
        return js
    }

    /* ------------------------------------------------------------------ */
    /* 指纹保护：豁免列表 + 按 origin 生成配置                                 */
    /* ------------------------------------------------------------------ */

    /** 规范化域名输入；格式不合法返回 null。 */
    private fun normalizeSite(host: String): String? {
        val h = host.trim().lowercase().removePrefix("www.")
        if (h.isEmpty() || h.any { !(it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-') }) return null
        return h
    }

    fun exemptFingerprintSite(host: String): Boolean {
        val h = normalizeSite(host) ?: return false
        if (h in fpExemptHosts) return true
        fpExemptHosts.add(h)
        persistFpExempt()
        return true
    }

    fun unexemptFingerprintSite(host: String) {
        fpExemptHosts.remove(host)
        persistFpExempt()
    }

    /**
     * 豁免列表里是否有落在 [site]（可注册域名）之下的条目（site 自己或它的任一子域名）。
     * 有的话不能给该站点注册 `*.site` 通配规则，否则会把保护注入到被豁免的子域名上。
     */
    fun fpExemptUnder(site: String): Boolean {
        val s = site.lowercase()
        return fastFpExempt.any { it == s || it.endsWith(".$s") }
    }

    /** frame 自己的 host（或其父域名）在豁免列表里。 */
    fun isFingerprintExempt(host: String): Boolean = hostIn(fastFpExempt, host.lowercase())

    private fun persistFpExempt() {
        fastFpExempt = fpExemptHosts.toSet()
        prefs.edit().putString("fp_exempt", JSONArray(fpExemptHosts.toList()).toString()).apply()
        fpGen.incrementAndGet()
    }

    /**
     * 读取指纹豁免列表。旧版本里指纹保护复用去广告的站点白名单：首次升级时把现有白名单一次性复制过来，
     * 保持用户已有的豁免效果；之后两个列表各自独立。
     */
    private fun loadFpExempt() {
        val raw = prefs.getString("fp_exempt", null)
        val list = if (raw == null) {
            allowHosts.toList()
        } else {
            runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { arr.getString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }
        fpExemptHosts.addAll(list)
        fastFpExempt = fpExemptHosts.toSet()
        if (raw == null) prefs.edit().putString("fp_exempt", JSONArray(list).toString()).apply()
    }

    /** 四项开关里至少开了一项（豁免列表与 origin 另算）。 */
    val fingerprintActive: Boolean get() = fpMask != 0

    /**
     * 自上次「从全关到开启」以来被指纹保护处理过的读取次数（注入脚本经控制台单向低频上报，仅作展示）；
     * 持久化，重启不清零，全部关闭后再开启时重新计数。
     */
    var fpReads by mutableLongStateOf(0L)
        private set

    /** 上次开启保护的时间（毫秒），0 表示从未开启过。 */
    var fpSince by mutableLongStateOf(0L)
        private set

    fun recordFingerprintReads(n: Long) {
        if (n <= 0) return
        fpReads += n
        prefs.edit().putLong("fp_reads", fpReads).apply()
    }

    private fun resetFpReport() {
        fpReads = 0L
        fpSince = System.currentTimeMillis()
        prefs.edit().putLong("fp_reads", 0L).putLong("fp_since", fpSince).apply()
    }

    /** 总开关：任一项开启即为开。 */
    val fpMaster: Boolean get() = fpMask != 0

    /**
     * 总开关。开启：恢复上次的选择（没有记录则四项全开）；关闭：记住当前选择后全部关闭。
     * 只有「全关 → 有开」才重置隐私报告的计数。
     */
    fun setFingerprintMaster(on: Boolean) {
        val wasOn = fpMask != 0
        if (on) {
            val last = prefs.getInt("fp_last_mask", FP_ALL).and(FP_ALL).let { if (it == 0) FP_ALL else it }
            fpCanvas = last and FP_CANVAS != 0
            fpWebgl = last and FP_WEBGL != 0
            fpAudio = last and FP_AUDIO != 0
            fpFonts = last and FP_FONTS != 0
        } else {
            if (fpMask != 0) prefs.edit().putInt("fp_last_mask", fpMask).apply()
            fpCanvas = false; fpWebgl = false; fpAudio = false; fpFonts = false
        }
        prefs.edit()
            .putBoolean("fp_canvas", fpCanvas).putBoolean("fp_webgl", fpWebgl)
            .putBoolean("fp_audio", fpAudio).putBoolean("fp_fonts", fpFonts).apply()
        refreshFpMask()
        if (!wasOn && fpMask != 0) resetFpReport()
    }

    /** 某个 origin 的指纹保护配置，内联进该 origin 专属的注入脚本。 */
    class FpConfig(val mask: Int, val seed: Long)

    /**
     * 给定 frame origin，返回它应得的配置；四项全关 / 命中豁免列表返回 null（= 不注入）。
     * 指纹保护在「隐私与安全」里，独立于去广告总开关。只看 frame 自己的 origin，不涉及顶层站点。
     */
    fun fingerprintConfigFor(origin: WebOrigin): FpConfig? {
        if (isFingerprintExempt(origin.host)) return null
        return fingerprintSiteConfig(AdMatch.registrable(origin.host))
    }

    /** 按可注册域名取配置（同一站点下的所有来源规则共用一份脚本、一个 seed）；四项全关返回 null。豁免由调用方先过滤。 */
    fun fingerprintSiteConfig(site: String): FpConfig? {
        val mask = fpMask
        if (mask == 0) return null
        return FpConfig(mask, deriveSeed(site))
    }

    /** seed = HMAC-SHA256(会话密钥, 可注册域名) 的前 32 位。 */
    private fun deriveSeed(site: String): Long {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(sessionSecret, "HmacSHA256"))
        val d = mac.doFinal(site.toByteArray(Charsets.UTF_8))
        return ((d[0].toLong() and 0xFF) shl 24) or ((d[1].toLong() and 0xFF) shl 16) or
            ((d[2].toLong() and 0xFF) shl 8) or (d[3].toLong() and 0xFF)
    }

    private const val FP_CFG_TOKEN = "/*@MAFARI_FP_CFG@*/null"

    /** 统计口令占位符（脚本里的字符串字面量内）。 */
    private const val FP_REPORT_PLACEHOLDER = "/*@MAFARI_FP_TOKEN@*/"

    /**
     * 每个进程一个随机口令：注入脚本用它标记「被处理的读取次数」控制台消息，原生据此认出并吞掉。
     * 它只出现在 document-start 注入的脚本源码里，页面读不到。
     */
    private val fpReportToken: String by lazy {
        val b = ByteArray(12)
        java.security.SecureRandom().nextBytes(b)
        "mfp" + b.joinToString("") { "%02x".format(it) }
    }

    /**
     * WebChromeClient.onConsoleMessage 里先调一次：是指纹保护的统计消息就记账并返回 true（调用方应直接吞掉，
     * 不进调试日志），否则返回 false。口令不符的一律当普通页面消息。
     */
    fun consumeFingerprintReport(message: String?): Boolean {
        val m = message ?: return false
        if (!m.startsWith(fpReportToken)) return false
        val n = m.substring(fpReportToken.length).removePrefix(":").trim().toLongOrNull() ?: return true
        recordFingerprintReads(n.coerceIn(0L, 100_000L))
        return true
    }

    /**
     * 把配置内联进脚本模板，得到这组来源规则专属的 document-start 脚本。
     * rules：脚本运行时 self.origin 必须命中的规则（同时也是注册规则）；
     * embedders：允许嵌入它的跨源祖先规则（没有预注册的嵌入方清单时为空）。
     */
    fun fingerprintScriptFor(rules: Collection<String>, embedders: Collection<String>, config: FpConfig): String {
        val template = fingerprintJs()
        if (template.isEmpty() || !template.contains(FP_CFG_TOKEN) || rules.isEmpty()) return ""
        val json = JSONObject()
            .put("mask", config.mask)
            .put("seed", config.seed)
            .put("rules", JSONArray(rules.toList()))
            .put("embedders", JSONArray(embedders.toList()))
            .toString()
        return template.replace(FP_CFG_TOKEN, json).replace(FP_REPORT_PLACEHOLDER, fpReportToken)
    }

    @Volatile private var fpJs: String? = null

    /** 指纹保护脚本模板（assets/mafari_fingerprint.js，配置占位符为 null），读一次后缓存。 */
    fun fingerprintJs(): String {
        fpJs?.let { return it }
        val text = runCatching {
            appContext.assets.open("mafari_fingerprint.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.onFailure { Diag.log("adblock: fingerprint script load failed ${it.message}") }.getOrDefault("")
        fpJs = text
        return text
    }

    @Volatile private var fpPreregJson: String? = null

    /** 预注册清单（assets/mafari_fp_prereg.json，见 [FpPreregistry]），读一次后缓存；缺失 / 读取失败按空清单。 */
    fun fingerprintPreregJson(): String {
        fpPreregJson?.let { return it }
        val text = runCatching {
            appContext.assets.open("mafari_fp_prereg.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.onFailure { Diag.log("fingerprint: prereg list load failed ${it.message}") }.getOrNull()
            ?: return "" // 读取失败（如 AdBlock 尚未初始化）不缓存，下次重试
        fpPreregJson = text
        return text
    }

    private val EMPTY = ByteArray(0)

    // 1x1 透明 GIF
    private val PIXEL_GIF = byteArrayOf(
        0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
        0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21, 0xF9.toByte(), 0x04,
        0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
        0x02, 0x02, 0x44, 0x01, 0x00, 0x3B,
    )

    /** `$redirect=name` 的内置空资源：不取网络，按扩展名返回最小可用内容。 */
    /** 常见统计 / 广告脚本的最小占位：页面等着这些全局对象时不会因为脚本被拦而报错中断（只提供空实现，不发请求）。 */
    private const val STUB_GA = "(function(){var n=function(){};var a=window.ga=window.ga||function(){(a.q=a.q||[]).push(arguments)};" +
        "a.l=+new Date;var t={get:n,set:n,send:n};a.create=a.create||function(){return t};a.getByName=function(){return t};" +
        "a.getAll=function(){return[]};a.remove=n;window._gaq=window._gaq||{push:n};window.dataLayer=window.dataLayer||[];})();"
    private const val STUB_GTM = "window.dataLayer=window.dataLayer||[];window.google_tag_manager=window.google_tag_manager||{};"
    private const val STUB_GPT = "(function(){var w=window,g=w.googletag=w.googletag||{};var q=g.cmd||[];var n=function(){};var s={};" +
        "['addService','setTargeting','defineSizeMapping','set','setCollapseEmptyDiv','addEventListener','setPrivacySettings'].forEach(function(k){s[k]=function(){return s}});" +
        "s.get=function(){return null};s.getSlotElementId=function(){return ''};" +
        "g.apiReady=true;g.pubadsReady=true;g.defineSlot=g.defineOutOfPageSlot=function(){return s};g.pubads=g.companionAds=function(){return s};" +
        "g.sizeMapping=function(){return s};g.enableServices=g.display=g.destroySlots=n;" +
        "var run=function(f){try{if(typeof f==='function')f()}catch(e){}return 0};g.cmd={push:run};for(var i=0;i<q.length;i++)run(q[i]);})();"
    private const val STUB_ADSENSE = "(function(){var a=window.adsbygoogle;var o={loaded:true,push:function(){return 0}};" +
        "if(a&&a.length){for(var i=0;i<a.length;i++){}}window.adsbygoogle=o;})();"
    private const val STUB_COMSCORE = "window.COMSCORE=window.COMSCORE||{beacon:function(){}};"

    private fun redirectResponse(name: String): WebResourceResponse {
        val lower = name.lowercase().substringAfterLast('/')
        var mime = "text/plain"
        var body: ByteArray = EMPTY
        var textual = true
        when {
            lower.contains("google-analytics") -> { mime = "application/javascript"; body = STUB_GA.toByteArray() }
            lower.contains("googletagmanager") -> { mime = "application/javascript"; body = STUB_GTM.toByteArray() }
            lower.contains("googletagservices") || lower.contains("gpt") && lower.endsWith(".js") -> {
                mime = "application/javascript"; body = STUB_GPT.toByteArray()
            }
            lower.contains("adsbygoogle") -> { mime = "application/javascript"; body = STUB_ADSENSE.toByteArray() }
            lower.contains("scorecardresearch") -> { mime = "application/javascript"; body = STUB_COMSCORE.toByteArray() }
            lower.endsWith(".js") || lower.contains("noopjs") -> mime = "application/javascript"
            lower.endsWith(".css") -> mime = "text/css"
            lower.endsWith(".json") -> mime = "application/json"
            lower.endsWith(".html") || lower.contains("noopframe") -> mime = "text/html"
            lower.endsWith(".xml") -> mime = "text/xml"
            lower.endsWith(".gif") || lower.endsWith(".png") || lower.endsWith(".jpg") ||
                lower.endsWith(".jpeg") || lower.endsWith(".webp") -> {
                mime = "image/gif"
                body = PIXEL_GIF
                textual = false
            }
            lower.endsWith(".mp3") || lower.contains("noopmp3") -> { mime = "audio/mpeg"; textual = false }
            lower.endsWith(".mp4") || lower.contains("noopmp4") -> { mime = "video/mp4"; textual = false }
        }
        // 允许跨域读取：被替换的 XHR / fetch 拿到空结果而不是 CORS 报错
        val headers = mapOf("Cache-Control" to "no-store", "Access-Control-Allow-Origin" to "*")
        return WebResourceResponse(mime, if (textual) "utf-8" else null, 200, "OK", headers, ByteArrayInputStream(body))
    }

    private fun blockedResponse(type: Int): WebResourceResponse = when {
        type == AdType.IMAGE -> WebResourceResponse("image/gif", null, ByteArrayInputStream(PIXEL_GIF))
        type == AdType.STYLESHEET -> WebResourceResponse("text/css", "utf-8", ByteArrayInputStream(EMPTY))
        type == AdType.SUBDOC -> WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(EMPTY))
        (type and AdType.SCRIPT) != 0 -> WebResourceResponse("application/javascript", "utf-8", ByteArrayInputStream(EMPTY))
        else -> WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(EMPTY))
    }

    /**
     * document-start 注入到所有框架：向 [AdBlockBridge] 要本站点的隐藏 CSS，插入 <style>。
     * 带重入保护，系统不支持 document-start 脚本时由页面加载回调再补注入一次。
     */
    const val COSMETIC_JS = """(function(){
  try {
    // 取走桥并立刻从 window 删掉：页面探测不到 MafariAdblock，也没有「已初始化」全局标记；再次注入时桥已不在，天然幂等
    var bridge = window.MafariAdblock;
    if (!bridge) return;
    var host = location.hostname;
    if (!host) return;
    try { delete window.MafariAdblock; } catch (e) {}
    var topHost = host;
    try {
      var ao = location.ancestorOrigins;
      if (ao && ao.length) topHost = new URL(ao[ao.length - 1]).hostname;
    } catch (e) {}
    function apply(css) {
      if (!css) return;
      // 首选 adoptedStyleSheets：不受页面 CSP（style-src）限制，严格 CSP 的站点（GitHub 等）也能生效
      try {
        if (typeof CSSStyleSheet === 'function' && 'adoptedStyleSheets' in document) {
          var sheet = new CSSStyleSheet();
          sheet.replaceSync(css);
          document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sheet]);
          return;
        }
      } catch (e) {}
      var st = null;
      function mount() {
        var root = document.head || document.documentElement;
        if (!root) return false;
        if (!st) {
          st = document.createElement('style');
          st.textContent = css;
        }
        if (!st.isConnected) root.appendChild(st);
        return true;
      }
      if (!mount()) {
        var wait = new MutationObserver(function () { if (mount()) wait.disconnect(); });
        wait.observe(document, { childList: true, subtree: true });
      }
      var watch = new MutationObserver(function () { if (st && !st.isConnected) mount(); });
      if (document.documentElement) watch.observe(document.documentElement, { childList: true });
    }
    if (typeof bridge.postMessage === 'function') {
      // 主路径：WebMessageListener。本框架的 host 由原生按来源判定，这里只带顶层站点；CSS 异步回来
      bridge.onmessage = function (e) { if (e && typeof e.data === 'string') apply(e.data); };
      bridge.postMessage(topHost);
    } else if (typeof bridge.css === 'function') {
      // 降级路径：系统 WebView 不支持 WebMessageListener 时的同步桥
      var css = '';
      try { css = bridge.css(host, topHost); } catch (e) { return; }
      apply(css);
    }
  } catch (e) {}
})();"""

    /* ------------------------------------------------------------------ */
    /* 引擎构建                                                            */
    /* ------------------------------------------------------------------ */

    private val baseList: ParsedList by lazy { AdParser.parse(BASE_RULES) }

    fun requestRebuild() {
        if (!compileAllowed) { rebuildPending = true; return }
        val gen = generation.incrementAndGet()
        scope.launch {
            delay(150)
            if (gen != generation.get()) return@launch
            compileLock.withLock { compileNow() }
        }
    }

    private fun compileNow() {
        main.post { compiling = true }
        val t0 = System.nanoTime()
        try {
            val lists = ArrayList<ParsedList>()
            lists.add(baseList)
            val counts = HashMap<String, Int>()
            val liveIds = HashSet<String>()
            for (s in subsShadow) {
                if (!s.enabled) continue
                val file = fileOf(s.id)
                if (!file.exists()) continue
                liveIds.add(s.id)
                val stamp = file.lastModified()
                val cached = parsedCache[s.id]
                val parsed = if (cached != null && cached.stamp == stamp) {
                    cached.list
                } else {
                    AdParser.parse(file.readText(Charsets.UTF_8)).also { parsedCache[s.id] = CachedList(stamp, it) }
                }
                lists.add(parsed)
                counts[s.id] = parsed.ruleCount
            }
            // 停用 / 删除的订阅不占内存
            parsedCache.keys.retainAll(liveIds)

            val custom = File(dir, CUSTOM_FILE)
            if (custom.exists()) lists.add(AdParser.parse(custom.readText(Charsets.UTF_8)))

            val built = AdEngine(lists)
            payloadGen.incrementAndGet()
            synchronized(payloadCache) { payloadCache.clear() }
            engine = built
            engineSettled = true
            val total = built.networkRuleCount + built.cosmeticRuleCount
            // 编译耗时与规模：先有数据，再决定要不要动匹配热路径
            Diag.log(
                "adblock: compiled $total rules (${built.networkRuleCount} net / ${built.cosmeticRuleCount} cosmetic, " +
                    "fallback ${built.fallbackRuleCount}, maxTokenBucket ${built.maxTokenBucket}) from ${lists.size} lists " +
                    "in ${(System.nanoTime() - t0) / 1_000_000}ms",
            )
            main.post {
                loadedRules = total
                compiling = false
                counts.forEach { (id, c) ->
                    val cur = subs.firstOrNull { it.id == id }
                    if (cur != null && cur.ruleCount != c) updateSub(id) { s -> s.copy(ruleCount = c) }
                }
            }
        } catch (t: Throwable) {
            Diag.log("adblock: compile failed ${t.message}")
            // 定局：继续用现有引擎（至少有内置基础规则），页面侧不必无限重试
            engineSettled = true
            main.post { compiling = false }
        }
    }

    /* ------------------------------------------------------------------ */
    /* 下载 / 存储                                                         */
    /* ------------------------------------------------------------------ */

    private class Fetched(val text: String, val parsed: ParsedList)

    private fun fetchList(url: String): Fetched {
        val text = download(url)
        if (!AdParser.looksLikeFilterList(text)) throw IOException(tr("不是有效的去广告规则列表"))
        val parsed = AdParser.parse(text)
        if (parsed.ruleCount == 0) throw IOException(tr("列表里没有可用规则"))
        return Fetched(text, parsed)
    }

    private val LIST_OPTIONS = HttpFetcher.Options(
        connectTimeoutMs = 15_000,
        readTimeoutMs = 30_000,
        maxBytes = MAX_BYTES,
        userAgent = "Mozilla/5.0 Mafari",
    )

    /** 下载规则列表文本；网络 / HTTP / 体积问题统一抛带中文提示的 IOException（见 [HttpFetcher]）。 */
    private fun download(start: String): String = HttpFetcher.getText(start, LIST_OPTIONS)

    private fun fileOf(id: String) = File(dir, "$id.txt")

    private fun writeList(id: String, text: String, parsed: ParsedList?) {
        val target = fileOf(id)
        val tmp = File(dir, "$id.tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw IOException(tr("写入规则文件失败"))
        }
        if (parsed != null) parsedCache[id] = CachedList(target.lastModified(), parsed)
    }

    private fun updateSub(id: String, change: (AdSub) -> AdSub) {
        synchronized(subsLock) {
            val i = subs.indexOfFirst { it.id == id }
            if (i < 0) return
            subs[i] = change(subs[i])
            persistSubs()
        }
    }

    private fun persistSubs() {
        val snapshot = subs.toList()
        subsShadow = snapshot
        val arr = JSONArray()
        snapshot.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("enabled", it.enabled)
                    .put("updatedAt", it.updatedAt)
                    .put("ruleCount", it.ruleCount)
                    .put("error", it.error),
            )
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    private fun loadSubs(): List<AdSub> {
        val raw = prefs.getString("subs", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                if (id.isBlank()) null else AdSub(
                    id = id,
                    name = o.optString("name"),
                    url = o.optString("url"),
                    enabled = o.optBoolean("enabled", true),
                    updatedAt = o.optLong("updatedAt"),
                    ruleCount = o.optInt("ruleCount"),
                    error = o.optString("error"),
                )
            }
        }.getOrDefault(emptyList())
    }

    /* ------------------------------------------------------------------ */
    /* 手动屏蔽 / 放行请求域名（本页请求面板）                                   */
    /* ------------------------------------------------------------------ */

    /** 用户手动屏蔽的请求域名（含子域名）。不走规则编译：改动立即对之后的请求生效 */
    val userBlocked = mutableStateListOf<String>()

    /** 用户手动放行的请求域名（含子域名）：压过订阅规则与跟踪域名列表，不压手动屏蔽（两者互斥） */
    val userAllowed = mutableStateListOf<String>()

    private fun normHost(raw: String): String = raw.trim().lowercase().trimEnd('.')

    /** 在 [set] 里匹配 host 或其某个父域名，返回命中的那一条；没有返回 null */
    private fun matchEntry(set: Collection<String>, host: String): String? {
        var h = normHost(host)
        while (h.isNotEmpty()) {
            if (h in set) return h
            val dot = h.indexOf('.')
            if (dot < 0) return null
            h = h.substring(dot + 1)
        }
        return null
    }

    /** host 被手动屏蔽时命中的条目（可能是它的父域名） */
    fun userBlockEntry(host: String): String? = matchEntry(userBlocked, host)

    /** host 被手动放行时命中的条目 */
    fun userAllowEntry(host: String): String? = matchEntry(userAllowed, host)

    fun updateRequestLog(value: Boolean) {
        requestLogEnabled = value
        requestLogOn = value
        prefs.edit().putBoolean("request_log", value).apply()
        userHostsListener?.invoke() // Gecko：把开关推给内置扩展，关闭时它不再监听
    }

    @Synchronized
    fun blockHost(host: String) {
        val h = normHost(host)
        if (h.isEmpty()) return
        userAllowed.remove(h)
        if (h !in userBlocked) userBlocked.add(h)
        persistUserHosts()
    }

    @Synchronized
    fun allowRequestHost(host: String) {
        val h = normHost(host)
        if (h.isEmpty()) return
        userBlocked.remove(h)
        if (h !in userAllowed) userAllowed.add(h)
        persistUserHosts()
    }

    @Synchronized
    fun removeUserBlock(entry: String) {
        userBlocked.remove(entry)
        persistUserHosts()
    }

    @Synchronized
    fun removeUserAllow(entry: String) {
        userAllowed.remove(entry)
        persistUserHosts()
    }

    private fun persistUserHosts() {
        fastUserBlock = userBlocked.toSet()
        fastUserAllow = userAllowed.toSet()
        prefs.edit()
            .putString("user_block", JSONArray(userBlocked.toList()).toString())
            .putString("user_allow", JSONArray(userAllowed.toList()).toString())
            .apply()
        userHostsListener?.invoke()
    }

    private fun loadHostSet(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun persistAllow() {
        fastAllow = allowHosts.toSet()
        prefs.edit().putString("allow", JSONArray(allowHosts.toList()).toString()).apply()
    }

    private fun loadAllow(): List<String> {
        val raw = prefs.getString("allow", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun countCustomLines(): Int {
        val f = File(dir, CUSTOM_FILE)
        if (!f.exists()) return 0
        return runCatching {
            f.readLines().count { l ->
                val t = l.trim()
                t.isNotEmpty() && !t.startsWith("!") && !t.startsWith("[")
            }
        }.getOrDefault(0)
    }

    /** 旧版「标记为广告」存在 mafari_ad_rules 里，迁移成自定义规则后清掉。 */
    private fun migrateUserAdRules() {
        val legacy = appContext.getSharedPreferences("mafari_ad_rules", Context.MODE_PRIVATE)
        val all = legacy.all
        if (all.isEmpty()) return
        val lines = ArrayList<String>()
        for ((host, value) in all) {
            val h = host.trim().lowercase()
            if (h.isEmpty() || h.any { !(it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-') }) continue
            @Suppress("UNCHECKED_CAST")
            val selectors = (value as? Set<String>).orEmpty()
            for (s in selectors) if (AdParser.isSafeSelector(s.trim())) lines.add("$h##${s.trim()}")
        }
        if (lines.isNotEmpty()) {
            runCatching {
                val f = File(dir, CUSTOM_FILE)
                val current = if (f.exists()) f.readText() else ""
                val merged = (current.lines().map { it.trim() } + lines).filter { it.isNotEmpty() }.distinct()
                f.writeText(merged.joinToString("\n") + "\n")
            }.onFailure { return }
        }
        legacy.edit().clear().apply()
    }

    /** 内置基础规则：离线也能挡掉最常见的广告联盟，不依赖任何订阅。 */
    private const val BASE_RULES = """[Adblock Plus 2.0]
! Title: Mafari 内置基础规则
||doubleclick.net^
||googlesyndication.com^
||googleadservices.com^
||adservice.google.com^
||cpro.baidu.com^
||pos.baidu.com^
||eclick.baidu.com^
||cpro.baidustatic.com^
||dup.baidustatic.com^
##.adsbygoogle
##ins.adsbygoogle
##.google-auto-placed
##[id^="div-gpt-ad"]
##iframe[src*="doubleclick.net"]
##iframe[src*="googlesyndication.com"]
##iframe[src*="cpro.baidu.com"]
##a[href*="doubleclick.net"]
"""
}

/**
 * 降级桥（addJavascriptInterface，对所有框架可见）：只在系统 WebView 不支持 WebMessageListener 时才用，
 * 主路径见 [com.rosenii.mafari.engine.webview.CosmeticBridge]。只返回某个站点的元素隐藏 CSS，不泄露任何用户数据。
 */
class AdBlockBridge(private val cosmeticAllowed: () -> Boolean = { true }) {
    /** [cosmeticAllowed] 为 false（如无痕 / 轻应用里关闭了去广告）时不返回任何隐藏 CSS。 */
    @JavascriptInterface
    fun css(host: String?, topHost: String?): String =
        if (cosmeticAllowed()) AdBlock.cosmeticPayload(host, topHost) else ""
}
