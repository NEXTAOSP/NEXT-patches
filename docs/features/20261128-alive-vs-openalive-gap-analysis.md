# Aurora Alive 与 OpenAlive 对照差距清单

对照对象：`reference/upstreams/openalive`（OpenAlive 0.4.41-preview，ColorOS + Root/LSPosed 形态）与 AuroraAOSP 当前的 Alive 实现（`ImageWallpaper` 内置 27 款效果、`AuroraAliveSystemBridge`、`AuroraOpenAlive` 系统应用、`AuroraAliveXiaomi` 预置场景、`vendor/auroraos/openalive-overrides`、独立设置页）。

证据等级：**[实测]** 真机或构建产物上直接确认；**[代码]** 读源码得出；**[推测]** 尚未验证，修复前需先确认。

---

## 0. 交付链路问题（最先处理）

| # | 问题 | 证据 | 影响 |
|---|------|------|------|
| 0.1 | **上次刷入的是旧镜像** | **[实测]** 刷机后设备 `ro.build.date = Thu Nov 26 09:55 AWST`；`pm list packages` 没有 `org.aliveclean`；`/system_ext/etc/aurora-alive` 不存在。镜像时间戳：`system.img` / `system_ext.img` 为 11-27 23:42，而 `AuroraOpenAlive.apk` 为 11-28 11:44。 | 增量构建只指定了模块（`AuroraAliveXiaomi AuroraOpenAlive SystemUI Settings services`），**没有重新打包 `systemimage` / `system_extimage`**。上一轮「已刷入」的并不是含新 Alive 的版本，设备上看到的行为是旧代码。 |
| 0.2 | 构建目标缺少镜像目标 | **[代码]** `start-uwu-build.py` 的目标列表由调用者给出 | 以后 Alive 相关构建应追加 `systemimage system_extimage`，并在刷机前校验镜像时间晚于 APK。 |
| 0.3 | 设备当前槽位 `_b`，刷机命令写 `system_b` | **[实测]** `ro.boot.slot_suffix=_b` | 目前一致；刷机脚本最好先读取槽位再校验，避免写错槽。 |

> 因 0.1，下文凡是「真机现象」都需在新镜像上复测后再确认；此前真机上看到的小米壁纸变形等现象也可能是旧代码造成。

---

## 1. 壁纸效果覆盖

### 1.1 魅族 Alive / Flyme 系

OpenAlive 能力（**[代码]**）：启航、留光（独立相框照片与取景/角度）、星月、轻启、山脉、银河，可自选照片并按整屏比例裁切；魅族动态壁纸（大漠/极光/远海渐变、园蓝/梅洛/金杏/青提、浪流/深潜/涟漪视频、气泡、Cosmic/Phoenix 3D）；Stereo V4/V5/V6 三维深度壁纸。渲染走原版素材 + `libalive_clean.so`（Rust/GLES3：`renderer.rs`、`blur.rs`、`frame_rear.rs`、`scene.frag/vert`）+ 各 `*Renderer.java`（`CosmicRenderer`、`GradientRenderer`、`StereoRenderer`、`TextureMotion`、`BubbleRenderer`、`FlymeVideoRenderer`、`WallpaperRenderer`）。

Aurora 现状：
- 设置页「Alive 壁纸效果」的 1–20 款由 SystemUI 内的 `AuroraAliveRenderer`（Canvas，约 675 行）与 `AuroraAliveDepthRenderer`（约 194 行）实现，是**对静态壁纸的自研近似效果**，不是 OpenAlive 的原版渲染管线。**[代码]**
- 这些款式与 OpenAlive 的同名款式在名称上对应，但没有 3 状态（息屏/锁屏/桌面）原版素材、原版视频、原版着色器、深度图两阶段视差、色盘样条与深色模式、横屏裁切。**[代码]**
- 真正使用原版渲染的只有通过 `AuroraOpenAlive`（`org.aliveclean.CleanWallpaper`）应用的壁纸，以及设置页里的 21–26（小米，走 `AuroraAliveXiaomi` 场景）。**[代码]**

