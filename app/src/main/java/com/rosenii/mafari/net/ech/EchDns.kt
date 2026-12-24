/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import com.rosenii.mafari.util.Diag
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal class EchTarget(val ech: ByteArray, val addresses: List<InetAddress>)

/** DoH（RFC 8484 二进制格式）：取 HTTPS 记录里的 ech= 与 A / AAAA 地址 */
internal object EchDns {
    /** 国内直连不通时换成自己可用的 DoH */
    private const val DOH = "https://cloudflare-dns.com/dns-query"
    private const val TTL_MS = 5 * 60_000L
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()

    private class Entry(val target: EchTarget?, val at: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    fun forget(host: String) { cache.remove(host) }

    /** null = 该站没有发布 ECH，或查询失败（失败不缓存） */
    fun lookup(host: String): EchTarget? {
        cache[host]?.let { if (System.currentTimeMillis() - it.at < TTL_MS) return it.target }
        return runCatching {
            val ech = query(host, 65).firstNotNullOfOrNull(::parseEch)
            val target = ech?.let { e ->
                val ips = (query(host, 1) + runCatching { query(host, 28) }.getOrDefault(emptyList()))
                    .map { InetAddress.getByAddress(it) }
                ips.takeIf { it.isNotEmpty() }?.let { EchTarget(e, it) }
            }
            cache[host] = Entry(target, System.currentTimeMillis())
            target
        }.onFailure { Diag.log("ech doh $host failed: ${it.message}") }.getOrNull()
    }

    /** 返回指定类型记录的 RDATA */
    private fun query(host: String, type: Int): List<ByteArray> {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeShort(0); writeShort(0x0100); writeShort(1); writeShort(0); writeShort(0); writeShort(0)
            host.trimEnd('.').split('.').forEach { writeByte(it.length); writeBytes(it) }
            writeByte(0); writeShort(type); writeShort(1)
        }
        val body = out.toByteArray().toRequestBody("application/dns-message".toMediaType())
        val request = Request.Builder().url(DOH).header("Accept", "application/dns-message").post(body).build()
        val bytes = client.newCall(request).execute().use {
            check(it.isSuccessful) { "HTTP ${it.code}" }
            it.body.bytes()
        }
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

    private fun skipName(b: ByteBuffer) {
        while (true) {
            val len = b.get().toInt() and 0xFF
            if (len == 0) return
            if (len >= 0xC0) { b.get(); return }
            b.position(b.position() + len)
        }
    }

    /** SVCB RDATA：priority、target、若干 (key, len, value)；key 5 即 ECHConfigList */
    private fun parseEch(data: ByteArray): ByteArray? {
        val b = ByteBuffer.wrap(data)
        if (b.short.toInt() == 0) return null // AliasMode
        skipName(b)
        while (b.remaining() >= 4) {
            val key = b.short.toInt() and 0xFFFF
            val value = ByteArray(b.short.toInt() and 0xFFFF).also { b.get(it) }
            if (key == 5) return value
        }
        return null
    }
}
