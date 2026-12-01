# 过热快速升温主动保护（Thermal Runaway Guard）设计方案

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入 / 独立补丁就绪 / 真机待验收 |
| 日期 | 2026-11-29 |
| 适用基线 | uwuAOSP 17.0（`source/`） |
| 补丁系列 | `patches/uwu/thermal-runaway-guard/` |
| Apply 脚本 | `python3 scripts/apply-uwu-thermal-runaway-guard.py {check\|apply\|revert}` |
| 重放测试 | `python3 scripts/test-uwu-thermal-runaway-guard-replay.py` |

---

## 1. 背景与目标

### 1.1 解决的问题
AOSP 原生热保护主要针对**绝对临界高温**（`THROTTLING_EMERGENCY` / `THROTTLING_SHUTDOWN`）执行降频或硬关机。但在日常使用中，手机放进被窝、背包、口袋后，若后台进程异常跑满或在密闭环境中充电，机身热量无法散发，会在用户不知情的情况下快速积聚。等触发硬件临界关机时，设备往往已经非常烫手，存在安全与电池寿命隐患。

### 1.2 用户可见行为（核心流程）
1. **综合温度监测**：系统持续监测多源温度与温升速率（充电与非充电采用不同判定模型）。
2. **活跃操作抑制**：如果用户**正在持续操作手机**（亮屏且近期有真实触摸/按键输入），**不弹出告警**，避免打扰游戏、拍照或重度使用。
3. **阶段一：高优先级通知提醒（等待 60 秒）**
   - 检测到异常快速升温且用户未处于持续操作态时，发送高优先级通知（锁屏可见、带提示音/震动）。
   - 提供两个操作按钮：**「忽略」** 与 **「立即关机」**。
4. **阶段二：60 秒关机倒计时弹窗（不可自动回退）**
   - 若通知发出后 **1 分钟（60 秒）内用户未点「忽略」也未点「立即关机」**（且未在亮屏下主动操作取消），系统自动**亮屏**并在锁屏上方弹出系统级弹窗，显示同样的告警信息与 **60 秒关机倒计时**。
   - **安全铁律**：一旦进入 60 秒倒计时，**即使期间温度停止上升或开始回落，倒计时也不会自动取消**；除非用户主动点击弹窗中的「取消并忽略」，否则倒计时归零后**自动执行关机**。
5. **自定义冷却静默期**
   - 用户点击「忽略」后，进入**冷却静默期**，期间不再重复触发常规温升告警。
   - 静默期时长可在系统设置中由用户自行设定（默认 30 分钟，可选 10 / 15 / 30 / 60 / 120 分钟）。
6. **边界声明（不做什么）**
   - 不替代、不屏蔽 AOSP 原生硬件临界高温关机（`THROTTLING_SHUTDOWN`）及内核/PMIC 保护；即使处于本功能的“忽略静默期”，原生硬件底线保护依然生效。
   - 关闭总开关后彻底停止监测、注销监听与定时任务，恢复上游默认行为。

---

## 2. 总体架构设计

采用 **`system_server` 负责核心判定与兜底关机 + `SystemUI` 负责锁屏亮屏通知与弹窗 + `Settings` 负责配置** 的分层架构：

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                       system_server (核心引擎)                           │
│  ThermalRunawayGuard (挂载于 ThermalManagerService)                      │
│  ├── 多源温度采集：Thermal HAL (SKIN/BATTERY/CPU/GPU/USB) + Battery广播   │
│  ├── 综合热指数 & 滑动窗口斜率计算（非充电 / 充电双轨模型）                 │
│  ├── 真实用户交互追踪：PowerManagerInternal.UserActivityListener          │
│  ├── 状态机：IDLE -> NOTIFIED(60s) -> COUNTDOWN(60s) -> SHUTTING_DOWN    │
│  ├── 抗 Doze 定时器：AlarmManager (ELAPSED_REALTIME_WAKEUP) + WakeLock   │
│  ├── 兜底关机：ShutdownThread.shutdown(ctx, "thermal_runaway_guard")     │
│  └── 调试入口：dumpsys thermalservice / cmd thermalservice guard         │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ 受 DEVICE_POWER 保护的内部广播
                                ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                       SystemUI (交互表现层)                              │
│  ThermalRunawayGuardUI (接入 PowerUI)                                    │
│  ├── 阶段一：高优先级通知（NotificationChannels.ALERTS，锁屏可见）         │
│  │          Action: [忽略] / [立即关机]                                  │
│  └── 阶段二：PowerManager.wakeUp() + SystemUIDialog (锁屏上方常亮显示)    │
│             实时同步 deadlineElapsedRealtime 显示 60s 倒计时              │
│             Button: [取消并忽略] / [立即关机]                             │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ 用户配置（Settings.Secure）
                                ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                       Settings (配置入口)                                │