缺口：
1. 设置页的 1–20 与 OpenAlive 原版效果并存且名称重复，用户难以区分哪一个是原版；需决定是用 OpenAlive 原版取代内置近似效果，还是明确标注。
2. 内置近似效果缺：自选照片并裁切、留光独立相框、3 状态联动、色盘/样条、视频类（浪流/深潜/涟漪）、Cosmic/Phoenix、Stereo 的双阶段视差和空洞修复保真度。**[代码]**
3. 内置效果的灵敏度/息屏动态效果只有一组全局设置，OpenAlive 对 V4–V6、Vivo 液态等是按款式提供的滑条。**[代码]**

### 1.2 Vivo Alive 系

OpenAlive（**[代码]**）：液态（四种）、趣味光栅、闪卡，复用 Vivo 原版引擎（`libpag.so`、`libffavc.so`、Vivo runtime）；离线 AI 主体抠图（U2NetP / `libonnxruntime`）；涂抹编辑、擦除、撤销、画笔；封面+两张光栅图片/视频任意搭配；传感器灵敏度；息屏缩放与息屏保持动态。

Aurora：由 `AuroraOpenAlive` 打包提供，入口在设置页「Vivo Alive 壁纸库」。设置页内置的「液态/光栅/闪卡」是 1.1 所述的近似效果，**不使用 Vivo 引擎**。**[代码]**

缺口 / 待核实：
1. `VivoEngineRuntime` 在 override 中被改写（145 行），需确认 Vivo 原版 runtime 在 AOSP 上能加载、`libpag`/`libffavc` 无 SELinux 或 ABI 问题。**[推测]**
2. 内置近似的液态/光栅/闪卡与 Vivo 引擎并存，同 1.1。

### 1.3 小米超级壁纸

OpenAlive（**[代码]**）：月球、雪山、几何、土星环、地球、火星，原版列表/预览/渲染器；地球/月球/火星各 5 个落地点；桌面翻页联动；原版 AOD 时钟与电量显示；桌面幅度/跟手度（−100…+100）。

Aurora 现状与差距：
1. 桌面翻页联动：此前与 OpenAlive 一致（把页偏移传给场景），用户要求改为**不随翻页平移**。已改为固定 `offset=50`，但这与 OpenAlive 的「桌面翻页联动」及「桌面幅度/跟手度」设置冲突：设置页「小米桌面动效」条目目前调整的参数在固定偏移下不再有视觉效果。需决定：幅度设为 −100 作为「静止」，还是移除/隐藏该项。**[代码]**
2. 小米壁纸的落地点：设置页提供 `aurora_alive_xiaomi_landing_site`，但 OpenAlive 的落地点是**按款式各自保存**（`<family>.land`）。内置设置是否全局共用一个值、不同款式落地点数量不同（地球/月球/火星 5 个，其他可能 1 个），**需确认越界/回退处理**。**[推测]**
3. `XiaomiPlayer`、`XiaomiPreviewActivity`、`XiaomiApply`、`XiaomiPacks` 均有 override（共约 550 行），与上游差异需逐项审计，特别是 `setFixedSize` 对 `SceneSurface` 抛 `UnsupportedOperationException` 的处理。**[代码]**
4. 原版 AOD 时钟与电量显示：桥接里有时钟托管与 `CLOCK_RUNTIME_URI`，但需真机验证六款 AOD 时钟与电量图标。**[推测]**
5. 六款场景 APK 与 46 个 `.so` 预置在 `/system_ext/etc/aurora-alive/...`，当前设备因 0.1 未带上，需复测。**[实测：缺失]**

---

## 2. 息屏显示（AOD）

