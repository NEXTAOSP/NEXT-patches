# PlasmaAOSP 补丁开关

改完后执行：

```bash
bash scripts/apply-cerro-lunaris-build.sh   # 按开关打补丁（仅 Voltage 基线；uwu 树会拒绝）
bash scripts/build-cerro.sh                 # uwuAOSP：lunch + uni otapackage（systemd 后台）
```

规则：**`=1` 启用，`=0` 禁用**。未列出的行会被忽略；缺省按 `1` 处理。

**`PLASMA_SYSTEM` 子项**：下列 `PLASMA_*` 细项未单独写出时，继承 `PLASMA_SYSTEM` 的值。可将 `PLASMA_SYSTEM=0` 关闭整块，再对需要的子项单独 `=1` 启用。

**推荐叠加顺序**（`apply-cerro-lunaris-build.sh`）：Lunaris 基线 → `PLASMA_SYSTEM`（含 Infinity QS）→ `RESTORE_LUNARIS_SYSTEMUI`（恢复省电/触感/scrim 等）→ Avium / 横屏分屏修复等。

详见 [infinityx-lunaris-plasmaos-layers.md](infinityx-lunaris-plasmaos-layers.md)。

编译前若需 Gboard APK：

```bash
bash scripts/fetch-gboard-prebuilt.sh
# 或手动放到 devices/nubia/cerro/prebuilts/apps/Gboard/gboard.apk
# （默认会从 InfinityX_cerro_src 的 LatinImeGoogle.apk 复制）
```

详见 [infinityx-suite-overlap-decisions.md](infinityx-suite-overlap-decisions.md)（套件重叠项待你决定）。
---

## 设备树与编译基线

CERRO_DEVICE_FEATURES=1
# cerro 设备树、AGC/Via 预装、字体、5G vendor.prop、sm8650 tflite 去重、SystemUIResCerro overlay

CERRO_PRIVACY_OVERLAY=1
# 隐私指示器 8dp（SystemUIResCerro overlay 同步到 source）

CERRO_GBOARD_DEFAULT_IME=1
# 设备启动完成（BOOT_COMPLETED）后由 Receiver 把 Gboard 设为默认输入法（已替换小企鹅 fcitx5）

CERRO_DEVICE_OPT=1
# 总开关语义：见下方子项；apply-plasma-cerro-device-opt.sh 按子项执行

CERRO_OP12_SF=1
# 对齐一加12：idle/power timer、smooth_motion、auto_latch、gl_backpressure、HDR/game RR

CERRO_OP12_PERF=1
# scroll_opt / framepacing + 拷贝 perfboostsconfig.xml / perfconfigstore.xml（无 oplus HAL）

CERRO_THERMAL_FPS_ALIGN=1
# thermallevel_to_fps：level1–2 由 144 改为 120，与 peak overlay 一致

CERRO_THERMAL_ENGINE_A16=1
# NebulaAIOS 2.0.13 thermal-engine.conf（与现树 MD5 相同，保留开关便于重放）

CERRO_CAMERA_CPUSET=1
# camera-daemon cpuset 0-7 → 0-5，减轻相机/预览抢核发热

CERRO_CAMERA_BOOTSTRAP=1
# init.cerro.camera + platform_app_36 vendor_zte_prop + persist.vendor.camera.use_aux=1

CERRO_CAMERA_A16_BLOBS=1
# 写入 A16 相机 staging（extract 后 apply-all 会 rsync；YES_CAMERA_A16=0 可跳过写入）

CERRO_GPU_MOD_PROPS=0
# 可选：魔改 GPU 模块中筛选过的 renderengine prop（默认关）

CERRO_AUDIO_UAPI=1
# Stage audio-kernel UAPI into generated_kernel_includes (msm_audio.h for liblx-osal)

CERRO_GPU_MOD_BLOB=0
# 可选：覆盖 Adreno .so（默认关；需 overlays/gpu-mod-vendor + YES_GPU_BLOB=1）

CERRO_GAPPS_RESERVED=1
# cerro 动态分区预留：system 1GB / system_ext 512MB / product 2GB，便于 recovery 刷 GApps

