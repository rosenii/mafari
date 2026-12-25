/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.R
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.sync.fxa.FxaSync
import com.rosenii.mafari.sync.fxa.FxaUi
import com.rosenii.mafari.util.hostOf
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/** 展开后最多直接列出多少个，其余提示去 Firefox 账户同步中心查看。 */
internal const val SYNCED_TABS_PREVIEW_LIMIT = 10

internal class SyncedTabItem(
    val title: String,
    val url: String,
    /** 来自哪台设备 */
    val deviceName: String,
    /** 标签最近一次使用时间（毫秒）；同步数据里没有「打开时间」 */
    val lastUsed: Long,
    val deviceKind: com.rosenii.mafari.sync.fxa.DeviceKind,
)

/**
 * 其他设备的标签页（仅 http / https、按网址去重、最近使用的在前）。
 * 普通 lite（没有 Firefox 同步）/ 未登录 / 没有其他设备的标签页时返回空列表，调用方据此隐藏整个框。
 * 读取的是 Compose 状态，同步完成后会自动重组。
 */
internal fun syncedTabsFromOtherDevices(
    settings: AppSettings,
    /** true：忽略「不再显示」和「清空标签页」，返回全部（弹窗里「清空」要拿到当前全部网址） */
    ignoreDismissed: Boolean = false,
): List<SyncedTabItem> {
    if (!EngineSupport.SYNC_BUNDLED) return emptyList()
    if (FxaSync.ui !is FxaUi.SignedIn) return emptyList()
    if (!ignoreDismissed && settings.syncedTabsBannerHidden) return emptyList()
    val dismissed = if (ignoreDismissed) emptySet() else settings.dismissedSyncedTabs
    val out = ArrayList<SyncedTabItem>()
    for (device in FxaSync.remoteDevices) {
        val name = device.name.ifBlank { tr("未知设备") }
        for (t in device.tabs) {
            if (!t.url.startsWith("http", ignoreCase = true)) continue
            if (t.url in dismissed) continue
            out += SyncedTabItem(t.title.ifBlank { t.url }, t.url, name, t.lastUsed, device.kind)
        }
    }
    // 先排序再去重：同一网址在多台设备上时，保留最近用过的那台
    return out.sortedByDescending { it.lastUsed }.distinctBy { it.url }
}

/** 重新读取其他设备的标签页（本地同步库，不联网）；没有同步的安装包什么都不做。 */
internal fun syncedTabsReload() {
    if (EngineSupport.SYNC_BUNDLED) FxaSync.reloadRemoteTabs()
}

/** 立即联网同步其他设备的标签页（打开标签列表弹窗时）；没有同步的安装包什么都不做。 */
internal fun syncedTabsRefreshNow() {
    if (EngineSupport.SYNC_BUNDLED) FxaSync.refreshRemoteTabsNow()
}

/**
 * 标签列表顶部的「xx 个来自其他设备的标签页」圆角框。
 * 放在标签列表（LazyColumn）的第一项里，随列表一起滚动，所以不改变 sheet 头部，
 * 头部的渐进模糊带照常处理滚到它下面的内容。点击展开，默认列出前 [SYNCED_TABS_PREVIEW_LIMIT] 个。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SyncedTabsBanner(
    tabs: List<SyncedTabItem>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (SyncedTabItem) -> Unit,
    onOpenSyncCenter: () -> Unit,
    /** 长按标题行：弹出「不再显示 / 清空标签页」 */
    onLongPress: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** 标签卡片标题行同款模糊材质的采样源；为 null（关闭模糊 / 无采样）时退回半透明纯色底，和卡片标题行一致 */
    blurBackdrop: LayerBackdrop? = null,
) {
    val shown = tabs.take(SYNCED_TABS_PREVIEW_LIMIT)
    val rest = tabs.size - shown.size
    // 左箭头：收起时转成朝右，展开时朝下
    val rotation by animateFloatAsState(if (expanded) 270f else 180f, label = "syncedTabsArrow")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(16.dp)
            // 与标签卡片的标题行同一套材质（见 TabCard）：玻璃模糊底，没有采样源时退回半透明纯色
            .then(
                if (blurBackdrop != null) {
                    Modifier.glassPanel(
                        backdrop = blurBackdrop,
                        shape = GlassShape(0.dp),
                        style = GlassLook.style(isAppDarkTheme()),
                        material = GlassLook.material(isAppDarkTheme()),
                        stroke = GlassEdgeStrokes.forTheme(isAppDarkTheme()),
                        shading = GlassLook.shading(),
                    )
                } else {
                    Modifier.background(MiuixTheme.colorScheme.surface.copy(alpha = 0.55f))
                },
            )
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onToggle, onLongClick = onLongPress)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 与设置页「Firefox帐户同步」同款：橙色圆角底 + 白色狐狸
            Box(
                modifier = Modifier.size(24.dp).squircleClip(7.dp).background(Color(0xFFFF9500)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_fox),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = tr("{0} 个来自其他设备的标签页", tabs.size),
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                contentDescription = if (expanded) tr("收起") else tr("展开"),
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation },
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.Top) {
                shown.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(item) }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 24dp 占位与标题行的火狐图标同宽，图标居中、文字左缘对齐
                        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                            TabSiteIcon(url = item.url, size = 18.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 15.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hostOf(item.url).ifBlank { item.url },
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        DeviceCapsule(item.deviceName, blurBackdrop, Modifier.width(88.dp), item.deviceKind)
                    }
                }
                if (rest > 0) {
                    Text(
                        text = tr("还有 {0} 个未显示，请前往 Firefox 账户同步中心查看", rest),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSyncCenter)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/** 设备名玻璃胶囊：宽度由 [modifier] 限定，名字放不下时横向滚动。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DeviceCapsule(
    name: String,
    blurBackdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    kind: com.rosenii.mafari.sync.fxa.DeviceKind,
) {
    val dark = isAppDarkTheme()
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(shape)
            .then(
                if (blurBackdrop != null) {
                    Modifier.glassPanel(
                        backdrop = blurBackdrop,
                        shape = GlassShape(0.dp),
                        style = GlassLook.style(dark),
                        material = GlassLook.material(dark),
                        stroke = GlassEdgeStrokes.forTheme(dark),
                        shading = GlassLook.shading(),
                    )
                } else {
                    Modifier
                },
            )
            // 叠一层淡色和细描边，让胶囊在同材质的外框上也看得清
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = if (dark) 0.18f else 0.6f), shape)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.basicMarquee(iterations = Int.MAX_VALUE), verticalAlignment = Alignment.CenterVertically) {
            DeviceKindIcon(kind, 11.sp, MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(
                text = name,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
