# LunarisAOSP 省电原理（研究笔记）

| 项 | 内容 |
|----|------|
| 状态 | 研究笔记（**未**整包迁入 Voltage 主线；本文不改代码） |
| 日期 | 2026-08-23 |
| 开关 | 无独立 `AURORA_*`。分层里曾用 `RESTORE_LUNARIS_SYSTEMUI` 保住 `lunaris/`，Voltage 树里该目录为空 |
| 对照源 | Lunaris 备份 `backups/baselines/qs-infinity-project-pre-20260701-145056/`；Infinity 镜像 `reference/feature-mirrors/infinityx/`（IdleManager 同源，版权头仍写 Lunaris AOSP） |
| 当前主线 | VoltageOS 17 `source/` |

Lunaris 的「省电」不是一个开关，而是 **几条并行机制**。之前分层文档只写到路径（`lunaris/`、BatteryBar、IdleManager）。本文把算法、阈值、死键、以及用户说的 **电量警告弹窗** 写清。

---

## 0. 先分清几条线

| 线 | 用户能感觉到什么 | 真正省的是什么 | Voltage 17 现状 |
|----|------------------|----------------|-----------------|
| **A. IdleManager** | 设置里给 App 配「空闲后杀/降桶」 | 灭屏后对**已配置包**做 App Standby / kill | **没有** `lunaris/`、`Settings.Secure.IDLE_MANAGER` |
| **B. Sleep Mode** | 设置 → 电池 → 睡眠模式：关 Wi‑Fi/BT/数据/传感器、改铃音 | 射频 + 传感器 | **有**（Havoc → `VoltageUtils.SleepModeController` + `SleepModeService`） |
| **B′. Deep Sleep** | 睡眠模式里的「Deep Sleep」开关 | Sleep Mode 开着时把**几乎所有用户 App** 打到 Restricted 桶 | **有**（Voltage 2026 `SleepModeIdleController`）。**不是** Lunaris IdleManager |
| **C. AOD 硬件 DOZE** | 按电源键约 4s 后 LTPO 极低刷，可能频闪 | 面板功耗 | `ENTER_DOZE_DELAY=4000` 仍在；cerro overlay `doze_display_state_supported=true`；`aod_power_save_mode` **Voltage Settings 里未见** |
| **D. 低电量警告 + 省电模式确认** | 通知「要开启省电模式吗？」+ 首次确认 `SystemUIDialog` | 引导用户开 AOSP Battery Saver | **有**（AOSP `PowerUI` / `PowerNotificationWarnings`） |
| **E. AOSP Doze / App Standby** | 灭屏一段时间后系统自己限制后台 | Job / 网络 / 闹钟 | **有**（框架默认） |

BatteryBar 只是状态栏电量条 UI（低于 20% 改色），**不省电**。

---

## 1. IdleManager（Lunaris 独有内核）

### 1.1 落点

| 角色 | 路径 |
|------|------|
| 运行时 | 备份树 `com.android.systemui.lunaris.LunarisIdleManager`；Infinity 改名为 `com.android.systemui.infinity.IdleManager`，逻辑几乎照搬 |
| 常量 / 白名单 | `LunarisIdleConstants.PROTECTED_PACKAGES` |
| 启动点 | `CentralSurfacesImpl.onStartedGoingToSleep`：若 `idle_manager==1` → `initManager` + `executeManager`；`onStartedWakingUp` → `haltManager`。备份树缺这份 SystemUI 文件，钩子以 Infinity 镜像为准（约 L2899–2933） |
| 设置 UI | Infinity Suite `IdleManagerSettings.kt`（Compose；版权头 Lunaris）。Lunaris 备份里**没有**对应 Settings 页，只有 Secure 键 + SystemUI 管理器 |
| 键 | 见下表 |

`Settings.Secure` 键（备份 `Settings.java`）：

