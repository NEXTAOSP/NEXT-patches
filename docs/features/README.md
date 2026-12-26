# AuroraAOSP 功能文档索引

每个功能一篇开发文档，供其他 agent 在不读原聊天的情况下把功能重新打进 AOSP。

- 新功能：复制 [`_TEMPLATE.md`](_TEMPLATE.md) → `<id>-<slug>.md`，填完后在下表加一行。
- 工作流：仓库根目录 [`AGENTS.md`](../../AGENTS.md)
- 排障：[`../TROUBLESHOOTING.md`](../TROUBLESHOOTING.md)
- 开关：[`../aurora-patch-toggles.md`](../aurora-patch-toggles.md)

## 索引

- [NEXTAOSP 系统更新修复与 Infinity-X 17 更新 UI 完整移植](20261225-infinityx-updater-ui-and-ota-fix.md) — 修复自建 HTTP OTA 源解析、本地更新导入、SELinux 属性标签并完整移植 Infinity-X 17 更新 UI（2026-12-25）
- [PixelMotionSuite v2.6 全量内置、Prism 深度自定义化与系统入口设计](20261225-pixelmotionsuite-v26-prism-design.md) — 基于上游 v2.6 的 28 项功能清单、Prism Schema 扩展、Prism Studio 配置页架构与系统多入口映射（2026-12-25）
- [NEXTAOSP 未完成与未接入功能清单](20261224-nextaosp-incomplete-features.md) — 当前基线的部分接入、已有未接入、旧 uwu 功能和构建重放缺口总表（2026-12-24）
- [按应用安装来源自动配置新应用的代理策略](20261224-proxy-install-source-auto-rules.md) — 新装用户应用按 installer/initiating/originating 来源自动写入 VPN 隐藏与代理分流名单（2026-12-24）
- [锁屏液态玻璃与锁屏能力审计](20261204-lockscreen-audit.md) — 八处光学/落位错误、挂载矩阵、锁屏缺失能力清单、修复顺序与验收标准（2026-12-04）

2026-11-12 起的条目基于 uwuAOSP 17.0 上游基线开发，项目品牌、产品目标、系统属性与构建输出统一为 **AuroraAOSP / aurora**（详见 [20261207-auroraaosp-rebrand-about-livedisplay.md](20261207-auroraaosp-rebrand-about-livedisplay.md)）。旧版历史条目的状态对应其原基线，保留历史原貌。新版范围见 [重建设计](../AURORA-REBUILD.md)。

