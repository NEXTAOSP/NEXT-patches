# Prism Settings 兼容层重构设计（首页全屏拓扑 + 子页/Spa 原地主题化）

## 1. 背景与实机诊断

在 `OP5929L1`（`waffle`）真机上启用 Win10 Metro `.prism` 主题包后，原有基于「隐藏原生 + 抽取节点塞入 `PrismHost` 重画」的 Settings 兼容层暴露出四个结构性问题：

1. **设置首页穿帮与状态栏重叠**：
   - `SettingsHomepageActivity.setupEdgeToEdge()` 对 `android.R.id.content` 仅设置 `top=0` 并返回 `WindowInsetsCompat.CONSUMED`，导致 `PrismTopLevelHomepageHost` 的 Compose `.statusBarsPadding()` 失效，`SETTINGS` 标题直接与状态栏时间重叠；
   - 未隐藏原生 `R.id.main_content_scrollable_container` 与 `R.id.app_bar`，导致最底部漏出原生 `Storage` 行；
   - 4-Tab 顶部大标题（如 `Connect`）下方重复显示同名的蓝色 Section 副标题，且图标仍保留 MD3E 彩色圆底。
2. **XML 子页双重标题与底部遮挡**：
   - `PrismPreferenceScreenBridge` 挂载在 `fragment` 的 `root`（位于 `CollapsingToolbarLayout` 下方的 `content_frame` 内），导致上方残留整块 MD3E 浅灰 `app_bar`，下方又画出第二套 Metro 标题；
   - 一旦强行隐藏原生 `app_bar` 和 `RecyclerView`，子页右上角 `OptionsMenu`（如 Charging control 重置按钮、搜索等）以及所有自定义 Preference（OLED 热力图、电池曲线、存储占比条、`MainSwitchBar`、弹窗等）均会丢失。
3. **Spa Compose 页面大面积漏网**：
   - `PrismSpaCompat` 通过 `0.dp Box` 偷采集节点，无法采集 `LazyColumn`（如 `All apps` 列表）及复杂自定义 Composable，导致 `All apps` 等页面直接回退为原生 MD3E 圆角卡片。
4. **维护成本不可控**：
   - 抽节点重画需要为每一种新 Preference / Composable 不断打补丁，上游 Android 升级时维护负担高。

---

## 2. 重构目标与架构原则

采用 **「首页全屏拓扑 + XML 子页原地 Prism 化 + Spa Compose 原地 Prism 化」** 三层架构：

- **默认 MD3E 基线零侵入**：当未激活非默认 `.prism` 主题包时，XML 子页与 Spa 页面 100% 保持原厂 MD3E 行为与零额外开销。
- **业务页面零侵入**：所有样式逻辑集中在独立模块与极薄基类钩子中，Settings 150+ XML Fragment 与 30+ Spa 页面无需逐一修改。
- **100% 保留原生功能**：不吞掉自定义 View、不丢失 `OptionsMenu`、不破坏 `LazyColumn` 与异步加载。

---

## 3. 分层设计

### 3.1 第一层：Settings 首页（`PrismTopLevelHomepageHost.kt`）
- **全屏独占与防穿帮**：激活时同步将 `R.id.app_bar` 和 `R.id.main_content_scrollable_container` 设为 `View.GONE`，退出/关闭时恢复 `View.VISIBLE`。
- **真实 StatusBar Inset**：直接读取 `activity.window.decorView.rootWindowInsets` 的 `statusBars() | displayCutout()` 顶部像素并转化为 Compose top padding（兼容 `setupEdgeToEdge()` 提前消费 `WindowInsetsCompat.CONSUMED` 的行为），彻底杜绝 `SETTINGS` 与状态栏重叠；同时保留底部手势条安全区。
- **内容与视觉整理**：
  - 去掉与 Tab 同名的重复 `PrismCollection.title`（设为 `null`）；
  - 当激活 `ControlStyle.AngularFlat`（Win10 Metro）等扁平风格时，去掉 MD3E 彩色圆底图标（或按风格隐藏/单色化），消除与 Metro 排版语言的割裂。

