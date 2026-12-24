/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import android.annotation.SuppressLint
import android.net.DnsResolver
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import com.rosenii.mafari.util.Diag
import java.io.IOException
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class EchTarget(val ech: ByteArray, val addresses: List<InetAddress>)

/** 取 HTTPS 记录里的 ech= 与 A / AAAA 地址；DNS 来源跟随「安全 DNS」设置 */
internal object EchDns {
    private const val FRESH_MS = 5 * 60_000L
    private const val STALE_MS = 60 * 60_000L
    /** 查询失败的短期记忆：避免每次打开页面都重新等一遍超时 */
    private const val FAIL_MS = 30_000L
    private const val HTTPS_TYPE = 65
    private const val SYSTEM_TIMEOUT_S = 5L

    private class Entry(val target: EchTarget?, val at: Long, val failed: Boolean = false)
    private val cache = ConcurrentHashMap<String, Entry>()
    /** 同一域名并发查询只发一次（页面的一批子资源会同时到达） */
    private val inFlight = ConcurrentHashMap<String, FutureTask<EchTarget?>>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "ech-dns").apply { isDaemon = true } }

    fun forget(host: String) { cache.remove(host) }
    fun clear() = cache.clear()

    /**
     * null = 该站没有发布 ECH，或查询失败。过期不久的结果先用着，后台刷新。
     * [required]：调用方拿不到结果就会拦截页面（域名列表模式），不使用失败记忆，每次都重新查。
     */
    fun lookup(host: String, required: Boolean = false): EchTarget? {
        val entry = cache[host]
        if (entry != null) {
            val age = System.currentTimeMillis() - entry.at
            if (entry.failed) {
                if (!required && age < FAIL_MS) return null
            } else {
                if (age < FRESH_MS) return entry.target
                if (age < STALE_MS) {
                    val (task, created) = task(host, false)
                    if (created) pool.execute(task)
                    return entry.target
                }
            }
        }
        val (task, created) = task(host, required)
        if (created) task.run()
        return runCatching { task.get() }.getOrNull()
    }

    private fun task(host: String, required: Boolean): Pair<FutureTask<EchTarget?>, Boolean> {
        lateinit var created: FutureTask<EchTarget?>
        created = FutureTask {
            try {
                fetch(host, required)
            } finally {
                inFlight.remove(host, created)
            }
        }
        val running = inFlight.putIfAbsent(host, created)
        return if (running != null) running to false else created to true
    }

    private fun fetch(host: String, required: Boolean): EchTarget? = runCatching {
        val url = SecureDns.echUrl()
        // DoH 刚刚连不上：「优先」模式下先直接用系统 DNS，不再逐个域名等超时
        val skipped = url != null && !required && SecureDns.cooling()
        var fellBack = skipped
        val target = if (url == null || skipped) {
            fetchSystem(host)
        } else {
            runCatching { fetchDoh(url, host) }.getOrElse {
                if (SecureDns.strict) throw it
                if (it.isTransportError()) SecureDns.markFailed()
                fellBack = true
                Diag.log("ech doh $host failed, use system dns: ${it.message}")
                fetchSystem(host)
            }
        }
        // 回退到系统 DNS 得到的「没有 ECH」不可靠，只短期记住
        cache[host] = Entry(target, System.currentTimeMillis(), failed = target == null && fellBack)
        target
    }.onFailure {
        // 后台刷新失败时保留还能用的旧结果
        val now = System.currentTimeMillis()
        val old = cache[host]
        if (old?.target == null || now - old.at >= STALE_MS) cache[host] = Entry(null, now, failed = true)
        Diag.log("ech dns $host failed: ${it.message}")
    }.getOrNull()

    /** 网络层错误（超时、连不上）；并行查询的异常会包一层 ExecutionException */
    private fun Throwable.isTransportError() = this is IOException || cause is IOException

    /** HTTPS / A / AAAA 三条并行查；没有 ECH 时不等地址结果 */
    private fun fetchDoh(url: String, host: String): EchTarget? {
        val v4 = pool.submit(Callable { SecureDns.query(url, host, 1) })
        val v6 = pool.submit(Callable { runCatching { SecureDns.query(url, host, 28) }.getOrDefault(emptyList()) })
        val ech = SecureDns.query(url, host, HTTPS_TYPE).firstNotNullOfOrNull(::parseEch) ?: return null
        val ips = (v4.get() + v6.get()).map { InetAddress.getByAddress(it) }
        return if (ips.isEmpty()) null else EchTarget(ech, ips)
    }

    /** 系统 DNS。查 HTTPS 记录需要 Android 10 起的 DnsResolver */
    private fun fetchSystem(host: String): EchTarget? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw IOException("system DNS cannot query HTTPS records below Android 10")
        }
        val ech = SecureDns.parseAnswers(systemHttpsRecord(host), HTTPS_TYPE)
            .firstNotNullOfOrNull(::parseEch) ?: return null
        return EchTarget(ech, InetAddress.getAllByName(host).toList())
    }

    /** 返回原始应答报文。阻塞调用，只能在后台线程用 */
    @RequiresApi(Build.VERSION_CODES.Q)
    @SuppressLint("WrongConstant") // nsType 的注解只列了 A / AAAA，HTTPS(65) 可以照常查
    private fun systemHttpsRecord(host: String): ByteArray {
        val result = CompletableFuture<ByteArray>()
        val cancel = CancellationSignal()
        DnsResolver.getInstance().rawQuery(
            null, host, DnsResolver.CLASS_IN, HTTPS_TYPE, DnsResolver.FLAG_EMPTY,
            { it.run() }, cancel,
            object : DnsResolver.Callback<ByteArray> {
                override fun onAnswer(answer: ByteArray, rcode: Int) {
                    result.complete(answer)
                }
                override fun onError(error: DnsResolver.DnsException) {
                    result.completeExceptionally(error)
                }
            },
        )
        return try {
            result.get(SYSTEM_TIMEOUT_S, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            cancel.cancel()
            throw IOException("system DNS timeout")
        }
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
