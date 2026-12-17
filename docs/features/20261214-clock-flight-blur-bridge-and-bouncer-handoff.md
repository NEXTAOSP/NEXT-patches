# 时钟状态栏双向融合飞行动画 & 密码页解锁从状态栏飞入桌面组件实现规格文档

> 日期：2026-12-14  
> 适用对象：后续执行代码改造的 AI / 开发者  
> 涉及仓库：`source/frameworks/base`（SystemUI）、`source/packages/apps/Launcher3`

---

## 一、需求目标总览

1. **升级「锁屏 ↔ 顶栏状态栏时钟」双向飞行动画（消除样式跳变与重影）**
   - 解决当前“大小位置对上了，但时钟样式在起点/终点突然跳变、叠影”的问题。
   - 核心渲染管线：**大字期退掉液态玻璃 → 高速中段 Blur-Bridge（瞬态高斯模糊）+ 逐字符中心对齐的双字形交叉溶解 → 像素级对齐真实状态栏 `R.id.clock` 并防重影隐藏真时钟**。
   - 覆盖三条链路：
     1. **锁屏直接解锁 → 桌面非时钟页**（Launcher3 `CosClockUnlock.StatusBarFlight`）
     2. **锁屏直接解锁 → 应用内**（SystemUI `PrismClockReturnFlight.startUnlockToStatusBarFlight`）
     3. **非时钟页 / 应用内 → 熄屏/锁屏**（SystemUI `CosFluidClock` 与 `PrismClockReturnFlight.start`）

2. **输入密码页（`PrimaryBouncer`）期间不显示锁屏大时钟，密码解锁到桌面后时钟从状态栏飞入桌面时钟组件**
   - 在 `PRIMARY_BOUNCER` 页面期间，锁屏大时钟保持隐藏（`alpha = 0f`），绝不与密码键盘同屏或抢层级。
   - 当用户**从密码页解锁成功进入桌面**，且**当前桌面页存在时钟组件（`LockscreenClockWidgetView`）**时：
     - 时钟从**左上角状态栏 `R.id.clock` 的真实屏幕位置**起飞，使用同一套「状态栏字体 → Blur-Bridge 融合成桌面时钟样式 → 展开液态玻璃」动画，平滑飞入并落地接管桌面时钟组件。
   - 当用户从密码页解锁进入的是**应用**，或**桌面非时钟页**时，时钟本来就在状态栏上，**不触发**状态栏到桌面的飞行。

---

## 二、现有代码基线与痛点分析

当前仓库已经具备基础状态栏双向飞行骨架，但存在以下 4 个核心问题：

1. **样式硬切 / 起终点字体不一致**
   - `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt` 中的 `StatusBarFlight` 全程用 `FluidDigits` 缩小，到 `p = 0.65..1.0` 时才淡出，露出顶栏系统常规字体的 `R.id.clock`，导致末段样式突变。
   - `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismClockReturnFlight.kt` 中的 `startUnlockToStatusBarFlight()` 离开锁屏瞬间就直接用 `sans-serif-medium` 绘制，起点样式突变；锁屏飞出时（`CosFluidClock.kt`、`PrismClockReturnFlight.start()`）又直接以大时钟样式从顶栏放大。
2. **Launcher3 使用估算坐标，且真状态栏 `R.id.clock` 未隐藏导致重影**
   - `CosClockUnlock.StatusBarFlight` 自己按 `statusBarHeight` 和 `20dp` 估算状态栏时钟坐标，与 SystemUI 实际 `R.id.clock`（受通知图标、网速、挖孔偏移影响）存在像素偏差。
   - 飞行期间真实 `R.id.clock` 保持 `alpha = 1f`，造成双字叠影。
3. **液态玻璃在小尺寸下的渲染边界**
   - 状态栏时钟仅约 `14sp`，如果在小尺寸下继续跑数十像素的折射 Shader 会糊成光斑，必须在缩放前期就平滑退回实色 2D 绘制。
