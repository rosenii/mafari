# Changelog
## [2.3.1]
- 安全：WebView 不再发送 `X-Requested-With`（其值为应用包名）
- 隐私：新增「清理链接跟踪参数」开关（默认关）
- 优化：去广告功能进行全面审计优化，更安全、更强大
- 新增：沉浸式浏览体验开关（WebView）
- 新增：下载页「更多」菜单
- 调整：下载器、下载位置、多线程下载移入「更多」菜单
- 调整：精简部分设置项副标题
- 调整：重启恢复标签页选项改为「直接打开新标签页」
- 调整：Media3 高级选项默认折叠
- 调整：「拦截跟踪与统计」移至隐私增强保护
- 调整：加载进度条移至导航栏
- 修复：网页进度条导致状态栏异常变色
- 更新：隐私政策（2026-12-20）
- 新增：网络安全配置（`network_security_config.xml`）：只信任系统证书；GitHub 域名仅允许 https；调试构建额外信任用户证书
- 调整：GitHub 镜像不再内置，改为「设置 → 更多 → 数据 → 镜像加速」由用户自填
- 优化：能迁移的脚本迁入 Mafari 私有隔离世界（新增 `CoreWorld` 中枢）：翻译、阅读模式、元素标记、页面顶/底栏探测。低版本不支持隔离世界时退回页面世界，且用完即删（阅读检测后、翻译停止后、退出阅读后删除全局）
- 优化：必须留在页面世界的脚本改为「页内用完即删」：`MafariSniff` 在所有框架里取走即删
- 优化：页面里不再暴露 Mafari 专有对象——移除 `MafariTrusted`（统计改走 document-start 取走的 console.log 单向上报；删除页面发起的豁免请求）
- 修复：指纹保护漏洞及引起显著特征的问题
## [未发布]

- 隐私：WebView 不再发送 `X-Requested-With`（其值为应用包名），需 WebView 支持 `REQUESTED_WITH_HEADER_ALLOW_LIST`，不支持时静默跳过
- 隐私：新增「清理链接跟踪参数」开关（默认关）：主框架 GET 导航去掉 utm_*、fbclid、gclid 等点击 ID，不动 `#` 片段
- 去广告：内置第三方追踪域名表扩充国内广告联盟与国际常见广告 / 统计域名
- 修复/优化：去广告全面审计——① hosts 行带行尾 `# 备注` 此前被整行丢弃，现支持备注与一行多域名；② `$redirect-rule` 此前会直接拦截，现仅在别的规则拦截时提供替换资源；③ 例外规则压掉了同一请求上的 `$important` 规则；④ 选择器以 `@` 开头 / 末尾反斜杠会废掉相邻选择器块，现拒绝；⑤ 扩展选择器与脚本参数里的正则加 ReDoS 校验；⑥ 页面脚本 `:upward(选择器)` 误把自身隐藏、`:matches-css` 子串匹配过宽、正则带 `g` 隔次漏判、`no-setTimeout-if` 对函数回调无效；`json-prune` 禁止 `__proto__` 路径
- 新增（覆盖率）：`$popup`（弹窗广告在 `onCreateWindow` 拦截）、`$denyallow`、`$to`、AdGuard `#%#//scriptlet()`、`abort-current-script` / `window-open-defuser` 脚本、ABP `:-abp-contains` 等选择器写法、`Response.json()` 剪枝、常见统计 / 广告脚本的占位重定向、托管平台私有后缀的第三方判断
- 新增（时机）：内置基础规则冷启动时同步编译，首个页面的网络请求不再零拦截；页面加载前几秒扩展选择器在下一帧绘制前扫描
- 修复：去广告审计——Service Worker 发出的请求也走拦截；冷启动规则未编译完时页面会自动重试取元素隐藏规则；脚本注入支持 uBO 短别名（aopr / set / nostif / aeld …）与 `ubo-` / `abp-` 前缀、`.js` 后缀；`set-constant` / `abort-on-property-*` 在父对象尚未创建时等页面建出再生效；`$ping` / `$beacon` / `$websocket` / `$webrtc` 规则不再被当成「其他」类型而误拦同域名下的脚本和接口；通用元素隐藏上限 8000 → 20000
- 更新：隐私政策（2026-12-20）——顶部新增醒目的「隐私承诺」卡片（不收集、不上传隐私信息；无广告 / 统计 / 崩溃上报组件）；更正过时表述：密码默认只留本机，但选择纳入备份或同步 Firefox 帐户密码后会离开设备；披露站点图标取不到时回退到 Google 图标服务并发送域名；镜像改为用户自填；补充自动补全仅用本机数据、去广告订阅 / 书源 / 朗读引擎只访问用户填写的地址、安全 DNS、Firefox 同步、扫码与投屏、局域网权限等说明
- 优化：更多只读 DOM 的脚本迁入 Mafari 私有隔离世界（不支持时自动退回页面世界）：页面顶 / 底栏轮询探测、状态栏取色、「仅移除该元素」、添加到桌面时读页面图标、切标签暂停媒体；原生播放器 / 主页遮挡时的媒体拦截（`__mfPark`）和全屏切换后恢复播放（`__mfFs*`）也迁入，这些 `window.__mf*` 全局不再出现在页面世界里（有状态的几项不会退回页面世界，保证 park / unpark / 恢复始终在同一个世界）
- 新增：网络安全配置（`network_security_config.xml`）：只信任系统证书；GitHub 域名仅允许 https；调试构建额外信任用户证书
- 调整：GitHub 镜像不再内置，改为「设置 → 更多 → 数据 → 镜像加速」由用户自填（一行一个前缀，仅 https）；留空只直连。直连不通时才会并发尝试，且仍只在检查更新 / 下载安装包 / 加载脚本图标等用户主动操作中使用
- 修复（指纹保护 3.1）：① 页面改写 `Reflect.apply` / `WeakMap.prototype.get` / `HTMLCanvasElement.prototype.width` / `Uint8ClampedArray.prototype.length` 等全局原语即可绕过扰动或让保护脚本抛错——现在这些原语在 document-start 固化；② 同源 `iframe.contentWindow` / `contentDocument` / `window.open()` 拿到未 hook 的新 JS 领域的经典绕过——入口处给同源新领域补同一套 hook（iframe load 时再补一次）；③ OfflineAudioContext → `getChannelData` 这条最常见的音频指纹路径此前完全没保护——离线渲染结果现在首次读出时一次性扰动，`copyFromChannel` 与之一致；④ `measureText` 不再返回 Proxy（过不了 structuredClone，本身是识别特征），改 hook `TextMetrics.prototype` 访问器
- 优化：能迁移的脚本迁入 Mafari 私有隔离世界（新增 `CoreWorld` 中枢）：翻译、阅读模式、元素标记、页面顶/底栏探测；它们的 `MafariTr` / `MafariElement` / `MafariBars` 桥、`__mafariTr` / `__mafariReader` 全局都只存在于隔离世界，页面世界看不到。不支持隔离世界时退回页面世界，且用完即删（阅读检测后、翻译停止后、退出阅读后删除全局）
- 优化：必须留在页面世界的脚本改为「页内用完即删」：`MafariSniff` 在所有框架里取走即删（原来子框架一直留着）；`MafariAdblock` 先删再判断 host（about:blank 子框架不再残留）；`MafariBlob` 取走即删，blob 缓存 / 文件名表 / 安装标记移入闭包，原生经「每进程随机口令」事件取用；去广告受限脚本的状态不再挂在 `window.__mafari*` / `XMLHttpRequest.prototype` / XHR 实例上，被替换的函数 toString 伪装成原生；桌面模式去掉 `__mafariDesktop` 标记；翻译不再往页面元素上写 `__mafariTr_*` 字段
- 修复：指纹保护「字体」项开启时，`measureText()` 返回的对象一读 `width` 就抛 Illegal invocation（代理把自己当 receiver 传给了原生 getter）
- 优化：页面里不再暴露 Mafari 专有对象——移除 `MafariTrusted`（统计改走 document-start 取走的 console.log 单向上报；删除页面发起的豁免请求）；`MafariLogin` 迁入隔离世界，填充改经回复通道回推，去掉 `__mafariLogin*` 全局；`MafariAdblock` 取走即删，去掉 `__mafariAdblockInit` 标记与 `data-mafari-adblock` 属性
## [2.2.7]
- 调整：大改设置页布局
- 新增：设置页支持搜索
- 新增：文件下载支持重命名
- 新增：支持自定义文件下载位置
## [2.2.6.1]
- 新增：自动清理：可选择启动时清理/退出时清理，历史记录、网站缓存、应用缓存、下载记录、cookies等
## [2.2.6]
- 修复：偶发的切到后台后最近任务里的应用卡片消失问题
- 新增：脚本导入支持篡改猴（Tampermonkey）/ 脚本猫（ScriptCat）/ 暴力猴（Violentmonkey）导出的 zip 备份包（含带类型前缀的 GM 数据）：批量导入脚本，保留启用 / 禁用状态、来源地址和 GM_setValue 数据；同来源的脚本会更新而不是重复添加
- 调整：地址栏图标——网页可嗅探视频且有下载任务时，嗅探与下载图标左右并列（嗅探在左、下载在右）；网页可阅读且有下载任务时，阅读与下载图标左右并列（阅读在左、下载在右）；以上两种情况下网页开启了翻译时，自动用翻译图标替换下载图标
- 优化：设置页各项的副标题精简到一行以内
- 优化：脚本导入弹窗文案精简，去掉「去广告规则自动转交」的多余说明

