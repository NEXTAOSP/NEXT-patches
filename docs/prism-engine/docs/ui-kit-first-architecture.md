# [历史归档] OpenMIUI：UI 库优先架构

> [!IMPORTANT]
> **本文档已于 2026-11-27 归档，不再作为现行开发依据。**
> 项目已正式重定位并更名为 **PrismEngine**（面向类原生 Android 的无头语义 UI 与可编程主题架构引擎，全仓统一 Apache-2.0，支持跨拓扑布局重排如 MD3E ⇄ Win10 Mobile MetroUI 及内嵌动画函数）。
> - **现行唯一核心架构规范**：`docs/prism-engine-architecture.md`
> - **现行重构路线图**：`docs/prism-refactoring-roadmap.md`
> - **现行开发约定**：`AGENTS.md`
> 以下历史内容仅供早期演进脉络溯源。

---

> 状态：历史归档（原立项日期 2026-10-22）
> 用途：早期 Theme Studio / Design Kit / Runtime Pack 设计记录
> 相关：`docs/coolapk-research-openmiui.md`（早期社区规格）

2026-11-11 用户更新：Theme Studio 采用 SukiSU Ultra Manager UI 为底座，保留 MD3 Expressive/Miuix 两种宿主界面，去除上游 root 管理业务。独立 `theme-studio/` 的 GPL-3.0-or-later 派生代码与许可证不进入系统共享 Kit/Runtime Pack；Kit/Pack 继续作为唯一主题真相源与可复用系统层。此决定覆盖下文历史「SukiSU 仅学结构」对 Studio UI 的限制，未授权引入其 root 业务或角色素材。商店目标融合 SukiSU 与 OpenMIUI 主题源/包，适配兼容范围须明确。首片已构建，全部 UI 真机验收及商店融合仍待完成，见 notes。

2026-11-11 后续实施约束：Material 必须自身读取既有 Pack 契约，不得回调旧 Kit widget 或旧部分 shader 适配器。三库完整原始模块源码/资源与许可证在 `third-party/glass/`，锁文件逐字节校验；Material 从全库公开 API 选择单一后端，Miuix/Kit 保留独立参考路径。代码构建与接口完整不等于全部高级效果已真机验收，见 notes 的 running 项。

2026-11-11 视觉/性能纠偏：用户否决当前版，旧文「单一真相源」指唯一主题数据与行为契约，不要求不同 renderer 使用同一几何和压缩色板。Material 与 Miuix 必须通过主题框架各自解析原生默认角色，再施加显式 Pack 覆盖；缺省保持对应原生风格，导入/编辑仍驱动整壳。当前九色映射、同构页面与重复整页捕获需修正。默认视觉、显式覆盖、功能、性能分别验收；商店等补全保留，基础纠偏先行。现行开发/验证方式见 AGENTS，详细产品目标见下文 §1.1。

## 1. 为什么先做 UI 库、后做系统

目标仍是在 **uwuAOSP** 上提供可开源的 MIUI/HyperOS 风格体验，但为了 **高度可自定义**，不先改 SystemUI/Launcher，而是：

1. 先建立一个 **UI 真相源**（Design Kit）：系统各表面将来都从这里取样式与组件约定。
2. 用户通过 **Theme Studio** 改库、导入主题、在 Catalog 里预览（对标 Kyant Backdrop Catalog）。
3. 用户确认后，Studio **重新生成** 系统实际读取的 **Runtime Pack**，从根源切换外观，而不是每个 App 各自打补丁。

系统壳层（控制中心、通知堆叠等）在 Pack 契约稳定后再接；行为规格继续参考 HyperLight 等调研，实现必须自研开源。

### 1.1 深度可定制的产品要求

这是项目的核心目标，描述应具备的能力范围，不代表现版全部实现；实现与验证状态见 `notes/open-work.md`。现有 schema、编辑器滑块与某个 renderer 的默认组件是当前实现，不能反过来充当产品能力的上限。

