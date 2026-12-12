# Miuix 上游锁定与补丁说明

当前锁定提交：`302bd32e811edee44f91095d6d8b87d26f68294b`（github.com/compose-miuix-ui/miuix，main，2026-11-28）。

## 工作流

```bash
bash tools/miuix-sync.sh          # 拉取 miuix.ref 里的 commit 并按顺序应用 tools/miuix-patches/*.patch
bash tools/miuix-export-patches.sh # 在 third_party/miuix 里改完后重新导出补丁
```

`third_party/miuix` 通过 Gradle `includeBuild` 参与构建；版本号直接读上游 `BuildConfig.kt`。

## 本轮改动

- 从旧基线 `07d48590` 升到 `302bd32e`，16 个补丁全部重新对齐。
- 上游 `GlassBottomSheet` 已实现顶部渐进模糊头部（`progressiveBlur = true`）。删除本地 `immersive` 布局补丁和 `AppMaterial` 里自绘的顶部渐进模糊带 / 取样层 / 滚动同步，改用上游实现；`LocalBottomSheetInsets` 由上游的浮层头部继续提供给内容。
- 上游移除了旧 `miuix-icons` / `miuix-glass-icons`，改为 `miuix-icons-symbol` 可变字重图标。App 的图标全部迁移到 `MiuixIcons.Symbol.*`，删除了三份手工拷贝的旧玻璃图标。
- 级联菜单从 `WindowCascadingListPopup` 换成上游最新的 `GlassIconDropdownMenu`（锚点形变展开 + 二级菜单形变），书架排序、书源搜索/发现、听书语音引擎三处统一走 `AppMaterial.CascadingMenuHost`：
  - miuix-glass / 关闭模糊：`GlassIconDropdownMenu` + 自定义 `GlassPopupVisuals`；
  - 液态玻璃：同一个 `GlassIconDropdownMenu`，通过补丁新增的 `surface` 参数绘制 Kyant 液态面板。
- 菜单用全屏 `Popup` 承载，避免顶栏 / sheet 的局部布局把新弹层裁掉。
- 常见的「点击图标弹出」菜单（书架 / 阅读器 / 去广告 / 脚本 / 拓展 / 历史 / 地址栏搜索引擎）统一走 `AppGlassMenu`（新版 `GlassIconDropdownMenu`）；sheet、dialog 和设置页行点击菜单保持原样。
- 级联菜单在抽象层分页：每层首屏 20 条，底部「加载更多」每次再加 20 条，避免书源订阅过多时一次性组合上百行。

## 当前补丁

1. `glass-shader-padding-blur-padding`：折射 shader 使用逐边 padding。
2. `build`：`miuix.full` 开关、无 `.git` 回退、移除 dokka、baselineprofile 按需依赖、AndroidX 属性。
3. `glass-surface-alignStart-surface-marqueeItems-GlassPopupItem-marquee`：弹窗 / 下拉的 `surface`、`marqueeItems`。
4. `glass-GlassDragDeform`：拖拽形变。
5. `glass-0-pass`：模糊半径为 0 时跳过模糊 pass。
6. `preference-SwitchPreference`：点整行震动。
7. `glass-GlassSurfaceShading`：弹窗 / 对话框 / 抽屉全局折射与光影。
8. `glass-style-shading-material`：`GlassBottomSheet` / `GlassDialog` 的 `style` / `shading`，`material` 可为 null。
9. `glass-LocalBottomSheetInsets`：渐进模糊头部提供 `LocalBottomSheetInsets`。
10. `glass-GlassDialog-surface`：`GlassDialog` 自定义 surface。
11. `glass-surface`：级联菜单自定义面板 surface（液态玻璃）。
12. `glass-GlassBottomSheet-surface`：`GlassBottomSheet` 自定义 surface，与渐进模糊头部共存。
13. `glass-popup-corner-clamp`：弹窗形变时把弹簧过冲产生的负圆角夹到 0（修复整行下拉锚点收起闪退）。
14. `glass-anchor-bounds-icons`：普通点击菜单支持固定锚点边界，并让 `DropdownItem.icon` 显示在级联菜单行首。
15. `glass-open-up`：级联菜单可强制向上展开（地址栏搜索引擎菜单）。
16. `glass-open-up-placement`：向上展开的 placement 辅助函数。

## 验证

```bash
bash tools/miuix-sync.sh
ANDROID_HOME=/opt/android-sdk JAVA_HOME=/opt/jdk21 \
  ./gradlew --no-configuration-cache :app:assembleLiteArm64Debug
```

已通过：`compileLiteArm64DebugKotlin`、`assembleLiteArm64Debug`。
