# PrismEngine 开发约定

## 工作入口

- 中文沟通。开始任务时读 `notes/open-work.md` 当前项和 `notes/status.md` 最近相关记录；恢复上下文时补读当前工作记录，无需每次工具调用重读。
- 最新用户要求优先于仓库内的旧约定。任务相关的架构文档（现行核心依据为 `docs/prism-engine-architecture.md` 与 `docs/prism-refactoring-roadmap.md`）、skills、验证清单按需加载，不把早期 `OpenMIUI` 历史文档当作现行指令。
- 本文件是约定的唯一入口；规则、hooks 只指向这里，不另加一套门禁。

## 产品定位与许可边界

- **PrismEngine** 是面向类原生 Android（AOSP / uwuAOSP 系统应用与第三方 Compose 应用）的**跨应用统一、无头语义 UI 与可编程主题架构引擎**（原名 `OpenMIUI`，已正式重定位演进）。
- **全仓统一 Apache-2.0**：核心契约 `:prism-core`、可编程运行时 `:prism-runtime`、可选插件与自举工作台 `:prism-studio` 均保持纯净 Apache-2.0（兼容 MIT 三方库），确保包括 Studio 在内的全部模块均可直接集成进类原生 AOSP 系统。严禁引入 GPL 代码（旧版 `theme-studio` 中的 SukiSU GPL 派生代码按路线图清退，绝不进入新模块）。
- 不提交闭源 APK/未授权反编译源码、许可不明二进制、受版权保护的第三方作者主题素材、凭据、虚拟环境、构建缓存或大镜像。本地分析与测试产物放被忽略的 `artifacts/`。
- 不静默改设备系统主题、刷机或擦数据；尚未获得相应授权时先确认具体范围。普通构建、安装测试和可逆修复在已授权任务内自主完成。

## 核心架构铁律

- **宿主写语义，主题定架构**：接入应用通过 `:prism-core` 声明业务语义、状态与动作意图，不写死具体布局容器。`.prism` 主题包不仅可改色彩/圆角/资源，还可嵌入**布局拓扑配方（Layout Archetype & Slot Tree）**、**自定义动画函数（Zero-GC Motion VM）**与**交互状态图（Interaction Graph）**，使同一应用可在如 `md3-expressive`（默认分组列表+底栏）与 `win10-metro`（横向 Panorama 枢轴 + 动态磁贴网格 + 3D Tilt 按压倾斜 + Turnstile 转场）等截然不同的 UI 架构间无缝切换。
- **全局主题绝对通用，专属适配走定向覆写**：全局主题包（根目录 `archetype.json` / `motion.json` / `tokens.json`）必须保持 100% 跨应用通用，**严禁在全局主题中硬编码特定宿主的标题、应用名或业务标识**（全局标题默认留空以自动显示宿主自身名称；若需统一修饰文案，应使用 `{title}` 占位符模板如 `"{title} 喵～"`）。当主题作者需要为特定应用单独设计完全不同的排版、动画或配色时，必须通过 `.prism` 包内标准的 `apps/<packageName>/(archetype|motion|tokens).json` 单应用定向覆写通道实现，未单独适配的应用自动继承全局主题。
- **核心极简与插件解耦**：`:prism-core` 内置干净自研的 **MD3 Expressive** 默认基线，不强绑 `miuix` 或任何重型玻璃库、品牌私货字段。液态玻璃（`:prism-materials-glass`，含 `third-party/glass/` 中锁定的 Kyant/Liquify/Prismal 源码，修改供应商目录时须跑 `tools/glass/verify_sources.py`）与历史包转换器（`:prism-importers-legacy`，如 `.mtz`/COUI 转 `.prism`）均作为可选插件按需加载。
- **默认零捕获与 120fps 红线**：未显式声明玻璃材质能力的主题（如默认 MD3E、MetroUI），视图树中必须保持 **0 层离屏背景捕获（Backdrop Capture）**；所有动画表达式与槽位树在主题加载时预编译为不可变内存结构，渲染帧内零解析、零堆分配。
- **彻底自举（Dogfooding）**：`:prism-studio` 必须使用 `:prism-core` 无头语义原语构建，Studio 自身整壳直接跟随当前激活的 `.prism` 主题架构完成跨拓扑变形与属性编辑。
- **安全沙盒与可回退**：`.prism` 包只包含声明式结构、有界确定性数学字节码与静态资源，禁止执行任意外部二进制/反射代码；引擎遇到不兼容能力或异常时必须安全回退至内置 MD3E 基线并给出明确报告。

## 开发方式

- 围绕用户目标与 `docs/prism-refactoring-roadmap.md` 里程碑推进，允许跨模块联动完成逻辑完整的一步，避免无关旁支膨胀。
- 小修直接实施；较大架构重构、性能对照实验或高影响设备操作时，用 `notes/active-experiment.md` 简记目标、范围、风险和验证方法。
- 重要决定、可复用的故障结论、阶段验证和未完成项集中写到 `notes/`；不用每次微小编辑重复记账。
- 保留真实功能、真实拓扑重排与真实物理交互，不通过写死特判 `themeId`、隐藏开关、换假静态图或强关动画冒充实现。

## 验证与交付

- 验证与改动风险匹配：文档改动校验引用与格式；微内核/解析器改动必跑完备单测；UI 架构与渲染改动必须在有设备时做真机实测（无设备时明确标注未真机，绝不以单测/构建绿灯冒充视觉或性能通过）。
- 跨架构变形改动须对照验证至少两套异构基准（如 `md3-expressive` ⇄ `win10-metro`）下的拓扑完整性、交互手势、无障碍可操作性、导入导出往返与杀进程冷启动持久化。
- 性能验收使用同设备、可比负载的 **Release / Profileable** 构建记录帧数据与 `atrace`（高刷机滚动目标 Jank < 3%、P95 < 12ms），注明编译与预热状态。参考清单见 `docs/studio-validation.md`。
- 只报告有证据的结果，明确区分已设计、已实现、已真机验证与待办。

## Git

- 完成一个可理解、可回滚且已做适当验证的工作单元后自动提交；不制造空提交，不询问是否 commit（用户要求暂停时照办）。
- 只暂存当前任务相关文件，检查无凭据/本地产物，保留用户的其他修改。`git push` 仅在用户明确要求时执行。
