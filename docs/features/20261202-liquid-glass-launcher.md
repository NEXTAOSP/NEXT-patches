# Launcher 搜索栏液态玻璃

> 状态：源码接入 / 待统一构建与真机验收
> 开关：`aurora_qs_glass`（与 QS 液态玻璃共用，默认关）

## 目标与边界

把 PenguinOS/HyperLight 式透镜材质扩展到 Launcher 的 Home 与 All Apps 搜索栏，使搜索栏边缘对 launcher 后方内容产生真实折射、高光与轻微色散，而不是只叠一层半透明背景。

闭源 Google 应用（GmsCore、Play 商店等）在不 root、不装 Xposed 的前提下无法在应用内注入 `setBackdropRenderEffect`。RRO 只能替换资源，不能给任意应用内部控件加玻璃；系统合成端只能做整窗边缘效果，且应用自绘不透明背景时不可见。因此本功能覆盖 Aurora 自己编译的 Launcher 搜索栏，不宣称任意 Google 应用已支持。

## 实现

- `packages/apps/Launcher3/src/com/android/launcher3/qsb/SearchBarUI.kt`
  - `LiquidSearchGlass` 使用 `RuntimeShader` 采样搜索栏后方的 launcher 内容，按圆角距离场在边缘弯曲采样坐标，并分 RGB 微移产生色散。
  - 通过 `View.setBackdropRenderEffect()` 挂到 Home QSB 与 All Apps 搜索栏；`ViewOutlineProvider` 保持胶囊裁剪。
  - `aurora_qs_glass=0` 时清除 backdrop effect 与原 outline，恢复原有 `GradientDrawable` 半透明背景。
  - 效果创建失败时立即回退到原有不透明/半透明背景，避免出现完全透明、文字不可读的搜索栏。
- 背景色在玻璃开启时置为透明，由 shader 输出最终颜色；关闭时使用原有 `HOTSEAT_QSB_ALPHA`、圆角与描边配置。

## 验收

- 高对比网格或带文字壁纸上开启 `aurora_qs_glass`，搜索栏边缘应出现可定位的线条弯折；关闭后恢复原背景。
- 在 Home 与 All Apps 两个入口分别验证；滚动/翻页时折射内容跟随，不出现静态截图。
- 横竖屏、分屏、深色/浅色、壁纸切换后 outline 与 shader uniform 正确更新。
- 关闭开关后 `setBackdropRenderEffect(null)` 且无残留 effect layer；注入失败时搜索栏仍可读、可点。
- 需要真机确认 Launcher3 目标是否允许 `setBackdropRenderEffect`（平台签名/权限）以及实际帧开销。

## 相关

- [QS 实时液态玻璃](20261112-qs-liquid-glass.md)
- [PrismEngine 修复](20261202-prism-engine-repair.md)
