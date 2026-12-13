# 交接文档：PrismEngine / A17 锁屏 / Penguin ClockStyle

> 日期：2026-12-03
> 交接原因：cerro 上热推 SystemUI 后触发崩溃循环并导致设备过热，用户要求停止并交接。
> **下一位接手者请先读“安全与设备状态”，不要先构建、不要先推包。**

## 1. 立即要做的事（安全优先）

1. **不要再给 cerro 热推 SystemUI.apk，也不要在崩溃循环中反复重启。**
2. 先确认手机温度/电量/是否已进入 fastbootd；让设备冷却。
3. 如果设备还在 SystemUI 崩溃循环：
   - 优先进入 fastbootd 或 recovery；
   - 用已知可用的 `system_ext` 镜像/完整 OTA 恢复，或恢复备份的 SystemUI；
   - 不要尝试用 `am force-stop` 停止 SystemUI（无效），也不要在锁屏崩溃时反复按电源键。
4. 已知可用的原机 SystemUI 备份已保存在宿主机：
   - `/data/AuroraAOSP/.handoff/cerro-systemui-backup-20261202/SystemUI.apk`
   - 同目录 `SystemUI.odex`、`SystemUI.vdex`
5. 恢复后先把 Secure 设置归零，避免再次进入坏表盘：
   ```bash
   adb shell settings put secure lock_screen_custom_clock_style 0
   ```
   这一步只能在系统已稳定启动、adb 可用时做。

## 2. 本次事故结论（必须知道）

最后一次真机测试：

- 推送了 `SystemUI.apk`（2026-12-02 23:13 构建，包含 Scene + ClockStyle host）；
- 清掉 `/system_ext/priv-app/SystemUI/oat` 后重启；
- 设置 `lock_screen_custom_clock_style=43`；
- SystemUI 在 `ClockStyle.onFinishInflate -> updateClockView` 崩溃，反复重启：

```text
java.lang.ClassNotFoundException:
com.android.systemui.weather.WeatherImageView
  at com.android.systemui.clocks.ClockStyle.updateClockView
```

原因：Penguin 的 `keyguard_sparkCircle.xml` 等布局引用了 `com.android.systemui.weather.WeatherImageView`，但我只搬了 ClockStyle 与布局，没搬天气类和 `OmniJawsClient`。

已经做了但**还没有构建、没有推入设备**的修复：

- 新增 inert 的 `WeatherImageView` / `WeatherTextView`：
  `source/frameworks/base/packages/SystemUI/src/com/android/systemui/weather/WeatherViews.kt`
- 给 `ClockStyle.updateClockView` 加 try/catch，inflate 失败时隐藏自身而不是让 SystemUI 崩：
  `.../clocks/ClockStyle.kt`
- 对应 truth：`vendor/auroraos/penguin-lockscreen/systemui/weather/WeatherViews.kt`

最后一次构建 `SystemUI` 在加完上述修复后被用户要求停止，`/tmp/uni-clock-weather.log` 是中断状态，**没有完成**。不要拿现有 out 目录里的 APK 当“已修复版本”。

## 3. 项目目标

以 uwuAOSP 17 为基线：

- PrismEngine 可启动、可发布、可应用、可回退，系统字体/壁纸/音效与宿主覆盖补全；
- 锁屏改用 PenguinOS celerity / RisingOS seventeen 的 A17 现成实现（时钟库、天气/QuickLook、深度壁纸、液态玻璃）；
- 所有能力通过 Prism `.prism` 包里的 `system.lockscreen` 等声明式文档接入并可回退；
- 以可重放源码/脚本和实际构建结果交付，未真机验收项如实标注。

Goal 当前已暂停，不要擅自恢复自动 continuation。

## 4. 已完成且可复用的部分

### 4.1 PrismEngine

