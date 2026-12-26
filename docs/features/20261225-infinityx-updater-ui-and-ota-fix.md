# NEXTAOSP 系统更新修复与 Infinity-X 17 更新 UI 完整移植

## 1. 背景与现存问题

对 `source-voltageos` 现有系统更新全链路排查发现以下阻断性问题：

1. **在线 OTA 源与校验格式完全断开**
   - `packages/apps/Updater/app/src/main/res/values/strings.xml` 仍指向旧上游 `VoltageOS/android_vendor_voltageota/17/{device}.json` 与 `changelog_{device}.txt`。
   - 实际 NEXTAOSP OTA 托管在自建服务器 `103.11.76.29` 的 `/NEXTAOSP/{device}/ota/releases.json`（Caddy `nextaosp_routes` 大小写不敏感直通 HTTP），其 JSON Schema 为 `{"device", "model", "updated_at", "releases": [{"channel", "version", "date", "android", "size", "filename", "sha256", "changelog": [...]}]}`，与 Lineage/VoltageOS 原生 `{"response": [...]}` 不兼容。
   - `AndroidManifest.xml` 设置 `android:usesCleartextTraffic="false"` 且未配置 `network_security_config`，导致访问自建 HTTP OTA 源被系统拦截。
2. **旧 UI 布局标签损坏**
   - `packages/apps/Updater/app/src/main/res/layout/activity_updates.xml` 中 `<TextView android:id="@+id/header_build_version"/>` 误插入 `<ImageButton android:id="@+id/launchSettings">` 内部，导致编译后的 `Updater.apk` 丢失右上角设置图标（同时也是本地更新入口）。
3. **本地更新导入与生命周期存在竞态/崩溃隐患**
   - `UpdateImporter.kt` 在用户点击弹窗“安装”前就直接 `startForegroundService(ACTION_INSTALL_UPDATE)`，不仅抢跑安装，且在同步失败未调用 `startForeground()` 时触发 Android 12+ `ForegroundServiceDidNotStartInTimeException`。
   - `UpdatesActivity.java` 点击设置时可能将空的 `mUpdaterService` 传入 Kotlin 非空参数 `PreferenceSheet.setupPreferenceSheet`。
   - `UpdaterController.java` 中存在 `mLastUpdate - now > MAX_REPORT_INTERVAL_MS` 符号错误（始终为负）以及 `Content-Length` 不会修正估算文件大小的问题。
4. **属性 SELinux 标签与预装包名不匹配**
   - `vendor/voltage/config/version.mk` 写入了 `org.nextaosp.version=6.4`，但 `device/voltage/sepolicy/common/private/property_contexts` 漏配 `org.nextaosp.` 前缀。
   - `vendor/voltage/prebuilt/common/etc/sysconfig/preinstalled-packages-platform-voltage-product.xml` 将包名错写为 `org.voltage.updater`（实际包名为 `com.voltage.updater`）。

---

## 2. 移植来源与兼容边界

- **UI 与代码基线**：`ProjectInfinity-X/packages_apps_Updater` `17` 分支（commit `8299ebd`，含 2026-11-15 `Revamp UI`、`Fix live download progress updates`、无强校验本地导入），本地参考检出于 `/data/AuroraAOSP/reference/upstreams/infinityx-updater`。
- **保留内部契约以保证脏刷与 SELinux 连续性**：
  - 保留包名 `com.voltage.updater`（对齐 `seapp_contexts`、`privapp_whitelist_com.voltage.updater.xml`、`default-permissions_com.voltage.updater.xml`）。
  - 保留下载目录 `/data/voltage_updates/`（对齐 `vendor/voltage/prebuilt/common/etc/init/voltage-updates.rc` 与 `file_contexts` 的 `ota_package_file`）。
  - 所有用户可见文案、Logo、通知标题、导出目录（`NEXTAOSP updates/`）、资源链接及内置小游戏界面统一为 **NEXTAOSP**，不泄露任何第三方 ROM 标识。

---

## 3. 详细改动清单

### 3.1 `packages/apps/Updater`（完整移植 Infinity-X 17 UI + 修复）
- **布局与视觉体系**：
  - 完整采用 Infinity-X 17 Material 3 DayNight 样式（`Theme.Material3.DayNight`）、`activity_updates.xml`（折叠头部 + NEXTAOSP 矢量 Logo + 版本胶囊 + 检查进度条 + 最新状态卡片 + `RecyclerView` 更新列表 + 内嵌「更新日志」卡片 + 资源区卡片）、`update_item_view.xml`（状态徽章 + 局部 Payload 实时进度条 + 主操作按钮）、`preferences_dialog.xml`（`MaterialSwitch` 设置项）、`dialog_import_progress.xml`、`menu_toolbar.xml`（刷新 / 本地更新 / 偏好设置）、`layout-television/*`。
  - 新增 `res/drawable/logo.xml`（NEXTAOSP 矢量徽标，适配浅/深色主题），移除上游 `logo.png` 与旧 VoltageOS `banner.png` 及废弃布局/Kotlin 文件。
