# GOAL：锁屏收尾 + 液态玻璃（2026-12-03 立项）

> 本文件是本轮工作的目标与验收口径。完成后逐项回填证据；未拿到真机验收的项一律标注“未验收”，不宣称可用。

## 0. 一条必须先说的许可约束

`reference/upstreams/liquidtab`（big-dictator/LiquidTab）**自身代码是 GPL v3**（见其 `NOTICE.md` / `LICENSE`）。AuroraAOSP 是 Apache-2.0 体系，直接拷它的 .kt 进 `frameworks/base` 会造成许可污染，不能这么做。

但它的折射方案参考/改编自 **Kyant0/AndroidLiquidGlass（Apache-2.0）**。所以本 GOAL 的液态玻璃路线是：

- **算法与实现**以 Kyant0/AndroidLiquidGlass（Apache-2.0）为准；
- LiquidTab 只**阅读参考**（它的 View 桥接、动态高光、性能取舍、失效降级策略），不复制代码；
- 落地产物写进 Aurora 自有类，保留 Apache-2.0 头与来源说明。

如果你希望直接复用 LiquidTab 的成品渲染核心，那就得接受整个模块按 GPLv3 分发（与现在的 Apache-2.0 体系冲突）——这个需要你明确点头，默认我按上面的 Apache 路线做。

## 1. 目标 A：深度壁纸（选 b 方案，UI 在 uwuSettingsExt）

**做法**：只搬“无 UI 的分割能力”，页面用 Compose 重画，保证功能完整可用。

拆解：

1. 服务层（新模块或 `uwuSettingsExt` 内）：把 Penguin 的三块搬成无 UI 实现
   - `PortraitSegmenter`（TFLite `Interpreter`，抠主体）
   - `WallpaperSubjectExtractorService`（前台服务，产出主体位图缓存）
   - 依赖照抄 `tensorflowlite_java` / `tflite_support_java` / `tensorflow-lite-gpu` / `libtensorflowlite_jni`（树内 `external/tensorflow`、`external/tflite-support` 都在）
   - 模型：`depth_model.tflite`、`foreground_estimator_5680_512_512.tflite`、`deep_matting.tflite`、`mobile_bg_removal_mosaic_dm1_w_metadata.f16.tflite`
2. UI 层（`uwuSettingsExt`，Compose）：选图 → 进度 → 预览（主体 / 深度效果切换）→ 应用/撤销，错误态（无权限、模型缺失、分割失败）都要有可读提示。
3. 落盘与系统联动：深度壁纸结果写入壁纸服务可读位置，锁屏/桌面按现有 `AuroraAliveScene` 路径消费；撤销时清理缓存并回到普通壁纸。
4. Settings 入口：`uwuSettingsExt` 首页新增“深度壁纸”，与“锁屏时钟样式”“锁屏小组件”同组。

验收口径：进入页面可选图、能出分割结果、能应用与撤销、失败不崩；`uwuSettingsExt` 与相关模块编译通过；真机项标注未验收。

## 2. 目标 B：真液态玻璃（AGSL 折射，Prism 可声明）

**做法**：不是 blur+描边，而是折射位移 + 边缘高光 + 色散，参照 Kyant0/AndroidLiquidGlass 的 AGSL 思路，用 A17 的 `RuntimeShader`/`RenderEffect` + `SurfaceControl` backdrop 落地。

拆解：

1. 渲染核心：新建 `com.android.systemui.prism.glass.PrismLiquidGlass`（AGSL shader：背景采样 → 法线/位移 → 折射 → 高光 → 可选色散），参数化：`refraction`、`blurRadius`、`edgeHighlight`、`tint`、`chromatic`、`cornerRadius`。
2. 承载层：沿用 `AuroraShadeGlass` 已有的 `SurfaceControl` backdrop + shader Binder 通道，把它的固定参数改成可注入；不支持的设备/无 backdrop 权限时静默降级为纯模糊（必须不崩）。
3. Prism 声明：新增能力 `system.glass.v1`（`system/glass.json`），字段即上面那组参数 + `enabled`；`prism-runtime` 的 `SystemContracts`/`PackIo` 增加 schema 与校验，SystemUI 侧 `PrismSystemTheme.glass()` 读取，`THEME_CHANGED` 热重载。
4. 应用范围：先 QS/通知栏（现有 `AuroraShadeGlass` 挂点），再接锁屏（本 GOAL 里锁屏侧是新挂点）。
5. 性能与降级：滚动/动画期降采样；`RenderEffect` 不可用、AGSL 编译失败、低端设备直接回退模糊；每级都要有日志与开关。

