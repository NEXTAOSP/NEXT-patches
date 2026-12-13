# PrismEngine 未完成工作（按里程碑顺序）

> 现行唯一架构依据：`docs/prism-engine-architecture.md`
> 分阶段重构路线图：`docs/prism-refactoring-roadmap.md`
> 用户最新要求优先；每完成一个可验证的逻辑工作单元更新本表。

---

## 当前主线（PrismEngine 架构重构 M1 – M6）

- [x] **M0：项目重定位与全套顶层纲领确立（2026-11-28）**
  - 确立项目新名称 **PrismEngine** 与全仓统一 **Apache-2.0** 许可策略（计划彻底清退 SukiSU GPL 派生代码，解除核心对 `miuix` 与玻璃库的强耦合）。
  - 完成无头语义 UI 原语、布局拓扑配方（Layout Archetype & Slot Tree）、零分配动画函数微内核（Zero-GC Motion VM & Interaction Graph）、`.prism` 包协议与 120fps 零捕获基线规范编写。
  - 更新 `AGENTS.md`、`.cursor/rules`、`.cursor/hooks`、`openmiui-gate` skill、`docs/studio-validation.md` 及历史文档归档指引。**当前仅完成文档纲领重整，尚未改动 Gradle 模块与 Kotlin 源码。**

- [x] **M1：建立 `:prism-core` 语义原语与 `:prism-runtime` 可编程微内核（2026-11-28 PASS）**
  - 新建纯净 Apache-2.0 模块 `:prism-core` 与 `:prism-runtime`（命名空间 `org.prismengine.*`）。
  - 实现无头语义契约（`PrismShell` / `PrismSection` / `PrismCollection` / `PrismNode` / `PrismOverlay`）、Zero-GC Motion VM（64 指令上限 RPN 字节码）、Interaction State Graph、Layout Archetype & Slot Recipe Engine（含 `ControlStyle` / `OverlayStyle` 通用契约）及 `.prism` Pack v1 原子会话与作者属性绑定，单测与边界门禁全部通过。

- [x] **M2：纯净 `md3-expressive` 默认基线与 120fps 真机立标（2026-11-28 真机 PASS）**
  - 在 `:prism-core` 内自研零离屏捕获的 `BaselineMd3eArchetype`（官方 Material3 + MaterialKolor）。
  - 真机 `NX721J`（SM8650，1116×2480）Release APK 12 次同负载连续滚动实测：827 帧、**Jank 1.69%（P50 5ms / P95 10ms）**，0 层离屏捕获，达成 <3% / <12ms 红线。

- [x] **M3：`win10-metro` 标杆主题包与跨拓扑变形闭环（2026-11-28 真机 PASS）**
  - 内置纯开源 `win10-metro.prism` 100% 数据驱动（零 `themeId` 硬编码）：`panorama_pivot` 横向大标题枢轴 + `tile_grid`（`2x2`/`4x2`/`1x1` 动态磁贴）+ 触点感知 3D Pointer Tilt + Turnstile 转场 + 动态磁贴背面指标翻转 + `angular_flat` 直角滑块/粗边框组合框/开关 + `full_bleed_band` WinPhone 全宽横带弹窗（Dialog / Sheet / TextInput / Menu）。
  - 自举 `:prism-studio`（纯 Apache-2.0 骨架）真机实测：双架构一键变形、直角滑块在 `HorizontalPager` 内横拖 `42.0% → 82.25%` 无误切页、杀进程冷启动持久化保留、crash 0；Release 12 滑实测 839 帧、**Jank 0.00%（P50 5ms / P95 6ms / P99 7ms）**。证据位于 `artifacts/device-test/prism-nx721j-qa/`。

- [ ] **M4：纯 Apache-2.0 自举 `:prism-studio` 重写与清退旧 GPL 模块**
  - 使用 `:prism-core` 语义原语重写 `:prism-studio`（主题管理、实时参数与作者属性调优、Motion/Archetype 沙盒、`.prism` 导入导出、纯开源 HTTPS 目录源），Studio 自身整壳跟随激活主题变形。
  - 移除旧 `theme-studio` 中的 SukiSU（GPL-3.0）派生源码与专有加密包代码，全仓通过纯 Apache-2.0/MIT 许可与依赖边界校验。

- [ ] **M5：按需挂载 `:prism-materials-glass` 与 `:prism-importers-legacy`**
  - 将 `third-party/glass/` 三套玻璃后端封装为 `:prism-materials-glass` 可选插件（提供 `hyper-liquid.prism` 示范包），验证非玻璃主题下 0 捕获开销、切回无退化。
  - 将存量 `.mtz` 明文解析、色词典、最小 MAML 与 COUI 映射器迁入 `:prism-importers-legacy`（转换为标准 `.prism` 工程并生成未映射报告）。

- [ ] **M6：类原生系统层（AOSP / uwuAOSP）接入示范与系统应用通道**
  - 完善特权 RRO 生成/启用与跨进程 `PrismSubscription` 系统级同步通道，提供类原生系统应用（如系统设置子页或桌面/控制中心原型）接入 `:prism-core` 的端到端验证。

---

## 已冻结 / 归档的旧版 `OpenMIUI` 支线说明

- 旧版基于 SukiSU GPL 双壳（Material + Miuix 并排）的局部补丁验收、`.sukisu` 管理器包适配及旧 Studio 卡顿调优不再单独在旧代码上堆叠，统一由上述 **M1–M5** 新架构替代解决（旧版一加 12 掉帧 35.65% 的教训已转化为新架构「默认零离屏捕获 + 编译态零分配 Motion VM」硬指标）。
- 早期已验证通过的资产（原子 ZIP IO、SHA-256 资源池、`PackSubscription`、作者强类型属性模型、手势防抢与防自采样栈溢出守卫、`.mtz`/MAML/COUI 解析、169 个三方玻璃锁文件）在 M1–M5 重构中按需迁移复用，历史时间线保留在 `notes/status.md`。
