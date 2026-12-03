/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 通知栏 / 焦点通知上的暂停、取消按钮 */
class DownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id <= 0L) return
        // 进程被杀后只被通知按钮拉起时，任务列表还没从磁盘恢复
        Downloader.init(context)
        when (intent.action) {
            ACTION_PAUSE -> Downloader.pause(id)
            ACTION_RESUME -> Downloader.resume(context, id)
            ACTION_CANCEL -> Downloader.delete(context, id)
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.rosenii.mafari.download.PAUSE"
        const val ACTION_RESUME = "com.rosenii.mafari.download.RESUME"
        const val ACTION_CANCEL = "com.rosenii.mafari.download.CANCEL"
        const val EXTRA_ID = "task_id"
    }
}
