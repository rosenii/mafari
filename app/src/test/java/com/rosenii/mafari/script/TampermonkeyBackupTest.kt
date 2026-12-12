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
}
