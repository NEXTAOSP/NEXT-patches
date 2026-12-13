# 时钟液态玻璃与时钟动画：缺陷修复 + 熄屏反向飞行

> **日期**：2026-12-09
> **设备**：`cerro`（NX721J / Z60 Ultra，Android 17 / AuroraAOSP 17.0.184）
> **前序**：[液态玻璃 v3（真实场景时钟玻璃）](20261208-liquid-glass-v3-clock-real-scene-qs-completeness.md)、[统一 Kyant0 玻璃 + COS 时钟动画](../GOAL-20261205-unified-glass-and-cos-clock.md)
> **范围**：仅时钟玻璃与时钟动画；QS/通知/音量/搜索等 v3 其余条目不在本次
> **状态**：源码修复 + 补丁 + 编译；**真机验收未执行**（cerro / OnePlus 通道全部不可达，见 §6）

---

## 0. 目标

1. 时钟玻璃（锁屏 / AOD / 桌面 / 锁屏覆盖层 / 解锁飞行）不再「时有时无」，不再与宿主动画打架。
2. AOD 保留真实场景玻璃。
3. 时钟动画缺陷修复：解锁飞行交接不再出现双层玻璃与颜色跳变。
4. 新增**熄屏反向飞行**：熄屏进入 AOD 时，时钟从熄屏前的可见位置连贯滑回锁屏位置。
5. 全部改动落成可重放补丁（当前实现只存在于 `source/`，无法从基线重放）。

---

## 1. 根因清单（证据）

### 1.1 SystemUI `PrismClockGlyphGlass`（`prism/PrismLiquidGlass.kt`）

| # | 问题 | 证据 | 后果 |
| :--- | :--- | :--- | :--- |
| S1 | 失败标记粘滞 | `:814` `failed`；`:842`、`:999`、`:1081` 置位后只有 `release()` 才复位，而 `release()` 仅在换 View 时调用 | 一次瞬时异常（窗口重建 / 旋转 / 解锁瞬间）后玻璃永久消失 |
| S2 | 隐藏后下一帧又被拉起 | `hideLayerOnly()` `:910-918` 不摘 preDraw 监听；`updateLayer` 每帧重新 `show` | 玻璃与普通时钟来回闪 |
| S3 | 每帧强制改宿主 alpha | `:990-993` 临时置 1 画 mask，`:1020` 再置 0；`restoreMaskedView()` `:1108-1113` 只在 `alpha == 0f` 时恢复 | 每帧两次 invalidate；宿主自身的 alpha 动画（AOD 透明度、锁屏淡出）被覆盖 |
| S4 | 强度用 attach 时缓存的 alpha | `:849` `savedViewAlpha` 只在换 View 时采样，`:961` 用它算强度 | 宿主动画期间玻璃强度不跟随，出现「字淡了玻璃还在」 |
| S5 | 尺寸变化即重建层 | `ensureLayer` `:1085-1086`：`bufferW/bufferH` 变化就 `releaseSurfaceOnly()` 重建 SurfaceControl | 拉伸 / 飞行 / 布局变化时每帧销毁重建层 → 闪烁、丢帧 |
| S6 | 自定义字形路径漏检开关 | `renderCustomGlyphs` `:866-908` 不检查 `isClockGlassSettingEnabled`，而 `renderView` `:836` 检查 | 流体时钟路径关掉开关仍有玻璃 |
| S7 | 单所有者靠 Settings 启发式 | `attachToClock` `:1441-1457` 用 `lock_screen_custom_clock_style` 拦截；`ClockEventController.kt:162` 与 `ClockStyle.kt:211/480` 都会 attach | 样式切换 / 设置读写时序变化即换主，层被释放重建 |
| S8 | 类注释与实现相反 | `:797-804` 仍写「`View.setRenderEffect`、零 SurfaceControl、零 `clockView.alpha=0f`」 | 维护者按注释判断会得出错误结论 |
| S9 | 层固定 z=1 | `applyLayer` `:1069` | 玻璃不受父级裁剪与遮挡约束，只能靠 `isShadeCovered` 硬关（`NotificationShadeDepthController.kt:304-311`） |

### 1.2 AOD