- `PackIo` 的 `JsonObject -> toString()` 修复；
- `PrismThemePublication` 进程缓存/大小+mtime/错误处理；
- `PrismArchetype.Render` 默认参数移除，R8 keep；
- `system.lockscreen.v1` 文档、校验、bridge staging；
- Studio 主题包校验、导出、应用/回退；
- 主题包：
  - `vendor/auroraos/prism-studio/prism-studio/themes/md3-expressive/`
  - `vendor/auroraos/prism-studio/prism-studio/themes/win10-metro/`
  - 两者都有 `system/lockscreen.json`，包含 widgets 与 `clock.seedColor/style`；
- `AuroraPrismStudio` 多次构建成功，测试机切换主题通过。

关键文档：

- `docs/features/20261202-prism-engine-repair.md`
- `docs/features/20261202-prism-lockscreen-theme.md`
- `docs/features/20261202-axion-lockscreen-port.md`
- `docs/features/20261203-upstream-a17-lockscreen-audit.md`

### 4.2 锁屏小组件（Axion host，已接入 Prism）

- `KeyguardWidgetHostController` / `KeyguardWidgetConfigActivity` / `KeyguardWidgetViewSection`；
- `system.lockscreen.json` 的 `widgets` 控制列/行/间距/圆角/对齐；
- `PrismLockScreenConfig` 读取；
- SystemUI 构建通过过一次，**没有在 cerro 上完整验收 widget 添加/重启恢复**。

### 4.3 Penguin ClockStyle（资源/类已搬，Scene host 已写）

- 源码/资源 truth：`vendor/auroraos/penguin-lockscreen/`
  - `systemui/clocks/ClockStyle.kt`
  - `systemui/clocks/TallStackClock.kt`
  - `systemui/clocks/PenguinClockKeys.kt`
  - `systemui/clocks/UserProfileUtils.java`
  - `systemui/media/MediaSessionManager.kt`
  - `systemui/util/WeakListenerManager.kt`
  - `systemui/weather/WeatherViews.kt`（inert 占位，最新未构建）
  - `systemui/keyguard/.../KeyguardClockStyleSection.kt`
  - `res-keyguard-clock/`：95 个 layout、字体、drawable、raw、`raw/keep.xml`
- 构建接线脚本：`scripts/apply-uwu-penguin-clock.py`
- Scene 接入补丁：
  - `patches/uwu/penguin-clock/scene-clock-host.patch`
  - 修改 `compose/features/.../ClockRegionElementProvider.kt`
  - 当 `lock_screen_custom_clock_style != 0` 时，用 `AndroidView` 承载 `ClockStyle` 替换 AOSP LargeClock element。

**已验证**：

- `SystemUI` 在加 Scene host 后构建成功（23:13 / 23:16 两次）。
- APK 内已确认 84 个 `keyguard_clock_*` layout、字体、`ClockStyle`/`KeyguardClockStyleSection` class。
- 设备能启动；但 style 43 因缺天气类崩溃。

**未验证**：

- Scene host 的实际视觉效果（因为崩溃）；
- 所有 94 个 layout 的 inflate 完整性（很多引用天气/自定义 view，必须做离线 inflate 全量测试）；
- 主题切换热更新（`ClockStyle` 的添加/移除需要重建，不应假设实时生效）。

### 4.4 Prism 时钟设置

- `PrismLockScreenConfig` 解析 `clock.clockId` / `seedColor` / `style`；
- `PrismClockThemeStartable` 写 `lock_screen_custom_clock_style` / `lock_screen_custom_clock_face`，并保存/恢复原值；
- 主题包中：
  - MD3: `style: 0`
  - Metro: `style: 93`
- 这是当前最容易回退的路径：style 0 即 AOSP。

## 5. 关键文件索引

### 源码（已在 `source/` 树）

```text
source/frameworks/base/packages/SystemUI/compose/features/src/com/android/systemui/keyguard/ui/composable/elements/ClockRegionElementProvider.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/ClockStyle.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/TallStackClock.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/PenguinClockKeys.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/clocks/UserProfileUtils.java
source/frameworks/base/packages/SystemUI/src/com/android/systemui/media/MediaSessionManager.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/util/WeakListenerManager.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/weather/WeatherViews.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/keyguard/ui/view/layout/sections/KeyguardClockStyleSection.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/lockscreen/PrismLockScreenConfig.kt
source/frameworks/base/packages/SystemUI/src/com/android/systemui/lockscreen/PrismClockThemeStartable.kt
source/frameworks/base/packages/SystemUI/res-keyguard-clock/
```

