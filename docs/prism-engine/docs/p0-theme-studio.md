# [历史归档] P0：Theme Studio 实施步骤清单

> [!NOTE]
> **历史阶段记录（2026-10-23）**：项目已于 2026-11-27 升级重定位为 **PrismEngine**（全仓 Apache-2.0，自举 `:prism-studio`），现行架构与路线图以 `docs/prism-engine-architecture.md` 和 `docs/prism-refactoring-roadmap.md` 为准。

> 原状态：**P0 完成**（2026-10-23；OP12 `7f2ff527` 安装验证）
> 依据：`docs/ui-kit-first-architecture.md` §8（整页读 Kit、SukiSU 默认布局、用户态导入）
> 完成标准：本机可安装 Studio APK；改主题则**整壳+Catalog**跟随；可导出并通过 schema 校验的 Pack zip。
> **不做**：真机 overlay、SystemUI、内置 COUI、抄 HyperLight/SukiSU 业务代码。

---

## 总览（按序，不可跳步合并意图）

| 步 | 标题 | 一句话 |
|----|------|--------|
| 0 | 实验卡与目录约定 | 开工门禁 + 目录落位 |
| 1 | Runtime Pack schema + 默认主题 | 先有可校验的数据契约 |
| 2 | Design Kit 库（token → Compose） | Studio/系统将来共用的 UI 源 |
| 3 | Theme Studio 工程骨架 | 能编译的空 App + 依赖 Kit |
| 4 | 整页壳：四 Tab + 默认 SukiSU 布局 | 框架全走 Kit，默认几何对齐 SukiSU |
| 5 | Catalog 预览页 | 示意与壳同源 |
| 6 | 玻璃 Tab 写回 | 调参即时变整页 |
| 7 | 导出 Pack + 校验 | 「应用」生成本地 zip |
| 8 | 导入自研 zip（整页跟随） | 用户态换主题闭环 |
| 9 | 导入入口占位（mtz / COUI） | 有入口与合规文案；解析可薄 |
| 10 | DoD 自检与文档回写 | 勾选完成、更新 notes |

每步结束：更新 `notes/active-experiment.md` → 勾选本清单 → 必要时写 `notes/status.md` 一行证据 → **立刻小提交（勿问）**。一步一意图。

---

## Step 0 — 实验卡与目录约定

**本步干什么**  
锁定本轮只做 P0 Studio，避免和壳层/overlay 搅在一起。

**本步里做什么**

1. 填写 `notes/active-experiment.md`：`one_variable` =「P0 Theme Studio 按本清单逐步落地」；`must_not` 含：不提交 APK/mtz、不改 SystemUI、不内置 COUI。  
2. 确认仓库目录将按如下创建（本步可只建空目录 + `.gitkeep`，或在 Step 1/2 创建）：

```text
design-kit/                 # Android library：token + KitTheme + 组件封装
theme-studio/               # Application：四 Tab Studio
runtime-pack/
  schema/                   # JSON Schema
  examples/default/         # 默认主题样例
tools/pack/                 # 可选：校验/打包 CLI（Kotlin 或 Python）
docs/p0-theme-studio.md     # 本文
```

**交付物**  
- 实验卡已填；目录约定与本文一致。

**验收**  
- Agent/人打开本文 + 实验卡即可开工，无歧义「先做壳还是先做 schema」。

---

## Step 1 — Runtime Pack schema + 默认主题

**本步干什么**  
先定「主题长什么样」的数据契约，后面 Kit/Studio/导入导出都认这一份。

**本步里做什么**

1. 写 `runtime-pack/schema/manifest.schema.json`：`id`、`name`、`version`、`kitMinVersion`、`author`。  
2. 写 `runtime-pack/schema/tokens.schema.json`，至少包含：  
   - `color.*`（primary / surface / onSurface / …）  
   - `type.*`、`shape.*`、`space.*`  
   - `glass.*`（blurRadius、highlight、refraction、refreshHint 等，可先少字段）  
   - **`layout.*`（必有）**：如 `contentHorizontalPaddingDp`、`cardCornerDp`、`bottomBarStyle`（`bar` \| `floatingCapsule`）、`useBlurOnBars` 等；**默认值对齐 SukiSU 常用几何（如水平约 12.dp、卡片分区、可胶囊底栏）**  
3. 写 `runtime-pack/examples/default/manifest.json` + `tokens.json`（合法且通过 schema）。  
4. （建议）加最小校验脚本：`tools/pack/validate_pack.py` 或 Gradle task，对 `examples/default` 跑通。

**交付物**  
- schema 文件 + default 示例 + 一次成功的校验命令输出记入 status（可截一行）。

**验收**  
- 缺字段/类型错误时校验失败；default 通过。  
- 文档注明：layout 可变 → Studio 整壳应跟随（实现在后续步）。

**不做**  
- 不写 UI；不解析 mtz/COUI。

---