| 文档 | 状态 | 开关 | 说明 |
|------|------|------|------|
| [20261225-infinityx-updater-ui-and-ota-fix.md](20261225-infinityx-updater-ui-and-ota-fix.md) | 源码接入 / `Updater` 与 `selinux_policy` 编通 / `aapt2` 与 DEX 校验通过 / 真机未验收 | 系统设置 → 系统 → 系统更新（`com.voltage.updater`） | 移植 Infinity-X 17 更新 UI、支持自建 HTTP `releases.json` 与传统格式双解析、修复本地更新导入与 SELinux 属性标签 |
| [20261225-pixelmotionsuite-v26-prism-design.md](20261225-pixelmotionsuite-v26-prism-design.md) | M1 契约/Studio/入口编通（M2–M5 待实施；真机未验收） | Prism Studio (`MOTION_STUDIO` / `APPEARANCE_STUDIO`) + `system.{motion,corners,navigation,status_icons}.v1` | PixelMotionSuite v2.6 全量去 Xposed 源码内置方案、Prism 高度自定义 Schema 扩展、Studio 原版配置页与系统各功能直达入口映射 |
| [20261224-hide-applist-auto-xposed.md](20261224-hide-applist-auto-xposed.md) | 源码接入 / 静态检查通过 / 未编译 / 真机未验收 | Spoofing → 隐藏应用 → 自动隐藏 Xposed 模块（默认开启） | 识别声明 Xposed 模块元数据的应用并自动纳入隐藏列表，可开关；自动项不写入手工名单 |
| [20261211-zerotier-account-server.md](20261211-zerotier-account-server.md) | 源码接入 / 主机与浏览器端到端通过 / VPS 443 直连部署 / AuroraProxy 真机注册与恢复通过 | AuroraProxy “账户”页 | 单端口 ZeroTier 信息托管：IMEI+序列号识别、账号最多 10 台、RSA 信封、代理应用自动入网 |
| [20261210-aurora-autobackup.md](20261210-aurora-autobackup.md) | 源码接入 / 主机测试通过 / Android 快速编译与签名 APK 通过 / Soong 待重试 / 真机未验收 | `AuroraBackup` 产品包 | 独立 ZeroTier 目录定时备份：手机 App + Go 主机接收端，增量/续传/快照恢复 |
| [20261209-clock-glass-and-animation-fix.md](20261209-clock-glass-and-animation-fix.md) | 源码修复 / 编译 / 真机未验收 | Prism 时钟玻璃相关 | 时钟液态玻璃 + 时钟动画缺陷修复 + 熄屏反向飞行；补丁组 `patches/uwu/clock-glass-fix`（已归档到 `backups/mcode-20261210/`） |
| [20261213-aurorazt-recovery-official-ota-homepage.md](20261213-aurorazt-recovery-official-ota-homepage.md) | 服务端已部署 / 客户端编译 / 真机未验收 | AuroraZT 后台开关；Updater URL | AuroraZT 清数据自动重绑、JobScheduler 2 分钟/3 小时恢复、官方维护、在线 OTA、官网 |
| [20261210-key-mapping-plan.md](20261210-key-mapping-plan.md) | 源码接入 / 编译中 / 真机未验收 | 无编译开关；`Settings.Secure.aurora_keymap` | 系统级按键映射（短/长/双击、息屏、无无障碍）+ 实体键边缘反馈 + 软件三态警报滑块 + JSON 导出导入 |
| [20261208-env-hide-landscape.md](20261208-env-hide-landscape.md) | 调研完成 / 未接入 | — | 类原生环境隐藏开源项目选型（六层模型、2026-12-08 星数与活跃度、中国应用检测面、已失效项目） |
| [20261208-env-hide-plan.md](20261208-env-hide-plan.md) | 实施中（release 构建 / 真机待验收） | 无编译开关；`Settings.Secure.hide_applist` | 春秋检测项的 ROM 侧修复、KSU 属性收敛、HideAppList 移植；HAL 包名与 keybox/TEE 项明确留待/阻塞 |
| [20261208-hide-applist.md](20261208-hide-applist.md) | 源码接入 / 待编译与真机验收 | 无（默认空名单） | Neoteric `HideAppListUtils` 移植：按目标包过滤 `PackageManager` 可见性，系统/桌面/自身豁免；设置页在 Spoofing 分组 |
| [20261207-prism-md3e-official-theme.md](20261207-prism-md3e-official-theme.md) | 源码接入 / 编译通过 / 真机待验收 | Prism 默认主题（无独立开关） | 官方 Compose Material 3 Expressive 主题：官方 48 角色 + HCT 取色、Monet 壁纸取色、正确深浅色、Typography/Shapes/MotionScheme 全量接入 |
| [20261207-prism-icon-font-and-system-icons.md](20261207-prism-icon-font-and-system-icons.md) | 源码接入 / Soong 整包 APK 产出并核对 / 真机待验收 | Prism 默认主题能力 | 主题包图标字体（`iconFont`/`iconMap`，默认内置 Material Symbols 子集）与系统全局图标库导入（类 PUI，`system.icons.v1` + Studio 导入 ZIP） |
| [20261207-auroraaosp-rebrand-about-livedisplay.md](20261207-auroraaosp-rebrand-about-livedisplay.md) | 编译通过（真机待验收） | `patches/uwu/aurora-branding/` | 全链路品牌统一为 AuroraAOSP / aurora（文档、构建、属性、SELinux、UI、Updater）、关于本机极光卡片与模糊壁纸深浅色背景、LiveDisplay 彩蛋图 |
| [20261202-prism-engine-repair.md](20261202-prism-engine-repair.md) | 源码修复 / 四应用构建通过 / Studio 切换通过 | `apply-uwu-prism-all.sh` | 修复 `JsonObject` 序列化导致主题无法发布；发布缓存、系统暂存告警、壁纸恢复；补全 Settings/Launcher/SettingsExt 宿主 |
| [20261203-prism-system-channels.md](20261203-prism-system-channels.md) | 源码接入 / 编译通过 / 真机待验收 | `apply-uwu-prism-consumers.py` | 补齐 `system.icons/qs_header/udfps/haptics` 与系统 UI 音效的消费端；含 Launcher 图标、UDFPS 多帧动画与音效热重载 |
| [20261202-liquid-glass-launcher.md](20261202-liquid-glass-launcher.md) | 源码接入 / 待真机验收 | `aurora_qs_glass` | Launcher Home/All Apps 搜索栏实时折射液态玻璃；闭源 Google 应用边界说明 |
| [20261203-upstream-a17-lockscreen-audit.md](20261203-upstream-a17-lockscreen-audit.md) | 调研完成 / 可复用源已定位 | — | Penguin/Rising A17 现成锁屏时钟、天气、深度壁纸与液态玻璃盘点；EvoX 本地缺 SystemUI |
| [20261202-prism-lockscreen-theme.md](20261202-prism-lockscreen-theme.md) | 源码接入 / 构建通过 / 真机待验收 | `system.lockscreen.v1` | 把 Axion 锁屏小组件布局纳入 Prism 主题包；声明式列/行/间距/圆角/对齐 |
| [20261202-axion-lockscreen-port.md](20261202-axion-lockscreen-port.md) | 锁屏小组件源码接入并构建通过 / AxClock 等未接入 / 真机待验收 | — | 锁屏小组件已接入并构建；AxClock/深度壁纸/QuickLook 仍为 A16→A17 阻塞项 |
| [20261129-thermal-runaway-guard.md](20261129-thermal-runaway-guard.md) | 源码已接入 / 独立补丁就绪 / 真机待验收 | `aurora_thermal_guard_enabled`（默认开） | 过热快速升温主动保护：多源温度融合、充电专项防误报、活跃操作抑制、1分钟通知→60秒不回退倒计时自动关机与自定义静默期 |
| [20261129-cerro-qdcm-shadow.md](20261129-cerro-qdcm-shadow.md) | 源码接入 / 真机待验收 | `CERRO_QDCM_SHADOW` | Z60 Ultra PLUS 面板暗部校准 |
| [20261129-prism-engine-integration.md](20261129-prism-engine-integration.md) | Soong 源码准备 / 待编译 | `prepare-uwu-prism-engine.py` | Prism Core、Runtime 和内置应用覆盖口径 |
| [20261129-prism-system-font.md](20261129-prism-system-font.md) | 源码接入 / 真机未验收 | `patches/uwu/prism-font` | 导入系统字体和恢复默认 |
| [20261127-aurora-alive-wallpaper.md](20261127-aurora-alive-wallpaper.md) | 源码接入 / 主机测试通过 / 真机未验收 | `patches/uwu/alive-wallpaper`（`aurora_alive_wallpaper_style`） | Alive 静态壁纸：17 款转场、陀螺仪/重力视差光栅闪卡液态、触摸涟漪、VSync 帧调度、桌面翻页偏移与灵敏度/息屏动效设置 |
| [20261124-digital-health-purpose.md](20261124-digital-health-purpose.md) | 源码已接入 / 未进产品包 | `AURORA_DIGITAL_HEALTH=0` | 打开选定应用前询问用途，确认后以可拖动悬浮窗显示 |
| [20261122-pixel-motion-suite.md](20261122-pixel-motion-suite.md) | 参考已入库；Motion 清单已定稿 | 拟议 `LAUNCHER_PIXEL_MOTION` 等 | PixelMotionSuite 原生移植总览（分阶段验收） |
| [20261122-pixel-motion-suite-motion-checklist.md](20261122-pixel-motion-suite-motion-checklist.md) | 移植进行中 | `LAUNCHER_PIXEL_MOTION=1` | 范围 1 Motion 勾选表；helpers+回桌弹簧/15° fling 已接线，打开/workspace/page/分层/设置待接 |
| [20261122-skyward-recovery.md](20261122-skyward-recovery.md) | Cerro 验收中 | `--skyward` | 从 Android 设备树构建 Skyward recovery |
| [20261123-skyward-maintenance.md](20261123-skyward-maintenance.md) | 部分接入 | `--skyward` | Root 模块、Recovery 凭据、分区提取、备份与刷入 |
| [20261123-auroralynx-md3e.md](20261123-auroralynx-md3e.md) | 源码接入 / 主机测试 395 项通过 / 真机未验收 | `--skyward` | MD3E 与 Miuix：状态层按压、开关/滑块、Android 17 预测式返回、壁纸取色与预览 |
| [20261124-auroralynx-sukisu-theme.md](20261124-auroralynx-sukisu-theme.md) | 方案，实现已移出构建 | `--skyward` | SukiSU 主题包、外观组件和主题商店接口移植 |
| [20261124-auroralynx-vnc.md](20261124-auroralynx-vnc.md) | 源码接入 / 主机测试通过 / 真机未验收 | `--skyward` | Recovery 内嵌 vnc-rs 客户端，显示另一台电脑上的画面 |
| [20261124-auroralynx-mobile.md](20261124-auroralynx-mobile.md) | 源码接入 / 主机测试通过 / 真机未验收 | `--skyward` | Recovery 移动网络：从 AOSP `modules.load` 和已安装调制解调器助手生成，无需按机型手写 toml |
| [20261124-auroralynx-openai-agent.md](20261124-auroralynx-openai-agent.md) | 源码接入 / 主机测试通过 / 真机未验收 | `--skyward` | 用户自填 OpenAI 兼容接口，助手可查状态、列目录并执行命令 |
| [20261124-auroralynx-zerotier.md](20261124-auroralynx-zerotier.md) | 源码接入 / 主机 UI 测试通过 / 真机未验收 | `--skyward` | Recovery 加入 Aurora 互联同一张 ZeroTier 网 |
| [20261124-zerotier-share.md](20261124-zerotier-share.md) | 源码接入 / Recovery 主机测试通过 / 互联 APK 未重编 / 真机未验收 | 互联覆盖层；`--skyward` | ZeroTier 分享串与二维码，重置和 recovery 复用已授权节点 |
| [20261122-neoteric-hide-developer-status.md](20261122-neoteric-hide-developer-status.md) | 源码接入 / 待统一构建 | `patches/uwu/neoteric-hide-developer-status` | 按 Neoteric 按应用隐藏开发者/ADB 状态；保留 uwu Keybox/PIF |
| [20261122-uwu-neoteric-aospa-hide-compare.md](20261122-uwu-neoteric-aospa-hide-compare.md) | 对照已记录 | — | uwu 17.0.182 vs Neoteric bka vs aospa-shadedark；Keybox/PIF 利弊 |
| [20261115-per-app-rom-hide-plan.md](20261115-per-app-rom-hide-plan.md) | **已退役 (superseded)** | `patches/uwu/custom-rom-hide`（禁止 apply） | 由 HideDeveloper 路线取代；勿再接入 |
| [20261113-rotation-suggestions.md](20261113-rotation-suggestions.md) | 源码接入 / 待统一构建 | `show_rotation_suggestions` | 复用上游旋转建议，提供设置开关 |
| [20261113-app-downgrade.md](20261113-app-downgrade.md) | 源码接入 / 待统一构建 | `pm_downgrade_allowed` | 管理员控制应用版本降级，保留签名和系统版本限制 |
| [20261113-clock-seconds.md](20261113-clock-seconds.md) | 源码接入 / 待统一构建 | `clock_seconds` | 复用 SystemUI 时钟显秒消费者 |
| [20261113-network-activity.md](20261113-network-activity.md) | 源码接入 / 待统一构建 | `aurora_hide_network_activity` | 统一隐藏 WLAN/移动数据箭头及其容器 |
| [20261113-nfc-sounds.md](20261113-nfc-sounds.md) | 源码接入 / 待统一构建 | `aurora_nfc_sounds_enabled` | NFC 服务成功/失败提示音，按当前用户生效 |
| [20261112-qs-liquid-glass.md](20261112-qs-liquid-glass.md) | 首个区域接线 / 待统一构建 | `aurora_qs_glass` | 类原生 QS 实时后景折射和色散 |
| [20261114-screenshot-frame.md](20261114-screenshot-frame.md) | 源码接入 / 待统一构建 | Prism 截图操作 | 通用带壳预览和 PNG 导出 |
| [20261114-app-clones.md](20261114-app-clones.md) | 源码接入 / 待统一构建 | 系统分身资料 | 创建和删除应用分身 |
| [20261114-volume-key-mapping.md](20261114-volume-key-mapping.md) | 音量键接线 / 待统一构建 | 音量键音乐控制 | 熄屏长按媒体动作、振动和提示音 |
| [20261114-penguin-dex.md](20261114-penguin-dex.md) | 外屏接线 / 待统一构建 | uwu 外接桌面 | 手机触控板、桌面控制面板和外屏 Dock |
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
| [20261018-coloros-folder-spring.md](20261018-coloros-folder-spring.md) | 已接入 | `LAUNCHER_COLOROS_FOLDER_SPRING`（挂 large-folders apply） | ColorOS 17 文件夹开合弹簧刚度/阻尼 → `FolderSpringAnimatorSet` |
| [20261018-coloros-app-transition-spring.md](20261018-coloros-app-transition-spring.md) | 已接入 v2 | `LAUNCHER_COLOROS_APP_TRANSITION_SPRING` | ColorOS 开合/打断 ji.p / 预见式 ji.q / 开 580ms |
| [20261018-coloros-content-expand.md](20261018-coloros-content-expand.md) | 已接入 | SystemUI spring 补丁 | 内容原位放大 400/1.12 |
| [20261018-coloros-predictive-back-all-apps.md](20261018-coloros-predictive-back-all-apps.md) | 已接入 | `predictive_back_always_enforce=1` | 全应用预见式返回 |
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
| [20261206-aurora-display-optics.md](20261206-aurora-display-optics.md) | 已实现 / 增量 OTA 编译通过（待真机验收） | `patches/uwu/display-optics`（默认全关） | 伪 DC 调光（系统 CTM 通用 + 硬件节点自动探测）、极暗模式（安全护栏 + QS 磁贴）与屏幕颜色校准（刷新率校准 + PCHIP 交互式亮度曲线） |
| [20261206-volume-panel-and-power-menu-prism.md](20261206-volume-panel-and-power-menu-prism.md) | 已实现 / 增量 OTA 编译通过（待真机验收） | `patches/uwu/volume-power-prism`（音量面板默认原生 / 电源菜单默认 Compose 网格） | PenguinOS 五样式音量面板 + RisingOS/EvoX 可自定义网格电源菜单（拖拽缩放/高级重启/手电筒/区域截屏），全量接入 Prism Engine 液态玻璃与 Studio/uwuSettingsExt |
| [../qs-panel-expansion-squish-animation.md](../qs-panel-expansion-squish-animation.md) | 需求已确认 | `QS_PIXEL_SHADE_ANIMATION` | QS 下拉 squish；历史文档尚未迁入本目录 |
| [../infinityx-lunaris-auroraos-layers.md](../infinityx-lunaris-auroraos-layers.md) | 分层说明 | `AURORA_SYSTEM` / `RESTORE_LUNARIS_SYSTEMUI` / `QS_INFINITY` | 不是单功能，但是接入前必读 |
| [../PATCH-ONLY-REINSTALL.md](../PATCH-ONLY-REINSTALL.md) | 换机指南 | apply 全链 | 纯补丁重装 |

