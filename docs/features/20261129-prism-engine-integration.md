# AuroraAOSP PrismEngine 接入

## 当前 Soong 接入

从 OpenMIUI 提交 `1b7932eb9a064c6ae6435bd748e0305abb571fff` 引入 Prism Core、Runtime 和 Apache-2.0 许可证。Aurora 的 Soong 定义位于 `vendor/auroraos/prism-engine`，MaterialKolor 及其色彩工具使用 Maven Central 的 5.0.1 Android AAR，重放时核对 SHA-256。OpenMIUI 工作区里未提交的协议改动仍由原工作区维护。

```bash
python3 scripts/prepare-uwu-prism-engine.py
python3 scripts/apply-uwu-prism-engine.py apply
python3 scripts/apply-uwu-prism-font.py apply
python3 scripts/apply-uwu-prism-interface.py apply
python3 scripts/apply-uwu-prism-launcher.py apply
python3 scripts/start-uwu-build.py --bounded --jobs 3 aurora_prism_core aurora_prism_runtime AuroraPrismStudio uwuPrism uwuSettingsExt Launcher3QuickStep
```

脚本将基线放到 `source/external/aurora-prism-engine`，重复运行校验内容。另将 Studio 和 MTZ 导入器放到 `source/external/aurora-prism-studio`，根据主题源码生成 MD3 Expressive 与 Metro 两个内置包。Studio 在完整校验导入包之后才切换活动主题，对输入文件设 32 MiB 上限。产品补丁在准备好的源码树中将 AuroraPrismStudio 纳入产品包。Studio 使用平台签名，活动包保存在本用户的私有目录。仅持有 `org.prismengine.permission.READ_ACTIVE_THEME` 的宿主能打开只读描述符。Provider 还验证请求来自平台签名应用或具有系统身份的预装 Launcher，Studio 在提交后通过 ContentResolver 通知宿主。首个宿主是 uwuPrism 的系统字体子页，导入和恢复操作通过语义节点渲染，缺少活动主题时使用 MD3 Expressive。uwuSettingsExt 的「界面设置」补丁也已准备，语义节点控制已有 QS 形状、系统字体入口及默认／PUI 图标样式。独立的字体编辑页仍走原实现，由现有活动结果更新首页字体状态。Launcher 的搜索栏设置补丁沿用原有开关、搜索源、外观调节和重置操作，由 Prism 渲染页面。Launcher 的产物签名与平台应用不同，因此由系统分区权限清单及 Provider 的调用者校验授权读取活动主题包。共享类加载、其余宿主、编译与真机验证仍待完成。

## 全内置应用覆盖口径

以目标产品的 system、system_ext 和 product 安装清单为准，并检查应用是否提供用户界面及是否有对应源码。cerro 当前产物有 Settings、SystemUI、Launcher3、uwuPrism、uwuSettingsExt、CatShare、Updater、PenguinDex 等可接入目标，也包含 DocumentsUIGoogle、SetupWizardPixelPrebuilt 和 NubiaCamera 等预装二进制。第三方预置应用名称和可替换性需逐项查产品配置和源码。

- 对可修改应用，先接一个真实入口贯通语义 UI、跨进程应用和默认回退，然后按应用和页面登记覆盖。Compose 页接语义宿主，View/XML 页需要按原导航、状态、手势和无障碍能力逐页适配。
- 闭源应用先记录支持的系统级配色、字体和合法资源覆盖范围。它们的应用内布局和交互需要源码、官方集成接口，或合适的开源替代版才能支持 Prism 语义重排。
- 无界面组件无页面接入项。按当前安排，壁纸与锁屏页面暂停。
- 完整验收包含系统内置 Studio、有效包切换、无效包保留旧主题、单项混搭、跨进程刷新、默认恢复和每个宿主的 MD3E / Metro 双主题验证。参考 Blueprint 的共享库方案需要实际验证 Core 和 Compose 类型的类加载边界，不能用 APK 中存在依赖来标记覆盖。

## 参考

- [Prism 系统主题功能评估](20261128-prism-system-theme-evaluation.md)
- [系统字体单项设置](20261129-prism-system-font.md)
