# Aurora Alive 静态壁纸效果与 OpenAlive 系统级完整移植

适用基线为 uwuAOSP 17.0.182。入口位于 **设置 → 显示 → Alive 壁纸**（独立页面 `AuroraAliveSettings`，`aurora_alive_settings_entry`），页面包含：
- **静态壁纸效果**：Alive 效果选择（`aurora_alive_wallpaper_style`，27 项，默认关闭）、小米落地点、动效灵敏度及重置、息屏保持动态效果。
- **息屏显示**：息屏显示壁纸开关（`doze_always_on_wallpaper_enabled`）、Alive 息屏时钟开关（`aurora_alive_aod_clock_enabled`，默认开启）与息屏通知光效（OpenAlive `NotificationSettingsActivity`）。
- **OpenAlive**（不含各厂商 Hook/激活相关项）：壁纸与个性化中心、魅族 Alive 壁纸库、魅族相框编辑器、Vivo Alive 壁纸库、小米超级壁纸库、小米桌面动效（滑动幅度/跟手度）。OpenAlive 的 `XiaomiState` 等 Provider 仅限同 UID 调用，因此这些项以受信任的显式 Intent 打开 OpenAlive 对应页面，设置保存在 OpenAlive 自身存储中。

## 本轮修复（桌面翻页与息屏显示）

1. **桌面翻页横向平移**：`ImageWallpaper.onOffsetsChanged()` 原先把桌面页偏移转发给小米场景（`offset` 参数）以及 `AuroraAliveMotion.pageOffset`（视差/光栅/闪卡/默认背景的横向位移）。现在 Alive 壁纸忽略桌面页偏移，小米场景保持 `offset=50` 居中，其他样式不再随翻页平移。
2. **息屏显示无壁纸（真机日志：息屏时 `onVisibilityChanged(false)`，画面仅有时钟）**：内置 `ImageWallpaper` 没有 `WallpaperInfo`，`WallpaperService.Engine.reportVisibility()` 在 `DOZE` 状态下因 `supportsAmbientMode=false` 把壁纸报告为不可见。新增 `Engine.supportsAmbientVisibility()` 钩子，`ImageWallpaper` 在 Alive 息屏启用且作用于锁屏时返回 `true`。
3. **独立设置页**：Alive 相关设置从「显示」页迁出到 `AuroraAliveSettings`，显示页仅保留一个入口。

## 2026-12-01 熄屏亮度过渡与构建默认项

1. **熄屏变暗改为按亮度差匀速过渡**：`DozeScreenBrightness.startScreenOffBrightnessTransition()` 原先把桌面→AOD 的压暗固定为 650 ms，亮度差大时首帧就掉到目标附近，观感像"按电源键瞬间暗一大截"。现在由 `AuroraAodBrightnessMath.rampDurationMs()` 按 `DIM_RAMP_RATE_PER_SEC = 0.6`/秒 推算时长，并夹在 `MIN_DIM_RAMP_MS = 450` 与 `MAX_DIM_RAMP_MS = 2200` 之间：明亮环境下 1.0 → 0.33 约 1.1 s，本来就很暗时退回最小 450 ms。环境光首个采样到达时也走同一算法，不再用固定值。
2. **NaN/Inf 边界**：`rampDurationMs()` 先经 `sanitizeBrightness()` 归一，非有限输入只会得到 `MIN_DIM_RAMP_MS`，任何路径都不会把 NaN 或负时长交给 `ValueAnimator`。主机 JVM 测试新增第 7 组 `testRampDuration()`，覆盖 NaN/Inf/零差/超差/全样本区间有界性。
3. **构建默认 AuroraLynx recovery**：`docs/aurora-patch-toggles.md` 的 `AURORA_SKYWARD` 由 0 改为 1，OTA 默认打包 Skyward（AuroraLynx）recovery；`AURORA_KSU_GRANT=1` 保持默认开启，晚加载 root 随包提供。要回 AOSP recovery 需显式把该项改回 0。
4. **旧方案已归档不编译**：旧 Alive 渲染实现（`AuroraAliveRenderer` / `AuroraAliveMotion` / `AuroraAliveDepthRenderer` / `AuroraAliveXiaomi`）在 `archive/alive-legacy/`，源码保留但不在产品 Makefile 或 SystemUI 编译列表中。

