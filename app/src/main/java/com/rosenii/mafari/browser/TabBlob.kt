/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.browser

import android.content.Context
import com.rosenii.mafari.download.Downloader
import com.rosenii.mafari.i18n.tr
import com.rosenii.mafari.util.Diag

/**
 * 标签页的 blob / data URL 抽取（从 BrowserTab 拆出）：持有分片会话和 JS 桥，
 * 结果仍通过 [BrowserTab] 上的 onBlobReady / onBlobStart / onBlobError 回调交给界面。
 */
internal class TabBlob(private val tab: BrowserTab) {

    /**
     * blob 分片接收：evaluateJavascript 返回值有大小上限，大文件必须走 JS→桥接分片。
     *
     * 每次 [extractBlob] 在原生侧创建一个独立会话（一次性 token + 独立缓存文件）：
     * - 桥接方法全部要求 token，网页自己调用 MafariBlob 拿不到 token，无法伪造下载或写缓存文件；
     * - 多个 blob 并发抽取互不干扰；
     * - 写入出错会记入会话，end 时校验总字节数，残缺文件不会被当成成功。
     */
    private class BlobSession(
        val file: java.io.File,
        val stream: java.io.FileOutputStream,
        var name: String,
        var mime: String?,
    ) {
        /** 文件名来自页面（download 属性 / File.name）：保存时不得再改名 */
        var keepName = false
        /** 先确认再读取：读完直接保存到 Download/mafari，不再回调界面二次确认 */
        var autoSave = false
        /** 用户在确认弹窗里改的文件名，优先于页面原名 */
        var rename: String? = null
        var written = 0L
        var failed = false
        var finished = false
    }

    private val sessions = java.util.concurrent.ConcurrentHashMap<String, BlobSession>()

    fun discard(token: String) {
        val session = sessions.remove(token) ?: return
        synchronized(session) {
            runCatching { session.stream.close() }
            runCatching { session.file.delete() }
        }
    }

    fun discardAll() {
        sessions.keys.toList().forEach { discard(it) }
    }

