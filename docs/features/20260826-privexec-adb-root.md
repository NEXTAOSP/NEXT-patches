# 隐藏授权器 + user ADB root + 拆 KSU

| 项 | 内容 |
|------|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-26 |
| 开关 | `AURORA_SUKISU_ROOT=0`、`AURORA_ADB_ROOT=1`、`AURORA_PRIVEXEC=1`、`AURORA_SPOOF_DEV_SETTINGS=1` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- **设置 → 系统 → 安装与调试**：风险说明、**允许 ADB root（默认开）**、**授权器 root（默认开）**、**应用授权**、打开应用时暂停。勾选应用走 Power Hub「隐藏应用列表」同款页面。两个开关互相独立：ADB 只写 `persist.sys.adb.root_ok`（**不写 `service.adb.root`**）；授权器只写 `persist.sys.privexec.root_ok`。ADB 开着只表示电脑 **可以** `adb root`；开机 `adbd` 仍是 uid 2000。`adb root` 后仍是 `u:r:adbd:s0` uid 0。关 ADB root **不会**改授权器 uid。
- 开机解锁后，安装授权器（`org.auroraos.privexec`）按授权器 root 开关启动：**开** = `aurora_privexec_root`（uid 0 + `u:r:shell:s0`，对齐 `adb root` 后的 `adb shell`，**不是** Magisk `su`）；**关** = `aurora_privexec`（uid 2000）。**仅** `sys.boot_completed=1` 之后。授权应用里 `Shizuku.getUid()` 随开关为 0 或 2000。**默认授权**预装 InstallerX（`com.rosan.installer.x.revived`）；其它应用未勾选则收不到 binder。
- USB 调试默认打开；本机 `~/.android/adbkey.pub` 预置为 `/product/etc/security/adb_keys` 并拷进 `/data/misc/adb/adb_keys`（user 构建会丢掉 `PRODUCT_ADB_KEYS`）。其它电脑仍走 `ro.adb.secure=1` 授权弹窗。
- 不预装官方 `moe.shizuku.privileged.api`。用户自己装了官方 Shizuku 会抢 binder，授权器表现为「又炸了」——卸掉官方包。`sendBinder` 在授权列表不变时最多重试 120 次（约 10 分钟），避免开机后客户端还没起来就停推。

不做什么：不把系统编成 userdebug；不给应用 Magisk/`su` 二进制；不把 `persist.sys.adb.root_ok` / `persist.sys.privexec.root_ok` 写进 `build.prop`。授权器即便 uid 0 也是 shell 域，不是 Superuser 管理器。默认开由 Settings `aurora_adb_root_ok` / `aurora_privexec_root_ok` + 开机 init/`SystemUI` 写 persist。`custom_rom_hide` 会对三方进程清空 `service.adb.root` / `persist.sys.adb.root_ok` / `persist.sys.privexec.root_ok`，并从 CIL / `/sys/fs/selinux/policy` 视图抹掉 `adbroot` 字符串。Voltage/Lineage 的 `type adbroot` 在编译期从 sepolicy 剥掉。

## 2. 为什么做成补丁

`source/` 可被 repo sync 覆盖。内核 KSU 片段、adbd、SettingsProvider、SystemUI、产品 mk 都必须能从 `vendor/auroraos` 重放。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| ReSukiSU unapply | `scripts/apply-aurora-sukisu.sh`（开关 0 时拆内核） |
| adbd | `vendor/auroraos/adb/patches/patch_adbd_user_root.py` |
| Settings 伪装 | `vendor/auroraos/settings/patches/patch_settingsprovider_spoof_dev.py` |
| 授权器 app / init | `vendor/auroraos/privexec/` |
| InstallerX 构建 | `scripts/build-aurora-installerx.sh` → `vendor/auroraos/privexec/prebuilt/InstallerX.apk` |
| apply | `scripts/apply-aurora-adb-root.sh`、`apply-aurora-spoof-dev-settings.sh`、`apply-aurora-privexec.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` |

干净树：

```bash
bash scripts/apply-all.sh
# InstallerX APK（需 JDK 17 + toolchain 25；源码默认 $HOME/src/InstallerX-Revived，GPL-3）
bash scripts/build-aurora-installerx.sh
bash scripts/apply-aurora-privexec.sh   # 把 APK 预装为 InstallerXRevived
```

幂等：MARKER `AuroraOS: user adb root` / `AuroraOS: spoof dev settings` / `AuroraOS: privexec stealth`。

## 4. AOSP 落点

