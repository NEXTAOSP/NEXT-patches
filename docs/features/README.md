# PlasmaAOSP 功能文档索引

每个功能一篇开发文档，供其他 agent 在不读原聊天的情况下把功能重新打进 AOSP。

- 新功能：复制 [`_TEMPLATE.md`](_TEMPLATE.md) → `<id>-<slug>.md`，填完后在下表加一行。
- 工作流：仓库根目录 [`AGENTS.md`](../../AGENTS.md)
- 排障：[`../TROUBLESHOOTING.md`](../TROUBLESHOOTING.md)
- 开关：[`../plasma-patch-toggles.md`](../plasma-patch-toggles.md)

## 索引

| 文档 | 状态 | 开关 | 说明 |
|------|------|------|------|
| [20260820-cerro-device-opt.md](20260820-cerro-device-opt.md) | 已接入 | `CERRO_OP12_*` / `CERRO_THERMAL_*` / `CERRO_CAMERA_*` | 对齐 OP12 掉帧差因 + 功耗/相机设备树优化 |
| [20260822-cerro-camera-a16.md](20260822-cerro-camera-a16.md) | 已接入 | `CERRO_CAMERA_A16_BLOBS` | Nebula 2.0.13 全量 CamX/CHI/ICP + NubiaCamera 260324；patchelf V1→V2 |
| [20260823-cerro-camera-bootstrap.md](20260823-cerro-camera-bootstrap.md) | 已接入 | `CERRO_CAMERA_BOOTSTRAP` | init.cerro.camera + platform_app_36 sepolicy + use_aux |
| [20260821-feature-mirrors.md](20260821-feature-mirrors.md) | 镜像拉取中 | — | uwu AppJump / Avium / Infinity QS+岛 对照源码（不编译） |
| [20260822-system-soft-reset.md](20260822-system-soft-reset.md) | 已接入 | `PLASMA_PERSONALIZATIONS` | 系统内软重置：清系统应用数据，保留用户应用（脏刷修复） |
| [20260822-sukisu-builtin-root.md](20260822-sukisu-builtin-root.md) | 停用 | `PLASMA_SUKISU_ROOT=0` | 原 ReSukiSU 内核 Root；默认拆掉，用户自刷 Magisk/KSU |
| [20260826-privexec-adb-root.md](20260826-privexec-adb-root.md) | 已接入 | `PLASMA_PRIVEXEC` / `PLASMA_ADB_ROOT` / `PLASMA_SPOOF_DEV_SETTINGS` | 隐藏授权器 + user adb root + Settings 伪装 + 按应用暂停 |
| [20260822-rising-powermenu.md](20260822-rising-powermenu.md) | 已接入 | `PLASMA_RISING_POWERMENU` | RisingOS Lite 电源菜单 + PowerLayers overlay |
| [20260824-voltage-launcher-lunaris-popup.md](20260824-voltage-launcher-lunaris-popup.md) | 已接入 | `PLASMA_VOLTAGE_LAUNCHER_POPUP` | Voltage 桌面 + Lunaris 长按菜单（模糊/分层） |
| [20260825-gapps-reserved.md](20260825-gapps-reserved.md) | 已接入 | `CERRO_GAPPS_RESERVED` | recovery 刷 GApps：system/product 预留空闲 |
| [20260825-launcher-burnin.md](20260825-launcher-burnin.md) | 已接入 | `PLASMA_LAUNCHER_BURNIN` | 桌面主页：手势小白条防烧屏开关（默认关） |
| [20260825-notification-bubbles.md](20260825-notification-bubbles.md) | 已接入 | `PLASMA_NOTIF_BUBBLES` | 弹出通知走系统消息气泡 + 展开箭头左侧按钮 |
| [20260823-lunaris-launcher.md](20260823-lunaris-launcher.md) | 备用 | `PLASMA_LUNARIS_LAUNCHER` | 整包 Lunaris Launcher（默认关） |
| [20260822-statusbar-landscape-ux.md](20260822-statusbar-landscape-ux.md) | 已接入 | `PLASMA_PERSONALIZATIONS` | 横屏通知背景 / 摄像头占位 / 隐私指示器 dp |
| [20260825-udc-visual-top-dot.md](20260825-udc-visual-top-dot.md) | 验证中 | `PLASMA_SYSTEM` | UDC 黑圆常显；钉在当前朝向视觉顶部 |
| [_TEMPLATE.md](_TEMPLATE.md) | 模板 | — | 新功能从这里复制 |
| [../qs-panel-expansion-squish-animation.md](../qs-panel-expansion-squish-animation.md) | 需求已确认 | `QS_PIXEL_SHADE_ANIMATION` | QS 下拉 squish；历史文档尚未迁入本目录 |
| [../infinityx-lunaris-plasmaos-layers.md](../infinityx-lunaris-plasmaos-layers.md) | 分层说明 | `PLASMA_SYSTEM` / `RESTORE_LUNARIS_SYSTEMUI` / `QS_INFINITY` | 不是单功能，但是接入前必读 |
| [../PATCH-ONLY-REINSTALL.md](../PATCH-ONLY-REINSTALL.md) | 换机指南 | apply 全链 | 纯补丁重装 |

尚未拆成独立 `docs/features/*.md` 的能力（开关仍以 `plasma-patch-toggles.md` 为准）：UDFPS、AppJump、Avium 锁屏、Personalizations、Gboard 默认输入法、Launcher 主题图标等。后续改到某个功能时，再按模板补文档，不要空造一篇。
