/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import com.rosenii.mafari.data.BLUR_LIQUID
import com.rosenii.mafari.data.BLUR_OFF
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import top.yukonga.miuix.kmp.glass.glassPanel
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.DpSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Size
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.layout.LocalBottomSheetInsets
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import top.yukonga.miuix.kmp.glass.glassBottomSheetSurface
import top.yukonga.miuix.kmp.material.GlassDefaults
import com.rosenii.mafari.data.BLUR_MIUIX
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import com.rosenii.mafari.i18n.tr
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop as LiquidBackdrop
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import kotlinx.coroutines.delay
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntOffset
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.glass.glassPopupAnchorRow
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.glass.setAnchorBounds
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/* ======================================================================
 * 材质抽象层
 *
 * 「高级材质」四选一（设置 → 外观 → 模糊效果）对应三份实现：
 *   - [MiuixGlassMaterial]   miuix-glass（BLUR_MIUIX）
 *   - [LiquidGlassMaterial]  Kyant 液态玻璃（BLUR_LIQUID，见 LiquidGlassComponents.kt）
 *   - [FlatMaterial]         关闭模糊（BLUR_OFF）：miuix 组件 + 不采样的实色回退底
 *
 * 业务代码一律调用下方的 App* 门面函数（AppGlassDialog / AppDialogButton / AppSwitch …），
 * 门面只做一件事：转发给 [currentMaterial]。
 *
 * 新增一种控件：① 在 [AppMaterial] 里加一个方法；② 三份材质各实现一遍；③ 在本文件加一个门面。
 * 改某种材质的外观：只改对应的那一个对象，调用处不用动。
 * ====================================================================== */

interface AppMaterial {
    @Composable
    fun DialogHost(
        onDismissRequest: () -> Unit,
        show: Boolean,
        backdrop: Backdrop?,
        modifier: Modifier,
        title: String?,
        summary: String?,
        onDismissFinished: (() -> Unit)?,
        content: @Composable () -> Unit,
        /** backdrop 已是预模糊的壁纸层时为 true：材质不再叠加实时模糊（见 [LocalWallpaperPreBlurred]）。 */
        preBlurred: Boolean = false,
    )

    @Composable
    fun SheetHost(
        onDismissRequest: () -> Unit,
        show: Boolean,
        backdrop: Backdrop?,
        modifier: Modifier,
        enableWindowDim: Boolean,
        title: String?,
        startAction: @Composable (() -> Unit)?,
        endAction: @Composable (() -> Unit)?,
        onDismissFinished: (() -> Unit)?,
        content: @Composable () -> Unit,
    )

    @Composable
    fun BoxScope.PopupHost(
        show: Boolean,
        onDismissRequest: () -> Unit,
        anchorBounds: Rect,
        backdrop: Backdrop?,
        modifier: Modifier,
        alignStart: Boolean,
        content: @Composable ColumnScope.() -> Unit,
        /** backdrop 已是预模糊的壁纸层时为 true：材质不再叠加实时模糊。 */
        preBlurred: Boolean = false,
        /** 弹窗宽度上下限（默认 200–288dp）；内容窄时想让弹窗更窄就调小 minWidth。 */
        sizing: top.yukonga.miuix.kmp.glass.GlassPopupSizing = top.yukonga.miuix.kmp.glass.GlassPopupSizing(),
        /** 内容四周的内边距；默认上下 8dp。 */
        contentPadding: PaddingValues = PaddingValues(vertical = GlassPopupDefaults.ContentPaddingVertical),
    )

    @Composable
    fun DropdownRow(
        onSelectedIndexChange: (Int) -> Unit,
        items: List<String>,
        selectedIndex: Int,
        title: String,
        backdrop: Backdrop?,
        modifier: Modifier,
        enabled: Boolean,
        showValue: Boolean,
        summary: String?,
        startAction: @Composable (() -> Unit)?,
        insideMargin: PaddingValues,
        visuals: GlassPopupVisuals,
        marqueeItems: Boolean,
    )

    /**
     * 级联菜单弹层（miuix 最新的 GlassIconDropdownMenu）：从锚点控件形变展开，
     * 一级项带 children 时变成子菜单触发行，点开后在原位形变成二级菜单（深度 2）。
     * 必须放进锚点控件所在的根 BoxScope。
     */
    @Composable
    fun BoxScope.CascadingMenuHost(
        show: Boolean,
        entries: List<DropdownEntry>,
        onDismissRequest: () -> Unit,
        anchor: GlassPopupAnchor,
        anchorContent: @Composable () -> Unit,
        backdrop: Backdrop?,
        modifier: Modifier,
        maxHeight: Dp?,
        minWidth: Dp,
        collapseOnSelection: Boolean,
        preBlurred: Boolean,
        horizontalAlignment: Alignment.Horizontal,
        openUp: Boolean,
    )

    @Composable
    fun SwitchRow(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        title: String,
        modifier: Modifier,
        summary: String?,
        enabled: Boolean,
        startAction: @Composable (() -> Unit)?,
    )

    @Composable
    fun ToggleSwitch(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        modifier: Modifier,
        enabled: Boolean,
    )

    /**
     * 弹窗 / sheet 底部的按钮，也用于页面卡片里的操作按钮。
     * [inPage] 为 true 表示按钮在页面内容里（位于液态玻璃采样层内部），液态材质下改用实色底，避免递归采样闪退。
     */
    @Composable
    fun ActionButton(
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        inPage: Boolean,
        role: GlassDialogButtonRole,
        cornerRadius: Dp,
        minHeight: Dp,
        content: @Composable RowScope.() -> Unit,
    )

    /** 文字按钮（订阅 / 添加 / 安装 / 使用自定义 …） */
    @Composable
    fun LabelButton(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier,
        enabled: Boolean,
        primary: Boolean,
        inPage: Boolean,
        cornerRadius: Dp,
        minWidth: Dp,
        minHeight: Dp,
        insideMargin: PaddingValues,
        textStyle: TextStyle?,
    )