---

## PlasmaOS 系统层

# --- Voltage A17：下列项暂关（Lunaris 锚点/目录缺失）；rename 后 apply 可过；要开需重锚 ---


PLASMA_APPJUMP=1
# uwu 风格应用跳转弹窗（AppJump）

PLASMA_IDLE_MANAGER=1
# Lunaris-style PlasmaIdleManager（灭屏 standby / kill，见 docs/features/20260823-lunaris-power-save.md）

PLASMA_DISABLE_AXTHEMESTORE=0
# 禁用 AxThemeStore

PLASMA_DISABLE_LMO_FREEFORM=0
# 禁用 LMO 自由窗口侧栏

PLASMA_FRAMEWORK_MIN=1
# Settings 编译所需最小 framework 补丁（BatteryState 等）

PLASMA_SYSTEM=1
# 总开关：下面 PLASMA_* 子项的默认继承值（=0 时仅运行显式 =1 的子项）

# --- PLASMA_SYSTEM 子项（可单独开关）---
PLASMA_BOOTANIMATION=1
# 开机动画预置 + BootAnimation.cpp 补丁

PLASMA_FONTS=1
# Minecraft AE / GNU Unifont 字体与 overlay

PLASMA_NETWORK_STACK_OVERLAY=1
# PlasmaOsNetworkStackOverlay

PLASMA_LAUNCHER_MISC=0
# Launcher3 中文文案、Infinity 应用打开插值、烧屏保护等（不含主题图标补丁，见下方 LAUNCHER_*）

PLASMA_VOLTAGE_LAUNCHER_POPUP=1
# Voltage 桌面不动：图标长按 = Lunaris 分层+模糊；桌面空白长按 = Axion 分行圆角（OptionsPopupView）

PLASMA_LAUNCHER_BURNIN=1
# 桌面主页设置：手势小白条防烧屏开关（默认关，Misc 页同步）

PLASMA_NOTIF_BUBBLES=1
# 弹出通知以消息气泡打开 + 展开通知箭头左侧气泡按钮

PLASMA_LUNARIS_LAUNCHER=0
# 整包替换为 Lunaris Launcher3（与 PLASMA_VOLTAGE_LAUNCHER_POPUP 互斥，默认关）

PLASMA_INFINITY_ANIMATIONS=0
# InfinityX AnimationUtils / ClipRectAnimationF / ActivityThread 预加载

PLASMA_INFINITY_QQ_COMPAT=0
# QQ/TIM StrictMode receiver-leak 兼容

PLASMA_ROM_HIDE=0
# ROM 隐藏排除列表（Settings + bionic）

PLASMA_SETTINGS_LIB_DATA_USAGE=0
# SettingsLib DataUsageController / DataUsageUtils

PLASMA_PERSONALIZATIONS=1
# Settings Personalizations 页、UDFPS/外观/隐私等 XML 与 wiring

PLASMA_SINGULARITY_REBRAND=0
# Lunaris→PlasmaOS 品牌、Singularity 杂项、电池导出 schema、主页 Monet 刷新

PLASMA_TOUCH_ROTATION=1
# cerro 触屏旋转服务补丁

PLASMA_PRODUCT_PROPS=1
# ADB keys、artistos.mk 产品属性合并

PLASMA_OXYGEN_SOUNDS=1
# 氧OS 铃声扁平合并进系统列表

PLASMA_DEFAULT_APPS_RECEIVER=1
# 开机默认输入法/浏览器 Receiver（Gboard 等）

---

## SystemUI / QS

RESTORE_LUNARIS_SYSTEMUI=0
# InfinityX 覆盖后，从 git 恢复 Lunaris 必保项（scrim、lunaris/省电、音量触感、onthego、logo 等）；不含 QS/亮度（已由 InfinityX 全量替换）

PLASMA_QS_SLIDERS=1
# Compose QS 亮度/音量滑块（EvoX 式 Secure 开关 + QuickSettingsLayout；非 Evolution 全套 QS）

PLASMA_QS_EVO_DUAL=1
# EvolutionX dual shade xor（aurora_qs_framework=3；`apply-aurora-qs-style.sh` 内 patch_qs_dual_shade_evo.py）

