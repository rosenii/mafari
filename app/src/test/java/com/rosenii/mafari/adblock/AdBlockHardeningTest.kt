/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 去广告加固 / 覆盖率提升：解析漏洞、例外与 important 的优先级、redirect-rule、popup、denyallow 等。 */
class AdBlockHardeningTest {

    private fun engine(vararg text: String): AdEngine = AdEngine(text.map { AdParser.parse(it) })

    private fun parse(text: String) = AdParser.parse(text)

    /* ---------------- 解析漏洞 ---------------- */

    @Test
    fun hostsLineWithTrailingCommentIsKept() {
        val e = engine("0.0.0.0 ads.example.com # tracker\n127.0.0.1\tban.example.net\t# x\n")
        assertTrue(e.shouldBlock("https://ads.example.com/a.js", "news.test", null))
        assertTrue(e.shouldBlock("https://ban.example.net/a.js", "news.test", null))
    }

    @Test
    fun hostsLineWithSeveralHostsKeepsAll() {
        val e = engine("0.0.0.0 a.example.com b.example.com c.example.com\n")
        for (h in listOf("a", "b", "c")) assertTrue(e.shouldBlock("https://$h.example.com/x", "news.test", null))
    }

    @Test
    fun hostsLocalhostEntriesAreIgnored() {
        val l = parse("127.0.0.1 localhost\n::1 localhost\n0.0.0.0 0.0.0.0\n255.255.255.255 broadcasthost\n")
        assertTrue(l.block.isEmpty())
    }

    @Test
    fun selectorEndingWithBackslashIsRejected() {
        assertFalse(AdParser.isSafeSelector("a\\"))
        assertFalse(AdParser.isSafeExtendedSelector("a:has-text(x)\\"))
        // 转义本身仍然合法
        assertTrue(AdParser.isSafeSelector("a\\:b"))
    }

    @Test
    fun selectorStartingWithAtRuleIsRejected() {
        assertFalse(AdParser.isSafeSelector("@media all"))
        assertFalse(AdParser.isSafeSelector("@import url(x)"))
        val l = parse("##@media all\nsite.com##@font-face\n")
        assertTrue(l.hide.isEmpty())
    }

    @Test
    fun catastrophicRegexInExtendedSelectorIsRejected() {
        assertTrue(parse("site.com#?#div:has-text(/(a+)+\$/)").extHide.isEmpty())
        assertTrue(parse("site.com#?#div:matches-path(/(x*)*y/)").extHide.isEmpty())
        assertTrue(parse("site.com#?#div:matches-css(content: /(a+)+b/)").extHide.isEmpty())
        // 普通正则不受影响
        assertEquals(1, parse("site.com#?#div:has-text(/sponsored|promoted/i)").extHide.size)
        assertEquals(1, parse("site.com#?#div:has-text(Sponsored)").extHide.size)
    }

    @Test
    fun catastrophicRegexInScriptletArgIsRejected() {
        assertTrue(parse("site.com##+js(no-setTimeout-if, /(a+)+\$/)").scriptlets.isEmpty())
        assertEquals(1, parse("site.com##+js(no-setTimeout-if, /ads?\\.js/)").scriptlets.size)
    }

    /* ---------------- important / 例外优先级 ---------------- */

    @Test
    fun importantBlockBeatsExceptionEvenWhenPlainRuleMatchesFirst() {
        // 普通规则和 important 规则同时命中：例外只能压普通规则
        val e = engine("||ads.example.com^\n||ads.example.com/x.js\$important\n@@||ads.example.com^\n")
        assertTrue(e.shouldBlock("https://ads.example.com/x.js", "news.test", null))
        assertFalse(e.shouldBlock("https://ads.example.com/y.js", "news.test", null))
    }

    /* ---------------- redirect-rule ---------------- */

    @Test
    fun redirectRuleAloneDoesNotBlock() {
        val e = engine("||cdn.example.com/lib.js\$redirect-rule=noopjs\n")
        assertFalse(e.shouldBlock("https://cdn.example.com/lib.js", "news.test", null))
    }

    @Test
    fun redirectRuleSuppliesResourceForBlockedRequest() {
        val e = engine("||cdn.example.com^\n||cdn.example.com/lib.js\$redirect-rule=noopjs\n")
        val d = e.decide("https://cdn.example.com/lib.js", "news.test", null)
        assertEquals("noopjs", d?.redirect)
        val other = e.decide("https://cdn.example.com/other.js", "news.test", null)
        assertNull(other?.redirect)
        assertTrue(other != null)
    }

    @Test
    fun plainRedirectStillBlocksAndRedirects() {
        val e = engine("||ads.example.com/a.js\$redirect=noopjs\n")
        assertEquals("noopjs", e.decide("https://ads.example.com/a.js", "news.test", null)?.redirect)
    }

    /* ---------------- popup ---------------- */

    @Test
    fun popupRulesDoNotAffectSubresources() {
        val e = engine("||pop.example.com^\$popup\n")
        assertFalse(e.shouldBlock("https://pop.example.com/x.js", "news.test", null))
        assertTrue(e.shouldBlockPopup("https://pop.example.com/landing?x=1", "news.test"))
        assertFalse(e.shouldBlockPopup("https://good.example.com/", "news.test"))
    }

