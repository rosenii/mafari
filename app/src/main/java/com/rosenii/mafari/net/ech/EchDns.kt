/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import com.rosenii.mafari.util.Diag
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

internal class EchTarget(val ech: ByteArray, val addresses: List<InetAddress>)

/** DoH（RFC 8484 二进制格式）：取 HTTPS 记录里的 ech= 与 A / AAAA 地址 */
internal object EchDns {
    private const val TTL_MS = 5 * 60_000L

    private class Entry(val target: EchTarget?, val at: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    fun forget(host: String) { cache.remove(host) }
    fun clear() = cache.clear()

    private fun query(host: String, type: Int) = SecureDns.query(SecureDns.echUrl(), host, type)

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

    /** SVCB RDATA：priority、target、若干 (key, len, value)；key 5 即 ECHConfigList */
    private fun parseEch(data: ByteArray): ByteArray? {
        val b = ByteBuffer.wrap(data)
        if (b.short.toInt() == 0) return null // AliasMode
        SecureDns.skipName(b)
        while (b.remaining() >= 4) {
            val key = b.short.toInt() and 0xFFFF
            val value = ByteArray(b.short.toInt() and 0xFFFF).also { b.get(it) }
            if (key == 5) return value
        }
        return null
    }
}
