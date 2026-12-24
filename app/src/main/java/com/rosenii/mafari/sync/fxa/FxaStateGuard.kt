/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.sync.fxa

import android.content.Context

/**
 * 账号管理器启动期间的帐户状态留底。
 *
 * 只原样搬运 SDK 已经 Keystore 加密好的密文，不解密、不解析。
 * 偏好文件名 / 键名来自 android-components 的 SecureAbove22AccountStorage，升级组件时需核对。
 * 留底只在启动期间存在；若启动中途进程被杀，下次 [snapshot] 会先把它放回去。
 */
internal class FxaStateGuard(context: Context) {
    private val state = context.getSharedPreferences("fxaStateAC_kp_post_m", Context.MODE_PRIVATE)
    private val backup = context.getSharedPreferences("mafari_fxa_guard", Context.MODE_PRIVATE)

    fun hasState(): Boolean = state.contains(KEY)

    fun snapshot() {
        if (restore()) return
        val current = state.getString(KEY, null) ?: return
        backup.edit().putString(KEY, current).commit()
    }

    /** 放回留底；没有留底返回 false。 */
    fun restore(): Boolean {
        val saved = backup.getString(KEY, null) ?: return false
        return state.edit().putString(KEY, saved).commit()
    }

    fun clear() {
        backup.edit().clear().commit()
    }

    private companion object {
        const val KEY = "fxaState"
    }
}