验证范围：补丁回写 `patches/uwu/alive-wallpaper/frameworks-base.patch`，`scripts/apply-uwu-alive-wallpaper.py check --require-applied` 通过；`scripts/test-uwu-alive-wallpaper.py`（7 组 JVM 测试 + 补丁重放/回退 + 资源一致性）通过。真机观感（变暗是否跟随动画、AOD 亮度随环境光、抬起显示、超时回落）待在 OTA 刷入后验收。

## 已修复的视觉、几何与转场缺陷

1. **小米超级壁纸横向压扁与右偏（`1.612x` 拉伸、`+375px` 偏移）**：
   - *根因*：`ImageWallpaper.CanvasEngine` 在 `onCreate()` 中将壁纸 Surface 固定为静态图片尺寸（如 `1628×2244`），而 `AuroraAliveXiaomi` 将 `SurfaceControl` 子图层创建为 `1628×2244` 后，Unity / Filament 渲染器收到 `SysRes_1116_2480` 却在 `1628×2244` 缓冲区内绘制（`SceneSurface.setFixedSize` 原先为 no-op，导致 `DeferredHolder` 未回退至 `setSizeFromLayout()`），再叠加 `WindowManagerService` 的 `1.10x` 壁纸缩放，造成行星被横向拉成扁椭圆并向右下偏移。
   - *修复*：当 `mAliveStyle != Style.OFF` 时，`ImageWallpaper` 调用 `mSurfaceHolder.setSizeFromLayout()` 使壁纸表面严格保持 `1:1` 屏幕物理分辨率（`1116×2480`），`shouldZoomOutWallpaper()` 返回 `false` 禁用 WMS 额外壁纸缩放；`AuroraAliveXiaomi` 始终以屏幕物理尺寸（`0, 0, mAliveDisplayWidth, mAliveDisplayHeight`）创建并同步 BLAST 图层；`SceneService.SceneSurface.setFixedSize()` 抛出 `UnsupportedOperationException` 以对齐 `WallpaperService.Engine` 契约。
2. **熄屏显示（AOD）黑屏、双重压暗、模糊成团与无进场动画**：
   - *根因*：
     - `DOZE_ALWAYS_ON_WALLPAPER_ENABLED` 未显式写入时默认为 `0`，且 `WallpaperInfo.supportsAmbientMode()` 与 `WallpaperManagerService` 仅对系统默认静态壁纸放行 `AMBIENT_WALLPAPER`。
     - SystemUI 的 `BlurUtils.blurRadiusOfRatioForAod()` 与 `SceneTransitionBlurViewModel` 在进入 AOD 时对壁纸窗口施加 `maxBlurRadius / 2` 的窗口级高斯模糊，`LightRevealScrimInteractor` 又叠加 `0.40 ~ 0.64` 的黑幕遮罩，再叠加上层渲染器暗化后画面仅剩约 7% 亮度且糊成色块。
     - `ImageWallpaper.onAmbientModeChanged()` 原先仅在 `!ambient`（唤醒）时开启过渡动画，且 `canAnimateVsyncLocked()` 在进入 `STATE_DOZE` 时立即切断 VSync，导致锁屏切入息屏在 `0ms` 内生硬跳变。
   - *修复*：
     - 在 `WallpaperInfo`、`WallpaperManagerService`、`WallpaperRepository`、`AuroraAliveSettingsObserver` 中原生支持 Alive 样式与 `org.aliveclean` 的 Ambient 壁纸模式，激活 Alive 或 OpenAlive 壁纸时默认开启息屏壁纸显示。
     - 在 `BlurUtils.blurRadiusOfRatioForAod()` 与 `SceneTransitionBlurViewModel` 中将 AOD 壁纸模糊半径设为 `0f`，并在 `LightRevealScrimInteractor` 中将 AOD 稳定态遮罩上限设为 `0f`，彻底消除 SystemUI 对 AOD 壁纸的窗口模糊与额外黑幕压暗。
     - 在 `ImageWallpaper` 中放开进入 AOD 的过渡动画与 `mAliveDuration > 0` 期间的 VSync 帧调度，实现锁屏 → 息屏平滑收拢动画。
