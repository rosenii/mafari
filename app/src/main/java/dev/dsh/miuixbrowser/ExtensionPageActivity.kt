/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package dev.dsh.miuixbrowser

import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dev.dsh.miuixbrowser.ext.ExtensionPageHost

/**
 * 全屏打开拓展自己的页面（dashboard / options 等）。
 *
 * 与 Sheet 里的实现使用同一个 [ExtensionPageHost]：同一个虚拟 origin、asset loader、shim 与消息桥，
 * 只是把 WebView 放进一个真正的全屏窗口，避免 sheet 的内容高度测量 / 视口尺寸影响管理页布局。
 */
class ExtensionPageActivity : ComponentActivity() {
    private var page: ExtensionPageHost.ExtensionPage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val extId = intent.getStringExtra(EXTRA_EXT_ID)
        val path = intent.getStringExtra(EXTRA_PATH)
        val system = applicationContext.appContainer.webExtensionsOrNull
        val ext = extId?.let { system?.repo?.get(it) }?.takeIf { it.enabled }
        if (system == null || ext == null || path.isNullOrBlank()) {
            finish()
            return
        }
        val created = system.pages.createPage(ext, ExtensionPageHost.PageKind.OPTIONS, path)
        if (created == null) {
            finish()
            return
        }
        page = created
        created.onCloseRequested = { finish() }

        // 状态栏不沉浸：内容避开状态栏；底部手势小白条保持沉浸：内容延伸到导航栏后面
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val root = FrameLayout(this)
        val tv = android.util.TypedValue()
        if (theme.resolveAttribute(android.R.attr.colorBackground, tv, true)) root.setBackgroundColor(tv.data)
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // 只给顶部 / 左右留出状态栏空间，底部留给手势条沉浸
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            insets
        }
        root.addView(
            created.webView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
    }

    override fun onDestroy() {
        page?.destroy()
        page = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_EXT_ID = "ext_id"
        const val EXTRA_PATH = "ext_path"
    }
}
