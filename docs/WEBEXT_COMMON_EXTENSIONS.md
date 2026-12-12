# 常用 WebExtension 兼容性（WebView 内核）

> 代码基线：`androidx.webkit 1.19.0-alpha02` + 每拓展独立 `JavaScriptExecutionWorld`（需系统 WebView 支持
> `JS_INJECTION_IN_FRAME_AND_WORLD`）。本文只描述 **WebView 适配层**；Gecko 内核走 GeckoView 原生 WebExtensions，不在此列。
>
> 结论先行：uBlock Origin 的「网络拦截 + 元素隐藏」主路径可用；篡改猴 / 脚本猫的「安装 → 后台页 → userscript 注入」
> 主路径可用，但两者大量依赖 Chrome 专有事件与响应头能力，仍有一批只能降级或明确不支持的 API（见下）。

## 1. 判定口径

一个 API 只有同时满足下面三条才算「可用」，只看 shim 里有没有对象不算：

1. `ApiRouter` 有原生处理器（`ExtensionSystem.registeredApis()` 可查）；
2. 有真实事件源或宿主能力（标签桥接、WebView 回调、下载器、通知渠道等）；
3. 权限 / 来源校验通过，并且失败时返回 `UNSUPPORTED` 而不是伪造成功。

隔离世界是默认路径：content script 的桥对象、`browser` / `chrome` 只存在于该拓展自己的
`JavaScriptExecutionWorld`，页面脚本看不到；`world: "MAIN"` 的静态 / 动态脚本只进页面世界，拿不到拓展 API。

## 2. 三个常用拓展的现状

### uBlock Origin（MV2）

| 能力 | 依赖 | 状态 |
| --- | --- | --- |
| 请求拦截 `webRequest.onBeforeRequest` + `blocking` | `webRequest` / `webRequestBlocking` | 可用：`cancel` 与 `redirectUrl`，IO 线程有界等待，超时 fail-open；`onBeforeSendHeaders` / `onSendHeaders` 只读 |
| 动态过滤列表 | `storage.local` + `unlimitedStorage` | 可用：每拓展独立 Profile，配额放开 |
| 元素隐藏 | content script 注入 CSS | 可用：`##` / `#@#` / `#?#` 已接入适配层自带引擎；uBO 自己的 cosmetic 引擎也走 content script |
| 弹窗 / 记录器 | `tabs.executeScript`、`runtime` Port、`tabs` 权限 | 可用 |
| 工具栏徽标 | `browserAction.setBadgeText` 等 | 可用（同步到 Mafari 拓展快捷菜单） |
| `$csp` / 响应头改写 | `webRequest.onHeadersReceived` + `blocking` | **不可用**：WebView 不提供可改写的响应头阶段 |
| `$redirect` 到拓展资源 | `redirectUrl` + `web_accessible_resources` | 部分可用：重定向目标需通过 host 权限校验，拓展虚拟 origin 的重定向链路未专门验证 |
| `$removeparam` / `$replace` | 请求 URL 改写 | **不可用**：WebView 的拦截回调不能返回改写后的请求 URL |
| 静态过滤列表的 `$badfilter` | 规则编译 | 适配层自有引擎已支持（canonical 精确匹配，跨订阅生效）；uBO 自己的引擎不受影响 |

### 篡改猴 Tampermonkey（MV3）