## [2.2.5]
- 新增：「发现视频」弹窗右上角增加「重新嗅探」按钮（重新解析 YouTube、让页面重扫视频地址）
- 修复：YouTube 嗅探不到 HLS / 弹窗里的地址放不出来——取流改为页内方式优先（页面播放器响应、页内 fetch 多客户端并行），原生请求只在页内没拿到 HLS 时补充；列表里会剔除明确无法播放（403 / 404 / 410）的条目
- 修复：系统自动切换深浅色模式，部分设备图标自适应变更导致的应用闪退问题
- 修复：HLS 音视频合并总是先失败再回退问题
- 修复：YouTube 嗅探下载的视频没有声音（HLS 的独立音频轨现在会一起下载，并与视频合并成带声音的 MP4）
- 新增：首页在顶部继续向下滑动，自动展开地址栏并弹出键盘进入搜索
- 新增：网页左右滑动翻页手势。网页跟手平移，松手拖过距离或甩动够快才翻页，否则弹回；设置 → 浏览 → 网页滑动手势 可开关；边缘 / 斜滑 / 慢拖 / 页面可横向滚动时不触发
- 新增：下载设置里「网页文件先确认再读取」开关（默认关）：开启后网页 blob 下载先弹保存确认，确认后在后台读取并自动保存
## [2.2.4]
- 调整：微调沉浸式浏览状态栏隐藏逻辑
- 新增：媒体播放器手势，最全功能的播放器手势

## [2.2.3]
- 修复：沉浸式浏览页面异常闪烁抖动的问题，现在状态栏的拉伸取样调整为只在页面加载完成后用一次
- 修复：添加壁纸后，不开模糊默认亮度状态首页显示效果和壁纸图效果不一致，发白朦胧问题
- 调整：min API至26，最低支持安卓8，低安卓版本自动降级处理，不再有高级材质
## [2.2.2]
- 感谢：用户「922」的打赏支持
- 调整：移除代理功能
- 调整：包名更改，请先从旧版本备份数据导入到新应用内
- 调整：首页字体增加对壁纸深浅色的智能反色
## [2.2.1]
- 修复：智能识别网页底栏导致的网页卡顿问题
- 新增：Firefox同步版本的标签列表中的来自其他设备的标签页长按可全部清除或不再显示
- 新增：首页「快捷菜单」「书签分组」长按标题可移动和删除
- 调整：隐私与政策页面的模糊效果
- 调整：书架「订阅源」里移除legado订阅
- 新增：打开书架时全屏显示「书源功能版权及法律风险告知」，需勾选同意后才能使用书架；不同意将无法使用
- 调整：「媒体嗅探与播放」声明改为全屏，按法律规范重写内容，需勾选同意后才能使用；已确认过旧版声明的用户需要重新确认一次
## [2.2.0]
- 新增：壁纸效果自定义
- 优化：拓展API完善
- 优化：去广告能力提升并优化性能
- 修复：部分拓展页面按钮点击无反应的问题
- 修复：解决了一些已知的问题


