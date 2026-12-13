# Prism 官方 Material 3 Expressive 主题（莫奈取色 + 深浅色）

> **日期**：2026-12-07  
> **状态**：源码接入 / 主题引擎与 Studio 源码编译通过 / 真机待验收  
> **范围**：`prism-core` 主题着色引擎、`PrismTheme` 入口、Prism Studio 窗口主题与主题包默认值  
> **依赖基线**：`androidx.compose.material3:material3:1.5.0-alpha16`（AOSP `prebuilts/sdk/current`）

---

## 1. 目标与旧实现问题

用户要求：严格按 Google 官方最新 Compose Material 3 Expressive 主题，把 Prism 主题做成**完整、纯正、有莫奈取色、深浅色切换正确**的一套。

旧实现有四个硬伤：

1. **色板算法不是官方的**：`PrismSeedColorScheme.kt` 用 HSL 近似生成少量角色，不是 Material Color Utilities 的 HCT/CAM16 色调板，和 Google 的 `ColorScheme.fromSeed` / 系统 Monet 观感不一致。
2. **角色不完整**：只生成十余个角色，`error*`、`surfaceContainer*`、`surfaceBright/Dim`、`inverse*`、`*Fixed` 等依赖 `lightColorScheme()` 默认值，主题包也只能覆盖 8 个角色。
3. **Monet 语义混乱**：`Dynamic` 只有在“不声明颜色”时才走 `dynamicLight/DarkColorScheme`；一旦声明任意角色就退回自研种子色板，且 `hostColorScheme` 不校验深浅模式。
4. **窗口层不是深色主题**：Prism Studio 的 XML 主题固定 `Theme.Material.Light` + 白底 + `windowLightStatusBar=true`，深色模式首帧白闪、状态栏图标反色错误。

---

## 2. 设计

### 2.1 三条官方颜色来源（`PrismMd3eTheme`）

`prism-core/src/main/kotlin/org/prismengine/core/PrismMd3eTheme.kt`

| 模式 | 颜色来源 | 说明 |
|---|---|---|
| `Baseline` | `PrismMd3eBaselinePalette` | 从 Compose `material3` 官方 token 表逐字节转写的 Material 3 Expressive 基线（浅色 `#6750A4` 紫、深色 `#D0BCFF`），等价于 `MaterialExpressiveTheme {}` 默认值 |
| `Dynamic` | `dynamicLightColorScheme()` / `dynamicDarkColorScheme()` | 系统 Monet 调色板（Android 12+ 由壁纸生成的 `android.R.color.system_*`）。取不到时退化为壁纸主色 + 色调板 |
| `Seed` | Material Color Utilities tonal spot | 官方 Material You 默认变体：primary=36、secondary=16、tertiary=hue+60/24、neutral=6、neutralVariant=8、error=hue25/84 |
| `Oled` | `Seed` + 纯黑中性面 | 强调色角色仍走官方色调表 |
| `Exact` | `Seed` + 种子色原样作为 `primary` | 保留 Win10 Metro 一类高饱和强调色；`onPrimary` 按种子色 L\* 取 tone 20/100 |

`PaletteMode` 新增 `Baseline`，旧包仍按 `Dynamic/Seed/Oled/Exact` 解析，JSON 契约不变。

### 2.2 官方 HCT/CAM16 引擎（`org.prismengine.core.colorutil`）

直接移植 Compose Material3 自带的官方实现（Apache-2.0，`androidx.compose.material3.internal.colorUtil`）：

- `Cam.kt`、`CamUtils.kt`、`Frame.kt`、`HctSolver.kt`
- 去掉对 `androidx.core.graphics.ColorUtils` 的依赖（本地 `argbFromXyz` + 位运算代替 `red/green/blue` 扩展），保持 `prism-core` 的 Soong 依赖不变
- `HctSolver.solveToInt(hue, chroma, tone)` 生成任意色调

### 2.3 完整 48 角色 + M3E 色调表

`buildTonal()` 为浅/深两套完整 `ColorScheme` 生成全部 48 个角色（含 `*Fixed`），色调取 Material Color Utilities 0.3.0 `MaterialDynamicColors` 的标准对比度表（M3E 规范，`on*Container` 使用 tone 30/90，而不是旧版 10/90）：

```text
primary 40/80        onPrimary 100/20      primaryContainer 90/30   onPrimaryContainer 30/90
secondary 40/80      onSecondary 100/20    secondaryContainer 90/30 onSecondaryContainer 30/90
tertiary 40/80       onTertiary 100/20     tertiaryContainer 90/30  onTertiaryContainer 30/90
error 40/80          onError 100/20        errorContainer 90/30     onErrorContainer 30/90
background 98/6      onBackground 10/90    surface 98/6             onSurface 10/90
surfaceVariant nv90/nv30                    onSurfaceVariant nv30/nv80
surfaceTint 40/80    inverseSurface n20/n90 inverseOnSurface n95/n20
outline nv50/nv60    outlineVariant nv80/nv30 scrim n0
surfaceBright n98/n24 surfaceDim n87/n6
surfaceContainerLowest n100/n4  Low n96/n10  Container n94/n12  High n92/n17  Highest n90/n22
*Fixed 90 / *FixedDim 80 / on*Fixed 10 / on*FixedVariant 30
```