| 能力 | 依赖 | 状态 |
| --- | --- | --- |
| MV3 初始化 | `userScripts.configureWorld` | 可用（shim 本地记录并 resolve；Mafari 的注入不走 Chrome USER_SCRIPT world） |
| userscript 注册 / 更新 | `userScripts.register/getScripts/update/unregister` | 可用，支持 `code`、`file`、`world: MAIN/ISOLATED`、`runAt`、`allFrames` |
| 页面注入 | `scripting.executeScript` / `registerContentScripts` | 可用（主框架；MAIN 世界无拓展 API） |
| 跨域请求 | `GM_xmlhttpRequest`（原生油猴引擎）/ `fetch` 代理 | 原生 GM 通道可用；`@connect` 有白名单策略 |
| 通知、下载、命令、菜单 | `notifications` / `downloads` / `commands` / `contextMenus` | 基本可用，字段/事件为子集 |
| `storage.session` 共享 | `storage.session.setAccessLevel` | 可用（本期新增，默认只对拓展页面开放） |
| 编辑器的沙箱页 / `sandbox` manifest 键 | `sandbox` 页面 | **未实现**；编辑器部分功能会降级 |
| Cookie 变更事件 | `cookies.onChanged` | 部分可用：只覆盖本 API 的 set/remove；页面 Set-Cookie 无法观测 |
| 下载状态事件 | `downloads.onChanged` / `onErased` | 可用：状态 / 暂停 / 文件名 / 错误 / 字节进度（最多每秒一次），删除（含浏览器下载页删除）也会广播；均发给所有有 `downloads` 权限的拓展 |
| 响应头注入 / 改写 | `webRequest.onHeadersReceived` blocking | **不可用** |
| 语言检测 / 缩放 | `tabs.detectLanguage` / `tabs.setZoom` | detectLanguage 已实现（读页面 `lang` / `navigator.language`）；缩放未实现（无独立页面缩放宿主） |

### 脚本猫 ScriptCat（MV3）

| 能力 | 依赖 | 状态 |
| --- | --- | --- |
| 后台 / 定时任务 | `alarms`、隐藏后台页 | 可用（进程被杀期间顺延，启动后补发） |
| 离屏文档 | `offscreen.createDocument` 等 | 可用（每个拓展一个隐藏 WebView） |
| userscript 注入 | `userScripts` + `scripting` | 可用，隔离世界为主路径 |
| 动态规则 | `declarativeNetRequest` 动态规则 | 可用：block / redirect / allow / allowAllRequests / upgradeScheme，5000 条上限 |
| 静态规则集 | `declarative_net_request.rule_resources` | 支持：加载包内 JSON 文件 / 目录，`getEnabledRulesets` / `updateEnabledRulesets` 持久化；支持 `requestDomains` / `initiatorDomains` / `topDomains` / 安全子集内 `regexFilter`；不支持的 condition 单条跳过 |
| 侧边栏 | `sidePanel` / `sidebar_action` | **未实现**（Android 无侧边栏宿主） |
| 通知按钮 | `notifications` buttons | **不可用**（只支持 basic 文本通知） |

## 3. 仍属平台限制、不要假装支持的项

- **请求 / 响应头**：`onBeforeSendHeaders` / `onSendHeaders` / `onHeadersReceived` 已接入为**只读**事件，
  能拿到 WebView 提供的头，但不能改写；`onAuthRequired` 仍是惰性事件。不要为了兼容检测声称支持改写。
- **子框架**：`frameId` 固定 0；`allFrames` 只能尽力而为，`documentId` 一律拒绝。
- **多窗口 / 标签组 / 缩放**：产品是单窗口模型，`windows` 的只读结果是真实情况，写操作不支持。
- **MV3 Service Worker**：是隐藏扩展页模拟，不是原生 service worker；休眠 / 唤醒时机与 Chrome 不同。
- **`storage.sync`**：本地持久化区，不是 Firefox / Chrome 云同步。
- **Cookie 变更事件**：WebView 的 `CookieManager` 没有变更回调；`cookies.onChanged` 只对 `cookies.set/remove` 自身广播，页面通过 Set-Cookie 的改动观测不到。

## 4. 验证清单（真机）

1. 安装包 → 拓展管理页看兼容性报告，确认没有把未实现项显示为 FULL。
2. 打开后台页控制台：确认 `runtime.onStartup` / `onInstalled` 到达，无 `UNSUPPORTED` 初始化异常。
3. popup → 检查 `tabs.query` 返回当前标签、`action.setBadgeText` 能更新快捷菜单。
4. userscript：`document_start` 注入、MAIN 世界脚本能改页面变量、ISOLATED 脚本里 `chrome` 存在而页面 `window.chrome` 不受污染。
5. uBO：订阅两套列表 → 请求面板能看到 blocked；元素选择器隐藏后刷新仍生效。
6. 脚本猫：定时脚本触发；offscreen 文档 `hasDocument` 与关闭正常。
7. 断网 / 被杀进程后重启：alarms 补发，session 区清空，`setAccessLevel` 恢复默认。
