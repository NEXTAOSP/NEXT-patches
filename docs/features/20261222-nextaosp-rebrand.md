# NEXTAOSP 品牌改名设计方案（VoltageOS 6.4 / Android 17 基线）

- **日期**：2026-12-22
- **状态**：源码改动已落地并导出可重放补丁（静态校验通过；全量构建与真机待验收）
- **目标**：在通用 ROM 源码层（`source-voltageos/`）将品牌名从 **VoltageOS** 切换为 **NEXTAOSP**，确保任何机型或后续拉取源码的开发者都能直接构建和使用 `nextaosp_*` 产品目标，同时保持极简改动范围。

## 一、范围与原则

1. **只改对用户观感与产品身份有直接影响的部分**：
   - 构建目标前缀（`nextaosp_*`，兼容原 `voltage_*`）、Soong Banner、OTA / Fastboot 产物命名与完成横幅。
   - ROM 版本属性（`ro.nextaosp.*`、`org.nextaosp.version`、`ro.modversion=NEXTAOSP-...`）。
   - Settings 关于本机/固件信息中展示的 `"NEXTAOSP version"` 与属性读取。
   - Updater 中用户可见的 `"NEXTAOSP"` 文案（含全量 54 个语言目录）与导出目录名 `"NEXTAOSP updates/"`。
2. **明确不改**：
   - 设备真实硬件身份、型号与出厂指纹（`nubia`/`cerro`/`NX721J`、`OnePlus`/`waffle`/`CPH2573` 等）。
   - Play Integrity / Keybox / PIF 等 Spoof 逻辑与拉取源。
   - Powerhub（按要求暂不改动）。
   - 开机动画与 Settings Logo（后续单独替换）。
   - 对用户无感知的内部目录、包名、Soong namespace、`download_path`（`/data/voltage_updates/` 保留以兼容脏刷 OTA 缓存）。

## 二、改动清单

| 仓库 | 文件 | 改动说明 |
| --- | --- | --- |
| `build/make` | `envsetup.sh` | `_lunch_meat` 同时识别 `^nextaosp_` 与 `^voltage_` 前缀，确保 `VOLTAGE_BUILD` 正确导出，避免跳过 `BoardConfigVoltage.mk`、`sepolicy` 和 `backuptool`。 |
| `build/soong` | `ui/build/dumpvars.go` | `BannerVars` 中将 `VOLTAGE_*` 替换为/新增 `NEXTAOSP_VERSION`、`NEXTAOSP_BUILD_TYPE`、`NEXTAOSP_MAINTAINER_GPG_KEY`、`NEXTAOSP_MAINTAINER_GPG_UID`。 |
| `vendor/voltage` | `config/version.mk` | 定义 `NEXTAOSP_*` 规范变量（保留内部 `VOLTAGE_*` 别名供上游 Makefile 复用）；`TARGET_PRODUCT_SHORT` 同时去掉 `nextaosp_` 和 `voltage_` 前缀；发射 `ro.nextaosp.*`、`org.nextaosp.version`、`ro.modversion=NEXTAOSP-...`（不再向属性表写入旧 `ro.voltage.*` 品牌名）。 |
| `vendor/voltage` | `build/tasks/bacon.mk` | OTA / Fastboot 包名改为 `nextaosp-$(NEXTAOSP_VERSION_STEM)-...zip`；完成横幅改为 `NEXTAOSP Build Complete`；读取 `ro.nextaosp.build.date`。 |
| `vendor/voltage` | `build/envsetup.sh` | `breakfast` 默认 `nextaosp_$target-$aosp_target_release-$variant`；`eat` / `installboot` / `installrecovery` / `dopush` 兼容 `nextaosp-*.zip` / `ro.nextaosp.device` 与原 `voltage` 属性。 |
| `vendor/voltage` | `build/soong/bin/hmm` | 提示文案改为 `Additional NEXTAOSP functions:`。 |
| `device/nubia/cerro` | `nextaosp_cerro.mk`, `AndroidProducts.mk` | 新增 `nextaosp_cerro.mk` 并注册，保留 `voltage_cerro.mk` 兼容。 |
| `device/oneplus/waffle` | `nextaosp_waffle.mk`, `AndroidProducts.mk` | 新增 `nextaosp_waffle.mk` 并注册，保留 `voltage_waffle.mk` 兼容。 |
| `packages/apps/Settings` | `res/values/voltage_strings.xml` | `voltage_version` → `"NEXTAOSP version"`。 |
| `packages/apps/Settings` | `VoltageVersionPreference.kt`、`VoltageMaintainerPreference.kt`、`HomepageToastManager.java` | 属性读取改为优先 `org.nextaosp.version` / `ro.nextaosp.*`，为空时回退 `org.voltage.*` / `org.voltage.version`。 |
| `packages/apps/Updater` | `Constants.java`、`BuildInfoUtils.java`、`Utils.java`、`UpdateView.kt` | 优先读取 `org.nextaosp.version` 与 `ro.nextaosp.device`，为空时回退旧属性。 |
| `packages/apps/Updater` | `app/src/main/res/values*/strings.xml` | 54 个语言文件中用户可见的 `VoltageOS` 统一替换为 `NEXTAOSP`（保留 `download_path` 与上游仓库 URL）。 |

## 三、SELinux 校验

- `device/voltage/sepolicy/common/private/property_contexts` 已包含：
  - `ro.nextaosp.  u:object_r:custom_version_prop:s0`
  - `ro.modversion   u:object_r:custom_version_prop:s0`
- 保留原 `ro.voltage.*` 上下文，避免旧查询触发 SELinux denial。

## 四、可重放与验证

- 全部改动导出为补丁保存在 `patches/nextaosp/branding/` 下（附 `series.json`）。
- 静态验证：`build/make` + `vendor/voltage` 产品配置解析（`lunch nextaosp_waffle-...` / `get_build_var` 检查 `NEXTAOSP_VERSION`、`TARGET_PRODUCT`、`PRODUCT_NAME` 及属性输出）、`grep` 校验无遗漏。
- 真机验证与全量构建留待后续按需触发。
