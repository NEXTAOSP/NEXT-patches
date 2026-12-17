# NEXTAOSP Lineage 痕迹泄漏修复、自动扫描脚本与「隐藏应用列表生效2」治理

Date: 2026-12-17
Target repo: `NEXTAOSP/NEXT-patches` (VoltageOS 6.4 / Android 17 baseline)
Status: **补丁、脚本与文档已提交（按要求暂不编译，待实际编译与真机复测）**

---

## 1. Lineage 痕迹泄漏点根因与修复

### 1.1 复现的泄漏项
实机检测仍发现两类 Lineage/Voltage 痕迹：
1. **VINTF 分片清单目录**：
   - `/vendor/etc/vintf/manifest/vendor.lineage.health-service.default.xml`
   - `/vendor/etc/vintf/manifest/vendor.lineage.livedisplay-service.sysfs-se.xml`
   - `/vendor/etc/vintf/manifest/vendor.lineage.touch-service.nubia_sm8650.xml`
2. **特权权限 XML**：
   - `/system_ext/etc/permissions/VoltageSetupWizard.xml`（内部声明 `org.lineageos.setupwizard`）

### 1.2 原有 `custom_rom_hide.cpp` 漏网原因
- `kConfigDirs[]` 只包含 `/vendor/etc/vintf` 等顶层目录，`dir_is_config()` 使用精确 `strcmp`，**未覆盖 `*/etc/vintf/manifest` 子目录**。
- `is_rom_path()` 只拦截 `kBlockedDirnames` 与 `kFrameworkDirs`，**未拦截 `kConfigDirs` 下的 ROM 配置文件**。
- `kProcFilterKeywords[]` 大小写敏感，只含 `"voltage"` / `"VoltageOS"`，**漏掉 `"Voltage"`**（导致 `VoltageSetupWizard.xml` 未被 `readdir` 过滤）。
- `custom_rom_hide_filter_vintf()` 只匹配顶层 `manifest.xml` / `compatibility_matrix.xml`，**未覆盖 `*/etc/vintf/manifest/*.xml` 与 `*/etc/permissions/*.xml` 内容过滤**。

### 1.3 修复内容（`patches/nextaosp/env-hide/0001-bionic-per-app-env-hide-bitmask.patch`）
- 新增 `libc/bionic/custom_rom_hide_extra.h`（由自动扫描脚本维护），支持扩展 `ARTIFACT_PREFIXES`、`KEYWORDS`、`VINTF_KEYWORDS`、`BLOCKED_PATHS`、`FILTERED_XML_PATHS`、`EMPTY_PROPS`。
- `kConfigDirs[]` 补齐 `{system,system_ext,product,vendor,odm}/etc/vintf/manifest` 及 `/odm/etc/{permissions,sysconfig,vintf}`。
- `kRomArtifactPrefixes[]` 补齐 `vendor.lineage.` / `vendor.voltage.` / `vendor.nextaosp.`；`kProcFilterKeywords[]` 与 `kVintfFilterKeywords[]` 补齐 `Voltage` / `LINEAGE` / `VOLTAGE`。
- 新增 `is_rom_config_artifact()` 与 `is_extra_blocked_path()` 并接入 `is_rom_path()`、`custom_rom_hide_should_block_at()`、`custom_rom_hide_should_filter_dirent()`：纯 ROM 配置文件同时在目录遍历中隐藏并对 `open/openat/stat/access` 返回 `ENOENT`。
- 扩展 `custom_rom_hide_filter_vintf()`：对共享/混合型 `*/etc/vintf/manifest/*.xml`、`*/etc/permissions/*.xml`、`*/etc/sysconfig/*.xml` 以及 `kExtraFilteredXmlPaths[]` 进行按块（`<hal>` / `<interface>` / `<privapp-permissions>`）与关键词动态 memfd 过滤。

---

## 2. 自动扫描脚本：`scripts/scan-lineage-trace-leaks.py`

由于 `vendor.lineage.*` 等 HAL 清单和权限文件来自各编译者自己的设备树（device/vendor tree），无法在公共补丁中穷举所有设备树文件名。

新增 `scripts/scan-lineage-trace-leaks.py` 与持久化配置 `configs/nextaosp-env-hide-extra.json`：
- **支持三种输入**：
  - `--report <txt>`：直接解析环境检测工具导出的泄漏报告（已预导入本次两份 `.txt` 报告）。
  - `--product-out <$OUT>`：扫描编译产物 `out/target/product/<device>/{system,system_ext,product,vendor,odm}/etc/{vintf,vintf/manifest,permissions,sysconfig,init,selinux}` 及 `build.prop`。
  - `--source-dir <source>`：扫描 `device/`、`vendor/`、`hardware/` 中的 `PRODUCT_COPY_FILES` 与 VINTF 分片 XML。
- **自动分类**：
  - 文件名命中 ROM 关键词或 XML 内所有 `<hal>` / `<privapp-permissions>` 均为 ROM 项 → 加入 `blocked_paths`（隐藏 + `ENOENT`）。
  - 文件名无害但内容混有 Lineage/ROM 条目的共享 XML → 加入 `filtered_xml_paths`（动态 memfd 过滤，不破坏合法 AOSP/厂商条目）。
- **自动回写**：`--apply` 自动合并去重到 `configs/nextaosp-env-hide-extra.json` 并重新生成 `patches/nextaosp/env-hide/custom_rom_hide_extra.h`；配合 `--bionic-dir <source/bionic>` 可在构建前直接写入源码树。

