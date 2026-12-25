/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.rosenii.mafari.sync.fxa.DeviceKind
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.PhoneBackupRestore
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 设备类型图标，放在设备名前面，大小跟随 [fontSize]。类型未知时什么都不画。 */
@Composable
internal fun DeviceKindIcon(
    kind: DeviceKind,
    fontSize: TextUnit,
    tint: Color = MiuixTheme.colorScheme.onSurface,
) {
    val vector: ImageVector = when (kind) {
        DeviceKind.Computer -> MiuixIcons.Symbol.Computer.toImageVector()
        DeviceKind.Phone -> MiuixIcons.Symbol.PhoneBackupRestore.toImageVector()
        DeviceKind.Unknown -> return
    }
    val size = with(LocalDensity.current) { fontSize.toDp() }
    Icon(
        imageVector = vector,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.padding(end = 4.dp).size(size),
    )
}