| 常量 | 存储名 | 默认 | 实际是否被 LunarisIdleManager 读取 |
|------|--------|------|-----------------------------------|
| `IDLE_MANAGER` | `idle_manager` | **1（开）** | 是 |
| `IDLE_MANAGER_APPS` | `idle_manager_apps` | 空 JSON | 是。空则扫描空转，等于没杀任何 App |
| `IDLE_MANAGER_KILL_STATS` | `idle_manager_kill_stats` | 空 | 是 |
| `IDLE_MANAGER_RESTORE_PENDING` | `idle_manager_restore_pending` | 0 | 是。关总开关时先写 1，恢复完清 0；启动时若仍为 1 会补跑 restore |
| `IDLE_MANAGER_SLEEP_MODE_TRIGGER` | `idle_manager_sleep_mode_trigger` | **0（关）** | 是。=1 时只在 Sleep Mode 开着时跑 |
| `IDLE_MANAGER_TIMEOUT` | `idle_manager_timeout` | — | **否。死键。** 空闲门槛写死 `IDLE_TIMEOUT_MS = 15 min`。Infinity 字符串里有 Balanced 60 min / Aggressive 15 min / Custom，但 `IdleManagerSettings.kt` 与 `IdleManager.java` 都没读写这个键 |

默认总开关开着，但 **名单为空则什么都不做**。必须用户（或 ROM 预置）往 `idle_manager_apps` 加包名才有效。

JSON 形态：`[{"package":"com.foo","action":"STANDBY_BUCKET_RARE"}]`。未知 `action` 回落为 Rare。

### 1.2 何时跑

1. 灭屏（going to sleep）且总开关开 → `executeManager`。
2. **亮屏立刻 `haltManager`**，取消 Alarm，不再扫。
3. `performIdleScan` 里若 `PowerManager.isInteractive()` 为真：直接 return。
4. 进入系统 Doze（`ACTION_DEVICE_IDLE_MODE_CHANGED` 且 `isDeviceIdleMode()`）会立刻再扫一次。
5. 可选：`idle_manager_sleep_mode_trigger=1` 时，**只在 Sleep Mode 开启期间**跑；Sleep Mode 关则 halt 并 `restoreAllBuckets`。Sleep Mode 变化靠 `ContentObserver(SLEEP_MODE_ENABLED)`，不是广播。`registerSleepModeReceiver()` 会 new 一个 Receiver **但从未 `registerReceiver`**，是死代码。

扫描用 `AlarmManager.setExactAndAllowWhileIdle`（RTC_WAKEUP，会短暂叫醒），并持最多 **3 分钟** `PARTIAL_WAKE_LOCK`（`LunarisIdleManager:ScanLock`）。10 秒 debounce。间隔随电量变：

| 条件 | 间隔 |
|------|------|
| 充电中 | 10 min |
| 电量 > 35% | 15 min |
| 电量 > 15% | 20 min |
| 电量 ≤ 15% | 30 min（**电越低扫得越少**，避免自己耗电） |

首次：一般 30s。若系统闹钟（`AlarmManager.getNextAlarmClock()`）将在 15 min 内响：几乎立刻扫，并在闹钟前 15 min 设 halt Alarm。halt 时若扫描还没跑过，最多推迟 3 次（每次再等 30 min），避免闹钟前一次都没扫。

### 1.3 对每个已配置 App 做什么

空闲判定：看过去 **15 min** 窗口的 `UsageStats.getLastTimeUsed`。

- 拿不到 usage / 窗口里没有该包：当空闲（注释写明要检查 `PACKAGE_USAGE_STATS` 授权）。
- query 抛异常：用上次 kill 时间兜底。

跳过：

- 保护名单：`android` / SystemUI / phone / telephony provider / telecom / Google Messages / Google Dialer / WhatsApp / `org.lunaris.dolby`。Infinity Settings UI 还多列了 `com.dolby.atmos`。
- 前台或 FGS（`importance <= IMPORTANCE_FOREGROUND_SERVICE`）
- 正在播音乐 / 通话 / 铃音时：整个 `isAudioActive()` 为真时，再对「看起来像媒体」的包 skip。通话检测用 `AudioManager.getMode()` + `TelephonyManager.getCallState()`。

四种动作（设置里选，默认 Rare）：

| 动作 | 实现 |
|------|------|
| Rare Bucket | `UsageStatsManager.setAppStandbyBucket(RARE=40)` |
| Restricted | bucket `RESTRICTED=45` |
| Kill BG | `ActivityManager.killBackgroundProcesses`（同一包 15 min 内不重复） |
| Full Kill | Restricted + 反射 `forceStopPackage`，然后**无论成败再** `killBackgroundProcesses`。`forceStopPackage` 在 hide API 上，失败会打 log |

