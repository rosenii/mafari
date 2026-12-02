/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM：去广告规则解析 / 元素隐藏 / 站点控制 / 扩展选择器。 */
class AdBlockEngineTest {

    private fun engine(vararg text: String): AdEngine =
        AdEngine(text.map { AdParser.parse(it) })

    @Test
    fun genericAndSiteSpecificCss() {
        val e = engine("##.ad\nsite.com##.banner\n")
        val other = e.cssFor("other.com")
        assertTrue(other.contains(".ad"))
        assertFalse(other.contains(".banner"))
        val site = e.cssFor("site.com")
        assertTrue(site.contains(".ad"))
        assertTrue(site.contains(".banner"))
    }

    @Test
    fun elemhideDisablesAllCosmeticRulesForSite() {
        val e = engine("##.ad\nsite.com##.own\n@@||site.com^\$elemhide\n")
        assertEquals("", e.cosmeticRulesFor("site.com").css)
        assertEquals("", e.cosmeticRulesFor("sub.site.com").css)
        assertTrue(e.cssFor("other.com").contains(".ad"))
    }

    @Test
    fun generichideKeepsOnlySiteSpecificRules() {
        val e = engine("##.ad\nsite.com##.own\n@@||site.com^\$generichide\n")
        val css = e.cssFor("site.com")
        assertFalse(css.contains(".ad"))
        assertTrue(css.contains(".own"))
    }

    @Test
    fun specifichideKeepsOnlyGenericRules() {
        val e = engine("##.ad\nsite.com##.own\n@@||site.com^\$specifichide\n")
        val css = e.cssFor("site.com")
        assertTrue(css.contains(".ad"))
        assertFalse(css.contains(".own"))
    }

    @Test
    fun documentExceptionDisablesNetworkBlocking() {
        val e = engine("||ads.example.com^\n@@||site.com^\$document\n")
        val url = "https://ads.example.com/x.js"
        assertTrue(e.shouldBlock(url, "other.com", null))
        assertFalse(e.shouldBlock(url, "site.com", null))
        assertFalse(e.shouldBlock(url, "sub.site.com", null))
    }

    @Test
    fun genericblockKeepsDomainScopedRules() {
        val e = engine("||ads.example.com^\n||ads.example.com^\$domain=site.com\n@@||site.com^\$genericblock\n")
        val url = "https://ads.example.com/x.js"
        assertFalse(e.shouldBlock(url, "site.com", null))
        // 带 $domain 的定向规则仍然生效
        val scoped = engine("||ads.example.com^\$domain=site.com\n@@||site.com^\$genericblock\n")
        assertTrue(scoped.shouldBlock(url, "site.com", null))
    }

    @Test
    fun extendedSelectorIsCarriedToPayload() {
        val e = engine("site.com#?#div.sponsor:has-text(Sponsored)\n")
        val rules = e.cosmeticRulesFor("site.com")
        assertEquals(1, rules.ext.size)
        assertTrue(rules.ext[0].contains(":has-text(Sponsored)"))
        assertTrue(e.cosmeticRulesFor("other.com").ext.isEmpty())
        // 扩展规则不能混进 CSS（否则整条 CSS 选择器非法）
        assertFalse(rules.css.contains("has-text"))
    }

    @Test
    fun adguardStyleSyntaxBecomesStyleOperation() {
        val e = engine("site.com#\$#.ad { display: none !important }\n")
        val rules = e.cosmeticRulesFor("site.com")
        assertEquals(1, rules.ext.size)
        assertTrue(rules.ext[0], rules.ext[0].contains(":style("))
        assertTrue(rules.ext[0], rules.ext[0].contains("display: none !important"))
    }

    @Test
    fun proceduralSelectorsAreCarried() {
        val e = engine("site.com#?#div:matches-path(/video/)\nsite.com#?#:xpath(//div[@id='ad'])\n")
        val ext = e.cosmeticRulesFor("site.com").ext
        assertEquals(2, ext.size)
        assertTrue(ext.any { it.contains(":matches-path(") })
        assertTrue(ext.any { it.contains(":xpath(") })
    }

    @Test
    fun scriptletWhitelist() {
        val e = engine("site.com##+js(set-constant, foo.bar, 1)\nsite.com##+js(evil-eval, x)\n")
        val rules = e.cosmeticRulesFor("site.com")
        assertEquals(1, rules.scriptlets.size)
        assertEquals("set-constant", rules.scriptlets[0].name)
        assertEquals(listOf("foo.bar", "1"), rules.scriptlets[0].args)
        val e2 = engine("site.com##+js(prevent-fetch, ads.example)\nsite.com##+js(no-setTimeout-if, /adblock/)\n")
        assertEquals(
            listOf("prevent-fetch", "no-settimeout-if"),
            e2.cosmeticRulesFor("site.com").scriptlets.map { it.name },
        )
    }