## [2.1.99]
- 调整：- 调整：拓展管理页 / dashboard 不再在 Sheet 里打开，改为全屏
- 优化：webview内核全面适配ublock origin 拓展，不可与app原生去广告同时开启
- 新增：检测到 uBlock Origin 启用后自动关闭原生去广告，并在设置页「去广告」摘要说明原因（避免两套规则重复拦截/隐藏）
- 优化：增强去广告的元素隐藏移除能力
- 修复：WebView 拓展页面里点击导入/导出 没有弹窗文件picker的问题
- 修复：书源 / 语音引擎订阅重命名后点左侧「更新」又变回原名的问题
- 新增：级联菜单每行新增文案图标
- 新增：脚本页「自动」分组；「自动更新脚本」与新的「自动捕获网页脚本安装」开关放在一起；关闭后不再自动截取 .user.js 链接
- 新增：设置页右上角支持咖啡杯，点击可投喂作者
## [2.1.98]
- 修复：WebView 拓展（Firefox 包，如篡改猴 XPI）的功能菜单白屏：消息来源网址现在按包格式报告 `moz-extension://`，满足篡改猴 `vp()` 的前缀判断；之前它把 `loadTree` 当无权限静默拒绝，popup 一直空白。origin 与资源加载仍用原虚拟 origin，CRX 包不受影响
## [2.1.97]
- 修复：小米 / HyperOS「添加书架至桌面」不再先用 AppOps 判断（已授权也可能返回 ASK 而反复引导权限页）；固定快捷方式 API 失败时退回旧版 INSTALL_SHORTCUT 广播
- 调整：朗读倍速上限从 4× 提升到 10×
- 调整：朗读中底栏「朗读」图标高亮为主题色（同翻译）；主页也可打开朗读面板，没有网页正文时「开始朗读」置灰；朗读中网页右下角显示同款耳机按钮，停止后隐藏
- 新增：底栏「更多 → 离线页面」按钮，点击按长按「下载」同一逻辑保存当前网页
- 新增：书架更多菜单「添加书架至桌面」，生成独立的书架入口 activity
- 调整：阅读器目录把「第xxx章章节名」显示为「第xxx章 章节名」
- 调整：本地 TXT 改为懒净化：打开时只快速分章，阅读到哪一章再净化那一章，避免 6 MB 级 TXT 卡在加载中
- 修复：书架 / 去广告 / 脚本 / 拓展 / 历史右上角菜单改为真正锚定图标，关闭时回到图标；同时让 Popup 不按窗口边界裁剪、延长退出动画存活时间
- 修复：地址栏搜索引擎菜单恢复为最初的普通玻璃弹层
- 修复：书架 / 去广告右上角菜单也改为锚点按钮菜单；历史 / 脚本 / 拓展等菜单从实际图标位置展开、收起时回到图标，不再先缩到菜单右上角再跳回顶栏
- 修复：地址栏搜索引擎菜单恢复为普通玻璃弹层（新级联菜单点击即消失），仍保留向上避让键盘
- 修复：本地 TXT 打开长时间停在「加载中」：正文净化逐行复用的正则不再每行重新构造，6MB 级 TXT 的解析明显加快
- 调整：书架 / 阅读器 / 去广告 / 用户脚本 / 拓展管理 / 历史 / 地址栏搜索引擎等「点击图标弹出」的菜单统一改用新版级联菜单；sheet、dialog 和设置页行点击菜单保持不变
- 新增：支持网页上的语音源「一键导入」链接，解析后直接加入朗读引擎
- 调整：朗读面板标题由「听书」改为「朗读」；网页态「更多」菜单新增「朗读」入口（首页不弹出，浏览网页时可直接打开朗读面板，不要求阅读模式）
- 新增：备份内容新增「书籍和 TTS 引擎」：只备份书源订阅、订阅源、朗读引擎订阅以及来自书源的书籍链接，恢复时按链接自动重新下载；已保存备份类别的用户会默认补选一次
- 调整：miuix 锁定到当前主线 `302bd32e`，本地补丁重新适配；bottom sheet 顶部渐进模糊改用主线 `progressiveBlur`，移除本地 immersive / 自定义顶部带实现
- 调整：级联菜单（书架排序 / 书源搜索发现 / 听书语音引擎）改为懒加载：每层首屏只组合 20 条，滑到底部点「加载更多」再加载 20 条，避免书源订阅过多时展开卡顿
- 调整：书架排序、书源搜索 / 发现、听书语音引擎的级联菜单改用 miuix 最新的 `GlassIconDropdownMenu`（锚点形变展开 + 二级菜单形变），并在 `AppMaterial` 抽象层适配 miuix / 液态玻璃 / 关闭模糊三种高级材质
- 修复：阅读器「仿真翻页」效果不对：原来是整页绕左边缘像开门一样转；现在是从右边卷起页面，翻过去露出页面背面（镜像、冷色明暗 + 折线高光），折线右侧露出下一页并带阴影，往回翻同理
- 修复：语音引擎订阅导入后，编辑里只有请求地址、请求头 / 请求体 / 请求方式都是空的：地址后面的选项 JSON 不严格（多余字符、转义不规范）时整段被当成了地址；现在会配平括号后再解析，仍失败则逐项提取 method / body / headers；订阅里 `header` 为空字符串时不再挡住 `headers`，并兼容 `postData` / `data` / `requestHeaders` 等字段名
- 修复：书源脚本在 release 包里大面积报错（「Java 类 xx 没有名为 yy 的公共实例字段或方法」「找不到函数 raw」等）：脚本用的 java / cookie / source / 响应对象被 R8 改了名，现在加了 keep 规则
- 修复：书源脚本里 `page` / `key` / `book` / `chapter` / `title` 等变量没有上下文时报「未定义」（例如发现页、目录页求值）；现在始终有默认值
- 新增：书源脚本兼容 `res.raw()`（code / header / headers / request().url() / body().string()）、`statusCode()` / `cookies()` 等；`java.createSymmetricCrypto`（decryptStr / encryptBase64 …）、`digestHex` / `HMacHex`、`aesBase64DecodeToString`、`hexDecodeToString`、`ajaxAll` 等常用方法
- 新增：`java.startBrowserAwait` / `java.webView` / `java.startBrowser` 不再直接抛错：用不可见的 WebView 加载页面并返回渲染后的 HTML（过 5 秒盾、JS 渲染可用；需要人工点验证码的页面仍不支持）
- 修复：阅读界面每行末尾残留 `<br><br>`：正文净化统一处理各种转义写法（`&lt;br&gt;`、多层 `&amp;lt;`、`&#60;`、`\\u003c`、`<br class>`、`< br >`），拆成独立段落
- 新增：两款应用图标「默认」（白底）和「深蓝」（默认的深色版）；原默认图标更名为「经典」，移除「立体」图标
- 调整：设置 → 应用图标改为点击弹出 sheet：上方一行选择图标，下方「跟随显示模式」开关控制是否自动切换深浅色图标（默认→深蓝、多彩→深色、极简→极暗，经典无深色版）；旧版选择自动迁移
- 新增：书源导入改为「先入架、边读边下」：只取详情和目录就入架，阅读器翻到哪章下哪章并缓存，大部头不用再等整本下载；书架里标「书源」
- 修复：书源搜索失败时显示具体是哪个书源、什么原因；多书源搜索部分失败时保留其它书源的结果
- 修复：书源的启用 / 发现开关、`bookSources` 合集文件、`searchKey` 占位符等兼容问题
- 修复：单元测试里过期的 RuntimeApi 用法
- 修复：阅读器「仿真翻页」显示错误：每页自带不透明纸色，翻动时前后两页文字不再互相透出；翻起的页盖在上面、以左边缘为轴翘起，下面的页原地不动并随露出逐渐变亮，右缘带投影
- 调整：书架排序菜单里「升序 / 降序」合并为一行，左右点击切换
- 调整：书架里的「分类」统一改名为「分组」（创建分组、重命名 / 删除当前分组、移动到分组、移出分组等，英文翻译同步）；「更多」菜单里「选择」「创建分组」加上图标
- 新增：书架的「订阅源」会保存下来：通用 JSON / OPDS 订阅源导入后可在「更多 → 订阅源」里查看、刷新、删除，重启 App 不用重新找链接；书源也落盘保存，可单独启用 / 停用或删除
- 新增：多书源聚合搜索：书源弹窗里多了「全部」，一次并发搜索所有启用的书源，结果标出来源；长按结果可看简介、分类和最新章节
- 新增：订阅源支持 OPDS 1.0（Atom）目录，自动取 entry 里的 acquisition 下载链接和封面
- 新增：书源合集文件（`{"bookSources":[…]}`）可以直接导入；搜索地址里的 `searchKey` 占位符会正确替换成关键字
- 修复：书源的启用 / 发现开关不生效；从订阅源导入后再次打开需要重新输入地址
- 修复：网页朗读按钮只在阅读模式出现，位置提高到导航栏 / 底栏上方，并跟随高级材质采样
- 修复：听书 sheet、添加语音引擎 sheet、书源搜索 / 发现 sheet 的底部按钮被内容顶走；现在滚动区限制高度，底部按钮固定，sheet 高度随内容自适应
- 修复：旧缓存里的远端章节仍显示 `<br>` / `&lt;br&gt;` / `&nbsp;` 等符号；读取缓存时重新净化
- 修复：阅读设置「翻页方式」行缩进与其它行不一致；增强仿真翻页的 3D / 阴影效果
- 修复：阅读背景「自动」没有跟随系统深浅色切换

- 新增：视频悬浮窗「听视频」按钮（卡片态在「更多」左边，全屏在「投屏」左边）。点击后提示并收起播放器窗口，只保留音频，熄屏 / 切后台继续播放
- 调整：页面内 blob / 缓存文件下载适配下载器选择：内置 / 系统 / 第三方 / 每次询问；保存后进入下载任务，地址栏下载图标会显示完成状态
- 调整：长按菜单「下载」改为离线保存整个页面：WebView 用 MHTML 把已加载的图片、样式、脚本一起收进一个文件，并提示「当前页面已离线保存至 /sdcard/Download/mafari/…」

- 调整：书架 / 阅读器 / 书源 / 订阅源 / 听书相关代码统一放进 `books` 与 `tts` 目录，语音引擎与书架解耦
- 新增：阅读设置新增「翻页方式」：上下翻页 / 左右平滑 / 仿真翻页（3D 翻页效果）
- 新增：网页听书。浏览器右下角、导航栏上方新增圆形朗读按钮，材质跟随高级材质；优先朗读阅读模式提取的正文，WebView / Gecko 都支持
- 优化：正文净化。解 `&nbsp;` `&ensp;` `&ldquo;` 等 HTML 实体，清理广告网址 / 域名 / 站点水印 / 「本章未完」等噪音；TXT、订阅源、 远端章节、EPUB 都生效

- 新增：听书。阅读器右上角 Aa 右侧新增朗读按钮，默认使用系统 TTS；支持语速、暂停 / 继续、停止、自动下一章；章节还没下载完时会提示
- 新增：自定义语音引擎。可添加 HTTP 引擎（兼容  朗读引擎的 `{{speakText}}` / `{{speakSpeed}}` 占位符），也可直接用「OpenAI 兼容语音模板」接各类 AI 语音接口；请求头、请求体、voice、model 可配，接口返回音频或 `{"url":…}` / `{"audio":base64}` 都能播
- 修复：小说正文里的 `<br>`、`&lt;br&gt;`、`&lt;p&gt;` 等标签 / 转义标签没有转换，阅读器里直接显示原文；现在会按段落处理（TXT、订阅源、 远端章节都生效）

- 调整：书源「搜索 / 发现」里书源超过 6 个、发现分类超过 5 个时，改用抽象层的下拉菜单选择，不再横向滑动找
- 修复：阅读器「Aa」「上一章 / 目录 / 下一章」与左上角返回键的玻璃材质不一致；返回键现在也跟随「高级材质」里自定义的玻璃样式和材质

