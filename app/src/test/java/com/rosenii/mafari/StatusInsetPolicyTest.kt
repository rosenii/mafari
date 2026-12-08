/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.ui.StatusInsetPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 状态栏留白 / 拉伸取样：拉伸只在页面加载完成后的初始状态、以及滑回顶部并稳定之后使用；滑动过程中不拉伸 */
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

    @Test fun backAtTopRearmsOnlyAfterItSettles() {
        // 刚滑回顶部、还没稳定：保持已用掉（滑动 / 页面重排抖动中不恢复留白，否则反馈成闪烁）
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = true, quietAtTop = false))
        // 稳定停住后：重新武装，页面自带的顶栏回落到状态栏下面
        assertFalse(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = true, quietAtTop = true))
        // 不在顶部：不管怎样都保持已用掉
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = false, quietAtTop = true))
    }

    @Test fun breakerKeepsSpentWithinThisLoad() {
        // 熔断：重新武装后很快又被用掉说明页面在顶部附近反复抖动，本次加载内不再恢复
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = true, atTop = true, quietAtTop = true, locked = true))
    }

    @Test fun navigationRearmsButLoadingJitterDoesNot() {
        // 换页：重新武装
        assertFalse(StatusInsetPolicy.nextSpent(true, loading = true, hasPage = true, atTop = false, navigated = true))
        // 回到主页（没有页面）也重新武装
        assertFalse(StatusInsetPolicy.nextSpent(true, loading = false, hasPage = false, atTop = false))
        // 没换页、页面滑到中段时 loading 抖一下：保持已用掉，不能重新拉伸实时取样
        assertTrue(StatusInsetPolicy.nextSpent(true, loading = true, hasPage = true, atTop = false))
        // 加载中武装状态保持武装（不在加载过程中用掉）
        assertFalse(StatusInsetPolicy.nextSpent(false, loading = true, hasPage = true, atTop = false))
    }

    @Test fun snapshotOnlyWhenPageIsBelowStatusBar() {
        // 未滑动 / 回到顶部
        assertTrue(StatusInsetPolicy.useSnapshot(true, collapsed = false, stretchArmed = true, keepStatusInset = false))
        // 带固定顶栏：滑动后仍用
        assertTrue(StatusInsetPolicy.useSnapshot(true, collapsed = false, stretchArmed = false, keepStatusInset = true))
        // 网页已铺进状态栏：走直接取样的渐进模糊
        assertFalse(StatusInsetPolicy.useSnapshot(true, collapsed = true, stretchArmed = false, keepStatusInset = false))
        // 主页
        assertFalse(StatusInsetPolicy.useSnapshot(false, collapsed = false, stretchArmed = true, keepStatusInset = false))
    }

    @Test fun parseColor() {
        assertEquals(0xFF102030.toInt(), StatusInsetPolicy.parseColor("\"16,32,48\""))
        assertEquals(0xFFFFFFFF.toInt(), StatusInsetPolicy.parseColor("255,255,255"))
        assertNull(StatusInsetPolicy.parseColor("\"\""))
        assertNull(StatusInsetPolicy.parseColor("null"))
        assertNull(StatusInsetPolicy.parseColor("1,2"))
        assertNull(StatusInsetPolicy.parseColor("1,2,300"))
        assertNull(StatusInsetPolicy.parseColor(null))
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
