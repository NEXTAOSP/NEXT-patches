# 内置 Root（ReSukiSU 内核；用户自装官方管理器）

| 项 | 内容 |
|----|------|
| 状态 | **停用（默认 `AURORA_SUKISU_ROOT=0`）**；由 `20260826-privexec-adb-root.md` 取代 |
| 日期 | 2026-08-23（由内置改名 Manager 改回官方流程）；2026-08-26 默认关闭并 unapply |
| 开关 | `AURORA_SUKISU_ROOT=0` |
| Manager 包名 | `com.resukisu.resukisu`（用户从 GitHub 安装） |
| 入口 Activity | `com.resukisu.resukisu.ui.MainActivity`（Settings 显式打开） |

## 1. 用户能看到什么

- 保持 **user**；不伪装 build 属性
- **不**预装 ReSukiSU Manager APK
- `设置 → 系统 → Root`：**Root 总开关**（su_compat，需重启）+ ADB root 开关 +「Root 管理器」
- 未安装管理器时，点击管理器项在浏览器打开 [ReSukiSU Releases](https://github.com/ReSukiSU/ReSukiSU/releases)
- 用户安装官方 Manager 后，从设置页打开；对其他应用隐藏（`pm hide` + `setApplicationHiddenSettingAsUser`）

## 2. 内核

- 使用上游 ReSukiSU 内核驱动（仅保留 Plasma 补丁：ADB root 默认 ON、`KSU_VERSION` 对齐官方 release `versionCode`）
- **不**再注入 `EXPECTED_SIZE_PLASMA` / `crown_aurora_preinstalled_manager`
- 官方 ReSukiSU 签名白名单：`EXPECTED_HASH_RESUKISU`

## 3. ADB root

与 ReSukiSU 相同：`ksud feature set adb_root` + `/data/adb/ksu/lib/libadbroot.so` LD_PRELOAD。  
**总开关**：`persist.plasma.root_enabled` / `Settings.Global aurora_root_enabled` → `ksud feature set su_compat`。  
sync 脚本不覆盖 `/data/adb/ksud`（用户安装的 Manager 可提供 ksud）。

## 4. Apply

```bash
bash scripts/fetch-resukisu-prebuilt.sh   # ksud + libadbroot + manager_version_code
SOURCE_DIR=$PWD/source bash scripts/apply-aurora-sukisu.sh
```

## 5. 验证

- `pm path com.resukisu.resukisu` → 未安装时应无输出
- `pm path com.android.settings.manager` → 不应存在（旧内置方案已移除）
- 设置里未安装时点击管理器 → 浏览器打开 GitHub releases
- 安装官方 APK 后设置可打开管理器；`pm list packages -u` 对其他应用不可见（hidden）
- `getprop ro.kernel.version` / Manager 内版本与 `manager_version_code` 一致

## 6. 废弃

`scripts/prepare-aurora-resukisu-manager.sh`（改名内置 Manager）已废弃，勿再用于主线 ROM。

## 7. 从旧内置 Manager 迁移

旧包 `com.android.settings.manager` 使用 **Plasma 专用密钥**，与官方 `com.resukisu.resukisu` **签名不同**，不能当作同一应用升级。脏刷可能仍在 `system_ext/app/ReSukiSU/` 留下旧 APK。

```bash
bash scripts/adb-cleanup-aurora-resukisu-manager.sh
# 然后从 GitHub 安装官方 Manager
```

新包开机脚本会自动卸载/隐藏旧包；分区级删除需刷新版 system_ext 或 remount 删除目录。