### 补丁/脚本

```text
scripts/apply-uwu-penguin-clock.py
patches/uwu/penguin-clock/scene-clock-host.patch
scripts/apply-uwu-aurora-features.sh
scripts/apply-uwu-prism-all.sh
scripts/apply-uwu-axion-lockscreen.py
```

### 设备备份

```text
/data/AuroraAOSP/.handoff/cerro-systemui-backup-20261202/
```

## 6. 构建与调试注意事项

```bash
cd /data/AuroraAOSP/source
source build/envsetup.sh
lunch uwu_cerro-cp2a-userdebug
./build/soong/bin/uni -j10 SystemUI
```

但在此之前：

1. 先确认设备安全、冷却、可恢复；
2. 不要在设备热的时候跑 25-40 分钟全量 host 构建；
3. 不要并发跑两个 `uni`；
4. Soong graph 重生成可能很久，`out/soong/.siso_lock` 出现 `pid=1` 时，只有确认没有任何 `uni/soong_ui/siso/runa` 进程后才能删；
5. 热推 SystemUI 前必须有可用备份和 fastbootd/OTA 回退方案；
6. **禁止**在锁屏崩溃循环里反复重启或长时间亮屏测试。

## 7. 下一步建议（按安全顺序）

1. **恢复设备**：回到已知可用的 `system_ext`，设置 `clock_style=0`，确认系统稳定、温度正常。
2. **离线验证所有 ClockStyle layout**：写一个 host/Robolectric 测试，逐个 inflate 95 个 layout，找出所有缺类/缺资源，不要再用真机当第一道测试。
3. 补齐天气依赖（`WeatherImageView/WeatherTextView` 现在只是 inert 占位）：
   - 正式方案：移植 Penguin `WeatherViewController` + `OmniJawsClient` + 天气 provider；
   - 临时方案：保持 inert，但必须保证所有 layout 可 inflate。
4. 构建 SystemUI，只做 **cold boot + style 0** 验证；稳定后再试 style 43，且先用 `adb shell settings put`，不要热推。
5. 通过后补 Settings 的时钟选择页（当前只有 Prism `clock.style`，没有 UI picker）。
6. 再评估天气、深度壁纸、QuickLook。

## 8. 已知坑与教训

- `SystemUI` 热推后如果崩溃，`pkill`/`am force-stop` 不一定有效；`su -c kill <pid>` 可能有效，但崩溃会立刻重启。
- `SystemUI` 开启 `shrink_resources`，新增资源必须加 `res-keyguard-clock/raw/keep.xml`，否则 APK 里没有 layout/font。
- `ClockStyle` 的 `TunerService` 在部分路径不会及时给出自定义 Secure key，已在 `onFinishInflate` 直接读 setting 修复。
- Penguin 的 clock layout 大量引用 `com.android.systemui.weather.*`；只复制 layout 不够。
- 之前用 `system_container_root_composable`/`ComposeView` 确认 cerro 是 A17 Scene 锁屏，legacy `KeyguardClockStyleSection` 不会被调用；Scene host 是正确方向，但尚未通过真机验证。
- 该设备是 KSU root；`/system_ext` remount 用：
  ```bash
  adb root
  adb shell mount -o rw,remount /dev/block/dm-4 /system_ext
  ```
  重启后会回到 ro，必须重新 remount。
- 没有 git commit；不要擅自提交或覆盖用户已有未提交改动。

## 9. 交接结论

**不要直接继续“推包测试”。** 当前最高优先级是设备恢复和热保护。  
ClockStyle 的资源/类/Scene host 已具备，但最新修复未构建、未验证；cerro 上次运行的是会崩溃的 23:13 APK。

接手者应先读：

