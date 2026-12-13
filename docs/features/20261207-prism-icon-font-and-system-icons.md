# Prism 图标字体与系统全局图标库

> **日期**：2026-12-07  
> **状态**：源码接入 / 主机编译与包校验通过 / 真机待验收  
> **能力**：`.prism` 包携带图标字体 + 图标词汇表；Studio 导入全局系统图标库（类 uwuAOSP PUI）

---

## 1. 目标

上一轮把色板 / 字体 / 形状 / 动效做成了官方 Compose Material 3 Expressive，但图标仍是宿主传入的文本字形（`◇`、`≡`、`↺`…）。本轮按用户选择补齐两条图标链路：

1. **Prism UI 图标字体（方案 B）**：主题包可以携带任意图标字体，并用 `iconMap` 把宿主传的图标 token（字形或语义名）映射到字体码位；默认主题内置一份 Material Symbols 子集。
2. **系统全局图标库**：把主题包里的图标集导入并应用到**所有系统 drawable 与桌面图标**，类似 uwuAOSP PUI 的全局图标开关，但数据来自 `.prism` 包、运行时切换、无需刷 RRO。

---

## 2. Prism UI 图标字体

### 2.1 契约

`PrismAppearance`（`prism-core`）新增：

```kotlin
val iconFont: String = ""              // "" / 通用字体族 / resources/<sha256>.ttf
val iconMap: Map<String, Int> = emptyMap()   // 宿主图标 token -> Unicode 码位
```

`tokens.json` 对应字段（`TokensContract` 校验）：

```json
{
  "iconFont": "resources/<sha256>.ttf",
  "iconMap": { "◇": "e40a", "palette": "e40a", "↺": "f053" }
}
```

- `iconFont` 与 `font`/`displayFont` 共用 `validateFontSpec`，字体资源必须真实存在于包内（`PrismPack.compile` 的 `verifyFontResources` 校验）。
- `iconMap` 上限 512 项；键 1..64 字符且不含空白；值 1..6 位十六进制、码位 ≤ `0x10FFFF`。
- 老包 / 老宿主零影响：未声明 `iconFont` 时行为与之前完全一致。

### 2.2 渲染

- 新增 `PrismIcons.kt`：`PrismIconSpec`、`LocalPrismIconSpec`、`resolvePrismIcon()`。
- 解析顺序：**`iconMap` 命中且字体加载成功** → 用字体码位渲染；否则回落到原来的文本字形（`isRenderableIconGlyph`）；语义名在无字体时不渲染，避免把英文单词画进 UI。
- 覆盖全部 4 个图标出口：语义 Slot 图标、底部导航、Nova 导航胶囊、命令菜单。
- 字体通过 `resolvePrismFontFamily` 载入，`Typeface.CustomFallbackBuilder` 保留 `sans-serif` 回退：字体缺字时不会 tofu。

### 2.3 资源加载修复

此前 `PrismHost` 不携带 pack 资源加载器，Studio 自身预览里的 `font`/`displayFont`/图标字体实际都拿不到。本轮：

- 新增 `LocalPrismResourceLoader`（默认返回 `null`）。
- `PrismHost(..., resourceLoader = ...)` 提供一次，`PrismRecipeSurface` 优先用显式参数、否则读 CompositionLocal。
- Studio 传入 `{ name -> active?.resource(name) }`，主题包里所有字体/图标/着色器资源在 Studio 内即时生效。

### 2.4 默认主题内置的 Material Symbols 子集

