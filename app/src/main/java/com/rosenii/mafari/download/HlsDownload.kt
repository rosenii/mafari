/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.download

import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * App 端的 m3u8（HLS）下载：取清单 → 主清单选最高码率 → 并行下载分片（AES-128 解密）→ 按序合并成一个文件。
 * 跑在内置下载器的任务里（前台服务），所以离开页面 / 切后台 / 关掉悬浮播放器都不影响。
 *
 * - 续传：分片按序号落盘（filesDir/downloads/<id>/hls/N.seg），失败 / 暂停后重进只补缺的分片；清单分片数变了就清空重来。
 * - 输出：fMP4（带 EXT-X-MAP）直接拼成 .mp4；TS 分片拼成 .ts 后，按设置用系统 MediaMuxer 转封装成 .mp4（不重新编码，编码不支持时保留 .ts）。
 * - 不支持：SAMPLE-AES / 其它加密、EXT-X-BYTERANGE 分片（直接报错，不会下出坏文件）。
 */
internal object HlsDownload {
    /** 任务的 mime 用它标记「这是 HLS 任务」；合并完成后会换成真实的 video/xxx */
    const val MIME_MARK = "application/x-mpegURL"

    private const val PARALLEL = 6
    private const val SEG_RETRY = 3
    /** 一轮下完后，对仍缺的分片再补几轮（网络抖动 / CDN 偶发失败不用整个任务重来） */
    private const val FINAL_ROUNDS = 2
    /** 一轮里累计失败这么多片就不再派新活，直接收尾（防止 403 / 链接过期时把所有分片都耗一遍重试） */
    private const val MAX_FAIL_PER_ROUND = 24

    fun isHls(task: DownloadTask): Boolean = task.mime.equals(MIME_MARK, ignoreCase = true)

    private class Seg(val index: Int, val url: String, val keyUrl: String?, val iv: ByteArray?)
    private class Playlist(val segs: List<Seg>, val mapUrl: String?)
    /** 一次要下载的分片：属于视频轨还是音频轨由 [dir] 区分（两条轨的分片序号各自从 0 起） */
    private class Job(val seg: Seg, val dir: File, val stripTs: Boolean)
    private class Variant(
        val url: String, val audioGroup: String?, val bw: Long, val codecs: String,
        val width: Int, val height: Int, val fps: Int,
    ) {
        /** 用户选的画质靠它在（可能重新取回的）主清单里认出同一条流 */
        val key: String get() = variantKey(bw, width, height, fps, codecs)
    }

    /** 画质弹窗里的一项（HlsQualityPicker 用） */
    internal data class Option(
        val key: String, val width: Int, val height: Int, val fps: Int, val bandwidth: Long,
        /** H.264 / H.265 / VP9 / AV1 … */
        val codec: String,
        /** 系统 MediaMuxer 封不进 MP4 的编码：音视频要走自写的 box 合并 */
        val boxMerge: Boolean,
    )

    /** 选画质后，把所选流的 key 挂在任务地址的 fragment 上（HTTP 请求不会带 fragment；随任务落库，重试 / 重启后仍然生效） */
    private const val VARIANT_MARK = "#mafari-hls="

    private fun variantKey(bw: Long, w: Int, h: Int, fps: Int, codecs: String) = "$bw|${w}x$h|$fps|$codecs"

    fun withVariant(url: String, key: String?): String =
        if (key.isNullOrEmpty()) url else url.substringBefore(VARIANT_MARK) + VARIANT_MARK + java.net.URLEncoder.encode(key, "UTF-8")