3. **锁屏与息屏三态分离、桌面手风琴缩放抽搐、光栅/闪卡过曝与触摸坐标偏移**：
   - *修复*：
     - `AuroraAliveRenderer` 将几何相框遮罩与暗化严格绑定到 `shape = Math.min(1f, ambient)`（仅在 `ambient > 0` 的息屏态收拢为相框），锁屏态（`lock == 1, ambient == 0`）展示全屏高清交互壁纸，实现「息屏几何相框 ↔ 锁屏全屏视差 ↔ 桌面展开」三段式平滑过渡。
     - 新增 `drawCenterCropBitmap()` 与保持纵横比的 `configureImageShader()` / `drawWater()`，在 `1116×2480` 屏幕级 Surface 上按 Center-Crop 采样任意比例静态照片，消除图像拉伸与触摸涟漪坐标错位。
     - `drawBackdrop()` 改用按样式固定的安全边距（视差 `1.07f`、闪卡/光栅 `1.04f`、翻页 `1.02f`），消除随 `|tx|` 动态重算 `minCoverZoom` 引起的桌面手风琴式缩放抽搐。
     - 桌面光栅（`GRATING`）改为 20 道柱镜相位采样，闪卡（`FLASH_CARD`）全息流光强度收敛至 `0.28f`，并补齐气泡、极光、大漠、远海的锁屏与桌面连续交互覆盖层。
4. **立体深度 V4–V6 原版着色器与无缩放纹理加载**：
   - `AuroraAliveDepthRenderer` 移植 OpenAlive `StereoRenderer` 的完整 Flyme 9 四段深度采样（`focus = 0.6`，`(-0.2 + focus)` / `(-0.4 + focus)` / `(-0.8 + focus)` / `(-1.0 + focus)`）、5 点空洞检测（`±0.001`）与方向性 `3×3` 高斯空洞修复模糊，并以 `inScaled = false` 加载原图与深度图（深度图小于主图时自动对齐尺寸），锁屏 `0.87x` 至桌面 `1.0x` 平滑过渡。

## OpenAlive 系统级无 Root / 无 Xposed 完整移植架构

上游 OpenAlive（`reference/upstreams/openalive`，提交 `2d54c72a573b2f66e20b558283bef58cdb0ada60`）原本依赖 LSPosed 模块（`CleanHooks`、`ColorOsBridge`）与 `su 1000` Root 进程（`RootBridge`、`PlatformApply`、`XiaomiApply`）。本移植将其彻底改造为 AOSP 原生系统级组件：

1. **框架与权限原生打通（零 Xposed / 零 Root）**：
   - `WallpaperInfo.supportsAmbientMode()` 与 `WallpaperManagerService.bindWallpaperComponentLocked()` 原生授予 `org.aliveclean` 的 `AMBIENT_WALLPAPER` 能力。
   - `AuroraOpenAlive`（`org.aliveclean`）作为 `/system_ext/priv-app/AuroraOpenAlive` 特权系统应用安装，配备 `privapp-permissions-org.aliveclean.xml`（授予 `SET_WALLPAPER`、`SET_WALLPAPER_COMPONENT`、`AMBIENT_WALLPAPER`、`WRITE_SECURE_SETTINGS`、`STATUS_BAR`、`BIND_WALLPAPER`）。
   - `vendor/auroraos/openalive-overrides/` 中的系统级实现替换了原有的 `su` 调用：`WallpaperPicker` 与 `XiaomiApply` 直接在进程内调用 `WallpaperManager.setWallpaperComponentWithFlags(component, FLAG_SYSTEM | FLAG_LOCK)` 完成壁纸切换；`RootBridge.prepareAod()` 直接通过 `Settings.Secure` 开启息屏显示与息屏壁纸；`HomeActivationStatus` 与 `RootAuthorization` 实时显示「系统桥接已激活 · 系统权限已就绪」。
