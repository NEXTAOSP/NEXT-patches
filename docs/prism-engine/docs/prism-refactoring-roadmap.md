# PrismEngine 彻底重构路线图

> **制定日期**：2026-11-27
> **目标**：将当前耦合了旧名 `OpenMIUI`、SukiSU GPL 壳与平铺参数表的代码库，彻底重整为全仓纯 **Apache-2.0**、支持跨拓扑布局重排与内嵌动画函数的 **PrismEngine**。
> **架构规范**：`docs/prism-engine-architecture.md`

---

## 1. 存量资产审计与处置决策

在动手重构前，明确现有仓库各部分的去留，做到**取其精华、去其包袱、彻底消除许可隐患**：

### 1.1 直接复用与提炼的资产（迁入 Apache-2.0 新模块）
- **原子包读写与资源管线**（原 `PackIo.kt`、`PackResources.kt`、`PackSubscription.kt`）：SHA-256 内容寻址、防半写损坏、跨进程热监听机制成熟，升级 schema 后迁入 `:prism-runtime`。
- **主题作者可声明属性系统**（原 `ThemeEditorProperties.kt`）：六种强类型属性、范围/步长/依赖图校验思路完全契合新架构，升级绑定路径以支持绑定 `archetype`、`motion` 与 `tokens`，迁入 `:prism-runtime`。
- **手势防冲突与玻璃避坑经验**（原 `ChildFirstPagerSwipe.kt`、自采样防递归栈溢出守卫、同窗 Portal 弹层定位计算）：保留核心自研算法，分别迁入 `:prism-core` 与 `:prism-materials-glass`。
- **三方玻璃完整源码树**（`third-party/glass/`：Kyant Backdrop / Liquify / PrismalAGSL，均为 Apache-2.0 / MIT）：原封不动保留锁文件与校验脚本，仅由可选模块 `:prism-materials-glass` 依赖，从核心 SDK 中解耦。
- **历史主题方言解析器**（原 `MtzIo.kt`、`ColorCatalog.kt`、`MamlLayout.kt`、`CouiDialect.kt`）：全部隔离迁入可选模块 `:prism-importers-legacy`，作为外部包转 `.prism` 的转换插件保留。

### 1.2 彻底剥离与废弃的包袱
- **移除全部 SukiSU Ultra（GPL-3.0）派生源码与加密协议**（原 `theme-studio/src/main/java/.../ui/sukisu/*`、`SukiThemeCrypto.kt`、`SukiThemeImport.kt`、`theme-studio/LICENSE` GPL 声明）：彻底清除 GPL 传染源，使 `:prism-studio` 回归纯净 Apache-2.0，未来可直接预装进类原生 AOSP 系统。
- **解除核心库对 `miuix` 的强绑定**：核心 `:prism-core` 不再强依赖 `top.yukonga.miuix.kmp`；Miuix 风格若需保留，仅作为可选扩展或纯主题预设表达，不再绑架所有接入 App 的依赖树。
- **清理硬编码业务 Token**：废弃原 `ThemeTokens` 中写死的 `letterLine1`（锁屏一言）、`contactsAccent`、`mmsAccent`、`moduleDescriptionMaxLines` 等具体业务私货，统一替换为通用语义角色与主题自定义槽位。

---

## 2. 分阶段重构里程碑（M1 – M6）

按逻辑完整、每步可编译可验证的顺序推进：

### M1：建立模块骨架、`:prism-core` 语义原语与 `:prism-runtime` 微内核
- **范围**：
  1. 建立新 Gradle 模块结构：`:prism-core`、`:prism-runtime`（命名空间 `org.prismengine.core` / `org.prismengine.runtime`）。
  2. 定义无头语义契约：`PrismShell`、`PrismSection`、`PrismCollection`、`PrismNode`（`Toggle` / `Action` / `Slider` / `Choice` / `Metric`）及 `PrismOverlay` 意图模型。
  3. 实现 **Zero-GC Motion VM**（RPN 数学表达式编译器、分段贝塞尔/指数/弹簧求解器、行列错峰 `Stagger` 求值器）与 **Interaction State Graph**（触点归一化坐标 `(px, py)`、按压/选中/入场通道到 2D/3D `graphicsLayer` 变换的纯函数映射）。
  4. 实现 **Layout Archetype & Slot Recipe Engine**（支持 `bottom_bar` / `panorama_pivot` 壳拓扑、`grouped_cards` / `tile_grid` 集合容器重排、以及节点内部声明式槽位树渲染）。
  5. 定义 `.prism` Pack v1 JSON Schema 与编译态内存加载器（迁移并升级原子 IO 与作者属性校验）。
