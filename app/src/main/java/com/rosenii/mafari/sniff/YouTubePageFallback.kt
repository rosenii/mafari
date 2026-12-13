/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

package com.rosenii.mafari.sniff

import com.rosenii.mafari.util.Diag
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * 页内解析 YouTube 视频流——现在是**首选**，原生请求（[YouTubeResolver.resolve]）只在这里拿不到 HLS 时才补：
 * 原生 HttpURLConnection 请求常被判成机器人（「Sign in to confirm you're not a bot」），或拿到的 360p 合流地址放不出来；
 * 页面自己的环境（同一个浏览器指纹 / TLS / Cookie / 访客身份 / 出口网络）更容易被放行。
 *  1. 页面播放器自己手里的 player 响应（`#movie_player.getPlayerResponse()`）：页面能播就说明它有；
 *  2. 页内同源 fetch innertube `player`，各客户端（[YouTube.CLIENTS]）**并行**请求、带页面 Cookie，拿到 HLS 就收工。
 * 只有 WebView 页能用（Gecko 页没有 evaluateJavascript），[eval] 由调用方包装。
 */
object YouTubePageFallback {

    private fun decode(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
    }

    private suspend fun evalString(eval: (String, (String?) -> Unit) -> Unit, js: String): String =
        withTimeoutOrNull(3000) {
            suspendCancellableCoroutine<String> { k -> eval(js) { raw -> if (k.isActive) k.resume(decode(raw)) } }
        }.orEmpty()

    /** 页内 fetch 的客户端顺序：先 HLS 来源（iOS / 手机网页 / 网页），再免 PO Token 的合流兜底 */
    private val FETCH_ORDER = listOf("IOS", "MWEB", "WEB", "ANDROID_VR", "VISIONOS")

    /** 等页面真正切到这个视频（地址含视频 id 且不在加载中）：刚点进去时旧页面还没换掉，同源 fetch 会打到别的站点上。最多等 [maxMs]，超时照常往下走。 */
    private suspend fun awaitPage(videoId: String, eval: (String, (String?) -> Unit) -> Unit, maxMs: Long = 5000) {
        var waited = 0L
        while (waited < maxMs) {
            val st = evalString(eval, "(function(){try{return (location.hostname.indexOf('youtube')>=0&&location.href.indexOf('$videoId')>=0&&document.readyState!=='loading')?'1':'0'}catch(e){return '0'}})()")
            if (st == "1") return
            delay(300)
            waited += 300
        }
        Diag.log("youtube page: not ready after ${maxMs}ms, trying anyway")
    }

    suspend fun resolve(
        videoId: String,
        visitor: String,
        eval: (String, (String?) -> Unit) -> Unit,
    ): YouTubeResolver.Result? {
        awaitPage(videoId, eval)
        val collected = ArrayList<SniffedMedia>()
        var title = ""
        var name = ""
        fun add(items: List<SniffedMedia>, t: String, n: String) {
            if (items.isEmpty()) return
            if (title.isEmpty()) title = t
            if (name.isEmpty()) name = n
            items.forEach { x -> if (collected.none { it.url == x.url }) collected += x }
        }
        fun finish(): YouTubeResolver.Result? {
            if (collected.isEmpty()) return null
            val ordered = collected.filter { it.type == "hls" } + collected.filter { it.type != "hls" }
            return YouTubeResolver.Result(ordered, title, name).also { if (ordered.any { it.type == "hls" }) YouTubeResolver.remember(videoId, ordered, title, name) }
        }

        // 1. 页面播放器自己的响应
        val pageJson = evalString(eval, """(function(){try{
            var p=document.getElementById('movie_player'),r=null;
            if(p&&p.getPlayerResponse)r=p.getPlayerResponse();
            if(!r||!r.videoDetails||r.videoDetails.videoId!=='$videoId')r=window.ytInitialPlayerResponse;
            if(!r||!r.videoDetails||r.videoDetails.videoId!=='$videoId')return '';
            var vd=r.videoDetails,sd=r.streamingData||{};
            return JSON.stringify({playabilityStatus:r.playabilityStatus,
              videoDetails:{title:vd.title,lengthSeconds:vd.lengthSeconds,isLive:vd.isLive},
              responseContext:{visitorData:(r.responseContext||{}).visitorData},
              streamingData:{hlsManifestUrl:sd.hlsManifestUrl,formats:(sd.formats||[]).filter(function(x){return x.url})}});
          }catch(e){return ''}})()""")
        if (pageJson.isNotBlank()) {
            val parsed = YouTube.parse(pageJson)
            if (parsed.streams.isEmpty()) Diag.log("youtube page-player: no streams (${parsed.reason})")
            else {
                val items = YouTubeResolver.toItems(videoId, parsed, "")
                Diag.log("youtube page-player: ${items.size} streams (${items.joinToString { it.type }})")
                add(items, parsed.title, "PAGE")
                if (items.any { it.type == "hls" }) return finish()
            }
        } else Diag.log("youtube page-player: no response in page")

        // 2. 页内同源 fetch：各客户端一起发（结果写到 window.__mafariYt，轮询取回：evaluateJavascript 不等 Promise）
        val clients = FETCH_ORDER.mapNotNull { n -> YouTube.CLIENTS.firstOrNull { it.name == n } }
        val list = JSONArray()
        clients.forEach { c ->
            list.put(JSONObject().put("n", c.name).put("id", c.clientId.toString()).put("v", c.version).put("b", YouTube.playerBody(videoId, c, visitor)))
        }
        eval("""(function(){var L=$list;window.__mafariYt={};
            L.forEach(function(c){
              var h={'Content-Type':'application/json','X-YouTube-Client-Name':c.id,'X-YouTube-Client-Version':c.v};
              ${if (visitor.isNotBlank()) "h['X-Goog-Visitor-Id']=${JSONObject.quote(visitor)};" else ""}
              try{fetch('/youtubei/v1/player?prettyPrint=false',{method:'POST',credentials:'include',headers:h,body:c.b})
                .then(function(r){return r.text()}).then(function(t){window.__mafariYt[c.n]=t}).catch(function(){window.__mafariYt[c.n]='ERR'});
              }catch(e){window.__mafariYt[c.n]='ERR'}
            });return ''})()""") {}
        val done = HashSet<String>()
        var waited = 0L
        while (waited < 8000 && done.size < clients.size) {
            delay(300)
            waited += 300
            val ready = evalString(eval, "(function(){try{return Object.keys(window.__mafariYt||{}).join(',')}catch(e){return ''}})()")
                .split(',').filter { it.isNotBlank() && it !in done }
            for (n in ready) {
                done += n
                val text = evalString(eval, "(function(){var v=(window.__mafariYt||{})['$n'];return v?String(v):''})()")
                if (text.isBlank() || text == "ERR") { Diag.log("youtube page-fetch $n: no response"); continue }
                val parsed = YouTube.parse(text)
                if (parsed.streams.isEmpty()) { Diag.log("youtube page-fetch $n: no streams (${parsed.reason})"); continue }
                val items = YouTubeResolver.toItems(videoId, parsed, "")
                Diag.log("youtube page-fetch $n: ${items.size} streams (${items.joinToString { it.type }})")
                add(items, parsed.title, "PAGE-$n")
            }
            if (collected.any { it.type == "hls" }) break // 拿到 HLS 就够了，不等其余客户端
        }
        if (collected.isEmpty()) Diag.log("youtube page-fetch: nothing from ${done.size}/${clients.size} clients")
        return finish()
    }
}
