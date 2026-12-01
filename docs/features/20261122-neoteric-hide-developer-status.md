# Neoteric HideDeveloperStatus

| 项 | 内容 |
|----|------|
| 状态 | 源码接入 / 待统一构建与真机验收 |
| 日期 | 2026-11-22 |
| 开关 | `patches/uwu/neoteric-hide-developer-status` |
| 上游基线 | uwuAOSP 17.0.182 |

## 1. 用户能看到什么

- 在伪装设置中选择应用后，这些应用读取 USB 调试 / 开发者选项开关时得到关闭。
- 不改变 Keybox、PIF；取消勾选并重启应用后恢复真实调试状态。

## 2. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 补丁 | `patches/uwu/neoteric-hide-developer-status/` |
| apply | `python3 scripts/apply-uwu-neoteric-hide-developer-status.py check\|apply\|revert` |
| 参考快照 | `reference/feature-mirrors/neoteric-os/`、`reference/feature-mirrors/aospa-shadedark/` |
| 对照 | [20261122-uwu-neoteric-aospa-hide-compare.md](20261122-uwu-neoteric-aospa-hide-compare.md) |

## 3. 实现要点

- `HideDeveloperStatusUtils`（Neoteric 逻辑）+ `Settings` Global/Secure/System `getInt` 门控。
- Secure 键 `hide_developer_status`；validator 已注册。
- uwuSettingsExt：独立名单 mode + Spoofing 页入口；变更 force-stop。

## 4. 验收

- 可重放 apply/check/revert；不改 Keybox/PIF 键。
- 名单内读 `adb_enabled` / `adb_wifi_enabled` / `development_settings_enabled` 为 0；名单外不变。
- Android 构建与真机按 AGENTS 另做；源码接入不宣称银行已通过。