- `ClockStyle` 确实承载 AOD：`statusBarStateListener` → `applyDozing()`（`clocks/ClockStyle.kt:150-155`、`:368`），AOD 时白字、去渐变、透明度封顶 70%、缩放 0.85（`:594-598`、`:691-701`、`:748`）。
- 12-08 16:05 已在 `forceTimeUpdate()` 加了 `!isInteractive()` 时 attach（`:479-481`），但**进入 doze 的那一刻没有 attach**，且此前实测 AOD 下无任何 `PrismGlassSupport` 日志（v3 文档 §9 03:55）。
- AOD 过渡动画直接改子 View 的 `scaleX/scaleY/alpha`（`:415-449`），与 S3/S4 冲突。

### 1.3 Launcher 侧

| # | 问题 | 证据 | 后果 |
| :--- | :--- | :--- | :--- |
| L1 | 尺寸变化即重建层 | `glass/PrismLauncherClockGlass.kt:136-138` | 解锁飞行 / 拉伸每帧重建层 → 飞行中玻璃闪 |
| L2 | 多实例无协调 | `CosClockView.kt:143`、`LockscreenClockWidget.kt:174`、`CosClockUnlock.kt:202` 各自 new 实例、各自建层、各自 `registerShader` | 同时存在多层；`land()` 刻意先渲染桌面玻璃再移除飞行玻璃（`CosClockUnlock.kt:324-334`）→ 至少一帧双层折射 |
| L3 | `layerZ` 参数被忽略 | `PrismLauncherClockGlass.kt:52`（`@Suppress("UNUSED_PARAMETER")`），`:198` 固定 `setLayer(sc, 1)` | 调用方无法控制层级 |
| L4 | ~~飞行 mask 用白漆~~ **已核实非缺陷** | `CosClockUnlock.kt:203`、`:281` 传入 `maskPaint`（WHITE），但 `CosClock.draw`（`CosClockView.kt:118-125`）会用「白→tint」渐变覆盖画笔颜色，桌面与飞行实际着色一致 | 无需修改 |
| L5 | 失败粘滞 | `PrismLauncherClockGlass.kt:41/64/101/155/210` | 同 S1 |

### 1.4 熄屏方向

- `CosClockUnlock` 只有解锁方向（`FluidFlight` / `FaceFlight` / `StatusBarFlight`），熄屏路径无任何时钟动画。
- 熄屏是 display power 事件，Launcher 侧在 `ACTION_SCREEN_OFF` 之后动画已经不可见；可落地窗口是 **AOD 出现时**（面板仍在绘制 AOD）。

### 1.5 可重放性

- `patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch:2904-3031` 仍是旧的 `View.setRenderEffect` 版本。
- `patches/` 下**没有任何**补丁包含 `PrismLauncherClockGlass.kt`、`CosClockView.kt`、`LockscreenClockWidget.kt`、`CosClockUnlock.kt` 的玻璃部分。
- 结论：当前能跑的时钟玻璃实现无法从基线重放。

---

## 2. 修复方案

### 2.1 SystemUI

1. **失败可恢复（S1）**：改为连续失败计数，连续失败 ≥ 3 次才放弃；任一帧成功后清零；换 View / `release()` 时清零。瞬时「窗口 SurfaceControl 无效 / 未 attach」不计失败。
2. **不再劫持宿主 alpha（S3/S4）**：宿主改为 `View.INVISIBLE` 隐藏（`View.draw(canvas)` 不受可见性影响，mask 仍可绘制），宿主 alpha 保持自身控制，玻璃强度改为读取**实时** `view.alpha`。仅在状态切换时改可见性，避免每帧 invalidate。任何失败立即恢复 `VISIBLE`，并保留「层未成功显示则不隐藏宿主」的守卫。
3. **层复用（S5）**：buffer 尺寸按 128px 量化并只增不减，实际显示尺寸用 `setCrop` 裁剪；只有父 SurfaceControl 变化或量化尺寸超出当前 buffer 时才重建层。
4. **自定义字形路径补开关检查（S6）**。
5. **单所有者确定化（S7）**：
   - `activeView === view` 时幂等刷新，不释放。
   - 传入 View 未 attach / 不可见 / 未布局时**不抢主**。
   - 优先级：`ClockStyle`（自定义样式）> AOSP `largeClock`；当前所有者仍有效时忽略低优先级请求。