- **验收标准**：
  - `:prism-core` 依赖树干净（零 GPL、零玻璃库、零 Miuix 强绑）。
  - 单元测试完整覆盖：表达式编译与边界保护、3D Tilt / Turnstile 数值求值、槽位树拓扑切换、`.prism` 包往返序列化与畸形包拒绝。

### M2：纯净 `md3-expressive` 默认基线与 120fps 性能立标
- **范围**：
  1. 在 `:prism-core` 中干净自研 `BaselineMd3eArchetype`（基于官方 `androidx.compose.material3` 与 `MaterialKolor`，Apache-2.0/MIT），完整消费语义节点、色彩角色、字体缩放与内置物理动效。
  2. 确保默认基线 **0 层离屏背景捕获**、稳定的 Lazy 列表 `key`/`contentType` 与重组范围隔离。
- **验收标准**：
  - 在已连接真机（如 `NX721J` SM8650）上构建 **Release / Profileable** 测试宿主，同负载连续滚动采帧 + `atrace` 验证：Jank < 3%，P95 < 12ms，彻底终结旧架构掉帧 35% 的顽疾。

### M3：`win10-metro` 标杆主题包与跨架构变形闭环
- **范围**：
  1. 制作内置纯开源示范包 `win10-metro.prism`：声明 `panorama_pivot` 横向大标题枢轴壳、`tile_grid`（`2x2` / `4x2` / `1x1` 动态磁贴网格）、直角纯平色块槽位树、`metro_expo_out` 曲线、触点感知的 **3D Pointer Tilt** 按压透视倾斜、动态磁贴正反面指标翻转与 **Turnstile** 页面错峰翻转转场。
  2. 在同一语义页面上实现 **一键热切换 `md3-expressive` ⇄ `win10-metro`**，业务代码零改动，UI 布局拓扑、交互方式与动画物理完全切换。
- **验收标准**：
  - 真机实测并截图存证两种架构下的完整交互（列表开关/滑块 vs 磁贴点击/3D 按压倾斜/Pivot 横滑/底部展开命令栏）、无障碍焦点可用性、冷启动持久化与 Release 120fps 帧率数据。

### M4：重写纯 Apache-2.0 自举 `:prism-studio` 并清退旧 GPL 模块
- **范围**：
  1. 用 `:prism-core` 无头语义 API 构建全新的 `:prism-studio`（主题库切换、实时 Token 与作者属性编辑、Motion/Archetype 预览沙盒、`.prism` 导入导出、纯开源协议在线目录源）。
  2. Studio 自身整壳跟随当前激活的 `.prism` 主题架构变形（自举验证）。
  3. 正式下线并移除旧 GPL `theme-studio` 中的 SukiSU 派生代码，全仓许可证统一为 Apache-2.0（保留三方 MIT/Apache 玻璃库原始声明）。
- **验收标准**：
  - 许可证与依赖门禁脚本通过（全仓无 GPL 代码、无 root 管理器残留）；Studio 在 MD3E 与 MetroUI 等多架构下全流程真机可用，导入导出与杀进程冷启动往返通过。

### M5：按需挂载 `:prism-materials-glass` 与 `:prism-importers-legacy`
- **范围**：
  1. 将三套玻璃后端封装为 `:prism-materials-glass` 插件，制作 `hyper-liquid.prism` 示范包；验证仅在启用玻璃主题时挂载捕获层，切回 MD3E / MetroUI 后捕获层完全卸载且帧率无退化。
  2. 将 `.mtz` / MAML / COUI 转换器整理进 `:prism-importers-legacy`，实现导入外部包自动转换为 `.prism` 工程并在新 Studio 中编辑与预览。
- **验收标准**：
  - `tools/glass/verify_sources.py` 169 个上游原始文件锁校验通过；玻璃与非玻璃主题切换前后内存/渲染层与帧率对照达标；`.mtz` 样本导入转换与未映射报告测试通过。

### M6：类原生系统层（AOSP / uwuAOSP）接入示范与系统应用通道
- **范围**：
  1. 完善系统级 `ThemeApplyChannel`（特权 RRO 生成/启用 + 系统共享目录 `/data/system/prism-active` 或自定义服务同步 + `ACTION_PRISM_THEME_CHANGED` 广播）。
  2. 提供首个类原生系统级模块（如系统设置子模块或独立桌面/控制中心原型）接入 `:prism-core` 的参考实现，验证跨应用安装一套 `.prism` 主题包后多应用同步切换 UI 架构与交互。
- **验收标准**：
  - 多进程订阅热更新、异常主题自动安全回退与系统级授权边界验证通过。
