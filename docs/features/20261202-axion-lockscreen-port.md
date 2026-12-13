# AxionOS 锁屏移植状态与 A17 接入面

> 状态：**部分接入**：锁屏小组件 host / 配置入口已进入 SystemUI 与 uwuSettingsExt 并通过构建；AxClock、深度壁纸、QuickLook 未接入。真机待验收。
> 参考：`reference/axionaosp/frameworks_base`（lineage-23.2 / Android 16）、`vendor/auroraos/alphadroid`（旧 Voltage 移植素材）

## 结论

AxionOS 锁屏不是单个页面，而是 AxClock 表盘、锁屏小组件、深度壁纸、QuickLook 时钟/天气数据四组能力。当前 uwuAOSP 17 树不能直接 rsync 旧 A16 源码：会导致 `ClockRegistry`、`ClockSection`、`KeyguardClockViewModel`、`ClockEventController` 等核心文件编译失败或锁屏无法启动。本轮没有把未编译/未验证的 AxClock 源码塞进产品树。

## 已确认的 A17 阻塞点

| # | 当前 A17 文件/接口 | Axion A16 依赖 | 影响 |
|---|---|---|---|
| 1 | `SystemUI/customization/src/.../ClockRegistry.kt:72` 构造器已删 `isEnabled` | A16 732 行 `ClockRegistry` | 不能整文件覆盖，只能增量合并 |
| 2 | `plugin/.../ClockFaceEvents.kt:52` 仅 `onTargetRegionChanged(VRect)` | A16 用 `Rect` + 8 个 AxClock 回调 | AxClock 事件桥接不兼容 |
| 3 | `clock/common/.../DefaultClockFaceLayout.kt:52` 改为 flexiglass `elements`/`ClockView` | A16 旧 `DefaultClockFaceLayout` | 表盘定位、AOD burn-in 行为不同 |
| 4 | `sections/ClockSection.kt:112/193` 使用 A17 `applyDefaultConstraints` | Axion 改签名并加 `KeyguardSmartspaceViewModel` | 直接冲突 |
| 5 | `KeyguardClockViewModel.kt:65/243` 新增 `zenModeInteractor.hasNextAlarm` | Axion 版删除 | 不能覆盖 |
| 6 | `ClockEventController.kt:117/584` 依赖 `DisplayWindowPropertiesRepository` | Axion 948 行版本已删 | 需合并而非替换 |
| 7 | `DefaultKeyguardBlueprint.kt` 保留 Smartspace/Slice/battery section | Axion 删除换 widget section | 必须增量加，不照搬 |
| 8 | A17 **没有** `ScrimUtils` | Axion 锁屏小组件依赖 `ScrimUtils.get().isKeyguardShowing()` | 需改用 `KeyguardStateController` |
| 9 | 缺 `ax_compose`、`axquicklook-client`、`AxQuickLook`、`AxWallpaperEffects` | AxClock/深度壁纸/天气 | 需先建模块/权限/sepolicy |
| 10 | 缺 `lockscreenCustomClocks` / `clockReactiveVariants` 等 aconfig flag | AxClock 分支 | 需补 `systemui.aconfig` |

## 重放

```bash
python3 scripts/apply-uwu-axion-lockscreen.py
```

脚本从 `vendor/auroraos/axion-lockscreen` 复制适配后的 SystemUI 源码/资源，并给
`DefaultKeyguardBlueprint`、SystemUI manifest、`uwuSettingsExt` 入口与 R8 keep 做增量修改；
重复执行是幂等的。构建目标：`SystemUI`、`uwuSettingsExt`。

## 已接入：锁屏小组件（2026-12-02）

- `SystemUI` 新增 `com.android.systemui.lockscreen`：
  - `KeyguardAppWidgetHost` / `KeyguardAppWidgetHostView` / `KeyguardWidgetInteractionHandler` / `KeyguardWidgetHostController`；
  - `KeyguardWidgetViewSection` 增量注册到 `DefaultKeyguardBlueprint`，保留 AOSP Smartspace/Slice；
  - A17 适配：`ScrimUtils` → `KeyguardStateController`，`AxComposeView` → 标准 `ComposeView`。
- 配置入口：
  - SystemUI 导出 `KeyguardWidgetConfigActivity`，用 `android:permission="com.android.systemui.permission.CONFIGURE_KEYGUARD_WIDGETS"`（signature）保护；
  - 该 Activity 用 SystemUI 自己的 `AppWidgetHost` 分配 ID，再调用平台 `APPWIDGET_PICK`，避免 SettingsExt 分配出错误 host 的 ID；
  - `uwuSettingsExt` 首页新增“锁屏小组件”入口，并声明对应 signature 权限；选择结果写入 `Settings.System` 的 `lockscreen_widgets_config` / `lockscreen_widgets_enabled`。
- R8：给 `com.android.systemui.lockscreen.**` 和 `KeyguardWidgetViewSection` 加 keep，避免再次出现“类只剩字段、方法被裁掉”的运行时错误。
- 构建：`SystemUI`、`uwuSettingsExt` 均 `build completed successfully`。真机尚未验收（不能把别的 ROM 的 SystemUI 热推到测试机）。
- Prism 主题包集成：`system.lockscreen.json`（`system.lockscreen.v1`）控制小组件区域列数/行数/间距/圆角/最大高度/对齐；MD3 与 Metro 内置主题已带不同布局，切换主题后 SystemUI 通过 `THEME_CHANGED` 重新读取。协议见 [Prism 锁屏主题协议](20261202-prism-lockscreen-theme.md)。

## 仍阻塞：AxClock / 深度壁纸 / QuickLook

AxClock 的 15 种表盘、`OplusClockView`、深度壁纸、QuickLook 天气/日程仍未移植。下面列出的 A16→A17 接口差异仍是实际阻塞，不能靠整目录 rsync 解决。

## 可执行的移植顺序（下一轮）

1. **锁屏小组件（最小可验收）**：`KeyguardAppWidgetHost`、`KeyguardAppWidgetHostView`、`KeyguardWidgetHostController`、`KeyguardWidgetConfigActivity`；`ScrimUtils` 改 `KeyguardStateController`；`AxComposeView` 改标准 `ComposeView`。只加一块 widget 区域并在 `DefaultKeyguardBlueprint` 增量注册，保留 Smartspace/Slice。
2. **配置入口**：不要让系统 UI 的 config activity 裸露给第三方；在 `uwuSettingsExt` 增加“锁屏小组件”入口，通过 signature 权限启动，Settings 的 `AppWidgetPickActivity` 可复用为 picker。
3. **AxClock 表盘**：先补 plugin 事件和 `ClockEventController` 合并，再只迁移 `SimpleClockView` + `AxClockProvider` 单表盘，最后才扩到 15 种。
4. **深度壁纸/QuickLook**：依赖外部特权 app 与 tflite/AIDL，独立立项，不与锁屏小组件同批。

## 不宣称完成的部分

- AxClock 15 种表盘、OPLUS 字体表盘、QuickLook 天气/日程、深度壁纸均未接入。
- 没有在 cerro 真机验证锁屏小组件、AOD、通知/时钟布局共存。
- 参考源码中的 `KeyguardWidgetConfigActivity` 没有 picker，需补入口；不能把“能编译”当作“用户可用”。