6. **AOD**：在 `ClockStyle.applyDozing(true)` 中显式 attach；doze 强度沿用 `1 - 0.42 * doze`，保留玻璃。
7. **注释校正（S8）**：类注释改为描述真实的 SurfaceControl + mask 实现。
8. **层级（S9）**：保留已验证的 z=1 默认值，但把 `layerZ` 暴露为参数供调用方选择，不在无真机验证的情况下改默认层级。

### 2.2 Launcher

1. 层复用、失败可恢复、`layerZ` 生效（L1/L3/L5）。
2. **进程内单实例协调（L2）**：`PrismLauncherClockGlass` 增加伴生对象级活动实例登记，新的实例成功渲染时让旧实例隐藏并置为 suppressed（`hideOnly()` / `release()` 解除）。`land()` 的「先渲染桌面玻璃再移除飞行玻璃」顺序因此不再产生双层：桌面玻璃接管时飞行层自动隐藏。
3. **着色一致（L4）**：经核实 `CosClock.draw`（`CosClockView.kt:118-125`）已统一用「白→tint」渐变覆盖画笔颜色，飞行与桌面一致，**无需修改**。
4. **快照广播**：`PrismLauncherClockGlass.publishSnapshot(view, rectInSurface)` 以 400ms 节流 + 变化门限广播 `org.prismengine.action.CLOCK_SNAPSHOT`（屏幕坐标 rect），供 SystemUI 熄屏飞行使用。
5. **`layerZ` 生效但调用点保持已验证值**：`CosClockView` / `LockscreenClockWidget` 仍传 `1`（此前参数被忽略、实际就是 1，且已在真机验证过），避免在无真机的情况下改变层级语义。

### 2.3 熄屏反向飞行

**方案：SystemUI 侧、在进入 AOD（doze）时执行。**

- 触发：`ClockStyle.applyDozing(true)`（AOD 时钟的真实宿主）。
- 起点：
  - 来自桌面：Launcher 在渲染桌面时钟玻璃时，节流广播 `org.prismengine.action.CLOCK_SNAPSHOT`（携带时钟在屏幕坐标系中的 rect 与是否可见）；SystemUI 在 `PrismGlassStartable` 中登记接收并保存最近一次快照。
  - 来自其他应用：使用状态栏时钟位置（SystemUI 自身可取）。
  - 无快照：不飞行，直接淡入。
- 动画：对时钟宿主 View 施加从「起点 rect」到「自身 rect」的 `translationX/Y + scaleX/Y` 偏移，用 `ValueAnimator` + 减速插值回零，透明度由 0 升到 1；时长与 AOD 过渡（`AOD_ANIM_OUT_MS = 300ms`）对齐。
- 玻璃跟随：玻璃层每帧从宿主 View 的 `getLocationInSurface` / `scaleX/scaleY` 同步，因此飞行期间玻璃与字形同帧。
- 约束：不延迟熄屏、不触碰 display power；飞行只在 AOD 已可见后进行；动画结束或被打断时强制复位 `translation/scale`，避免残留偏移（burn-in 保护也会写 translation，需在结束时恢复）。

**未验证风险**：AOD 出现时面板是否已经稳定绘制、Launcher 快照广播在熄屏瞬间是否已送达，均需真机录屏确认。

---

## 3. 文件清单

| 侧 | 文件 | 改动 |
| :--- | :--- | :--- |
| SystemUI | `prism/PrismLiquidGlass.kt` | 失败可恢复、INVISIBLE 隐藏、层复用、开关检查、所有者确定化、注释校正、`layerZ` |
| SystemUI | `prism/PrismClockReturnFlight.kt`（新增） | 熄屏反向飞行 + 快照存储 |
| SystemUI | `clocks/ClockStyle.kt` | doze 进入时 attach + 触发反向飞行 |
| SystemUI | `lockscreen/PrismGlassStartable.kt` | 登记 `CLOCK_SNAPSHOT` 接收 |
| Launcher | `glass/PrismLauncherClockGlass.kt` | 层复用、失败可恢复、`layerZ`、单实例协调 |
| Launcher | `cos/CosClockView.kt`、`cos/LockscreenClockWidget.kt` | 传 `layerZ`、广播时钟快照 |
| Launcher | `quickstep/cos/CosClockUnlock.kt` | 无需改动（交接由单实例协调接管，着色已一致） |

