# 隐藏授权器 + user ADB root + 拆 KSU

| 项 | 内容 |
|------|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-26 |
| 开关 | `PLASMA_SUKISU_ROOT=0`、`PLASMA_ADB_ROOT=1`、`PLASMA_PRIVEXEC=1`、`PLASMA_SPOOF_DEV_SETTINGS=1` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- **设置 → 系统 → 安装与调试**：风险说明（银行/游戏可能判不安全）、允许 ADB root、按应用暂停列表。
- 开机解锁后，安装授权器（`org.plasmaos.privexec`）以 **shell** 自动启动，预授权 InstallerX。不需要 WiFi / 电脑 / 无线调试。
- USB 调试仍要用户打开；未授权电脑弹出系统 USB 调试确认（`ro.adb.secure=1`）。
- 不预装官方 `moe.shizuku.privileged.api`。

不做什么：不把系统编成 userdebug；不给应用 `su`；不 hook native `getprop`。

## 2. 为什么做成补丁

`source/` 可被 repo sync 覆盖。内核 KSU 片段、adbd、SettingsProvider、SystemUI、产品 mk 都必须能从 `vendor/plasmaos` 重放。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| ReSukiSU unapply | `scripts/apply-plasma-sukisu.sh`（开关 0 时拆内核） |
| adbd | `vendor/plasmaos/adb/patches/patch_adbd_user_root.py` |
| Settings 伪装 | `vendor/plasmaos/settings/patches/patch_settingsprovider_spoof_dev.py` |
| 授权器 app / init | `vendor/plasmaos/privexec/` |
| InstallerX 构建 | `scripts/build-plasma-installerx.sh` → `vendor/plasmaos/privexec/prebuilt/InstallerX.apk` |
| apply | `scripts/apply-plasma-adb-root.sh`、`apply-plasma-spoof-dev-settings.sh`、`apply-plasma-privexec.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` |

干净树：

```bash
bash scripts/apply-all.sh
# InstallerX APK（需 JDK 17 + toolchain 25；源码默认 $HOME/src/InstallerX-Revived，GPL-3）
bash scripts/build-plasma-installerx.sh
bash scripts/apply-plasma-privexec.sh   # 把 APK 预装为 InstallerXRevived
```

幂等：MARKER `PlasmaOS: user adb root` / `PlasmaOS: spoof dev settings` / `PlasmaOS: privexec stealth`。

## 4. AOSP 落点

| 路径 | 改动 | 说明 |
|------|------|------|
| `packages/modules/adb/daemon/{main,restart_service}.cpp` | python | `persist.sys.adb.root_ok` 时允许 adb root |
| `frameworks/base/packages/SettingsProvider/.../SettingsProvider.java` | python | 三方 uid 读 adb/dev 为 0 |
| `packages/apps/PlasmaPrivexec/` | 拷贝 Soong app | 包名 `org.plasmaos.privexec` |
| `packages/apps/Settings` | 片段 + dashboard | 安装与调试页 |
| `SystemUI/.../CentralSurfacesImpl.java` | python | 前台暂停监听 |
| `device/nubia/sm8650-common/BoardConfigCommon.mk` | unapply | 去掉 `plasmaos_sukisu.config` |
| `kernel/.../drivers` | unapply | 去掉 kernelsu symlink |

## 5. 实现要点

- 授权器进程名 `plasma_privexec`，init `user shell` + `seclabel u:r:shell:s0`。
- Shizuku AIDL 仍用 `moe.shizuku.server` 事务码，便于 InstallerX 的 Shizuku 客户端；**应用包名**是 `org.plasmaos.privexec`。
- 预授权包名：`com.rosan.installer.x.revived` 等，见 `plasma_privexec_allow.txt`。
- 暂停：`persist.sys.privexec.pause=1` 停服务，并关掉 `adb_enabled`。
- ADB root 属性名用 `persist.sys.adb.root_ok`（避免 `persist.plasma.adb_root` 当广告牌）。

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`
2. adbd / SettingsProvider 锚点漂移时改对应 python
3. 失败记入 `docs/TROUBLESHOOTING.md`

## 7. 验证

- `getprop ro.build.type` = user，`ro.debuggable` = 0
- BoardConfig 无 `plasmaos_sukisu.config`
- 解锁后 InstallerX（预装版）能装本地 APK
- `pm path moe.shizuku.privileged.api` 为空
- 未授权电脑 USB 调试弹窗；拒绝后 unauthorized
- 暂停列表应用打开可选暂停；退出后恢复

## 8. 搜索关键词

`PlasmaOS: user adb root`、`PlasmaOS: spoof dev settings`、`PlasmaOS: privexec stealth`、`org.plasmaos.privexec`、`persist.sys.adb.root_ok`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-08-26 拆 KSU / user adb root / 隐藏授权器
- `docs/features/20260822-sukisu-builtin-root.md`：原内置 Root（已停用）