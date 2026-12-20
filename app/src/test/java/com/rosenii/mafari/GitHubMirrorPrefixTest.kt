/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.net.GitHubAccelerate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubMirrorPrefixTest {

    @Test
    fun normalize_addsSchemeAndSlash() {
        assertEquals("https://ghfast.top/", GitHubAccelerate.normalizePrefix("ghfast.top"))
        assertEquals("https://gh-proxy.com/", GitHubAccelerate.normalizePrefix("  https://gh-proxy.com  "))
        assertEquals("https://a.example.com/gh/", GitHubAccelerate.normalizePrefix("https://a.example.com/gh/"))
    }

    @Test
    fun normalize_keepsQueryStylePrefix() {
        assertEquals("https://x.example.com/?url=", GitHubAccelerate.normalizePrefix("https://x.example.com/?url="))
    }

    @Test
    fun normalize_rejectsInvalid() {
        assertNull(GitHubAccelerate.normalizePrefix(""))
        assertNull(GitHubAccelerate.normalizePrefix("http://ghfast.top/"))
        assertNull(GitHubAccelerate.normalizePrefix("ftp://ghfast.top/"))
        assertNull(GitHubAccelerate.normalizePrefix("not a url"))
        assertNull(GitHubAccelerate.normalizePrefix("localhost"))
    }

    @Test
    fun parse_splitsDedupesAndReportsBad() {
        val (ok, bad) = GitHubAccelerate.parsePrefixes("ghfast.top\nhttps://ghfast.top/, http://bad.example.com/\n\n  gh-proxy.com ")
        assertEquals(listOf("https://ghfast.top/", "https://gh-proxy.com/"), ok)
        assertEquals(listOf("http://bad.example.com/"), bad)
    }

    @Test
    fun map_prependsPrefix() {
        assertEquals("https://ghfast.top/https://github.com/a/b", GitHubAccelerate.map("https://github.com/a/b", "https://ghfast.top/"))
        assertEquals("https://github.com/a/b", GitHubAccelerate.map("https://github.com/a/b", ""))
    }
}