    /** 圆形图标按钮（顶栏按钮） */
    @Composable
    fun RoundButton(
        onClick: () -> Unit,
        backdrop: LiquidBackdrop?,
        modifier: Modifier,
        size: Dp,
        tint: Color,
        tintAlpha: Float,
        coloredTint: Boolean,
        enabled: Boolean,
        surfaceVisible: Boolean,
        content: @Composable () -> Unit,
    )

    /**
     * 小型圆形图标按钮（分组展开 / 收起、卡片「更多」等页面内的小控件）。
     * [inPage] 为 true 表示按钮在页面内容里（位于液态玻璃采样层内部），液态材质下改用实色底，避免递归采样。
     */
    @Composable
    fun SmallButton(
        onClick: () -> Unit,
        backdrop: LiquidBackdrop?,
        modifier: Modifier,
        size: Dp,
        enabled: Boolean,
        inPage: Boolean,
        content: @Composable () -> Unit,
    )

    @Composable
    fun FloatingButton(
        onClick: () -> Unit,
        backdrop: LiquidBackdrop?,
        modifier: Modifier,
        primary: Boolean,
        content: @Composable () -> Unit,
    )

    @Composable
    fun NavBackButton(backdrop: LiquidBackdrop?, surfaceVisible: Boolean, onClick: () -> Unit)

    /** sheet / 对话框底部并排的胶囊按钮 */
    @Composable
    fun PillActionButton(
        text: String,
        onClick: () -> Unit,
        backdrop: LiquidBackdrop?,
        modifier: Modifier,
        role: LiquidRole,
        enabled: Boolean,
    )

    /** 页面内的小号玻璃胶囊（全屏搜索页的快捷输入等），跟随当前高级材质。 */
    @Composable
    fun Chip(
        text: String,
        onClick: () -> Unit,
        backdrop: LiquidBackdrop?,
        modifier: Modifier,
        enabled: Boolean,
        color: Color = Color.Unspecified,
    )
}

/**
 * 弹窗 / sheet 的内容是在 popup host 的 composition 里执行的，读不到调用处的 CompositionLocal
 * （LocalLiquidBackdrop / LocalBlurMode 会变回默认值，内部的下拉菜单、按钮就会退回 miuix 材质）。
 * 在调用处读出当前值，再在内容里重新提供一遍。
 */
@Composable
private fun rememberOverlayContent(
    content: @Composable () -> Unit,
    immersive: Boolean = false,
    sheetContentPadding: Dp = 0.dp,
    padInsets: Boolean = true,
    fadeContent: Boolean = true,
): @Composable () -> Unit {
    val liquidBackdrop = LocalLiquidBackdrop.current
    val mode = LocalBlurMode.current
    val glassParams = LocalGlassParams.current
    val liquidParams = LocalLiquidParams.current
    val latest by rememberUpdatedState(content)
    return remember(liquidBackdrop, mode, glassParams, liquidParams, immersive, sheetContentPadding, padInsets, fadeContent) {
        val wrapped: @Composable () -> Unit = {
            CompositionLocalProvider(
                LocalLiquidBackdrop provides liquidBackdrop,
                LocalBlurMode provides mode,
                LocalGlassParams provides glassParams,
                LocalLiquidParams provides liquidParams,
                // sheet / 弹窗里的卡片不能透出页面壁纸，用原生 Card
                LocalCardBackdrop provides null,
            ) {
                if (immersive) SheetImmersiveBody(sheetContentPadding, padInsets) { latest() } else latest()
            }
        }
        wrapped
    }
}

/**
 * 沉浸 sheet 的内容层（[AppBottomSheet] 统一入口）。
 *
 * 上游 `GlassBottomSheet(progressiveBlur = true)` 已经把拖动条 / 标题浮在内容上，并自己绘制
 * 顶部的渐进模糊带；这里只负责把头部 / 导航栏留白交给内容（滚动内容自己读 [LocalBottomSheetInsets]）。
 */
@Composable
private fun SheetImmersiveBody(contentPadding: Dp, padInsets: Boolean, content: @Composable () -> Unit) {
    val insets = LocalBottomSheetInsets.current
    val inner = Modifier
        .padding(horizontal = contentPadding)
        .then(if (padInsets) Modifier.padding(top = insets.top, bottom = insets.bottom) else Modifier)
    Box(modifier = inner) { content() }
}

/**
 * 弹出菜单 / 下拉的玻璃外观。柔光玻璃下用自定义材质参数的样式和材质（null = 轻模糊背景为主体），
 * 其余模式沿用上游默认。
 */
@Composable
fun appPopupVisuals(sampling: Boolean = true): GlassPopupVisuals {
    val dark = isAppDarkTheme()
    val shading = sampling && GlassLook.custom()
    return GlassPopupDefaults.visuals(
        style = GlassLook.style(dark),
        material = if (shading) GlassLook.largeMaterial(dark) else GlassPopupDefaults.material(),
    )
}

/** 按当前「模糊效果」设置取材质。 */
@Composable
fun currentMaterial(): AppMaterial = when (LocalBlurMode.current) {
    BLUR_LIQUID -> LiquidGlassMaterial
    BLUR_OFF -> FlatMaterial
    else -> MiuixGlassMaterial
}

/* ------------------------------ miuix-glass / 关闭模糊 ------------------------------ */

/**
 * miuix-glass 材质。[sampling] 为 false 时（[FlatMaterial]）强制不采样背景，面板用 miuix 的实色回退底。
 */
open class MiuixGlassMaterialBase(private val sampling: Boolean) : AppMaterial {
    private fun bd(b: Backdrop?): Backdrop? = if (sampling) b else null