尚未拆成独立 `docs/features/*.md` 的能力（开关仍以 `aurora-patch-toggles.md` 为准）：UDFPS、AppJump、Avium 锁屏、Personalizations、Gboard 默认输入法、Launcher 主题图标等。后续改到某个功能时，再按模板补文档，不要空造一篇。
- [Prism 锁屏时钟与天气](20261203-prism-lockscreen-clock-weather.md) — ClockStyle ViewStub 修复、94 款表盘选择页、OmniJaws 天气接线（2026-12-03）
- [Prism 通道覆盖与移植状态审计](20261203-prism-coverage-and-port-status.md) — 8 能力×消费端矩阵、不完整项、深度壁纸/液态玻璃可行性（2026-12-03）
- [锁屏收口 · 液态玻璃 · 深度壁纸](20261203-prism-lockscreen-glass-depth.md) — reserved 通道、天气设置页、Scene 互斥、手选表盘优先、音效发送方校验、PrismLiquidGlass（AGSL 折射）、深度壁纸 Compose 页（2026-12-03）；20261204 真机回填见 §9.1（C3 Scene 渲染、B 锁屏板、C4 按下动画未验收）
- [液态玻璃 v2：Region Glass 花屏修复 + HyperLight/Kyant0](20261207-liquid-glass-region-glass-v2.md) — 取证旧 system 镜像缺 Region Glass、QS 整窗摩尔纹；单 pass 区域玻璃、纯模糊、双风格光学与逐面验收（2026-12-07）
- [液态玻璃 v3：真实场景时钟、QS 全量覆盖、Uwu 磁贴、音量/搜索与熄屏时钟动画](20261208-liquid-glass-v3-clock-real-scene-qs-completeness.md) — 时钟 SDF SurfaceControl 真实背景、QS 裁剪/全部件、圆形磁贴、音量全样式、Launcher 搜索 v2、熄屏飞回、分面着色强度（2026-12-08）