`applyStandbyBucket` 的短路：`if (state.isRestricted && state.currentBucket <= targetBucket) return false`。RARE=40、RESTRICTED=45，已经 Rare 时**不会再升到 Restricted**。这是实现细节，迁的时候别当特性。

关掉总开关会把改过的桶恢复成 `WORKING_SET=20`。从名单移除某个包也会 restore 该包。

统计写在 `idle_manager_kill_stats`：每包 `{count, last_kill, last_action}`。

### 1.4 IdleManager 设置里的警告弹窗（不是系统低电量弹窗）

`IdleManagerSettings.kt` 里的 Compose `AlertDialog`：

- 清空已配置 App / 清空统计：红色确认框
- 从名单移除某个 App：确认框
- **系统关键包**展开卡片时：errorContainer「关键系统包。限制此应用可能导致不稳定。」  
  图标是 `Icons.Default.BatteryAlert`，容易和系统低电量警告搞混，但这是 **Idle 设置页 UI**。

---

## 2. Sleep Mode（睡眠模式）+ Voltage Deep Sleep

### 2.1 射频级 Sleep Mode（Lunaris / Voltage 都有）

设置路径：`Settings → 电池 → SleepMode`（`com.android.settings.fuelgauge.sleepmode.SleepMode`）。Havoc 血统。

`VoltageUtils.SleepModeController.enable()` 在 `SLEEP_MODE_ENABLED=1` 时：

| 键 | 默认 | 作用 |
|----|------|------|
| `SLEEP_MODE_WIFI_TOGGLE` | 1 | 关 Wi‑Fi（关模式时按进入前状态恢复） |
| `SLEEP_MODE_BLUETOOTH_TOGGLE` | 1 | 关蓝牙 |
| `SLEEP_MODE_CELLULAR_TOGGLE` | 1 | 关移动数据 |
| `SLEEP_MODE_SENSORS_TOGGLE` | 1 | 关传感器隐私 |
| `SLEEP_MODE_RINGER_MODE` | 0=不改 | 1 振动 / 2 DND / 3 静音 |

还有 Toast + 常驻通知（点通知发 `SLEEP_MODE_TURN_OFF`）。

`SleepModeService` 管定时：关 / 日落到日出 / 自定义时段 / 日落到某时 / 某时到日出。用 `AlarmManager` + Twilight。

这是 **射频级**省电，和 IdleManager 杀后台正交。Lunaris 用 `IDLE_MANAGER_SLEEP_MODE_TRIGGER` 把两者串起来。

### 2.2 Voltage Deep Sleep（不是 Lunaris IdleManager）

设置页同一屏有 `sleep_mode_idle_toggle`（标题 **Deep Sleep**，默认 **关**）：

> Pauses background activity for user apps while Sleep mode is active. Notifications may be delayed until it ends.

实现：`SleepModeService` → `SleepModeIdleController`（版权 VoltageOS 2026）。

当 **Sleep Mode 开且 Deep Sleep 开**：

1. 给已安装 App 做一次 standby bucket 快照
2. 把**非系统、非当前 FOREGROUND、非默认拨号/短信/闹钟**的包全部 `setAppStandbyBucket(RESTRICTED)`
3. 每 20 min 再 apply 一次
4. 关掉 Sleep Mode 或 Deep Sleep：按快照恢复桶

和 Lunaris IdleManager 的差别：

| | Lunaris IdleManager | Voltage Deep Sleep |
|--|---------------------|-------------------|
| 范围 | 用户点名的包 | 几乎所有用户 App |
| 动作 | Rare / Restricted / Kill / Full Kill | 只 Restricted |
| 触发 | 灭屏循环扫描 | Sleep Mode 期间一直 |
| 空闲门槛 | 15 min UsageStats | 无 |
| 前台判定 | FGS 也算前台 | 只有 `IMPORTANCE_FOREGROUND` |
| 设置页 | Idle Manager（Infinity） | 睡眠模式里一个开关 |

两边**不要合成一个功能**。若以后要「Lunaris 同款」，应迁 IdleManager，而不是改 Deep Sleep。