    /** CODECS 里的视频编码（第一个不是音频的那项） */
    private fun videoCodecOf(codecs: String): String? =
        codecs.lowercase().split(',').map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("mp4a") && !it.startsWith("opus") && !it.startsWith("ec-3") && !it.startsWith("ac-3") && !it.startsWith("flac") && !it.startsWith("vorbis") }

    private fun codecLabel(c: String?): String = when {
        c == null -> "?"
        c.startsWith("avc") -> "H.264"
        c.startsWith("hvc1") || c.startsWith("hev1") -> "H.265"
        c.startsWith("vp09") || c.startsWith("vp9") -> "VP9"
        c.startsWith("av01") -> "AV1"
        else -> c.substringBefore('.').uppercase()
    }

    /** 不是 H.264 / H.265（也不是「清单没写」）：系统 MediaMuxer 的 MP4 容器不保证封得进去 */
    private fun needsBoxMerge(codecs: String): Boolean {
        val c = videoCodecOf(codecs) ?: return false
        return !(c.startsWith("avc") || c.startsWith("hvc1") || c.startsWith("hev1"))
    }

    // ───────────────────────── 清单解析 ─────────────────────────

    private val ATTR = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")

    private fun attrs(s: String): Map<String, String> {
        val m = HashMap<String, String>()
        ATTR.findAll(s).forEach { m[it.groupValues[1]] = it.groupValues[2].trim().trim('"') }
        return m
    }

    private fun resolve(base: String, ref: String): String = URL(URL(base), ref).toString()

    private fun hexIv(s: String): ByteArray {
        val h = s.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
        return ByteArray(16) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun seqIv(seq: Long): ByteArray {
        val iv = ByteArray(16)
        for (i in 0 until 8) iv[15 - i] = (seq shr (8 * i)).toByte()
        return iv
    }

    private fun parseVariants(base: String, text: String): List<Variant> {
        val lines = text.lines().map { it.trim() }
        val out = ArrayList<Variant>()
        for (i in lines.indices) {
            if (!lines[i].startsWith("#EXT-X-STREAM-INF:")) continue
            val a = attrs(lines[i].substringAfter(':'))
            val uri = (i + 1 until lines.size).map { lines[it] }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            val res = a["RESOLUTION"]?.lowercase()?.split('x')
            val fps = a["FRAME-RATE"]?.toDoubleOrNull()?.let { Math.round(it).toInt() } ?: 0
            out += Variant(
                resolve(base, uri), a["AUDIO"], a["BANDWIDTH"]?.toLongOrNull() ?: 0L, a["CODECS"].orEmpty(),
                res?.getOrNull(0)?.toIntOrNull() ?: 0, res?.getOrNull(1)?.toIntOrNull() ?: 0, fps,
            )
        }
        return out
    }

    /**
     * 主清单：选子清单；不是主清单返回 null。
     * [prefKey]：用户在画质弹窗里选的流，认得出就用它。
     * 没指定时的默认（低画质方案，和以前一样走系统封装）：先按 CODECS 过滤出 avc1 > hvc1/hev1 的流，同一档里取码率最高；
     * 清单没写 CODECS 或没有兼容的才退回「全局码率最高」。YouTube 主清单里码率最高的往往是 VP9 / AV1，默认不选它们。
     */
    private fun pickVariant(base: String, text: String, prefKey: String?): Variant? {
        val all = parseVariants(base, text)
        if (all.isEmpty()) return null
        // 用户指定过画质：认不出就返回 null（由调用方报错），绝不静默换成别的清晰度
        if (prefKey != null) return matchVariant(all, prefKey)
        fun rank(v: Variant): Int {
            val c = v.codecs.lowercase()
            return when {
                c.isEmpty() -> 1
                c.contains("avc1") -> 3
                c.contains("hvc1") || c.contains("hev1") -> 2
                else -> 0
            }
        }
        val best = all.maxOf { rank(it) }
        val pool = if (best >= 1) all.filter { rank(it) == best } else all
        return pool.maxByOrNull { it.bw }?.also {
            com.rosenii.mafari.util.Diag.log("hls pick variant rank=${rank(it)} bw=${it.bw} codecs=${it.codecs} of ${all.size}")
        }
    }

    /** 清单重新取回后 BANDWIDTH 可能有浮动：先精确匹配，再按「分辨率 + 帧率 + 编码」匹配，取码率最接近的那条 */
    private fun matchVariant(all: List<Variant>, key: String): Variant? {
        all.firstOrNull { it.key == key }?.let { return it }
        val p = key.split('|')
        if (p.size < 4) return null
        val bw = p[0].toLongOrNull() ?: 0L
        fun close(list: List<Variant>) = list.minByOrNull { Math.abs(it.bw - bw) }
        val same = all.filter { "${it.width}x${it.height}" == p[1] && it.fps.toString() == p[2] }
        return close(same.filter { it.codecs == p[3] })
            ?: close(same.filter { codecLabel(videoCodecOf(it.codecs)) == codecLabel(videoCodecOf(p[3])) })
    }

    /**
     * 续传签名里标识一条流：清单地址里的签名 / 过期时间参数每次请求都不同，不能整个拿来比。
     * googlevideo 取 itag（和 xtags，区分配音语言），其它站点取去掉 query 的地址。
     */
    private fun streamId(url: String): String {
        val itag = Regex("/itag/(\\d+)").find(url)?.groupValues?.get(1) ?: return url.substringBefore('?')
        val xtags = Regex("/xtags/([^/]+)").find(url)?.groupValues?.get(1).orEmpty()
        return "itag$itag:$xtags"
    }

    /**
     * 取主清单，列出可选画质（给下载前的画质弹窗）。不是主清单 / 只有一档时返回空 / 单项，调用方直接用默认下载。
     * 只列有分辨率的视频流；排序：分辨率高 → 低，同分辨率 H.264 在前，再按码率。
     */
    suspend fun probeOptions(url: String, ua: String?, referer: String?, withCookies: Boolean, gecko: Boolean): List<Option> {
        val clean = url.substringBefore(VARIANT_MARK)
        val task = DownloadTask(
            name = "", url = clean, userAgent = ua, mime = MIME_MARK,
            referer = referer?.takeIf { it.startsWith("http", ignoreCase = true) }, withCookies = withCookies, geckoCookies = gecko,
        )
        val text = String(fetchBytes(task, clean), Charsets.UTF_8)
        if (!text.contains("#EXT-X-STREAM-INF")) return emptyList()
        val vs = parseVariants(clean, text)
        val withRes = vs.filter { it.height > 0 }.ifEmpty { vs }
        return withRes
            .map { v -> Option(v.key, v.width, v.height, v.fps, v.bw, codecLabel(videoCodecOf(v.codecs)), needsBoxMerge(v.codecs)) }
            .distinctBy { it.key }
            .sortedWith(compareByDescending<Option> { it.height }.thenBy { if (it.codec == "H.264") 0 else 1 }.thenByDescending { it.bandwidth })
    }

    /**
     * 视频子清单引用的独立音频轨（`#EXT-X-STREAM-INF` 的 AUDIO 组 → `#EXT-X-MEDIA:TYPE=AUDIO`）。
     * YouTube 等站点的 HLS 视频流本身没有声音，声音在这条独立的音频清单里；播放器会自动一起加载，下载器必须自己下。
     * 优先 DEFAULT=YES，其次 AUTOSELECT=YES，再取第一条；音频已内嵌在视频流里（没有 URI）时返回 null。
     */
    private fun pickAudio(base: String, text: String, group: String?): String? {
        if (group == null) return null
        val cands = text.lines().map { it.trim() }
            .filter { it.startsWith("#EXT-X-MEDIA:") }
            .map { attrs(it.substringAfter(':')) }
            .filter { it["TYPE"].equals("AUDIO", ignoreCase = true) && it["GROUP-ID"] == group && !it["URI"].isNullOrBlank() }
        val a = cands.firstOrNull { it["DEFAULT"].equals("YES", ignoreCase = true) }
            ?: cands.firstOrNull { it["AUTOSELECT"].equals("YES", ignoreCase = true) }
            ?: cands.firstOrNull()
            ?: return null
        return resolve(base, a["URI"]!!)
    }

    private fun parseMedia(base: String, text: String): Playlist {
        var seq = 0L
        var method = "NONE"
        var keyUri: String? = null
        var keyIv: ByteArray? = null
        var mapUrl: String? = null
        val segs = ArrayList<Seg>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-KEY:") -> {
                    val a = attrs(line.substringAfter(':'))
                    method = (a["METHOD"] ?: "NONE").uppercase()
                    keyUri = a["URI"]?.let { resolve(base, it) }
                    keyIv = a["IV"]?.let { hexIv(it) }
                    if (method != "NONE" && method != "AES-128") throw IllegalStateException(tr("不支持的加密方式：{0}", method))
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val a = attrs(line.substringAfter(':'))
                    if (a.containsKey("BYTERANGE")) throw IllegalStateException(tr("不支持按字节范围切分的 m3u8"))
                    mapUrl = a["URI"]?.let { resolve(base, it) }
                }
                line.startsWith("#EXT-X-BYTERANGE") -> throw IllegalStateException(tr("不支持按字节范围切分的 m3u8"))
                line.startsWith("#") -> {}
                else -> {
                    val aes = method == "AES-128" && keyUri != null
                    segs += Seg(segs.size, resolve(base, line), if (aes) keyUri else null, if (aes) (keyIv ?: seqIv(seq)) else null)
                    seq++
                }
            }
        }
        return Playlist(segs, mapUrl)
    }

    // ───────────────────────── 网络 ─────────────────────────

    private suspend fun fetchBytes(task: DownloadTask, url: String): ByteArray {
        val c = Downloader.connect(task, null, null, url)
        try {
            return Downloader.withConn(c) {
                if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
                c.inputStream.use { it.readBytes() }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        fun go(padding: String): ByteArray {
            val cipher = Cipher.getInstance("AES/CBC/$padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return cipher.doFinal(data)
        }
        return try {
            go("PKCS5Padding")
        } catch (e: javax.crypto.BadPaddingException) {
            // 个别源的分片末尾没按 PKCS7 补齐：按无填充解，播放器能容忍尾部多几个字节
            if (data.size % 16 == 0) go("NoPadding") else throw e
        }
    }

    /**
     * 部分站点把 TS 分片伪装成图片（前面垫一段 PNG / JPEG / GIF / BMP 头），播放器识别不了。
     * 只有开头是这几种图片魔数、且头部 16KB 内能找到连续三个 188 字节间隔的 0x47 同步字节时才裁掉前缀，不碰正常分片。
     */
    private fun stripFakeImageHeader(f: File) {
        val n = minOf(f.length(), 16L * 1024).toInt()
        if (n < 400) return
        val head = ByteArray(n)
        java.io.RandomAccessFile(f, "r").use { it.readFully(head) }
        fun b(i: Int) = head[i].toInt() and 0xFF
        val image = (b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47) ||
            (b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) ||
            (b(0) == 0x47 && b(1) == 0x49 && b(2) == 0x46 && b(3) == 0x38) ||
            (b(0) == 0x42 && b(1) == 0x4D)
        if (!image) return
        var off = -1
        for (i in 1 until n - 376) {
            if (b(i) == 0x47 && b(i + 188) == 0x47 && b(i + 376) == 0x47) { off = i; break }
        }
        if (off <= 0) return
        val out = File(f.path + ".strip")
        f.inputStream().use { i ->
            i.skip(off.toLong())
            out.outputStream().use { o -> i.copyTo(o, 64 * 1024) }
        }
        if (!f.delete() || !out.renameTo(f)) { runCatching { out.delete() }; throw IllegalStateException(tr("无法写入文件")) }
    }

    /** 文件开头连续的 ID3v2 标签总长度；没有返回 0 */
    private fun id3Length(f: File): Long = java.io.RandomAccessFile(f, "r").use { r ->
        val h = ByteArray(10)
        var off = 0L
        while (off + 10 <= r.length()) {
            r.seek(off)
            r.readFully(h)
            if (h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) break
            var size = 0L
            for (k in 6..9) size = (size shl 7) or (h[k].toLong() and 0x7F)
            off += 10 + size + if (h[5].toInt() and 0x10 != 0) 10 else 0 // 0x10：带 10 字节尾标
        }
        minOf(off, r.length())
    }

    private suspend fun fetchSeg(task: DownloadTask, seg: Seg, dest: File, tmp: File, keys: ConcurrentHashMap<String, ByteArray>, stripTs: Boolean) {
        var last: Exception? = null
        repeat(SEG_RETRY) { n ->
            try {
                val c = Downloader.connect(task, null, null, seg.url)
                try {
                    Downloader.withConn(c) {
                        if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
                        c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
                    }
                } finally {
                    c.disconnect()
                }
                if (seg.keyUrl != null && seg.iv != null) {
                    val key = keys[seg.keyUrl] ?: fetchBytes(task, seg.keyUrl).also { keys[seg.keyUrl] = it }
                    tmp.writeBytes(decrypt(tmp.readBytes(), key, seg.iv))
                }
                if (stripTs) stripFakeImageHeader(tmp)
                if (!tmp.renameTo(dest)) throw IllegalStateException(tr("无法写入文件"))
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                runCatching { tmp.delete() }
                delay(500L * (n + 1))
            }
        }
        throw last ?: IllegalStateException(tr("分片下载失败"))
    }

    // ───────────────────────── 主流程 ─────────────────────────

    /** 下完所有分片并合并成 data.part；返回合并后的文件（已标记 fetched、mime / 文件名已改成真实类型）。入库由调用方做 */
    suspend fun run(id: Long): File {
        val task = Downloader.tasks.firstOrNull { it.id == id } ?: throw CancellationException()
        val dir = Downloader.taskDir(Downloader.app, id).apply { mkdirs() }
        val hdir = File(dir, "hls").apply { mkdirs() }

        val prefKey = task.url.substringAfter(VARIANT_MARK, "").takeIf { it.isNotEmpty() }
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        var url = task.url.substringBefore(VARIANT_MARK)
        var text = String(fetchBytes(task, url), Charsets.UTF_8)
        var audioUrl: String? = null
        var chosen: Variant? = null
        repeat(3) {
            if (text.contains("#EXT-X-STREAM-INF")) {
                val want = if (chosen == null) prefKey else null
                val v = pickVariant(url, text, want) ?: throw if (want != null) {
                    Downloader.FatalDownload(tr("所选清晰度已不可用，请回到页面重新选择"))
                } else IllegalStateException(tr("无法解析 m3u8 清单"))
                if (chosen == null) chosen = v
                audioUrl = pickAudio(url, text, v.audioGroup) ?: audioUrl
                url = v.url
                text = String(fetchBytes(task, url), Charsets.UTF_8)
            }
        }
        if (!text.contains("#EXTM3U")) throw IllegalStateException(tr("不是有效的 m3u8 清单"))
        val pl = parseMedia(url, text)
        if (pl.segs.isEmpty()) throw IllegalStateException(tr("m3u8 清单里没有分片"))

        // 独立音频轨（YouTube 等）：视频清单里没有声音，要把音频清单一起下回来再合并
        val audioPl: Playlist? = audioUrl?.let { au ->
            val at = String(fetchBytes(task, au), Charsets.UTF_8)
            if (!at.contains("#EXTM3U")) throw IllegalStateException(tr("不是有效的 m3u8 清单"))
            parseMedia(au, at).also { if (it.segs.isEmpty()) throw IllegalStateException(tr("m3u8 清单里没有分片")) }
        }
        val adir = File(hdir, "audio")
        if (audioPl != null) adir.mkdirs()

        val jobs = pl.segs.map { Job(it, hdir, pl.mapUrl == null) } +
            (audioPl?.let { ap -> ap.segs.map { Job(it, adir, ap.mapUrl == null) } } ?: emptyList())

        // 续传依据：分片数没变才沿用已下载的分片
        val sig = File(hdir, "count")
        // 签名里带上所选视频 / 音频流的标识（见 streamId）：重试时若换了编码（如从 VP9 改选 H.264），分片数相同也不能沿用旧分片
        val sigText = "${pl.segs.size}+${audioPl?.segs?.size ?: 0}|${streamId(url)}|${audioUrl?.let { streamId(it) }}|${chosen?.let { "${it.width}x${it.height}|${it.fps}|${it.codecs}" }}"
        if (sig.exists() && sig.readText() != sigText) hdir.listFiles()?.forEach { it.deleteRecursively() }
        hdir.mkdirs()
        if (audioPl != null) adir.mkdirs()
        sig.writeText(sigText)

        val keys = ConcurrentHashMap<String, ByteArray>()
        val initFile = File(hdir, "init.bin")
        if (pl.mapUrl != null && !initFile.exists()) {
            val tmp = File(hdir, "init.tmp")
            tmp.writeBytes(fetchBytes(task, pl.mapUrl))
            tmp.renameTo(initFile)
        }
        val audioInit = File(adir, "init.bin")
        val audioMap = audioPl?.mapUrl
        if (audioMap != null && !audioInit.exists()) {
            val tmp = File(adir, "init.tmp")
            tmp.writeBytes(fetchBytes(task, audioMap))
            tmp.renameTo(audioInit)
        }

        fun segFile(j: Job) = File(j.dir, "${j.seg.index}.seg")
        val total = jobs.size
        val done = AtomicInteger(0)
        val bytes = AtomicLong(0)
        jobs.forEach { j -> segFile(j).takeIf { it.exists() }?.let { done.incrementAndGet(); bytes.addAndGet(it.length()) } }

        var lastUi = 0L
        fun report(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastUi < 300) return
            lastUi = now
            val d = done.get()
            val b = bytes.get()
            val estTotal = if (d > 0) b * total / d else 0L
            Downloader.update(id) { it.copy(bytes = b, total = estTotal) }
            val progress = d.toFloat() / total
            DownloadService.instance?.update(task.name, progress, "${(progress * 100).toInt()}% · ${Downloader.sizeText(b)}", id)
        }
        report(force = true)

        val sem = Semaphore(PARALLEL)
        var failedCount = 0
        var lastErr: Exception? = null
        for (round in 0..FINAL_ROUNDS) {
            val todo = jobs.filter { !segFile(it).exists() }
            if (todo.isEmpty()) break
            if (round > 0) delay(1500L * round)
            val errs = ConcurrentHashMap<Job, Exception>()
            coroutineScope {
                todo.map { job ->
                    async {
                        sem.withPermit {
                            currentCoroutineContext().ensureActive()
                            if (errs.size >= MAX_FAIL_PER_ROUND) return@withPermit
                            val dest = segFile(job)
                            try {
                                fetchSeg(task, job.seg, dest, File(job.dir, "${job.seg.index}.tmp"), keys, job.stripTs)
                                done.incrementAndGet()
                                bytes.addAndGet(dest.length())
                                report()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                errs[job] = e
                            }
                        }
                    }
                }.awaitAll()
            }
            failedCount = jobs.count { !segFile(it).exists() }
            lastErr = errs.values.firstOrNull() ?: lastErr
            if (failedCount == 0 || errs.size >= MAX_FAIL_PER_ROUND) break
        }
        if (failedCount > 0) {
            report(force = true)
            Downloader.persist(id)
            throw IllegalStateException(tr("{0} 个分片下载失败：{1}", failedCount, lastErr?.message ?: ""))
        }
        report(force = true)
        Downloader.persist(id)

        // 合并：fMP4（有 init 段）→ .mp4，其余 TS → .ts
        val part = File(dir, "data.part")
        runCatching { part.delete() }
        suspend fun concat(dst: File, init: File?, segs: List<Job>) {
            java.io.FileOutputStream(dst).use { out ->
                val buf = ByteArray(256 * 1024)
                fun append(f: File, skip: Long = 0L) = java.io.FileInputStream(f).use { i ->
                    if (skip > 0) i.channel.position(skip)
                    while (true) {
                        val r = i.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                }
                if (init != null) append(init)
                for (j in segs) {
                    currentCoroutineContext().ensureActive()
                    // 裸 AAC 分片（YouTube 音频）每片开头都带一个 ID3 时间戳标签，原样拼接后系统解析器读到
                    // 第二个标签就当作结束，成片只有前几秒有声音。TS / fMP4 分片不以 "ID3" 开头，不受影响
                    val f = segFile(j)
                    append(f, id3Length(f))
                }
                out.flush()
                out.fd.sync()
            }
        }
        concat(part, if (pl.mapUrl != null) initFile else null, jobs.filter { it.dir == hdir })

        // 视频 + 独立音频轨 → 一个带声音的 MP4（只合并、不重新编码）。合不成就报错：宁可失败，也不留一个没声音的文件
        var remuxed = false
        if (audioPl != null) {
            val audioPart = File(dir, "audio.part")
            val mux = File(dir, "data.mux")
            runCatching { audioPart.delete() }
            concat(audioPart, if (audioMap != null) audioInit else null, jobs.filter { it.dir == adir })
            var lastNotify = 0L
            // 默认（H.264 / H.265）走系统封装；VP9 / AV1 等系统封不进 MP4 的编码直接走自写的 box 合并，系统封装失败时也回退到它
            val preferBox = chosen?.let { needsBoxMerge(it.codecs) } == true
            Diag.log("hls merge: video=${if (pl.mapUrl != null) "fmp4" else "ts"}(${pl.segs.size}) audio=${if (audioMap != null) "fmp4" else "ts"}(${audioPl.segs.size}) codecs=${chosen?.codecs}")
            val error = HlsRemux.mergeAv(part, audioPart, mux, preferBox) { p ->
                val now = System.currentTimeMillis()
                if (now - lastNotify >= 500) {
                    lastNotify = now
                    DownloadService.instance?.update(task.name, p, tr("合并音视频… {0}%", (p * 100).toInt()), id)
                }
            }
            runCatching { audioPart.delete() }
            if (error != null || !mux.renameTo(part)) {
                runCatching { mux.delete() }
                runCatching { part.delete() } // 分片还在，手动重试只需重新合并
                // 合并失败是确定性的，自动重试没有意义：直接报失败
                throw Downloader.FatalDownload(tr("音视频合并失败：{0}", error ?: tr("无法写入文件")))
            }
            remuxed = true
        }
        // TS → MP4：只换封装不重新编码；不支持的编码 / 出错时返回 false，原样保留 .ts
        if (audioPl == null && pl.mapUrl == null && Downloader.hlsToMp4) {
            val mp4 = File(dir, "data.mp4tmp")
            var lastNotify = 0L
            val ok = HlsRemux.tsToMp4(part, mp4) { p ->
                val now = System.currentTimeMillis()
                if (now - lastNotify >= 500) {
                    lastNotify = now
                    val pct = (p * 100).toInt()
                    DownloadService.instance?.update(task.name, p, tr("转封装为 MP4… {0}%", pct), id)
                }
            }
            // renameTo 会原子覆盖目标：失败时 part 仍是完整的 TS，不会丢数据
            if (ok && mp4.renameTo(part)) remuxed = true else runCatching { mp4.delete() }
        }
        val len = part.length()
        val isMp4 = pl.mapUrl != null || remuxed
        val ext = if (isMp4) "mp4" else "ts"
        val base = task.name.replace(Regex("\\.[A-Za-z0-9]{1,5}$"), "").ifBlank { "video" }
        Downloader.update(id) { it.copy(name = "$base.$ext", mime = if (isMp4) "video/mp4" else "video/mp2t", total = len, bytes = len) }
        Downloader.markFetched(id)
        runCatching { hdir.deleteRecursively() }
        return part
    }
}
