/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.sync.fxa

import com.rosenii.mafari.i18n.tr

import android.content.Context
import androidx.lifecycle.ProcessLifecycleOwner
import mozilla.appservices.fxaclient.FxaServer
import mozilla.appservices.init_rust_components.initialize as initRustComponents
import mozilla.appservices.viaduct.Backend
import mozilla.appservices.viaduct.ClientSettings
import mozilla.appservices.viaduct.initBackend
import mozilla.appservices.viaduct.Request as ViaductRequest
import mozilla.appservices.viaduct.Response as ViaductResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import mozilla.components.browser.storage.sync.PlacesBookmarksStorage
import mozilla.components.browser.storage.sync.PlacesHistoryStorage
import mozilla.components.browser.storage.sync.RemoteTabsStorage
import mozilla.components.browser.storage.sync.Tab
import mozilla.components.browser.storage.sync.TabEntry
import mozilla.components.concept.base.crash.CrashReporting
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.concept.storage.Login as MozLogin
import mozilla.components.concept.storage.LoginEntry as MozLoginEntry
import mozilla.components.lib.dataprotect.SecureAbove22Preferences
import mozilla.components.service.sync.logins.SyncableLoginsStorage
import mozilla.components.concept.storage.PageObservation
import mozilla.components.concept.storage.PageVisit
import mozilla.components.concept.storage.RedirectSource
import mozilla.components.concept.storage.VisitType
// 这些类在新版里换过包：用通配符让编译器自己找
import mozilla.components.concept.sync.*
import mozilla.components.service.fxa.*
import mozilla.components.service.fxa.manager.*
import mozilla.components.service.fxa.sync.*

/** 与 Mozilla 库无关的简单数据类：其余 Fxa* 文件只认这些。 */
internal class PNode(val guid: String, val isFolder: Boolean, val title: String, val url: String?, val children: List<PNode>)
/** 设备类型（界面上只区分电脑 / 手机）。 */
internal enum class DeviceKind { Computer, Phone, Unknown }
internal class PDevice(val id: String, val name: String, val kind: DeviceKind = DeviceKind.Unknown)
internal class PVisit(val url: String, val title: String, val time: Long)
/** [lastUsed]：该标签最近一次使用的时间（毫秒）。 */
internal class RemoteTab(val title: String, val url: String, val lastUsed: Long)
/** [name] 取不到设备列表（如离线冷启动）时为空串。 */
internal class RemoteDevice(
    val id: String,
    val name: String,
    val tabs: List<RemoteTab>,
    /** 该设备是否接受「远程关闭标签页」指令 */
    val canClose: Boolean = false,
    val kind: DeviceKind = DeviceKind.Unknown,
)

/**
 * Rust logins 库里的一条登录（Firefox 同步的 `passwords` 集合）。与 [PasswordEntry] 的差别：
 * [formActionOrigin] 为 ""（空串）表示「任意表单」，null 表示这是 HTTP 认证（此时 [httpRealm] 非 null）。时间均为毫秒。
 */
internal class PLogin(
    val guid: String,
    val origin: String,
    val formActionOrigin: String?,
    val httpRealm: String?,
    val username: String,
    val password: String,
    val usernameField: String,
    val passwordField: String,
    val timesUsed: Long,
    val timeCreated: Long,
    val timeLastUsed: Long,
    val timePasswordChanged: Long,
)

/**
 * 全工程【唯一】直接调用 Mozilla android-components 的文件。
 * 库升级 / 签名变了，只需要改这一个文件；其余 Fxa* 文件不引用任何 mozilla.* 类型。
 * 真实签名见 CI 的「Dump Firefox Sync API」步骤输出（tools/dump-fxa-api.sh）。
 */
internal object FxaApi {

    interface Listener {
        fun onReady(signedIn: Boolean)
        fun onAuthenticated()
        fun onProfile(email: String, name: String?, avatarUrl: String?)
        fun onLoggedOut()
        fun onProblem()
        /** 启动时恢复登录因网络等临时原因失败，稍后重试 */
        fun onRestoreRetry()
        fun onSyncStarted()
        fun onSyncIdle()
        fun onSyncError(message: String?)
        fun onTabReceived(from: String, title: String, url: String, kind: DeviceKind)
    }

