package com.rosenii.mafari

import com.rosenii.mafari.net.ech.TextChunks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunksTest {
    private val html = "<html>\n<a href=\"https://example.com/a\">x</a>\n<script\n integrity=\"sha384-abc\" src=\"//cdn.example.com/x.js\"></script>\n" +
        "中文内容".toByteArray().toString(Charsets.ISO_8859_1) + "<p>tail"

    private fun split(size: Int): List<String> = buildList {
        TextChunks.forEach(html.toByteArray(Charsets.ISO_8859_1).inputStream(), TextChunks.HTML, size) { add(it) }
    }

    @Test
    fun keepsBytesAndCutsOnlyAtBoundaries() {
        for (size in 1..64) {
            val pieces = split(size)
            assertEquals(html, pieces.joinToString(""))
            pieces.zipWithNext().forEach { (a, b) -> assertTrue(a.endsWith(">") || b.startsWith("\n")) }
        }
    }

    /** 分段改写的结果要和整篇改写一致 */
    @Test
    fun rewritingPiecesMatchesWholeDocument() {
        val absolute = Regex("https://((?:[a-z0-9-]+\\.)*example\\.com)(?=[/\"'?#\\\\\\s)]|$)")
        val integrity = Regex("\\sintegrity=([\"'])[^\"']*\\1")
        fun rewrite(s: String) = integrity.replace(absolute.replace(s) { "http://${it.groupValues[1]}.localhost:18443" }, "")
        for (size in 1..64) assertEquals(rewrite(html), split(size).joinToString("") { rewrite(it) })
    }

    /** 单行压缩脚本：能分段，且结果和整段改写一致 */
    @Test
    fun minifiedCodeStreams() {
        val code = "var a=\"https://example.com/x\",b='//cdn.example.com';f(a,{u:\"https://example.com\"});g(https://example.com;)"
        val absolute = Regex("https://((?:[a-z0-9-]+\\.)*example\\.com)(?=[/\"'?#\\\\\\s)]|$)")
        val relative = Regex("([\"'(=])//((?:[a-z0-9-]+\\.)*example\\.com)(?=[/\"'?#\\\\\\s)]|$)")
        fun rewrite(s: String) = relative.replace(absolute.replace(s) { "http://${it.groupValues[1]}.localhost:18443" }) {
            "${it.groupValues[1]}//${it.groupValues[2]}.localhost:18443"
        }
        for (size in 1..64) {
            val pieces = buildList { TextChunks.forEach(code.byteInputStream(), TextChunks.CODE, size) { add(it) } }
            if (size < 16) assertTrue(pieces.size > 1)
            assertEquals(rewrite(code), pieces.joinToString("") { rewrite(it) })
        }
    }
}