---

## 3. AOD / 灭屏面板（显示省电）

详见 [`docs/infinityx-suite-user-decisions.md`](../infinityx-suite-user-decisions.md)「AOD 约 5 秒后频闪」。

- `DozeScreenState.ENTER_DOZE_DELAY = 4000`：灭屏过渡约 4s 后才切 `Display.STATE_DOZE`
- cerro overlay：`source/device/nubia/sm8650-common/rro_overlays/SystemUIResCommon_Sys/res/values/config.xml` 里 `doze_display_state_supported=true`，所以 Voltage 上也会进硬件 DOZE
- `DozeScreenStatePreventingAdapter`：当 `getDisplayStateSupported()==false` 时把 `STATE_DOZE` 映成 `STATE_ON`（AOSP 默认机制，不是 Lunaris 开关）
- 旧 Artist 补丁：`Settings.Secure.aod_power_save_mode`  
  - 1：硬件 DOZE（省电，可能频闪）  
  - 0：强制走 PreventingAdapter（防频闪、更耗电）  
- **不要**把这件事当成 `DozeAodScreenOffTimeout`（那是 burn-in 超时关面板）

Voltage `DozeParameters.getDisplayStateSupported()` 只读资源 bool + `doze.display.supported`，**不读** `aod_power_save_mode`。

---

## 4. 电量警告弹窗（系统级，用户说的「那个」）

Lunaris **没有**另写一套低电对话框。用户看到的是 AOSP SystemUI 这条链。Voltage 主线同样在。AOSP 字符串注释仍写 “displayed to the user in a **dialog**”，实现上日常低电是 **通知**；真正的 `SystemUIDialog` 是「要开启省电模式吗？」确认框。

### 4.1 阈值（framework `config.xml`，cerro 未 overlay）

| 资源 | 默认 | 含义 |
|------|------|------|
| `config_lowBatteryWarningLevel` | **20%** | 低电提醒；`BatteryService` 发 `ACTION_BATTERY_LOW` 也用这个 |
| `config_criticalBatteryWarningLevel` | **10%** | 严重低电 |
| `config_lowBatteryCloseWarningBump` | **5** | 回升到 20+5=**25%** 才关提醒（标准 bucket 路径） |
| `config_lowBatteryAutoTriggerDefaultLevel` | **15%** | 自动省电模式建议阈值（设置页，不是弹窗本身） |
| `config_shutdownIfNoPower` | true | 电量到 0 且未充电则关机 |
| `config_shutdownBatteryTemperature` | 680 | 68.0℃ 热关机 |

`PowerUI.findBatteryLevelBucket()`（仍用来染色 / 播提示音）：

- `≥ 25%` → bucket `1`（OK）
- `> 20%` → `0`
- `≤ 20%` → `-1`（警告）
- `≤ 10%` → `-2`（严重）

### 4.2 何时弹出（Voltage 实际走的是 hybrid 判定）

`PowerUI` 听 `ACTION_BATTERY_CHANGED`，然后 `maybeShowBatteryWarningV2`。

注意：`EnhancedEstimatesImpl.isHybridNotificationEnabled()` 在 Voltage 上 **return false**（没有剩余时间估算）。但 `maybeShowBatteryWarningV2` **仍然调用** `maybeShowHybridWarning`，不用旁边那个 `shouldShowLowBatteryWarning`（按 bucket 下降触发）。标准路径目前是死代码。

hybrid 判定在非 hybrid 快照上的效果：

- 未插电、状态已知、未开 Battery Saver
- 电量 **≤ 20%**：本充电周期第一次 → 出低电警告
- 电量 **≤ 10%**：本周期第一次严重警告
- 充回 **≥ 30%**（`CHARGE_CYCLE_PERCENT_RESET`）才允许本周期再弹
- 关掉：已开省电、插上电、或电量 > 20%

所以用户体感是：**掉到约 20% 出一次「要开启省电模式吗？」通知，充过 30% 之前不再刷**。不是每降一个 bucket 弹一次。

若设置了「按百分比自动开省电」（`AUTOMATIC_POWER_SAVE_MODE` = percentage **且** `LOW_POWER_MODE_TRIGGER_LEVEL > 0`），`showWarningNotification()` **直接 return**——避免自动省电和手动提醒抢戏。