1. **成套设计语言**：主题可以定义整体视觉与交互表现，覆盖色彩角色和浅/深等变体、字体/字级、形状、描边、阴影、纹理与资源。Material、Miuix 是当前应忠实表达的两种基线，也要为其他主题风格保留扩展能力。
2. **布局与组件组合**：除尺寸/边距外，支持按语义角色定制列表分组、组件槽位、导航、顶栏、菜单、对话框、Sheet 和页面配方的结构与组合。主题定义表现与布局，宿主提供真实数据、动作、焦点和功能语义。
3. **完整组件状态**：按钮、开关、复选、滑块、分段、搜索、输入、图标等可定义其几何、前后景与状态表现；包括适用的默认、按下、选中、禁用、焦点、加载和错误状态。滑块轨道/填充/拇指、列表 leading/title/subtitle/trailing 等应有可替换的主题槽位。
4. **状态驱动的动效与反馈**：支持按压/松手、拖动/取消、状态切换和页面/弹层转场的时间、曲线、弹簧、形变、缩放、透明度、遮罩及帧序列等表现。动态图标与按住反馈绑定真实动作和进度，不能用播放动画代替输入或伪造动作成功。
5. **按角色的材质与玻璃**：不同表面和控件可选择、复用并组合材质参数，控制模糊、折射、色散、高光、明暗、饱和度、透镜及库支持的融合/采样效果；保留参数的实际表达精度。默认后端与质量策略不应把主题锁死在一种外观；能力支持和性能需实际验证。
6. **资源与场景**：支持语义图标、位图/NinePatch、字体、壁纸、纹理、动画及逐步接入的声音/锁屏场景等资源，与控件/页面/状态关联。已有 mtz/MAML、Minecraft 和 FlClash 研究提供需求与对照样本；各资源格式按实际能力接入，不能把导入文件存在等同于已消费。
7. **主题作者可声明编辑属性**：主题可声明属性的类型、单位、范围、默认值、分组、说明和依赖，Studio 据此提供编辑/重置与基础/高级分层。编辑入口不应永久局限在开发者预先写死的几个滑块；主题属性要写回工程并随包保存。
8. **原生默认与显式覆盖**：未覆盖的角色继承对应风格合理默认，主题可对整体、语义表面或组件进行覆盖。保留 Material/Miuix 原生风格是默认质量要求，不能据此禁止用户深改；共享主题契约也不能把二者压成相同皮肤。
9. **通用可扩展**：遇到主题无法表达的能力，按需要扩展 Kit、Pack、renderer 与编辑器的通用契约，形成其他主题也能使用的能力；不靠特定 themeId 分支、主题专用业务补丁或缩减主题目标交付。能力/版本及必需项明确声明，不支持的字段/资源明确报告或按声明降级，不能静默吞掉后声称支持。
10. **完整消费闭环**：主题修改驱动 Studio 整壳与 Catalog，工程保存、导出、重导入、冷启动及主题切换保留相应定义与资源；后续 Launcher/SystemUI/系统应用消费同一契约。主题的可移植选择应随包保存，宿主专属偏好需明确区分；当前 Studio 支持与系统实际生效分别举证。

以上保留的是产品能力，不要求一次把所有扩展做完，也不增加逐次编辑的流程门禁。分步实现时持续保留缺口，不能将阶段性最小实现重新定义成最终需求。

## 2. 三层模型

```
┌─────────────────────────────────────────┐
│  Theme Studio（编辑 / 导入 / 预览 App）   │
│  · 主题工程管理                          │
│  · mtz / 自研主题导入（能力见 §5）         │
│  · Catalog 预览页（设置、通知、QS 示意…） │
│  · 「应用」→ 触发 Pack 生成与安装         │
└─────────────────┬───────────────────────┘
                  │ 确认应用
                  ▼
┌─────────────────────────────────────────┐
│  OpenMIUI Design Kit（源：UI 仓库本体）   │
│  · Design tokens（色 / 型 / 字 / 间距）  │
│  · 形状、模糊 / 玻璃参数                 │
│  · Compose 组件（建议基于 Miuix 扩展）    │
│  · 页面蓝图与示意布局（非真 SystemUI）    │
│  · 图标与插画资源约定                    │
└─────────────────┬───────────────────────┘
                  │ 构建 / 重新生成
                  ▼
┌─────────────────────────────────────────┐
│  Runtime Pack（系统与已接入 App 只读）    │
│  · tokens（JSON 或 protobuf）            │
│  · 资源 / RRO（颜色、图标、部分 drawable）│
│  · 壳层配置（后期：玻璃、堆叠开关等）     │
│  · 版本号 + 兼容声明                     │
└─────────────────────────────────────────┘
```