### 3.2 第二层：XML 子页原地 Prism 皮肤化（`PrismSettingsStyler.kt`）
- **移除覆盖式 `PrismPreferenceScreenBridge` 挂载**：`SettingsPreferenceFragment.onCreateView` 不再添加全屏 `ComposeView` 覆盖层，改为调用 `PrismSettingsStyler.attachFragment(this, root)`；`SettingsBaseActivity.onCreate` 调用 `PrismSettingsStyler.attachActivity(this, mAppBarLayout, mCollapsingToolbarLayout, toolbar)`。
- **独立模块 `com.android.settings.core.PrismSettingsStyler`**（含 `PrismSwitchDrawable`）：
  1. **Header 原地皮肤化**：
     - 订阅 `PrismThemePublication.observe(appContext)`，非默认 `.prism` 激活时将 `window.decorView`、`content_parent`、`app_bar`、`collapsing_toolbar` 背景统一设为 Prism `background`（消除 MD3E 浅灰大头）；
     - 标题着色为 `onSurface`，`AngularFlat`（Win10 Metro）下使用细体 `sans-serif-light`；
     - 去掉返回按钮的 MD3E 浅灰圆底，保留扁平箭头与 **100% 原生 `Toolbar` 菜单（Reset / Search / Overflow）**。
  2. **RecyclerView / Preference 原地皮肤化**：
     - 设置 `root` 与 `RecyclerView` 背景为 Prism `background`；
     - 注册 `RecyclerView.OnChildAttachStateChangeListener`（不替换 `HighlightablePreferenceGroupAdapter`，兼容所有子类自定义 Adapter）：
       - 当 `collection != GroupedCards` 或 `corner <= 2f` 时，移除 itemView 外层的 MD3E 圆角分组卡片背景，改为扁平透明/按压态背景；
       - 将分类标题（`PreferenceCategory`）着色为 Prism `primary`；
       - 为每个 `CompoundButton`（`Switch` / `MaterialSwitch` / `SwitchCompat`）应用参数化 `PrismSwitchDrawable`，直接读取 `ControlRecipe.switch`（`trackWidthDp`、`trackHeightDp`、`cornerDp`、`borderWidthDp`、`thumbWidthDp`、`thumbHeightDp`、`filledOffTrack`）绘制精确的 Metro 方框开关或对应主题开关。

### 3.3 第三层：Spa Compose 原地 Prism 主题化（`SettingsLib/Spa`）
- **彻底移除 `0.dp` 偷采集机制**：
  - 删除 `PrismSpaCompat.kt` 中的 `PrismSpaCollector`、`PrismSpaCapture`、`PrismSpaCaptureColumn`、`LocalPrismSpaCollector`、`shouldDelegateSpaToPrismHost`；
  - 还原 `RegularScaffold.kt`、`SearchScaffold.kt`、`HomeScaffold.kt`、`Preference.kt`、`SwitchPreference.kt`、`TwoTargetPreference.kt`、`TwoTargetSwitchPreference.kt`、`SliderPreference.kt`、`RadioPreferences.kt`、`IntroPreference.kt`、`TopIntroPreference.kt`、`ZeroStatePreference.kt`、`ActionButtons.kt`、`CopyableBody.kt`、`Footer.kt` 中的采集分支。
- **原子组件原地 Prism 化**（仅 6 个核心基础文件）：
  1. `SettingsTheme.kt`：在 `MaterialTheme` 中同步注入基于 `slice.appearance.corner` 的 `Shapes`（Metro 下全部 `0.dp` 直角），并提供 `LocalPrismSpaActive`（是否激活非默认 `.prism` Pack）。
  2. `PrismSpaCompat.kt`：提供 `LocalPrismSpaAppearance`、`LocalPrismSpaArchetype`、`LocalPrismSpaPackId`、`LocalPrismSpaForceHost` 及轻量的 `isPrismNonDefaultActive()`、`isPrismFlatCollection()`、`isPrismAngularControls()` 辅助函数。
  3. `SettingsScaffold.kt` & `SearchScaffold.kt` & `CustomizedAppBar.kt`：非默认 Pack 激活时，容器和 TopAppBar 背景统一为 `MaterialTheme.colorScheme.background`（去除 MD3E `surfaceContainer` 灰底）；`AngularFlat` 下大标题采用 `FontWeight.Light` 且默认展开显示。
  4. `Actions.kt`：非默认 Pack 激活时，`BackAction` 去掉 MD3E 圆形灰底 `FilledTonalIconButton`，改为扁平 `IconButton`。
  5. `BaseLayout.kt` & `Category.kt`：当 `isPrismFlatCollection()`（非 `GroupedCards`）时，去掉 MD3E 圆角分组卡片背景 `highlightBackground(surfaceBright, CornerExtraSmall2)` 与外层 `clip(CornerLarge2)`，改为干净扁平列表。
  6. `Switch.kt` (`SettingsSwitch`)：当非默认 Pack 激活时，原地渲染 `org.prismengine.core.ParametricSwitch`（直接复用 `ControlRecipe.switch`），并在 `AngularFlat`（Win10 Metro）下附带本地化 `On`/`Off`（`开`/`关`）标签。

---

## 4. 补丁与重放边界

- `patches/nextaosp/settings-compose-prism/0001-frameworks-base-spa-prism-search-footer.patch`（`frameworks/base`）
- `patches/nextaosp/settings-compose-prism/0002-settings-compose-freeflow-homepage-and-prism-bridge.patch`（`packages/apps/Settings`）
- `SettingsLib/Spa` 改动保持默认 MD3E 零侵入，确保其他链接 `SettingsLib` 的系统应用不受负面影响。
