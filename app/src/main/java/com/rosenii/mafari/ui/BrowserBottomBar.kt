/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.draw.drawWithContent
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.download.DownloadState
import com.rosenii.mafari.download.Downloader
import androidx.compose.runtime.Stable
import androidx.compose.runtime.snapshotFlow
import top.yukonga.miuix.kmp.icon.symbol.Download

import android.app.Activity
import android.os.Build
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.runtime.State
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.drag
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.rosenii.mafari.appContainer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur as backdropBlur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import kotlinx.coroutines.CoroutineStart
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import androidx.compose.ui.text.drawText
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.HorizontalSplit
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as rememberKyantBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.symbol.toImageVector

/** MIUIX Glass 底板：主页用 glassPanel 真玻璃；无采样/关模糊时回退到渐变底板。 */
@Composable
internal fun Modifier.glassBar(
    backdrop: LayerBackdrop?,
    corner: Dp,
    blurEnabled: Boolean = true,
    textureBlurEnabled: Boolean = true,
    liquid: com.kyant.backdrop.Backdrop? = null,
): Modifier {
    val dark = isAppDarkTheme()
    if (liquid != null && blurEnabled && textureBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val liquidShape = RoundedCornerShape(corner)
        val lp = LocalLiquidParams.current
        return this.drawBackdrop(
            backdrop = liquid,
            shape = { liquidShape },
            effects = {
                if (lp.vibrancy) vibrancy()
                if (lp.hasColorTweak) colorControls(brightness = lp.brightness, saturation = lp.saturation)
                if (lp.hasBlur) backdropBlur(lp.blurDp(1.5f).dp.toPx())
                if (lp.hasLens) {
                    lens(
                        lp.lensHeightDp(18f).dp.toPx(), lp.lensAmountDp(40f).dp.toPx(),
                        depthEffect = lp.depthEffect, chromaticAberration = lp.chromaticAberration,
                    )
                }
            },
            onDrawSurface = { drawRect(Color.White.copy(alpha = lp.tintAlpha(if (dark) 0.04f else 0.14f))) },
        )
    }
    val glassShape = GlassShape(corner)
    val rounded = RoundedCornerShape(corner)
    val canUseGlass = blurEnabled && textureBlurEnabled && backdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // 关闭模糊时使用接近不透明的纯色底板；网页态（无采样）提高不透明度，避免内容透出干扰。
    val tint = when {
        !blurEnabled -> Brush.verticalGradient(
            listOf(
                MiuixTheme.colorScheme.surface.copy(alpha = 0.97f),
                MiuixTheme.colorScheme.surface.copy(alpha = 0.97f),
            ),
        )
        dark -> Brush.verticalGradient(listOf(Color(0xF02B2B31), Color(0xE81A1A20)))
        else -> Brush.verticalGradient(listOf(Color(0xF0FFFFFF), Color(0xE8E7EAF0)))
    }

    return this.glassPanel(
        backdrop = if (canUseGlass) backdrop else null,
        shape = glassShape,
        style = GlassLook.style(dark),
        material = if (canUseGlass) GlassLook.material(dark) else null,
        stroke = if (blurEnabled) GlassEdgeStrokes.forTheme(dark) else null,
        shading = GlassLook.shading(),
        fallback = Modifier
            .clip(rounded)
            .background(tint, rounded)
            .border(
                width = 1.dp,
                color = if (dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.9f),
                shape = rounded,
            ),
    )
}

/**
 * 停靠样式的底板：平铺到屏幕边缘的整宽玻璃条，直角、无外框，只在与网页相接的那一侧画一条发丝线。
 * 与 [glassBar] 同一套取样 / 回退逻辑（液态玻璃 → MIUIX 玻璃 → 纯色），只是形状和描边不同。
 * 液态玻璃模式下不用透镜折射（整宽直条的边缘折射会很怪），只做模糊 + 轻微着色。
 * [edge] 是栏所在的屏幕边：发丝线画在靠网页的一侧（栏在顶部 → 底边；栏在底部 → 顶边）。
 */
@Composable
internal fun Modifier.flatBarSurface(
    edge: BarEdge,
    backdrop: LayerBackdrop?,
    blurEnabled: Boolean = true,
    textureBlurEnabled: Boolean = true,
    liquid: com.kyant.backdrop.Backdrop? = null,
    /** true：没有取样（如 Gecko 网页态）/ 关闭模糊时的纯色底沿用默认悬浮底栏（[glassBar]）的颜色，而不是更不透明的停靠平铺色 */
    matchCapsuleTint: Boolean = false,
): Modifier {
    val dark = isAppDarkTheme()
    val surfaceColor = MiuixTheme.colorScheme.surface
    val lineColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.14f else 0.10f)
    val divider = Modifier.drawBehind {
        val h = 1.dp.toPx()
        val y = if (edge == BarEdge.Top) size.height - h / 2f else h / 2f
        drawLine(color = lineColor, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = h)
    }
    if (liquid != null && blurEnabled && textureBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val lp = LocalLiquidParams.current
        return this.drawBackdrop(
            backdrop = liquid,
            shape = { RectangleShape },
            effects = {
                if (lp.vibrancy) vibrancy()
                if (lp.hasColorTweak) colorControls(brightness = lp.brightness, saturation = lp.saturation)
                if (lp.hasBlur) backdropBlur(lp.blurDp(10f).dp.toPx())
            },
            onDrawSurface = { drawRect(surfaceColor.copy(alpha = lp.tintAlpha(if (dark) 0.62f else 0.72f))) },
        ).then(divider)
    }
    val canUseGlass = blurEnabled && textureBlurEnabled && backdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // 平铺的栏不再是「浮在内容上的小件」，而是页面的一部分：底板比胶囊更不透明，网页文字不会透出来干扰
    val tint = when {
        !blurEnabled -> Brush.verticalGradient(
            listOf(
                surfaceColor.copy(alpha = if (matchCapsuleTint) 0.97f else 0.98f),
                surfaceColor.copy(alpha = if (matchCapsuleTint) 0.97f else 0.98f),
            ),
        )
        matchCapsuleTint && dark -> Brush.verticalGradient(listOf(Color(0xF02B2B31), Color(0xE81A1A20)))
        matchCapsuleTint -> Brush.verticalGradient(listOf(Color(0xF0FFFFFF), Color(0xE8E7EAF0)))
        dark -> Brush.verticalGradient(listOf(Color(0xF52B2B31), Color(0xF51A1A20)))
        else -> Brush.verticalGradient(listOf(Color(0xF5FFFFFF), Color(0xF5EEF0F5)))
    }
    return this.glassPanel(
        backdrop = if (canUseGlass) backdrop else null,
        shape = GlassShape(0.dp),
        style = GlassLook.style(dark),
        material = if (canUseGlass) GlassLook.material(dark) else null,
        stroke = null,
        shading = GlassLook.shading(),
        fallback = Modifier.background(tint, RectangleShape),
    ).then(divider)
}

