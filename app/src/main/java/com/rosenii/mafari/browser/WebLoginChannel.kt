/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.crypto.BiometricGate
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.PasswordDb
import com.rosenii.mafari.data.PasswordPrefs
import com.rosenii.mafari.engine.webview.WebOrigin
import com.rosenii.mafari.util.Diag
import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import androidx.webkit.JavaScriptExecutionWorld
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * WebView 标签的密码填充 / 保存：与 Gecko 标签用同一套界面（[LoginPrompt] → BrowserScreen 的 [LoginPromptDialog]）。
 *
 * 以前 WebView 走系统自动填充服务（[MafariAutofillService]），下拉和保存提示由系统绘制，样式改不了；
 * 现在本应用的 WebView 关掉系统自动填充，改由 `assets/mafari_login.js` 检测登录框，经 WebMessageListener
 * （对象名 [NAME]）通知这里，再弹应用自己的玻璃弹窗。
 *
 * 脚本与通道对象优先装在 Mafari 私有的隔离世界（[WORLD_NAME]）里：页面世界看不到 [NAME] 对象，也无法调用它
 * 来弹出账号选择框，更不会因为它的存在被识别为 Mafari 用户。系统 WebView 不支持隔离世界时退回页面世界，
 * 此时脚本在 document-start 取走通道并把对象从 window 上删掉。
 *
 * 安全约束（同 [TrustedChannel]）：
 * - 站点只信框架给的 sourceOrigin / isMainFrame，绝不读消息里自带的地址；非主框架一律丢弃；
 * - 消息只接受字符串、长度有上限、op 在白名单内；
 * - 没有任何回传，已保存的凭据只由原生在用户点选（并按设置通过身份验证）后用 evaluateJavascript 填进页面；
 * - 站点匹配沿用 [PasswordAutofill.usable]（严格同站、https 凭据不填 http 页面、不含 HTTP 认证凭据）。
 *
 * 不引用任何 `Gecko*` 类（lite 版里不存在）。每个 WebView 标签一个实例。
 */
internal class WebLoginChannel(private val host: Host) {

    interface Host {
        val appContext: Context
        val incognito: Boolean
        fun activity(): Activity?
        /** 标签当前的网页地址（主线程读取），用来丢弃「页面已经换了」的过期请求 */
        fun currentUrl(): String
        /** 交给界面弹窗；界面还没挂上时返回 false */
        fun showPrompt(p: LoginPrompt): Boolean
    }

    private var lastSubmitKey = 0
    private var lastSubmitAt = 0L

    /** 最近一次聚焦登录框时主框架给出的回复通道：填充经它回推，不再往页面里留任何全局函数。 */
    private var focusReply: JavaScriptReplyProxy? = null

    /**
     * 在首次加载网页之前调用。要求 WEB_MESSAGE_LISTENER 和（隔离世界注入 或 DOCUMENT_START_SCRIPT）都支持；
     * 返回 false 时调用方不要关掉系统自动填充，保持原来的行为。
     */
    fun install(webView: WebView): Boolean {
        // 密码「保存」和「填充」都关着时不注入检测脚本，也不接管系统自动填充：页面里不会多出任何登录框监听
        if (!PasswordPrefs.saveEnabled(host.appContext) && !PasswordPrefs.fillEnabled(host.appContext)) return false
        val js = runCatching {
            host.appContext.assets.open("mafari_login.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return false
        val isolated = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        }.getOrDefault(false)
        if (isolated) {
            val ok = runCatching {
                val world: JavaScriptExecutionWorld = WebViewCompat.getExecutionWorld(webView, WORLD_NAME)
                // "*" 只是让对象注入所有框架（脚本只在主框架工作）；真正的来源 / 主框架校验在 dispatch 里按框架给的值做
                WebViewCompat.addWebMessageListener(webView, NAME, setOf("*"), world) { _, message, sourceOrigin, isMainFrame, reply ->
                    dispatch(message, sourceOrigin.toString(), isMainFrame, reply)
                }
                WebViewCompat.addJavaScriptOnEvent(webView, js, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, setOf("*"), world)
                true
            }.onFailure { Diag.log("web login channel (isolated) install failed ${it.message}") }.getOrDefault(false)
            if (ok) return true
            // 隔离世界装一半失败：摘掉可能已装上的监听，再退回页面世界
            runCatching {
                WebViewCompat.removeWebMessageListener(webView, WebViewCompat.getExecutionWorld(webView, WORLD_NAME), NAME)
            }
        }
        val supported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        }.getOrDefault(false)
        if (!supported) return false
        return runCatching {
            WebViewCompat.addWebMessageListener(webView, NAME, setOf("*")) { _, message, sourceOrigin, isMainFrame, reply ->
                dispatch(message, sourceOrigin.toString(), isMainFrame, reply)
            }
            WebViewCompat.addDocumentStartJavaScript(webView, js, setOf("*"))
            true
        }.onFailure { Diag.log("web login channel install failed ${it.message}") }.getOrDefault(false)
    }

    internal fun dispatch(message: WebMessageCompat, sourceOrigin: String, isMainFrame: Boolean, reply: JavaScriptReplyProxy? = null) {
        if (!isMainFrame) return
        val origin = WebOrigin.parse(sourceOrigin) ?: return
        if (message.type != WebMessageCompat.TYPE_STRING) return
        val text = message.data ?: return
        if (text.length > MAX_MESSAGE_CHARS) return
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (json.optString("op")) {
            "focus" -> onFocus(origin, reply)
            "submit" -> onSubmit(origin, json.optString("u"), json.optString("p"))
            else -> Unit
        }
    }

