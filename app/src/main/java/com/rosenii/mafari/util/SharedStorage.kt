/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * 写下载 / 图片 / 视频文件的统一入口。
 * Android 10+：原样走 MediaStore 公共目录。
 * Android 8~9：写到应用专属外部目录（免存储权限），经 FileProvider 给出 content:// Uri；卸载应用时一并删除。
 */
object SharedStorage {
    val usesMediaStore: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** [directory] 如 "Download/mafari"、"Pictures/Mafari"。 */
    fun create(context: Context, directory: String, name: String, mime: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (directory.substringBefore('/')) {
                Environment.DIRECTORY_PICTURES -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                Environment.DIRECTORY_MOVIES -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, directory)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            return context.contentResolver.insert(collection, values)
        }
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, directory).apply { mkdirs() }
        val safe = name.replace('/', '_').replace('\\', '_')
        val base = safe.substringBeforeLast('.')
        val ext = if ('.' in safe) "." + safe.substringAfterLast('.') else ""
        var file = File(dir, safe)
        var i = 1
        while (!file.createNewFile()) file = File(dir, "$base (${i++})$ext")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    /** 写完后解除 pending；Android 10 以下没有这一步（FileProvider 也不支持 update）。 */
    fun publish(resolver: ContentResolver, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
    }
}
