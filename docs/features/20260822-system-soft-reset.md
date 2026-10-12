# 系统软重置（保留用户应用）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链（随 `AURORA_PERSONALIZATIONS`） |
| 日期 | 2026-08-22 |
| 开关 | `AURORA_PERSONALIZATIONS=1`（`docs/aurora-patch-toggles.md`） |
| 上游基线 | ASCP `source/`；Voltage 可用 `SOURCE_DIR=$PWD/source-voltage` 重放同一套 personalizations |

## 1. 用户能看到什么

- 功能一句话：在**已开机的系统里**清除**系统应用**的用户数据，**不清除**用户自行安装的应用数据；用于脏刷 ROM 后修复玄学状态，无需进 recovery / 解密 `/data`。
- 设置路径：`设置 → AuroraAOSP Plus! → 系统软重置`
- 流程：说明 → 确认对话框 → 锁屏验证（若已设锁）→ 最终确认（显示系统包数量）→ 进度条 → 自动重启
- 不做什么（边界）：
  - **不是**恢复出厂；不卸用户 APK，不动 `/data/media`
  - **不**在 recovery 里跑；不直接 `rm -rf /data/system`（避免误伤 locksettings / keystore / FBE）
  - 会清掉系统应用里的 Wi‑Fi 配置、账号、QS 磁贴状态等；用户应用本身保留，但可能需重新授权

## 2. 为什么做成补丁

- 逻辑与 UI 全部在 `vendor/auroraos/personalizations/`，随 `apply-aurora-system.sh` rsync 进 Settings Personalizations，不整棵覆盖 Settings。
- 不依赖 TWRP；原生 AOSP recovery 无法解密 userdata 时仍可用。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Helper | `vendor/auroraos/personalizations/src/com/custom/settings/utils/AuroraOsSystemSoftResetHelper.java` |
| Fragment | `vendor/auroraos/personalizations/src/com/custom/settings/fragments/AuroraOsSystemSoftResetFragment.java` |
| XML | `vendor/auroraos/personalizations/res/xml/aurora_system_soft_reset.xml` |
| 入口 | `aurora_features_dashboard.xml` → `aurora_system_soft_reset` |
| 字符串 | `res/values/aurora_strings.xml`、`res/values-zh-rCN/aurora_strings.xml` |
| apply | `scripts/apply-aurora-system.sh`（`AURORA_PERSONALIZATIONS` 段，rsync src + cp xml） |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → `patch_run AURORA_SYSTEM` |

```bash
bash scripts/apply-all.sh
# Voltage 树：
SOURCE_DIR=$PWD/source-voltage bash scripts/apply-aurora-system.sh
```

幂等：rsync / cp 覆盖同名文件；无 MARKER。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `packages/apps/Settings/Personalizations/...` | 整文件拷贝 | Soft reset 源码与资源 |
| Settings 主树 | 无改（除既有 Personalizations wiring） | 使用已有 `CLEAR_APP_USER_DATA` / `REBOOT` |

不要改：`MasterClear` / recovery / vold 解密路径。

## 5. 实现要点

- 系统包判定：`ApplicationInfo.FLAG_SYSTEM` 或 `FLAG_UPDATED_SYSTEM_APP`
- 清理 API：`ActivityManager.clearApplicationUserData(pkg, IPackageDataObserver)`（与 `AppStorageSettings` 相同）
- 跳过：`android`
- 靠后清理：`com.android.systemui`、`com.android.settings`、`com.android.shell`
- 策略限制：`UserManager.DISALLOW_FACTORY_RESET` 时禁用入口
- 重启：`PowerManager.reboot("aurora_system_soft_reset")`

## 6. 上游更新后怎么做

1. sync 上游
2. `bash scripts/apply-all.sh`
3. 若 Settings Personalizations 编译失败：检查 `IPackageDataObserver` / `clearApplicationUserData` 签名是否漂移，改 Helper
4. 记入 `docs/TROUBLESHOOTING.md`

## 7. 验证

- apply 后存在：`Personalizations/.../AuroraOsSystemSoftResetFragment.java`、`aurora_system_soft_reset.xml`
- 编译：`mka Settings`（或整编）
- 真机：AuroraAOSP Plus 可见「系统软重置」；执行后用户应用仍在、系统应用呈首次打开态

## 8. 搜索关键词

`AuroraOsSystemSoftReset`、`aurora_system_soft_reset`、`clearApplicationUserData`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：`2026-08-22 — 系统软重置（脏刷保用户应用）`
- 开关：`docs/aurora-patch-toggles.md` → `AURORA_PERSONALIZATIONS`