@Composable
internal fun BottomBar(
    liquid: com.kyant.backdrop.Backdrop? = null,
    blurEnabled: Boolean = true,
    textureBlurEnabled: Boolean = true,
    backdrop: LayerBackdrop,
    address: String,
    loading: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onHome: () -> Unit,
    tabCount: Int,
    onChange: (String) -> Unit,
    onGo: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onShare: () -> Unit,
    onTabs: () -> Unit,
    onNewTab: () -> Unit,
    onMore: () -> Unit,
    onRefresh: () -> Unit,
    onCopyAddress: () -> Unit,
    onAddressTap: () -> Unit = {},
    onFocusLost: () -> Unit = {},
    editing: Boolean = false,
    /** 当前页面能进入（或正处于）阅读模式：地址栏最左侧显示阅读图标 */
    readerVisible: Boolean = false,
    /** 正处于阅读模式：图标点亮 */
    readerActive: Boolean = false,
    onReader: () -> Unit = {},
    /** 当前页面有正在运行的脚本：在阅读图标的位置显示脚本图标（阅读图标优先，可阅读时由它占位） */
    scriptsRunning: Boolean = false,
    onScripts: () -> Unit = {},
    /** 下载图标状态：有下载在进行 / 有已完成未查看的下载时非 null；优先级 下载 > 阅读 > 脚本 */
    download: AddressDownloadState? = null,
    onDownload: () -> Unit = {},
    /** 当前页正在 / 已经翻译：地址栏最左侧显示翻译图标（优先级最高） */
    translateVisible: Boolean = false,
    /** 正显示原文：图标变灰；译文时是主题色 */
    translateOriginal: Boolean = false,
    onTranslateToggle: () -> Unit = {},
    /** 本页嗅探到的媒体个数（媒体嗅探关闭时外层传 0）：>0 时地址栏最左侧显示媒体图标，点击弹出嗅探弹窗 */
    mediaCount: Int = 0,
    onMedia: () -> Unit = {},
    /** 当前搜索引擎：输入网址时地址栏最左侧显示它的图标，点击回报图标位置，由外层弹出引擎快捷切换菜单（null 则不显示） */
    searchEngine: com.rosenii.mafari.data.SearchEngine? = null,
    onEngineClick: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** 导航栏样式的尺寸参数（高度 / 圆角 / 按钮大小…）；默认是悬浮胶囊的尺寸 */
    metrics: BarMetrics = BarStyles.FloatingCapsule.metrics,
    /** false = 底板由外层通过 [BarStyle.surface] 画（停靠样式的底板要铺到状态栏 / 导航栏下面），这里只放按钮 */
    drawSurface: Boolean = true,
    /**
     * true = 输入地址时地址栏展开、盖住其余按钮（后退 / 前进 / 主页 / 标签页 / 更多），收起键盘（退出输入）后再恢复；
     * 带弹簧动画。默认样式（悬浮胶囊，顶部 / 底部）开启，其余样式保持原样。
     */
    expandOnEdit: Boolean = false,
    /** 外层给出的展开进度（首页下拉时跟手）；null = 按 [editing] 自己做弹簧 */
    expandProgress: androidx.compose.runtime.State<Float>? = null,
) {
    val haptic = LocalHapticFeedback.current
    // 展开进度 0..1：只在布局 / 绘制阶段读取（State 传下去），弹簧逐帧变化不会让整条栏重组。
    // 弹簧参数与外层胶囊宽度动画（BrowserFloatingBar 的 dynamicBottomBarWidth）一致，两者同步伸缩
    val ownExpand = animateFloatAsState(
        targetValue = if (expandOnEdit && editing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "addressExpand",
    )
    val expand = expandProgress ?: ownExpand
    val shape = RoundedCornerShape(29.dp)
    val showRefresh = shouldShowAddressRefresh(address = address, loading = loading, editing = editing)
    val downloadVisible = download?.visible == true
    val mediaVisible = mediaCount > 0
    val addressIcons = resolveAddressIcons(
        downloadVisible = downloadVisible,
        mediaVisible = mediaVisible,
        translateVisible = translateVisible,
        readerVisible = readerVisible,
        scriptsRunning = scriptsRunning,
        editing = editing,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.height),
    ) {
        // 空玻璃底板与按钮内容分层，避免 backdrop 采集层递归包含自身。
        if (drawSurface) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .glassBar(
                        backdrop = backdrop,
                        corner = metrics.corner,
                        blurEnabled = blurEnabled,
                        textureBlurEnabled = textureBlurEnabled,
                        liquid = liquid,
                    ),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                // 不裁剪内容层：按钮的柔光投影需要向按钮边缘外自然扩散。
                .padding(horizontal = metrics.contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CollapsibleBarSlot(progress = expand, alignEnd = false) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PressIcon(icon = MiuixIcons.Symbol.Back.toImageVector(), description = tr("后退"), enabled = canGoBack, buttonSize = metrics.buttonSize, onClick = onBack)
                    if (canGoForward) {
                        PressIcon(
                            icon = MiuixIcons.Symbol.Back.toImageVector(),
                            description = tr("前进"),
                            enabled = true,
                            flip = true,
                            buttonSize = metrics.buttonSize,
                            onClick = onForward,
                        )
                    } else {
                        PressIcon(
                            icon = MiuixIcons.Symbol.HomeScreen.toImageVector(),
                            description = tr("主页"),
                            enabled = true,
                            buttonSize = metrics.buttonSize,
                            onClick = onHome,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    // 展开时盖在其余按钮上面（右侧按钮在 Row 里排在地址栏后面，默认会画在它上面）
                    .then(if (expandOnEdit) Modifier.zIndex(1f) else Modifier)
                    .height(metrics.addressHeight)
                    .squircleClip(metrics.addressCorner)
                    .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.6f))
                    // 编辑中不挂点击 / 长按复制：长按要留给输入框（放大镜、选词、拖动光标），而不是复制网址
                    .then(
                        if (editing) Modifier else Modifier.combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAddressTap()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCopyAddress()
                            },
                        ),
                    )
                    // 左右两侧的图标（阅读 / 脚本 / 刷新）尽量贴边；文字与图标的间距由下面的 Spacer 负责
                    .padding(start = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 输入中：最左侧是当前搜索引擎图标（此时阅读 / 脚本 / 下载 / 翻译图标都不显示），点击切换引擎
                // 进出编辑态时图标横向展开 / 收起 + 淡入淡出，不再突然冒出来
                val engineMemo = remember { mutableStateOf(searchEngine) }
                if (searchEngine != null) engineMemo.value = searchEngine
                AnimatedVisibility(
                    visible = editing && searchEngine != null,
                    enter = fadeIn(tween(200)) + expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.Start,
                    ),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
                        shrinkTowards = Alignment.Start,
                    ),
                ) {
                    engineMemo.value?.let { engine ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AddressEngineButton(engine = engine, onClick = onEngineClick)
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
                // 左侧状态图标：默认共用一个位置（下载 > 媒体 > 翻译 > 阅读 > 脚本）；
                // 本页有媒体 / 可阅读、同时又有下载任务时左右并列：媒体（或阅读）在左，下载在右，翻译开启后翻译替换下载。
                // 进出输入态时横向收起 / 展开 + 淡入淡出
                // 退出动画期间 addressIcons 已经为空，用「最后一次的组合」把图标留到动画结束
                val lastIcons = remember { mutableStateOf(addressIcons) }
                if (addressIcons.first != null) lastIcons.value = addressIcons
                AnimatedVisibility(
                    visible = addressIcons.first != null,
                    enter = fadeIn(tween(200)) + expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.Start,
                    ),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
                        shrinkTowards = Alignment.Start,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shown = lastIcons.value
                        shown.first?.let { icon ->
                            AddressIconButton(
                                icon = icon,
                                download = download,
                                onDownload = onDownload,
                                mediaCount = mediaCount,
                                onMedia = onMedia,
                                translateOriginal = translateOriginal,
                                onTranslateToggle = onTranslateToggle,
                                readerActive = readerActive,
                                onReader = onReader,
                                onScripts = onScripts,
                            )
                        }
                        shown.second?.let { icon ->
                            Spacer(Modifier.width(AddressIconPairGap))
                            AddressIconButton(
                                icon = icon,
                                download = download,
                                onDownload = onDownload,
                                mediaCount = mediaCount,
                                onMedia = onMedia,
                                translateOriginal = translateOriginal,
                                onTranslateToggle = onTranslateToggle,
                                readerActive = readerActive,
                                onReader = onReader,
                                onScripts = onScripts,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                }
                if (loading) {
                    LoadingDot()
                    Spacer(Modifier.width(8.dp))
                }
                AddressField(
                    value = address,
                    onChange = onChange,
                    onGo = onGo,
                    editing = editing,
                    onStartEdit = onAddressTap,
                    onFocusLost = onFocusLost,
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCopyAddress()
                    },
                    modifier = Modifier.weight(1f),
                )
                // 网页加载完毕（非加载中、非输入中）时，地址栏最右端显示刷新图标
                AnimatedVisibility(
                    visible = showRefresh,
                    enter = fadeIn(tween(200)) + expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.End,
                    ),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
                        shrinkTowards = Alignment.End,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(6.dp))
                        AddressRefreshButton(onClick = onRefresh)
                    }
                }
                // 输入状态：地址栏最右侧是「搜索建议」开关（与刷新图标同一位置，输入时刷新图标不显示）
                AnimatedVisibility(
                    visible = editing,
                    enter = fadeIn(tween(200)) + expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.End,
                    ),
                    exit = fadeOut(tween(120)) + shrinkHorizontally(
                        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
                        shrinkTowards = Alignment.End,
                    ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(6.dp))
                        AddressSuggestButton()
                    }
                }
            }

            CollapsibleBarSlot(progress = expand, alignEnd = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TabIcon(count = tabCount, buttonSize = metrics.buttonSize, onClick = onTabs, onLongClick = onNewTab)
                    PressIcon(icon = MiuixIcons.Symbol.More.toImageVector(), description = tr("更多"), buttonSize = metrics.buttonSize, onClick = onMore)
                }
            }
        }
    }
}