QS_INFINITY=0
# InfinityX QS 全套（sync-infinityx + Compose 磁贴 + Settings 常量 + 网络图标等）

QS_SHADE_VISIBILITY=0
# 横屏分屏通知栏修复 + Compose QS 可见性 + NSSL 约束（qs_shade_visibility_fixes.py）

QS_PIXEL_SHADE_ANIMATION=0
# 下拉通知栏 Pixel 风格 squish 动画（pixel_shade_animation.py）

QS_REMOVE_LEGACY_TILES=0
# 移除旧版 Wifi/Cellular/Volume 磁贴，改用 Infinity 连接条

---

## Avium 锁屏与指纹

PLASMA_AVIUM=0
# AviumUI 应用 + 锁屏/歌词/SystemUI 钩子

PLASMA_UDFPS=0
# cerro 屏下指纹自定义图标 + SystemUI overlay 缩放

---

## Launcher3

LAUNCHER_AVIUM_INDEX=0
# Avium 桌面索引补丁

LAUNCHER_AVIUM_FEATURES=0
# Avium 桌面功能补丁

LAUNCHER_AVIUM_LARGE_FOLDERS=1
# Avium/Axion 可变尺寸大文件夹（2x2+ 桌面 span、长按放大/编辑/调整）

LAUNCHER_COLOROS_FOLDER_SPRING=0
# ColorOS 17 文件夹开合弹簧参数（挂在 apply-plasma-avium-large-folders.sh；需 LARGE_FOLDERS 链已跑）

LAUNCHER_COLOROS_APP_TRANSITION_SPRING=0
# ColorOS 17 应用开合弹簧 v2：关 ji.u；开 580ms；打断 ji.p；预见式 ji.q（七通道后续）
# 与 LAUNCHER_PIXEL_MOTION 互斥；启用 Pixel Motion 时必须为 0

LAUNCHER_PIXEL_MOTION=1
# PixelMotionSuite 桌面动效原生移植（开合/回桌 fling/错落下沉/翻页回弹）
# 清单：docs/features/20261122-pixel-motion-suite-motion-checklist.md


PLASMA_AXPCMODE=1
# AxionOS PC Mode（桌面模式）：AxPcMode 应用 + Launcher/SystemUI 挂钩 + desktop windowing overlay

LAUNCHER_THEMED_ICON_WALLPAPER=0
# 主题图标随壁纸刷新

LAUNCHER_THEMED_ICON_MONET=0
# Monet 取色主题图标

LAUNCHER_ICON_THEME_DEBUG=0
# 图标主题调试设置项

---

## 已移除 / 不再使用

# FCITX5 / 小企鹅输入法 — 已改为 Gboard，相关开关已删除
# PLASMA_ICONIFY_CLEANUP — Iconify 已废弃；源码树已无残留（禁用副本在 vendor/plasmaos/disabled/iconify）
# PLASMA_CLOCK_PATCHES — Moto 锁屏时钟等曾加后已删；当前 ClockStyle 已是上游默认，不再打补丁
# 若需回滚旧输入法，请自行恢复 devices/nubia/cerro/prebuilts/apps/Fcitx5/ 与 device.mk 中旧块

# --- Built-in KSU (ReSukiSU). Default OFF: restore stock kernel, user Magisk/KSU OK ---
PLASMA_SUKISU_ROOT=0
# When 1: ReSukiSU kernel + ksud. When 0: unapply kernel fragment + ksud packages.

PLASMA_ADB_ROOT=1
# user 构建上允许已授权电脑 adb root（不改 ro.debuggable / ro.adb.secure）

PLASMA_PRIVEXEC=1
# 改名 Shizuku 协议授权器 org.plasmaos.privexec + 预装 InstallerX + 开机 shell 自启

PLASMA_SPOOF_DEV_SETTINGS=1
# 三方应用读 adb_enabled / development_settings_enabled 为 0

PLASMA_RISING_POWERMENU=1
# RisingOS Lite power menu: GlobalActionsLayoutLite + PowerLayers RRO (reference/risingos)