## [2.1.95]
- 调整：移除内置推荐的脚本和推荐的去广告订阅（脚本页「推荐脚本」、去广告页「推荐订阅」），首次打开 app 也不再自动安装推荐脚本；已安装的脚本和订阅不受影响，仅移除推荐项
- 新增：打开「媒体嗅探与播放」功能时增加声明弹窗（底部 sheet）：打开设置页 / 在设置页打开总开关 / 点地址栏媒体图标打开嗅探列表前，需先确认「嗅探功能仅用于学习和研究、不提供嗅探国内主流视频平台的功能，相关法律责任由本人自行承担」；未确认前不会自动悬浮播放
- 新增：地址栏下滑即可收起悬浮三段式导航栏
- 调整：手动隐藏导航栏后，需使用系统返回手势后方可再次唤出导航栏，防遮挡页面元素

## [2.1.94]
- 新增：YouTube视频支持嗅探播放和下载
- 新增：书架和阅读器，支持从本地导入书籍阅读
- 新增：书架「从订阅源导入」，支持通用 JSON 小说订阅源（书目 + 整本 txt / epub 下载链接，或按章节拼书；兼容 OPDS 2.0），可输入链接或选择本地文件（弹窗与脚本页共用），勾选后下载入架，带进度、可取消
- 新增：长按悬浮播放器标题区域可拖动播放器
- 调整：搜索建议补齐逻辑微调
- 修复：搜索建议开启时输入法重复输出问题
- 调整：custom tab的UI、接入高级材质和沉浸式浏览
- 调整：打开文本文件支持以markdown语法显示
- 调整：播放器标题区域背景透明度

## [2.1.93]
- 调整：默认悬浮导航栏输入地址时将占满整个导航栏
- 新增：新增对X网站的媒体直链获取和下载
- 新增：长按底部菜单「下载」，可离线保存当前网页
- 新增：调试页新增「网页缩放」（50%–300%）
- 新增：输入状态下地址栏右侧新增搜索建议开关
- 新增： 搜索建议，输入内容匹配书签 / 历史网址时自动补全，回车使用，可通过右侧图标开/关
- 优化：壁纸模糊：浅色更亮，深色更深
- 调整：普通标签页和无痕浏览标签页的数量统计不再放在一起计算



## [2.1.92]
- 新增：媒体嗅探支持 X（x.com / twitter.com）视频直链。X 网页端用 MSE 播放，原来只能抓到一堆 HLS 清单；现在在推文页（`/用户/status/ID`）读接口返回的 `video_info`，列出这条推文视频的 HLS 主清单和各档 mp4 直链（码率从高到低，带「分辨率 · 码率」标签和时长），GIF 也能抓到（标记为预览，不自动播）。只取当前推文自己的视频（转推取原推文），时间线里别的推文不会混进来；站内跳转（单页应用不重新加载）后自动清空重新统计。
- 优化：X 的嗅探去噪：音频清单（`/mp4a/`）、fMP4 初始化段不再当成视频列出；同一条视频的各档子清单不再单独占行（主清单在列表里时忽略，主清单后到时收掉已列的子清单）；列表满时新的 X 视频挤掉最早的 X 视频，不再被时间线自动播放的视频占满后抓不到当前推文。
- 新增：Gecko 内核也支持 X 视频直链。内置扩展升到 0.4.5：嗅探开着时在 x.com / twitter.com 上注册和 WebView 同一份页面嗅探脚本（经中继转给后台页，再走原有的嗅探上报），条目带时长 / 预览标记 / 码率；其它站点的 Gecko 嗅探不变。
- 新增：原生播放器全屏时支持左右滑动快进 / 快退
- 新增：原生播放器新增画面比例
- 调整：全屏播放时，投屏按钮移至外层
- 新增：播放器快捷菜单新增 「外部打开」
- 提醒：Webview拓展依据Firefox开发，建议统一使用Firefox拓展，如floccus同步需使用xpi版

## [2.1.91]
- 优化：冷启动提速。去掉启动闸门里对 WebView 异步预热的等待（实测预热回调可能始终不来，旧版因此每次冷启动固定白等 1.5 秒才放行）；WebView 预热改为只做后台线程部分，不再占首帧主线程。
- 优化：本机库密钥若仍是旧套件（ML-KEM 混合套件）封装的，库就绪之后在后台用当前本机套件重封（回读校验一致才替换），之后每次冷启动解包不再有数百毫秒的开销。
- 优化：通知权限申请从 Activity 创建时挪到首屏稳定之后；默认内核为 Gecko 时不再预读 WebView 专用的注入脚本。
- 新增：悬浮播放器（卡片态）可以移动位置：长按卡片下方的快捷菜单或视频标题区，再上下拖动，整个播放器窗口跟着移动，松手停在哪就在哪。移动范围限制在屏幕内；进入全屏 / 画中画 / 打开「投屏到」面板时按原样铺满，退回卡片后仍回到拖动后的位置。
- 新增：原生播放器全屏时支持左右滑动快进 / 快退。整屏宽度对应约 3 分钟（视频不足 3 分钟就按整段时长），滑动过程中屏幕中央显示目标时间和偏移秒数，松手后跳转；开了「拖动进度时实时预览」时边滑边预览画面。直播、时长未知、长按倍速中、弹层开着时不响应；不影响单击 / 双击 / 长按和进度条拖动。
## [2.1.90]
- 新增：系统分享菜单里也能选 Mafari 来打开 HTML / 文本文件和本地视频（原来只有「打开方式」里有）。支持HTML / MHTML / TXT / MD / LOG 。
- 调整：开启媒体嗅探后不再主动弹出「发现视频」提示，无论是否开启「自动悬浮播放」；想看本页发现的视频，点地址栏的媒体图标手动打开。「自动悬浮播放」的说明文案同步更新。
- 修复： 解决了一些已知的问题
## [2.1.88]
- 新增：Gecko调试内新增渲染方式选项，可选 SurfaceView/TextureView
- 新增：Gecko在切换至TextureView渲染时，网页浏览支持高级材质和各种模糊及动效，但性能表现不如SurfaceView
- 修复：gecko内核下使用必应搜索引擎无法加载更多页面问题
## [2.1.86]
- 优化：沉浸式浏览体验升级
- 新增：「发现视频」弹窗每一行加媒体时长（如 `MP4 · 域名 · 12.3 MB · 5:32`，直播显示「直播」）。时长来源：页面里 `<video>` 报的时长；报不出的（HLS / 没经过 `<video>` 的文件，以及 Gecko 内核）由后台探测：HLS 取清单累加 EXTINF（主清单再取第一条子清单，没有 ENDLIST 视为直播），整段文件用 MediaMetadataRetriever 读容器头，请求带当前页的 Referer / UA / Cookie；弹窗打开时才探，结果出来后这一行自动补上，探不出来就不显示。
- 调整：「自动悬浮播放」不再什么都播，只自动打开「正片」。网页里常见的预览短视频（十几秒的循环封面）和页面内嵌的动态小元素（用 mp4 / webm 当 GIF 的动图、背景循环）不再自动弹出播放器。判定：① 页面脚本给每个 `<video>` 打标记——`loop`、渲染尺寸很小（宽 < 220 或高 < 124）、不可见（display:none / visibility:hidden / 透明）的当预览 / 装饰；② 时长短于 40 秒的不自动播（先用上面的方式探时长，最多等 4 秒）；③ 时长探不出来时：HLS 放行，整段文件要已知大小 ≥ 2 MB；④ 多个候选时选已知时长最长的，同一页自动播过的不再重复拉起；⑤ 用户自己在页面里点了播放的视频不受时长限制（但仍排除页面标记为预览的）。没有合格的就什么都不弹，地址栏的媒体图标里仍能手动打开列表里的任何一条。关闭「自动悬浮播放」时行为不变（仍弹「发现视频」列表，列表里不过滤）。
- 已知限制：Gecko 内核没有页面脚本，拿不到 `<video>` 的循环 / 尺寸标记，自动悬浮播放只按时长和大小过滤。
- 调整：原生播放页卡片下方的快捷菜单 / 标题区不再固定黑色，改用材质底色并跟随「设置 → 外观」的显示模式（浅色 / 深色 / 跟随系统）和「高级材质」（关闭模糊时为实色，其余为半透明底 + 细描边）；图标、文字、分隔线、倍速 / 清晰度选项按钮的颜色随主题。卡片上的视频区与视频上叠的控件、投屏遥控层仍固定深色。浅色模式下卡片态状态栏图标改为深色。
- 调整：快捷菜单继续缩小：图标 19dp → 16dp、文字 10.5sp → 9.5sp、按钮上下内边距 5dp → 3dp，倍速 / 清晰度选项排同步压低；标题 14sp → 13sp、上下内边距 12dp → 8dp。
- 修复：原生播放页的「投屏到」弹窗背景是黑色。原因：播放页自己强制深色主题，又没有带上「高级材质」设置；现在播放页和主界面一样读取显示模式与材质设置，弹窗走同一套 AppBottomSheet 材质，浅色 / 深色随主题。
- 新增：嗅探到页面存在媒体时，地址栏最左侧显示媒体图标（媒体嗅探总开关 / 「嗅探媒体播放」关闭时不显示）；点击弹出「发现视频」弹窗，列出本页所有媒体，点一条用原生播放器打开。播放器已开着时再点另一条，会先关掉旧播放页再打开新的（切换播放，不会叠出两个播放器）。图标与翻译 / 下载 / 阅读 / 脚本图标共用最左侧同一个位置，优先级 下载 > 媒体 > 翻译 > 阅读 > 脚本；悬浮栏、固定栏、Safari 三段式三种导航栏样式都支持。换页后随本页嗅探结果清空而消失。
- 调整：设置里「嗅探网页视频」更名为「媒体嗅探与播放」，并作为单独页面放在「脚本管理」下方（设置 → 高级 → 媒体嗅探与播放）。页面内容：
  - 总开关：一键停用嗅探、悬浮媒体播放器 / M3U8 媒体下载器脚本、自动画中画、自动悬浮播放和脚本宿主能力（关闭时记住「是总开关停的」，重新打开只恢复这些脚本，不会擅自打开用户自己停用的）。
  - 嗅探媒体播放（原「嗅探网页视频」开关）、退出自动画中画（新增，按 Home / 手势返回桌面时全屏播放自动进画中画）、自动悬浮播放（新增，默认关：嗅探到视频直接用原生悬浮播放器打开，不再先弹提示）。
  - 播放器分组（新增）：渲染方式（TextureView / SurfaceView）、默认倍速、长按倍速（1.5x / 2x / 3x / 4x）、后台播放；播放页菜单里改显示方式 / 后台播放会同步保存。
  - HLS 转 MP4：从下载页移到本页。
  - 「网页增强」总开关现在同样管这个页面：WebView 内核下网页增强关闭时，本页功能整体不运行（子开关置灰，页面提示）；Gecko 内核没有网页增强开关，不受影响。
  - 已补英文 / 繁体中文文案。
