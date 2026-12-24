/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import android.content.Context
import android.net.http.SslError
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.rosenii.mafari.util.Diag
import com.rosenii.mafari.util.SafeRegex
import org.conscrypt.Conscrypt
import org.conscrypt.DomainEncryptionMode
import org.conscrypt.NetworkSecurityPolicy
import org.conscrypt.metrics.CertificateTransparencyVerificationReason
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * WebView 的 ECH 本地代理（仅 https / wss 走代理）。
 * 列表里的站点：本地终结 WebView 的 TLS，再用 Conscrypt + ECH 连服务器，两端原样对拷字节；
 * 其余站点：普通 CONNECT 隧道，不解密。
 * 不需要安装证书：WebView 的证书错误回调里只放行本机 CA 签发、且在列表里的主机（[accepts]）。
 */
object EchProxy {
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "ech-proxy").apply { isDaemon = true } }
    private val conscrypt by lazy { Conscrypt.newProvider() } // 不注册为全局 Provider
    @Volatile private var server: ServerSocket? = null
    private val serverContexts = ConcurrentHashMap<String, SSLContext>()

    private fun prefs(context: Context) = context.getSharedPreferences("ech", Context.MODE_PRIVATE)
    fun isEnabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun isSupported() = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("enabled", enabled).apply()
        sync(context)
    }

    @Volatile private var rules: List<Regex>? = null

    fun isGlobal(context: Context) = prefs(context).getBoolean("global", false)
    fun setGlobal(context: Context, global: Boolean) {
        prefs(context).edit().putBoolean("global", global).apply()
        sync(context)
    }

    fun domains(context: Context): String = prefs(context).getString("domains", "").orEmpty()

    /** 保存列表；返回第一条写错（或回溯风险过高）的正则，null = 已保存 */
    fun setDomains(context: Context, text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.firstOrNull { compile(it) == null }?.let { return it }
        prefs(context).edit().putString("domains", lines.joinToString("\n")).apply()
        rules = null
        sync(context)
        return null
    }

    /** 纯域名匹配自身和子域名；其余按正则匹配完整主机名 */
    private fun compile(line: String): Regex? {
        val pattern = if (line.matches(Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+"))) {
            "(?:.*\\.)?" + Regex.escape(line)
        } else {
            line.takeIf { SafeRegex.isSafe(it) } ?: return null
        }
        return runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
    }

    private fun matches(context: Context, host: String): Boolean {
        val list = rules ?: domains(context).lines().filter { it.isNotBlank() }.mapNotNull(::compile).also { rules = it }
        return host.length <= 253 && list.any { it.matches(host) }
    }

    /** WebView 证书错误是否来自本代理：仅「不受信任」这一种错误 + 列表内主机 + 本机 CA 签发 */
    fun accepts(context: Context, host: String, errorMask: Int, certDer: ByteArray): Boolean =
        server != null && errorMask == (1 shl SslError.SSL_UNTRUSTED) &&
            matches(context, host.lowercase()) && EchCerts.isIssuedByUs(context, certDer)

    @Synchronized
    fun sync(context: Context) {
        val app = context.applicationContext
        runCatching { EchLocal.setRunning(isEnabled(app) && isGlobal(app)) }
            .onFailure { Diag.log("ech local start failed: ${it.message}") }
        if (!isSupported()) return
        val executor = ContextCompat.getMainExecutor(app)
        if (isEnabled(app) && !isGlobal(app) && domains(app).isNotEmpty()) {
            val socket = server ?: ServerSocket(0, 64, InetAddress.getByName("127.0.0.1")).also { s ->
                server = s
                pool.execute {
                    while (!s.isClosed) {
                        val client = runCatching { s.accept() }.getOrNull() ?: continue
                        pool.execute { handle(app, client) }
                    }
                }
            }
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:${socket.localPort}", ProxyConfig.MATCH_HTTPS)
                .build()
            ProxyController.getInstance().setProxyOverride(config, executor) { Diag.log("ech proxy on") }
        } else if (server != null) {
            ProxyController.getInstance().clearProxyOverride(executor) { Diag.log("ech proxy off") }
            server?.close()
            server = null
        }
    }

    private fun handle(context: Context, client: Socket) {
        var upstream: Socket? = null
        var local: Socket = client
        var established = false
        try {
            client.soTimeout = 15_000
            val head = readHead(client).split(' ')
            if (head.size < 2 || head[0] != "CONNECT") throw IOException("not CONNECT")
            val host = head[1].substringBeforeLast(':').removeSurrounding("[", "]").lowercase()
            val port = head[1].substringAfterLast(':').toInt()
            val isName = ':' !in host && host.any { it.isLetter() }
            val listed = port == 443 && isName && matches(context, host)
            // 列表里的站点查不到 ECH 就拦截，不退回明文 SNI
            val target = if (listed) EchDns.lookup(host) ?: throw IOException("no ECH config for $host") else null

            // 先连上游再回 200：ECH 失败就让页面报错，绝不回落到明文 SNI
            upstream = if (target != null) connectEch(host, target) else Socket().apply { connect(InetSocketAddress(host, port), 10_000) }
            client.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
            established = true
            if (target != null) local = acceptTls(context, client, host)

            client.soTimeout = 0
            upstream.soTimeout = 0
            val up = upstream
            val down = local
            pool.execute { pipe(up, down) }
            pipe(down, up)
        } catch (e: Exception) {
            Diag.log("ech proxy: ${e.javaClass.simpleName} ${e.message}")
            if (!established) runCatching { client.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray()) }
            runCatching { local.close() }
            runCatching { upstream?.close() }
        }
    }

    private fun pipe(from: Socket, to: Socket) {
        runCatching {
            val input = from.getInputStream()
            val output = to.getOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                output.write(buffer, 0, n)
                output.flush()
            }
        }
        runCatching { from.close() }
        runCatching { to.close() }
    }

    private fun readHead(socket: Socket): String {
        val input = socket.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read()
            if (c < 0 || head.length > 8192) throw IOException("bad request")
            head.append(c.toChar())
        }
        return head.lineSequence().first()
    }

    internal fun echSocket(raw: Socket, host: String, port: Int, ech: ByteArray): SSLSocket {
        val context = SSLContext.getInstance("TLS", conscrypt)
        context.init(null, arrayOf(PolicyTrustManager(systemTrust)), null)
        val socket = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
        Conscrypt.setEchConfigList(socket, ech)
        Conscrypt.setApplicationProtocols(socket, arrayOf("http/1.1"))
        socket.startHandshake()
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, socket.session)) {
            throw IOException("certificate does not match $host")
        }
        return socket
    }

    internal fun connectEch(host: String, target: EchTarget): SSLSocket {
        var last: Exception = IOException("no address")
        for (address in target.addresses.take(4)) {
            val raw = Socket()
            try {
                raw.connect(InetSocketAddress(address, 443), 8_000)
                raw.soTimeout = 15_000
                val socket = echSocket(raw, host, 443, target.ech)
                return socket
            } catch (e: Exception) {
                last = e
                runCatching { raw.close() }
            }
        }
        EchDns.forget(host) // ECH 密钥可能已轮换，下次重新查
        throw last
    }

    private fun acceptTls(context: Context, client: Socket, host: String): SSLSocket {
        val ssl = serverContexts.getOrPut(host) {
            val (pair, chain) = EchCerts.leaf(context, host)
            val keys = KeyStore.getInstance("PKCS12").apply {
                load(null)
                setKeyEntry("leaf", pair.private, CharArray(0), chain)
            }
            val factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            factory.init(keys, CharArray(0))
            SSLContext.getInstance("TLS", conscrypt).apply { init(factory.keyManagers, null, null) }
        }
        val socket = ssl.socketFactory.createSocket(client, host, client.port, true) as SSLSocket
        socket.useClientMode = false
        Conscrypt.setApplicationProtocols(socket, arrayOf("http/1.1"))
        socket.startHandshake()
        return socket
    }

    /** 上游只信系统根证书（不含用户证书，包括本机 CA） */
    internal val systemTrust: X509TrustManager by lazy {
        val all = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        val system = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
        all.aliases().toList().filter { it.startsWith("system:") }
            .forEach { system.setCertificateEntry(it, all.getCertificate(it)) }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(system)
        factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Conscrypt 通过反射读取 getNetworkSecurityPolicy()，据此强制 ECH */
    class PolicyTrustManager(private val delegate: X509TrustManager) : X509TrustManager {
        fun getNetworkSecurityPolicy(): NetworkSecurityPolicy = object : NetworkSecurityPolicy {
            override fun isCertificateTransparencyVerificationRequired(hostname: String) = false
            override fun getCertificateTransparencyVerificationReason(hostname: String) =
                CertificateTransparencyVerificationReason.UNKNOWN
            override fun getDomainEncryptionMode(hostname: String) = DomainEncryptionMode.REQUIRED
        }
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            delegate.checkClientTrusted(chain, authType)
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
            delegate.checkServerTrusted(chain, authType)
        override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
    }
}