验收口径：参数能被主题包改到、切换主题即时生效、失败降级不崩、锁屏与 QS 两处都有视觉证据（真机部分标未验收）。

## 3. 目标 C：把此前欠的收尾项做掉

按审计文档 `20261203-prism-coverage-and-port-status.md` §2 的 6 项：

1. 天气设置页（开关 / 定位 / 显示项）——`uwuSettingsExt` 内 Compose，写现有 `lockscreen_weather_*` 键，不新增自定义键。
2. 时钟双通道互斥：Scene 生效时禁用 legacy `KeyguardClockStyleSection` 的 addViews（或反之），避免双时钟。
3. 时钟样式优先级：用户手选后，主题包切换不再覆盖（用户选择写入独立偏好，主题只在无手选时写入）。
4. UDFPS：真机可用时验按下动画；若 keep 之外还要根治，把 overlay 改成 section 内联匿名 View（去掉跨类引用）。
5. 音效接收器加发送方校验（签名权限或包名校验）。
6. 时钟选择页性能：预览复用/销毁节流。

## 4. 目标 D：Prism 空通道收口

`system.wallpaper.v1`、`system.font.v1` 二选一处理，不留“声明了不生效”：

- 补消费端：wallpaper → 壁纸服务落地主题声明；font → 字体服务（updatable font）。
- 或标 reserved：在 `SystemContracts` 的能力集合里明确这两项暂不消费，主题包声明时给出警告而不是静默。

默认做法：先标 reserved + 校验警告，等壁纸/字体消费端真正实现再放开。

## 5. 执行顺序

1. 目标 D（最小、清账）
2. 目标 C 的 1/2/3/5（都在 SystemUI/Settings 现有结构内，风险低）
3. 目标 B（玻璃：新 shader + Prism 能力，工作量最大）
4. 目标 A（深度壁纸：新服务 + Compose 页）
5. 目标 C 的 4/6（依赖真机）
6. 全部补文档与补丁集重放（`scripts/apply-uwu-*`、`patches/uwu/*`、`series.json` 同步）

## 6. 硬约束（来自 AGENTS.md）

- 默认不 commit；push 另需明确要求。
- 改动必须落在版本管理内的源码/补丁/脚本，能从上游基线重放。
- 未验证不宣称完成；真机不可用期间（cerro 不可接）所有 UI 只给“编译 + 产物核对”证据。

## 7. 验收状态（20261204 真机回填）

设备 cerro / nubia NX721J，`uwu_cerro-cp2a-userdebug`，Scene Container 生效。详见 `docs/features/20261203-prism-lockscreen-glass-depth.md` §9.1。

| 项 | 状态 | 说明 |
| --- | --- | --- |
| D：wallpaper/font 标 reserved | 通过 | 打包期给出 `reservedWarnings`，不再静默 |
| C1：天气设置页 | 通过 | 写入现有 `lockscreen_weather_*`，锁屏显示实时天气 |
| C2：Scene 生效时禁用 legacy 时钟 | 通过 | 锁屏只有一个大时钟 |
| C3：手选表盘优先 | 语义通过 / 渲染未生效 | 设置、偏好、日志一致；Scene 锁屏时钟由 AOSP flex clock 绘制，表盘库只在 AOD/legacy 可见 |
| C4：UDFPS Prism 图标 | 挂载与绘制通过 / 按下动画未验收 | 叠层已挂到 Compose `DeviceEntryIconView`；设备未登记指纹，`onFingerDown` 无法触发 |
| C5：音效发送方校验 | 通过 | `uid=-1` 放行，`THEME_CHANGED` 仍可重载 |
| C6：选择页节流 | 通过 | 连点 5 项无 ANR，最终值正确 |
| B：液态玻璃 | 通过（QS + 锁屏） | QS 整窗透镜 AE 2.8%；锁屏时钟板挂在 `SceneWindowRootView` 的 603×328 时钟上，默认参数 AE 0.27%、极值参数下绿色透镜与边缘高光清晰可见；热重载即时 |
| A：深度壁纸 | 通过（无渲染端） | 选图→抠图→应用→撤销→错误态全通；缺视差渲染层 |

未验收项与复现步骤见特性文档 §10；本轮全部改动未 commit。