- 修复：原生播放页点「投屏」没有反应。原因：「投屏到」面板用的是 miuix 玻璃弹窗，它要挂在 Scaffold 的弹窗宿主里，播放页没有这一层，面板状态已经打开却画不出来。现在点投屏时播放页临时撑满窗口并挂上 Scaffold 当弹窗宿主，用抽象层的底部弹窗（`AppBottomSheet`）显示「投屏到」，设备列表 / 屏幕镜像 / 外部打开和主界面共用同一份内容（`CastPickerBody`），收起动画结束后窗口还原成卡片。
- 新增：悬浮播放器卡片下方、标题上方加一排快捷菜单（图标 + 文字）：投屏、下载、截屏、倍速、清晰度（复制链接仍在 ⋯ 菜单里）。行高调低（图标 19dp、文字 10.5sp）。设置 → 媒体嗅探与播放 → 快捷菜单 可整排关掉，也可逐个关按钮。清晰度点开后这一排换成「自动 + 各档」，只有一档时灰掉。截屏截取当前正在播放的画面（TextureView 读纹理、SurfaceView 走 PixelCopy，按视频原始分辨率，长边最多 3840），保存到 图片/Mafari；倍速点开后这一排换成倍速选项（0.5x–3x），当前倍速会显示在按钮上；受保护内容或还没出画面时提示截屏失败。全屏 / 画中画里不显示这排菜单（⋯ 菜单里仍有投屏 / 下载 / 复制链接）。
- 新增：原生播放器接入投屏（原来只有脚本悬浮播放器能用）。播放页右上角 ⋯ 菜单新增「投屏」，弹「投屏到」面板：局域网 DLNA 设备 / 屏幕镜像 / 外部打开（复用 MediaHost 里的搜索、镜像和外部播放器逻辑，协议仍是 DlnaCast）。选 DLNA 设备后本地暂停、电视从当前进度开始播，播放页盖一层遥控（后退 / 播放·暂停 / 快进 10 秒 / 结束投屏，进度每秒向电视轮询）；结束投屏（点结束 / 电视上停止 / 播完 / 失联 / 关闭播放页）时电视停止，本地回到电视上的进度并保持暂停。拉起系统投屏 / 外部播放器前 3 秒内不自动进画中画。已知限制同脚本版：DLNA 由电视自己拉流，带不了 Referer / Cookie，防盗链源会失败，可改用「外部打开」。
- 修复：原生悬浮播放器打开时是整屏全黑的页面、播放界面只在顶部一张卡片。现在播放页是透明窗口，卡片态只占顶部卡片那么高并透出下面的网页（卡片以外的触摸交给下面的页面）；全屏 / 画中画仍是黑底铺满。
- 调整：不再把「悬浮媒体播放器」脚本列入推荐脚本（App 已自带原生嗅探和悬浮播放）；已安装的不受影响。
- 新增：原生播放器阶段四「嗅探网页视频」——网页里出现 m3u8 / mp4 等视频时弹出「发现视频」提示，点一条用原生播放器打开（带当前页的 Referer / UA / Cookie，其余地址可作为视频源切换）。WebView：`shouldInterceptRequest` 按地址判定 + 精简页面脚本补响应头 / `<video>` 地址；Gecko：内置扩展 `webRequest.onHeadersReceived` 上报。设置 → 高级 →「嗅探网页视频」可关。详见 docs/NATIVE_PLAYER.md。
- 新增：原生悬浮播放器补齐阶段三功能：
  - 画中画：播放页右下角 PiP 按钮进入；播放中按 Home / 手势返回桌面自动进入；小窗操作栏 后退 10 秒 / 播放·暂停 / 快进 10 秒；点小窗 ✕ 结束播放。
  - 后台播放：切到后台 / 锁屏继续播放（前台服务 + 媒体通知，通知栏 / 锁屏可暂停、快进退、关闭）；菜单「后台播放」可关（关闭后离开界面就暂停）。
  - 下载视频（走 App 下载器，m3u8 自动合并）、复制视频链接、视频源切换（脚本 `play` 操作可传 `sources:[{url,label,type}]`，多于一个时菜单里出现「视频源」，切换保留进度）。
  - 播放内核：加入音频焦点（来电 / 其他播放器抢占时暂停）、耳机拔出自动暂停、熄屏播放时保持网络唤醒。
