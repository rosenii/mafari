/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.rosenii.mafari.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer

/**
 * 把合并好的 TS 转封装成 MP4：只换容器、不重新编码，速度基本是读写一遍文件的时间。
 * 用系统的 MediaExtractor + MediaMuxer，不引入 ffmpeg。
 *
 * 只处理 H.264 / H.265 视频 + AAC 音频；出现其它音视频编码（MP3、AC3、E-AC3…）、没有视频轨、或任何一步出错
 * 都返回 false 并清掉半成品，调用方保留原来的 .ts，不会丢数据。字幕 / ID3 之类的元数据轨直接丢弃。
 */
internal object HlsRemux {
    private const val BUF_SIZE = 8 * 1024 * 1024

    /** 时间戳往回跳超过这个值，认为是 EXT-X-DISCONTINUITY 造成的重置，接着前面的时间往后排 */
    private const val JUMP_BACK_US = 2_000_000L

    /** @param onProgress 0f..1f，按已读字节占源文件的比例估算 */
    suspend fun tsToMp4(src: File, dst: File, requireVideo: Boolean = true, onProgress: (Float) -> Unit): Boolean {
        runCatching { dst.delete() }
        val ex = MediaExtractor()
        var mux: MediaMuxer? = null
        var started = false
        var ok = false
        try {
            ex.setDataSource(src.absolutePath)

            val picked = ArrayList<Pair<Int, MediaFormat>>()
            var hasVideo = false
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                when {
                    mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_VIDEO_HEVC -> { hasVideo = true; picked += i to f }
                    mime == MediaFormat.MIMETYPE_AUDIO_AAC -> picked += i to f
                    mime.startsWith("video/") || mime.startsWith("audio/") -> return false // 不支持的编码：别硬转，免得丢声音 / 画面
                    else -> {}
                }
            }
            if (picked.isEmpty() || (requireVideo && !hasVideo)) return false

            val m = MediaMuxer(dst.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val map = HashMap<Int, Int>()
            for ((i, f) in picked) {
                map[i] = m.addTrack(f)
                ex.selectTrack(i)
            }
            m.start()
            started = true

            val buf = ByteBuffer.allocateDirect(BUF_SIZE)
            val info = MediaCodec.BufferInfo()
            val total = src.length().coerceAtLeast(1L).toFloat()
            var base = -1L
            var shiftUs = 0L
            var maxLast = 0L
            var read = 0L
            var count = 0
            while (true) {
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val ti = ex.sampleTrackIndex
                val out = map[ti]
                if (out != null) {
                    val t = ex.sampleTime
                    if (base < 0) base = t
                    var pts = t - base + shiftUs
                    if (pts < maxLast - JUMP_BACK_US) {
                        shiftUs += maxLast - pts
                        pts = t - base + shiftUs
                    }
                    if (pts < 0) pts = 0
                    if (pts > maxLast) maxLast = pts
                    val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    info.set(0, size, pts, flags)
                    m.writeSampleData(out, buf, info)
                    count++
                }
                read += size
                ex.advance()
                if (count % 256 == 0) {
                    currentCoroutineContext().ensureActive()
                    onProgress((read / total).coerceIn(0f, 1f))
                }
            }
            if (count == 0) return false
            m.stop()
            started = false
            m.release()
            mux = null
            ok = dst.length() > 0
            return ok
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        } finally {
            runCatching { ex.release() }
            mux?.let { m ->
                if (started) runCatching { m.stop() }
                runCatching { m.release() }
            }
            if (!ok) runCatching { dst.delete() }
        }
    }

    /**
     * 音视频合成一个带声音的 MP4（只合并、不重新编码）。成功返回 null，失败返回原因。
     * 至少一条轨是 MP4 / fMP4（按文件内容判断，不看清单有没有 EXT-X-MAP），或系统封装不了（[preferBox]）时走 [Mp4Merge]；
     * 另一条是 TS / AAC 的话先用系统组件换成 MP4 容器（YouTube 会出现「视频 fMP4 + 音频 TS」的组合）。
     * [Mp4Merge] 失败再回退系统 MediaMuxer。
     */
    suspend fun mergeAv(video: File, audio: File, dst: File, preferBox: Boolean, onProgress: (Float) -> Unit): String? {
        val ctx = currentCoroutineContext()
        val videoMp4 = isMp4(video)
        val audioMp4 = isMp4(audio)
        Diag.log("mergeAv: video=${video.length()}B mp4=$videoMp4 audio=${audio.length()}B mp4=$audioMp4 preferBox=$preferBox")
        var reason: String? = null
        if (videoMp4 || audioMp4 || preferBox) {
            val vTmp = File(dst.path + ".v")
            val aTmp = File(dst.path + ".a")
            try {
                runCatching { dst.delete() }
                val v = if (videoMp4) video else vTmp.also {
                    check(tsToMp4(video, it) {}) { "cannot convert video TS" }
                }
                val a = if (audioMp4) audio else aTmp.also {
                    check(tsToMp4(audio, it, requireVideo = false) {}) { "cannot convert audio TS/AAC" }
                }
                Mp4Merge.merge(v, a, dst, onProgress) { ctx.ensureActive() }
                if (dst.length() > 0) { Diag.log("mergeAv: box merge ok ${dst.length()}B"); return null }
                reason = "empty output"
            } catch (e: CancellationException) {
                runCatching { dst.delete() }
                throw e
            } catch (e: Throwable) { // 含 OOM / 越界等：别让合并的异常把任务弄崩，回退系统封装
                reason = "${e::class.java.simpleName}: ${e.message}"
            } finally {
                runCatching { vTmp.delete() }
                runCatching { aTmp.delete() }
            }
            Diag.log("mergeAv: box merge failed: $reason")
            runCatching { dst.delete() }
        }
        if (muxAv(video, audio, dst, onProgress)) { Diag.log("mergeAv: system mux ok ${dst.length()}B"); return null }
        Diag.log("mergeAv: system mux failed")
        runCatching { dst.delete() }
        return reason ?: "system muxer failed"
    }

