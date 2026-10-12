# EvolutionX QS 竖向音量/亮度面板

| 项 | 内容 |
|----|------|
| 状态 | 已接线（2026-10-10 修复后 `qs_widget_panel=1` 稳定性 PASS） |
| 日期 | 2026-10-09（2026-10-10 改为严格 Evo MaterialControlPanel） |
| 开关 | `PLASMA_QS_SLIDERS=1` |

## 用户可见

- QS 顶部 **EvolutionX 风格**媒体卡片 + **竖向**亮度/音量滑条（`MaterialControlPanel`）
- Plus → 快速设置：
  - `qs_widget_panel` 媒体+音量/亮度面板（**仅 EvolutionX 框架 `aurora_qs_framework=3`**；在 EvolutionX 分类内）
  - `qs_widget_ios_music` iOS 媒体样式
  - `qs_widget_slider_corner` 竖条圆角

## 真相源

| 路径 | 角色 |
|------|------|
| `vendor/plasmaos/systemui/.../MaterialControlPanel.kt` 等 | UI |
| `vendor/plasmaos/systemui/.../SharedMediaState.kt` | 媒体会话状态（Voltage 缺省） |
| `vendor/plasmaos/systemui/.../infinitegrid/TileHaptic.kt` | `rememberTileHaptic` |
| `vendor/plasmaos/systemui/patches/patch_qs_material_control_panel.py` | 接线 + `QS_SHOW_MEDIA_PLAYER` |
| `scripts/apply-plasma-qs-sliders.sh` | apply |
| `Settings.System.QS_WIDGET_*` | System 键 |
| `Settings.Secure.QS_SHOW_MEDIA_PLAYER` | 开面板时关掉库存媒体条 |
| `aurora_quicksettings.xml` / `plasma_quicksettings.xml` | Plus 设置 |

**不是**横向 `VolumeSlider` 插槽；全套 Evolution QS dump 仍勿开。

## 验证

```bash
# 热刷后
adb shell settings put system qs_widget_panel 1
# Plus → 快速设置应能看到上述三项；下拉 QS 为竖向双滑条 + 媒体卡
```



## 安全门

- 接线开关：`PLASMA_QS_MATERIAL_WIRE=1` 才写入 `QSFragmentCompose`。
- 2026-10-10：竖条单独 PASS 后已恢复媒体卡；`Dependency.get` null-safe；`watch-systemui-stability.sh` FAIL → 日志 + `reboot recovery`。
- 热推后必须开 `qs_widget_panel=1` 再跑监控，关着测等于没测面板。

## 通知滚动

面板高度勿用 fraction 缩放；竖滑条勿在 DOWN 抢 parent intercept（见 TROUBLESHOOTING 2026-10-10）。


## 框架门控

- SystemUI 读 `aurora_qs_framework`（勿用已废弃 `plasma_qs_framework`）。
- `MaterialControlPanel` 仅在 **EvolutionX（framework=3）** 合成；AOSP / Infinity / Rising 不显示 Evo 竖条面板。