`BatteryService.shouldSendBatteryLowLocked()` 仍会在掉到 20%（或拔电时已 ≤20%）发 `ACTION_BATTERY_LOW`，给别的组件用，不是 UI。

### 4.3 用户看见的两层 UI

**① 通知（多数情况先看到这个，heads-up 看起来像弹窗）** — `PowerNotificationWarnings.showWarningNotification()`

- 渠道 `NotificationChannels.BATTERY`，tag `low_battery`，`SystemMessage.NOTE_POWER_LOW`
- 标题：`battery_low_title` → **「要开启省电模式吗？」**
- 正文：`battery_low_description` → 「电池还剩 x% 的电量。省电模式会开启深色主题，限制后台活动并延迟通知。」
- 严重档（非 hybrid 时 `bucket < -1`，即 ≤10%）把通知染成 `colorError`（红）
- 动作：**「不用了」** / **「开启」**（`ACTION_START_SAVER`）
- 点通知体：进电池/省电设置
- 删除通知：`ACTION_DISMISSED_WARNING`

点「开启」走 `BatterySaverUtils.setPowerSaveMode(..., needFirstTimeWarning=true)`。若用户从未确认过省电模式，**先不真正开启**，改发 `PNW.startSaverConfirmation` 弹出下面的对话框。

**② 对话框（真正的 SystemUI 弹窗）** — `showStartSaverConfirmation()`

`SystemUIDialog`：

- 标题 `battery_saver_confirmation_title`：**「要开启省电模式吗？」**
- 正文：`battery_low_intro` 或带 Learn more 链接的 `battery_saver_description_with_learn_more`
- 正按钮：开启 → `setPowerSaveMode(true)`，reason `SAVER_ENABLED_CONFIRMATION`
- 负按钮：取消
- `config_extra_battery_saver_confirmation=false`（Voltage 未改）：确认框由 SystemUI 自己画，不外包

还可能从：QS 省电磁贴第一次打开、`ACTION_SHOW_START_SAVER_CONFIRMATION`。

确认后写 `LOW_POWER_WARNING_ACKNOWLEDGED` **和** `EXTRA_LOW_POWER_WARNING_ACKNOWLEDGED`（两个都要非 0 才算「已经看过」）。锁屏且相关 flag 打开时，可能跳过对话框直接开省电。

第 4～8 次手动开省电，且还没设百分比自动开启、用户没点过「不再建议」，会再出 **自动省电建议通知**（`auto_saver_title`：「点按即可预设省电模式」）。这不是低电警告。

同文件里还有、但不是日常低电：无效充电器通知、USB 过热对话框、皮肤温度警告、热关机警告。

### 4.4 点「开启」之后系统省电模式做什么

标准 AOSP Battery Saver（**不是** IdleManager / Deep Sleep）：

- 限制后台作业 / 网络
- 可强制深色主题
- 延迟部分通知
- `BatterySaverPolicy` 里的动画/刷新等策略

IdleManager 的 Kill/Restricted **不会**因为这个弹窗自动跑。Deep Sleep 也不会。

### 4.5 Settings 电池页上的「电池电量低」提示

`LowBatteryTip`：设置 → 电池 页面的 tip 卡片（「电池电量低 / 开启省电模式可延长电池续航时间」），`showDialog=false`。不是 SystemUI overlay，不要和上面的通知/确认框搞混。

---

## 5. BatteryBar（不是省电）

`com.android.systemui.lunaris.batterybar`（crDroid 血统）。`BATTERY_LOW_VALUE = 20`，低于此用 `statusbar_battery_bar_battery_low_color`。设置键 `Settings.System.statusbar_battery_bar*`。restore 白名单里的「省电条」指这个 UI。Voltage `source/` 里没有 `lunaris/` 包。

---

## 6. 和底层 AOSP Doze 的关系

IdleManager **叠在** `DeviceIdleController` / App Standby 上面：

- 系统 Doze 已经会推迟 Job、限制网络
- IdleManager 额外把用户点名的包推进 RARE/RESTRICTED 或直接 kill
- Doze 进入时它会加扫一轮，等于「系统已经 idle 了，再狠一点」
- 扫描自己用 `setExactAndAllowWhileIdle` + 最多 3 min PARTIAL wakelock，会轻微抵消 Doze

