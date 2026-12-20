/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

// 缓存 URL.createObjectURL 产生的 Blob，供原生 extractBlob 直接读取，
// 避免对 blob: 再 fetch（WebView 里常报 Failed to fetch / CORS）。
// 缓存有上限：revoke 后延迟删除，数量超限时淘汰最早的，避免长期占用内存。
//
// 页面世界里不留任何 Mafari 名字：
//  - 缓存、文件名表都在闭包里（不再有 window.__mafariBlobCache / __mafariBlobNames / 安装标记）；
//  - 原生桥 MafariBlob 在 document-start 被取走并从 window 删掉（所有框架都删，包括子框架）；
//  - 原生要读缓存或用桥时，向 window 发一个事件名是「每进程随机口令」的 CustomEvent，
//    由下面的监听器把结果写进 detail.out（口令由原生在注册脚本时内联，页面没有拿到它的途径）。
//    请求：detail = { u: blob 地址, out: {} }；回答：out.blob / out.name（本框架缓存里有才有），out.bridge（仅顶层框架）。
(function () {
  var EVT = '/*@MAFARI_BLOB_EVT@*/';
  var bridge = null;
  try {
    bridge = window.MafariBlob || null;
    delete window.MafariBlob;
  } catch (e) {}
  var MAX_ENTRIES = 64;
  var REVOKE_GRACE_MS = 30000;
  var cache = Object.create(null);
  var order = [];
  // blob URL -> 页面指定的原始文件名（<a download="..."> 或 File.name），下载时原样使用，不重命名
  var names = Object.create(null);

  // 被替换函数的 toString 伪装（Function.prototype.toString 读到的仍是原生文本）
  var cloakMap = new WeakMap();
  try {
    var ts = Function.prototype.toString;
    var tsProxy = new Proxy(ts, {
      apply: function (t, th, a) {
        var v;
        try { if (th && (typeof th === 'function' || typeof th === 'object')) v = cloakMap.get(th); } catch (e) {}
        return v !== undefined ? v : Reflect.apply(t, th, a);
      }
    });
    cloakMap.set(tsProxy, ts.call(ts));
    Object.defineProperty(Function.prototype, 'toString', { value: tsProxy, configurable: true, writable: true });
  } catch (e) {}
  function cloak(fn, orig) {
    try { cloakMap.set(fn, Function.prototype.toString.call(orig)); } catch (e) {}
    return fn;
  }

  function rememberName(a) {
    try {
      if (!a || !a.getAttribute) return;
      var href = a.href || a.getAttribute('href') || '';
      if (href.slice(0, 5).toLowerCase() !== 'blob:') return;
      var n = a.getAttribute('download');
      if (n) names[href] = n;
    } catch (e) {}
  }

  try {
    // 点击链接（含用户点击、冒泡前的捕获阶段）
    document.addEventListener('click', function (ev) {
      try {
        var t = ev.target;
        while (t && t.nodeType === 1 && t.tagName !== 'A') t = t.parentNode;
        if (t && t.tagName === 'A') rememberName(t);
      } catch (e) {}
    }, true);
    // 脚本里 a.click()（常为未插入文档的 <a>）
    var origClick = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = cloak(function click() {
      rememberName(this);
      return origClick.apply(this, arguments);
    }, origClick);
    var origDispatch = EventTarget.prototype.dispatchEvent;
    EventTarget.prototype.dispatchEvent = cloak(function dispatchEvent(ev) {
      try { if (this instanceof HTMLAnchorElement && ev && ev.type === 'click') rememberName(this); } catch (e) {}
      return origDispatch.apply(this, arguments);
    }, origDispatch);
  } catch (e) {}

  function drop(url) {
    if (!(url in cache)) return;
    delete cache[url];
    delete names[url];
    var i = order.indexOf(url);
    if (i >= 0) order.splice(i, 1);
  }

  try {
    var origCreate = URL.createObjectURL;
    if (origCreate) {
      URL.createObjectURL = cloak(function createObjectURL(obj) {
        var url = origCreate.apply(URL, arguments);
        try {
          if (obj && (obj instanceof Blob || (typeof File !== 'undefined' && obj instanceof File))) {
            cache[url] = obj;
            order.push(url);
            while (order.length > MAX_ENTRIES) {
              var old = order.shift();
              delete cache[old];
              delete names[old];
            }
          }
        } catch (e) {}
        return url;
      }, origCreate);
    }
    // revoke 后下载回调可能仍会带着该 URL，所以延迟一段时间再从缓存删除
    var origRevoke = URL.revokeObjectURL;
    if (origRevoke) {
      URL.revokeObjectURL = cloak(function revokeObjectURL(url) {
        try {
          setTimeout(function () { drop(url); }, REVOKE_GRACE_MS);
        } catch (e) {}
        return origRevoke.apply(URL, arguments);
      }, origRevoke);
    }
  } catch (e) {}

  // 原生取数通道（口令事件）。没有口令（占位符没被替换）时不开通道。
  try {
    if (EVT && EVT.indexOf('@') < 0) {
      var isTop = window.top === window;
      window.addEventListener(EVT, function (ev) {
        try {
          var d = ev && ev.detail;
          if (!d || typeof d !== 'object' || !d.out || typeof d.out !== 'object') return;
          var u = String(d.u || '');
          if (u in cache) d.out.blob = cache[u];
          if (u in names) d.out.name = names[u];
          if (isTop && bridge) d.out.bridge = bridge;
        } catch (e) {}
      }, true);
    }
  } catch (e) {}
})();
