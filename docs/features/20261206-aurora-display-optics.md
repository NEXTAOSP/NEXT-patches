# 伪 DC 调光、极暗模式与屏幕颜色校准（Aurora Display Optics）

| 项 | 内容 |
|----|------|
| 状态 | 已实现 / 主机测试通过 / 增量 OTA 编译通过（待真机验收） |
| 日期 | 2026-12-06 |
| 开关 | 默认全部关闭；用户可在「设置 → 显示」与快捷设置磁贴启用 |
| 上游基线 | uwuAOSP 17.0.182（`patches/uwu/display-optics/`） |

---

## 1. 功能概览

一套统一的 `system_server` 显示光学与色彩控制引擎（`AuroraDisplayOpticsController`），在 `DisplayTransformManager` 与 `DisplayPowerState` 之间最小化接入，覆盖三项能力且互不冲突：

1. **防频闪（伪 DC 调光 / Pseudo-DC Dimming）**
   - **双后端自动适配**：
     - **系统色彩矩阵伪 DC（全机型通用，推荐）**：当请求亮度低于可调阈值（默认 `75%`，`20%–100%` 可调；最低可见下限默认 `4%`，`2%–25%` 可调；过渡伽马默认 `2.00`，`1.00–2.80` 可调，匹配 OLED 物理 $b^{\sim 2.2}$ 亮度曲线）且屏幕处于 `STATE_ON` 时，在 `DisplayPowerState` 将面板物理背光锁定在阈值之上，并同步通过 SurfaceFlinger 硬件色彩矩阵（`LEVEL_COLOR_MATRIX_AURORA_DC_DIMMING = 240`）按平滑感知曲线调暗画面。
     - **伪 DC 专属完整颜色补偿**：支持 R/G/B 增益、色温偏移（冷↔暖）、绿/洋红偏移（去绿↔偏绿）、饱和度与「随调暗深度平滑渐入」开关，并内置中性灰阶/色卡 + **按住对比原色** / **0.5 秒自动交替对比**。
     - **硬件内核 DC 调光（自动探测）**：开机自动探测常见开源内核 DC 调光 sysfs 节点，硬件写入失败自动回退至色彩矩阵伪 DC。
   - **快捷设置磁贴**：`AuroraPseudoDcTileService` 一键开关。

2. **极暗模式（Aurora Ultra Dim）**
   - 独立 SurfaceFlinger 色彩矩阵层级（`LEVEL_COLOR_MATRIX_AURORA_EXTRA_DIM = 255`），可与夜览、伪 DC、颜色校准无缝叠加。
   - 平滑指数感知曲线（强度 0%–95%），突破屏幕最低硬件亮度，截屏保持正常亮度。
   - **防黑屏安全护栏**：硬性最低亮度底线（默认 3%，2%–20% 可调）+ **重启后自动关闭极暗**（默认开启）。
   - **快捷设置磁贴**：`AuroraExtraDimTileService` 一键开关。

3. **屏幕颜色校准（Screen Color Calibration）**
   - 独立色彩矩阵层级（`LEVEL_COLOR_MATRIX_AURORA_COLOR_CALIBRATION = 135`），中性状态下矩阵为 `null`（零 HWC 开销），自动高光归一化（绝不溢出截断）。
   - **亮度颜色校准（带交互式曲线）**：5 控制点（0% / 15% / 35% / 65% / 100%）独立 R / G / B 曲线，采用 **Fritsch-Carlson 单调三次样条（PCHIP）** 插值（$C^1$ 平滑且严格单调不超调），设置页提供实时可拖拽曲线编辑器 `AuroraColorCurveView` 与当前亮度准星。
   - **刷新率颜色校准**：通过 `Display.getSupportedModes()` 动态发现设备全部刷新率（不写死机型），监听 `DisplayManager.DisplayListener` 实时切换；支持每档刷新率独立调节 R / G / B 增益、色温偏移（冷↔暖）、绿/洋红偏移（去绿↔偏绿）、Rec.709 亮度保持饱和度，并支持中间刷新率（如 LTPO 过渡档位）线性插值。
   - **快速预设**：标准还原、OLED 低亮度去绿、护眼暖白曲线、影院自然。

---

## 2. 源码与补丁落点

| 角色 | 路径 |
|------|------|
| 补丁系列 | `patches/uwu/display-optics/{series.json,frameworks-base.patch,settings.patch}` |
| 重放脚本 | `scripts/apply-uwu-display-optics.py`（支持 `check` / `apply` / `revert`） |
| 主机测试 | `scripts/test-uwu-display-optics.py`（`AuroraDisplayOpticsMath` 全量单测 + 补丁 `check`） |
| `system_server` 核心 | `source/frameworks/base/services/core/java/com/android/server/display/color/AuroraDisplayOptics{Math,Internal,Controller}.java` |
| 上游最小触碰点 | `DisplayTransformManager.java`（+3 level 常量）、`ColorDisplayService.java`（生命周期/LocalService/dump）、`DisplayPowerState.java`（`DEFAULT_DISPLAY` 背光变换钩子） |
| Settings UI | `source/packages/apps/Settings/src/com/android/settings/display/Aurora{DisplayOpticsHelper,PseudoDc*,ExtraDim*,ColorCalibration*,ColorCurve*}.java` |
| 设置入口 | `设置 → 显示 → 防频闪（伪 DC 调光） / 极暗模式 / 屏幕颜色校准` |
| 诊断命令 | `adb shell dumpsys color_display`（含 `Aurora Display Optics:` 状态段） |

---

## 3. 验证记录

- **主机端单元测试与补丁重放校验**：`python3 scripts/test-uwu-display-optics.py` 通过（覆盖伪 DC 阈值钳位与连续性、极暗指数曲线与安全底线、PCHIP 单调样条无超调、刷新率插值、4×4 校准矩阵高光归一化、序列化容错、补丁 `check`）。
- **增量 OTA 构建**：随 `uwu_cerro-cp2a-user` `otapackage` 编译并核对退出状态与产物。
- **待真机验收**：
  1. 默认全关时亮度调节、息屏、AOD、截屏、刷新率切换与原生一致。
  2. 开启伪 DC 调光并拉低亮度低于阈值，验证 `dumpsys color_display` 中 `hardware` 锁在阈值、`dcScale < 1.0` 且肉眼无闪烁跳变、截屏亮度正常、息屏/AOD 正常熄灭。
  3. 开启极暗模式拖动强度滑杆，验证平滑变暗、不低于安全底线、重启后自动关闭。
  4. 开启屏幕颜色校准，分别测试拖拽亮度曲线节点与切换刷新率（如 60Hz ↔ 120Hz）时色彩实时生效且平滑过渡。
