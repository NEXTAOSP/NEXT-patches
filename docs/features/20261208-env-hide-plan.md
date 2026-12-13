# 环境隐藏施工计划：春秋检测项、KSU 属性收敛与 HideAppList 移植

| 项 | 内容 |
|----|------|
| 状态 | **实施中**：P0 低成本项、P1 属性收敛、P2 HideAppList 已落地；release 构建进行中，真机待验收 |
| 日期 | 2026-12-08 |
| 设备 | `cerro` NX721J / Z60 Ultra，AuroraAOSP 17.0.184 / 20261207；KernelSU 运行中（`su` 上下文 `u:r:ksu:s0`，内核配置未见 `CONFIG_KSU`，按 LKM 模式记录，待复核） |
| 触发 | 春秋 Native check-Eros 4.6.5 真机检测 18 项异常 |
| 关联 | 选型调研：[20261208-env-hide-landscape.md](20261208-env-hide-landscape.md) |
| 用户已定范围 | ① test-keys / userdebug / 分区指纹等**签名类**问题不在本轮修，编译 `user` 版本解决；② `/sdcard/TWRP` 不管；③ prop 只修 KSU / 调试状态泄漏；④ 先文档、后实施 |

---

## 0. 任务清单与顺序

| 优先级 | 任务 | 类型 | 预计改动面 |
|--------|------|------|-----------|
| P0 | 图中 9 项检测的 ROM 侧修复（见 §3） | 产品配置 / 内核 / sepolicy / 应用 | 中 |
| P1 | KSU / 调试状态 prop 收敛（见 §1） | 属性 + sepolicy + KSU 脚本 | 小 |
| P2 | Neoteric `HideAppListUtils` 移植（见 §2） | `frameworks/base` + `uwuSettingsExt` | 中 |
| P3 | Lineage HAL 包名改名（彻底消除 LineageOS detected (3)） | fork AIDL / 设备树 / sepolicy | 大，单独立项 |

顺序说明：P0 里“关 ADB、内核去 `-dirty`、PUI overlay、Aperture”都是低成本项，先做；P3 在 P0 验证后再决定是否投入。

---

## 1. P1：KSU / 调试状态 prop 收敛

### 1.1 现状

设备上任何应用都能读到：

```
sys.aurora.ksu.grant.status      = already_loaded
sys.aurora.ksu.manager_pkg       = me.weishu.kernelsu
sys.aurora.ksu.allow_pkg         = me.weishu.kernelsu
sys.aurora.ksu.loading / lockdown
persist.sys.aurora.ksu.grant_enabled = 1
persist.sys.aurora.ksu.manager_pkg   = me.weishu.kernelsu
debug.aurora.ksu.grant.run / status / freeze / manager_pkg
```

写入方集中在 `vendor/auroraos/ksu-grant/aurora_ksu_grant.sh`；读取方还有
`vendor/auroraos/ksu-grant/settings/.../AuroraKsuManagerPickerSettings.kt`（`SystemProperties.get("sys.aurora.ksu.manager_pkg")`）和设备树 `aurora_ksu_grant` 的 rc。

### 1.2 目标

1. 第三方应用（`untrusted_app`）读不到任何 `*aurora.ksu*` 属性；
2. 系统 / root / shell / init 仍可读，功能不回退；
3. 不引入新的构建期属性，不改 `vendor/uwu-versions/version.mk` 的版本语义。

### 1.3 方案

**A. SELinux 属性上下文隔离（主方案）**

- 在 `vendor/uwu/sepolicy/private/property_contexts` 增加：

  ```
  sys.aurora.ksu.               u:object_r:aurora_ksu_prop:s0
  persist.sys.aurora.ksu.       u:object_r:aurora_ksu_prop:s0
  debug.aurora.ksu.             u:object_r:aurora_ksu_prop:s0
  ```

- 新增 `vendor/uwu/sepolicy/private/aurora_ksu_prop.te`（或并入现有 te）：
  - `type aurora_ksu_prop, property_type;`
  - 只 `allow` `init`、`su`、`ksu`、`system_server`、`system_app`、`shell` 读取；
  - 对 `untrusted_app` 不授权，读不到即返回空。
- 重启后验证：`getprop -Z sys.aurora.ksu.manager_pkg` 看 context；在检测器或测试应用中确认读空；`logcat` 不应出现大量 AVC 刷屏。

**B. 精简属性（配合 A）**

- 删除 `debug.aurora.ksu.*` 中仅调试用的 `grant.run`、`freeze`（或迁到 `/data/adb/aurora/ksu_state` 文件，root 0600）。
- `manager_pkg` 保留一份即可，去掉 `sys.` / `debug.` / `persist.` 三份重复。
- `grant.status` 这类运行态信息改为写 `/data/adb/aurora/ksu_state`，脚本内部读取；不再作为全局属性。