### 2.4 深浅色正确切换

- `resolvePrismColorScheme()` 以 `isSystemInDarkTheme()` 为唯一真源，光源/深色两套角色分别生成；`uiMode` 变化由 Activity 重建自然触发。
- `hostColorScheme` 只在 `surface` 明度与当前模式一致（`matchesMode`）时采用，避免宿主未重建时把浅色板带进深色。
- 主题包的 `roles` / `darkRoles` 分别覆盖对应模式，且不再因为“声明了任意角色”就把 Monet 换成自研色板。
- Prism Studio：
  - `res/values/themes.xml` / `res/values-night/themes.xml` 拆成 DayNight 窗口壳，`windowBackground` 取 M3E 浅/深 surface（`#FEF7FF` / `#141218`），不再固定白底。
  - `enableEdgeToEdge()` + 夜间主题修正状态栏/导航栏图标。
  - `WallpaperManager.OnColorsChangedListener`（Android 12+）在系统壁纸取色变化时 `recreate()`，Monet 立即刷新，不需要杀进程。

### 2.5 字体、形状、动效

`PrismTheme`（`prism-core/.../PrismTheme.kt`）是唯一入口：

- `MaterialExpressiveTheme(colorScheme, motionScheme, shapes, typography)`，显式传参，宿主嵌套主题不会污染 Prism。
- `Shapes()`：官方 M3E 形状刻度。
- `Typography()`：官方 30 个文字样式，包含 M3E 新增的 15 个 `*Emphasized`。
- `MotionScheme.expressive()`：官方 M3E 弹簧动效，不再用逐屏 `tween` 伪造。
- `applyPrismFonts()` 同步覆写 15 个 Emphasized 样式，自定义字体不会在 M3E 组件里退回系统字体。

### 2.6 字体与图标的边界（现状）

**字体：完整（按 Compose 官方定义）。**

- Compose `material3:1.5.0-alpha16` 的官方 token 里，`TypefaceTokens.Brand` 与 `TypefaceTokens.Plain` 都等于 `FontFamily.SansSerif`；也就是说官方 M3E 主题的"品牌字体"就是系统 sans-serif（本 ROM 的 `fonts.xml` 中 `sans-serif` 首项为可变轴 Roboto，`RobotoFlex-Regular.ttf` 作为可选 family 同时存在）。
- 我们使用官方 `Typography()`，30 个样式（15 常规 + 15 Emphasized）的字号/行高/字距/字重全部来自 token；自定义字体通过 pack 的 `font`/`displayFont` 资源通道覆盖全部 30 个样式。
- 因此**没有额外捆绑字体文件**不是缺失：这正是 Compose 官方主题的行为；把 Google Sans/Product Sans 之类专有字体内置进 ROM 反而有许可问题。若以后要让 Prism 固定使用 Roboto Flex，应作为显式可选字体策略，而不是默认主题的一部分。

**图标：Compose 主题本身不含图标库；Prism 已通过"主题包自带图标字体"补齐（2026-12-07 追加）。**

- Compose `MaterialExpressiveTheme` 只提供 colorScheme / typography / shapes / motionScheme，Material Symbols 是独立字体/图标包。
- Prism 新增 `PrismAppearance.iconFont` + `iconMap`：主题包可携带任意 TTF，并把宿主传入的图标 token（字形或语义名）映射到字体码位；未命中时回退原有文本字形。
- 默认 `md3-expressive` 内置一份 60 码位的 Material Symbols 子集（约 81 KiB），Studio 的 `◇/≡/✦/↺` 等图标现在渲染为官方符号；自定义主题可整体替换字体与词汇表。
- 系统级全局图标（所有系统 drawable + 桌面图标）沿用 `system.icons.v1` 通道，并新增 Studio「系统图标」导入入口。
- 详见 [20261207-prism-icon-font-and-system-icons.md](20261207-prism-icon-font-and-system-icons.md)。

### 2.7 主题包默认值

`prism-studio/themes/md3-expressive`：

- `palette` 选项新增 `Baseline`，默认仍为 `Dynamic`（Monet）。
- `seed` 属性去掉 `dependsOn`，`Seed/Exact/Oled` 下都能直接改种子色（原实现选 Oled/Exact 时反而隐藏种子色）。
- `manifest.version` 2 → 3；`bundled-themes/*.prism` 重新打包。

---

## 3. 改动文件

