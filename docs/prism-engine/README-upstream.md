# PrismEngine

**面向类原生 Android（AOSP / uwuAOSP 与第三方 Compose 应用）的跨应用统一、无头语义 UI 与可编程主题架构引擎。**

> 全仓统一采用 **Apache-2.0** 开源许可（原探索代号 `OpenMIUI`）。

---

## 为什么是 PrismEngine？

传统 Android 主题方案（RRO / Monet / 扁平 JSON Token）只能修改颜色、圆角或图标等**静态参数**，无法改变应用的页面拓扑、组件结构与交互物理。

**PrismEngine** 将宿主应用的**业务语义**与**视觉/交互架构**彻底解耦：
- **宿主只写语义意图**：接入 `:prism-core` 的应用只声明导航分区、业务集合、状态与动作（如开关、滑块、操作项、实时指标、弹层意图），不写死具体的列表容器或导航栏样式。
- **主题自带完整 UI 架构**：一个 `.prism` 主题包不仅可以改色板与资源，还可以嵌入：
  - **布局拓扑配方（Layout Archetype & Slot Tree）**：将同一页面从 `MD3 Expressive`（折叠顶栏 + 分组圆角列表 + 底栏）直接重排为 `Win10 Mobile MetroUI`（横向巨型标题 Panorama 枢轴 + 2×2/4×2 动态磁贴网格 + 底部展开命令栏）或其他风格。
  - **零分配动画函数微内核（Zero-GC Motion VM）**：主题可内嵌编译态缓动公式、物理弹簧、行列错峰序列（`Stagger`）与手势映射函数。
  - **交互状态图（Interaction Graph）**：驱动触点感知的 3D 透视按压倾斜（`Pointer Tilt`）、书脊翻转转场（`Turnstile`）、拇指形变等硬件加速交互。
- **默认零额外开销（120fps 基线）**：内置纯净自研 `MD3 Expressive` 默认架构，非玻璃主题保持 **0 层离屏背景捕获（Backdrop Capture）**；液态玻璃（`:prism-materials-glass`）与历史包转换器（`:prism-importers-legacy`，如 `.mtz`/COUI 转 `.prism`）均作为可选插件按需挂载。

---

## 核心文档导航

- **开发约定与许可边界**：[AGENTS.md](AGENTS.md)
- **核心架构与 `.prism` 协议规范**：[docs/prism-engine-architecture.md](docs/prism-engine-architecture.md)
- **M1–M6 重构路线图与存量资产处置**：[docs/prism-refactoring-roadmap.md](docs/prism-refactoring-roadmap.md)
- **验证与性能基准清单**：[docs/studio-validation.md](docs/studio-validation.md)
- **AOSP / uwuAOSP 系统集成指南**：[docs/prism-aosp-integration.md](docs/prism-aosp-integration.md) · [aosp/Android.bp](aosp/Android.bp)
- **当前进度与待办事项**：[notes/open-work.md](notes/open-work.md) · [notes/status.md](notes/status.md)