- 来源：Google `material-design-icons` 仓库的 `MaterialSymbolsOutlined[FILL,GRAD,opsz,wght].ttf`（Apache-2.0），SHA-256 `f7837ba8…5282`。
- 用 `pyftsubset` 只保留 Prism 词汇表用到的 60 个码位（62 glyph），产物 **82,544 字节**（约 81 KiB），SHA-256 `1dfe5aa92ad6235b898eef858b66d56a1e5474da6b6faa2ca85efecbdef51da2`。
- 放在 `themes/md3-expressive/resources/<sha>.ttf`，`tokens.json` 同时给出 `iconMap`（字形 + 语义名两套键）。
- 默认主题的实测映射：`◇→palette`、`≡→tune`、`✦→auto_awesome`、`◎→science`、`◈→check_circle`、`↺→restart_alt`、`⌁→wifi`、`◫→dashboard`、`☾→bedtime`、`↗→bolt`、`◐→graphic_eq`、`≋→category`、`◉→radio_button_checked`、`ⓘ→info`、`↧→download`、`↥→upload`、`﹗→error`、`▤→description`、`⌕→search` 等。
- 自定义主题只需替换 `iconFont` 与 `iconMap`（可带自己的完整字体），即可得到完全不同的图标语言；包体积上限 32 MiB、单字体 16 MiB。

---

## 3. 系统全局图标库

### 3.1 既有通道（本轮复用，不重造）

`system.icons.v1` 早已存在：

| 文件 | 作用 |
|---|---|
| `PrismSystemBridge` | 把 `system/icons.json` 解包到 `/data/system/prism/active/icons/`，写 `system_map.json` / `launcher_map.json` |
| `frameworks/base/.../PrismIconRegistry.java` | 在 `ResourcesImpl.loadDrawable` 出口按 `<pkg>/<drawable>` 替换系统 drawable |
| `packages/apps/Launcher3/.../PrismLauncherIcons.kt` | 按包名替换桌面图标，切主题用 generation 状态键即时刷新 |

本轮补的是**作者侧/导入侧**：此前只能手工往包里塞 `system/icons.json` 和哈希资源，Studio 没有入口。

### 3.2 新增引擎 API

`prism-runtime`：

- `SystemIconSetImporter.read(InputStream): SystemIconSet` —— 解析 ZIP，校验包名/资源名/PNG/WebP 魔数/尺寸上限，按 SHA-256 内容寻址，输出 `SystemIconsSpec` + `resources` + 报告。
- `PrismPack.withSystemIcons(spec, resources)` —— 把图标集挂到包上：合并资源、写 `system/icons.json`、追加 `system.icons.v1` capability。
- `PrismPack.withoutSystemIcons()` —— 移除文档与 capability，系统恢复原生图标。

### 3.3 图标包 ZIP 格式

约定式（无需清单）：

```text
system/<包名>/<drawable>.png|webp     # 系统 drawable 覆盖，键为 "<包名>/<drawable>"
launcher/<包名>.png|webp              # 桌面图标覆盖，键为包名
```

或显式清单（优先）：

```json
{
  "system":   { "com.android.settings/ic_settings": "system/com.android.settings/ic_settings.png" },
  "launcher": { "com.android.settings": "launcher/com.android.settings.png" }
}
```

限制：条目 ≤ 2048、单图 ≤ 4 MiB、总包 ≤ 32 MiB、系统/桌面各 ≤ 512；只接受 PNG/WebP（**不接受 SVG/XML**，因为 framework 的 `loadDrawable` 钩子只解码静态位图，避免任何应用被注入可执行/属性解析 XML）。

### 3.4 Studio 入口

- 「主题」页新增「系统图标」集合：
  - 导入系统图标包（ZIP 选择器，`importSystemIcons`）。
  - 已启用状态：系统 N 个 / 桌面 M 个。
  - 恢复原生图标（`clearSystemIcons`）。
- 导入后走既有的 `publish → PrismSystemBridge.apply`：桥接暂存资源、递增 generation，framework/Launcher 在 2 s 节流内自动换图；开启 `safe_mode.flag` 时整条通道退出。

### 3.5 与 uwuAOSP PUI 的差异