    @Composable
    override fun DialogHost(
        onDismissRequest: () -> Unit, show: Boolean, backdrop: Backdrop?, modifier: Modifier,
        title: String?, summary: String?, onDismissFinished: (() -> Unit)?, content: @Composable () -> Unit,
        preBlurred: Boolean,
    ) {
        // 柔光玻璃：材质 / 样式 / 折射跟「自定义材质参数」走（上游默认的 dialogGlass 是 60dp 大模糊 + 三层白雾，会把样式盖住）
        val shading = sampling && GlassLook.custom()
        val dark = isAppDarkTheme()
        // 取样源已是预模糊壁纸：对话框材质默认 20dp 的实时模糊是在糊上加糊，半径清零即整段跳过模糊 pass
        val dialogMaterial: GlassMaterial? = if (shading) {
            GlassLook.largeMaterial(dark)
        } else {
            GlassDialogDefaults.material().let {
                if (sampling && preBlurred && backdrop != null) it.copy(blurRadius = 0.dp) else it
            }
        }
        GlassDialog(
            onDismissRequest = onDismissRequest,
            show = show,
            backdrop = bd(backdrop),
            modifier = modifier,
            title = title,
            summary = summary,
            material = dialogMaterial,
            shading = shading,
            style = GlassLook.style(dark),
            onDismissFinished = onDismissFinished,
            content = content,
        )
    }

    @Composable
    override fun SheetHost(
        onDismissRequest: () -> Unit, show: Boolean, backdrop: Backdrop?, modifier: Modifier,
        enableWindowDim: Boolean, title: String?, startAction: @Composable (() -> Unit)?,
        endAction: @Composable (() -> Unit)?, onDismissFinished: (() -> Unit)?, content: @Composable () -> Unit,
    ) {
        val shading = sampling && GlassLook.custom()
        val dark = isAppDarkTheme()
        val sheetStyle = GlassLook.style(dark)
        val sheetMaterial = if (shading) GlassLook.largeMaterial(dark) else GlassBottomSheetDefaults.material()
        GlassBottomSheet(
            onDismissRequest = onDismissRequest,
            show = show,
            backdrop = bd(backdrop),
            modifier = modifier,
            material = sheetMaterial,
            shading = shading,
            style = sheetStyle,
            // 上游已实现底部抽屉顶部的渐进模糊头部：内容铺满整张 sheet，头部浮在内容上，
            // 滚动时由 miuix 自己绘制渐进模糊带（不再在 AppMaterial 里重复实现）。
            progressiveBlur = true,
            enableWindowDim = enableWindowDim,
            title = title,
            startAction = startAction,
            endAction = endAction,
            // 取消 sheet 内边距：内容层与背景面板才能铺满整个宽度（左右留白由 AppBottomSheet 加在内容上）
            insideMargin = DpSize.Zero,
            onDismissFinished = onDismissFinished,
            content = { _ -> content() },
        )
    }

    @Composable
    override fun BoxScope.PopupHost(
        show: Boolean, onDismissRequest: () -> Unit, anchorBounds: Rect, backdrop: Backdrop?,
        modifier: Modifier, alignStart: Boolean, content: @Composable ColumnScope.() -> Unit,
        preBlurred: Boolean, sizing: top.yukonga.miuix.kmp.glass.GlassPopupSizing, contentPadding: PaddingValues,
    ) {
        // 同 DialogHost：预模糊取样源上不再叠加 20dp 实时模糊
        val base = appPopupVisuals(sampling)
        val visuals = if (sampling && preBlurred && backdrop != null && !(sampling && GlassLook.custom())) {
            base.copy(material = base.material?.copy(blurRadius = 0.dp))
        } else base
        GlassPopup(
            show = show,
            onDismissRequest = onDismissRequest,
            anchorBounds = anchorBounds,
            backdrop = bd(backdrop),
            modifier = modifier,
            horizontalAlignment = if (alignStart) androidx.compose.ui.Alignment.Start else androidx.compose.ui.Alignment.End,
            visuals = visuals,
            sizing = sizing,
            contentPadding = contentPadding,
            content = content,
        )
    }

    @Composable
    override fun DropdownRow(
        onSelectedIndexChange: (Int) -> Unit, items: List<String>, selectedIndex: Int, title: String,
        backdrop: Backdrop?, modifier: Modifier, enabled: Boolean, showValue: Boolean, summary: String?,
        startAction: @Composable (() -> Unit)?, insideMargin: PaddingValues, visuals: GlassPopupVisuals,
        marqueeItems: Boolean,
    ) {
        GlassDropdownPreference(
            onSelectedIndexChange = onSelectedIndexChange,
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            backdrop = bd(backdrop),
            modifier = modifier,
            enabled = enabled,
            showValue = showValue,
            summary = summary,
            startAction = startAction,
            insideMargin = insideMargin,
            visuals = visuals,
            marqueeItems = marqueeItems,
        )
    }

    @Composable
    override fun BoxScope.CascadingMenuHost(
        show: Boolean, entries: List<DropdownEntry>, onDismissRequest: () -> Unit,
        anchor: GlassPopupAnchor, anchorContent: @Composable () -> Unit, backdrop: Backdrop?,
        modifier: Modifier, maxHeight: Dp?, minWidth: Dp,
        collapseOnSelection: Boolean, preBlurred: Boolean,
        horizontalAlignment: Alignment.Horizontal, openUp: Boolean,
    ) {
        // 同 PopupHost：预模糊取样源上不再叠加实时模糊
        val base = appPopupVisuals(sampling)
        val visuals = if (sampling && preBlurred && backdrop != null && !(sampling && GlassLook.custom())) {
            base.copy(material = base.material?.copy(blurRadius = 0.dp))
        } else base
        GlassIconDropdownMenu(
            show = show,
            onDismissRequest = onDismissRequest,
            anchor = anchor,
            anchorContent = anchorContent,
            entries = entries,
            backdrop = bd(backdrop),
            modifier = modifier,
            sizing = GlassPopupSizing(
                minWidth = minWidth,
                maxHeight = maxHeight ?: GlassPopupDefaults.MaxHeight,
            ),
            horizontalAlignment = horizontalAlignment,
            openUp = openUp,
            visuals = visuals,
            collapseOnSelection = collapseOnSelection,
        )
    }

