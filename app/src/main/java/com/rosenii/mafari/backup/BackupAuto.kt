/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.backup

import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.crypto.SecureStore
import com.rosenii.mafari.sync.GitStore
import com.rosenii.mafari.sync.GitSyncClient
import com.rosenii.mafari.sync.WebDavClient
import com.rosenii.mafari.sync.WebDavStore
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/*
 * 默认加密口令 + 自动推送同步。
 *
 *  - 默认口令经 [SecureStore] 加密只存本机（不进备份文件，也不进系统自动备份）；设置后，导出 / 上传 / 推送不再逐次询问口令。
 *    恢复仍需要口令（备份本身不含口令）。
 *  - 自动推送：按间隔（每天 / 每 3 天 / 每周）在启动时把加密备份推送到「当前」的 WebDAV 服务器 / Git 仓库，
 *    以及列表里开启了「一并同步」的其他服务器 / 仓库。
 *    需要先设好默认口令与至少一个目标；有任何一个失败就不记时间，下次启动整体重试。
 *    备份哪些内容由 [categories] 决定（与手动备份共用同一份选择）。
 */
object BackupAuto {
    private const val PREFS = "mafari_backup_auto"
    private const val K_PASSWORD = "password"
    private const val K_MODE = "auto_mode"
    private const val K_LAST = "last_auto"
    private const val K_CATEGORIES = "categories"
    private const val K_CATEGORIES_VERSION = "categories_version"
    private const val CATEGORIES_VERSION = 2

    val INTERVAL_LABELS = listOf(tr("手动"), tr("每天"), tr("每 3 天"), tr("每周"))
    private val INTERVAL_DAYS = intArrayOf(0, 1, 3, 7)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 备份内容的选择（手动导出 / WebDAV / Git / 自动推送共用）；没选过时用默认：全选。 */
    fun categories(context: Context): Set<BackupCategory> {
        val p = prefs(context)
        val raw = p.getStringSet(K_CATEGORIES, null) ?: return BackupCategory.DEFAULT_SELECTION
        val set = raw.mapNotNull { BackupCategory.byId(it) }.toMutableSet()
        // 版本迁移：新增「书籍和 TTS 引擎」时，老用户已经保存过的类别里没有它；补一次默认选中，
        // 之后用户仍可自己取消。不能用「每次缺了就补」，否则取消不掉了。
        val version = p.getInt(K_CATEGORIES_VERSION, 0)
        if (version < CATEGORIES_VERSION) {
            if (version < 1) set.add(BackupCategory.SOURCES)
            // 版本 2：新增壁纸图片与浏览器拓展程序
            set.add(BackupCategory.WALLPAPER)
            set.add(BackupCategory.EXTENSIONS)
            p.edit()
                .putStringSet(K_CATEGORIES, set.map { it.id }.toSet())
                .putInt(K_CATEGORIES_VERSION, CATEGORIES_VERSION)
                .apply()
        }
        return set
    }

    fun setCategories(context: Context, set: Set<BackupCategory>) {
        prefs(context).edit()
            .putStringSet(K_CATEGORIES, set.map { it.id }.toSet())
            .putInt(K_CATEGORIES_VERSION, CATEGORIES_VERSION)
            .apply()
    }

    /** 实际生效的备份内容：现在所有类别都可用（Cookie 按当前默认内核读取：Gecko 走内置拓展，WebView 读自己的 Cookie 库）。 */
    fun effectiveCategories(context: Context): Set<BackupCategory> = categories(context)

    fun hasPassword(context: Context): Boolean = password(context) != null

    /** 默认口令；未设置或无法解密返回 null。 */
    fun password(context: Context): String? {
        val raw = prefs(context).getString(K_PASSWORD, "").orEmpty()
        if (raw.isEmpty()) return null
        return SecureStore.read(context.applicationContext, raw, SecureStore.PURPOSE_BACKUP_PASSWORD)?.takeIf { it.isNotEmpty() }
    }

