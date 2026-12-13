/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.browser.AutoCleaner
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 自动清理：各档位对应的清理起点 */
class AutoCleanerTest {
    private val now = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 13, 16, 56, 30); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun offHasNoCutoff() = assertNull(AutoCleaner.cutoffFor(AutoCleaner.OFF, 123L, now))

    @Test fun sessionUsesSessionStart() = assertEquals(123L, AutoCleaner.cutoffFor(AutoCleaner.SESSION, 123L, now))

    @Test fun sixHoursBack() = assertEquals(now - 6 * 3_600_000L, AutoCleaner.cutoffFor(AutoCleaner.HOURS6, 0L, now))

    @Test fun todayIsLocalMidnight() {
        val c = Calendar.getInstance().apply { timeInMillis = AutoCleaner.cutoffFor(AutoCleaner.TODAY, 0L, now)!! }
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY)); assertEquals(0, c.get(Calendar.MINUTE))
        assertEquals(13, c.get(Calendar.DAY_OF_MONTH))
    }
}
