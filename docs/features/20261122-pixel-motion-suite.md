# PixelMotionSuite 原生移植

| 项 | 内容 |
|----|------|
| 状态 | 范围 1 Motion：**§6.1/§6.2 通过**（主机单测 + `Launcher3QuickStep` 编译）；**§6.3 真机未签** → 暂不进范围 2；范围 2–4 清单未写 |
| 日期 | 2026-11-22 |
| 开关 | `LAUNCHER_PIXEL_MOTION=1`（与 ColorOS 开合弹簧互斥）；另拟：`LAUNCHER_RECENTS_DOCK`、`AURORA_AOD_WALLPAPER`、`LAUNCHER_SPLASH_LAYERS` |
| 上游基线 | uwuAOSP 17.0.182；对照 `reference/upstreams/pixelmotionsuite` @ `a44acb2`（2.3.16） |
| 来源 | [PoweredBySaintDiana/PixelMotionSuite](https://github.com/PoweredBySaintDiana/PixelMotionSuite)（Apache-2.0；AOD 部分含 Cheese-nya/aod-wallpaper MIT） |
| 工作约定 | 每个范围：**先写完整功能清单 → 按清单移植 → 按清单验收无漏 → 再开下一范围** |

## 1. 用户能看到什么

原模块四块能力，拟全部改为 ROM 内源码补丁，不依赖 LSPosed：

| 能力 | 原开关 key | 用户可见效果 |
|------|------------|--------------|
| 桌面动效 | `motion_icon_transition` / `motion_workspace_dip` / `motion_page_recoil` | Android 10 风格开合曲线、回桌弹簧方向、桌面错落下沉、翻页回弹 |
| 启动页分层 | `motion_splash_layers` | 普通图标启动页用背景主色铺满、中央前景；专属启动图不变 |
| 多任务 Dock | `recents_overview_dock` / `recents_float_launch` 等 | Overview 独立应用栏；可选小窗启动；竖屏底栏 / 横屏右侧 |
| 全屏息屏壁纸 | AOD 相关 prefs | 系统 AOD 时继续显示壁纸；约十秒后黑屏；可选遮罩与亮度下限 |

边界：

- 原模块只认 `com.google.android.apps.nexuslauncher` versionCode **907** 与 API **37**。Aurora 目标为 **Launcher3 QuickStep**，不能照搬包名与匿名内部类钩子。
- 不得以整模块 APK / Xposed 作用域方式交付。
- 关闭开关后应恢复 uwu 默认动效与普通息屏，不残留服务或偏好副作用。

## 2. 为什么做成补丁

- LSPosed 钩子依赖 Pixel Launcher 私有字段、匿名类（如 `LauncherSwipeHandlerV2$3`）和 r8 映射名，无法在 Aurora 产品树稳定重放。
- 共用能力落在 `vendor/auroraos` / `vendor/plasmaos` 的可重放补丁与设置入口；设备无关逻辑不写死机型。
- AOD 壁纸与现有 Avium Alive AOD、场景壁纸并存时，用独立 Secure/设置键与互斥说明，避免互相覆盖默认行为。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 参考源码 | `reference/upstreams/pixelmotionsuite/`（`config/sources.json` → `pixelmotionsuite`） |
| Motion vendor | `vendor/auroraos/launcher3/pixelmotion/` + `patches/apply_pixel_motion.py` |
| apply | `scripts/apply-aurora-pixel-motion.sh`（已挂入 cerro/lunaris apply 链；需 `LAUNCHER_PIXEL_MOTION=1`） |

干净树重放 Motion：

```bash
bash scripts/apply-aurora-pixel-motion.sh
# 或经 apply-cerro-lunaris-build.sh / apply-all 链
```

## 4. AOSP 落点（对照）

| 原模块作用域 | Aurora 落点（相对 `source/`） | 备注 |
|--------------|-------------------------------|------|
| Pixel Launcher `Motion` | `packages/apps/Launcher3/quickstep/...`：`RectFSpringAnim`、`ScalingWorkspaceRevealAnim.kt`、`LauncherSwipeHandlerV2`、`QuickstepTransitionManager` | uwu 已有 `ScalingWorkspaceRevealAnim.kt`；缺 Pixel 907 匿名类时改为具名方法补丁 |
| `RecentsMotion` / Dock | `RecentsView`、`StateManager`、Overview 布局；可选 SystemUI 小窗桥 | 原 `NativeWindowBridge` 依赖外部 `dev.nativecomplements.module`，原生需改接现有小窗栈或先关 float |
| `HomeSplash` / `ShellSplash` / `LaunchOrigin` | Launcher `FloatingIconView` + SystemUI / WM 启动页 builder + `ActivityRecord`/`StartingWindowInfo` | 跨进程图层传递需签名级通路，不能再靠模块 IPC 权宜 |
| `AmbientAodModule` | `WallpaperManagerService.setInAmbientMode`、`DozeService` / `DozeMachine`、`ScrimState.AOD`、`DozeScreenBrightness` | 与 `AURORA_AVIUM_LOCKSCREEN` AOD 控制器需并列验收 |

不要改：

- 不引入 LSPosed / 预置模块 APK 作为正式路径。
- 不替换整棵 Pixel Launcher；不默认关掉 Avium 时钟，除非用户明确要求互斥。

## 5. 实现要点与互斥

- **与 ColorOS 开合弹簧**：`LAUNCHER_COLOROS_APP_TRANSITION_SPRING` 已默认开。Pixel A10 开合与 ColorOS 弹簧调参同一批 `RectFSpringAnim` / 打开时长，**必须互斥**；开启 Pixel 动效时 apply 应拒绝或自动关闭 ColorOS 弹簧。
- **与 Avium AOD**：Avium 管时钟/时段/摇一摇；本功能管「AOD 上是否保持壁纸 + 十秒黑屏」。设置文案需区分；亮度下限默认跟随原模块 0.025，可关。
- 偏好：用 `Settings.Secure` / Launcher misc prefs，避免 XSharedPreferences。
- 许可证：保留 Apache-2.0 与 aod-wallpaper MIT NOTICE；设置页不必搬 MDUI WebView，优先系统 Settings / FeatureSettings 原生控件。

分阶段（必须串行验收）：

1. **Motion** — 清单：[20261122-pixel-motion-suite-motion-checklist.md](20261122-pixel-motion-suite-motion-checklist.md)（已定稿）→ 移植 → 勾选验收 → 签署可进范围 2。
2. **Recents Dock** — 先写完整清单，再移植；Overview Dock UI + 应用顺序；小窗启动按清单单列。
3. **AOD wallpaper** — 先写完整清单；ambient 转发 + 超时 + 亮度/遮罩；与 Avium 并联验收。
4. **Splash layers** — 先写完整清单；Launcher 取层 + SystemUI/WM 绘制。

## 6. 上游更新后怎么做

1. `python3 scripts/fetch-reference-sources.py --only pixelmotionsuite`（或等价校验）核对上游 revision。
2. 对照 hook → 具名 API 映射表更新补丁锚点。
3. `bash scripts/apply-all.sh`；失败记入 `docs/TROUBLESHOOTING.md`。

已知易漂移点：Pixel 内部匿名类编号、`WallpaperRepositoryImpl$...map...` 一类 R8 名、Doze 状态机枚举、Launcher 907 vs uwu QuickStep 字段差。

## 7. 验证

参考侧（已具备，不代表 Aurora 已移植）：

- 上游自带 `python test/opening_content.py`、`home_fling.py`、`dock_edge.py`、`splash.py`、`port.py` 等（需其 Windows 工具链）。

Aurora 侧（实现后）：

- apply 后 MARKER / 关键文件存在；`LAUNCHER_PIXEL_MOTION=1` 与 ColorOS 弹簧互斥检测通过。
- 编译：`Launcher3QuickStep`；AOD 阶段另编 SystemUI / frameworks。
- 真机：桌面开合、斜抛回桌、Overview Dock、息屏壁纸十秒、关闭开关恢复默认；多机型分别记录。

当前：Motion **已编译**（`Launcher3QuickStep` / `uwu_cerro-cp2a-user`，2026-11-22）；**未真机验收、未宣称动效可用**；范围 2 未开始。

## 8. 搜索关键词

`PixelSuite`、`OpeningTiming`、`RectFSpringAnim`、`ScalingWorkspaceRevealAnim`、`RecentsDockHost`、`setInAmbientMode`、`AodTimeout`、`motion_icon_transition`、`LAUNCHER_PIXEL_MOTION`

## 9. 相关文档

- [ColorOS 开合弹簧](20261018-coloros-app-transition-spring.md)
- [Avium 锁屏 / AOD](20260928-avium-lockscreen-aod.md)
- [场景壁纸](20261005-aurora-scene-wallpaper.md)
- 开关总表：`docs/aurora-patch-toggles.md` / `docs/plasma-patch-toggles.md`（待接线）