    @Composable
    override fun SwitchRow(
        checked: Boolean, onCheckedChange: (Boolean) -> Unit, title: String, modifier: Modifier,
        summary: String?, enabled: Boolean, startAction: @Composable (() -> Unit)?,
    ) {
        SwitchPreference(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            modifier = modifier,
            summary = summary,
            enabled = enabled,
            startAction = startAction,
        )
    }

    @Composable
    override fun ToggleSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier, enabled: Boolean) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }

    @Composable
    override fun ActionButton(
        onClick: () -> Unit, modifier: Modifier, enabled: Boolean, inPage: Boolean, role: GlassDialogButtonRole,
        cornerRadius: Dp, minHeight: Dp, content: @Composable RowScope.() -> Unit,
    ) {
        GlassDialogButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            role = role,
            cornerRadius = cornerRadius,
            minHeight = minHeight,
            content = content,
        )
    }

    @Composable
    override fun LabelButton(
        text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, primary: Boolean,
        inPage: Boolean, cornerRadius: Dp, minWidth: Dp, minHeight: Dp, insideMargin: PaddingValues,
        textStyle: TextStyle?,
    ) {
        top.yukonga.miuix.kmp.basic.TextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = cornerRadius,
            minWidth = minWidth,
            minHeight = minHeight,
            colors = if (primary) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
            insideMargin = insideMargin,
            textStyle = textStyle,
        )
    }

    @Composable
    override fun RoundButton(
        onClick: () -> Unit, backdrop: LiquidBackdrop?, modifier: Modifier, size: Dp, tint: Color,
        tintAlpha: Float, coloredTint: Boolean, enabled: Boolean, surfaceVisible: Boolean,
        content: @Composable () -> Unit,
    ) {
        HapticGlassIconButton(
            onClick = { if (enabled) onClick() },
            modifier = modifier.alpha(if (enabled) 1f else 0.4f),
            // 顶栏里为 null（继承顶栏）；页面里浮在内容上的按钮（阅读器）由页面提供采样源
            backdrop = bd(LocalPageGlassBackdrop.current),
            content = content,
        )
    }

    @Composable
    override fun SmallButton(
        onClick: () -> Unit, backdrop: LiquidBackdrop?, modifier: Modifier, size: Dp, enabled: Boolean,
        inPage: Boolean, content: @Composable () -> Unit,
    ) {
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val dark = isAppDarkTheme()
        top.yukonga.miuix.kmp.glass.GlassIconButton(
            style = GlassLook.barStyle(dark),
            material = if (GlassLook.custom()) GlassLook.barMaterial(dark) else null,
            onClick = {
                if (enabled) {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            },
            modifier = modifier.alpha(if (enabled) 1f else 0.4f),
            size = size,
            shadow = null,
            content = content,
        )
    }

    @Composable
    override fun FloatingButton(
        onClick: () -> Unit, backdrop: LiquidBackdrop?, modifier: Modifier, primary: Boolean,
        content: @Composable () -> Unit,
    ) {
        FloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            containerColor = if (primary) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
            content = content,
        )
    }

    @Composable
    override fun NavBackButton(backdrop: LiquidBackdrop?, surfaceVisible: Boolean, onClick: () -> Unit) {
        GlassBackButton(onClick = onClick, backdrop = bd(LocalPageGlassBackdrop.current))
    }

    @Composable
    override fun PillActionButton(
        text: String, onClick: () -> Unit, backdrop: LiquidBackdrop?, modifier: Modifier,
        role: LiquidRole, enabled: Boolean,
    ) {
        // 页面里的胶囊（阅读器的上一章 / 目录 / 下一章）：miuix 的 GlassDialogButton 只是一层 6% 灰的平底，
        // 不采样背景，放在页面上就像透明的。有页面采样源时画成玻璃胶囊，材质与顶栏按钮一致
        val pageBackdrop = bd(LocalPageGlassBackdrop.current)
        if (pageBackdrop != null && role != LiquidRole.Primary) {
            val dark = isAppDarkTheme()
            val shape = remember { top.yukonga.miuix.kmp.material.GlassShape(GlassDialogButtonDefaults.MinHeight / 2) }
            val colors = GlassDialogButtonDefaults.buttonColors(
                if (role == LiquidRole.Destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Normal,
            )
            Box(
                modifier = modifier
                    .heightIn(min = GlassDialogButtonDefaults.MinHeight)
                    .alpha(if (enabled) 1f else 0.4f)
                    .glassPanel(
                        backdrop = pageBackdrop,
                        shape = shape,
                        style = GlassLook.barStyle(dark),
                        material = if (GlassLook.custom()) GlassLook.barMaterial(dark) else GlassTopAppBarDefaults.buttonMaterial(),
                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                        shading = false,
                        fallback = Modifier.clip(shape).background(GlassTopAppBarDefaults.buttonFill()),
                    )
                    .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.button,
                    color = if (enabled) colors.contentColor else colors.disabledContentColor,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            return
        }
        GlassDialogButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            role = when (role) {
                LiquidRole.Primary -> GlassDialogButtonRole.Primary
                LiquidRole.Destructive -> GlassDialogButtonRole.Destructive
                LiquidRole.Normal -> GlassDialogButtonRole.Normal
            },
        ) {
            Text(text = text, style = MiuixTheme.textStyles.button)
        }
    }

    @Composable
    override fun Chip(
        text: String, onClick: () -> Unit, backdrop: LiquidBackdrop?, modifier: Modifier, enabled: Boolean, color: Color,
    ) {
        val pageBackdrop = bd(LocalPageGlassBackdrop.current)
        val dark = isAppDarkTheme()
        val shape = remember { top.yukonga.miuix.kmp.material.GlassShape(16.dp) }
        if (pageBackdrop != null) {
            Box(
                modifier = modifier
                    .height(32.dp)
                    .alpha(if (enabled) 1f else 0.4f)
                    .glassPanel(
                        backdrop = pageBackdrop,
                        shape = shape,
                        style = GlassLook.barStyle(dark),
                        material = if (GlassLook.custom()) GlassLook.barMaterial(dark) else GlassTopAppBarDefaults.buttonMaterial(),
                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                        shadow = null,
                        shading = false,
                        fallback = Modifier.clip(shape).background(GlassTopAppBarDefaults.buttonFill()),
                    )
                    .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    fontSize = 13.sp,
                    color = if (color.isSpecified) color else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    maxLines = 1,
                )
            }
            return
        }
        // 无页面采样（网页态 / 关闭模糊）：使用与抽象玻璃一致的回退底色，不额外画矩形阴影
        Box(
            modifier = modifier
                .height(32.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .clip(shape)
                .background(GlassTopAppBarDefaults.buttonFill())
                .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                color = if (color.isSpecified) color else MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp),
                maxLines = 1,
            )
        }
    }
}



