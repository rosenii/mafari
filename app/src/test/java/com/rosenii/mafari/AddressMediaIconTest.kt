/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.ui.AddressIcon
import com.rosenii.mafari.ui.AddressIcons
import com.rosenii.mafari.ui.addressIconsWidth
import com.rosenii.mafari.ui.resolveAddressIcons
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 地址栏左侧图标的分配：默认共用一个位置（下载 > 媒体 > 翻译 > 阅读 > 脚本）；
 * 有媒体 / 可阅读又有下载任务时左右并列（媒体或阅读在左，下载在右），翻译开启后翻译替换下载。
 */
class AddressMediaIconTest {
    private fun icons(
        download: Boolean = false,
        media: Boolean = false,
        translate: Boolean = false,
        reader: Boolean = false,
        scripts: Boolean = false,
        editing: Boolean = false,
    ) = resolveAddressIcons(
        downloadVisible = download,
        mediaVisible = media,
        translateVisible = translate,
        readerVisible = reader,
        scriptsRunning = scripts,
        editing = editing,
    )

    @Test fun nothingToShow() {
        assertEquals(AddressIcons(null), icons())
    }

    @Test fun singleIconPriorityUnchanged() {
        assertEquals(AddressIcons(AddressIcon.Download), icons(download = true))
        assertEquals(AddressIcons(AddressIcon.Media), icons(media = true))
        assertEquals(AddressIcons(AddressIcon.Media), icons(media = true, translate = true, reader = true))
        assertEquals(AddressIcons(AddressIcon.Translate), icons(translate = true, reader = true, scripts = true))
        assertEquals(AddressIcons(AddressIcon.Reader), icons(reader = true, scripts = true))
        assertEquals(AddressIcons(AddressIcon.Scripts), icons(scripts = true))
        // 只有下载 + 翻译（没有媒体 / 阅读）：仍是下载优先、单图标
        assertEquals(AddressIcons(AddressIcon.Download), icons(download = true, translate = true))
    }

    @Test fun mediaAndDownloadSideBySide() {
        assertEquals(AddressIcons(AddressIcon.Media, AddressIcon.Download), icons(media = true, download = true))
    }

    @Test fun readerAndDownloadSideBySide() {
        assertEquals(AddressIcons(AddressIcon.Reader, AddressIcon.Download), icons(reader = true, download = true))
        // 媒体和阅读都有：媒体优先占左位
        assertEquals(AddressIcons(AddressIcon.Media, AddressIcon.Download), icons(media = true, reader = true, download = true))
    }

    @Test fun translateReplacesDownloadInPair() {
        assertEquals(AddressIcons(AddressIcon.Media, AddressIcon.Translate), icons(media = true, download = true, translate = true))
        assertEquals(AddressIcons(AddressIcon.Reader, AddressIcon.Translate), icons(reader = true, download = true, translate = true))
    }

    @Test fun hiddenWhileEditing() {
        assertEquals(AddressIcons(null), icons(media = true, download = true, translate = true, editing = true))
    }

    @Test fun widthGrowsWithIconCount() {
        assertEquals(0f, addressIconsWidth(0).value, 0f)
        assertEquals(26f, addressIconsWidth(1).value, 0f)
        assertEquals(54f, addressIconsWidth(2).value, 0f)
        assertEquals(2, icons(media = true, download = true).count)
    }
}
