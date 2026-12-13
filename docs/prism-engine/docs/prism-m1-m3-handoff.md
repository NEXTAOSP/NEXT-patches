# PrismEngine M1–M3 交接任务书（MD3E ⇄ Win10 Mobile 跨拓扑变形闭环）

> **用途**：供接手 Agent 在长程 Goal 模式下按序完整执行并对照验收。
> **前置基线**：已完成 M0 顶层架构重定位（`55f0922`）。

---

## 1. 开工必读（按序建立上下文）

1. `AGENTS.md` —— 唯一开发约定、全仓 Apache-2.0 许可边界与 120fps 性能红线
2. `docs/prism-engine-architecture.md` —— 核心架构与 `.prism` 协议唯一规范
3. `docs/prism-refactoring-roadmap.md` —— 存量资产复用/清退决策与 M1–M6 里程碑
4. `notes/open-work.md`、`notes/active-experiment.md`、`notes/status.md` 与 `docs/studio-validation.md`

> [!IMPORTANT]
> `docs/ui-kit-first-architecture.md` 等早期 `OpenMIUI` 文档已归档，严禁继续沿用旧版「SukiSU GPL 双壳」或「扁平参数表硬凑皮肤」路线。

---

## 2. 本轮 Goal 交付范围（M1 + M2 + M3 端到端闭环）

开工后先在 `notes/active-experiment.md` 维护本次执行清单，每完成一个可验证的逻辑工作单元自动 `git commit`（不 `push`），直至以下四项全部达成：

### 2.1 M1：新建纯净 Apache-2.0 核心模块 `:prism-core` 与 `:prism-runtime`（`org.prismengine.*`）
- **`:prism-core`（极简依赖）**：
  - 严禁引入任何 GPL 代码、严禁强绑 `miuix` 或 `third-party/glass`。
  - 定义无头语义原语：`PrismShell`、`PrismSection`、`PrismCollection`、`PrismNode`（`Toggle` / `Action` / `Slider` / `Choice` / `Metric`，支持可选 `LiveTileMeta` 等丰富语义提示）、`PrismOverlay` 意图，以及统一的无障碍语义与焦点保底。
- **`:prism-runtime`（三大可编程引擎 + 包协议）**：
  - **Layout Archetype & Slot Recipe Engine**：由 `.prism` 包内 JSON 声明驱动容器拓扑重排——至少完整支持 `bottom_bar` / `floating_capsule` 与 `panorama_pivot` 壳拓扑；`grouped_cards` / `vertical_list` 与跨行列 `tile_grid` 集合排布；以及节点内部声明式 `SlotTree` 槽位组合。
  - **Zero-GC Motion VM**：将主题包中的数学缓动表达式（如 `"1 - pow(1 - t, 5)"`）、物理弹簧与行列错峰公式（`Stagger`）在加载期预编译为定长 RPN `FloatArray` 字节码（设指令数上限、无循环指令），保证渲染帧内纯栈求值、零堆分配。
  - **Interaction State Graph**：将归一化触点坐标 `(px, py)`、按压/选中/拖拽/入场进度通过编译态函数映射到 `graphicsLayer` 2D/3D 硬件变换通道（平移、缩放、透明度、`cameraDistance`、`rotationX/Y/Z`、`transformOrigin`）与形状插值。
  - **`.prism` Pack v1 协议**：迁移升级存量原子 ZIP IO、SHA-256 内容寻址资源池、`PackSubscription` 与强类型作者可编辑属性（`properties.json`）绑定校验。

### 2.2 M2：落地 `:prism-core` 内置纯净 `md3-expressive` 默认基线
- 基于官方 `androidx.compose.material3` + `MaterialKolor`（Apache-2.0 / MIT）自研 `BaselineMd3eArchetype`。
- 视图树保持 **0 层离屏背景捕获（Backdrop Capture）**，完整消费语义原语、动态/静态色彩角色、字体缩放与 Expressive 弹簧动效，确保稳定的 Lazy `key` / `contentType` 与重组范围隔离。