object MiuixGlassMaterial : MiuixGlassMaterialBase(true)

/** 关闭模糊：与 miuix-glass 同一套组件，但不采样背景，面板与按钮都是实色回退底。 */
object FlatMaterial : MiuixGlassMaterialBase(false)

/* ------------------------------ 门面：业务代码只调用这些 ------------------------------ */

/** 对话框 */
@Composable
fun AppGlassDialog(
    onDismissRequest: () -> Unit,
    show: Boolean,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    /** backdrop 是预模糊的壁纸层时传 true（miuix 材质据此跳过实时模糊；液态材质不受影响）。 */
    preBlurred: Boolean = false,
    content: @Composable () -> Unit,
) {
    val material = currentMaterial()
    material.DialogHost(
        onDismissRequest, show, backdrop, modifier, title, summary, onDismissFinished,
        content = rememberOverlayContent(content),
        preBlurred = preBlurred,
    )
}

/** 所有 bottom sheet 标题行左右两侧圆钮的尺寸，与 miuix 的 GlassBottomSheet 头部按钮一致（44dp 圆钮 + 22dp 图标）。 */
val SheetHeaderButtonSize: Dp = 44.dp
val SheetHeaderIconSize: Dp = 22.dp

/** 底部 sheet */
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    show: Boolean,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    enableWindowDim: Boolean = true,
    title: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endAction: @Composable (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    /**
     * 内容与标题栏按钮的左右留白。sheet 本身已取消内边距（insideMargin = 0），
     * 留白改由这里加在内容上；传 0.dp 可让内容（如列表分割线）通栏铺满。
     */
    contentHorizontalPadding: Dp = BottomSheetDefaults.insideMargin.width,
    /**
     * 内容自带滚动容器时传 true：sheet 不再给内容加上下内边距，内容自己读 [LocalBottomSheetInsets]
     * （头部高度 / 导航栏高度）并交给滚动容器做 contentPadding，列表才能铺到头部和导航栏下面再渐隐。
     * 默认 false：不滚动的内容整体被推到头部下方、导航栏上方，不用自己处理导航栏留白。
     */
    scrollContent: Boolean = false,
    /** 关闭内容层的离屏渐隐合成；承载 WebView 等原生 surface 时应设为 false。 */
    fadeContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    val material = currentMaterial()
    // 标题栏两侧按钮原先靠 sheet 内边距离开屏幕边缘，现在自己补上
    val start: (@Composable () -> Unit)? = startAction?.let { a ->
        // 左右都留白：标签页头部整行放在 startAction 里并铺满宽度，只留左边距会让右侧按钮贴边溢出
        { Box(Modifier.padding(horizontal = contentHorizontalPadding)) { a() } }
    }
    val end: (@Composable () -> Unit)? = endAction?.let { a ->
        { Box(Modifier.padding(end = contentHorizontalPadding)) { a() } }
    }
    material.SheetHost(
        onDismissRequest, show, backdrop, modifier, enableWindowDim, title, start, end, onDismissFinished,
        // 所有 sheet 统一走这里：沉浸内容层（上下边缘渐隐、头部 / 导航栏留白）
        content = rememberOverlayContent(
            content,
            immersive = true,
            sheetContentPadding = contentHorizontalPadding,
            padInsets = !scrollContent,
            fadeContent = fadeContent,
        ),
    )
}

/** 弹出菜单 */
@Composable
fun BoxScope.AppGlassPopup(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    /** true：弹窗左边缘对齐锚点左边缘（向右展开）；默认 false：右边缘对齐锚点右边缘（向左展开）。 */
    alignStart: Boolean = false,
    /** backdrop 是预模糊的壁纸层时传 true（miuix 材质据此跳过实时模糊；液态材质不受影响）。 */
    preBlurred: Boolean = false,
    /** 弹窗宽度上下限；默认 200–288dp。 */
    sizing: top.yukonga.miuix.kmp.glass.GlassPopupSizing = top.yukonga.miuix.kmp.glass.GlassPopupSizing(),
    contentPadding: PaddingValues = PaddingValues(vertical = GlassPopupDefaults.ContentPaddingVertical),
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = currentMaterial()
    val liquidBackdrop = LocalLiquidBackdrop.current
    val mode = LocalBlurMode.current
    val glassParams = LocalGlassParams.current
    val liquidParams = LocalLiquidParams.current
    with(m) {
        PopupHost(
            show, onDismissRequest, anchorBounds, backdrop, modifier, alignStart,
            content = {
                CompositionLocalProvider(LocalLiquidBackdrop provides liquidBackdrop, LocalBlurMode provides mode, LocalGlassParams provides glassParams, LocalLiquidParams provides liquidParams) {
                    content()
                }
            },
            preBlurred = preBlurred,
            sizing = sizing,
            contentPadding = contentPadding,
        )
    }
}

