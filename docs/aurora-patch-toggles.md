# AuroraAOSP 补丁开关

改完后执行：

```bash
bash scripts/apply-cerro-lunaris-build.sh   # 按开关打补丁（仅 Voltage 基线；uwu 树会拒绝）
bash scripts/build-cerro.sh                 # uwuAOSP：lunch + uni otapackage（systemd 后台）
```

规则：**`=1` 启用，`=0` 禁用**。未列出的行会被忽略；缺省按 `1` 处理。

**`AURORA_SYSTEM` 子项**：下列 `AURORA_*` 细项未单独写出时，继承 `AURORA_SYSTEM` 的值。可将 `AURORA_SYSTEM=0` 关闭整块，再对需要的子项单独 `=1` 启用。

**推荐叠加顺序**（`apply-cerro-lunaris-build.sh`）：Lunaris 基线 → `AURORA_SYSTEM`（含 Infinity QS）→ `RESTORE_LUNARIS_SYSTEMUI`（恢复省电/触感/scrim 等）→ Avium / 横屏分屏修复等。

详见 [infinityx-lunaris-auroraos-layers.md](infinityx-lunaris-auroraos-layers.md)。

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
# 总开关语义：见下方子项；apply-aurora-cerro-device-opt.sh 按子项执行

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

## AuroraOS 系统层

# --- Voltage A17：下列项暂关（Lunaris 锚点/目录缺失）；rename 后 apply 可过；要开需重锚 ---


AURORA_APPJUMP=1
# uwu 风格应用跳转弹窗（AppJump）

AURORA_IDLE_MANAGER=1
# Lunaris-style PlasmaIdleManager（灭屏 standby / kill，见 docs/features/20260823-lunaris-power-save.md）

AURORA_DISABLE_AXTHEMESTORE=0
# 禁用 AxThemeStore

AURORA_DISABLE_LMO_FREEFORM=0
# 禁用 LMO 自由窗口侧栏

AURORA_FRAMEWORK_MIN=1
# Settings 编译所需最小 framework 补丁（BatteryState 等）

AURORA_SYSTEM=1
# 总开关：下面 AURORA_* 子项的默认继承值（=0 时仅运行显式 =1 的子项）

# --- AURORA_SYSTEM 子项（可单独开关）---
AURORA_BOOTANIMATION=1
# 开机动画预置 + BootAnimation.cpp 补丁

AURORA_FONTS=1
# Minecraft AE / GNU Unifont 字体与 overlay

AURORA_NETWORK_STACK_OVERLAY=1
# AuroraOsNetworkStackOverlay

AURORA_LAUNCHER_MISC=0
# Launcher3 中文文案、Infinity 应用打开插值、烧屏保护等（不含主题图标补丁，见下方 LAUNCHER_*）

AURORA_AXION_LAUNCHER=0
# 整包 RisingOS Launcher3（功能桌面）。当前与 Voltage 框架 ABI 不兼容（见 TROUBLESHOOTING）；默认关，树在 axion-tree 备用
# 开启需先解决 TaskbarUiState / TISBinder / Dagger / AppLock 等；与 POPUP / LUNARIS 互斥

AURORA_VOLTAGE_LAUNCHER_POPUP=1
# Voltage 桌面不动，仅长按菜单改为 Lunaris 分层样式 + 模糊（关 Compose 菜单）；Axion 桌面开启时勿开

AURORA_LAUNCHER_BURNIN=1
# 桌面主页设置：手势小白条防烧屏开关（默认关，Misc 页同步）

AURORA_NOTIF_BUBBLES=1
# 弹出通知以消息气泡打开 + 展开通知箭头左侧气泡按钮

AURORA_LUNARIS_LAUNCHER=0
# 整包替换为 Lunaris Launcher3（与 Axion / VOLTAGE_LAUNCHER_POPUP 互斥，默认关）

AURORA_NOTHING_INTERRUPT_ANIM=0
# Nothing OS 5.0 风格打断动画：独立 packages/apps/AuroraNothingLauncher（不改 Launcher3 / 不影响 Alphadroid）
# =1 时 apply 同步复制树并 filter-out 原版 QuickStep；默认 0，Alphadroid 编译不受影响

AURORA_INFINITY_ANIMATIONS=0
# InfinityX AnimationUtils / ClipRectAnimationF / ActivityThread 预加载

