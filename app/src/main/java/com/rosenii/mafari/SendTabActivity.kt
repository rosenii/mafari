/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.ui.PendingSendTab

/**
 * 系统分享面板里「发送到设备」的落点（和 Firefox 一样作为分享面板的自定义操作出现）。
 * 本身不画界面：记下待发送的页面后回到 [MainActivity]，由主界面弹出设备列表，弹窗才能采样到页面背景。
 * 本 Activity 不导出，外部应用无法借它弹出发送框。
 */
class SendTabActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        // savedInstanceState 非空是系统重建，不重复弹出
        if (savedInstanceState == null && EngineSupport.SYNC_BUNDLED && url.startsWith("http")) {
            PendingSendTab.open(intent.getStringExtra(EXTRA_TITLE).orEmpty(), url)
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
        finish()
    }

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
    }
}
