/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.sync.fxa.FxaDiag
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.sync.fxa.PDevice
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 系统分享面板点了「发送到设备」后，交给主界面弹出的待发送页面。只存在进程内。 */
internal object PendingSendTab {
    class Request(val title: String, val url: String)

    var request by mutableStateOf<Request?>(null)
        private set
    var show by mutableStateOf(false)
        private set

    fun open(title: String, url: String) {
        request = Request(title, url)
        show = true
    }

    fun dismiss() {
        show = false
    }

    fun clear() {
        if (!show) request = null
    }
}

/**
 * 「发送到设备」弹窗：走 [AppBottomSheet] 抽象层，和主界面其他 sheet 一样采样页面背景。
 * 勾选设备后点底部「发送」，把页面作为 Send Tab 发过去。
 */
@Composable
internal fun SendTabSheet(backdrop: Backdrop?) {
    val app = LocalContext.current.applicationContext
    val request = PendingSendTab.request
    /** null = 还在读取 */
    var devices by remember(request) { mutableStateOf<List<PDevice>?>(null) }

    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        FxaSync.init(app)
        val list = FxaSync.loadDevices()
        FxaDiag.add("分享面板「发送到设备」：读到设备 ${list?.size ?: "未登录"}")
        val problem = when {
            list == null -> tr("请先在 Mafari 里登录 Firefox 帐户")
            list.isEmpty() -> tr("没有其他设备：请在其他设备上登录同一个 Firefox 帐户")
            else -> null
        }
        if (problem == null) {
            devices = list
        } else {
            Toast.makeText(app, problem, Toast.LENGTH_LONG).show()
            PendingSendTab.dismiss()
        }
    }

    AppBottomSheet(
        show = PendingSendTab.show,
        title = tr("发送到设备"),
        backdrop = backdrop,
        onDismissRequest = { PendingSendTab.dismiss() },
        onDismissFinished = { PendingSendTab.clear() },
    ) {
        DeviceList(
            devices = devices,
            onSend = { list ->
                // 收起动画期间的重复点击不再发送
                if (PendingSendTab.show && request != null && list.isNotEmpty()) {
                    PendingSendTab.dismiss()
                    send(app, list, request.title, request.url)
                }
            },
        )
    }
}

private fun send(app: Context, list: List<PDevice>, title: String, url: String) {
    FxaSync.sendTabToAll(list, title, url) { ok ->
        Handler(Looper.getMainLooper()).post {
            val message = when {
                ok == 0 -> tr("发送失败")
                ok < list.size -> tr("已发送到 {0}/{1} 台设备", ok, list.size)
                list.size == 1 -> tr("已发送到 {0}", list[0].name)
                else -> tr("已发送到 {0} 台设备", ok)
            }
            Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun DeviceList(devices: List<PDevice>?, onSend: (List<PDevice>) -> Unit) {
    var selected by remember { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        if (devices == null) {
            Text(
                text = tr("正在读取设备…"),
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            return@Column
        }
        val toggle = { id: String -> selected = if (id in selected) selected - id else selected + id }
        if (devices.size > 1) {
            val all = selected.size == devices.size
            Text(
                text = if (all) tr("取消全选") else tr("全选"),
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable { selected = if (all) emptySet() else devices.mapTo(HashSet()) { it.id } }
                    .padding(8.dp),
            )
        }
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(devices, key = { it.id }) { d ->
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { toggle(d.id) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DeviceKindIcon(d.kind, 16.sp)
                        Text(text = d.name, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(10.dp))
                        Checkbox(
                            state = if (d.id in selected) ToggleableState.On else ToggleableState.Off,
                            onClick = { toggle(d.id) },
                        )
                    }
                }
            }
        }
        val chosen = devices.filter { it.id in selected }
        AppDialogButton(
            onClick = { onSend(chosen) },
            enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            role = top.yukonga.miuix.kmp.glass.GlassDialogButtonRole.Primary,
        ) {
            Text(
                text = if (chosen.isEmpty()) tr("发送") else tr("发送（{0}）", chosen.size),
                style = MiuixTheme.textStyles.button,
            )
        }
    }
}
