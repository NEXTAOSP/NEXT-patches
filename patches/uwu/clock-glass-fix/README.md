# clock-glass-fix：时钟液态玻璃与时钟动画

> 日期：2026-12-09
> 设计文档：[docs/features/20261209-clock-glass-and-animation-fix.md](../../../docs/features/20261209-clock-glass-and-animation-fix.md)
> 基线：uwuAOSP 17.0.184 / AuroraAOSP rebrand

## 覆盖范围

| 文件 | 内容 |
| :--- | :--- |
| `frameworks/base` `SystemUI/.../prism/PrismLiquidGlass.kt` | `PrismClockGlyphGlass` 当前实现：真实场景 SurfaceControl 子层 + 字形 mask + 2-child 着色器；失败可恢复、层复用、宿主不再被劫持 alpha、单所有者确定化 |
| `frameworks/base` `SystemUI/.../prism/PrismClockReturnFlight.kt` | 新增：熄屏进入 AOD 时的时钟反向飞行 + 时钟位置快照 |
| `frameworks/base` `SystemUI/.../prism/PrismGlyphSdf.kt` | 字形 SDF 辅助 |
| `frameworks/base` `SystemUI/.../clocks/ClockStyle.kt` | AOD 进入时挂载玻璃并触发反向飞行 |
| `frameworks/base` `SystemUI/.../lockscreen/PrismGlassStartable.kt` | 接收 `CLOCK_SNAPSHOT` 广播 |
| `frameworks/base` `SystemUI/.../keyguard/ClockEventController.kt` | AOSP largeClock 的玻璃 attach/detach |
| `frameworks/base` `SystemUI/.../keyguard/ui/composable/clock/CosFluidClock.kt` | 流体时钟玻璃路径 |
| `frameworks/base` `SystemUI/.../statusbar/NotificationShadeDepthController.kt` | 锁屏时钟可见性（shade 遮挡 / doze） |
| `Launcher3` `src/.../launcher3/glass/` | `PrismLauncherClockGlass.kt`（层复用、失败可恢复、`layerZ`、单实例协调、快照广播）与 `PrismKyantGlass.kt` |
| `Launcher3` `src/.../launcher3/cos/` | `CosClockView.kt`、`LockscreenClockWidget.kt` |
| `Launcher3` `quickstep/.../quickstep/cos/` | `CosClockUnlock.kt`、`CosClockPlacer.kt` |

## 与既有补丁的关系

- `patches/uwu/liquid-glass-v2/frameworks-base-systemui-glass-v2.patch` 中的时钟段仍是旧的
  `View.setRenderEffect` 实现，已被本系列取代。
- `patches/uwu/unified-glass-cos-clock/` 与 `patches/uwu/prism-glass-v2/` 中针对上述同一批文件的
  时钟玻璃 hunk 同样被取代。
- 重放时**不要**先应用那些补丁的时钟部分，否则会与本系列冲突。

## 校验

补丁按当前工作树状态生成，并已通过反向校验：

```bash
git -C source/frameworks/base apply --check --reverse patches/uwu/clock-glass-fix/frameworks-base-clock-glass.patch
git -C source/packages/apps/Launcher3 apply --check --reverse patches/uwu/clock-glass-fix/launcher3-clock-glass.patch
```

## 状态

- 源码修复：已完成。
- 编译：见设计文档 §5。
- **真机验收：未执行**（设备通道在施工时全部不可达），不得视为已验收。
