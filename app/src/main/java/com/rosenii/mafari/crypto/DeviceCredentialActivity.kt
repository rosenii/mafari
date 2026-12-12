/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.crypto

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.rosenii.mafari.i18n.tr

/** Android 8~10 的身份验证：透明页拉起系统锁屏凭据确认，把结果交回 [BiometricGate] 的调用方。 */
class DeviceCredentialActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 进程被回收后重建时回调已丢失；重建（旋转等）时确认页已经在上面，不重复拉起
        if (pending == null) {
            finish()
            return
        }
        if (savedInstanceState != null) return
        @Suppress("DEPRECATION")
        val confirm = getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(
            intent.getStringExtra(EXTRA_TITLE), intent.getStringExtra(EXTRA_SUBTITLE),
        )
        if (confirm == null) {
            deliver(false)
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(confirm, REQUEST)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST) deliver(resultCode == RESULT_OK)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) deliver(false) // 没拿到结果就被关掉按失败处理；已交付时 pending 为空
    }

    private fun deliver(ok: Boolean) {
        val callback = pending
        pending = null
        finish()
        callback?.invoke(ok)
    }

    companion object {
        private const val REQUEST = 1
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private var pending: ((Boolean) -> Unit)? = null

        fun start(context: Context, title: String, subtitle: String, onResult: (Boolean) -> Unit) {
            // 没有设置锁屏：无从验证，与高版本一致放行并提示
            if (context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) {
                Toast.makeText(context, tr("未设置锁屏，已跳过验证"), Toast.LENGTH_SHORT).show()
                onResult(true)
                return
            }
            if (pending != null) {
                onResult(false)
                return
            }
            pending = onResult
            val intent = Intent(context, DeviceCredentialActivity::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_SUBTITLE, subtitle)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }.onFailure {
                pending = null
                onResult(false)
            }
        }
    }
}
