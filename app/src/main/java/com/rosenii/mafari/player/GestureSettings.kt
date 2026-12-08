/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.player

import android.content.Context
import android.content.SharedPreferences

/** 点按 / 双击某个区域的动作（序号会存盘，不要调整顺序） */
enum class GestureAction { None, ToggleControls, PlayPause, SeekStep, Speed }

/** 滑动灵敏度（序号会存盘） */
enum class Sensitivity { Low, Medium, High }

/** 播放器手势设置（移植自 mplayer），存在 [PlayerPrefs.PREFS]。 */
data class GestureSettings(
    val pinchZoom: Boolean = false,
    val twoFingerPan: Boolean = false,
    val twoFingerTapReset: Boolean = true,
    val horizontalSeek: Boolean = true,
    val horizontalSensitivity: Sensitivity = Sensitivity.Medium,
    val leftBrightness: Boolean = true,
    val rightVolume: Boolean = true,
    val verticalSensitivity: Sensitivity = Sensitivity.Medium,
    val leftSpeed: Float = 2f,
    val rightSpeed: Float = 2f,
    val tapCenter: GestureAction = GestureAction.ToggleControls,
    val tapSides: GestureAction = GestureAction.ToggleControls,
    val doubleTapCenter: GestureAction = GestureAction.PlayPause,
    val doubleTapSides: GestureAction = GestureAction.SeekStep,
    val hapticLongPress: Boolean = true,
    val hapticSwipeSeek: Boolean = true,
    val hapticSliderDrag: Boolean = true,
) {
    /** 水平滑过整屏对应的时间跨度 */
    val seekSpanMs: Long
        get() = when (horizontalSensitivity) {
            Sensitivity.Low -> 60_000L
            Sensitivity.Medium -> 120_000L
            Sensitivity.High -> 240_000L
        }

    /** 亮度 / 音量从 0 到满需要滑过的屏幕高度比例 */
    val levelSpan: Float
        get() = when (verticalSensitivity) {
            Sensitivity.Low -> 0.9f
            Sensitivity.Medium -> 0.6f
            Sensitivity.High -> 0.4f
        }

    companion object {
        val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f)
        val TAP_ACTIONS = listOf(GestureAction.None, GestureAction.ToggleControls, GestureAction.PlayPause)
        val SIDE_DOUBLE_TAP_ACTIONS = GestureAction.entries.toList()

        private const val P = "gesture_"

        fun read(context: Context): GestureSettings =
            read(context.getSharedPreferences(PlayerPrefs.PREFS, Context.MODE_PRIVATE))

        fun write(context: Context, s: GestureSettings) =
            write(context.getSharedPreferences(PlayerPrefs.PREFS, Context.MODE_PRIVATE), s)

        private fun read(p: SharedPreferences): GestureSettings {
            val d = GestureSettings()
            // 旧版只有一个「长按倍速」：没单独设过左右时沿用它
            val old = PlayerPrefs.snap(p.getFloat(PlayerPrefs.KEY_LONG_PRESS, 2f), SPEEDS, 2f)
            fun action(key: String, def: GestureAction, allowed: List<GestureAction>) =
                GestureAction.entries.getOrElse(p.getInt(P + key, def.ordinal)) { def }.takeIf { it in allowed } ?: def
            fun sens(key: String) = Sensitivity.entries.getOrElse(p.getInt(P + key, Sensitivity.Medium.ordinal)) { Sensitivity.Medium }
            return GestureSettings(
                pinchZoom = p.getBoolean(P + "pinch_zoom", d.pinchZoom),
                twoFingerPan = p.getBoolean(P + "two_finger_pan", d.twoFingerPan),
                twoFingerTapReset = p.getBoolean(P + "two_finger_reset", d.twoFingerTapReset),
                horizontalSeek = p.getBoolean(P + "h_seek", d.horizontalSeek),
                horizontalSensitivity = sens("h_sens"),
                leftBrightness = p.getBoolean(P + "left_brightness", d.leftBrightness),
                rightVolume = p.getBoolean(P + "right_volume", d.rightVolume),
                verticalSensitivity = sens("v_sens"),
                leftSpeed = PlayerPrefs.snap(p.getFloat(P + "left_speed", old), SPEEDS, old),
                rightSpeed = PlayerPrefs.snap(p.getFloat(P + "right_speed", old), SPEEDS, old),
                tapCenter = action("tap_center", d.tapCenter, TAP_ACTIONS),
                tapSides = action("tap_sides", d.tapSides, TAP_ACTIONS),
                doubleTapCenter = action("dtap_center", d.doubleTapCenter, TAP_ACTIONS),
                doubleTapSides = action("dtap_sides", d.doubleTapSides, SIDE_DOUBLE_TAP_ACTIONS),
                hapticLongPress = p.getBoolean(P + "haptic_long_press", d.hapticLongPress),
                hapticSwipeSeek = p.getBoolean(P + "haptic_swipe", d.hapticSwipeSeek),
                hapticSliderDrag = p.getBoolean(P + "haptic_slider", d.hapticSliderDrag),
            )
        }

        private fun write(p: SharedPreferences, s: GestureSettings) {
            p.edit()
                .putBoolean(P + "pinch_zoom", s.pinchZoom)
                .putBoolean(P + "two_finger_pan", s.twoFingerPan)
                .putBoolean(P + "two_finger_reset", s.twoFingerTapReset)
                .putBoolean(P + "h_seek", s.horizontalSeek)
                .putInt(P + "h_sens", s.horizontalSensitivity.ordinal)
                .putBoolean(P + "left_brightness", s.leftBrightness)
                .putBoolean(P + "right_volume", s.rightVolume)
                .putInt(P + "v_sens", s.verticalSensitivity.ordinal)
                .putFloat(P + "left_speed", s.leftSpeed)
                .putFloat(P + "right_speed", s.rightSpeed)
                .putInt(P + "tap_center", s.tapCenter.ordinal)
                .putInt(P + "tap_sides", s.tapSides.ordinal)
                .putInt(P + "dtap_center", s.doubleTapCenter.ordinal)
                .putInt(P + "dtap_sides", s.doubleTapSides.ordinal)
                .putBoolean(P + "haptic_long_press", s.hapticLongPress)
                .putBoolean(P + "haptic_swipe", s.hapticSwipeSeek)
                .putBoolean(P + "haptic_slider", s.hapticSliderDrag)
                .apply()
        }
    }
}
