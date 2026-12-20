/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

/* Mafari：WebView 页面里的登录框检测（只在主框架运行）。
 * 只做两件事：① 聚焦登录框时通知原生「可以列出账号了」；② 表单提交时把账号密码交给原生去问「要不要保存」。
 * 填充由原生经同一条消息通道回推一条 fill 消息完成（不再有任何全局函数），页面脚本拿不到任何已保存的凭据。
 * 运行位置：优先跑在 Mafari 私有的隔离世界里（页面世界里既没有 MafariLogin 对象，也没有本脚本的任何变量 / 全局）；
 * 系统 WebView 不支持隔离世界时才退回页面世界，此时在 document-start 就把通道对象取走并从 window 上删掉。
 * 来源（站点）一律由原生按 WebMessageListener 给出的 sourceOrigin 判断，这里不上报任何 URL。 */
(function () {
  'use strict';
  try {
    if (window.top !== window) return;
  } catch (e) { return; }
  var ch = window.MafariLogin;
  if (!ch || typeof ch.postMessage !== 'function') return; // 通道已被取走：天然幂等，不需要在 window 上留标记
  try { delete window.MafariLogin; } catch (e) {}

  var TEXT_TYPES = ['', 'text', 'email', 'tel', 'search', 'url', 'number'];
  var last = null; // { u: 用户名输入框或 null, p: 密码输入框 }

  function send(o) { try { ch.postMessage(JSON.stringify(o)); } catch (e) {} }
  function ac(el) { return (el.getAttribute('autocomplete') || '').toLowerCase(); }
  function visible(el) {
    if (!el || !el.getClientRects || el.getClientRects().length === 0) return false;
    var s = window.getComputedStyle(el);
    return s.visibility !== 'hidden' && s.display !== 'none';
  }
  function isInput(el) { return !!el && el.tagName === 'INPUT'; }
  function isPass(el) { return isInput(el) && (el.type || '').toLowerCase() === 'password'; }
  function isText(el) { return isInput(el) && TEXT_TYPES.indexOf((el.type || '').toLowerCase()) >= 0; }
  function scopeOf(el) { return (el.closest && el.closest('form')) || document; }
  function passFields(scope) {
    var out = [], all = scope.querySelectorAll('input[type=password]');
    for (var i = 0; i < all.length; i++) if (visible(all[i]) && !all[i].disabled) out.push(all[i]);
    return out;
  }
  // 密码框前面最近的一个可见文本框
  function userFieldFor(p, scope) {
    var all = scope.querySelectorAll('input'), best = null;
    for (var i = 0; i < all.length; i++) {
      var c = all[i];
      if (c === p || !isText(c) || !visible(c) || c.disabled) continue;
      if (p.compareDocumentPosition(c) & Node.DOCUMENT_POSITION_PRECEDING) best = c;
    }
    return best;
  }
  function setVal(el, v) {
    if (!el) return;
    var d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
    if (d && d.set) d.set.call(el, v); else el.value = v;
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }

  document.addEventListener('focusin', function (e) {
    var el = e.target;
    if (!isInput(el) || el.readOnly || el.disabled) return;
    var scope = scopeOf(el), pass;
    if (isPass(el)) {
      pass = el;
    } else if (isText(el)) {
      pass = passFields(scope)[0];
    }
    if (!pass || ac(pass) === 'new-password') return; // 注册 / 改密码：不列已有账号
    last = { u: isPass(el) ? userFieldFor(el, scope) : el, p: pass };
    send({ op: 'focus' });
  }, true);

  function fill(user, pass) {
    var t = last;
    if (!t || !t.p || !t.p.isConnected) return;
    if (t.u && t.u.isConnected) setVal(t.u, user);
    setVal(t.p, pass);
  }
  // 原生 → 脚本：只认字符串、只认 op=fill；通道对象本身页面看不到
  try {
    ch.onmessage = function (e) {
      try {
        if (!e || typeof e.data !== 'string') return;
        var m = JSON.parse(e.data);
        if (m && m.op === 'fill' && typeof m.u === 'string' && typeof m.p === 'string') fill(m.u, m.p);
      } catch (err) {}
    };
  } catch (e) {}

  var lastKey = '';
  function report(scope) {
    var ps = passFields(scope), p = null;
    for (var i = 0; i < ps.length; i++) if (ps[i].value) { p = ps[i]; break; }
    if (!p) return;
    var u = userFieldFor(p, scope), uv = u ? u.value : '';
    var key = uv + '\u0000' + p.value;
    if (key === lastKey) return;
    lastKey = key;
    send({ op: 'submit', u: uv, p: p.value });
  }
  document.addEventListener('submit', function (e) {
    var f = e.target;
    report(f && f.querySelectorAll ? f : document);
  }, true);
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && isPass(e.target)) report(scopeOf(e.target));
  }, true);
  document.addEventListener('click', function (e) {
    // 只认真正的提交按钮：「显示密码」这类 type=button 的小眼睛不算
    var b = e.target && e.target.closest && e.target.closest('button, input[type=submit]');
    if (!b) return;
    var t = (b.getAttribute('type') || (b.tagName === 'BUTTON' ? 'submit' : '')).toLowerCase();
    if (t !== 'submit') return;
    report(scopeOf(b));
  }, true);
})();