    private fun toast(message: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(tab.appContext, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun reportError(message: String) {
        // 界面回调在切走标签时会被摘掉：这时也要让用户知道失败了
        tab.webView.post { tab.onBlobError?.invoke(message) ?: toast(message) }
    }

    /** 先确认再读取的 blob 读完了：不经界面，后台直接保存（切到别的标签也能完成） */
    private fun autoSaveFile(file: java.io.File, name: String, mime: String?) {
        Thread({
            val ctx = tab.appContext
            val handed = com.rosenii.mafari.download.ExternalDownloader.active(ctx) &&
                com.rosenii.mafari.download.ExternalDownloader.handLocal(ctx, file, name, mime)
            if (handed) {
                toast(tr("已交给 {0} 下载", com.rosenii.mafari.download.ExternalDownloader.labelOf(com.rosenii.mafari.download.ExternalDownloader.target)))
            } else {
                val ok = runCatching { Downloader.saveFile(ctx, file, name, mime) }.getOrDefault(false)
                runCatching { file.delete() }
                toast(if (ok) tr("已保存到 Download/mafari") else tr("保存失败"))
            }
        }, "mafari-blob-save").start()
    }

    /** 以 "MafariBlob" 名挂到 WebView 的 JS 桥 */
    val bridge = object {
        /** 返回 false 表示原生侧已拒绝（token 无效 / 空间不足），JS 端应直接停止。 */
        @android.webkit.JavascriptInterface
        fun begin(token: String, mime: String, size: Double, pageName: String): Boolean {
            val session = sessions[token] ?: return false
            if (size > 0 && size > tab.appContext.cacheDir.usableSpace - MIN_FREE_BYTES) {
                discard(token)
                reportError(tr("存储空间不足，无法读取该文件"))
                return false
            }
            if (mime.isNotBlank()) session.mime = mime
            if (pageName.isNotBlank()) {
                session.name = Downloader.originalName(pageName)
                session.keepName = true
            }
            if (size >= LARGE_BLOB_NOTICE_BYTES) {
                val label = session.rename ?: session.name
                tab.webView.post { tab.onBlobStart?.invoke(label) }
            }
            return true
        }

        @android.webkit.JavascriptInterface
        fun appendChunk(token: String, b64: String) {
            val session = sessions[token] ?: return
            try {
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                synchronized(session) {
                    if (session.finished || session.failed) return
                    session.stream.write(bytes)
                    session.written += bytes.size
                }
            } catch (e: Exception) {
                session.failed = true
                Diag.log("blob append failed: ${e.message}")
            }
        }

        @android.webkit.JavascriptInterface
        fun end(token: String, total: Double) {
            val session = sessions.remove(token) ?: return
            val ok: Boolean
            synchronized(session) {
                session.finished = true
                runCatching { session.stream.flush(); session.stream.close() }
                ok = !session.failed && session.written > 0L &&
                    (total < 0 || session.written == total.toLong()) &&
                    session.file.exists() && session.file.length() == session.written
            }
            if (!ok) {
                runCatching { session.file.delete() }
                reportError(tr("文件读取不完整或写入失败"))
                return
            }
            val name = session.rename?.let { Downloader.withExtension(it, session.mime) }
                ?: if (session.keepName) session.name else Downloader.withExtension(session.name, session.mime)
            val mime = session.mime
            val path = session.file.absolutePath
            if (session.autoSave) {
                autoSaveFile(session.file, name, mime)
                return
            }
            tab.webView.post { tab.onBlobReady?.invoke(null, name, mime, path) }
        }

        @android.webkit.JavascriptInterface
        fun fail(token: String, msg: String) {
            if (!sessions.containsKey(token)) return
            discard(token)
            reportError(tr("无法读取 blob：{0}", msg))
        }
    }

    /**
     * 把 blob 分片写入缓存文件（不经 evaluateJavascript 返回大字符串）。
     * 取 Blob 顺序：createObjectURL 缓存（含同源 iframe）→ XHR → fetch。
     * 完成后回调 onBlobReady(tempPath=...)。
     */
    fun extract(
        url: String,
        userAgent: String? = null,
        disposition: String? = null,
        mime: String? = null,
        autoSave: Boolean = false,
        rename: String? = null,
    ) {
        val fileName = Downloader.fileNameFrom(url, disposition)
        val preferredMime = mime ?: "application/octet-stream"
        val token = java.util.UUID.randomUUID().toString()
        val file = java.io.File(tab.appContext.cacheDir, "mafari_blob_${token}.part")
        val stream = runCatching { java.io.FileOutputStream(file) }.getOrElse {
            reportError(tr("无法创建缓存文件"))
            return
        }
        sessions[token] = BlobSession(file, stream, fileName, mime?.takeIf { it.isNotBlank() && it != "application/octet-stream" })
            .also {
                it.autoSave = autoSave
                it.rename = rename
            }
        // 分片 256KB 二进制 → base64 约 350KB，避开 JS 桥接/字符串上限
        val js = """
            (function(){
              var token = ${org.json.JSONObject.quote(token)};
              var url = ${org.json.JSONObject.quote(url)};
              var preferredMime = ${org.json.JSONObject.quote(preferredMime)};
              var EVT = ${org.json.JSONObject.quote(com.rosenii.mafari.engine.webview.PageSecrets.blobEvent)};
              var CHUNK = 256 * 1024;

              // 缓存 / 桥都只能经口令事件取（页面世界里没有 window.__mafariBlobCache / MafariBlob）；
              // 旧 WebView 没装 document-start 脚本时，桥仍是 window.MafariBlob，缓存为空，走下面的 XHR / fetch。
              function ask(w, u) {
                var o = {};
                try { w.dispatchEvent(new w.CustomEvent(EVT, { detail: { u: u, out: o } })); } catch (e) {}
                return o;
              }
              var mine = ask(window, url);
              var B = mine.bridge || window.MafariBlob;
              if (!B) return;

              function findCached(u) {
                if (mine.blob) return mine.blob;
                try {
                  var list = document.querySelectorAll('iframe');
                  for (var i = 0; i < list.length; i++) {
                    try {
                      var w = list[i].contentWindow;
                      var o = w && ask(w, u);
                      if (o && o.blob) return o.blob;
                    } catch (e) {}
                  }
                } catch (e) {}
                return null;
              }

              function viaXhr(u) {
                return new Promise(function(resolve, reject) {
                  try {
                    var x = new XMLHttpRequest();
                    x.open('GET', u, true);
                    x.responseType = 'blob';
                    x.onload = function() {
                      if (x.response && x.response.size >= 0) resolve(x.response);
                      else reject(new Error('xhr empty'));
                    };
                    x.onerror = function() { reject(new Error('xhr error')); };
                    x.send();
                  } catch (e) { reject(e); }
                });
              }

              function viaFetch(u) {
                return fetch(u).then(function(r){ return r.blob(); });
              }

              function getBlob(u) {
                var c = findCached(u);
                if (c) return Promise.resolve(c);
                return viaXhr(u).catch(function(){ return viaFetch(u); });
              }

              function findName(u, b) {
                if (mine.name) return mine.name;
                try {
                  var list = document.querySelectorAll('iframe');
                  for (var i = 0; i < list.length; i++) {
                    try {
                      var w = list[i].contentWindow;
                      var o = w && ask(w, u);
                      if (o && o.name) return o.name;
                    } catch (e) {}
                  }
                } catch (e) {}
                try { if (b && b.name) return String(b.name); } catch (e) {}
                return '';
              }

              getBlob(url).then(function(b){
                if (!b || !b.size) throw new Error('empty blob');
                if (!B.begin(token, b.type || preferredMime, b.size, findName(url, b))) return;
                var i = 0;
                function next(){
                  if (i >= b.size) { B.end(token, b.size); return; }
                  var end = Math.min(i + CHUNK, b.size);
                  var slice = b.slice(i, end);
                  i = end;
                  return slice.arrayBuffer().then(function(buf){
                    var bytes = new Uint8Array(buf);
                    var bin = '';
                    var BL = 0x8000;
                    for (var j = 0; j < bytes.length; j += BL) {
                      bin += String.fromCharCode.apply(null, bytes.subarray(j, j + BL));
                    }
                    B.appendChunk(token, btoa(bin));
                    return next();
                  });
                }
                return next();
              }).catch(function(e){ B.fail(token, String(e && e.message || e)); });
            })()
        """.trimIndent()
        // 结果由 [bridge] 回调，这里不解析返回值
        tab.evaluateJs(js, null)
    }

    companion object {
        private const val MIN_FREE_BYTES = 64L * 1024 * 1024
        private const val LARGE_BLOB_NOTICE_BYTES = 8L * 1024 * 1024

        @Volatile
        private var staleFilesCleaned = false

        /** 进程内第一次创建标签页时，清掉上次进程被杀 / 页面中途跳转遗留的 blob 缓存文件 */
        fun cleanStaleFiles(context: Context) {
            if (staleFilesCleaned) return
            staleFilesCleaned = true
            // 扫缓存目录是磁盘 IO：放后台线程，别压在首个标签创建的主线程上
            val dir = context.applicationContext.cacheDir
            Thread({
                runCatching {
                    dir.listFiles { f -> f.name.startsWith("mafari_blob_") }?.forEach { it.delete() }
                }
            }, "mafari-blob-clean").apply { isDaemon = true }.start()
        }
    }
}