/**
 * 工具栏两端的按钮组：[progress] 0 → 1 时宽度收到 0、同时淡出并略微缩小。
 * 内容停在原位不动，由旁边展开的地址栏（zIndex 更高）把它「盖住」，而不是滑走。
 * 淡出在前 55% 进度内完成，之后只剩宽度继续收拢，避免半透明按钮在地址栏底下透出来。
 * 进度只在 layout / graphicsLayer 阶段读取：弹簧逐帧变化不触发重组。
 * 宽度收到 0 后点击区也随之消失，被盖住的按钮点不到。
 */
@Composable
private fun CollapsibleBarSlot(
    progress: State<Float>,
    alignEnd: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val p = progress.value.coerceIn(0f, 1f)
                val w = (placeable.width * (1f - p)).roundToInt()
                layout(w, placeable.height) {
                    // 靠右的一组贴着栏的右缘收拢（内容右对齐），靠左的一组贴着左缘（内容左对齐）
                    placeable.place(if (alignEnd) w - placeable.width else 0, 0)
                }
            }
            .graphicsLayer {
                val p = progress.value.coerceIn(0f, 1f)
                alpha = (1f - p / 0.55f).coerceIn(0f, 1f)
                val scale = 1f - 0.18f * p
                scaleX = scale
                scaleY = scale
            },
    ) {
        content()
    }
}

