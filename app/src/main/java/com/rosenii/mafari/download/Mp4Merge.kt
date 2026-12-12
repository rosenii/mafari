/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.download

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * 在 MP4 的 box 层面把「视频 fMP4」和「音频 fMP4」合成一个普通（非分片）MP4：不重新编码、不经过系统编码器，
 * 所以 VP9 / AV1 / Opus 这类 MediaMuxer 封不进 MP4 的编码也能合。纯 JVM 代码，不依赖 android.*。
 *
 * 输入：HLS 下载器拼好的文件，形如 `init(ftyp+moov) + (styp/sidx/moof+mdat)*`；也接受普通（非分片）MP4。
 * 输出：`ftyp + moov(带完整的样本表) + mdat`，moov 在前（边下边播 / 相册预览 / 拖动进度都友好）。
 *
 * 做法：
 *  1. 扫两个文件的顶层 box，读出各自 moov 里的轨道（stsd 原样保留）和每个 moof/trun 的样本（大小 / 时长 / 同步帧 / 合成偏移）；
 *  2. 每个 trun 当一个 chunk，两条轨按解码时间交错排进 mdat；
 *  3. 由样本信息重建 stts / ctts / stss / stsc / stsz / stco(co64)，轨道起点不为 0 时用 edts 的空编辑补回，保持音画相对偏移。
 *
 * 不支持（直接抛异常，调用方应报错而不是留下坏文件）：tfhd 带 base_data_offset 的分片、没有 moov / 没有对应轨道的文件。
 */
internal object Mp4Merge {
    class Unsupported(message: String) : Exception(message)

    private const val COPY_BUF = 256 * 1024
    private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf", "mvex")

    // ───────────────────────── box 树 ─────────────────────────

