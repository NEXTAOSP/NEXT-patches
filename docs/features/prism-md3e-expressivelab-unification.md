# Prism 默认 MD3E 全面重构（JustForPixel-ExpressiveLab 现代 M3E + 取消 MD3E 特判）

## 1. 背景与目标

1. **替换默认 MD3E 实现**：基于 MIT 开源的 [JustForPixel-ExpressiveLab](https://github.com/mohdamaan1/JustForPixel-ExpressiveLab) 与 AOSP `material3-android 1.5.0-alpha16` 官方 Material 3 Expressive API，全面升级 `prism-core` 的默认 MD3E 主题。
2. **彻底取消 MD3E 特判**：设置首页、Spa Compose 页面、XML 子页与 Prism Studio 不再把 `md3-expressive` 当作“跳过 Prism 走原版”的特例；MD3E 与 Win10 Metro / 其他 `.prism` 主题一样走同一套 Prism 渲染管线。
3. **保留官方现代带符号 Switch，去除额外非规范弹簧动画**：
   - `Switch` 保持官方原版 MD3E 带 ✓/✕ 符号的现代样式（`UwuNativeMd3eSwitch`）；
   - 动效统一采用 `JustForPixel-ExpressiveLab` 的 `TactileMotionTokens`（`bouncySpring` / `gentleSpring`）与官方 `MotionScheme.expressive()`，移除此前自定义叠加的冗余动画。

---

## 2. 六大现代 M3 Expressive 控件升级

| 控件 | 重构后现代 M3E 实现 |
| --- | --- |
| **图标系统** | 在 `prism-core` 引入 `androidx.compose.material_material-icons-extended`，`PrismIcons` 优先将语义名与旧符号映射为官方 `Icons.Rounded.*` 矢量图标，彻底消除 Unicode 字符混排与 `"•••"` 纯文本按钮 |
| **顶栏 (TopAppBar)** | 分离 `navigationIcon`（左上角 `surfaceContainerHighest` 圆形底托 `FilledTonalIconButton` + `Icons.Rounded.ArrowBack`）与右侧 `actions`（最多平铺 2 个官方图标，超出折叠至 `Icons.Rounded.MoreVert` 菜单，圆角 `16dp`）+ 粗体大标题 |
| **底栏 (Bottom Bar)** | 移植 `ExpressiveFloatingBottomBar`（悬浮胶囊 `CircleShape`、`surfaceContainerHighest` + 8dp 阴影、选中项 `primaryContainer` 胶囊、按压圆角 `25dp ↔ 12dp` + `0.86f` 缩放） |
| **设置列表 (List)** | `SegmentedListItem` 语义卡片：`surfaceBright` on `surfaceContainer`，首尾 `24dp` 大圆角、中间 `4dp` 小圆角 + `2dp` 缝隙，按压时实时圆角形变至 `12dp`，自然紧凑行高（`minHeight = 56dp`） |
| **滑块 (Slider)** | 移植 `ExpressiveWavySlider`（官方 `LinearWavyProgressIndicator` + 粗轨道 + 竖条胶囊滑块 + 动态轨道缺口 + 端点圆点） |
| **按钮 & 单选组 (Choice)** | 移植 `ToggleSegmentRow`（选项 ≤ 4 且简短时直接渲染为带缝隙、点击挤压邻居、圆角 `24dp ↔ 12dp` 形变的现代物理挤压按钮组；长选项列表改为整行可点 + 标准居中 M3E 单选 `AlertDialog`） |
| **进度条 / 加载** | 封装官方 `LinearWavyProgressIndicator` 与 35 多边形形变 `LoadingIndicator`（`ExpressiveLoadingIndicator`）供 Prism 引擎与宿主统一调用 |
| **开关 (Switch)** | 保留官方原版 MD3E 带 ✓/✕ 符号的现代开关 `UwuNativeMd3eSwitch` |

---

## 3. 统一管线（取消 MD3E 特判）

- `BaselineMd3eArchetype` 与 `themes/md3-expressive/{archetype.json, tokens.json}` 完全对齐（`shell = floating_capsule`、`corner = 24`、`tilePressedCorner = 12`、`gap = 2`、`outerPadding = 16`）。
- `PrismTopLevelHomepageHost.kt`：不再为 MD3E 单独维护第二套 `MistFreeFlowHomepage`，直接统一走 `PrismHost(shell, archetype)`。
- `PrismSpaCompat.kt` / `SettingsTheme.kt` / `PrismSettingsStyler.kt`：移除对 `BaselineMd3eArchetype` 的“跳过特判”，统一按当前激活的 `PrismArchetype` 渲染。