| 层            | 谁改                   | 谁读                       | 备注                                |
| ------------ | -------------------- | ------------------------ | --------------------------------- |
| Design Kit   | 开发者 + Studio 导出的主题工程 | Studio、构建脚本              | **唯一真相源**；不直接被 SystemUI 热读源码树     |
| Theme Studio | 用户                   | —                        | 预览必须与 Kit **同源组件/token**，禁止两套皮肤   |
| Runtime Pack | 仅由构建生成               | 系统 App、SystemUI、Launcher | 「从根源改变」= 换 Pack / overlay，不是改业务代码 |




## 3. 仓库落位建议

本仓库（或后续拆出的 UI 专用仓）建议目录：

```text
design-kit/           # Design Kit 源（Gradle/KMP 库）
  tokens/             # 默认 token、schema
  components/         # 基于 Miuix 的 OpenMIUI 组件
  blueprints/         # 预览用页面蓝图（设置列表、通知卡等）
theme-studio/         # Android 预览 / 编辑 App
  catalog/            # 各元素体验页
  import/             # mtz / 自研包导入
  apply/              # Pack 生成与安装
runtime-pack/         # Pack 格式说明、示例 pack、校验工具
  schema/             # tokens / manifest JSON Schema
  examples/
docs/
  ui-kit-first-architecture.md   # 本文
  coolapk-research-openmiui.md
```

许可：进树仅 Apache-2.0 / MIT 等可再分发依赖（**Miuix**、壳层玻璃默认 **Kyant Backdrop**）。Catalog 可另挂对照库（Liquify / PrismalAGSL），**禁止与壳 Kyant 同屏叠画**。闭源 mtz 资源仅本地导入，**不提交、不二次分发**。缺某闭源能力时：**先找同类开源替代**，再行为规格 + 自研（见根 `AGENTS.md` §1 / §5）。

## 4. 与外部库 / 调研的关系


| 资产                        | 在本架构中的位置                                           |
| ------------------------- | -------------------------------------------------- |
| **Miuix**                 | Design Kit 组件与 Preference 的默认骨架                    |
| **Kyant Backdrop**        | 壳层 / Kit 默认玻璃运行时（已弃用 miuix-blur）                       |
| **Liquify**（Apache）     | Catalog 对照：merge/goo；独立舞台，不进壳 chrome                 |
| **PrismalAGSL**（MIT）    | Catalog 对照：Toggle / Menu morph；独立舞台，不进壳 chrome       |
| **COUI**                  | ColorOS 气质可选皮肤线；**不是** OpenMIUI 默认                 |
| **FlClash Liquid Glass**  | Flutter 实现，只作交互/视觉参考，不进依赖                          |
| **HyperLight / 酷安模块**     | 壳层行为规格书；**不**把闭源模块打进 Pack                          |
| **uwuAOSP RRO（如 PUI 图标）** | Runtime Pack 安装通道的现成范例                             |


分层提醒：

- Kit / Studio / Pack = **应用与主题层**。
- 真控制中心、通知堆叠、锁屏跟随 = **壳层**，读 Pack 中的配置与资源，逻辑自研。



## 5. 主题导入与预览



### 5.1 Catalog（必做）

提供固定「主题体验页」，用当前工程的 token + 组件渲染，例如：

- 颜色与字体样板、圆角 / squircle、按压与动效
- 设置列表、开关、对话框、底栏 / 导航
- 通知卡片、媒体通知示意、QS 磁贴示意
- 锁屏大时钟 / 快捷按钮示意（示意即可）
- 玻璃面：模糊半径、高光、折射参数可调预览