    @Test
    fun cosmeticExceptionRemovesGenericRule() {
        val e = engine("##.ad\nsite.com#@#.ad\n")
        assertFalse(e.cssFor("site.com").contains(".ad"))
        assertTrue(e.cssFor("other.com").contains(".ad"))
    }

    @Test
    fun unsafeSelectorsAreSkipped() {
        val list = AdParser.parse("##div{}\n##a;b\n##.ok\n")
        val e = AdEngine(listOf(list))
        val css = e.cssFor("a.com")
        assertTrue(css.contains(".ok"))
        assertFalse(css.contains("div{"))
        assertFalse(css.contains("a;b"))
    }

    @Test
    fun badfilterDisablesMatchingRule() {
        val e = engine("||ads.example^\n||ads.example^\$badfilter\n")
        assertFalse(e.shouldBlock("https://ads.example/a.js", "site.com", null))
        // 只禁用完全相同的规则，不会误伤别的
        val other = engine("||ads.example^\n||tracker.example^\$badfilter\n")
        assertTrue(other.shouldBlock("https://ads.example/a.js", "site.com", null))
        assertFalse(other.shouldBlock("https://tracker.example/a.js", "site.com", null))
    }

    @Test
    fun badfilterIgnoresOptionOrderAndCase() {
        val e = engine("||ads.example^\$important,third-party\n||ADS.example^\$THIRD-PARTY,important,badfilter\n")
        assertFalse(e.shouldBlock("https://ads.example/a.js", "site.com", null))
        // 去掉 badfilter 后与目标不一致：仍然生效
        val still = engine("||ads.example^\$third-party\n||ads.example^\$important,badfilter\n")
        assertTrue(still.shouldBlock("https://ads.example/a.js", "site.com", null))
    }

    @Test
    fun regexRulesAndSafety() {
        val e = engine("/ads-[0-9]+\\.js/\n")
        assertTrue(e.shouldBlock("https://x/ads-123.js", "site.com", null))
        assertFalse(e.shouldBlock("https://x/banner.js", "site.com", null))

        // 正则例外
        val ex = engine("/ads-[0-9]+/\n@@/ads-123/\n")
        assertFalse(ex.shouldBlock("https://x/ads-123.js", "site.com", null))
        assertTrue(ex.shouldBlock("https://x/ads-999.js", "site.com", null))

        // 不安全正则直接跳过（嵌套量词）
        val unsafe = engine("/(a+)+/\n")
        assertFalse(unsafe.shouldBlock("https://x/aaaa", "site.com", null))

        // 默认大小写不敏感，$match-case 打开后区分
        val ci = engine("/AdsBanner/\n")
        assertTrue(ci.shouldBlock("https://x/adsbanner.js", "site.com", null))
        val cs = engine("/AdsBanner/\$match-case\n")
        assertFalse(cs.shouldBlock("https://x/adsbanner.js", "site.com", null))
        assertTrue(cs.shouldBlock("https://x/AdsBanner.js", "site.com", null))
    }

    @Test
    fun redirectRulesProduceDecision() {
        val e = engine("||ads.example^\$redirect=noop.js\n")
        val d = e.decide("https://ads.example/a.js", "site.com", null)
        assertEquals("noop.js", d?.redirect)
        // $redirect 仍然是拦截，只是返回空资源而不是 204
        assertTrue(e.shouldBlock("https://ads.example/a.js", "site.com", null))

        // 例外规则优先
        val ex = engine("||ads.example^\$redirect=noop.js\n@@||ads.example^\n")
        assertNull(ex.decide("https://ads.example/a.js", "site.com", null))
    }

    @Test
    fun tokenIndexedRulesMatch() {
        // 无锚点、literal >= 4：走 token 倒排索引（banner）
        val e = engine("ads/banner*.png\n")
        assertTrue(e.shouldBlock("https://cdn.example/ads/banner-1.png", "site.com", null))
        assertFalse(e.shouldBlock("https://cdn.example/ads/logo-1.png", "site.com", null))
        // 多个规则共用 token 时桶内逐条比较
        val multi = engine("ads/banner*.png\nads/banner*.gif\n")
        assertTrue(multi.shouldBlock("https://cdn.example/ads/banner-2.gif", "site.com", null))
    }

    @Test
    fun hostsFileRules() {
        val e = engine("0.0.0.0 ads.example.com\n")
        assertTrue(e.shouldBlock("https://ads.example.com/a.js", "site.com", null))
        assertFalse(e.shouldBlock("https://example.com/a.js", "site.com", null))
    }

    @Test
    fun extendedExceptions() {
        val e = engine("##div:has-text(Ad)\n")
        val g = e.cosmeticRulesFor("site.com")
        assertEquals(1, g.ext.size)
        // 通用扩展规则在例外站点被移除
        val e2 = engine("##div:has-text(Ad)\nsite.com#@?#div:has-text(Ad)\n")
        assertTrue(e2.cosmeticRulesFor("site.com").ext.isEmpty())
        assertFalse(e2.cosmeticRulesFor("other.com").ext.isEmpty())
    }
}
