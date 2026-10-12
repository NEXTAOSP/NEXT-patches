# 电话 Material 3 Expressive 悬浮毛玻璃底栏

| 项 | 内容 |
|----|------|
| 状态 | 已实现，增量 mka Dialer 构建验证中 |
| 日期 | 2026-10-08 |
| 开关 | `AURORA_DIALER_EXPRESSIVE=1` |
| 上游基线 | VoltageOS 17 packages/apps/Dialer（927 Java，电话引擎不动） |

## 用户可见

- 底栏：贴边长条 → **悬浮胶囊**（左右 14dp / 下 12dp），内容从玻璃后滚过
- 材质：**实时毛玻璃**（快照模糊底衬 + 动态取色 scrim），M3E 弹性动效
  （选中图标弹性放大 + primaryContainer 药丸背板 + 颜色过渡）
- 设置 > 显示选项：**四滑杆实时调节**（模糊半径 0-48dp / 透明度 / 亮度 ± / 莫奈取色），
  语义与音乐应用一致；模糊=0 时自动切实底+阴影
- 角标（未接/留言数）、留言页签显隐、四页签语义逐位保留

## 架构（为什么这么做）

1. **保留 `BottomNavBar` 类名/包名/公有 API**（TabIndex、四方法监听器、
   selectTab 必回调、showVoicemail 回落逻辑）——`OldMainActivityPeer` 与
   `bottom_nav_bar_layout.xml` 零改动，VoLTE/VT/双卡路径完全无感。
2. **Kotlin Compose 实现**（树内 material3 1.5.0-alpha16，MotionScheme/弹性组件可用；
   Settings 已有 Compose 先例），类内部挂 ComposeView。
3. **毛玻璃**：Compose 模糊不了"背后的 View 内容"（fragments 非 Compose 树），
   Haze 又不在树内 prebuilts —— 用经典**快照式实时模糊**自研 `AuroraBlurView`
   （preDraw 降采样 1/8 快照 + BlurMaskFilter + 放大回画；静止零成本）。
4. 玻璃参数存 **默认 SharedPreferences**（与显示设置 Fragment 同源），滑杆改动即时生效。

## 真相源与重放

- 新文件：`vendor/plasmaos/dialer-expressive/{BottomNavBar.kt, AuroraBlurView.java}`
- 修改：main_activity.xml（内容全屏+悬浮边距）、Android.bp（kt glob + compose static_libs）、
  display_options_settings.xml（四滑杆）、strings（en/zh）
- apply：`SOURCE_DIR=... bash scripts/apply-aurora-dialer-expressive.sh`（MARKER 幂等）
- 重编：`lunch voltage_cerro-cp2a-user && mka Dialer`

## 验证清单

- [ ] mka Dialer 增量构建：已修三处（Android.bp static_libs 重复块、SeekBarPreference 非法属性 app:minValue、旧 tab include 残留 removeAllViews）；树上与他人构建抢锁排队中
- [ ] 真机刷 Dialer.apk：四页签切换/角标/留言显隐/双卡拨号/VoLTE 回归
- [ ] 玻璃四滑杆实时生效；模糊=0 底栏仍清晰可读

## 搜索关键词

`AuroraOS`（Dialer 树内标记）、`AuroraBlurView`、`aurora_glass_blur`、`AURORA_DIALER_EXPRESSIVE`
