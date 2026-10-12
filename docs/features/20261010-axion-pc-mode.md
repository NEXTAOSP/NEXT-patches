# AxionOS PC Mode（桌面模式）

| 项 | 内容 |
|----|------|
| 状态 | 可用（强制横屏 + 隐藏系统导航/小白条 + QS/设置/Recents/HDMI） |
| 日期 | 2026-10-11 |
| 开关 | `PLASMA_AXPCMODE=1` |
| 上游 | `AxionAOSP/android_packages_apps_AxPcMode` + AxionParts `PcModeScreen` |

## 用户能看到什么

- **入口**：QS「PC Mode」磁贴、应用抽屉「电脑模式」设置页、Plus → 电脑模式（深链；需 Settings 已刷）
- 开启后：
  - 强制横屏（`freezeRotation(90)` + `USER_ROTATION`）
  - 隐藏系统状态栏图标 / 导航键 / 手势小白条（`StatusBarManager.disable*` + `policy_control=immersive.full=*`）
  - 销毁 Launcher 自带 Taskbar/pill（`destroyAllTaskbars`）；SystemUI 在 `createNavigationBar*` / `recreateNavigationBar` / `initializeTaskbarIfNecessary` / 显示装饰回调入口全部短路，且 `EdgeBackGestureHandler` 关闭手势返回
  - 由 AxPcMode `TaskbarService` + `GestureHintBar` 接管
  - 拉起横屏 `PcModeLauncherActivity`
- Recents → `TasksOverviewActivity`
- HDMI → `SecondaryPcModeLauncherActivity` + 本机 `MousePadActivity`

## 设置项（对齐 AxionParts PcModeScreen）

| Key | UI |
|-----|-----|
| `ax_pc_mode` | 启用电脑模式 |
| `ax_pc_mode_display_off` | 关闭内置屏幕（外接时） |
| `ax_pc_mode_secondary_only` | 仅外接显示器 |
| `ax_pc_mode_resolution_override` | 分辨率覆盖（含恢复默认） |
| `ax_pc_mode_density` | 主屏 DPI（默认 284） |
| `ax_pc_mode_secondary_density` | 外接 DPI（默认 160） |
| `ax_pc_mode_taskbar_timeout` | 任务栏自动隐藏 |

## 真相源

| 路径 | 角色 |
|------|------|
| `vendor/plasmaos/apps/AxPcMode/` | 应用（Settings/QS/Bootstrap/SystemChrome） |
| `vendor/plasmaos/patches/apply_axpcmode.py` | Launcher/SystemUI（`NavigationBarControllerImpl` + `EdgeBackGestureHandler`）/ SecondaryDisplay hooks |
| `vendor/plasmaos/launcher3/.../AxPcModeUtils.java` | HDMI/Recents helpers |

## 验证

```bash
bash scripts/apply-plasma-axpcmode.sh
# m AxPcMode Launcher3QuickStep SystemUI Settings
# AxPcMode / Launcher / SystemUI 可热推；Settings 禁止热推
# Plus → 电脑模式：debugfs 注入 Settings 后 fastbootd 刷 system_ext
#   参考 .work/settings-pcmode-flash/flash-system_ext.sh（基线用机上 live pull）
# 开 PC Mode → 横屏、无系统小白条、AxPcMode 任务栏
# bash scripts/watch-systemui-stability.sh <serial>
```

## 说明

- Voltage Taskbar 与 Launcher 同进程：**禁止** Axion 的 `System.exit`；改 `destroyAllTaskbars()` / `recreateTaskbars()`。
- **不要**写 `ENABLE_TASKBAR` / `NAVIGATION_BAR_HINT` 来藏导航——Voltage `onTaskbarChanged` 仍会 `System.exit`。
- `config_canInternalDisplayHostDesktops` 保持 `false`。
- Plus 入口在 `vendor/auroraos/personalizations`（`aurora_ax_pc_mode` → `com.android.axion.axpcmode.SETTINGS`）；改完必须 `m Settings` + 刷 `system_ext`，禁热推 Settings.apk。