## Step 2 — Design Kit 库（token → Compose）

**本步干什么**  
做出「我们的 UI 库」最小可用：读 tokens，提供 `KitTheme`，默认用 Miuix 当 renderer。

**本步里做什么**

1. 新建 `design-kit` Android Library（Kotlin、Compose、minSdk 与 Studio 一致，建议 26+；blur 相关注意 API 门槛可降级）。  
2. 依赖：`miuix-ui` / `miuix-preference`（及按需 `miuix-blur`），版本钉在 `libs.versions.toml`。  
3. 实现：  
   - `ThemeTokens` 数据类 ↔ `tokens.json`  
   - `KitTheme(tokens) { content }`：内部 `MiuixTheme` + `ThemeController`（参照 SukiSU `MiuixTheme.kt` 的接法，**不拷业务**）  
   - 把 `layout.*` 暴露为 `CompositionLocal` 或 `KitLayout`，供壳使用  
4. 提供少量封装（可先薄封装直通 Miuix）：`KitScaffold`、`KitCard`、`KitSwitchPreference` / `KitArrowPreference` 等，**对外只依赖 Kit API**。  
5. 单元或 screenshot 非必须；至少 module 能 `./gradlew :design-kit:assemble`。

**交付物**  
- 可编译的 `design-kit`；README 三行说明如何包在 Studio 外使用。

**验收**  
- 换一份 tokens（改 color + layout padding）在 preview/测试 composable 中可见差异。  
- 业务代码不直接 `import top.yukonga...` 到 Studio 界面层（允许 Kit 内部用）。

**不做**  
- 不上四 Tab 业务；不做导出。

---

## Step 3 — Theme Studio 工程骨架

**本步干什么**  
可安装的空壳 App，已依赖 Kit，主题状态可在进程内持有。

**本步里做什么**

1. 新建 `theme-studio` Application（applicationId 如 `org.openmiui.themestudio`）。  
2. 根工程 Gradle：`settings.gradle.kts` 纳入 `design-kit`、`theme-studio`。  
3. `MainActivity` + `setContent { KitTheme(activeTokens) { … } }`。  
4. `ThemeSession` / ViewModel：当前 `ThemeTokens`、从 assets 或 `examples/default` 加载初始主题。  
5. 能装到模拟器/真机，白屏或 Hello 亦可，但必须已是 KitTheme。

**交付物**  
- 可 `assembleDebug` 的 APK（仅本地，不进 git）。

**验收**  
- 冷启无崩；日志可见加载 default tokens。

**不做**  
- 不做精美 UI；不接文件选择器。

---

## Step 4 — 整页壳：四 Tab + 默认 SukiSU 布局

**本步干什么**  
Studio **整页框架**用 Kit 画出来；默认 layout = SukiSU 套路；改 layout token 时壳要变。

**本步里做什么**

1. 对照 SukiSU（只读 `/tmp` clone 或线上）：`Scaffold`、`TopAppBar`、`LazyColumn`≈12.dp、`Card`+Preference、`FloatingBottomBar`/`NavigationBar`。  
2. 用 **Kit 封装** 搭主界面：  
   - 底栏四 Tab：**工作室 / 预览 / 玻璃 / 关于**  
   - `bottomBarStyle` 来自 `layout.*`（default = `floatingCapsule` 或与 SukiSU 默认一致）  
3. 每个 Tab 先放占位文案/空 Card，但顶栏、底栏、背景色、字色必须来自 tokens。  
4. 加调试入口（可放工作室临时开关）：把 `contentHorizontalPaddingDp` 从 12 改成 24，**整页边距立即变**——证明壳读 Kit。

**交付物**  
- 四 Tab 可切换的 Studio 壳；layout 跟随演示。

**验收**  
- 无「外层固定 Miuix、内层另主题」结构。  
- 默认观感可对 SukiSU/HyperLight 截图做主观对照（不必像素级）。

**不做**  
- Catalog 细页；导入导出。

---

## Step 5 — Catalog 预览页（「预览」Tab）

**本步干什么**  
示意系统元素，且与壳 **同一套 tokens**。

**本步里做什么**

1. 在「预览」Tab 做可滚动 Catalog，至少：  
   - 色板 swatch  
   - 设置列表示意（Switch/Arrow）  
   - 通知卡片示意  
   - QS 磁贴示意（静态即可）  
   - 锁屏大时钟示意（静态即可）  
2. 全部用 Kit 组件/颜色；禁止 Catalog 私有色表。  
3. 切换 debug 主题时，Catalog 与壳同步变。

**交付物**  
- 预览 Tab 可用。

**验收**  
- 改 `color.primary` → 壳强调色 + Catalog 同时变。

---

## Step 6 — 玻璃 Tab 写回

**本步干什么**  
玻璃参数可调，写回当前主题，整页（含底栏 blur 若启用）跟随。

**本步里做什么**

