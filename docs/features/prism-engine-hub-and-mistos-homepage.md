# Prism 主题引擎内置设置（AxionOS/RisingOS 风格）与 MistOS FreeFlow 首页设计

## 1. 目标与边界

1. **Prism 引擎收编进系统设置（与 PowerHub 并列独立）**：
   - 在 Settings 一级首页 `top_level_personalize_category` 中新增独立入口 `top_level_prism_engine`（「Prism 主题引擎 / Prism Engine」），与 `top_level_powerhub` 并列、不合并 PowerHub。
   - 移除 `org.prismengine.studio.StudioActivity` 的桌面 `LAUNCHER` 图标，改为通过 `org.nextaosp.action.PRISM_STUDIO` + 设置内统一入口进入。
2. **AxionOS / RisingOS 风格 Prism 引擎中心（`PrismEngineHubFragment`）**：
   - 采用 Compose 实现，天然适配当前激活的 `.prism` 主题（色彩、字体、圆角/直角、Metro 扁平风格、MD3E 分组卡片）。
   - 顶部 **Hero 主题状态大卡**：展示当前激活的 `.prism` 主题包名、拓扑形态，一键进入主题包切换/导入工坊（`StudioActivity`）。
   - **AxionOS / RisingOS 分组 Bento 网格**：按「外观与交互 / Appearance」、「系统界面 / System UI」、「动效与多任务 / Motion」三大模块重构 6 大工坊入口，带弹簧按压缩放微动效。
   - 底部 **引擎快捷选项**：跟随系统动态取色（`prism_follow_system_colors`）、MistOS FreeFlow 设置首页开关（`aurora_settings_freeflow_enabled`）。
3. **MistOS 风格 FreeFlow 设置首页 + 完整动效 + Prism 适配（`PrismTopLevelHomepageHost.kt`）**：
   - 默认 MD3E（`aurora_settings_freeflow_enabled = 1`）下渲染 **MistOS FreeFlow 4-Tab Compose 首页**：
     - 顶部 Expressive 大标题 + 圆角搜索栏（点击联动原生搜索）+ 滚动视差/缩放；
     - **4-Tab 分类**：连接（Connect）、外观（Style，首位即 Prism 主题引擎 & PowerHub）、系统（System）、设备（Device）；
     - **MistOS 标志性动效**：
       - 悬浮胶囊底栏 + 弹簧滑动选中指示胶囊（`animateDpAsState` + `Spring.DampingRatioLowBouncy`）；
       - Tab 切换时的横向滑动 + 淡入淡出过渡（`AnimatedContent` 按 Tab 方向左/右滑入）；
       - 列表卡片交错入场动画（staggered slide + alpha）与按压弹性缩放（`0.975f` spring bounce）；
   - 当激活非默认 `.prism` 拓扑（如 Win10 Metro）时，无缝投影到 `PrismHost`（Pivot / Hub 等），同样包含新增的「Prism 主题引擎」一级入口；
   - 设置 `aurora_settings_freeflow_enabled = 0` 可随时无损回退原生 XML 设置首页。