/** 下拉选择行 */
@Composable
fun AppDropdownPreference(
    onSelectedIndexChange: (Int) -> Unit,
    items: List<String>,
    selectedIndex: Int,
    title: String,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showValue: Boolean = true,
    summary: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    insideMargin: PaddingValues = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.InsideMargin,
    visuals: GlassPopupVisuals = appPopupVisuals(),
    marqueeItems: Boolean = false,
) = currentMaterial().DropdownRow(
    onSelectedIndexChange, items, selectedIndex, title, backdrop, modifier, enabled, showValue,
    summary, startAction, insideMargin, visuals, marqueeItems,
)

/**
 * 级联菜单弹层（见 [AppMaterial.CascadingMenuHost]）。弹层锚在「调用处所在的布局」上，所以要和锚点按钮放进同一个 Box；
 * 需要整套「按钮 + 弹层」时直接用 [AppIconCascadingMenu]。
 */
/** 级联菜单每个子菜单首屏 / 每次「加载更多」的条数。 */
private const val CascadePageSize = 20

/**
 * 给级联菜单做懒加载，并让菜单打开时能定位到当前选中项。
 *
 * Miuix 的 GlassIconDropdownMenu 会把 children 一次性全部组合出来；书源订阅动辄上百条，
 * 展开时会卡很久，所以每层只放一页（[CascadePageSize] 条）。初始窗口不是固定从第 0 条开始，
 * 而是**选中项所在的那一页**：选中项在窗口里，miuix 的 bringIntoView 才能把它滚进视野；
 * 窗口上方 / 下方各补一条「加载更早 / 加载更多」，可以继续往两头翻。
 * 同时把叶子项的点击包一层收起：菜单本身用 collapseOnSelection = false 运行，
 * 否则点「加载更早 / 更多」也会被当成选中而关闭菜单。
 */
@Composable
private fun paginateCascadeEntries(
    entries: List<DropdownEntry>,
    collapseOnSelection: Boolean,
    onDismissRequest: () -> Unit,
): List<DropdownEntry> {
    // key -> (向前多加载的页数, 向后多加载的页数)；初始窗口由选中项位置决定，不计入这里
    val extra = remember { mutableStateMapOf<String, Pair<Int, Int>>() }

    fun initialRange(items: List<DropdownItem>): IntRange {
        val selected = items.indexOfFirst { it.selected || it.children.orEmpty().any { c -> c.selected } }
        val start = if (selected >= 0) (selected / CascadePageSize) * CascadePageSize else 0
        return start until (start + CascadePageSize).coerceAtMost(items.size)
    }

    fun window(key: String, items: List<DropdownItem>): IntRange {
        if (items.isEmpty()) return IntRange.EMPTY
        val (earlier, more) = extra[key] ?: (0 to 0)
        val base = initialRange(items)
        val start = (base.first - earlier * CascadePageSize).coerceAtLeast(0)
        val end = (base.last + 1 + more * CascadePageSize).coerceAtMost(items.size)
        return start until end
    }

    fun leaf(item: DropdownItem): DropdownItem {
        if (!item.children.isNullOrEmpty() || !collapseOnSelection) return item
        val original = item.onClick
        return item.copy(
            onClick = {
                original?.invoke()
                onDismissRequest()
            },
        )
    }

    fun page(items: List<DropdownItem>, key: String): List<DropdownItem> {
        if (items.isEmpty()) return emptyList()
        val range = window(key, items)
        val result = ArrayList<DropdownItem>(range.count() + 2)
        if (range.first > 0) {
            result += DropdownItem(
                text = tr("加载更早（还有 {0} 项）", range.first),
                onClick = {
                    val (earlier, more) = extra[key] ?: (0 to 0)
                    extra[key] = (earlier + 1) to more
                },
            )
        }
        for (index in range) {
            val item = items[index]
            val children = item.children
            if (!children.isNullOrEmpty()) {
                result += item.copy(children = page(children, "$key/i$index"))
            } else {
                result += leaf(item)
            }
        }
        val remaining = items.size - (range.last + 1)
        if (remaining > 0) {
            result += DropdownItem(
                text = tr("加载更多（还有 {0} 项）", remaining),
                onClick = {
                    val (earlier, more) = extra[key] ?: (0 to 0)
                    extra[key] = earlier to (more + 1)
                },
            )
        }
        return result
    }

    return entries.mapIndexed { index, entry ->
        entry.copy(items = page(entry.items, "e$index"))
    }
}

/**
 * 级联菜单弹层（见 [AppMaterial.CascadingMenuHost]）。
 *
 * 新版 miuix `GlassIconDropdownMenu` 需要和锚点处在同一个根 BoxScope，业务调用点大多在顶栏 /
 * sheet 的局部布局里，直接用会被布局边界裁掉。这里用一个全屏 [Popup] 承载菜单：
 * 弹层拿到整屏坐标，锚点仍由 [GlassPopupAnchor] 从主窗口上报，展开 / 子菜单形变都由 miuix 负责。
 */
