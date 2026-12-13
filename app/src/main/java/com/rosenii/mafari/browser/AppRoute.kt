/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import top.yukonga.miuix.kmp.nav.core.NavKey

/**
 * 应用级路由（miuix-nav 官方 NavDisplay 的返回栈元素）。
 *
 * 栈底永远是 [Browser]（浏览主界面）；设置、关于、下载、扩展、书签/历史作为页面压栈。
 * 预见性返回的跟手、提交/取消回弹、下层视差与遮罩全部由 NavDisplay 负责，应用不再自绘。
 * 栈是纯内存栈（navBackStackOf），所以这里不需要 @Serializable。
 */
sealed interface AppRoute : NavKey {
    data object Browser : AppRoute
    data object Settings : AppRoute
    data object About : AppRoute
    data object Downloads : AppRoute

    /** 设置 → 浏览 → 书架（本地导入的小说：封面 / 书名 / 作者，长按编辑） */
    data object Bookshelf : AppRoute

    /** 书架 → 阅读器 */
    data class Reader(val bookId: String) : AppRoute

    /** 关于 → 隐私政策 */
    data object PrivacyPolicyPage : AppRoute
    data object Extensions : AppRoute

    /** Gecko 专属「拓展」页（WebExtension：商店搜索 / 导入 / 管理） */
    data object GeckoExtensions : AppRoute

    /** WebView 内核的「拓展」页（自研 WebExtension 运行时：导入 / 启停 / 卸载，与 [GeckoExtensions] 共用同一个管理页） */
    data object WebViewExtensions : AppRoute

    /** Gecko 高级保护：ETP / 指纹 / 安全 DNS 等 */
    data object GeckoProtectionPage : AppRoute

    /** 设置 → 高级 → Gecko 调试 */
    data object GeckoDebugPage : AppRoute

    /** 设置 → 高级 → WebView 调试 */
    data object WebViewDebugPage : AppRoute

    /** 设置 → 高级 → 去广告 */
    data object AdBlockPage : AppRoute

    /** 设置 → 高级 → 媒体嗅探与播放（总开关 / 嗅探 / 自动画中画 / 自动悬浮播放 / HLS 转 MP4，两个内核共用） */
    data object MediaSniffPage : AppRoute

    /** 设置 → 高级 → 媒体嗅探与播放 → 播放器手势 */
    data object PlayerGesturePage : AppRoute

    /** 设置 → 隐私与安全 → Cookie 管理（两个内核共用） */
    data object CookiePage : AppRoute

    /** 设置 → 隐私与安全 → 密码（CSV 导入 / 加密存储 / 自动填充框架，两个内核共用） */
    data object PasswordPage : AppRoute

    /** 设置 → 备份与同步（加密备份导出 / 从备份文件恢复） */
    data object BackupPage : AppRoute

    /** 设置 → 数据 → 自动清理（退出时清理记录 / 启动时清理缓存） */
    data object AutoCleanPage : AppRoute

    /** 设置 → 火狐账号同步 */
    data object FxaPage : AppRoute

    /** 设置 → 隐私与安全 → 隐私增强保护（WebView：DNT / WebRTC / 指纹） */
    data object PrivacyEnhancePage : AppRoute

    /** 书签 / 历史库。[tab] 0 = 书签，1 = 历史；[group] 非空时书签页打开后展开该分组（含上级）。 */
    data class Library(val tab: Int, val group: String? = null) : AppRoute
}