│  设置 -> 电池 -> 过热快速升温保护                                         │
│  ├── 总开关 (默认开启 / 可随时关闭恢复默认)                                │
│  ├── 忽略后冷却静默期 (10 / 15 / 30 / 60 / 120 分钟，默认 30 分钟)        │
│  ├── 充电场景专项保护开关 (默认开启)                                      │
│  └── 当前状态提示（监测中 / 静默剩余 X 分钟 + 一键恢复监测）               │
└─────────────────────────────────────────────────────────────────────────┘
```

### 为什么把核心状态机放在 `system_server` 而不是纯 `SystemUI` 或独立 App？
1. **息屏与 Doze 可靠性**：被窝/包里场景多为息屏甚至深度休眠，`system_server` 可直接使用 `AlarmManager.ELAPSED_REALTIME_WAKEUP` + `PowerManager.WakeLock` 保证定时唤醒与关机不丢单。
2. **进程容错**：即使 `SystemUI` 意外崩溃或重启，`system_server` 的 60 秒倒计时与 `ShutdownThread.shutdown()` 兜底关机仍会按时执行。
3. **精准获取真实交互与底层热数据**：直接复用同进程内的 `ThermalManagerService`（`mHalWrapper.getCurrentTemperatures()`）和 `PowerManagerInternal.registerUserActivityListener()`，无跨进程 Binder 轮询开销。
4. **复用上游 UI 范式**：`SystemUI` 的 `PowerUI` / `PowerNotificationWarnings` 本身已负责系统高温告警与 `SystemUIDialog` 锁屏亮屏弹窗，视觉与主题（含 Aurora/Material 3）天然一致。

---

## 3. 核心算法与判定模型

### 3.1 综合温度融合（跨机型自适应）
不写死厂商 sysfs 节点，完全基于 Android 标准接口按设备实际能力动态降级：

| 温度源 | 获取途径 | 默认权重 | 处理方式 |
|---|---|---|---|
| 机身/皮肤温度 $T_{\text{skin}}$ | `Thermal HAL` (`Temperature.TYPE_SKIN`) | `0.45` | 多个 skin 传感器取有效值最大值（排除 `NaN`/异常值） |
| 电池温度 $T_{\text{bat}}$ | `ACTION_BATTERY_CHANGED` (`EXTRA_TEMPERATURE / 10f`) 与 `TYPE_BATTERY` | `0.40` | 全机型必有，物理热容大、抗毛刺能力强，作核心基准 |
| SoC 温度 $T_{\text{soc}}$ | `Thermal HAL` (`TYPE_CPU` / `TYPE_GPU`) | `0.15` | 先做 EMA 指数滑动平均（$\alpha = 0.25$）并映射折算，防止瞬时尖峰误触发 |
| USB 接口温度 $T_{\text{usb}}$ | `Thermal HAL` (`TYPE_USB_PORT`) | 辅助触发因子 | 仅在充电时参与异常升温暖警佐证 |
| 系统热节流状态 `ThermalStatus` | `ThermalManagerService` 内部状态 | 佐证因子 | `>= THROTTLING_MODERATE` 时提高告警置信度 |

**缺失传感器降级**：
- 若某机型未上报 `TYPE_SKIN`，剩余有效源按原权重比例自动重新归一化（例如 $T_{\text{bat}} : T_{\text{soc}} = 0.73 : 0.27$）。
- 若 Thermal HAL 整体不可用或返回空列表，自动降级为纯电池温度 $T_{\text{bat}}$（权重 `1.0`），确保在所有机型上均可用。

### 3.2 采样与滑动窗口
- **采样周期**：常规每 **15 秒** 采样一次；收到 `ACTION_BATTERY_CHANGED` 且电池温度变化 $\ge 0.2^\circ\text{C}$ 时立即触发一次补采（带 5 秒最小间隔防抖）。
- **滑动窗口**：维护最近 **180 秒（3 分钟）** 的环形采样队列，分别计算：
  - 短窗口温升：$\Delta T_{60\text{s}} = T_{\text{now}} - T_{t-60\text{s}}$
  - 中窗口温升：$\Delta T_{180\text{s}} = T_{\text{now}} - T_{t-180\text{s}}$
- **去抖确认**：要求**连续 2 个采样点**满足触发条件，避免单个传感器瞬时跳变导致误报。
- **冷启动/回温过滤**：设置最低底温门槛，防止冬天从室外进入暖气房（如 $12^\circ\text{C} \to 26^\circ\text{C}$）误触发。

### 3.3 非充电 vs 充电双轨判定策略

#### 轨道 A：非充电场景（后台异常跑满、包内/口袋闷热）
满足以下任一条件（且连续 2 次确认）：
1. **快速飙升**：综合温度 $T_{\text{comp}} \ge 38.0^\circ\text{C}$ 且（$\Delta T_{60\text{s}} \ge 2.5^\circ\text{C}$ 或 $\Delta T_{180\text{s}} \ge 4.5^\circ\text{C}$）；
2. **中高底温持续爬升**：电池温度 $T_{\text{bat}} \ge 42.0^\circ\text{C}$ 且 $\Delta T_{180\text{s}} \ge 2.5^\circ\text{C}$。

#### 轨道 B：充电场景特殊判定（区分“正常快充”与“被窝/包里闷热充电”）
正常快充的特征是**插电初期 2～4 分钟内温升很快，但随后进入平台期并趋于收敛**；而被窝/包里充电的特征是**热量无法散出、突破正常快充温度平台后仍持续爬升，或在高温区迟迟不收敛**。

因此充电态（`plugged != 0`）采用三段式特殊判定：
1. **插电初期宽限期（插电后前 180 秒内）**：
   - 若 $T_{\text{bat}} < 42.0^\circ\text{C}$ 且 $T_{\text{comp}} < 43.0^\circ\text{C}$：放宽温升斜率门槛，**不因正常快充冷启动升温误报**（仅当 $\Delta T_{60\text{s}} \ge 4.5^\circ\text{C}$ 的极端异常温升时提前告警）。
   - 一旦在宽限期内温度就已经冲破 $T_{\text{bat}} \ge 42.0^\circ\text{C}$ 或 $T_{\text{comp}} \ge 43.0^\circ\text{C}$ 且仍在快速上升（$\Delta T_{60\text{s}} \ge 1.8^\circ\text{C}$），立即视为绝热环境并触发。
2. **常规充电阶段（插电超过 180 秒后，核心“被窝充电”识别）**：
   - **高平台继续爬升**：$T_{\text{bat}} \ge 43.0^\circ\text{C}$（或 $T_{\text{comp}} \ge 44.0^\circ\text{C}$）且 $\Delta T_{180\text{s}} \ge 2.0^\circ\text{C}$；
   - **高温绝热闷热（即使快充已降流）**：$T_{\text{bat}} \ge 45.0^\circ\text{C}$ 且仍呈正斜率（$\Delta T_{120\text{s}} \ge 0.8^\circ\text{C}$）；
   - **异常剧烈升温**：$T_{\text{comp}} \ge 40.0^\circ\text{C}$ 且 $\Delta T_{180\text{s}} \ge 5.0^\circ\text{C}$（明显超出桌面正常快充温升包络）。
3. **USB 接口异常佐证**（若设备提供 `TYPE_USB_PORT`）：
   - 当 $T_{\text{usb}} \ge 48.0^\circ\text{C}$ 且 $\Delta T_{120\text{s}} \ge 3.0^\circ\text{C}$ 时，直接视为充电异常升温触发保护。

> **可调参数原则**：上述所有默认阈值定义在 `frameworks/base/core/res/res/values/config.xml` 中，支持按机型做 RRO/device overlay 微调，绝不写死在代码逻辑里；实机测试后可根据具体机型散热曲线微调。

---

## 4. 活跃操作抑制与状态机细节

### 4.1 真实用户操作判定（防误弹、防绕过）
- 通过 `PowerManagerInternal.registerUserActivityListener()` 监听用户活动，**仅记录真实硬件交互事件**：
  - `PowerManager.USER_ACTIVITY_EVENT_TOUCH`
  - `PowerManager.USER_ACTIVITY_EVENT_BUTTON`
  - `PowerManager.USER_ACTIVITY_EVENT_ACCESSIBILITY`
  - **刻意忽略** `USER_ACTIVITY_EVENT_OTHER` / `USER_ACTIVITY_EVENT_ATTENTION`（防止异常后台 App 自行亮屏绕过保护）。
- 判定规则：
  - 当 `mPowerManager.isInteractive() == true` **且** `elapsedRealtime - mLastRealInteractionMs <= 30_000L`（30 秒内有真实交互），视为**用户正在操作手机** → `IDLE` 状态下**不弹出通知**。
  - 若用户在 `NOTIFIED`（等待 1 分钟）期间解锁并持续操作手机（且未点通知），可视作用户已知晓并在使用，暂缓升级弹窗还是继续升级？
    - **默认安全策略**：在 `NOTIFIED` 的 60 秒内，如果用户发生**持续真实交互**（例如间隔超过 5 秒的至少 2 次触摸，且屏幕解锁），说明手机确实在用户手里而非被窝中，此时自动撤回升级定时器并保持通知（或静默等待下次采样）；若只是单次误触或处于锁屏态，则继续计时并在 60 秒后弹出倒计时弹窗。
  - **一旦进入 `COUNTDOWN`（60 秒倒计时弹窗）**：不再因普通触摸或温度下降而自动取消，**必须由用户显式点击弹窗上的「取消并忽略」按钮**才会中止关机。

### 4.2 完整状态机转换

```text
                [触发条件满足 & 非活跃操作 & 非静默]
  ┌───────┐ ────────────────────────────────────────► ┌──────────┐
  │ IDLE  │                                           │ NOTIFIED │ (1分钟计时开始)
  └───▲───┘ ◄────────────[通知中点"忽略"]────────────── └────┬─────┘
      │                       │                            │
      │                       ▼                            │ [60秒内无操作]
      │                 ┌──────────┐                       │ (不因降温自动取消倒计时)
      │  [静默期满/重启] │ SNOOZED  │ ◄─[弹窗点"取消并忽略"]─┤
      └─────────────────┴──────────┘                       ▼
                                                     ┌───────────┐
                                                     │ COUNTDOWN │ (亮屏+锁屏弹窗+60s倒计时)
                                                     └─────┬─────┘
                                                           │
                             [通知/弹窗点"立即关机" 或 60s倒计时归零]
                                                           ▼
                                                   ┌───────────────┐
                                                   │ SHUTTING_DOWN │
                                                   └───────────────┘
