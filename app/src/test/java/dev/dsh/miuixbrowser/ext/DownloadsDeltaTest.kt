/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ext

import dev.dsh.miuixbrowser.download.DownloadState
import dev.dsh.miuixbrowser.download.DownloadTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM：downloads.onChanged 的 delta 只包含真正变化的字段。 */
class DownloadsDeltaTest {
    private fun task(
        id: Long = 7,
        name: String = "a.bin",
        url: String = "https://example.com/a.bin",
        state: DownloadState = DownloadState.RUNNING,
        bytes: Long = 0,
        total: Long = 0,
        error: String? = null,
    ) = DownloadTask(id = id, name = name, url = url, state = state, bytes = bytes, total = total, error = error)

    @Test fun reportsStateAndByteChanges() {
        val prev = task(bytes = 10, total = 100)
        val cur = prev.copy(state = DownloadState.DONE, bytes = 100)
        val d = DownloadsApi.delta(cur, prev)!!
        assertEquals(7L, d.getLong("id"))
        assertEquals("in_progress", d.getJSONObject("state").getString("previous"))
        assertEquals("complete", d.getJSONObject("state").getString("current"))
        assertEquals(10L, d.getJSONObject("bytesReceived").getLong("previous"))
        assertEquals(100L, d.getJSONObject("bytesReceived").getLong("current"))
        // 这些字段没变，不应出现在 delta 里
        assertTrue(!d.has("filename"))
        assertTrue(!d.has("paused"))
    }

    @Test fun noChangeReturnsNull() {
        val prev = task(bytes = 42, total = 100)
        assertNull(DownloadsApi.delta(prev.copy(), prev))
    }

    @Test fun errorAndPauseAreReported() {
        val prev = task()
        val paused = prev.copy(state = DownloadState.PAUSED)
        val d1 = DownloadsApi.delta(paused, prev)!!
        assertEquals("interrupted", d1.getJSONObject("state").getString("current"))
        assertEquals(true, d1.getJSONObject("paused").getBoolean("current"))

        val failed = paused.copy(state = DownloadState.FAILED, error = "HTTP 404")
        val d2 = DownloadsApi.delta(failed, paused)!!
        assertEquals("HTTP 404", d2.getJSONObject("error").getString("current"))
        assertTrue(d2.getJSONObject("error").isNull("previous"))
    }

    @Test fun filenameAndMimeChanges() {
        val prev = task()
        val cur = prev.copy(name = "b.bin", mime = "application/octet-stream")
        val d = DownloadsApi.delta(cur, prev)!!
        assertEquals("a.bin", d.getJSONObject("filename").getString("previous"))
        assertEquals("b.bin", d.getJSONObject("filename").getString("current"))
        assertEquals("application/octet-stream", d.getJSONObject("mime").getString("current"))
    }
}
