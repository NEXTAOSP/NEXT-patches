# 重启 SystemUI 按钮无效

| 项 | 内容 |
|----|------|
| 状态 | 已刷入 Settings（system_ext）；待用户点 Plus 确认 |
| 日期 | 2026-09-29 |
| 开关 | `AURORA_PERSONALIZATIONS` / `AURORA_ALPHADROID_PERSONALIZATIONS` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- Plus / Powerhub / AlphaVisuals / ThemePicker 等处点「重启 SystemUI」应真正软重启状态栏（状态栏闪一下后恢复），而不是 toast/对话框后无事发生。

## 2. 为什么做成补丁

- 根因跨 Settings 工具类、Powerhub、VoltageUtils、Alpha framework hooks；必须落在 `vendor/auroraos/` 以便 `apply-all` 重放。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Plus 工具类 | `vendor/auroraos/personalizations/.../AuroraOsSystemUiUtils.java` |
| VoltageUtils + Powerhub 路由 | `vendor/auroraos/personalizations/patches/patch_systemui_restart_paths.py` |
| Alpha Utils | `vendor/auroraos/alphadroid/frameworks/base/.../alpha/Utils.java` |
| StatusBar 权限 | `vendor/auroraos/alphadroid/patches/patch_framework_alphadroid_hooks.py`（`enforceStatusBar`） |
| AlphaSettings | `vendor/auroraos/alphadroid/AlphaSettings/.../SystemUtils.kt` |
| AlphaVisuals / ThemePicker | `MainScreen.kt` / `ClockFaceSheet.kt` |
| apply | `scripts/apply-aurora-system.sh`（Personalizations 段末调用 patch） |

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `Settings/Personalizations/.../AuroraOsSystemUiUtils.java` | 整文件 | `IStatusBarService.restartSystemUI` + AM kill；禁止只依赖跨 UID `killProcess` |
| `frameworks/.../voltage/VoltageUtils.RestartSystemUiTask` | python | binder 优先 + kill 回退 |
| `Settings/Powerhub/.../{LockScreen*,QuickSettingsStyle,Wallpaper}.java` | python | `showSystemUiRestartDialog` → `AuroraOsSystemUiUtils.showRestartDialog` |
| `StatusBarManagerService.restartSystemUI` | python heal | `enforceStatusBarService` → `enforceStatusBar` |
| Alpha Utils / SystemUtils / Visuals | 既有 | binder + kill |

## 5. 实现要点

- **失效原因 A**：旧工具走不存在的 `cmd activity restart-process` / SELinux 挡 `killall`。
- **失效原因 B**：SystemUI 是 **persistent**；`am force-stop` 与跨 UID `Process.killProcess` 经常无效；Powerhub/`VoltageUtils` 只靠 `getRunningAppProcesses`+`killApplicationProcess` → 点了没反应。
- **失效原因 C**：机上 Settings 曾被 smali 成「只 kill、无 binder」，binder 路径丢失。
- **正确路径**：`IStatusBarService.restartSystemUI` → SystemUI `PhoneStatusBarPolicy` → `Process.killProcess(myPid())`；再附带 AM kill。
- **验证口令**：`adb shell service call statusbar 44`（TRANSACTION_restartSystemUI）后 `pidof com.android.systemui` 应变。

## 6. 验证

1. Plus → 快速设置改框架/样式后点重启（或对话框「重启」）→ 状态栏应重启。
2. Powerhub 锁屏/壁纸/QS 样式里触发的重启对话框同样有效。
3. `adb shell pidof com.android.systemui` 在点击前后 pid 应变。

## 7. 刷机注意

- Settings：`system_ext`（voltage-priv platform 签名，保留 `resources.arsc` STORED；勿热推）。
- `VoltageUtils` / `StatusBarManagerService`：在 `system`；Settings 已把 Powerhub 指到 AuroraOs，仅刷 system_ext 即可覆盖 Plus 入口；完整 framework 修复随下次 system 编进。
