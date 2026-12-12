/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

/*
 * 回报「距页面底部还剩多少像素」（Gecko）。
 *
 * GeckoSession.ScrollDelegate 只给滚动位置，不给页面总高度；固定在底部的导航栏要在页面滑到底时把位置让出来，
 * 就需要知道离底部多远。这里复用阅读模式拓展的原生通道 mafariReader：
 *   内容脚本 → 原生：{ t:"scroll", r }，r = 距页面底部的设备像素（CSS 像素 × devicePixelRatio），封顶 CAP。
 * 远离底部时 r 恒为 CAP，不会产生消息；只有接近底部那一段才逐帧回报。
 */
(function () {
  'use strict';
  if (window.__mafariScrollMetrics) return;
  window.__mafariScrollMetrics = true;

  var CAP = 2000;
  var port = null;
  var everConnected = false;
  var tries = 0;
  var queued = false;
  var last = -2;

  function remaining() {
    var de = document.documentElement;
    var b = document.body;
    var h = Math.max(de ? de.scrollHeight : 0, b ? b.scrollHeight : 0);
    var y = window.pageYOffset || (de ? de.scrollTop : 0) || 0;
    var left = (h - (y + window.innerHeight)) * (window.devicePixelRatio || 1);
    return Math.min(CAP, Math.max(0, Math.round(left)));
  }

  // 页面自己的固定底栏（底部导航 / 工具栏）：悬浮三段式据此决定是否让出底部位置。判据与 PageBottomBar.kt 完全一致（见那里的注释），改一处要同时改另一处
  var lastDock = null;
  var lastDockAt = 0;
  function hasPaint(e, w) {
    var r = e.getBoundingClientRect();
    if (r.width < w * 0.6) return false;
    var cs = getComputedStyle(e);
    var bg = cs.backgroundColor || '';
    var m = bg.match(/rgba?\(([^)]+)\)/);
    if (m) {
      var p = m[1].split(',');
      if (p.length < 4 || parseFloat(p[3]) >= 0.3) return true;
    } else if (bg && bg !== 'transparent') {
      return true;
    }
    if (cs.backgroundImage && cs.backgroundImage !== 'none') return true;
    if (cs.boxShadow && cs.boxShadow !== 'none') return true;
    if (cs.backdropFilter && cs.backdropFilter !== 'none') return true;
    return parseFloat(cs.borderTopWidth) > 0 && cs.borderTopStyle !== 'none';
  }
  function isBar(e, w, h, painted) {
    var cs = getComputedStyle(e);
    var pos = cs.position;
    if (pos !== 'fixed' && !(pos === 'sticky' && cs.bottom !== 'auto')) return false;
    if (cs.visibility === 'hidden' || parseFloat(cs.opacity) < 0.05) return false;
    if (!painted) return false;
    var r = e.getBoundingClientRect();
    if (r.width < w * 0.9 || r.left > w * 0.05 || r.right < w * 0.95) return false;
    if (r.height < 36 || r.height > Math.min(140, h * 0.22)) return false;
    if (r.bottom < h - 3 || r.bottom > h + 2) return false;
    var role = e.getAttribute('role');
    if (role === 'dialog' || role === 'alertdialog' || e.getAttribute('aria-modal') === 'true') return false;
    var tag = ((e.id || '') + ' ' + (typeof e.className === 'string' ? e.className : '')).toLowerCase();
    if (/cookie|consent|gdpr|snackbar|toast|modal|dialog|popup|smartbanner|app-?install|install-?app|open-?in-?app|advert|adsbygoogle/.test(tag)) return false;
    return e.querySelectorAll('a[href],button,[role=tab],[role=link],[role=button],input,textarea').length >= 2;
  }
  function blockedHost(c) {
    if (c.closest && c.closest('[role=dialog],[role=alertdialog],[aria-modal=true],dialog')) return true;
    var tag = ((c.id || '') + ' ' + (typeof c.className === 'string' ? c.className : '')).toLowerCase();
    return /cookie|consent|gdpr|snackbar|toast|modal|dialog|popup|smartbanner|app-?install|install-?app|open-?in-?app|advert|adsbygoogle/.test(tag);
  }
  function shown(e) {
    var cs = getComputedStyle(e);
    return cs.visibility !== 'hidden' && cs.display !== 'none' && parseFloat(cs.opacity) >= 0.05;
  }
  function isInputLike(e) {
    var t = e.tagName;
    if (t === 'TEXTAREA') return !e.disabled && !e.readOnly;
    if (t === 'INPUT') {
      var ty = (e.getAttribute('type') || 'text').toLowerCase();
      return !e.disabled && !e.readOnly && !/^(hidden|checkbox|radio|range|file|color|image|button|submit|reset)/.test(ty);
    }
    var ce = e.getAttribute('contenteditable');
    return ce !== null && ce.toLowerCase() !== 'false';
  }
  function isSubmitLike(e) {
    var t = e.tagName;
    var ty = (e.getAttribute('type') || '').toLowerCase();
    if (e.disabled) return false;
    if (t === 'INPUT') return ty === 'submit' || ty === 'image';
    if (t === 'BUTTON' && ty === 'submit') return true;
    var s = ((t === 'INPUT' ? e.value : e.innerText) || '').replace(/^\s+/, '').slice(0, 12);
    return /^(submit|send|post|reply|comment|提交|发送|发布|评论|回复|下单|结算|支付|确认订单|立即购买)/i.test(s);
  }
  function inBottomHost(e, w, h) {
    var c = e;
    while (c && c.nodeType === 1 && c !== document.body && c !== document.documentElement) {
      var cs = getComputedStyle(c);
      if (cs.position === 'fixed' || (cs.position === 'sticky' && cs.bottom !== 'auto')) {
        var r = c.getBoundingClientRect();
        if (shown(c) && r.width >= w * 0.6 && r.height >= 32 && r.height <= Math.min(240, h * 0.3) &&
            r.bottom >= h - 40 && r.bottom <= h + 2 && r.top >= h * 0.5 && !blockedHost(c)) return true;
      }
      c = c.parentElement;
    }
    return false;
  }
  function hasBottomInput(w, h) {
    var list = document.querySelectorAll('input,textarea,[contenteditable],button,[role=button]');
    var n = 0;
    for (var i = 0; i < list.length && i < 400 && n < 60; i++) {
      var e = list[i];
      var r = e.getBoundingClientRect();
      if (r.width <= 0 || r.height <= 0 || r.bottom < h * 0.5 || r.top > h) continue;
      n++;
      if (!(isInputLike(e) || isSubmitLike(e)) || !shown(e)) continue;
      if (inBottomHost(e, w, h)) return true;
    }
    return false;
  }
  function hasBottomBar() {
    try {
      var w = window.innerWidth, h = window.innerHeight;
      if (!w || !h) return false;
      var y = h - 3;
      var st = document.elementsFromPoint(w * 0.5, y);
      for (var j = 0; j < st.length && j < 8; j++) {
        var e = st[j], painted = false;
        while (e && e.nodeType === 1) {
          if (!painted) painted = hasPaint(e, w);
          if (isBar(e, w, h, painted)) {
            var l = document.elementsFromPoint(w * 0.15, y), r = document.elementsFromPoint(w * 0.85, y);
            if (l.indexOf(e) >= 0 && r.indexOf(e) >= 0) return true;
          }
          e = e.parentElement;
        }
      }
      return hasBottomInput(w, h);
    } catch (x) {}
    return false;
  }

  // 页面固定顶栏：判据与 PageTopBar.kt 一致，改一处要同时改另一处
  var detectTop = (function () {
function hasPaint(e, w) {
  var r = e.getBoundingClientRect();
  if (r.width < w * 0.6) return false;
  var cs = getComputedStyle(e);
  var bg = cs.backgroundColor || '';
  var m = bg.match(/rgba?\(([^)]+)\)/);
  if (m) {
    var p = m[1].split(',');
    if (p.length < 4 || parseFloat(p[3]) >= 0.3) return true;
  } else if (bg && bg !== 'transparent') {
    return true;
  }
  if (cs.backgroundImage && cs.backgroundImage !== 'none') return true;
  if (cs.boxShadow && cs.boxShadow !== 'none') return true;
  if (cs.backdropFilter && cs.backdropFilter !== 'none') return true;
  return parseFloat(cs.borderBottomWidth) > 0 && cs.borderBottomStyle !== 'none';
}
var BAD = /cookie|consent|gdpr|snackbar|toast|modal|dialog|popup|smartbanner|app-?install|install-?app|open-?in-?app|advert|adsbygoogle/;
function pinned(e) {
  var cs = getComputedStyle(e);
  return cs.position === 'fixed' || (cs.position === 'sticky' && cs.top !== 'auto');
}
// 栏的外形：贴顶、整宽、高度合理、可见、有底色
function barShape(e, w, h, painted) {
  var cs = getComputedStyle(e);
  if (cs.visibility === 'hidden' || parseFloat(cs.opacity) < 0.05 || !painted) return false;
  var r = e.getBoundingClientRect();
  if (r.width < w * 0.9 || r.left > w * 0.05 || r.right < w * 0.95) return false;
  if (r.height < 36 || r.height > Math.min(200, h * 0.3)) return false;
  if (r.top < -3 || r.top > 3) return false;
  var role = e.getAttribute('role');
  if (role === 'dialog' || role === 'alertdialog' || e.getAttribute('aria-modal') === 'true') return false;
  var tag = ((e.id || '') + ' ' + (typeof e.className === 'string' ? e.className : '')).toLowerCase();
  if (BAD.test(tag)) return false;
  return e.querySelectorAll('a[href],button,[role=tab],[role=link],[role=button],input,textarea').length >= 1;
}
function hasTopBar() {
  try {
    var w = window.innerWidth, h = window.innerHeight;
    if (!w || !h) return false;
    var y = 3;
    var xs = [0.5, 0.15, 0.85];
    for (var k = 0; k < xs.length; k++) {
      var st = document.elementsFromPoint(w * xs[k], y);
      for (var j = 0; j < st.length && j < 8; j++) {
        // 定位属性和栏的外形常常不在同一个元素上（外层定位容器高度为 0 或盖住整页），所以整条祖先链分开判断
        var e = st[j], painted = false, shaped = false, fixed = false;
        while (e && e.nodeType === 1 && e !== document.body && e !== document.documentElement) {
          if (!painted) painted = hasPaint(e, w);
          if (!shaped) shaped = barShape(e, w, h, painted);
          if (!fixed) fixed = pinned(e);
          if (shaped && fixed) return true;
          e = e.parentElement;
        }
      }
    }
  } catch (x) {}
  return false;
}
  return hasTopBar;
  })();
  var lastTop = null;
  var lastTopAt = 0;
  function postTop() {
    var now = Date.now();
    if (lastTop !== null && now - lastTopAt < 500) return;
    lastTopAt = now;
    var b = detectTop();
    if (b === lastTop) return;
    lastTop = b;
    try { port.postMessage({ t: 'top', b: b }); } catch (e) {}
  }

  function postDock() {
    var now = Date.now();
    if (lastDock !== null && now - lastDockAt < 500) return;
    lastDockAt = now;
    var b = hasBottomBar();
    if (b === lastDock) return;
    lastDock = b;
    try { port.postMessage({ t: 'dock', b: b }); } catch (e) {}
  }

  // 诊断（Gecko 调试 → 运行日志开着时原生才会记录，否则直接丢弃）：接近页面底部时回报页面看到的视口尺寸，
  // 用来排查「原生沉浸下滑到底不触发无限滚动」。限频 250ms、只在数值变化时发
  var lastVp = '';
  var lastVpAt = 0;
  function postViewport(r) {
    if (r > 600) return;
    var now = Date.now();
    if (now - lastVpAt < 250) return;
    try {
      var de = document.documentElement, b = document.body, vv = window.visualViewport;
      var m = {
        t: 'vp', r: r,
        iw: window.innerWidth, ih: window.innerHeight,
        cw: de ? de.clientWidth : 0, ch: de ? de.clientHeight : 0,
        vvh: vv ? Math.round(vv.height * 100) / 100 : -1, vvt: vv ? Math.round(vv.offsetTop * 100) / 100 : -1,
        sh: Math.max(de ? de.scrollHeight : 0, b ? b.scrollHeight : 0),
        y: Math.round((window.pageYOffset || 0) * 100) / 100,
        dpr: window.devicePixelRatio || 1
      };
      var key = [m.ih, m.vvh, m.vvt, m.sh, m.y].join('/');
      if (key === lastVp) return;
      lastVp = key;
      lastVpAt = now;
      port.postMessage(m);
    } catch (e) {}
  }

  function post() {
    queued = false;
    if (!port) return;
    postTop();
    postDock();
    var r = remaining();
    postViewport(r);
    if (r === last) return;
    last = r;
    try { port.postMessage({ t: 'scroll', r: r }); } catch (e) {}
  }

  function schedule() {
    if (queued) return;
    queued = true;
    if (window.requestAnimationFrame) window.requestAnimationFrame(post);
    else setTimeout(post, 16);
  }

  function connect() {
    try {
      port = browser.runtime.connectNative('mafariReader');
      port.onMessage.addListener(function () {
        // 握手：原生收到连接后回一条 hi，之后补报一次当前位置
        everConnected = true;
        last = -2;
        lastDock = null;
        lastTop = null;
        schedule();
      });
      port.onDisconnect.addListener(function () {
        port = null;
        // 原生那边的会话委托可能晚于页面就绪：首次握手前断开就退避重连几次
        if (!everConnected && tries < 6) setTimeout(connect, 300 * Math.pow(2, tries++));
      });
    } catch (e) { port = null; }
  }

  try {
    if (typeof browser === 'undefined' || !browser.runtime || browser.runtime.id !== 'reader@mafari.dev' ||
        typeof browser.runtime.connectNative !== 'function') return;
  } catch (e) { return; }

  connect();
  window.addEventListener('scroll', schedule, { passive: true });
  window.addEventListener('resize', schedule, { passive: true });
  window.addEventListener('load', schedule);
  window.addEventListener('pageshow', function () { last = -2; lastDock = null; lastTop = null; schedule(); });
  // 懒加载 / 无限滚动会改变页面高度而不触发滚动：低频补报一次
  setInterval(schedule, 2000);
})();