    // ---------------------------------------------------------------- 填充：聚焦登录框 → 账号列表

    private fun onFocus(origin: WebOrigin, reply: JavaScriptReplyProxy?) {
        val ctx = host.appContext
        if (!PasswordPrefs.fillEnabled(ctx)) return
        focusReply = reply
        io.execute {
            val items = runCatching {
                AppDatabase.get(ctx)?.let { db ->
                    PasswordDb.list(db)
                        .filter { PasswordAutofill.usable(it.origin, it.httpRealm, origin.host, origin.scheme) }
                        .sortedWith(compareByDescending<PasswordDb.Item> { it.timeLastUsed }.thenBy { it.username.lowercase() })
                        .take(MAX_ITEMS)
                }
            }.getOrNull().orEmpty()
            if (items.isEmpty()) return@execute
            main.post { showSelect(origin, items) }
        }
    }

    private fun showSelect(origin: WebOrigin, items: List<PasswordDb.Item>) {
        // 异步期间页面已经换了：不再弹
        if (WebOrigin.parse(host.currentUrl()) != origin) return
        host.showPrompt(
            LoginPrompt.Select(
                pageHost = origin.host,
                items = items.map { LoginPrompt.Select.Item(it.origin, it.username) },
                onPick = { i -> items.getOrNull(i)?.let { pick(origin, it) } },
                onDismiss = {},
            ),
        )
    }

    private fun pick(origin: WebOrigin, item: PasswordDb.Item) {
        val ctx = host.appContext
        val reply = focusReply ?: return // 没有回复通道（页面已换 / 通道已失效）：宁可不填
        if (!PasswordPrefs.verifyBeforeFill(ctx)) {
            fill(origin, item, reply)
            return
        }
        // 需要验证身份却没有可用界面：宁可不填
        val act = host.activity() ?: return
        BiometricGate.authenticate(act, tr("验证身份"), tr("验证后才会填入账号和密码")) { ok ->
            if (ok) fill(origin, item, reply)
        }
    }

    private fun fill(origin: WebOrigin, item: PasswordDb.Item, reply: JavaScriptReplyProxy) {
        val ctx = host.appContext
        io.execute {
            val entry = runCatching {
                AppDatabase.get(ctx)?.let { db ->
                    PasswordDb.reveal(ctx, db, item.guid)?.also { PasswordDb.markUsed(db, item.guid) }
                }
            }.getOrNull() ?: return@execute
            main.post {
                if (WebOrigin.parse(host.currentUrl()) != origin) return@post
                // 经聚焦时拿到的回复通道回推；它只连着发起聚焦的那个文档，页面已跳转时消息会被丢弃
                runCatching {
                    reply.postMessage(
                        JSONObject().put("op", "fill").put("u", entry.username).put("p", entry.password).toString(),
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------- 保存：表单提交 → 保存 / 更新密码

    private fun onSubmit(origin: WebOrigin, user: String, pass: String) {
        val ctx = host.appContext
        if (host.incognito || !PasswordPrefs.saveEnabled(ctx)) return
        if (pass.isEmpty() || pass.length > MAX_PASS_CHARS || user.length > MAX_USER_CHARS) return
        // 同一份凭据短时间内（click + submit 各报一次）只处理一次；只记哈希，不留明文
        val key = (origin.origin + "\u0000" + user + "\u0000" + pass).hashCode()
        val now = SystemClock.elapsedRealtime()
        if (key == lastSubmitKey && now - lastSubmitAt < DEDUP_MS) return
        lastSubmitKey = key
        lastSubmitAt = now
        val originStr = PasswordCsv.originOf(origin.origin) ?: return
        io.execute {
            val db = AppDatabase.get(ctx) ?: return@execute
            val old = runCatching { PasswordDb.findSaved(ctx, db, originStr, user, null) }.getOrNull()
            if (old != null && old.password == pass) return@execute // 已存且没变：不打扰
            val now2 = System.currentTimeMillis()
            val entry = PasswordEntry(
                guid = "", origin = originStr, username = user, password = pass,
                timeCreated = now2, timeLastUsed = now2, timePasswordChanged = now2, timesUsed = 1,
            )
            main.post {
                // 提交后页面常常立刻跳转，所以这里不比对当前地址：凭据本来就绑定在 originStr 上
                host.showPrompt(
                    LoginPrompt.Save(
                        origin = originStr,
                        username = user,
                        update = old != null,
                        onSave = {
                            io.execute {
                                runCatching { AppDatabase.get(ctx)?.let { PasswordDb.importEntries(ctx, it, listOf(entry)) } }
                            }
                        },
                        onDismiss = {},
                    ),
                )
            }
        }
    }

    companion object {
        const val NAME = "MafariLogin"

        /** Mafari 私有的隔离世界：页面世界不可见其中的对象与脚本变量 */
        const val WORLD_NAME = "mafari-core"
        private const val MAX_MESSAGE_CHARS = 4096
        private const val MAX_USER_CHARS = 256
        private const val MAX_PASS_CHARS = 1024
        private const val MAX_ITEMS = 6
        private const val DEDUP_MS = 5000L

        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "mafari-weblogin").apply { isDaemon = true } }
        private val main = Handler(Looper.getMainLooper())
    }
}