2. **SystemUI 原生三态桥接、独立息屏时钟与 Flyme 通知光效（`AuroraAliveSystemBridge`）**：
   - `AuroraAliveSystemBridge` 作为 SystemUI `CoreStartable` 启动，向 `content://org.aliveclean.clock.runtime` 发送 `hookAnnounce` 激活回执，并连接 `content://org.aliveclean.scene` 建立 `SceneChannel` Binder 通道。
   - 监听 `WakefulnessLifecycle`、`KeyguardStateController`、`KeyguardUpdateMonitor`、`BiometricUnlockController` 与 `StatusBarStateController`，在息屏（`mode = 0, phase = 1`）、亮屏锁屏（`mode = 1, phase = 2`）、解锁与指纹直达桌面（`mode = 2, phase = 3`）时向 `CleanWallpaper` 与 `XiaomiWallpaper` 零延迟分发三态动画指令与 `clock_wake` 帧同步令牌。
   - 在 `NotificationShadeWindowView` 上原生承载 OpenAlive 的独立息屏时钟：魅族流光息屏时钟（`AodClockView`，含农历日期与帧提交无缝交接）与小米超级壁纸原版息屏时钟（`XiaomiAodClockView`）。
   - 监听 SystemUI `NotifPipeline`，在息屏收到通知时按 OpenAlive 通知光效设置触发短暂亮屏脉冲（`mode = 1`）、Flyme 挖孔呼吸光环（`circle.svga`，`mode = 3`，支持自定义光环颜色）或屏幕边缘呼吸光效（`light.svga`，`mode = 4`）。
3. **预置 `/system_ext` 原生库与场景包（消除运行时 `app_data_file` 解压执行与 `/data` 空间重复占用）**：
   - `scripts/prepare-uwu-alive-xiaomi.py` 使用 Rust `1.96.0` + Android NDK r29 编译 `libalive_clean.so`（Flyme GLES3 原生渲染管线与雪山 `XiaomiSurfaceLease`），连同 `libonnxruntime.so`、`libonnxruntime4j_jni.so`（Vivo U2NetP 离线 AI 主体分割）、`libpag.so`、`libffavc.so`（Vivo 光栅与 UI 引擎）及 `editor-ui.dex` 一并打包入 `AuroraOpenAlive.apk`。
   - 同时将 6 个校验通过的小米原版场景 APK（`moon.apk`、`snowmountain.apk`、`geometry.apk`、`saturn.apk`、`earth.apk`、`mars.apk`）及其全部 46 个 arm64 `.so` 渲染库通过 Soong `prebuilt_etc` 预置到 `/system_ext/etc/aurora-alive/xiaomi/` 与 `/system_ext/etc/aurora-alive/xiaomi-lib/<family>/`（SELinux 标签为 `system_file`）。
   - `XiaomiPacks.find()` 与 `XiaomiPlayer.Runtime` 优先直接加载 `/system_ext/etc/aurora-alive/...` 下的预置文件，既消除了首次打开小米超级壁纸的 XZ 解压等待与 `/data` 重复存储，也从根源上避免了 `platform_app` 从 `code_cache`（`app_data_file`）动态 `dlopen` `.so` 触发的 SELinux `execute` 拦截。

## 重放、测试与构建命令

```bash
python3 scripts/prepare-uwu-alive-xiaomi.py --stage-source source
python3 scripts/apply-uwu-alive-wallpaper.py apply
python3 scripts/apply-uwu-alive-wallpaper.py check --require-applied
python3 scripts/test-uwu-alive-wallpaper.py
python3 scripts/start-uwu-build.py --bounded --jobs 4 AuroraAliveXiaomi AuroraOpenAlive SystemUI Settings services
```

需要从源码撤销补丁时可运行 `python3 scripts/apply-uwu-alive-wallpaper.py revert`。

## 验证记录

- `scripts/prepare-uwu-alive-xiaomi.py --stage-source source`：校验并还原 6 个小米场景 APK（SHA-256 与字节数完全匹配），提取 46 个 arm64 `.so` 库，编译 Rust `libalive_clean.so` 与全部 OpenAlive Java/资源/DEX（含未压缩 4 字节对齐的 `classes*.dex`，满足 AOSP `check_prebuilt_presigned_apk.py --privileged --uncompress-priv-app-dex --preprocessed` 校验），生成签名的 `AuroraOpenAlive.apk`（`330,607,693` 字节）及 `vendor/aurora-alive-xiaomi/Android.bp`。
- `scripts/test-uwu-alive-wallpaper.py`：
  - 独立临时 Git 索引补丁重放（`check`、`apply`、幂等重复 `apply`、`check --require-applied`、`revert`、冲突预检、基线不匹配拒绝）全部通过。
  - 8 组 `AuroraAliveMotion` JVM 物理与生命周期单元测试全部通过。
  - AOSP `kotlinc`、`javac`（含 `ImageWallpaper`、`AuroraAliveRenderer`、`AuroraAliveDepthRenderer`、`AuroraAliveXiaomi`、`AuroraAliveSystemBridge`、`WallpaperManagerService` 及 Settings 控制器）与 `aapt2` 资源编译检查全部通过。
