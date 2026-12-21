# Mafari 去广告规则能力

> 基线：`adblock/AdBlockEngine.kt` + `adblock/AdBlock.kt` + `assets/mafari_adblock.js`。
> 目标不是 100% 复刻 uBlock Origin，而是把 ABP / uBO / AdGuard 订阅里**最常用且能在 WebView 上安全实现**的部分做对，
> 其余规则解析时直接跳过，绝不把「不支持」当成「已拦截」。

## 1. 两层拦截

| 层 | 入口 | 说明 |
| --- | --- | --- |
| 网络 | `shouldInterceptRequest` → `AdBlock.intercept` → `AdEngine.shouldBlock` | 子资源（主文档不拦）；命中返回空响应，类型由 URL / Accept 推断 |
| 元素隐藏 | document-start 脚本 → `MafariAdblock` WebMessageListener → `AdBlock.cosmeticPayload` | 原生只给「编译好的规则」，页面侧插入 CSS / 执行扩展规则 |

`AdBlock.cosmeticPayload` 的返回有两种形态：

- 没有扩展规则：纯 CSS 字符串（兼容旧脚本，体积最小）；
- 有扩展规则：`{"css":"…","ext":["selector",…],"sc":[["name",["arg"]],…]}`。

页面侧 **绝不 eval 订阅里的代码**：CSS 走 `adoptedStyleSheets`（不受页面 CSP 限制），扩展选择器走 DOM API，
脚本只执行白名单实现。

## 2. 网络规则支持

| 语法 | 状态 | 备注 |
| --- | --- | --- |
| `||domain^`、`|http://`、末尾 `|`、`*` / `^` 通配 | 支持 | 域名索引 + token 倒排索引；太短的无锚点规则直接丢弃，避免误伤 |
| `@@` 例外 | 支持 | 命中例外后放行；`$important` 可压过例外 |
| `$third-party` / `$first-party` / `$3p` / `$1p` | 支持 | 可注册域名近似（含 `co.uk` / `com.cn` 这类二级后缀） |
| `$domain=` / `$from=`（含 `~` 排除） | 支持 | 按页面 host 判断 |
| `$script,image,stylesheet,xhr,subdocument,font,media,other,...` | 支持 | 类型由 URL 后缀 / Accept 推断；`~` 取反 |
| `$important` | 支持 | 例外规则压不过 |
| hosts 格式（`0.0.0.0 host` / `127.0.0.1 host`） | 支持 | 转成 `||host^`；允许行尾 `# 备注`、一行多个域名；localhost / broadcasthost 等条目跳过 |
| 正则规则 `/.../` | 支持（安全子集） | 拒绝反向引用 / 环视 / 嵌套量词；默认大小写不敏感，可用 `$match-case` 打开 |
| `$redirect` | 部分支持 | 返回内置资源（按扩展名给 MIME；`google-analytics` / `googletagmanager` / `googletagservices(gpt)` / `adsbygoogle` / `scorecardresearch` 返回最小占位脚本，避免页面等全局对象时报错），不支持 uBO 资源库里的其它自定义重定向 |
| `$redirect-rule` | 支持 | 自己不拦截，只在请求已被别的规则拦下时提供替换资源（此前会被当成直接拦截） |
| `$popup` | 支持 | 只对新窗口（`window.open` / `target=_blank`）的目标地址生效，在 `onCreateWindow` 里判定；站点 `$document` 例外同样生效。和别的类型一起写时只取别的类型 |
| `$denyallow` / `$to` | 支持 | 按请求目标域名限定；`*$script,third-party,denyallow=a.com` 这类「纯通配 + 收窄选项」的写法可用，没有收窄选项的纯通配仍丢弃 |
| AdGuard `#%#//scriptlet('名', '参数'…)` | 支持 | 翻译为同名白名单脚本（含 `ubo-` / `abp-` 前缀、`prevent-setTimeout` 等 AdGuard 名）；其它 `#%#` 任意 JS 仍不执行 |
| `$removeparam` / `$replace` / `$csp` | 不支持 | WebView 拦截回调不能改写请求 URL / 响应头 |
| `$badfilter` | 支持 | 禁用 canonical 完全相同的规则；canonical = 去 `$` 选项后排序并统一小写，选项顺序 / 大小写无关，跨订阅生效 |
| `$genericblock` | 支持（例外规则） | 放行通用网络规则，保留带 `$domain` 的定向规则 |
| `$document` | 支持（例外规则） | 整页放行：网络 + 元素隐藏都停 |