AURORA_INFINITY_QQ_COMPAT=0
# QQ/TIM StrictMode receiver-leak 兼容

AURORA_ROM_HIDE=0
# 旧 libc 环境隐藏（custom_rom_hide）。默认关：apply 装 no-op stub。
# 隐藏改走 AURORA_BKA_HIDE。

AURORA_BKA_HIDE=1
# Neotric-OS bka 风格隐藏（HideDeveloper / HideAppList UI / PropImitation / Keybox）。

AURORA_SETTINGS_LIB_DATA_USAGE=0
# SettingsLib DataUsageController / DataUsageUtils

AURORA_PERSONALIZATIONS=1
# Settings Personalizations 页、UDFPS/外观/隐私等 XML 与 wiring

AURORA_NR_SIGNAL_DISPLAY=1
# Plus「优化 5G 信号显示」：CellSignalStrengthNr 用 −105/−95/−85/−75，关则 AOSP −110/−90/−80/−65

AURORA_SINGULARITY_REBRAND=0
# Lunaris→AuroraOS 品牌、Singularity 杂项、电池导出 schema、主页 Monet 刷新

AURORA_TOUCH_ROTATION=1
# cerro 触屏旋转服务补丁

AURORA_PRODUCT_PROPS=1
# ADB keys、artistos.mk 产品属性合并

AURORA_OXYGEN_SOUNDS=1
# 氧OS 铃声扁平合并进系统列表

AURORA_DEFAULT_APPS_RECEIVER=1
# 开机默认输入法/浏览器 Receiver（Gboard 等）

---

## SystemUI / QS

RESTORE_LUNARIS_SYSTEMUI=0
# InfinityX 覆盖后，从 git 恢复 Lunaris 必保项（scrim、lunaris/省电、音量触感、onthego、logo 等）；不含 QS/亮度（已由 InfinityX 全量替换）

QS_INFINITY=0
# InfinityX QS 全套（Voltage 17 上 dump 与 Compose API 对不齐，默认关；Plus 设置页仍写入同一批 keys）

AURORA_QS_STYLE=1
# Voltage 原生 Compose 钩子：读 qs_panel_style / qs_tile_shape / 行列；不要和 QS_INFINITY dump 同时开

PLASMA_QS_EVO_DUAL=1
# EvolutionX dual shade xor（需 AURORA_QS_STYLE；framework=3 + 竖/横 Separate/Combined）

QS_SHADE_VISIBILITY=1
# 横屏分屏通知栏修复 + Compose QS 可见性 + NSSL 约束（qs_shade_visibility_fixes.py）

QS_PIXEL_SHADE_ANIMATION=0
# 下拉通知栏 Pixel 风格 squish 动画（pixel_shade_animation.py）

QS_REMOVE_LEGACY_TILES=0
# 移除旧版 Wifi/Cellular/Volume 磁贴，改用 Infinity 连接条

---

## Avium 锁屏与指纹

AURORA_AVIUM=1
# AviumUI 四入口：便利建议 / 绝招 / 优化配置文件 / 轻量小窗
# 轻量小窗引擎是 Rising PopUp WMS（101/102），不是气泡；apply_avium_popup_wms.py

AURORA_AVIUM_LOCKSCREEN=1
# 万象时钟 + Alive/Flyme 风格 AOD（摇一摇约 10s）+ 锁屏胶囊通知；vendor/auroraos/avium/systemui/

AURORA_UDFPS=0
# cerro 屏下指纹自定义图标 + SystemUI overlay 缩放

---

## Launcher3

LAUNCHER_AVIUM_INDEX=1
# Avium/Artist 桌面左右边缘下滑打开应用索引（EdgeSwipe + AppIndex）

LAUNCHER_AVIUM_FEATURES=0
# Avium 桌面功能补丁（blur / OCR 等，与 EdgeSwipe 无关）

LAUNCHER_THEMED_ICON_WALLPAPER=0
# 主题图标随壁纸刷新

LAUNCHER_THEMED_ICON_MONET=0
# Monet 取色主题图标

LAUNCHER_ICON_THEME_DEBUG=0
# 图标主题调试设置项

LAUNCHER_PIXEL_MOTION=1
# PixelMotionSuite 桌面动效；与 ColorOS 开合弹簧互斥（见 docs/plasma-patch-toggles.md）

---

## 已移除 / 不再使用

