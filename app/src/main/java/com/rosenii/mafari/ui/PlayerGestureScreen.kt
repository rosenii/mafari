/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rosenii.mafari.data.AppSettings
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.player.GestureAction
import com.rosenii.mafari.player.GestureSettings
import com.rosenii.mafari.player.PlayerPrefs
import com.rosenii.mafari.player.Sensitivity
import com.rosenii.mafari.player.speedLabel
import com.rosenii.mafari.ui.AppCard as Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 设置 → 高级 → 媒体嗅探与播放 → 播放器手势。改动下次打开播放器生效。 */
@Composable
fun PlayerGestureScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    blurEnabled: Boolean = true,
) {
    val backdrop = rememberLayerBackdrop()
    val liquidBackdrop = rememberKyantBackdrop()
    val glass = rememberGlassActive(blurEnabled)
    val scrollBehavior = MiuixScrollBehavior()
    val topScrolled = rememberTopBarScrolled(scrollBehavior)
    val context = LocalContext.current.applicationContext
    var g by remember { mutableStateOf(GestureSettings.read(context)) }
    fun save(next: GestureSettings) {
        g = next
        GestureSettings.write(context, next)
    }
    val bk = if (glass) backdrop else null
    val speeds = GestureSettings.SPEEDS
    val sensitivities = listOf(tr("低"), tr("中"), tr("高"))
    fun label(a: GestureAction) = when (a) {
        GestureAction.None -> tr("无")
        GestureAction.ToggleControls -> tr("显示 / 隐藏控制栏")
        GestureAction.PlayPause -> tr("播放 / 暂停")
        GestureAction.SeekStep -> tr("快退快进")
        GestureAction.Speed -> tr("倍速播放")
    }

    @Composable
    fun action(title: String, value: GestureAction, options: List<GestureAction>, onPick: (GestureAction) -> Unit) =
        AppDropdownPreference(
            backdrop = bk,
            title = title,
            items = options.map { label(it) },
            selectedIndex = options.indexOf(value).coerceAtLeast(0),
            onSelectedIndexChange = { onPick(options[it]) },
        )

    @Composable
    fun toggle(title: String, value: Boolean, onChange: (Boolean) -> Unit) =
        AppSwitchPreference(title = title, checked = value, onCheckedChange = onChange)

    @Composable
    fun section(title: String, content: @Composable ColumnScope.() -> Unit) {
        SmallTitle(text = title)
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            insideMargin = PaddingValues(0.dp),
            content = content,
        )
    }

    CompositionLocalProvider(LocalLiquidBackdrop provides if (glass) liquidBackdrop else null) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                PageGlassTopBar(
                    title = tr("播放器手势"),
                    backdrop = backdrop,
                    glass = glass,
                    scrollBehavior = scrollBehavior,
                    onBack = onBack,
                    backButton = {
                        LiquidGlassBackButton(
                            backdrop = if (glass) liquidBackdrop else null,
                            surfaceVisible = topScrolled,
                            onClick = onBack,
                        )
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
                    section(tr("倍速")) {
                        AppDropdownPreference(
                            backdrop = bk,
                            title = tr("默认倍速"),
                            summary = tr("每次打开播放器按这个速度起播，播放页里仍可临时修改"),
                            items = PlayerPrefs.SPEEDS.map { speedLabel(it) },
                            selectedIndex = PlayerPrefs.SPEEDS.indexOf(settings.playerDefaultSpeed).coerceAtLeast(0),
                            onSelectedIndexChange = { settings.updatePlayerDefaultSpeed(PlayerPrefs.SPEEDS[it]) },
                        )
                        AppDropdownPreference(
                            backdrop = bk,
                            title = tr("左侧长按 / 双击倍速"),
                            summary = tr("长按松手恢复；双击需在下方设为「倍速播放」"),
                            items = speeds.map { speedLabel(it) },
                            selectedIndex = speeds.indexOf(g.leftSpeed).coerceAtLeast(0),
                            onSelectedIndexChange = { save(g.copy(leftSpeed = speeds[it])) },
                        )
                        AppDropdownPreference(
                            backdrop = bk,
                            title = tr("右侧长按 / 双击倍速"),
                            items = speeds.map { speedLabel(it) },
                            selectedIndex = speeds.indexOf(g.rightSpeed).coerceAtLeast(0),
                            onSelectedIndexChange = { save(g.copy(rightSpeed = speeds[it])) },
                        )
                    }
                    section(tr("画面调节手势（全屏）")) {
                        toggle(tr("双指缩放画面"), g.pinchZoom) { save(g.copy(pinchZoom = it)) }
                        toggle(tr("双指移动画面"), g.twoFingerPan) { save(g.copy(twoFingerPan = it)) }
                        toggle(tr("双指单击重置画面"), g.twoFingerTapReset) { save(g.copy(twoFingerTapReset = it)) }
                    }
                    section(tr("进度调节手势（全屏）")) {
                        toggle(tr("水平滑动调节进度"), g.horizontalSeek) { save(g.copy(horizontalSeek = it)) }
                        AppDropdownPreference(
                            backdrop = bk,
                            title = tr("水平滑动灵敏度"),
                            items = sensitivities,
                            selectedIndex = g.horizontalSensitivity.ordinal,
                            onSelectedIndexChange = { save(g.copy(horizontalSensitivity = Sensitivity.entries[it])) },
                        )
                    }
                    section(tr("垂直滑动手势（全屏）")) {
                        toggle(tr("左边垂直滑动调节亮度"), g.leftBrightness) { save(g.copy(leftBrightness = it)) }
                        toggle(tr("右边垂直滑动调节音量"), g.rightVolume) { save(g.copy(rightVolume = it)) }
                        AppDropdownPreference(
                            backdrop = bk,
                            title = tr("垂直滑动灵敏度"),
                            items = sensitivities,
                            selectedIndex = g.verticalSensitivity.ordinal,
                            onSelectedIndexChange = { save(g.copy(verticalSensitivity = Sensitivity.entries[it])) },
                        )
                    }
                    section(tr("单击手势")) {
                        action(tr("单击屏幕中间"), g.tapCenter, GestureSettings.TAP_ACTIONS) { save(g.copy(tapCenter = it)) }
                        action(tr("单击屏幕两边"), g.tapSides, GestureSettings.TAP_ACTIONS) { save(g.copy(tapSides = it)) }
                    }
                    section(tr("双击手势")) {
                        action(tr("双击屏幕中间"), g.doubleTapCenter, GestureSettings.TAP_ACTIONS) { save(g.copy(doubleTapCenter = it)) }
                        action(tr("双击屏幕两边"), g.doubleTapSides, GestureSettings.SIDE_DOUBLE_TAP_ACTIONS) { save(g.copy(doubleTapSides = it)) }
                    }
                    section(tr("震动反馈")) {
                        toggle(tr("长按屏幕"), g.hapticLongPress) { save(g.copy(hapticLongPress = it)) }
                        toggle(tr("滑动调节进度"), g.hapticSwipeSeek) { save(g.copy(hapticSwipeSeek = it)) }
                        toggle(tr("拖动进度条"), g.hapticSliderDrag) { save(g.copy(hapticSliderDrag = it)) }
                    }
                }
            }
        }
    }
}