    private lateinit var ctx: Context
    private lateinit var manager: FxaAccountManager
    private lateinit var bookmarks: PlacesBookmarksStorage
    private lateinit var history: PlacesHistoryStorage
    private lateinit var tabs: RemoteTabsStorage
    private lateinit var logins: SyncableLoginsStorage
    @Volatile private var started = false
    private val startMutex = Mutex()

    private lateinit var listener: Listener
    /** 启动恢复期间先不向上报告 onReady / 认证异常：结果确定后由 [init] 统一补发 */
    @Volatile private var settling = false

    /** Places 的方法在新版里返回 Result<T>，旧版直接返回 T：统一拆开。 */
    @Suppress("UNCHECKED_CAST")
    private fun <T> unwrap(v: Any?): T = (if (v is Result<*>) v.getOrThrow() else v) as T

    /**
     * RemoteTabsStorage 要求非空的 CrashReporting。我们不上报任何崩溃：用动态代理实现一个「什么都不做」的，
     * 不依赖接口里具体有哪些方法（Job 返回值给一个已完成的 Job，其余返回 null / 0 / false）。
     */
    private val noCrashReporter: CrashReporting by lazy {
        java.lang.reflect.Proxy.newProxyInstance(
            CrashReporting::class.java.classLoader,
            arrayOf(CrashReporting::class.java),
        ) { _, method, _ ->
            val rt = method.returnType
            when {
                rt == Void.TYPE -> null
                kotlinx.coroutines.Job::class.java.isAssignableFrom(rt) -> kotlinx.coroutines.Job().also { it.complete() }
                rt == java.lang.Boolean.TYPE -> false
                rt.isPrimitive -> 0
                else -> null
            }
        } as CrashReporting
    }

    /**
     * Rust 层（viaduct）自己没有网络栈，必须由应用注册 HTTP 后端（Fenix 在 Application 里做同样的事）。
     * 新版 application-services 已移除 RustHttpConfig.setClient，改为 mozilla.appservices.viaduct.initBackend(Backend)。
     * 没注册时，取账号服务配置 / 登录地址会失败，表现就是「无法获取登录地址」。失败原因记下来，由界面显示。
     */
    @Volatile var httpInitError: String? = null
        private set

    /** 用 OkHttp 实现 viaduct 的 Backend：Rust 发来的请求在这里真正走网络。 */
    private class OkHttpBackend : Backend {
        private val base = OkHttpClient.Builder().build()

        override suspend fun sendRequest(request: ViaductRequest, settings: ClientSettings): ViaductResponse =
            withContext(Dispatchers.IO) {
                val timeoutMs = settings.timeout.toLong()
                val client = base.newBuilder().apply {
                    if (timeoutMs > 0) {
                        connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                        writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    }
                    followRedirects(settings.redirectLimit.toInt() > 0)
                }.build()

                val method = request.method.name.uppercase()
                val body = request.body?.toRequestBody(null)
                    ?: if (method == "POST" || method == "PUT" || method == "PATCH") ByteArray(0).toRequestBody(null) else null
                val builder = OkRequest.Builder().url(request.url).method(method, body)
                request.headers.forEach { (k, v) -> builder.header(k, v) }
                settings.userAgent?.let { ua ->
                    if (request.headers.keys.none { it.equals("user-agent", ignoreCase = true) }) builder.header("User-Agent", ua)
                }

                val call = client.newCall(builder.build())
                val target = "$method ${call.request().url.host}${call.request().url.encodedPath}"
                val response = try {
                    call.execute()
                } catch (t: Throwable) {
                    FxaDiag.add("HTTP $target 失败 ${t.javaClass.simpleName}: ${t.message}")
                    throw t
                }
                response.use { r ->
                    var detail = ""
                    if (r.code >= 400) runCatching {
                        val j = org.json.JSONObject(r.peekBody(4096).string())
                        detail = " errno=${j.optString("errno")} ${j.optString("message")}"
                    }
                    FxaDiag.add("HTTP $target -> ${r.code}$detail")
                    val headers = linkedMapOf<String, String>()
                    r.headers.forEach { (k, v) ->
                        val key = k.lowercase()
                        headers[key] = headers[key]?.let { "$it, $v" } ?: v
                    }
                    ViaductResponse(
                        requestMethod = request.method,
                        url = r.request.url.toString(),
                        status = r.code.toUShort(),
                        headers = headers,
                        body = r.body?.bytes() ?: ByteArray(0),
                    )
                }
            }
    }

