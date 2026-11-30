# OLED 扣放自适应防烧屏与均衡维护（OLED Burn-In Care）

| 项 | 内容 |
|----|------|
| 状态 | 已实现 / 编译通过（待真机验收） |
| 日期 | 2026-11-30 |
| 开关 | `AURORA_OLED_BURNIN_CARE=1`（功能默认**关闭**，由用户在设置中手动启用） |
| 上游基线 | uwuAOSP 17.0.182（`source/`，补丁目录 `patches/uwu/oled-burnin-care/`） |

---

## 1. 用户能看到什么

- **功能一句话**：利用手机熄屏/AOD 状态下**屏幕朝下扣放**（原本 AOD 会自动熄屏）的无人观看窗口，在严格满足安全条件时自动运行 OLED 像素均衡维护，并在检测到**拿起/翻转/唤醒**时瞬间退出。
- **两种维护模式**：
  1. **自适应反色均衡（推荐，默认模式）**：日常低开销统计屏幕各区域的 R/G/B 累计发光负载，形成低分辨率“老化热力图”；扣放维护时自动生成平滑反色补偿画面，仅对平时较暗、老化较轻的区域适度补光，以拉平与高频高亮静态 UI（状态栏、导航条、常用 App 固定底栏/顶栏）之间的亮度差。
  2. **暂态残影刷新（辅助模式）**：全屏低频循环柔和纯色 / 灰阶渐变 / 随机低对比度噪点，用于缓解短期 OLED 暂态残影（Image Retention / TFT 阈值漂移）。
- **设置入口（规划）**：`设置 → 显示 → 息屏显示（AOD）→ OLED 护屏维护`
  - 总开关（默认关）
  - 维护模式：自适应反色均衡 / 暂态残影刷新
  - 触发条件：仅充电时触发（默认开）/ 允许高电量非充电触发（默认电量 ≥ 60%）
  - 每日累计上限（默认 20 分钟，单次最长 10 分钟）与最高维护亮度（默认 40%）
  - 累计热力图可视化预览、今日运行统计、一键重置热力图
- **不做什么（边界与科学声明）**：
  - **不能“修复”已老化的有机发光材料**：OLED 烧屏本质是不可逆的化学衰减，本功能只能通过**轻度均衡未老化像素**来减小亮度差，以及缓解短期暂态残影。
  - **不保存任何原始截屏图片**：绝不将用户画面以可识别图像形式落盘，避免聊天、密码、支付等隐私泄露。
  - **不替代硬件/预防机制**：保留 AOSP 原生 `BurnInHelper` 像素偏移与暗色模式作为零损耗的一线防护，本功能仅作为可选的二线均衡补充。

---

## 2. 科学依据与核心算法

### 2.1 物理基础：OLED 差异化老化模型

OLED 烧屏并非“烧焦”，而是 R/G/B 有机发光层随累计电荷通量 $Q$ 发生的不可逆效率衰减（库仑退化模型）：

$$\eta(Q) = \eta_0 - k \cdot Q^p$$

- 同一亮度下，**蓝光子像素**带隙最宽、衰减最快，绿/红次之。
- 肉眼可见的“烧屏印”，本质是长期显示固定高亮 UI 的区域衰减更快，与周围区域形成明显亮度差。
- 传统“全屏刷纯色”在永久烧屏上效果有限，因为它在同时消耗已老化与未老化区域；而学术界（SID Display Week 等 AMOLED 退化补偿论文）采用的 **Cumulative Stress Matrix（累计应力矩阵）** 思路通过记录局部 R/G/B 累计发光量并做差异化补偿，更具科学依据。

### 2.2 为什么不用“定时截屏存照片”

1. **隐私风险高**：完整截图会记录敏感内容。
2. **动态内容噪声大**：屏幕中部的滚动消息、视频画面不会造成烧屏，直接反色播放反而会在屏幕中部制造新的不均匀。
3. **存储与 I/O 开销高**：频繁保存与解码全分辨率图片耗电且伤闪存。

### 2.3 低分辨率 RGB 累计应力热力图（推荐方案）

在系统侧仅维护一张极低分辨率的三通道浮点矩阵 `S[W][H][3]`（例如竖屏 `72 × 160 × 3`，内存约 **135 KB**）：