```

### 4.3 冷却静默期（Snooze）规则
- 用户点击「忽略」或「取消并忽略」时，读取 `Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_MINUTES`（默认 `30`，允许范围 `5`～`240` 分钟），设置 `mSnoozeUntilElapsedMs = now + minutes * 60_000L`。
- 静默期间：
  - 状态机处于 `SNOOZED`，不发送一级通知、不弹倒计时。
  - 在设置页面实时展示“当前处于静默期（剩余 XX 分钟）”，并允许用户点击立即结束静默恢复监测。
  - 静默期满后自动回到 `IDLE` 并清空旧窗口样本，重新开始评估。

---

## 5. 开源参考与借鉴

| 参考项目 / 上游源码 | 借鉴内容 | 差异与本方案改进 |
|---|---|---|
| AOSP `ThermalManagerService` + `PowerUI` / `PowerNotificationWarnings` | `IThermalService` 多传感器采集、`TemperatureWatcher` 采样窗口、`SystemUIDialog` 锁屏亮屏弹窗范式、`ShutdownThread` 关机链路 | 上游仅响应静态临界高温；本方案新增温升速率、充电/非充电双轨模型、活跃操作抑制与两阶段渐进关机 |
| `Eb43/batterytemperature` (Battempa) / `almothafar/BattWatch` | 电池温度平滑滤波与升温预警思路 | 用户态 App 受后台限制且无法执行系统关机；本方案下沉至 `system_server` 实现系统级兜底 |
| `im-atp/VoltHalt` | 充电高温锁屏唤醒提醒（亮屏 + 声音/震动）交互思路 | 融合为 `SystemUIDialog` 原生锁屏弹窗 + 60 秒明确倒计时与自定义静默期 |

---

## 6. 精确 AOSP 落点规划

所有改动均落入 `patches/uwu/thermal-runaway-guard/`，不直接裸改无记录文件：

| 仓库 / 相对路径（相对于 `source/`） | 改动类型 | 说明 |
|---|---|---|
| `frameworks/base/core/java/android/provider/Settings.java` | 修改 | 在 `Settings.Secure` 新增配置键：`aurora_thermal_guard_enabled`、`aurora_thermal_guard_snooze_minutes`、`aurora_thermal_guard_charging_enabled`、`aurora_thermal_guard_snooze_until` |
| `frameworks/base/core/res/res/values/config.xml` | 修改 | 新增默认阈值与采样周期资源项（支持设备 overlay） |
| `frameworks/base/services/core/java/com/android/server/power/thermal/ThermalRunawayGuard.java` | 新增 | 核心监测引擎、多源融合、充电双轨判定、交互抑制、状态机、Alarm 唤醒与兜底关机 |
| `frameworks/base/services/core/java/com/android/server/power/thermal/ThermalManagerService.java` | 修改 | 在 `onBootPhase(PHASE_BOOT_COMPLETED)` 初始化 `ThermalRunawayGuard`，接入 `dumpsys` 与 `cmd thermalservice guard` 调试子命令 |
| `frameworks/base/packages/SystemUI/src/com/android/systemui/power/ThermalRunawayGuardUI.java` | 新增 | 监听受保护广播，负责通知构建（忽略/立即关机）与锁屏亮屏 60 秒倒计时 `SystemUIDialog` |
| `frameworks/base/packages/SystemUI/src/com/android/systemui/power/PowerUI.java` | 修改 | 启动时注册 `ThermalRunawayGuardUI` |
| `frameworks/base/packages/SystemUI/res/values/strings.xml` & `values-zh-rCN/strings.xml` | 修改 | 通知标题、正文、按钮与倒计时弹窗中英文文案 |
| `packages/apps/Settings/res/xml/power_usage_summary.xml` | 修改 | 在“电池”页面添加「过热快速升温保护」入口 |
| `packages/apps/Settings/res/xml/aurora_thermal_guard_settings.xml` | 新增 | 独立设置子页（总开关、静默期选择、充电专项开关、当前静默状态与恢复） |
| `packages/apps/Settings/src/com/android/settings/fuelgauge/AuroraThermalGuardSettings.java` | 新增 | 设置页 Fragment 与偏好控制器 |
| `packages/apps/Settings/res/values/strings.xml` & `values-zh-rCN/strings.xml` | 修改 | 设置项中英文文案 |

### 权限与安全边界
- `system_server` ↔ `SystemUI` 的双向广播均声明 `android.permission.DEVICE_POWER` 权限保护，并显式指定目标包名（`com.android.systemui` / `android`），第三方应用无法伪造关机或取消指令。
- 无需新增额外 SELinux 策略（`system_server` 与 `system_ui` 已有对应广播、`PowerManager`、`AlarmManager` 与 `Settings.Secure` 权限）。

---

## 7. 验收与测试计划

### 7.1 补丁重放与编译检查
- 干净树执行 `python3 scripts/apply-uwu-thermal-runaway-guard.py` 及回退/重复应用幂等性测试（`scripts/test-uwu-thermal-runaway-guard-replay.py`）。
- 使用独立后台编译（`scripts/start-uwu-build.py`）编译验证目标：`services`、`framework-minus-apex`、`SystemUI`、`Settings`。

### 7.2 命令行仿真测试（免加热完整覆盖状态机）
通过 `adb shell cmd thermalservice guard` 提供受限调试指令（仅 `shell`/`root`）：
- `cmd thermalservice guard status`：查看当前状态机、综合温度、各传感器权重、充电状态、距上次真实交互时间、静默剩余时间。
- `cmd thermalservice guard simulate --bat 41.0 --skin 42.5 --charging 0 --slope 3.0`：注入模拟升温触发通知。
- `cmd thermalservice guard dry-run 1`：开启演练模式（倒计时归零只打日志不真关机，用于自动化验证）。

### 7.3 真机场景验收清单
1. **常规触发 → 忽略 → 自定义静默**：将静默期设为 10 分钟，模拟快速升温 → 收到高优先级通知 → 点「忽略」→ 确认 10 分钟内再次注入升温不弹窗，设置页显示剩余静默时间 → 点「立即恢复监测」后可重新触发。
2. **完整两阶段 → 降温不取消 → 自动关机**：息屏状态下触发通知 → 等待 60 秒不操作 → 确认自动亮屏并弹出锁屏上方 60 秒倒计时弹窗 → 期间注入降温读数 → **确认倒计时继续走完不取消** → 归零执行关机（先 dry-run，再做一次真机关机确认）。
3. **立即关机**：分别在阶段一通知、阶段二弹窗中点击「立即关机」，确认立刻触发系统关机流程。
4. **活跃操作抑制**：亮屏持续滑动屏幕时注入快速升温 → 确认不弹通知；停止操作超过 30 秒或息屏后再次采样 → 正常触发通知。
5. **充电双轨防误报与被窝保护**：
   - 插上快充前 3 分钟模拟 $28^\circ\text{C} \to 38^\circ\text{C}$ 正常爬坡 → **不误报**；
   - 插上快充且温度达到 $44^\circ\text{C}$ 后继续缓慢上升 → **正常触发保护**。
6. **开关关闭与恢复默认**：关闭总开关 → 已有通知与弹窗立即清除、定时任务注销、`dumpsys` 显示 `enabled=false`；重新开启后监测恢复。
