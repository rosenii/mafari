/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.rosenii.mafari.sync.fxa.DeviceKind

/** 「其他设备发来的标签页」→ 来源设备名。按标签的持久 id（dbKey）记录，重启后卡片上仍能显示。 */
internal object ReceivedTabSources {
    private const val PREFS = "mafari_received_tabs"
    private const val KEY = "sources"
    private const val LIMIT = 200

    class Source(val name: String, val kind: DeviceKind)

    private val names = mutableStateMapOf<Long, Source>()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().forEach {
            val key = it.substringBefore('\t').toLongOrNull() ?: return@forEach
            val rest = it.substringAfter('\t')
            val kind = DeviceKind.entries.firstOrNull { k -> k.name == rest.substringBefore('\t') } ?: DeviceKind.Unknown
            names[key] = Source(rest.substringAfter('\t'), kind)
        }
    }

    fun of(tabKey: Long): Source? = names[tabKey]

    fun put(context: Context, tabKey: Long, deviceName: String, kind: DeviceKind) {
        load(context)
        if (names.size >= LIMIT) names.keys.firstOrNull()?.let { names.remove(it) }
        names[tabKey] = Source(deviceName, kind)
        save(context)
    }

    fun remove(context: Context, tabKey: Long) {
        if (names.remove(tabKey) != null) save(context)
    }

    private fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY, names.map { "${it.key}\t${it.value.kind.name}\t${it.value.name}" }.toSet())
            .apply()
    }
}
