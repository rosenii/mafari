/*
 * Copyright © 2026 rosenii. All rights reserved.
 * 未经版权所有者书面许可，不得复制、修改或分发。
 */

/*
 * Mafari Fingerprint Protection Engine 3.1
 *
 * 架构：origin-scoped document-start 注入 + 原生内联配置（详见 docs/FINGERPRINT.md）。
 *
 * 原生侧（FingerprintInjector）为每个允许注入的 origin 单独生成一份脚本：把本文件末尾的
 * 配置占位符替换成该 origin 自己的 {mask, seed, origin}，再用
 * WebViewCompat.addDocumentStartJavaScript(view, script, setOf(origin)) 注册。
 * 来源匹配由 WebView 框架在注入前完成；配置只存在于该脚本的闭包参数里，
 * 页面既不能询问「我是谁、该用什么配置」，也无法通过伪造 host / topHost 枚举其他站点的配置。
 *
 * 配置对象：
 *   mask  1 = Canvas   2 = WebGL   4 = Audio   8 = Fonts
 *   seed  32 位无符号整数，由原生侧按「会话密钥 + 可注册域名」派生
 *   rules / embedders  见下文「来源校验」
 *
 * 降级路径（WebView 不支持 DOCUMENT_START_SCRIPT）：占位符保持为 null，脚本改为调用
 * 无参的 MafariFp.fp()（仅降级时才安装该桥）。原生侧只返回「它自己维护的顶层 origin」的配置，
 * 脚本再核对返回的 origin 与 self.origin 一致后才使用。该路径只保护主框架 / 同源 iframe，
 * 且无法在页面第一个脚本之前就位，也无法对页面隐藏 seed，见文档中的安全边界。
 *
 * 来源校验（rules / embedders）：
 *   rules      注册时的来源规则集合，形如 "https://a.com" 或 "https://*.a.com"（通配符只能是前导 "*."，
 *              且不匹配裸域，裸域须单独写一条）。self.origin 必须命中其中一条，否则整段脚本不执行。
 *   embedders  允许嵌入本 frame 的跨源祖先规则（同样的规则语法），由原生按「预注册的嵌入方清单」内联；
 *              没有清单的 origin 此项为空。
 *
 * 祖先链判定：location.ancestorOrigins（浏览器提供，页面无法改写）里的每一个祖先，必须
 * 等于自身 origin、或命中自己的 rules（同站点跨子域）、或命中 embedders，否则直接退出。
 * 所以：集合外的跨源 iframe、以及「被未登记的站点嵌入」的已登记 origin，一律不保护（fail-open，这是有意的）。
 *
 * 3.1 相对 3.0 的加固（详见 docs/FINGERPRINT.md §10）：
 *   1. 原语固化：Reflect / WeakMap / Math / Object / 画布与 ImageData 的访问器等，在 document-start 一次取走，
 *      之后只用固化的引用调用。页面改写 Reflect.apply / WeakMap.prototype.get / HTMLCanvasElement.prototype.width
 *      之类的全局原语，既不能绕过扰动，也不能让 toString 伪装失效。
 *   2. 同源「新领域」补丁：页面用 iframe.contentWindow / contentDocument / window.open 拿到一个全新的同源
 *      JS 领域，再从里面取一份没被 hook 的 HTMLCanvasElement.prototype（经典绕过）。这些入口现在会在返回前，
 *      对同源且尚未处理的领域补上同一套 hook；iframe 的 load 事件（捕获阶段）再补一次，覆盖导航后换了领域的情况。
 *   3. 音频：OfflineAudioContext 的渲染结果（指纹最常用的 startRendering → getChannelData 路径）现在会在
 *      第一次读出时被一次性扰动；copyFromChannel 与它保持一致。实时播放用的 AudioBuffer 不受影响。
 *   4. TextMetrics：不再返回 Proxy（Proxy 过不了 structuredClone / postMessage，本身就是识别特征），
 *      改为 hook TextMetrics.prototype 的数值访问器。
 *   5. 跨领域类型判断：不再用 instanceof Uint8Array 之类，改用 %TypedArray%.prototype[@@toStringTag] 的固化 getter。
 *
 * 本脚本不声称覆盖 Worker、WebGL2 PBO、所有 CSS 字体探测或 window[n] 索引取得的 iframe 窗口。
 */
