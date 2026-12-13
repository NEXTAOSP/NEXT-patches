# PrismEngine 验证与回归参考

这是按需使用的验证参考清单，配套 `AGENTS.md` 与 `docs/prism-engine-architecture.md`。局部开发选择受影响路径；核心运行时重构、跨拓扑主题引擎里程碑或完整版本交付时覆盖对应全区域。

## 1. 基本验证纪律

- **构建、门禁与单测**：校验依赖纯净度（`:prism-core` / `:prism-runtime` / `:prism-studio` 零 GPL 依赖；`:prism-core` 零玻璃库与零品牌私货耦合）、JSON Schema 一致性与微内核单测。若改动涉及 `third-party/glass/`，必须运行 `tools/glass/verify_sources.py`。
- **真机实测与截图审查**：有连接设备时检查真实渲染、手势交互、无障碍节点与 crash/ANR 缓冲区，原始证据保存在被忽略的 `artifacts/device-test/`。自动化输入前确认前台窗口归属目标应用，外部界面抢前台时立即中止输入。
- **持久化与往返闭环**：主题切换、布局拓扑变更与作者属性修改须覆盖 `force-stop` 冷启动持久化；`.prism` 包导出与重导入须验证 manifest、archetype、motion、tokens、properties 与内容寻址资源完整一致。
- **可比性能基准**：性能结论必须基于 **Release / Profileable** 构建，在同设备、同语义数据负载下采集帧时间分布（`dumpsys gfxinfo framestats`）与 `atrace`：
  - 零捕获主题（如 `md3-expressive` 基线、`win10-metro`）：视图树须确认 **0 层离屏 Backdrop Capture**，120Hz 设备连续滚动目标 **Jank < 3%，P95 < 12ms**。
  - 玻璃插件主题（如 `hyper-liquid`）：验证单一后端挂载，切回非玻璃主题后捕获节点彻底卸载、帧率恢复基线水平。

## 2. 核心架构验收范围（随 M1–M6 里程碑递进）

- **跨拓扑变形对照（核心标杆）**：
  - 同一语义宿主页面（零业务代码分支）在 `md3-expressive`（折叠顶栏 + 分组圆角列表 + 底栏胶囊）与 `win10-metro`（`panorama_pivot` 横向大标题枢轴 + `2x2`/`4x2` 动态磁贴网格 + 底部展开命令栏）间一键切换，拓扑、排版、焦点顺序与业务状态完全同步。
- **Motion VM 与交互图验证**：
  - 自定义数学缓动函数（如 `metro_expo_out`）、行列错峰序列（`Stagger`）求值准确且帧内零分配。
  - 触点感知的 **3D Pointer Tilt**（按压磁贴四角与中心产生对应方向透视倾斜）、**Turnstile** 书脊翻转页面转场、以及开关/滑块物理交互跟手无抢夺。
- **自举 Studio 全链路**：
  - Studio 自身界面完整跟随激活的 `.prism` 主题架构变形。
  - 主题作者自定义属性（六种类型、范围/步长、依赖启停、重置默认）实时驱动目标 `tokens` / `motion` / `archetype` 参数并随包保存。
  - 异常/超版本能力 `.prism` 包安全拒绝并回退至内置 `BaselineMd3eArchetype`，无崩溃、无残留脏状态。
- **可选插件与系统桥接**：
  - `:prism-importers-legacy` 导入明文 `.mtz` / COUI 包转换为标准 `.prism` 并输出清晰的未映射报告。
  - `PackSubscription` 跨进程文件原子更新与广播通知准确触发订阅端热重载。

## 3. 历史踩坑备忘（避坑索引）

- **离屏自采样死锁/栈溢出**：严禁在同一 `layerBackdrop` 捕获子树内部直接对同一 backdrop 调用 `drawBackdrop`（会导致 RenderThread `prepareTree` 递归栈溢出 SIGSEGV）；页内采样或弹层采样必须走同窗独立 Portal 层或兄弟捕获层。
- **多层常驻捕获拖垮帧率**：旧版 Studio 在默认状态下混挂根捕获与重型修饰符，导致骁龙 8 Gen 3 滚动掉帧 >35%；新架构严格执行「非玻璃主题零捕获挂载」。
- **横向手势竞争**：横向枢轴（Pivot / Pager）与子组件（Slider / 可拖拽开关）同屏时，子组件水平拖拽须在 `Main` pass 优先消费，空白区域保留翻页手势。
- **异步防抖丢数据**：参数编辑若采用 IO debounce，必须在生命周期 `onStop` 同步 flush，并用 `force-stop` 冷启动验证。
- **Popup / NavigationEvent 宿主依赖**：Compose 新版弹出层依赖 `NavigationEventDispatcherOwner`，升级 `activity-compose` 时需确保 `navigationevent-compose` 配套齐备。
