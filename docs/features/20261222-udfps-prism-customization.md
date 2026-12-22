# EvolutionX 风格自定义指纹图标移植与 Prism Engine 深度接入设计

- **日期**：2026-12-22
- **基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，NEXTAOSP）
- **涉及仓库**：
  - `vendor/auroraos/prism-engine`（`SystemUdfpsSpec` 契约扩展）
  - `vendor/auroraos/prism-studio`（`PrismSystemBridge` 存取/图片暂存 + `UdfpsStudioActivity` + `StudioActivity` 入口）
  - `frameworks/base`（`PrismSystemTheme` + `UdfpsIconDrawable` / `UdfpsFpIconDrawable` + `DeviceEntryIconView` / `DeviceEntryIconViewBinder`）
  - `packages/apps/Powerhub`（`powerhub_udfps.xml` / `Udfps.java` 快捷跳转）

## 1. 上游与现有调用链审计

1. **VoltageOS 17 实时渲染链路**：
   - `DeviceEntryIconView.kt` 创建 `fingerprintDrawable: UdfpsIconDrawable = UdfpsFpIconDrawable(context)`，并在 `setupIconStates()` 中挂载到 `R.id.locked_fp`；AOD 状态目前固定使用 `LottieDrawable(R.raw.udfps_aod_fp)`。
   - `DeviceEntryIconViewBinder.kt`（L332）和 `AlternateBouncerUdfpsViewBinder.kt`（L106）均以 `fgIconView.drawable.current !is UdfpsIconDrawable` 判断是否清零 padding。
   - 现有 `UdfpsIconDrawable.java` 仅读取外部图标包 `com.power.hub.udfps.icons`（`Settings.System.UDFPS_ICON`），不支持用户自选图片，也无法接入 Prism Engine。
2. **EvolutionX 能力对标**：
   - 支持图标包预设选择（VoltageOS 已内置同构的 `UdfpsIconPicker`）。
   - 支持用户从相册/文件管理器选择自定义图片，并支持重置为默认。
   - 在此基础上进一步接入 Prism Engine，补齐尺寸、着色模式/颜色、透明度、AOD 可见性与透明度、旋转、偏移、缩放方式、圆角遮罩、背景徽章、描边圆环、呼吸脉动动画与多帧动画速度等高度自定义项。
3. **Prism Engine 既有协议与暂存链路**：
   - `prism-engine` 已定义 `SystemCapabilities.UDFPS = "system.udfps.v1"` 与 `SystemUdfpsSpec`。
   - `PrismSystemBridge.kt` 已在 `stageSystemAssets()` 中把 `sys.udfps` 的图片/帧与 `config.json` 暂存到 `/data/system/prism/active/udfps/`，并递增 `generation.txt` 后广播 `org.prismengine.action.THEME_CHANGED`。
   - `PrismSystemTheme.kt` 已提供 `readUdfps()` 解析 `active/udfps/config.json`，但此前 SystemUI 的实时锁屏指纹路径并未消费它。

## 2. 架构设计

### 2.1 契约扩展（`prism-engine/SystemContracts.kt`）
在 `SystemUdfpsSpec` 中保留全部既有字段并向后兼容地新增默认值字段：

| 字段 | 默认值 | 校验范围 | 说明 |
|---|---|---|---|
| `enabled` | `true` | bool | 总开关；关闭时立即回退到系统/图标包 |
| `icon` | `null` | res path / staged filename | 静态图或自定义上传图（`custom_udfps_icon.png`） |
| `animationFrames` | `[]` | ≤ 48 帧 | 多帧动画序列 |
| `frameDurationMs` | `33` | `16..250` | 每帧时长 |
| `motionFunction` | `null` | string | 预留动效曲线 |
| `sizeDp` | `64` | `32..144` | 渲染尺寸 |
| `tintMode` | `"system"` | `none`/`system`/`custom` | `none` 保留彩图原色；`system` 跟随系统色调；`custom` 使用 `tintColor` |
| `tintColor` | `null` | `#RRGGBB`/`#AARRGGBB` | 自定义着色 |
| `alpha` | `1.0f` | `0.05..1.0` | 锁屏透明度 |
| `aodAlpha` | `0.65f` | `0.0..1.0` | 息屏 AOD 透明度 |
| `showOnAod` | `true` | bool | 开启时 AOD 也显示自定义指纹图 |
| `rotationDeg` | `0f` | `-180..180` | 旋转角度 |
| `offsetXDp` / `offsetYDp` | `0f` | `-32..32` | 水平/垂直微调偏移 |
| `scaleType` | `"fitCenter"` | `fitCenter`/`centerCrop`/`fill` | 图片适配模式 |
| `cornerRadiusDp` | `0f` | `0..72` | 圆角/圆形裁切半径 |
| `pulseEnabled` | `false` | bool | 待机呼吸缩放动效 |
| `loopAnimation` | `true` | bool | 多帧动画是否循环 |
| `backgroundColor` | `null` | `#RRGGBB`/`#AARRGGBB` | 图标背景徽章色 |
| `backgroundAlpha` | `0f` | `0..1` | 背景徽章不透明度 |
| `strokeColor` | `null` | `#RRGGBB`/`#AARRGGBB` | 外环描边色 |
| `strokeWidthDp` | `0f` | `0..6` | 外环描边宽度 |