**C. 不改的部分**

- `persist.sys.usb.config`、`persist.service.adb.enable` 属于 ADB 问题，在 P0-1 处理。
- `ro.modversion`、`ro.aurora.*` 是品牌契约（AGENTS 要求），不属本轮 prop 收敛。

### 1.4 验收

| 项 | 方法 | 通过标准 |
|----|------|----------|
| 三方不可读 | 检测器 / 测试应用读 `sys.aurora.ksu.manager_pkg` | 空 |
| 系统可读 | `adb shell settings`/Settings 页显示当前管理器 | 正常 |
| KSU 授权链 | `su -c id`、`getprop sys.aurora.ksu.grant.status`（root） | 与改动前一致 |
| 无 AVC 风暴 | `logcat -b events \| grep avc` | 无持续 denied |
| 冷启动 | 重启后检查 `sys.boot_completed` 后状态 | 一致 |

### 1.5 回滚

- 移除 property_contexts 三行与 te 即可恢复；不涉及数据迁移。

---

## 2. P2：Neoteric `HideAppListUtils` 移植

### 2.1 上游实现（已核实）

| 文件 | 作用 |
|------|------|
| `core/java/com/android/internal/util/neoteric/HideAppListUtils.java` | 115 行；`Settings.Secure.HIDE_APPLIST` 存逗号分隔包名；`shouldHideAppList(cr, pkg)` 判断目标包是否在名单 |
| `core/java/android/provider/Settings.java` | `HIDE_APPLIST = "hide_applist"` |
| `services/core/java/com/android/server/pm/ComputerEngine.java` | `shouldFilterApplicationCustom()` 在 `shouldFilterApplication()` 开头生效；调用者 / 系统 / root / shell / 默认桌面 / 同应用豁免 |
| `packages/apps/Settings/...` | Neoteric 的设置页（本项按我们的 `uwuSettingsExt` 习惯实现，不照搬） |

语义要写清楚：**名单内应用对所有三方应用不可见**，不是 HMA 那种“对指定应用隐藏指定应用”。按应用粒度仍需 HMA-OSS（模块层）。

### 2.2 移植落点（repo 真源，不是直接改 `source/`）

新增补丁组 `patches/uwu/neoteric-hide-applist/`：

| 文件 | 内容 |
|------|------|
| `frameworks-base.patch` | 新增 `core/java/com/android/internal/util/HideAppListUtils.java`（包名改为 `com.android.internal.util`，与已移植的 `HideDeveloperStatusUtils` 一致）；`Settings.java` 增加 `HIDE_APPLIST`；`ComputerEngine.java` 增加 `shouldFilterApplicationCustom()` 与调用点，并补 `isCallerSystem` / `isCallerHome` / `isBootCompleted` 辅助（若上游 17.0.184 已有则复用） |
| `settings-ext.patch` | 新增 `HideAppListSecureSettings.java`；`AppSelectionActivity` 增加 `SELECTION_MODE_HIDE_APPLIST`；`KeyAttestationSettingsActivity` 增加“隐藏应用列表”入口；`res/values/strings.xml`、`res/values-zh-rCN/strings.xml` |
| `series.json` | pin 到 17.0.184 的 `frameworks/base`、`packages/apps/uwuSettingsExt` HEAD |
| `README.md` | 目的、来源（Neoteric `bka` commit `162ef173…`）、许可证（Apache-2.0）、验收 |

配套：

- `scripts/apply-uwu-neoteric-hide-applist.py`：复用 `scripts/apply-uwu-first-five.py` 的 `check|apply|revert` 骨架，`--require-applied` 硬门禁。
- `scripts/test-uwu-neoteric-hide-applist-replay.py`：干净树重放 + 反向校验。
- `docs/aurora-patch-toggles.md`：新增 `AURORA_HIDE_APPLIST=1`（默认 0，先验证再开）。
- 与现有 `neoteric-hide-developer-status` 共用 `AppSelectionActivity` 的模式常量，避免两套选择器。

### 2.3 与已有 HideDeveloper 的关系

- 两者都读 `Settings.Secure`，互不覆盖；可同时启用。
- 设置页放在同一个 Spoofing / 隐私分组下，文案区分“隐藏开发者状态”和“隐藏应用列表”。
- `HideDeveloperStatusUtils` 已改包名到 `com.android.internal.util`；本项保持一致，避免 Neoteric 原包名与我们的补丁冲突。

### 2.4 验收