## 3. 元素隐藏（cosmetic）

| 语法 | 状态 | 说明 |
| --- | --- | --- |
| `##selector` / `site.com##selector` / `~site.com#@#selector` | 支持 | 生成 `display:none!important`；每 40 条拆一块，坏选择器只废一小块 |
| `#@#` 例外 | 支持 | 站点级取消通用 / 定向隐藏 |
| `#?#` / `#@?#` 扩展选择器 | 支持（子集） | 见下 |
| `#$#` / `#@$#` AdGuard 样式注入 | 支持 | 改写成 `selector:style(declarations)`，写入 `el.style.cssText` |
| `#%#` / `#@%#` 任意 JS | **不支持** | 绝不执行订阅里的 JS |
| `##^` HTML 过滤 | 不支持 | 需要解析响应体 |
| 实体 / 通配域名（`google.*`） | 不支持 | 域名部分解析失败则跳过 |
| `$elemhide` | 支持（例外规则） | 关闭整站所有元素隐藏 |
| `$generichide` | 支持（例外规则） | 只保留站点定向规则 |
| `$specifichide` | 支持（例外规则） | 只保留通用规则 |

### 扩展选择器运行时

`assets/mafari_adblock.js` 逐元素执行，支持的操作：

- `:has-text(text)` / `:contains(text)`（也接受 `/regex/i`）
- `:min-text-length(n)`
- `:upward(n)` / `:nth-ancestor(n)`
- `:matches-css(prop: value)` / `:matches-css-before(...)` / `:matches-css-after(...)`
- `:matches-attr(name[=value])`
- `:matches-path(/regex/)`：只在 `location.pathname + search` 匹配时应用
- `:matches-media(media-query)`：只在 `matchMedia` 匹配时应用
- `:xpath(expression)`：用 `document.evaluate` 选节点（不支持 XPath 的 WebView 自动跳过）
- `:style(declarations)`
- `:remove()` — **真正移除节点**，不是 `display:none`
- 没有动作操作时默认 `display:none!important`

执行时机：document-start 拿到规则后立即跑一次，之后 `MutationObserver` + `DOMContentLoaded` + `load` 去抖重扫。
因此 SPA 动态插入的广告也能清掉；代价是每条规则都会重新 `querySelectorAll`，引擎侧把扩展规则限制在每站 4000 条。

### 脚本注入白名单

`##+js(name, args…)` 只执行以下实现（名字大小写不敏感，解析时统一小写；其余名字跳过）：

- `abort-on-property-read(prop)`
- `abort-on-property-write(prop)`
- `set-constant(prop, value)`
- `remove-attr(attr[, selector])`
- `remove-class(class[, selector])`
- `prevent-fetch(pattern)`：命中 URL 的 `fetch` 直接返回空 200，不发网络请求
- `prevent-xhr(pattern)`：命中 URL 的 XHR 不真正发送，派发一次空 `load` / `loadend`
- `no-setTimeout-if(pattern)` / `no-setInterval-if(pattern)`：回调源码命中 pattern 的定时器不执行
- `json-prune(path…)`：`JSON.parse` 后按路径（如 `data.ad items.0`）删除字段
- `addEventListener-defuser(type, pattern)`：监听器源码命中 pattern 时不注册（只影响字符串 / 函数源码匹配的场景）

这些脚本会改写 `window.fetch`、`XMLHttpRequest`、`JSON.parse`、`EventTarget.addEventListener` 等全局；
只在站点有显式规则时生效，但依然可能影响依赖这些 API 的页面逻辑。