/**
 * 图标轮廓重叠柔影：在原始矢量图标下方叠放两层轻微错位、模糊的同形图标。
 * 阴影跟随实际图标路径，不绘制圆形底影或按钮外轮廓。
 */
@Composable
internal fun IconWithContourShadow(
    imageVector: ImageVector,
    description: String,
    tint: Color,
    scale: Float,
    flip: Boolean = false,
    boxSize: androidx.compose.ui.unit.Dp = 24.dp,
) {
    val shadowAlpha = if (tint.alpha < 0.5f) 0.12f else 0.28f
    Box(contentAlignment = Alignment.Center) {
        // 暗色投影：向右下轻微错位，模糊后沿图标边缘自然扩散。
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.Black.copy(alpha = shadowAlpha),
            modifier = Modifier
                .size(boxSize)
                .offset(x = 0.8.dp, y = 1.0.dp)
                .blur(2.2.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (flip) rotationZ = 180f
                },
        )
        // 反向浅色柔影与暗影交叠，形成玻璃质感的轮廓层次。
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (tint.alpha < 0.5f) 0.10f else 0.24f),
            modifier = Modifier
                .size(boxSize)
                .offset(x = (-0.6).dp, y = (-0.6).dp)
                .blur(1.6.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (flip) rotationZ = 180f
                },
        )
        // 清晰图标置顶，避免阴影影响图标辨识度。
        Icon(
            imageVector = imageVector,
            contentDescription = description,
            tint = tint,
            modifier = Modifier
                .size(boxSize - 3.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    if (flip) rotationZ = 180f
                },
        )
    }
}

/** 右上角蓝色数字标（与标签页图标上的数字标同款） */
@Composable
internal fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(15.dp)
            .widthIn(min = 15.dp)
            .squircleClip(8.dp)
            .background(MiuixTheme.colorScheme.primary)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
        )
    }
}

