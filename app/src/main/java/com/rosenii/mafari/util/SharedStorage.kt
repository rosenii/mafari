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
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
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

    // ---------------------------------------------------------------- 自定义下载文件夹（SAF）

    /**
     * 用户在「下载页 → 文件下载位置」选的文件夹（OPEN_DOCUMENT_TREE 的 tree Uri，已持久授权）。
     * 只用 Storage Access Framework，不申请「所有文件访问」；null = 默认位置。所有 Android 版本通用（minSdk 26）。
     */
    @Volatile var customTree: Uri? = null
        private set

    /** 给用户看的当前保存位置（提示 / 设置行摘要），由 [configureDownloadDir] 维护 */
    @Volatile var downloadLocation: String = "/sdcard/Download/mafari"
        private set

    /**
     * 应用 / 清除自定义下载文件夹。授权已丢失（用户在系统里撤销、文件夹被删）时自动回退默认位置。
     * @return 实际生效的 tree（null = 默认）
     */
    fun configureDownloadDir(context: Context, treeUri: String?): Uri? {
        val tree = treeUri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?.takeIf { hasWriteGrant(context, it) }
        customTree = tree
        downloadLocation = if (tree != null) treePath(tree) else defaultLocation(context)
        return tree
    }

    private fun defaultLocation(context: Context): String =
        if (usesMediaStore) "/sdcard/Download/mafari" else "Android/data/${context.packageName}/files/Download/mafari"

    private fun hasWriteGrant(context: Context, tree: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }

    /** tree Uri 的可读路径：主存储 → /sdcard/xxx；其他存储卷 → 卷名/xxx */
    fun treePath(tree: Uri): String = runCatching {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        if (volume.equals("primary", ignoreCase = true)) "/sdcard" + if (path.isEmpty()) "" else "/$path"
        else volume + if (path.isEmpty()) "" else "/$path"
    }.getOrDefault(tree.toString())

    /**
     * 下载文件的统一创建入口：优先写自定义文件夹，失败（授权失效 / 文件夹没了 / 存储卷拔出）自动降级到默认位置
     * （Android 10+ 为 Download/mafari，低版本为应用专属目录）。
     */
    fun createDownload(context: Context, name: String, mime: String): Uri? {
        customTree?.let { tree ->
            val uri = runCatching {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                // 用扩展名推断的类型建文件：provider 按 mime 补扩展名，二者不一致会变成 a.mkv.mp4
                val ext = name.substringAfterLast('.', "").lowercase()
                val guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                DocumentsContract.createDocument(context.contentResolver, parent, guessed, name)
            }.getOrNull()
            if (uri != null) return uri
            Diag.log("download dir unavailable, fall back to default: $tree")
        }
        return create(context, "Download/mafari", name, mime)
    }

    private fun isMediaStoreUri(uri: Uri) = uri.authority == MediaStore.AUTHORITY

    /** 删除下载下来的文件：SAF 文档用 DocumentsContract，MediaStore / FileProvider 用 ContentResolver */
    fun deleteFile(context: Context, uri: Uri) {
        if (!isMediaStoreUri(uri) && DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } else {
            context.contentResolver.delete(uri, null, null)
        }
    }

    /** 文件是否还在：授权失效 / 查询异常时按「在」处理，不误删记录 */
    fun exists(context: Context, uri: Uri): Boolean {
        val column = if (isMediaStoreUri(uri)) MediaStore.MediaColumns._ID else DocumentsContract.Document.COLUMN_DOCUMENT_ID
        return runCatching {
            context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { it.moveToFirst() } == true
        }.getOrElse { it !is java.io.FileNotFoundException && it !is IllegalArgumentException }
    }

    /** 写完后解除 pending；Android 10 以下没有这一步（FileProvider 也不支持 update）；SAF 文档不需要。 */
    fun publish(resolver: ContentResolver, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isMediaStoreUri(uri)) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }
    }
}
