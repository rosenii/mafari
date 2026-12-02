/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * 纯 JVM 的静态一致性检查（读源码 / shim，不启动 Android）：
 * - shim 里的每个 `rpc('api')` 必须能命中原生 `ApiRouter.register(...)`；
 * - 每个 RPC 必须能命中 `PermissionChecker.REQUIRED` 的前缀（否则会先变成 UNKNOWN_API）；
 * - 原生通过 `emit(..., "event")` 发的事件必须出现在 shim 的 `DISPATCH` 表里。
 *
 * 这是 `docs/WEBEXT_API_AUDIT.md` 的自动化版本；新增 API 时如果忘了接一端，测试会直接报名字。
 */
class ShimConsistencyTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(5) {
            val f = File(dir, relative)
            if (f.isFile) return f
            dir = dir?.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    private val shim by lazy { sourceFile("src/main/assets/mafari_ext_shim.js").readText() }
    private val extDir by lazy { sourceFile("src/main/java/dev/dsh/miuixbrowser/ext/ExtensionSystem.kt").parentFile!! }

    private fun nativeSources(): String =
        extDir.listFiles { f -> f.isFile && f.name.endsWith(".kt") }!!
            .joinToString("\n") { it.readText() }

    private fun registeredApis(): Set<String> {
        val out = HashSet<String>()
        val re = Regex("register\\(\"([^\"]+)\"")
        for (m in re.findAll(nativeSources())) {
            val raw = m.groupValues[1]
            for (p in listOf("action", "browserAction", "pageAction")) out.add(raw.replace("\$prefix", p))
            for (n in listOf("local", "sync", "session")) out.add(raw.replace("\$name", n))
        }
        return out
    }

    private fun shimRpcs(): Set<String> =
        Regex("rpc\\('([^']+)'").findAll(shim).map { it.groupValues[1] }.toSet()

    /** 在进 router 之前由 WebViewExtensionHost 特判的两个内部 API */
    private val preRouterApis = setOf("mafari.module.load", "mafari.resource.read")

    @Test
    fun everyShimRpcHasNativeHandler() {
        val missing = shimRpcs().filter { it !in registeredApis() && it !in preRouterApis }
        assertTrue("shim 调用了原生没有 handler 的 API：$missing", missing.isEmpty())
        // 特判 API 确实存在，避免 allowlist 掩盖真缺失
        val host = sourceFile("src/main/java/dev/dsh/miuixbrowser/ext/WebViewExtensionHost.kt").readText()
        for (api in preRouterApis) assertTrue("特判 API $api 不在 WebViewExtensionHost 里", api in host)
    }

    @Test
    fun everyShimRpcHasPermissionPrefix() {
        val checker = sourceFile("src/main/java/dev/dsh/miuixbrowser/ext/PermissionChecker.kt").readText()
        val keys = Regex("\"([^\"]+)\" to (?:setOf|emptySet)")
            .findAll(checker).map { it.groupValues[1] }.toList()
        assertTrue("没解析到权限前缀", keys.isNotEmpty())
        val unmapped = shimRpcs().filter { api ->
            api !in preRouterApis && keys.none { api.startsWith(it) }
        }
        assertTrue("shim RPC 会落到 UNKNOWN_API：$unmapped", unmapped.isEmpty())
    }

    @Test
    fun everyEmittedEventIsDispatchedByShim() {
        val dispatchBlock = shim.substringAfter("var DISPATCH = {").substringBefore("\n  };")
        val dispatched = Regex("'([^']+)':").findAll(dispatchBlock).map { it.groupValues[1] }.toSet()
        assertTrue("shim DISPATCH 为空", dispatched.isNotEmpty())

        // 只检查带命名空间、直接写字面量的事件名；webRequest.$event 这类动态拼接跳过
        val emitted = Regex("emit(?:Event)?\\([^,\\n]+,\\s*\"([^\"]+)\"")
            .findAll(nativeSources())
            .map { it.groupValues[1] }
            .filter { it.contains('.') && !it.contains('$') }
            .toSet()
        assertTrue("没解析到原生事件", emitted.isNotEmpty())
        val missing = emitted.filter { it !in dispatched }
        assertTrue("原生发了 shim 不会分发的事件：$missing", missing.isEmpty())
    }
}