    /**
     * application-services 要求在任何 Rust 组件调用之前先做全局初始化（内部初始化 NSS 加密库等），
     * 否则登录 / 同步会报「NSS has not initialized」。Fenix 在 Application 里最先做这一步。
     * 必须在 installHttpClient、各 Storage 构造、FxaAccountManager 之前调用。
     */
    private fun initRustComponentsEarly() {
        runCatching { initRustComponents() }
            .onFailure { httpInitError = tr("Rust 组件初始化失败：") + (it.cause?.message ?: it.message ?: it.javaClass.simpleName) }
    }

    private var logSinkInstalled = false

    /** 把 SDK 自己的 INFO 及以上日志（状态机、认证错误）也收进诊断日志。 */
    private fun installLogSink() {
        if (logSinkInstalled) return
        logSinkInstalled = true
        mozilla.components.support.base.log.Log.addSink(object : mozilla.components.support.base.log.sink.LogSink {
            override fun log(
                priority: mozilla.components.support.base.log.Log.Priority,
                tag: String?,
                throwable: Throwable?,
                message: String,
            ) {
                if (priority.value < android.util.Log.INFO) return
                val cause = throwable?.let { " | ${it.javaClass.simpleName}: ${it.message}" }.orEmpty()
                FxaDiag.add("SDK ${tag.orEmpty()}: $message$cause")
            }
        })
    }

    private fun installHttpClient() {
        runCatching { initBackend(OkHttpBackend()) }
            .onFailure { httpInitError = it.cause?.message ?: it.message ?: it.javaClass.simpleName }
    }

    /**
     * 由 [FxaSync.init] 在后台协程里调用。Rust 组件 / NSS 加载与 HTTP 后端注册在后台做；
     * 各 Storage、账号管理器的构造与 Lifecycle 观察者注册在主线程。
     * 使用 Mutex 防止 warmUp 与账号页同时触发时重复创建管理器。
     */
    suspend fun start(context: Context, l: Listener) = startMutex.withLock {
        if (started) return@withLock
        ctx = context.applicationContext
        FxaDiag.init(ctx)
        installLogSink()
        initRustComponentsEarly()
        installHttpClient()
        try {
            withContext(Dispatchers.Main) {
                bookmarks = PlacesBookmarksStorage(ctx)
                history = PlacesHistoryStorage(ctx)
                tabs = RemoteTabsStorage(ctx, noCrashReporter)
                // 登录库（Rust）的加密密钥放在 Keystore 保护的偏好里；这里只是 Firefox 同步的中转镜像，
                // 本机真正的密码仍在 PasswordDb（SQLCipher + 逐条加密），见 FxaPasswordBridge
                logins = SyncableLoginsStorage(ctx, lazy { SecureAbove22Preferences(ctx, "mafari_fxa_logins", false) })

                GlobalSyncableStoreProvider.configureStore(SyncEngine.Bookmarks to lazy { bookmarks })
                GlobalSyncableStoreProvider.configureStore(SyncEngine.History to lazy { history })
                GlobalSyncableStoreProvider.configureStore(SyncEngine.Tabs to lazy { tabs })
                GlobalSyncableStoreProvider.configureStore(SyncEngine.Passwords to lazy { logins })

                listener = l
                createManager(l)
            }
            // 只有 Storage 与 FxaAccountManager 都创建成功后才标记启动完成。
            started = true
        } catch (t: Throwable) {
            started = false
            throw t
        }
    }

