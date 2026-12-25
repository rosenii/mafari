/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.sync.fxa.FxaDiag
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.sync.fxa.PDevice
import com.rosenii.mafari.ui.AppBottomSheet
import com.rosenii.mafari.ui.AppDialogButton
import com.rosenii.mafari.ui.LocalBlurMode
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Checkbox
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * 系统分享面板里「发送到设备」的落点（和 Firefox 一样作为分享面板的自定义操作出现）。
 * 透明页 + 底部弹出的设备列表：勾选设备后点底部「发送」，把页面作为 Send Tab 发过去。
 */
class SendTabActivity : ComponentActivity() {

    /** null = 还在读取 */
    private var devices by mutableStateOf<List<PDevice>?>(null)
    private var show by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (!EngineSupport.SYNC_BUNDLED || !url.startsWith("http")) {
            finish()
            return
        }
        FxaSync.init(this)

        setContent {
            val settings = remember { appContainer.settings }
            val mode = when (settings.themeMode) {
                1 -> ColorSchemeMode.Light
                2 -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            }
            val themeController = remember(mode) { ThemeController(mode) }
            MiuixTheme(controller = themeController) {
                com.rosenii.mafari.ui.GlassLook.update(settings.blurMode, settings.glassParams)
                CompositionLocalProvider(
                    LocalBlurMode provides settings.blurMode,
                    com.rosenii.mafari.ui.LocalGlassParams provides settings.glassParams,
                    com.rosenii.mafari.ui.LocalLiquidParams provides settings.liquidParams,
                ) {
                    Scaffold(containerColor = Color.Transparent) {
                        AppBottomSheet(
                            show = show,
                            title = tr("发送到设备"),
                            backdrop = null,
                            onDismissRequest = { show = false },
                            onDismissFinished = { finish() },
                        ) {
                            DeviceList(devices = devices, onSend = { send(it, title, url) })
                        }
                    }
                }
            }
        }

        lifecycleScope.launch {
            val list = FxaSync.loadDevices()
            FxaDiag.add("分享面板「发送到设备」：读到设备 ${list?.size ?: "未登录"}")
            when {
                list == null -> quit(tr("请先在 Mafari 里登录 Firefox 帐户"))
                list.isEmpty() -> quit(tr("没有其他设备：请在其他设备上登录同一个 Firefox 帐户"))
                else -> devices = list
            }
        }
    }

    private fun quit(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun send(list: List<PDevice>, title: String, url: String) {
        if (!show || list.isEmpty()) return // 收起动画期间的重复点击
        show = false
        val app = applicationContext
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

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"
    }
}

@androidx.compose.runtime.Composable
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
                        com.rosenii.mafari.ui.DeviceKindIcon(d.kind, 16.sp)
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
