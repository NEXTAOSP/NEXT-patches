# GOAL：锁屏收尾 + 真液态玻璃

> 项目：AuroraAOSP（uwu_cerro-cp2a / Android 17）
> 状态口径：未真机验收的一律标“未验收”，不宣称可用；默认不 commit。

## 目标 A：深度壁纸（UI 走 Compose）

- 只搬无 UI 能力：`PortraitSegmenter`（TFLite 抠主体）、`WallpaperSubjectExtractorService`（前台服务 + 缓存）、成果落盘。
- 依赖：`tensorflowlite_java` / `tflite_support_java` / `tensorflow-lite-gpu` / `libtensorflowlite_jni`（树内 `external/tensorflow`、`external/tflite-support` 已有）；模型四个 tflite 齐备。
- 页面：`uwuSettingsExt` 用 Compose 重画——选图 → 进度 → 主体/深度预览 → 应用/撤销，含无权限、模型缺失、分割失败的可读错误态。
- 入口：与“锁屏时钟样式”“锁屏小组件”同组。

验收：能选图、能出分割结果、能应用与撤销、失败不崩；模块编译通过；真机项标未验收。

## 目标 B：真液态玻璃（AGSL 折射 + Prism 可声明）

- 新建 `com.android.systemui.prism.glass.PrismLiquidGlass`：AGSL shader，背景采样 → 折射位移 → 边缘高光 → 色散。
- 参数：`refraction` / `blurRadius` / `edgeHighlight` / `tint` / `chromatic` / `cornerRadius`。
- 承载：复用 `AuroraShadeGlass` 的 `SurfaceControl` backdrop + shader Binder，参数改为可注入；不支持则静默降级为纯模糊。
- Prism：新增能力 `system.glass.v1`（`system/glass.json`），`prism-runtime` 补 schema 与校验，SystemUI 侧 `PrismSystemTheme.glass()` 读取，`THEME_CHANGED` 热重载。
- 挂点：先 QS/通知栏，再接锁屏。

验收：主题包能改参数、切换主题即时生效、失败降级不崩；QS 与锁屏各留视觉证据（真机项标未验收）。

## 目标 C：此前欠账

1. 天气设置页（开关 / 定位 / 显示项），写现有 `lockscreen_weather_*` 键，不新增自定义键。
2. 时钟双通道互斥：Scene 生效时禁用 legacy `KeyguardClockStyleSection`，避免双时钟。
3. 时钟样式优先级：用户手选不被主题包覆盖（手选存独立偏好，主题仅在无手选时写入）。
4. UDFPS：真机验按下动画；必要时把 overlay 改成 section 内联匿名 View，去掉跨类 keep。
5. 音效接收器加发送方校验（签名权限或包名校验）。
6. 时钟选择页预览复用/销毁节流。

## 目标 D：Prism 空通道收口

`system.wallpaper.v1`、`system.font.v1` 目前无消费端：先在 `SystemCapabilities` 标 reserved 并给声明警告，不再“声明了不生效”；等壁纸 / 字体消费端落地再放开。

## 顺序

D → C(1,2,3,5) → B → A → C(4,6) → 补丁集（`scripts/apply-uwu-*`、`patches/uwu/*`、`series.json`）与文档同步。
