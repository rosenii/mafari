/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.ui

import com.rosenii.mafari.i18n.tr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange

private const val ITEM_CUT = 1
private const val ITEM_COPY = 2
private const val ITEM_PASTE = 3
private const val ITEM_SHARE = 4

/**
 * 地址栏全选状态下再点一下：弹出系统的浮动文字菜单（输入框自带的行为是直接取消全选）。
 * 菜单弹出后透明点击层撤掉，再点一下就交还给输入框定位光标。
 */
@Composable
internal fun AddressSelectionMenu(state: TextFieldState, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val holder = remember { AddressMenuHolder() }
    val selection = state.selection
    val allSelected = state.text.isNotEmpty() && selection.min == 0 && selection.max == state.text.length

    // 选区变了（打字、点击定位光标、拖动手柄）或离开编辑态：收起菜单
    DisposableEffect(selection) {
        onDispose { holder.finish() }
    }

    if (allSelected && holder.mode == null) {
        Box(
            modifier = modifier
                .onGloballyPositioned { holder.bounds = it.boundsInRoot() }
                .pointerInput(state) {
                    val show = {
                        keyboard?.show()
                        holder.show(view, state)
                    }
                    detectTapGestures(onTap = { show() }, onLongPress = { show() })
                },
        )
    }
}

private class AddressMenuHolder {
    var mode by mutableStateOf<ActionMode?>(null)
    var bounds = Rect.Zero

    fun finish() {
        mode?.finish()
        mode = null
    }

    fun show(view: View, state: TextFieldState) {
        val context = view.context
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val callback = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.add(0, ITEM_CUT, 0, android.R.string.cut)
                menu.add(0, ITEM_COPY, 1, android.R.string.copy)
                if (clipboard.hasPrimaryClip()) menu.add(0, ITEM_PASTE, 2, android.R.string.paste)
                menu.add(0, ITEM_SHARE, 3, tr("分享"))
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val sel = state.selection
                val selected = state.text.substring(sel.min, sel.max)
                fun replaceSelection(text: String) = state.edit {
                    replace(sel.min, sel.max, text)
                    this.selection = TextRange(sel.min + text.length)
                }
                // 先收起菜单：下面改文字会触发重组
                mode.finish()
                when (item.itemId) {
                    ITEM_CUT -> {
                        clipboard.setPrimaryClip(ClipData.newPlainText(null, selected))
                        replaceSelection("")
                    }
                    ITEM_COPY -> clipboard.setPrimaryClip(ClipData.newPlainText(null, selected))
                    ITEM_PASTE -> clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(context)?.toString()
                        ?.replace('\n', ' ')
                        ?.let { replaceSelection(it) }
                    ITEM_SHARE -> runCatching {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, selected)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                }
                return true
            }

            override fun onDestroyActionMode(destroyed: ActionMode) {
                if (mode === destroyed) mode = null
            }

            override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
                outRect.set(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
            }
        }
        mode = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
    }
}