4. **密码页解锁路径（`PRIMARY_BOUNCER -> GONE`）缺少状态栏→桌面时钟飞行**
   - 在 `LockscreenToPrimaryBouncerTransitionViewModel.kt`（第 63–81 行）进入密码页时，`lockscreenAlpha` 已在 `200ms` 内淡出为 `0f`。
   - 密码解锁时，由于 `CosFluidClockFace` 处于 `alpha <= 0f`（或隐藏状态），`InWindowLauncherUnlockAnimationManager.handoff()`（第 148–157 行）拿不到锁屏大时钟矩形，返回 `null`，最终 Launcher 只做常规缩放进入，没有时钟从状态栏飞入桌面时钟组件的动画。

---

## 三、核心动画设计：Blur-Bridge + 逐字对齐双层融合

所有涉及「**锁屏/桌面大时钟 ↔ 状态栏小时钟**」的飞行（无论正向还是反向），统一遵循同一套物理与光学过渡模型：

### 1. 时间轴分段（设归一化进度 `p ∈ [0, 1]`，以“大时钟 → 状态栏”为例；反向“状态栏 → 大时钟”把 `p` 取 `1 - p` 即可）

| 进度区间 | 几何与拉伸度 | 液态玻璃 vs 实色 | 字体融合（Blur-Bridge） | 真实状态栏 `R.id.clock` |
| --- | --- | --- | --- | --- |
| `0.00 → 0.30` | 位置/尺寸平滑插值；`FluidDigits` 拉伸度 `height` **提前快速收敛到 `targetStretch`（60f）**（用 `easeOut` 映射 `p / 0.35`） | 液态玻璃强度 `1.0 → 0.0`，实色起点字形 `0.0 → 1.0` | 纯起始样式（100% 起点字形） | 保持显示或尚未接近 |
| `0.25 → 0.55` | 高速飞行中段，继续向终点缩移 | 已退回纯实色 2D Canvas（无折射 Shader 开销） | **核心融合区**：见下方公式 | 在 `p >= 0.45`（或接近顶栏时）设为 `alpha = 0f` 防重影 |
| `0.55 → 0.90` | 精准对齐真实 `R.id.clock` 屏幕矩形 | 纯实色目标字体（与 `R.id.clock` 同 `Typeface`） | 100% 状态栏字体 | `alpha = 0f` |
| `0.90 → 1.00` | 到达终点像素对齐 | 飞行层从 `1 → 0` 或直接一帧交接 | 100% 状态栏字体 | 恢复 `alpha = 1f`（交接零闪烁） |

> **说明**：如果是**自定义 `ClockStyle`（非 `FluidDigits`，共 94 套表盘）**：
> - 起点层是桌面/锁屏表盘位图（`Bitmap`），目标层是状态栏字体文本。
> - 同样在 `0.00 → 0.35` 退出液态玻璃变成实色位图；`0.25 → 0.55` 区间对位图和状态栏字体做 Blur-Bridge 交叉溶解；`0.55 → 1.00` 纯状态栏字体落位。

### 2. 逐字符中心对齐 + Blur-Bridge 算法细节

为防止 `"12:34"` 两种字体整体宽度不同导致冒号左右漂移或数字重影：

1. **逐字符中心对齐（Per-Character Slot Alignment）**：
   - 将时间字符串按字符拆分（如 `"1"`, `"2"`, `":"`, `"3"`, `"4"`）。
   - 对于起始样式和目标样式，分别测量每个字符在当前插值字号下的占位中心 `cx_i`（对于冒号等固定分隔符可直接取整串比例中心）。
   - 绘制时按各自字符槽位居中对齐绘制，或者在整串居中基准上对各字符做 `lerp(cx_from_i, cx_to_i, mixT)`，确保切换瞬间每个数字就在原地变化，不横向跳动。

