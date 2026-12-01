# EvolutionX 关于本机大卡片与系统更新完整移植

## 1. 关于本机 EvolutionX 发光大卡片

- **来源**：`reference/upstreams/evox/packages_apps_Settings`（`cnb` 分支，`GlowView.java` / `evolution_logo_paths.xml`）。
- **接入方式**：
  - 将 `AboutPhoneHeader.kt` 顶部的 uwuAOSP + 模糊壁纸卡片替换为 `RoundedCornerShape(32.dp)` MD3E 大卡片，内嵌 Compose Canvas 渲染的 `AboutPhoneEvoLogo`（Vice City 紫→粉→橙扫光霓虹轮廓、色差光晕、斜向高光条与闪烁星芒，遵循系统动画开关），下方展示设备名与系统版本胶囊，点击直达系统更新（`android.settings.SYSTEM_UPDATE_SETTINGS`）。
  - 可重放材料保存于 `patches/uwu/evo-about-updater/`（`settings-about-header.patch`、`AboutPhoneEvoLogo.kt`、`evolution_logo_paths.xml`）。

## 2. EvolutionX 系统更新（UI + 完整更新功能）

- **来源**：`reference/upstreams/evox/packages_apps_Updater`（`cnb` 分支，包名 `org.evolution.updater`，模块名 `Updater`，`overrides: ["SystemUpdater"]`）。
- **系统集成与完整链路**：
  - 保留 `init.uwu-updater.rc` 并将 `download_path` 对齐为 `/data/uwuaosp_updates/`（已由 `vendor/uwu/sepolicy/private/file_contexts` 标注为 `u:object_r:ota_package_file:s0`）。
  - 在 `source/vendor/uwu/sepolicy/private/seapp_contexts` 新增 `org.evolution.updater` → `domain=updater_app`（补丁见 `patches/uwu/evo-about-updater/vendor-uwu-seapp-updater.patch`），使 `ABUpdateInstaller` / `UpdateEngine`、本地包导入（`UpdateImporter`）、在线检查与下载校验均拥有完整特权与 SELinux 权限。
  - 调整 `DeviceInfoUtils.kt`：`buildVersion` 依次回退读取 `ro.modversion` → `ro.uwu.release` → `Build.DISPLAY`；`device` 依次回退读取 `ro.updater.next_device` → `ro.evolution.device` → `ro.uwu.device` → `Build.DEVICE`；支持通过 `evolution.updater.uri` 属性动态覆盖在线 OTA 源。

## 3. 验证范围

- 主机端完成补丁校验（`apply-uwu-alive-wallpaper.py check --require-applied`）、OpenAlive Prism 版 APK 构建、Prism 宿主权限核对与 `otapackage`（`-j10`、`MemorySwapMax=0`）独立后台构建。
- 真机验收（关于本机大卡片深浅色与动画、系统更新在线检查/本地 OTA ZIP 导入与 A/B 安装流程）待 OTA 包编完并刷入后逐项验证。
