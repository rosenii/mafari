/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import android.content.Context
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.util.Diag
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class DohProvider(val name: String, val url: String)

/** 安全 DNS（DoH，RFC 8484 二进制格式）。WebView 侧由 [EchProxy] 调用；服务商列表与 Gecko 版共用 */
object SecureDns {
    const val OFF = 0
    const val PREFER = 1
    const val STRICT = 2

    /** 最后一项是自定义 */
    val PROVIDERS = listOf(
        DohProvider("Cloudflare", "https://mozilla.cloudflare-dns.com/dns-query"),
        DohProvider(tr("阿里 DNS"), "https://dns.alidns.com/dns-query"),
        DohProvider(tr("腾讯 DNSPod"), "https://doh.pub/dns-query"),
        DohProvider("Google", "https://dns.google/dns-query"),
        DohProvider("Quad9", "https://dns.quad9.net/dns-query"),
        DohProvider(tr("自定义"), ""),
    )

    private const val TTL_MS = 5 * 60_000L
    private const val RETRY_MS = 30_000L
    private const val V6_WAIT_MS = 300L
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "doh").apply { isDaemon = true } }
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()

    private class Config(val mode: Int, val url: String?)
    @Volatile private var config = Config(OFF, null)
    @Volatile private var skipUntil = 0L
    @Volatile private var inScope: (String) -> Boolean = { false }
    private class Entry(val addresses: List<InetAddress>, val at: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    private fun prefs(context: Context) = context.getSharedPreferences("webview_dns", Context.MODE_PRIVATE)
    fun mode(context: Context) = prefs(context).getInt("mode", OFF).coerceIn(OFF, STRICT)
    fun provider(context: Context) = prefs(context).getInt("provider", 0).coerceIn(0, PROVIDERS.lastIndex)
    fun custom(context: Context) = prefs(context).getString("custom", "").orEmpty()

    /** 只写设置不同步，供 [EchProxy.setOn] 使用 */
    internal fun saveMode(context: Context, mode: Int) {
        prefs(context).edit().putInt("mode", mode).apply()
    }

    fun setMode(context: Context, mode: Int) {
        saveMode(context, mode)
        EchProxy.sync(context)
    }

    fun setProvider(context: Context, provider: Int) {
        prefs(context).edit().putInt("provider", provider).apply()
        EchProxy.sync(context)
    }

    fun setCustom(context: Context, url: String) {
        prefs(context).edit().putString("custom", url.trim()).apply()
        EchProxy.sync(context)
    }

    /** 读取设置；服务商或模式变化时清掉解析缓存 */
    fun reload(context: Context) {
        val app = context.applicationContext
        inScope = { EchProxy.inScope(app, it) }
        val index = provider(context)
        val url = if (index == PROVIDERS.lastIndex) {
            custom(context).takeIf { it.startsWith("https://") && it.toHttpUrlOrNull() != null }
        } else {
            PROVIDERS[index].url
        }
        val next = Config(if (url == null || !EchProxy.isOn(app)) OFF else mode(context), url)
        if (next.mode == config.mode && next.url == config.url) return
        config = next
        skipUntil = 0L
        cache.clear()
        EchDns.clear()
    }

    /** 是否需要代理接管解析 */
    val active get() = config.mode != OFF

    /** 查 ECH 记录用的 DoH：开启了安全 DNS 就用所选服务商，null = 关闭，用系统 DNS */
    fun echUrl(): String? = config.url?.takeIf { active }

    /** 「仅安全 DNS」：DoH 失败时不回退系统 */
    val strict get() = config.mode == STRICT

    /** 「优先」模式下 DoH 刚失败过，暂时不再尝试 */
    internal fun cooling() = config.mode == PREFER && System.currentTimeMillis() < skipUntil
    internal fun markFailed() {
        skipUntil = System.currentTimeMillis() + RETRY_MS
    }

    fun resolve(host: String): List<InetAddress> {
        val current = config
        val url = current.url
        if (url == null || current.mode == OFF || isLocalName(host) || !inScope(host)) return system(host)
        cache[host]?.let { if (System.currentTimeMillis() - it.at < TTL_MS) return it.addresses }
        if (cooling()) return system(host)

        val result = runCatching {
            val (v4, v6) = queryAddresses(url, host)
            // IPv4 / IPv6 交错排列，单栈网络也能在前几次尝试里连上
            (0 until maxOf(v4.size, v6.size))
                .flatMap { listOfNotNull(v4.getOrNull(it), v6.getOrNull(it)) }
                .map { InetAddress.getByAddress(host, it) }
        }.onFailure {
            markFailed()
            Diag.log("doh $host failed: ${it.message}")
        }
        val addresses = result.getOrDefault(emptyList())
        if (addresses.isNotEmpty()) {
            cache[host] = Entry(addresses, System.currentTimeMillis())
            return addresses
        }
        if (current.mode == PREFER) return system(host)
        throw UnknownHostException(host)
    }

    /** A / AAAA 并行查；拿到 IPv4 后只多等 IPv6 一小会儿 */
    private fun queryAddresses(url: String, host: String): Pair<List<ByteArray>, List<ByteArray>> {
        val v6 = pool.submit(Callable { query(url, host, 28) })
        val v4 = runCatching { query(url, host, 1) }.getOrElse {
            v6.cancel(true)
            throw it
        }
        val six = runCatching {
            if (v4.isEmpty()) v6.get() else v6.get(V6_WAIT_MS, TimeUnit.MILLISECONDS)
        }.getOrDefault(emptyList())
        return v4 to six
    }

    private fun system(host: String) = InetAddress.getAllByName(host).toList()

    /** IP 字面量与内网主机名不发给公共 DoH */
    private fun isLocalName(host: String) =
        ':' in host || host.all { it.isDigit() || it == '.' } || '.' !in host.trimEnd('.') ||
            listOf(".local", ".lan", ".localhost", ".home.arpa").any { host.trimEnd('.').endsWith(it) }

    /** 返回指定类型记录的 RDATA */
    internal fun query(url: String, host: String, type: Int): List<ByteArray> {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeShort(0); writeShort(0x0100); writeShort(1); writeShort(0); writeShort(0); writeShort(0)
            host.trimEnd('.').split('.').forEach { writeByte(it.length); writeBytes(it) }
            writeByte(0); writeShort(type); writeShort(1)
        }
        val body = out.toByteArray().toRequestBody("application/dns-message".toMediaType())
        val request = Request.Builder().url(url).header("Accept", "application/dns-message").post(body).build()
        val bytes = client.newCall(request).execute().use {
            check(it.isSuccessful) { "HTTP ${it.code}" }
            it.body.bytes()
        }
        return parseAnswers(bytes, type)
    }

    /** 从 DNS 应答报文里取出指定类型记录的 RDATA */
    internal fun parseAnswers(bytes: ByteArray, type: Int): List<ByteArray> {
        val b = ByteBuffer.wrap(bytes)
        b.short
        val rcode = b.short.toInt() and 0xF
        check(rcode == 0 || rcode == 3) { "rcode $rcode" }
        val questions = b.short.toInt() and 0xFFFF
        val answers = b.short.toInt() and 0xFFFF
        b.int
        repeat(questions) { skipName(b); b.int }
        val result = ArrayList<ByteArray>()
        repeat(answers) {
            skipName(b)
            val t = b.short.toInt() and 0xFFFF
            b.short; b.int
            val data = ByteArray(b.short.toInt() and 0xFFFF).also { b.get(it) }
            if (t == type) result += data
        }
        return result
    }

    internal fun skipName(b: ByteBuffer) {
        while (true) {
            val len = b.get().toInt() and 0xFF
            if (len == 0) return
            if (len >= 0xC0) { b.get(); return }
            b.position(b.position() + len)
        }
    }
}