原则：**预览 ≡ 将写入 Pack 的同一套定义**。

### 5.2 导入 MIUI / HyperOS 主题（`.mtz` 等）

**定位**：提取可开源复用的视觉 token，在本 UI 库中预览与再编辑——**不是**完整兼容小米主题商店、也不是一键变成闭源 SystemUI。


| 较可支持             | 难等价 / 不做承诺              |
| ---------------- | ----------------------- |
| 色板、壁纸、图标包（可抽取部分） | 官方控制中心 / 通知真实布局与动效      |
| 部分圆角、基础 metrics  | 绑死 `MiuiSystemUI` 的主题资源 |
| 字体（许可允许时）        | 二次分发闭源主题包               |


导入流水线建议：本地选包 → 解析能识别的资源 → 映射进 Design Kit 主题工程 → Catalog 预览 → 用户可再改 → 再导出 Pack。

### 5.3 自研主题

Studio 内从默认 Kit 派生主题工程；同样走 Catalog → 应用 → Pack。

## 6. 「确认更改」后如何让系统从根源变

1. 用户在 Studio 点 **应用**。
2. 构建主题工程 → 产出 `openmiui-theme-<id>.zip`（或等价目录），至少包含：
  - `manifest`（id、版本、兼容的 Kit / 系统 API 级别）
  - `tokens.*`（色、型、字、玻璃参数等）
  - 可选：`overlay.apk` / 图标与 drawable
  - 可选（后期）：`shell.json`（堆叠、大时钟等壳层开关）
3. 本机 **Apply 通道**（脚本或 ThemeService）：
  - 安装 / 启用 RRO
  - 写入 active theme 路径（如 `/data/.../active_theme`）
  - 广播或 binder 通知已接入进程重载
4. 已接入表面：Compose 走 ThemeController / token 重载；View 走 Resources overlay；壳层读 `shell` 配置。

预览阶段可 **仅在 Studio 进程内切换**；写入系统必须是显式一步，并提示可能需重启 SystemUI / 桌面。

## 7. Pack 契约（草稿，实施时再定稿）

`runtime-pack/schema/` 落地前，约定字段方向如下：

```text
manifest
  id, name, version, kitMinVersion, author
tokens
  color.*    # primary, surface, onSurface, ...
  type.*     # scale, weight
  shape.*    # corner family, radii
  space.*    # density metrics
  glass.*    # blurRadius, highlight, refraction, refreshHint
  motion.*   # pageScale / gestures；`controls.<key>` 每控件 spring（switch/checkbox/…）
resources
  icons/, drawables/, wallpapers/（可选）
shell（后期）
  notificationStack, qsLayoutPreset, statusBarClock, ...
```

校验：Studio 导出前与 `runtime-pack` 校验工具共用同一 JSON Schema。版本不兼容时拒绝应用并提示升级 Kit。

## 8. 阶段计划


| 阶段     | 目标                                                             | 要不要完整系统                      |
| ------ | -------------------------------------------------------------- | ---------------------------- |
| **P0** | 见下方 §8.1 与 `docs/p0-theme-studio.md` **全文**（完整功能清单，非「骨架+导出」一句） | 不需要                          |
| **P1** | Pack 安装到测试机（颜色 / 图标 RRO）；验证「应用 → 重生 → 系统变」                     | 需可装 overlay 的 uwu/AOSP 机或模拟器 |
| **P2** | SystemUI / Launcher **订阅 Pack**；玻璃与通知堆叠等按调研规格自研                | 需要底座分支与壳层开发                  |
| **P3** | mtz 导入增强、预设市场格式、多主题切换与备份                                       | 可选                           |




### 8.1 P0 细目标（摘要；细节以 `docs/p0-theme-studio.md` 为准）

对应原述「UI 库优先」完整要求，P0 必须覆盖：

