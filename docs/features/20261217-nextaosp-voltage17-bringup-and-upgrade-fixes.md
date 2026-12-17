# NEXTAOSP (VoltageOS 17) 基线搭建与跨 ROM 升级 / AOD 修复记录

- **日期**：2026-12-17
- **目标设备**：Nubia Z60 Ultra (`cerro` / `NX721J`)
- **上游基线**：VoltageOS 6.4 / Android 17（`NEXTAOSP/manifest` `17` 分支 + `nubia-sm8650-devs` `lineage-24.0` 设备树）
- **补丁归档**：`patches/nextaosp/0001-frameworks-base-cross-rom-upgrade-and-aod-fixes.patch`

## 1. 仓库与轻量化源码同步架构

1. **GitHub 组织 `https://github.com/NEXTAOSP`**：
   - 完整 Fork 了 `VoltageOS/manifest`（`17` 分支）涉及的 177 个仓库；
   - Fork 了浅克隆防膨胀版 `git-repo` 至 `NEXTAOSP/git-repo`（自 `uwuAOSP/git-repo`）；
   - 将原 AuroraAOSP 补丁与文档仓库同步至 `NEXTAOSP/NEXT-patches`，并归档旧 uwuAOSP 17.0.184 源码树未提交快照至 `archive/uwu-final-snapshot-20261217/`；
   - 更新 `NEXTAOSP/manifest`（`17` 分支）将 `vos` remote 指向 `https://github.com/NEXTAOSP`，并启用 `sync-c="true" sync-tags="false"`。
2. **本地省空间拉取（`source-voltageos/`）**：
   - 使用 `--repo-url=https://github.com/NEXTAOSP/git-repo.git --depth=1 --partial-clone --clone-filter=blob:none` 与 `repo sync -c --no-clone-bundle --no-tags --optimized-fetch --prune`；
   - 实测 `.repo` 仅占 **31 GB**，完整源码树 **101 GB**。
3. **`cerro` `lineage-24.0` 设备树接入**：
   - 拉取 `nubia-sm8650-devs` 的 7 个 `lineage-24.0` 仓库；
   - 最小适配 `device/nubia/cerro/voltage_cerro.mk`、`AndroidProducts.mk` 与 `device/nubia/sm8650-common/BoardConfigCommon.mk`（`vendor/lineage` → `vendor/voltage`、`device/lineage/sepolicy` → `device/voltage/sepolicy`）；
   - 生成 `vendor/voltage-priv/keys` 签名密钥与 `Android.bp`；
   - `user` 构建 `voltage-6.4-cerro-20261217-0940-UNOFFICIAL.zip`（2.4 GB）编译通过并在真机刷入启动。

## 2. 真机发现与修复的 4 项系统框架问题

所有改动均落地于 `NEXTAOSP/frameworks_base_new`（`17` 分支）并同步导出到 `patches/nextaosp/0001-frameworks-base-cross-rom-upgrade-and-aod-fixes.patch`：

### 2.1 跨 ROM 升级全机被 `POLICY_REJECT_ALL` 禁网（`NetworkPolicyManagerService.java`）
- **原因**：其他 ROM（AOSP / uwuAOSP / AuroraAOSP 等）的 `/data/system/netpolicy.xml` 无 `lineageVersion` 属性且 `uids_allowed_on_restricted_networks` 为空；首次开机进入 VoltageOS 时 `migrateToPolicyRejectAll()` 将空白名单当作“允许联网集合”，把所有联网 UID 写入 `POLICY_REJECT_ALL (0x40000)`。
- **修复**：
  - `migrateToPolicyRejectAll()` 在检测到 `uids_allowed_on_restricted_networks` 为空时直接跳过批量拉黑并落盘版本；若原系统确实配置过该白名单，则按原逻辑完整迁移，**不清除既有防火墙配置**。
  - 将 `LINEAGE_VERSION_LATEST` 升至 `3`，对已中招的 `lineageVersion == 2` 设备在满足高置信度特征（≥10 个可联网 UID 且 ≥90% 均为 `POLICY_REJECT_ALL`）时自动恢复。

### 2.2 跨 ROM 升级后第三方应用丢失 `INTERNET` 运行时权限（`AppIdPermissionPolicy.kt`）
- **原因**：VoltageOS 将 `android.permission.INTERNET` 设为特殊运行时权限（`dangerous|instant`），仅对新装应用与系统应用自动授权；从普通 ROM 脏刷升级上来的已有第三方应用在 `runtime-permissions.xml` 中无授权记录，导致全部为 `granted=false`（`trafficcontroller` 中为 `PERMISSION_NONE`）。
- **修复**：在 `AppIdPermissionPolicy.kt` 权限评估阶段，对请求了 `Manifest.permission.INTERNET` 且不含 `USER_SET` 和 `USER_FIXED` 标志（即用户从未手动禁网）的应用自动补授 `RUNTIME_GRANTED`；用户手动关闭联网的应用带有 `USER_SET`，其配置被严格保留。
- **真机验证**：刷入 `system` + `vbmeta_system` 后开机，`com.tencent.mm`、`com.coolapk.market`、`com.discord` 等第三方应用均自动恢复 `android.permission.INTERNET: granted=true`，联网正常。

### 2.3 AOD 常亮低功耗态按电源键唤醒黑屏（`LocalDisplayAdapter.java`）
- **原因**：`DOZE → ON` 唤醒时，`Display.isSuspendedState(STATE_DOZE)` 为 `false`，AOSP 原生逻辑先在 `DOZE`（面板 LP 模式）下发 `setDisplayBrightness()`，之后才执行 `setDisplayState(STATE_ON)` 退出 AOD；`cerro` 维信诺 RM692H0 面板退出 LP 时重置背光，导致系统层 `mState=ON` 且画面正常渲染但物理屏幕黑屏（手动改动亮度后立即亮屏）。
- **修复**：在 `LocalDisplayAdapter.java` 中，当 `Display.isDozeState(oldState) && state == Display.STATE_ON` 时，先执行 `setDisplayState(STATE_ON)` 退出 DOZE/LP，再无条件补发 `setDisplayBrightness()`。
- **真机验证**：刷入 `system` + `vbmeta_system` 后实机锁屏进入 AOD 低功耗态再按电源键唤醒，稳定正常亮屏。

### 2.4 跨 ROM 升级后 WebView 提供程序掉空（`WebViewUpdateServiceImpl2.java`）
- **原因**：脏刷前系统遗留的 `com.google.android.webview`（v145 / `763221801`）低于 VoltageOS 17 最低版本要求（`815408001`）被判无效；`WebViewUpdateServiceImpl2.findPreferredWebViewPackage()` 在默认 provider 无效后直接抛出 `WebViewPackageMissingException`，未回退到同机有效的 `com.android.webview`（v159 / `815408001`），导致依赖 `WebViewCookieJar` 的应用（如酷安）在每次 HTTP 请求时持续异常重试。
- **修复**：在 `findPreferredWebViewPackage()` 抛异常前，遍历已配置 WebView provider 列表，自动回退到首个 `VALIDITY_OK` 且全用户已安装启用的 provider。
- **编译验证**：`mka services -j8` 编译通过（`exit 0`）；真机使用 `cmd webviewupdate set-webview-implementation com.android.webview` 验证切换后酷安恢复正常。
