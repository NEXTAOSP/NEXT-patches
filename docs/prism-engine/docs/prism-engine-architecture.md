# PrismEngine 核心架构规范

> **状态**：现行唯一架构依据（2026-11-27 确立）
> **许可证**：全仓统一 **Apache-2.0**（含核心 SDK、可编程运行时、插件模块与自举 Studio）
> **配套路线**：`docs/prism-refactoring-roadmap.md`
> **治理入口**：`AGENTS.md`

---

## 1. 项目使命与核心哲学

**PrismEngine** 是面向类原生 Android（AOSP / uwuAOSP 系统应用与第三方 Compose 应用）的**跨应用统一、无头语义 UI 与可编程主题架构引擎（Headless Semantic UI & Programmable Theme Architecture Engine）**。

传统 Android 主题系统（RRO / Monet / 常规 JSON Token 皮肤）只能修改颜色、圆角、图标等**标量参数**，应用本身的页面拓扑、组件排布与交互物理仍然是写死的。PrismEngine 的目标是打破这一天花板：

1. **宿主声明语义，不写死拓扑（Semantic Intent First）**
   接入 PrismEngine 的应用只声明**业务结构、状态与动作意图**（例如：包含若干分区的导航壳、一组带实时指标与开关的操作项、上下文菜单意图），不在业务代码中硬编码“圆角卡片列表”或“底部悬浮胶囊栏”。
2. **主题自带架构，而非仅调参数（Theme Ships Its Own Architecture）**
   一个 `.prism` 主题包不仅可以提供色板与资源，还可以嵌入自己的**布局拓扑配方（Layout Archetype & Slot Tree）**、**自定义动画数学函数（Compiled Motion Functions）**与**交互状态机（Interaction State Graph）**。
   - 未安装第三方主题时，应用运行在内置的 **MD3 Expressive（MD3E）基线架构**上：纵向分组列表、弹性物理动效、底部导航栏。
   - 安装一套高度定制的 **Win10 Mobile（MetroUI）主题包**后，同一应用无需改一行代码，直接重排为 **巨型无衬线标题横向滑动枢轴（Panorama / Pivot）+ 2×2 / 4×2 动态磁贴网格（Live Tiles）+ 触点感知的 3D 透视按压倾斜（Pointer Tilt）+ 书脊翻转转场（Turnstile）**。
   - 安装 **HyperOS / Liquid Glass** 或 **像素复古** 主题包时，同样由主题包接管布局结构、手势曲线与按需材质。
3. **默认零额外开销，重型管线按需挂载（Zero-Overhead Baseline, Pay-for-What-You-Use）**
   系统级 UI 框架的生命线是 **稳 120fps**。默认 MD3E 基线与纯几何主题（如 MetroUI）**挂载 0 层实时背景捕获（Backdrop Capture）与 0 个重型离屏 Shader**；只有当激活的主题包显式声明需要液态玻璃等高级材质能力时，运行时才按需挂载对应材质插件。
4. **全仓纯净 Apache-2.0 与彻底自举（Clean License & Dogfooding）**
   - 核心库、运行时、可选扩展与 **Prism Studio** 全部采用 **Apache-2.0** 开源许可，彻底剥离历史 SukiSU（GPL-3.0）派生代码，确保所有模块（包括 Studio 本身）均可无障碍集成进类原生 AOSP 系统镜像。
   - 命名说明：`PrismEngine`（包名命名空间 `org.prismengine.*`）为本项目原创架构实现，与外部 GPL 许可的 Flutter `prism_ui` 无任何代码派生或依赖关系。

---

## 2. 模块分层蓝图（Gradle 拓扑）

