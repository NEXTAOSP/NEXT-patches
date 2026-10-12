# Aurora 基础应用套件（aurora-apps）

| 项 | 内容 |
|----|------|
| 状态 | **music、calculator 已打样真机验证；dialer Expressive 底栏已实现（构建验证中）** |
| 日期 | 2026-10-07 |
| 开关 | `AURORA_BASICSUITE=1`（预留，尚未接线到 apply 链） |
| 上游基线 | VoltageOS 17（`source/`），产物为预装 priv-app + AuroraKit 换肤 |

## 1. 用户能看到什么

- 一套统一外观的系统基础应用：**电话、通讯录、短信、时钟、计算器、日历、天气、图库、文件管理器、音乐播放器**（10 个）。
- 全套统一：Material 3 / Material You 动态取色、毛玻璃表面、悬浮底栏、统一自适应图标。
- 真相源目录：仓库根 **`aurora-apps/`**（独立于 `vendor/plasmaos/`，因为产物是整 APK 工程，不是 source 补丁）。

## 2. 选型结论（2026-10-07 调研）

原则：**功能完整可用 > UI**。电话/通讯录/短信因此保留 Lineage 系栈（唯一支持 IMS/VoLTE/运营商视频通话的开源路线），其余 7 个用活跃开源应用做基座。

| 应用 | 基座 | license | 上游 | 选型理由 / 关键事实 |
|------|------|---------|------|---------------------|
| 电话 Dialer | LineageOS Dialer（`source/` 内置栈）+ AuroraKit 换肤 | Apache-2.0 | LineageOS/android_packages_apps_Dialer（2026-09 活跃） | **唯一保留 IMS/VT 视频通话的开源路线**。Fossify Phone、Koler 均不支持运营商视频通话；Koler 已停更（2024-12） |
| 通讯录 Contacts | LineageOS Contacts（内置栈）+ 换肤 | Apache-2.0 | LineageOS/android_packages_apps_Contacts | 与 Dialer/Telecom 深耦合；备选 you-apps/ConnectYou（Compose，2026-07） |
| 短信 Messages | LineageOS Messaging（内置栈）+ 换肤 | Apache-2.0 | LineageOS/android_packages_apps_Messaging | QKSMS 2023-06 停更；Fossify Messages（活跃）做备选，但 MMS/群发弱于 AOSP 栈 |
| 时钟 Clock | Fossify Clock | GPL-3.0 | FossifyOrg/Clock（706★，2026-10 活跃） | 闹钟/世界钟/计时器/秒表/小部件齐全；备选 AOSP DeskClock（已 M3 化） |
| 计算器 | **Vanilla** ✅已打样（2026-10-08 二换） | GPL-3.0 | sosauce/Vanilla（300★，2026-10 活跃） | M3 Expressive + Compose 动画（用户指定 UI 基准）；毛玻璃历史卡片；`org.auroraos.calculator`。OpenCalc/Multi-Calculator 归档于 apps/calculator-* |
| 日历 | Etar | GPL-3.0 | Etar-Group/Etar-Calendar（2607★，2026-10 活跃） | 原生走 CalendarProvider（系统日历硬要求）；备选 Fossify Calendar（自有 DB） |
| 天气 | Breezy Weather | LGPL-3.0 | breezy-weather/breezy-weather（11607★，2026-10 活跃） | 多天气源（含中国源）、预警、AQI、小部件 |
| 图库 | Fossify Gallery | GPL-3.0 | FossifyOrg/Gallery（3762★，活跃） | 编辑/视频/回收站/隐藏齐全 |
| 文件管理器 | Material Files | GPL-3.0 | zhanghai/MaterialFiles（9148★，2026-09 复活） | SAF/root/OTG/压缩全有；备选 Fossify File-Manager |
| 音乐播放器 | **PixelPlayerOSS**（2026-10-08 更换） | GPL-3.0 | PixelPlayerHQ/PixelPlayerOSS（243★，2026-10 活跃） | 原 Gramophone 与 ROM 预装"留声机"同源且功能偏少；PixelPlayer 的官方 FOSS 版（无 QQ/网易云/Gemini 等闭源件），FFmpeg/无缝/交叉淡入/歌词/均衡器/自托管流媒体 |

UI 基建：**AuroraKit**（`aurora-apps/AuroraKit/`，Compose 库）= M3 动态取色主题 + Haze 毛玻璃（chrisbanes/haze，Apache-2.0，2026-10 活跃）+ 悬浮底栏组件。Haze API 只允许在 AuroraKit 里出现，应用侧只用包装层。

## 2.5 打样结果（music → PixelPlayerOSS，2026-10-08）

- 基线 + Aurora 定制版均真机验证通过（NX721J / VoltageOS 17）
- 产物：`apps/music/upstream/app/build/outputs/apk/debug/app-debug.apk`
  （`org.auroraos.music.debug` / label "Music" / Aurora tonal 图标）
- 毛玻璃（Haze 1.6.10）：悬浮导航栏 + 折叠态迷你播放器磨砂，展开播放页实底；
  真机确认内容滑入条下后完全雾化
- 重放：`bash aurora-apps/setup-app.sh music` 幂等（文本补丁 + 图标按名部署），
  已在临时 clone 演练；补丁 `patches/0001-aurora-frosted-floating-player.patch`
- 旧 Gramophone 基座归档 `apps/music-gramophone/`（含其 frosted patch，仅参考）
- 踩坑见 `docs/TROUBLESHOOTING.md`（Gramophone 撞车/Reflections、JBR daemon 钉死、
  HazeMaterials 包名、二进制不进 diff、演练须用临时 clone）

## 3. 目录结构

```
aurora-apps/
├── README.md              # 总览与构建顺序
├── setup-app.sh           # clone 基座 + 打本地补丁的入口脚本
├── AuroraKit/             # 共享 UI 库（Compose M3 + Haze + 悬浮底栏）
├── icons/                 # 统一图标管线：glyphs/*.svg + gen_icons.py
└── apps/<name>/           # 每应用：BASE.md（基座说明）、patches/、upstream/（clone 产物，不入 git）
```

## 4. 接入 ROM 的方式（规划）

1. 每应用构建出 `release` APK → 产物放 `devices/nubia/cerro/prebuilts/aurora-apps/<name>/`。
2. `voltage_cerro.mk` 按 `AURORA_BASICSUITE=1` 加 `PRODUCT_PACKAGES`（预装 priv-app，platform 签名）。
3. 电话/通讯录/短信：替换的是预装列表中的 Lineage 应用为**同栈换肤版**，`/etc/permissions` 的 default role 不变。
4. 免费无 key 天气源默认 Open-Meteo；中国源（和风/彩云）留 key 给用户自配。

## 5. 搜索关键词

`aurora-apps`、`AuroraKit`、`AURORA_BASICSUITE`、`FloatingBottomBar`、`auroraGlass`

## 6. 相关文档

- 总览：`aurora-apps/README.md`
- 各应用基座说明：`aurora-apps/apps/<name>/BASE.md`
- 开关：`docs/aurora-patch-toggles.md`（`AURORA_BASICSUITE`）
