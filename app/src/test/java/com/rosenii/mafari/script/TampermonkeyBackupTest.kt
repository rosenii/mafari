/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TampermonkeyBackupTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() }
        }
        return bo.toByteArray()
    }

    private fun js(name: String, extra: String = "") =
        "// ==UserScript==\n// @name $name\n// @match https://a.com/*\n$extra// ==/UserScript==\nconsole.log(1)\n"

    @Test
    fun parsesScriptOptionsAndStorage() {
        val bytes = zip(
            "Foo.user.js" to js("Foo 脚本"),
            "Foo.options.json" to """{"settings":{"enabled":false},"meta":{"file_url":"https://x.com/foo.user.js"}}""",
            "Foo.storage.json" to """{"data":{"s":"hi","n":3,"b":true,"o":{"a":[1,2]},"z":null}}""",
            "Bar.user.js" to js("Bar"),
            "readme.txt" to "ignore",
        )
        assertTrue(TampermonkeyBackup.isZip(bytes))
        val p = TampermonkeyBackup.parse(bytes)
        assertEquals(2, p.scripts.size)
        val foo = p.scripts.first { it.name == "Foo 脚本" }
        assertFalse(foo.enabled)
        assertEquals("https://x.com/foo.user.js", foo.sourceUrl)
        assertEquals("\"hi\"", foo.storage["s"])
        assertEquals("3", foo.storage["n"])
        assertEquals("true", foo.storage["b"])
        assertEquals("""{"a":[1,2]}""", foo.storage["o"])
        assertEquals("null", foo.storage["z"])
        val bar = p.scripts.first { it.name == "Bar" }
        assertTrue(bar.enabled)
        assertEquals("", bar.sourceUrl)
        assertTrue(bar.storage.isEmpty())
    }

    @Test
    fun downloadUrlHeaderIsFallbackSourceAndNonScriptsAreSkipped() {
        val p = TampermonkeyBackup.parse(
            zip("a.user.js" to js("A", "// @downloadURL https://d.com/a.user.js\n"), "b.js" to "alert(1)"),
        )
        assertEquals(1, p.scripts.size)
        assertEquals("https://d.com/a.user.js", p.scripts[0].sourceUrl)
        assertEquals(1, p.skipped)
    }

    @Test
    fun plainTextIsNotZip() {
        assertFalse(TampermonkeyBackup.isZip("// ==UserScript==".toByteArray()))
    }

    @Test
    fun typedPrefixStorageIsDecoded() {
        // 篡改猴 / 脚本猫导出：值是「类型前缀 + 内容」
        val p = TampermonkeyBackup.parse(
            zip(
                "S.user.js" to js("S"),
                "S.storage.json" to """{"data":{"a":"shello","b":"n12","c":"n1.5","d":"btrue","e":"o{\"x\":[1]}","f":"o[1,2]","g":""},"ts":1}""",
            ),
        )
        val st = p.scripts[0].storage
        assertEquals("\"hello\"", st["a"])
        assertEquals("12", st["b"])
        assertEquals("1.5", st["c"])
        assertEquals("true", st["d"])
        assertEquals("""{"x":[1]}""", st["e"])
        assertEquals("[1,2]", st["f"])
        assertFalse(st.containsKey("g"))
    }

    @Test
    fun plainStringsAreNotMisreadAsTyped() {
        // 有一个值不合法（"hi" 不是前缀格式）→ 整份按原生 JSON 处理
        val p = TampermonkeyBackup.parse(zip("S.user.js" to js("S"), "S.storage.json" to """{"data":{"a":"hi","b":"sx"}}"""))
        assertEquals("\"hi\"", p.scripts[0].storage["a"])
        assertEquals("\"sx\"", p.scripts[0].storage["b"])
    }

    @Test
    fun resourceCacheAndSubscriptionFilesAreIgnoredQuietly() {
        val p = TampermonkeyBackup.parse(
            zip(
                "A.user.js" to js("A"),
                "A.user.js-0123abcd-jquery.js" to "/* lib */",
                "feed.user.sub.js" to "// ==UserSubscribe==\n// ==/UserSubscribe==",
            ),
        )
        assertEquals(1, p.scripts.size)
        assertEquals(0, p.skipped)
    }

    @Test
    fun enabledReadFromScriptCatOptionsShapes() {
        val p = TampermonkeyBackup.parse(
            zip(
                "A.user.js" to js("A"),
                "A.options.json" to """{"options":{"enabled":false},"meta":{"file_url":"https://x.com/a.user.js"}}""",
            ),
        )
        assertFalse(p.scripts[0].enabled)
    }

    @Test
    fun violentmonkeyBackup() {
        val ns = "http://x.com/ns"
        val vmJson = """{"scripts":{"Foo 脚本":{"config":{"enabled":0,"shouldUpdate":1,"removed":0},"custom":{"lastInstallURL":"https://x.com/foo.user.js"},"position":1},
            "Gone":{"config":{"enabled":1,"removed":1}}},
            "settings":{"isApplied":true},
            "values":{"${TampermonkeyBackup.jsEscape(ns)}:${TampermonkeyBackup.jsEscape("Foo 脚本")}:":{"a":"o\"hi\"","n":"o12","j":"o{\"k\":[1]}"}}}"""
        val p = TampermonkeyBackup.parse(
            zip(
                "Foo 脚本.user.js" to js("Foo 脚本", "// @namespace $ns\n"),
                "Gone.user.js" to js("Gone"),
                "Bar.user.js" to js("Bar"),
                "violentmonkey" to vmJson,
            ),
        )
        assertEquals(2, p.scripts.size) // 回收站里的 Gone 不导入
        val foo = p.scripts.first { it.name == "Foo 脚本" }
        assertFalse(foo.enabled)
        assertEquals("https://x.com/foo.user.js", foo.sourceUrl)
        assertEquals("\"hi\"", foo.storage["a"])
        assertEquals("12", foo.storage["n"])
        assertEquals("""{"k":[1]}""", foo.storage["j"])
        val bar = p.scripts.first { it.name == "Bar" }
        assertTrue(bar.enabled) // violentmonkey 里没有它的记录：按默认启用
    }

    @Test
    fun violentmonkeyValuesLooseKeyMatch() {
        // 键的分隔符因版本而异：解码后同时含名字和命名空间、且只有一项匹配即可
        val vmJson = """{"scripts":{"A":{"config":{"enabled":1}}},"values":{"ns:A\n":{"k":"o1"},"other:B:":{"k":"o2"}}}"""
        val p = TampermonkeyBackup.parse(zip("A.user.js" to js("A", "// @namespace ns\n"), "violentmonkey" to vmJson))
        assertEquals("1", p.scripts[0].storage["k"])
    }

    @Test
    fun jsEscapeRoundTrip() {
        val s = "名字 a@b/c+d é"
        assertEquals(s, TampermonkeyBackup.jsUnescape(TampermonkeyBackup.jsEscape(s)))
        assertEquals("%u540D%u5B57", TampermonkeyBackup.jsEscape("名字"))
    }
}