| 文件 | 改动 |
|---|---|
| `prism-core/.../colorutil/{Cam,CamUtils,Frame,HctSolver}.kt` | 新增：官方 HCT/CAM16 移植（Apache-2.0） |
| `prism-core/.../PrismMd3eBaselinePalette.kt` | 新增：官方 Compose M3E 基线 48 角色 |
| `prism-core/.../PrismMd3eTheme.kt` | 新增：Baseline/Dynamic/Seed/Oled/Exact 与 Monet 取色 |
| `prism-core/.../PrismTheme.kt` | 新增：官方 Typography/Shapes/MotionScheme 主题入口 |
| `prism-core/.../Appearance.kt` | `PaletteMode` 增加 `Baseline` |
| `prism-core/.../RecipeSurface.kt` | `resolvePrismColorScheme` 重写；改用 `PrismTheme` + 官方 Typography |
| `prism-core/.../FontLoader.kt` | `applyPrismFonts` 覆盖 Emphasized 样式 |
| `prism-core/.../PrismSeedColorScheme.kt` | 删除（HSL 近似实现退出） |
| `prism-studio/.../StudioActivity.kt` | DayNight 窗口底色、去掉白闪、Monet 壁纸监听 |
| `prism-studio/src/main/res/values*/` | 新增 `themes.xml`、`colors.xml`、`values-night/` |
| `prism-studio/themes/md3-expressive/*` | 调色板选项、种子色属性、版本号 |

---

## 4. 验证

### 4.1 HCT 移植与官方 Material Color Utilities 对比（主机）

用 `@material/material-color-utilities@0.3.0`（Google 官方 TS 实现）作为参考，覆盖 5 个种子色 × 7 个 chroma（6/8/16/24/36/48/84）× 21 个 tone（0..100 步长 5）：

- **735/735 条色调值逐字节一致**（仅 5 行浮点日志格式不同）。
- 种子 `#4059A9` 的完整 48 角色浅/深方案与官方色调表参考输出**完全一致（diff 0 行）**。
- 官方基线浅色 `primary #6750A4`、深色 `primary #D0BCFF`、`surface #FEF7FF/#141218`、`onPrimaryContainer #4F378B/#EADDFF` 与 Compose `material3:1.5.0-alpha16` token 表一致。

### 4.2 编译

- 主机 `kotlinc`（AOSP `prebuilts` 自带 Compose 编译器）编译整个 `prism-core`：通过（仅存量 `largeTopAppBarColors` 弃用告警）。
- Soong（`aurora_cerro-cp2a-userdebug`，`logs/build-prism-md3e-20261207.log`）：
  - `aurora_prism_core` 21:45 重新产出，产物含 `PrismMd3eTheme`、`PrismMd3eBaselinePalette`、`colorutil/HctSolver`、`PrismThemeKt`：**通过**。
  - `aurora_prism_system_bridge` 21:46 产出：**通过**。
  - `AuroraPrismStudio` 首次构建暴露 `WallpaperManager` 只有 `Handler` 重载（已改为 `Handler(Looper.getMainLooper())`）。修复后用 Soong 生成的 `classpath.rsp` + `kotlinc-build.xml` 以完全相同参数单独编译三个 studio 源文件：**通过**（`out/studio-check`）；`prism-system-bridge` 同样单独编译：**通过**（`out/bridge-check`）。
  - `aapt2 compile` + `aapt2 link`（API 37 framework、minSdk 33）：**通过**，`values-night/` 与 `PrismStudioTheme` 均被正确解析。
  - 同目录上另一个全量 ROM 构建（`systemimage systemextimage`）在 22:36 重新编译出新的 `AuroraPrismStudio.jar` 与 `package-res.apk`，说明修复后的 Studio 源码已被 Soong 接受；后续在 2026-12-08 04:07 的独立复跑中完成整包 APK（R8/signapk/Install，`BUILD_EXIT=0`）。
  - 用新 `aurora_prism_core` + 运行时对两份试用包执行 `PackIo.read`（含 `verifyDefaults` 全选项校验）：`md3-expressive.prism`、`md3e-baseline.prism` 均通过。

### 4.3 待真机验收

- 浅/深色切换整机往返（含 Studio 首帧、状态栏/导航栏图标、Recents 卡片）。
- 换壁纸后 `Dynamic` 主题颜色即时刷新。
- `Baseline / Seed / Oled / Exact` 四模式目视与对比度。
- `.prism` 包 `roles`/`darkRoles` 覆盖在浅/深两种模式下的表现。
- 图标字体与系统图标导入的真机效果（framework drawable / Launcher 即时刷新）。

---

## 5. 回滚

删除 `colorutil/`、`PrismMd3e*.kt`、`PrismTheme.kt`，恢复 `PrismSeedColorScheme.kt`、`Appearance.kt`、`RecipeSurface.kt`、`FontLoader.kt`、`StudioActivity.kt` 与 Studio `res/`，将 `md3-expressive` 版本回到 2 并重新打包 `bundled-themes`。

---

## 6. 许可与来源

- `colorutil/*`：AOSP Compose Material3 `androidx.compose.material3.internal.colorUtil`（Apache-2.0），保留原版权头；仅做包名与 `androidx.core` 依赖剥离。
- 色调表/变体：Material Color Utilities 0.3.0（Apache-2.0）。
- 基线 token：Compose `material3:1.5.0-alpha16` 生成的 `PaletteTokens`/`ColorLightTokens`/`ColorDarkTokens`（Apache-2.0）。