- 新增：Mafari 出现在系统「打开方式」里，可以直接打开本地 HTML 文件（.html / .htm / .xhtml，来自文件管理器、聊天软件、邮件等的 content:// 或 file://）。新增无界面入口 HtmlOpenActivity：先把文件拷到应用私有目录 filesDir/opened_html（超过 7 天的旧副本自动清理，单文件上限 64MB），再在新标签里打开，所以标签恢复 / 重新加载不依赖原来的临时授权。注意：只拷这一个文件，页面里引用的同目录图片 / 样式等相对资源加载不到（单文件网页，如「另存为单个 HTML」，不受影响）。
- 安全：WebView 开启 allowFileAccess 以加载本地副本，但 file:// 一律只放行 opened_html 目录内的副本（shouldInterceptRequest / shouldOverrideUrlLoading / 地址栏加载三处校验，其余 403 / 忽略），并明确关闭 allowFileAccessFromFileURLs / allowUniversalAccessFromFileURLs；导出的 MainActivity 同样只接收这个目录里的 file://，不会被其他应用拿来读私有数据。
- 新增：液态玻璃也有「自定义材质参数」（设置 →「高级材质」选「液态玻璃」后出现）。提供 6 套模板（液态默认 / 清透 / 强折射 / 雾面 / 白亮 / 柔和）和自定义：模糊强度、折射宽度 / 强度、边缘高光、饱和度、亮度、叠色浓度滑条，以及景深折射、边缘色散、增强背景饱和度三个开关；拖动实时生效，松手保存。数值为各表面原有基准的倍率，「液态默认」与改造前外观一致；作用于弹出菜单、对话框、sheet、顶栏按钮 / 胶囊按钮、底栏和主页卡片（开关滑块不受影响）。
- 调整：柔光玻璃与液态玻璃共用同一个参数弹窗（MaterialParamsSheet），GlassField / GlassPreset 抽成通用的 ParamField / ParamPreset / ParamToggle
- 修复：网页态状态栏渐进模糊在上滑沉浸浏览时，顶部采样层随页面滚动不断变化，出现拉伸残影 / 闪烁。适用于除「固定在顶部」外的各导航栏样式（WebView；Gecko 不变）：
  - 页面自己带固定在顶部的整宽栏（新增 PageTopBar 检测，WebView 每 0.8 秒一次，带滞后）：上滑进入沉浸浏览时网页不再铺到状态栏下，状态栏区域保持原样。
  - 页面没有固定顶栏：上滑沉浸后，状态栏区域的渐进模糊改为直接采样下层网页（不镜像、不拉伸）；拉伸采样层快速淡出，不再在滚动中残留。
- 新增： 加密套件 3（对称：Keystore 主密钥 + HKDF-SHA-256 逐条派生密钥 + AES-256-GCM），本机落盘数据（库密钥、书签、密码逐条加密、同步凭据等）默认改用它：信封只多 46 字节（原混合套件 1222 字节），冷启动解开库密钥和密码库逐条解密不再做 ML-KEM 解封装、也不再加载 ML-KEM 相关类；备份文件仍用后量子混合套件 1。套件接口新增 `sealNeedsPrivateKey` / `sealWithPrivate`，套件注册表改为懒创建；旧套件数据读出后保存时自动升级。
- 注意：旧版应用读不了套件 3 的数据，降级安装前请先导出备份！！！
## [2.1.83] 
- 修复： 升级 miuix 后，所有使用柔光玻璃（折射 / 光影）的组件（对话框、弹窗、sheet、按钮等）左侧出现一条未模糊 / 边缘错位的异常带。原因：上游 blur 现会把每一侧的 padding 裁到「背景层在该侧的剩余空间」，而折射 shader 仍按四边相同的 padding 计算组件原点；新增补丁 0011，shader 改用逐边 padding
- 新增：地址栏新增搜索引擎快速切换
- 调整：添加自定义搜索引擎逻辑和UI
## [2.1.77] 
- 修复： 升级 miuix 后，所有使用柔光玻璃（折射 / 光影）的组件（对话框、弹窗、sheet、按钮等）左侧出现一条未模糊 / 边缘错位的异常带。原因：上游 blur 现会把每一侧的 padding 裁到「背景层在该侧的剩余空间」，而折射 shader 仍按四边相同的 padding 计算组件原点；新增补丁 0011，shader 改用逐边 padding
- 修复： 「外部链接打开方式 → 自定义标签页」原来无效（只是转手去调别的浏览器）。现在 Mafari 自己提供自定义标签页：新增 Custom Tabs 服务（其他应用才会把 Mafari 当作支持自定义标签页的浏览器）、无界面分流入口（http/https 链接入口由 MainActivity 移到 LinkDispatchActivity）、自定义标签页窗口（叠在调用方任务里，工具栏：× 关闭 / 标题与域名 / ↗ 在 Mafari 中打开），点链接不再跳转到 Mafari 主界面
- 新增： 输入网址时地址栏最左侧（原脚本 / 阅读 / 下载图标位置）显示当前搜索引擎图标，点击弹出引擎菜单快速切换（默认底栏与悬浮三段式都有；菜单用抽象的 AppGlassPopup，与其他弹出菜单同一套材质，键盘不收起；输入时一律向上弹，不被键盘遮挡）
- 新增： 搜索引擎弹窗末尾新增「自定义」行，点击弹出添加框（引擎名 + 引擎地址，%s 代表关键词），保存后固化为引擎列表选项并自动选中；自定义引擎可在列表里删除；旧版单个自定义模板自动迁移成列表第一项
- 修复： 顶部加载进度条被状态栏 / 顶部渐进模糊采样而糊掉；进度条移到整页采集层与模糊带之外的最上层
- 修复： 回到主页（页面被盖在同一标签下面）后媒体仍在播放：主页盖住页面期间拦住并暂停媒体（Gecko 在 onPlay 补暂停；WebView 脚本暂停 + 监听 play 事件），页面还原 / 重新加载后解除
- 修复： 悬浮三段式从网页点主页按钮回到主页后，后退按钮仍置灰；现与默认底栏一致，可点后退还原刚才的页面
- 修复： 自定义起始页为默认主页时，从正在播放媒体的网页点主页按钮 / 返回到主页，页面在下面继续播放；现在回到主页即暂停媒体
- 修复： Cloudflare 站点滑动 / 刷新时偶发的空响应 502 / 503 / 504 / 52x 不再直接弹出错误页，先静默重试最多 2 次（间隔 0.7s / 1.8s），仍失败才显示
- 调整： 状态栏渐进模糊在状态栏下沿以下再向下渐隐 14dp，盖住状态栏与网页之间的分割白块
- 修复： 悬浮三段式下沉背景（底部渐进模糊）高度向上略增 2dp，压住与网页底栏接缝处可能出现的细分割线
- 新增： 引导页第一屏加语言选择（跟随系统 / English / 简体中文 / 繁體中文），选后自动重启
- 新增： WebView 网页态状态栏背景改为与顶栏同款的 miuix 渐进模糊（自上而下由强到弱），边缘拉伸采样网页顶部边缘；显示时机不变（初始状态显示，下滑淡出），悬浮默认栏 / 悬浮三段式 / 固定底栏均适用；Gecko 不变
- 修复： 柔光玻璃（非 miuix 默认模板）下通栏 sheet 左右边缘被当成玻璃边缘折射，露出一条清晰的原页面（边缘错位）；玻璃面板改为向两侧各多铺一段到屏幕外，折射边缘落在屏外，顶部圆角仍保留
- 新增： 悬浮三段式沉到底部让出的那一行背景由纯色改为渐进模糊（direction = Bottom，贴底最强、向上渐隐），高度随让位动画伸缩，边缘拉伸采样网页底部边缘
- 新增： 历史页每条记录左侧加站点图标

- 调整：悬浮三段式导航栏与默认样式一致：下滑缩成胶囊时状态栏留白随之收起，网页铺满屏幕顶

- 优化：历史页图标按域名共用，不重复加载；未缓存的行延迟 150ms 再请求，快速滑动不排队
- 优化： `miuix-sync.sh` 导入兜底改为逐项检查，重复运行不重复添加

- 修复：上游 miuix 不再导入 `asPaddingValues`，新补丁已在构建脚本里补上
- 修复： 补全 19 条英文翻译，包括"网页增强"设置行的过期译文