- **双格式 OTA 源与网络安全配置**：
  - 新增 `res/xml/network_security_config.xml`，默认禁止明文传输，仅对 `103.11.76.29` 放行 HTTP。
  - `updater_server_url` 指向自建服务器 `103.11.76.29` 的 `/NEXTAOSP/{device}/ota/releases.json`，支持 `persist.nextaosp.updater.uri` 属性动态覆盖。
  - `Utils.parseJson(Context, File, boolean)` 同时支持 NEXTAOSP `releases.json`（自动从 `filename` 的 `yyyyMMdd-HHmm` 或 `date` 计算 UTC 时间戳、拼接同目录下载 URL、解析 `sha256`/`size`、提取内联 `changelog[]`）与传统 `{"response": [...]}` JSON 格式。
  - `UpdatesActivity.fetchChangelog()` 优先从已拉取的 `updates.json`（`releases.json`）读取内联更新日志，缺省再请求 `menu_changelog_url`（同时兼容 JSON 与纯文本）。
  - 资源区卡片链接指向自建服务器 `/NEXTAOSP/{device}/ota/`（在线更新与历史版本）与 `https://github.com/NEXTAOSP`（问题反馈）。
- **核心稳定性修复**：
  - **本地更新**：完全遵循“先复制导入 → 弹窗询问 → 用户点击安装后再 `triggerUpdate()`”，修复 `UpdateImporter.getTimeStamp()` 毫秒/秒单位不一致问题（回退改为 `System.currentTimeMillis() / 1000L`）与 `readZippedFile()` 忽略 `path` 参数问题。
  - **下载进度与大小**：修复 `UpdaterController.onResponse()` 在服务器返回精确 `Content-Length` 时同步更新估算大小（避免 `"2.0 GB"` 估算值大于实际字节导致进度卡在 96%），并保留 Infinity-X 修复后的 `now - mLastUpdate > MAX_REPORT_INTERVAL_MS` 节流逻辑。
  - **服务与 A/B 安装健壮性**：修复 `UpdaterService` 在 `ACTION_UPDATE_REMOVED` 中 `update == null` 引发的空指针；补全 `ACTION_INSTALL_UPDATE` 空指针检查；在 `ABUpdateInstaller` 中保留 `ServiceSpecificException` 捕获与 `errorCode == 66 (kUpdateAlreadyInstalled)` 处理；保留 `UpdaterController.markUpdateForDeletionAfterReboot()` + `UpdaterReceiver` 重启后自动清理；`UpdatesActivity` 使用预注册 `ActivityResultLauncher` 请求 `POST_NOTIFICATIONS`。
  - **品牌与中文化**：完整清理 `strings.xml`、`infinity_strings.xml`、`values-zh-rCN/strings.xml` 与其他语言文件中的第三方 ROM 文案，并补齐 `values-zh-rCN` 对全部新增现代 UI 字符串的中文化翻译。

### 3.2 SELinux 与预装配置修复
- `device/voltage/sepolicy/common/private/property_contexts`：新增 `org.nextaosp.` 与 `persist.nextaosp.updater.` 归入 `custom_version_prop`，确保 `updater_app` / `system_app` / `shell` 可无拒绝读取。
- `vendor/voltage/prebuilt/common/etc/sysconfig/preinstalled-packages-platform-voltage-product.xml`：修正 `org.voltage.updater` → `com.voltage.updater`。

---

## 4. 验证计划

1. 独立后台进程增量编译 `Updater` 与 `selinux_policy`（`GOGC=30 GOMEMLIMIT=18GiB -j6`），确认退出码为 `0`。
2. 使用 `out/host/linux-x86/bin/aapt2` 核查编译产出的 `Updater.apk`：
   - 核对包名 `com.voltage.updater`、特权权限、无重复 `POST_NOTIFICATIONS`、`networkSecurityConfig`、`android.settings.SYSTEM_UPDATE_SETTINGS (priority=2)`。
   - 核对 `res/layout/activity_updates.xml`、`res/layout/update_item_view.xml`、`res/menu/menu_toolbar.xml` 与 `res/xml/network_security_config.xml` 完整打包无错位。
   - 核对 `classes.dex` 中包含新类 `UpdatesListAdapter`、`UpdateImporter`、`GameActivity` 及无旧废弃 `UpdateView` / `PreferenceSheet` 残留。
3. 使用主机 `javac` / 单元脚本验证 `releases.json`（实取 `waffle` / `cerro` 样本）和传统 `response[]` JSON 的时间戳、下载 URL、文件大小与内联更新日志解析逻辑。
4. 真机验收待设备连接 ADB 刷入后实测：设置→系统→系统更新启动、深浅色 UI、在线检查与日志展示、本地 ZIP 导入与安装流程、以及 SELinux `avc: denied` 零告警。

### 4.1 构建与静态产物校验记录（2026-12-25）

- 修复 `UpdateImporter.java:116` 中误用 `activity.contentResolver` 为 `activity.getContentResolver()`。
- `nextaosp_waffle-userdebug` 增量编译 `Updater` 与 `SystemUI`（日志 `logs/waffle-updater-sysui.log`）以 **EXIT 0** 通过，`selinux_policy` 同步验证通过；产出 `out/target/product/waffle/system_ext/priv-app/Updater/Updater.apk`（`12,386,967` 字节）。
- `aapt2` 与 DEX 校验全通过：包名 `com.voltage.updater`、单条 `POST_NOTIFICATIONS`、`usesCleartextTraffic=false` + `networkSecurityConfig`（含 `res/xml/network_security_config.xml`）、`SYSTEM_UPDATE_SETTINGS (priority=2)`、全部新布局/Logo/菜单在包内、DEX 包含 `UpdatesListAdapter` / `UpdateImporter` / `GameActivity` 且无旧 `UpdateView` / `PreferenceSheet` 残留。真机验收待设备接入后进行。