1. 本文件；
2. `docs/features/20261203-upstream-a17-lockscreen-audit.md`；
3. `docs/TROUBLESHOOTING.md`；
4. `scripts/apply-uwu-penguin-clock.py` 与对应 truth。

如果设备恢复后要验证，先 style 0，确认稳定，再做单次 style 测试；不要再次长时间停留在崩溃循环。

## 续做记录：Prism 系统通道消费端（2026-12-03 下午）

交接文档第 7 节的顺序已走完，另把 `20261202-prism-engine-repair.md` §6 的未完成边界补齐：

- `system.icons.v1` → `PrismIconRegistry`（`android.content.res` 包内）+ `ResourcesImpl.loadDrawable` 拦截；
- 系统 UI 音效 → `PrismAudioEffects` + `SoundEffectsHelper.applyPrismOverrides()`（10 个 FX 键）；
- `system.haptics.v1` → `PrismHaptics`，接在滑块三处触感；
- `system.qs_header.v1` → `PrismQsHeader`，挂在 `ShadeHeaderController`；
- `system.udfps.v1` → `PrismUdfpsIcon` + `UdfpsDrawable.drawAffordance()`（仅静态图标）。

编译已验证：`uni -j10 SystemUI services` 两次均 EXIT:0，三个产物 dex 里都能解出对应类。
真机**没有**验收（cerro 本轮不可接），验收清单在 `docs/features/20261203-prism-system-channels.md`。

重放入口：`scripts/apply-uwu-prism-consumers.py apply|check`，补丁集 `patches/uwu/prism-consumers/`，
已挂进 `scripts/apply-uwu-prism-all.sh`。

下一步建议：设备可用后按文档验收清单逐项跑；再决定要不要给 `AudioService` 加主题切换热重载、
给 Launcher 侧消费 `launcher_map.json`。

## Prism 消费端补齐（续做）

2026-12-03 晚完成三块遗留，均在 `source` 树内并编译通过（`uni -j10 SystemUI services Launcher3QuickStep` EXIT:0）：

- Launcher 图标通道：`packages/apps/Launcher3/src/com/android/launcher3/icons/PrismLauncherIcons.kt` 读 `active/icons/launcher_map.json`，挂钩 `LauncherIconProvider.getIconPackDrawable()`，缓存失效借 `getStateForApp()` 的 `prism-icons-<gen>` 状态键。
- UDFPS 多帧动画：`PrismUdfpsIcon.kt` 重写为多帧 drawable（`animationFrames`、`frameDurationMs`），`UdfpsDrawable.drawAffordance()` 动画期间用 `postOnAnimation` 自驱动。
- 音效热重载：接收器放在 `SoundEffectsHelper` 构造函数里监听 `org.prismengine.action.THEME_CHANGED`（5 s 节流），`MSG_RELOAD_EFFECTS` 先 unload 再清表后重解析；`AudioService` 侧的改动已全部回滚。

一个必须记住的教训：**中间 jar 有代码不代表设备上有**。原先接收器接在 `AudioService.watchPrismThemeChanges()` 但构造器调用点没落进文件，R8 的裁剪把它连同常量一起删了，`combined/services.jar` 能 grep 到、产品 `services.jar` dex 里没有。核对一律以 `out/target/product/cerro/system/framework/services.jar` 的 dex 为准，新能力要挂在确定会被执行的路径上。

重放资产已更新：`patches/uwu/prism-consumers/` 现在含 `frameworks/base`（`e993ce8f`）与 `packages/apps/Launcher3`（`4f1431e6`）两个项目，`check --require-applied` 均通过。

仍未做：cerro 不可接入，全部通道零真机验收。UDFPS 这条链在本树是休眠的——`udfps_keyguard_view.xml` 没有控制器去 inflate，（`UdfpsKeyguardViewController` 在源码里不存在），代码靠 `packages/SystemUI/proguard.flags` 新增的 `-keep class com.android.systemui.biometrics.UdfpsKeyguardView` 才没被 R8 裁掉；要看到主题指纹图标得先接 keyguard 侧 affordance。
