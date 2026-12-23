/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.backup

import com.rosenii.mafari.adblock.AdBlock
import com.rosenii.mafari.adblock.AdSubLink
import com.rosenii.mafari.i18n.tr

import com.rosenii.mafari.BuildConfig
import com.rosenii.mafari.browser.PasswordCsv
import com.rosenii.mafari.browser.PasswordEntry
import com.rosenii.mafari.crypto.CipherSuite
import com.rosenii.mafari.crypto.CipherSuites
import com.rosenii.mafari.crypto.CryptoException
import com.rosenii.mafari.crypto.EncryptionEngine
import com.rosenii.mafari.crypto.SecureStore
import com.rosenii.mafari.crypto.StaticKeyProvider
import com.rosenii.mafari.crypto.SuiteKeyPair
import com.rosenii.mafari.crypto.SuitePrivateKey
import com.rosenii.mafari.crypto.SuitePublicKey
import com.rosenii.mafari.crypto.aesGcm
import com.rosenii.mafari.data.AppDatabase
import com.rosenii.mafari.data.BookmarkDb
import com.rosenii.mafari.data.GmStore
import com.rosenii.mafari.data.HistoryDao
import com.rosenii.mafari.data.PasswordDb
import com.rosenii.mafari.data.ScriptDb
import com.rosenii.mafari.data.TabBackupRow
import com.rosenii.mafari.data.TabDb
import com.rosenii.mafari.engine.EngineSupport
import com.rosenii.mafari.engine.gecko.GeckoGm
import com.rosenii.mafari.engine.webview.WebViewCookies
import com.rosenii.mafari.script.ExtensionStore
import com.rosenii.mafari.util.Diag
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * 加密备份文件（.mfbak）——可跨设备恢复，所以不依赖本机 Keystore：
 *
 *   每次导出现生成一对全新的密钥（算法套件见 CipherSuite.kt），备份里的每个单元都用
 *   [EncryptionEngine] 封进版本化信封。备份私钥再用「口令 → KDF → AES-256-GCM」包裹后放进文件头部之后。
 *   恢复时：口令 → 解出备份私钥 → 逐单元解信封。
 *
 * 文件头里记录了「用的是哪个算法套件、哪个口令 KDF」，所以以后新增 / 更换套件，旧备份依然能读，
 * 新备份也只是文件头里的套件号不同。写入永远用最新版本，读取支持所有已发布版本。
 *
 * 版本 2（当前写入，整数一律大端）：
 *   "MFBK" | 版本 u8 = 2 | KDF 编号 u8（1 = Argon2id v1.3） | m_KiB u32 | t u8 | p u8
 *   | 套件号 u8 | 单元数 u16 | 创建时间 i64 | 标签长度 u16 | 标签 UTF-8 | salt 16
 *   | 公钥长度 u16 | 公钥 | 包裹私钥长度 u16
 *   ↑ 以上全部是包裹私钥的 AAD（头部、KDF 参数、套件号、公钥任何一位被改，口令都解不开）
 *   | 包裹 IV 12 | 包裹后的私钥
 *   | 重复 n 次：名称长度 u16 | 名称 | 信封长度 u32 | 信封
 *
 * 版本 1（只读兼容；套件固定为 1，公钥 / 私钥长度由套件决定，没有显式的套件号 / 长度字段）：
 *   "MFBK" | 版本 u8 = 1 | KDF 编号 u8 | m_KiB u32 | t u8 | p u8
 *   | 单元数 u16 | 创建时间 i64 | 标签长度 u16 | 标签 UTF-8 | salt 16 | 公钥
 *   | 包裹 IV 12 | 包裹后的私钥 | 单元…（同上）
 *
 * 单元名同时是该信封的上下文（AAD 的一部分），把单元改名 / 互换会解密失败。
 *
 * 新增口令 KDF：在 [BackupFormat.deriveKey] 里加一个编号；改变包裹方式或头布局：新增文件版本。
 */
object BackupFormat {

    /** 当前写入的文件版本；读取支持 1..VERSION */
    const val VERSION = 2
    const val EXTENSION = "mfbak"

    data class KdfParams(
        val memoryKiB: Int = 32_768, // 32 MiB；兼顾手机端恢复速度与 Argon2id 最低推荐强度
        val iterations: Int = 2,
        val parallelism: Int = 1,
    )

    class Contents(
        val createdAt: Long,
        val label: String,
        val units: Map<String, ByteArray>,
        /** 文件版本 */
        val version: Int = VERSION,
        /** 备份使用的算法套件号 */
        val suiteId: Int = CipherSuites.DEFAULT_ID,
    )

    private val MAGIC = "MFBK".toByteArray(Charsets.US_ASCII)
    private const val KDF_ARGON2ID = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_LEN = 16
    private const val V1_SUITE_ID = CipherSuites.HYBRID_768

    // 读取时的上限：防止被构造的文件拖垮内存
    private const val MAX_MEMORY_KIB = 262_144
    private const val MAX_ITERATIONS = 10
    private const val MAX_UNITS = 4096

    private fun unitContext(version: Int) = "mafari.backup.v$version/"

    private class Header(
        val version: Int,
        val kdfId: Int,
        val kdf: KdfParams,
        val suite: CipherSuite,
        val unitCount: Int,
        val createdAt: Long,
        val label: ByteArray,
        val salt: ByteArray,
        val pub: ByteArray,
        val aad: ByteArray,
    )