```text
┌─────────────────────────────────────────────────────────────────────────┐
│  接入方：类原生系统应用（Settings / SystemUI / Launcher）· 第三方 App     │
│          Prism Studio（100% 基于 prism-core 自举的主题工作台与预览宿主）   │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ 只依赖轻量语义 API
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  :prism-core（Apache-2.0 · 极轻量核心契约与默认基线）                      │
│  · 无头语义原语（PrismShell / PrismSection / PrismCollection / Node…）  │
│  · 语义状态槽（Toggle / Action / Slider / Choice / LiveMetric / Sheet） │
│  · 纯净自研 MD3 Expressive 默认架构（零离屏捕获、原生 120fps 基线）        │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ 注册与委托渲染
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  :prism-runtime（Apache-2.0 · 可编程主题架构引擎）                        │
│  · Layout Archetype Engine：容器拓扑变换（列表 ⇄ 磁贴网格 ⇄ 枢轴页）       │
│  · Slot Tree Composer：节点内部槽位组合、条件渲染与排版规则               │
│  · Zero-GC Motion VM：编译态缓动公式、物理弹簧、错峰序列、手势映射求值器   │
│  · Interaction Graph：按压/拖拽/切换状态驱动的 2D/3D 矩阵与形状插值        │
│  · Pack IO & Subscription：.prism 包解析、校验、内容寻址资源与跨进程热更   │
└───────────────┬───────────────────────────────────┬─────────────────────┘
                │ 按 capability 动态挂载              │ 可选转换导入
                ▼                                   ▼
┌───────────────────────────────────┐ ┌───────────────────────────────────┐
│ :prism-materials-glass (可选插件)  │ │ :prism-importers-legacy (可选插件) │
│ · Kyant / Liquify / Prismal 后端  │ │ · MIUI/HyperOS 明文 .mtz + MAML   │
│ · 仅在主题声明玻璃材质时挂载捕获   │ │ · COUI 方言与旧版 Pack 兼容迁移    │
└───────────────────────────────────┘ └───────────────────────────────────┘
```

### 各模块职责边界

- **`:prism-core`**：所有接入 App 必选的唯一编译期入口。严禁在 `:prism-core` 中引入 Miuix、三方玻璃库、网络库或任何特定手机品牌的私货字段（如硬编码锁屏格言、特定 App 颜色键）。
- **`:prism-runtime`**：解析 `.prism` 主题包并将其内的布局架构、动画字节码、交互图与主题作者自定义属性（`editor.properties`）绑定到语义节点上，同时负责 `PackSubscription` 跨进程同步与 RRO 资源桥接。
- **`:prism-materials-glass`**：封装 `third-party/glass/` 中的 AGSL 折射、色散、模糊与液滴融合能力，向 `:prism-runtime` 注册 `SurfaceMaterialProvider` SPI。未激活时零内存、零渲染节点开销。
- **`:prism-importers-legacy`**：将外部既有主题生态（如 `.mtz`、COUI 方言包等）转换为标准内存态或磁盘态 `.prism` 主题模型，核心引擎自身只消费统一的 `.prism` 契约。
- **`:prism-studio`**：使用 `:prism-core` 语义组件构建的主题管理、实时参数/作者属性调优、组件/场景沙盒与商店客户端。Studio 自身就是全功能宿主——切换 MetroUI 主题时，Studio 自身界面即刻变为 MetroUI。

---

## 3. 三大核心机制设计

### 3.1 无头语义契约（Headless Semantic Primitives）

宿主应用只表达**“是什么（What）”**和**“能做什么（Intent & State）”**，把**“长什么样、怎么排、怎么动（How）”**完全交给当前激活的 `ThemeArchetype`：

```kotlin
// 宿主应用代码示例（无论是系统设置还是 Prism Studio 都这样写）
PrismShell(
    title = "网络与互联网",
    navigationItems = sections,
    selectedSection = currentSection,
    onSelectSection = { currentSection = it },
) { section ->
    PrismCollection(
        role = CollectionRole.PrimaryControls, // 语义角色：主控集合
        header = SectionHeader("连接开关与状态"),
    ) {
        toggleItem(
            id = "wlan",
            icon = SemanticIcon.Wifi,
            title = "WLAN",
            subtitle = "已连接 Home-5G",
            checked = wifiEnabled,
            onCheckedChange = { wifiEnabled = it },
            // 可选丰富语义：供支持动态磁贴或仪表盘的主题消费，普通列表主题可忽略或映射为尾部徽章
            liveTile = LiveTileMeta(preferredSpan = TileSpan.Wide2x1, metric = "866 Mbps"),
            onSecondaryDetail = { openWifiList() },
        )
        sliderItem(
            id = "hotspot_limit",
            icon = SemanticIcon.Hotspot,
            title = "热点带宽上限",
            value = limitMbps,
            valueRange = 10f..500f,
            unit = "Mbps",
            onValueChange = { limitMbps = it },
        )
        actionItem(
            id = "private_dns",
            icon = SemanticIcon.Shield,
            title = "私人 DNS",
            valueText = "自动",
            onClick = { showDnsDialog = true },
        )
    }
}
```