    /** 按首个 box 类型判断是不是 MP4 / fMP4（TS 以 0x47 开头，裸 AAC 以 ID3 / ADTS 头开头） */
    private fun isMp4(f: File): Boolean = runCatching {
        val head = ByteArray(8)
        java.io.RandomAccessFile(f, "r").use { it.readFully(head) }
        String(head, 4, 4, Charsets.ISO_8859_1) in setOf("ftyp", "styp", "moov", "moof", "sidx", "emsg", "free", "prft", "uuid")
    }.getOrDefault(false)

    /**
     * 把分开下载的视频轨和音频轨（YouTube 这类 HLS 把音频放在独立的 EXT-X-MEDIA 音频轨里）合成一个带声音的 MP4。
     * 两条轨各取第一条视频 / 音频轨，按时间戳交错写入，不重新编码；两个文件的起点取较小者作为 0，保持原有的音画相对偏移。
     * 系统不支持的编码、缺少视频 / 音频轨、或任何一步出错都返回 false 并清掉半成品。
     *
     * @param onProgress 0f..1f，按已读字节占两个源文件总大小的比例估算
     */
    suspend fun muxAv(video: File, audio: File, dst: File, onProgress: (Float) -> Unit): Boolean {
        runCatching { dst.delete() }
        val vx = MediaExtractor()
        val ax = MediaExtractor()
        var mux: MediaMuxer? = null
        var started = false
        var ok = false
        try {
            vx.setDataSource(video.absolutePath)
            ax.setDataSource(audio.absolutePath)

            var vi = -1
            var vf: MediaFormat? = null
            for (i in 0 until vx.trackCount) {
                val f = vx.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: continue).startsWith("video/")) { vi = i; vf = f; break }
            }
            var ai = -1
            var af: MediaFormat? = null
            for (i in 0 until ax.trackCount) {
                val f = ax.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: continue).startsWith("audio/")) { ai = i; af = f; break }
            }
            if (vi < 0 || ai < 0 || vf == null || af == null) {
                Diag.log("muxAv: missing track v=$vi(${vx.trackCount}) a=$ai(${ax.trackCount})")
                return false
            }
            Diag.log("muxAv: video=${vf.getString(MediaFormat.KEY_MIME)} audio=${af.getString(MediaFormat.KEY_MIME)}")
            vx.selectTrack(vi)
            ax.selectTrack(ai)

            val m = MediaMuxer(dst.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val vTrack = m.addTrack(vf)
            val aTrack = m.addTrack(af)
            m.start()
            started = true

            val base = minOf(vx.sampleTime.coerceAtLeast(0L), ax.sampleTime.coerceAtLeast(0L))
            val buf = ByteBuffer.allocateDirect(BUF_SIZE)
            val info = MediaCodec.BufferInfo()
            val total = (video.length() + audio.length()).coerceAtLeast(1L).toFloat()
            var read = 0L
            var count = 0
            while (true) {
                val vt = vx.sampleTime
                val at = ax.sampleTime
                if (vt < 0 && at < 0) break
                val useVideo = vt >= 0 && (at < 0 || vt <= at)
                val ex = if (useVideo) vx else ax
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val pts = (ex.sampleTime - base).coerceAtLeast(0L)
                val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, pts, flags)
                m.writeSampleData(if (useVideo) vTrack else aTrack, buf, info)
                read += size
                ex.advance()
                count++
                if (count % 256 == 0) {
                    currentCoroutineContext().ensureActive()
                    onProgress((read / total).coerceIn(0f, 1f))
                }
            }
            if (count == 0) { Diag.log("muxAv: no samples"); return false }
            m.stop()
            started = false
            m.release()
            mux = null
            ok = dst.length() > 0
            return ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diag.log("muxAv failed: ${e::class.java.simpleName}: ${e.message}")
            return false
        } finally {
            runCatching { vx.release() }
            runCatching { ax.release() }
            mux?.let { m ->
                if (started) runCatching { m.stop() }
                runCatching { m.release() }
            }
            if (!ok) runCatching { dst.delete() }
        }
    }
}
