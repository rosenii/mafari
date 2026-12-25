/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.data.AppSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 退出时清理的档位：与 [com.rosenii.mafari.browser.AutoCleaner] 的 OFF / SESSION / HOURS6 / TODAY 一一对应 */
private fun exitModeNames() = listOf(tr("关闭"), tr("本次"), tr("近 6 小时"), tr("当天"))

/** 设置页「自动清理」一行的摘要：哪些项开着 */
internal fun autoCleanSummary(s: AppSettings): String {
    val exit = listOf(s.autoCleanExitHistory, s.autoCleanExitDownloads, s.autoCleanExitFiles, s.autoCleanExitCookies, s.autoCleanExitSiteData).count { it > 0 }
    val launch = listOf(s.autoCleanLaunchAppCache, s.autoCleanLaunchDownloads, s.autoCleanLaunchSiteData).count { it }
    return when {
        exit == 0 && launch == 0 -> tr("未开启")
        else -> tr("退出时 {0} 项 · 启动时 {1} 项", exit, launch)
    }
}

/**
 * 设置 → 数据 → 自动清理。
 * 「退出时自动清理」：浏览记录 / 下载记录 / 已下载文件 / Cookies / 网站缓存数据 各自选择 关闭 / 本次 / 近 6 小时 / 当天；
 * 「启动时自动清理」：应用缓存 / 已下载文件 / 网站缓存数据 各一个开关。
 */
@Composable
fun AutoCleanScreen(settings: AppSettings, onBack: () -> Unit, blurEnabled: Boolean = true) {
    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val liquid = if (glass) liquidBackdrop else null
    val scrollBehavior = MiuixScrollBehavior()
    val topScrolled = rememberTopBarScrolled(scrollBehavior)
    val bd = if (glass) backdrop else null
    val modes = exitModeNames()

    // 开启「已下载文件」要先确认：它会删掉用户保存的文件
    var askDownloads by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLiquidBackdrop provides liquid) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                PageGlassTopBar(
                    title = tr("自动清理"),
                    backdrop = backdrop,
                    glass = glass,
                    scrollBehavior = scrollBehavior,
                    onBack = onBack,
                    backButton = {
                        LiquidGlassBackButton(backdrop = liquid, surfaceVisible = topScrolled, onClick = onBack)
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                        .kyantLayerBackdrop(liquidBackdrop)
                        .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .pageBackground()
                        .verticalScroll(rememberScrollState())
                        .padding(top = innerPadding.calculateTopPadding())
                        .padding(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                ) {
                    SmallTitle(text = tr("退出时自动清理"))
                    AutoCleanCard {
                        AppDropdownPreference(
                            backdrop = bd,
                            title = tr("浏览记录"),
                            summary = tr("退出应用时清除所选范围内的浏览历史"),
                            items = modes,
                            selectedIndex = settings.autoCleanExitHistory,
                            onSelectedIndexChange = { settings.updateAutoCleanExitHistory(it) },
                        )
                        AppDropdownPreference(
                            backdrop = bd,
                            title = tr("下载记录"),
                            summary = tr("只清除已完成 / 已失败的记录，不删除已下载的文件；未完成的任务保留"),
                            items = modes,
                            selectedIndex = settings.autoCleanExitDownloads,
                            onSelectedIndexChange = { settings.updateAutoCleanExitDownloads(it) },
                        )
                        AppDropdownPreference(
                            backdrop = bd,
                            title = tr("已下载文件"),
                            summary = tr("删除所选范围内下载完成的文件及其记录，无法恢复；未完成的任务保留"),
                            items = modes,
                            selectedIndex = settings.autoCleanExitFiles,
                            onSelectedIndexChange = { settings.updateAutoCleanExitFiles(it) },
                        )
                        AppDropdownPreference(
                            backdrop = bd,
                            title = tr("Cookies 数据"),
                            summary = tr("Cookie 没有时间信息，选择任意非关闭项都会清除全部 Cookie，登录状态会失效"),
                            items = modes,
                            selectedIndex = settings.autoCleanExitCookies,
                            onSelectedIndexChange = { settings.updateAutoCleanExitCookies(it) },
                        )
                        AppDropdownPreference(
                            backdrop = bd,
                            title = tr("网站缓存数据"),
                            summary = tr("网站缓存数据没有时间信息，选择任意非关闭项都会清除全部 localStorage / IndexedDB 等，不含 Cookie"),
                            items = modes,
                            selectedIndex = settings.autoCleanExitSiteData,
                            onSelectedIndexChange = { settings.updateAutoCleanExitSiteData(it) },
                        )
                    }
                    Hint(
                        tr("本次：本次启动以来产生的记录；近 6 小时：此刻往前 6 小时内；当天：今天 0 点以来。") +
                            tr("「退出」指返回退出或在最近任务里划掉应用；若应用被系统直接结束，会在下次启动时补做。"),
                    )

                    SmallTitle(text = tr("启动时自动清理"))
                    AutoCleanCard {
                        AppSwitchPreference(
                            title = tr("应用缓存"),
                            summary = tr("每次冷启动时清理应用缓存，不影响设置、书签、历史和 Cookie"),
                            checked = settings.autoCleanLaunchAppCache,
                            onCheckedChange = { settings.updateAutoCleanLaunchAppCache(it) },
                        )
                        AppSwitchPreference(
                            title = tr("已下载文件"),
                            summary = tr("每次冷启动时删除已下载完成的文件及其下载记录，无法恢复"),
                            checked = settings.autoCleanLaunchDownloads,
                            onCheckedChange = {
                                if (it) askDownloads = true else settings.updateAutoCleanLaunchDownloads(false)
                            },
                        )
                        AppSwitchPreference(
                            title = tr("网站缓存数据"),
                            summary = tr("每次冷启动时清除 localStorage / IndexedDB 等网站本地数据，不含 Cookie"),
                            checked = settings.autoCleanLaunchSiteData,
                            onCheckedChange = { settings.updateAutoCleanLaunchSiteData(it) },
                        )
                    }
                }

                AppGlassDialog(
                    show = askDownloads,
                    title = tr("启动时删除已下载文件"),
                    summary = tr("开启后，每次启动应用都会删除所有已下载完成的文件及记录，无法恢复。确定开启？"),
                    backdrop = bd,
                    onDismissRequest = { askDownloads = false },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppDialogButton(onClick = { askDownloads = false }, modifier = Modifier.weight(1f)) {
                            Text(text = tr("取消"), style = MiuixTheme.textStyles.button)
                        }
                        AppDialogButton(
                            onClick = {
                                askDownloads = false
                                settings.updateAutoCleanLaunchDownloads(true)
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) {
                            Text(text = tr("开启"), style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoCleanCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        insideMargin = PaddingValues(0.dp),
    ) { Column { content() } }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
    )
}
