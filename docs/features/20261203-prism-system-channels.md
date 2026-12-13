# Prism 系统通道消费端（图标 / 音效 / 触感 / QS 头部 / UDFPS / Launcher）

2026-12-03

## 目的

`20261202-prism-engine-repair.md` §6 记下了明确的未完成边界：`system.icons.v1`、`system.qs_header.v1`、`system.udfps.v1`、`system.haptics.v1` 与系统 UI 音效只有协议和暂存层，AOSP/SystemUI 侧没有消费端。结果就是 `.prism` 包能解包、能广播，但系统 UI 外观并没有被主题驱动。`launcher_map.json` 与 UDFPS `animationFrames` 也在同一张未消费清单里。

本篇记录补齐这些消费端的实现、依赖的暂存契约、降级行为与验收状态。

## 源码落点

| 文件 | 通道 | 挂钩点 |
| --- | --- | --- |
| `packages/SystemUI/src/com/android/systemui/prism/PrismSystemTheme.kt` | 统一读取器 | 下面 SystemUI 侧四个文件共用；按 `generation.txt` 缓存，字段全部再 clamp |
| `packages/SystemUI/src/com/android/systemui/prism/PrismQsHeader.kt` | `qs_header` | `shade/ShadeHeaderController.kt`：`onInit` 建实例并 `attach()`，`onViewAttached` 与 `qsVisible` 各 `refresh()` |
| `packages/SystemUI/src/com/android/systemui/prism/PrismHaptics.kt` | `haptics` | `haptics/slider/SliderHapticFeedbackProvider.kt` 三处（边缘碰撞、离散刻度、连续拖动） |
| `packages/SystemUI/src/com/android/systemui/prism/PrismUdfpsIcon.kt` | `udfps` | `biometrics/UdfpsDrawable.kt` 的 `drawAffordance()`，`UdfpsFpDrawable.kt` 改调它 |
| `core/java/android/content/res/PrismIconRegistry.java` | `icons`（系统 drawable） | `core/java/android/content/res/ResourcesImpl.java` 的 `loadDrawable()` 开头 |
| `packages/apps/Launcher3/src/com/android/launcher3/icons/PrismLauncherIcons.kt` | `icons`（Launcher） | `LauncherIconProvider.java` 的 `getIconPackDrawable()`，在自定义图标之后、图标包之前 |
| `services/core/java/com/android/server/audio/PrismAudioEffects.java` | 系统 UI 音效 | `SoundEffectsHelper.loadSoundAssets()` 收尾调 `applyPrismOverrides()` |
| `services/core/java/com/android/server/audio/SoundEffectsHelper.java` | 音效热重载 | 构造函数注册 `THEME_CHANGED` 接收器 → `reloadSoundEffects()` |

图标这条绕不开 `ResourcesImpl`：AOSP 的 drawable 统一从这个出口加载，主题包不在 RRO/overlay 体系里，只能在出口拦截。`PrismIconRegistry` 刻意做成 `android.content.res` 包内可见，不新增公开 API，因此既不用 `@FlaggedApi`，也不会污染 system API 面（第一版写成 `public` 时直接被 `api-stubs-docs-non-updatable` 的 `UnflaggedApi` 拦下）。

Launcher 单独接一条，是因为它不吃 `ResourcesImpl` 那条路：桌面图标走 `LauncherIconProvider` 的“自定义图标 → 图标包 → 原生”链，主题包要在第二步之前插进去。这里复用了 Launcher 已有的 `withAdditionalValues` 状态键机制做缓存失效，没有自建缓存刷新。

## 暂存契约（消费端依赖，改桥接要同步）

```
/data/system/prism/
├── generation.txt          # 每次切换递增；消费端据此判脏、判活
├── safe_mode.flag          # 存在即全通道退出
└── active/                 # 原子替换（.active-N → active）
    ├── icons/system_map.json        # "<pkg>/<drawable>" -> 落地文件名
    ├── icons/launcher_map.json      # "<pkg>" -> 落地文件名
    ├── audio/effects.json           # "<prism 键>" -> 绝对路径
    ├── haptics.json                 # {"interactions": {key: [{primitive,scale,delayMs}]}}
    ├── qs_header/config.json        # {image, daylight{...}, heightDp, scrimAlpha, blurRadiusDp}
    └── udfps/config.json            # {icon, animationFrames[], frameDurationMs, sizeDp}
```

三个容易踩的点：

- `config.json` 里存的是包内相对路径（如 `res/foo.png`），落地文件只保留 basename，消费端一律取 basename 再校验文件存在。
- `generation.txt` 在 `/data/system/prism` 根，不在 `active/` 里；`isActive()` 判的是无 `safe_mode.flag` 且根上有 `generation.txt`。
- 桥接的 `copyResource()` 只保留 basename，所以 `launcher_map.json` 的值必须是文件名而不是路径；键是包名，不带 drawable 段。