| # | OpenAlive 能力 | Aurora 现状 |
|---|---------------|-------------|
| 2.1 | 息屏时壁纸继续显示并与锁屏/桌面三段衔接 | 内置 `ImageWallpaper` 在 `DOZE` 下被判不可见，**[实测]** 日志为 `onVisibilityChanged(false)`，截屏只有时钟；已新增 `supportsAmbientVisibility()` 钩子修复，**待新镜像验证**。 |
| 2.2 | 息屏时钟：魅族流光、小米超级壁纸息屏时钟、Vivo 时钟 | 桥接中有 `reconcileAodClock`/`tickAodClock`，**[代码]**只见魅族与小米相关路径，Vivo/HyperOS 息屏时钟是否接入需核实。**[推测]** |
| 2.3 | 通知光效：息屏短暂亮屏、系统光效、Flyme 圆圈与双侧光带、圆圈预设/自定义颜色 | 桥接有 `onNotificationPosted`/`triggerDozePulse`/`showFlymeNotificationLight`；配置页只能通过 OpenAlive 的 `NotificationSettingsActivity` 进入，且设置保存在 OpenAlive 私有存储，SystemUI 是否实时读取需核实。**[推测]** |
| 2.4 | 指纹解锁衔接（`ColorOsFingerprintAod`、`ColorOsUnlockHandoff` 353 行、`ColorOsOccludedTransition`）：黑屏/AOD 指纹解锁动画与壁纸衔接，避免大钟回闪 | 桥接只处理 `onBiometricAuthenticated` 与 `unlockedByWakeAndUnlock`，**没有等价的动画衔接实现**。**[代码]** |
| 2.5 | 音乐/歌词沉浸背景（`ColorOsImmersiveBackdrop`、`ContinuousAodPolicy`、`music-aod-performance`）：官方音乐背景覆盖时暂停底层绘制与传感器 | 桥接中无对应实现。**[代码]** |
| 2.6 | 通知可用高度协议（`ColorOsClockTracker`、`ColorOsWidgetBounds`、`NativeClock*Bounds`）：大钟/小钟随通知占用空间缩放 | AOSP 锁屏时钟布局不同，桥接无等价逻辑，OpenAlive 时钟在 AOSP 上的大小切换稳定性未知。**[推测]** |
| 2.7 | AOD 窗口压暗：`BlurUtils`、`SceneTransitionBlurViewModel`、`LightRevealScrimInteractor` 的已有补丁 | 已去除双重压暗/窗口模糊，需新镜像验证画面亮度与清晰度。**[推测]** |
| 2.8 | 息屏保持动态效果 | 开关已迁入设置页，仅控制内置效果；对 Xiaomi/Vivo/Flyme 原版壁纸是否同样生效需核实。**[推测]** |

---

## 3. 锁屏时钟与桌面衔接

1. OpenAlive 向 ColorOS 系统锁屏编辑器注入魅族、澎湃（HyperOS）、Vivo 时钟并可调字体/颜色/效果（`Native*Clock*`、`NativeClockProvider`、`NativeClockWidgetBridge`、`NativeClockInflater`、`ThemeLinks` 等），**[代码]**。AOSP 的锁屏时钟选择是另一套体系（Lockscreen Customization/ClockRegistry），当前未见桥接把这些时钟注册为可选锁屏时钟。**[代码]** 这是与 OpenAlive 差距最大的一块，设置页也没有对应入口。
2. 「桌面保持锁屏效果」「解锁缩放」「Stereo 桌面保持」等依赖桌面（Launcher）状态，桥接仅发送 `mode 0/1/2` 场景，细节（解锁缩放曲线、桌面保持开关）需核实。**[推测]**
3. 「桌面翻页联动」参见 1.3.1。

---

## 4. 设置项覆盖（OpenAlive 全部设置减去厂商 Hook/激活项）

| OpenAlive 设置 | 位置 | Aurora 设置页现状 |
|----------------|------|------------------|
| 通知光效：模式（0–4）、时长、颜色（蓝/红/金）、圆圈颜色 | `NotificationSettingsActivity`，存 `notification_options` | 仅入口，不能在设置页内直接配置。 |
| 小米桌面：幅度、跟手度 | `XiaomiDesktopSettingsActivity`，存 `xiaomi` 偏好 | 仅入口；与翻页不平移冲突，见 1.3.1。 |
| 小米落地点（各款式） | `XiaomiLibraryActivity` 预览页 | 设置页另有一个全局落地点，见 1.3.2。 |
| Vivo：灵敏度、息屏缩放、息屏动态、素材/涂抹 | `VivoEditorActivity` | 仅库入口。 |
| 3D 壁纸 V4–V6 灵敏度（−50…+50） | 编辑器 | 设置页有全局灵敏度，仅作用于内置效果。 |
| Flyme 相框裁切、时钟编辑、息屏时钟样式 | `MainActivity`/`FrameCropActivity`/`NativeClockEditor` | 仅入口。 |
| 壁纸编辑草稿/应用状态（`SceneOptions`） | OpenAlive 私有 | 无。 |