1. **Design Kit**：color/type/shape/space/glass/motion token；Catalog 与导出同源。
2. **Theme Studio**：整页读 Design Kit（§8.2）；**默认布局**学 SukiSU；主题可改布局且 Studio **整壳跟随**。
3. **Catalog**：色板、设置/通知/QS/锁屏示意（与壳同源 token，不是第二套皮肤）。
4. **导入入口**：自研 zip / `.mtz`；**用户态**还可导入 COUI 等设计包（§8.3，非内置）。
5. **导出**：`openmiui-theme-*.zip` + schema 校验。
6. **明确不做**：系统 overlay、真 SystemUI/堆叠（P1/P2）；**不把 COUI 打进发行包**。

推荐启动顺序：

1. schema + 默认 token（含 **layout 字段**，默认值 = SukiSU 式几何）。
2. Studio 整页接 Kit；默认布局对齐 SukiSU 用法。
3. 改 token/layout → Studio 整壳 + Catalog 一起变；导出校验。
4. 导入管道：自研 zip →（后期）COUI 用户态包 → 映射进 Kit。
5. P1 再接 OverlayManager。

### 8.2 Theme Studio：整页读 Kit（不是「壳固定 Miuix、只预览变」）

#### 先澄清「套一层 Miuix」是什么意思

| 说法 | 对不对 |
|------|--------|
| Studio **界面一直钉死 Miuix 皮**，只有「预览」Tab 才显示当前主题 | ❌ **不是** |
| Studio **整页**（顶栏、底栏、卡片、列表、字号、玻璃…）都由 **当前 Design Kit 主题** 驱动；改主题 = 整壳跟着变 | ✅ **是** |
| 「套 Miuix」= Design Kit **默认实现后端**用 `top.yukonga.miuix.kmp` 画控件（省得从零造组件） | ✅ 工程含义 |
| 用户主题可以换布局后端/几何（甚至将来 COUI 风），不限于永远长得像出厂 Miuix | ✅ 产品含义 |

对外 API 只认 **OpenMIUI Design Kit**。Miuix 是默认 renderer，不是「Studio 永久皮肤」。

#### 布局：SukiSU = 默认，不是锁死