    /** 主线程调用。 */
    private fun createManager(l: Listener) {
        manager = FxaAccountManager(
            context = ctx,
            serverConfig = ServerConfig(FxaServer.Release, FxaSync.CLIENT_ID, FxaSync.REDIRECT_URL),
            deviceConfig = DeviceConfig(
                name = "Mafari (${android.os.Build.MODEL})",
                type = DeviceType.MOBILE,
                capabilities = setOf(DeviceCapability.SEND_TAB),
                // FxA 的 refresh/session token 由 Mozilla 自己的 AccountStorage 持久化，
                // 在 Android 23+ 使用 Keystore 加密；SDK 会把旧明文状态自动迁移到加密存储。
                secureStateAtRest = true,
            ),
            syncConfig = SyncConfig(setOf(SyncEngine.Bookmarks, SyncEngine.History, SyncEngine.Tabs, SyncEngine.Passwords), periodicSyncConfig = null),
            // 必须带 session 权限：没有 session token 的状态，SDK 冷启动时会直接判为认证失效（Fenix 同样申请它）
            applicationScopes = setOf(mozilla.components.service.fxa.manager.SCOPE_SESSION),
            crashReporter = null,
        )
        manager.register(object : AccountObserver {
            override fun onAuthenticated(account: OAuthAccount, authType: AuthType) = l.onAuthenticated()
            override fun onProfileUpdated(profile: Profile) = l.onProfile(
                profile.email.orEmpty(),
                profile.displayName,
                // 默认头像不取：界面用自带的灰色头像图标；自定义头像是 Mozilla 头像服务器上的 https 地址
                profile.avatar?.takeIf { !it.isDefault }?.url,
            )
            override fun onLoggedOut() {
                FxaDiag.add("SDK 回调 onLoggedOut")
                l.onLoggedOut()
            }
            override fun onAuthenticationProblems() { if (!settling) l.onProblem() }
            override fun onReady(authenticatedAccount: OAuthAccount?) { if (!settling) l.onReady(authenticatedAccount != null) }
        })
        // ProcessLifecycleOwner 的 LifecycleRegistry 只允许在主线程 addObserver
        val owner = ProcessLifecycleOwner.get()
        manager.registerForSyncEvents(object : SyncStatusObserver {
            override fun onStarted() = l.onSyncStarted()
            override fun onIdle() = l.onSyncIdle()
            override fun onError(error: Exception?) = l.onSyncError(error?.message)
        }, owner, false)
        manager.registerForAccountEvents(object : AccountEventsObserver {
            override fun onEvents(events: List<AccountEvent>) {
                events.filterIsInstance<AccountEvent.DeviceCommandIncoming>()
                    .map { it.command }.filterIsInstance<DeviceCommandIncoming.TabReceived>()
                    .forEach { cmd ->
                        // entries 是这个标签页的浏览历史，最后一条才是发过来的页面
                        cmd.entries.lastOrNull()?.let { l.onTabReceived(cmd.from?.displayName ?: tr("其他设备"), it.title, it.url, kindOf(cmd.from?.deviceType)) }
                    }
            }
        }, owner, false)
    }