@Composable
fun AppCascadingPopup(
    show: Boolean,
    entries: List<DropdownEntry>,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    anchorContent: @Composable () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    maxHeight: Dp? = null,
    minWidth: Dp = 200.dp,
    /** true：点中任意叶子项后收起（默认）。 */
    collapseOnSelection: Boolean = true,
    /** backdrop 是预模糊的壁纸层时传 true（miuix 材质据此跳过实时模糊；液态材质不受影响）。 */
    preBlurred: Boolean = false,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    openUp: Boolean = false,
) {
    var mounted by remember { mutableStateOf(show) }
    if (show) mounted = true
    LaunchedEffect(show) {
        if (!show) {
            delay(900) // 等 miuix 的收起形变完整播完，再销毁 Popup；过早销毁会截断回图标的动画
            mounted = false
        }
    }
    if (!mounted) return
    Popup(
        // 固定铺满屏幕原点：菜单面板关闭时要向顶栏图标移动，Popup 窗口不能跟着锚点偏移，
        // 否则面板会在窗口边界处被截成菜单右上角的小圆。
        popupPositionProvider = object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = IntOffset.Zero
        },
        properties = PopupProperties(
            focusable = true,
            // 关闭时面板会向顶栏图标收缩；不要按 Popup 自身的窗口边界裁剪，
            // 否则动画会在菜单右上角被截成一个小圆再消失。
            clippingEnabled = false,
            // 外部点击 / 返回由 miuix 的弹层自己处理（含预测性返回动画），避免 Popup 抢先关窗
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            val pagedEntries = paginateCascadeEntries(entries, collapseOnSelection, onDismissRequest)
            with(currentMaterial()) {
                CascadingMenuHost(
                    show = show,
                    entries = pagedEntries,
                    onDismissRequest = onDismissRequest,
                    anchor = anchor,
                    anchorContent = anchorContent,
                    backdrop = backdrop,
                    modifier = modifier,
                    maxHeight = maxHeight,
                    minWidth = minWidth,
                    // 叶子项的收起由 paginateCascadeEntries 包装；这里必须为 false，
                    // 否则点「加载更多」也会触发收起。
                    collapseOnSelection = false,
                    preBlurred = preBlurred,
                    horizontalAlignment = horizontalAlignment,
                    openUp = openUp,
                )
            }
        }
    }
}

/**
 * 点击按钮 / 图标弹出的普通菜单：沿用新版 [GlassIconDropdownMenu] 的锚点形变与分页，
 * 但调用处已经拿到的是一块 [anchorBounds]（按钮下方 / 上方的窗口坐标），没有可挂
 * [rememberGlassPopupAnchor] 的真实控件，所以把这块 bounds 直接写进锚点。
 *
 * sheet / dialog / 设置页的行点击菜单不要走这里。
 */
@Composable
fun AppGlassMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorBounds: Rect,
    backdrop: Backdrop?,
    entries: List<DropdownEntry>,
    modifier: Modifier = Modifier,
    maxHeight: Dp? = null,
    minWidth: Dp = 200.dp,
    alignStart: Boolean = false,
    openUp: Boolean = false,
    preBlurred: Boolean = false,
) {
    val anchor = rememberGlassPopupAnchor()
    SideEffect {
        anchor.setAnchorBounds(anchorBounds, cornerRadius = 16.dp)
    }
    AppCascadingPopup(
        show = show,
        entries = entries,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        anchorContent = {},
        backdrop = backdrop,
        modifier = modifier,
        maxHeight = maxHeight,
        minWidth = minWidth,
        collapseOnSelection = true,
        preBlurred = preBlurred,
        horizontalAlignment = if (alignStart) Alignment.Start else Alignment.End,
        openUp = openUp,
    )
}

/**
 * 级联菜单：一个圆形图标按钮（随「高级材质」变化），点开后从按钮形变展开 miuix 最新的
 * [GlassIconDropdownMenu]。[entries] 里带 children 的项是子菜单触发行。
 *
 * @param liquid 圆钮液态材质用的取样层（同 [LiquidGlassButton] 的 backdrop）
 * @param backdrop 弹层玻璃材质用的取样层（同 [AppGlassPopup] 的 backdrop）
 */
@Composable
fun AppIconCascadingMenu(
    entries: List<DropdownEntry>,
    liquid: LiquidBackdrop?,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    surfaceVisible: Boolean = true,
    size: Dp = GlassTopAppBarDefaults.ButtonSize,
    tint: Color = MiuixTheme.colorScheme.surfaceContainer,
    tintAlpha: Float = 0.35f,
    coloredTint: Boolean = false,
    fab: Boolean = false,
    fabPrimary: Boolean = false,
    maxHeight: Dp? = null,
    collapseOnSelection: Boolean = true,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val latestExpandedChange by rememberUpdatedState(onExpandedChange)
    val nonEmpty = remember(entries) { entries.filter { it.items.isNotEmpty() } }
    val anchor = rememberGlassPopupAnchor()
    fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        latestExpandedChange?.invoke(value)
    }
    Box(modifier = modifier) {
        val open = {
            setExpanded(!expanded)
            if (expanded) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
        }
        val anchorModifier = Modifier.glassPopupAnchor(
            anchor,
            cornerRadius = if (fab) 28.dp else size / 2,
            floating = true,
        )
        if (fab) {
            LiquidGlassFab(
                onClick = open,
                backdrop = liquid,
                modifier = anchorModifier,
                primary = fabPrimary,
                content = { Box(Modifier.glassPopupAnchorContent(anchor)) { content() } },
            )
        } else {
            LiquidGlassButton(
                onClick = open,
                backdrop = liquid,
                enabled = enabled && nonEmpty.isNotEmpty(),
                surfaceVisible = surfaceVisible,
                modifier = anchorModifier,
                size = size,
                tint = tint,
                tintAlpha = tintAlpha,
                coloredTint = coloredTint,
                content = { Box(Modifier.glassPopupAnchorContent(anchor)) { content() } },
            )
        }
        if (nonEmpty.isNotEmpty()) {
            AppCascadingPopup(
                show = expanded,
                entries = nonEmpty,
                onDismissRequest = { setExpanded(false) },
                anchor = anchor,
                anchorContent = content,
                backdrop = backdrop,
                maxHeight = maxHeight,
                collapseOnSelection = collapseOnSelection,
            )
        }
    }
}

