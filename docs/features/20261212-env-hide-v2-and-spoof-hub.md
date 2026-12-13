# AuroraAOSP 环境加固 v2 与统一伪装中心（VoltageOS 对齐 + 防游戏封号架构）

日期：2026-12-12  
关联分支：
- `AuroraAOSP/aurora-patches` @ `feat/env-hide-v2-and-spoof-hub`
- `AuroraAOSP/platform_manifests` @ `feat/env-hide-v2`
- `AuroraAOSP/platform_vendor_uwu` @ `feat/env-hide-v2`
- `AuroraAOSP/platform_frameworks_base` @ `feat/env-hide-v2`
- `AuroraAOSP/platform_packages_apps_uwuSettingsExt` @ `feat/env-hide-v2`
- `AuroraAOSP/platform_system_sepolicy` @ `feat/env-hide-v2`

## 1. 目标与已落地改动

1. **移除 CatShare**：
   - 从 `platform_manifests/snippets/uwu.xml` 和 `platform_vendor_uwu/config/common.mk` 剔除 `CatShare`，并在 `apply-aurora-env-hardening.py verify-out` 阶段做产物零残留校验。
2. **清除 `user` / `userdebug` 构建的 `adb_root` 与 SELinux `adbroot`**：
   - 对齐 VoltageOS `ab2d382c`：`vendor/uwu/config/extra_tools.mk` 严格限定 `adb_root` 仅在 `eng` 构建生效；`apply-aurora-adb-root.sh` 在 `user` 构建默认跳过（仅显式 `AURORA_FORCE_USER_ADB_ROOT=1` 才注入）；`apply-aurora-env-hardening.py` 将 `adbroot.te` / `adbd.te` / `file_contexts` / `system_server.te` 移入 `eng` 专用 `adbroot_debug/`。
3. **收紧自定义属性与清理残留**：
   - `ro.aurora.*`、`ro.uwu.*`、`ro.modversion` 从全局可读 `build_prop` 收紧为 `system_internal_prop(aurora_version_prop)`（`vendor/uwu/sepolicy/private/`）。
   - 删除 `vendor/uwu/sepolicy/private/seapp_contexts` 中的 `org.evolution.updater` 残留。
   - 对齐 VoltageOS `bea49260`，在 `vendor/uwu/build/envsetup.sh` 规范 `BUILD_USERNAME=android-build` 与 12 位小写 hex `BUILD_HOSTNAME`。
   - 生成 `0002-system-sepolicy-drop-user-permissive-ksu.patch`（并已推送 `compat_cil.go` 到 `platform_system_sepolicy@feat/env-hide-v2`），消除 `user` 构建上的 `permissive_domains_on_user_builds: ["aurora_ksu_grant"]` 豁免。
4. **VoltageOS 17 级 Bionic `custom_rom_hide` 升级（按进程 Zygote 位掩码 + 防王者荣耀封号）**：
   - Bionic 实现：`patches/uwu/env-hide-v2/aurora_env_hide.{h,cpp}`（已修复 `<sys/types.h>` 头文件依赖，并改为标准 C++20 `std::atomic`）。
   - Zygote 全链路接线：`patches/uwu/env-hide-v2/0001-frameworks-base-zygote-env-hide-wiring.patch`（`SystemServer` 启动 `EnvHidePolicyService` → `ProcessList` 仅在 `mask != 0` 时通过 `extraArgs` 传递 `aurora-env-hide-mask=<N>` → `Zygote.setAppProcessName` 剥离参数并调用 `nativeSetEnvHideMask` → `com_android_internal_os_Zygote.cpp` 使用 `dlsym(RTLD_DEFAULT, "aurora_env_hide_set_mask")` 安全调用）。
   - 默认位掩码为 `0`（100% 透传，零 Hook、零 memfd），白名单模式下未勾选的游戏（如 `com.tencent.tmgp.sgame`）与纯原生 AOSP 完全一致。
   - 6 项独立开关：`cmdline`、`selinux/vintf`、`rro/maps`、`faccessat ENOENT`、`props`、以及**默认关闭的 `mounts/statfs`（分区表/挂载隐藏）**。
5. **VoltageOS 机型伪装移植 + 统一「环境隐藏与伪装」设置中心**：
   - `platform_frameworks_base`：`PropImitationHooks.java` 接入 `AuroraAppSpoofHelper`（支持 `photos_spoof`、`netflix_spoof` 与逐应用 Build 伪装）。
   - `platform_packages_apps_uwuSettingsExt`：新增 `AuroraEnvHideConfig.kt`、`AuroraAppSpoofConfig.kt`、`AuroraSpoofHubActivity.kt`，扩展 `AppSelectionActivity.kt` 支持 `SELECTION_MODE_AURORA_ENV_HIDE`（变更自动 `forceStopPackage`），并在 `AndroidManifest.xml` 与 `SettingsExtActivity.kt` 接入主入口。

## 2. 本地 Host 预演验证结果（已完成）

在宿主机运行 `python3 scripts/test-aurora-env-v2-dryrun.py` 全部通过：
- `[PASS] patcher check/apply/idempotency + verify-out dirty/clean`
- `[PASS] aurora_env_hide.cpp host C++ compile + unit tests`（`g++ -std=c++20` 编译通过；验证默认 `mask == 0` 零接触透传、默认安全掩码下 `AURORA_HIDE_MOUNTS_STATFS` 关闭、`ro.aurora.*`/`ro.uwu.*` 属性隐藏与重置回 `0` 恢复透传）
- `[PASS] Kotlin/Java/C++ bitmask & schema consistency`
- `git apply --check -R` 验证 `0001-frameworks-base-zygote-env-hide-wiring.patch` 与 `0002-system-sepolicy-drop-user-permissive-ksu.patch` 均干净无冲突。

## 3. 本机应用与编译步骤

```bash
cd /data/AuroraAOSP
# 1. 拉取 feat/env-hide-v2-and-spoof-hub
git clone --depth=1 -b feat/env-hide-v2-and-spoof-hub \
  https://github.com/AuroraAOSP/aurora-patches.git /tmp/aurora-patches-env

# 2. 先 dry-run 预演检查（不改文件）
python3 /tmp/aurora-patches-env/scripts/apply-aurora-env-hardening.py check --source /data/AuroraAOSP/source

# 3. 正式应用全部补丁（CatShare 删除 + adb_root/SELinux 隔离 + property_contexts + envsetup + frameworks/base & sepolicy 补丁 + bionic 放置）
python3 /tmp/aurora-patches-env/scripts/apply-aurora-env-hardening.py apply --source /data/AuroraAOSP/source

# 4. 编译 sepolicy / adbd / services / framework / uwuSettingsExt 并跑产物静态门禁
cd /data/AuroraAOSP/source && source build/envsetup.sh && lunch aurora_cerro-cp2a-user
build/soong/bin/mio --plain -j10 sepolicy adbd services framework uwuSettingsExt
bash /tmp/aurora-patches-env/scripts/verify-aurora-env-v2.sh out
```

## 4. 待真机验收项（刷机后由开发者实测）

- `user` 包刷入后运行 `bash /tmp/aurora-patches-env/scripts/verify-aurora-env-v2.sh device` 确认 `adbroot`、`CatShare`、`build_prop` 均零残留。
- 白名单仅勾选支付宝（保持 `mounts/statfs` 关闭），冷启验证支付宝实人/转账与王者荣耀（`com.tencent.tmgp.sgame`）正常对局无异常。
- 若启用 `0002-system-sepolicy-drop-user-permissive-ksu.patch`，刷入后检查 `dmesg | grep avc` 确认无内核授权回归。
