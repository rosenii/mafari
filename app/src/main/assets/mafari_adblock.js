/*
 * Mafari 去广告 document-start 脚本。
 *
 * 原生侧只把「编译好的规则」交进来：CSS 字符串、扩展选择器列表、受限脚本列表。
 * 这里绝不 eval 订阅里的任意代码；扩展选择器由 DOM API 逐元素执行，脚本只认白名单。
 *
 * 协议：桥回一条字符串。
 *   - 以 "{" 开头：{"css":"…","ext":["selector",…],"sc":[["name",["arg"]],…]}
 *   - 其它：纯 CSS（兼容旧版本原生 / 没有扩展规则的站点）
 */
(function () {
  'use strict';
  var win = window;
  try {
    // 桥对象在页面世界里只存在到本脚本取走它为止：取走后立刻从 window 删掉，页面既探测不到 MafariAdblock，
    // 也没有任何「已初始化」之类的全局标记。再次注入（兜底路径）时对象已不在，天然幂等。
    // 桥没准备好时不取、不删，后面的兜底注入还能再试。
    var bridge = window.MafariAdblock;
    if (!bridge) return;
    // 先删再判断 host：about:blank / srcdoc 子框架 hostname 为空，旧顺序下它们会一直留着这个对象
    try { delete window.MafariAdblock; } catch (e) {}
    var host = location.hostname;
    if (!host) return;

    // 受限脚本的状态全部放在闭包里（不再往 window / 原型 / XHR 实例上挂 __mafari* 字段），
    // 被替换的函数登记到 toString 伪装表，Function.prototype.toString 读到的仍是原生文本。
    var S = { fetch: null, xhr: null, json: null, aeld: null, wopen: null, timers: Object.create(null) };
    var xhrUrls = new WeakMap();
    var cloakMap = new WeakMap();
    var cloakInstalled = false;
    function cloak(fn, orig) {
      try {
        if (!cloakInstalled) {
          cloakInstalled = true;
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
        }
        cloakMap.set(fn, Function.prototype.toString.call(orig));
      } catch (e) {}
      return fn;
    }
    var topHost = host;
    try {
      var ao = location.ancestorOrigins;
      if (ao && ao.length) topHost = new URL(ao[ao.length - 1]).hostname;
    } catch (e) {}

    /* ------------------------------------------------------------ */
    /* CSS 元素隐藏                                                  */
    /* ------------------------------------------------------------ */

    function applyCss(css) {
      if (!css) return;
      // 首选 adoptedStyleSheets：不受页面 CSP（style-src）限制，严格 CSP 的站点也能生效
      try {
        if (typeof CSSStyleSheet === 'function' && 'adoptedStyleSheets' in document) {
          var sheet = new CSSStyleSheet();
          sheet.replaceSync(css);
          document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sheet]);
          return;
        }
      } catch (e) {}
      var st = null;
      function mount() {
        var root = document.head || document.documentElement;
        if (!root) return false;
        if (!st) {
          st = document.createElement('style');
          st.textContent = css;
        }
        if (!st.isConnected) root.appendChild(st);
        return true;
      }
      if (!mount()) {
        var wait = new MutationObserver(function () { if (mount()) wait.disconnect(); });
        wait.observe(document, { childList: true, subtree: true });
      }
      var watch = new MutationObserver(function () { if (st && !st.isConnected) mount(); });
      if (document.documentElement) watch.observe(document.documentElement, { childList: true });
    }

    /* ------------------------------------------------------------ */
    /* 扩展元素隐藏（#?# / #$#）                                     */
    /* ------------------------------------------------------------ */

    var OPS = {
      'has-text': 1, 'contains': 1, 'remove': 1, 'style': 1, 'upward': 1,
      'nth-ancestor': 1, 'matches-css': 1, 'matches-css-before': 1,
      'matches-css-after': 1, 'matches-attr': 1, 'min-text-length': 1,
      'xpath': 1, 'matches-path': 1, 'matches-media': 1
    };

    // 在顶层（不在括号 / 引号 / 方括号里）切出基础选择器与扩展伪操作。
    // ABP / AdGuard 的写法归一成 uBO 写法：:-abp-contains → :has-text，:-abp-has / :if → :has，:if-not(x) → :not(:has(x))
    function normalizeAliases(sel) {
      sel = sel.replace(/:-abp-contains\(/g, ':has-text(').replace(/:-abp-has\(/g, ':has(')
        .replace(/:-abp-properties\(/g, ':matches-css(').replace(/:if\(/g, ':has(');
      var tag = ':if-not(', at;
      while ((at = sel.indexOf(tag)) >= 0) {
        var k = at + tag.length, d = 1, q = 0;
        for (; k < sel.length && d > 0; k++) {
          var ch = sel[k];
          if (q) { if (ch === '\\') k++; else if (ch === q) q = 0; continue; }
          if (ch === '"' || ch === "'") q = ch; else if (ch === '(') d++; else if (ch === ')') d--;
        }
        if (d !== 0) return sel;
        sel = sel.slice(0, at) + ':not(:has(' + sel.slice(at + tag.length, k - 1) + '))' + sel.slice(k);
      }
      return sel;
    }

    function splitOps(sel) {
      sel = normalizeAliases(sel);
      var base = sel, ops = [], i = 0, depth = 0, quote = 0, first = -1;
      for (; i < sel.length; i++) {
        var c = sel[i];
        if (quote) {
          if (c === '\\') { i++; continue; }
          if (c === quote) quote = 0;
          continue;
        }
        if (c === '"' || c === "'") { quote = c; continue; }
        if (c === '(' || c === '[') { depth++; continue; }
        if (c === ')' || c === ']') { depth--; continue; }
        if (c !== ':' || depth !== 0) continue;
        var j = i + 1, name = '';
        while (j < sel.length && /[a-z-]/.test(sel[j])) { name += sel[j]; j++; }
        if (!OPS[name] || sel.charAt(j) !== '(') continue;
        if (first < 0) { first = i; base = sel.slice(0, i); }
        // 找配对的右括号
        var k = j + 1, d = 1, q = 0;
        for (; k < sel.length && d > 0; k++) {
          var ch = sel[k];
          if (q) { if (ch === '\\') k++; else if (ch === q) q = 0; continue; }
          if (ch === '"' || ch === "'") q = ch;
          else if (ch === '(') d++;
          else if (ch === ')') d--;
        }
        if (d !== 0) return null;
        ops.push({ n: name, a: sel.slice(j + 1, k - 1).trim() });
        i = k - 1;
      }
      if (first < 0) return null;
      base = base.trim();
      if (!base) base = '*';
      try { document.querySelector(base); } catch (e) { return null; }
      return { base: base, ops: ops };
    }

    // 字符串参数：可能是 "text" / 'text' / /regex/i
    function unpick(arg) {
      if (!arg) return { text: '', re: null };
      var m = /^\/(.*)\/([a-z]*)$/.exec(arg);
      if (m) {
        // g / y 会让 RegExp.test 带 lastIndex 状态，同一个正则反复测试会隔次漏判：去掉
        try { return { text: arg, re: new RegExp(m[1], m[2].replace(/[gy]/g, '')) }; } catch (e) { return { text: arg, re: null }; }
      }
      if ((arg[0] === '"' && arg[arg.length - 1] === '"') || (arg[0] === "'" && arg[arg.length - 1] === "'")) {
        return { text: arg.slice(1, -1), re: null };
      }
      return { text: arg, re: null };
    }

    function textMatch(el, arg) {
      var u = unpick(arg);
      var text = el.textContent || '';
      return u.re ? u.re.test(text) : text.indexOf(u.text) !== -1;
    }

    function cssValue(el, arg, pseudo) {
      var idx = arg.indexOf(':');
      if (idx < 0) return false;
      var prop = arg.slice(0, idx).trim(), want = unpick(arg.slice(idx + 1).trim());
      var got = '';
      try { got = getComputedStyle(el, pseudo || null).getPropertyValue(prop).trim(); } catch (e) { return false; }
      if (want.re) return want.re.test(got);
      // 纯文本按整值比较（uBO 语义），支持 * 通配；子串匹配会把 `display: flex` 也套到 inline-flex 上
      if (want.text.indexOf('*') < 0) return got === want.text;
      try {
        return new RegExp('^' + want.text.replace(/[.+?^${}()|[\]\\]/g, '\\$&').replace(/\*/g, '.*') + '$').test(got);
      } catch (e) { return false; }
    }

    function attrMatch(el, arg) {
      var m = /^([^\s=]+)\s*(?:=\s*(.*))?$/.exec(arg);
      if (!m) return false;
      var name = m[1];
      if (!el.hasAttribute(name)) return false;
      if (m[2] === undefined) return true;
      var want = unpick(m[2].trim());
      var got = el.getAttribute(name) || '';
      return want.re ? want.re.test(got) : got === want.text;
    }

    function applyRule(rule, baseList) {
      var list = baseList;
      for (var oi = 0; oi < rule.ops.length; oi++) {
        var op = rule.ops[oi], n = op.n, a = op.a, nxt = [];
        if (n === 'has-text' || n === 'contains') {
          for (var i = 0; i < list.length; i++) if (textMatch(list[i], a)) nxt.push(list[i]);
          list = nxt;
        } else if (n === 'xpath') {
          if (typeof document.evaluate !== 'function' || typeof win.XPathResult === 'undefined') return;
          try {
            var xr = document.evaluate(a, document, null, win.XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
            var nodes = [];
            for (var xi = 0; xi < xr.snapshotLength && xi < 5000; xi++) nodes.push(xr.snapshotItem(xi));
            list = nodes;
          } catch (e) { return; }
        } else if (n === 'matches-path') {
          if (!scriptletMatcher(a)(win.location.pathname + win.location.search)) return;
        } else if (n === 'matches-media') {
          if (typeof win.matchMedia !== 'function' || !win.matchMedia(a).matches) return;
        } else if (n === 'min-text-length') {
          var min = parseInt(a, 10) || 0;
          for (var i2 = 0; i2 < list.length; i2++) {
            if ((list[i2].textContent || '').length >= min) nxt.push(list[i2]);
          }
          list = nxt;
        } else if (n === 'upward' || n === 'nth-ancestor') {
          var isNum = /^\d+$/.test(a), up = isNum ? parseInt(a, 10) : 0;
          for (var i3 = 0; i3 < list.length; i3++) {
            var el = list[i3];
            if (isNum) {
              for (var u = 0; u < up && el; u++) el = el.parentElement;
            } else {
              // :upward(选择器)：最近的匹配该选择器的祖先（不含自身）
              try { el = el.parentElement ? el.parentElement.closest(a) : null; } catch (e) { el = null; }
            }
            if (el) nxt.push(el);
          }
          list = nxt;
        } else if (n === 'matches-css' || n === 'matches-css-before' || n === 'matches-css-after') {
          var ps = n === 'matches-css-before' ? '::before' : n === 'matches-css-after' ? '::after' : null;
          for (var i4 = 0; i4 < list.length; i4++) if (cssValue(list[i4], a, ps)) nxt.push(list[i4]);
          list = nxt;
        } else if (n === 'matches-attr') {
          for (var i5 = 0; i5 < list.length; i5++) if (attrMatch(list[i5], a)) nxt.push(list[i5]);
          list = nxt;
        } else if (n === 'style') {
          // 逐条 setProperty，保留元素原有的其它内联样式（uBO 的 :style 是追加声明，不是覆盖 cssText）
          var decls = a.split(';');
          for (var i6 = 0; i6 < list.length; i6++) {
            var el6 = list[i6];
            for (var di = 0; di < decls.length; di++) {
              var decl = decls[di], ci = decl.indexOf(':');
              if (ci <= 0) continue;
              var prop = decl.slice(0, ci).trim(), val = decl.slice(ci + 1).trim();
              var imp = /!\s*important\s*$/i.test(val);
              if (imp) val = val.replace(/!\s*important\s*$/i, '').trim();
              try { el6.style.setProperty(prop, val, imp ? 'important' : ''); } catch (e) {}
            }
          }
          return;
        } else if (n === 'remove') {
          for (var i7 = 0; i7 < list.length; i7++) {
            try { list[i7].remove(); } catch (e) {}
          }
          return;
        }
        if (!list.length) return;
      }
      for (var i8 = 0; i8 < list.length; i8++) {
        try { list[i8].style.setProperty('display', 'none', 'important'); } catch (e) {}
      }
    }

    function applyExt(selectors) {
      if (!selectors || !selectors.length) return;
      var rules = [];
      for (var i = 0; i < selectors.length; i++) {
        var r = splitOps(selectors[i]);
        if (r) rules.push(r);
      }
      if (!rules.length) return;
      var scheduled = false;
      var delay = 150;
      function nowMs() {
        return (win.performance && typeof win.performance.now === 'function') ? win.performance.now() : Date.now();
      }
      function run() {
        var t0 = nowMs();
        // 同一次扫描里同一 base 只 querySelectorAll 一次（大多数规则的 base 是唯一选择器）
        var byBase = {};
        for (var i2 = 0; i2 < rules.length; i2++) {
          var rule = rules[i2];
          var list = byBase[rule.base];
          if (!list) {
            try { list = Array.prototype.slice.call(document.querySelectorAll(rule.base), 0, 5000); }
            catch (e) { list = []; }
            byBase[rule.base] = list;
          }
          if (list.length) applyRule(rule, list);
        }
        // 扫描太贵时退避，避免 SPA 频繁变更把主线程打满；便宜时回到 150ms
        var cost = nowMs() - t0;
        delay = cost > 40 ? Math.min(800, delay * 2) : 150;
      }
      function schedule() {
        if (scheduled || document.hidden) return;
        scheduled = true;
        var runNow = function () { scheduled = false; run(); };
        // 页面刚开始加载的前几秒、且上次扫描便宜：赶在下一帧绘制前处理，广告不会先闪一下再消失；
        // 之后（或扫描变贵时）放到空闲时段，避免和滚动 / 输入抢主线程
        if (delay <= 150 && nowMs() < 5000 && typeof win.requestAnimationFrame === 'function') {
          win.requestAnimationFrame(runNow);
        } else if (typeof win.requestIdleCallback === 'function') {
          win.requestIdleCallback(runNow, { timeout: 600 });
        } else {
          setTimeout(runNow, delay);
        }
      }
      run();
      try {
        new MutationObserver(schedule).observe(document, { childList: true, subtree: true });
      } catch (e) {}
      document.addEventListener('DOMContentLoaded', schedule, true);
      window.addEventListener('load', schedule, true);
      document.addEventListener('visibilitychange', function () { if (!document.hidden) schedule(); }, true);
    }

    /* ------------------------------------------------------------ */
    /* 受限脚本注入（##+js(...)）                                    */
    /* ------------------------------------------------------------ */

    // 属性路径的父级此刻还不存在（文档刚开始，页面脚本还没跑）时，不放弃：在缺失的那一级上挂一个一次性的赋值监听，
    // 页面自己把它建出来的瞬间再往下走，到最后一级才执行 fn(obj, name)。uBO 的 set-constant / abort-on-property-* 都是这个语义。
    function withTarget(path, fn) {
      var parts = String(path).split('.');
      for (var vi = 0; vi < parts.length; vi++) {
        if (!/^[A-Za-z_$][\w$]*$/.test(parts[vi]) || parts[vi] === '__proto__') return;
      }
      (function step(obj, i) {
        for (; i < parts.length - 1; i++) {
          var next;
          try { next = obj[parts[i]]; } catch (e) { return; }
          if (next === null || next === undefined) {
            var key = parts[i], at = i, held;
            try {
              Object.defineProperty(obj, key, {
                configurable: true,
                enumerable: true,
                get: function () { return held; },
                set: function (v) {
                  held = v;
                  try { Object.defineProperty(obj, key, { value: v, writable: true, configurable: true, enumerable: true }); } catch (e) {}
                  if (v && (typeof v === 'object' || typeof v === 'function')) step(v, at + 1);
                }
              });
            } catch (e) {}
            return;
          }
          obj = next;
        }
        fn(obj, parts[parts.length - 1]);
      })(window, 0);
    }

    function propTarget(path) {
      var parts = path.split('.');
      var obj = window;
      for (var i = 0; i < parts.length - 1; i++) {
        if (!/^[A-Za-z_$][\w$]*$/.test(parts[i])) return null;
        obj = obj[parts[i]];
        if (obj === null || obj === undefined) return null;
      }
      var name = parts[parts.length - 1];
      if (!/^[A-Za-z_$][\w$]*$/.test(name)) return null;
      return { obj: obj, name: name };
    }

    function define(obj, name, getter, setter) {
      try {
        Object.defineProperty(obj, name, {
          configurable: false,
          enumerable: true,
          get: getter,
          set: setter || function () {}
        });
        return true;
      } catch (e) { return false; }
    }

    function constant(v) {
      var s = (v || '').trim();
      if (s === 'true') return true;
      if (s === 'false') return false;
      if (s === 'null') return null;
      if (s === 'undefined') return undefined;
      if (s === 'noopFunc') return function () {};
      if (s === 'trueFunc') return function () { return true; };
      if (s === 'falseFunc') return function () { return false; };
      if (s === 'throwFunc') return function () { throw new Error('Mafari'); };
      if (s === 'yes') return 'yes';
      if (s === 'no') return 'no';
      if (s === "''" || s === '""') return '';
      if (s === 'emptyArr') return [];
      if (s === 'emptyObj') return {};
      if (/^-?\d+(\.\d+)?$/.test(s)) return Number(s);
      return s.replace(/^['"]|['"]$/g, '');
    }

    // 脚本参数匹配：支持普通子串与 /regex/i
    function scriptletMatcher(arg) {
      var u = unpick(arg || '');
      if (u.re) return function (s) { return u.re.test(String(s)); };
      var text = (u.text || '').toLowerCase();
      if (!text) return function () { return false; };
      return function (s) { return String(s).toLowerCase().indexOf(text) !== -1; };
    }

    function anyMatch(list, value) {
      for (var i = 0; i < list.length; i++) {
        try { if (list[i](value)) return true; } catch (e) {}
      }
      return false;
    }

    function prunePath(obj, path) {
      var parts = String(path).split('.');
      var cur = obj;
      for (var pi = 0; pi < parts.length; pi++) if (parts[pi] === '__proto__' || parts[pi] === 'constructor' || parts[pi] === 'prototype') return;
      for (var i = 0; i < parts.length - 1; i++) {
        if (cur === null || cur === undefined) return;
        cur = cur[parts[i]];
      }
      if (cur !== null && cur !== undefined && typeof cur === 'object') {
        try { delete cur[parts[parts.length - 1]]; } catch (e) {}
      }
    }

    function hasPath(obj, path) {
      var parts = String(path).split('.'), cur = obj;
      for (var i = 0; i < parts.length; i++) {
        if (cur === null || cur === undefined || typeof cur !== 'object' || parts[i] === '__proto__') return false;
        if (!(parts[i] in cur)) return false;
        cur = cur[parts[i]];
      }
      return true;
    }

    function runScriptlet(name, args) {
      args = args || [];
      var t;
      if (name === 'abort-on-property-read' || name === 'abort-on-property-write') {
        var isRead = name === 'abort-on-property-read';
        withTarget(args[0] || '', function (obj, pname) {
          if (isRead) {
            define(obj, pname, function () { throw new ReferenceError('Mafari: ' + args[0] + ' is blocked'); });
          } else {
            var v = obj[pname];
            define(obj, pname, function () { return v; }, function () {
              throw new ReferenceError('Mafari: ' + args[0] + ' is blocked');
            });
          }
        });
      } else if (name === 'set-constant') {
        var c = constant(args[1]);
        withTarget(args[0] || '', function (obj, pname) {
          define(obj, pname, function () { return c; });
        });
      } else if (name === 'remove-attr') {
        var attr = args[0] || '';
        if (!attr) return;
        var sel = args[1] || '[' + attr + ']';
        var clean = function () {
          var all;
          try { all = document.querySelectorAll(sel); } catch (e) { return; }
          for (var i = 0; i < all.length; i++) all[i].removeAttribute(attr);
        };
        clean();
        try { new MutationObserver(clean).observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: [attr] }); } catch (e) {}
        document.addEventListener('DOMContentLoaded', clean, true);
      } else if (name === 'prevent-fetch' || name === 'prevent-xhr') {
        var matcher = scriptletMatcher(args[0]);
        if (name === 'prevent-fetch') {
          if (typeof win.fetch !== 'function') return;
          if (!S.fetch) {
            S.fetch = { patterns: [], orig: win.fetch };
            var origFetch = win.fetch;
            win.fetch = cloak(function fetch(input) {
              try {
                var url = typeof input === 'string' ? input : (input && input.url) || String(input);
                if (anyMatch(S.fetch.patterns, url)) {
                  if (typeof Response === 'function') return Promise.resolve(new Response(null, { status: 200, statusText: 'OK' }));
                  return Promise.resolve({ ok: true, status: 200, text: function () { return Promise.resolve(''); }, json: function () { return Promise.resolve(null); } });
                }
              } catch (e) {}
              return S.fetch.orig.apply(this, arguments);
            }, origFetch);
          }
          S.fetch.patterns.push(matcher);
        } else {
          var XHR = win.XMLHttpRequest;
          if (!XHR || !XHR.prototype) return;
          if (!S.xhr) {
            var guard = { patterns: [] };
            S.xhr = guard;
            var origOpen = XHR.prototype.open;
            var origSend = XHR.prototype.send;
            XHR.prototype.open = cloak(function open(method, url) {
              try { xhrUrls.set(this, String(url)); } catch (e) {}
              return origOpen.apply(this, arguments);
            }, origOpen);
            XHR.prototype.send = cloak(function send() {
              var xu = xhrUrls.get(this);
              if (xu && anyMatch(guard.patterns, xu)) {
                // 不真正发包；通知监听器一次空的 load / loadend，避免页面无限等待
                try { this.dispatchEvent(new Event('load')); } catch (e) {}
                try { this.dispatchEvent(new Event('loadend')); } catch (e) {}
                return;
              }
              return origSend.apply(this, arguments);
            }, origSend);
          }
          S.xhr.patterns.push(matcher);
        }
      } else if (name === 'json-prune') {
        if (typeof JSON.parse !== 'function') return;
        var paths = String(args[0] || '').split(/\s+/).filter(function (p) { return p; });
        var needles = String(args[1] || '').split(/\s+/).filter(function (p) { return p; });
        if (!paths.length) return;
        if (!S.json) {
          S.json = { rules: [], orig: JSON.parse };
          var origParse = JSON.parse;
          var pruneAll = function (obj) {
            if (obj === null || typeof obj !== 'object') return obj;
            var rs = S.json.rules;
            for (var ri = 0; ri < rs.length; ri++) {
              try {
                // 第二个参数给了的话，只有对象里确实有这些路径才剪（uBO 语义）
                if (rs[ri].needles.length && !rs[ri].needles.every(function (n) { return hasPath(obj, n); })) continue;
                for (var pi = 0; pi < rs[ri].paths.length; pi++) prunePath(obj, rs[ri].paths[pi]);
              } catch (e) {}
            }
            return obj;
          };
          JSON.parse = cloak(function parse(text) {
            return pruneAll(S.json.orig.apply(JSON, arguments));
          }, origParse);
          // fetch().json() 走的是浏览器内部解析，不经过 JSON.parse：单独包一层，否则现代站点的接口数据剪不到
          try {
            if (typeof win.Response === 'function' && win.Response.prototype && typeof win.Response.prototype.json === 'function') {
              var origJson = win.Response.prototype.json;
              win.Response.prototype.json = cloak(function json() {
                return origJson.apply(this, arguments).then(pruneAll);
              }, origJson);
            }
          } catch (e) {}
        }
        S.json.rules.push({ paths: paths, needles: needles });
      } else if (name === 'addeventlistener-defuser') {
        if (typeof win.EventTarget !== 'function' || !win.EventTarget.prototype) return;
        var rawType = args.length >= 2 ? String(args[0] || '') : '*';
        var pat = scriptletMatcher(args.length >= 2 ? args[1] : args[0]);
        if (!S.aeld) {
          S.aeld = { rules: [], orig: win.EventTarget.prototype.addEventListener };
          var origAel = win.EventTarget.prototype.addEventListener;
          win.EventTarget.prototype.addEventListener = cloak(function addEventListener(type, listener) {
            var src = typeof listener === 'string' ? listener
              : (typeof listener === 'function' ? Function.prototype.toString.call(listener) : '');
            for (var ri = 0; ri < S.aeld.rules.length; ri++) {
              var r = S.aeld.rules[ri];
              if ((r.type === '*' || String(type).toLowerCase() === r.type) && r.match(src)) return;
            }
            return S.aeld.orig.apply(this, arguments);
          }, origAel);
        }
        S.aeld.rules.push({ type: rawType.toLowerCase() || '*', match: pat });
      } else if (name === 'no-settimeout-if' || name === 'no-setinterval-if') {
        var fn = name === 'no-settimeout-if' ? 'setTimeout' : 'setInterval';
        if (typeof win[fn] !== 'function') return;
        if (!S.timers[fn]) {
          S.timers[fn] = { rules: [], orig: win[fn] };
          var origTimer = win[fn];
          win[fn] = cloak(function (callback, delay) {
            try {
              // 回调可能是字符串，也可能是函数：函数按源码匹配（绝大多数页面传的是函数）
              var src = typeof callback === 'function' ? Function.prototype.toString.call(callback) : String(callback);
              var rs = S.timers[fn].rules;
              for (var ti = 0; ti < rs.length; ti++) {
                var r = rs[ti], ok = true;
                if (r.match) ok = r.match(src) !== r.neg;
                if (ok && r.delay !== null) ok = ((parseInt(delay, 10) || 0) === r.delay) !== r.dneg;
                if (ok) return 0;
              }
            } catch (e) {}
            return S.timers[fn].orig.apply(win, arguments);
          }, origTimer);
          try { Object.defineProperty(win[fn], 'name', { value: fn, configurable: true }); } catch (e) {}
        }
        var needle = String(args[0] || ''), neg = needle.charAt(0) === '!';
        if (neg) needle = needle.slice(1);
        var dRaw = args[1] === undefined ? '' : String(args[1]).trim(), dneg = dRaw.charAt(0) === '!';
        if (dneg) dRaw = dRaw.slice(1);
        var dval = /^\d+$/.test(dRaw) ? parseInt(dRaw, 10) : null;
        // 既没有针对源码的关键字也没有延时条件的规则不生效（否则会把所有定时器都吞掉）
        if (!needle && dval === null) return;
        S.timers[fn].rules.push({ match: needle ? scriptletMatcher(needle) : null, neg: neg, delay: dval, dneg: dneg });
      } else if (name === 'abort-current-script' || name === 'abort-current-inline-script') {
        // 属性被「当前正在执行的脚本」读 / 写时抛错中断它（可用关键字限定哪个脚本）；别的脚本、事件回调不受影响
        var inlineOnly = name === 'abort-current-inline-script';
        var acsNeedle = args[1] ? scriptletMatcher(args[1]) : null;
        var acsCheck = function () {
          var cs = document.currentScript;
          if (!cs || cs.tagName !== 'SCRIPT') return;
          if (inlineOnly && cs.src) return;
          if (acsNeedle && !acsNeedle(cs.src ? cs.src : (cs.textContent || ''))) return;
          throw new ReferenceError('Mafari: ' + args[0] + ' is blocked');
        };
        withTarget(args[0] || '', function (obj, pname) {
          var desc;
          try { desc = Object.getOwnPropertyDescriptor(obj, pname); } catch (e) { desc = undefined; }
          var cur;
          try { cur = obj[pname]; } catch (e) { cur = undefined; }
          try {
            Object.defineProperty(obj, pname, {
              configurable: true,
              enumerable: desc ? desc.enumerable : true,
              get: function () { acsCheck(); return desc && desc.get ? desc.get.call(this) : cur; },
              set: function (v) { acsCheck(); if (desc && desc.set) desc.set.call(this, v); else cur = v; }
            });
          } catch (e) {}
        });
      } else if (name === 'window-open-defuser') {
        if (typeof win.open !== 'function') return;
        var woNeedle = String(args[0] || ''), woNeg = woNeedle.charAt(0) === '!';
        if (woNeg) woNeedle = woNeedle.slice(1);
        if (/^\d+$/.test(woNeedle)) woNeedle = '';
        var woMatch = woNeedle ? scriptletMatcher(woNeedle) : null;
        if (!S.wopen) {
          S.wopen = { rules: [], orig: win.open };
          var origOpen2 = win.open;
          win.open = cloak(function open(url) {
            try {
              var u = String(url === undefined || url === null ? '' : url), rs = S.wopen.rules;
              for (var wi = 0; wi < rs.length; wi++) {
                if (!rs[wi].match || rs[wi].match(u) !== rs[wi].neg) return null;
              }
            } catch (e) {}
            return S.wopen.orig.apply(this, arguments);
          }, origOpen2);
        }
        S.wopen.rules.push({ match: woMatch, neg: woNeg });
      } else if (name === 'remove-class') {
        var cls = args[0] || '';
        if (!cls) return;
        var sel2 = args[1] || '';
        var clean2 = function () {
          var all;
          try { all = document.querySelectorAll(sel2 ? sel2 + '.' + cls : '.' + cls); } catch (e) { return; }
          for (var i = 0; i < all.length; i++) all[i].classList.remove(cls);
        };
        clean2();
        try { new MutationObserver(clean2).observe(document, { childList: true, subtree: true }); } catch (e) {}
        document.addEventListener('DOMContentLoaded', clean2, true);
      }
    }

    var waitTries = 0;
    function applyPayload(data) {
      // 原生规则还在编译（冷启动首个页面）：隔一会儿重新来取，最多 6 次
      if (data === '!wait') {
        if (waitTries++ < 6 && typeof bridge.postMessage === 'function') {
          setTimeout(function () { try { bridge.postMessage(topHost); } catch (e) {} }, 400 * waitTries);
        }
        return;
      }
      var css = '', ext = null, sc = null;
      if (typeof data === 'string') {
        if (data.charAt(0) === '{') {
          try { data = JSON.parse(data); } catch (e) { data = null; }
        } else {
          css = data;
        }
      }
      if (data && typeof data === 'object') {
        css = data.css || '';
        ext = data.ext || null;
        sc = data.sc || null;
      }
      if (css) applyCss(css);
      if (ext && ext.length) applyExt(ext);
      if (sc && sc.length) {
        for (var i = 0; i < sc.length; i++) {
          try { runScriptlet(sc[i][0], sc[i][1]); } catch (e) {}
        }
      }
    }

    if (typeof bridge.postMessage === 'function') {
      // 主路径：WebMessageListener。本框架的 host 由原生按来源判定，这里只带顶层站点；规则异步回来
      bridge.onmessage = function (e) {
        if (e && typeof e.data === 'string') applyPayload(e.data);
      };
      bridge.postMessage(topHost);
    } else if (typeof bridge.css === 'function') {
      // 降级路径：系统 WebView 不支持 WebMessageListener 时的同步桥
      var out = '';
      try { out = bridge.css(host, topHost); } catch (e) { return; }
      applyPayload(out);
    }
  } catch (e) {}
})();