- 受限后台构建任务 `aurora-uwu-build-20261128-033824-114547.service`（日志：`logs/builds/aurora-uwu-build-20261128-033824-114547/build.log`）完整编译并打包 `AuroraAliveXiaomi`、`AuroraOpenAlive`、`SystemUI`、`Settings`、`services`（退出码 `0`），产物已就绪于 `source/out/target/product/cerro/`。
- 当前手机（`cerro` / `NX721J`）已拔下，本轮修复与 OpenAlive 系统级移植已完成主机端重放、单元测试与 AOSP 编译验证；待手机重新连接后刷入并执行真机逐项验收及 SELinux 策略收尾。

## 待真机连接后的验收清单

1. **小米超级壁纸几何比例与居中**：分别通过「设置 → 显示 → Alive 壁纸效果（21–26）」和「OpenAlive 壁纸与个性化中心 → 小米 Alive 壁纸」预览并应用月球、雪山、几何、土星环、地球、火星，确认行星与场景为正圆/正常纵横比且严格居中，无横向椭圆拉伸或右偏。
2. **息屏显示（AOD）与锁屏过渡**：锁屏按电源键进入 AOD，确认壁纸播放平滑收拢动画进入息屏，画面清晰锐利（无窗口模糊成团、无双重黑幕过暗），再唤醒至锁屏与解锁到桌面，确认三态过渡自然连续。
3. **立体深度 V4–V6 与静态 Alive 样式**：切换立体深度 V4/V5/V6、视差、光栅、闪卡、液态、气泡、浪流、深潜、涟漪，验证陀螺仪倾斜、四层深度空洞修复模糊、桌面翻页无手风琴缩放抽搐、光栅/闪卡亮度自然、点击位置与水波纹中心完全重合。
4. **OpenAlive 壁纸与个性化中心全功能**：
   - 状态栏显示「系统桥接已激活 · 系统权限已就绪」（双绿点），无任何 Root 弹窗或 LSPosed 依赖。
   - 动态壁纸、Alive 三段式相框（载入樱花示例、更换相框照片并旋转缩放裁切）、Vivo Alive 壁纸（AI 主体识别抠图、自定义画笔涂抹、3 槽位图片/视频光栅、液态折射、闪卡图案）一键点击「应用」直接生效。
   - 息屏时钟（魅族流光息屏时钟、小米超级壁纸息屏时钟）与 Flyme 息屏通知光效（呼吸光环、边缘光效、短暂显示息屏）在息屏状态下正常工作。

### Alive 息屏时钟与用户开关

- 在 SystemUI 的 `AuroraAliveSystemBridge` 中接入 `Settings.Secure` 开关 `aurora_alive_aod_clock_enabled`（默认 `1`，关闭即恢复系统原生 AOD 时钟），并在激活 Alive 壁纸（OpenAlive 壁纸或内置 Alive 样式）且处于 AOD 状态时，自动按场景渲染 OpenAlive 预览图同款息屏时钟：小米超级壁纸使用原版 `XiaomiAodClockView`（含时间/日期/电量），其余 Alive 壁纸使用魅族 `AodClockView`（水平大数字时间 + 日期星期 + 农历）。
- 改进系统自带 AOD 时钟抑制方式：注入 `KeyguardClockInteractor` 并通过 `ViewTreeObserver.OnPreDrawListener` 精准抑制系统大小时钟视图及锁屏日期/天气视图（`bc_smartspace_view`、`date_smartspace_view`、`weather_smartspace_view`、`keyguard_slice_view`、`weather_clock_bc_smartspace_bottom`），避免隐藏整个 `keyguard_root_view` 误伤屏下指纹图标与 AOD 通知图标，且退出 AOD 或关闭开关时即时恢复。
- 在 **设置 → 显示 → Alive 壁纸 → 息屏显示**（`AuroraAliveAodClockPreferenceController`）与 OpenAlive 首页「扩展与光效」（`HomeActivity`）同步提供「Alive 息屏时钟」开关；`HomeScenePreview` 息屏预览卡片实时跟随该开关状态。

