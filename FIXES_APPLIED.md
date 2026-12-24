# 本次修复（2026-12-23）

## 1. Firefox 帐户冷启动掉登录

上传的基线已经包含 `FIREFOX_ACCOUNT_FIX.md` 对应的修复，本次保留并重新编译验证：

- 账号凭证只由 Mozilla `FxaAccountManager` / `AccountStorage` 持久化；
- `DeviceConfig.secureStateAtRest = true`；
- 冷启动暂时恢复失败时重建 manager 重试，不解析 SDK 内部 JSON、不以任意 HTTP 401 判定注销；
- `onReady(false)` 不清除上次登录标记，只有 `onLoggedOut` 才清除。

## 2. 概率性掉 Cookie / 登录认证掉线

- **WebView**：在 `MainActivity.onStop()` 中调用 `CookieControl.flush()`，把内存里尚未落盘的 Cookie 同步写入磁盘，
  避免退到后台后被系统直接回收进程导致登录 Cookie 丢失。
- **Gecko**：`privacy.purge_trackers.enabled` 不再被「标准 / 严格」ETP 档位隐式打开，
  只由「定期清理跟踪者数据」开关控制，避免登录 Cookie 被后台定期清理。

## 3. 悬浮三段式底栏的前进胶囊

- `SplitBar` 新增 `canGoForward` / `onForward`。
- 不能前进时保持原来的单圆钮后退键；可前进时左侧玻璃圆钮弹簧展开为「后退 + 前进」胶囊，
  前进历史耗尽后自动弹回单圆钮，带低阻尼过冲动画。

## 4. 全屏搜索界面

- 点击地址栏进入编辑后显示全屏搜索页，保留原 `AddressField`，不创建第二个输入框。
- 顶部按当前搜索引擎显示对应建议（百度 / 必应 / Google / DuckDuckGo），带本地历史和直接搜索入口。
- 地址栏上方新增玻璃胶囊后缀按钮：`.com`、`https://`、`/`、`.`。

## 5. 后续修正（三段式返回键、搜索分区与抽象玻璃）

- 三段式导航栏的返回 / 前进改用矢量 `ChevronBackward` / `ChevronForward`，并让两个图标按各自完整圆钮尺寸独立定位，
  修复默认单圆钮后退图标被压成一条横线的问题；可前进时仍保留弹簧展开的前进胶囊。
- 全屏搜索页将内容分为独立的「搜索建议 / 最近访问 / 书签」区段（搜索建议在上，最近访问在下，中间有分隔），
  不再把历史记录混进引擎建议里。
- 设置 → 浏览 → 搜索引擎下方新增「搜索建议」，通过抽象层 `AppBottomSheet` 弹出，
  提供总开关和引擎建议 / 最近访问 / 书签内容 / 快捷输入四个分开关，默认全开并持久化。
- 快捷输入胶囊改用材质抽象层 `AppChip`（柔光玻璃 / 磨砂 / 液态玻璃 / 纯色自动跟随），去掉自写假玻璃与矩形阴影；
  顺序为 `https://`、`www.`、`.com`、`/`、`.`，高度缩到 32dp，间距缩到 6dp，并进一步贴近地址栏。
- 快捷输入胶囊移入底栏同一列（地址栏上方）参与布局，不再依赖外层绝对定位；输入时整条栏占满屏宽。
  液态玻璃实现补上按文字测宽的明确宽度，修复 `LiquidGlassSurface` 内容全为 `matchParentSize` 时在 Row 中被量成 0 宽而不可见的问题；
  抽象层 Miuix 胶囊关闭 `glassPanel` 默认阴影。
- 快捷输入新增 `.cn`、`?`，顺序为 `https://`、`www.`、`.com`、`.cn`、`/`、`?`、`.`；
  胶囊行改为占满地址栏内容宽度并 `SpaceBetween` 分布，首尾分别贴合地址栏左右边缘。
- 首页下拉呼出搜索页改为跟手预览：`HomeScreen` 把下拉距离归一化为 `0..1` 进度传给
  `BrowserUiState.searchPullProgress`，搜索页按进度从顶部滑入并淡入；预览态不挂任何触摸节点，
  手指可继续交给首页回拖、取消或打断回弹 / 补全动画；松手过阈值后动画补全并进入可输入的搜索页。

## 6. sync_lite 与纯白背景后退按钮

- 之前只产出了 gecko 的 Debug APK；Firefox 帐户、Cookie 落盘、搜索等修复都在共用源码里，
  `sync_lite` 是独立构建变体，需要单独构建才会带上这些修改。现已构建并交付 `liteSyncArm64Debug` APK，
  APK 内已确认包含 `FxaAccountManager` 同步类与 `libmegazord.so`。
- 三段式后退按钮的玻璃底板不再放进裁剪容器：只裁图标内容，不再裁掉 `glassPanel` 画在边界外的阴影，
  纯白网页背景下也能看见圆形 / 胶囊玻璃底板。

## 7. 书签选择栏、下拉搜索曲线、备份与加载进度条

- 书签选择模式底部按钮改用共用材质抽象层 `AppChip`，并补上 `LocalPageGlassBackdrop` 页面采样源，
  修复高级玻璃材质退化成灰色平底、按钮文字换行的问题；5 个按钮改为单行等宽 44dp 胶囊。
- 首页下拉呼出搜索时，过阈值松手立即进入输入态并请求键盘，键盘动画与搜索页剩余滑入动画并行；
  搜索页仍持续跟随手指进度，回拖可取消 / 打断。
- 备份恢复：确认框显示当前恢复类别与进度指示，读取 / Argon2 校验阶段也有独立进度弹窗；
  新备份的 Argon2id 参数调整为 32 MiB / 2 次以加快手机端恢复，旧备份仍按原参数兼容读取。
- 备份新增「壁纸」（图片本体 + 恢复时重写本机路径）与「拓展程序」（WebView `webext` 目录、
  Gecko profile 的 `extensions` / `extensions.json`）类别，并更新旧用户默认勾选迁移。
- 悬浮胶囊（含三段式地址胶囊）加载进度条改为沿胶囊上半 / 下半轮廓绘制，
  从左侧圆角边缘中点开始、右侧圆角边缘中点结束；固定在顶部 / 底部与最小化样式保持原样。
- WebKit 更新到 `1.19.0-alpha04`，Media3 更新到 `1.12.0-rc02`。

## 验证

- `:app:compileGeckoArm64DebugKotlin`：通过
- `:app:compileLiteArm64DebugKotlin`：通过
- `:app:testGeckoArm64DebugUnitTest`（`SearchSuggestionsTest`、`AutoCleanerTest`）：通过
- `:app:assembleGeckoArm64Debug`：通过，APK 已随交付提供

> 本地构建环境无法解析 Maven Central 的 IPv4，编译时临时使用了镜像并固定到本机缓存的 Mozilla 组件版本；
> 交付源码仍保持项目原有的仓库与版本配置，未改动依赖版本。