## [2.1.76] 
- 安全：网页 `intent://` 交给其他应用前统一清洗（`WebIntentSanitizer`）：去掉全部 URI 授权标志、拒绝 `content:` / `file:` data、清空 clipData / component / selector。浏览器标签和轻应用两处都走它。
- 安全：移除从未使用的 FileProvider 及 `file_paths.xml`（原先把整个 files 目录都声明成可共享）。
- 安全：`allowBackup` 改为 false，新增文件不再默认进云备份 / adb 备份。
- 安全：运行日志和崩溃日志里的网址抹掉 query / fragment；无痕标签不再写运行日志（页面、错误、console）。
- 安全：应用自己访问固定端点（发布信息、AMO 扩展商店、Floccus 包、GitHub 加速探测）一律只允许 https，重定向降级到 http 也拒绝（`HttpFetcher.Options.httpsOnly` / `HttpFetcher.requireHttps`）；更新安装包只从 https 地址下载，否则退回打开发布页。
- 安全：从链接安装拓展包，公网地址必须 https，本机 / 局域网（localhost、回环、私网段、.local）仍可用 http。
- 安全：WebView 和 Gecko 的「USB 远程调试」不再跨启动保存，冷启动时自动关闭；开关说明里已注明。
- 安全：更新安装包下载完成后校验 SHA-256（`UpdateIntegrity`）。期望哈希单独**直连** api.github.com（https）取 release 资产的 digest——镜像和镜像给出的发布列表都不可信；对不上就删除安装包、报失败，不进入「可安装」状态。直连 GitHub 不通取不到期望值时照常下载，由系统安装器校验签名。
- 安全：油猴 `GM_notification` 的点击经 exported 的 MainActivity 进入，现在每条通知带随机令牌，令牌对不上的 intent（其他应用伪造的点击）一律忽略。

## [2.1.75] cold start: extensions load after the first page
- 优化：WebView 拓展不再在冷启动期间预热 / 装配，改为「首页加载成功后」晚加载（`ExtStartupGate`）：主页 → 界面出来后 600ms 且主线程空闲；网页 → 第一个网页 onPageFinished 后 300ms（最多等 5s）。开闸后后台线程预热 → 主线程给已有标签补装 → 错开拉起后台页。开闸前拓展系统在热路径上视为不存在（`webExtensionsOrNull` 返回 null），首页的请求 / 导航不经过任何拓展逻辑。前台已加载的页面若有 content script 匹配，会重载一次让拓展生效（`BrowserTab.RELOAD_AFTER_LATE_EXT` 可关）。
- 修复：首个标签在主线程等拓展预热线程持有的锁（日志里约 1.2 秒）；BrowserScreen / 对话框宿主在首次组合里提前创建拓展系统。
- 优化：每个标签创建时在主线程读 asset（`mafari_blob_cache.js`、GM relay）改为只读一次，并由启动预热线程提前读好；`TabBlob.cleanStaleFiles` 的缓存目录扫描移到后台线程。
## [2.1.75]
- 调整：页面增强现在控制范围涵盖拓展（webview实验性）
- 优化：冷启动加载流程优化，禁用项目不再预热加载
- 调整：无痕浏览开启后固化，直到手动取消
##

- **The bar-detection also recognises bottom input boxes and submit buttons** (chat composers, comment boxes, checkout "submit order" bars): a visible input / textarea / contenteditable or a submit button inside a fixed (or bottom-sticky) container that is >= 60% wide and sits at the bottom of the viewport now counts as a page bottom bar, so the split bar yields the row instead of covering it. Same logic in `PageBottomBar.kt` (WebView) and `scroll-metrics.js` (Gecko).
- **Long-press on the address pill opens the start page** (follows Settings → Customize home → Custom start page, same as the home button) instead of opening a new tab. The pill plays an elastic shrink-then-overshoot pop while it opens.
- **The compact title pill (shown while scrolling) is lower**: 32dp → 26dp, corner 16dp → 13dp.
- **WebView debug: new "Record page performance" switch** (page performance section, default on = previous behaviour). When off, FCP / LCP and new entries are no longer collected; existing records are kept.
- **WebView debug: the "Preconnect" info line now says which path is available** (queued `enqueuePreconnect`, direct `preconnect`, or neither / no multi-profile) instead of a bare "not supported". `enqueuePreconnect` only exists since androidx.webkit 1.17.0-alpha04, so a system WebView that is not new enough reports it as unsupported even when it is the latest installed one.
- **Cold start: WebView extensions no longer block the first frame / first tab.** Previously the first WebView tab built the extension system, read every extension's state + manifest, read the shim and read / bundled every content script **on the main thread** before the first page could load. Now `StartupCoordinator.prewarmExtensions` does all of that on a background thread right after process creation (`ExtensionSystem.prewarm`, `WebViewExtensionHost.prewarm`); `ExtensionInjection.build` is split into `prepare` (file reads, bundling, localisation; cached per extension, invalidated on install / enable / disable / uninstall, permission or dynamic-script change) and `finish` (per-tab string assembly with the tab id), so the main thread only concatenates. Output is byte-identical to before (`ExtensionInjectionTest.prepareThenFinishMatchesBuildForEveryTab`).
- **Cold start: extension background pages start when the main thread is idle and are staggered** (200 ms apart, 3 s idle timeout) instead of all being created in one main-thread burst 1.5 s after the first frame. The start delay itself is unchanged; a delayed start re-checks that the extension is still enabled and not already running.
- Not compiled here (no Android toolchain).

## [2.1.70]
## WebView extensions: blank popups (Dark Reader / Tampermonkey)

- **Dark Reader popup was blank.** `chrome.extension` in the page shim was the raw object, not wrapped by `cbObj`, so `chrome.extension.isAllowedFileSchemeAccess(cb)` / `isAllowedIncognitoAccess(cb)` never called their callback. Dark Reader's `collectData()` does `Promise.all([... new Promise(r => chrome.extension.isAllowedFileSchemeAccess(r)) ...])`, so on Firefox (port `getData`) the background never answered and the popup stayed empty. `chrome.extension` is now `cbObj(ext)`; promise-style `browser.extension.*` is unchanged.
- **`runtime.sendMessage` no longer rejects with `NO_RECEIVER` when a listener exists but does not respond** (Firefox semantics: resolves `undefined`). Only "no listener at all / undeliverable" is `NO_RECEIVER`. The shim now replies `{noResponse:true}` (listener present, no answer) vs `{noReceiver:true}` (no listener); `MessageBroker` resolves `undefined` when every target finished without a real reply and at least one had a listener. A real reply from any context still wins. Tampermonkey's popup sends fire-and-forget messages and then reads data over a Port; the rejection surfaced as "unable to load tree".
- Diagnostics: a `listener present but no response` line is logged for `noResponse` replies.
- Tests: `ext-shim-test` (chrome.extension callback style, noResponse reply), `MessageBrokerTest.listenerWithoutResponseResolvesUndefinedNotNoReceiver`. Not compiled for Android here. Two shim tests (`windows.create` UNSUPPORTED, API wiring list) already failed in the uploaded tree and are unchanged.

## WebView adoption, part 2: incognito Profile, WebMessageListener bridges