    private class Box(val type: String, var payload: ByteArray = ByteArray(0), val children: MutableList<Box>? = null) {
        fun size(): Long = 8L + (children?.sumOf { it.size() } ?: payload.size.toLong())
        fun child(t: String): Box? = children?.firstOrNull { it.type == t }
        fun write(o: DataOutputStream) {
            o.writeInt(size().toInt())
            o.writeBytes(type)
            if (children != null) children.forEach { it.write(o) } else o.write(payload)
        }
        fun bytes(): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).use { o -> write(o) } }.toByteArray()
    }

    private fun u32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or ((b[o + 1].toLong() and 0xFF) shl 16) or ((b[o + 2].toLong() and 0xFF) shl 8) or (b[o + 3].toLong() and 0xFF)

    private fun i32(b: ByteArray, o: Int): Int = u32(b, o).toInt()

    private fun u64(b: ByteArray, o: Int): Long = (u32(b, o) shl 32) or u32(b, o + 4)

    private fun put32(b: ByteArray, o: Int, v: Long) {
        b[o] = (v shr 24).toByte(); b[o + 1] = (v shr 16).toByte(); b[o + 2] = (v shr 8).toByte(); b[o + 3] = v.toByte()
    }

    private fun put64(b: ByteArray, o: Int, v: Long) {
        put32(b, o, v ushr 32); put32(b, o + 4, v and 0xFFFFFFFFL)
    }

    private fun parse(b: ByteArray, from: Int, to: Int): MutableList<Box> {
        var p = from
        val out = ArrayList<Box>()
        while (p + 8 <= to) {
            var size = u32(b, p)
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            var hdr = 8
            if (size == 1L) { if (p + 16 > to) break; size = u64(b, p + 8); hdr = 16 } else if (size == 0L) size = (to - p).toLong()
            if (size < hdr || p + size > to) break
            val end = (p + size).toInt()
            out += if (type in CONTAINERS) Box(type, children = parse(b, p + hdr, end)) else Box(type, b.copyOfRange(p + hdr, end))
            p = end
        }
        return out
    }

    /** 不递归的浅扫描：只给出子 box 的类型和载荷范围（用于 moof 里的 traf / tfhd / trun） */
    private class Raw(val type: String, val ps: Int, val pe: Int)

    private fun raw(b: ByteArray, from: Int, to: Int): List<Raw> {
        var p = from
        val out = ArrayList<Raw>()
        while (p + 8 <= to) {
            var size = u32(b, p)
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            var hdr = 8
            if (size == 1L) { if (p + 16 > to) break; size = u64(b, p + 8); hdr = 16 } else if (size == 0L) size = (to - p).toLong()
            if (size < hdr || p + size > to) break
            out += Raw(type, p + hdr, (p + size).toInt())
            p += size.toInt()
        }
        return out
    }

    // ───────────────────────── 读文件：轨道 + 样本 ─────────────────────────

    private class IntBuf {
        var a = IntArray(1024)
        var n = 0
        fun add(v: Int) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v }
    }

    private class Chunk(val td: TrackData, val srcOff: Long, val len: Long, val timeSec: Double, val samples: Int)

    private class TrackData(val file: File, val kind: String) {
        lateinit var moovChildren: List<Box>
        lateinit var trak: Box
        var trackId = 0
        var timescale = 1
        var trexDur = 0L
        var trexSize = 0L
        var trexFlags = 0L
        val sizes = IntBuf()
        val durs = IntBuf()
        val ctos = IntBuf()
        val syncIdx = IntBuf() // 1 起的同步样本序号
        val chunks = ArrayList<Chunk>()
        val chunkSamples = IntBuf()
        var startDts = -1L
        var totalDur = 0L
        var hasCto = false
        var hasNegCto = false
        var allSync = true
        var newTrackId = 0
        var bytes = 0L
        var srcMovieTs = 1000L
    }

    private fun handlerOf(trak: Box): String? {
        val h = trak.child("mdia")?.child("hdlr")?.payload ?: return null
        return if (h.size >= 12) String(h, 8, 4, Charsets.ISO_8859_1) else null
    }

    private fun load(f: File, kind: String): TrackData {
        val td = TrackData(f, kind)
        var gotMoov = false
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            var pos = 0L
            var running = 0L
            val head = ByteArray(16)
            while (pos + 8 <= len) {
                raf.seek(pos)
                raf.readFully(head, 0, 8)
                var size = u32(head, 0)
                val type = String(head, 4, 4, Charsets.ISO_8859_1)
                var hdr = 8
                if (size == 1L) { raf.readFully(head, 8, 8); size = u64(head, 8); hdr = 16 } else if (size == 0L) size = len - pos
                if (size < hdr || pos + size > len) break
                when (type) {
                    "moov" -> if (!gotMoov) {
                        val mb = ByteArray((size - hdr).toInt())
                        raf.readFully(mb)
                        val kids = parse(mb, 0, mb.size)
                        td.moovChildren = kids
                        kids.firstOrNull { it.type == "mvhd" }?.payload?.let { mv -> td.srcMovieTs = (if (mv[0].toInt() == 1) u32(mv, 20) else u32(mv, 12)).coerceAtLeast(1L) }
                        val traks = kids.filter { it.type == "trak" }
                        val trak = traks.firstOrNull { handlerOf(it) == kind } ?: throw Unsupported("no $kind track in ${f.name}")
                        td.trak = trak
                        val tk = trak.child("tkhd")!!.payload
                        td.trackId = if (tk[0].toInt() == 1) i32(tk, 20) else i32(tk, 12)
                        val md = trak.child("mdia")!!.child("mdhd")!!.payload
                        td.timescale = (if (md[0].toInt() == 1) u32(md, 20) else u32(md, 12)).toInt().coerceAtLeast(1)
                        kids.firstOrNull { it.type == "mvex" }?.children?.filter { it.type == "trex" }?.forEach { t ->
                            if (i32(t.payload, 4) == td.trackId) {
                                td.trexDur = u32(t.payload, 12); td.trexSize = u32(t.payload, 16); td.trexFlags = u32(t.payload, 20)
                            }
                        }
                        gotMoov = true
                    }
                    "moof" -> {
                        if (!gotMoov) throw Unsupported("moof before moov in ${f.name}")
                        val mb = ByteArray(size.toInt())
                        raf.seek(pos)
                        raf.readFully(mb)
                        running = readMoof(td, mb, hdr, pos, size, len, running)
                    }
                }
                pos += size
            }
        }
        if (!gotMoov) throw Unsupported("no moov in ${f.name}")
        if (td.sizes.n == 0) readStbl(td, f.length()) // 普通（非分片）MP4：样本信息在 moov 的样本表里
        if (td.sizes.n == 0) throw Unsupported("no samples in ${f.name}")
        return td
    }

    /** 解析一个 moof，样本信息追加进 [td]，返回新的「运行中解码时间」 */
    private fun readMoof(td: TrackData, mb: ByteArray, hdr: Int, moofPos: Long, moofSize: Long, fileLen: Long, runningIn: Long): Long {
        var running = runningIn
        for (traf in raw(mb, hdr, mb.size).filter { it.type == "traf" }) {
            val sub = raw(mb, traf.ps, traf.pe)
            val tfhd = sub.firstOrNull { it.type == "tfhd" } ?: continue
            val tf = (u32(mb, tfhd.ps) and 0xFFFFFF).toInt()
            if (i32(mb, tfhd.ps + 4) != td.trackId) continue
            var p = tfhd.ps + 8
            if (tf and 0x1 != 0) throw Unsupported("tfhd base_data_offset")
            if (tf and 0x2 != 0) p += 4
            var defDur = td.trexDur
            var defSize = td.trexSize
            var defFlags = td.trexFlags
            if (tf and 0x8 != 0) { defDur = u32(mb, p); p += 4 }
            if (tf and 0x10 != 0) { defSize = u32(mb, p); p += 4 }
            if (tf and 0x20 != 0) { defFlags = u32(mb, p); p += 4 }
            sub.firstOrNull { it.type == "tfdt" }?.let { t ->
                running = if (mb[t.ps].toInt() == 1) u64(mb, t.ps + 4) else u32(mb, t.ps + 4)
            }
            if (td.startDts < 0) td.startDts = running
            var nextOff = moofPos + moofSize + 8 // 没写 data_offset 时：紧接前一段数据，首段取 mdat 载荷起点
            for (trun in sub.filter { it.type == "trun" }) {
                val ver = mb[trun.ps].toInt()
                val fl = (u32(mb, trun.ps) and 0xFFFFFF).toInt()
                val count = u32(mb, trun.ps + 4).toInt()
                var q = trun.ps + 8
                var off = nextOff
                if (fl and 0x1 != 0) { off = moofPos + i32(mb, q); q += 4 }
                var firstFlags = -1L
                if (fl and 0x4 != 0) { firstFlags = u32(mb, q); q += 4 }
                val chunkStart = running
                var chunkBytes = 0L
                for (i in 0 until count) {
                    val dur = if (fl and 0x100 != 0) u32(mb, q).also { q += 4 } else defDur
                    val size = if (fl and 0x200 != 0) u32(mb, q).also { q += 4 } else defSize
                    val flags = if (fl and 0x400 != 0) u32(mb, q).also { q += 4 } else if (i == 0 && firstFlags >= 0) firstFlags else defFlags
                    val cto = if (fl and 0x800 != 0) i32(mb, q).also { q += 4 } else 0
                    td.sizes.add(size.toInt())
                    td.durs.add(dur.toInt())
                    td.ctos.add(cto)
                    if (cto != 0) td.hasCto = true
                    if (cto < 0) td.hasNegCto = true
                    val sync = flags and 0x10000L == 0L
                    if (!sync) td.allSync = false
                    if (sync) td.syncIdx.add(td.sizes.n)
                    running += dur
                    chunkBytes += size
                }
                if (off < 0 || off + chunkBytes > fileLen) throw Unsupported("sample data out of range")
                td.chunks += Chunk(td, off, chunkBytes, chunkStart.toDouble() / td.timescale, count)
                td.chunkSamples.add(count)
                td.bytes += chunkBytes
                td.totalDur += (running - chunkStart)
                nextOff = off + chunkBytes
            }
        }
        return running
    }

    /** 从普通 MP4 的 stbl 读样本（TS / AAC 经系统 MediaMuxer 换封装后就是这种） */
    private fun readStbl(td: TrackData, fileLen: Long) {
        val stbl = td.trak.child("mdia")?.child("minf")?.child("stbl") ?: return
        val stsz = stbl.child("stsz")?.payload ?: return
        val stsc = stbl.child("stsc")?.payload ?: return
        val stts = stbl.child("stts")?.payload ?: return
        val stco = stbl.child("stco")?.payload
        val co = stco ?: stbl.child("co64")?.payload ?: return
        val uniform = u32(stsz, 4)
        val count = u32(stsz, 8).toInt()
        if (count == 0) return

        for (i in 0 until u32(stts, 4).toInt()) {
            val d = i32(stts, 12 + i * 8)
            repeat(u32(stts, 8 + i * 8).toInt()) { td.durs.add(d) }
        }
        if (td.durs.n != count) throw Unsupported("stts / stsz mismatch")
        stbl.child("ctts")?.payload?.let { c ->
            for (i in 0 until u32(c, 4).toInt()) {
                val v = i32(c, 12 + i * 8)
                if (v != 0) td.hasCto = true
                if (v < 0) td.hasNegCto = true
                repeat(u32(c, 8 + i * 8).toInt()) { td.ctos.add(v) }
            }
        }
        while (td.ctos.n < count) td.ctos.add(0)
        for (i in 0 until count) td.sizes.add(if (uniform != 0L) uniform.toInt() else i32(stsz, 12 + i * 4))
        val stss = stbl.child("stss")?.payload
        if (stss == null) {
            for (i in 1..count) td.syncIdx.add(i)
        } else {
            td.allSync = false
            for (i in 0 until u32(stss, 4).toInt()) td.syncIdx.add(i32(stss, 8 + i * 4))
        }

        val entries = u32(stsc, 4).toInt()
        var e = 0
        var s = 0
        var time = 0L
        for (chunk in 0 until u32(co, 4).toInt()) {
            while (e + 1 < entries && u32(stsc, 8 + (e + 1) * 12) <= chunk + 1) e++
            val n = minOf(u32(stsc, 12 + e * 12).toInt(), count - s)
            if (n <= 0) break
            val off = if (stco != null) u32(co, 8 + chunk * 4) else u64(co, 8 + chunk * 8)
            var len = 0L
            var dur = 0L
            for (i in s until s + n) { len += td.sizes.a[i].toLong(); dur += td.durs.a[i].toLong() }
            if (off + len > fileLen) throw Unsupported("sample data out of range")
            td.chunks += Chunk(td, off, len, time.toDouble() / td.timescale, n)
            td.chunkSamples.add(n)
            td.bytes += len
            time += dur
            s += n
        }
        if (s != count) throw Unsupported("incomplete sample table")
        td.startDts = 0L
        td.totalDur = time
    }

    // ───────────────────────── 建样本表 ─────────────────────────

    private fun full(type: String, version: Int, flags: Int, body: ByteArray): Box {
        val p = ByteArray(4 + body.size)
        p[0] = version.toByte(); p[1] = (flags shr 16).toByte(); p[2] = (flags shr 8).toByte(); p[3] = flags.toByte()
        System.arraycopy(body, 0, p, 4, body.size)
        return Box(type, p)
    }

    private fun body(block: (DataOutputStream) -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).use(block) }.toByteArray()

    private fun runs(buf: IntBuf): List<Pair<Int, Int>> { // (count, value)
        val out = ArrayList<Pair<Int, Int>>()
        var i = 0
        while (i < buf.n) {
            var j = i + 1
            while (j < buf.n && buf.a[j] == buf.a[i]) j++
            out += (j - i) to buf.a[i]
            i = j
        }
        return out
    }

    /** [chunkOffsets]：每个 chunk 在输出文件里的绝对偏移（和 td.chunks 同序）；[wide] 为 true 用 co64 */
    private fun sampleTables(td: TrackData, chunkOffsets: LongArray, wide: Boolean): List<Box> {
        val out = ArrayList<Box>()
        val stts = runs(td.durs)
        out += full("stts", 0, 0, body { o -> o.writeInt(stts.size); stts.forEach { (c, d) -> o.writeInt(c); o.writeInt(d) } })
        if (td.hasCto) {
            val c = runs(td.ctos)
            out += full("ctts", if (td.hasNegCto) 1 else 0, 0, body { o -> o.writeInt(c.size); c.forEach { (n, v) -> o.writeInt(n); o.writeInt(v) } })
        }
        if (!td.allSync) {
            out += full("stss", 0, 0, body { o -> o.writeInt(td.syncIdx.n); for (i in 0 until td.syncIdx.n) o.writeInt(td.syncIdx.a[i]) })
        }
        val stsc = ArrayList<IntArray>()
        for (i in 0 until td.chunkSamples.n) {
            val spc = td.chunkSamples.a[i]
            if (stsc.isEmpty() || stsc.last()[1] != spc) stsc += intArrayOf(i + 1, spc, 1)
        }
        out += full("stsc", 0, 0, body { o -> o.writeInt(stsc.size); stsc.forEach { e -> o.writeInt(e[0]); o.writeInt(e[1]); o.writeInt(e[2]) } })
        out += full("stsz", 0, 0, body { o -> o.writeInt(0); o.writeInt(td.sizes.n); for (i in 0 until td.sizes.n) o.writeInt(td.sizes.a[i]) })
        out += if (wide) {
            full("co64", 0, 0, body { o -> o.writeInt(chunkOffsets.size); chunkOffsets.forEach { o.writeLong(it) } })
        } else {
            full("stco", 0, 0, body { o -> o.writeInt(chunkOffsets.size); chunkOffsets.forEach { o.writeInt(it.toInt()) } })
        }
        return out
    }

    private fun buildTrak(td: TrackData, movieTs: Long, chunkOffsets: LongArray, wide: Boolean): Box {
        val src = td.trak
        val tkhd = Box("tkhd", src.child("tkhd")!!.payload.copyOf())
        val mdia = src.child("mdia")!!
        val mdhd = Box("mdhd", mdia.child("mdhd")!!.payload.copyOf())
        val minf = mdia.child("minf")!!
        val stbl = minf.child("stbl") ?: throw Unsupported("no stbl")
        val stsd = stbl.child("stsd") ?: throw Unsupported("no stsd")

        // 轨道的时间线。原 init 里有 elst（ffmpeg 等会把音频起点、B 帧延迟写在这里）就沿用，换算到合并后的 movie 时间刻度；
        // 没有 elst：起点（第一段的 tfdt）用空编辑补上，视频第一帧有合成偏移时让第一帧从 0 开始显示
        val entries = ArrayList<LongArray>() // (segment_duration[movie ts], media_time[track ts])
        val srcElst = src.child("edts")?.child("elst")?.payload
        val start = td.startDts.coerceAtLeast(0L)
        if (srcElst != null && srcElst.size >= 8) {
            val v1 = srcElst[0].toInt() == 1
            val n = u32(srcElst, 4).toInt()
            var q = 8
            for (i in 0 until n) {
                val segDur: Long
                val mt: Long
                if (v1) { if (q + 20 > srcElst.size) break; segDur = u64(srcElst, q); mt = u64(srcElst, q + 8); q += 20 }
                else { if (q + 12 > srcElst.size) break; segDur = u32(srcElst, q); mt = i32(srcElst, q + 4).toLong(); q += 12 }
                val newMt = if (mt < 0) -1L else (mt - start).coerceAtLeast(0L)
                // fMP4 init 里的 segment_duration 常写 0（= 到结尾）；普通 MP4 里 0 是空编辑，要补成真实时长
                val dur = if (segDur > 0) segDur * movieTs / td.srcMovieTs else (td.totalDur - newMt.coerceAtLeast(0L)).coerceAtLeast(0L) * movieTs / td.timescale
                entries += longArrayOf(dur, newMt)
            }
        }
        if (entries.isEmpty()) {
            val firstCto = if (td.hasCto && td.ctos.n > 0) td.ctos.a[0].coerceAtLeast(0) else 0
            val emptyDur = start * movieTs / td.timescale
            // 显示时长 = 解码时长：时间线前移 firstCto，尾部同样多的 B 帧延迟正好补回来
            val mainDur = td.totalDur * movieTs / td.timescale
            if (start > 0 || firstCto > 0) {
                if (emptyDur > 0) entries += longArrayOf(emptyDur, -1L)
                entries += longArrayOf(mainDur, firstCto.toLong())
            } else {
                entries += longArrayOf(mainDur, 0L)
            }
        }
        val needElst = !(entries.size == 1 && entries[0][1] == 0L)
        val trackDur = entries.sumOf { it[0] }

        val tk = tkhd.payload
        tk[1] = 0; tk[2] = 0; tk[3] = 7
        if (tk[0].toInt() == 1) { put32(tk, 20, td.newTrackId.toLong()); put64(tk, 28, trackDur) }
        else { put32(tk, 12, td.newTrackId.toLong()); put32(tk, 20, trackDur) }
        val md = mdhd.payload
        if (md[0].toInt() == 1) put64(md, 24, td.totalDur) else put32(md, 16, td.totalDur)

        val kids = ArrayList<Box>()
        kids += tkhd
        if (needElst) {
            val big = entries.any { it[0] > Int.MAX_VALUE || it[1] > Int.MAX_VALUE }
            val e = full("elst", if (big) 1 else 0, 0, body { o ->
                o.writeInt(entries.size)
                entries.forEach { en ->
                    if (big) { o.writeLong(en[0]); o.writeLong(en[1]) } else { o.writeInt(en[0].toInt()); o.writeInt(en[1].toInt()) }
                    o.writeShort(1); o.writeShort(0)
                }
            })
            kids += Box("edts", children = mutableListOf(e))
        }
        val newStbl = Box("stbl", children = (mutableListOf(stsd) + sampleTables(td, chunkOffsets, wide)).toMutableList())
        val newMinf = Box("minf", children = (minf.children!!.filter { it.type != "stbl" } + newStbl).toMutableList())
        val newMdia = Box("mdia", children = (mdia.children!!.filter { it.type != "minf" && it.type != "mdhd" }.let { listOf(mdhd) + it } + newMinf).toMutableList())
        kids += newMdia
        src.children!!.filter { it.type != "tkhd" && it.type != "edts" && it.type != "mdia" }.forEach { kids += it }
        return Box("trak", children = kids)
    }

    private fun buildMoov(v: TrackData, a: TrackData, vOff: LongArray, aOff: LongArray, wide: Boolean): Box {
        val mvhdSrc = v.moovChildren.firstOrNull { it.type == "mvhd" }?.payload ?: throw Unsupported("no mvhd")
        val mvhd = Box("mvhd", mvhdSrc.copyOf())
        val p = mvhd.payload
        val v1 = p[0].toInt() == 1
        val movieTs = (if (v1) u32(p, 20) else u32(p, 12)).coerceAtLeast(1L)
        val vTrak = buildTrak(v, movieTs, vOff, wide)
        val aTrak = buildTrak(a, movieTs, aOff, wide)
        fun dur(t: Box): Long { val tk = t.child("tkhd")!!.payload; return if (tk[0].toInt() == 1) u64(tk, 28) else u32(tk, 20) }
        val total = maxOf(dur(vTrak), dur(aTrak))
        if (v1) { put64(p, 24, total); put32(p, 108, (maxOf(v.newTrackId, a.newTrackId) + 1).toLong()) }
        else { put32(p, 16, total); put32(p, 96, (maxOf(v.newTrackId, a.newTrackId) + 1).toLong()) }
        return Box("moov", children = mutableListOf(mvhd, vTrak, aTrak))
    }

    // ───────────────────────── 入口 ─────────────────────────

    /**
     * @param video 含视频轨的 fMP4（init + 分片）；@param audio 含音频轨的 fMP4
     * @param onProgress 0f..1f，按已写入 mdat 的字节估算
     * @param checkCancel 每写一个 chunk 调一次，要取消就在里面抛异常
     * 失败抛异常；调用方负责清掉半成品 [dst]。
     */
    fun merge(video: File, audio: File, dst: File, onProgress: (Float) -> Unit = {}, checkCancel: () -> Unit = {}) {
        val v = load(video, "vide")
        val a = load(audio, "soun")
        v.newTrackId = v.trackId.coerceAtLeast(1)
        a.newTrackId = if (a.trackId == v.newTrackId || a.trackId <= 0) v.newTrackId + 1 else a.trackId

        // 两条轨按解码时间交错（时间相同视频在前）
        val order = (v.chunks + a.chunks).sortedWith(compareBy<Chunk>({ it.timeSec }, { if (it.td === v) 0 else 1 }))
        val mdatBytes = order.sumOf { it.len }
        val bigMdat = mdatBytes + 8 > 0xFFFFFFFFL
        val mdatHdr = if (bigMdat) 16 else 8

        val ftyp = Box("ftyp", body { o ->
            o.writeBytes("mp42"); o.writeInt(0)
            o.writeBytes("isom"); o.writeBytes("mp42"); o.writeBytes("mp41")
        })

        fun offsets(base: Long): Pair<LongArray, LongArray> {
            val vo = LongArray(v.chunks.size)
            val ao = LongArray(a.chunks.size)
            var vi = 0
            var ai = 0
            var off = base
            for (c in order) {
                if (c.td === v) vo[vi++] = off else ao[ai++] = off
                off += c.len
            }
            return vo to ao
        }

        // 第一遍用 0 偏移量出 moov 大小（表的字节数与偏移值无关），第二遍填真实偏移
        val wide = ftyp.size() + mdatBytes + 16 + 1_000_000L > 0xFFFFFFFFL // 偏移可能超过 4GB 就一律用 co64
        val first = offsets(0)
        val moovSize = buildMoov(v, a, first.first, first.second, wide).size()
        val mdatStart = ftyp.size() + moovSize + mdatHdr
        val real = offsets(mdatStart)
        val moov = buildMoov(v, a, real.first, real.second, wide)

        val tmp = dst
        BufferedOutputStream(FileOutputStream(tmp), COPY_BUF).use { out ->
            val d = DataOutputStream(out)
            ftyp.write(d)
            moov.write(d)
            if (bigMdat) { d.writeInt(1); d.writeBytes("mdat"); d.writeLong(mdatBytes + 16) } else { d.writeInt((mdatBytes + 8).toInt()); d.writeBytes("mdat") }
            d.flush()
            val vr = RandomAccessFile(v.file, "r")
            val ar = RandomAccessFile(a.file, "r")
            try {
                val buf = ByteArray(COPY_BUF)
                var written = 0L
                val total = mdatBytes.coerceAtLeast(1L).toFloat()
                var lastReport = 0L
                for (c in order) {
                    checkCancel()
                    val src = if (c.td === v) vr else ar
                    src.seek(c.srcOff)
                    var left = c.len
                    while (left > 0) {
                        val n = src.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                        if (n < 0) throw Unsupported("unexpected EOF in ${c.td.file.name}")
                        out.write(buf, 0, n)
                        left -= n
                        written += n
                    }
                    if (written - lastReport >= 1L shl 20) { lastReport = written; onProgress((written / total).coerceIn(0f, 1f)) }
                }
            } finally {
                runCatching { vr.close() }
                runCatching { ar.close() }
            }
            out.flush()
        }
        onProgress(1f)
    }
}