| 路径 | 改动 | 说明 |
|------|------|------|
| `packages/modules/adb/daemon/{main,restart_service}.cpp`、`sockets.cpp` | python | **仅系统 adbd**：persist 放行 `adb root`、user 也 `exit_on_close`、仅 `service.adb.root=1` 不 drop、setcon 失败留 adbd uid 0。groups 加 `AID_SYSTEM` 以打开 QCOM ffs。不拆 USB、不加 `adbd→su` |
| `vendor/auroraos/product/aurora_adb.rc` | 拷贝 | 默认 USB 调试。不要 `sys.usb.config=none`（gadget HAL 会拼成 none,adb） |
| `bootable/recovery/{recovery_main,install/adb_install}.cpp` | python | USB 等待 10s；失败不向 recovery 屏幕打 ERROR |
| `frameworks/base/packages/SettingsProvider/.../SettingsProvider.java` | python | 三方 uid 读 adb/dev 为 0 |
| `packages/apps/AuroraPrivexec/` | 拷贝 Soong app | 包名 `org.auroraos.privexec` |
| `packages/apps/Settings` | 片段 + dashboard | 安装与调试页（ADB root / 授权器 root 默认开 + 授权/暂停入口） |
| `device/{voltage,lineage}/sepolicy/common/private` | python | 剥掉 `adbroot` 域（Native Test `ADB_ROOT_CONTEXT`） |
| `bionic/libc/bionic/custom_rom_hide.cpp` | python | 三方读 sepolicy / policy blob 时抹 `adbroot` |
| `AuroraPrivexecAppPickerSettings.kt` | 拷贝 | 勾选页复用 `hide_applist_layout` / `hide_applist_list_item` |
| `SystemUI/.../CentralSurfacesImpl.java` | python | 前台暂停监听 |
| `device/nubia/sm8650-common/BoardConfigCommon.mk` | unapply | 去掉 `auroraos_sukisu.config` |
| `kernel/.../drivers` | unapply | 去掉 kernelsu symlink |

## 5. 实现要点