1. **低开销采样（亮屏阶段）**
   - 仅在亮屏、已解锁、非 AOD、非 `FLAG_SECURE`（银行/密码/DRM 窗口直接跳过）状态下，按固定周期（默认 `30s`）采样一次。
   - 调用系统 `android.window.ScreenCapture.captureDisplay(...)`，设置 `frameScale`（例如 `0.06f`）让 SurfaceFlinger/GPU 硬件直接缩放到约 `72 × 160` 的 `HardwareBuffer`，读完像素即释放，**原始缓冲不落盘、不保留**。
   - 若当前为横屏，将采样网格旋转映射回面板物理方向（自然竖屏坐标系），确保物理子像素坐标一致。
2. **线性光与物理权重累加**
   - 对每个网格 $(x, y)$ 与通道 $c \in \{R, G, B\}$，先做 sRGB 到线性光转换（简化 $\gamma \approx 2.2$），再乘以当前实际屏幕亮度系数 $B_{\text{norm}} \in [0, 1]$、采样间隔 $\Delta t$ 以及通道衰减权重 $w_c$（默认 $w_R = 1.0,\ w_G = 1.0,\ w_B = 1.5$）：

     $$\Delta S[x][y][c] = w_c \cdot B_{\text{norm}} \cdot \Delta t \cdot \left(\frac{I_c}{255}\right)^{2.2}$$

   - 累加到矩阵 `S[x][y][c]`。长期运行下，滚动的动态内容会被自然平均，**长期固定的高亮 UI（状态栏图标、导航条、常用 App 固定顶/底栏）会自动在热力图中凸显**。
   - 可选：同步统计各前台包名的亮屏时长占比（来自 `UsageStatsManager` 或 `ActivityTaskManager`），仅用于设置页展示“高静态耗时 App 提示”，不改变核心像素级统计的准确性。
3. **反色补偿图生成（扣放维护阶段）**
   - 计算每个通道的目标基准应力 $S_{\text{ref}, c}$：取矩阵的第 **95 百分位（P95）**（避免个别极端亮斑把整体基准拉得过高）。
   - 计算待补偿差额：

     $$D[x][y][c] = \max\left(0,\ S_{\text{ref}, c} - S[x][y][c]\right)$$

   - 若整体最大差额低于阈值（说明当前屏幕老化很均匀），直接跳过本次补偿，避免无意义耗电与损耗。
   - 对 $D$ 归一化到 $[0, 1]$，施加小半径高斯模糊（消除网格块状边界，防止在边缘烧出新轮廓），再做 $\gamma$ 反校正 $(D_{\text{norm}})^{1/2.2}$，输出为全屏补偿纹理；同时施加**微小周期平移（±2px 抖动）**进一步柔化边缘。
4. **闭环回写（防过补偿）**
   - 补偿运行期间，每隔固定步长（或退出时按实际运行秒数 `t_run`）将本次补偿纹理实际发出的等效光量按同一公式累加回 `S[x][y][c]`：
     - 这样原本较暗的区域在被补偿后，其累计应力会追平 $S_{\text{ref}, c}$，**不会出现“补过头把暗区烧得比亮区还暗”的反向烧屏事故**。

---

## 3. 触发、秒停与安全护栏状态机

### 3.1 为什么不能只靠“距离传感器遮挡”

原版 AOD 的扣放熄屏主要依赖 Proximity 传感器进入 `DOZE_AOD_PAUSING` → `DOZE_AOD_PAUSED`。但**手机放进口袋**同样会触发距离传感器 `NEAR`！如果在口袋里点亮屏幕刷补偿图，会导致严重发热和掉电。因此必须引入多重传感器与热安全护栏。

### 3.2 状态机设计

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> ARMED: 进入 DOZE_AOD_PAUSED\n且总开关开启
    ARMED --> RUNNING: 满足全部安全条件\n且朝下静止持续 >= 10s
    ARMED --> IDLE: 拿起 / 远离 / 亮屏 / 条件失效
    RUNNING --> STOPPING: 任意中断触发\n(拿起/姿态变/远离/唤醒/高温/配额满)
    STOPPING --> IDLE: <50ms 撤掉全屏层\n回写应力并恢复 Doze