2. **瞬态高斯模糊桥接（Blur-Bridge）**：
   - 设交叉窗口 `t = clamp((p - 0.25f) / 0.30f, 0f, 1f)`（即 `p ∈ [0.25, 0.55]`）。
   - 模糊半径曲线（抛物线峰值）：
     ```kotlin
     val blurSigmaPx = sin(t * PI).toFloat() * (2.5f * density)
     ```
     - 在 `t = 0`（`p = 0.25`）和 `t = 1`（`p = 0.55`）时模糊半径为 `0`，性能零常驻开销；
     - 在 `t = 0.5`（`p = 0.40` 速度最快时刻）达到峰值 `2.5dp`，用 `Paint.maskFilter = BlurMaskFilter(blurSigmaPx, BlurMaskFilter.Blur.NORMAL)`（或视图层 `RenderEffect.createBlurEffect`）将两个字形的边缘笔画柔和化开。
   - 两层透明度：
     ```kotlin
     val fromAlpha = (1f - t)
     val toAlpha = t
     ```
     这样在人眼高速追踪飞行轨迹时，两个字形边缘会像液滴一样自然“溶”过去，不会看到两条硬生生的重影线。

---

## 四、状态栏 `R.id.clock` 真实数据同步与防重影协议

### 1. SystemUI 侧需要采集并发布的真时钟信息
修改 `source/frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismClockReturnFlight.kt` 与 `PhoneStatusBarViewController.kt`：

- `registerStatusBarClock(view: View)` 除了记录 `R.id.clock` 的 `Rect`（屏幕坐标），还需记录并更新：
  - `textSizePx: Float`（来自 `(view as? TextView)?.textSize`）
  - `typeface: Typeface?`（来自 `(view as? TextView)?.typeface`）
  - `textColor: Int`（或当前暗/亮色调）
  - `text: String`（真实格式化后的状态栏时钟文本，确保 12/24 小时制一致）
- 新增控制真实状态栏时钟临时隐身的方法：
  ```kotlin
  fun setStatusBarClockFlightHidden(hidden: Boolean)
  ```
  - 内部维护一个计数或布尔令牌（带超时保护，例如最多 `800ms` 自动恢复，防止异常中断导致顶栏时钟永久消失！）：
  - 当 `hidden == true` 时将 `statusBarClockRef?.get()?.alpha = 0f`；恢复时设为 `1f`。

### 2. SystemUI ↔ Launcher3 跨进程同步方式
Launcher3 运行在独立进程 `com.android.launcher3`，需要拿到 SystemUI 真实 `R.id.clock` 的坐标与参数：

- **方案 1（推荐，复用现有广播/Binder 通道）**：
  - 在 `InWindowLauncherUnlockAnimationManager.kt` 调用 `launcher.prepareForUnlock(...)` 或由 `PrismClockReturnFlight` 在状态栏 `R.id.clock` 布局变化时，向 `com.android.launcher3` 发送一条轻量的带包名广播 `org.prismengine.action.STATUS_BAR_CLOCK_SNAPSHOT`（携带 `left, top, right, bottom, textSizePx`），或在 `ILauncherUnlockAnimationController` / `SmartspaceState` 现有通道上顺带传递。
  - 同时，Launcher3 在 `StatusBarFlight` 与新增的 `StatusBarToHomeFlight` 起飞/落位关键帧时，通过单向广播 `org.prismengine.action.SET_STATUSBAR_CLOCK_HIDDEN`（extra `hidden: Boolean` + `tokenMs`）通知 SystemUI `PrismGlassStartable` 调用 `PrismClockReturnFlight.setStatusBarClockFlightHidden(hidden)`。
  - **必须保留超时保护**：SystemUI 端收到 `hidden = true` 后挂一个 `mainHandler.postDelayed(..., 900L)` 兜底自动恢复 `alpha = 1f`，避免 Launcher 异常被杀后顶栏时钟消失。

---

## 五、密码页（`PrimaryBouncer`）隐藏与解锁后「状态栏 → 桌面时钟」飞行全链路

### 1. 密码页期间时钟状态（必须不显示）
- **验证/保持现有机制**：
  - `LockscreenToPrimaryBouncerTransitionViewModel.kt`（第 63–81 行）将 `lockscreenAlpha` 在 `200ms` 内降至 `0f`，确保密码页期间锁屏时钟不可见。
  - 在 `CosFluidClockFace`（`CosFluidClock.kt`）和 `ClockStyle.kt` 中确认：当 `alpha <= 0.01f` 时立即停止并隐藏时钟液态玻璃层（`PrismGlassSupport.releaseFluidClockGlyphs()` / `hideLayerOnly()`），防止密码页背景模糊之上残留玻璃图层。
  - 若用户在密码页按返回回到锁屏（`PRIMARY_BOUNCER -> LOCKSCREEN`），只恢复锁屏 `alpha` 即可，不触发状态栏飞回动画。