SELinux 依赖既有的 `prism_theme_data_file` 标签与 `prism_theme.te` 给 `system_app`（SystemUI / Launcher）、`system_server`（AudioService）的读权限，本轮没有新增规则。

## 各通道行为

**图标（系统 drawable）**：`loadDrawable()` 先过 `PrismIconRegistry.isActive()`（一次 volatile 读），只有 `pkg/drawable` 在 map 里才解码；位图走 64 项 `LruCache`，`generation.txt` 按 2 s 节流复查；只吃位图，不解析 XML/vector，避免主题包夹带可执行路径。没有 `system_map.json` 时整条通道完全不激活，任何失败都返回 null 落回原生 drawable。

**图标（Launcher）**：`PrismLauncherIcons.iconFor(context, packageName, iconDpi)` 读 `launcher_map.json`，同样 2 s generation 节流，位图缓存 16 项（桌面图标尺寸大、条目少，不需要 64）。`safe_mode.flag` 存在即整体 disarmed，任何异常返回 null 让原生链路继续。缓存失效借 `getStateForApp()` 附加的 `prism-icons-<generation>` 状态键（关闭态是 `prism-icons-off`）：主题一换，状态键变化，Launcher 既有的增量刷新自然把图标重取一遍，不用改 `IconCache`。

**音效**：`SoundEffectsHelper` 解析完 `audio_assets.xml` 之后再应用覆盖（顺序要紧，否则会被 stock 覆盖）；`Resource` 增加 `mAbsolutePath`，`getResourceFilePath()` 优先返回暂存路径。当前覆盖 10 个 FX 键：`click`、`keypress_standard/space/return/delete/invalid`、`focus_navigation_up/down/left/right`。铃声、通知音、锁屏音这类非 effect 项不在 `SoundEffectsHelper` 范围，仍由桥接写 `Settings.Global`/`RingtoneManager` 那条路承担。

**音效热重载**：`SoundEffectsHelper` 构造函数里注册 `org.prismengine.action.THEME_CHANGED` 的接收器（`RECEIVER_EXPORTED`，5 s 节流），收到广播后 `reloadSoundEffects()` 往 `SfxWorker` 投 `MSG_RELOAD_EFFECTS`：先 `onUnloadSoundEffects()`，再清空 `mResources`、把 `mEffects` 填回 `EFFECT_NOT_IN_SOUND_POOL`，最后 `onLoadSoundEffects(null)` 重新解析并叠 Prism 覆盖。必须先清表是因为 `loadSoundAssets()` 有 `if (!mResources.isEmpty()) return` 的早退。这样换主题包不再需要重启 SystemUI 或 audioserver。

**触感**：`PrismHaptics.composition()` 先用 `areAllPrimitivesSupported()` 探测，硬件不支持就返回 null，调用方继续走原生 `VibrationEffect`；支持时用 `startComposition()` 把包内 primitive 序列按倍率合成一条。滑块接的是 `SLIDER` 键；`QS_TILE`、`BACK_GESTURE`、`UDFPS_SUCCESS`、`UDFPS_ERROR` 已定义但没有调用点。

**QS 头部**：在 `ShadeHeaderController` 的 `MotionLayout` 里、z 序底部插两层（`CENTER_CROP` 位图 + scrim），按 `HOUR_OF_DAY` 分 `morning(6-11)/afternoon(12-17)/evening(18-21)/night`，缺桶回退 `image`；解码前先读 bounds 定 `inSampleSize`（目标宽度 = 屏宽 × 2，上限 8），`blurRadiusDp > 0` 时挂 `RenderEffect` 模糊。无配置时两层 `GONE` 且不解码。

**UDFPS**：`UdfpsFpDrawable` 原来直画 `fingerprintDrawable`，改走 `drawAffordance()`：有主题图就画主题图（按 `sizeDp` 收紧且不超过原 bounds），否则画原生指纹图。`PrismUdfpsIcon` 现在是个多帧 drawable：优先解 `animationFrames`（上限 48 帧，按 `sizePx * 2` 算 `inSampleSize`），不足 2 帧回退到 `icon` 或首帧；`draw()` 按 `SystemClock.uptimeMillis()` 取帧、`Paint.alpha` 承接 `setAlpha`，动画期间在 `drawAffordance()` 里 `(callback as? View)?.postOnAnimation { invalidateSelf() }` 自驱动。静态场景（无 `animationFrames`）行为与上一版一致。