```

### 3.3 启动前必须同时满足的安全条件

| 条件 | 默认规则 | 目的 |
|------|----------|------|
| 系统状态 | 处于 `DOZE_AOD_PAUSED`（或灭屏扣放状态），非通话/闹钟/投屏中 | 复用 AOD 扣放熄屏规则，无感运行 |
| 屏幕朝下 | `Proximity == NEAR` **且** 加速度计 $a_z < -8.5\ \text{m/s}^2$（与水平面夹角 < 15°） | 区分“平扣桌面”与“揣在口袋里竖放/斜放” |
| 静止防抖 | 连续 10 秒加速度波动幅值 $< 0.3\ \text{m/s}^2$ | 过滤走路放口袋晃动与随手翻动 |
| 电源/电量 | 默认**正在充电**（可配置改为非充电且电量 ≥ 60%） | 防止待机掉电 |
| 温度保护 | 启动时电池温度 `< 38°C` 且 `ThermalStatus < MODERATE`；运行中超过 `40°C` 立即中止 | 防止高温加速 OLED 整体老化与安全隐患 |
| 时长配额 | 单次 ≤ 10 分钟；每日累计 ≤ 20 分钟；若均方差低于阈值则自动跳过 | 防止过度磨损整块面板 |
| 亮度封顶 | 补偿画面强制限制最高亮度 ≤ 40%（可配置 20%~60%） | 控制温升与功耗，保证平滑均衡 |

### 3.4 秒级中断（拿起即停）

`RUNNING` 状态下同时监听以下快速中断源，任意一个触发后必须在 **< 50ms** 内隐藏并移除补偿全屏层、恢复原生屏幕/Doze 状态：

1. 距离传感器变为 `FAR`；
2. 加速度计监测到姿态变化（$a_z > -7.5\ \text{m/s}^2$ 或瞬时加速度突变）；
3. `TYPE_PICK_UP_GESTURE` / `TYPE_SIGNIFICANT_MOTION`（若设备硬件支持）；
4. 电源键 / 亮屏事件（`ScreenLifecycle` / `WakefulnessLifecycle`）；
5. 触控事件（补偿层 `onTouchEvent` 捕获任意触摸立即自毁）；
6. 温度超限、拔掉充电器（仅充电模式下）、来电/闹钟、单次或每日配额耗尽。

---

## 4. 隐私与性能约束

- **零截图落盘**：`HardwareBuffer` 在采样回调内逐块读取累加后立即 `close()`，不生成 PNG/JPEG，不写入公共存储。
- **敏感窗口跳过**：采样前检查当前顶层窗口是否含 `WindowManager.LayoutParams.FLAG_SECURE`（由 `DisplayCaptureArgs` 或窗口状态判定），含安全标记时直接跳过当次采样。
- **持久化格式**：仅在 `/data/system_ce/0/aurora_oled_care/stress_v1.bin`（或 SystemUI 私有目录 `deviceProtectedStorage`）保存压缩后的浮点矩阵与元数据（版本、网格尺寸、今日累计秒数、上次重置时间），权限 `0600`，普通应用不可访问。
- **资源开销预算**：
  - 亮屏采样：每 30 秒一次，低分辨率缩放读取耗时目标 `< 5ms`，内存 `< 200KB`；
  - 扣放等待：复用 `DozeTriggers` 已有状态，不额外常驻高功耗传感器，仅进入 `ARMED` 后才临时注册加速度计验证 10 秒。

---

## 5. AuroraAOSP（uwuAOSP 17.0）架构与落点

遵循 `AGENTS.md` 原则：改动落在版本管理的补丁目录中，最小化侵入上游文件，保持可重放、可开关关闭并恢复原生行为。

### 5.1 真相源与 apply 路径（已落地）

| 角色 | 路径 |
|------|------|
| 补丁系列 | `patches/uwu/oled-burnin-care/{series.json,frameworks-base.patch,settings.patch}` |
| apply 脚本 | `scripts/apply-uwu-oled-burnin-care.py`（支持 `check` / `apply` / `revert` 幂等重放） |
| 主机单测与重放脚本 | `scripts/test-uwu-oled-burnin-care.py`（`OledStressMath` 单测 + 补丁重放校验） |
| 开关 | `AURORA_OLED_BURNIN_CARE=1`（功能默认关闭，不改 `Settings.java` / `SecureSettingsValidators.java`） |

### 5.2 核心模块划分（已落地）

SystemUI 包路径：`com.android.systemui.aurora.burnincare`

| 类名 | 职责 |
|------|------|
| `OledBurnInCareConfig.kt` | 读取并监听 `Settings.Secure`（`aurora_oled_burnin_care_*`）配置、状态 JSON 与热力图预览 |
| `OledStressMath.kt` | 纯 Kotlin 算法模块（零 Android 依赖）：`72×160×3` 线性光累加（蓝光 1.5× 权重）、P95 基准反色图 + 5-tap 高斯模糊、闭环反馈回写、`18×40×3` 预览编码、带 CRC32 的二进制序列化 |
| `OledStressStore.kt` | 设备加密私有目录原子持久化（`stress_v1.bin`）、跨日清零、重置与状态汇总 |
| `OledStressTracker.kt` | 亮屏解锁态每 30 秒通过 `ScreenCaptureInternal` 低分辨率采样（`setUseDisplayInstallationOrientation(true)` + `FLAG_SECURE`/DRM 跳过）、不留任何原始截图 |
| `OledCompensationOverlay.kt` | 全屏 `TYPE_DISPLAY_OVERLAY` 覆盖层，支持自适应反色微移（±2px）与暂态残影刷新，触摸/中断 `< 50ms` 瞬时撤除 |
| `OledBurnInCareController.kt` | 主状态机（`IDLE → ARMED → RUNNING → STOPPING`），接入 `DOZE_AOD_PAUSED`、朝下平放静止 10 秒防口袋误触、充电/电量/温度（38°C 启动 / 40°C 中止）/时长护栏及 `Dumpable` 诊断 |
| `OledBurnInCareDozePart.kt` | `@DozeScope` 桥接器，将 `DozeMachine` 状态迁入/迁出转发给控制器 |
| `OledBurnInCareCoreStartable.kt` | `@SysUISingleton` 启动入口，随 SystemUI 启动配置监听、采样器与状态机 |

Settings 页面：`packages/apps/Settings/src/com/android/settings/display/`

- `AuroraOledBurnInCareSettings.java`、`AuroraOledBurnInCareHelper.java`、`AuroraOledBurnInCareEntryController.java`
- `AuroraOledBurnInCare{Enabled,Mode,Charging,MinBattery,DailyLimit,Brightness}Controller.java`
- `AuroraOledHeatmapView.java`、`AuroraOledHeatmapPreference.java`
- 资源：`res/xml/aurora_oled_burnin_care_settings.xml`、`res/layout/aurora_oled_heatmap_preview.xml`、`res/values{,-zh-rCN}/aurora_oled_burnin_care.xml`

### 5.3 上游 AOSP 最小化触碰点（相对 `source/`）

| 上游路径 | 改动类型 | 说明 |
|----------|----------|------|
| `frameworks/base/packages/SystemUI/src/com/android/systemui/doze/dagger/DozeModule.java` | 小补丁 | 将 `OledBurnInCareDozePart` 加入 `providesDozeMachineParts` |
| `frameworks/base/packages/SystemUI/src/com/android/systemui/dagger/SystemUICoreStartableModule.kt` | 小补丁 | 绑定 `OledBurnInCareCoreStartable` 到 `CoreStartable` |
| `packages/apps/Settings/res/xml/display_settings.xml` | 小补丁 | 在 `ambient_display_always_on_screen` 下方加入设置入口（与现有补丁零冲突） |

> **注意**：不要直接魔改 `DozeScreenState` 破坏原生 AOD 亮度与低功耗状态机；补偿层运行时通过独立可控的屏幕状态/亮度通道接管，退出时完整交还 `DozeMachine`。

---

## 6. 分阶段实施路线

### Phase 1：安全状态机 + 秒停 + 基础刷新闭环（先跑通机制）

- 实现 `OledBurnInCareConfig`、`OledBurnInCareController`、`OledCompensationOverlay`；
- 接通 `DozeMachine` 的 `DOZE_AOD_PAUSED` 钩子 + 加速度计朝下静止 10s 门控 + 充电/温度/时长护栏 + 拿起秒停；
- 先支持**模式 B（柔和纯色/灰阶/噪点刷新）**与 `adb shell dumpsys activity service com.android.systemui/.SystemUIService OledBurnInCare` 诊断输出；
- 真机重点验证：扣放触发、拿起秒停肉眼不可见、放口袋不误触发、高温/拔电中止。

### Phase 2：科学采样 + 自适应反色热力图闭环（核心能力）

- 实现 `OledStressStore`、`OledStressTracker`、`OledCompensationGenerator`；
- 接入 `ScreenCapture` 低分辨率硬件缩放采样、`FLAG_SECURE` 跳过、横竖屏坐标归一、通道老化权重（蓝光加重）；
- 实现 P95 基准反色图 + 高斯模糊 + 补偿后等效应力回写闭环；
- 真机验证：连续使用固定静态 UI（如状态栏/底部导航栏）一段时间后，通过 `dumpsys` / 预览图确认静态区域热力明显高于动态内容区，且反色补偿图精准避开已高亮区域。

### Phase 3：设置 UI + 可视化 + 多机型适配

- 补齐 Settings 入口、热力图可视化预览图、今日运行时间与上次中止原因展示、一键重置；
- 核对不同机型的距离传感器类型（物理红外 vs 超声波/屏幕下方虚拟距离传感器）与加速度计采样率，做能力检测与优雅降级（无可靠距离传感器时明确提示并禁用自动扣放触发）。

---

## 7. 验证与验收清单

- **已完成的主机端与编译验证**：
  - `python3 scripts/test-uwu-oled-burnin-care.py`：**通过**（`OledStressMath` 蓝光 1.5× 权重、均匀屏跳过、静态热点反色生成、闭环回写收敛、`18×40×3` 预览编码、CRC32 序列化/损坏检测，以及 `apply-uwu-oled-burnin-care.py` `check → revert → apply → 幂等 apply` 全部通过）。
  - 受管后台构建 `python3 scripts/start-uwu-build.py SystemUI Settings`（`aurora-uwu-build-20261129-232536-844828.service`，目标 `uwu_cerro-cp2a-userdebug`）：**通过（`exit_code=0`，耗时 30:02）**，`SystemUI.apk` 与 `Settings.apk`（含 Dagger 依赖图、aapt2 资源链接、R8、签名与 dexpreopt）全部成功产出。
- **待完成的真机功能与安全验收**（需随整包刷机后逐机型记录，**禁止热推 `Settings.apk`**）：
  1. **默认关闭验收**：刷入后不开启开关，AOD 扣放熄屏、亮屏、待机功耗与原生完全一致。
  2. **扣放触发验收**：开启开关并插电，屏幕朝下平放桌面 10s 后进入 `RUNNING`（通过 `dumpsys` / logcat 确认）。
  3. **拿起秒停验收**：运行中突然拿起或翻转手机，肉眼看不到补偿残留画面，日志确认中断延迟 `< 50ms`。
  4. **口袋防误触验收**：手机塞入口袋（竖放/斜放/行走晃动），确认不会进入 `RUNNING`。
  5. **安全护栏验收**：模拟拔掉充电器、温度超限、达到每日上限，均立即停止并记录中止原因。
  6. **隐私与 `FLAG_SECURE` 验收**：在密码/银行/DRM 页面确认跳过采样；检查持久化目录确认无任何原始截图文件。
  7. **热力图闭环验收**：静态画面运行后查看热力图预览，验证静态高亮区在反色图中为暗区、暗区为亮区，补偿完成后应力差缩小且不过冲；点击重置后矩阵归零。

---

## 8. 搜索关键词与参考

- **AOSP / SystemUI 定位关键词**：`DozeTriggers`、`onProximityFar`、`DOZE_AOD_PAUSED`、`DozeMachine`、`BurnInHelper`、`android.window.ScreenCapture`、`FLAG_SECURE`
- **科学参考方向**：
  - OLED 库仑退化模型（Differential Pixel Aging / Coulombic Degradation）
  - *A Compensation Algorithm for Degradation in AMOLED Displays*（SID Display Week，Cumulative Stress Matrix 思路）
  - AOSP 原生防烧屏实现：`source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/util/BurnInHelper.kt`
- **相关文档**：
  - [`20260825-launcher-burnin.md`](20260825-launcher-burnin.md)
  - [`20260928-avium-lockscreen-aod.md`](20260928-avium-lockscreen-aod.md)
  - [`../SOURCE-LAYOUT.md`](../SOURCE-LAYOUT.md)
