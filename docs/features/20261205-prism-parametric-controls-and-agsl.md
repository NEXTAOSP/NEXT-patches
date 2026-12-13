# PrismEngine 全参数化控件配方与沙盒 AGSL 着色器

- 日期：2026-12-05
- 范围：`:prism-core`、`:prism-runtime`、三套内置/示范主题包（`md3-expressive`、`win10-metro`、`hyperos-miuix`）、上游 `/data/OpenMIUI` 与本仓规范文档

## 1. 背景与目标

为了让未来全新 OS 风格（例如 iOS 27 或自定义液态/光学质感主题）能够**仅通过 `.prism` 主题包实现、无需改动 PrismEngine 引擎代码**，同时守住沙盒安全与默认 120fps 零开销红线，引入两项底层能力：

1. **全参数化控件配方（`controlRecipe`）**：将 `Switch`、`Slider`、`Choice` 的几何尺寸、圆角、边框、按压拉伸、阴影、开关图标与选项形式全部数据化，由 `:prism-core` 统一参数化渲染器绘制；旧 `controls` 枚举（`expressive` / `angular_flat` / `hyper_smooth`）作为内置预设继续向后兼容。
2. **沙盒 AGSL 像素着色器（`shaders/<name>.agsl`）**：允许 `.prism` 主题包携带标准 Android 13+ AGSL 文本（单文件上限 32 KiB，UTF-8 且禁止空字节），通过 `archetype.json` 的 `shaders` 字段绑定到表面/胶囊槽位，运行时经 `RuntimeShader` + `RenderEffect.createRuntimeShaderEffect(shader, "content")` 在 GPU 像素管线沙盒执行，编译失败按内容哈希缓存并静默回退，未绑定时零额外开销。

## 2. 架构与关键改动

### 2.1 `:prism-core`
- `Archetype.kt`：新增 `ControlStyle.HyperSmooth`、`SwitchRecipe`、`SliderRecipe`、`ChoiceRecipe`、`ControlRecipe`（含 `Expressive` / `AngularFlat` / `HyperSmooth` 预设与 `fromStyle()`）及 `ShaderBindings(surface, capsule)`，接入 `LayoutRecipe`。
- `ParametricControls.kt`：实现 `ParametricSwitch`、`ParametricSlider`、`ParametricChoiceControl`，完全由 `ControlRecipe` 驱动绘制与物理交互（含按压拇指弹性拉伸、轨道填充、边框、可选状态图标及单选/滑块样式）。
- `PrismShaderSurface.kt`：实现 `PrismAgslCache` 与 `Modifier.prismAgslEffect(...)`，按着色器声明条件传入标准 uniform（`resolution`、`corner`、`press`、`accentColor`），失败源码按哈希缓存跳过避免逐帧重试。
- `SemanticRenderer.kt` & `RecipeSurface.kt`：统一 `SlotKind.Control` 走参数化渲染器；将 `recipe.shaders.surface` / `recipe.shaders.capsule` 与 `resourceLoader` 贯通到节点容器与悬浮胶囊底栏。

### 2.2 `:prism-runtime`
- `PackIo.kt`：支持校验与加载 `shaders/([a-z0-9_-]{1,48})\.agsl`（`MAX_SHADER = 32 * 1024`，UTF-8 且拦截空字节），存入 `resources[name]`。
- `PackContract.kt`：新增 `ControlContract.HyperSmooth`、`SwitchRecipeContract`、`SliderRecipeContract`、`ChoiceRecipeContract`、`ControlRecipeContract`、`ShaderBindingsContract`，在 `ArchetypeContract.compile()` 中编译可选 `controlRecipe` 与 `shaders`。

### 2.3 三套主题包按新规范重写
- `md3-expressive`：`shell: floating_capsule` + 显式 MD3E `controlRecipe`（`tokens.json` 卡片间距 `gap: 2`），同步重打包 `bundled-themes/md3-expressive.prism`。
- `win10-metro`：全局采用 Win10 Mobile Settings UI（`panorama_pivot` + `vertical_list` + 显式直角 `controlRecipe`），并在 `apps/org.prismengine.studio/archetype.json` 保留 Studio 磁贴网格。
- `hyperos-miuix`：显式 HyperOS / Miuix `controlRecipe`（弹性拉伸拇指 + 粗胶囊滑块），附带 `shaders/hyper_sheen.agsl` 并在 `archetype.json` 中通过 `"shaders": { "capsule": "hyper_sheen" }` 绑定胶囊高光着色器。

### 2.4 规范文档同步
- 上游 `/data/OpenMIUI/docs/prism-engine-architecture.md`、`/data/OpenMIUI/docs/prism-pack-v1.md`、`/data/OpenMIUI/AGENTS.md` 已同步补充 `controlRecipe` 与 `shaders/*.agsl` 规范与架构约束。
- 本仓 `docs/prism-engine/INDEX.md` 已记录落地条目。

## 3. 验证状态

- **静态与打包校验**：
  - `source/external/aurora-prism-engine` ↔ `vendor/auroraos/prism-engine`、`source/external/aurora-prism-studio` ↔ `vendor/auroraos/prism-studio` 三套主题目录 `diff -ru` 零差异。
  - 三套 `.prism` 主题包（`out/md3-expressive.prism`、`out/win10-metro.prism`、`out/hyperos-miuix.prism`）及内置 `bundled-themes/md3-expressive.prism` 均已重新打包并通过 JSON 解析与内容检查（`md3-expressive` 含 `floating_capsule` + `controlRecipe` + `gap: 2`；`win10-metro` 含 `panorama_pivot` + `controlRecipe` + `apps/org.prismengine.studio/archetype.json`；`hyperos-miuix` 含 `controlRecipe` + `shaders.capsule = hyper_sheen` + `shaders/hyper_sheen.agsl`）。
- **独立后台编译（`uwu_cerro-cp2a-user`）**：
  - `uni -j8 aurora_prism_core aurora_prism_runtime uwuComposeSettingsLib SpaLib uwuSettingsExt AuroraPrismStudio` 退出码 `0`（`/tmp/uni-agsl-param.log`）。
- **产物签名、DEX 符号与资源复查**：
  - `system_ext/priv-app/AuroraPrismStudio/AuroraPrismStudio.apk`（6.5 MiB）与 `system_ext/priv-app/uwuSettingsExt/uwuSettingsExt.apk`（97 MiB）均通过 `apksigner verify --verbose`（v3 签名校验通过）。
  - 两个 APK 的 DEX 均包含 `ParametricSwitch`、`ParametricSlider`、`ParametricChoiceControl`、`PrismAgslCache`、`NovaFloatingCapsuleBar`、`ControlRecipe`、`ShaderBindings`。
  - `AuroraPrismStudio.apk` 内 `assets/md3-expressive.prism` 已确认为新版（`floating_capsule`、`controlRecipe`、`gap: 2`）。
- **真机初步验证（`cerro` / `NX721J` / `320243913409`）**：
  - 已通过 `adb install -r -d` 安装新版 `AuroraPrismStudio.apk` 与 `uwuSettingsExt.apk`，并将三套 `.prism` 推送至 `/sdcard/Download/`。
  - 冷启动 `org.prismengine.studio` 存活（PID `18984`），`AndroidRuntime:E` 无崩溃。
  - **待用户实机交互验收**：在 Prism Studio 中逐一导入切换 `md3-expressive.prism`、`win10-metro.prism`、`hyperos-miuix.prism`，人工目视确认参数化控件形态、悬浮胶囊交互及 `hyper_sheen.agsl` 着色器渲染效果。
