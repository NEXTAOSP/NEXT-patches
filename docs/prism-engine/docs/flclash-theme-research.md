# FlClash 主题包：源码研究与通用接口规格

日期：2026-11-08。研究目标是把 FlClash 的完整视觉语言与交互规则做成 OpenMIUI 可高度自定义主题。当前交付为源码研究，主题包实现尚未开始。

## 1. 版本、证据和研究边界

- 上游：[chen08209/FlClash](https://github.com/chen08209/FlClash)，固定 v0.9.3，commit `be84736605527034689c95bf27828ff27d912c5e`，2026-11-04，pubspec 版本 `0.9.3+2026110401`。
- 实际 UI 后端是 git submodule [chen08209/prism_ui](https://github.com/chen08209/prism_ui/tree/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185)，固定为主仓库 gitlink `63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185`。不能拿 Prism 最新 HEAD 代替这一版本，也不能仅研究 FlClash 的 theme.dart。
- 两个仓库根 LICENSE 都是 GPL-3.0。按本仓约定只作 UX/视觉/行为规格参考，不复制 Flutter 组件、shader、图标路径或将其变成系统依赖。OpenMIUI 实现优先使用已有 Apache-2.0 Compose/Miuix 与单一玻璃后端，缺口按通用接口自研。
- **S 级静态证据**：索引 FlClash 的 pages/views/features/ui/widgets 共 152 个 Dart 文件，Prism lib 中非 generated 的 144 个文件，共 296 个文件；记录路径、哈希、类、控件引用、文案 key、动画与平台条件。索引不等于 296 个文件均已逐行审阅或运行验收。关键主题、布局、控件、弹层与转场机制另外定向追踪，见下文。
- **V 级图像证据**：直接看过上游 `snapshots/preview.png` 与 `preview-dark.png`，覆盖手机/桌面、蓝色浅色/橙色深色的仪表盘。它们是仓库预览图，不作为所有实际运行状态的截图证据。
- **R 级运行证据缺失**：当前无 Flutter/Dart 命令，`adb devices -l` 无设备。本轮未构建/运行 FlClash，未测试其网络功能；不声称已实测全部 UI、触感、shader 或性能。源码里的“iOS 27”是作者对设计的描述，不作为本报告对平台版本的独立结论。
- 本地参考源码位于 `/tmp/openmiui-flclash-research-20261108` 和 `/tmp/openmiui-prism-research-20261108`。证据生成脚本与机器索引位于 gitignored 的 `artifacts/flclash-research/build_inventory.py`、`ui-source-inventory.json`。后续复查以提交哈希为准。

## 2. 主题的视觉方向

视觉骨架：连续圆角的大卡片、低彩度分层背景、鲜明但面积克制的强调色、字重明确的状态数字、等宽数字与小号单位、分组设置行、浮动导航与有层级的弹层。玻璃是可选材质，不是所有卡片都透明。

默认强调色 `#007AFF`，预设还有紫、粉、红、橙、黄、绿、灰；具体浅深色取当前种子与颜色策略。预览图的“浅蓝/深橙”不能直接当成固定两色主题。主题应同时提供固定配色和跟随动态种子两种方式。

把这些样式应用到 Studio 的工作室/预览/主题/关于及其控件，保留 OpenMIUI 的真实业务。仪表盘、节点、配置、记录等提取为可复用页面配方，不把代理客户端的业务、VPN 或服务器内容塞入主题框架。

## 3. 全区域页面与交互清单

下列为静态页面/状态覆盖清单；源文件完整索引见附录。表中子页、菜单、弹层都属于后续皮肤覆盖范围。

| 区域 | 页面、状态和交互 | 对主题框架的需求 |
|---|---|---|
| 主壳 | 手机：Dashboard、Proxies（条件出现）、Profiles、Tools；请求/DNS/资源/日志按模式进入 Tools。桌面有侧栏及各分支独立 Navigator | 自适应导航、可选浮动/固定底栏、标签与选中态、侧栏收展、保留页面状态 |
| 仪表盘 | 11 类可选部件：当前出口、速度、出站模式、VPN、网络接管、服务状态、配置、代理组、连接统计、内网 IP、内存。桌面还有连接/请求/DNS 表格与更新按钮 | 大小卡片、图表、状态徽章、分段控件、指标数字、连接卡片、真实异步状态 |
| 仪表盘编辑 | 手机式布局添加/移除/拖拽重排、编辑摆动、抬升与占位回流；当前出口卡不可移除 | 可编辑配方、布局持久化、编辑态动效，必需模块约束由宿主定义 |
| 代理 | Tab/列表两种组织；按默认/延迟/名称排序；松/标准/紧密布局；卡片大小；图标填充/线框/隐藏；隐藏超时；搜索、测速、定位选中节点、组折叠 | 可选卡片、分组标题、可滚动分段导航、网格密度、状态色、菜单与加载态 |
| 代理提供者 | 更新/预览/编辑、订阅用量、更新时间、条目数 | 进度条、元数据行、操作菜单和详情弹层 |
| 配置列表 | 本地/远程/自建；当前项选中、更新、排序；添加、改名、编辑、链接/二维码/文件分享、扩展设置 | 选中卡片、上下文菜单、图标槽位、列表/网格适配、重排弹层 |
| 配置导入/编辑 | 链接、文件、扫码、桌面从手机发送、自建；名称/URL/密钥/自动更新间隔、文件变更提示；预览 YAML | 多种输入皮肤、校验、密码显示、确认/取消、脏状态提示 |
| 自建配置 | 自定义节点、拨号器、代理组、组成员、提供者、规则、图标选择；表单与问题横幅 | 通用表单组、列表/字典编辑、多选、嵌套表单、图标网格、错误状态 |
| 配置扩展 | 标准/脚本切换、全局规则、匹配目标、应用更改 | 分段选择、分组列表、可编辑规则、底部主操作 |
| 请求/连接 | 实时与近期、列表/桌面表格、过滤/分组/排序/搜索、暂停/关闭连接、来源/目标/出口/流量/时长 | 高密度记录皮肤、表头/斑马行/排序、空态、详情、长文本与复制 |
| 请求详情 | 基本信息、代理链、网络信息、详细 Tab；条件启用的 HTTP 请求/响应、头/体/hex 等 | 键值行、可选文本、详情 Tab、代码/二进制视图、菜单与嵌套弹层 |
| DNS | 缓存、域名、记录类型、来源、耗时、结果、响应码、详情、清缓存 | 同一记录/表格体系、状态徽章与错误信息 |
| 日志 | 实时记录、查询/过滤、暂停、导出、空态 | 级别/时间/正文样式、记录列表、搜索、工具栏 |
| 资源 | Geo 数据、图标集、规则提供者、脚本、条件模块；自动更新时间/地址、更新状态 | 分组卡片、图标/文件/远程来源皮肤、更新进度与失败恢复 |
| 工具 | 其他页面入口、语言、主题、桌面快捷键、Android 应用访问控制、备份、高级/常规、免责声明/关于/开发者 | 分组设置行，入口随宿主能力出现，不由主题伪造能力 |
| 主题设置 | 系统/浅/深、纯黑、种子预设/自定义/跟随系统、4 种颜色策略、浮动/固定栏、滑动/淡变 Tab、无/标准/Ultra 玻璃、桌面侧栏模糊、字体、80–140% 字号 | 直观缩略预览选择、调色板、参数范围/依赖、实时预览与落盘 |
| 自定义颜色 | 网格/光谱/HSV 滑块/Hex 输入、当前颜色预览、确认 | 调色器通用控件、草稿与提交语义 |
| 常规/网络 | 启动/后台、请求与更新、端口、认证、日志级别、证书检查等；Android VPN、桌面系统代理/TUN、DNS 劫持、路由/绕过项 | 设置开关、选项、文本/数字校验、平台可见性、折叠章节 |
| 高级配置 | DNS、NTP、TUN、嗅探、覆盖项；规则/脚本/提供者/过滤器/图标集/UA/按需连接；嵌套列表/字典、导入/编辑/重排 | 覆盖值/默认值标记、嵌套表单、多选/添加/删除、代码编辑与提示 |
| 条件 MITM 页面 | 模块、证书状态、匹配域名、捕获选项、模块详情/参数/资源、请求体与导出菜单 | 条件页也纳入样式盘点；默认构建的 `mitmFeature` 为 false，不能声称默认可见 |
| 应用访问控制 | Android 权限状态、应用图标与搜索、白/黑名单、系统应用/排序/全选、剪贴板导入导出、保存 | 多选列表、权限说明、底部操作栏与禁用态 |
| 备份/恢复 | WebDAV 配置/连接状态、本地文件、恢复范围选择、备份结果 | 状态指示、密码输入、确认对话框、异步动作 |
| 快捷键/字体 | 桌面快捷键录入、冲突提示与删除；系统字体列表、字样预览与选择 | 键帽、录入弹窗、字体槽位和系统回退 |
| 编辑器 | YAML/脚本、补全弹窗、查找/替换/大小写/正则、行折叠/换行与字号、撤销重做、剪贴板菜单 | 独立语法颜色角色、等宽字体、输入焦点/选区/光标、工具条与弹出建议 |
| 辅助状态 | 首次免责声明与确认、初始化错误/堆栈/复制/退出；扫码框/相册/闪光灯/权限失败；关于/更新/贡献者；开发者操作页 | 错误/许可/权限的完整状态皮肤、空态/加载/重试、适配长文与大字体 |

### 3.1 避免把宣传图当默认布局

Android 默认仪表盘只有当前出口、速度、出站模式、配置、代理组这 5 个部件；VPN、诊断等可以另加。可选部件注册为 11 类，不是每个平台全部可见。

主壳宽度断点为 ≤600 手机、≤840 laptop、其余 desktop；仪表盘用扣除侧栏与字体缩放后的实际内容尺寸，另有 640/860/1040 宽度及 824 高度规则，不能用单一 600dp 判定全部内容。手机卡片列最大 560dp、左右至少 16dp；桌面 2/4 列、每列最大 440dp，空间不足时使用摘要而非硬塞嵌套表格。

来源：[导航](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/views/navigation.dart)、[仪表盘布局](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/views/dashboard/layout.dart)、[设置默认值](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/models/config.dart)。

## 4. 基础视觉规格

### 4.1 色彩与表面

ColorStyle 为 vivid/tinted/soft/monochrome。vivid/tinted 的强调色与低彩度表面分开处理；soft 对齐 tonal spot，monochrome 为单色。深色文字 tone=97，卡片/内块/嵌入区 tone=15/21/27；这些是 HCT 明度值，不是 RGB 灰阶或透明度。纯黑另作可选变体。

| 层级 | 浅色角色 | 深色角色 |
|---|---|---|
| page | surfaceContainer | surface |
| card | surfaceBright | surfaceContainer |
| block | surfaceContainer | surfaceContainerHigh |
| inset | surfaceContainerHighest | surfaceContainerHighest |

深色模态呈现会使用 elevatedColorScheme 再抬升整体表面，浮动面也有自己层级。主题切换包含颜色过渡，不能把所有背景统一为一个 `surfaceVariant`。

成功、警告、错误及其容器色是独立语义角色。延迟值在 FlClash 业务里 null=未知、负数=错误、<600ms=成功、其余=警告；阈值属于业务示例，OpenMIUI 主题只定义这些状态的表现。

来源：[颜色策略](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/color.dart)、[SurfaceLevel](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/surface.dart)、[仪表盘配色与阴影](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/views/dashboard/style.dart)。

### 4.2 形状、尺度与阴影

- 基础连续圆角阶梯 0/4/8/16/20/24/28dp；Alert 为 34dp；仪表盘外卡桌面32、手机34dp，内块20/22dp；普通 proxy 卡20dp，记录卡24dp。使用的是 superellipse，普通圆角矩形的同半径不等价。
- 常用行 minHeight=56、垂直 padding=10；基础内容 inset=16；page toolbar72、sheet toolbar48、sheet appbar68dp。间距随文字缩放部分调整，不能整窗等比缩放。
- Dashboard 具有浅/深色各自的 e1/e2 多层阴影。CSS blur 与 Flutter sigma 有换算，移植时以视觉与目标渲染器单位校准，不能原值塞进 Compose elevation。
- 按钮有 primary/tonal/outlined/text/icon、组合胶囊及不同密度；toolbar 常见44、section36、compact32dp，视觉尺寸和最小触控区域分开。Prism 最小交互基准48dp。

来源：[形状](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/shape.dart)、[尺度](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/metrics.dart)。

### 4.3 字体与图标

文字语义尺寸/行高：display40/44、largeTitle34/41、title1 28/34、pageTitle24/30、title2 22/28、title3 20/25、headline17/22、body17/22、callout16/21、subheadline15/20、footnote13/18、caption1 12/16、caption2 11/13。常规多为400，强调600或700。数值用 tabular figures，Dashboard 大数字还有细微负字距。

字体按系统和语种回退；Android 主字体 Roboto，不应强制捆绑 Apple 字体。代码编辑器可用许可明确的等宽字体。现有 Kit 的全局 `type.scale/bodyWeight` 不足以表达这些角色。

图标是24单位网格、默认1.8线宽的自定义几何 glyph，有 body/detail/line 等构造角色、RTL 规则、线框/填充插值。`AnimatedGlyph` 350ms 填充切换，选中时叠加最大0.1的放大。不能用单张 PNG 加 tint 冒充全部动态图标；OpenMIUI 可优先用自绘/许可明确的 outline/filled 双资源交叉过渡，再按需要补通用矢量能力。

来源：[文字角色](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/typography.dart)、[Glyph](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/icons/glyph.dart)、[动态图标](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/icons/animated_glyph.dart)。

## 5. 组件与交互机制

| 家族 | 静态源码中确认的行为 | 后续还原重点 |
|---|---|---|
| PressSurface/按钮 | 延迟高亮150ms、外观变化200ms、松开着色250ms；区分 selected/disabled/hover/focus/inert；键盘激活与触摸共用语义 | 按压的缩放/着色/弹性都由主题定义，不能只改按钮背景 |
| 开关 | 52×32轨道、常态24滑块；按住可变40并在中间拉伸；toggle300/press150/tapLift200ms；拖动半程吸附、取消回弹、RTL，玻璃开时滑块可为透镜 | 当前 Kit 的52×24外形与 spring-only模型有差距，要有几何与 press/morph 参数 |
| 滑块/复选 | SliderShape 接 value/activation/enabled/divisions/方向；拖动、点按、键盘；复选有选中/横线/禁用绘制 | 分离 track/fill/thumb/mark 与输入语义，保留真实拖动和可访问值 |
| 列表 | leading/title/subtitle/trailing 槽位、对齐与分隔；open/options/input/toggle/checkbox动作；分组与选中态、拖拽重排 | 同一皮肤覆盖设置入口、选择器、表单；弹层是真宿主 |
| 导航 | 浮动胶囊高62、边距21、内边距4、图标28、标签10dp；选中透镜拖拽/抬升/拉伸/回弹、hover；固定导航高80 | 静止外形、选中背景、按压、滑动和无玻璃状态都需覆盖 |
| 页面 | 主 Tab 默认 fade220ms、可选 slide；主 PageView 禁用直接滑动；push有前后页位移/压暗、卡片可zoom打开、拖动返回/关闭 | 不能直接把 OpenMIUI 当前 Pager 左右滑动行为说成 FlClash 同款 |
| 搜索/工具栏 | 搜索从按钮测量位置展开、字段/标题/按钮分通道过渡；最多3个工具栏槽位后折入菜单；过滤关键词 Chip 与多选操作 | 搜索焦点/键盘/取消必须与动画状态一致，溢出动作不丢失 |
| 菜单/对话框 | 有锚点菜单、子菜单、滑过选择、收展与玻璃变形；Alert常用348宽、圆角34、操作48高，入场/退出各有动画 | 普通菜单、输入/确认/破坏性对话框、二级菜单均需同主题 |
| Sheet | 手机底部吸附，默认高度9/16和0.9；桌面可侧弹360–560宽，表单居中；嵌套层级缩放0.9204、上层露10dp；键盘、滚动、拖拽共同协调 | 底部/侧边/表单/嵌套导航、脏表单提示不能遗漏；具体高度按内容适配 |
| 图表/加载 | 流量曲线采样滚动、波浪用量条、形状徽章、骨架同步脉冲1600ms、空态插画 | 数据由宿主提供，配色/线宽/基线/动效进入主题；隐藏页暂停 ticker |
| 文本/输入 | 选区菜单、光标/放大镜、密码、错误、校验、语法高亮与补全；触摸与键鼠/遥控焦点 | 正文和编辑器角色不同；保持焦点环、复制和输入语义 |

关键源码：[主壳](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/pages/home.dart)、[Switch](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/switch.dart)、[Dock](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/navigation_dock.dart)、[Sheet](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/sheet.dart)、[Popup](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/popup.dart)。数值是源码基准，尚未在本机量测手感。

## 6. 玻璃与动效需单独实现的部分

Prism 玻璃具有 regular/pill/banner/menu/editMenu/alert/tinted/lens/lensContent 等材质，不是一条全局 blur。除 tint、blur，还包含 haze/hazeBlur、refraction、bevel、saturation/brightness/contrast、rim、hairline、dispersion、边缘阴影及按压光晕。例：regular 默认blur2.5/refraction60/bevel20，menu blur12，alert blur16；pill使用 haze0.72/hazeBlur15.6；透镜采用另一套参数。数值属于 Prism 渲染器，不能不换单位直接映射现有 Kit `refraction=0.2`。

无/standard/ultra是独立质量策略；standard关闭分色并把 haze 简化为整体磨砂。上游注释明确没有 Impeller shader filters 时只磨砂不折射。桌面侧栏的系统窗口材质又是另一条平台通道，与应用内容 backdrop 分离。

OpenMIUI 保留既有单一玻璃后端，在其上扩展命名材质、采样范围、选中透镜与质量策略；如现有后端确实缺必要效果，单独做选型与等价验证后替换，不能叠第二套玻璃。主题引用已注册 effect ID 和参数，不装入任意第三方 shader 字节。

动效必须按角色定义（press/release/toggle/select/navigation/pagePush/pagePop/search/sheet/menu/themeChange/loading），并支持 duration/curve 或 spring、取消/反转、减少动态效果、离屏停止。不能全局套一个 damping/stiffness 就算还原。上游 `context.motionDuration` 支持系统减少动画，但仍需后续逐组件核对覆盖，不能仅凭 helper 断言所有动画均正确关闭。

来源：[玻璃实现](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/liquid_glass.dart)、[捕获与质量策略](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/liquid_glass_capture.dart)、[窗口模糊](https://github.com/chen08209/FlClash/blob/be84736605527034689c95bf27828ff27d912c5e/lib/manager/window_manager.dart)。

## 7. OpenMIUI 的实际缺口

依据本仓 `ThemeTokens.kt`、`PackResources.kt`、`KitShellHost.kt` 与 Runtime Pack schema。

| 能力 | 现状 | FlClash 包所需补齐 |
|---|---|---|
| 资源与往返 | Pack v2已有PNG/哈希、语义按住图标、Session持久化 | 复用其包管理；增加非按住型图标状态与字体等资源时按能力版本扩展 |
| 颜色 | 8个基础颜色角色、Monet与部分小米面色 | 变体色集、4层表面、语义状态/容器、elevated模态与组件覆盖 |
| 字体 | scale/bodyWeight | 每个文本角色的字体/尺寸/行高/字重/字距/数字特性及语种回退 |
| 形状/深度 | 单一卡片圆角及有限layout参数 | 按角色的连续圆角、大小卡片/分组边角、阴影与描边层级 |
| 控件 | Miuix与MiSettings路径、4种控件spring | 状态皮肤、几何、press/morph和分段/搜索/输入/选项等完整覆盖 |
| 主壳 | 固定4个Studio标签、Pager及浮动/经典栏 | 标签业务不变；可选导航样式与Tab动画/手势独立控制，宽屏可适配 |
| Sheet/Menu | 未有完整Pack级宿主样式契约 | 半屏/全屏/嵌套/侧边/表单、锚点、吸附、遮罩和脏状态提示 |
| 玻璃 | 全局blur/折射、高光与底栏玻璃 | 每角色材质参数、透镜/光晕、质量与降级报告，沿用一个后端 |
| 图表/页面配方 | Catalog已有示意，资源包以PNG图标为主 | 可组合指标/卡片/分组/网格/记录/图表，接宿主真实数据与动作 |
| 属性编辑 | 现有固定主题页和资源图标参数编辑 | 主题声明属性的类型/范围/单位/分组/依赖/默认，Studio持久化并导出 |

这些是需实现的契约，不代表 schema 已经接受。严禁往 tokens 塞未知字段，靠 `ignoreUnknownKeys` 吞掉后宣布主题已支持。第一份完整包必须声明新增 requiredCapabilities，旧 Kit 明确拒绝；可选效果则有显式降级策略。

## 8. 主题包的设计与实施顺序

暂名 `flclash-inspired`，实际视觉定义存入包内；框架不写 `themeId == flclash`。下述是拟议模型，字段名实施时定稿：

- 配色与变体：light/dark/pureBlack、seedPolicy、surface/semantic色角色与模态抬升规则。
- 字体与几何：textStyles、shapeRoles、spaceRoles、shadowRoles，支持按组件覆盖与用户重置。
- 控件皮肤：每种控件 normal/pressed/selected/disabled/focused/hovered/loading/error 的颜色、形状、尺寸、前后景与motion引用。
- 导航与弹层：navigation、appBar、search、sheet、menu、dialog各自的布局/材质/过渡；动作和焦点由宿主维护。
- 材质和动效：materials、motions为可复用参数集合，主题可替换组合，不能让每个控件写专属效果。
- 资源与配方：语义icons、字体及其他许可明确资源；组合式页面recipes；宿主绑定数据/动作，主题只控制表现。
- 可编辑属性：主题提供默认/范围/依赖/分组/说明，用户可调整强调色、表面层级、圆角、间距、文字、图标、导航、玻璃、弹层、动效；允许基础与高级分层。

实施按可运行的纵向能力收口：

1. **基础视觉契约**：颜色变体/表面、文本角色、连续形状与阴影，接入Studio整壳及真实卡片/设置行。先做到浅深色不靠硬编码，切换/导出/重导入/冷启动一致。
2. **控件与导航**：开关/滑块/复选/按钮/分段/图标/底栏；几何、状态、motion均读主题；既有业务操作不丢失。对照FlClash和自绘几何主题证明同接口可换风格。
3. **完整宿主交互**：搜索、锚点菜单、确认/输入对话框、底部/嵌套弹层，包含取消/返回/键盘；再补宽屏侧栏/侧弹层布局。先保证真实交互，不以页内列表代替坏弹层。
4. **材质与特色配方**：单后端完成命名玻璃/透镜/按压反馈，仪表盘式卡片与图表、密集记录及编辑器皮肤。按实际数据源接能力，不以固定数值假装成功。
5. **完成主题包**：冻结schema版本、生成可导入ZIP、属性编辑/重置/导出全链路、同源Catalog与整壳、全区域真机验收。另列未接入系统表面，Studio主题不算系统UI已替换。

本轮先完成用户要求的上游研究；不创建只含蓝色色值的“完整FlClash包”。旧 Minecraft 通用资源链路继续可复用，其未真机结论保留。

## 9. 实现验收与剩余证据

- 源码研究检查：两个commit固定，gitlink吻合；152+144文件索引有哈希；导航/平台条件、主题/色彩/几何/文字、控件、弹层、玻璃各有源码定位。后续上游变动按版本差异复查。
- 产品覆盖：根AGENTS §6.1全部区域，加全部新增组件状态与弹层；浅/深/纯黑、固定种子/动态种子、玻璃无/标准/高质量、浮动/固定栏、字体缩放、键鼠/触摸、窄屏/横屏/宽屏组合。
- 主题独立：修改主题的表面/圆角/字体/图标/motion无需改 Kotlin；用第二套自绘主题验证，无专属ID分支。导出/重导入/冷启动无丢失，A→B→默认无残留。
- 运行证据待补：FlClash全部页面的实际截图/关键操作录屏，菜单与Sheet跟手/返回取消、shader降级效果、深色模态对比度、长中文/大字体/键盘/性能。仓库宣传图只能提供一部分静态视觉基准，当前没有这些运行实测。
- 本轮未改产品UI、未产生最终主题包，也未执行Kit/Studio真机验收。研究阶段的完成不能代替上述实现交付。

## 附录：静态源码索引

下面每个文件均进入机器索引；“类/入口”是导航定位辅助，不代表该文件所有行为已运行验证。Prism按家族定位见后续列表，完整144文件条目保存在本地JSON。

| FlClash 文件 | 类/入口索引（最多3项） |
|---|---|
| `lib/pages/editor.dart` | _EditedContent, _TextContent, EditorPage |
| `lib/pages/error.dart` | InitErrorApp, InitErrorScreen, _InitErrorScreenState |
| `lib/pages/home.dart` | HomePage, _HomeShell, _BodyPadding |
| `lib/pages/pages.dart` | 函数/配置/导出，见机器索引 |
| `lib/pages/scan.dart` | ScanPage, _ScanPageState, _ScanLayout |
| `lib/views/about.dart` | Contributor, AboutView, _AboutHero |
| `lib/views/access.dart` | AccessView, _AccessViewState, _PackageList |
| `lib/views/backup_and_restore.dart` | BackupAndRestore, _BackupAndRestoreState, _DavConnectionIndicator |
| `lib/views/config/advanced.dart` | AdvancedConfigView |
| `lib/views/config/dns.dart` | DnsView, _DnsOverrideSpec, _ProfileDnsOverrideSpec |
| `lib/views/config/filters.dart` | FiltersView, _FiltersViewState, _FilterItem |
| `lib/views/config/general/overrides.dart` | _GeneralOverrideSpec |
| `lib/views/config/general/port_form.dart` | _PortField, _PortForm, _PortFormState |
| `lib/views/config/general.dart` | LogLevelItem, UaItem, DelayTestTimeoutItem |
| `lib/views/config/icon_sets.dart` | IconSetsView, _IconSetsViewState, _IconSetPreviewView |
| `lib/views/config/mitm.dart` | MitmView, _MitmViewState, _MitmEnableItem |
| `lib/views/config/mitm_modules.dart` | MitmTaskRunning, MitmModulesItem, MitmModulesView |
| `lib/views/config/network.dart` | VPNItem, TUNItem, AllowBypassItem |
| `lib/views/config/ntp.dart` | NtpView, _NtpOverrideSpec |
| `lib/views/config/on_demand.dart` | OnDemandView, _OnDemandViewState |
| `lib/views/config/override.dart` | PatchOverrideTarget, ProfileOverrideTarget, ToggleOverrideField |
| `lib/views/config/providers.dart` | ClashProvidersView, _ClashProvidersViewState, _RuleSetUpdateTime |
| `lib/views/config/rules.dart` | AddedRulesView, _AddedRulesViewState |
| `lib/views/config/scripts.dart` | ScriptsView, _ScriptsViewState, _ScriptTrailing |
| `lib/views/config/sniffer.dart` | SnifferView, _SnifferOverrideSpec, _SniffField |
| `lib/views/config/tun.dart` | TunView, _TunOverrideSpec |
| `lib/views/config/user_agents.dart` | UserAgentsView, _UserAgentsViewState, _UserAgentItem |
| `lib/views/connection/requests.dart` | RequestsView, _RequestsViewState, _RecentFeed |
| `lib/views/dashboard/dashboard.dart` | DashboardView, _DashboardViewState, _DesktopDashboard |
| `lib/views/dashboard/edit.dart` | DashboardEditor, _DashboardEditorState, _Presence |
| `lib/views/dashboard/layout.dart` | DashboardDensityScope |
| `lib/views/dashboard/probe_start_hold.dart` | 函数/配置/导出，见机器索引 |
| `lib/views/dashboard/style.dart` | DashboardColors |
| `lib/views/dashboard/widget_registry.dart` | 函数/配置/导出，见机器索引 |
| `lib/views/dashboard/widgets/card.dart` | DashboardCard, DashboardCardHeader, DashboardFitText |
| `lib/views/dashboard/widgets/connection_stats.dart` | ConnectionStatsCard, _ConnectionStatsCardState, _Count |
| `lib/views/dashboard/widgets/connections_table.dart` | ThrottledCount, _ThrottledCountState, ConnectionsTableCard |
| `lib/views/dashboard/widgets/core_status_button.dart` | CoreStatusButton, _CoreStatusButtonState |
| `lib/views/dashboard/widgets/current_outbound.dart` | CurrentOutboundCard, _CurrentOutboundCardState, _OutboundMetrics |
| `lib/views/dashboard/widgets/intranet_ip.dart` | IntranetIpCard |
| `lib/views/dashboard/widgets/memory_info.dart` | MemorySnapshot, MemoryInfo, _MemoryInfoState |
| `lib/views/dashboard/widgets/network_takeover.dart` | _TakeoverRow, NetworkTakeoverCard, NetworkTakeoverTile |
| `lib/views/dashboard/widgets/outbound_mode.dart` | OutboundModeCard, OutboundModeBar |
| `lib/views/dashboard/widgets/profile_detail.dart` | ProfileDetailSheet, _ProfileDetailSheetState, _StatsGrid |
| `lib/views/dashboard/widgets/profiles.dart` | ProfilesCard, _SyncButton, _ConfigStats |
| `lib/views/dashboard/widgets/proxy_groups.dart` | _GroupIcon, _SelectedName, _TimeoutChip |
| `lib/views/dashboard/widgets/service_status.dart` | _ServiceView, ServiceStatusCard, _ServiceStatusCardState |
| `lib/views/dashboard/widgets/traffic.dart` | _Figure, _SpeedChart, SpeedCard |
| `lib/views/dashboard/widgets/update_status.dart` | UpdateStatusSlot, _UpdateStatusSlotState, _UpdateStatusCard |
| `lib/views/dashboard/widgets/widgets.dart` | 函数/配置/导出，见机器索引 |
| `lib/views/developer.dart` | DeveloperView |
| `lib/views/disclaimer.dart` | DisclaimerView, _DisclaimerIntro, _DisclaimerTerm |
| `lib/views/dns_queries.dart` | DnsQueryListController, DnsQueriesView, _DnsQueriesViewState |
| `lib/views/font_family.dart` | FontFamilyView, _FontFamilyViewState, _FontLabel |
| `lib/views/hotkey.dart` | HotKeyView, _HotKeyIntro, _HotKeyItem |
| `lib/views/logs.dart` | LogListController, LogsView, _LogsViewState |
| `lib/views/navigation.dart` | Navigation |
| `lib/views/profiles/add.dart` | AddProfileMenu, _SendFromPhoneDialog, _SendFromPhoneDialogState |
| `lib/views/profiles/custom/custom.dart` | CustomProfileView, _CustomProfileViewState, _Overview |
| `lib/views/profiles/custom/custom_proxies.dart` | CustomProxiesView, _CustomProxiesViewState, _NodeItem |
| `lib/views/profiles/custom/dialers.dart` | CustomProxyDialersView, _ProxyDialerItem |
| `lib/views/profiles/custom/groups.dart` | CustomProxyGroupsSection, _CustomProxyGroupsSectionState, _ProxyGroupItem |
| `lib/views/profiles/custom/icon.dart` | _IconSource, IconPickerView, _IconPickerViewState |
| `lib/views/profiles/custom/members.dart` | _GroupMembers, _ProviderFilters, ProxyGroupMembersSliver |
| `lib/views/profiles/custom/providers.dart` | CustomProvidersView, _ProxyProviderItem, _RuleProviderItem |
| `lib/views/profiles/custom/rules.dart` | CustomRulesView, _CustomRulesViewState, _AddOrEditRuleView |
| `lib/views/profiles/edit.dart` | EditProfileView, _EditProfileViewState, _ProfileNameField |
| `lib/views/profiles/extend/extend.dart` | ExtendView, _ExtendViewState, _ModeSection |
| `lib/views/profiles/extend/script.dart` | ScriptContent, _ScriptOption |
| `lib/views/profiles/extend/standard.dart` | StandardContent, _StandardContentState, _MatchTargetItem |
| `lib/views/profiles/preview.dart` | PreviewProfileView |
| `lib/views/profiles/profiles.dart` | ProfilesView, _ProfilesViewState, _ProfilesGrid |
| `lib/views/proxies/card.dart` | ProxyCard, _ProxyDesc, _DelayText |
| `lib/views/proxies/common.dart` | GroupOffsets |
| `lib/views/proxies/group_tabs.dart` | GroupTabs, _GroupTabsState, _TabExtents |
| `lib/views/proxies/list.dart` | ProxiesListView, _ProxiesListViewState, _GroupSliverKey |
| `lib/views/proxies/providers.dart` | ExternalProvidersSliver, _ExternalProvidersSliverState, ProviderItem |
| `lib/views/proxies/proxies.dart` | ProxiesView, _ProxiesViewState |
| `lib/views/proxies/tab.dart` | ProxiesTabView, ProxiesTabViewState, ProxyGroupView |
| `lib/views/resources.dart` | ResourcesView, _ResourcesViewState, _ResourceItem |
| `lib/views/theme.dart` | ThemeView, _ThemeModeItem, _PrimaryColorItem |
| `lib/views/theme_preview.dart` | PreviewChoice, PreviewChoiceGroup, MiniScreenThumb |
| `lib/views/tools.dart` | ToolsView, _ToolViewState, _LocaleItem |
| `lib/views/views.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/connection/connection.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/connection/detail_tabs.dart` | DetailTabs, _DetailTabsState, _BelowClearance |
| `lib/features/connection/mitm_body.dart` | MitmBodySection, _MitmHexView |
| `lib/features/connection/mitm_exchange_menu.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/connection/mitm_exchanges.dart` | MitmExchangesView, _MitmExchangeItem, MitmExchangeView |
| `lib/features/connection/tracker_info_item.dart` | TrackerInfoItem, _TrackerInfoBody, _MitmHostSection |
| `lib/features/connection/tracker_info_list.dart` | TrackerInfoListController, TrackerInfoList, TrackerInfoAnimatedList |
| `lib/features/connection/tracker_info_table.dart` | TrackerInfoTableRow, _ExitChip, TrackerTargetText |
| `lib/features/connection/tracker_speed_ranker.dart` | _SpeedSample, TrackerSpeedRanker |
| `lib/features/editor/clash_completion.dart` | ClashCompletionSource, _DocumentNames, _Item |
| `lib/features/editor/clash_schema.dart` | YamlSchema |
| `lib/features/editor/completion.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/editor/completion_matcher.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/editor/completion_popup.dart` | EditorCompletionPopup, _EditorCompletionPopupState |
| `lib/features/editor/editor.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/editor/relaxed_yaml.dart` | _Frame, _Block, _Relaxer |
| `lib/features/editor/script_completion.dart` | ScriptCompletionSource |
| `lib/features/editor/yaml_lines.dart` | YamlLine, YamlKeyStep, YamlItemStep |
| `lib/features/features.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/form/batch_section.dart` | BatchSection |
| `lib/features/form/custom_issue.dart` | CustomIssueButton, CustomIssuesBanner, SliverCustomIssuesBanner |
| `lib/features/form/filter.dart` | FilterRegexText |
| `lib/features/form/form.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/form/form_page.dart` | FormPage |
| `lib/features/form/form_row.dart` | InfoMessageButton, EntryButton, FormRow |
| `lib/features/form/list_edit_view.dart` | ConfigListEditItem, ListEditView, _ListEditViewState |
| `lib/features/form/list_editor_page.dart` | ListEditorPage, _ListEditorPageState, ListEditorAddAction |
| `lib/features/form/map_edit_view.dart` | MapEditView, _MapEditViewState, _MapEntryForm |
| `lib/features/form/named_url_form.dart` | NamedUrlForm, _NamedUrlFormState |
| `lib/features/form/nested_form_sheet.dart` | NestedFormSheet, _NestedFormSheetState |
| `lib/features/form/quick_edit.dart` | QuickEditCancelled |
| `lib/features/form/rule.dart` | RuleItem, _RuleItemLabel, RuleStatusItem |
| `lib/features/form/rule_preset.dart` | RulePresetSheet, _RulePresetSheetState, _PresetSubtitle |
| `lib/features/form/selection_sheet.dart` | SelectionSection, SelectionSheet, _SelectionSheetState |
| `lib/features/ip_quality/ip_quality.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/ip_quality/ip_quality_sheet.dart` | _IpQualitySheet, _HideIpItem, _IpQualityDetail |
| `lib/features/ip_quality/ip_quality_text.dart` | IpQualityText |
| `lib/features/ip_quality/labels.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/mitm/mitm.dart` | 函数/配置/导出，见机器索引 |
| `lib/features/mitm/module_editor.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/delay_color.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/emoji.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/fonts.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/icons/app_glyphs.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/icons/icons.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/list_item.dart` | ListItem, _OptionsValueButton |
| `lib/ui/null_status_illustration.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/profile_id.dart` | ProfileIdProvider |
| `lib/ui/qr_code.dart` | QrCodeView, _QrPainter |
| `lib/ui/qr_matrix.dart` | 函数/配置/导出，见机器索引 |
| `lib/ui/scaffold/scaffold.dart` | AppBarSearchState, ScaffoldKeyword, Scaffold |
| `lib/ui/scaffold/scaffold_actions.dart` | _KeywordStrip, _SelectionButtons, _OverflowMenuButton |
| `lib/ui/scaffold/scaffold_search.dart` | _SearchFrame, _SearchMove, _SearchClock |
| `lib/ui/setting_text_card.dart` | SettingTextCard |
| `lib/ui/ui.dart` | 函数/配置/导出，见机器索引 |
| `lib/widgets/active_polling.dart` | TickBuilder, _TickBuilderState |
| `lib/widgets/chip_title.dart` | ExpireChip, ChipTitle |
| `lib/widgets/config_item.dart` | ConfigToggleItem, ConfigOptionsItem, ConfigTextItem |
| `lib/widgets/icon.dart` | _IconBytesCache, CommonTargetIcon, _ImagePlaceholder |
| `lib/widgets/input.dart` | BatchInput, EntryDialog, _EntryDialogState |
| `lib/widgets/last_update_time_text.dart` | LastUpdateTimeText |
| `lib/widgets/palette.dart` | Palette, _PaletteState, _ColorGrid |
| `lib/widgets/record.dart` | RecordTextStyles, RecordListItem, RecordHeader |
| `lib/widgets/record_feed_list.dart` | RecordFeedList, _RecordFeedListState |
| `lib/widgets/record_filter.dart` | RecordFilterState, RecordFilterController, RecordFilterScope |
| `lib/widgets/record_table.dart` | RecordColumn, RecordSorter, RecordTable |
| `lib/widgets/subscription_info_view.dart` | SubscriptionInfoView, SubscriptionInfoDetailView |
| `lib/widgets/widgets.dart` | 函数/配置/导出，见机器索引 |

### Prism 全目录索引

- `lib/`（109）：`activate_box.dart`、`animated_entries.dart`、`animated_visibility.dart`、`app.dart`、`banner.dart`、`bar_item_presence.dart`、`builder.dart`、`button.dart`、`card.dart`、`card_surface.dart`、`caret_popup.dart`、`checkbox.dart`、`chip.dart`、`collapsible_section.dart`、`color.dart`、`color_scheme.dart`、`common_button.dart`、`context.dart`、`context_menu.dart`、`deferred_push.dart`、`dialog.dart`、`disabled_mask.dart`、`divider.dart`、`drag_back.dart`、`edit_menu.dart`、`effect.dart`、`fade_box.dart`、`fade_through.dart`、`focus.dart`、`focus_arrow_keys.dart`、`focus_keyboard.dart`、`focus_landing.dart`、`focus_moved_by_key.dart`、`focus_traversal.dart`、`font.dart`、`foot_bar.dart`、`form_sheet.dart`、`goo.dart`、`inherited.dart`、`input.dart`、`input_border.dart`、`item_position.dart`、`keep_scope.dart`、`keyboard.dart`、`keyboard_inset_hold.dart`、`keyed_animated_list.dart`、`l10n.dart`、`line_chart.dart`、`linear_progress.dart`、`liquid_glass.dart`、`liquid_glass_capture.dart`、`list.dart`、`list_row.dart`、`list_row_separator.dart`、`list_selected.dart`、`loading.dart`、`measure.dart`、`metrics.dart`、`models.dart`、`motion.dart`、`navigation_bar.dart`、`navigation_dock.dart`、`navigator.dart`、`navigator_resizable.dart`、`null_status.dart`、`open_container.dart`、`page_transition.dart`、`paged_sheet.dart`、`pop_scope.dart`、`popup.dart`、`press_region.dart`、`press_sparkle.dart`、`press_surface.dart`、`prism_list.dart`、`prism_ui.dart`、`route_motion_hold.dart`、`scaffold.dart`、`scroll.dart`、`scroll_behavior.dart`、`search_field.dart`、`segmented_control.dart`、`selectable_text.dart`、`selection_mark.dart`、`shape.dart`、`sheet.dart`、`sheet_header.dart`、`sheet_navigator.dart`、`side_sheet.dart`、`sidebar.dart`、`skeleton.dart`、`slider.dart`、`snap_sheet.dart`、`sortable.dart`、`surface.dart`、`switch.dart`、`tab_view.dart`、`table_layout.dart`、`text.dart`、`text_field.dart`、`text_loupe.dart`、`text_selection_controls.dart`、`text_selection_menu.dart`、`text_style.dart`、`theme.dart`、`theme_cross_fade.dart`、`theme_data.dart`、`tooltip.dart`、`typography.dart`、`view_scope.dart`。

- `lib/hct/`（8）：`color_math.dart`、`dynamic_color.dart`、`dynamic_scheme.dart`、`hct.dart`、`hct_solver.dart`、`material_dynamic_colors.dart`、`tonal_palette.dart`、`viewing_conditions.dart`。

- `lib/icons/`（7）：`animated_glyph.dart`、`caption_icon.dart`、`glyph.dart`、`glyph_icon.dart`、`glyph_painter.dart`、`glyphs.dart`、`icons.dart`。

- `lib/shapes/`（12）：`corner_rounding.dart`、`cubic.dart`、`feature_mapping.dart`、`features.dart`、`float_mapping.dart`、`material_shapes.dart`、`morph.dart`、`point.dart`、`polygon_measure.dart`、`rounded_polygon.dart`、`shapes.dart`、`utils.dart`。

- `lib/sliver_list/`（8）：`element.dart`、`extent_list.dart`、`extent_manager.dart`、`fenwick_tree.dart`、`layout_pass.dart`、`render_object.dart`、`sliver_extensions.dart`、`super_sliver_list.dart`。


## 8. 基础视觉包实现（2026-11-08）

已增加 `appearance.roles.v1`（Kit ≥3；ZIP 格式仍兼容 v1/v2），不是最终 FlClash 主题交付。

- `tokens.visual.light/dark`：`accent/onAccent/page/card/block/inset/text/secondaryText/outline`，必填完整两套。跟随系统/手动浅深色使用包内方案；Monet 开启明确覆盖颜色，关闭恢复包内方案。
- `tokens.visual.typography`：已消费的语义角色为 `display/largeTitle/pageTitle/title/headline/body/callout/subheadline/footnote/caption/button`，每项有 `sizeSp/lineHeightSp/weight/letterSpacingSp/tabularFigures`；缺省沿用 renderer，`type.scale` 乘在包内字号/行高上，仍尊重系统字体缩放。Android 系统字体，不打包 Apple 字体。
- `tokens.visual.card.family/cornerDp`：`continuous` 使用既有 Apache-2.0 Miuix squircle，`rounded` 使用 Compose 圆角；连续曲线不是 Prism RoundedSuperellipse 的像素等价承诺。真实 Kit 卡片、文字与 Miuix 业务控件消费契约，没有主题 ID 分支。
- 示例：`runtime-pack/examples/flclash-inspired` 与 Studio assets 同源内容。Studio 工作室「试用 FlClash 基础主题」，主题页编辑轮廓、圆角和字体缩放；现有导出/ZIP 导入/原子 Session 路径保留新字段。所有颜色与字体角色也可在包 JSON 自定义。
- 基础包浅深色是依据研究做的自研配色，未执行上游 HCT 算法，因此不宣称与 Prism 自动生成色板一致。没有复制 GPL 组件、shader、图标或字体，没有新增模糊依赖。
- 已实现（0.4–0.6）：开关形变、业务行、`controls.search.v1`（字段几何/展开弹簧/取消清空，Catalog 真过滤）。待实现：sheet/menu/dialog 宿主契约、导航镜片/图标插值、多材质角色、响应式组合。
- 验收边界：没有 adb 设备，所有真机区域（含新入口、视觉角色编辑、Monet 交叉、导出重导入、冷启动）未验收；不得据单测与构建宣称视觉完成。


### 8.1 0.2 材质切片与 Kyant 核对

用户允许复用 Kyant 液态玻璃。固定参考 `Kyant0/AndroidLiquidGlass` commit `65ab177e90e5c1d8c62e70cf7755841982da65f6`（Backdrop 2.0.1，Apache-2.0）；上游 README 明说库不自带高层控件，LiquidToggle/Slider/Tabs 是示例。当前底栏已有 Kyant 派生的镜片/交互源码，运行后端为 miuix-blur。本切片继续使用这一后端，没有再叠加官方 Backdrop artifact；因此不能称为“已经安装官方 Kyant 2.0.1”。后续若需其新功能，必须整体迁移而非混用两个 Backdrop 类型。

新能力 `materials.backdrop.v1`（Kit ≥3）：`glass.materials.dock/selection` 分别控制底栏与按压选中镜片，字段 `blurDp/refractionHeightDp/refractionAmountDp/saturation/brightness/tintAlpha/highlightAlpha/dispersion/depthEffect` 均接真实 shader 或绘制。值按 dp/归一化通道定义，不照搬 Prism 数值。槽位与主题 ID 无关；未知槽位、非法数值和缺能力声明拒绝导入。缺省槽位读旧 glass 参数；Studio 现有 blur 滑块同时改 dock.blurDp，避免材质覆盖导致滑块失效。0.2 示例双槽位，未实现开关玻璃、搜索及 Sheet。

真机发现并修复：跨轴分页抢滑块、标题继承正文行高、深色状态栏白底、旧玻璃参数未消费。具体分区结果与尚缺验收见 notes/status.md，不以此节代替全区域报告。


### 8.2 官方 Kyant 后端迁移（0.3，2026-11-08）

用户明确要求后，将唯一玻璃运行时替换为 Maven `io.github.kyant0:backdrop-android:2.0.1`，删除 `miuix-blur` 依赖与旧 imports。Studio 通过 Design Kit 直接调用官方 `LayerBackdrop/drawBackdrop/blur/rememberCombinedBackdrop`；顶栏和经典底栏也使用官方采样/模糊。保留现有通用 `glass/materials` 协议，FlClash 示例升级0.3.0，无按主题ID的分支。

官方 `lens` 的色散是布尔开关，材质契约已有0..1连续色散：0/1调用官方lens，中间强度使用官方 `runtimeShaderEffect` 扩展以保留参数含义。默认散射/亮度/饱和度由官方 `colorControls` 执行。原本双光源重力高光是 miuix 的 Apache-2.0 扩展而非官方内建样式，因此移成 Kit 内的 `HighlightStyle` 实现和sensor生命周期代码，所有绘制仍经过Kyant；没有把旧模糊引擎源码整套塞回来。扩展保留来源commit与许可证，新增 `LICENSE-kyant-backdrop`。

重要依赖变化：官方包将Compose解析到1.12.0；单测/构建/lint之外，必须回归Miuix浮层、真实滑块和完整区域矩阵。未完验收见实验卡，不能由README或依赖名证明视觉完成。
