/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.engine.webview

import android.webkit.WebView
import androidx.webkit.JavaScriptExecutionException
import androidx.webkit.JavaScriptExecutionWorld
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import com.rosenii.mafari.util.Diag
import java.security.SecureRandom

/**
 * 每个进程一份的随机口令，只会被内联进原生注册的注入脚本（页面拿不到获取它的途径）。
 * 用作页面世界里原生 ⇄ 脚本「暗号事件」的名字，代替 window 上的 `__mafari*` 全局。
 */
internal object PageSecrets {
    val blobEvent: String by lazy {
        val b = ByteArray(9)
        SecureRandom().nextBytes(b)
        "e" + b.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Mafari 私有的隔离世界（[WORLD_NAME]，与密码填充 [com.rosenii.mafari.browser.WebLoginChannel] 同一个世界）里的「中枢」。
 *
 * 只有 DOM 读写、不需要改写页面 API 的脚本放在这里运行：翻译、阅读模式、元素标记、页面顶 / 底栏探测。
 * 页面世界看不到这个世界里的任何全局变量、消息桥对象或事件监听，不会因此被识别为 Mafari。
 *
 * - 原生 → 世界：隔离世界没有「按世界 evaluateJavascript」的入口，只能借该世界里某个桥的回复通道执行脚本
 *   （[JavaScriptReplyProxy.executeJavaScript]）。中枢脚本在每个主框架文档开始时发一条 hello，原生记下回复通道；
 *   换页（新文档）时由 [invalidate] 清掉，直到新文档的 hello 到达。
 * - 世界 → 原生：[addOneWay] 在本世界里装单向消息桥（对象名只存在于本世界）。
 *
 * 不支持隔离世界（JS_INJECTION_IN_FRAME_AND_WORLD）时 [install] 返回 false，调用方退回页面世界的旧路径。
 * 只在主线程使用。
 */
internal class CoreWorld(private val webView: WebView) {

    @Volatile private var reply: JavaScriptReplyProxy? = null
    private var installed = false

    /** 已就绪：中枢已装，且当前文档的 hello 已到。 */
    val ready: Boolean get() = installed && reply != null

    val available: Boolean get() = installed

    private fun world(): JavaScriptExecutionWorld = WebViewCompat.getExecutionWorld(webView, WORLD_NAME)

    fun install(): Boolean {
        if (installed) return true
        val ok = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        }.getOrDefault(false)
        if (!ok) return false
        installed = runCatching {
            val w = world()
            WebViewCompat.addWebMessageListener(webView, HUB, setOf("*"), w) { _, message, sourceOrigin, isMainFrame, replyProxy ->
                if (isMainFrame && message.type == WebMessageCompat.TYPE_STRING &&
                    message.data == "hello" && WebOrigin.parse(sourceOrigin.toString()) != null
                ) {
                    reply = replyProxy
                }
            }
            WebViewCompat.addJavaScriptOnEvent(webView, HUB_SCRIPT, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, setOf("*"), w)
            true
        }.onFailure { Diag.log("core world install failed ${it.message}") }.getOrDefault(false)
        return installed
    }

    /** 新文档开始加载：旧文档的回复通道作废，等新文档的 hello。 */
    fun invalidate() {
        reply = null
    }

    /** 在本世界装一个单向消息桥（只受理主框架 http(s) 来源的字符串消息）。 */
    fun addOneWay(name: String, maxChars: Int, onMessage: (String) -> Unit): Boolean {
        if (!installed) return false
        return runCatching {
            WebViewCompat.addWebMessageListener(webView, name, setOf("*"), world()) { _, message, sourceOrigin, isMainFrame, _ ->
                val text = OneWayBridge.accept(
                    message.type == WebMessageCompat.TYPE_STRING, message.data, sourceOrigin.toString(), isMainFrame, maxChars,
                )
                if (text != null) onMessage(text)
            }
            true
        }.onFailure { Diag.log("core world bridge $name failed ${it.message}") }.getOrDefault(false)
    }

    /** 每个文档开始时在本世界运行的脚本（所有框架；脚本自己决定是否只在顶层工作）。 */
    fun addDocumentStart(js: String): Boolean {
        if (!installed) return false
        return runCatching {
            WebViewCompat.addJavaScriptOnEvent(webView, js, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, setOf("*"), world())
            true
        }.onFailure { Diag.log("core world script failed ${it.message}") }.getOrDefault(false)
    }

    /**
     * 在本世界的主框架里执行脚本。返回 false = 此刻没有可用入口（什么也没执行），调用方退回页面世界；
     * true = 已发出，[callback] 恰好回调一次（结果文本；出错 / 文档已销毁为 null）。
     * 字符串结果可能带引号也可能不带，需要精确字符串的调用用 [STRING_MARK] 前缀并经 [decodeMarked] 解。
     */
    fun exec(js: String, callback: ((String?) -> Unit)? = null): Boolean {
        val r = reply ?: return false
        val receiver = object : WebViewOutcomeReceiver<String, JavaScriptExecutionException> {
            override fun onResult(result: String) { callback?.invoke(result) }
            override fun onError(error: JavaScriptExecutionException) { callback?.invoke(null) }
        }
        return try {
            r.executeJavaScript(js, receiver)
            true
        } catch (_: Exception) {
            reply = null
            false
        }
    }

    companion object {
        /** 与 [com.rosenii.mafari.browser.WebLoginChannel.WORLD_NAME] 相同：同一个私有世界。 */
        const val WORLD_NAME = "mafari-core"
        private const val HUB = "MafariCore"

        /** 脚本回传「精确字符串」时在最前面加的标记字符（U+0001） */
        const val STRING_MARK = "\u0001"

        private const val HUB_SCRIPT =
            "(function(){try{if(window.top!==window)return;var h=window.$HUB;if(h&&h.postMessage)h.postMessage('hello');}catch(e){}})();"

        /** 解 [STRING_MARK] 前缀的字符串结果：带引号的按 JSON 字符串解，不带引号的原样；没有标记返回 null。 */
        fun decodeMarked(raw: String?): String? {
            if (raw == null) return null
            val text = if (raw.startsWith("\"")) {
                runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return null
            } else raw
            return if (text.startsWith(STRING_MARK)) text.substring(STRING_MARK.length) else null
        }
    }
}