- **出厂默认** `layout.*` / 页面蓝图对齐 [SukiSU Ultra manager](https://github.com/SukiSU-Ultra/SukiSU-Ultra) 的 Miuix 用法（Scaffold、12.dp、Card+Preference、FloatingBottomBar 等）——**禁止纯自造默认几何**。
- 这些布局参数进 **主题 / Pack**（如底栏样式、卡片圆角、列表水平边距、是否胶囊底栏）。
- 用户主题若改了布局，**Studio 自己的框架也要按新 layout 重绘**（与 Catalog 同源），不是只有示意区变。

```text
当前活动主题（Design Kit / Pack）
        │
        ▼
┌───────────────────────────────────────┐
│  Theme Studio 整页（框架 + 元素）        │  ← 全部读 Kit
│  · 顶栏 / 底栏 / 间距 / 卡片 / Preference │
│  · 四 Tab 业务内容                      │
│  · Catalog 示意（同一套）                │
└───────────────────────────────────────┘
```

默认布局套路（仅 **default theme**；主题可覆盖）：

```text
KitTheme（内部默认委托 MiuixTheme / ThemeController）
  └─ Scaffold
       · TopAppBar + scroll behavior
       · LazyColumn ≈ 12.dp + Card { Preference… }
       · NavigationBar 或 FloatingBottomBar + blur
```

对照只读：`HomeMiuix.kt`、`SettingsMiuix.kt`、`BottomBarMiuix.kt`、`FloatingBottomBar.kt`。  
HyperLight 截图仅补胶囊观感；**实现以 Kit + SukiSU 默认蓝图为准**。

#### Studio 四 Tab（业务自研，视觉全走 Kit）

| Tab | 内容 |
|-----|------|
| 工作室 | 工程、导入（含用户态 COUI/mtz/zip）、导出/应用 |
| 预览 | Catalog 示意（与壳同主题） |
| 玻璃 | `glass.*` 调节并写回 Kit |
| 关于 | 版本 / 许可 |

#### 明确不要

- 壳一套固定 Miuix + 预览另套主题。  
- HyperCeiler `fan.miuix` View 栈；从零发明默认布局。  
- 内置 COUI 二进制 / 把 SukiSU 业务逻辑拷进仓。

### 8.3 用户态导入 COUI 设计（非内置）

**定位**：用户自备 COUI 风格设计包（或从 COUI/开源导出的、映射到本 schema 的 zip），在 Studio **导入** → 变成当前主题工程 → **整页 Studio 按该主题重绘**。OpenMIUI **发行物不附带 COUI 库**。

建议流水线：

1. 用户选本地包（自研 `openmiui-theme-*.zip`，或标注为 COUI 映射的导入包）。  
2. 导入器把色板 / 型 / 字 / **layout** / 玻璃等 **映射进 Design Kit schema**（能映射多少算多少；未知字段进「未映射」报告）。  
3. 设为当前活动主题 → Studio 整壳 + Catalog 刷新。  
4. 用户可再改 → 导出仍是 **OpenMIUI Pack**（我们的格式），不是原 COUI 二次分发。  
5. 许可：用户自担导入物权利；文档声明不二次分发闭源 COUI；映射器只做格式转换。

P0：已打通「自研 zip → 整页跟随」。**COUI 方言映射器（2026-10-26）**：用户自备 zip 含 `coui-dialect.json`（`dialect: coui-inspired-v1`）或完整 Pack；`CouiDialect` 映射色/圆角/边距/底栏等到 Kit，未知字段进未映射报告；Studio 可 SAF / 内置夹具 / `OpenMIUI-import-coui.zip`。**发行物仍不含闭源 COUI**。



## 9. 产品原则（冻结）

1. **单一真相源**：只认 Design Kit；系统与 Studio 禁止另维护私货皮肤。
2. **整页跟随**：Studio 框架+元素读当前主题；**预览 ≡ 壳 ≡ 将导出的 Pack**。
3. **默认布局可覆盖**：SukiSU 式仅为 default；主题改 layout，Studio 跟着改。
4. **系统晚绑定**：P0 不改 SystemUI。
5. **开源可分发**：进 git 仅自研 + 许可清晰依赖；mtz/COUI 等仅用户本地导入。
6. **最小复刻 / 证据驱动**：同前。



## 10. 当前盘点（相对本架构）

**已有**

- 项目原则与酷安 / HyperLight 规格调研  
- 外部组件与玻璃库选型结论（Miuix 主、玻璃二选一）  
- 本文作为制作依据

**可马上做**

- `design-kit` / `theme-studio` / `runtime-pack/schema` 骨架  
- Catalog 预览页与默认 token  
- Pack 导出与校验（先不碰真 SystemUI）

**仍缺（按阻塞）**

- schema 定稿与版本策略  
- uwu OverlayManager / ThemeService 安装通道  
- 壳层订阅清单（哪些进程保证读 Pack）  
- mtz 解析范围与合规流程  
- 真机构建与验证流水线



## 11. 明确非目标（避免范围膨胀）

- 不做小米官方主题引擎的完整兼容层。  
- 不把 HyperOS / MIUI 闭源 APK 或未授权反编译源码打进 Pack。
- SystemUI/Launcher **不是不做**：P0 测不了/通道未就绪则延后；路线见 `docs/mi-theme-adaptation-roadmap.md`。  
- P0/P1 不实现完整控制中心 / 通知堆叠（规格可写在 `shell` 草案，实现放 P2）。  



## 12. 下一步（实施入口）

制作时建议按此顺序开任务，并回写本文「状态」：

1. 创建目录骨架与空模块。
2. 起草 `runtime-pack/schema/tokens.schema.json` + 一份 `examples/default`。
3. Theme Studio：能切换两套 token 并刷新 Catalog。
4. 「应用」生成 Pack zip；文档说明如何在 P1 装到设备。

壳层与 HyperLight 对齐的功能清单仍以 `docs/coolapk-research-openmiui.md` §5 为准，在 P2 映射进 `shell` 字段。