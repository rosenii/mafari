/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import com.rosenii.mafari.util.Diag
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

internal class EchTarget(val ech: ByteArray, val addresses: List<InetAddress>)

/** DoH（RFC 8484 二进制格式）：取 HTTPS 记录里的 ech= 与 A / AAAA 地址 */
internal object EchDns {
    private const val FRESH_MS = 5 * 60_000L
    private const val STALE_MS = 60 * 60_000L

    private class Entry(val target: EchTarget?, val at: Long)
    private val cache = ConcurrentHashMap<String, Entry>()
    /** 同一域名并发查询只发一次（页面的一批子资源会同时到达） */
    private val inFlight = ConcurrentHashMap<String, FutureTask<EchTarget?>>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "ech-dns").apply { isDaemon = true } }

    fun forget(host: String) { cache.remove(host) }
    fun clear() = cache.clear()

    private fun query(host: String, type: Int) = SecureDns.query(SecureDns.echUrl(), host, type)

    /** null = 该站没有发布 ECH，或查询失败（失败不缓存）。过期不久的结果先用着，后台刷新 */
    fun lookup(host: String): EchTarget? {
        val entry = cache[host]
        if (entry != null) {
            val age = System.currentTimeMillis() - entry.at
            if (age < FRESH_MS) return entry.target
            if (age < STALE_MS) {
                val (task, created) = task(host)
                if (created) pool.execute(task)
                return entry.target
            }
        }
        val (task, created) = task(host)
        if (created) task.run()
        return runCatching { task.get() }.getOrNull()
    }

    private fun task(host: String): Pair<FutureTask<EchTarget?>, Boolean> {
        lateinit var created: FutureTask<EchTarget?>
        created = FutureTask {
            try {
                fetch(host)
            } finally {
                inFlight.remove(host, created)
            }
        }
        val running = inFlight.putIfAbsent(host, created)
        return if (running != null) running to false else created to true
    }

    /** HTTPS / A / AAAA 三条并行查；没有 ECH 时不等地址结果 */
    private fun fetch(host: String): EchTarget? = runCatching {
        val v4 = pool.submit(Callable { query(host, 1) })
        val v6 = pool.submit(Callable { runCatching { query(host, 28) }.getOrDefault(emptyList()) })
        val ech = query(host, 65).firstNotNullOfOrNull(::parseEch)
        val target = ech?.let { e ->
            val ips = (v4.get() + v6.get()).map { InetAddress.getByAddress(it) }
            ips.takeIf { it.isNotEmpty() }?.let { EchTarget(e, it) }
        }
        cache[host] = Entry(target, System.currentTimeMillis())
        target
    }.onFailure { Diag.log("ech doh $host failed: ${it.message}") }.getOrNull()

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
