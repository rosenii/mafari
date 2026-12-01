/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WebRequestApiTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ext(): InstalledExtension {
        val manifest = """{"manifest_version":3,"name":"W","version":"1",
            "permissions":["webRequest","webRequestBlocking"],
            "host_permissions":["https://example.com/*"]}"""
        return TestExt.make(
            File(tmp.root, "ext"),
            manifest = manifest,
            granted = setOf("webRequest", "webRequestBlocking"),
            grantedHosts = listOf("https://example.com/*"),
        )
    }

    @Test fun filterMatchesUrlsTypesAndTabId() {
        val filter = JSONObject()
            .put("urls", JSONArray().put("https://*.example.com/*"))
            .put("types", JSONArray().put("script"))
            .put("tabId", 7)
        assertTrue(WebRequestApi.matchesFilter(filter, "https://cdn.example.com/a.js", 7, "script"))
        assertFalse(WebRequestApi.matchesFilter(filter, "https://cdn.example.com/a.js", 8, "script"))
        assertFalse(WebRequestApi.matchesFilter(filter, "https://cdn.example.com/a.png", 7, "image"))
        assertFalse(WebRequestApi.matchesFilter(filter, "https://outside.test/a.js", 7, "script"))
    }

    @Test fun headerObservationListenersAcceptedBlockingRejected() {
        val ext = ext()
        val router = ApiRouter()
        WebRequestApi({ _, _, _ -> }, { listOf(ext) }).register(router)
        val sender = Sender(SenderKind.EXTENSION_PAGE, ExtensionOrigins.originFor(TestExt.ID), true, contextId = "ctx")
        val ctx = CallContext(ext, sender, "webRequest.addListener")
        val handler = router.find("webRequest.addListener")!!
        fun call(event: String, extra: List<String>): Any? = runBlocking {
            handler.handle(
                ctx,
                JSONArray()
                    .put(event)
                    .put("tok-$event-" + extra.joinToString("-"))
                    .put(JSONObject().put("urls", JSONArray().put("https://example.com/*")))
                    .put(JSONArray(extra)),
            )
        }
        assertEquals(true, call("onBeforeSendHeaders", listOf("requestHeaders")))
        assertEquals(true, call("onSendHeaders", listOf("requestHeaders")))
        try {
            call("onBeforeSendHeaders", listOf("blocking"))
            fail("header blocking 应被拒绝")
        } catch (e: ApiException) {
            assertEquals(ErrorCodes.UNSUPPORTED, e.code)
        }
    }

    @Test fun excludedUrlsOverrideIncludedUrls() {
        val filter = JSONObject()
            .put("urls", JSONArray().put("https://*.example.com/*"))
            .put("excludedUrls", JSONArray().put("https://private.example.com/*"))
        assertTrue(WebRequestApi.matchesFilter(filter, "https://cdn.example.com/a", 1, "other"))
        assertFalse(WebRequestApi.matchesFilter(filter, "https://private.example.com/a", 1, "other"))
    }
}