    /**
     * 启动账号管理器并恢复登录。
     *
     * FxA 的真实凭证由 FxaAccountManager / AccountStorage 管理，不应复制或解析其内部 JSON。
     * 如果此前明确登录过，但这次冷启动暂时没有恢复出账号，则重新创建管理器并重试；
     * 不解析 SDK 私有状态 JSON，也不以任意 HTTP 401 作为注销依据。
     */
    suspend fun init(previouslySignedIn: Boolean = false) {
        settling = true
        try {
            FxaDiag.add("开始恢复 此前已登录=$previouslySignedIn")
            val retryDelays = longArrayOf(1_500L, 4_000L, 10_000L)
            var attempt = 0
            while (true) {
                try {
                    manager.start()
                } catch (t: Throwable) {
                    FxaDiag.add("manager.start 异常 ${t.javaClass.simpleName}: ${t.message}")
                    // start() 异常可能令 SDK 状态机停留在进行中状态；重建管理器再交给上层重试。
                    runCatching {
                        withContext(Dispatchers.Main) {
                            manager.close()
                            createManager(listener)
                        }
                    }
                    throw t
                }

                val account = manager.authenticatedAccount()
                val needsReauth = manager.accountNeedsReauth()

                val retry = attempt < retryDelays.size &&
                    account == null && previouslySignedIn && !needsReauth

                FxaDiag.add(
                    "第${attempt + 1}次结果 有账号=${account != null} 需重新认证=$needsReauth " +
                        "继续重试=$retry",
                )

                if (!retry) {
                    if (needsReauth) listener.onProblem()
                    listener.onReady(account != null)
                    return
                }

                // manager.start() 在恢复设备/同步状态时可能进入 NotAuthenticated，
                // 但这不等于用户点击了退出。关闭当前实例不会清除 AccountStorage。
                withContext(Dispatchers.Main) {
                    manager.close()
                    createManager(listener)
                }
                listener.onRestoreRetry()
                delay(retryDelays[attempt])
                attempt++
            }
        } finally {
            settling = false
        }
    }

    // ---------------------------------------------------------------- 账号
    /** 不再吞异常：失败原因由 [FxaSync.beginLogin] 显示出来。 */
    suspend fun beginLogin(): String? = manager.beginAuthentication(entrypoint = FxaEntry, service = "sync")

    suspend fun finishLogin(code: String, state: String) {
        manager.finishAuthentication(FxaAuthData(AuthType.Signin, code, state, null))
    }

    suspend fun syncNow() { manager.syncNow(SyncReason.User) }

    /** 即时同步：标签页、书签、历史记录，不碰密码。 */
    suspend fun syncQuick() {
        manager.syncNow(SyncReason.User, customEngineSubset = listOf(SyncEngine.Tabs, SyncEngine.Bookmarks, SyncEngine.History))
    }
    suspend fun logout() { manager.logout() }

    // ---------------------------------------------------------------- 书签（Places）
    suspend fun bookmarkTree(): PNode? {
        val root = unwrap<BookmarkNode?>(bookmarks.getTree("root________", true)) ?: return null
        fun conv(n: BookmarkNode): PNode = PNode(
            guid = n.guid,
            isFolder = n.type == BookmarkNodeType.FOLDER,
            title = n.title.orEmpty(),
            url = n.url,
            children = n.children.orEmpty().map(::conv),
        )
        return conv(root)
    }

    suspend fun childFolders(parentGuid: String): List<PNode> =
        (unwrap<BookmarkNode?>(bookmarks.getTree(parentGuid, false))?.children.orEmpty()).filter { it.type == BookmarkNodeType.FOLDER }
            .map { PNode(it.guid, true, it.title.orEmpty(), null, emptyList()) }

    suspend fun addFolder(parentGuid: String, title: String): String =
        unwrap(bookmarks.addFolder(parentGuid, title, null))

    suspend fun addBookmark(parentGuid: String, title: String, url: String) {
        unwrap<Any?>(bookmarks.addItem(parentGuid, url, title, null))
    }

    /** 按 guid 删除一个书签节点（「绝对双向同步」用：把本机的删除传到云端）。 */
    suspend fun deleteBookmark(guid: String) {
        unwrap<Any?>(bookmarks.deleteNode(guid))
    }

    // ---------------------------------------------------------------- 历史（Places）
    suspend fun remoteVisits(since: Long): List<PVisit> =
        unwrap<List<mozilla.components.concept.storage.VisitInfo>>(history.getDetailedVisits(since, Long.MAX_VALUE))
            .filter { it.isRemote }
            .map { PVisit(it.url, it.title.orEmpty(), it.visitTime) }

    /** Places 里有访问记录的全部网址（本机推上去的和其他设备的都算）：「绝对双向同步」据此判断云端是否还有这条。 */
    suspend fun placesUrls(): Set<String> =
        unwrap<List<mozilla.components.concept.storage.VisitInfo>>(history.getDetailedVisits(0L, Long.MAX_VALUE))
            .mapTo(HashSet()) { it.url }