### 2.3 M3：制作标杆主题包 `win10-metro.prism` 并跑通跨物种变形
- **严禁在 Kotlin 代码中写 `if (themeId == "win10-metro")` 等特定主题 ID 分支！** Win10 Mobile 的全部视觉与物理表现必须 100% 由 `.prism` 包内的 `archetype.json` + `motion.json` + `tokens.json` + `properties.json` 经通用引擎驱动：
  - **拓扑重排**：`panorama_pivot` 超大字号无衬线标题横向循环枢轴 + `tile_grid`（`2x2` / `4x2` / `1x1` 纯直角动态磁贴混排，`corner = 0dp`）+ 底部极简可展开命令栏；开关节点通过声明式槽位树直接渲染为整块变色/状态磁贴而非传统滑轨。
  - **内嵌动画函数与 3D 交互**：`metro_expo_out` 急停曲线；触点坐标感知的 **3D Pointer Tilt**（按压边角产生对应方向透视下陷，按压中心微缩）；支持 `LiveTileMeta` 的动态磁贴正反面周期性 3D 翻转；枢轴切换与入场的 **Turnstile（书脊轴错峰 3D 旋转翻入/翻出）**。
  - **作者可调属性**：在 `win10-metro.prism` 中声明专属可编辑属性（如强调色预设、磁贴间距、Tilt 最大倾角、Turnstile 错峰间隔等），绑定真实路径并支持实时编辑与持久化。

### 2.4 自举验证宿主 `:prism-studio`（纯 Apache-2.0 骨架）
- 新建 `:prism-studio` 模块，100% 基于 `:prism-core` 无头语义 API 构建（严禁引用旧 `theme-studio` 中的任何 SukiSU GPL 代码）。
- 提供真实业务页面：主题架构一键切换与 `.prism` 导入导出、作者属性实时编辑器、覆盖全部语义节点的交互体验页，使 **Studio 自身整壳直接完成 `md3-expressive` ⇄ `win10-metro` 跨架构变形**。

---

## 3. 硬性红线与完成标准（Definition of Done）

1. **反作弊红线**：禁止使用静态假图、写死 `themeId` 分支、伪造空回调或强关动画冒充实现；所有拓扑与动效参数必须走 `.prism` 数据契约并支持导出/重导入往返。
2. **许可与零捕获门禁**：新增 Gradle 校验任务，验证 `:prism-core`、`:prism-runtime`、`:prism-studio` 零 GPL 依赖，`:prism-core` 零玻璃库/零 `miuix` 依赖；确认 `md3-expressive` 与 `win10-metro` 运行时均为 **0 层离屏模糊捕获**。
3. **完备单测与构建**：覆盖 Motion VM 表达式编译/越界保护/零分配求值、3D Tilt 四象限符号、Slot/Archetype 拓扑切换、`.prism` ZIP 与 Session 原子往返、畸形包安全回退至 MD3E 基线；`assembleDebug`、`assembleRelease` 与 `lintDebug`（0 errors）全部通过。
4. **真机实测与 120fps 性能验收**：检查 `adb devices -l`（遵守 `AGENTS.md`，仅安装测试新 `:prism-studio`，不静默修改设备系统全局主题）：
   - 若设备在线：完成双架构下真实点击、开关/磁贴切换、滑块横拖与 Pivot 横滑防抢、3D Tilt 按压、导出重导入、`force-stop` 冷启动持久化的截图审查与无障碍节点核对（crash/ANR = 0）；并使用 **Release / Profileable** 构建采集同负载滚动与转场 `gfxinfo framestats` / `atrace`，确保 120Hz 下 **Jank < 3%、P95 < 12ms**（证据存入 `artifacts/device-test/`）。
   - 若设备离线：生成可安装 Release/Debug APK 产物并如实记录未真机项，绝不以单测或构建绿灯冒充视觉和性能验收通过。
5. **收尾同步**：更新 `notes/open-work.md`、`notes/active-experiment.md` 与 `notes/status.md` 并完成最终提交。
