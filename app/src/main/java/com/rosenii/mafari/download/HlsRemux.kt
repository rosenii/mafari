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
    suspend fun tsToMp4(src: File, dst: File, onProgress: (Float) -> Unit): Boolean {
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
            if (!hasVideo) return false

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
     * 音视频合成一个带声音的 MP4（只合并、不重新编码）。
     * 两条轨都是 fMP4（[bothFmp4]，HLS 带 EXT-X-MAP）时，**先走自写的 [Mp4Merge]**：纯 box 层面合并，任何编码（H.264 / H.265 / VP9 / AV1 + AAC / Opus）都行，
     * 不依赖设备的 MediaExtractor / MediaMuxer（它们对分片 MP4、HE-AAC、Opus、VP9 的支持因机型 / 系统版本而异，之前总是先在这里失败再回退）；
     * 失败再回退系统 MediaMuxer。有 TS 分片（不是 fMP4）时 [Mp4Merge] 处理不了，只能走系统封装。
     * [preferBox] 为 true 且不是 [bothFmp4]：系统封装不了的编码，没有别的办法，直接返回 false。
     */
    suspend fun mergeAv(video: File, audio: File, dst: File, preferBox: Boolean, bothFmp4: Boolean = true, onProgress: (Float) -> Unit): Boolean {
        val ctx = currentCoroutineContext()
        Diag.log("mergeAv: video=${video.length()}B audio=${audio.length()}B bothFmp4=$bothFmp4 preferBox=$preferBox")
        if (bothFmp4) {
            runCatching { dst.delete() }
            try {
                Mp4Merge.merge(video, audio, dst, onProgress) { ctx.ensureActive() }
                if (dst.length() > 0) { Diag.log("mergeAv: box merge ok ${dst.length()}B"); return true }
                Diag.log("mergeAv: box merge produced empty file")
            } catch (e: CancellationException) {
                runCatching { dst.delete() }
                throw e
            } catch (e: Throwable) { // 含 OOM / 越界等：别让合并的异常把任务弄崩，回退系统封装
                Diag.log("mergeAv: box merge failed: ${e::class.java.simpleName}: ${e.message}")
            }
            runCatching { dst.delete() }
        }
        if (!bothFmp4 || !preferBox) {
            if (muxAv(video, audio, dst, onProgress)) { Diag.log("mergeAv: system mux ok ${dst.length()}B"); return true }
            Diag.log("mergeAv: system mux failed")
        }
        runCatching { dst.delete() }
        return false
    }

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