    /** 删除某网址的全部访问（会作为删除记录同步到其他设备）。 */
    suspend fun deleteHistory(url: String) {
        unwrap<Any?>(history.deleteVisitsFor(url))
    }

    suspend fun recordVisit(url: String, title: String) {
        unwrap<Any?>(history.recordVisit(url, PageVisit(VisitType.LINK, null)))
        if (title.isNotBlank()) unwrap<Any?>(history.recordObservation(url, PageObservation(title)))
    }

    // ---------------------------------------------------------------- 密码（Rust logins）
    /** 镜像库里的全部登录（已解密，只在内存里过一下，不落盘、不进日志）。 */
    suspend fun loginList(): List<PLogin> =
        unwrap<List<MozLogin>>(logins.list()).map {
            PLogin(
                guid = it.guid, origin = it.origin, formActionOrigin = it.formActionOrigin, httpRealm = it.httpRealm,
                username = it.username, password = it.password,
                usernameField = it.usernameField, passwordField = it.passwordField,
                timesUsed = it.timesUsed.toLong(), timeCreated = it.timeCreated.toLong(),
                timeLastUsed = it.timeLastUsed.toLong(), timePasswordChanged = it.timePasswordChanged.toLong(),
            )
        }

    private fun loginEntry(l: PLogin) = MozLoginEntry(
        origin = l.origin,
        formActionOrigin = l.formActionOrigin,
        httpRealm = l.httpRealm,
        usernameField = l.usernameField,
        passwordField = l.passwordField,
        username = l.username,
        password = l.password,
    )

    /** 新增（库里已有同站点同用户名的会合并成一条）；返回库里这条的 id——可能与 [l] 的 guid 不同，调用方要换成它。 */
    suspend fun loginAddOrUpdate(l: PLogin): String = unwrap<MozLogin>(logins.addOrUpdate(loginEntry(l))).guid

    /** 按 id 更新；库里没有这个 id（已被服务器删除）返回 false。 */
    suspend fun loginUpdate(guid: String, l: PLogin): Boolean = runCatching { unwrap<Any?>(logins.update(guid, loginEntry(l))) }.isSuccess

    suspend fun loginDelete(guid: String) { runCatching { unwrap<Any?>(logins.delete(guid)) } }

    /** 退出账号时清空本地镜像，免得下一个登录的账号把上一个账号的密码同步出去。 */
    suspend fun loginWipeLocal() { unwrap<Any?>(logins.wipeLocal()) }

    // ---------------------------------------------------------------- 标签页 / 发送标签
    /**
     * 用本机当前的标签列表**整体替换**云端那份「此设备的标签」。只上传 http(s) 页面：主页 / about:blank / 内部页不属于
     * 「打开的标签页」，否则关光所有网页后云端还会留着一个空白标签。列表为空也要存（= 清空此设备在云端的标签）。
     */
    suspend fun storeLocalTabs(list: List<Pair<String, String>>) {
        val now = System.currentTimeMillis()
        val web = list.filter { (_, url) -> url.startsWith("http://", true) || url.startsWith("https://", true) }
        tabs.store(web.map { (title, url) -> Tab(listOf(TabEntry(title, url, null)), 0, now, false) })
    }

    /** 向服务器刷新设备列表，让已移除的设备及时从标签页列表里消失。 */
    suspend fun refreshDeviceList() {
        manager.authenticatedAccount()?.deviceConstellation()?.refreshDevices()
    }