上述 Provider（`XiaomiState`、`SceneProvider`、`NativeClockStatusProvider`）均仅同 UID 可调（`XiaomiState` 明确 `Same UID required`，`exported=false`），**因此 Settings 无法直接读写**。若要把这些做成设置页内的原生项，需要新增系统级、有权限保护的共享存储（例如 `Settings.Secure` 键或带签名权限的 Provider），并让 OpenAlive 与 SystemUI 同时读取。

---

## 5. Hook 能力在 AOSP 的等价替代

OpenAlive 的 Xposed 入口（`CleanHooks`、`ModuleActivationHook`、`ColorOsBridge` 约 408 行、`ColorOsAodClock`、`ColorOsNotificationEffects`、`ColorOsFingerprintAod` 等）在 AOSP 由 `AuroraAliveSystemBridge`（约 800 行）直接实现。对照：

| OpenAlive Hook 功能 | AOSP 替代 | 状态 |
|--------------------|-----------|------|
| 屏幕状态/解锁/AOD 场景下发（`SmoothTransitionController`） | `KeyguardStateController`/`StatusBarStateController`/`KeyguardUpdateMonitor` 回调 | 已实现，**[代码]** |
| 窗口透明（`shouldWindowBeTransparent`） | 去除 AOD 窗口模糊与黑幕补丁 | 已实现，待验证 |
| 全景 AOD 衔接（`PanoramicAodAppearAnimRunner`） | 无 | 缺失 |
| 指纹解锁动画（`startWakeAndUnlock`、`surfaceBehindEntryAnimatorStartInit`） | 仅监听事件 | 缺失 |
| AOD 时钟托管 | `reconcileAodClock` | 部分 |
| 通知光效 | `onNotificationPosted` 等 | 已实现，待验证 |
| 模块激活状态（Root / LSPosed 双绿点） | `HomeActivationStatus` override 改为系统桥接状态 | 已替换 |
| 电源省电/超级省电状态检查 | 无 | 缺失（影响 AOD 是否允许） |

---

## 6. 其他已知问题

1. 设置页「息屏显示壁纸」开关仅在「息屏显示」开启时可用，且默认视为 1；**[代码]**与 `doze_always_on_wallpaper_enabled` 的真机值（此前为 `null`）交互需验证。
2. 内置效果与 OpenAlive 壁纸服务并存时，`AuroraAliveWallpaperPreferenceController` 会在选择内置效果时把已应用的 OpenAlive 壁纸重置为默认壁纸，这会**悄悄覆盖用户已设置的 OpenAlive 壁纸**。**[代码]** 需改为提示或并存。
3. `WallpaperInfo.supportsAmbientMode()` 对包名 `org.aliveclean` 做了硬编码放行（`WallpaperInfo.java`）；应改为由 OpenAlive 的 `wallpaper.xml` 声明 `supportsAmbientMode`。**[代码]**
4. SELinux：此前真机需要手动宽容才能显示小米壁纸，预置 `.so` 已改标 `system_file`，**尚未在 Enforcing 下真机验证**。**[推测]**
5. 测试：`test-uwu-alive-wallpaper.py` 的 javac 类型检查使用旧 framework jar，新增 `WallpaperService.supportsAmbientVisibility()` 后在 framework 重编前会报错；测试应改为使用新编的 framework 或跳过该检查。**[实测]**
6. 多机型：目前只有 `cerro`（NX721J）一台；`config_dozeSupportsAodWallpaper` 等覆盖项只在 nubia sm8650 通用 RRO 里设置。

---

## 7. 建议修复顺序

1. 修复构建/刷机链路（0.1–0.2），重新打包镜像并刷入，复测此前全部现象。
2. 复测 AOD 壁纸、翻页不平移、新设置页，确认 Xiaomi 预置库已就位。
3. 决定内置 1–20 近似效果的去留，统一以 OpenAlive 原版为准（1.1）。
4. 补指纹解锁衔接、全景 AOD 衔接、音乐/沉浸背景暂停（2.4、2.5、5）。
5. 锁屏时钟接入（3.1）与通知可用高度（2.6）。
6. 设置项共享存储（第 4 节）：把通知光效、桌面动效、落地点等改为设置页内原生项。
7. 清理 `org.aliveclean` 硬编码与会覆盖用户壁纸的行为（6.2、6.3）。

> 本文只记录差距与证据，未修改功能代码。各项修复前需先按对应证据等级复核。
</Content>
<parameter name="Overwrite">false