### 2. 密码页解锁（`PRIMARY_BOUNCER -> GONE`）进入桌面：状态栏 → 桌面时钟飞行

#### Step A：SystemUI 侧判定与交接（`KeyguardUnlockAnimationController.kt` & `InWindowLauncherUnlockAnimationManager.kt`）
1. 在 `KeyguardUnlockAnimationController.kt` 中检查解锁来源状态：
   - 记录本次解锁是否经过密码页（`unlockedFromBouncer`：可通过 `keyguardStateController` / `KeyguardTransitionInteractor` 判断当前是否从 `PRIMARY_BOUNCER` 过渡到 `GONE`，或者 `handoff()` 返回 `null` 时检查时钟在锁屏界面是否因 Bouncer 隐藏）。
   - 在 `onKeyguardGoingAwayChanged()`（第 485 行）：
     - 若 `canPerformInWindowLauncherAnimations() == true`（即桌面在下方）：
       - 走 `prepareForInWindowLauncherAnimations()`。
     - 若 `canPerformInWindowLauncherAnimations() == false`（即解锁直接进应用）：
       - **如果是从密码页解锁进应用**（锁屏大时钟本来就已经隐藏）：此时**不启动** `startUnlockToStatusBarFlight()`（因为时钟已经不在屏幕中间了，直接留在状态栏即可）。
       - **如果是从锁屏直接指纹/人脸解锁进应用**（锁屏大时钟处于显示状态）：正常执行 `PrismClockReturnFlight.startUnlockToStatusBarFlight()`。

2. 在 `InWindowLauncherUnlockAnimationManager.kt` 中改造 `prepareForUnlock()`（第 140–157 行）：
   - 当 `handoff()` 返回 `null`（典型场景：从密码页解锁，锁屏大时钟已被隐藏，`alpha == 0` 或不可见）**且**确实是从锁屏/密码页解锁进入 Launcher 时：
     - 不要传空的 `Rect()`，而是从 `PrismClockReturnFlight.getStatusBarClockRect(context)` 取**真实状态栏 `R.id.clock` 的屏幕矩形**作为 `startBounds`，并传入特殊标记 **`fontHeight = -2`**（约定：`fontHeight > 0` = Fluid 大时钟；`fontHeight == 0` = 大自定义/AOSP 表盘；`fontHeight == -1` = 小自定义/AOSP 表盘；**`fontHeight == -2` = 来自状态栏时钟**）。
     - 调用 `launcher.prepareForUnlock(true, statusBarRect, -2)`。

#### Step B：Launcher3 侧新增 `StatusBarToHomeFlight`（`CosClockUnlock.kt`）
在 `source/packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt` 的 `prepare(bounds: Rect?, fontHeight: Int)` 中：

1. **分支判断**：
   - 当 `fontHeight == -2` 时：
     - 检查 `val widget = landingClock()`：
       - **如果 `widget == null`**（用户当前停留在桌面第 2+ 页、或无时钟组件页面）：
         - **不创建任何飞行动画**（`flight = null`），只保留桌面常规缩放弹入动画即可，因为时钟已经在状态栏上。
       - **如果 `widget != null`**（当前桌面页有 `LockscreenClockWidgetView`）：
         - 创建 **`StatusBarToHomeFlight(widget, bounds)`**！

