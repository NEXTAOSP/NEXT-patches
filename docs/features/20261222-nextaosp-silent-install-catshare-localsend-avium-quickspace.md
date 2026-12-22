# NEXTAOSP 新增功能设计：后台静默安装、CatShare × LocalSend、Avium 时刻/笔记与桌面彩蛋汉化

- **日期**：2026-12-22
- **目标基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，`NEXTAOSP` `17` 分支）
- **状态**：设计完成，进入实施

---

## 1. 后台静默安装 + 通知提示（`Settings` + `PackageInstaller` + `frameworks/base`）

### 1.1 配置存储与权限入口
- **Settings Key**：在 `frameworks/base/core/java/android/provider/Settings.java` 与 `SecureSettingsValidators.java` 新增 `Settings.Secure.NEXT_AUTO_SILENT_INSTALL_PKGS`（`"next_auto_silent_install_pkgs"`，`ANY_STRING_VALIDATOR`），存储逗号分隔的已授权包名列表。
- **Settings UI（SPA + 传统页面双路径）**：
  - `packages/apps/Settings/src/com/android/settings/spa/app/specialaccess/InstallUnknownApps.kt`：在 `extContent()`（与现有 OBB 目录权限开关同级）新增「后台静默安装」开关（仅当该应用已开启「允许来自此来源的应用」时可启用；关闭未知来源权限时自动移出静默安装列表）。
  - `packages/apps/Settings/src/com/android/settings/applications/appinfo/ExternalSourcesDetails.java` & `res/xml/external_sources_details.xml`：同步增加传统页面开关，确保从任何入口跳转均可配置。

### 1.2 `PackageInstaller` 静默执行与通知反馈
- **触发条件**（`InstallLaunch.kt`）：
  1. `callingPkgName` 非空，且 `AppOpsManager.OP_REQUEST_INSTALL_PACKAGES` 模式为 `MODE_ALLOWED`；
  2. `callingPkgName` 存在于 `Settings.Secure.next_auto_silent_install_pkgs`；
  3. 仅针对正常确认阶段 `USER_ACTION_REASON_INSTALL_CONFIRMATION`（若触发政策限制、未知来源拦截或系统安全验证拦截，仍保持正常弹窗不绕过安全底线）。
- **静默流程**：
  1. 调用 `installViewModel!!.initiateInstall(emptyList())` 自动确认安装，不弹出 `InstallationFragment` 对话框，将 `InstallLaunch` 移至后台（`moveTaskToBack(true)`）或使用无视觉阻塞态；
  2. 通过 `NotificationManager` 在专属通知渠道 `silent_install`（`IMPORTANCE_LOW` / 默认静默提示）发布「正在后台安装：<应用名>」；
  3. 收到 `STAGE_SUCCESS` 时更新通知为「已静默安装：<应用名>」（附带点击打开应用 `getLaunchIntentForPackage`），收到 `STAGE_FAILED` / `STAGE_ABORTED` 时更新为「后台安装失败：<应用名>」，并调用 `setResult(..., shouldFinish = true)` 结束会话，保证应用商店回调正常收到结果。

---

## 2. CatShare（互传联盟）完整集成 LocalSend 协议与自定义设备名

### 2.1 源码基线与去耦合
- 上游基线：`uwuAOSP/platform_packages_apps_CatShare`（`uwu-17.0`）合入 `packages/apps/CatShare`。
- 去耦合：`Android.bp` 移除 `uwuComposeSettingsLib` 依赖，将 `SettingsActivity.kt` 改写为标准 Material 3 Compose 设置页（保留设备名自定义、自动接收、详细日志开关与日志导出）。

### 2.2 LocalSend v2 协议完整实现（`moe.reimu.catshare.localsend`）
利用 `CatShare/external/jars/` 已内置的 `ktor-server-netty`、`ktor-client-okhttp`、`ktor-network-tls-certificates`、`kotlinx-serialization-json`：
1. **UDP 多播发现（`LocalSendDiscovery.kt`）**：
   - 监听并广播 `224.0.0.167:53317`（JSON：`alias`、`version: "2.1"`、`deviceModel`、`deviceType: "mobile"`、`fingerprint`、`port: 53317`、`protocol: "https"`、`download: true`、`announce: true`）；
   - 与对端交换 `/api/localsend/v2/register` 注册信息，自动过滤本机 `fingerprint`，并在设备列表中统一呈现（标记 `LocalSend` / `互传联盟`）。
2. **HTTPS / HTTP 服务端（`LocalSendServer.kt`）**：
   - 启动自签名证书 HTTPS（若对端降级 HTTP 也兼容），监听 `53317` 端口：
     - `GET /api/localsend/v2/info`
     - `POST /api/localsend/v2/register`
     - `POST /api/localsend/v2/prepare-upload`（校验文件元信息并生成 `sessionId` 与每文件 `token`；支持文件与纯文本 `text/plain`）
     - `POST /api/localsend/v2/upload?sessionId=...&fileId=...&token=...`（流式写入 `Download/CatShare` 并触发 MediaStore 扫描；纯文本触发接收通知与剪贴板/预览）
     - `POST /api/localsend/v2/cancel?sessionId=...`
     - `POST /api/localsend/v2/prepare-download` & `GET /api/localsend/v2/download`
   - 自动接收开关（`AppSettings.autoAccept`）同时作用于互传联盟与 LocalSend 入站请求；未开启自动接收时弹出确认通知/弹窗。
3. **客户端发送（`LocalSendClient.kt` + `ShareActivity.kt`）**：
   - 支持从系统分享（`ACTION_SEND` / `ACTION_SEND_MULTIPLE`：任意文件、图片、视频、APK、以及 `text/plain` 纯文本/链接）或 `MainActivity` 内选文件发送给 LocalSend 设备。
   - `AppSettings.deviceName`（自定义设备名）同时同步到互传联盟 BLE 广播名与 LocalSend `alias`。
   - 通过 `vendor/voltage/config/packages.mk` 将 `CatShare` 纳入系统构建。

---

## 3. 移植内置 AviumUI 时刻（`Starmoment`）与 Avium 笔记（`Note`）

- 来源：`vendor/aviumui/android_packages_apps_Starmoment`（`com.star.moment`，`presigned: true`，`system_ext_specific: true`，含 `privapp-permissions-com.star.moment.xml`）与 `vendor/aviumui/android_packages_apps_Note`（`cn.binbin.note`，`certificate: "platform"`，`product_specific: true`）。
- 接入：
  - 复制至 `source-voltageos/prebuilts/Starmoment` 与 `source-voltageos/prebuilts/Note`；
  - 在 `vendor/voltage/config/packages.mk` 加入 `Starmoment` 与 `Note`；
  - 在 `vendor/voltage/prebuilt/common/etc/sysconfig/preinstalled-packages-platform-voltage-product.xml` 为 `com.star.moment` 与 `cn.binbin.note` 登记 `install-in-user-type`（`FULL` / `PROFILE`）。

---

## 4. 汉化 Launcher3 桌面顶部彩蛋（QuickSpace PSA）

- 目标：`packages/apps/Launcher3/res/values/quickspace_strings.xml` 共 10 个 `string-array`（`quickspace_psa_morning`、`noon`、`early_evening`、`evening`、`midnight`、`random`、`charging`、`battery_full`、`battery_low`、`bt_battery`，共 771 条）。
- 新建 `packages/apps/Launcher3/res/values-zh-rCN/quickspace_strings.xml`，完整翻译全部 10 个数组、保持占位符（如 `%s`）与 XML 转义严格一致。
