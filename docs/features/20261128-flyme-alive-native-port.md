# Flyme Alive 原版研究与 Aurora 原生实现

目标是在 Aurora 的系统壁纸入口选择照片或动态壁纸，由系统协调熄屏显示（AOD）、锁屏和桌面的壁纸转场。以 Flyme 的状态、壁纸引擎和显示电源分工为基准。启航、留光、景深等效果按各自的渲染需求实现，可参考 OpenAlive 的效果实现和测试。

## 研究样本与证据范围

- 样本为用户提供的 `~/Downloads/LonelyFool_NX721J_Flyme12.6.0.0A_16_20261031.zip`。它是适配 NX721J 的移植包。其 `system/build.prop` 显示 Flyme 12.6.0.0A、Android 16，系统指纹为 Meizu22。结论依据包中实际提取的代码，尚未对照同版本官方 OTA 的完整镜像。
- 在 `~/flyme-nx721j-research/` 解出 `system_a`、`system_ext_a`、`product_a`。研究使用 `artifacts/AliveWallPaper.apk`（13.0.5）、`SystemUI.apk`、`SystemUIEditor.apk`、`WallpaperSetting.apk`、`framework.jar` 与 `services.jar`。四个 APK 通过 ZIP 完整性检查。包内编辑器 DEX 的 SHA-256 为 `d5ffa262e76c969c62bf32ad4373962f20a92e4ec976a245e44cfb3e07eab627`，与本地先前留存的 Flyme 编辑器样本一致。
- 证据来自 DEX 指令、选定类的 JADX 反编译和 APK 清单。JADX 对部分方法报错，关键三态命令已交叉检查 DEX。当前证据能说明调用路径，真机时序和帧表现仍需抓取。
- Flyme 公开资料可确认一站式设置三态，以及锁屏壁纸到息屏和景深主体叠放。运行时细节以提取代码为准。 [Flyme 10](https://www.flyme.com/flyme10/index.html) · [Flyme AIOS](https://www.flyme.com/aios/)

## Flyme 如何工作

### 应用与三态预览

1. `SystemUIEditor` 用 `UiGroupEntity` 保存外观配置，其中包括壁纸组件和息屏设置。普通静态壁纸走 `WallpaperManager.setStream()`。应用 Alive 时，从配置取出渲染组件，通过 `setWallpaperComponentWithFlags()` 绑定到锁屏、桌面或两者。编辑器按 AOD 开关与效果配置写入 `Settings.System.enter_ambient_mode`。
2. 编辑器把三态预览命令发到预览引擎，使用 `IWallpaperEngine.dispatchWallpaperCommand()` 和 `action_alive_aod`、`action_alive_lock`、`action_alive_launcher`。命令可带动画结束和停止渲染参数。Alive 照片预览有独立的锁屏、桌面取景矩形，可成批提交素材、遮罩和参数。
3. 用户选的照片可以进入 `AlivePhotoWallpaper`，由专用引擎合成。普通第三方动态壁纸可以作为系统壁纸，样本里没有看到 Flyme 为任意第三方壁纸生成 Alive 三幕场景的路径。

### 正式运行

1. `AliveWallPaper` 的 `UserPresenceController`（反编译路径 `alive-jadx/sources/p1/r.java`）通过 `ILiveWallPaperCallbackManager` 绑定 SystemUI 的 `LiveWallpaperService`，注册和注销 `ILiveWallPaperCallback`。服务在清单中受 `com.flyme.permission.livewallpaperservice` 保护。SystemUI 在回调 Binder 失效时清理连接。
2. `AliveWallpaperInteractorImpl` 合并唤醒状态、Keyguard 显示与退出、面板展开度等输入。息屏、锁屏、桌面对应三个目标。控制器经过 Binder 派发场景，也传递锁屏面板手势进度。壁纸端在自己的线程处理场景并更新渲染器。正式运行的回调、预览命令和 framework 的标准唤醒/睡眠命令各有入口。
3. 壁纸引擎提供 `wallpaper_screen_off_duration`。当支持息屏壁纸、AOD 可用及当前显示转场满足条件时，`DozeScreenState` 结合该时长安排显示状态交接。SystemUI 的 `AODDisplayView` 通过 `alive_wallpaper_position` 提供布局矩形，壁纸端读取后确定取景区域。
4. 指纹认证有专门的处理分支。壁纸端观察 `fp_authenticate_in_aod_mode`，认证开始时短暂抑制普通亮屏事件，并单独接收认证结果。固定延时是这份样本的具体实现，Aurora 以 AOSP 转场状态作为动画源。
5. `UserAwareWallpaper` 用显示尺寸和同一倍率算出缓冲区宽高，渲染器决定是否响应系统壁纸缩放。Surface 可见性、引擎场景和显示电源状态是不同的条件。渲染器可以处理暂停和恢复，framework 依据壁纸能力和屏幕状态报告可见性。

可定位的反编译路径均在研究目录内：

- `systemui-jadx/sources/com/flyme/keyguard/livewallpaper/{LiveWallpaperService,LiveWallpaperController}.java`
- `systemui-jadx/sources/com/flyme/keyguard/livewallpaper/domain/AliveWallpaperInteractorImpl*.java`
- `systemui-jadx/sources/com/android/systemui/doze/DozeScreenState.java`
- `systemui-jadx/sources/com/flyme/aod/view/AODDisplayView.java`
- `alive-jadx/sources/com/meizu/flyme/sdkstage/wallpaper/{UserAwareWallpaper,GLAwareWallpaper,photo/AlivePhotoWallpaper}.java`
- `alive-jadx/sources/e1/b.java`（Alive 照片渲染与预览素材更新）
- `framework-targets/{WallpaperService,WallpaperManagerService}.java`

## Aurora 原生实现

### 第一阶段，共用系统三态

本阶段把 `AuroraAliveScene` 从单一解锁观察器改成 SystemUI 的共享三态源。它观察系统唤醒和 Keyguard/Scene Container 的转场，合并出 AOD、锁屏、桌面三个目标，向新订阅者提供当前场景。会区分正在进入桌面的转场与仅认证成功。屏幕睡眠触发 AOD 目标，是否允许画到 AOD 仍由引擎根据壁纸席位、用户开关、设备能力和显示可见性判断。

`ImageWallpaper` 与当前 OpenAlive 适配桥订阅同一个状态。静态壁纸引擎在首次同步时直接落到当前场景，后续变化使用已有转场。OpenAlive 适配桥保留现有 Messenger、配置和时钟回执，用于迁移期间运行现有壁纸。 过渡中的桌面目标沿用可回退的唤醒阶段，锁屏转场取消时 OpenAlive 可以重新接收锁屏目标。源码改动由 `patches/uwu/alive-wallpaper/frameworks-base.patch` 重放。

### 第二阶段，壁纸引擎与显示交接

- 由系统把场景、动画起始时间、AOD 布局和交互进度派发给当前用户及显示上的有效引擎。优先复用 AOSP 已有的壁纸 Binder 连接。引擎换绑后重送当前场景，旧引擎与预览实例各自管理生命周期。统一处理支持显式关闭、独立锁屏壁纸、跨用户和多显示的壁纸席位。
- 引擎为对应能力提供动画时长及首帧信号。SystemUI/Doze 在设备支持、AOD 开启且渲染就绪时协调亮暗和显示状态；以有限超时覆盖引擎崩溃、黑屏和过渡取消。处理 AOD → 锁屏、锁屏 → 桌面、AOD → 桌面直达，以及从桌面/锁屏回落到 AOD。先验证当前系统时钟，再接入需要与壁纸协同布局的时钟。
- 自选照片复用系统已保存的素材和裁切结果。锁屏与桌面可使用不同的取景，AOD 从对应席位取素材。采用统一的显示、缓冲区与裁切坐标，保证等比输出，统一图层缩放归属。小米六景是外部场景引擎，单独核对六款的实际缓冲、相机参数、图层位置和 AOD、锁屏、桌面的交接。

### 第三阶段，按效果移植渲染

- **启航**（用户称「起航」）在 OpenAlive 对应 AOD 效果 ID 0。用 `SceneMotion.lens()` 核对六个方向的曲线和中断续接，用 `RenderLoop.render()` 与 `native/renderer.rs` 核对构图、圆形折射、光影和纹理混合。息屏稳定后使用有效的 AOD 区域定位取景中心。以每帧实际经过时间推进光学相位，关闭持续动态时参考 `AodMotionWindow` 的 3 秒线性减速并在稳定帧停绘。息屏隐藏或设备熄黑后暂停渲染。OpenAlive 的原作者实现与 Flyme 的着色器、纹理按各自许可处理，出处见其 `THIRD_PARTY.md`。
- **留光与其他相框**参考 OpenAlive 对遮罩、照片混合和几何同期采样的处理，保证同一帧的几何、混合与遮罩对应。**深度图**保留真实深度输入和两阶段视差，主体遮罩单独接入锁屏时钟图层。**视频和专用 3D 场景**保留解码、传感器与渲染生命周期，分别核对各模式视觉和功耗。
- 待整个原生链路验收后，将设置页的效果选择接到同一套引擎配置。关闭效果后恢复该用户原来选的壁纸和展示方式。原版体验参考效果参数、算法和可公开使用的素材，复用代码和素材前核对来源与许可证。

### Aurora 扩展，第三方动态壁纸

保留用户选定的动态壁纸组件。在系统合成侧验证可对其壁纸 Surface 做等比取景、裁切和三态转场。壁纸暂停时，仅在可读取且允许显示的情况下复用已提交帧；否则退回引擎原有的 AOD 能力或普通 AOD。只有提供对应素材或能力的壁纸才可使用深度、分层或原生 3D 场景效果。验证时覆盖受保护缓冲区、独立锁屏壁纸、壁纸进程重启和关闭恢复。

## 验收

- 主机先做基线补丁重放、类型检查与 SystemUI 构建。镜像需重新打包才供刷机。
- 在 cerro 上分别验证关闭、启航、自选照片、第三方动态壁纸和六个小米场景。采集 Surface 尺寸及缩放、动画开始和首帧时间、显示状态切换与最终画面。验证电源键唤醒、指纹直达桌面、通知面板开始/取消、AOD 关闭、壁纸更换和服务恢复。其他机型分开记录。
- 现有小米 Native 执行权限问题按用户要求留到三态和几何排查之后。本阶段未改 SELinux，也未验证 Enforcing 下六景。

### 第一阶段验证记录

`python3 scripts/test-uwu-alive-wallpaper.py` 已通过，覆盖补丁应用、重复执行、回退、冲突预检、保持无关改动、设置资源核对、8 组现有运动测试及 Java/Kotlin/AAPT2 编译检查。类型检查优先读取本次编译生成的 Kotlin 类，避免上一轮 SystemUI 的头文件 JAR 遮蔽新接口。当前未连接测试设备，真机画面与电源交接尚待验证。

用现有 OpenAlive `SceneState` 单独重放 AOD → 桌面目标 → 转场取消回锁屏。旧的已认证阶段拒绝回到锁屏，适配桥改用可回退的唤醒阶段后通过。正式 `SystemUI` 构建由独立后台任务 `aurora-uwu-build-20261128-075202-783547.service` 执行，结果与日志位于 `logs/builds/aurora-uwu-build-20261128-075202-783547/`。

### 小米六景原生库与缓冲区尺寸

两条小米入口均使用系统只读分区上的原版库，检查场景包中列出的 arm64 库是否齐全，缺失时报告失败。Vivo 路径可直接映射已安装 APK 内的独立原生库。见 [cerro Alive 排障记录](../TROUBLESHOOTING.md#2026-11-28--cerro-的-alive-小米场景在-enforcing-下回退)。

小米场景的 SystemUI 层现在同时发送 BLAST 缓冲区尺寸和三态；尺寸变化会重新通知远端渲染器更新 Surface 帧和 `SysRes`，包括初始化期间收到的尺寸更新。旧实现只在首次绑定时发送尺寸，后续只改缓冲区，可能使渲染器继续使用旧相机比例。该改动覆盖这个具体失配路径，冷启动变形、不同引擎投影和三态视觉仍需实机验证。

进入 AOD 时，如果当前壁纸图层仍可见且面板还亮着，小米引擎已可以接收 AOD 姿态并开始绘制。面板黑屏后停止绘制，进入可见 DOZE 后再按息屏设置运行。Doze 的动画时长协调和首帧交接仍待接入。

### 启航原生渲染

现有「启航」选项已接入 SystemUI 的独立 AGSL 路径。输入为 Android 当前静态壁纸的取景，圆形镜头以 Surface 像素计算，包含放大折射、局部柔化、旋转高光和转场波纹。息屏收拢、息屏展开到锁屏或桌面、锁屏与桌面间的转场采用不同时间。锁屏或桌面静止时回到全屏取景。息屏保持动效开启时相位按可见帧继续推进，关闭时按三秒的速度衰减停在稳定帧。系统关闭动画时不调度持续帧，软件 Canvas 上使用等比图片回退。

参考 OpenAlive 的镜头参数、六向时序和相位时钟，镜头效果由 Aurora 的新着色器绘制。当前镜头位置使用显示比例，动态 AOD 布局坐标尚待接入。需要真机核对 AGSL 编译、显示色彩、GPU 帧耗时、息屏停帧和中断转场；留光及其他照片效果尚未迁到这条渲染路径。

### 启航完整性复查

- 本轮按原镜头公式对照了径向折射和饱和度。启航接入默认显示的 SystemUI 防烧屏位移，按缓冲区边界约束圆心。位移更新会重绘稳定帧，退出 AOD 或切换效果时注销订阅。
- 修正了息屏动画的两个生命周期问题。按有效帧的真实间隔推进相位，低刷新率下仍按三秒衰减。显示从亮屏进入 DOZE 时，如果启航仍需绘制，会重新调度，即使转场计时已经结束。重建显示状态时重置帧间计时。
- 主机 Skia 已编译实际着色器并检查横竖屏圆形透镜、外侧黑场和相位变化。完整对照还需要 AOD 动态布局避让、原效果装饰层与模糊的视觉对照，以及端到端的 Doze 首帧交接。主机渲染无法覆盖这些系统时序。
- 启航验收通过前暂停迁移其他样式。每个后续样式按相同维度检查素材与比例、三态及六向转场、取消和快速反转、交互、息屏停帧、配置和关闭恢复，并在匹配的新镜像上留真机日志与帧证据。

### 启航布局与 Doze 交接

启航在默认显示进入 AOD 时读取 SystemUI 当前可见的大、小钟布局，将占用范围归一化到壁纸 Surface。镜头优先保留原比例，在时钟以外选择最靠近默认取景的位置。空间不足时缩小镜头，关闭样式或退出 AOD 时解除监听。

在支持无需黑屏切换的普通 AOD 初始路径，Doze 最多等待 800 毫秒，收到已收拢的启航帧提交后继续。UDFPS 与已有屏幕关闭动画保留各自时序。启航有待绘制帧时，稳定 AOD 使用 DOZE；完成最后一帧提交后回到 DOZE_SUSPEND。该回执来自 Surface 提交，实际面板呈现时刻需真机核对。

镜头模糊采用九点高斯权重，装饰层由旋转边缘高光和内圈反射绘制。主机验证覆盖横竖屏 Skia 输出及 24 组时钟避让几何用例。Doze 平台测试补充了首帧等待、退出取消以及动效结束进入挂起的用例。平台用例和面板效果尚待构建后验证。

启航真机验收可以从 `adb shell dumpsys activity service com.android.systemui/.wallpapers.ImageWallpaper` 的 `sail=` 行读取进入 AOD、首个硬件帧、首个收拢帧、最后提交帧的 uptime，以及当前相位和有限动效累计时间。将这些时间与显示状态记录对照，区分 Surface 已提交的帧和面板真正呈现的帧。每次重新进入可绘制 AOD 会重新采样。`dumpsys wallpaper` 用于核对席位与绑定组件。

启航停帧后仍会响应防烧屏与时钟布局更新。稳定 AOD 已进入 `DOZE_SUSPEND` 时，布局变化会临时请求 `DOZE`，待新帧提交后归还挂起状态。没有可提交 Surface 或提交逾时，最多等待 800 毫秒后撤销这次布局请求。该更新不重启启航相位动画。

帧回执只在 `Surface.unlockCanvasAndPost()` 成功后产生。若 Surface 在提交中释放，保留待绘制状态，等待正常的 Surface 或显示事件恢复。布局请求仍可按原超时撤销。Surface 提交时间与面板呈现时间分别记录和判断。

启航的镜头尺寸和位置、折射、模糊、装饰透明度现在使用独立动画轨道。参考 OpenAlive 的收拢与展开曲线，AOD 唤醒时高光先淡出，模糊随后消退，镜头继续展开。方向反转时从各轨道当前值继续。送给 Doze 的收拢帧回执要求转场到达终点并成功提交。

启航采用双线性输入采样，防止壁纸裁切和折射中的锯齿。输入着色器按壁纸与 Surface 尺寸更新，逐帧只提交效果参数。息屏装饰相位按参考实现每秒 40 度递进，有限动效仍按可见时间衰减。

对照原版镜头着色器后，删除了稳定 AOD 中让照片随装饰相位起伏的采样偏移。旋转只影响装饰反光，转场波纹仍随转场进度变化。主机 Skia 用同一张图逐项切换折射、模糊和装饰，验证横竖屏中的独立像素贡献、中间态和桌面原图的像素一致性。

生物识别直达桌面使用 SystemUI 原生的 `BiometricUnlockInteractor`。控制器在唤醒屏幕前发布直达解锁模式，Alive 在处理唤醒快照时读取该状态。即使电源状态的订阅先收到通知，也可直接进入桌面目标；普通亮屏和需要显示凭据界面的认证仍使用锁屏目标。此处只验证了源码发布顺序和类型，真机仍需比对指纹直达的帧记录。

场景控制按 AOSP 当前配置选用唤醒事件流。在支持事件流的配置上，熄屏和唤醒边沿独立进入场景归约，避免组合状态更新时合并快速熄屏与唤醒。旧配置沿用 AOSP 的唤醒状态流。指纹直达仍读取生物识别控制器的最新决策，保留反向转场的当前姿态。

### cerro 面板验收取证

1. 使用已核验的目标镜像，记录设备指纹、当前槽位、SELinux 模式、当前锁屏与桌面壁纸席位，以及是否使用同一张照片。单独记录普通电源键唤醒和 AOD 指纹直达。
2. 每个用例前后采集 `dumpsys wallpaper`、`dumpsys activity service com.android.systemui/.wallpapers.ImageWallpaper`、`dumpsys display` 和 monotonic logcat。在 `adb shell dumpsys SurfaceFlinger --list` 中记录各 `Wallpaper BBQ wrapper` 的图层 ID 和父链。这个同名 BLAST 图层可能同时存在于多个壁纸席位，按父链确认锁屏和桌面的归属。
3. `--latency` 按基础图层名查找，不接受 `--list` 附加的 `#ID`。首行是刷新周期，其余行依次是目标呈现、实际呈现和帧就绪的纳秒时间。cerro 旧镜像上仅得到首行，后续使用 SurfaceFlinger FrameTimeline 与图层 trace 核对壁纸帧。启航 `sail=` 的提交 uptime 与 trace 对照时要先统一时钟基准。关闭动效后看最终画面是否稳定、防烧屏更新是否只产生有限帧，以及显示是否重新进入 `DOZE_SUSPEND`。面板实际亮度和肉眼过渡可用外部录像佐证。
4. Doze 平台用例位于 `SystemUITests`，运行时按 `com.android.systemui.doze.DozeScreenStateTest` 过滤。平台用例覆盖等待、取消、暂停与布局单帧恢复。它们与实际面板时间分别判定。

初轮完整 `SystemUI` 组件构建于 2026-11-28 17:31 AWST 成功退出。它启动后源码仍有修改，最终验证使用已启动的 `aurora-uwu-build-20261128-094115-005063.service` 增量构建及后续镜像。现有 `system_ext.img` 仍来自更早的构建。

最新 AuroraOpenAlive 已安装到构建暂存目录，其 APK SHA-256 为 `5a4b4ff0191eeeead7f33b0a164eba6da39a499151618c79ea9a5f918c908359`。通过 ext4 目录检查确认旧镜像缺月球的 `libfilament-jni.so`，不能以暂存目录里的库证明镜像已包含它。旧镜像已复制到 `~/flyme-nx721j-research/aurora-runtime-check/system_ext-before-sail.img` 并逐字节比对。独立任务 `aurora-sail-image-after-platform-build.service` 仅在最新组件与平台测试包构建成功、补丁检查通过后启动 cerro 的 `SystemUI AuroraAliveXiaomi AuroraOpenAlive systemextimage` 构建。产物仍需检查库、标签和对应设备的分区兼容性。

`SystemUITests` 构建在上游 `frameworks/base/tests/testables` 的 Kotlin 编译处报错，编译 classpath 缺少 `PlatformMotionTesting` 以及部分 AndroidX 测试依赖。当前 Android 工作树也没有 `platform_testing` 检出。启航新增的 Android 用例仍未运行。镜像构建已独立排队，改为等待失败的构建进程释放工作树，再重新校验补丁并单独构建生产组件和 `systemextimage`。这不会把测试失败视为通过。

测试依赖来源已进一步核对。当前锁定的 uwuAOSP `manifest/17.0.182.xml` 未列入 `platform_testing`，此前 `17.0.145.xml` 将其固定在 `refs/tags/android-17.0.0_r1`。因此仅重跑当前工作树的 `SystemUITests` 不会补出该依赖。生产镜像使用当前锁定清单继续构建。恢复 Android 测试环境时应使用相同 Android 基线的测试依赖，并核对 AndroidX 传递依赖。

已在 home 检出 Android 17 的 `platform_testing`（`6abefd291d50dee240ed2b22572d273175f070da`）。核对了 `PlatformMotionTesting` 所需的 `platform-screenshot-diff-core`、`platform-screenshot-diff-proto`、`uiautomator-helpers` 均在同一检出，所需 AndroidX appcompat、UIAutomator、concurrent-futures-ktx 在当前 AOSP 树均有模块声明。测试恢复时需重新生成 `testables` 编译规则并核对 classpath 实际选中的模块。当前生产镜像仍在共享构建树内编译，测试源暂留在 home。

cerro 已重新连接。设备的 framework.jar、旧 `system.img` 和原暂存 framework.jar 均未含 `supportsAmbientVisibility`，所以本轮需配对验证新的 `system.img` 与 `system_ext.img`。旧 `system.img` 已移到 home 并验证 SHA-256，配对 `systemimage` 构建在生产 `systemextimage` 成功后启动。设备当前为 B 槽、SELinux Permissive；Android 属性显示 locked/green，而 `/proc/bootconfig` 显示 orange。真正刷写前按 fastbootd 状态确认。验收基线保存在 `~/flyme-nx721j-research/aurora-runtime-check/cerro-before-flash/`。

从在线 cerro 的逻辑分区完整读回 B 槽 `system` 和 `system_ext`，长度分别为 1,983,143,936 和 1,435,299,840 字节，备份和校验清单保存在同一目录。读取的 `vbmeta_b` 已有 AVB 标志值 3，本轮保持其现状。旧版系统使用 `ImageWallpaper` 的同一壁纸席位覆盖锁屏与桌面，未配置单独锁屏壁纸。启航以及系统 AOD 壁纸开关已打开，首轮使用这组现有设置作为对照。为构建释放空间，将 `.work/` 中六组旧刷机产物移到 home 的既有归档目录，原路径保留符号链接。

旧版实机已采集一次睡眠到 AOD、再用电源键唤醒到锁屏的对照。息屏采样时显示已进入 `DOZE`，唤醒采样为 `ON`。两个截图均为 1116 × 2480。SurfaceFlinger 图层 trace 能按 `Wallpaper BBQ wrapper` 的 ID 看见可见性及缓冲序号变化，旧壁纸的缓冲区为 1628 × 2244。该尺寸只描述缓冲，实际是否拉伸需结合显示裁切和画面判断。截图、显示与图层记录均保存在 home 的 `aurora-runtime-check`。

进一步检查了上游测试图。uwuAOSP 通过 `vendor/uwu-stub/Android.bp` 提供空的 `PlatformMotionTesting`，并用占位模块替代了 `platform_testing` 中数十个库。完整挂回测试项目会产生同名 Soong 模块。恢复 Doze 用例需要替换所需的测试占位库并重新生成测试规则。该调整只用于测试环境，待配套镜像构建退出后再验证。

### 桌面入息屏、原生时钟与渲染恢复

- 启用 Alive AOD 壁纸、桌面位于前台时，解锁态熄屏控制器跳过普通揭幕和锁屏显示延时，让窗口管理器尽早隐藏桌面，保留壁纸构图。普通壁纸、应用前台、MinMode 仍沿用原有流程。
- SystemUI 托管的 OpenAlive 时钟从组件上下文读原始资源和类，使用 SystemUI 自己的设备保护代码缓存解包。先发送壁纸场景，再尝试挂载时钟，避免时钟初始化阻塞场景投递。
- 小米壁纸引擎在不可见、已经暂停或尚未准备好时只保留最新场景，恢复渲染后再送给原生播放器，锁屏候选取消时清理旧场景。由 `scripts/prepare-uwu-alive-xiaomi.py` 将生命周期补丁重放到临时编译源文件。
- 真机复测需覆盖地球桌面 → AOD → 桌面、AOD → 锁屏、快速取消熄屏和普通壁纸。核对初始帧没有桌面图标，地球在唤醒后继续渲染，原生时钟能挂载。此前观察到的隐藏字段访问异常仍需与实际停帧时刻对齐。