2. **`StatusBarToHomeFlight` 的完整执行过程**：
   - **初始化（`init`）**：
     - 立即隐藏桌面目标时钟：`widget.fluid?.digitsShown = false; widget.fluid?.dateAlpha = 0f` 或 `widget.setClockHidden(true)`（并在 `restoreHost()` 中恢复）。
     - 通知 SystemUI 隐藏真实状态栏 `R.id.clock`（防起飞瞬间重影）。
     - 起点 `fromRect` = 传入的状态栏 `R.id.clock` 屏幕矩形（转换到 `dragLayer` 坐标系），起始字体 = 状态栏 `Typeface`（`sans-serif` / 从 SystemUI 同步来的 `textSizePx`）。
   - **飞行中（`onDraw`，弹簧进度 `p: 0f → 1f`）**：
     - 通知 SystemUI 恢复状态栏 `R.id.clock` 的时机：当 `p > 0.15f` 时其实就可以让顶栏时钟按需保持或淡回？**注意**：用户解锁到桌面后，状态栏右上角/左上角在桌面上**本来就应该继续显示顶栏时钟**，所以有两种更自然的细节可选（推荐 **①**）：
       - ① **“分身牵引”效果**：起飞瞬间（`p = 0..0.12`）隐藏真 `R.id.clock` 避免原地叠影；当飞行时钟飞离顶栏区域后（`p >= 0.20`），真 `R.id.clock` 轻量淡入（`alpha: 0 -> 1` over `120ms`）留在顶栏，而飞行出的分身继续放大飞向桌面时钟组件！
       - ② **或者等飞完全程再显示**（如果你们希望桌面上有顶栏时钟则①最自然，因为桌面上顶栏时钟不会消失）。
     - **几何插值**：从状态栏小框平滑放大飞向 `liveClock()`（桌面时钟组件真实位置和大小）。
     - **Blur-Bridge 融合**：
       - `p ∈ [0.00, 0.20]`：主要按状态栏字体从 `14sp` 放大并向下飞出；
       - `p ∈ [0.20, 0.55]`：开启瞬态 Blur-Bridge（`0 → 2.5dp → 0`）+ 逐字符中心对齐，将状态栏字体平滑溶入 `FluidDigits`（或 `widget.snapshot` 自定义表盘位图），同时 `FluidDigits` 拉伸度从 `60f` 平滑展开到目标 `rest.height`；
       - `p ∈ [0.55, 1.00]`：实色过渡为桌面时钟真实液态玻璃（`PrismLauncherClockGlass`），100% 对齐目标组件大小。
   - **落地（`land()`）**：
     - `flying = false`
     - 恢复宿主时钟显示（`clock.digitsShown = true; clock.refreshGlassNow(takeOver = true)` 或 `widget.setClockHidden(false); widget.refreshGlassNow(takeOver = true)`），日期标签 `dateAlpha` 在 `200ms` 内淡入。
     - 确保通知 SystemUI 恢复真 `R.id.clock` 可见，并 `postOnAnimation { remove() }` 移除飞行图层。

---

## 六、关键文件改造清单

| 模块 | 文件路径 | 改造内容 |
| --- | --- | --- |
| SystemUI | `frameworks/base/packages/SystemUI/src/com/android/systemui/prism/PrismClockReturnFlight.kt` | 1. 缓存真实 `R.id.clock` 的 `Rect`、`textSize`、`Typeface`、`color`、`text`。<br>2. 新增 `setStatusBarClockFlightHidden(hidden)`（含 900ms 兜底自动恢复）。<br>3. `startUnlockToStatusBarFlight` 与 `start` 接入「大字退玻璃 → Blur-Bridge 逐字融合 → 状态栏字体」。<br>4. 抽出公共的 Blur-Bridge + 逐字符绘制工具函数，供三条路径共用。 |
| SystemUI | `frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/composable/clock/CosFluidClock.kt` | 1. 非时钟页熄屏飞回（`fromStatusBar == true`）接入：前段状态栏字体放大 → Blur-Bridge 溶入 `FluidDigits` → 后段展开液态玻璃；起点期通知隐藏真 `R.id.clock` 防重影。 |
| SystemUI | `frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/KeyguardUnlockAnimationController.kt` | 1. 区分“密码页解锁进应用”与“锁屏直接解锁进应用”：密码页解锁进应用时时钟已在状态栏，不重复播 `startUnlockToStatusBarFlight`。 |
| SystemUI | `frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/InWindowLauncherUnlockAnimationManager.kt` | 1. 当 `handoff()` 为 `null`（如密码页解锁进桌面）时，以真实状态栏 `R.id.clock` 的屏幕矩形 + `fontHeight = -2` 传给 `launcher.prepareForUnlock(true, statusBarRect, -2)`。 |
| SystemUI | `frameworks/base/packages/SystemUI/src/com/android/systemui/lockscreen/PrismGlassStartable.kt` | 1. 接收 Launcher3 发来的 `SET_STATUSBAR_CLOCK_HIDDEN` 广播并调用 `PrismClockReturnFlight.setStatusBarClockFlightHidden()`。<br>2. 在状态栏时钟快照更新时同步广播 `STATUS_BAR_CLOCK_SNAPSHOT` 给 `com.android.launcher3`。 |
| Launcher3 | `packages/apps/Launcher3/quickstep/src/com/android/quickstep/cos/CosClockUnlock.kt` | 1. `StatusBarFlight` 升级为：对齐 SystemUI 同步来的真实状态栏时钟坐标 + 前段退玻璃并收敛 `height` + 中段 Blur-Bridge 逐字溶入系统状态栏字体 + 通知隐藏/恢复真 `R.id.clock`。<br>2. 新增 `StatusBarToHomeFlight`：当 `fontHeight == -2` 且 `landingClock() != null` 时，从状态栏位置起飞，经 Blur-Bridge 溶入 `FluidDigits` / `Face` 并展开液态玻璃，精准落地接管桌面时钟组件；若 `landingClock() == null` 则跳过飞行。 |

