# NEXTAOSP (VoltageOS 17) 可配置环境隐藏与伪装架构设计

- **日期**：2026-12-17
- **状态**：代码实现与增量编译产物核验已完成（`exit 0`）；待刷入 VoltageOS 6.4 整包/镜像做真机场景验收与按需提交推送
- **基线**：`source-voltageos/`（VoltageOS 6.4 / Android 17，`NEXTAOSP` 组织）
- **参考对照**：
  - 支付宝实测通过的旧版真机：VoltageOS 6.1 底子 AuroraAOSP（`20261009`，`custom_rom_hide` 为 no-op stub）
  - 此前 uwuAOSP 方案：[20261003-switch-to-bka-hide.md](20261003-switch-to-bka-hide.md)、[20261208-env-hide-plan.md](20261208-env-hide-plan.md)、[20261212-env-hide-v2-and-spoof-hub.md](20261212-env-hide-v2-and-spoof-hub.md)

---

## 1. 设计原则

1. **默认行为与“支付宝能过的旧版 VoltageOS 6.1”对齐**：
   - 默认零 Bionic Hook 透传（位掩码 `0`），不全局开启 `memfd` / `dm-0..4` / syscall 拦截，避免国产强风控或游戏反作弊把“过度伪装”本身检出为异常。
2. **完整保留 VoltageOS 6.4 的全部隐藏与伪装能力，但全部可按应用、分维度自由配置**：
   - 用户可以针对不同应用（如海外银行、特定金融/政务 App、或特定检测场景）按需开启单维度或多维度隐藏/伪装，随时可关闭并恢复默认透传。
3. **源头干净优先，SELinux 隔离替代不必要的 Hook**：
   - 补齐 uwuAOSP 时期做过而 VoltageOS 6.4 缺失的能力（SELinux 完整隐藏自定义 ROM 属性、按应用隐藏开发者状态 `HideDeveloperStatusUtils`）。
4. **KSU 晚加载正常保留，不做过度清理**。

---

## 2. 现有能力盘点（VoltageOS 6.4 vs 旧版 6.1 vs uwuAOSP）

| 能力模块 | 旧版 VoltageOS 6.1（支付宝能过） | uwuAOSP (`env-hide-v2`) | 新版 VoltageOS 6.4（现状） | NEXTAOSP 目标设计 |
|---|---|---|---|---|
| **Bionic `custom_rom_hide`** | `custom_rom_hide_stub.cpp`（全局关闭 / 零 Hook） | Zygote 按应用位掩码（默认 `0` 透传，6 个独立开关，`mounts/statfs` 默认关） | `custom_rom_hide.cpp`（1249 行，**全局强制开启**，含 `dm-0..4` 与 `memfd`） | **保留全部 1249 行能力，改为 Zygote 按应用位掩码控制，默认 `0`（零 Hook 透传），在 Powerhub 提供逐应用 + 6 项独立开关** |
| **HideAppList（隐藏应用列表）** | 框架自带 `HideAppListUtils` + 设置入口 | 移植 Neoteric `HideAppListUtils` | **已自带** `HideAppListService` / `HideAppListUtils` + `Powerhub/HideAppListSettings.kt` | 直接复用 VoltageOS 6.4 现有实现，默认空名单 |
| **HideDeveloperStatus（按应用隐藏开发者/ADB）** | BKA 移植 `HideDeveloperStatusUtils`（默认关） | 移植 Neoteric `HideDeveloperStatusUtils`（按应用） | **缺失** | **移植 `HideDeveloperStatusUtils` 到 `frameworks/base` 并接入 `Powerhub → Spoofing`**（默认空名单） |
| **PIF / Keybox / TrickyStore / GameProps / Photos 伪装** | BKA `PropImitationHooks` + `KeyboxImitationHooks` | `AuroraSpoofHubActivity` + `PropImitationHooks` | **已自带完整体系**：`AxSpoofManagerService` + `PlayIntegritySpoofService` + `KeyBoxManager` + `GamePropsSpoofService` + `Powerhub/Spoofing.java` | 直接复用 VoltageOS 6.4 现有 `Powerhub → Spoofing` 作为统一入口，不另起炉灶 |
| **SELinux 隐藏自定义 ROM 属性** | 仅 4 个 `ro.voltage.*` 键受 `custom_version_prop` 保护，其余暴露 | 全部 `ro.aurora.*` / `ro.uwu.*` / `ro.modversion` 收紧为 `system_internal_prop` | 仅 4 个 `ro.voltage.*` 键受保护，`ro.voltageversion` / `ro.voltage.fingerprint` / `ro.voltage.build.*` / `ro.lineage.*` / `ro.modversion` 均暴露 | **补齐前缀规则，全部收紧为 `custom_version_prop` (`system_internal_prop`)，并预留 `ro.nextaosp.` 前缀** |