### 桌面熄屏进入 AOD

Alive 壁纸和 AOD 壁纸已启用、且当前屏幕支持 AOD 壁纸时，桌面到 AOD 的过渡保持 Light Reveal Scrim 透明，由 Alive 绘制壁纸形变。SystemUI 继续执行原有的 AOD 进场和电源状态切换。普通壁纸、关闭 AOD 或关闭 AOD 壁纸时，按原逻辑处理电源揭幕。遮挡锁屏、折叠进场和 MinMode 保留原有遮盖。

真机验收从桌面按电源键进入 AOD，检查壁纸在过渡全程没有向电源键收拢或闪黑，并复测亮屏唤醒。关闭 Alive、关闭 AOD、关闭 AOD 壁纸后分别复测，确认普通熄屏和唤醒行为正常。

### OpenAlive 完整 PrismEngine 接入与预览页原版保留

为便于后续将 OpenAlive 无缝接入系统「壁纸与风格」设置并完整响应 PrismEngine 动态 `.prism` 主题切换，对 `vendor/auroraos/openalive-overrides/org/aliveclean/` 及 Prism 宿主授权做了两项收敛与升级：
- **所有预览/编辑页恢复为纯原版 OpenAlive**：移除了 `NotificationSettingsActivity`、`PhotoCropActivity`、`OfficialDialogs`、`WallpaperLibrary`、`VivoUi` 的 UI 覆盖，与 `MainActivity`/`OfficialEditor`、`FrameCropActivity`、`VivoEditorActivity`、`XiaomiPreviewActivity` 一同保持纯原版 OpenAlive 预览与交互界面（保留首页 `HomeScenePreview` 与「Alive 息屏时钟」开关及系统级桥接覆盖）。
- **宿主权限授权**：在 `vendor/auroraos/openalive-overrides/AndroidManifest.xml`、`vendor/auroraos/alive-xiaomi/privapp-permissions-org.aliveclean.xml`、`vendor/auroraos/prism-studio/prism-host-permissions.xml` 为 `org.aliveclean` 授予 `org.prismengine.permission.READ_ACTIVE_THEME`，并在 `vendor/auroraos/prism-studio/.../ActiveThemeProvider.kt` 中将 `org.aliveclean` 纳入系统签名/系统分区宿主白名单。
- **完整 PrismEngine 运行时（`PrismThemeClient.java` + `Md3eTheme.java` + `Md3eWidgets.java`）**：
  - 支持读取 `content://org.prismengine.studio.theme/active.prism`（回退 `/data/system/prism/active.prism` 与 Axion MD3 Expressive 基线），内置 `SafeBootGuard`（连续失败 2 次自动回退基线，首帧绘制后清零）。
  - 完整消费 `manifest.json`、`tokens.json`、`archetype.json`、`motion.json` 及应用级覆盖 `apps/org.aliveclean/*`：支持 4 种调色板模式（`Dynamic` / `Seed` / `Oled` / `Exact`）与 `roles`/`darkRoles`、圆角/间距/外边距令牌、内嵌字体资源（`resources/<sha256>.ttf/.otf`）、文本变换管线（`PrismTextPipeline`）、布局拓扑切换（`bottom_bar` / `floating_capsule` / `panorama_pivot`、`grouped_cards` / `vertical_list` / `tile_grid` Metro 双列磁贴、`expressive` / `angular_flat` 控件、`expressive` / `full_bleed_band` 弹窗），并通过 `ContentObserver` + `org.prismengine.action.THEME_CHANGED` 实现跨进程实时 `recreate()` 热更。
  - 覆盖范围（仅非预览页）：`HomeActivity`、`HomeActivationStatus`、`SettingsScreen`、`DynamicLibraryActivity`、`VivoLibraryActivity`、`XiaomiLibraryActivity`、`XiaomiDesktopSettingsActivity`。