脚本在 document-start 通过桥异步取回，**不保证早于页面首个内联脚本**——这是「同步 document-start 拿不到原生规则」
的固有限制。需要严格早于页面脚本的脚本，应使用 Mafari 原生油猴引擎（GM 通道）而不是订阅脚本注入。

## 4. 手动屏蔽 / 元素选择器

- 长按页面「标记为广告」会写入一条 `站点##选择器`（`AdBlock.addUserCosmetic`），立即重建引擎。
- 请求面板里可以按域名手动屏蔽 / 放行：手动屏蔽优先于站点白名单与订阅规则。
- 站点白名单（`allowHosts`）同时停用网络拦截与元素隐藏；指纹豁免是另一个独立列表。

## 5. 已知限制

1. 网络层只处理子资源；主文档由浏览器导航决定。
2. 没有响应头阶段，`$csp` / `$removeparam` / `$replace` 无法实现；`$redirect` 只提供内置空资源，不加载 uBO 资源库。
3. 规则是启发式匹配，不保证与 uBO 的 `staticNetFilteringEngine` 完全一致；以「不误伤」优先。
4. 扩展选择器是逐元素执行，站点元素非常多时会有额外开销；默认仍以 `##` 原生 CSS 为主。
5. 实体域名、通配域名会按不支持跳过；正则必须落在安全子集内。

## 6. 性能取舍

- **网络匹配**：域名索引 + token 哈希桶（FNV-1a + 原始 long 键表，命中桶才比较字符串）；没有索引的规则进 fallback，每次请求逐条比较。编译日志会输出 `fallback` 与 `maxTokenBucket`，列表过重时先看这两个数。
- **正则**：只放行安全子集，且只对长度 ≤ 4096 的 URL 生效，限制回溯输入。
- **元素隐藏 payload**：按 `(引擎 generation, host)` 缓存序列化结果；规则重建时自动作废。
- **扩展选择器**：一次扫描里相同 base 只 `querySelectorAll` 一次；优先用 `requestIdleCallback`，没有则按扫描耗时指数退避（150ms → 最多 800ms）；页面隐藏时暂停。
- **代价**：扩展选择器仍是整页扫描，超大 DOM + 上千条扩展规则时仍可能有开销；需要真机采样再决定是否需要增量匹配。


## 加固与时机（最近一次审计）

- 选择器：以 `@` 开头、末尾孤零零的 `\` 一律拒绝（否则会把同一块里相邻的选择器一起废掉）。
- 扩展选择器与脚本参数里的正则（`:has-text(/…/)`、`:matches-path`、`:matches-css`、`:matches-attr`、`no-setTimeout-if` 等）必须通过 `SafeRegex`，防止订阅里的恶意规则让页面 ReDoS 卡死；页面侧构造 RegExp 时去掉 `g` / `y`，避免 `test()` 带状态隔次漏判。
- `$important` 规则不会再被「先命中的普通规则 + 例外」压掉。
- 第三方判断识别 `github.io` / `cloudfront.net` / `pages.dev` 等托管平台的私有后缀。
- 冷启动：内置基础规则在 `init` 时同步编译，完整规则编译完成前的网络请求也有最基本的拦截；元素隐藏仍等完整规则（页面自动重试）。
- 页面脚本：`:upward(选择器)` 取最近匹配的祖先；`:matches-css` 按整值 / `*` 通配比较；支持 ABP 的 `:-abp-contains` / `:-abp-has` / `:-abp-properties` 与 `:if` / `:if-not`；`no-setTimeout-if` / `no-setInterval-if` 能匹配函数回调并支持延时参数；`json-prune` 支持第二参数条件并覆盖 `Response.json()`；新增 `abort-current-script` / `abort-current-inline-script`（`acs` / `acis`）与 `window-open-defuser`（`nowoif`）；页面刚开始加载的几秒内扩展选择器在下一帧绘制前扫描。
- 仍然做不到：WebSocket / `$csp` / `$removeparam` / `$replace`、脚本在页面首个内联脚本之前的绝对先手（规则经异步桥取回，外链脚本之前基本能生效）。