- 授权器进程名 `aurora_privexec`。两条 init 服务共用 `aurora_privexec.sh`：`aurora_privexec` 是 `user shell`；`aurora_privexec_root` 是 `user root` + `group root inet shell`，**都** `seclabel u:r:shell:s0`。`persist.sys.privexec.root_ok` 在 1/0 之间切换时 stop 另一条再 start。**只在 `sys.boot_completed=1` 且 pause=0 时启动**。禁止 `post-fs-data` / `ce_available` 里 `setprop persist.sys.privexec.pause 0` 间接触发：Java 入口是 `ActivityThread.systemMain()`，和 Zygote/`system_server` 抢跑会 abort。Voltage 有 `init.svc_debug.no_fatal.zygote=true`，Zygote 挂了只会卡开机动画、屏幕不暗。
- **预装 InstallerX 不得声明 `ACTION_INSTALL_PACKAGE`。** PMS `getRequiredInstallerLPr()` 要求系统里只有一个 installer；和 `com.android.packageinstaller` 并存会直接 FATAL。补丁：`vendor/auroraos/privexec/patches/patch_installerx_not_system_installer.py`。
- **系统包管理器与 Shizuku 并存。** 预装进 `/system/app` 会显示「系统包管理器」（`Authorizer.None`），这是上游按 `FLAG_SYSTEM` 的行为，可以留下。Shizuku 走 `org.auroraos.privexec`：必须用 `getContentProviderExternal` 把 binder 推到客户端 `{pkg}.shizuku`，不能 `ContentResolver.call`（shell 没有 `INTERACT_ACROSS_USERS_FULL`）。`addUserService` 要 `app_process` 拉起客户端 UserService。
- sepolicy 在 `device/.../sepolicy/private`（编进 **system_ext** CIL）。starter 标 `shell_exec`。不要 allow `system_ext_file`（plat-only），也不要 allow `app_data_file`（`shell` 是 `mlstrustedsubject`，secilc neverallow）。plat 已允许 `app_process`。
- Shizuku AIDL 仍用 `moe.shizuku.server` 事务码，便于 InstallerX 的 Shizuku 客户端；**应用包名**是 `org.auroraos.privexec`。
- **预授权包名**：不整表预授权。**仅** `com.rosan.installer.x.revived`（InstallerX）在 `aurora_privexec_granted` 未写入时默认授权：`aurora_privexec.sh` 开机 seed；`PrivexecService.parseGrantedRaw` 对 unset/`null` 同样回落这个包。用户在「应用授权」里取消后写入 `[]`，不再 seed。包名保持上游 `applicationId`，方便用户自己覆盖更新。`aurora_privexec_allow.txt` 仍不读。
- **privexec 禁止 `Settings.Secure.getString()`。** 即便改成 uid 0，调用包名仍是 `android`，历史上 uid 2000 会 `SecurityException` 并把 oneshot 打死。读名单走 `/system/bin/settings get --user 0 secure aurora_privexec_granted`，并每 5s 轮询（ContentObserver 同样会失败）。
- `AURORA_ADB_ROOT`：对齐 AOSP **userdebug 顺序**（开机 shell → `adb root` exit → init 重拉），不翻 `ro.debuggable`/`ro.adb.secure`，不加 `allow adbd su`、不编整份 userdebug `su.te`。cerro gadget HAL（`configfs=2`）不要 `sys.usb.config=none`（会变成 `none,adb`）。QCOM ffs 是 uid=2000 gid=1000 0660；user 上 adbd 没有 `dac_override`，keep-root 必须带 `AID_SYSTEM` 才能开 ep0。开机 persist 不写 `service.adb.root`。setcon `su` 失败留 `u:r:adbd:s0` uid 0。隐藏：persist 不进 build.prop、libc 对三方 spoof、编译期剥 `type adbroot`。
- **不能再少的 adbd 四处**（都包在 `!__ANDROID_RECOVERY__`）：① `restart_service` 放行 persist；② `sockets` `exit_on_close`；③ **仅** `service.adb.root=1` 时不 drop uid；④ setcon 失败不 FATAL。不要改 `ro.debuggable`/`ro.adb.secure`。
- Native Test `otherRiskCodes=[ADB_ROOT_CONTEXT]` 主要来自 Voltage/Lineage 编进策略的 **`type adbroot`**，不是这个 persist。sepolicy 仍要剥掉；libc 再抹字符串。
- 授权器 root 开关：SystemUI 写 persist，init stop/start 对应服务；5 秒 `sys.aurora.privexec.kick` 只 start 当前模式（已在跑则 no-op）。**不要**在 ADB root 开关上 kick。暂停列表仍会停**两条**服务。
- 暂停：`persist.sys.privexec.pause=1` 停服务，并关掉 `adb_enabled`。不要在暂停路径里 `setprop service.adb.root`。
- ADB root 属性名用 `persist.sys.adb.root_ok`，默认由开关/init 写成 1；不要编进 `build.prop`。
- `getBinder` / `getVersion` / `newProcess` 等对未授权 uid 拒绝；未授权应用不应看到 Shizuku 在跑。
- Settings 页 `PlasmaInstallDebugFragment` 必须实现 `getMetricsCategory()`（`VIEW_UNKNOWN`）。
- InstallerX 包名保持上游 **`com.rosan.installer.x.revived`**（不要改 `APP_ID`，否则用户无法覆盖更新）。系统 Shizuku **默认授权** 该包；其它应用仍须在「应用授权」里勾选。不要整表预授权。
- InstallerX 安装确认页：新装且 APK 声明 `INTERNET` 时显示 Voltage 同款 **Allow Network permission** 勾选（默认开）。取消则 `SessionParams.setPermissionState(INTERNET, DENIED)`。补丁：`patch_installerx_internet_permission.py`。

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`
2. adbd / SettingsProvider 锚点漂移时改对应 python
3. 失败记入 `docs/TROUBLESHOOTING.md`

## 7. 验证

- `getprop ro.build.type` = user，`ro.debuggable` = 0
- BoardConfig 无 `auroraos_sukisu.config`
- 授权器 root 开：`init.svc.aurora_privexec_root=running`，`ps` 里 `aurora_privexec` uid 0；关：`init.svc.aurora_privexec=running`，uid 2000。关 ADB root 时授权器 uid 不变
- 设置 → 系统 → 安装与调试：「允许 ADB root」与「授权器 root」默认都开；两个开关互不影响
- 编译出的 sepolicy / `system_ext_sepolicy.cil` 不含 `adbroot` 类型；Native Test 不应再报 `ADB_ROOT_CONTEXT`（须刷含该补丁的 zip）
- `pm path moe.shizuku.privileged.api` 为空
- 未授权电脑 USB 调试弹窗；拒绝后 unauthorized
- 暂停列表应用打开可选暂停；退出后恢复
- 开机 `adb shell id` 为 uid 2000；开关开着时 `adb root && adb shell id` 为 uid 0，USB 仍在；关开关 `adb root` 应回 production 拒绝

## 8. 搜索关键词

`AuroraOS: user adb root`、`AuroraOS: spoof dev settings`、`AuroraOS: privexec stealth`、`AuroraOS: stripped adbroot`、`AuroraOS: hide adbroot policy`、`org.auroraos.privexec`、`persist.sys.adb.root_ok`、`persist.sys.privexec.root_ok`、`aurora_privexec_root`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-08-26 拆 KSU / user adb root / 隐藏授权器
- `docs/features/20260822-sukisu-builtin-root.md`：原内置 Root（已停用）