核心设计要点：
- **优雅升降级**：宿主可附带丰富的可选语义提示（如 `preferredSpan`、`liveMetric`、`importance`、`statusTone`）。MD3E 主题将其渲染为标准双行 Preference + 右侧状态值；MetroUI 主题则读取 `preferredSpan` 与 `metric`，将其渲染为宽幅 2×1 动态翻转磁贴，并在磁贴背面周期性轮播实时速率！
- **手势与无障碍保底**：无论主题如何重排视觉槽位，焦点顺序、`Role.Switch` / `Role.Button` 语义、TalkBack 读屏标签与键盘导航由 `:prism-core` 统一注入，保证极端主题下依然可操作、可回退。

---

### 3.2 布局拓扑配方引擎（Layout Archetype & Slot Recipe DSL）

主题包通过 `archetype.json` 定义从**语义角色**到**容器拓扑与槽位树**的映射，而不是只改间距数值：

1. **Shell 级拓扑模式（Shell Topology）**
   - `bottom_bar` / `floating_capsule`：经典底栏或悬浮胶囊底栏 + 页面转场（MD3E / iOS / HyperOS 常用）。
   - `panorama_pivot`：巨型超宽章节标题条 + 横向循环枢轴页，无底栏，次级命令收纳进底部可展开极简 `app_bar`（Win10 Mobile / WP8 Metro 标志性结构）。
   - `navigation_rail` / `split_pane`：大屏/平板或桌面风格双栏结构。
2. **Collection 级容器重排（Collection Layout）**
   - `vertical_list`：单列流式列表。
   - `grouped_cards`：圆角外包卡片 + 分割线（MD3E / HyperOS 设置风格）。
   - `tile_grid`：支持跨列/跨行（`1x1`、`2x2`、`4x2`）的网格排布器，支持主题按节点类型（如 `toggleItem` 默认 `2x2`，`actionItem` 默认 `4x1` 或 `2x2`）自动分配磁贴尺寸。
   - `masonry_bento`：便当盒式混排卡片（适合仪表盘类语义集合）。
3. **Node 级槽位树（Slot Tree）**
   主题可自定义单个业务节点内部的盒子组合（`Row` / `Column` / `Box` / `LayeredTile`），自由摆放内置语义槽位（`@icon`、`@title`、`@subtitle`、`@value`、`@control`、`@metric`、`@badge`）：
   - 在 **MD3E** 中，`toggleItem` 槽位树是：`Row(padding=16dp) { @icon, Column(weight=1) { @title, @subtitle }, @control(style=md3_switch) }`。
   - 在 **MetroUI** 中，同一个 `toggleItem` 槽位树被替换为：`Box(aspect=1:1, fill=checked ? $accent : $tileSurface, corner=0dp) { Align(Center) { @icon(size=36dp) }, Align(BottomStart) { @title(maxLines=1, style=metro_caption) }, Align(TopEnd) { @badge } }`——甚至不需要显示传统滑轨开关，整块磁贴本身就是开关与状态指示器！

---

### 3.3 零分配动画函数与交互微内核（Zero-GC Motion VM & Interaction Graph）

为了让主题开发者**“自己嵌入各种动画函数和完全不同的交互逻辑”**，同时杜绝脚本解释器带来的卡顿与安全风险，`:prism-runtime` 提供编译态 **Motion VM** 与 **Interaction State Graph**：