@Composable
internal fun TabIcon(count: Int, onClick: () -> Unit, onLongClick: () -> Unit, buttonSize: Dp = 44.dp) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "tabPress",
    )
    val color = MiuixTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(31.dp), contentAlignment = Alignment.Center) {
            IconWithContourShadow(
                imageVector = AppIcons.Tabs,
                description = tr("标签页"),
                tint = color,
                scale = scale,
                boxSize = 30.dp,
            )
            if (count > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .height(13.dp)
                        .widthIn(min = 13.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(MiuixTheme.colorScheme.primary)
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = count.toString(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PressIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    flip: Boolean = false,
    buttonSize: Dp = 44.dp,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    val color = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    }
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = {
                    if (enabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        IconWithContourShadow(
            imageVector = icon,
            description = description,
            tint = color,
            scale = scale,
            flip = flip,
        )
    }
}

/** 刷新图标显示条件：已打开网页（地址非空）、加载完毕、且不在输入状态。 */
internal fun shouldShowAddressRefresh(address: String, loading: Boolean, editing: Boolean): Boolean =
    address.isNotEmpty() && !loading && !editing

/** 地址栏内刷新图标占用的宽度（按钮 24dp + 左侧间距 2dp），用于底栏宽度计算。 */
internal val AddressRefreshWidth = 26.dp

/** 地址栏最左侧可能出现的状态图标 */
internal enum class AddressIcon { Download, Media, Translate, Reader, Scripts }

/**
 * 地址栏左侧图标的分配结果：[first] 是原来那个位置，[second] 是紧挨在它右侧的第二个位置（只在并列时有）。
 */
internal data class AddressIcons(val first: AddressIcon?, val second: AddressIcon? = null) {
    val count: Int get() = (if (first != null) 1 else 0) + (if (second != null) 1 else 0)
}

/**
 * 决定地址栏左侧显示哪些图标（输入网址时一律不显示，让位给输入框）：
 * - 本页嗅探到媒体 / 可阅读，同时又有下载任务：左右并列，媒体（都有时媒体优先，否则阅读）在左，下载在右；
 *   此时页面开启了翻译，右边的下载图标被翻译图标替换；
 * - 其余情况与原来一致：共用同一个位置，优先级 下载 > 媒体 > 翻译 > 阅读 > 脚本。
 */
internal fun resolveAddressIcons(
    downloadVisible: Boolean,
    mediaVisible: Boolean,
    translateVisible: Boolean,
    readerVisible: Boolean,
    scriptsRunning: Boolean,
    editing: Boolean,
): AddressIcons {
    if (editing) return AddressIcons(null)
    if (downloadVisible && (mediaVisible || readerVisible)) {
        return AddressIcons(
            first = if (mediaVisible) AddressIcon.Media else AddressIcon.Reader,
            second = if (translateVisible) AddressIcon.Translate else AddressIcon.Download,
        )
    }
    val first = when {
        downloadVisible -> AddressIcon.Download
        mediaVisible -> AddressIcon.Media
        translateVisible -> AddressIcon.Translate
        readerVisible -> AddressIcon.Reader
        scriptsRunning -> AddressIcon.Scripts
        else -> null
    }
    return AddressIcons(first)
}

/** 地址栏内刷新图标占用的宽度已在上面；这里是左侧图标占用的宽度：每个图标 24dp + 2dp，用于底栏宽度计算。 */
internal val AddressReaderWidth = 26.dp

/** 两个图标并列时的间距 */
internal val AddressIconPairGap = 2.dp

/** 左侧 [count] 个图标占用的总宽度（0 个时为 0） */
internal fun addressIconsWidth(count: Int): Dp =
    if (count <= 0) 0.dp else AddressReaderWidth * count + AddressIconPairGap * (count - 1)

/** 渲染地址栏左侧的某一个状态图标（各样式的地址栏共用） */
@Composable
internal fun AddressIconButton(
    icon: AddressIcon,
    download: AddressDownloadState?,
    onDownload: () -> Unit,
    mediaCount: Int,
    onMedia: () -> Unit,
    translateOriginal: Boolean,
    onTranslateToggle: () -> Unit,
    readerActive: Boolean,
    onReader: () -> Unit,
    onScripts: () -> Unit,
) {
    when (icon) {
        AddressIcon.Download -> if (download != null) AddressDownloadButton(state = download, onClick = onDownload)
        AddressIcon.Media -> AddressMediaButton(count = mediaCount, onClick = onMedia)
        AddressIcon.Translate -> AddressTranslateButton(original = translateOriginal, onClick = onTranslateToggle)
        AddressIcon.Reader -> AddressReaderButton(active = readerActive, onClick = onReader)
        AddressIcon.Scripts -> AddressScriptButton(onClick = onScripts)
    }
}

/**
 * 进程级单例：Activity 重建（旋转 / 切换主题）后界面拿到的仍是同一份状态，
 * 「已点击查看」和各任务的完成时刻都不会丢，已隐藏的小圆点不会重新冒出来。
 */
internal val SharedAddressDownloadState = AddressDownloadState()

/**
 * 地址栏下载图标的状态（只统计本次运行期间产生 / 变化的任务，冷启动时库里的旧记录不触发）：
 * - [running]：有任务正在下载 → 主题色进度环（总大小未知时为旋转的不定进度弧）
 * - [paused]：没有进行中的任务，但有暂停的任务 → 灰色进度环；暂停满 3 分钟仍未继续则自动隐藏
 * - [unseenFailed]：有任务失败 → 图标右上角红点；1 分钟内没点击则自动隐藏
 * - [unseenDone]：有任务下载完成 → 图标右上角绿点；1 分钟内没点击则自动隐藏；红点优先于绿点
 * 点击图标（打开下载页）后调用 [acknowledge]：已完成 / 失败的小圆点消失。
 */
@Stable
internal class AddressDownloadState {
    var running by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    /** 当前环显示的进度百分比 0..100；-1 = 总大小未知 */
    var progressPct by mutableIntStateOf(-1)
        private set
    var unseenDone by mutableStateOf(false)
        private set
    var unseenFailed by mutableStateOf(false)
        private set

    val visible: Boolean get() = running || paused || unseenDone || unseenFailed

    private var watched = emptySet<Long>()
    private var acked = emptySet<Long>()
    private val pausedSince = HashMap<Long, Long>()
    private val failedSince = HashMap<Long, Long>()
    private val doneSince = HashMap<Long, Long>()
    private var last: Snapshot? = null

    fun acknowledge() {
        val s = last
        acked = acked + watched + (s?.failedIds ?: emptySet()) + (s?.doneIds ?: emptySet())
        recompute(System.currentTimeMillis())
    }

    private class Snapshot(
        val runningIds: Set<Long>,
        val pausedIds: Set<Long>,
        val failedIds: Set<Long>,
        val doneIds: Set<Long>,
        val runPct: Int,
        val pausedPct: Int,
    )

    private fun pctOf(tasks: List<com.rosenii.mafari.download.DownloadTask>): Int {
        if (tasks.isEmpty() || !tasks.all { it.total > 0 }) return -1
        val total = tasks.sumOf { it.total }
        val bytes = tasks.sumOf { it.bytes }
        return ((bytes.toDouble() / total) * 100).toInt().coerceIn(0, 100)
    }

    // 只认本次进程里真正启动 / 继续过的任务；冷启动从数据库恢复的旧任务（已完成 / 失败 / 暂停）一律不算，
    // 避免每次打开应用都再次显示完成圆点。数据库加载是异步的，不能靠「第一次快照里有没有」来区分。
    private fun fresh(id: Long) = id in watched || id in Downloader.sessionIds

    private fun recompute(now: Long) {
        val s = last ?: return
        running = s.runningIds.isNotEmpty()
        paused = pausedSince.any { now - it.value < PAUSED_HIDE_MS }
        progressPct = if (running) s.runPct else s.pausedPct
        unseenFailed = failedSince.any { it.key !in acked && now - it.value < FAILED_HIDE_MS }
        unseenDone = doneSince.any { it.key !in acked && now - it.value < DONE_HIDE_MS }
    }

    /** 在 LaunchedEffect 里调用。进度按 1% 量化，避免每个数据块都触发重组。 */
    suspend fun track() = kotlinx.coroutines.coroutineScope {
        // 暂停 / 失败的自动隐藏靠定时重算
        launch {
            while (true) {
                kotlinx.coroutines.delay(1000)
                if (pausedSince.isNotEmpty() || failedSince.isNotEmpty() || doneSince.isNotEmpty()) recompute(System.currentTimeMillis())
            }
        }
        snapshotFlow {
            val tasks = Downloader.tasks.toList()
            val run = tasks.filter { it.state == DownloadState.RUNNING }
            val pau = tasks.filter { it.state == DownloadState.PAUSED }
            Snapshot(
                runningIds = run.map { it.id }.toSet(),
                pausedIds = pau.map { it.id }.toSet(),
                failedIds = tasks.filter { it.state == DownloadState.FAILED }.map { it.id }.toSet(),
                doneIds = tasks.filter { it.state == DownloadState.DONE }.map { it.id }.toSet(),
                runPct = pctOf(run),
                pausedPct = pctOf(pau),
            )
        }.collect { s ->
            val now = System.currentTimeMillis()
            watched = watched + s.runningIds
            // 重新开始下载的任务：之前的「已查看」作废，再失败 / 完成时重新提示
            acked = acked - s.runningIds
            pausedSince.keys.retainAll(s.pausedIds)
            s.pausedIds.forEach { id -> if (fresh(id) && id !in pausedSince) pausedSince[id] = now }
            failedSince.keys.retainAll(s.failedIds)
            s.failedIds.forEach { id -> if (fresh(id) && id !in failedSince) failedSince[id] = Downloader.finishedAt[id] ?: now }
            doneSince.keys.retainAll(s.doneIds)
            s.doneIds.forEach { id -> if (fresh(id) && id !in doneSince) doneSince[id] = Downloader.finishedAt[id] ?: now }
            last = s
            recompute(now)
        }
    }

    private companion object {
        const val PAUSED_HIDE_MS = 3 * 60 * 1000L
        const val FAILED_HIDE_MS = 60 * 1000L
        const val DONE_HIDE_MS = 60 * 1000L
    }
}

/**
 * 地址栏最左侧的下载按钮，位置和大小与阅读 / 脚本图标一致：
 * 下载中 = 主题色图标 + 进度环；暂停 = 灰色图标 + 灰色进度环；失败 = 右上角红点；完成 = 右上角绿点。
 * 任何时候点击都进入下载页。
 */
@Composable
internal fun AddressDownloadButton(state: AddressDownloadState, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val primary = MiuixTheme.colorScheme.primary
    val gray = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val ringStroke = with(LocalDensity.current) { 2.dp.toPx() }
    val dotRadius = with(LocalDensity.current) { 3.5.dp.toPx() }
    val dotBorder = with(LocalDensity.current) { 1.dp.toPx() }
    val surface = MiuixTheme.colorScheme.surface
    val running = state.running
    val showRing = running || state.paused
    val ringColor = if (running) primary else gray
    val pct = state.progressPct
    val determinate = pct >= 0
    val sweep by animateFloatAsState(
        targetValue = if (determinate) pct / 100f * 360f else 90f,
        animationSpec = tween(200),
        label = "dlSweep",
    )
    // 总大小未知：弧段匀速旋转（仅在下载中且不定进度时才创建动画）
    val spin = if (running && !determinate) {
        val t = rememberInfiniteTransition(label = "dlSpin")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1000, easing = androidx.compose.animation.core.LinearEasing)),
            label = "dlSpinAngle",
        ).value
    } else {
        0f
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            if (showRing) {
                val inset = ringStroke / 2f
                val arcSize = Size(size.width - ringStroke, size.height - ringStroke)
                val topLeft = Offset(inset, inset)
                // 底环：淡色轨道
                drawArc(
                    color = ringColor.copy(alpha = 0.22f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = ringStroke),
                )
                // 进度弧：从 12 点钟方向顺时针；暂停且总大小未知时只画轨道
                if (running || determinate) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f + spin,
                        sweepAngle = sweep.coerceAtLeast(4f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = ringStroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                }
            }
            // 右上角小圆点：失败（红）优先于完成（绿）
            if (state.unseenFailed || state.unseenDone) {
                val c = Offset(size.width - dotRadius, dotRadius)
                // 外圈用面板底色描边，把圆点和图标 / 进度环分开
                drawCircle(color = surface, radius = dotRadius + dotBorder, center = c)
                drawCircle(
                    color = if (state.unseenFailed) Color(0xFFFF3B30) else Color(0xFF34C759),
                    radius = dotRadius,
                    center = c,
                )
            }
        }
        val iconSize = with(LocalDensity.current) { 13.sp.toDp() }
        Icon(
            imageVector = MiuixIcons.Symbol.Download.toImageVector(),
            contentDescription = tr("下载"),
            // 只有暂停（没有进行中的任务）时图标变灰
            tint = if (!running && state.paused) gray else primary,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 地址栏最左侧的阅读模式按钮：未进入时是灰色线条，进入后图标点亮（主题色 + 淡色底）。 */
@Composable
internal fun AddressReaderButton(active: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val primary = MiuixTheme.colorScheme.primary
    val tint = if (active) primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (active) primary.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val iconSize = with(LocalDensity.current) { 15.sp.toDp() }
        Icon(
            imageVector = AppIcons.Reader,
            contentDescription = if (active) tr("退出阅读模式") else tr("阅读模式"),
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * 地址栏最左侧的媒体按钮：位置和大小与 [AddressReaderButton] 一致；本页嗅探到了媒体，图标用主题色 + 淡色底。
 * 点击弹出嗅探弹窗（列出本页的媒体，点一条用原生播放器打开 / 切换）。
 */
@Composable
internal fun AddressMediaButton(count: Int, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val primary = MiuixTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(primary.copy(alpha = 0.16f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val iconSize = with(LocalDensity.current) { 15.sp.toDp() }
        Icon(
            imageVector = AppIcons.Tv,
            contentDescription = tr("嗅探到的媒体") + " " + count,
            tint = primary,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 地址栏最左侧的脚本按钮：位置和大小与 [AddressReaderButton] 一致；有脚本在运行，所以图标用主题色。点击打开脚本菜单。 */
@Composable
internal fun AddressScriptButton(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val iconSize = with(LocalDensity.current) { 15.sp.toDp() }
        Icon(
            imageVector = AppIcons.Script,
            contentDescription = tr("正在运行的脚本"),
            tint = MiuixTheme.colorScheme.primary,
            // 视觉上略微下移（只移图标，点击区域不变）
            modifier = Modifier.offset(y = 1.dp).size(iconSize),
        )
    }
}

/**
 * 地址栏最左侧的翻译按钮：位置和大小与 [AddressReaderButton] / [AddressScriptButton] 一致。
 * 译文显示中是主题色，切到原文时变灰色；点击在原文与译文之间切换。
 */
@Composable
internal fun AddressTranslateButton(original: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val tint = if (original) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val iconSize = with(LocalDensity.current) { 15.sp.toDp() }
        Icon(
            imageVector = MiuixIcons.Symbol.Translate.toImageVector(),
            contentDescription = if (original) tr("显示译文") else tr("显示原文"),
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 地址栏最右端的刷新按钮 */
@Composable
internal fun AddressRefreshButton(onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 图标尺寸与地址栏文字（15.sp）一致
        val iconSize = with(LocalDensity.current) { 15.sp.toDp() }
        Icon(
            imageVector = AppIcons.Refresh,
            contentDescription = tr("刷新"),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            // 视觉上略微下移（只移图标，点击区域不变）
            modifier = Modifier.offset(y = 1.dp).size(iconSize),
        )
    }
}

/** 加载时地址栏里的小转点 */
@Composable
internal fun LoadingDot() {
    val transition = rememberInfiniteTransition(label = "load")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dot",
    )
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.primary.copy(alpha = alpha)),
    )
}

/* ------------------------------ 小部件 ------------------------------ */

@Composable
internal fun AddressField(
    value: String,
    onChange: (String) -> Unit,
    onGo: () -> Unit,
    editing: Boolean = true,
    onStartEdit: () -> Unit = {},
    onFocusLost: () -> Unit = {},
    onLongPress: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val color = MiuixTheme.colorScheme.onSurface
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    // 用 TextFieldState：它自带「拖动光标手柄到输入框边缘时文字跟着滚动」，旧的 TextFieldValue 版 BasicTextField 在这里
    // 光标到了可见区边缘就不再往外走，前面 / 后面还有内容也到不了。外部（String）仍是文字的唯一来源，这里额外管光标 / 选区。
    // 未编辑时光标放在开头：输入框会把光标滚进可视区，光标在末尾的话，底栏收起时（地址栏很窄）文字被滚到末尾，
    // 之后滑出变宽，滚动位置不会回到开头，网址头部就被遮住一截
    val idleCursor = if (editing) value.length else 0
    val fieldState = remember { TextFieldState(value, TextRange(value.length)) }
    val scroll = rememberScrollState()
    val latestValue by rememberUpdatedState(value)
    val fieldContext = LocalContext.current
    val editingNow by rememberUpdatedState(editing)
    // 搜索建议的补全部分（只画在文字后面、不写进输入框的文字）：之前把补全直接 replace 进 TextFieldState，
    // 输入法（Gboard 等）还在拼写「a」这个组合串，文字被应用整段改写后它会把 a 再提交一次 → 打 a 变成 aa。
    // 现在文字 / 光标 / 组合串全由输入法独占，补全只是 OutputTransformation 的视觉后缀，回车时才真正并入
    var suggestion by remember { mutableStateOf("") }
    val ghostColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val ghostBg = MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
    LaunchedEffect(Unit) { AddressSuggest.load(fieldContext) }
    fun TextFieldState.setTo(text: String, selection: TextRange) {
        edit {
            if (this.toString() != text) replace(0, length, text)
            this.selection = selection
        }
    }
    // 外部文字变了（切换显示标题 / 网址、页面跳转）：同步进输入框，光标放到末尾（未编辑时放开头）
    LaunchedEffect(value) {
        if (fieldState.text.toString() != value) fieldState.setTo(value, TextRange(idleCursor))
    }
    // 用户输入：只有文字真的变了才通知外部（光标 / 选区移动不算输入，外部据此判断「用户是否改过地址」）
    // 搜索建议：用户新打字（文字变长、光标在末尾）时，若匹配到书签 / 历史的网址，把剩余部分补在后面并选中；
    // 回车使用补全后的地址，继续打字覆盖补全，退格删掉补全（变短时不再补）
    LaunchedEffect(fieldState) {
        var prevLen = fieldState.text.length
        snapshotFlow { fieldState.text.toString() }.collect { t ->
            suggestion = "" // 文字一变，旧的补全立刻作废（继续打字 = 覆盖补全，退格 = 删掉补全）
            if (t != latestValue) {
                onChange(t)
                // 预连接：用户在打字，停顿后若已是完整网址就提前建连（纯搜索词不处理）
                com.rosenii.mafari.engine.webview.WebViewSpeculative.onAddressInput(t)
            }
            val sel = fieldState.selection
            val typedAtEnd = sel.collapsed && sel.end == t.length
            val grew = t.length > prevLen
            prevLen = t.length
            if (grew && typedAtEnd && editingNow && AddressSuggest.enabled) {
                val c = fieldContext.appContainer
                val full = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val urls = ArrayList<String>()
                    c.favorites.items.forEach { urls.add(it.url) }
                    runCatching { c.history.query(t, 40) }.getOrDefault(emptyList()).forEach { urls.add(it.url) }
                    AddressSuggest.complete(t, urls)
                }
                // 查询期间用户又改了文字 / 移了光标 / 关了开关 / 退出输入：丢弃结果
                val nowSel = fieldState.selection
                if (full != null && full.length > t.length && fieldState.text.toString() == t &&
                    nowSel.collapsed && nowSel.end == t.length && AddressSuggest.enabled && editingNow
                ) {
                    suggestion = full.substring(t.length)
                }
            }
        }
    }
    // 光标挪走 / 选中了文字：补全不再成立
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.selection }.collect { sel ->
            if (suggestion.isNotEmpty() && !(sel.collapsed && sel.end == fieldState.text.length)) suggestion = ""
        }
    }
    // 回车：把补全并入文字再提交（只在末尾追加，不改动已输入的部分）
    fun commitSuggestion() {
        val sfx = suggestion
        if (sfx.isEmpty()) return
        suggestion = ""
        fieldState.edit {
            append(sfx)
            selection = TextRange(length)
        }
        onChange(fieldState.text.toString())
    }
    // 进入编辑态（点击地址栏 / 圆形搜索钮）：先全选当前网址，再拿焦点，用户可以直接输入替换或粘贴；
    // 退出编辑态时选区收起并滚回开头。失焦时通知外部退出编辑态。
    LaunchedEffect(editing) {
        suggestion = ""
        if (editing) {
            fieldState.setTo(value, TextRange(0, value.length))
            runCatching { focusRequester.requestFocus() }
            com.rosenii.mafari.engine.webview.WebViewSpeculative.onAddressFocus()
        } else {
            fieldState.setTo(value, TextRange(0))
            runCatching { scroll.scrollTo(0) }
        }
    }
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) {
            Text(
                text = tr("搜索或输入网址"),
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                // 回主页时地址栏宽度还在弹簧动画里：占位文字必须单行不换行，否则会先折成多行再展开
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
        BasicTextField(
            state = fieldState,
            lineLimits = TextFieldLineLimits.SingleLine,
            scrollState = scroll,
            textStyle = TextStyle(fontSize = 15.sp, color = color),
            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            onKeyboardAction = { commitSuggestion(); onGo() },
            outputTransformation = OutputTransformation {
                val sfx = suggestion
                if (sfx.isNotEmpty()) {
                    val from = length
                    append(sfx)
                    addStyle(SpanStyle(color = ghostColor, background = ghostBg), from, length)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { st ->
                    if (st.isFocused) {
                        hadFocus = true
                    } else if (hadFocus) {
                        hadFocus = false
                        onFocusLost()
                    }
                },
        )
        if (editing) AddressSelectionMenu(fieldState, Modifier.matchParentSize())
        if (!editing) {
            // 未编辑时盖一层透明点击区，点一下立刻切到完整网址；长按复制网址。
            // 这一层会吞掉触摸，所以长按必须在这里处理，外层 Row 的 onLongClick 收不到事件。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onStartEdit,
                        onLongClick = onLongPress,
                    ),
            )
        }
    }
}

@Composable
internal fun BarButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    flip: Boolean = false,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val color = if (enabled) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                onClick = {
                    if (enabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = color,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { if (flip) rotationZ = 180f },
        )
    }
}


/**
 * 页面加载进度条。[progress] 是 lambda：进度每变一次（一次加载最多上百次）只在绘制阶段读取，
 * 不会让调用它的整个界面重组，也不会触发重新测量。
 */
@Composable
internal fun ProgressLine(progress: () -> Float, modifier: Modifier = Modifier) {
    val primary = MiuixTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(primary.copy(alpha = 0.15f))
            .drawBehind {
                drawRect(primary, size = Size(size.width * progress().coerceIn(0.02f, 1f), size.height))
            },
    )
}