    fun write(
        units: Map<String, ByteArray>,
        password: CharArray,
        label: String,
        kdf: KdfParams = KdfParams(),
        createdAt: Long = System.currentTimeMillis(),
        rng: SecureRandom = SecureRandom(),
        suiteId: Int = CipherSuites.DEFAULT_ID,
    ): ByteArray {
        require(password.isNotEmpty()) { tr("口令不能为空") }
        require(units.size <= MAX_UNITS)

        val suite = CipherSuites.get(suiteId)
        val pair = suite.generateKeyPair(rng)
        val engine = EncryptionEngine(StaticKeyProvider(pair), rng, suite.id)
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val wrappedLen = suite.privateKeyLen + TAG_LEN

        val head = ByteArrayOutputStream()
        DataOutputStream(head).apply {
            write(MAGIC)
            writeByte(VERSION)
            writeByte(KDF_ARGON2ID)
            writeInt(kdf.memoryKiB)
            writeByte(kdf.iterations)
            writeByte(kdf.parallelism)
            writeByte(suite.id)
            writeShort(units.size)
            writeLong(createdAt)
            val labelBytes = label.toByteArray(Charsets.UTF_8)
            writeShort(labelBytes.size)
            write(labelBytes)
            write(salt)
            writeShort(pair.pub.bytes.size)
            write(pair.pub.bytes)
            writeShort(wrappedLen)
        }
        val aad = head.toByteArray()

        val wrapKey = deriveKey(KDF_ARGON2ID, password, salt, kdf)
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val wrapped = try {
            aesGcm(true, wrapKey, iv, aad, pair.priv.bytes)
        } finally {
            wrapKey.fill(0)
        }
        check(wrapped.size == wrappedLen)

        val out = ByteArrayOutputStream()
        out.write(aad)
        out.write(iv)
        out.write(wrapped)
        val data = DataOutputStream(out)
        for ((name, bytes) in units) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val envelope = engine.seal(bytes, unitContext(VERSION) + name)
            data.writeShort(nameBytes.size)
            data.write(nameBytes)
            data.writeInt(envelope.size)
            data.write(envelope)
        }
        data.flush()
        return out.toByteArray()
    }

    fun read(file: ByteArray, password: CharArray): Contents {
        try {
            val input = DataInputStream(ByteArrayInputStream(file))
            val header = readHeader(file, input)
            val suite = header.suite
            val iv = ByteArray(IV_LEN).also { input.readFully(it) }
            val wrapped = ByteArray(suite.privateKeyLen + TAG_LEN).also { input.readFully(it) }

            val wrapKey = deriveKey(header.kdfId, password, header.salt, header.kdf)
            val privBytes = try {
                aesGcm(false, wrapKey, iv, header.aad, wrapped)
            } catch (e: CryptoException) {
                throw CryptoException(tr("口令错误，或备份文件已损坏 / 被篡改"), e)
            } finally {
                wrapKey.fill(0)
            }
            val pair = SuiteKeyPair(SuitePublicKey(suite.id, header.pub), SuitePrivateKey(suite.id, privBytes))
            val engine = EncryptionEngine(StaticKeyProvider(pair), writeSuiteId = suite.id)
            val context = unitContext(header.version)

            val units = LinkedHashMap<String, ByteArray>()
            repeat(header.unitCount) {
                val name = String(ByteArray(input.readUnsignedShort()).also { b -> input.readFully(b) }, Charsets.UTF_8)
                val envLen = input.readInt()
                if (envLen < 0 || envLen > input.available()) throw CryptoException(tr("备份文件被截断"))
                val envelope = ByteArray(envLen).also { b -> input.readFully(b) }
                units[name] = engine.open(envelope, context + name)
            }
            if (input.available() != 0) throw CryptoException(tr("备份文件尾部有多余数据"))
            return Contents(header.createdAt, String(header.label, Charsets.UTF_8), units, header.version, suite.id)
        } catch (e: IOException) {
            throw CryptoException(tr("备份文件格式错误或被截断"), e)
        }
    }

    /** 解析到「包裹 IV」之前的全部头部（也就是 AAD 的范围）。 */
    private fun readHeader(file: ByteArray, input: DataInputStream): Header {
        val magic = ByteArray(4).also { input.readFully(it) }
        if (!magic.contentEquals(MAGIC)) throw CryptoException(tr("不是 Mafari 备份文件"))
        val version = input.readUnsignedByte()
        if (version !in 1..VERSION) throw CryptoException(tr("不支持的备份版本：{0}", version))

        val kdfId = input.readUnsignedByte()
        if (kdfId != KDF_ARGON2ID) throw CryptoException(tr("不支持的口令派生算法"))
        val kdf = KdfParams(input.readInt(), input.readUnsignedByte(), input.readUnsignedByte())
        if (kdf.memoryKiB !in 8..MAX_MEMORY_KIB || kdf.iterations !in 1..MAX_ITERATIONS || kdf.parallelism !in 1..4) {
            throw CryptoException(tr("口令派生参数超出允许范围"))
        }
        // v1 没有套件号字段，固定为套件 1
        val suite = if (version >= 2) CipherSuites.get(input.readUnsignedByte()) else CipherSuites.get(V1_SUITE_ID)
        val unitCount = input.readUnsignedShort()
        if (unitCount > MAX_UNITS) throw CryptoException(tr("备份单元数异常"))
        val createdAt = input.readLong()
        val label = ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
        val salt = ByteArray(SALT_LEN).also { input.readFully(it) }
        if (version >= 2 && input.readUnsignedShort() != suite.publicKeyLen) throw CryptoException(tr("备份公钥长度与算法套件不符"))
        val pub = ByteArray(suite.publicKeyLen).also { input.readFully(it) }
        if (version >= 2 && input.readUnsignedShort() != suite.privateKeyLen + TAG_LEN) {
            throw CryptoException(tr("备份私钥长度与算法套件不符"))
        }
        val aadLen = file.size - input.available()
        return Header(version, kdfId, kdf, suite, unitCount, createdAt, label, salt, pub, file.copyOfRange(0, aadLen))
    }

    /** 口令 → 32 字节密钥。新增 KDF：在这里加一个编号，并在 [readHeader] 放行。 */
    internal fun deriveKey(kdfId: Int, password: CharArray, salt: ByteArray, kdf: KdfParams): ByteArray {
        if (kdfId != KDF_ARGON2ID) throw CryptoException(tr("不支持的口令派生算法"))
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(kdf.iterations)
            .withMemoryAsKB(kdf.memoryKiB)
            .withParallelism(kdf.parallelism)
            .withSalt(salt)
            .build()
        val pw = String(password).toByteArray(Charsets.UTF_8)
        val out = ByteArray(32)
        try {
            Argon2BytesGenerator().apply { init(params) }.generateBytes(pw, out)
        } finally {
            pw.fill(0)
        }
        return out
    }
}

/**
 * 备份内容类别：备份时可自选；恢复时只覆盖备份里「有数据」的类别，
 * 没选 / 当时为空（书签、历史等没有内容）的类别一律保持原样，不会用空数据覆盖。
 */
enum class BackupCategory(val id: String, val title: String, val summary: String) {
    BOOKMARKS("bookmarks", tr("书签"), tr("收藏与文件夹")),
    HISTORY("history", tr("历史记录"), tr("浏览历史")),
    TABS("tabs", tr("标签列表"), tr("已打开的普通标签页，不含无痕")),
    PASSWORDS("passwords", tr("密码"), tr("已保存的账号、密码和备注")),
    SETTINGS("settings", tr("应用设置"), tr("设置、搜索引擎、菜单等")),
    WALLPAPER("wallpaper", tr("壁纸"), tr("当前设置的壁纸图片")),
    SCRIPTS("scripts", tr("用户脚本"), tr("油猴脚本及其开关")),
    EXTENSIONS("extensions", tr("拓展程序"), tr("已安装的浏览器拓展与启用状态")),
    SCRIPT_DATA("script_data", tr("脚本数据"), tr("脚本用 GM_setValue 保存的值")),
    ADBLOCK("adblock", tr("去广告规则"), tr("订阅、开关与自定义规则")),
    SOURCES("sources", tr("书籍和 TTS 引擎"), tr("书源、订阅源、朗读引擎及来自书源的书籍链接")),
    // id 仍是 "gecko_cookies"：沿用旧备份与已保存的勾选；现在 Gecko / WebView 两种内核都用它
    COOKIES("gecko_cookies", "Cookie", tr("当前内核的登录状态，仅持久 Cookie")),
    FXA("fxa", tr("Firefox 帐户同步"), tr("帐户身份、登录令牌与同步设置，恢复后无需重新登录"));

    companion object {
        fun byId(id: String): BackupCategory? = entries.firstOrNull { it.id == id }
            ?: if (id == "cookies") COOKIES else null

        /** 默认勾选：全部类别（含密码、Cookie、Firefox 帐户这几类带登录凭据的——备份文件本身由口令加密） */
        val DEFAULT_SELECTION: Set<BackupCategory> = entries.toSet()
    }
}

/** 备份内容的收集与导出（Android 侧）。 */
object BackupManager {