    /**
     * 其他设备的标签页。同步库里可能还留着已移除设备 / 旧安装的记录，
     * 只返回仍在帐户设备列表里的设备（与 Firefox 安卓版一致）。
     * 设备列表取不到（如离线冷启动）时不过滤。
     */
    suspend fun remoteTabs(): List<RemoteDevice> {
        val constellation = manager.authenticatedAccount()?.deviceConstellation()
        if (constellation != null && constellation.state() == null) runCatching { constellation.refreshDevices() }
        val names = constellation?.state()?.let { visibleDevices(it) }?.associate { it.id to it.displayName }
        val alive = names?.keys
        val kinds = constellation?.state()?.otherDevices.orEmpty().associate { it.id to kindOf(it.deviceType) }
        val closable = constellation?.state()?.otherDevices.orEmpty()
            .filter { DeviceCapability.CLOSE_TABS in it.capabilities }.mapTo(HashSet()) { it.id }
        return tabs.getAll().entries.filter { alive == null || it.key.id in alive }.map { (client, ts) ->
            RemoteDevice(client.id, names?.get(client.id).orEmpty(), ts.mapNotNull { t ->
                val e = t.history.getOrNull(t.active) ?: t.history.lastOrNull() ?: return@mapNotNull null
                RemoteTab(e.title.ifBlank { e.url }, e.url, t.lastUsed)
            }, canClose = client.id in closable, kind = kinds[client.id] ?: DeviceKind.Unknown)
        }
    }

    /** 主动拉取发给本机的指令（没有接推送）；收到的标签页经账号事件回调给 [Listener.onTabReceived]。 */
    suspend fun pollCommands() {
        manager.authenticatedAccount()?.deviceConstellation()?.pollForCommands()
    }

    /** 让 [deviceId] 关闭这个网址的标签页。云端的标签记录归对方设备所有，只能请它自己关。 */
    suspend fun closeTab(deviceId: String, url: String): Boolean {
        val c = manager.authenticatedAccount()?.deviceConstellation() ?: return false
        return c.sendCommandToDevice(deviceId, DeviceCommandOutgoing.CloseTab(listOf(url)))
    }

    /**
     * 掉登录后反复登录，每次都会在帐户里多注册一台「Mafari (型号)」。这里只做显示过滤，不删服务器记录：
     *  - 与本机同名的其他记录视为本机的旧登录，不显示；
     *  - 其余同名的 Mafari 记录只保留最近活跃的一条。
     * 其他客户端（Firefox 等）原样保留。
     */
    private fun visibleDevices(state: ConstellationState): List<Device> {
        val self = state.currentDevice?.displayName
        val (mafari, others) = state.otherDevices.partition { it.displayName.startsWith("Mafari (") }
        return others + mafari.filter { it.displayName != self }
            .sortedByDescending { it.lastAccessTime ?: 0L }
            .distinctBy { it.displayName }
    }

    private fun kindOf(type: DeviceType?): DeviceKind = when (type) {
        DeviceType.DESKTOP -> DeviceKind.Computer
        DeviceType.MOBILE, DeviceType.TABLET -> DeviceKind.Phone
        else -> DeviceKind.Unknown
    }

    suspend fun devices(): List<PDevice> {
        val c = manager.authenticatedAccount()?.deviceConstellation() ?: return emptyList()
        c.refreshDevices()
        c.pollForCommands()
        return c.state()?.let { visibleDevices(it) }.orEmpty()
            .filter { DeviceCapability.SEND_TAB in it.capabilities }
            .map { PDevice(it.id, it.displayName, kindOf(it.deviceType)) }
    }

    suspend fun sendTab(deviceId: String, title: String, url: String): Boolean {
        val c = manager.authenticatedAccount()?.deviceConstellation()
        if (c == null) {
            FxaDiag.add("发送标签页失败：没有已登录的账号")
            return false
        }
        // 直接调用构造函数，不走反射：反射创建时 R8 看不到调用，release 包里会把构造函数裁掉
        val ok = try {
            c.sendCommandToDevice(deviceId, DeviceCommandOutgoing.SendTab(title, url, TabPrivacy.Normal))
        } catch (t: Throwable) {
            FxaDiag.add("发送标签页异常 ${t.javaClass.simpleName}: ${t.message}")
            throw t
        }
        if (!ok) FxaDiag.add("发送标签页失败：SDK 返回 false")
        return ok
    }

    private object FxaEntry : FxAEntryPoint {
        override val entryName: String = "mafari"
    }
}
