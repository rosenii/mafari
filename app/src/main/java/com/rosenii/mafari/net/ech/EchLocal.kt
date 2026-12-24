/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.rosenii.mafari.util.Diag
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * 全局模式：每个站点用自己的本地来源 http://<域名>.localhost:PORT（Chromium 固定解析到回环地址），
 * 本服务收到明文请求后用 Conscrypt + ECH 转发。端口固定，否则网站存储会随来源一起丢失。
 */
object EchLocal {
    private const val PORT = 18443
    private const val SUFFIX = ".localhost:$PORT"
    private val localOrigin = Regex("http://([a-z0-9.-]+)\\.localhost:$PORT", RegexOption.IGNORE_CASE)
    private val hopHeaders = setOf("host", "connection", "accept-encoding", "content-length", "transfer-encoding", "keep-alive", "proxy-connection")

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "ech-local").apply { isDaemon = true } }
    @Volatile private var server: ServerSocket? = null

    /** 本地来源换回真实网址；其他网址原样返回。地址栏、历史、书签等一律用换算后的值 */
    fun toReal(url: String?): String? = url?.let { localOrigin.replaceFirstAt(it) }
    private fun Regex.replaceFirstAt(url: String): String =
        matchAt(url, 0)?.let { "https://${it.groupValues[1]}" + url.substring(it.range.last + 1) } ?: url

    fun isLocal(url: String) = localOrigin.matchAt(url, 0) != null

    /** 给去广告等按域名判断的逻辑看真实网址 */
    fun realRequest(request: WebResourceRequest): WebResourceRequest {
        val raw = request.url.toString()
        if (!isLocal(raw)) return request
        val real = Uri.parse(toReal(raw)!!)
        return object : WebResourceRequest by request {
            override fun getUrl(): Uri = real
        }
    }

    /** 主框架要访问有 ECH 的 https 站点时，换到它的本地来源（shouldInterceptRequest，IO 线程） */
    fun redirectMainFrame(request: WebResourceRequest): WebResourceResponse? {
        if (server == null || !request.isForMainFrame || request.method != "GET") return null
        val url = request.url
        if (url.scheme != "https" || (url.port != -1 && url.port != 443)) return null
        val host = url.host?.lowercase() ?: return null
        if (EchDns.lookup(host) == null) return null
        val target = url.buildUpon().scheme("http").encodedAuthority(host + SUFFIX).build().toString()
        val quoted = org.json.JSONObject.quote(target).replace("<", "\\u003c")
        val html = "<meta charset=utf-8><script>location.replace($quoted)</script>"
        return WebResourceResponse("text/html", "utf-8", html.byteInputStream())
    }

    @Synchronized
    fun setRunning(run: Boolean) {
        if (!run) {
            server?.close()
            server = null
            return
        }
        if (server != null) return
        val socket = ServerSocket(PORT, 64, InetAddress.getByName("127.0.0.1"))
        server = socket
        pool.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                pool.execute {
                    runCatching { client.use(::handle) }.onFailure { Diag.log("ech local: ${it.message}") }
                }
            }
        }
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    EchDns.lookup(hostname)?.addresses ?: throw UnknownHostException(hostname)
            })
            .sslSocketFactory(EchFactory, EchProxy.systemTrust)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .followRedirects(false)
            .followSslRedirects(false)
            .readTimeout(0, TimeUnit.SECONDS)
            // 不设读超时时，靠 PING 发现并丢弃已失效的 HTTP/2 连接（如切换网络后）
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    /** OkHttp 在已连好的 TCP 上叠 TLS 时，换成带 ECH 的 Conscrypt 套接字 */
    private object EchFactory : SSLSocketFactory() {
        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
            val target = EchDns.lookup(host) ?: throw IOException("no ECH config for $host")
            // 握手在这里就完成了，ALPN 必须此时给全，OkHttp 之后再设置已经不起作用
            return try {
                EchProxy.echSocket(s, host, port, target.ech, arrayOf("h2", "http/1.1"))
            } catch (e: IOException) {
                EchDns.forget(host) // ECH 密钥可能已轮换，下次重新查
                throw e
            }
        }
        private fun unsupported(): Nothing = throw IOException("unsupported")
        override fun getDefaultCipherSuites() = (SSLSocketFactory.getDefault() as SSLSocketFactory).defaultCipherSuites
        override fun getSupportedCipherSuites() = (SSLSocketFactory.getDefault() as SSLSocketFactory).supportedCipherSuites
        override fun createSocket(host: String, port: Int): Socket = unsupported()
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = unsupported()
        override fun createSocket(host: InetAddress, port: Int): Socket = unsupported()
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = unsupported()
    }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || line.length > 32_768) throw IOException("bad request")
            if (c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
    }

    private fun site(host: String) = runCatching { "https://$host/".toHttpUrl().topPrivateDomain() }.getOrNull() ?: host

    /** 一条本地连接上连续处理多个请求（keep-alive） */
    private fun handle(socket: Socket) {
        socket.soTimeout = 30_000
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream(), 16 * 1024)
        while (true) {
            // 空闲超时或对端关闭：正常结束
            input.mark(1)
            if (runCatching { input.read() }.getOrDefault(-1) < 0) return
            input.reset()
            val keep = serve(socket, input, output)
            output.flush()
            if (!keep) return
        }
    }

    /** 返回 false 表示这条连接不能再用 */
    private fun serve(socket: Socket, input: BufferedInputStream, output: OutputStream): Boolean {
        val (method, path) = readLine(input).split(' ').also { if (it.size < 3) throw IOException("bad request") }
        val headers = generateSequence { readLine(input).ifEmpty { null } }.take(200)
            .map { it.substringBefore(':') to it.substringAfter(':').trim() }.toList()
        fun header(name: String) = headers.firstOrNull { it.first.equals(name, true) }?.second

        val authority = header("Host").orEmpty().lowercase()
        if (!authority.endsWith(SUFFIX) || !path.startsWith("/")) return reply(output, "400 Bad Request").let { false }
        val host = authority.removeSuffix(SUFFIX)
        // 没有 ECH 的站点（比如改写到的子域名）：让 WebView 自己直连
        if (EchDns.lookup(host) == null) return reply(output, "307 Temporary Redirect", "Location: https://$host$path\r\nCache-Control: private, max-age=60\r\n").let { false }
        if (header("Upgrade").equals("websocket", true)) return webSocket(socket, input, host, "$method $path HTTP/1.1", headers).let { false }
        if (header("Transfer-Encoding") != null) return reply(output, "411 Length Required").let { false }

        val length = header("Content-Length")?.toLongOrNull() ?: 0L
        var unread = if (method == "GET" || method == "HEAD") 0L else length
        val body = if (method == "GET" || method == "HEAD") null else object : RequestBody() {
            override fun contentType() = null
            override fun contentLength() = length
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                val buffer = ByteArray(16 * 1024)
                var left = length
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n < 0) throw IOException("body truncated")
                    sink.write(buffer, 0, n)
                    left -= n
                    unread = left
                }
            }
        }
        // 所有 *.com.localhost 在浏览器看来是同站，SameSite 失效：跨站子请求不带 Cookie
        val from = toReal(header("Origin")?.takeIf { it != "null" } ?: header("Referer"))
            ?.let { runCatching { Uri.parse(it).host }.getOrNull() }
        val navigation = (method == "GET" || method == "HEAD") && header("Sec-Fetch-Mode") == "navigate"
        val crossSite = from != null && site(from) != site(host) && !navigation

        val request = Request.Builder().url("https://$host$path").method(method, body)
        for ((name, value) in headers) {
            val key = name.lowercase()
            if (key in hopHeaders || (crossSite && key == "cookie")) continue
            val v = if (key == "origin" || key == "referer") localOrigin.replace(value) { "https://${it.groupValues[1]}" } else value
            runCatching { request.addHeader(name, v) }
        }
        val keep = !header("Connection").equals("close", true)
        client.newCall(request.build()).execute().use { respond(output, method, host, it, keep) }
        // 请求体没读完（如服务器提前应答）就不能复用
        return keep && unread == 0L && (body != null || length == 0L)
    }

    private fun reply(output: OutputStream, status: String, extra: String = "") {
        output.write("HTTP/1.1 $status\r\n${extra}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
    }

    private fun respond(output: OutputStream, method: String, host: String, response: Response, keep: Boolean) {
        val site = Regex.escape(site(host))
        val names = "((?:[a-z0-9-]+\\.)*$site)(?=[/\"'?#\\\\\\s)]|$)"
        val absolute = Regex("https://$names", RegexOption.IGNORE_CASE)
        val relative = Regex("([\"'(=])//$names", RegexOption.IGNORE_CASE)
        val domain = site(host)
        // 大多数脚本 / 样式不含本站绝对网址，先做字符串查找，省掉两遍正则
        fun rewrite(text: String) = if (!text.contains(domain, ignoreCase = true)) text else
            relative.replace(absolute.replace(text) { "http://${it.groupValues[1]}$SUFFIX" }) {
                "${it.groupValues[1]}//${it.groupValues[2]}$SUFFIX"
            }

        val type = response.header("Content-Type").orEmpty().lowercase()
        val html = "text/html" in type
        val textual = html || "text/css" in type || "javascript" in type
        val hasBody = method != "HEAD" && response.code != 204 && response.code != 304
        val head = StringBuilder("HTTP/1.1 ${response.code} ${response.message.ifEmpty { "OK" }}\r\n")
        for ((name, value) in response.headers) {
            val v = when (name.lowercase()) {
                "connection", "keep-alive", "transfer-encoding", "content-length",
                "strict-transport-security", "alt-svc" -> continue
                "location" -> localize(value, host)
                "set-cookie" -> value.replace(Regex("(?i)(;\\s*domain=)\\.?([^;]+)")) { "${it.groupValues[1]}${it.groupValues[2].trim()}.localhost" }
                "content-security-policy", "content-security-policy-report-only" ->
                    rewrite(value.replace(Regex("(?i)(upgrade-insecure-requests|block-all-mixed-content)"), ""))
                "access-control-allow-origin" ->
                    if (value.startsWith("https://")) "http://" + value.removePrefix("https://") + SUFFIX else value
                else -> value
            }
            head.append(name).append(": ").append(v).append("\r\n")
        }
        // 文本边下载边改写，长度事先未知，用分块传输
        val length = if (textual) -1L else response.body.contentLength()
        val chunked = hasBody && length < 0
        if (chunked) head.append("Transfer-Encoding: chunked\r\n")
        else if (hasBody) head.append("Content-Length: ").append(length).append("\r\n")
        head.append("Connection: ").append(if (keep) "keep-alive" else "close").append("\r\n\r\n")
        output.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        if (!hasBody) return
        if (textual) {
            val integrity = Regex("\\sintegrity=([\"'])[^\"']*\\1")
            val schemeless = Regex("((?:src|href|action)=[\"'])//(?![^/\"']*\\.localhost)")
            TextChunks.forEach(response.body.byteStream(), if (html) TextChunks.HTML else TextChunks.CODE) { piece ->
                var text = rewrite(piece)
                if (html) text = text.replace(integrity, "").replace(schemeless, "$1https://")
                // ISO-8859-1 往返保持字节不变（替换内容全是 ASCII），GBK 页面也不会乱码
                val bytes = text.toByteArray(Charsets.ISO_8859_1)
                if (bytes.isNotEmpty()) {
                    output.write("${Integer.toHexString(bytes.size)}\r\n".toByteArray())
                    output.write(bytes)
                    output.write("\r\n".toByteArray())
                    output.flush()
                }
            }
            output.write("0\r\n\r\n".toByteArray())
        } else {
            val source = response.body.byteStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = source.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                if (chunked) output.write("${Integer.toHexString(n)}\r\n".toByteArray())
                output.write(buffer, 0, n)
                if (chunked) output.write("\r\n".toByteArray())
                output.flush() // SSE 等流式响应
            }
            if (chunked) output.write("0\r\n\r\n".toByteArray())
        }
        output.flush()
    }

    private fun localize(location: String, host: String): String {
        val url = "https://$host/".toHttpUrl().resolve(location) ?: return location
        if (!location.startsWith("http") && !location.startsWith("//")) return location
        return if (url.isHttps && url.port == 443 && EchDns.lookup(url.host) != null) {
            url.toString().replaceFirst("https://${url.host}", "http://${url.host}$SUFFIX")
        } else {
            url.toString()
        }
    }

    private fun webSocket(socket: Socket, input: InputStream, host: String, line: String, headers: List<Pair<String, String>>) {
        val target = EchDns.lookup(host) ?: return
        val upstream: SSLSocket = EchProxy.connectEch(host, target)
        upstream.use { up ->
            val head = StringBuilder(line).append("\r\nHost: ").append(host).append("\r\n")
            for ((name, value) in headers) {
                if (name.equals("Host", true)) continue
                head.append(name).append(": ")
                    .append(localOrigin.replace(value) { "https://${it.groupValues[1]}" }).append("\r\n")
            }
            up.getOutputStream().write(head.append("\r\n").toString().toByteArray(Charsets.ISO_8859_1))
            up.soTimeout = 0
            socket.soTimeout = 0
            pool.execute {
                runCatching { input.copyTo(up.getOutputStream()) }
                runCatching { up.close() }
            }
            up.getInputStream().copyTo(socket.getOutputStream())
        }
    }
}