    /** 进备份的 SharedPreferences（都是用户数据 / 设置）。诊断日志开关、Gecko 调试等不进。 */
    private val PREFS = listOf(
        "mafari", // 书签（favorites*）+ 其它杂项设置
        "mafari_history", // 历史
        "mafari_settings", // 应用设置
        "mafari_cookies", // Cookie 策略
        "mafari_ext", // 脚本
        "userscript_gm", // 脚本 GM_setValue 数据
        "mafari_ad_rules", // 去广告订阅 / 开关
        "mafari_menu", // 菜单配置
        "mafari_gecko_protect", // Gecko 高级保护
    )

    /** 设备上是密文的键 → 解密用的上下文；备份里必须存明文（再由备份自己的信封加密），否则换机无法恢复。 */
    private val DEVICE_ENCRYPTED = mapOf(
        "mafari" to mapOf(
            "favorites" to SecureStore.PURPOSE_FAVORITES,
            // 文件夹注册表（文件夹 id / 顺序 / 空文件夹）：Floccus 靠它认文件夹，必须一起进备份
            "favorites_folders" to SecureStore.PURPOSE_FAVORITES,
        ),
        "mafari_history" to mapOf("entries" to SecureStore.PURPOSE_HISTORY),
    )

    private val FILES = listOf("adblock/custom.txt")

    /** 去广告订阅链接在备份里的单元名（明文 JSON 数组：name / url / enabled；规则文本不进备份，恢复后重新下载）。 */
    private const val ADBLOCK_SUBS_UNIT = "adblock/subs"

    /**
     * Cookie 在备份里的单元名（明文 JSON 数组，由备份信封加密）。
     * 名字沿用 "gecko/cookies" 以兼容旧备份；两种内核的字段一致（Gecko WebExtensions 的 cookies.Cookie 子集）。
     */
    private const val COOKIES_UNIT = "gecko/cookies"

    /** 标签列表在备份里的单元名（明文 JSON 数组，由备份信封加密；内容见 [TabDb.exportJson]） */
    private const val TABS_UNIT = "tabs/list"

    /** 密码在备份里的单元名（明文 JSON 数组，由备份信封加密；内容见 [passwordsToJson]） */
    private const val PASSWORDS_UNIT = "passwords/list"

    /** 壁纸图片与扩展名（扩展名单独存，避免把旧文件路径带进新设备） */
    private const val WALLPAPER_UNIT = "wallpaper/image"
    private const val WALLPAPER_EXT_UNIT = "wallpaper/ext"

    /** 浏览器拓展：WebView 的 webext 目录与各 Gecko profile 的 extensions 配置，均打包成 zip */
    private const val WEBVIEW_EXTENSIONS_UNIT = "extensions/webext.zip"
    private const val GECKO_EXTENSIONS_PREFIX = "extensions/gecko/"
    private const val MAX_WALLPAPER_BYTES = 24L shl 20
    private const val MAX_EXTENSION_ARCHIVE_BYTES = 24L shl 20

    /**
     * Firefox 帐户同步的身份：Mozilla 账号库（android-components）把帐户状态（OAuth 令牌、同步密钥、设备注册信息）
     * 存在它自己名字不固定的 SharedPreferences 里，加上本应用的 mafari_fxa_sync（登录标记、自动同步设置）。
     * 不写死库内部的文件名（随库版本会变）：按名字特征从 shared_prefs 目录里找，备份里每个文件一个单元 "fxa/<名字>"。
     * mafari_fxa_logins 不进：它是 Keystore 保护的密钥，换机 / 重装后解不开，而且只服务于同步中转库。
     */
    private const val FXA_UNIT_PREFIX = "fxa/"
    private const val FXA_SYNC_PREFS = "mafari_fxa_sync"
    private const val FXA_SIGNED_IN_KEY = "signed_in"
    private val FXA_PREF_NAME_OK = Regex("[A-Za-z0-9_.\\-]{1,160}")
    private val FXA_PREF_HINT = Regex("fxa|sync.?auth|sync.?engine|account.?manager", RegexOption.IGNORE_CASE)
    private val FXA_PREF_EXCLUDE = setOf("mafari_fxa_logins", "mafari_fxa_guard")

    private fun isFxaPref(name: String): Boolean =
        name !in FXA_PREF_EXCLUDE && FXA_PREF_NAME_OK.matches(name) && FXA_PREF_HINT.containsMatchIn(name)