1. 「玻璃」Tab：Slider/字段绑定 `glass.blurRadius` 等。  
2. onChange → 更新 `ThemeSession` → `KitTheme` 重组。  
3. 若 `layout.useBlurOnBars`：底栏用 miuix-blur（API 不足则降级实色，并在 UI 提示）。  
4. 参数范围做合理 clamp，避免极端值崩渲染。

**交付物**  
- 玻璃 Tab 可调且可复原到 default。

**验收**  
- 调 blur 后 UI 有可见变化或明确降级提示；tokens 内存态已更新（导出前可在调试里 dump）。

---

## Step 7 — 导出 Pack + 校验

**本步干什么**  
「应用/导出」把当前主题写成 zip，并 schema 校验。

**本步里做什么**

1. 工作室 Tab：按钮「导出 Pack」。  
2. 写出目录或 zip：`manifest.json` + `tokens.json`（字段与 schema 一致）。  
3. 导出前跑与 Step 1 相同的校验；失败则 Snackbar/对话框说明。  
4. 默认保存到 App 专属目录或用户可见 Downloads（文档写清路径）。  
5. （可选）分享 Intent。

**交付物**  
- 导出成功得到 `openmiui-theme-*.zip`；校验失败有反馈。

**验收**  
- 导出物可被 Step 1 校验脚本通过。  
- **仍不**写系统 overlay。

---

## Step 8 — 导入自研 zip（整页跟随）

**本步干什么**  
用户态换主题闭环：导入 → 当前主题替换 → **整壳+Catalog** 重绘。

**本步里做什么**

1. 工作室：「导入 OpenMIUI Pack」。  
2. SAF 选 zip → 解压 → 校验 → 载入 `ThemeSession`。  
3. 立即重组整页（可用第二套 examples 主题做手动测：例如暗色或更大 padding）。  
4. 错误包：校验失败不污染当前主题。

**交付物**  
- 导入成功/失败路径都测过。

**验收**  
- 导入「大边距」示例后，Studio 列表水平 padding 变大。  
- 导入坏包后界面仍保持原主题。

---

## Step 9 — 导入入口占位（mtz / COUI）

**本步干什么**  
产品入口与合规先到位；解析可以薄，避免假完成。

**本步里做什么**

1. 工作室增加：「导入 MIUI/HyperOS 主题 (.mtz)」「导入 COUI 设计包（用户自备）」。  
2. 点开后：  
   - **P0 最低**：说明「将映射进 OpenMIUI schema；发行包不含 COUI；权利自负」+ 若未实现则「即将支持」或只做极弱探测（例如识别 zip 内是否有 json）。  
   - **若有余力**：mtz/COUI 只抽能确定的 color 写入草稿主题，其余进「未映射」列表。  
3. 禁止把导入的闭源资源 commit 进仓库。

**交付物**  
- UI 入口 + 合规文案；可选极简映射。

**验收**  
- 用户能看到入口与说明；不崩溃；无内置 COUI 依赖。

---

## Step 10 — DoD 自检与文档回写

**本步干什么**  
确认 P0 可宣告完成，并让下个对话能还原。

**本步里做什么**

1. 按下方 **P0 DoD 清单** 逐条打勾。  
2. 更新 `notes/status.md`、`notes/open-work.md`（P0 完成或列剩余缺口）。  
3. 实验卡标 `done`。  
4. 立刻 git commit（自动；排除 apk/cookie/venv）；勿问要不要提交。

### P0 DoD 清单

- [x] schema + default 示例 + 校验通过  
- [x] design-kit 可编译；Studio 只经 Kit 用主题  
- [x] 四 Tab；默认布局 SukiSU 式；**改 layout token 整壳变**  
- [x] Catalog 与壳同源  
- [x] 玻璃可写回  
- [x] 导出 zip + 校验  
- [x] 导入自研 zip → 整页跟随（含 assets「宽边距」演示开关）  
- [x] mtz/COUI 入口与合规文案（解析可薄）  
- [x] 无 SystemUI/overlay；无闭源二进制进 git  

---

## 风险与注意

| 风险 | 处理 |
|------|------|
| Miuix / Compose 版本不合 | 与 SukiSU manager 或 Miuix 文档对齐 BOM；钉版本 |
| blur 低 API | 降级 + UI 提示，勿要求 minSdk 过高等待 |
| 误把 MD3 当默认壳 | 默认 Kit→Miuix renderer；MD3 若做仅调试开关 |
| 范围膨胀到真机主题 | 挡在 DoD 外；进 P1 |
| 许可证 | 不进 HyperLight 源码；不内置 COUI；SukiSU 只学结构 |

---

## 和架构文档的关系

- 原则与模型：`docs/ui-kit-first-architecture.md`  
- **执行只认本文步骤**；若冲突，先改本文再改代码。  
- 调研规格（玻璃语义）：`docs/coolapk-research-openmiui.md` §5，P0 只映射到 `glass.*` 字段，不实现壳层 Hook。