# FCITX5 / 小企鹅输入法 — 已改为 Gboard，相关开关已删除
# AURORA_ICONIFY_CLEANUP — Iconify 已废弃；源码树已无残留（禁用副本在 vendor/auroraos/disabled/iconify）
# AURORA_CLOCK_PATCHES — Moto 锁屏时钟等曾加后已删；当前 ClockStyle 已是上游默认，不再打补丁
# 若需回滚旧输入法，请自行恢复 devices/nubia/cerro/prebuilts/apps/Fcitx5/ 与 device.mk 中旧块

# --- Built-in KSU (ReSukiSU). Default OFF: restore stock kernel, user Magisk/KSU OK ---
AURORA_SUKISU_ROOT=0
# When 1: ReSukiSU kernel + ksud. When 0: unapply kernel fragment + ksud packages.

AURORA_ADB_ROOT=1
# user 构建上允许已授权电脑 adb root（不改 ro.debuggable / ro.adb.secure）。
# Settings 开关默认开；init/SystemUI 写 persist.sys.adb.root_ok。不编进 build.prop。

AURORA_PRIVEXEC=1
# 改名 Shizuku 协议授权器 org.auroraos.privexec + 预装 InstallerX。
# Settings aurora_privexec_root_ok → persist.sys.privexec.root_ok（默认开，uid 0 shell 域）。
# 与 persist.sys.adb.root_ok 独立。

AURORA_KSU_GRANT=1
# KernelSU 系统授权：用 init root 跑 ksud late-load（替代 Magica CVE 越狱提权）。
# 不内置内核 KSU；用户仍可自行修补 boot/init_boot。可选 2 秒后 soft-reboot 加载模块。

AURORA_LOCAL_FLASH=1
# 设置里选 zip → uncrypt → 重启 recovery 刷（GApps / ROM）。不在 recovery 里解密 /data。

AURORA_SKYWARD=1
# =1 为当前 lunch 产品启用 Skyward（AuroraLynx recovery），2026-12-01 起为默认。
# 设备 TOML 可选。=0 时构建 AOSP recovery。两种镜像都由 Android 的 recoveryimage 和 OTA 规则签名、打包。
# 单次覆盖：构建时显式传 --skyward 仍为开启；要临时回 AOSP recovery 需把本项改回 0。

AURORA_SPOOF_DEV_SETTINGS=0
# 旧：三方 uid 一律伪装 adb/dev=0。默认关（改由 BKA 按应用 HideDeveloperStatus）。

AURORA_RISING_POWERMENU=1
# RisingOS seventeen Compose 电源菜单（滑条确认 / 高级重启选项）+ QS 磁贴选择 + bake 皮肤

AURORA_ALPHADROID_PERSONALIZATIONS=1
# AlphaDroid AlphaSettings + AlphaVisuals + ThemeEngine + Dynamic Bar/EdgeLight/UI Styles + vendor_addons 主题叠加

AURORA_SCENE_WALLPAPER=1
# 四姑娘山路线场景壁纸：分层山景 + 时段光影 + 用户图机上抠图嵌入（SceneWeatherService）
# 依赖 AURORA_ALPHADROID_PERSONALIZATIONS；=0 时 apply 会从已 rsync 的 WallpaperEffects/ThemePicker 拆掉 Scene

AURORA_DIGITAL_HEALTH=0
# 打开选定应用前询问用途，确认后以可拖动悬浮窗显示。
# 真相源 vendor/auroraos/digitalhealth/。默认不预装、不拷进 source/，避免影响当前编译。
# 见 docs/features/20261124-digital-health-purpose.md。

AURORA_BASICSUITE=1
# 基础应用套件（电话/通讯录/短信/时钟/计算器/日历/天气/图库/文件/音乐）。
# 真相源 aurora-apps/（构建现场，非 apply 链）；各应用 build 后预装 priv-app。
# 当前状态：选型+骨架完成，PRODUCT_PACKAGES 尚未接线（见 docs/features/20261007-aurora-basicsuite.md）。

AURORA_DIALER_EXPRESSIVE=1
# 电话 M3 Expressive 悬浮毛玻璃底栏：BottomNavBar 换 Compose material3（树内 1.5.0-alpha16）
# + 快照式实时模糊底衬 + 显示选项四滑杆（模糊/透明度/亮度/莫奈，默认 prefs）。
# 电话引擎/IMS/VT 零改动（OldMainActivityPeer 不动）。apply: scripts/apply-aurora-dialer-expressive.sh