> **向后兼容**：现有只含 `icon`/`animationFrames`/`frameDurationMs`/`sizeDp` 的 `.prism` 主题包仍可无损解码。

### 2.2 Prism Bridge 与 Prism Studio
- **`PrismSystemBridge.kt`**：
  - `readActiveUdfps()`：读取 `/data/system/prism/active/udfps/config.json`。
  - `writeActiveUdfps(spec)`：原子写入 `config.json`（world-readable）、递增 `generation.txt`、广播 `THEME_CHANGED`。
  - `saveCustomUdfpsImage(uri)`：通过 `ContentResolver` 安全解码用户选图（按最大 512px 等比缩放），以 PNG 写入 `active/udfps/custom_udfps_icon.png` 并设为全局可读，返回文件名。
  - `clearActiveUdfps()`：删除 `active/udfps/config.json` 与 `custom_udfps_icon.png`，递增 `generation.txt` 并广播 `THEME_CHANGED`。
- **`UdfpsStudioActivity.kt`**（`org.nextaosp.action.UDFPS_STUDIO`）：
  - 实时预览区（可切换锁屏深色 / 浅色 / AOD 预览背景，完整反映尺寸、圆角、旋转、偏移、着色、透明度、徽章、描边与脉动效果）。
  - 系统文件选择器导入自定义图片（`OpenDocument("image/*")`）。
  - 完整参数调节面板 + 一键应用 / 一键恢复默认。
- **`StudioActivity.kt` & `AndroidManifest.xml`**：
  - 注册 `UdfpsStudioActivity`，并在「当前主题」区域增加入口卡片。

### 2.3 SystemUI 消费端
- **`PrismSystemTheme.kt`**：扩展 `Udfps` 数据类与 `readUdfps()`，解析并二次 clamp 全部新字段。
- **`PrismUdfpsRenderer.kt`**：封装 Bitmap 解码缓存、多帧动画播放、圆角/缩放/旋转/偏移变换、背景徽章/描边、着色与呼吸动画绘制。
- **`UdfpsIconDrawable.java`**：
  - 优先级：`PrismSystemTheme.udfps()`（`enabled == true` 且有有效图/帧） → VoltageOS `com.power.hub.udfps.icons` 图标包 → `null`（交回原生 `ic_fingerprint`）。
  - 提供 `hasPrismOverride()`、`usesPrismRawColor()`、`showOnAod()`、`reloadPrism()` 方法。
  - 保留继承 `UdfpsIconDrawable` 类型，不破坏 `DeviceEntryIconViewBinder` / `AlternateBouncerUdfpsViewBinder`。
- **`DeviceEntryIconView.kt`**：
  - 监听 `org.prismengine.action.THEME_CHANGED`（在 `onAttachedToWindow` 注册、`onDetachedFromWindow` 注销，防止内存泄漏），收到广播后热重载 `fingerprintDrawable` 并刷新 `AnimatedStateListDrawable`。
  - 当 `fingerprintDrawable.hasPrismOverride() && fingerprintDrawable.showOnAod()` 时，AOD 的 `FINGERPRINT` 状态也使用自定义绘制。
- **`DeviceEntryIconViewBinder.kt`**：
  - 若当前 drawable 是 `UdfpsIconDrawable` 且 `usesPrismRawColor()` 为 `true`，跳过强刷 `imageTintList`，保留彩色自定义图片原色；否则保持原有着色行为。

### 2.4 Powerhub 入口
- 在 `packages/apps/Powerhub/res/xml/powerhub_udfps.xml` 增加 `udfps_prism_studio` 入口（`action="org.nextaosp.action.UDFPS_STUDIO"`）。
- `Udfps.java` 确保只要设备支持 UDFPS，即使未安装 `com.power.hub.udfps.icons`，也保留 `udfps_prism_studio` 入口。

## 3. 失败降级与恢复
- 主题快照不存在、损坏、`safe_mode.flag` 存在、图片解码失败或用户点击「恢复默认」时，`PrismSystemTheme.udfps()` 返回 `null`，自动无缝回退到 VoltageOS 图标包或原生指纹图标。
- 所有数值在 `prism-engine` 和 SystemUI 两侧均做边界 clamp，避免非法值导致异常或崩溃。