**UDFPS 的接线现状（重要）**：这套 drawable 链要靠 `UdfpsKeyguardView` 被 inflate 才会跑起来，而本树里没有任何 `UdfpsKeyguardViewController`，`udfps_keyguard_view.xml` 只被它自己的注释提到，因此这条链在 cerro 上是休眠的。更麻烦的是 R8 看不见“资源引用的 View”，第一版构建里 `UdfpsKeyguardView`/`UdfpsDrawable`/`UdfpsFpDrawable`/`PrismUdfpsIcon` 全被裁掉（dex 里查不到）。已在 `packages/SystemUI/proguard.flags` 加一条 `-keep class com.android.systemui.biometrics.UdfpsKeyguardView` （`UdfpsFpDrawable`、`PrismUdfpsIcon`、`PrismUdfpsProvider` 由它被动可达），重建后这四个类都在 dex 里。但要真正显示主题图，仍然要把 keyguard 侧的 UDFPS affordance 接起来，这属于另一项工作。

**读取器的节流**：`PrismSystemTheme.refreshIfNeeded()` 对 `generation.txt` 做 500 ms 轮询（滑块连续拖动时每条事件都会进来，不节流就是 60 Hz 文件读）。Java 侧 `PrismIconRegistry` 与 Kotlin 侧 `PrismLauncherIcons` 同理由 2 s 节流承担。

## 一个踩过的编译坑：R8 会删掉没接线的代码

音效接收器最初写进 `AudioService.watchPrismThemeChanges()`，但那次补丁在构造器锚点插入调用时报错退出，**调用点没落进文件**，方法成了私有死代码。javac 产物和 `combined/services.jar` 里都能 grep 到 `prismengine`，唯独产品 `services.jar` 的 dex 里没有。原因是 R8 的可达性裁剪把没人调用的方法连同常量一起删了。

排查花了很久（重删 intermediates、全量重建、核对 jarjar/combined/dex 各层），最终靠“在方法体里塞一个唯一探针字符串再看 dex”定位：探针只在被调用链到达时才会留下。结论有两条：

- 核对产物只认**产品 dex**（`out/target/product/cerro/system/framework/services.jar`），中间 jar 有代码不代表设备上有；
- 新能力必须挂在确定会被执行的路径上。接收器搬进 `SoundEffectsHelper` 构造函数后（它一定被 `AudioService` 构造时实例化），dex 里立刻出现 `org.prismengine.action.THEME_CHANGED` 与 `effects reloaded for staged theme change`，`AudioService` 的改动则全部回滚，不留死代码。

## 重放

```bash
python3 scripts/apply-uwu-prism-consumers.py apply    # 或 check --require-applied
```

补丁集在 `patches/uwu/prism-consumers/`，`series.json` 记两个项目：

| 项目 | revision | 补丁 |
| --- | --- | --- |
| `frameworks/base` | `e993ce8f` | `frameworks-base-prism-consumers.patch`（13 文件 / 974 行新增，含 SystemUI `proguard.flags` 的 keep 规则） |
| `packages/apps/Launcher3` | `4f1431e6` | `launcher3-prism-icons.patch`（2 文件 / 140 行新增） |

已挂进 `scripts/apply-uwu-prism-all.sh` 的 apply 与 check 两段，`check --require-applied` 两个项目均报 `applied`。补丁自带新文件的完整内容，不需要 vendor 真相源副本。

## 验证状态

- 编译：`uni -j10 SystemUI services Launcher3QuickStep` 通过（EXIT:0，日志 `/tmp/uni-prism-final3.log`）。产物逐个 dex 核对：

  | 产物 | 命中 |
  | --- | --- |
  | `out/target/product/cerro/system/framework/framework.jar` | `PrismIconRegistry` |
  | `out/target/product/cerro/system/framework/services.jar` `classes.dex` | `PrismAudioEffects`、`applyPrismOverrides`、`org.prismengine.action.THEME_CHANGED`、`effects reloaded for staged theme change` |
  | `out/target/product/cerro/system_ext/priv-app/SystemUI/SystemUI.apk` | `PrismQsHeader` / `PrismHaptics` / `PrismSystemTheme`（`classes2.dex`）；`UdfpsKeyguardView` / `UdfpsFpDrawable` / `PrismUdfpsIcon` / `PrismUdfpsProvider`（keep 后确认在 dex 内） |
  | `out/target/product/cerro/system_ext/priv-app/Launcher3QuickStep/Launcher3QuickStep.apk` `classes2.dex` | `PrismLauncherIcons` |