| 维度 | PUI（uwuAOSP） | Prism 系统图标库 |
|---|---|---|
| 载体 | 预编译静态 RRO APK | `.prism` 包内 `system/icons.json` + 位图 |
| 切换 | 开关 / 重启 SystemUI | 运行时暂存 + generation，2 s 内生效 |
| 自定义 | 刷入新 RRO | Studio 导入 ZIP，随时更换 |
| 安全 | APK 安装面 | 只允许静态 PNG/WebP，内容寻址，失败回退原生 |

---

## 4. 改动文件

| 文件 | 改动 |
|---|---|
| `prism-core/.../Appearance.kt` | `iconFont` / `iconMap` |
| `prism-core/.../PrismIcons.kt` | 新增：图标词汇表、CompositionLocal、解析器 |
| `prism-core/.../SemanticRenderer.kt` | Slot 图标改走 `resolvePrismIcon` |
| `prism-core/.../RecipeSurface.kt` | 4 个图标出口；图标字体解析；`LocalPrismIconSpec`；资源加载器回落 |
| `prism-core/.../BaselineMd3eArchetype.kt` | `PrismHost(resourceLoader=)` + `LocalPrismResourceLoader` |
| `prism-runtime/.../PackContract.kt` | `iconFont` / `iconMap` 校验与编译 |
| `prism-runtime/.../PrismPack.kt` | 字体资源校验；`withSystemIcons` / `withoutSystemIcons` |
| `prism-runtime/.../PackIo.kt` | `staticMedia` 对导入器开放（internal） |
| `prism-runtime/.../SystemIconSet.kt` | 新增：全局图标包解析器 |
| `prism-studio/.../StudioActivity.kt` | 图标渲染、系统图标集合、资源加载器 |
| `prism-studio/.../StudioModel.kt` | `importSystemIcons` / `clearSystemIcons` |
| `prism-studio/themes/md3-expressive/` | 图标字体资源、`iconFont`、`iconMap`、编辑器属性 |

---

## 5. 验证

- `prism-core`、`prism-runtime`、`AuroraPrismStudio` 以 Soong 生成的 `classpath.rsp` 在主机 `kotlinc` 编译通过（vendor 与 build tree 两套均通过）。
- Soong 构建（`logs/build-prism-icons-retry-20261208.log`）：`AuroraPrismStudio` 在 04:07 重新编译、R8、signapk 并 Install 成功（`BUILD_EXIT=0`，63 步，2m12s）。
  - 产物 `out/target/product/cerro/system_ext/priv-app/AuroraPrismStudio/AuroraPrismStudio.apk`（7,025,946 字节）已核对：`classes.dex` 含 `PrismIconsKt` / `resolvePrismIcon` / `SystemIconSetImporter` / `withSystemIcons`；`assets/md3-expressive.prism`（53,815 字节）含 `icon_font` 与新图标字体；`PrismStudioTheme` / `values-night` 资源被正确链接；signer 与旧 APK 相同（AOSP platform cert `c8a2e9bc…2ab8`）。
- 新包 `PackIo.read` 通过：`iconFont`、`iconMap`、`icon_font` 编辑器属性均被接受。
- `SystemIconSetImporter` 端到端：示例 ZIP（1 个系统图标 + 2 个桌面图标 + 1 个未知文件）→ 解析出 3 个内容寻址资源、报告忽略未知文件 → `withSystemIcons` 后 `system=1 / launcher=2` 且 capability 出现 → `withoutSystemIcons` 后文档与 capability 均清除。
- Soong 全量构建结果见 `logs/build-prism-icons-20261207.log`。
- **真机未验收**：系统图标在 framework/Launcher 的实际替换、桌面即时刷新、图标字体的实际观感与包体积。

---

## 6. 许可

- Material Symbols 字体：Apache-2.0（`google/material-design-icons`），本仓库只内置 60 码位子集，来源文件 SHA-256 `f7837ba8…5282`、子集 SHA-256 `1dfe5aa9…1da2`。
- 图标字体机制本身与具体字体无关；第三方字体由主题包作者自行负责许可。
