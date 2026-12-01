/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 纯 JVM：manifest 静态 DNR ruleset 的加载、启用状态持久化与匹配。 */
class DeclarativeNetRequestStaticTest {
    @get:Rule val tmp = TemporaryFolder()

    private val manifest = """{
        "manifest_version": 3,
        "name": "DNR",
        "version": "1",
        "permissions": ["declarativeNetRequest"],
        "declarative_net_request": {
            "rule_resources": [
                {"id": "ads", "enabled": true, "path": "rules/ads.json"},
                {"id": "trackers", "enabled": false, "path": "rules2/trackers.json"}
            ]
        }
    }"""

    private fun install(): InstalledExtension {
        val root = tmp.newFolder("ext")
        File(root, "rules").mkdirs()
        File(root, "rules2").mkdirs()
        File(root, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"block"},
                "condition":{"urlFilter":"||ads.example^","resourceTypes":["script"]}}]""",
        )
        File(root, "rules2/trackers.json").writeText(
            """[{"id":2,"priority":1,"action":{"type":"block"},
                "condition":{"urlFilter":"||track.example^","resourceTypes":["image"]}}]""",
        )
        return TestExt.make(root, manifest = manifest, granted = setOf("declarativeNetRequest"))
    }

    private fun api(ext: InstalledExtension) =
        DeclarativeNetRequestApi({ File(tmp.root, "data/$it") }) { listOf(ext) }

    @Test fun manifestParsesStaticRulesets() {
        val spec = ManifestParser.parse(manifest, TestExt.ID)
        assertEquals(listOf("ads", "trackers"), spec.dnrRulesets.map { it.id })
        assertTrue(spec.dnrRulesets[0].enabled)
        assertEquals("rules2/trackers.json", spec.dnrRulesets[1].path)
    }

    @Test fun unsafeRulesetPathsAreRejected() {
        val bad = """{"manifest_version":3,"name":"Bad","version":"1",
            "declarative_net_request":{"rule_resources":[{"id":"x","enabled":true,"path":"../evil.json"}]}}"""
        val spec = ManifestParser.parse(bad, TestExt.ID)
        assertTrue(spec.dnrRulesets.isEmpty())
        assertTrue(spec.compat.any { it.feature.contains("rule_resources") })
    }

    @Test fun enabledRulesetBlocksAndPersists() {
        val ext = install()
        val api = api(ext)
        assertEquals(listOf("ads"), api.enabledRulesetIds(ext))
        assertEquals("block", api.findRule("https://ads.example/a.js", 1, "script", "GET")?.second?.action)
        // 未启用的 trackers 不命中
        assertNull(api.findRule("https://track.example/a.png", 1, "image", "GET"))

        // 启用 trackers、停用 ads
        api.updateEnabledRulesets(ext, listOf("trackers"), listOf("ads"))
        assertEquals(listOf("trackers"), api.enabledRulesetIds(ext))
        assertNull(api.findRule("https://ads.example/a.js", 1, "script", "GET"))
        assertEquals("block", api.findRule("https://track.example/a.png", 1, "image", "GET")?.second?.action)

        // 新建实例仍读到持久化后的启用状态
        val again = api(ext)
        assertEquals(listOf("trackers"), again.enabledRulesetIds(ext))
    }

    @Test fun unknownRulesetIdIsRejected() {
        val ext = install()
        val api = api(ext)
        try {
            api.updateEnabledRulesets(ext, listOf("nope"), emptyList())
            throw AssertionError("应拒绝未知 ruleset")
        } catch (e: ApiException) {
            assertEquals(ErrorCodes.BAD_REQUEST, e.code)
        }
    }

    @Test fun sessionRulesAreInMemoryAndRemovable() {
        val ext = install()
        val api = api(ext)
        api.updateSessionRules(
            ext,
            JSONObject("""{"addRules":[{"id":9,"priority":1,"action":{"type":"block"},"condition":{"urlFilter":"||sess.example^"}}]}"""),
        )
        assertEquals(1, api.sessionRules(ext).size)
        assertEquals("block", api.findRule("https://sess.example/x.js", 1, "script", "GET")?.second?.action)
        api.updateSessionRules(ext, JSONObject("""{"removeRuleIds":[9]}"""))
        assertTrue(api.sessionRules(ext).isEmpty())
        assertNull(api.findRule("https://sess.example/x.js", 1, "script", "GET"))

        // forget = 拓展停用 / 卸载：session rules 必须清空
        api.updateSessionRules(
            ext,
            JSONObject("""{"addRules":[{"id":10,"priority":1,"action":{"type":"block"},"condition":{"urlFilter":"||sess2.example^"}}]}"""),
        )
        assertEquals(1, api.sessionRules(ext).size)
        api.forget(TestExt.ID)
        assertTrue(api.sessionRules(ext).isEmpty())
    }

    @Test fun requestAndInitiatorDomainConditions() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"block"},
                "condition":{"requestDomains":["ads.example"],"initiatorDomains":["site.com"]}}]""",
        )
        val api = api(ext)
        val hit = api.findRule("https://sub.ads.example/a.js", 1, "script", "GET", "https://site.com/page")
        assertEquals("block", hit?.second?.action)
        // 发起方不匹配
        assertNull(api.findRule("https://sub.ads.example/a.js", 1, "script", "GET", "https://other.com/page"))
        // 请求域名不匹配
        assertNull(api.findRule("https://cdn.example/a.js", 1, "script", "GET", "https://site.com/page"))
        // 没有发起方信息时，initiatorDomains 规则不命中（不能当成匹配所有）
        assertNull(api.findRule("https://sub.ads.example/a.js", 1, "script", "GET"))
    }

    @Test fun domainOnlyConditionNeedsNoUrlFilter() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"block"},"condition":{"requestDomains":["tracker.example"]}}]""",
        )
        val api = api(ext)
        assertEquals("block", api.findRule("https://tracker.example/beacon", 1, "other", "POST")?.second?.action)
    }

    @Test fun regexFilterMatchesUrl() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"block"},"condition":{"regexFilter":"ads-[0-9]+"}}]""",
        )
        val api = api(ext)
        assertEquals("block", api.findRule("https://cdn.example/ads-123.js", 1, "script", "GET")?.second?.action)
        assertNull(api.findRule("https://cdn.example/banner.js", 1, "script", "GET"))
    }

    @Test fun regexFilterCaseSensitivity() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"block"},
                "condition":{"regexFilter":"AdBanner","isUrlFilterCaseSensitive":true}}]""",
        )
        val api = api(ext)
        assertEquals("block", api.findRule("https://x/AdBanner.js", 1, "script", "GET")?.second?.action)
        assertNull(api.findRule("https://x/adbanner.js", 1, "script", "GET"))

        // 默认大小写不敏感
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":2,"priority":1,"action":{"type":"block"},"condition":{"regexFilter":"AdBanner"}}]""",
        )
        val fresh = api(ext)
        assertEquals("block", fresh.findRule("https://x/adbanner.js", 1, "script", "GET")?.second?.action)
    }

    @Test fun upgradeSchemeMatchesHttpAndRecordsMatch() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[{"id":1,"priority":1,"action":{"type":"upgradeScheme"},"condition":{"urlFilter":"||granted.com^"}}]""",
        )
        val api = api(ext)
        // 注入的 https host 权限也覆盖同主机的 http 升级
        assertEquals("upgradeScheme", api.findRule("http://granted.com/a.js", 1, "main_frame", "GET")?.second?.action)
        // 子资源不做协议升级
        assertNull(api.findRule("http://granted.com/a.js", 1, "script", "GET"))
        // 没有 host 权限的站点不升级
        assertNull(api.findRule("http://other.com/a.js", 1, "main_frame", "GET"))
        // getMatchedRules 记录最近匹配
        val matched = api.matchedRules(TestExt.ID, 1, 0)
        assertEquals(1, matched.length())
        assertEquals("ads", matched.getJSONObject(0).getString("rulesetId"))
        assertEquals(1, matched.getJSONObject(0).getInt("ruleId"))
        assertEquals(0, api.matchedRules(TestExt.ID, 1, Long.MAX_VALUE).length())
    }

    @Test fun unsafeRegexIsRejected() {
        val ext = install()
        val api = api(ext)
        for (bad in listOf("(a+)+", "(?=ads)", "\\1", "(?>ads)")) {
            try {
                api.updateSessionRules(
                    ext,
                    JSONObject().put(
                        "addRules",
                        JSONArray().put(
                            JSONObject()
                                .put("id", 3)
                                .put("priority", 1)
                                .put("action", JSONObject().put("type", "block"))
                                .put("condition", JSONObject().put("regexFilter", bad)),
                        ),
                    ),
                )
                throw AssertionError("应拒绝不安全的 regex：$bad")
            } catch (e: ApiException) {
                assertEquals(ErrorCodes.UNSUPPORTED, e.code)
            }
        }
        // urlFilter 与 regexFilter 不能同时出现
        try {
            api.updateSessionRules(
                ext,
                JSONObject().put(
                    "addRules",
                    JSONArray().put(
                        JSONObject()
                            .put("id", 4)
                            .put("priority", 1)
                            .put("action", JSONObject().put("type", "block"))
                            .put("condition", JSONObject().put("urlFilter", "ads").put("regexFilter", "ads")),
                    ),
                ),
            )
            throw AssertionError("应拒绝 urlFilter + regexFilter")
        } catch (e: ApiException) {
            assertEquals(ErrorCodes.BAD_REQUEST, e.code)
        }
    }

    @Test fun allowAllRequestsWhitelistsPageAndSubresources() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            """[
                {"id":1,"priority":10,"action":{"type":"allowAllRequests"},
                 "condition":{"urlFilter":"||site.com^","resourceTypes":["main_frame"]}},
                {"id":2,"priority":1,"action":{"type":"block"},
                 "condition":{"urlFilter":"||ads.example^"}}
            ]""",
        )
        // 放行规则需要目标站点的 host 权限
        val withHost = ext.copy(
            grantedHostPermissions = ext.grantedHostPermissions + MatchPattern.parse("https://site.com/*")!!,
        )
        val api = api(withHost)
        // 文档命中整页白名单：该页的子资源不再被拦截
        assertNull(api.findRule("https://ads.example/x.js", 1, "script", "GET", "https://site.com/page"))
        // 别的站点仍然拦截
        assertEquals("block", api.findRule("https://ads.example/x.js", 1, "script", "GET", "https://other.com/page")?.second?.action)
        // 没有发起方信息时不能当成白名单
        assertEquals("block", api.findRule("https://ads.example/x.js", 1, "script", "GET")?.second?.action)
        // 主框架请求本身命中 allowAllRequests：返回放行
        assertNull(api.findRule("https://site.com/", 1, "main_frame", "GET", null))
    }

    @Test fun allowAllRequestsRequiresMainFrameResourceType() {
        val ext = install()
        val api = api(ext)
        try {
            api.updateSessionRules(
                ext,
                JSONObject().put(
                    "addRules",
                    JSONArray().put(
                        JSONObject()
                            .put("id", 5)
                            .put("priority", 1)
                            .put("action", JSONObject().put("type", "allowAllRequests"))
                            .put("condition", JSONObject().put("urlFilter", "site.com").put("resourceTypes", JSONArray(listOf("script")))),
                    ),
                ),
            )
            throw AssertionError("应拒绝非 main_frame 的 allowAllRequests")
        } catch (e: ApiException) {
            assertEquals(ErrorCodes.BAD_REQUEST, e.code)
        }
    }

    @Test fun availableRulesetsAndRegexSupport() {
        val ext = install()
        val repo = FakeRepo().also { it.put(ext) }
        val router = ApiRouter()
        DeclarativeNetRequestApi({ File(tmp.root, "data/$it") }) { listOf(ext) }.register(router)
        val runtime = ExtensionRuntime(repo, router)
        val sender = Sender(SenderKind.EXTENSION_PAGE, ExtensionOrigins.originFor(TestExt.ID), true)
        fun call(api: String, args: JSONArray): JSONObject = runBlocking {
            JSONObject(
                runtime.handle(
                    JSONObject().put("extId", TestExt.ID).put("id", "1").put("api", api).put("args", args).toString(),
                    sender,
                ),
            )
        }

        val available = call("declarativeNetRequest.getAvailableRulesets", JSONArray()).getJSONArray("result")
        assertEquals(listOf("ads", "trackers"), (0 until available.length()).map { available.getString(it) })

        val ok = call("declarativeNetRequest.isRegexSupported", JSONArray().put(JSONObject().put("regex", "ads.*")))
        assertTrue(ok.getJSONObject("result").getBoolean("isSupported"))
        val unsafe = call("declarativeNetRequest.isRegexSupported", JSONArray().put(JSONObject().put("regex", "(a+)+")))
        assertFalse(unsafe.getJSONObject("result").getBoolean("isSupported"))
        assertEquals("unsupported", unsafe.getJSONObject("result").getString("reason"))
    }

    @Test fun unsupportedStaticRuleIsSkippedNotFatal() {
        val ext = install()
        File(ext.rootDir, "rules/ads.json").writeText(
            JSONArray(
                listOf(
                    // 这条用我们不支持的条件，应跳过
                    org.json.JSONObject("""{"id":1,"priority":1,"action":{"type":"block"},"condition":{"regexFilter":".*ads.*"}}"""),
                    org.json.JSONObject("""{"id":2,"priority":1,"action":{"type":"block"},"condition":{"urlFilter":"||ads.example^"}}"""),
                ),
            ).toString(),
        )
        val api = api(ext)
        assertEquals("block", api.findRule("https://ads.example/a.js", 1, "script", "GET")?.second?.action)
    }
}