没有配置 App 时，Lunaris 日常续航主要靠：AOSP Doze + Sleep Mode（+ 可选 Deep Sleep）+ AOD DOZE + 用户自己开的 Battery Saver。

---

## 7. Voltage 主线缺口（若要「Lunaris 同款省电」）

当前 `source/`（Voltage 17）：

- **无** `packages/SystemUI/.../lunaris/`（`restore-lunaris-systemui-build.sh` 仍列出该目录，Voltage git 里 checkout 会空）
- **无** `Settings.Secure.IDLE_MANAGER*`
- **无** Idle Manager 设置页
- **有** Sleep Mode、Deep Sleep、AOSP 低电通知/确认框、`ENTER_DOZE_DELAY=4000`、cerro `doze_display_state_supported=true`
- `aod_power_save_mode` 未在 Voltage Settings / `DozeParameters` 出现

要迁 IdleManager，至少需要：SystemUI 管理器 + `Settings.java` 键 + 设置页 + `CentralSurfaces` 灭屏/亮屏钩子。不要和 Rising 电源菜单文件交叉。也不要复用 Deep Sleep 当 IdleManager——范围和动作都不同。

可复用对照：

```
backups/baselines/qs-infinity-project-pre-20260701-145056/tree/source/frameworks/base/packages/SystemUI/src/com/android/systemui/lunaris/
reference/feature-mirrors/infinityx/frameworks_base/packages/SystemUI/src/com/android/systemui/infinity/IdleManager.java
reference/feature-mirrors/infinityx/frameworks_base/packages/SystemUI/src/com/android/systemui/statusbar/phone/CentralSurfacesImpl.java
reference/feature-mirrors/infinityx/packages_apps_InfinitySuite/src/com/infinity/suite/fragments/IdleManagerSettings.kt
source/frameworks/base/services/core/java/com/android/server/power/SleepModeIdleController.java
source/frameworks/base/packages/SystemUI/src/com/android/systemui/power/PowerUI.java
source/frameworks/base/packages/SystemUI/src/com/android/systemui/power/PowerNotificationWarnings.java
```

---

## 8. 实现上的坑（迁的时候会踩）

1. **`IDLE_MANAGER_TIMEOUT` 是死键**；UI 字符串有 15/60 min 策略，运行时写死 15 min。
2. **SleepMode BroadcastReceiver 没注册**，只靠 ContentObserver。
3. **Rare 不会升级成 Restricted**（bucket 短路）。
4. **Full Kill 反射 `forceStopPackage` 后再无条件 `killBackgroundProcesses`**。
5. UsageStats 空 → 当空闲，没授权时会误杀。
6. Voltage `maybeShowBatteryWarning`（bucket 下降）是死代码；真机低电走 hybrid「每周期一次、30% 重置」。
7. `restore-lunaris-systemui-build.sh` 在 Voltage 树上恢复 `lunaris/` 是空操作。
8. Deep Sleep 默认关；打开后比 IdleManager 猛得多（全用户 App Restricted）。

---

## 9. 搜索关键词

`LunarisIdleManager`、`IDLE_MANAGER`、`idle_manager_apps`、`IDLE_MANAGER_TIMEOUT`、`SleepModeIdleController`、`SLEEP_MODE_IDLE_TOGGLE`、`PowerNotificationWarnings`、`showLowBatteryWarning`、`maybeShowHybridWarning`、`CHARGE_CYCLE_PERCENT_RESET`、`battery_saver_confirmation_title`、`config_lowBatteryWarningLevel`、`SleepModeController`、`ENTER_DOZE_DELAY`、`aod_power_save_mode`、`doze_display_state_supported`、`STATUSBAR_BATTERY_BAR`

## 10. 相关文档

- [`infinityx-lunaris-auroraos-layers.md`](../infinityx-lunaris-auroraos-layers.md) — 分层（路径级）
- [`infinityx-suite-user-decisions.md`](../infinityx-suite-user-decisions.md) — AOD 频闪 vs 省电
- `docs/TROUBLESHOOTING.md` — 「IdleManager / Deep Sleep / 低电弹窗易混」