---

## 3. 春秋 NativeCheck「隐藏应用列表生效2」调研与修复

### 3.1 主流类原生与 AuroraAOSP vs VoltageOS 对比
- **检测原理（春秋 NativeCheck 4.5.8+ 合入 `HMA_Demo`）**：
  1. **UID 存活侧信道（主因）**：扫描普通应用 UID（`10000..19999`）调用 `getpriority(PRIO_USER, uid)`，并与未缓存 Binder `PackageManager.getPackagesForUid(uid)` 交叉比对；若某 UID 存在存活进程（`getpriority` 成功）但 `getPackagesForUid` 返回空，即报「隐藏应用列表生效2」。
  2. **跨用户 `MATCH_ANY_USER` 异常抑制**：对隐藏包发起跨用户查询时，AOSP 标准行为应抛出 `SecurityException`；若提前拦截并返回 `null`（`NameNotFoundException`），会暴露隐藏机制。
  3. **HMA 堆栈处理 / 伪装安装来源**：「找到了HMA的堆栽处理」与「伪装安装来源」针对的是 Xposed/LSPosed 版 HMA/HMA-OSS 模块，ROM 原生 `ComputerEngine` 过滤不向应用进程注入代码，也不篡改安装来源。
- **主流类原生现状（Neoteric OS / AOSPA / AuroraAOSP / RisingOS / Lunaris / AxionOS / VoltageOS）**：
  - **Neoteric / AuroraAOSP**：仅在 `ComputerEngine.shouldFilterApplication()` 单点过滤，不破坏跨用户 `SecurityException`，且无硬编码 `ROOT_PACKAGES` 暗中隐藏。这就是此前 AuroraAOSP 未触发该告警的原因（并非损坏，而是过滤点更干净）。
  - **VoltageOS 6.4**：在 `getApplicationInfo` / `getApplicationInfoInternal` / `getPackageInfo` 入口直接 `if (shouldHideFromCaller(...)) return null;`（破坏了跨用户 `SecurityException`），且在 `shouldFilterApplicationCustom` 中误用 `Binder.getCallingUid()` 而非 `callingUid`；同时在 `AppsFilterBase` 中硬编码隐藏了 `ROOT_PACKAGES` / `ROM_PACKAGE_PREFIXES`（当 Root 管理器或 ROM 组件后台存活时更易触发 `getpriority` 与 `getPackagesForUid` 差集）。
  - **共性短板**：上述主流类原生目前均未在系统层处理 `getpriority(PRIO_USER, uid)` 侧信道。

### 3.2 NEXTAOSP 三层组合修复方案
1. **Framework 层（`patches/nextaosp/env-hide/0005-frameworks-base-clean-hide-applist.patch`）**：
   - 采用 AuroraAOSP / Neoteric 的单点过滤语义，同时保留 VoltageOS 的 `HideAppListCache` 内存缓存与 Powerhub UI：移除 `ComputerEngine` 中 `getApplicationInfo` / `getApplicationInfoInternal` / `getPackageInfo` 的 3 处前置 `return null`，并在 `shouldFilterApplicationCustom` 中直接使用 `HideAppListCache.shouldHide(packageName)`（复用已按 `callingUid` 完成的调用方豁免判断）。
2. **Bionic 用户态层（`patches/nextaosp/env-hide/0001-bionic-per-app-env-hide-bitmask.patch`）**：
   - 在 `libc/bionic/getpriority.cpp` 接入 `custom_rom_hide_should_hide_priority(which, who)`：当应用启用了环境隐藏掩码且调用 `getpriority(PRIO_USER, who)` 探测其他普通应用 UID 时直接返回 `ESRCH`（零 seccomp 痕迹）。
3. **Kernel 层（`patches/nextaosp/kernel/0001-kernel-hide-getpriority-prio-user-uid-probe.patch`）**：
   - 针对春秋 NativeCheck 使用原生 `syscall(__NR_getpriority)` / 内联 `svc #0` 绕过 libc 的场景，提供 6 行标准 `kernel/sys.c` 补丁（对齐 `fgetpriority` 思路，不使用 seccomp，不会触发 `seccomp过滤已开启`）。若使用预编译 GKI 内核不自行编译内核，仍可按春秋说明刷入 `fgetpriority` KPM/LKM 模块作为等价替代。

---

## 4. 验证记录
- **已验证**：
  - `scripts/scan-lineage-trace-leaks.py` 已在真实两份用户报告 `.txt` 与模拟 `product-out` 目录上通过实测（含 `--apply`、`--check`、纯 ROM XML 分类为 `blocked_paths`、混合 XML 分类为 `filtered_xml_paths`）。
  - `0001-bionic-per-app-env-hide-bitmask.patch` 已在干净上游 `VoltageOS/bionic`（`169d8273`）上通过 `git apply --check`。
  - `0005-frameworks-base-clean-hide-applist.patch` 已在干净上游 `VoltageOS/frameworks_base_new`（`17`）上通过 `git apply --check`。
  - `0001-kernel-hide-getpriority-prio-user-uid-probe.patch` 已核对 Linux 6.6 `kernel/sys.c` 源码上下文。
- **未验证（待后续编译后实测）**：
  - 完整 ROM / 内核编译及真机春秋 NativeCheck 实测（按指令本次暂不编译）。
