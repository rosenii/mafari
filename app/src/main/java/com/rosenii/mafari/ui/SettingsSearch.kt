/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.mafari.i18n.tr
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/* ------------------------------ 定位与高亮 ------------------------------ */

/** 记录设置页各行的位置，供搜索结果跳转。行的 id 用简体中文标题（不随语言变化）。 */
internal class SettingsAnchors {
    val rows = HashMap<String, LayoutCoordinates>()
    var viewport: LayoutCoordinates? = null
    var topInsetPx = 0f
    var bottomInsetPx = 0f
    var highlight by mutableStateOf<String?>(null)

    /** 等目标分页布局完成后滚到 [id] 所在行并高亮。 */
    suspend fun reveal(id: String, scroll: ScrollState, behavior: ScrollBehavior, marginPx: Float) {
        repeat(3) { withFrameNanos { } }
        fun offsetOf(): Float? {
            val row = rows[id]?.takeIf { it.isAttached } ?: return null
            val root = viewport?.takeIf { it.isAttached } ?: return null
            return row.positionInRoot().y - root.positionInRoot().y
        }
        val y = offsetOf() ?: return
        val row = rows[id] ?: return
        val height = viewport?.size?.height ?: return
        val visible = y >= topInsetPx && y + row.size.height <= height - bottomInsetPx
        if (!visible && scroll.maxValue > 0) {
            // 代码滚动不经过 nestedScroll，大标题的折叠状态要自己同步
            val bar = behavior.state
            bar.heightOffset = bar.heightOffsetLimit
            repeat(2) { withFrameNanos { } }
            offsetOf()?.let { scroll.animateScrollBy(it - topInsetPx - marginPx) }
            if (scroll.value == 0) bar.heightOffset = 0f
            bar.contentOffset = -scroll.value.toFloat()
        }
        highlight = id
    }
}

internal val LocalSettingsAnchors = staticCompositionLocalOf<SettingsAnchors?> { null }

/** 可被搜索定位的一行：命中时主题色闪两下。 */
@Composable
internal fun SettingsAnchor(id: String, content: @Composable () -> Unit) {
    val anchors = LocalSettingsAnchors.current
    val alpha = remember { Animatable(0f) }
    val color = MiuixTheme.colorScheme.primary
    val active = anchors?.highlight == id
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        repeat(2) {
            alpha.animateTo(0.16f, tween(220))
            alpha.animateTo(0f, tween(420))
        }
        anchors?.highlight = null
    }
    Box(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { anchors?.rows?.set(id, it) }
            .drawWithContent {
                drawContent()
                if (alpha.value > 0f) drawRect(color.copy(alpha = alpha.value))
            },
    ) { content() }
}

/* ------------------------------ 索引 ------------------------------ */

/**
 * @param anchor 设置页里要定位的行
 * @param open 条目在弹层 / 二级页面里时，定位后顺带打开它
 */
internal class SettingsEntry(
    val tab: Int,
    val anchor: String,
    val title: String,
    val path: String,
    val open: (() -> Unit)?,
)

/** 索引里要打开的弹层与二级页面。 */
internal class SettingsSearchActions(
    val wallpaper: () -> Unit,
    val wallpaperEffects: () -> Unit,
    val appIcon: () -> Unit,
    val glassParams: () -> Unit,
    val home: () -> Unit,
    val search: () -> Unit,
    val permissions: () -> Unit,
    val passwords: () -> Unit,
    val cookies: () -> Unit,
    val privacyEnhance: () -> Unit,
    val geckoProtection: () -> Unit,
    val adBlock: () -> Unit,
    val mediaSniff: () -> Unit,
    val geckoDebug: () -> Unit,
    val webViewDebug: () -> Unit,
    val backup: () -> Unit,
    val autoClean: () -> Unit,
    val about: () -> Unit,
)

