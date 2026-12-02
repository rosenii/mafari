/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.dsh.miuixbrowser.i18n.tr
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全屏强制告知的通用内容：标题 + 导语 + 编号条款 + 责任说明 + 勾选同意 + 「同意并继续 / 不同意」。
 * 不勾选就不能点同意；调用方负责决定「不同意」之后去哪（一般是关掉当前功能入口）。
 * 所有文案由调用方传入（已经过 tr）。
 */
@Composable
fun ConsentNoticeContent(
    title: String,
    intro: String,
    itemsHeader: String,
    items: List<String>,
    statementHeader: String,
    statements: List<String>,
    confirmPrompt: String,
    checkboxText: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    var agreed by remember { mutableStateOf(false) }
    val body = MiuixTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            // 吞掉所有点击，防止穿透到下面的页面
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Text(text = title, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = body)
                Spacer(Modifier.height(16.dp))
                Text(text = intro, fontSize = 15.sp, lineHeight = 23.sp, color = body)
                Spacer(Modifier.height(16.dp))
                Text(text = itemsHeader, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = body)
                Spacer(Modifier.height(8.dp))
                items.forEachIndexed { i, t ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(text = "${i + 1}.", fontSize = 15.sp, lineHeight = 23.sp, color = body, modifier = Modifier.width(24.dp))
                        Text(text = t, fontSize = 15.sp, lineHeight = 23.sp, color = body, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(text = statementHeader, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = body)
                statements.forEach {
                    Spacer(Modifier.height(8.dp))
                    Text(text = it, fontSize = 15.sp, lineHeight = 23.sp, color = body)
                }
                Spacer(Modifier.height(16.dp))
                Text(text = confirmPrompt, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = body)
            }

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { agreed = !agreed }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        state = if (agreed) ToggleableState.On else ToggleableState.Off,
                        onClick = { agreed = !agreed },
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(text = checkboxText, fontSize = 14.sp, lineHeight = 20.sp, color = body, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                AppDialogButton(
                    onClick = onAccept,
                    enabled = agreed,
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(text = tr("同意并继续"), style = MiuixTheme.textStyles.button) }
                Spacer(Modifier.height(10.dp))
                AppDialogButton(onClick = onDecline, modifier = Modifier.fillMaxWidth()) {
                    Text(text = tr("不同意，返回"), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** 全屏窗口（盖住状态栏以外的整个屏幕，包括浏览器的各种弹层）。返回键 = 不同意；点空白处不会关闭。 */
@Composable
fun FullScreenConsentDialog(
    show: Boolean,
    onDecline: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!show) return
    Dialog(
        onDismissRequest = onDecline,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) { content() }
}