    /** 本机 shared_prefs 目录里属于 Firefox 帐户同步的偏好文件名（不含 .xml）。 */
    private fun fxaPrefNames(app: Context): List<String> {
        val dir = File(app.applicationInfo.dataDir, "shared_prefs")
        return dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".xml") }
            .map { it.name.removeSuffix(".xml") }
            .filter { isFxaPref(it) }
            .sorted()
    }

    /** meta.json 里记录 Cookie 来自哪个内核的键，值为 [COOKIE_ENGINE_GECKO] / [COOKIE_ENGINE_WEBVIEW]（旧备份没有这个键，一律按 Gecko） */
    private const val META_COOKIE_ENGINE = "cookieEngine"
    const val COOKIE_ENGINE_GECKO = "gecko"
    const val COOKIE_ENGINE_WEBVIEW = "webview"

    /** 本机当前用于 Cookie 备份 / 恢复的内核。 */
    fun currentCookieEngine(context: Context): String =
        if (EngineSupport.GECKO_BUNDLED && EngineSupport.defaultIsGecko(context)) COOKIE_ENGINE_GECKO else COOKIE_ENGINE_WEBVIEW

    /** 「mafari」里属于书签的键；其余键算应用设置 */
    // home_groups：首页「书签分组」配置（文件夹 id 顺序 + 弹窗排列方式）。id 指向文件夹注册表，所以和书签同一类别、同进同出
    private val BOOKMARK_KEYS = setOf("favorites", "favorites_folders", "home_groups")

    /** 数据实际存在数据库里的键：备份时从数据库导出，不读 SharedPreferences（迁移后那里是空的） */
    private val DB_BACKED = setOf(
        "mafari" to "favorites",
        "mafari" to "favorites_folders",
        "mafari_history" to "entries",
        "mafari_ext" to "scripts",
    )

    /** 这些键的值是 JSON 数组；备份里是空数组时视为「没有数据」，恢复时不据此覆盖 */
    private val ARRAY_KEYS = setOf("mafari" to "favorites", "mafari_history" to "entries", "mafari_ext" to "scripts")

    /** (SharedPreferences 名, 键) → 所属类别 */
    private fun categoryOf(pref: String, key: String): BackupCategory? = when (pref) {
        // wallpaper 只是指向本机图片的 file:// 路径，跨设备无效；由 WALLPAPER 类别单独携带图片并重写路径
        "mafari" -> when {
            key in BOOKMARK_KEYS -> BackupCategory.BOOKMARKS
            key == "wallpaper" -> null
            else -> BackupCategory.SETTINGS
        }
        "mafari_history" -> BackupCategory.HISTORY
        "mafari_ext" -> BackupCategory.SCRIPTS
        "userscript_gm" -> BackupCategory.SCRIPT_DATA
        "mafari_ad_rules" -> BackupCategory.ADBLOCK
        "mafari_settings", "mafari_cookies", "mafari_menu", "mafari_gecko_protect" -> BackupCategory.SETTINGS
        else -> null
    }

    class Summary(
        val units: Int,
        val bytes: Int,
        val skipped: Int,
        /** 实际写进备份的类别 */
        val included: List<BackupCategory> = emptyList(),
        /** 选了但当前没有数据、因此没写进备份的类别 */
        val empty: List<BackupCategory> = emptyList(),
    )

    /** [collect] 的结果 */
    class Collected(
        val units: Map<String, ByteArray>,
        val included: List<BackupCategory>,
        val empty: List<BackupCategory>,
        val skipped: Int,
    )

    fun suggestedFileName(): String =
        "mafari-backup-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + "." + BackupFormat.EXTENSION

    private fun jsonArrayLength(text: String): Int = runCatching { JSONArray(text).length() }.getOrDefault(-1)

    /**
     * 收集 [categories] 里各类别的数据；没有数据的类别不写进备份（也就不会在恢复时覆盖）。
     * 选了 Cookie 时按当前默认内核读取（Gecko：等内置拓展就绪；WebView：读 Chromium 的 Cookie 库），
     * 读不到抛 [IOException]（不会悄悄生成缺 Cookie 的备份）。
     * 调用方在 IO 线程调用。
     */
    fun collect(context: Context, categories: Set<BackupCategory>): Collected {
        val app = context.applicationContext
        val units = LinkedHashMap<String, ByteArray>()
        val included = LinkedHashSet<BackupCategory>()
        val roots = LinkedHashMap<String, JSONObject>()
        var skipped = 0

        fun add(pref: String, key: String, entry: JSONObject, cat: BackupCategory) {
            roots.getOrPut(pref) { JSONObject() }.put(key, entry)
            included.add(cat)
        }
        fun text(value: String) = JSONObject().put("t", "s").put("v", value)

        // 1) 普通 SharedPreferences 键
        for (name in PREFS) {
            if (name == "userscript_gm") continue // GM 值在数据库里，见下
            val all = app.getSharedPreferences(name, Context.MODE_PRIVATE).all
            for ((key, value) in all) {
                if ((name to key) in DB_BACKED) continue
                val cat = categoryOf(name, key) ?: continue
                if (cat !in categories) continue
                val entry = JSONObject()
                when (value) {
                    is String -> {
                        var plain: String = value
                        if (EncryptionEngine.isEncryptedString(value)) {
                            val purpose = DEVICE_ENCRYPTED[name]?.get(key)
                            val opened = purpose?.let { SecureStore.read(app, value, it) }
                            if (opened == null) {
                                skipped++
                                continue
                            }
                            plain = opened
                        }
                        entry.put("t", "s").put("v", plain)
                    }
                    is Int -> entry.put("t", "i").put("v", value)
                    is Long -> entry.put("t", "l").put("v", value)
                    is Float -> entry.put("t", "f").put("v", value.toDouble())
                    is Boolean -> entry.put("t", "b").put("v", value)
                    is Set<*> -> entry.put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                    else -> continue
                }
                add(name, key, entry, cat)
            }
        }

        // 2) 数据库里的类别：导出成旧格式的明文 JSON（恢复后下次启动自动导入）。导出为空 = 没有数据 = 不进备份
        if (BackupCategory.HISTORY in categories) {
            HistoryDao.exportJson(app)?.let { add("mafari_history", "entries", text(it), BackupCategory.HISTORY) }
        }
        if (BackupCategory.BOOKMARKS in categories) {
            BookmarkDb.exportBackup(app)?.let { (favorites, folders) ->
                if (jsonArrayLength(favorites) > 0) {
                    add("mafari", "favorites", text(favorites), BackupCategory.BOOKMARKS)
                    add("mafari", "favorites_folders", text(folders), BackupCategory.BOOKMARKS)
                    BookmarkDb.exportHomeGroups(app)?.let { add("mafari", "home_groups", text(it), BackupCategory.BOOKMARKS) }
                }
            }
        }
        if (BackupCategory.SCRIPTS in categories) {
            ExtensionStore.exportBackup(app)?.let { scripts ->
                if (jsonArrayLength(scripts) > 0) add("mafari_ext", "scripts", text(scripts), BackupCategory.SCRIPTS)
            }
        }
        if (BackupCategory.SCRIPT_DATA in categories) {
            GmStore.exportJson(app)?.let {
                roots["userscript_gm"] = JSONObject(it) // 已是 {"sid::k": {t, v}} 条目格式
                included.add(BackupCategory.SCRIPT_DATA)
            }
        }

        if (BackupCategory.TABS in categories) {
            TabDb.exportJson(app)?.let {
                units[TABS_UNIT] = it.toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.TABS)
            }
        }

        if (BackupCategory.PASSWORDS in categories) {
            val db = AppDatabase.get(app) ?: throw IOException(tr("加密数据库不可用，无法备份密码"))
            val rows = PasswordDb.exportAll(app, db)
            val total = PasswordDb.count(db)
            // 有记录却一条都解不开：不能悄悄生成缺密码的备份
            if (total > 0 && rows.isEmpty()) throw IOException(tr("无法解密已保存的密码（密钥已失效或数据损坏），未生成备份"))
            skipped += (total - rows.size).coerceAtLeast(0)
            if (rows.isNotEmpty()) {
                units[PASSWORDS_UNIT] = passwordsToJson(rows).toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.PASSWORDS)
            }
        }

        // 3) 文件
        if (BackupCategory.ADBLOCK in categories) {
            for (rel in FILES) {
                val f = File(app.filesDir, rel)
                if (f.isFile && f.length() in 1..(8L shl 20)) {
                    units["files/$rel"] = f.readBytes()
                    included.add(BackupCategory.ADBLOCK)
                }
            }
            AdBlock.subsBackupJson(app)?.let {
                units[ADBLOCK_SUBS_UNIT] = it.toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.ADBLOCK)
            }
        }

        // 4) 书籍 / 书源 / 订阅源 / 朗读引擎：只存链接，恢复时按链接重新下载
        if (BackupCategory.SOURCES in categories) {
            BookTtsLinks.export(app)?.let {
                units[BookTtsLinks.UNIT] = it.toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.SOURCES)
            }
        }

        // 4.5) 壁纸图片（设置里的 wallpaper 只是本地 file:// 路径，图片本体必须单独带上）
        if (BackupCategory.WALLPAPER in categories) {
            readWallpaper(app)?.let { (bytes, ext) ->
                units[WALLPAPER_UNIT] = bytes
                units[WALLPAPER_EXT_UNIT] = ext.toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.WALLPAPER)
            }
        }

        // 4.6) 浏览器拓展：WebView 的自研拓展目录 + Gecko profile 里的原生拓展
        if (BackupCategory.EXTENSIONS in categories) {
            val webext = File(app.filesDir, "webext")
            if (webext.isDirectory) {
                zipPaths(webext, listOf("packages", "state", "data"), MAX_EXTENSION_ARCHIVE_BYTES)?.let { bytes ->
                    units[WEBVIEW_EXTENSIONS_UNIT] = bytes
                    included.add(BackupCategory.EXTENSIONS)
                }
            }
            val mozilla = File(app.filesDir, "mozilla")
            mozilla.listFiles { f ->
                f.isDirectory && (f.name.endsWith(".default") || File(f, "prefs.js").exists())
            }.orEmpty().forEach { profile ->
                zipPaths(
                    profile,
                    listOf("extensions", "extensions.json"),
                    MAX_EXTENSION_ARCHIVE_BYTES,
                )?.let { bytes ->
                    units["$GECKO_EXTENSIONS_PREFIX${profile.name}.zip"] = bytes
                    included.add(BackupCategory.EXTENSIONS)
                }
            }
        }

        // 5) Cookie：按当前默认内核读取；失败直接中止，不生成缺 Cookie 的备份
        var cookieEngine: String? = null
        if (BackupCategory.COOKIES in categories) {
            val engine = currentCookieEngine(app)
            val json = if (engine == COOKIE_ENGINE_GECKO && EngineSupport.GECKO_BUNDLED) {
                GeckoGm.exportCookies() // 经内置拓展读取
            } else {
                WebViewCookies.export(app) // 读 WebView 自己的 Cookie 库
            }
            if (jsonArrayLength(json) > 0) {
                units[COOKIES_UNIT] = json.toByteArray(Charsets.UTF_8)
                included.add(BackupCategory.COOKIES)
                cookieEngine = engine
            }
        }

        // 6) Firefox 帐户同步的身份：只有「当前确实登录着」才备份（没登录时那些文件只是残留，不该覆盖别处的登录状态）
        if (BackupCategory.FXA in categories) {
            val signedIn = app.getSharedPreferences(FXA_SYNC_PREFS, Context.MODE_PRIVATE).getBoolean(FXA_SIGNED_IN_KEY, false)
            if (signedIn) {
                for (name in fxaPrefNames(app)) {
                    val root = JSONObject()
                    for ((key, value) in app.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                        val entry = JSONObject()
                        when (value) {
                            is String -> entry.put("t", "s").put("v", value)
                            is Int -> entry.put("t", "i").put("v", value)
                            is Long -> entry.put("t", "l").put("v", value)
                            is Float -> entry.put("t", "f").put("v", value.toDouble())
                            is Boolean -> entry.put("t", "b").put("v", value)
                            is Set<*> -> entry.put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                            else -> continue
                        }
                        root.put(key, entry)
                    }
                    if (root.length() > 0) {
                        units["$FXA_UNIT_PREFIX$name"] = root.toString().toByteArray(Charsets.UTF_8)
                        included.add(BackupCategory.FXA)
                    }
                }
            }
        }

        for ((name, root) in roots) units["prefs/$name"] = root.toString().toByteArray(Charsets.UTF_8)

        val done = BackupCategory.entries.filter { it in included }
        val meta = JSONObject()
            .put("app", app.packageName)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("categories", JSONArray(done.map { it.id }))
            .put("units", JSONArray(units.keys.toList()))
        if (cookieEngine != null) meta.put(META_COOKIE_ENGINE, cookieEngine)
        units["meta.json"] = meta.toString().toByteArray(Charsets.UTF_8)
        return Collected(units, done, BackupCategory.entries.filter { it in categories && it !in included }, skipped)
    }

    private fun readLimited(input: InputStream, limit: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** 当前壁纸图片的字节与扩展名；找不到本地文件返回 null（不因为壁纸来源失效而中断整份备份）。 */
    private fun readWallpaper(app: Context): Pair<ByteArray, String>? {
        val raw = app.getSharedPreferences("mafari", Context.MODE_PRIVATE).getString("wallpaper", "").orEmpty()
        if (raw.isBlank()) return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        val bytes = runCatching {
            when (uri.scheme?.lowercase()) {
                "file" -> uri.path?.let { path ->
                    val file = File(path)
                    if (file.isFile && file.length() in 1..MAX_WALLPAPER_BYTES) file.readBytes() else null
                }
                "content" -> app.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_WALLPAPER_BYTES) }
                else -> null
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val nameExt = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mimeExt = when (app.contentResolver.getType(uri)?.lowercase(Locale.ROOT)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            "image/avif" -> "avif"
            "image/jpeg", "image/jpg" -> "jpg"
            else -> ""
        }
        val ext = (mimeExt.ifEmpty { nameExt }).takeIf { it in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "avif") } ?: "jpg"
        return bytes to ext
    }

    /**
     * 把 [root] 下的指定文件 / 目录打包成 zip；内容总量超过上限或没有文件时返回 null。
     * 路径只写成相对 [root] 的安全相对路径，恢复时再按当前设备目录展开。
     */
    private fun zipPaths(root: File, paths: List<String>, limit: Long): ByteArray? {
        val files = ArrayList<Pair<File, String>>()
        fun walk(file: File, rel: String) {
            if (!file.exists() || file.name.endsWith(".tmp")) return
            if (file.isDirectory) {
                file.listFiles().orEmpty().sortedBy { it.name }.forEach { child ->
                    walk(child, if (rel.isEmpty()) child.name else "$rel/${child.name}")
                }
            } else if (file.isFile && rel.isNotEmpty()) {
                files.add(file to rel)
            }
        }
        paths.forEach { rel -> walk(File(root, rel), rel) }
        if (files.isEmpty()) return null
        var total = 0L
        for ((file, _) in files) {
            total += file.length()
            if (total > limit) return null
        }
        return runCatching {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                for ((file, rel) in files) {
                    zip.putNextEntry(ZipEntry(rel.replace('\\', '/')))
                    file.inputStream().use { input -> input.copyTo(zip, 16 * 1024) }
                    zip.closeEntry()
                }
            }
            out.toByteArray()
        }.getOrNull()
    }

    /** 将备份里的拓展 zip 安全展开到指定目录。 */
    private fun unzipPaths(root: File, bytes: ByteArray) {
        root.mkdirs()
        val base = root.canonicalFile
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                if (name.isEmpty() || name.startsWith("/") || name.split('/').any { it == ".." }) continue
                val target = File(base, name)
                val canonical = target.canonicalFile
                if (canonical != base && !canonical.path.startsWith(base.path + File.separator)) continue
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { output -> zip.copyTo(output, 16 * 1024) }
                }
                zip.closeEntry()
            }
        }
    }

    /** 密码 → 备份里的 JSON 数组（字段与 [PasswordEntry] 一一对应，含备注）。 */
    internal fun passwordsToJson(rows: List<PasswordEntry>): String = JSONArray().apply {
        for (e in rows) put(
            JSONObject()
                .put("id", e.guid).put("origin", e.origin)
                .put("formOrigin", e.formOrigin ?: JSONObject.NULL).put("httpRealm", e.httpRealm ?: JSONObject.NULL)
                .put("username", e.username).put("password", e.password).put("note", e.note)
                .put("usernameField", e.usernameField).put("passwordField", e.passwordField)
                .put("timeCreated", e.timeCreated).put("timeLastUsed", e.timeLastUsed)
                .put("timePasswordChanged", e.timePasswordChanged).put("timesUsed", e.timesUsed),
        )
    }.toString()

    /** 备份里的 JSON → 密码；格式不对抛异常，站点不合法 / 缺密码的单条跳过。 */
    internal fun passwordsFromJson(text: String): List<PasswordEntry> {
        val arr = JSONArray(text)
        val out = ArrayList<PasswordEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val origin = PasswordCsv.originOf(o.optString("origin")) ?: continue
            val password = o.optString("password")
            if (password.isEmpty()) continue
            val realm = if (o.isNull("httpRealm")) null else o.optString("httpRealm").takeIf { it.isNotEmpty() }
            out += PasswordEntry(
                guid = o.optString("id"),
                origin = origin,
                formOrigin = if (realm != null || o.isNull("formOrigin")) null else o.optString("formOrigin").takeIf { it.isNotEmpty() }?.let { PasswordCsv.originOf(it) },
                httpRealm = realm,
                username = o.optString("username"),
                password = password,
                usernameField = o.optString("usernameField"),
                passwordField = o.optString("passwordField"),
                note = o.optString("note"),
                timeCreated = o.optLong("timeCreated"),
                timeLastUsed = o.optLong("timeLastUsed"),
                timePasswordChanged = o.optLong("timePasswordChanged"),
                timesUsed = o.optInt("timesUsed"),
            )
        }
        return out
    }

    /**
     * 解密并校验后的恢复计划。所有校验、解析、设备密文重新加密都在 [prepareRestore] 里完成，
     * 所以 [applyRestore] 开始写入之前任何失败都不会改动现有数据。
     */
    class RestorePlan internal constructor(
        val createdAt: Long,
        val label: String,
        val versionName: String,
        /** 备份文件使用的算法套件简称（界面展示） */
        val suiteName: String,
        /** 备份文件格式版本 */
        val formatVersion: Int,
        /** 备份里有数据的类别（固定顺序）；不在其中的类别恢复时保持原样 */
        val categories: List<BackupCategory>,
        /** 备份里有、但本机恢复不了的类别（目前没有：Cookie 在两种内核下都能恢复） */
        val unavailable: Set<BackupCategory>,
        /** 备份里的 Cookie 来自哪个内核（[COOKIE_ENGINE_GECKO] / [COOKIE_ENGINE_WEBVIEW]）；没有 Cookie 为 null，旧备份按 Gecko */
        val cookieEngine: String?,
        internal val prefs: Map<BackupCategory, Map<String, Map<String, Any>>>,
        internal val files: Map<String, ByteArray>,
        internal val cookies: ByteArray?,
        /** 备份里的标签列表（已解析校验）；没有为 null */
        internal val tabs: List<TabBackupRow>? = null,
        /** 备份里的密码（已解析校验）；没有为 null */
        internal val passwords: List<PasswordEntry>? = null,
        /** 备份里的 Firefox 帐户同步身份：偏好文件名 → 键值；没有为空 */
        internal val fxaPrefs: Map<String, Map<String, Any>> = emptyMap(),
        /** 备份里的去广告订阅链接；没有为 null。恢复时只暂存，重启后自动下载 */
        internal val adSubs: List<AdSubLink>? = null,
        /** 备份里的书源 / 订阅源 / 朗读引擎 / 远端书链接；没有为 null */
        internal val links: String? = null,
        /** 备份里的壁纸图片与扩展名；没有为 null */
        internal val wallpaper: ByteArray? = null,
        internal val wallpaperExt: String = "jpg",
        /** 备份里的拓展 zip：单元名 → zip 字节（webext 与各 Gecko profile） */
        internal val extensionArchives: Map<String, ByteArray> = emptyMap(),
    ) {
        /** 默认要恢复的类别：备份里有且本机能恢复的全部 */
        val defaultSelection: Set<BackupCategory> get() = categories.filter { it !in unavailable }.toSet()
    }

    /** 读取备份文件的字节数上限（防止选错文件拖垮内存） */
    const val MAX_BACKUP_BYTES = 64 shl 20

    /** 从 [input] 读出备份文件全部字节；超过上限抛 [CryptoException]。 */
    fun readAll(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_BACKUP_BYTES) throw CryptoException(tr("文件过大，不像是 Mafari 备份"))
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * 解密备份并生成恢复计划（耗时：Argon2id，调用方放 IO 线程）。口令用完会被清零。
     * 只接受白名单内的单元名（[PREFS] / [FILES] / Cookie / 标签列表），其余一律忽略；
     * 备份里是空数组的书签 / 历史 / 脚本不算「有数据」，不会进入计划。
     */
    fun prepareRestore(context: Context, file: ByteArray, password: CharArray): RestorePlan {
        val app = context.applicationContext
        val contents = try {
            BackupFormat.read(file, password)
        } finally {
            password.fill('\u0000')
        }

        val meta = contents.units["meta.json"]
            ?.let { runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull() }
            ?: throw CryptoException(tr("备份缺少元数据，可能不是 Mafari 备份"))

        val prefs = LinkedHashMap<BackupCategory, LinkedHashMap<String, LinkedHashMap<String, Any>>>()
        val files = LinkedHashMap<String, ByteArray>()
        var cookies: ByteArray? = null
        var tabs: List<TabBackupRow>? = null
        var passwords: List<PasswordEntry>? = null
        var adSubs: List<AdSubLink>? = null
        var links: String? = null
        var wallpaper: ByteArray? = null
        var wallpaperExt = "jpg"
        val extensionArchives = LinkedHashMap<String, ByteArray>()
        val fxaPrefs = LinkedHashMap<String, Map<String, Any>>()
        for ((name, bytes) in contents.units) {
            when {
                name.startsWith(FXA_UNIT_PREFIX) -> {
                    val pref = name.removePrefix(FXA_UNIT_PREFIX)
                    if (isFxaPref(pref)) {
                        val values = parsePrefs(app, pref, bytes)
                        if (values.isNotEmpty()) fxaPrefs[pref] = values
                    }
                }
                name.startsWith("prefs/") -> {
                    val pref = name.removePrefix("prefs/")
                    if (pref in PREFS) {
                        for ((key, value) in parsePrefs(app, pref, bytes)) {
                            val cat = categoryOf(pref, key) ?: continue
                            prefs.getOrPut(cat) { LinkedHashMap() }.getOrPut(pref) { LinkedHashMap() }[key] = value
                        }
                    }
                }
                name.startsWith("files/") -> {
                    val rel = name.removePrefix("files/")
                    if (rel in FILES) files[rel] = bytes
                }
                name == TABS_UNIT -> {
                    // 恢复前就解析校验：格式不对在这里报错，不会等到写库时才失败
                    val rows = try {
                        TabDb.parseBackup(String(bytes, Charsets.UTF_8))
                    } catch (e: Exception) {
                        throw CryptoException(tr("备份中的标签列表数据已损坏"), e)
                    }
                    if (rows.isNotEmpty()) tabs = rows
                }
                name == PASSWORDS_UNIT -> {
                    val rows = try {
                        passwordsFromJson(String(bytes, Charsets.UTF_8))
                    } catch (e: Exception) {
                        throw CryptoException(tr("备份中的密码数据已损坏"), e)
                    }
                    if (rows.isNotEmpty()) passwords = rows
                }
                name == ADBLOCK_SUBS_UNIT -> {
                    val list = AdBlock.parseSubsBackup(String(bytes, Charsets.UTF_8))
                    if (list.isNotEmpty()) adSubs = list
                }
                name == BookTtsLinks.UNIT -> {
                    val text = String(bytes, Charsets.UTF_8)
                    if (text.isNotBlank()) links = text
                }
                name == WALLPAPER_UNIT -> {
                    if (bytes.isNotEmpty()) wallpaper = bytes
                }
                name == WALLPAPER_EXT_UNIT -> {
                    val ext = String(bytes, Charsets.UTF_8).trim().lowercase(Locale.ROOT)
                    if (ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "avif")) wallpaperExt = ext
                }
                name == WEBVIEW_EXTENSIONS_UNIT || name.startsWith(GECKO_EXTENSIONS_PREFIX) -> {
                    if (bytes.isNotEmpty()) extensionArchives[name] = bytes
                }
                name == COOKIES_UNIT -> {
                    val ok = runCatching { JSONArray(String(bytes, Charsets.UTF_8)).length() > 0 }.getOrDefault(false)
                    if (ok) cookies = bytes
                }
            }
        }
        // 书签 / 历史必须带着真正的数据键才算有数据（只剩文件夹注册表之类的不算），避免用空数据覆盖
        if (prefs[BackupCategory.BOOKMARKS]?.get("mafari")?.containsKey("favorites") != true) prefs.remove(BackupCategory.BOOKMARKS)
        if (prefs[BackupCategory.HISTORY]?.get("mafari_history")?.containsKey("entries") != true) prefs.remove(BackupCategory.HISTORY)

        val present = LinkedHashSet<BackupCategory>(prefs.keys)
        if (files.isNotEmpty() || adSubs != null) present.add(BackupCategory.ADBLOCK)
        if (links != null) present.add(BackupCategory.SOURCES)
        if (cookies != null) present.add(BackupCategory.COOKIES)
        if (tabs != null) present.add(BackupCategory.TABS)
        if (passwords != null) present.add(BackupCategory.PASSWORDS)
        if (wallpaper != null) present.add(BackupCategory.WALLPAPER)
        if (extensionArchives.isNotEmpty()) present.add(BackupCategory.EXTENSIONS)
        // 帐户身份必须带着 mafari_fxa_sync 的登录标记才算有数据（否则重启后不会初始化同步，等于白恢复）
        if (fxaPrefs[FXA_SYNC_PREFS]?.get(FXA_SIGNED_IN_KEY) == true && fxaPrefs.size > 1) present.add(BackupCategory.FXA)
        if (present.isEmpty()) throw CryptoException(tr("备份里没有可恢复的数据"))

        val unavailable = emptySet<BackupCategory>()
        val cookieEngine = if (cookies == null) null else when (meta.optString(META_COOKIE_ENGINE)) {
            COOKIE_ENGINE_WEBVIEW -> COOKIE_ENGINE_WEBVIEW
            else -> COOKIE_ENGINE_GECKO
        }

        return RestorePlan(
            createdAt = contents.createdAt,
            label = contents.label,
            versionName = meta.optString("versionName"),
            suiteName = CipherSuites.find(contents.suiteId)?.shortName ?: tr("套件 {0}", contents.suiteId),
            formatVersion = contents.version,
            categories = BackupCategory.entries.filter { it in present },
            unavailable = unavailable,
            cookieEngine = cookieEngine,
            prefs = prefs,
            files = files,
            cookies = cookies,
            tabs = tabs,
            passwords = passwords,
            fxaPrefs = fxaPrefs,
            adSubs = adSubs,
            links = links,
            wallpaper = wallpaper,
            wallpaperExt = wallpaperExt,
            extensionArchives = extensionArchives,
        )
    }

    private fun parsePrefs(app: Context, pref: String, bytes: ByteArray): Map<String, Any> {
        val root = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            throw CryptoException(tr("备份中的 {0} 数据已损坏", pref), e)
        }
        val out = LinkedHashMap<String, Any>()
        for (key in root.keys()) {
            val entry = root.optJSONObject(key) ?: throw CryptoException(tr("备份中的 {0} 数据格式错误", pref))
            try {
                val value: Any = when (entry.getString("t")) {
                    "s" -> {
                        val text = entry.getString("v")
                        // 空数组 = 备份时这一类就是空的：不放进恢复计划，恢复时也就不会用空数据覆盖
                        if ((pref to key) in ARRAY_KEYS && jsonArrayLength(text) <= 0) continue
                        val purpose = DEVICE_ENCRYPTED[pref]?.get(key)
                        if (purpose != null) {
                            // 备份里存的是明文：写回前用本机密钥重新封装，和正常运行时的存储形态一致
                            if (EncryptionEngine.isEncryptedString(text)) throw CryptoException(tr("备份中的 {0} 数据格式错误", pref))
                            SecureStore.write(app, text, purpose) ?: throw CryptoException(tr("无法用本机密钥加密收藏 / 历史，恢复已取消"))
                        } else {
                            text
                        }
                    }
                    "i" -> entry.getInt("v")
                    "l" -> entry.getLong("v")
                    "f" -> entry.getDouble("v").toFloat()
                    "b" -> entry.getBoolean("v")
                    "ss" -> {
                        val arr = entry.getJSONArray("v")
                        LinkedHashSet<String>().also { set -> for (i in 0 until arr.length()) set.add(arr.getString(i)) }
                    }
                    else -> throw CryptoException(tr("备份中的 {0} 含有未知类型的数据", pref))
                }
                out[key] = value
            } catch (e: CryptoException) {
                throw e
            } catch (e: Exception) {
                throw CryptoException(tr("备份中的 {0} 数据格式错误", pref), e)
            }
        }
        return out
    }

    private enum class WriteMode { WHOLE, ONLY_KEYS, EXCEPT_KEYS }

    /**
     * 写入 [selected] 里（且备份里有数据、本机能恢复）的类别：每个类别只替换它自己的数据，
     * 备份里没有 / 没选的类别保持不动。收藏 / 历史等有内存缓存的数据，必须在这之后重启进程才会生效。
     * 在 IO 线程调用。
     */
    suspend fun applyRestore(
        context: Context,
        plan: RestorePlan,
        selected: Set<BackupCategory> = plan.defaultSelection,
        onProgress: (String) -> Unit = {},
    ) {
        val app = context.applicationContext
        val chosen = plan.categories.filter { it in selected && it !in plan.unavailable }
        if (chosen.isEmpty()) throw IOException(tr("没有选择要恢复的内容"))

        for (cat in chosen) {
            withContext(Dispatchers.Main.immediate) { onProgress(tr("正在恢复：{0}…", cat.title)) }
            val byPref = plan.prefs[cat].orEmpty()
            // 数据库里的类别：先清空再由备份里的明文 JSON 在重启后导入（备份里没有该数据键时不清，见 prepareRestore）
            when (cat) {
                BackupCategory.HISTORY -> runCatching { HistoryDao.clearAll(app) }
                BackupCategory.BOOKMARKS -> BookmarkDb.clearAll(app)
                // 标签列表：直接整表替换（单事务）；之后进程重启，从 tabs 表恢复标签
                BackupCategory.TABS -> plan.tabs?.let { TabDb.restoreAll(app, it) }
                // 密码：合并而不是清空重写——同站点同用户名按修改时间较新者为准，备份之外的本机密码不会被删
                // （清空会留下删除墓碑，登录 Firefox 同步后会把这些删除传到服务器）。导入的记录标为待上传，同步时推出去
                BackupCategory.PASSWORDS -> plan.passwords?.let { rows ->
                    val db = AppDatabase.get(app) ?: throw IOException(tr("加密数据库不可用，无法恢复密码"))
                    PasswordDb.importEntries(app, db, rows)
                }
                BackupCategory.SCRIPT_DATA -> runCatching { GmStore.clearAll(app) }
                BackupCategory.SCRIPTS -> if (byPref["mafari_ext"]?.containsKey("scripts") == true) ScriptDb.clearAll(app)
                else -> {}
            }
            for ((name, values) in byPref) {
                val mode = if (name == "mafari") {
                    if (cat == BackupCategory.BOOKMARKS) WriteMode.ONLY_KEYS else WriteMode.EXCEPT_KEYS
                } else {
                    WriteMode.WHOLE
                }
                writePrefs(app, name, values, mode)
            }
            if (cat == BackupCategory.FXA) {
                // 整文件替换：帐户状态要么整份是备份里的，要么保持原样；写完由调用方重启进程，
                // 重启后 FxaSync 读到登录标记就会初始化，并用恢复的令牌继续同步
                for ((name, values) in plan.fxaPrefs) writePrefs(app, name, values, WriteMode.WHOLE)
            }
            if (cat == BackupCategory.ADBLOCK) {
                for ((rel, bytes) in plan.files) {
                    val target = File(app.filesDir, rel)
                    target.parentFile?.mkdirs()
                    val tmp = File(target.parentFile, target.name + ".restore")
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(target)) {
                        target.delete()
                        if (!tmp.renameTo(target)) throw IOException(tr("写入 {0} 失败", rel))
                    }
                }
                // 订阅链接：暂存，重启后自动下载规则（见 AdBlock.importPendingSubs）
                plan.adSubs?.let { AdBlock.stagePendingSubs(app, it) }
            }
            if (cat == BackupCategory.SOURCES) {
                // 书源 / 订阅源 / 朗读引擎 / 远端书：按链接重新下载；单条失败不会中断整份恢复
                plan.links?.let { BookTtsLinks.restore(app, it) }
            }
            if (cat == BackupCategory.COOKIES) {
                val bytes = plan.cookies ?: continue
                val json = String(bytes, Charsets.UTF_8)
                if (currentCookieEngine(app) == COOKIE_ENGINE_GECKO && EngineSupport.GECKO_BUNDLED) {
                    // Gecko：不在这里直接写，重启后内置拓展就绪时再导入（此时 Gecko 会把它们落盘，不怕进程被杀）
                    GeckoGm.stagePendingCookies(app, json)
                } else {
                    // WebView：直接 setCookie 并 flush，写完即落盘；不跨内核的备份与跨内核的备份走同一条路
                    val r = WebViewCookies.importCookies(app, json)
                    Diag.log("restore: webview cookies set=${r.set} failed=${r.failed} skipped=${r.skipped}")
                }
            }
            if (cat == BackupCategory.WALLPAPER) {
                val bytes = plan.wallpaper ?: continue
                val dir = File(app.filesDir, "wallpaper").apply { mkdirs() }
                val ext = plan.wallpaperExt.ifBlank { "jpg" }
                val target = File(dir, "wallpaper_${System.currentTimeMillis()}.$ext")
                target.writeBytes(bytes)
                if (!app.getSharedPreferences("mafari", Context.MODE_PRIVATE).edit()
                        .putString("wallpaper", Uri.fromFile(target).toString())
                        .commit()
                ) {
                    throw IOException(tr("写入壁纸设置失败"))
                }
                dir.listFiles().orEmpty().filter { it != target }.forEach { runCatching { it.delete() } }
            }
            if (cat == BackupCategory.EXTENSIONS) {
                restoreExtensions(app, plan.extensionArchives)
            }
        }
    }

    /** 恢复 WebView 拓展目录与 Gecko profile 的拓展配置；真正的内存注册表在重启后重新读取。 */
    private fun restoreExtensions(app: Context, archives: Map<String, ByteArray>) {
        archives[WEBVIEW_EXTENSIONS_UNIT]?.let { bytes ->
            val root = File(app.filesDir, "webext")
            listOf("packages", "state", "data").forEach { File(root, it).deleteRecursively() }
            root.mkdirs()
            unzipPaths(root, bytes)
            Diag.log("restore: webview extensions restored")
        }
        val gecko = archives.filterKeys { it.startsWith(GECKO_EXTENSIONS_PREFIX) }
        if (gecko.isEmpty() || !EngineSupport.GECKO_BUNDLED) return
        val mozilla = File(app.filesDir, "mozilla")
        val profiles = mozilla.listFiles { f ->
            f.isDirectory && (f.name.endsWith(".default") || File(f, "prefs.js").exists())
        }.orEmpty()
        val newest = profiles.maxByOrNull { it.lastModified() }
        for ((unit, bytes) in gecko) {
            val name = unit.removePrefix(GECKO_EXTENSIONS_PREFIX).removeSuffix(".zip")
                .ifBlank { "default.default" }
            val target = profiles.firstOrNull { it.name == name }
                ?: newest
                ?: File(mozilla, name).also { it.mkdirs() }
            File(target, "extensions").deleteRecursively()
            File(target, "extensions.json").delete()
            unzipPaths(target, bytes)
            Diag.log("restore: gecko extensions restored into ${target.name}")
        }
    }

    private fun writePrefs(app: Context, name: String, values: Map<String, Any>, mode: WriteMode) {
        val sp = app.getSharedPreferences(name, Context.MODE_PRIVATE)
        val editor = sp.edit()
        when (mode) {
            WriteMode.WHOLE -> editor.clear()
            WriteMode.ONLY_KEYS -> BOOKMARK_KEYS.forEach { editor.remove(it) }
            WriteMode.EXCEPT_KEYS -> sp.all.keys.filter { it !in BOOKMARK_KEYS }.forEach { editor.remove(it) }
        }
        for ((key, value) in values) {
            when (value) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Set<*> -> editor.putStringSet(key, value.map { it.toString() }.toSet())
            }
        }
        if (!editor.commit()) throw IOException(tr("写入 {0} 失败", name))
    }

    /** 重启应用：拉起启动 Activity（清空任务栈），随后结束当前进程，让所有内存缓存重新从磁盘加载。 */
    fun restartApp(context: Context) {
        val app = context.applicationContext
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            app.startActivity(it)
        }
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    /** 导出 [categories]：收集 → 加密 → 写入 [out]（调用方负责在 IO 线程调用并关闭流）。口令用完会被清零。 */
    fun export(
        context: Context,
        out: OutputStream,
        password: CharArray,
        categories: Set<BackupCategory> = BackupCategory.DEFAULT_SELECTION,
    ): Summary {
        try {
            if (categories.isEmpty()) throw IOException(tr("没有选择要备份的内容"))
            val c = collect(context, categories)
            if (c.included.isEmpty()) throw IOException(tr("所选内容里目前没有数据，未生成备份"))
            val label = "Mafari ${BuildConfig.VERSION_NAME} | ${CipherSuites.default.name} | Argon2id"
            val bytes = BackupFormat.write(c.units, password, label)
            out.write(bytes)
            out.flush()
            return Summary(c.units.size, bytes.size, c.skipped, c.included, c.empty)
        } finally {
            password.fill('\u0000')
        }
    }
}