/** 当前可见的行由调用方给出，索引只收录看得到的设置。文案与各页面一致，改页面时同步这里。 */
internal fun buildSettingsIndex(
    gecko: Boolean,
    geckoBundled: Boolean,
    advancedMaterial: Boolean,
    customMaterial: Boolean,
    materialParams: List<String>,
    customHomeUrl: Boolean,
    canBeDefault: Boolean,
    actions: SettingsSearchActions,
): List<SettingsEntry> = buildList {
    var tab = SETTINGS_TAB_GENERAL
    var group = tr("外观")

    /** 主页面的一行 */
    fun row(id: String, visible: Boolean = true) {
        if (visible) add(SettingsEntry(tab, id, tr(id), group, null))
    }

    /** [parent] 行打开的弹层 / 页面里的条目 */
    fun sub(parent: String, open: () -> Unit, vararg titles: String, visible: Boolean = true) {
        if (!visible) return
        titles.forEach { add(SettingsEntry(tab, parent, tr(it), group + " › " + tr(parent), open)) }
    }

    row("语言")
    row("显示模式")
    row("壁纸")
    sub("壁纸", actions.wallpaper, "选择壁纸", "清除壁纸", "全局应用")
    sub("壁纸", actions.wallpaperEffects, "壁纸效果", "模糊壁纸", "模糊度", "亮度")
    row("应用图标")
    sub("应用图标", actions.appIcon, "跟随显示模式")
    row("高级材质", advancedMaterial)
    row("自定义材质参数", customMaterial)
    sub("自定义材质参数", actions.glassParams, *materialParams.toTypedArray(), visible = customMaterial)

    group = tr("布局")
    row("地址栏显示")
    row("标签栏样式")
    row("导航栏样式")
    row("手势指引")
    row("定制主页")
    sub("定制主页", actions.home, "LOGO 标识", "快捷菜单", "个人收藏", "书签分组", "隐私报告", "最近浏览", "下载项")
    row("同站链接新标签页打开")
    row("沉浸式浏览体验", !gecko)
    row("原生沉浸", gecko)

    tab = SETTINGS_TAB_BROWSING
    group = tr("浏览")
    row("自定义起始页")
    row("指定页面地址", customHomeUrl)
    row("重启恢复标签页")
    row("外部链接打开方式")
    row("网页滑动手势")
    row("书签与历史")
    row("下载")
    row("书架")
    row("搜索引擎")
    sub("搜索引擎", actions.search, "自定义搜索引擎")
    row("搜索建议")
    row("UA 标识管理")

    tab = SETTINGS_TAB_ADVANCED
    group = tr("隐私与安全")
    row("密码")
    sub(
        "密码", actions.passwords,
        "系统自动填充服务", "保存密码", "自动填充", "填充前验证身份", "Firefox 同步", "已保存的密码", "清除所有密码",
    )
    row("Cookie 管理")
    sub("Cookie 管理", actions.cookies, "Cookie 接受策略", "自动处理 Cookie 弹窗", "Cookie 最长保留期", "SameSite 默认 Lax", "启动时清理")
    row("网站权限管理")
    sub("网站权限管理", actions.permissions, "摄像头", "麦克风", "网页重定向", "打开其他应用", "例外网站")
    sub("网站权限管理", actions.permissions, "自动播放", "位置", "通知", visible = gecko)
    sub("网站权限管理", actions.permissions, "定位", "网站通知", "剪贴板读写", "网站媒体发声", visible = !gecko)
    row("隐私增强保护", !gecko)
    sub(
        "隐私增强保护", actions.privacyEnhance,
        "发送禁止跟踪请求", "启用安全 DNS 与 ECH", "应用范围", "安全 DNS（DoH）", "DNS 服务商", "加密客户端问候 (ECH)", "禁用 WebRTC", "拦截跟踪与统计", "指纹保护", "Canvas 指纹", "WebGL 指纹", "Audio 指纹", "Fonts 指纹",
        "未预注册页面的兜底", "保护豁免站点",
        visible = !gecko,
    )
    row("Gecko 高级保护", gecko)
    sub(
        "Gecko 高级保护", actions.geckoProtection,
        "增强型跟踪保护", "清理网址跟踪参数", "弹跳跟踪保护", "定期清理跟踪者数据", "指纹保护", "强力抗指纹",
        "全局隐私控制（GPC）", "精简 Referer", "防 WebRTC 泄露 IP", "禁用 WebRTC", "严格第一方隔离",
        "仅 HTTPS 模式", "安全 DNS（DoH）", "DNS 服务商", "加密 Client Hello（ECH）", "禁用预取 / 预连接", "禁用 WebGL",
        visible = gecko,
    )

    group = tr("高级")
    row("设为默认浏览器", canBeDefault)
    row("浏览器内核", geckoBundled)
    row("网页增强", !gecko)
    row("拓展")
    row("去广告", !gecko)
    sub(
        "去广告", actions.adBlock,
        "启用去广告", "隐藏页面广告元素", "手动标记广告", "自动更新订阅", "在无痕浏览中启用",
        "在轻应用 / 桌面快捷方式中启用", "订阅源", "自定义规则", "站点白名单",
        visible = !gecko,
    )
    row("脚本管理")
    row("媒体嗅探与播放")
    sub(
        "媒体嗅探与播放", actions.mediaSniff,
        "嗅探媒体播放", "退出自动画中画", "自动悬浮播放", "渲染方式", "播放器手势", "后台播放", "快捷菜单", "HLS 转 MP4",
        "HDR 策略", "最高清晰度", "解码器偏好", "解码器回退", "MediaCodec 异步队列", "隧道播放", "缓冲策略",
        "缓冲大小上限", "后向缓冲", "只加载选中的轨道", "拖动定位", "拖动进度时实时预览", "网络超时", "管理音频焦点",
        "拔出耳机时暂停", "卡死检测", "Media3 灰度特性", "加快首次起播（实验）", "快速精确定位（实验）",
    )
    sub(
        "媒体嗅探与播放", actions.mediaSniff,
        "默认倍速", "左侧长按 / 双击倍速", "右侧长按 / 双击倍速", "水平滑动灵敏度", "垂直滑动灵敏度",
    )
    row("实验性与调试", gecko)
    sub(
        "实验性与调试", actions.geckoDebug,
        "默认字体使用系统字体", "渲染方式", "网页缩放", "请求高刷新率", "进程隔离", "渲染性能叠层", "运行日志",
        "USB 远程调试", "允许 about:config",
        visible = gecko,
    )
    row("实验性与调试", !gecko)
    sub(
        "实验性与调试", actions.webViewDebug,
        "网页缩放", "记录页面性能", "清空性能记录", "预连接", "运行日志", "控制台日志", "页面加载日志", "复制日志路径",
        "清空日志", "USB 远程调试", "网页缓存上限", "清除 WebView 网页缓存",
        visible = !gecko,
    )

    tab = SETTINGS_TAB_MORE
    group = tr("数据")
    row("Firefox帐户同步", com.rosenii.mafari.engine.EngineSupport.SYNC_BUNDLED)
    row("备份与同步")
    sub(
        "备份与同步", actions.backup,
        "默认加密口令", "自动推送同步", "备份内容", "WebDAV 服务器", "Git 仓库", "导出备份", "从文件恢复", "加密方案",
    )
    row("清理缓存")
    row("自动清理")
    sub(
        "自动清理", actions.autoClean,
        "浏览记录", "下载记录", "已下载文件", "Cookies 数据", "网站缓存数据", "应用缓存", "启动时删除已下载文件",
    )
    row("镜像加速")

    group = tr("关于")
    row("使用指南")
    row("捐赠")
    row("关于 Mafari")
    sub("关于 Mafari", actions.about, "WebView 内核版本", "依赖版本", "本机 UA", "交流与反馈", "法律")
}