/**
 * 把加载进度条画在导航栏某块底板的上 / 下边缘（盖在内容之上，跟着栏一起移动 / 变形）。
 * [inset] 是两端让出的像素；[capsuleContour] 为 true 时沿胶囊上半 / 下半轮廓绘制，
 * 从左侧圆角边缘中点开始、到右侧圆角边缘中点结束；[progress] 为 null 时不画。
 */
@Composable
internal fun Modifier.barProgress(
    progress: (() -> Float)?,
    atTop: Boolean,
    inset: Density.() -> Float = { 0f },
    capsuleContour: Boolean = false,
): Modifier {
    if (progress == null) return this
    val primary = MiuixTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val p = progress().coerceIn(0.02f, 1f)
        val strokeWidth = 2.5.dp.toPx()
        val radius = inset().coerceIn(0f, size.height / 2f)
        if (capsuleContour && radius > 0f) {
            val cy = size.height / 2f
            val path = Path()
            if (atTop) {
                // 上半轮廓：左端中点 → 左上圆角 → 顶边 → 右上圆角 → 右端中点
                path.moveTo(0f, cy)
                path.arcTo(Rect(0f, 0f, radius * 2f, radius * 2f), 180f, 90f, false)
                path.lineTo(size.width - radius, 0f)
                path.arcTo(Rect(size.width - radius * 2f, 0f, size.width, radius * 2f), 270f, 90f, false)
            } else {
                // 下半轮廓：左端中点 → 左下圆角 → 底边 → 右下圆角 → 右端中点
                path.moveTo(0f, cy)
                path.arcTo(Rect(0f, size.height - radius * 2f, radius * 2f, size.height), 180f, -90f, false)
                path.lineTo(size.width - radius, size.height)
                path.arcTo(Rect(size.width - radius * 2f, size.height - radius * 2f, size.width, size.height), 90f, -90f, false)
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val length = measure.length
            if (length > 0f) {
                val track = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                drawPath(path, primary.copy(alpha = 0.15f), style = track)
                val active = Path()
                if (p >= 0.999f) {
                    active.addPath(path)
                } else {
                    measure.getSegment(0f, length * p, active, true)
                }
                drawPath(active, primary, style = track)
                return@drawWithContent
            }
        }
        val width = (size.width - radius * 2).coerceAtLeast(0f)
        val top = Offset(radius, if (atTop) 0f else size.height - strokeWidth)
        drawRect(primary.copy(alpha = 0.15f), topLeft = top, size = Size(width, strokeWidth))
        drawRect(primary, topLeft = top, size = Size(width * p, strokeWidth))
    }
}

/* ------------------------------ 弹层行 ------------------------------ */

@Composable
internal fun SheetRow(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    highlight: Boolean = false,
    /** 标题左侧的小图标（标签列表的网站图标） */
    titleLeading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(16.dp)
            .then(
                if (highlight) {
                    Modifier.squircleBorder(2.dp, MiuixTheme.colorScheme.primary, 16.dp)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (titleLeading != null) {
                    titleLeading()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    fontSize = 16.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 按选择器移除页面元素（长按菜单用） */
internal fun removeElementJs(selector: String): String =
    "(function(){try{var el=document.querySelector(" + org.json.JSONObject.quote(selector) +
        ");if(el){el.style.setProperty('display','none','important');el.remove();}}catch(e){}})();"
