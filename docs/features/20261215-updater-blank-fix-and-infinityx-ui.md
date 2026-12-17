# 系统更新（Updater）空白页修复与 Infinity-X 风格 UI 改造设计

## 1. 背景与问题

1. **空白页问题**：`Updater`（`org.evolution.updater`）在接入多设备与双通道（`stable` / `dev`）更新逻辑并随系统启用 `SettingsTheme`（`SettingsLib/Spa` + `PrismSpaCompat`）后，部分环境下打开系统更新页面显示空白。
2. **UI 升级诉求**：用户希望将系统更新界面切换为 **Infinity-X 风格**（参考 `ProjectInfinity-X/packages_apps_Updater` 15 分支的 `activity_updates.xml` 与 `update_item_view.xml`），同时完整保留既有能力：
   - Markdown 更新日志（`ChangelogRepository` + `Markwon` `MarkdownText`）
   - 多设备与双通道切换（`stable` / `dev`，`{device}/{channel}` URL 模板）
   - 本地导入更新、导出更新、删除更新、A/B 安装与校验等全部控制器逻辑

## 2. 根因分析与主题隔离修复

- `UpdatesScaffoldActivity` 原先直接依赖 `com.android.settingslib.spa.framework.theme.SettingsTheme`，该主题会订阅 `PrismThemePublication` 并应用跨应用主题切片；当系统更新作为独立特权应用（`org.evolution.updater`）运行且主题状态异常时，可能导致首帧渲染/配色异常。
- **修复方案**：
  - 在 `UpdatesScaffoldActivity.kt` 中为 `Updater` 主界面提供独立、无外部跨进程阻塞的 `UpdaterMaterialTheme`（基于 Android 12+ `dynamicDarkColorScheme` / `dynamicLightColorScheme`，并显式提供 `Surface(color = MaterialTheme.colorScheme.background)` 根容器），确保在任何系统主题或 Prism 状态下都能立即稳定渲染。
  - 保留 `PreferencesActivity` / `PreferencesScreen` 所需的 `SpaEnvironmentFactory` 初始化，不破坏设置子页面。

## 3. Infinity-X 风格 UI 架构映射

沿用 `UpdatesViewModel`、`UpdaterController`、`UpdateItemStateMapper` 与 `ChangelogRepository` 数据流，仅重构 `SystemUpdateScreen.kt` 与 `UpdatesScaffoldActivity.kt` 的展示层：

1. **可折叠大标题头部（对应 `activity_updates.xml`）**
   - 顶部固定操作栏：返回按钮、折叠后显示的标题（`系统更新`）、刷新按钮（`isBusy` 时禁用）、更多菜单（本地更新、设置、支持链接）。
   - 展开态头部：
     - 大标题：`AuroraAOSP` + 主版本号（`56.sp` 风格，使用 `MaterialTheme.colorScheme.onSurface`）。
     - 堆叠系统信息行（`bodySmall`）：
       - Android 版本与安全补丁日期
       - 当前构建版本与构建日期
       - 当前更新通道（`稳定版` / `开发版` 可点击切换或跳转设置）
       - 维护者名称（若配置）
       - 上次检查时间
2. **主内容区**
   - **检查中 / 准备中（`isBusy == true`）**：保留头部可见，在下方卡片内展示线性/环形进度条与状态标题，避免整页被动画遮挡或空白。
   - **无更新 / 检查失败（`updateItem == null && !isBusy`）**：居中空状态视图（图标 + 状态标题 + 错误提示 + `检查更新` 按钮）。
   - **有可用更新 / 下载安装中（`updateItem != null`，对应 `update_item_view.xml`）**：
     - `16.dp` 圆角卡片（`16.dp` 内边距）：左侧显示版本号、构建日期、安装包大小或进度条（含百分比与剩余时间）；右侧显示主操作按钮（下载/暂停/继续/安装/重启）与溢出菜单（导出/删除等）。
   - **更新日志卡片（`ChangelogState`）**：
     - 紧随更新卡片下方，使用 `16.dp` 圆角卡片承载 `更新日志` 标题与 `MarkdownText`（Markwon），完整保留加载中、失败与空日志状态提示。

## 4. 品牌与兼容约束

- 界面所有品牌文案统一使用 **AuroraAOSP**，不出现 `Infinity-X`、`EvolutionX` 或 `uwuAOSP`。
- 不修改 `AndroidManifest.xml` 包名（`org.evolution.updater`）及 `UpdaterController`、`UpdatesRepository`、`ChangelogRepository` 核心契约，保证已有构建与 OTA 服务端完全兼容。