---

## 3. 可自由配置项架构（运行时可调）

全部收纳在现有 **`Powerhub → Spoofing`**（[Spoofing.java](file:///data/AuroraAOSP/source-voltageos/packages/apps/Powerhub/src/com/power/hub/fragments/Spoofing.java)）中，不新增碎片化入口：

### 3.1 Bionic 环境隐藏（按应用 + 6 项位掩码，默认全 `0` 透传）
沿用 `env-hide-v2` 经验证的 Zygote 位掩码链路，作用在 VoltageOS 6.4 原生 `custom_rom_hide.cpp` 的全部 1249 行逻辑上（并补充 `nextaosp` / `aurora` 关键字）：

- **位掩码定义**（默认所有应用 `mask == 0`，100% 透传，零 `memfd`、零 syscall 拦截）：
  - `BIT 0 (0x01)`：`HIDE_CMDLINE` — `/proc/cmdline` 解锁态/启动参数过滤
  - `BIT 1 (0x02)`：`HIDE_SELINUX_VINTF` — `sepolicy` / `vintf` ROM 关键字过滤
  - `BIT 2 (0x04)`：`HIDE_RRO_MAPS` — `/proc/self/maps`、`overlay`、`framework` ROM 产物过滤
  - `BIT 3 (0x08)`：`HIDE_PATHS` — `addon.d` / `init.d` / `TWRP` / `faccessat` / `dirent` / `readlinkat` 路径隐藏
  - `BIT 4 (0x10)`：`HIDE_PROPS` — libc 属性读取拦截与覆盖（`ro.voltage.*`、`ro.lineage.*`、`ro.nextaosp.*`、`ro.modversion`、`ro.debuggable` 等）
  - `BIT 5 (0x20)`：`HIDE_MOUNTS_STATFS` — `/proc/mounts`、`/proc/self/mountinfo`、`stat`/`statx`/`statfs` 与 `dm-0..4` 伪装（**高风险项，UI 明确标注提示且预设模板默认不勾**）
- **Zygote 注入链**：
  1. `SystemServer` 启动轻量 `EnvHidePolicyService`（读 `Settings.Secure` 中的每应用掩码配置，变更时自动 `forceStopPackage` 使新进程生效）。
  2. `ProcessList.startProcessLocked()` 仅在目标包 `mask != 0` 时通过 `extraArgs` 传递 `--env-hide-mask=<N>`（`mask == 0` 时完全不传参数）。
  3. `Zygote.setAppProcessName()` 剥离该参数并调用 `nativeSetEnvHideMask(mask)` → `com_android_internal_os_Zygote.cpp` 通过 `dlsym(RTLD_DEFAULT, "custom_rom_hide_set_mask")` 写入进程内 `std::atomic<uint32_t>`。
  4. `custom_rom_hide.cpp` 中 `is_app_process()` 改为同时检查 `g_env_hide_mask.load(memory_order_relaxed) != 0`，各子 Hook 检查对应位；`mask == 0` 时所有入口首行直接返回，零开销、零痕迹。
- **Powerhub UI**：
  - 在 `Spoofing` 页面新增「环境隐藏（按应用）」页：支持搜索选择应用、为单个应用自由勾选 6 个维度开关，提供一键预设（如「安全预设：前 5 项不含 mounts/statfs」「全开预设」「清空恢复透传」）。

### 3.2 按应用隐藏开发者状态（`HideDeveloperStatusUtils`）
- 移植 Neoteric `HideDeveloperStatusUtils` 到 `frameworks/base`（`Settings.Secure.HIDE_DEVELOPER_STATUS` 存逗号分隔包名）。
- 在 `SettingsProvider` 读取 `adb_enabled`、`adb_wifi_enabled`、`development_settings_enabled` 时，对名单内三方应用返回 `0`；系统/Shell/设置自身豁免。
- 接入 `Powerhub → Spoofing`，与现有 `HideAppListSettings` 并列，默认空名单。

### 3.3 既有 VoltageOS 6.4 伪装项（保持并统一入口）
- `IntegritySpoofFragment`（PIF / Keybox / TrickyStore / Patch Level）
- `AppSpoofFragment`（GameProps / Photos / 逐应用设备属性伪装）
- `HideAppListSettings`（隐藏应用列表）

---

## 4. 底层不可运行时调节项（需用户决策后再实施）

以下 5 项属于 **编译期 / `init` 启动期 / SELinux 静态策略层**，无法在系统运行后按应用动态开关；下表列出 **uwuAOSP** 与 **旧版 VoltageOS 6.1（支付宝能过）** 的实际做法，请逐项确认：

| # | 底层不可运行时调节项 | uwuAOSP 做法 | 旧版 VoltageOS 6.1（支付宝能过）做法 | 新版 VoltageOS 6.4 现状 | 建议方案 |
|---|---|---|---|---|---|
| **D1** | **`init` 启动链锁态伪装**（`system/core/init/property_service.cpp` 写入 `ro.boot.verifiedbootstate=green`、`ro.boot.flash.locked=1`、`ro.boot.vbmeta.device_state=locked`） | 无 init 伪装，系统暴露真实 `orange` / `unlocked` / `0` | **开启**（VoltageOS 原生 init 伪装，支付宝通过） | **已开启**（与 6.1 一致） | **推荐保留**（与支付宝能过的 6.1 一致） |
| **D2** | **SELinux 隐藏自定义 ROM 属性**（`ro.voltage.*`、`ro.voltageversion`、`ro.lineage.*`、`ro.modversion`、`ro.nextaosp.*`） | 全部前缀收紧为 `system_internal_prop`，三方应用天然读空 | 仅 4 个 `ro.voltage.*` 键受 `custom_version_prop` 保护，其余暴露 | 仅 4 个键受保护，6+ 个 `ro.voltage.*` 及 `ro.lineage.*` 暴露 | **推荐全部收紧**为 `custom_version_prop` (`system_internal_prop`)，仅 `system_app`/`updater_app`/`shell`/`crash_dump`/`recovery` 可读 |
| **D3** | **`user` 构建的 `adbroot` SELinux 残留**（`service_contexts` 与 `service.te` 中的 `adbroot_service` 声明，及 `sepolicy.mk` 路径 typo） | `user` 构建彻底移除 `adb_root` 二进制与全部 `adbroot` SELinux 规则（仅 `eng` 保留） | `user` 无 `adb_root` 二进制，但 `service_contexts` 留有 `adbroot_service` | 同 6.1（`adbroot_debug/` 已隔离，但 `service_contexts`/`service.te` 仍声明了 `adbroot_service`） | **推荐仅在 `eng` 保留**，从 `user` 的 `service_contexts`/`service.te` 清理 `adbroot_service`（顺便修掉 `sepolicy.mk` 的 `device/lineage` typo） |
| **D4** | **KSU 晚加载与状态属性** | 保留 KSU 晚加载；曾隔离 `aurora.ksu.*` | 保留 KSU 晚加载（`org.auroraos.ksuloading`），支付宝正常通过 | 尚未迁移 KSU 晚加载模块 | **已确认：保留旧版 VoltageOS 6.1 验证可用的晚加载，不做属性隔离（避免破坏晚加载）** |
| **D5** | **内置 LineageOS 包名与 HAL**（`org.lineageos.aperture`、`glimpse`、`etar`、`vendor.lineage.touch` 等） | 评估为大工程（P3），未改名 | 全部保留原包名，支付宝正常通过 | 全部保留原包名 | **推荐保持原样不改名**（变动面极大且 6.1 实测不影响支付宝；个别用户需要隐藏可通过 `HideAppList` 处理） |

---

## 5. 实施与验证计划（待确认 D1–D5 后执行）

1. **落盘仓库**：
   - `NEXTAOSP/bionic`（`17` 分支）：改造 `custom_rom_hide.{h,cpp}` 为按进程位掩码控制（默认 `0`），补齐 `nextaosp`/`aurora` 关键字；
   - `NEXTAOSP/frameworks_base_new`（`17` 分支）：接入 `EnvHidePolicyService` + Zygote `extraArgs` 传递 + `HideDeveloperStatusUtils`；
   - `NEXTAOSP/device_voltage_sepolicy`（`17` 分支）：按 D2/D3 收紧 `property_contexts` 与 `adbroot`；
   - `NEXTAOSP/packages_apps_Powerhub`（`17` 分支）：在 `Spoofing` 中新增「环境隐藏（按应用/6 项开关）」与「隐藏开发者状态（按应用）」UI；
   - `NEXTAOSP/NEXT-patches`：同步补丁与设计/验收文档。
2. **验证矩阵**：
   - 编译：`mka bionic services framework Powerhub sepolicy systemimage vbmetasystemimage` 退出码 0；
   - 默认态（全部默认关闭）：真机验证支付宝通过、王者荣耀无异常、`getprop` 在三方 App 中读不到 `ro.voltage.*` / `ro.lineage.*` / `ro.nextaosp.*`；
   - 开启态：对测试 App 逐项勾选 6 个位掩码开关 + `HideDeveloperStatus` + `HideAppList`，验证生效；
   - 关闭/恢复态：取消勾选后自动重启目标 App，验证完全恢复透传。

---

## 6. 实施与编译核验记录（2026-12-17）

- **编译日志**：`logs/voltage-6.4-envhide-20261217.log`（`mka libc com.android.runtime framework services SettingsProvider Settings systemimage systemextimage productimage vbmetasystemimage -j8`，退出码 `0`，耗时 49m27s）
- **产物静态核验**：
  - `out/target/product/cerro/apex/com.android.runtime/lib64/bionic/libc.so`：已导出 `custom_rom_hide_set_mask@@LIBC_PRIVATE`
  - `out/target/product/cerro/system/lib64/libandroid_runtime.so`：包含 `custom_rom_hide_set_mask` 动态查找符号
  - `out/target/product/cerro/system/framework/framework.jar`：包含 `HideDeveloperStatusUtils`、`next-env-hide-mask=`、`hide_developer_status`、`next_env_hide_app_masks`
  - `out/target/product/cerro/system/framework/services.jar`：包含 `EnvHidePolicyService`、`StartEnvHidePolicyService`
  - `out/target/product/cerro/system_ext/priv-app/Settings/Settings.apk`：包含 `EnvHideFragment`、`spoof_segment_env_hide` 与 `res/layout/fragment_spoof_env_hide.xml`
  - `out/target/product/cerro/system_ext/etc/selinux/system_ext_property_contexts`：`ro.voltage.`、`ro.voltageversion`、`ro.lineage.`、`ro.modversion`、`ro.nextaosp.` 均映射为 `custom_version_prop`（`ro.voltage.display.resolution_switch` 保持 `exported_system_prop`）
  - `out/target/product/cerro/system_ext/etc/selinux/system_ext_service_contexts`：`user` 构建已无 `adbroot_service` 残留
  - 镜像产物：`system.img`（1.5G）、`system_ext.img`（696M）、`product.img`（532M）、`vbmeta_system.img`（64K）均已生成
- **补丁归档**：
  - `patches/nextaosp/env-hide/0001-bionic-per-app-env-hide-bitmask.patch`
  - `patches/nextaosp/env-hide/0002-sepolicy-custom-prop-prefix-and-adbroot-debug.patch`
  - `patches/nextaosp/env-hide/0003-frameworks-base-env-hide-policy-and-hide-dev-status.patch`
  - `patches/nextaosp/env-hide/0004-powerhub-env-hide-and-dev-status-ui.patch`
- **待完成项**：
  - 真机验证（当前手机运行旧版 VoltageOS 6.1 备份，需先刷回 6.4 整包后再刷入上述镜像或直接编译 6.4 `bacon` 整包后实测默认态支付宝、开启态 6 维度位掩码及开发者状态隐藏、关闭恢复态）；
  - 用户确认后再执行 `git commit` 与推送至 `NEXTAOSP` 各仓库。