- **Incognito tabs use a separate WebView Profile** (`IncognitoProfile`, `MULTI_PROFILE`). The tab's WebView is bound with `setProfile` right after creation (incognito is fixed at tab creation, which is already how `createTab` uses it). Cookies, cache, localStorage / IndexedDB, service workers and site permissions are isolated from the default profile; logging in inside an incognito tab now persists for that session (the old process-wide `setAcceptCookie(false)` flip blocked all cookies). When the last bound WebView is destroyed the whole profile is deleted (retry once; leftovers from a killed process are removed on first incognito use, plus a sweep after the UI is shown). Without `MULTI_PROFILE` the old behaviour is kept.
- Cookie access that used the global `CookieManager` is now profile-aware: `applyPrivacy`, initial tab setup, `GmBridge` (GM_cookie / `GM_xmlhttpRequest` cookies) and the temp WebView of `window.open` (bound to the opener's profile). Cookie backup reads the default profile path and is unchanged; incognito downloads still send no cookies (`withCookies = !tab.incognito`).
- **One-way bridges moved to `WebMessageListener`** (`OneWayBridge`): `MafariTr` (page translation) and `MafariElement` (ad marking long-press) now only accept messages from the main frame with an http(s) origin, string payloads under a length cap. `addJavascriptInterface` remains as the fallback when `WEB_MESSAGE_LISTENER` is unsupported; the page scripts feature-detect `postMessage` vs the old method (`mafari_translate.js` and its Gecko copy kept identical; node test added).
- Not converted (they need a synchronous return value): `MafariAdblock.css`, `MafariFp.fp` (fallback only), `MafariBlob.begin` / chunk streaming. Tests: `OneWayBridgeTest`.
- Not compiled here; see the delivery notes for the device checklist.

## WebView adoption: render-process recovery, UA client hints, async startup

- **Main tabs now survive a renderer crash / OOM kill.** `TabWebViewSetup` handles `onRenderProcessGone` (returns `true`, so the app is no longer taken down with the renderer). `BrowserState.replaceCrashedTab` swaps in a fresh tab at the same position, keeping URL / title / desktop mode / opener chain / `tabs` row key. A foreground tab shows the existing "page crashed" error page (`ErrorPages.crashed`) and waits for Retry (no auto-reload, so a page that crashes on load cannot loop); a background tab becomes a pending-restore tab and loads when switched to.
- **UA client hints follow the UA string.** New `UaClientHints` derives platform / mobile from the effective UA and applies `WebSettingsCompat.setUserAgentMetadata` (`USER_AGENT_METADATA`) after every `userAgentString` change, so `Sec-CH-UA-Mobile` / `Sec-CH-UA-Platform` / `navigator.userAgentData` no longer contradict desktop mode or a custom UA. When the target UA has the same platform and mobile flag as the system default it is left to WebView (the reduced UA's Android version is frozen and less accurate). Brand list untouched. Test: `UaClientHintsTest`.
- **Async WebView start-up.** New `WebViewStartup` calls `WebViewCompat.startUpWebView` from `Application.onCreate` (main process, WebView default engine only). The cold-start content gate (`StartupCoordinator.awaitContentReady`) waits for it (<= 1.5 s, in parallel with the encrypted-DB warm-up), so the first `BrowserTab` WebView is created only after start-up finished; if it never finishes or is unsupported the old synchronous behaviour applies.
- Not compiled here; `startUpWebView` / `UserAgentMetadata` signatures are written from the androidx.webkit docs, see the device checklist in the delivery notes.

## WebView GM channel: step 1c (legacy bridge only on demand, `@connect`)
## [2.1.68]

- Isolated-world devices no longer expose `MafariGM` to page JS: `setupWebView` only creates the shared `GmBridge`; `TabScripts.ensureLegacyBridge()` attaches the `addJavascriptInterface` bridge only when the system WebView lacks isolated worlds or the channel failed to install.
- `TabScripts.injectMissing` skips late `evaluateJavascript` injection while the channel is active (such a script would have neither bridge nor relay).
- New `GmConnectPolicy` (pure JVM, same rules as the Gecko background page): `@connect` is enforced for `GM_xmlhttpRequest` (every redirect hop re-checked) and, more strictly, `GM_cookie` on the channel path. Private/LAN hosts need an explicit `@connect`.
- Script quick menu subtitle now shows the runtime environment after the running count ("N scripts running · Isolated-world channel" / "· In-page bridge", the latter with a red "!" that toasts an unsafe warning and advises updating WebView): `TabScripts.bridgeMode()` reports isolated world when the GM channel (or Gecko relay) is in use and in-page when the legacy `MafariGM` bridge is attached.
- Tests: `GmConnectPolicyTest`. Not compiled for Android here; see the device checklist in `docs/WEBVIEW_GM_CHANNEL.md`.

## androidx.webkit 1.19.0-alpha02 + true isolated worlds

- Bumped `androidx.webkit` 1.18.0 -> 1.19.0-alpha02.
- Content scripts and the message bridge now live in a per-extension `JavaScriptExecutionWorld` (needs `JS_INJECTION_IN_FRAME_AND_WORLD`; falls back to the old page-world path otherwise). `world: "MAIN"` scripts go to the page world without a bridge or extension APIs.
- `scripting.executeScript` (ISOLATED) runs in that world via `JavaScriptReplyProxy.executeJavaScript` when the extension already has a content script on the tab; otherwise it falls back to the page world.
- Shim: `mainWorld` / `isolatedWorld` modes; `browser`/`chrome` become globals only inside the isolated world.
- Not wired: `Profile.configureIsolatedSites` (experimental, opt-in) added in 1.19.0-alpha02.


## WebExtension adapter follow-up

- Added the `webRequest.onBeforeRequest` blocking decision path for `cancel` and `redirectUrl`, with a bounded 350 ms wait on WebView's request IO callback and fail-open timeout behavior.
- Bound blocking replies to the extension page context that registered a matching blocking listener. This prevents unrelated popup/options/background contexts from sending an empty reply that wins the same extension's request decision.
- Revalidated the responding extension's enabled state, `webRequest` / `webRequestBlocking` grants, original host access, and redirect target host access before applying a decision.
- Validated `webRequest` URL filters and rejected unsupported `extraInfoSpec` values instead of silently pretending to support request/response header mutation.
- Expanded the Mafari-only `browser.mafari.userscripts` / `chrome.mafari.userscripts` API with source URL install, per-script refresh, batch refresh, and auto-update mode accessors. The API is restricted to extension pages and the explicit `mafariScripts` permission.
- Updated the WebExtension compatibility matrix and added API usage documentation.


## WebExtension adapter continued implementation

- Added MV3 `declarativeNetRequest` dynamic rule storage and execution for `block`, `redirect.url`, and `allow`, with URL/resource-type/tab/method conditions, validation, a 5,000-rule cap, and persistent per-extension rules. Static rulesets and advanced conditions remain unsupported.
- Added the standard `browser.userScripts` / `chrome.userScripts` facade (`register`, `getScripts`, `update`, `unregister`) backed by the existing dynamic content-script injector; supports inline code and extension files with host-pattern validation.
- Added `webRequest.onBeforeRedirect` for Mafari-applied blocking redirects; blocked requests emit `onErrorOccurred`. Main-frame `onResponseStarted` is approximated from `onPageCommitVisible`; request/response headers and subresource response phases remain unavailable in WebView.
- Buffered early `storage.onChanged` notifications briefly so a background page that registers its listeners just after startup does not miss the first storage changes.
- Reduced the default `runtime.sendMessage` response timeout from 30 s to 10 s, added target-context timeout diagnostics, and release pending deliveries when an endpoint is destroyed.
- Updated compatibility matrix and documented the exact supported subsets and WebView limitations.


## WebExtension runtime context discovery

- Added Manifest V3 `runtime.getContexts(filter)` for querying the current extension's live background, popup, options and content-script contexts.
- Added context type, context ID, document URL/origin, frame, tab, window and incognito filtering; document IDs are Mafari host-generated identifiers rather than Chromium-native document tokens.
- Changed the unimplemented `runtime.setUninstallURL()` from a silent no-op to an explicit `UNSUPPORTED` rejection.
- Added tests for own-extension isolation, context filters and malformed filter rejection.

- Added a constrained MV2 `runtime.getBackgroundPage` bridge descriptor for non-background extension pages; MV3 correctly rejects the deprecated background-page API. The descriptor is not a cross-WebView `Window` object.

- Exposed synchronous manifest-backed `runtime.getVersion()`.

## WebExtension API continuation: offscreen, tabs capture, messaging and scripting

- Added partial MV3 `offscreen` support backed by one hidden extension-origin WebView per extension: `createDocument`, `closeDocument`, and `hasDocument`; creation waits for load plus bridge handshake, and `runtime.getContexts` reports `OFFSCREEN_DOCUMENT`.
- Restricted offscreen page shims to the `runtime` namespace and validated the declared `offscreen` permission, MV3 manifest, extension-page caller, packaged relative HTML path, reason enum and justification.
- Added `tabs.captureVisibleTab` for the active WebView viewport, returning PNG/JPEG data URLs; host permission or a current `activeTab` grant is required. Capture is bounded to 4 megapixels and uses WebView view drawing rather than compositor capture.
- Added target tab metadata to `tabs.sendMessage` sender objects, implemented single-window `tabs.onHighlighted` dispatch on tab activation, and explicitly rejected documentId-based message routing.
- Tightened scripting target validation: unsupported all-frame, non-main-frame and documentId injection requests now fail explicitly; CSS USER cascade origin is rejected rather than silently treated as AUTHOR.
- Corrected runtime message delivery so a listener that receives a message but never responds does not fabricate a successful undefined reply; explicit sync replies, returned true and Promise replies remain supported.
- Updated API compatibility notes and added unit coverage for capture options, sender metadata and unsupported scripting targets.
- Chrome offscreen reason-specific lifecycle behavior, true isolated worlds, multi-frame injection and compositor-level capture remain unsupported.