---

## 七、边界与防坑注意事项（务必检查）

1. **避免重影和真时钟永久隐身**：任何 `setStatusBarClockFlightHidden(true)` 必须配对 `false`，且 SystemUI 端必须有 `900ms` 超时自动恢复机制，防止 Launcher 进程被杀或动画取消导致顶栏时钟消失。
2. **自定义 94 套 `ClockStyle` 表盘兼容性**：
   - 在密码页解锁到桌面时，若桌面组件使用的是 `LockscreenClockWidgetView.FaceView`（即 `widget.fluid == null && widget.snapshot != null`），`StatusBarToHomeFlight` 同样必须能从状态栏字体经 Blur-Bridge 溶入 `widget.snapshot` 位图，不能只写 `FluidDigits` 分支。
   - 当 `widget.snapshot` 尚未生成时，回退常规桌面弹入，并在 `restoreHost()` 确保 `widget.setClockHidden(false)`。
3. **不破坏“手势跟手取消回弹”与“快速连续亮灭屏”**：
   - 连续快速开关屏或锁屏滑动取消时，新一次 `prepare()` / `start()` 必须先 `cancel()` 上一次动画并立即 `restoreHost()` + 恢复真 `R.id.clock`。
4. **AOSP 原生时钟限制**：当前方案仍聚焦于默认 `CosFluidClock` 与 94 套自定义 `ClockStyle`，AOSP 原生时钟插件暂不纳入此连贯飞行动画改造范围。

---

## 八、验收测试用例

1. **锁屏（未设密码或指纹直接解锁）→ 桌面第 2 页 / 应用抽屉 / 直接进应用**：
   - 锁屏大时钟平滑缩小，大字期自然退掉液态玻璃，高速中段经轻模糊平滑变为系统状态栏字体，精准落入左上角状态栏 `R.id.clock`，无重影、无末段突然跳变。
2. **在桌面第 2 页 / 应用内按电源键锁屏**：
   - 亮屏/锁屏瞬间，时钟从左上角状态栏 `R.id.clock` 真实位置起飞，状态栏字体平滑溶入锁屏大时钟并展开液态玻璃，无原地闪现。
3. **进入密码页（`PrimaryBouncer`）**：
   - 密码页全程不显示锁屏大时钟，不遮挡键盘。
   - 若在密码页返回锁屏：锁屏大时钟淡回。
4. **在密码页输对密码解锁 → 桌面时钟页**：
   - 密码键盘退出后进入桌面时，时钟从左上角状态栏位置起飞，平滑放大并溶入桌面时钟组件（支持灵动时钟和自定义表盘），最终无闪烁接管桌面组件与液态玻璃。
5. **在密码页输对密码解锁 → 桌面第 2 页 或 直接进入应用**：
   - 时钟留在状态栏，**不会**凭空从屏幕中间或状态栏乱飞。