## 4. 补丁与重放

- 新增 `patches/uwu/clock-glass-fix/`，包含 `series.json` 与上述文件的补丁，基线标注为 uwuAOSP 17.0.184 / AuroraAOSP rebrand。
- 同步修正 `patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch` 中已过期的 `View.setRenderEffect` 时钟段（改为与当前实现一致，或在 series 中标注被新补丁取代）。
- 校验：`git apply --check --reverse` 对已应用状态成立。

## 5. 编译

- 独立后台进程编译 `SystemUI` 与 `Launcher3QuickStep`，通过日志与退出状态确认；不在工具会话内持有编译进程。
- 核对产物存在与关键类/资源。

## 6. 验收（**当前全部未执行**）

设备通道在本次施工时全部不可达：

- `frp-fit.com:17090`（cerro）：Connection refused
- `192.168.0.18:5555`（OnePlus 12）：No route to host
- `frp-oil.com:13305`：offline

因此以下验收项**全部标记为未验证**，不得宣称完成：

1. 锁屏 / AOD / 桌面 / 锁屏覆盖层时钟玻璃：真实场景折射、连续 100 次亮灭与解锁不丢失。
2. 拉伸与解锁飞行期间玻璃不闪、不重建层（`dumpsys SurfaceFlinger --list` 层数量稳定）。
3. AOD 保留玻璃且与字形同帧。
4. 熄屏反向飞行：桌面熄屏、应用中熄屏、锁屏直接熄屏三条路径录屏。
5. 关闭玻璃开关后无残留；`glass.json` 缺省与存在两种情况行为一致。
6. 性能：`gfxinfo` 无新增持续 jank；无 crash / ANR / AVC。

---

## 7. 施工记录（2026-12-09）

**已落盘**

- SystemUI：`PrismClockGlyphGlass` 失败可恢复（连续 3 次真实失败才放弃，瞬时窗口状态不计）、宿主改用 `INVISIBLE` 隐藏且强度读实时 alpha、层 buffer 按 128px 量化复用 + `setCrop`、`renderCustomGlyphs` 补开关检查、`PrismGlassSupport` 所有者确定化（`ClockStyle` 优先、健康所有者不被抢占）、类注释校正、`layerZ` 参数化。
- SystemUI 新增 `prism/PrismClockReturnFlight.kt`；`ClockStyle.applyDozing(true)` 挂载玻璃并触发反向飞行；`PrismGlassStartable` 接收 `CLOCK_SNAPSHOT`。
- Launcher：`PrismLauncherClockGlass` 量化层复用、失败可恢复、`layerZ` 生效、进程内单实例协调（活动实例接管，被接管方自动隐藏并在接管方释放后恢复）、`publishSnapshot` 快照广播；`CosClockView` / `LockscreenClockWidget` 传 `layerZ = 1`（已验证值）并发布快照。
- 补丁：`patches/uwu/clock-glass-fix/`（`frameworks-base-clock-glass.patch`、`launcher3-clock-glass.patch`、`series.json`、`README.md`），两者均通过 `git apply --check --reverse`。

**自查中修正的两处自身缺陷**

1. 单实例协调最初用 `suppressed` 布尔标记，接管者释放后不会解除，会让桌面时钟永久失去玻璃 → 改为「存在其他活动实例则让出」判断。
2. 宿主被隐藏为 `INVISIBLE` 后，下一帧可见性检查会误判为不可见而恢复显示，导致隔帧闪烁 → `effectiveHostAlpha` 忽略由本类隐藏的宿主。

**未完成 / 未验证**

- 编译：见 §5；编译产物需与最终源码一致（施工中曾两次改动源码，需以最后一轮编译为准）。
- 真机验收：**全部未执行**，见 §6。