| 项 | 方法 | 通过标准 |
|----|------|----------|
| apply/check/revert | `python3 scripts/apply-uwu-neoteric-hide-applist.py check --require-applied` | 通过；反向 `git apply --check --reverse` 通过 |
| 编译 | `mio -j10 uwuSettingsExt Settings services`（或统一构建） | 退出码 0 |
| 名单生效 | 把 MT 管理器加入名单，用三方检测器看包列表 | 目标包不可见 |
| 豁免 | 系统设置 / 默认桌面 / 自身 | 仍可见 |
| 关闭 | 清空名单 | 恢复可见，无需重启 |

---

## 3. P0：图中 9 项检测的根因与方案

证据图：[evidence-20261208-chunqiu-detection.jpg](evidence-20261208-chunqiu-detection.jpg)；汇总页：[evidence-20261208-chunqiu-summary.png](evidence-20261208-chunqiu-summary.png)。
官方判据与建议来自 [春秋检测项解决方案 4.6.2](https://github.com/mingzun09/Chunqiu-Detector-Problem-solution)（CC BY-SA 4.0）。

### 3.1 USB 调试已开启

- **判据**：`adb_enabled=1`（检测器显示），官方推测与 adbd / adbroot / `adb_data_file` SELinux 规则族同源。
- **我们的根因**：`vendor/auroraos/product/auroraos.mk` 第 15–18 行无条件写入
  `persist.sys.usb.config=adb`、`persist.service.adb.enable=1`，并拷贝 `adb_keys`；userdebug 构建默认开 ADB。
- **官方建议**：`settings put global adb_enabled 0`，或 `/data/adb/service.d/` 开机脚本关闭。
- **ROM 方案**：按 `TARGET_BUILD_VARIANT` 门控——`user` 构建不写这两个属性、不拷 `adb_keys`；`userdebug/eng` 保留开发便利。release 构建后 `ro.debuggable=0`，ADB 默认关闭。
- **难度 / 风险**：低。注意 `PRODUCT_ADB_KEYS` 在 user 上会被清空，但手写 `PRODUCT_COPY_FILES` 仍会留下 `/adb_keys` 悬空，需一起门控。
- **验收**：release 刷机后 `settings get global adb_enabled` 为 0；检测器该项消失；用户手动开启 ADB 仍正常。

### 3.2 第三方rom/自编译内核

- **判据**：内核版本号后缀带 `-Dirty` 等自编译特征；或命中第三方 ROM 标记。
- **我们的根因**：设备 `uname -r` = `6.1.173-ge29c60a9a80d-dirty`。`source/kernel/nubia/sm8650` 有 1 处未提交修改（`drivers/input/misc/qcom-hv-haptics.c`，初始化 `name` 变量），导致 `scripts/setlocalversion` 追加 `-dirty`；同时 `ge29c60a9a80d` 这个 hash 也是自编译特征。
- **官方建议**：SUSFS 伪装内核名。
- **ROM 方案**：
  1. 把 haptics 改动正式化为补丁（`patches/` 或内核 repo 提交），构建前工作树保持干净；
  2. 内核 defconfig 增加 `# CONFIG_LOCALVERSION_AUTO is not set` 与固定 `CONFIG_LOCALVERSION`（如 `-perf`），从源头去掉 hash 与 `-dirty`；
  3. release 构建再消掉 test-keys / userdebug。
- **难度 / 风险**：中（要重编 boot）。关掉 `LOCALVERSION_AUTO` 会影响内核版本可追溯性，需在构建脚本里用 `KBUILD_BUILD_VERSION` 或日志记录对应 commit。
- **验收**：`uname -r` 不含 `-dirty`、不含 git hash；检测器该项消失；内核功能（触感、充电）无回退。

### 3.3 ROM detected

- **判据**：官方只写“系统 / 机型特征命中第三方 ROM 名单”，名单未公开。
- **我们的现状**：`ro.build.flavor=aurora_cerro-userdebug`、`ro.modversion=AuroraAOSP-17.0.184-20261207-UNOFFICIAL-cerro`、`ro.build.display.id=CP2A.260605.016 test-keys`、`ro.aurora.*` 一组；暂无 `ro.lineage.*` / `ro.uwu.*`。
- **官方建议**：“可自行尝试伪装”（SUSFS）。
- **ROM 方案**：先做 release 构建复测（test-keys / userdebug 消失）；若仍命中，按属性二分定位；`ro.modversion` 是 AGENTS 要求的品牌契约，**不在 ROM 层删除**。剩余部分只能走模块层按应用隐藏（LSPosed / SUSFS），不修改品牌契约。
- **难度 / 风险**：定位成本中；结论待 release 后实测。
- **验收**：release 构建 + P0 其他项完成后复测；记录命中/不命中。

### 3.4 ROM detected (a)

- **判据（官方原文）**：`vendor_sepolicy.cil` / `vendor_file_contexts` 含 `hal_lineage`、`hal_aospa`、`.lineage`、`.aospa`；官方标注“无解决方案，仅供开发者参考改进”。
- **我们的根因（实测）**：
  - `/vendor/etc/selinux/vendor_sepolicy.cil` 有 323 处 `lineage`，含 `hal_lineage_health*`、`hal_lineage_livedisplay*`、`hal_lineage_touch*`、`hal_lineage_backend_radio*` 等；
  - `/vendor/etc/selinux/vendor_file_contexts` 有 11 条 `hal_lineage_*` / lineage 路径；
  - 来源：`device/lineage/sepolicy/common`（被 `source/build/make/core/config.mk` 第 1373 行自动 include）+ `device/nubia/sm8650-common/sepolicy/vendor/file_contexts`。
- **ROM 方案**：
  - **P2a 先清死条目（低风险）**：本机没有 lineage radio backend 二进制，`lineage.hardware.radio*` 的 contexts / te 可直接删；powershare 也未预装。减少匹配面。
  - **P2b 再改类型名（中风险）**：把 `hal_lineage_*` 全量改名为 `hal_aurora_*`，同步 `device/lineage/sepolicy/common` 与设备 sepolicy 的所有 `.te` / `file_contexts` 引用；用 `device/aurora/sepolicy/common` 替代原目录，构建脚本移除原目录或改 `config.mk` 的自动 include。
  - **P2c 保留在用的 HAL**：health / livedisplay / touch / ir 都在运行，类型改名后功能不变；接口名 `vendor.lineage.*` 仍会留痕，彻底解决需 P3。
- **难度 / 风险**：中—高。sepolicy 类型改名漏引用会编译失败或 AVC；需逐 HAL 起服务验证。
- **验收**：`grep -i lineage /vendor/etc/selinux/vendor_file_contexts` 与 `vendor_sepolicy.cil` 无 `hal_lineage`；四个 HAL 服务正常启动；检测器该项消失或只剩接口名部分。

### 3.5 LineageOS detected (3)：vintf

- **实测文件**：
  - `/product/etc/vintf/compatibility_matrix.lineage.xml`
  - `/vendor/etc/vintf/manifest/android.hardware.ir-service.lineage.xml`
  - `/vendor/etc/vintf/manifest/vendor.lineage.health-service.default.xml`
  - `/vendor/etc/vintf/manifest/vendor.lineage.livedisplay-service.sysfs-se.xml`
  - `/vendor/etc/vintf/manifest/vendor.lineage.touch-service.nubia_sm8650.xml`
- **根因**：`source/vendor/uwu/config/common.mk` 第 59 行把 `framework_compatibility_matrix.lineage.xml` 加入 `PRODUCT_PACKAGES`；`source/device/nubia/sm8650-common/common.mk` 第 170 / 177 / 183 / 363 行声明 `android.hardware.ir-service.lineage`、`vendor.lineage.health-service.default`、`vendor.lineage.livedisplay-service.sysfs`、`vendor.lineage.touch-service.nubia_sm8650`。
- **官方建议**：SUSFS 隐藏。
- **ROM 方案**：
  1. **P1 低风险**：从产品里去掉 `framework_compatibility_matrix.lineage.xml`（需真机验证 VINTF 校验与开机）。
  2. **P2 中**：manifest 文件改名只能去掉路径中的 lineage，XML 内容仍是 `vendor.lineage.*`，检测器读内容时仍命中。
  3. **P3 彻底**：fork `hardware/lineage/interfaces` 到 `hardware/aurora/interfaces`，包名改 `vendor.aurora.*`，同步设备树 HAL 客户端 / 服务、sepolicy、矩阵。
- **难度 / 风险**：P1 低、P3 高（4 个 HAL + 消费端）。建议先做 P1，P3 单独立项。
- **验收**：`ls /product/etc/vintf /vendor/etc/vintf/manifest | grep -i lineage` 为空或只剩接口名；开机无 VINTF 报错；HAL 功能正常。

### 3.6 LineageOS detected (4)：hwservice contexts

- **实测**：`/vendor/etc/selinux/vendor_hwservice_contexts` 两条：
  - `lineage.hardware.radio::IRadio`
  - `lineage.hardware.radio.config::IRadioConfig`
- **根因**：`source/device/lineage/sepolicy/common/vendor/hwservice_contexts` 与 `hal_radio_*.te`；**本机 `/vendor/bin/hw` 没有 lineage radio backend 二进制，属死条目**。
- **官方建议**：同 LineageOS detection。
- **ROM 方案**：从 lineage common sepolicy 删除这两个 interface 的 contexts 与类型定义；确认没有其他模块注册该 hwservice 后即可完全消除本条，不影响功能。
- **难度 / 风险**：低—中（要确认无消费方）。
- **验收**：`grep -i lineage /vendor/etc/selinux/vendor_hwservice_contexts` 为空；开机无 AVC；检测器该项消失。

### 3.7 LineageOS detected (5)：PUI overlay

- **实测**：`/product/overlay/PuiSystemIcon_PUIThemedLineagesUSBAndroidIcons.apk` 与 `/data/resource-cache/product@overlay@...@idmap`。
- **根因**：`source/vendor/uwu/overlay/rro_packages/PUI` 下 5 个 `PUIThemedLineages*` overlay；`pui_system_icons.mk` 第 36–40 行无条件加入 `PRODUCT_PACKAGES`；`source/packages/apps/uwuSettingsExt/.../PuiSystemIconController.kt` 第 129–133 行硬编码这些包名。
- **官方建议**：无专门条目，属 ROM 特征。
- **ROM 方案**：
  - **P1 排除**：从 `pui_system_icons.mk` 删除 5 个包，并从 controller 列表删除；失去 PUI 的 Lineage 图标风格，影响小。
  - **P2 改名（推荐）**：模块名 `PuiSystemIcon_Aurora*`、包名 `com.android.PUIThemedAurora*`，同步 controller、overlay manifest 与 `Android.bp`；保留图标功能且去掉 lineage 字样。
- **难度 / 风险**：低（改名只涉及 5 个 overlay + 1 个列表）。
- **验收**：`ls /product/overlay | grep -i lineage` 为空；PUI 图标切换仍可用；检测器该项消失。

### 3.8 LineageOS detected (17)/(18)：Aperture

- **实测**：
  - `/product/etc/sysconfig/preinstalled-packages-org.lineageos.aperture.xml`
  - `/product/etc/sysconfig/initial-package-stopped-states-org.lineageos.aperture.xml`
- **根因**：`source/packages/apps/Aperture/app/Android.bp` 自带这两个 sysconfig 模块；包名 `org.lineageos.aperture`；`source/vendor/uwu/config/common.mk` 的 `PRODUCT_PACKAGES += Aperture`。
- **官方建议**：无专门条目，属 ROM 特征。
- **ROM 方案**：
  - **P1 cerro 快速验证（已采用）**：设备已有 NubiaCamera（`com.android.camera`），在 `aurora_cerro.mk` 设 `PRODUCT_NO_CAMERA := true`（该变量在 `vendor/uwu/config/common.mk` 仅用于跳过 Aperture，无其它副作用），已用 `get_build_var PRODUCT_PACKAGES` 确认 Aperture 不在列表中；代价是失去 AOSP 相机，cerro 用 NubiaCamera。
  - **P2 通用（推荐）**：fork Aperture，`applicationId` / `namespace` 改 `org.auroraos.aperture`，模块名、sysconfig 文件名、RRO 包名同步改；所有设备保留相机。工作量中等。
- **难度 / 风险**：P1 低；P2 中（gradle 命名空间 + bp + 资源引用 + RRO）。
- **验收**：`ls /product/etc/sysconfig | grep -i aperture` 无 lineage 字样；相机可启动、可拍照；检测器 17/18 消失。

### 3.9 截图之外的其余项（检测器总计 18，TWRP 不计）

| 项 | 官方建议 | 归属 |
|----|----------|------|
| Bootloader 解锁 / 启动状态异常 | 密钥模块（TS / TEESimulator-RS）把解锁状态对检测器隐藏，target 列表实时生效 | 模块层 |
| Boot Hash 不匹配 | 取正确 VerifiedBootHash，用 TS 插件写入 | 模块层 |
| Found ksu/免解设备 | 官方不提供方案；建议用正式 LKM 模式而非越狱模式 | 用户环境 |
| 检测SELinux Policy时发现可疑问题 | 升级 root 管理器并开启“隐藏 SELinux 修改”，或 SELinux hook KPM | 模块层 |
| Abnormal Environment(k) | 更新最新 CI 管理器 | 模块层 |
| 风险应用 `com.omarea.vtools`、`me.weishu.kernelsu` | HMA-OSS 黑名单 + FuseFixer | 模块层 |
| MT管理器 MT2 文件夹 | 改 MT2 路径或删除；或用 HMA 隐藏 | 用户环境 |
| 暂未公开的检测点 | 未知，等官方更新 | 未知 |
| `/sdcard/TWRP` | 用户明确不管 | — |

原则：这些不进 ROM，不预装模块，避免许可证与内核维护成本。

---

## 4. 实施步骤（建议顺序）

1. **P0-低成本**：ADB 门控、PUI overlay 改名、Aperture 处理（P1 或 P2）、矩阵移除试验。
2. **P0-内核**：haptics 补丁正式化 + `LOCALVERSION_AUTO=n`，重编 boot，`uname -r` 验证。
3. **P0-sepolicy**：先删 radio backend 死条目，再评估 `hal_lineage_*` → `hal_aurora_*` 改名。
4. **P1**：KSU prop 收敛（property_contexts + te + 脚本精简）。
5. **P2**：HideAppListUtils 移植（补丁组 + apply/test + toggles + 文档）。
6. **P3（可选）**：HAL 包名 fork；评估收益后再做。

每步都按 AGENTS：改动落在 `patches/`、`devices/`、`vendor/auroraos/`，不只手改 `source/`；重放脚本可重复执行；文档同步更新。

---

## 5. 验收与记录

- 每项改动后：`apply` 重放 → 编译 → 刷机 → 春秋检测复测 → 截图存档。
- 检测器版本记录：4.6.5；官方文档版本：4.6.2（2026-10-21）。
- 验收记录写到本文件 §6，不要把“源码接入”写成“真机通过”。
- 回归项：开机、相机、触感、充电、显示（livedisplay）、触摸（polling rate）、IR 遥控。

---

## 6. 风险与未决

1. **`ro.modversion` 与品牌契约**：ROM detected 可能无法在 ROM 层清除；删属性会违反 AGENTS，需用户决策是否接受该项残留。
2. **sepolicy 改名风险**：`hal_lineage_*` 引用多，改名遗漏会导致编译失败或 HAL 起不来；必须逐 HAL 验证。
3. **Aperture 取舍**：cerro 有 NubiaCamera，但其他机型不一定有；P2 fork 更通用。
4. **PUI overlay 改名**：`PuiSystemIconController.kt` 是 uwuSettingsExt 上游文件，改名要同步补丁，注意下次 `repo sync` 漂移。
5. **内核 `LOCALVERSION_AUTO=n`**：会失去 git hash 可追溯性，需在构建脚本记录实际 commit。
6. **HideAppList 语义**：是“名单内应用对三方不可见”，不是 HMA 的按调用方隐藏；文档和设置页文案必须说清，避免用户误解。
7. **许可证**：HMA-OSS AGPL-3.0；本项目不预装。FuseFixer / PathMask / DirtySepolicy 无许可证，只参考思路。

---

## 7. 改名 vs 隐藏：依赖面与维护成本

### 8.1 改 lineage 字段会连带改什么

分两个层级，爆炸半径完全不同。

**A. 只改 sepolicy 类型名（`hal_lineage_*` → `hal_aurora_*`）**

| 位置 | 规模（实测） |
|------|--------------|
| `device/lineage/sepolicy/common` | 19 个文件、71 处 `hal_lineage` |
| `device/nubia/sm8650-common/sepolicy/vendor` | 2 处（`hal_lineage_touch_default.te`、`file_contexts`） |
| 编译产物 | `vendor_sepolicy.cil`、`vendor_file_contexts` 自动跟随 |

- 不动 HAL 二进制、不动框架、不动 AIDL，功能不受影响。
- **但清不掉 ROM detected (a)**：`file_contexts` 里仍有 `/vendor/bin/hw/vendor\.lineage\.touch-service...` 这类路径，`.lineage` 仍会命中。要清必须连二进制路径一起改。
- 每次 `repo sync` 后需要重放改名补丁；上游新增类型/文件时要重新生成。

**B. 改 HAL 包名（`vendor.lineage.*` → `vendor.aurora.*`）**

| 位置 | 规模 |
|------|------|
| `hardware/lineage/interfaces` | 83 个 `package vendor.lineage...` 的 AIDL 文件；health / livedisplay / touch / ir 等 |
| HAL 服务实现 | health、livedisplay、touch、ir 四个服务（源码、`.rc`、`.xml`、Soong 模块名） |
| 设备树 | `sm8650-common/common.mk`、`touch/Android.bp`、`HighTouchPollingRate.h` 的 include、sepolicy、`file_contexts` |
| `frameworks/base` | `LineageHardwareManager`、`AIDLHelper`、`server/lineage/health/*`、SystemUI `PowerShareTile`、`Android.bp` 链接依赖 |
| VINTF | 4 个 device manifest + `compatibility_matrix.lineage.xml` |
| 其它 | `vendor/lineage/config`、Settings/LiveDisplay 消费端、Binder 服务名 |

- 这是对 Lineage HAL 栈的**永久 fork**。上游每个 HAL 版本升级都要手工合并。
- 注意：四个 HAL（ir / health / livedisplay / touch）都在本机运行，不能靠“删掉不用”绕过；`pm list features` 有 `android.hardware.consumerir`，IR 是真实功能。

**C. Aperture 改名**

- 涉及 `packages/apps/Aperture/app/build.gradle.kts` 的 `namespace` / `applicationId`、`Android.bp` 模块名与 sysconfig 文件名、`preinstalled-packages-*.xml` / `initial-package-stopped-states-*.xml` 内容、RRO `package`、`vendor.prop` 的 `vendor.camera.aux.packagelist`。
- Lineage 相机更新较频繁，fork 后每次同步都要合并改名。
- cerro 已有 NubiaCamera（`com.android.camera`），**不预装 Aperture** 是零 fork 的替代方案。

**D. PUI overlay 改名**

- 5 个 overlay 模块 + `pui_system_icons.mk` + `PuiSystemIconController.kt` 的包名列表；范围小，维护成本低。上游若新增 `*Lineage*` overlay，需要补进改名清单。

### 8.2 以后更新会不会反复适配

| 方案 | 上游同步成本 | 说明 |
|------|--------------|------|
| 只改 sepolicy 类型名 | 中 | 改名可脚本化（sed + 校验），但每次 lineage sepolicy 变动都要重新生成补丁；漏改会在编译期报错，容易发现 |
| 改 HAL 包名 | 高 | 83 个 AIDL + 4 个服务 + 框架消费端；HAL 版本升级、接口新增都要跟；属于长期债务 |
| Aperture 改名 | 高 | 相机更新频繁，合并冲突多 |
| Aperture 不预装（cerro） | 无 | 只是产品配置，不动上游 |
| PUI overlay 改名 | 低 | 小补丁；注意上游新增文件 |
| 删 dead radio backend contexts | 低 | 只删不用条目；上游若重新引入需再删 |

### 8.3 不 hook 检测应用、也让应用看不到的办法

| 方法 | 是否 hook 应用 | 是否 fork 上游 | 维护成本 | 风险 / 限制 |
|------|----------------|----------------|----------|-------------|
| 构建期不生成 / 改名 | 否 | 取决于改什么 | 低（Aperture 不预装、PUI 改名）/ 高（HAL 改名） | 功能取舍；HAL 改名是永久 fork |
| **内核路径隐藏（SUSFS `sus_path` / LKM PathMask）** | 否（内核层拦截，不注入应用） | 否 | 中（跟内核 / SUSFS 版本） | 需要内核支持；当前 cerro 内核未见 SUSFS，需评估 LKM 或重编内核；可对指定 uid 或全局隐藏 |
| SELinux / DAC 拒绝读取 | 否 | 否 | 低 | 文件仍可被 `ls` 看到；EACCES 本身可能是新信号；改错会破坏 system_server / overlay 加载；AVC 可能被检测 |
| 删除 device manifest / 矩阵 | 否 | 否 | 低 | **不可行**：框架用 `ServiceManager.waitForDeclaredService()`，删 manifest 会导致充电控制、LiveDisplay、触摸轮询率、IR 全部找不到 HAL |
| 移除整个 lineage HAL | 否 | 否 | 低 | 失去真实功能（IR 有 `consumerir` feature，不能删） |
| Mount namespace / 模块层隐藏 | 否（对应用） | 否 | 中 | 需要 root / Zygisk / 元模块，属用户环境，不是 ROM |

结论：

1. **能用“不生成”解决的，就不要用“隐藏”**：ADB、内核 `-dirty`、dead radio contexts、PUI overlay、Aperture（cerro 不预装）。
2. **HAL 包名改名不建议默认做**：83 个 AIDL + 4 个服务 + 框架消费端，永久 fork，收益只是让一个检测项变绿；除非以后要长期维护自己的 HAL 分支。
3. **若必须清掉 (3)/(a) 且不改上游**：优先评估内核路径隐藏（SUSFS / LKM PathMask），它不注入检测应用、不 fork ROM；需要先确认 cerro 内核能否加载/集成。
4. **SELinux/DAC 拒绝读取是下策**：文件名还在、EACCES 可能是新特征、易破坏系统读取。
5. 顺序建议：先做 release 构建 + 低成本项 → 复测 → 看还剩哪几项 → 再决定是否上内核隐藏或接受残留。

---

## 8. 实施记录（2026-12-08）

已落地（源码树已改，release 构建 `aurora-uwu-build-20261208-145227-757984` 进行中）：

| 项 | 改动 |
|----|------|
| ADB 默认关 | `aurora_cerro.mk` 对 `user` 变体写 `persist.sys.usb.config=mtp`、`persist.service.adb.enable=0` |
| 内核去 `-dirty` | `kernel/nubia/sm8650/arch/arm64/configs/oem/pineapple_diff.config` 加 `# CONFIG_LOCALVERSION_AUTO is not set`、`CONFIG_LOCALVERSION=""` |
| Lineage 矩阵 | `vendor/uwu/config/common.mk` 注释掉 `framework_compatibility_matrix.lineage.xml` |
| PUI overlay | 5 个 `PUIThemedLineages*` 改名 `PUIThemedAurora*`（模块、包名、目录、controller 列表），已无 `Lineages` 残留 |
| Radio backend contexts | `device/lineage/sepolicy/common/vendor/hwservice_contexts` 删除两条 `lineage.hardware.radio*`（本机无该 backend 二进制） |
| Aperture | `aurora_cerro.mk` 设 `PRODUCT_NO_CAMERA := true`；`get_build_var` 确认 Aperture 不在 `PRODUCT_PACKAGES` |
| KSU 属性 | 新增 `aurora_ksu_prop.te` + `property_contexts`，`sys./persist.sys./debug.aurora.ksu.*` 仅 init/shell/system/system_server/platform_app/aurora_ksu_grant 可读 |
| SELinux | 设备实测 `ksud feature list` 显示 `selinux_hide` 已启用；`aurora_ksu_grant.sh` 增加 SukiSU Nova `avc_spoof` 探测（存在才开） |
| HideAppList | `HideAppListUtils` + `Settings.Secure.HIDE_APPLIST` + `ComputerEngine` 过滤 + uwuSettingsExt 设置页，见 [20261208-hide-applist.md](20261208-hide-applist.md) |

复现：

```bash
python3 scripts/apply-uwu-aurora-env-hide.py apply
python3 scripts/apply-uwu-hide-applist.py apply
bash scripts/apply-aurora-ksu-grant.sh
```

### 8.1 旧构建上的复测（2026-12-08 22:45）

- 触发 KSU 晚加载后，`ksud feature list` 显示 `selinux_hide` **ENABLED**，`dmesg` 有 `selinux_hide: set to 1`，`feature check` 返回 `supported`。
- 同一旧构建上春秋复测仍报 19 项（含 `异常进程` 新增项），说明仅靠 `selinux_hide` 不能消掉全部 SELinux/AVC 相关条目；`avc_spoof`（SukiSU Nova）才覆盖 AVC 审计泄漏。本轮已在授权脚本中加入“存在才开”的探测。
- `LineageOS deyected (5)` 仍出现，因为 PUI 改名尚未刷入；release 构建后再复测。

### 8.0 构建状态

截至 2026-12-08 23:29（第 5 个 goal 轮次）：`aurora-mio-release-20261208-231902` 仍在编译，进度约 `8965/129265`（6%），20 并行，无编译错误；产物尚未生成。单轮 goal 间隔约 1 分钟，构建预计还需约 2 小时，无法在剩余轮次内完成刷机与春秋复测。构建由 systemd 继续运行。

### 8.0.1 2026-12-09 00:33 构建失败与修复

- 首次 full OTA 在 50% 失败：`system_ext_sepolicy.cil` 的 neverallow。
- 原因 1（本轮引入）：`aurora_ksu_prop.te` 用裸 `property_type`，触发 `system/sepolicy/private/property.te` 的 `file` / `property_service` neverallow。已改为 `system_internal_prop(aurora_ksu_prop)`。
- 原因 2（既有债务）：`vendor/aurora-proxy/.../aurora_proxy_daemon.te` 对 `fs_bpf_netd_shared` 的访问未豁免；旧 patch 只改了 `bpfloader.te`，17.0.184 的 neverallow 实际在 `network_stack.te:125-126`。已补上 `-aurora_proxy_daemon` 豁免，并把 hunk 追加到 `patches/aurora/proxy-bpf-policy/sepolicy.patch`。
- 单独编译 `system_ext_sepolicy.cil` 已通过（35s，`build completed successfully`）。
- 之后重新启动 OTA：`aurora-mio-release2-003325`（`mio --plain -j20 otapackage`），从已编译的 6.5 万步继续。



### 8.0.2 2026-12-09 02:56 release OTA 构建成功

- 单元：`aurora-mio-release3-023115`（`mio --plain -j20 otapackage`，`aurora_cerro-cp2a-user`），`#### build completed successfully (25m09s) ####`。
- 产物：`source/out/target/product/cerro/aurora_cerro-ota.zip`，4.6 GB（4,887,232,174 B），`signed by SignApk`，含 `payload.bin` / `care_map.pb` / `otacert`。
- SHA-256：`62b5497bb3b2f3690526b11de600207c6e723419ec8348f8633ce8cfda757214`。
- 为让 OTA 通过 VINTF 校验，恢复了 `framework_compatibility_matrix.lineage.xml`（Lineage HAL manifest 仍在，属已接受的 HAL 残留）。