/**
 * 级联下拉行：外观同 [AppDropdownPreference]（标题 + 当前值 + 箭头），点开后从整行形变展开
 * miuix 最新的 [GlassIconDropdownMenu]。[entries] 里带 children 的项是子菜单触发行（例如按订阅分组展开）；
 * 选中状态由各项的 selected 决定，这里只负责显示 [valueText]。
 */
@Composable
fun AppCascadingDropdownPreference(
    entries: List<DropdownEntry>,
    title: String,
    valueText: String,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    summary: String? = null,
    insideMargin: PaddingValues = top.yukonga.miuix.kmp.basic.BasicComponentDefaults.InsideMargin,
    maxHeight: Dp? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val nonEmpty = remember(entries) { entries.filter { it.items.isNotEmpty() } }
    val actualEnabled = enabled && nonEmpty.isNotEmpty()
    val anchor = rememberGlassPopupAnchor()
    Box(modifier = modifier) {
        BasicComponent(
            title = title,
            summary = summary,
            insideMargin = insideMargin,
            modifier = Modifier.glassPopupAnchorRow(anchor),
            endActions = {
                Text(
                    text = valueText,
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -90f },
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
            onClick = {
                if (actualEnabled) {
                    expanded = !expanded
                    if (expanded) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                }
            },
            enabled = actualEnabled,
        )
        if (nonEmpty.isNotEmpty()) {
            AppCascadingPopup(
                show = expanded,
                entries = nonEmpty,
                onDismissRequest = { expanded = false },
                anchor = anchor,
                anchorContent = {},
                backdrop = backdrop,
                maxHeight = maxHeight,
            )
        }
    }
}

/** 带标题的开关行 */
@Composable
fun AppSwitchPreference(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    startAction: @Composable (() -> Unit)? = null,
) = currentMaterial().SwitchRow(checked, onCheckedChange, title, modifier, summary, enabled, startAction)

/** 独立开关 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = currentMaterial().ToggleSwitch(checked, onCheckedChange, modifier, enabled)

/** 弹窗 / sheet 底部按钮（取代 GlassDialogButton）；放在页面卡片里时传 inPage = true。 */
@Composable
fun AppDialogButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    inPage: Boolean = false,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
    cornerRadius: Dp = GlassDialogButtonDefaults.CornerRadius,
    minHeight: Dp = GlassDialogButtonDefaults.MinHeight,
    content: @Composable RowScope.() -> Unit,
) = currentMaterial().ActionButton(onClick, modifier, enabled, inPage, role, cornerRadius, minHeight, content)

/**
 * 文字按钮（取代 miuix TextButton）。[inPage] 为 true 表示按钮在页面内容里（位于液态玻璃采样层内部），
 * 液态材质下改用实色底，避免递归采样。
 */
@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    inPage: Boolean = false,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    textStyle: TextStyle? = null,
) = currentMaterial().LabelButton(
    text, onClick, modifier, enabled, primary, inPage, cornerRadius, minWidth, minHeight, insideMargin, textStyle,
)

/** 圆形图标按钮（顶栏按钮与 miuix 一致：GlassTopAppBarDefaults.ButtonSize = 44dp） */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    backdrop: LiquidBackdrop?,
    modifier: Modifier = Modifier,
    size: Dp = GlassTopAppBarDefaults.ButtonSize,
    tint: Color = MiuixTheme.colorScheme.surfaceContainer,
    tintAlpha: Float = 0.35f,
    coloredTint: Boolean = false,
    enabled: Boolean = true,
    surfaceVisible: Boolean = true,
    content: @Composable () -> Unit,
) = currentMaterial().RoundButton(
    onClick, backdrop, modifier, size, tint, tintAlpha, coloredTint, enabled, surfaceVisible, content,
)

/** 小型圆形图标按钮（默认 28dp），背景随「高级材质」变化；页面列表里的小按钮传 inPage = true。 */
@Composable
fun AppSmallButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: LiquidBackdrop? = null,
    size: Dp = 28.dp,
    enabled: Boolean = true,
    inPage: Boolean = true,
    content: @Composable () -> Unit,
) = currentMaterial().SmallButton(onClick, backdrop, modifier, size, enabled, inPage, content)

/** FAB：56dp 圆形 */
@Composable
fun LiquidGlassFab(
    onClick: () -> Unit,
    backdrop: LiquidBackdrop?,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    content: @Composable () -> Unit,
) = currentMaterial().FloatingButton(onClick, backdrop, modifier, primary, content)

/** 顶栏返回键 */
@Composable
fun LiquidGlassBackButton(backdrop: LiquidBackdrop?, surfaceVisible: Boolean, onClick: () -> Unit) =
    currentMaterial().NavBackButton(backdrop, surfaceVisible, onClick)

/** sheet / 对话框底部左右并排的胶囊按钮 */
@Composable
fun LiquidGlassPillButton(
    text: String,
    onClick: () -> Unit,
    backdrop: LiquidBackdrop?,
    modifier: Modifier = Modifier,
    role: LiquidRole = LiquidRole.Normal,
    enabled: Boolean = true,
) = currentMaterial().PillActionButton(text, onClick, backdrop, modifier, role, enabled)

/** 页面内小号玻璃胶囊（全屏搜索页快捷输入等），按当前高级材质渲染 */
@Composable
fun AppChip(
    text: String,
    onClick: () -> Unit,
    backdrop: LiquidBackdrop? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
) = currentMaterial().Chip(text, onClick, backdrop, modifier, enabled, color)
