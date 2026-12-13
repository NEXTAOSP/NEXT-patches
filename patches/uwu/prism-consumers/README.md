# prism-consumers（frameworks/base）

Prism 在 frameworks/base 侧的消费端集合：图标/资源注入、锁屏时钟与表盘库、锁屏小组件、Prism 液态玻璃、UDFPS 叠层、QS 头图、音效、天气、音量/触感等。全部为 Aurora 自有实现或按 Apache-2.0 移植（`com.android.systemui.clocks` 表盘库来自 crDroid/Penguin，文件头保留版权）。

- 基线：uwuAOSP 17.0.182，`frameworks/base` revision `e993ce8fe2a1b184512a4e62142a87c4cba7075f`
- 文件数：40（含 `LockIconElementProvider.kt`、`ClockEventController.kt` 两处锁屏宿主挂点）
- 生成方式：`git diff <revision> -- <路径清单>`；新增文件先用 `git add -N` 让 diff 带 `new file mode`

## 重放

```bash
cd source/frameworks/base
git apply ../../patches/uwu/prism-consumers/frameworks-base-prism-consumers.patch
```

重放后需重新编译 `SystemUI`、`services`，并整包构建 `framework`（`PrismIconRegistry` 在 `core/`）。

## 验收

- 编译：`uni -j8 SystemUI` / `uni -j10 services`，真机推送范围见特性文档。
- 产物核对：dex 内应能查到 `PrismLiquidGlass`、`PrismGlassSupport`、`PrismUdfpsOverlay`、`PrismUdfpsIconView`、`PrismClockPickerActivity`、`PrismClockThemeStartable`；`services.jar` 内 `isTrustedPrismWriter`。
- 真机状态与未验收项（C3 Scene 时钟渲染、B 锁屏板、C4 按下动画）见 `docs/features/20261203-prism-lockscreen-glass-depth.md` §9.1 / §10。