#### （1）可嵌入的动画函数（Motion Functions）
主题包可在 `motion.json` 中定义具名函数，供转场、状态切换、手势反馈引用：
- **解析缓动表达式（Compiled Math Expressions）**：支持基础算术、`pow`、`exp`、`sin`、`cos`、`abs`、`min`、`max`、`clamp`、`step`、`smoothstep`、`cubicBezier`。
  - 例：Metro 标志性极速切入急停曲线 `metro_expo_out`：`"1 - pow(1 - t, 5)"`。
  - 例：自定义弹性过冲函数：`"1 - exp(-6 * t) * cos(12 * t)"`。
- **物理求解器（Physics Solvers）**：阻尼谐振子弹簧（`spring(mass, stiffness, damping, initialVelocity)`）、摩擦衰减惯性滑动（`decay(friction)`）。
- **序列错峰函数（Stagger Functions）**：基于元素索引 `i`、总数 `n`、网格行列 `(row, col)` 计算延迟与幅度缩放。
  - 例：Metro 磁贴对角线波浪翻入：`delayMs = "(row * 35) + (col * 25)"`。

**执行模型**：主题加载时，表达式解析器一次性做语法与边界检查，编译为定长 `FloatArray` 逆波兰字节码（RPN Bytecode，单函数指令上限 64 条，无循环指令，保证 100% 停机）。动画帧内通过纯栈指针在寄存器级完成求值，**零装箱、零堆内存分配、耗时亚微秒级**。

#### （2）交互状态机与硬件矩阵映射（Interaction State Graph）
每个语义组件拥有标准交互输入变量：
- 归一化触点坐标 `px, py ∈ [-1, 1]`（以组件中心为原点，左上角为 `(-1, -1)`，右下角为 `(1, 1)`）
- 按压进度 `press ∈ [0, 1]`、选中进度 `checked ∈ [0, 1]`、拖拽偏移 `dx, dy`、手势速度 `vx, vy`、入场进度 `enter ∈ [0, 1]`

主题可直接将上述变量通过函数映射到 `graphicsLayer` 2D/3D 变换通道与视觉通道：
- **MD3 Expressive 开关/卡片交互**：按压时 `scaleX = "1 - 0.03 * press"`，开关拇指按 `SwitchMorph` 弹簧拉伸。
- **Win10 Mobile Metro 3D Tilt（触点感知透视倾斜）与 Turnstile（书脊翻转）**：
  - 按压磁贴右下角时，右下角下陷、左上角微翘：`rotationX = "-10 * py * press"`，`rotationY = "10 * px * press"`，`scale = "1 - 0.02 * press"`，`cameraDistance = 12f`！
  - 页面切换（Turnstile）：以屏幕左边缘为旋转轴（`transformOriginX = 0f`），旧页按 `metro_expo_in` 绕 Y 轴翻出至 `-75deg`，新页各磁贴按 `delayMs = "i * 22"` 从 `+65deg` 依次翻入归零！

---

## 4. `.prism` 主题包规范概览

标准 `.prism` 包为未加密 ZIP 归档（内容寻址资源 + 严格 JSON Schema 校验 + 主题作者自定义可调属性）：

```text
my-metro-theme.prism (ZIP)
├── manifest.json       # id, name, version, engineMinVersion, capabilities, author, license
├── archetype.json      # 全局 Shell 拓扑、Collection 布局映射、Node 槽位树、控件与弹层风格
├── motion.json         # 全局自定义缓动/错峰/手势映射函数库、页面转场与组件交互图
├── tokens.json         # 全局色彩体系（支持浅/深/纯黑 OLED/Exact/动态种子）、字体与间距（严禁写死宿主名）
├── properties.json     # 作者向用户暴露的可编辑属性声明（类型、范围、分组、绑定目标路径）
├── apps/               # 可选：单应用定向定制（按 Android 包名覆盖任意子集）
│   └── com.android.settings/
│       ├── archetype.json  # 可选：仅为该应用定制完全不同的排版、壳拓扑与控件/弹层风格
│       ├── motion.json     # 可选：仅为该应用定制完全不同的动画函数与交互图
│       └── tokens.json     # 可选：仅为该应用覆盖配色、字重、间距或标题模板
└── resources/          # SHA-256 命名的字体、SVG/矢量图标、NinePatch、帧序列与纹理
```

