/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.ui.StatusInsetPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 状态栏留白 / 拉伸取样：拉伸只在页面加载完成后、第一次滑动之前用一次；之后（含滑回顶部）直到页面重新加载都不再拉伸 */
class StatusInsetPolicyTest {
    private fun collapsed(imm: Boolean = false, keep: Boolean = false, band: Boolean = true, page: Boolean = true, armed: Boolean) =
        StatusInsetPolicy.collapsed(imm, keep, band, page, armed)

    @Test fun initialArmedKeepsInsetAndStretches() {
        val c = collapsed(armed = true)
        assertFalse(c)
        assertTrue(StatusInsetPolicy.stretched(true, false, c))
    }

    @Test fun spentCollapsesEvenWhenBarIsShown() {
        // 下滑唤出栏（imm = false）：已用掉就不能把留白放回来
        val c = collapsed(imm = false, armed = false)
        assertTrue(c)
        assertFalse(StatusInsetPolicy.stretched(false, false, c))
    }

    @Test fun scrollingDownWithBarHiddenCollapses() {
        val c = collapsed(imm = true, armed = false)
        assertTrue(c)
        assertFalse(StatusInsetPolicy.stretched(false, false, c))
    }

    @Test fun pageWithFixedTopBarAlwaysKeepsInsetAndStretches() {
        val c = collapsed(imm = true, keep = true, armed = false)
        assertFalse(c)
        assertTrue(StatusInsetPolicy.stretched(false, true, c))
    }

    @Test fun homePageAndInactiveBandAreNotCollapsedByScroll() {
        assertFalse(collapsed(page = false, armed = false))
        assertFalse(collapsed(band = false, armed = false))
    }

    @Test fun spentOnlyAfterLoadedAndLeavingTop() {
        // 加载中：即使滚动位置不在顶部也不用掉（导航后偏移还没重置 / 页面在重排）
        assertFalse(StatusInsetPolicy.nextSpent(false, loading = true, hasPage = true, atTop = false))
        // 加载完成仍在顶部：保持武装
        assertFalse(StatusInsetPolicy.nextSpent(false, loading = false, hasPage = true, atTop = true))
        // 加载完成后第一次离开顶部：用掉
        assertTrue(StatusInsetPolicy.nextSpent(false, loading = false, hasPage = true, atTop = false))
    }

    @Test fun spentStaysSpentWhenBackAtTop() {
        // 滑回顶部（或页面重排把偏移抖回顶部）不能重新拉伸——这正是闪烁的来源
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = true))
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = false))
    }

    @Test fun reloadOrNavigationRearms() {
        assertFalse(StatusInsetPolicy.nextSpent(true, loading = true, hasPage = true, atTop = false))
        // 回到主页（没有页面）也重新武装
        assertFalse(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = false, atTop = false))
    }

    @Test fun atTopHasHysteresis() {
        // 在顶部：偏移 ≤ 12 仍算在顶部；离开后要回到 ≤ 6 才算回来，阈值附近抖动不会来回切换
        assertTrue(StatusInsetPolicy.atTop(true, 12, true))
        assertFalse(StatusInsetPolicy.atTop(true, 13, true))
        assertFalse(StatusInsetPolicy.atTop(false, 7, true))
        assertTrue(StatusInsetPolicy.atTop(false, 6, true))
        assertTrue(StatusInsetPolicy.atTop(false, 100, false)) // 没有页面视为在顶部
    }
}
