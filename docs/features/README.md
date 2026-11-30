# AuroraAOSP 功能文档索引

每个功能一篇开发文档，供其他 agent 在不读原聊天的情况下把功能重新打进 AOSP。

- 新功能：复制 [`_TEMPLATE.md`](_TEMPLATE.md) → `<id>-<slug>.md`，填完后在下表加一行。
- 工作流：仓库根目录 [`AGENTS.md`](../../AGENTS.md)
- 排障：[`../TROUBLESHOOTING.md`](../TROUBLESHOOTING.md)
- 开关：[`../aurora-patch-toggles.md`](../aurora-patch-toggles.md)

## 索引

| 文档 | 状态 | 开关 | 说明 |
|------|------|------|------|
| [20261008-dialer-expressive.md](20261008-dialer-expressive.md) | 已实现/构建验证中 | `AURORA_DIALER_EXPRESSIVE` | 电话 M3E 悬浮毛玻璃底栏（树内 Compose material3 1.5.0-alpha16 + 快照模糊 + 四滑杆） |
| [20261007-aurora-basicsuite.md](20261007-aurora-basicsuite.md) | music/calculator 打样验证通过 | `AURORA_BASICSUITE`（未接线） | 10 个系统基础应用套件：aurora-apps/ 基座选型 + AuroraKit（M3+毛玻璃+悬浮底栏）+ 统一图标 |
| [20261006-aurora-display-branding.md](20261006-aurora-display-branding.md) | 已接入 | （展示名） | 用户可见与可读 ROM 名 → AuroraAOSP；内部仍 `vendor/plasmaos` / `PLASMA_*` |
| [20261005-aurora-scene-wallpaper.md](20261005-aurora-scene-wallpaper.md) | 已接入 | `AURORA_SCENE_WALLPAPER` | 四姑娘山路线：分层山景 + 日出日落光影 + 用户图机上抠图 |
| [20261005-auroraaosp-rename.md](20261005-auroraaosp-rename.md) | 已接入 | （全量 ID） | PlasmaAOSP → AuroraAOSP：展示名、包名、prop、apply 链、vendor 目录 |
| [20260820-cerro-device-opt.md](20260820-cerro-device-opt.md) | 已接入 | `CERRO_OP12_*` / `CERRO_THERMAL_*` / `CERRO_CAMERA_*` | 对齐 OP12 掉帧差因 + 功耗/相机设备树优化 |
| [20260822-cerro-camera-a16.md](20260822-cerro-camera-a16.md) | 已接入 | `CERRO_CAMERA_A16_BLOBS` | Nebula 2.0.13 全量 CamX/CHI/ICP + NubiaCamera 260324；patchelf V1→V2 |
| [20260823-cerro-camera-bootstrap.md](20260823-cerro-camera-bootstrap.md) | 已接入 | `CERRO_CAMERA_BOOTSTRAP` | init.cerro.camera + platform_app_36 sepolicy + use_aux |
| [20260821-feature-mirrors.md](20260821-feature-mirrors.md) | 镜像拉取中 | — | uwu AppJump / Avium / Infinity QS+岛 对照源码（不编译） |
| [20260822-system-soft-reset.md](20260822-system-soft-reset.md) | 已接入 | `AURORA_PERSONALIZATIONS` | 系统内软重置：清系统应用数据，保留用户应用（脏刷修复） |
| [20260822-sukisu-builtin-root.md](20260822-sukisu-builtin-root.md) | 停用 | `AURORA_SUKISU_ROOT=0` | 原 ReSukiSU 内核 Root；默认拆掉，用户自刷 Magisk/KSU |
| [20260826-privexec-adb-root.md](20260826-privexec-adb-root.md) | 已接入 | `AURORA_PRIVEXEC` / `AURORA_ADB_ROOT` / `AURORA_SPOOF_DEV_SETTINGS` | 隐藏授权器 + ADB root 与授权器 root 分开关 + 剥 adbroot sepolicy + 按应用暂停 |
| [20260830-local-flash-uncrypt.md](20260830-local-flash-uncrypt.md) | 已接入 | `AURORA_LOCAL_FLASH` | 开机选 zip，uncrypt 后重启 recovery 刷（GApps/ROM） |
| [20260830-nr-signal-display.md](20260830-nr-signal-display.md) | 已接入 | `AURORA_NR_SIGNAL_DISPLAY` | Plus：优化 5G 信号格（努比亚一类 SSRSRP 阈值） |
| [20260830-avium-four-settings.md](20260830-avium-four-settings.md) | 已接入 | `AURORA_AVIUM` | 便利建议 / 绝招 / 优化配置文件 / 轻量小窗 |
| [20260928-avium-lockscreen-aod.md](20260928-avium-lockscreen-aod.md) | 已接入 | `AURORA_AVIUM` / `AURORA_AVIUM_LOCKSCREEN` | 万象时钟 + 胶囊通知 + Alive AOD（摇一摇） |
| [20260906-nothing-interrupt-anim.md](20260906-nothing-interrupt-anim.md) | 接入中（文件夹打断就绪；等 Alphadroid bacon 空闲编模块；C5 阻塞） | `AURORA_NOTHING_INTERRUPT_ANIM` | Nothing OS 打断动画；独立 AuroraNothingLauncher，不改 Launcher3 |
| [20260822-rising-powermenu.md](20260822-rising-powermenu.md) | 已接入 | `AURORA_RISING_POWERMENU` | Rising seventeen Compose 电源菜单 + QS 磁贴 + bake 皮肤 |
| [20260906-alphadroid-personalizations.md](20260906-alphadroid-personalizations.md) | 已接通 | `AURORA_ALPHADROID_PERSONALIZATIONS` | AlphaDroid AlphaSettings + AlphaVisuals + ThemeEngine + Dynamic Bar/EdgeLight/UI Styles |
| [20260928-launcher-grid-customization.md](20260928-launcher-grid-customization.md) | 已接入 | `AURORA_SYSTEM` / `AURORA_ALPHADROID_PERSONALIZATIONS` | AlphaThemePicker 应用网格 + `grid_control` API |
| [20260824-voltage-launcher-lunaris-popup.md](20260824-voltage-launcher-lunaris-popup.md) | 已接入 | `AURORA_VOLTAGE_LAUNCHER_POPUP` | Voltage 桌面 + Lunaris 图标长按（模糊/分层） |
| [20261008-axion-workspace-options-popup.md](20261008-axion-workspace-options-popup.md) | 已接入 | `PLASMA_VOLTAGE_LAUNCHER_POPUP` | 桌面空白长按：Axion 分行圆角菜单（OptionsPopupView） |
| [20260825-gapps-reserved.md](20260825-gapps-reserved.md) | 已接入 | `CERRO_GAPPS_RESERVED` | recovery 刷 GApps：system/product 预留空闲 |
| [20260825-launcher-burnin.md](20260825-launcher-burnin.md) | 已接入 | `AURORA_LAUNCHER_BURNIN` | 桌面主页：手势小白条防烧屏开关（默认关） |
| [20260825-notification-bubbles.md](20260825-notification-bubbles.md) | 已接入 | `AURORA_NOTIF_BUBBLES` | 弹出通知走系统消息气泡 + 展开箭头左侧按钮 |
| [20260823-lunaris-launcher.md](20260823-lunaris-launcher.md) | 备用 | `AURORA_LUNARIS_LAUNCHER` | 整包 Lunaris Launcher（默认关） |
| [20261009-qs-compose-evox-sliders.md](20261009-qs-compose-evox-sliders.md) | 已接入 | `PLASMA_QS_SLIDERS` | Evo Material 竖滑条 + `qs_widget_*`（framework=3） |
| [20261011-evolutionx-dual-shade-qs.md](20261011-evolutionx-dual-shade-qs.md) | 已接入 | `AURORA_QS_STYLE` / `PLASMA_QS_EVO_DUAL` | EvolutionX QS 框架 + 竖/横 Separate/Combined xor dual shade |
| [20261011-evolutionx-qs-parity.md](20261011-evolutionx-qs-parity.md) | 已接入 | `AURORA_QS_STYLE` / `PLASMA_QS_EVO_DUAL` / `PLASMA_QS_SLIDERS` | fw=3 Plus 设置与 EvoX 对齐；样式门控 fw∈{1,3}；页脚/磁贴触感/动画消费者 |
| [20260827-infinity-qs-panel-style.md](20260827-infinity-qs-panel-style.md) | 已接入 | `AURORA_QS_STYLE` / `AURORA_PERSONALIZATIONS`（`QS_INFINITY=0`） | InfinityX QS 面板预设；Voltage 原生 Compose 钩子，不叠 dump |
| [20260829-multi-device-vs-cerro.md](20260829-multi-device-vs-cerro.md) | 审计 | 无（对照 `CERRO_*` / `AURORA_SYSTEM`） | 不含 cerro 设备树上 GitHub 时，哪些努比亚能力会跟进 SystemUI/Settings |
| [20260929-launcher-edge-swipe-app-index.md](20260929-launcher-edge-swipe-app-index.md) | 已接入 | `LAUNCHER_AVIUM_INDEX` | 桌面左右边缘下滑打开应用索引（Avium/Artist EdgeSwipe） |
| [20261009-avium-large-folders.md](20261009-avium-large-folders.md) | 已接入 | `LAUNCHER_AVIUM_LARGE_FOLDERS` | Avium 大文件夹网格/菜单（2×2+ span） |
| [20261010-axion-folder-resize.md](20261010-axion-folder-resize.md) | 已接入 | （同上脚本链） | Axion 弹性文件夹拖拽缩放（L 柄，非 widget 框） |
| [20261010-axion-pc-mode.md](20261010-axion-pc-mode.md) | 可用 | `PLASMA_AXPCMODE` | AxionOS PC Mode（QS/设置/本机桌面/Recents/HDMI 挂钩） |
| [20260930-axion-rising-launcher.md](20260930-axion-rising-launcher.md) | 树已备 / 编译阻塞 | `AURORA_AXION_LAUNCHER=0` | Rising 功能桌面真相源已拉取；与 Voltage 框架 ABI 不齐，默认关，改 cherry-pick |
| [20261001-kernelsu-system-grant.md](20261001-kernelsu-system-grant.md) | 已接入 | `AURORA_KSU_GRANT` | 系统替代越狱「提权+放宽」后跑 ksud late-load；user 上由 init 写 selinuxfs；成功看 module_live |
| [20261001-kernelsu-jailbreak-flow-research.md](20261001-kernelsu-jailbreak-flow-research.md) | 研究 / 设计 | （配套上条） | GhostLock + DFRoot 流程对照 → 无 CVE 系统授权设计 |
| [20261002-romhide-stock-baseline-dm-spoof.md](20261002-romhide-stock-baseline-dm-spoof.md) | 决策已记 / 未改代码 | `AURORA_ROM_HIDE` | 官机环境基线 + 敲定删除 dm-0..4 乱伪装 |
| [20261003-romhide-peers-sunos-neotric-pixelos.md](20261003-romhide-peers-sunos-neotric-pixelos.md) | 调研 | （对照） | Nameless/SunOS、NeotricOS、PixelOS 隐藏 vs Plasma |
| [20261003-qs-pulldown-gradient-about.md](20261003-qs-pulldown-gradient-about.md) | 已接入 | `AURORA_QS_STYLE` / `AURORA_BKA_HIDE` / `AURORA_KSU_GRANT` | 竖拉 QS 开关、渐变取色、隐藏列表、KSU 设置页、关于本机卡片 |
| [20261004-plasma-asset-generator.md](20261004-plasma-asset-generator.md) | 已接入 | 无（主机工具） | Shadertoy XtGGRt 极光 → logo + `bootanimation.zip` |
| [20261008-aurora-bootanim-z60u.md](20261008-aurora-bootanim-z60u.md) | 已接入 | `AURORA_BOOTANIMATION` | 默认开机动画换为 `AuroraAOSP-bootanim/phone-z60u`（1116×2480） |
| [20260929-systemui-restart-fix.md](20260929-systemui-restart-fix.md) | 已接入（待刷机验证） | `AURORA_PERSONALIZATIONS` / `AURORA_ALPHADROID_PERSONALIZATIONS` | 重启 SystemUI 按钮/对话框无响应：修 restart-process 死命令 + STATUS_BAR 权限 + kill 回退 |
| [20261129-oled-burnin-care.md](20261129-oled-burnin-care.md) | 已实现 / 编译通过（待真机验收） | `AURORA_OLED_BURNIN_CARE`（默认关） | OLED 扣放自适应防烧屏与均衡维护（低分辨率 RGB 累计应力热力图 + Doze 安全护栏 + Settings 预览） |
| [../qs-panel-expansion-squish-animation.md](../qs-panel-expansion-squish-animation.md) | 需求已确认 | `QS_PIXEL_SHADE_ANIMATION` | QS 下拉 squish；历史文档尚未迁入本目录 |
| [../infinityx-lunaris-auroraos-layers.md](../infinityx-lunaris-auroraos-layers.md) | 分层说明 | `AURORA_SYSTEM` / `RESTORE_LUNARIS_SYSTEMUI` / `QS_INFINITY` | 不是单功能，但是接入前必读 |
| [../PATCH-ONLY-REINSTALL.md](../PATCH-ONLY-REINSTALL.md) | 换机指南 | apply 全链 | 纯补丁重装 |

尚未拆成独立 `docs/features/*.md` 的能力（开关仍以 `aurora-patch-toggles.md` 为准）：UDFPS、AppJump、Avium 锁屏、Personalizations、Gboard 默认输入法、Launcher 主题图标等。后续改到某个功能时，再按模板补文档，不要空造一篇。