可导入文件、字段与运行时限制见 [Prism Pack v1](prism-pack-v1.md)。

### 兼容性与安全底线
- **能力门控（Capability Gate）**：`manifest.json` 显式列出所需能力（如 `["archetype.layout.v1", "motion.vm.v1"]`；若用到液态玻璃则加 `"material.glass.kyant.v1"`）。引擎遇到高于自身版本的未知必需能力时安全回退并给出明确诊断报告，绝不崩溃或静默吞掉配置。
- **沙盒安全**：主题包仅含声明式结构、受限数学字节码与静态媒体资源，**禁止加载可执行 DEX / SO / 反射调用**，确保可安全应用于 SystemUI 等高特权系统进程。
- **紧急安全回退（Safe Fallback）**：无论在 Studio 还是系统进程，连续启动异常或用户触发救援开关时，可一键旁路外部主题包回到内置 `BaselineMd3eArchetype`。

---

## 5. 标杆验证矩阵：同一宿主下的跨物种变形

为防止架构再次退化为“只会调圆角和模糊半径的参数表”，PrismEngine 的核心验收必须同时通过以下两套截然不同的内置基准架构对照：

1. **基线架构 A：`md3-expressive`（内置默认，零外部包）**
   - **拓扑**：顶部折叠大标题栏 + 分组圆角卡片列表 + 底部胶囊/标准导航栏。
   - **交互与动效**：MD3 Expressive 弹簧物理、开关拇指形变、ModalBottomSheet 与级联菜单。
   - **渲染开销**：0 层 Backdrop Capture，稳跑 120fps。
2. **标杆主题包 B：`win10-metro`（内置纯开源示范 `.prism` 包）**
   - **拓扑**：`panorama_pivot` 超大字号横向滑动章节头 + `tile_grid`（`2x2` / `4x2` / `1x1` 混排纯直角磁贴，`corner = 0dp`）+ 底部极简三点展开式命令栏。
   - **交互与动效**：触点坐标驱动的 `3D Pointer Tilt` 透视按压下陷、动态磁贴正反面周期性 3D 翻转展示 `liveMetric`、页面切换 `Turnstile` 错峰书脊翻转、`metro_expo_out` 曲线。
   - **渲染开销**：纯硬件矩阵变换（`RenderNode` 属性动画），0 层模糊捕获，稳跑 120fps。
3. **标杆主题包 C：`hyper-liquid`（挂载 `:prism-materials-glass` 插件示范包）**
   - **拓扑**：悬浮液态导航胶囊 + 分层半透卡片 + 同窗采样玻璃弹层。
   - **交互与动效**：阻尼拖拽拉伸、连续折射/色散与液滴菜单展开。
   - **渲染开销**：仅在激活该包时挂载单一玻璃捕获后端，受帧率预算严格约束。

---

## 6. 性能预算与工程铁律

1. **默认路径零捕获**：未声明 `material.glass.*` 能力的主题，视图树中不得存在任何 `layerBackdrop` / `RenderEffect` 离屏捕获节点。
2. **帧内零解析、零分配**：所有主题颜色、尺寸、槽位树引用和 Motion VM 字节码必须在主题加载/切换时（后台线程）预编译为 `@Immutable` 内存模型；绘制与手势回调内严禁 JSON 查找、字符串分割或正则匹配。
3. **列表虚拟化友好**：`PrismCollection` 无论是渲染为 `LazyColumn`（MD3E）还是 `LazyVerticalGrid`（Metro 磁贴），都必须保持稳定的 `key` 与 `contentType`，禁止在滚动项内无节制嵌套 `SubcomposeLayout`。
4. **真机实测为准**：所有架构里程碑必须在真实高刷设备上使用 **Release / Profileable** 构建采集可比滚动与转场帧数据（目标：120Hz 下滚动 Jank < 3%，P95 帧耗时 < 12ms），不以 Debug 构建、单测绿灯或关闭核心交互冒充性能达标。
