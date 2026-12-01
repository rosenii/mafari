# WebView 拓展适配层一致性审计

> 快照：v2.1.126 / `androidx.webkit 1.19.0-alpha02`。范围仅 WebView 适配器（`app/src/main/java/dev/dsh/miuixbrowser/ext` + `mafari_ext_shim.js`），不含 Gecko。
>
> 审计目的：找出「shim 暴露了但原生没实现」「原生发了事件但 shim 不会分发」这类**静默失效**，
> 而不是继续按 API 清单堆功能。结论：当前没有静默失效；剩下的是明确标注的 `UNSUPPORTED`。

## 1. 方法：三层交叉检查

1. **shim → 原生**：提取 `mafari_ext_shim.js` 里所有 `rpc('api', …)`，与 `ApiRouter.register(...)` 的注册名比对。
2. **原生 → shim**：提取原生侧 `emit(...)` / `emitEvent(...)` 的事件名，与 shim 的 `DISPATCH` 表比对。
3. **权限表**：每个 shim RPC 必须能命中 `PermissionChecker.REQUIRED` 的前缀，否则会在到达 handler 前变成 `UNKNOWN_API`。

## 2. 结果（本轮快照）

| 检查 | 结果 |
| --- | --- |
| shim RPC 数量 | 125 |
| 原生 `register(...)` 数量（含 `$prefix` 展开） | 176 |
| shim 调用但原生无 handler | 0（`mafari.module.load` / `mafari.resource.read` 由 `WebViewExtensionHost` 在进 router 前特判） |
| shim RPC 无法命中权限前缀 | 0（上述两个特判 API 除外） |
| shim `DISPATCH` 条目 / 原生字面量事件 | 45 / 13，未分发 0 |
| 反向：原生有 handler 但 shim 未直接调用 | 9，全部是有意为之（见下） |

### 反向 9 项

- `runtime.getURL` / `runtime.getManifest`：shim 里是同步实现，不走 RPC。
- `pageAction.show/hide/isShown`：shim 直接提供，原生本轮已改成真实的 per-tab 状态。
- `commands.update/reset`、`management.setEnabled/uninstall`：shim 显式返回 `UNSUPPORTED`，但保留了 handler 以统一错误语义。

### shim 的 17 个 `unsupported(...)`

与原生侧实现一致（`runtime.reload`、`tabs.detectLanguage`、`tabs.getZoom/setZoom`、`windows.create/remove`、
`downloads.open/show/removeFile/acceptDanger`、`i18n.detectLanguage`、`commands.update/reset`、
`management.setEnabled/uninstall`、`runtime.requestUpdateCheck`、`runtime.getBackgroundPage(MV3)`）。
它们返回带 `UNSUPPORTED` code 的 rejection，不是空成功。

## 3. 本轮审计发现并修掉的问题

- `pageAction.isShown` 之前恒为 `true`，`show/hide` 是 no-op。现在按 `(extId, tabId)` 记录隐藏状态，
  `isShown` 如实返回；扩展卸载 / 停用时清空，避免 extId 复用继承旧状态。
- shim 的 `action.onClicked` / `browserAction.onClicked` / `pageAction.onClicked` 已从惰性事件改成真实分发（前几轮）。

## 4. 仍然「能调用但没有实际效果」的项（有意保留）

这些不是静默失效，而是 UI / 宿主能力不存在，文档已写清：

- `pageAction.show/hide`：状态是真的，但 Android 没有地址栏图标槽位，快捷菜单仍列出所有拓展。
- `action.setIcon` / `setBadgeTextColor` / `enable` / `disable`：接受调用，不改变拓展菜单外观。
- `action.openPopup`、`windows.create/remove`：明确 `UNSUPPORTED`。
- `runtime.onSuspend`、`runtime.onMessageExternal`、`tabs.onReplaced/Attached/Detached`、
  `webRequest.onBeforeSendHeaders/onSendHeaders/onAuthRequired`、`webNavigation.onCreatedNavigationTarget`：
  惰性事件（可注册、不触发），首次注册会往控制台警告。

## 5. 自动化

本轮把上述检查固化成单元测试 `app/src/test/java/dev/dsh/miuixbrowser/ext/ShimConsistencyTest.kt`：
读取 shim 与 ext 源码，断言「每个 shim RPC 都有原生 handler」「每个 RPC 都有权限前缀」「每个原生 emit 的事件都在 DISPATCH 里」。
以后新增 API 忘接一端，`testLiteX64DebugUnitTest` 会直接报出具体 API 名。

手工复查时仍可按下面的脚本跑：

## 6. 最终验证（v2.1.126）

- `./gradlew :app:testLiteX64DebugUnitTest`：**730 个测试，0 失败**（包含本文件第 5 节的 `ShimConsistencyTest`）。
- `./gradlew :app:assembleLiteArm64Debug`：成功。
- 新增 API 时请同时更新 shim、原生 handler、`PermissionChecker.REQUIRED` 与 `docs/WEBEXT_WEBVIEW.md`，
  否则 `ShimConsistencyTest` 会失败。

仍明确不支持的平台限制（不要为了兼容检测伪装成功）：

- 响应头改写 / 请求头改写（只读观察可以）、`$removeparam`、`$csp`、DNR `transform` / `regexSubstitution`。
- 子框架注入 / 非 0 `frameId` / `documentId`。
- 多窗口、标签组、`tabs.setZoom`、真实 MV3 Service Worker 休眠唤醒、跨扩展 / 外部消息。

## 7. 如何重复

```bash
# shim → 原生
python3 - <<'PY'
import re, glob
shim = open('app/src/main/assets/mafari_ext_shim.js').read()
rpcs = set(re.findall(r"rpc\('([^']+)'", shim))
native = set()
for f in glob.glob('app/src/main/java/dev/dsh/miuixbrowser/ext/*.kt'):
    for m in re.findall(r'register\("([^"]+)"', open(f).read()):
        for p in ('action', 'browserAction', 'pageAction'):
            native.add(m.replace('$prefix', p))
        for n in ('local', 'sync', 'session'):
            native.add(m.replace('$name', n))
print(sorted(x for x in rpcs if x not in native))
PY
```

事件侧同理：对比原生 `emit` 字符串与 shim `DISPATCH` 的键。新增 API 时请把这两个脚本跑一遍，
并同步 `docs/WEBEXT_WEBVIEW.md` 与 `WEBEXT_API_COMPATIBILITY_MATRIX_UPDATED.md`。