(function (CFG) {
  'use strict';

  try {
    /* ---------------- 原语固化：此后只用这些引用 ---------------- */

    var R_apply = Reflect.apply;
    var R_get = Reflect.get;
    var R_construct = Reflect.construct;
    var O_defineProperty = Object.defineProperty;
    var O_gopd = Object.getOwnPropertyDescriptor;
    var O_getProto = Object.getPrototypeOf;
    var O_create = Object.create;
    var _Proxy = Proxy;
    var _WeakMap = WeakMap;
    var _WeakSet = WeakSet;
    var _Promise = Promise;
    var _Number = Number;
    var _String = String;
    var _isFinite = Number.isFinite;
    var _imul = Math.imul;
    var _max = Math.max;
    var _min = Math.min;
    var _trunc = Math.trunc;
    var _ceil = Math.ceil;
    var _isView = ArrayBuffer.isView;
    var _DOMException = DOMException;
    var _RegExpTest = RegExp.prototype.test;
    var S_replace = String.prototype.replace;
    var S_trim = String.prototype.trim;
    var S_lower = String.prototype.toLowerCase;
    var S_charCodeAt = String.prototype.charCodeAt;
    var A_push = Array.prototype.push;
    var A_some = Array.prototype.some;
    var _then = Promise.prototype.then;
    var _reject = Promise.reject;
    var nativeToString = Function.prototype.toString;
    var addEL = EventTarget.prototype.addEventListener;

    var wmGet = _WeakMap.prototype.get;
    var wmSet = _WeakMap.prototype.set;
    var wmHas = _WeakMap.prototype.has;
    var wsAdd = _WeakSet.prototype.add;
    var wsHas = _WeakSet.prototype.has;

    function mget(m, k) { return R_apply(wmGet, m, [k]); }
    function mset(m, k, v) { R_apply(wmSet, m, [k, v]); }
    function mhas(m, k) { return R_apply(wmHas, m, [k]); }
    function sadd(s, k) { R_apply(wsAdd, s, [k]); }
    function shas(s, k) { return R_apply(wsHas, s, [k]); }

    // %TypedArray% 的 length / @@toStringTag 访问器：页面改写 Uint8ClampedArray.prototype.length 无效
    var TA_PROTO = O_getProto(Uint8Array.prototype);
    var taLenGet = (O_gopd(TA_PROTO, 'length') || {}).get;
    var taTagGet = (O_gopd(TA_PROTO, Symbol.toStringTag) || {}).get;
    function taLen(a) { return R_apply(taLenGet, a, []); }
    function taTag(a) { try { return R_apply(taTagGet, a, []); } catch (_) { return undefined; } }

    var OWN = '';
    try { OWN = _String(self.origin); } catch (_) {}
    if (!OWN || OWN === 'null') return;

    // 来源规则匹配：规则只有两种形态，scheme://host[:port] 与 scheme://*.host[:port]。
    function matchRule(rule, origin) {
      if (typeof rule !== 'string' || typeof origin !== 'string') return false;
      var ri = rule.indexOf('://');
      var oi = origin.indexOf('://');
      if (ri < 1 || oi < 1) return false;
      if (rule.slice(0, ri) !== origin.slice(0, oi)) return false;
      var rh = rule.slice(ri + 3);
      var oh = origin.slice(oi + 3);
      if (rh.indexOf('*.') === 0) {
        var suffix = rh.slice(1); // ".host[:port]"
        return oh.length > suffix.length && oh.slice(oh.length - suffix.length) === suffix;
      }
      return rh === oh;
    }

    function matchAny(list, origin) {
      if (!list || typeof list.length !== 'number') return false;
      for (var i = 0; i < list.length; i++) {
        if (matchRule(list[i], origin)) return true;
      }
      return false;
    }

    var RULES = CFG ? CFG.rules : null;
    var EMBEDDERS = CFG ? CFG.embedders : null;

    // 主路径：self.origin 必须命中注册规则。
    if (CFG && !matchAny(RULES, OWN)) return;

    // 祖先链：每个祖先都得是自己人（同源 / 同规则集 / 预注册的嵌入方），否则不保护。
    // 降级路径（无 CFG）没有规则可用，只接受同源祖先。
    try {
      var ancestors = location.ancestorOrigins;
      if (ancestors) {
        for (var ai = 0; ai < ancestors.length; ai++) {
          var anc = ancestors[ai];
          if (anc === OWN) continue;
          if (CFG && (matchAny(RULES, anc) || matchAny(EMBEDDERS, anc))) continue;
          return;
        }
      } else if (window.top !== window) {
        return;
      }
    } catch (_) { return; }

    var MASK = 0;
    var SEED = 0;

    if (CFG) {
      // 主路径：原生内联的配置（来源已在上面校验）。
      MASK = _Number(CFG.mask) | 0;
      SEED = _Number(CFG.seed) >>> 0;
    } else {
      // 降级路径：无参桥 + 原生维护的顶层 origin。
      var bridge = window.MafariFp;
      if (!bridge || typeof bridge.fp !== 'function') return;
      var raw = '';
      try { raw = _String(bridge.fp()); } catch (_) { return; }
      try { delete window.MafariFp; } catch (_) {}
      var parts = raw.split('|');
      if (parts.length < 3 || parts.slice(2).join('|') !== OWN) return;
      MASK = Number.parseInt(parts[0], 10) | 0;
      SEED = Number.parseInt(parts[1], 10) >>> 0;

      // 降级注入可能被执行多次（onPageStarted 等），需要幂等；主路径由原生按 origin 去重，不留标记。
      if (window.__mafariFp3) return;
      try {
        O_defineProperty(window, '__mafariFp3', {
          value: 1, configurable: false, enumerable: false, writable: false
        });
      } catch (_) { return; }
    }

    MASK = MASK & 15;
    if (!MASK) return;

    // 低频统计：只累计「被处理的读取次数」，在页面隐藏 / 卸载时上报一次。
    // 页面里没有任何原生对象（不再有 MafariTrusted）：计数经 document-start 就取走的 console.log 单向交给原生，
    // 原生按「每个进程随机的口令」认出这条消息并吞掉；页面之后改写 console 既看不到也拦不住。
    // 口令只存在于本脚本的闭包里；伪造它的页面最多只能影响展示用的计数。降级 / 口令缺失时是 no-op。
    var reads = 0;
    var post = null;
    try {
      var REPORT = '/*@MAFARI_FP_TOKEN@*/';
      if (REPORT && REPORT.indexOf('@') < 0 && window.top === window && typeof console === 'object' &&
          typeof console.log === 'function') {
        var nativeLog = console.log.bind(console);
        post = function (n) { nativeLog(REPORT + ':' + n); };
      }
    } catch (_) {}

    function noteRead() { reads++; }

    function flushStats() {
      if (!post || !reads) return;
      var n = reads;
      reads = 0;
      try { post(n); } catch (_) {}
    }

    if (post) {
      try {
        R_apply(addEL, window, ['pagehide', flushStats]);
        R_apply(addEL, document, ['visibilitychange', function () {
          if (document.visibilityState === 'hidden') flushStats();
        }]);
      } catch (_) {}
    }

    var CANVAS = 1;
    var WEBGL = 2;
    var AUDIO = 4;
    var FONTS = 8;
    var MAX_PIXELS = 4000000;

    // proxy / 包装函数 → 它冒充的原生 toString 文本（所有领域共用）
    var fakeSrc = new _WeakMap();

    function mix32(x) {
      x = _imul(x ^ (x >>> 16), 0x7feb352d);
      x = _imul(x ^ (x >>> 15), 0x846ca68b);
      return (x ^ (x >>> 16)) >>> 0;
    }

    function hashString(str, initial) {
      var h = (initial === undefined ? SEED : initial) >>> 0;
      for (var i = 0; i < str.length; i++) {
        h ^= R_apply(S_charCodeAt, str, [i]);
        h = _imul(h, 16777619);
      }
      return mix32(h);
    }

    // 不使用 Math.random：同一 frame / 站点 / API 输出保持确定性。
    var labelHashes = O_create(null);
    function labelHash(label) {
      var h = labelHashes[label];
      if (h === undefined) {
        h = hashString(_String(label), SEED ^ 0x9e3779b9);
        labelHashes[label] = h;
      }
      return h;
    }
    function keyedValue(label, a, b, c) {
      var h = labelHash(label);
      h = mix32(h ^ (a >>> 0));
      h = mix32(h ^ (b >>> 0));
      h = mix32(h ^ (c >>> 0));
      return h;
    }

    // 循环里只剩一次 mix32：标签、声道、长度这些循环不变量在循环外先混好
    function noiseBase(label, a, b) {
      return mix32(mix32(labelHash(label) ^ (a >>> 0)) ^ (b >>> 0));
    }
    function noiseAt(base, i) {
      return mix32(base ^ (i >>> 0)) / 4294967296;
    }

    function wrap(orig, impl) {
      var proxy = new _Proxy(orig, {
        apply: function (target, thisArg, args) {
          return R_apply(impl, thisArg, args);
        }
      });
      try { mset(fakeSrc, proxy, R_apply(nativeToString, orig, [])); } catch (_) {}
      return proxy;
    }

    function hook(obj, name, make) {
      try {
        if (!obj) return;
        var d = O_gopd(obj, name);
        if (!d || typeof d.value !== 'function') return;
        d.value = wrap(d.value, make(d.value));
        O_defineProperty(obj, name, d);
      } catch (_) {}
    }

    function hookGetter(obj, name, make) {
      try {
        if (!obj) return;
        var d = O_gopd(obj, name);
        if (!d || typeof d.get !== 'function') return;
        d.get = wrap(d.get, make(d.get));
        O_defineProperty(obj, name, d);
      } catch (_) {}
    }

    function patchToString(W) {
      try {
        var proto = W.Function.prototype;
        var original = proto.toString;
        var proxy = new _Proxy(original, {
          apply: function (target, thisArg, args) {
            var source;
            try {
              if (thisArg && (typeof thisArg === 'function' ||
                              typeof thisArg === 'object')) {
                source = mget(fakeSrc, thisArg);
              }
            } catch (_) {}
            return source !== undefined
              ? source
              : R_apply(target, thisArg, args);
          }
        });
        mset(fakeSrc, proxy, R_apply(nativeToString, original, []));
        var d = O_gopd(proto, 'toString');
        if (d) {
          d.value = proxy;
          O_defineProperty(proto, 'toString', d);
        }
      } catch (_) {}
    }

    /* ---------------- 像素扰动（与领域无关，所有领域共用） ---------------- */

    var canvasIds = new _WeakMap();
    var nextCanvasId = 1;

    function canvasId(canvas) {
      var id = mget(canvasIds, canvas);
      if (!id) {
        id = nextCanvasId++;
        mset(canvasIds, canvas, id);
      }
      return id;
    }

    // 轻量、确定性、内容相关的像素扰动。不会修改原始画布，只修改读回副本。
    function perturbPixels(data, width, height, originX, originY, id, label, changedIndexes) {
      if (!data) return false;
      var count = width * height;
      var len = taLen(data);
      if (width <= 0 || height <= 0 ||
          count < 64 || count > MAX_PIXELS ||
          len < count * 4) return false;

      var changed = false;
      for (var i = 0; i < count; i++) {
        var offset = i * 4;
        var alpha = data[offset + 3];
        if (alpha === 0) continue;

        var x = (originX + (i % width)) | 0;
        var y = (originY + ((i / width) | 0)) | 0;

        // 将像素原值纳入输入，避免不同图像共享完全相同的噪声图。
        var color = (data[offset] |
                    (data[offset + 1] << 8) |
                    (data[offset + 2] << 16) |
                    (alpha << 24)) >>> 0;

        var h = keyedValue(label, id ^ x, y, color);
        // 约 1/128 像素修改一个 RGB 通道，幅度最多 1。
        if ((h & 127) !== 0) continue;

        var channel = offset + ((h >>> 7) % 3);
        var value = data[channel];
        if (value === 0) data[channel] = 1;
        else if (value === 255) data[channel] = 254;
        else data[channel] = (h & 0x100) ? value - 1 : value + 1;

        changed = true;
        if (changedIndexes) R_apply(A_push, changedIndexes, [i]);
      }
      return changed;
    }

    var htmlCanvasType = new _WeakMap();
    var offscreenType = new _WeakMap();

    function isWebGLType(type) {
      return R_apply(_RegExpTest, /webgl|experimental/i, [_String(type || '')]);
    }

    function shouldProtectCanvas(type) {
      return isWebGLType(type) ? !!(MASK & WEBGL) : !!(MASK & CANVAS);
    }

    function copyNoisyCanvas(source, width, height, create2DContext,
                             getImageData, putImageData, drawImage,
                             makeImageData, imgData, id, label) {
      var ctx = create2DContext();
      if (!ctx) return null;

      R_apply(drawImage, ctx, [source, 0, 0]);
      var image = R_apply(getImageData, ctx, [0, 0, width, height]);
      var pixels = imgData(image);
      var changed = [];

      if (!perturbPixels(pixels, width, height, 0, 0, id, label, changed)) return null;

      // 仅写回变更像素，避免整幅透明图像进行预乘 / 反预乘往返。
      for (var k = 0; k < changed.length; k++) {
        var index = changed[k];
        var off = index * 4;
        var x = index % width;
        var y = (index / width) | 0;
        var one = makeImageData();
        var oneData = imgData(one);
        oneData[0] = pixels[off];
        oneData[1] = pixels[off + 1];
        oneData[2] = pixels[off + 2];
        oneData[3] = pixels[off + 3];
        R_apply(putImageData, ctx, [one, x, y]);
      }

      return ctx.canvas || null;
    }

    /* ---------------- 音频：离线渲染结果的一次性扰动 ---------------- */

    var offlineBuffers = new _WeakSet();   // 来自 OfflineAudioContext 的 AudioBuffer
    var noisedChannels = new _WeakMap();   // AudioBuffer → { 声道号: 1 }（已扰动，保证只扰动一次）

    function markOffline(buf) {
      try { if (buf && typeof buf === 'object') sadd(offlineBuffers, buf); } catch (_) {}
    }

    // 扰动「内部声道数据」只对离线渲染结果做：它是一次性产物，不影响实时播放。
    function ensureNoised(buffer, channel, getChannelData) {
      var done = mget(noisedChannels, buffer);
      if (!done) { done = O_create(null); mset(noisedChannels, buffer, done); }
      var c = channel | 0;
      if (done[c]) return;
      done[c] = 1;
      var arr = R_apply(getChannelData, buffer, [c]);
      var n = taLen(arr);
      var stride = n > MAX_PIXELS ? 8 : 1;
      var base = noiseBase('audio-offline', c, n);
      for (var i = 0; i < n; i += stride) {
        var v = arr[i];
        if (!_isFinite(v) || v === 0) continue;
        arr[i] = v + (noiseAt(base, i) - 0.5) * 2e-7;
      }
      noteRead();
    }

    /* ---------------- 单个 JS 领域（window）的 hook ---------------- */

    var patchedRealms = new _WeakSet();

    function patchRealm(W) {
      var realmKey = W.Function.prototype;
      if (shas(patchedRealms, realmKey)) return;
      sadd(patchedRealms, realmKey);

      var doc = W.document;
      var docCreate = W.Document && W.Document.prototype.createElement;
      var IDCtor = W.ImageData;
      var OCCtor = W.OffscreenCanvas;

      function idGetter(name) {
        var d = W.ImageData && O_gopd(W.ImageData.prototype, name);
        return d && d.get;
      }
      var idDataGet = idGetter('data');
      var idWidthGet = idGetter('width');
      var idHeightGet = idGetter('height');
      function imgData(img) { return R_apply(idDataGet, img, []); }
      function imgW(img) { return R_apply(idWidthGet, img, []); }
      function imgH(img) { return R_apply(idHeightGet, img, []); }

      var CP = W.HTMLCanvasElement && W.HTMLCanvasElement.prototype;
      var C2 = W.CanvasRenderingContext2D && W.CanvasRenderingContext2D.prototype;

      function accessor(proto, name) {
        var d = proto && O_gopd(proto, name);
        return d || {};
      }
      var cWidth = accessor(CP, 'width');
      var cHeight = accessor(CP, 'height');
      function cw(c) { return R_apply(cWidth.get, c, []); }
      function ch(c) { return R_apply(cHeight.get, c, []); }

      var ocWidth = accessor(W.OffscreenCanvas && W.OffscreenCanvas.prototype, 'width');
      var ocHeight = accessor(W.OffscreenCanvas && W.OffscreenCanvas.prototype, 'height');

      /* ---- HTMLCanvasElement ---- */

      if (CP && C2 && cWidth.get && cHeight.get && idDataGet && (MASK & (CANVAS | WEBGL))) {
        var origGetContext = CP.getContext;
        var origGetImageData = C2.getImageData;
        var origPutImageData = C2.putImageData;
        var origDrawImage = C2.drawImage;

        hook(CP, 'getContext', function (orig) {
          return function getContext(type) {
            var result = R_apply(orig, this, arguments);
            if (result && !mhas(htmlCanvasType, this)) {
              mset(htmlCanvasType, this, _String(type || '2d'));
            }
            return result;
          };
        });

        if (MASK & CANVAS) {
          hook(C2, 'getImageData', function (orig) {
            return function getImageData(sx, sy, sw, sh) {
              // 四个参数各只求值一次，原生调用也用同一份数值，保证扰动坐标与真实读取区域一致
              var nsx = _Number(sx), nsy = _Number(sy), nsw = _Number(sw), nsh = _Number(sh);
              var image = R_apply(orig, this, arguments.length >= 4 ? [nsx, nsy, nsw, nsh, arguments[4]] : arguments);
              try {
                var x = nsx || 0;
                var y = nsy || 0;
                if (nsw < 0) x += nsw;
                if (nsh < 0) y += nsh;
                var cv = null;
                try { cv = this.canvas; } catch (_) {}
                perturbPixels(
                  imgData(image), imgW(image), imgH(image),
                  _trunc(x), _trunc(y),
                  canvasId(cv || this), 'canvas-pixels'
                );
                noteRead();
              } catch (_) {}
              return image;
            };
          });
        }

        var canvasExporter = function (methodName) {
          hook(CP, methodName, function (orig) {
            return function () {
              try {
                var width = cw(this);
                var height = ch(this);
                var type = mget(htmlCanvasType, this) || '2d';

                if (width > 0 && height > 0 &&
                    width * height <= MAX_PIXELS &&
                    shouldProtectCanvas(type)) {
                  var id = canvasId(this);
                  var noisy = copyNoisyCanvas(
                    this, width, height,
                    function () {
                      var temp = R_apply(docCreate, doc, ['canvas']);
                      R_apply(cWidth.set, temp, [width]);
                      R_apply(cHeight.set, temp, [height]);
                      return R_apply(origGetContext, temp, ['2d']);
                    },
                    origGetImageData, origPutImageData, origDrawImage,
                    function () { return new IDCtor(1, 1); },
                    imgData,
                    id, 'canvas-pixels'
                  );
                  if (noisy) { noteRead(); return R_apply(orig, noisy, arguments); }
                }
              } catch (_) {
                // 保留原生异常行为，例如 tainted canvas 的 SecurityError。
              }
              return R_apply(orig, this, arguments);
            };
          });
        };

        canvasExporter('toDataURL');
        canvasExporter('toBlob');
      }

      /* ---- OffscreenCanvas ---- */

      var OCP = W.OffscreenCanvas && W.OffscreenCanvas.prototype;
      var OC2 = W.OffscreenCanvasRenderingContext2D && W.OffscreenCanvasRenderingContext2D.prototype;

      if (OCP && OCCtor && idDataGet && ocWidth.get && ocHeight.get && (MASK & (CANVAS | WEBGL))) {
        var origOffscreenGetContext = OCP.getContext;
        // convertToBlob 的副本绘制要用未被 hook 的原始方法（下面会替换 getImageData）
        var origOCGetImageData = OC2 && OC2.getImageData;
        var origOCPutImageData = OC2 && OC2.putImageData;
        var origOCDrawImage = OC2 && OC2.drawImage;
        hook(OCP, 'getContext', function (orig) {
          return function getContext(type) {
            var result = R_apply(orig, this, arguments);
            if (result && !mhas(offscreenType, this)) {
              mset(offscreenType, this, _String(type || '2d'));
            }
            return result;
          };
        });

        if (OC2 && (MASK & CANVAS)) {
          hook(OC2, 'getImageData', function (orig) {
            return function getImageData(sx, sy, sw, sh) {
              // 四个参数各只求值一次，原生调用也用同一份数值，保证扰动坐标与真实读取区域一致
              var nsx = _Number(sx), nsy = _Number(sy), nsw = _Number(sw), nsh = _Number(sh);
              var image = R_apply(orig, this, arguments.length >= 4 ? [nsx, nsy, nsw, nsh, arguments[4]] : arguments);
              try {
                var x = nsx || 0;
                var y = nsy || 0;
                if (nsw < 0) x += nsw;
                if (nsh < 0) y += nsh;
                var cv = null;
                try { cv = this.canvas; } catch (_) {}
                perturbPixels(
                  imgData(image), imgW(image), imgH(image),
                  _trunc(x), _trunc(y),
                  canvasId(cv || this), 'offscreen-pixels'
                );
                noteRead();
              } catch (_) {}
              return image;
            };
          });
        }

        if (OC2 && origOCGetImageData && origOCPutImageData && origOCDrawImage) {
          hook(OCP, 'convertToBlob', function (orig) {
            return function convertToBlob() {
              try {
                var width = R_apply(ocWidth.get, this, []);
                var height = R_apply(ocHeight.get, this, []);
                var type = mget(offscreenType, this) || '2d';

                if (width > 0 && height > 0 &&
                    width * height <= MAX_PIXELS &&
                    shouldProtectCanvas(type)) {
                  var source = this;
                  var id = canvasId(source);
                  var noisy = copyNoisyCanvas(
                    source, width, height,
                    function () { return new OCCtor(width, height).getContext('2d'); },
                    function (x, y, w, h) { return R_apply(origOCGetImageData, this, [x, y, w, h]); },
                    function (image, x, y) { return R_apply(origOCPutImageData, this, [image, x, y]); },
                    function (src, x, y) { return R_apply(origOCDrawImage, this, [src, x, y]); },
                    function () { return new IDCtor(1, 1); },
                    imgData,
                    id, 'offscreen-pixels'
                  );
                  if (noisy) { noteRead(); return R_apply(orig, noisy, arguments); }
                }
              } catch (_) {}
              return R_apply(orig, this, arguments);
            };
          });
        }
      }

      /* ---- WebGL readPixels ---- */

      var patchWebGL = function (name) {
        var P = W[name] && W[name].prototype;
        if (!P) return;
        var origGetParameter = P.getParameter;
        var canvasGet = (O_gopd(P, 'canvas') || {}).get;

        hook(P, 'readPixels', function (orig) {
          return function readPixels(x, y, width, height,
                                     format, type, pixels, dstOffset) {
            var result = R_apply(orig, this, arguments);

            try {
              // 仅处理可直接访问的 RGBA / UNSIGNED_BYTE TypedArray。
              // WebGL2 的 PBO（pixels 为数值偏移）需配合 getBufferSubData 单独处理。
              if (format !== 0x1908 || type !== 0x1401 ||
                  !pixels || typeof pixels === 'number' ||
                  !_isView(pixels) ||
                  width <= 0 || height <= 0 ||
                  width * height > MAX_PIXELS) return result;

              var gl = this;
              var offset = _Number(dstOffset) || 0;
              var rowLength = width;
              var skipRows = 0;
              var skipPixels = 0;
              var alignment = 4;

              if (typeof gl.PACK_ROW_LENGTH === 'number') {
                rowLength = R_apply(origGetParameter, gl, [gl.PACK_ROW_LENGTH]) || width;
                skipRows = R_apply(origGetParameter, gl, [gl.PACK_SKIP_ROWS]) || 0;
                skipPixels = R_apply(origGetParameter, gl, [gl.PACK_SKIP_PIXELS]) || 0;
                alignment = R_apply(origGetParameter, gl, [gl.PACK_ALIGNMENT]) || 4;
              }

              var rowBytes = rowLength * 4;
              var stride = _ceil(rowBytes / alignment) * alignment;
              var start = offset + skipRows * stride + skipPixels * 4;
              var required = start + (height - 1) * stride + width * 4;

              if (required > taLen(pixels)) return result;

              var cv = canvasGet ? R_apply(canvasGet, gl, []) : gl;
              var id = canvasId(cv || gl);
              for (var row = 0; row < height; row++) {
                var rowStart = start + row * stride;
                var rowView = R_apply(pixels.subarray, pixels, [rowStart, rowStart + width * 4]);
                perturbPixels(
                  rowView, width, 1, x, y + row, id, 'webgl-read'
                );
              }
              noteRead();
            } catch (_) {}
            return result;
          };
        });
      };

      if (MASK & WEBGL) {
        patchWebGL('WebGLRenderingContext');
        patchWebGL('WebGL2RenderingContext');
      }

      /* ---- Audio ---- */

      if (MASK & AUDIO) {
        var ABP = W.AudioBuffer && W.AudioBuffer.prototype;
        var origGetChannelData = ABP && ABP.getChannelData;

        if (ABP && origGetChannelData) {
          // 实时播放用的 AudioBuffer：getChannelData 返回内部数据，改它会影响播放，所以不动。
          // 离线渲染结果（OfflineAudioContext）是一次性产物：第一次读出时扰动一次，之后读到的是同一份。
          hook(ABP, 'getChannelData', function (orig) {
            return function getChannelData(channel) {
              // 参数只求值一次：页面传带 valueOf 的对象，两次读到不同值也对不上
              var c = _Number(channel);
              try {
                if (shas(offlineBuffers, this)) ensureNoised(this, c, orig);
              } catch (_) {}
              return R_apply(orig, this, arguments.length ? [c] : arguments);
            };
          });

          hook(ABP, 'copyFromChannel', function (orig) {
            return function copyFromChannel(destination, channelNumber, bufferOffset) {
              var channel = _Number(channelNumber);
              var start = _Number(bufferOffset) || 0;
              var args = [destination, channel, start];
              try {
                // 离线结果：先把内部数据扰动好，再原样复制，保证与 getChannelData 读到的一致
                if (shas(offlineBuffers, this)) {
                  ensureNoised(this, channel, origGetChannelData);
                  return R_apply(orig, this, args);
                }
              } catch (_) {}
              var result = R_apply(orig, this, args);
              try {
                if (destination && taLen(destination) <= MAX_PIXELS) {
                  var len = taLen(destination);
                  var base = noiseBase('audio-copy', channel || 0, 0);
                  for (var i = 0; i < len; i += 4) {
                    var v = destination[i];
                    if (!_isFinite(v) || v === 0) continue;
                    destination[i] = v + (noiseAt(base, start + i) - 0.5) * 2e-7;
                  }
                  noteRead();
                }
              } catch (_) {}
              return result;
            };
          });
        }

        // OfflineAudioContext：构造完成立刻挂一个捕获阶段的 complete 监听（先于页面的 oncomplete / 监听器），
        // 并在 startRendering 的 Promise 上也标记一次。两条路径都在页面拿到结果之前把 buffer 记为「离线」。
        var offlineSeen = [];  // [原构造器, 它的 Proxy]：webkitOfflineAudioContext 是别名时，两个名字必须仍然全等
        var patchOffline = function (name) {
          try {
            var Orig = W[name];
            if (!Orig) return;
            var Prox = null;
            for (var si = 0; si < offlineSeen.length; si++) {
              if (offlineSeen[si][0] === Orig) { Prox = offlineSeen[si][1]; break; }
            }
            var fresh = !Prox;
            if (fresh) {
              Prox = new _Proxy(Orig, {
                construct: function (target, args, newTarget) {
                  var ctx = R_construct(target, args, newTarget);
                  try {
                    R_apply(W.EventTarget.prototype.addEventListener, ctx, ['complete', function (ev) {
                      try { markOffline(ev && ev.renderedBuffer); } catch (_) {}
                    }, true]);
                  } catch (_) {}
                  return ctx;
                }
              });
              R_apply(A_push, offlineSeen, [[Orig, Prox]]);
              mset(fakeSrc, Prox, R_apply(nativeToString, Orig, []));
              try {
                O_defineProperty(Orig.prototype, 'constructor', {
                  value: Prox, configurable: true, writable: true
                });
              } catch (_) {}
              hook(Orig.prototype, 'startRendering', function (orig) {
                return function startRendering() {
                  var p = R_apply(orig, this, arguments);
                  try {
                    if (p && typeof p.then === 'function') {
                      return R_apply(_then, p, [function (buf) { markOffline(buf); return buf; }]);
                    }
                  } catch (_) {}
                  return p;
                };
              });
            }
            var d = O_gopd(W, name);
            if (d && d.configurable) {
              d.value = Prox;
              O_defineProperty(W, name, d);
            }
          } catch (_) {}
        };
        patchOffline('OfflineAudioContext');
        patchOffline('webkitOfflineAudioContext');

        var AN = W.AnalyserNode && W.AnalyserNode.prototype;

        var perturbAnalyserArray = function (array, label, scale, stride) {
          if (!array) return;
          var len = taLen(array);
          if (!len) return;
          var tag = taTag(array);
          var isByte = tag === 'Uint8Array' || tag === 'Uint8ClampedArray';
          var base = noiseBase(label, len, 0);
          for (var i = 0; i < len; i += stride) {
            var value = array[i];
            if (!_isFinite(value)) continue;
            var n = noiseAt(base, i) - 0.5;
            if (isByte) {
              array[i] = _max(0, _min(255, value + (n < 0 ? -1 : 1)));
            } else {
              array[i] = value + n * scale;
            }
          }
          noteRead();
        };

        var analyserHooks = [
          ['getFloatFrequencyData', 'audio-freq-float', 0.02, 2],
          ['getFloatTimeDomainData', 'audio-time-float', 1e-7, 4],
          ['getByteFrequencyData', 'audio-freq-byte', 1, 8],
          ['getByteTimeDomainData', 'audio-time-byte', 1, 8]
        ];
        var hookAnalyser = function (entry) {
          hook(AN, entry[0], function (orig) {
            return function () {
              var dest = arguments[0];
              var result = R_apply(orig, this, arguments);
              try {
                perturbAnalyserArray(dest, entry[1], entry[2], entry[3]);
              } catch (_) {}
              return result;
            };
          });
        };
        for (var ahi = 0; ahi < analyserHooks.length; ahi++) hookAnalyser(analyserHooks[ahi]);
      }

      /* ---- Fonts ---- */

      if (MASK & FONTS) {
        var COMMON_FONTS = O_create(null);
        var COMMON_LIST = [
          'arial', 'helvetica', 'times new roman', 'times', 'courier new',
          'courier', 'georgia', 'verdana', 'tahoma', 'trebuchet ms',
          'impact', 'roboto', 'noto sans', 'noto serif', 'droid sans',
          'sans-serif', 'serif', 'monospace', 'system-ui', 'cursive', 'fantasy'
        ];
        for (var cfi = 0; cfi < COMMON_LIST.length; cfi++) COMMON_FONTS[COMMON_LIST[cfi]] = true;

        // measureText：给每个返回的 TextMetrics 记一个系数，真正的缩放放在 TextMetrics.prototype 的数值访问器里。
        // 返回的仍是原生 TextMetrics（instanceof / structuredClone / postMessage 都正常），不再是 Proxy。
        var tmFactor = new _WeakMap();
        var TMP = W.TextMetrics && W.TextMetrics.prototype;
        var TM_PROPS = [
          'width', 'actualBoundingBoxLeft', 'actualBoundingBoxRight',
          'fontBoundingBoxAscent', 'fontBoundingBoxDescent',
          'actualBoundingBoxAscent', 'actualBoundingBoxDescent',
          'emHeightAscent', 'emHeightDescent', 'hangingBaseline',
          'alphabeticBaseline', 'ideographicBaseline'
        ];
        if (TMP) {
          var hookTmProp = function (prop) {
            hookGetter(TMP, prop, function (orig) {
              return function () {
                var v = R_apply(orig, this, []);
                var f = mget(tmFactor, this);
                return (f && typeof v === 'number') ? v * f : v;
              };
            });
          };
          for (var tpi = 0; tpi < TM_PROPS.length; tpi++) hookTmProp(TM_PROPS[tpi]);

          var hookMeasure = function (P) {
            hook(P, 'measureText', function (orig) {
              return function measureText(text) {
                var metrics = R_apply(orig, this, arguments);
                try {
                  noteRead();
                  var fontText = '';
                  try { fontText = _String(this.font); } catch (_) {}
                  var key = hashString(fontText + '|' + _String(text));
                  mset(tmFactor, metrics, 1 + (((key % 2001) - 1000) / 1000) * 3e-4);
                } catch (_) {}
                return metrics;
              };
            });
          };
          var measureTargets = [C2, OCP && W.OffscreenCanvasRenderingContext2D && W.OffscreenCanvasRenderingContext2D.prototype];
          for (var mti = 0; mti < measureTargets.length; mti++) hookMeasure(measureTargets[mti]);
        }

        // FontFace(local()) 保护：只对纯 local() 来源做限制，不拦截包含网络 URL 的字体。
        try {
          var OriginalFontFace = W.FontFace;
          if (OriginalFontFace) {
            var localOnly = new _WeakMap();
            var RE_LOCAL = /local\s*\(/i;
            var RE_URL = /url\s*\(/i;
            var RE_LOCAL_G = /local\s*\(\s*(['"]?)([^'")]+)\1\s*\)/ig;

            var FontFaceProxy = new _Proxy(OriginalFontFace, {
              construct: function (target, args, newTarget) {
                var face = R_construct(target, args, newTarget);
                try {
                  var source = args[1];
                  if (typeof source === 'string' &&
                      R_apply(_RegExpTest, RE_LOCAL, [source]) &&
                      !R_apply(_RegExpTest, RE_URL, [source])) {
                    var names = [];
                    R_apply(S_replace, source, [RE_LOCAL_G, function (_, quote, name) {
                      R_apply(A_push, names, [R_apply(S_lower, R_apply(S_trim, name, []), [])]);
                      return _;
                    }]);
                    mset(localOnly, face, names);
                  }
                } catch (_) {}
                return face;
              }
            });
            // 保持 FontFace.prototype.constructor === FontFace，并隐藏代理构造器源码差异。
            mset(fakeSrc, FontFaceProxy, R_apply(nativeToString, OriginalFontFace, []));
            try {
              O_defineProperty(OriginalFontFace.prototype, 'constructor', {
                value: FontFaceProxy, configurable: true, writable: true
              });
            } catch (_) {}
            var ffd = O_gopd(W, 'FontFace');
            if (ffd && ffd.configurable) {
              ffd.value = FontFaceProxy;
              O_defineProperty(W, 'FontFace', ffd);
            }

            hook(OriginalFontFace.prototype, 'load', function (orig) {
              return function load() {
                var names = mget(localOnly, this);
                if (names && !R_apply(A_some, names, [function (name) {
                  return COMMON_FONTS[name] === true;
                }])) {
                  return R_apply(_reject, _Promise, [
                    new _DOMException('Local font access is restricted.',
                                      'NotAllowedError')
                  ]);
                }
                return R_apply(orig, this, arguments);
              };
            });
          }
        } catch (_) {}

        // Local Font Access API 实际挂在 Navigator.prototype，而不是 window。
        try {
          var NavigatorPrototype = W.Navigator && W.Navigator.prototype;
          hook(NavigatorPrototype, 'queryLocalFonts', function (orig) {
            return function queryLocalFonts() {
              noteRead();
              return R_apply(_reject, _Promise, [
                new _DOMException('Local font access is restricted.',
                                  'NotAllowedError')
              ]);
            };
          });
        } catch (_) {}
      }

      patchToString(W);
    }

    /* ---------------- 新领域入口：同源 iframe / window.open ---------------- */

    // 页面拿到一个全新的同源 JS 领域，再从里面取没被 hook 的原型，是对原型层 hook 的经典绕过。
    // 这里在入口处补：返回窗口之前，若它与本页同源且尚未处理，就先给它补上同一套 hook。
    // 跨源 / sandbox 不透明来源的窗口读 origin 会抛错 → 直接放过（它们各自走 WebView 的按来源注入）。
    function considerRealm(w) {
      try {
        if (!w) return;
        if (_String(w.origin) !== OWN) return;
        if (!w.Function || !w.Function.prototype) return;
        patchRealm(w);
      } catch (_) {}
    }

    function hookFrameAccessors(ctorName) {
      var P = window[ctorName] && window[ctorName].prototype;
      if (!P) return;
      hookGetter(P, 'contentWindow', function (orig) {
        return function () {
          var w = R_apply(orig, this, []);
          considerRealm(w);
          return w;
        };
      });
      hookGetter(P, 'contentDocument', function (orig) {
        return function () {
          var d = R_apply(orig, this, []);
          try { if (d) considerRealm(d.defaultView); } catch (_) {}
          return d;
        };
      });
    }

    patchRealm(window);

    var frameCtors = ['HTMLIFrameElement', 'HTMLFrameElement', 'HTMLObjectElement'];
    for (var fci = 0; fci < frameCtors.length; fci++) hookFrameAccessors(frameCtors[fci]);

    hook(window, 'open', function (orig) {
      return function open() {
        var w = R_apply(orig, this, arguments);
        considerRealm(w);
        return w;
      };
    });

    // 导航后 iframe 换了新领域：load 事件（捕获阶段，不冒泡但能在 document 上截到）里再补一次。
    try {
      var tagNameGet = (O_gopd(Element.prototype, 'tagName') || {}).get;
      var cwGet = (O_gopd(HTMLIFrameElement.prototype, 'contentWindow') || {}).get;
      if (tagNameGet && cwGet) {
        R_apply(addEL, document, ['load', function (ev) {
          try {
            var t = ev.target;
            if (t && t !== document && R_apply(tagNameGet, t, []) === 'IFRAME') {
              considerRealm(R_apply(cwGet, t, []));
            }
          } catch (_) {}
        }, true]);
      }
    } catch (_) {}

    // 不从父 frame 向跨源 iframe 复制 MASK / SEED：
    // 每个 frame 的配置只来自 WebView 按 origin 匹配后交付给它自己的那份脚本。
    // 上面补的是「同源、同一份配置」的新领域，不涉及任何别的来源。
  } catch (_) {
    // 指纹保护不得阻断网页加载。
  }
})(/*@MAFARI_FP_CFG@*/null);
