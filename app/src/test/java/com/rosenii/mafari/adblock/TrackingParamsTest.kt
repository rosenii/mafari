/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackingParamsTest {
    @Test
    fun stripsKnownParamsAndKeepsOthersInOrder() {
        assertEquals(
            "https://a.test/p?id=7&page=2",
            TrackingParams.strip("https://a.test/p?utm_source=x&id=7&fbclid=abc&page=2&UTM_Medium=m"),
        )
    }

    @Test
    fun dropsQuestionMarkWhenNothingLeft() {
        assertEquals("https://a.test/p", TrackingParams.strip("https://a.test/p?gclid=1&utm_campaign=c"))
    }

    @Test
    fun keepsFragmentUntouched() {
        assertEquals("https://a.test/p#access_token=zzz&utm_x=1", TrackingParams.strip("https://a.test/p?fbclid=1#access_token=zzz&utm_x=1"))
        // 片段里的 ? 不是查询串
        assertNull(TrackingParams.strip("https://a.test/p#/route?utm_source=x"))
    }

    @Test
    fun leavesCleanAndNonWebUrlsAlone() {
        assertNull(TrackingParams.strip("https://a.test/p?id=1&ref=home&source=nav"))
        assertNull(TrackingParams.strip("https://a.test/p"))
        assertNull(TrackingParams.strip("https://a.test/p?"))
        assertNull(TrackingParams.strip("mailto:x@y.z?utm_source=a"))
        assertNull(TrackingParams.strip("https://a.test/p?utm_=1"))
    }

    @Test
    fun valuelessAndEncodedParams() {
        assertEquals("https://a.test/?q=a%26b", TrackingParams.strip("https://a.test/?q=a%26b&gclid"))
    }
}