- 真机：**未验收**。本轮 cerro 无法接入，以下行为只有静态审计与编译证据，没有实机截图或日志。
- 待真机验收清单：
  1. 启用含 `system.icons.v1` 的包：目标图标被替换、切回原包后复原、置 `safe_mode.flag` 后全通道失效；
  2. 桌面图标：主题包给出 `launcher_map.json` 后桌面图标替换，切包后不重启 Launcher 即刷新，卸载主题后回到图标包/原生；
  3. QS 头部图四个时段桶取图正确、scrim/模糊生效、无此通道的包不改变头部布局；
  4. 滑块三种触感在支持 primitive 的机型生效、在不支持的机型回落原生；
  5. UDFPS 静态图标替换且尺寸与原生 affordance 对齐；带 `animationFrames` 的包是否真的动起来（见风险项）；
  6. UI 音效替换后 `click`/键盘音播放新音，删除暂存目录后回到 `/product/media/audio/ui`；
  7. 主题热切换后不重启 audioserver，音效立即换掉；连续快速切换时不出现音效丢失。

## 风险与遗留

- `ResourcesImpl.loadDrawable` 是全系统热点。非激活态只多一次 volatile 读；激活态每次 miss 一次 map 查找，命中才解码。真机仍需看首次上滑批量加载图标时的帧时间与 SystemUI 内存。
- **UDFPS 通道目前是休眠的**：`udfps_keyguard_view.xml` 定义了 `UdfpsKeyguardView`，但本树没有 `UdfpsKeyguardViewController` 去 inflate 它（dex 里也查不到这个控制器），所以 drawable 链不会被执行。代码本身已进 dex（靠新加的 keep 规则兜住 R8 的裁剪），但要在 cerro 上看到主题指纹图标，必须先接上 keyguard UDFPS affordance，再真机确认。cerro 现在走的是 `UdfpsControllerOverlay` + `udfps_touch_overlay.xml` 那条 HBM 覆盖层路径，那条路不画图标。
- 音效接收器是 `RECEIVER_EXPORTED` 且不带发送方校验，只靠 5 s 节流限流。任何应用都能触发一次重载（最坏结果是音频线程重复解析一轮效果表）。要收紧就得给桥接定义一个签名级权限，属于下一轮的事。
- `onReloadSoundEffects()` 在 `mSoundPoolLoader != null`（加载在飞）时先 unload 再清表，存在竞态窗口；连续快速切换主题时理论上有一次音效丢失。
- 触感只接了滑块；`qs_header` 的 daylight 分桶按固定小时段，未按日出日落或深色状态联动。
- `haptics.json` 的 `ringtoneWaveform`/`notificationWaveform` 仍是未消费字段。

## UDFPS 改叠层（2026-12-03 后续）

前文记录的“UDFPS drawable 休眠 + R8 keep 兜底”路线已作废：本树不存在 `UdfpsKeyguardViewController`，
`udfps_keyguard_view.xml` 没有任何控制器 inflate，旧 drawable 路径永远不会执行。

改为叠层：`keyguard/ui/view/layout/sections/PrismUdfpsSection`（KeyguardSection）在
`device_entry_icon_view` 容器里挂 `PrismUdfpsOverlayView`，位置/淡出/隐藏全部继承 AOSP 设备入口图标，
指纹按下/抬起通过 `UdfpsController.Callback` 驱动 `PrismUdfpsIcon` 的帧动画。
`isUdfpsSupported == false` 时不挂任何东西，避免把指纹图贴到无传感器的设备上。

R8 会把这套链整个裁掉（输入 jar 有类、产品 dex 全为 0），因此 `packages/SystemUI/proguard.flags`
保留 `PrismUdfpsSection` / `PrismUdfpsOverlayView` / `PrismUdfpsIcon` / `PrismUdfpsProvider` 四条 keep。
加 keep 后产品 dex 内四个类 + `UdfpsController$Callback` + `prism_udfps` tag + `onFingerDown` 均可见。
真机仍未验收。

## 2026-12-07 追加：作者侧全局图标导入

此前 `system/icons.json` 只能手工塞进包。现在 Prism Studio「主题 → 系统图标」支持直接导入一个 ZIP：

```text
system/<包名>/<drawable>.png|webp
launcher/<包名>.png|webp
icons.json   # 可选显式清单
```

`SystemIconSetImporter` 校验包名/资源名/PNG-WebP 魔数/大小上限并按 SHA-256 内容寻址，`PrismPack.withSystemIcons()` 写入文档与 `system.icons.v1` capability；`withoutSystemIcons()` 恢复原生。桥接与消费端仍是本篇记录的 `PrismIconRegistry` / `PrismLauncherIcons` 链路，不新增第二套机制。细节见 [20261207-prism-icon-font-and-system-icons.md](20261207-prism-icon-font-and-system-icons.md)。
