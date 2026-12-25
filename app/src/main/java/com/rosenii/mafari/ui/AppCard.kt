/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.LocalIndication

/**
 * 卡片玻璃的采样源：只录制页面背景（壁纸 / 主题色），不含任何卡片，所以卡片采样它不会递归。
 * null（关闭模糊 / 不支持 / sheet 与弹窗内）时卡片退回 miuix 原生 Card。
 */
val LocalCardBackdrop = compositionLocalOf<Backdrop?> { null }

/** 二级页面的圆角卡片：参数对齐 miuix Card，有采样源时换成与使用指南卡片同一套 miuix 玻璃材质。 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    showIndication: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val backdrop = LocalCardBackdrop.current
    if (backdrop == null) {
        if (onClick == null) {
            Card(modifier = modifier, insideMargin = insideMargin, content = content)
        } else {
            Card(
                modifier = modifier,
                insideMargin = insideMargin,
                showIndication = showIndication,
                onClick = onClick,
                content = content,
            )
        }
        return
    }
    val dark = isAppDarkTheme()
    val radius = CardDefaults.CornerRadius
    val interaction = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    Column(
        modifier = modifier
            .glassPanel(
                backdrop = backdrop,
                shape = GlassShape(radius),
                style = GlassLook.style(dark),
                material = GlassLook.material(dark),
                stroke = GlassEdgeStrokes.forTheme(dark),
                // 长列表里卡片紧挨滚动容器边缘，不画投影，避免圆角处被裁出灰角
                shadow = null,
                shading = GlassLook.shading(),
            )
            .squircleClip(radius)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = if (showIndication) indication else null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(insideMargin),
        content = content,
    )
}