    fun setPassword(context: Context, plain: String) {
        val app = context.applicationContext
        val sealed = SecureStore.write(app, plain, SecureStore.PURPOSE_BACKUP_PASSWORD)
            ?: throw IllegalStateException(tr("无法用本机密钥加密保存口令"))
        if (!prefs(app).edit().putString(K_PASSWORD, sealed).commit()) throw IllegalStateException(tr("保存失败"))
    }

    /** 清除默认口令，同时关闭自动推送（没有口令无法无人值守加密）。 */
    fun clearPassword(context: Context) {
        prefs(context).edit().remove(K_PASSWORD).putInt(K_MODE, 0).apply()
    }

    fun mode(context: Context): Int = prefs(context).getInt(K_MODE, 0).coerceIn(0, 3)

    fun setMode(context: Context, mode: Int) {
        prefs(context).edit().putInt(K_MODE, mode.coerceIn(0, 3)).apply()
    }

    /** 启动时调用：到期则加密一次并推送到所有已配置的目标。 */
    suspend fun runIfDue(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val days = INTERVAL_DAYS[mode(app)]
        if (days == 0) return@withContext
        val now = System.currentTimeMillis()
        if (now - prefs(app).getLong(K_LAST, 0L) < days * 86_400_000L) return@withContext
        val password = password(app) ?: return@withContext
        val davActive = WebDavStore.activeId(app)
        val dav = WebDavStore.list(app).filter { it.id == davActive || it.syncAlso }.map { it.config }
        val gitActive = GitStore.activeId(app)
        val git = GitStore.list(app).filter { it.id == gitActive || it.syncAlso }.map { it.config }
        if (dav.isEmpty() && git.isEmpty()) return@withContext
        val categories = effectiveCategories(app)
        if (categories.isEmpty()) return@withContext

        val chars = password.toCharArray()
        val buffer = ByteArrayOutputStream()
        try {
            BackupManager.export(app, buffer, chars, categories)
        } finally {
            chars.fill('\u0000')
        }
        val bytes = buffer.toByteArray()
        var ok = true
        for (cfg in dav) {
            if (runCatching { WebDavClient(cfg).upload(bytes) }.isSuccess) WebDavStore.markUploaded(app) else ok = false
        }
        for (cfg in git) {
            if (runCatching { GitSyncClient(app, cfg).upload(bytes) }.isSuccess) GitStore.markPushed(app) else ok = false
        }
        if (ok) prefs(app).edit().putLong(K_LAST, now).apply()
    }

    /** [pushAllNow] 的结果：成功 / 失败的目标数；[error] 非空表示根本没开始（没口令 / 没目标 / 没选备份内容） */
    data class PushResult(val ok: Int, val failed: Int, val error: String? = null)

    /**
     * 立即把加密备份上传到「所有」已配置的 WebDAV 服务器和 Git 仓库（不看自动推送间隔，也不要求开启「一并同步」）。
     * 菜单里的「同步」走这里。需要已设好默认口令。
     */
    suspend fun pushAllNow(context: Context): PushResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val password = password(app) ?: return@withContext PushResult(0, 0, tr("请先在「备份与同步」里设置默认口令"))
        val dav = WebDavStore.list(app).map { it.config }
        val git = GitStore.list(app).map { it.config }
        if (dav.isEmpty() && git.isEmpty()) return@withContext PushResult(0, 0, tr("还没有配置 WebDAV 服务器或 Git 仓库"))
        val categories = effectiveCategories(app)
        if (categories.isEmpty()) return@withContext PushResult(0, 0, tr("没有选择要备份的内容"))

        val chars = password.toCharArray()
        val buffer = ByteArrayOutputStream()
        try {
            BackupManager.export(app, buffer, chars, categories)
        } finally {
            chars.fill('\u0000')
        }
        val bytes = buffer.toByteArray()
        var ok = 0
        var failed = 0
        for (cfg in dav) {
            if (runCatching { WebDavClient(cfg).upload(bytes) }.isSuccess) { WebDavStore.markUploaded(app); ok++ } else failed++
        }
        for (cfg in git) {
            if (runCatching { GitSyncClient(app, cfg).upload(bytes) }.isSuccess) { GitStore.markPushed(app); ok++ } else failed++
        }
        PushResult(ok, failed)
    }
}