- **验证状态**：
  - `python3 scripts/prepare-uwu-alive-xiaomi.py --stage-source source` 编译并签名 `AuroraOpenAlive.apk`（`330,644,557` 字节）通过。
  - MD3E 基线（深浅色）已在 `NX721J` 完成首轮 6 页面实机验收并修复 `DecorView.getWindowInsetsController()` 空指针；接入完整 Prism 引擎与恢复纯原版预览页后的真机实测（含 MD3E ↔ Metro 实时热更、预览页原版回归、更新 `AuroraPrismStudio` 后的 `ActiveThemeProvider` 跨进程读取）待设备重新连接并重编打包 `AuroraPrismStudio` / `AuroraOpenAlive` 后验收。

### 熄屏亮度平滑过渡、环境光自适应 AOD、抬起亮屏与旧方案归档

1. **旧版静态壁纸 Alive 方案归档（仅移出编译，不删除源码）**：
   - 将旧版内置渲染与调节类移至 [`archive/alive-legacy/`](file:///data/AuroraAOSP/archive/alive-legacy)：
     - SystemUI：`AuroraAliveRenderer.java`、`AuroraAliveDepthRenderer.java`、`AuroraAliveMotion.java`、`AuroraAliveXiaomi.java`，以及旧版 `ImageWallpaper.java.legacy`、`AuroraAliveScene.kt.legacy`、`DozeScreenState.java.legacy`、`DozeScreenStateTest.java.legacy`。
     - Settings：`AuroraAliveWallpaperPreferenceController.java`、`AuroraAliveSensitivityPreferenceController.java`、`AuroraAliveResetSensitivityPreferenceController.java`、`AuroraAliveAodMotionPreferenceController.java`，以及旧版 `aurora_alive_settings.xml.legacy`。
   - `source/frameworks/base` 中的 `ImageWallpaper.java`、`ImageWallpaperTest.java`、`DozeScreenState.java`、`DozeScreenStateTest.java` 还原至基线 `HEAD`；[`AuroraAliveScene.kt`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/wallpapers/AuroraAliveScene.kt) 与 [`WallpaperRepository.kt`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/wallpapers/data/repository/WallpaperRepository.kt) 仅保留 `org.aliveclean` 状态识别与模式监听。

2. **熄屏亮度平滑过渡、环境光自适应 AOD 与超时回落**：
   - 新增 [`AuroraAodBrightnessMath.java`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/AuroraAodBrightnessMath.java)：封装 `BrightnessConfiguration` / Lux 线性插值、对数 nit 映射与亮度范围钳位，所有浮点计算（`clampUnit`、`clampDimPercent`、`clampTimeoutSec`、`computeNormalDesktopBrightness`、`computeActiveAodBrightness`、`computeRestingAodBrightness`、`lerpBrightness`）均显式拦截 `NaN`、`Infinity`、空/坏曲线与除零异常，保证极端环境光或无效配置下永不崩溃。
   - 在 [`DozeScreenBrightness.java`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/DozeScreenBrightness.java) 中实现三阶段控制：
     - **熄屏平滑入场**：在 `INITIALIZED`（进入 AOD / Doze）时从当前屏幕实时亮度平滑插值（`650ms`）渐变至目标 AOD 亮度，消除按下电源键瞬间亮度骤降。
     - **环境光自适应主动 AOD 亮度**：启用 `aurora_aod_auto_brightness`（默认开启）时，注册防抖环境光监听（`1500ms` 间隔、`≥ 0.015` 变化阈值），先计算当前环境光对应的桌面正常亮度，再乘以用户设置的压暗比例 `aurora_aod_dim_percent`（区间 `10%–80%`，默认 `33%`，即约桌面亮度的 `1/3`）。
     - **主动 AOD 超时切换**：在 `aurora_aod_active_timeout_sec`（区间 `3–60s`，默认 `10s`）到期且无交互后，若系统已开启常亮显示（`doze_always_on == 1`）则平滑暗化（`600ms`）至静息常亮 AOD 亮度；若未开启常亮显示（`doze_always_on == 0`）则平滑渐隐（`400ms`）并调用 `mDozeHost.stopPulsing()` 熄屏。

3. **抬起手机显示 AOD（`aurora_aod_lift_to_show`）**：
   - 在 [`DozeSensors.java`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/DozeSensors.java) 与 [`DozeTriggers.java`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/DozeTriggers.java) 中接入 `aurora_aod_lift_to_show`（默认 `1`）：当检测到 `TYPE_PICK_UP_GESTURE` 抬起事件时，若当前已处于常亮 AOD（`DOZE_AOD` / `DOZE_PULSING`）则平滑提亮（`450ms`）至主动 AOD 亮度并重置超时计时；若当前处于熄屏态（`DOZE` / `DOZE_AOD_PAUSED`）则以主动脉冲方式唤醒至主动 AOD，并在超时后按常亮开关回落。

4. **设置页新增控制项（`AuroraAliveSettings`）**：
   - [`aurora_alive_settings.xml`](file:///data/AuroraAOSP/source/packages/apps/Settings/res/xml/aurora_alive_settings.xml) 移除了旧版静态壁纸项，新增：
     - [`AuroraAodAutoBrightnessPreferenceController.java`](file:///data/AuroraAOSP/source/packages/apps/Settings/src/com/android/settings/display/AuroraAodAutoBrightnessPreferenceController.java)（`aurora_aod_auto_brightness`）
     - [`AuroraAodDimPercentPreferenceController.java`](file:///data/AuroraAOSP/source/packages/apps/Settings/src/com/android/settings/display/AuroraAodDimPercentPreferenceController.java)（`aurora_aod_dim_percent`，10%–80%）
     - [`AuroraAodActiveTimeoutPreferenceController.java`](file:///data/AuroraAOSP/source/packages/apps/Settings/src/com/android/settings/display/AuroraAodActiveTimeoutPreferenceController.java)（`aurora_aod_active_timeout_sec`，3–60 秒）
     - [`AuroraAodLiftToShowPreferenceController.java`](file:///data/AuroraAOSP/source/packages/apps/Settings/src/com/android/settings/display/AuroraAodLiftToShowPreferenceController.java)（`aurora_aod_lift_to_show`）

5. **本轮构建与验证状态**：
   - **桌面熄屏先跳锁屏修复**：在 [`AuroraAliveScene.kt`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/wallpapers/AuroraAliveScene.kt) 中同步读取 `power.detailedWakefulness.value.isAsleep()`，消除按下电源键时 `deviceEntry.isDeviceEntered` 先于 `asleepEvents` 翻转导致短暂派发 `Mode.LOCKSCREEN` 截断桌面 → AOD 动画的竞态。
   - **亮度曲线无权限崩溃修复**：在 [`DozeScreenBrightness.java`](file:///data/AuroraAOSP/source/frameworks/base/packages/SystemUI/src/com/android/systemui/doze/DozeScreenBrightness.java) 中移除需要 `CONFIGURE_DISPLAY_BRIGHTNESS` 权限的 `DisplayManager.getBrightnessConfiguration()` / `getDefaultBrightnessConfiguration()` 调用（此前在 `cerro` 首次真机启动进入 Doze 时触发 `SecurityException` 导致 SystemUI 崩溃），改为构造时直接读取系统内置资源 `config_autoBrightnessLevels` 与 `config_autoBrightnessDisplayValuesNits`（并带 `RuntimeException` 捕获与安全回退）。
   - 补丁检查：`python3 scripts/apply-uwu-alive-wallpaper.py check --require-applied` 通过（`frameworks-base.patch` 26 文件，`settings.patch` 完整同步）。
   - 主机单元测试与 AOSP 预编译检查：`python3 scripts/test-uwu-alive-wallpaper.py` 全部通过（含 6 组 `AuroraAodBrightnessMath` NaN/边界/曲线 JVM 测试及 AOSP `javac`/`kotlinc`/`aapt2` 检查）。
   - 受限后台构建：
     - `aurora-uwu-build-20261129-232536-844828.service`（`SystemUI`、`Settings`，`exit_code: 0`）；
     - `aurora-uwu-build-20261130-233643-954867.service`（增量重编 `SystemUI`，日志：[`build.log`](file:///data/AuroraAOSP/logs/builds/aurora-uwu-build-20261130-233643-954867/build.log)，`SystemUI.apk` MD5 `e100afe7e408b52202101572fde42ee1`）。
   - **真机状态**：当前 `cerro`（`320243913409`）未连接（`adb devices -l` 与 `fastboot devices` 均为空），上述最终修复版 `SystemUI.apk` 尚未推机实测；待设备重新连接后仅推 `SystemUI.apk`（禁止热推 `Settings.apk`）并逐项实测桌面熄屏完整过渡、亮度平滑衰减、环境光自适应、超时回落与抬起亮屏。
