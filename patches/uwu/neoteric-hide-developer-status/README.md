# Neoteric HideDeveloperStatus

按 [Neoteric-OS bka](https://github.com/Neoteric-OS/android_frameworks_base) 的 HideDeveloperStatus，在 uwuAOSP 17.0.182 上按应用隐藏 ADB/开发者选项读取结果。对照与 Keybox/PIF 利弊见 [对照文档](../../../docs/features/20261122-uwu-neoteric-aospa-hide-compare.md)。

绑定基线：

- `frameworks/base`：`e993ce8fe2a1b184512a4e62142a87c4cba7075f`
- `packages/apps/uwuSettingsExt`：`6e8e0d3a2c9197649308fb6e01fc03485603417f`

不改 Keybox / PIF / PropImitation；不引入 HideAppList、游戏机型表、libc rom-hide。

## 接入与撤销

```bash
python3 scripts/apply-uwu-neoteric-hide-developer-status.py check
python3 scripts/apply-uwu-neoteric-hide-developer-status.py apply
python3 scripts/apply-uwu-neoteric-hide-developer-status.py revert
```

可与 first-five / app-backup / zerotier-retention 等已接入系列共存。UI 在 Spoofing Settings（uwuSettingsExt）中，与 Keybox「勾选排除」并列；本名单语义为「勾选启用隐藏」。

名单键：`Settings.Secure.HIDE_DEVELOPER_STATUS`（逗号分隔）。更改后会 force-stop 相关应用。
