/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.net.ech

import java.io.InputStream

/**
 * 把文本流切成可以单独做网址改写的小段：只在换行之前或边界字符之后切开，网址和属性不会被截断。
 * 找不到切点时继续攒。按 ISO-8859-1 解码，字节原样往返。
 */
internal object TextChunks {
    /** HTML 只能在标签结束处切（integrity 属性的值里可能有空格） */
    const val HTML = ">"
    /** 压缩过的脚本 / 样式常常整个文件只有一行，需要更多切点；这些字符都不会出现在网址匹配中间 */
    const val CODE = ">;{}, "

    fun forEach(input: InputStream, boundaries: String, bufferSize: Int = 16 * 1024, emit: (String) -> Unit) {
        val buffer = ByteArray(bufferSize)
        val pending = StringBuilder()
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            val from = pending.length
            pending.append(String(buffer, 0, n, Charsets.ISO_8859_1))
            // 只需在新读到的部分里找切点
            var cut = 0
            for (i in pending.length - 1 downTo from) {
                if (pending[i] in boundaries) { cut = i + 1; break }
                if (pending[i] == '\n') { cut = i; break }
            }
            if (cut > 0) {
                emit(pending.substring(0, cut))
                pending.delete(0, cut)
            }
        }
        if (pending.isNotEmpty()) emit(pending.toString())
    }
}
