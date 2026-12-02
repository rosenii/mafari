/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制或分发。
 */

package dev.dsh.miuixbrowser.ext

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 纯 JVM：pageAction.show/hide/isShown 的 per-tab 状态。 */
class ActionApiTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo = FakeRepo()
    private val router = ApiRouter()
    private val api = ActionApi().also { it.register(router) }
    private val runtime = ExtensionRuntime(repo, router)
    private val sender = Sender(SenderKind.EXTENSION_PAGE, ExtensionOrigins.originFor(TestExt.ID), true)

    private fun call(name: String, vararg args: Any?): JSONObject = runBlocking {
        val a = JSONArray()
        args.forEach { a.put(it) }
        JSONObject(
            runtime.handle(
                JSONObject()
                    .put("extId", TestExt.ID)
                    .put("id", "1")
                    .put("api", name)
                    .put("args", a)
                    .toString(),
                sender,
            ),
        )
    }

    private fun shown(tabId: Int): Boolean = call("pageAction.isShown", tabId).getBoolean("result")

    @Test fun showHideIsPerTabAndResetsOnForget() {
        repo.put(TestExt.make(File(tmp.root, "ext")))
        assertTrue(shown(1))
        assertTrue(call("pageAction.hide", 1).getBoolean("ok"))
        assertFalse(shown(1))
        // 别的标签不受影响
        assertTrue(shown(2))
        assertTrue(call("pageAction.show", 1).getBoolean("ok"))
        assertTrue(shown(1))

        // 隐藏后扩展被卸载 / 停用：状态不能留给复用 extId 的下一个实例
        call("pageAction.hide", 3)
        assertFalse(shown(3))
        api.forget(TestExt.ID)
        assertTrue(shown(3))
    }
}
