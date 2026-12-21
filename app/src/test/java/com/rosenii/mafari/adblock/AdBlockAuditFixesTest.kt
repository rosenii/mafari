/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 去广告审计后修掉的几处：脚本别名、不可观测类型规则、解析后的拦截行为。 */
class AdBlockAuditFixesTest {

    @Test
    fun scriptletAliasesAndPrefixesAreNormalized() {
        assertEquals("abort-on-property-read", AdParser.canonScriptletName("aopr"))
        assertEquals("set-constant", AdParser.canonScriptletName("ubo-set.js"))
        assertEquals("no-settimeout-if", AdParser.canonScriptletName("nostif"))
        assertEquals("addeventlistener-defuser", AdParser.canonScriptletName("abp-aeld"))
        assertEquals("json-prune", AdParser.canonScriptletName("json-prune"))
    }

    @Test
    fun aliasedScriptletRulesAreAccepted() {
        val list = AdParser.parse("example.com##+js(aopr, foo.bar)\nexample.com##+js(set, a.b, true)")
        assertEquals(listOf("abort-on-property-read", "set-constant"), list.scriptlets.map { it.name })
    }

    @Test
    fun unknownScriptletIsStillSkipped() {
        val list = AdParser.parse("example.com##+js(some-unknown-thing, x)")
        assertTrue(list.scriptlets.isEmpty())
    }

    @Test
    fun rulesOnlyForUnobservableTypesAreDropped() {
        val list = AdParser.parse("||ads.example.com^\$ping\n||ads.example.net^\$websocket\n||ads.example.org^\$beacon,third-party")
        assertTrue(list.block.isEmpty())
        assertEquals(3, list.skipped)
    }

    @Test
    fun unobservableTypeBesideRealTypeKeepsTheRealOne() {
        val list = AdParser.parse("||ads.example.com^\$script,ping")
        assertEquals(1, list.block.size)
        assertEquals(AdType.SCRIPT, list.block[0].rule.types)
    }

    @Test
    fun websocketRuleDoesNotBlockSameHostScripts() {
        val engine = AdEngine(listOf(AdParser.parse("||ads.example.com^\$websocket")))
        assertFalse(engine.shouldBlock("https://ads.example.com/app.js", "news.test", null))
        assertFalse(engine.shouldBlock("https://ads.example.com/api/list", "news.test", null))
    }

    @Test
    fun plainHostRuleStillBlocks() {
        val engine = AdEngine(listOf(AdParser.parse("||ads.example.com^")))
        assertTrue(engine.shouldBlock("https://ads.example.com/app.js", "news.test", null))
    }
}