    @Test
    fun popupExceptionAndDomainOption() {
        val e = engine("||pop.example.com^\$popup\n@@||pop.example.com/ok\$popup\n||x.example.org^\$popup,domain=a.test\n")
        assertFalse(e.shouldBlockPopup("https://pop.example.com/ok", "news.test"))
        assertTrue(e.shouldBlockPopup("https://pop.example.com/bad", "news.test"))
        assertTrue(e.shouldBlockPopup("https://x.example.org/", "a.test"))
        assertFalse(e.shouldBlockPopup("https://x.example.org/", "b.test"))
    }

    @Test
    fun popupWithOtherTypesBecomesNormalRule() {
        val e = engine("||ads.example.com^\$script,popup\n")
        assertTrue(e.shouldBlock("https://ads.example.com/a.js", "news.test", null))
        assertFalse(e.shouldBlockPopup("https://ads.example.com/a", "news.test"))
    }

    @Test
    fun documentExceptionAlsoStopsPopupBlocking() {
        val e = engine("||pop.example.com^\$popup\n@@||news.test^\$document\n")
        assertFalse(e.shouldBlockPopup("https://pop.example.com/", "news.test"))
        assertTrue(e.shouldBlockPopup("https://pop.example.com/", "other.test"))
    }

    /* ---------------- denyallow / to ---------------- */

    @Test
    fun denyallowSkipsListedRequestHosts() {
        val e = engine("||bad.com^\$script,denyallow=ok.bad.com\n")
        assertTrue(e.shouldBlock("https://bad.com/a.js", "news.test", null))
        assertTrue(e.shouldBlock("https://x.bad.com/a.js", "news.test", null))
        assertFalse(e.shouldBlock("https://ok.bad.com/a.js", "news.test", null))
    }

    @Test
    fun wildcardWithDenyallowBlocksEverythingElseOnThatSite() {
        val e = engine("*\$script,denyallow=cdn.good.com|api.good.com,domain=news.test\n")
        assertTrue(e.shouldBlock("https://ads.other.com/a.js", "news.test", null))
        assertFalse(e.shouldBlock("https://cdn.good.com/a.js", "news.test", null))
        assertFalse(e.shouldBlock("https://sub.api.good.com/a.js", "news.test", null))
        // 别的站点不受影响
        assertFalse(e.shouldBlock("https://ads.other.com/a.js", "else.test", null))
        // 没有任何收窄选项的纯通配仍然丢弃
        assertTrue(parse("*\$script\n").block.isEmpty())
    }

    @Test
    fun toOptionLimitsRequestHosts() {
        val e = engine("/track.js\$to=a.example.com|b.example.com\n")
        assertTrue(e.shouldBlock("https://a.example.com/track.js", "news.test", null))
        assertFalse(e.shouldBlock("https://c.example.com/track.js", "news.test", null))
    }

    /* ---------------- AdGuard scriptlet 语法 ---------------- */

    @Test
    fun adguardScriptletSyntaxIsTranslated() {
        val l = parse(
            "site.com#%#//scriptlet('abort-on-property-read', 'foo.bar')\n" +
                "site.com#%#//scriptlet('ubo-set.js', 'a.b', 'true')\n" +
                "site.com#%#//scriptlet('prevent-setTimeout', 'ads')\n" +
                "site.com#%#alert(1)\n",
        )
        assertEquals(listOf("abort-on-property-read", "set-constant", "no-settimeout-if"), l.scriptlets.map { it.name })
        assertEquals(listOf("foo.bar"), l.scriptlets[0].args)
        // 任意 JS（#%#alert(1)）仍然不执行，按不支持跳过
        assertEquals(1, l.skipped)
    }

    @Test
    fun newScriptletsAreWhitelisted() {
        val l = parse(
            "site.com##+js(acs, Math.random, popunder)\n" +
                "site.com##+js(acis, document.write, ads)\n" +
                "site.com##+js(nowoif)\n" +
                "site.com##+js(no-window-open-if, /ads/)\n",
        )
        assertEquals(
            listOf("abort-current-script", "abort-current-inline-script", "window-open-defuser", "window-open-defuser"),
            l.scriptlets.map { it.name },
        )
    }

    /* ---------------- 可注册域名（第三方判断） ---------------- */

    @Test
    fun privateHostingSuffixesAreSeparateSites() {
        assertFalse(AdMatch.isThirdParty("a.github.io", "a.github.io"))
        assertTrue(AdMatch.isThirdParty("ads.github.io", "news.github.io"))
        assertTrue(AdMatch.isThirdParty("d111.cloudfront.net", "d222.cloudfront.net"))
        assertFalse(AdMatch.isThirdParty("cdn.news.test", "www.news.test"))
        assertEquals("news.github.io", AdMatch.registrable("x.news.github.io"))
        assertEquals("news.com.cn", AdMatch.registrable("www.news.com.cn"))
    }

    @Test
    fun thirdPartyRuleHitsAdOnSharedHostingDomain() {
        val e = engine("||ads.github.io^\$third-party\n")
        assertTrue(e.shouldBlock("https://ads.github.io/a.js", "news.github.io", null))
        assertFalse(e.shouldBlock("https://ads.github.io/a.js", "ads.github.io", null))
    }

    /* ---------------- 其它 ---------------- */

    @Test
    fun cosmeticChunkIsNotBrokenByUnsafeNeighbours() {
        val e = engine("##.good1\n##bad\\\n##.good2\n")
        val css = e.cssFor("site.test")
        assertTrue(css.contains(".good1"))
        assertTrue(css.contains(".good2"))
        assertFalse(css.contains("bad"))
    }
}