/** 每个空格分开的词都要命中标题或所在路径；标题命中的排前面。 */
internal fun searchSettings(index: List<SettingsEntry>, query: String): List<SettingsEntry> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return index
        .filter { e -> words.all { e.title.contains(it, true) || e.path.contains(it, true) } }
        .sortedBy { e -> if (words.all { e.title.contains(it, true) }) 0 else 1 }
}

/* ------------------------------ 全屏搜索界面 ------------------------------ */

@Composable
internal fun SettingsSearchOverlay(
    expanded: Boolean,
    index: List<SettingsEntry>,
    glass: Boolean,
    onDismiss: () -> Unit,
    onPick: (SettingsEntry) -> Unit,
) {
    val listState = rememberLazyListState()
    val dark = isAppDarkTheme()
    val headerHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
        GlassSearchOverlayDefaults.BarHeight + GlassSearchOverlayDefaults.VerticalPadding * 2
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    GlassSearchOverlay(
        expanded = expanded,
        onDismissRequest = onDismiss,
        scrollMaterialThreshold = 0.dp,
        label = tr("搜索设置"),
        scrollOffset = {
            if (listState.firstVisibleItemIndex > 0) 1000f else listState.firstVisibleItemScrollOffset.toFloat()
        },
        blurEnabled = glass,
        style = GlassLook.barStyle(dark),
        material = GlassLook.barMaterial(dark),
    ) { query ->
        val results = remember(query, index) { searchSettings(index, query) }
        LaunchedEffect(query) { listState.scrollToItem(0) }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = headerHeight + 8.dp, bottom = bottom + 24.dp),
        ) {
            if (results.isEmpty()) {
                item {
                    Text(
                        text = if (query.isBlank()) tr("输入关键词搜索设置项") else tr("没有匹配的设置项"),
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            items(results) { entry ->
                ArrowPreference(title = entry.title, summary = entry.path, onClick = { onPick(entry) })
            }
        }
    }
}
