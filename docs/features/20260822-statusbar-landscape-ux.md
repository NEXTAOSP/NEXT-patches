# 横屏通知背景 / 状态栏摄像头占位 / 隐私指示器占位

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链（含 2026-08-22 bugfix） |
| 日期 | 2026-08-22 |
| 开关 | 随 `AURORA_SYSTEM` / `AURORA_PERSONALIZATIONS` |
| 上游基线 | VoltageOS 17（`source/`） |

## 1. 用户能看到什么

- **QS/Shade 通知堆叠背景**：已强制去掉（横竖屏、全部样式）；设置开关已删。锁屏通知 scrim 保留。
- **横屏摄像头占位**：默认关。开关在 **AuroraAOSP Plus!** 首页以及 **外观**。打开后横屏在镜头侧为**应用窗口和状态栏**加约 93px 占位（`DisplayFrames` + `StatusBarContentInsetsProvider`）
- **隐私指示器占位**：0–40 dp，写入 `Settings.System`，改完立即生效，重启保持

## 2. 横屏空隙根因（cerro UDC）

Vendor RRO `FrameworksResTarget_Vendor`：

- `config_mainBuiltInDisplayCutout` ≈ 空路径
- **`config_mainBuiltInDisplayCutoutRectApproximation`** = 约 68×93 顶矩形
- `config_fillMainBuiltInDisplayCutout` = true

仅靠 SystemUI 里 `effectiveCutout=null` **不够**：Settings / QS 等仍吃 WindowInsets 的 DisplayCutout safe inset，左侧黑条来自框架级 cutout。

修复：`patch_cerro_clear_udc_cutout.py` **仅**清空 RectApproximation（保留 `fill=true`）。前摄开启时 SystemUI 走 `config_frontBuiltInDisplayCutoutProtection` 画黑色 UDC 圆；`fill=false` 会让 `DisplayCutoutBaseView` 跳过绘制，前摄避让失效。  
占位开关打开时：
- SystemUI `StatusBarContentInsetsProvider` 横屏人工加 93px 侧边距
- `DisplayFrames` 给所有窗口加同侧 display-cutout inset（`patch_display_frames_land_cutout.py`）
开关在 Plus 首页（`aurora_features_dashboard.xml`）和外观页。

## 3. 隐私占位：为何要转屏 / 重启变 20

1. **即时**：旧实现只清 insets 缓存；`PhoneStatusBarView` 只在 cutout/config 变化时刷新 padding。  
   → `patch_statusbar_insets_live_refresh.py`：insets 变化时 `refreshContentInsets()`。
2. **持久**：曾用 `Settings.Secure`；自定义 key 易丢，缺省硬编码 20。  
   → 改 `Settings.System` + `SystemSettingSeekBarPreference`；缺省读 dimen；启动时从 Secure 迁移一次。

## 4. A16 vs A17 隐私指示器（`source-ascp` vs `source`）

| 点 | A16（ascp） | A17（Voltage） |
|----|-------------|----------------|
| 状态栏侧向预留 | `ongoing_appops_dot_min_padding` 20dp | 同 dimen；Plasma 改为可调 System 值 |
| PrivacyDot | ~788 行，四角 window | ~796 行，逻辑基本相同 |
| Chip 动画 | 另有 MultiDisplay chip controller | 单显示 chip controller |
| 点直径 | 6dp | 6dp |
| 位置 | 跟 content insets / RTL | 同；A17 多 display-aware ViewModel |

体感差异多半来自 A17 状态栏/QS 约束 + cerro 的 cutout 矩形把整侧顶开，而不只是圆点本身。

## 5. 真相源

| 路径 | 角色 |
|------|------|
| `vendor/auroraos/systemui/patches/patch_cerro_clear_udc_cutout.py` | 清空 UDC 全局 cutout 矩形 |
| `…/patch_udc_camera_protection.py` | 全屏软件层画前摄黑点（保留缩放/人脸 rim 动画）；不恢复横屏 cutout 矩形 |
| `…/patch_status_bar_insets_settings.py` | System 开关 + 状态栏 reserve + 隐私 dp |
| `…/patch_display_frames_land_cutout.py` | 横屏应用窗口 cutout inset + 改设置立即 relayout |
| `…/patch_statusbar_insets_live_refresh.py` | 改设置立即刷状态栏 |
| `vendor/auroraos/personalizations/res/xml/aurora_features_dashboard.xml` | Plus 首页开关 |
| `vendor/auroraos/personalizations/res/xml/aurora_appearance.xml` | 外观页开关 |

## 6. Keys

| Key | 表 | 默认 |
|-----|-----|------|
| `aurora_sb_land_cutout_reserve` | System | 0 |
| `aurora_privacy_dot_min_padding` | System | dimen（多为 20） |

隐私 min padding 与 Voltage/AOSP 一致：LTR 只作用在 **end（右）**；不要为 UDC 空 cutout 左右对称 pad。

## 7. 验证

- 横屏、占位关：Settings / QS / 普通应用镜头侧无大块黑空
- 占位开：状态栏**和**应用窗口镜头侧有预留
- Plus 首页能直接开关，无需进外观页
- 拖动隐私 dp：无需转屏；重启后保持
