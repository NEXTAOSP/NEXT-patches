# 多机编译 vs cerro 专属：哪些会跟进通用树

| 项 | 内容 |
|------|------|
| 状态 | 审计记录（不是补丁） |
| 日期 | 2026-08-29 |
| 开关 | 无；对照 `docs/aurora-patch-toggles.md` 的 `CERRO_*` / `AURORA_SYSTEM` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 场景

像 VoltageAOSP 那样把 **ROM 源码**传到 GitHub，**不含** `device/nubia/cerro`（以及通常也不含 `device/nubia/sm8650-common`、`vendor/nubia/*`、`kernel/nubia/*`）。别人 lunch 自己的设备树编译。

结论：**设备树里的努比亚硬件不会跟过去。** 会跟过去的是 `apply-aurora-system.sh` 已经打进 **SystemUI / frameworks / Settings** 的通用补丁。

侧滑块：vendor/auroraos 和 frameworks **没有** KeyHandler / AlertSlider。物理滑块只可能在 nubia 设备树或内核，不上传就不会有。

## 2. 会进通用源码的 UDC 代码（默认不生效）

这些挂在 `AURORA_SYSTEM` 上，打进 `frameworks/base`。**没有 cerro RRO 时 bool 为 false，行为与上游相同。**

| 补丁 | 别的机会怎样 |
|------|----------------|
| `patch_udc_camera_protection.py` | 代码在 SystemUI，**默认关**。cerro RRO 才打开软件黑圆。 |
| 同上 FaceScanning 高度 / camera id 回落 | 同一 bool |
| `patch_cerro_clear_udc_cutout.py` | **只改** `device/nubia/sm8650-common/.../config.xml`。不上传该树则别人不受影响。 |

已落地：`config_plasmaUdcCameraProtect` 默认 false，仅 cerro `SystemUIResCerro` 为 true。

## 3. 有开关、默认不挡日常（列出即可）

| 能力 | 默认 | 说明 |
|------|------|------|
| 设置 → 横屏摄像头占位 | 关 | `aurora_sb_land_cutout_reserve`；`patch_display_frames_land_cutout.py` 注入 ~93px。UDC 默认关；挖孔机用户可打开。 |
| 隐私点最小 padding | 资源默认 | `aurora_privacy_dot_min_padding` |
| QS 通知堆叠 scrim | 强制隐藏（无设置项） | `patch_land_notif_scrim_toggle.py` |
| UDFPS 自定义图标 | `AURORA_UDFPS=0` | 未打进当前树 |
| Plus 按键与手势 | 入口页 | 只跳转 Singularity `ButtonSettings`（音量/电源/导航），**不是**努比亚侧滑块 |
| `config_nubia_split_shade_notification_rounded_corners` | SystemUI 默认 **false** | 名字带 nubia；cerro overlay 才 true。`QS_SHADE_VISIBILITY` 当前 0 |

## 4. 只在 cerro / sm8650 设备树（不上传则没有）

`CERRO_*` 整块、`vendor/auroraos/device/cerro-opt/`：

- OP12 SF/perf、thermal-engine、相机 cpuset / A16 blob / NubiaCamera、`init.cerro.camera`
- GApps 分区预留、隐私指示器 8dp overlay、`FrameworkResCerro` / `SystemUIResCerro`
- `AURORA_TOUCH_ROTATION`：只补 `device/nubia/sm8650-common/TouchscreenRotation`
- `NubiaParts`：`apply-cerro-features` 会拷到 `packages/apps/NubiaParts`，但 extras mirror **当前不存在**，source 里也没有
- `plasmaos.mk` inherit 打在 **`voltage_cerro.mk` / branding**，不是 `vendor/voltage` 全局

## 5. ROM 级、不是努比亚硬件，但别人会一起拿到

若上传的是 **已经 apply 过的** `source/`（Voltage 那种单树）：

- ADB root / privexec / Settings 伪装
- Gboard 开机默认 IME：`AuroraOsInputMethodReceiver` 打进 **Settings**（`CERRO_GBOARD_DEFAULT_IME`）。没预装 Gboard 时 receiver 应 no-op；有 Gboard 就会被设成默认
- `plasmaos.mk` 里 USB 调试默认开、预置 `adb_keys`（只在 inherit 了该 mk 的产品；目前是 cerro）
- QS 样式、气泡通知、电源菜单、桌面 popup 等 Plus 功能

别人如果 **只 sync Voltage 风格仓库、自己跑 apply 且关掉 `CERRO_*`**：UDC SystemUI 代码仍会打上（跟 `AURORA_SYSTEM`），但 bool 默认 false，**没有 cerro RRO 就不会画黑圆**。不要把 `SystemUIResCerro` 打进别的设备树。

## 6. 验证（发树前）

- 不含 `device/nubia` 时：`packages/apps/NubiaParts` 不存在；SystemUI 无 cerro overlay 包
- 挖孔机：开前摄应是系统自带挖孔遮罩，不是顶边软件黑圆
- 无 cutout 机：开前摄不应出现 Plasma UDC 黑圆（bool 默认 false）
- cerro：`SystemUIResCerro` + 开前摄 → 顶边软件黑圆
