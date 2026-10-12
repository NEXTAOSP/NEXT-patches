# 开机选 zip，uncrypt 后重启 recovery 刷入

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-30 |
| 开关 | `AURORA_LOCAL_FLASH=1` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- **设置 → 系统 → 从存储刷入 zip**：解锁后选 ROM / GApps / 其它 recovery zip，拷到 `/data/ota_package/aurora_pending.zip`，跑 AOSP `uncrypt`，再重启进 recovery 安装。
- AuroraAOSP Plus 里同样入口。
- 系统更新应用从 `/data/voltage_updates/` 装包时也会先 `processPackage` 再 `installPackage(..., true)`，避免打开 `persist.sys.recovery_update` 后官方更新卡死。
- 不做什么：不在 recovery 里解密整盘 `/data`；不是 Magisk/`su`；不替代电脑 **adb sideload**。原文件请自己留着，分期副本可能被 uncrypt 写坏。

## 2. 为什么做成补丁

`source/` 可被 repo sync 覆盖。Settings 页、Updater 安装路径、system_app 写 `ota_package` 的 sepolicy 必须能重放。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Settings 片段 / 字符串 | `vendor/auroraos/recovery-flash/` |
| apply | `scripts/apply-aurora-local-flash.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → `AURORA_LOCAL_FLASH` |
| sepolicy | `vendor/auroraos/recovery-flash/sepolicy/aurora_local_flash.te` |

```bash
bash scripts/apply-all.sh
# 或：bash scripts/apply-aurora-local-flash.sh
```

幂等：gateway / dashboard key `aurora_local_flash_settings`；Updater MARKER `AuroraOS: local zip uncrypt`。

## 4. AOSP 落点

| 路径 | 改动 | 说明 |
|------|------|------|
| `packages/apps/Settings/.../PlasmaLocalFlashFragment.java` | 拷贝 | SAF 选 zip → uncrypt → recovery |
| `SettingsGateway` / `system_dashboard_fragment.xml` | python | 入口 |
| `packages/apps/Updater/.../UpdateInstaller.java` | python | `/data` 包走 processPackage |
| `device/nubia/sm8650-common/sepolicy/private/aurora_local_flash.te` | 拷贝 | `system_app` 写 `ota_package` / 读 `/cache` 符号链接与 `block.map`；`uncrypt` 同链路 |
| `RecoverySystem.installPackage` | python | `/data` 包的 BCB 指向 `@/metadata/ota/aurora_block.map`（本机 fstab 无 `/cache` 分区） |

不要改：recovery FBE 解密栈、`ro.debuggable`。

## 5. 实现要点

- 路径必须是 `/data/...`（用 `/data/ota_package`，label `ota_package_file`，uncrypt 才有 rw）。
- Voltage 的 `RecoverySystem` 只有 `persist.sys.recovery_update` **字符串 `true`** 才 uncrypt。设置页在刷之前 `setprop`。这和 Updater 的 `persist.vendor.recovery_update`（是否顺便刷 recovery 分区）不是同一个属性。
- 本树 recovery 的 `verify_package()` 已注释，GApps unsigned zip 与 sideload 一样能装。
- zip 至少要有 `META-INF/com/google/android/update-binary`、`updater-script` 或 `payload.bin`。
- AOSP `uncrypt` 假定 `/cache` 是目录。cerro 上 `/cache` 是 `cache_file` 符号链接。缺 `uncrypt` 读 `lnk_file` 时 `uncrypt failed with status: -1`。缺 `system_app` 读 `lnk_file` 时 uncrypt 已 100，但 `installPackage` 报 `Failed to find block map file`。
- cerro `fstab.qcom` **没有 cache 分区**。开机时 `/cache` 实际是 `/data/cache`。recovery 不挂 `/data`，`@/cache/recovery/block.map` 打不开（`kMapFileFailure` / Finding update package）。`installPackage` 把 map 拷到 `/metadata/ota/aurora_block.map`，BCB 用这条路径。
- metadata 加密的 userdata 上，uncrypt 往裸块设备写明文 **可能仍读不出**。失败则提示 sideload / OTG。
- `uncrypt` 会改分期文件占用的物理块；不要把唯一一份 zip 只放在 `/data/ota_package`。

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`
2. `UpdateInstaller.installPackage` 锚点漂了就改 `patch_updater_uncrypt.py`
3. 失败记 `docs/TROUBLESHOOTING.md`

## 7. 验证

- apply 后有 `PlasmaLocalFlashFragment.java`、dashboard key、`aurora_local_flash.te`
- 真机：解锁 → 选一个小 recovery zip → 看 `/cache/recovery/block.map` 出现后进 recovery 开装
- 关开关：`AURORA_LOCAL_FLASH=0` 后 apply 不再拷片段（已打进 Settings 的 dashboard 条目需干净树或手动撤）

## 8. 搜索关键词

`AuroraOS: local zip uncrypt`、`AuroraOS: metadata block.map`、`aurora_pending.zip`、`persist.sys.recovery_update`、`PlasmaLocalFlashFragment`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-08-30 本地 zip uncrypt
- `docs/features/20260825-gapps-reserved.md`：super 预留；本功能只解决「包从哪来」
