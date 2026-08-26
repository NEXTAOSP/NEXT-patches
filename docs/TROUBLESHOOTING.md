# PlasmaAOSP 排障日志

所有 agent **只往这篇追加**。不要按功能再开新的排障文件。

新条目放在「条目」区**最上方**（时间倒序）。同一问题再次出现时，在原条目下加「复现 / 修订」，不要删旧结论。

完整约定见仓库根目录 `AGENTS.md`。

---

## 条目模板（复制后填，不要改模板本身）

```md
### YYYY-MM-DD — 短标题

- **功能 / 上下文**：`docs/features/...` 或开关名
- **症状**：命令、日志关键行、用户可见现象
- **尝试过的方法**：
  1. …（结果：失败 / 无效 / 部分有效）
  2. …
- **最终原因**：
- **解决方法**：改了哪些补丁/脚本/文档；如何验证
- **后续**：是否还需上游重放验证、是否留下已知限制
```

---

## 条目

### 2026-08-26 — 拆内置 KSU；user adb root；隐藏授权器

- **功能 / 上下文**：`docs/features/20260826-privexec-adb-root.md`；开关 `PLASMA_SUKISU_ROOT=0`、`PLASMA_ADB_ROOT`、`PLASMA_PRIVEXEC`、`PLASMA_SPOOF_DEV_SETTINGS`
- **症状 / 需求**：内置 ReSukiSU 挡用户自己的 Magisk/KSU；需要 user 上的 `adb root` 且保持 USB 授权弹窗；InstallerX 开机免 WiFi 激活；银行可能检测 Shizuku/ADB
- **尝试过的方法**：
  1. userdebug / 伪装 fingerprint（此前已否决）
  2. 把完整 Shizuku 上游拷进 `vendor/`（`/mnt/data` 磁盘满，改为精简 Soong 服务）
- **最终原因**：KSU 在内核里就会占 `su`；`adb root` 与 `ro.debuggable` 正交；官方 Shizuku 包名是检测点
- **解决方法**：unapply 内核 fragment；adbd 看 `persist.sys.adb.root_ok`；`org.plasmaos.privexec` + init shell starter；SettingsProvider 对三方伪装 adb/dev；SystemUI 按应用暂停
- **后续**：`scripts/build-plasma-installerx.sh` 把 GPL 源码放 `$HOME/src/InstallerX-Revived`（`/mnt/data` 已满不能 vendor 整仓）。APK 已落到 `vendor/plasmaos/privexec/prebuilt/InstallerX.apk`（`com.rosan.installer.x.revived`），`apply-plasma-privexec.sh` 预装 `InstallerXRevived`。脏刷请清 `/data/adb/ksu`。SELinux 若拦 `app_process`，查 `plasma_privexec.te`。官方 GitHub InstallerX APK 连不上改名授权器。
- **踩坑**：
  1. `patch_run PLASMA_SUKISU_ROOT` 在开关=0 时会 **skip**，unapply 不会跑。必须无条件调用 `apply-plasma-sukisu.sh`。
  2. unapply 若用贪婪块删除 `voltage_cerro.mk` 会误删 `PowerLayers`。改为按行剥 `ksud`/`libadbroot`。
  3. 剥完 `ksud` 后可能留下空的 `PRODUCT_PACKAGES += \`，Make 会挂。unapply 要清空块。
  4. 去掉 Root 设置项时正则可能吃掉 `reset_dashboard` 的缩进；privexec dashboard 补丁用 `android:key="reset_dashboard"` 作锚点。
  5. `persist.plasma.adb_root` 当广告牌太显眼，落地属性为 `persist.sys.adb.root_ok`。
  6. InstallerX gradle：miuix SNAPSHOT 在 GitHub Packages，匿名/普通 `gh auth` oauth（`gho_`，无 `read:packages`）都是 401。Maven Central `0.9.3` 没有 `top.yukonga.miuix.kmp.nav`。不要把完整 Shizuku/InstallerX git 放到 `/mnt/data`。
  7. `$HOME/Android/Sdk` 可能是指向 `/mnt/data/.../.android-sdk` 的 symlink；AGP 9.3 **强制** build-tools 36，sdkmanager 走代理会 `Failed to download any source lists`。脚本在 `$HOME/android-sdk-plasma` 做 overlay，并用 curl 拉 `https://dl.google.com/android/repository/build-tools_r36_linux.zip`（不要用带连字符的 `build-tools_r36-linux.zip`）。includeBuild miuix 时必须关掉 `org.gradle.configureondemand`，并去掉 miuix 的 example/docs/baselineprofile（`:baselineprofile` 依赖 `:example:android`）。
  8. Soong `android_app.aidl` 属性是 **`local_include_dirs`**（复数、列表），写 `local_include_dir` 会 `unrecognized property`，soong bootstrap 直接失败。
- **复现 / 修订（2026-08-26）**：`bash scripts/build-plasma-installerx.sh` 已成功产出 APK；再 `bash scripts/apply-plasma-privexec.sh`。JDK：Gradle 用系统 17，toolchain 用 `$HOME/.gradle/jdks/eclipse_adoptium-25-*`（发行版 zulu-21/25 往往只有 JRE、没有 javac）。

### 2026-08-25 — recovery 刷 GApps 失败 / 小白条乱移 / 通知气泡

- **功能 / 上下文**：`docs/features/20260825-gapps-reserved.md`、`20260825-launcher-burnin.md`、`20260825-notification-bubbles.md`
- **症状**：
  1. recovery 刷 NikGapps 报空间不足（Voltage MINIMAL reserved ≈ system 90MB）
  2. 桌面底部手势条为防烧屏缓慢平移；Misc 里有开关但默认开、主页没有
  3. 用户要弹出通知走系统消息气泡，并在展开箭头左侧加按钮
- **尝试过的方法**：对照 `BoardConfigReservedSize.mk`、`StashedHandleViewController`、`BubbleExtractor`（会话+shortcut 才能气泡）
- **最终原因**：
  - Voltage Virtual A/B 用 `?=` 只给 system/system_ext 留约 90MB
  - `LauncherPrefs.NAVBAR_BURN_IN_PROTECTION` 默认 `true`，且开关只在 Misc
  - AOSP 气泡要求 conversation + shortcut；action 行 `bubble_button` 不在展开箭头旁
- **解决方法**：
  - cerro `:=` 覆盖 reserved：system 1GB / system_ext 512MB / product 2GB（仅 ext4）
  - `LauncherPrefs` 默认 false，主屏幕设置加入同一 key；不要打开整个 `PLASMA_LAUNCHER_MISC`
  - **消息气泡必须走桌面长按「消息气泡」同款 `IBubbles.showAppBubble` / `expandStackAndSelectBubble(Intent)`，禁止合成 `FLAG_BUBBLE`**
  - 展开箭头左侧按钮必须是 RelativeLayout **并列** ImageView，**禁止**把 expand_button 包进 LinearLayout（`HeaderTouchListener` 用 header 坐标系的 getLeft，嵌套后点箭头变成打开通知，SystemUI/QS 卡片崩溃）
- **复现 / 修订（2026-08-25）**：第一版 wrap header + NMS force-bubble。已 git checkout 回滚 NMS/extractor，改 app bubble API。必须重编 **framework-res + SystemUI** 才能修好已刷机的展开箭头。`NotificationTemplateViewWrapper` 里不要把 `mNotificationHeader` 改名成 `mNotifHeaderView`（父类字段名没变，javac 会挂）。
- **后续**：未在干净树全量 bacon。`contentIntent` 拿不到 Intent 时回落到桌面同款 launch intent。

### 2026-08-23 — 努比亚相机仅 35mm 可用 / 其它镜头不可用

- **功能 / 上下文**：`CERRO_CAMERA_BOOTSTRAP` / `CERRO_CAMERA_A16_BLOBS`
- **症状**：**仅**努比亚相机（`com.android.camera`）只能用 35mm/主摄，超广角/长焦切不了；**其它相机 App 多摄正常** → 排除 HAL/物理镜头故障
- **最终原因**：
  1. Voltage A17 上 NubiaCamera 为 `platform_app_36`，sepolicy 仅授权 `platform_app` 读 ZTE 相机属性
  2. `/data/vendor/camera` 未种子化水印与 `dualcam_cali.bin`
  3. 缺 `persist.vendor.camera.use_aux=1`（官方 Z60 有）
- **解决方法**：`CERRO_CAMERA_BOOTSTRAP=1` → `init.cerro.camera.*` + `platform_app_36.te` + cerro `vendor.prop`；需重编 **vendor** 刷机（sepolicy 不能热推）
- **临时验证**：手动跑 `init.cerro.camera.sh` + `setprop persist.vendor.camera.use_aux 1`（sepolicy 仍要刷 vendor 才彻底）

### 2026-08-23 — 旧内置 Manager 与官方 ReSukiSU 签名冲突

- **功能 / 上下文**：从 `com.android.settings.manager`（Plasma 签名）迁移到官方 `com.resukisu.resukisu`
- **症状**：脏刷后 `pm path com.android.settings.manager` 仍指向 `/system_ext/app/ReSukiSU/`；安装/使用官方 Manager 异常；内核只认 `EXPECTED_HASH_RESUKISU` 时旧包无法加冕
- **最终原因**：包名不同但同属 Manager 角色；旧 ROM 预装 Plasma 重签 APK；`CONFIG_KSU_MULTI_MANAGER_SUPPORT` 下可能双 Manager 竞争；脏刷保留 system_ext 分区
- **解决方法**：
  1. 新 ROM 已移除 `PRODUCT_PACKAGES ReSukiSU` 与内核 `EXPECTED_SIZE_PLASMA`
  2. `plasma_sukisu_sync.sh` 开机 `pm uninstall/hide` 旧包（各 user）
  3. 手动：`bash scripts/adb-cleanup-plasma-resukisu-manager.sh`
  4. 彻底去掉分区残留：刷不含 ReSukiSU 的 system_ext，或 `adb root && remount && rm -rf /system_ext/app/ReSukiSU`
  5. 再安装官方 release APK
- **验证**：`pm path com.android.settings.manager` 无 user 安装；`pm path com.resukisu.resukisu` 有路径；Manager 内驱动版本正常

### 2026-08-23 — ReSukiSU 改回官方 Manager（不预装 + 隐藏检测）

- **功能 / 上下文**：`PLASMA_SUKISU_ROOT`；用户放弃内置 `com.android.settings.manager`
- **需求**：原版 `com.resukisu.resukisu` APK、内核认官方签名、默认不预装；设置未安装时打开 GitHub 下载页；尽量让其他应用检测不到管理器
- **实现**：
  1. 移除 `PRODUCT_PACKAGES ReSukiSU` 与内核 `EXPECTED_SIZE_PLASMA` / `crown_plasma_preinstalled_manager`
  2. `PlasmaOsRootHelper`：未安装 → `ACTION_VIEW` releases；已安装 → 显式 Activity + `setApplicationHiddenSettingAsUser` + `pm hide`
  3. `plasma_sukisu_sync.sh` 开机对 `com.resukisu.resukisu` 执行 `pm hide`
  4. `fetch-resukisu-prebuilt.sh` 从 release APK 写入 `manager_version_code` 对齐 `KSU_VERSION`
- **验证**：重编内核 + Settings + 整包；`pm path com.android.settings.manager` 应不存在；安装官方 Manager 后设置可打开且 `dumpsys package` 显示 hidden
- **已知限制**：`pm hide` 不能防住 root 检测框架直接扫 `/data/app`；仅隐藏 PackageManager 查询与启动器

### 2026-08-23 — Root 管理器「System 已停止运行」+ 非 stock 电源菜单高度 + AppJump 允许后不跳转

- **症状**：打开 Root 管理器弹「System 已停止运行」；仅 stock 电源菜单随磁贴数变高；应用跳转弹窗点允许不跳转
- **最终原因**：
  1. 重命名 Manager 后 `android:zygotePreloadName` 仍触发 JNI（符号仍为 `com.resukisu.resukisu.magica`）→ 启动即崩；应用名被改成 System 故提示像系统崩溃
  2. 非 stock 皮肤背景用 `fillMaxSize()` 未随 Column 内容增高
  3. `:ui` 进程里 `startIntentSenderForResult` 在 Voltage A17 BAL 下失败；bypass token 在 policy 关闭时未消费
- **解决方法**：prepare 脚本去掉 `zygotePreloadName`、应用名改为 Root 管理器；`PowerMenuStyledPanel` 用 `matchParentSize()`；`AppJumpPromptActivity` 改 `sendIntent`；`consumeAppJumpBypassTokenIfNeeded` 放宽
- **验证**：重编 `ReSukiSU` + `SystemUI` + `framework` + `services` + `Settings`

### 2026-08-23 — AppJump Voltage A17：勿整文件替换 ActivityStartInterceptor

- **功能 / 上下文**：`PLASMA_APPJUMP`、`integrate_appjump.py`
- **症状**：`services.core` 编译失败：`shouldInterceptStartActivityFromRecents` 缺失、`Flags.automatedAppLaunchInterception()` 不存在；或 `uwu_symbols.xml` 报 `moment_launch_disabled` 未定义
- **尝试过的方法**：
  1. 从 uwuaosp 整文件覆盖 `ActivityStartInterceptor.java`（失败：Voltage 有 `sourceDisplayId` / automated 拦截 API 不同）
  2. 保留 `moment_launch_disabled` java-symbol（失败：无对应 string 资源）
- **最终原因**：uwuaosp 与 Voltage A17 的 `ActivityStartInterceptor` 基线已分叉；整文件替换会删掉 Voltage 专有方法
- **解决方法**：`vendor/plasmaos/appjump/patches/patch_activity_start_interceptor_voltage.py` 增量合并；删除 `moment_launch_disabled` symbol；`build-cerro.sh` 改用 `bash -lc 'm bacon'` 避免 `prlimit` 无法调用 `mka` 函数
- **后续**：`m services` / `m SystemUI` 已验证通过；全量 `m bacon` 后台进行中

### 2026-08-23 — apply-plasma-sukisu 在 symlink 内核上 cp 失败导致后续步骤未执行

- **功能 / 上下文**：`scripts/apply-plasma-sukisu.sh`
- **症状**：`cp: plasma_manager_version 与 ... 为同一文件`；`artistos_root_settings` 仍留在 system 仪表盘
- **最终原因**：`drivers/kernelsu` 已是 symlink，`cp` 同源同 inode，`set -e` 中断脚本
- **解决方法**：`cmp -s` 跳过同源文件；重跑 sukisu apply 移除 artistos 入口

### 2026-08-23 — Lunaris「省电」不是单开关；低电「弹窗」也不是 IdleManager

- **功能 / 上下文**：`docs/features/20260823-lunaris-power-save.md`
- **症状**：分层文档只写了 `lunaris/` 路径；Voltage 上仍能看到「要开启省电模式吗？」；睡眠模式里还有 Deep Sleep，容易当成 Lunaris IdleManager。
- **尝试过的方法**：
  1. 在 Voltage `source/` 搜 `LunarisIdleManager` / `IDLE_MANAGER`（结果：没有）。
  2. 在 Lunaris 备份 + Infinity 镜像把 IdleManager 算法读完；对照 `PowerUI` / `PowerNotificationWarnings` / `SleepModeIdleController`。
- **最终原因**：
  - Lunaris 独有的是 **IdleManager**（灭屏后对用户点名的包降桶/杀进程）。Voltage 没有这套。
  - Voltage 睡眠模式的 **Deep Sleep** 是另一套：Sleep Mode 期间把几乎所有用户 App 打 Restricted。
  - 用户看到的电量警告是 AOSP `PowerUI`：日常是 **BATTERY 渠道通知**（文案像弹窗）；真正的 `SystemUIDialog` 是首次开省电模式的确认框。Lunaris 没另写这套。Voltage 虽关掉 hybrid 估算，但仍走 `maybeShowHybridWarning`（≤20% 每充电周期一次，≥30% 重置）。
- **解决方法**：研究结论写入功能文档；未迁 IdleManager。不要用 Deep Sleep 冒充 IdleManager，也不要改 Rising 电源菜单文件。
- **后续**：若要「Lunaris 同款」再按该文档迁 IdleManager + Settings 键 + CentralSurfaces 钩子。`IDLE_MANAGER_TIMEOUT` 是死键，迁的时候别假设 UI 的 15/60 min 策略生效。

### 2026-08-22 — cerro 相机 A16 blob 未真正写入（多摄/人像/断连）

- **功能 / 上下文**：`CERRO_CAMERA_A16_BLOBS` / `docs/features/20260822-cerro-camera-a16.md`
- **症状**（真机 VoltageOS 17 `NX721J`，`com.android.camera` `versionName=11.0.001-master_newUI.2509170904`）：
  - HAL 能枚举 camera 0–4，但关闭时 `Camera 4 is not present`
  - CamX：`Node 255_0 Input Port::[3-8] Can't convert buffer format 10`
  - 历史：卡顿后「连接不上相机」、只认一颗镜头、人像打不开；`libmfnr_network.so dlopen failed` / provider SIGSEGV（缺 vendor `libtensorflowlite_gpu_jni.so`，2026-08-21 已修）
- **尝试过的方法**：
  1. 开关 `CERRO_CAMERA_A16_BLOBS=1` 以为已写入（结果：`apply-plasma-cerro-device-opt.sh` 还要 `YES_CAMERA_A16=1`，apply-all 从未带该变量 → 设备/source 仍是 A15 `camera.qcom.so` `6fab371d…`）
  2. 只 rsync 旧 staging（结果：只有 `etc/camera` + `lib64/camera` + 少量 HAL，**没有** `com.qti.feature2.*` / `libchifeature2.so` / `CAMERA_ICP.*`；A16 HAL + A15 CHI/ICP 会更崩）
  3. `camera_qcom_allocator_v1.py` 往 shared_libs 同时加 V1+V2（结果：Soong `multiple versions of the same aidl_interface`；该脚本当时也没挂上 apply）
  4. 官方包搜 `libcsextimpl.so`（结果：vendor/system 都没有，人像不靠它）
- **最终原因**：
  1. `YES_CAMERA_A16` 默认 0 把开关变成空操作
  2. extract 文件集不完整，且未做 Lineage `replace_needed(allocator-V1-ndk → V2-ndk)`
  3. 机上 APK 仍是 250917，与计划中的 260324 A16 APK 不一致
- **解决方法**：
  - extract 按 `vendor/plasmaos/device/cerro-opt/configs/camera-proprietary-files.txt` 抽全量相机文件（含 CHI feature2 + CAMERA_ICP + EVA fw + APK）
  - `patch_cerro_camera_elf.py` patchelf V1→V2；`patch_cerro_camera_bp_elf.py` 给 cerro `Android.bp` 加 `check_elf_files: false`（**禁止** V1+V2 双写 shared_libs）
  - `CERRO_CAMERA_A16_BLOBS=1` 时默认 rsync（`YES_CAMERA_A16=0` 才跳过）
  - apktool 打上 `nubia-camera-patches`（SettingHighFps + 通用图库）；APK `2603241205`
- **后续**：需 **重编 vendor / bacon 刷机** 才进真机；不要热推 `camera.qcom.so`。`libcsextimpl` 仍缺（官方也没有）。不要单用 `camera.qcom.sm8650.so` 顶替 `camera.qcom.so`。

### 2026-08-22 — cerro 热推 Settings 卡开机动画；SystemUI 须先热推验证再 bacon

- **功能 / 上下文**：`hotpush-plasma-features.sh`、`hotpush-systemui-verify.sh`、Rising 电源菜单
- **症状**：热推后卡在第二屏/开机动画；`getprop sys.boot_completed=0`；`logcat` 大量 `Failed to parse /system_ext/priv-app/Settings/Settings.apk`
- **尝试过的方法**：
  1. 怀疑 SystemUI Rising 补丁崩溃（结果：当日志无典型 SystemUI FATAL，`pidof systemui` 仍在）
  2. `adb remount` + 直推分区（结果：cerro 上 remount 常无效，需 `mount -o rw,remount /system_ext`）
- **最终原因**：`system_ext` 仅约 5MB 空闲，`Settings.apk`（~99MB）推送失败变 **0 字节** → PackageManager 解析失败 → 开机流程完不成
- **解决方法**：
  - **禁止热推 Settings**；`hotpush-plasma-features.sh` 已改为仅打印流程并 exit 1
  - 新流程：`build-systemui-only.sh` → `hotpush-systemui-verify.sh`（推前检查 Settings 体积 &gt; 1MB；短超时 boot 检查；PASS 后才 `build-cerro.sh`）
  - 恢复：从 `target_files` 拷完整 `Settings.apk` 到分区，或刷整包 `voltage-6.0-cerro-20260822-0940-UNOFFICIAL.zip`
- **后续**：Settings 新功能（About 社区版、Root 开关）必须进整包；SystemUI/PowerLayers 可热推验证
- **Rising 电源菜单误判（2026-08-22 晚）**：先前只打了 PowerLayers drawable + 几乎 stock 的 Java，**不是** Rising 9 Compose 电源菜单（Power Menu / Arrange Tiles）。完整功能需 `GlobalActionsComposeDialog.kt` + DialogLite 大改 + Lineage 动作服务。见 `docs/features/20260822-rising-powermenu.md` 重写说明
- **修订（2026-08-22 深夜）**：已 vendor 化 `GlobalActionsComposeDialog.kt` + `patch_global_actions_compose_dialoglite.py`（BlurUtils 注入、`handleShow` 走 Compose）。`build-systemui-only` 编译通过；热推后需人工确认 Power Menu / Arrange Tiles UI
- **PowerFluid 皮肤 aapt2 失败（2026-08-23）**：
  - **症状**：`plasma_pm_style3_*` 缺 `color/qs_color_inactive`、`dimen/qs_corner_radius_top`、`drawable/color_background_alpha`
  - **原因**：Rising `PowerFluid` overlay 依赖额外 values/drawable，只拷 style3 drawable 不够
  - **解决**：`vendor/.../res/values/plasma_powermenu_fluid.xml` + `res/drawable/color_background_alpha.xml`；`apply-plasma-rising-powermenu.sh` 同步 `res/values/*.xml`
- **PlasmaPowerMenuQsBridge 编译（2026-08-23）**：
  - **症状**：`QSTile.handleUpdateState` 找不到
  - **原因**：`handleUpdateState` 在 `QSTileImpl` 上，非 `QSTile` 插件接口
  - **解决**：`setListening` + `refreshState()` + `getState()` / `getTileLabel()`
- **QS 磁贴 + 5 皮肤 + Plus 设置（2026-08-23）**：`build-systemui-only` 通过；`hotpush-systemui-verify` PASS（`boot_completed=1`）。Settings 电源菜单页需全量 ROM（禁热推 Settings）
- **电源菜单打开即崩（2026-08-23）**：
  - **症状**：长按电源 / 打开菜单 → SystemUI FATAL，`Only VectorDrawables and rasterized asset types are supported`
  - **原因**：`PowerMenuStyledPanel` / 磁贴背景用 `painterResource()` 加载 **layer-list/shape** drawable（Rising 皮肤），Compose 不支持
  - **解决**：改用 `AppCompatResources.getDrawable` + `rememberDrawablePainter`（`PowerMenuDrawableBackground`）
- **点 + 进 QS 磁贴页崩溃（2026-08-23）**：
  - **症状**：`ModesTile.getTileLabel()` NPE（state 未就绪）
  - **解决**：`setListening` + `refreshState` 后再取 label；`isPickerSpecSupported` 过滤；`getTileLabel` try-catch
- **磁贴内层椭圆边框（2026-08-23）**：
  - **原因**：皮肤 `*_lite_button` drawable 为 `shape=oval`，拉成方/宽磁贴后内圈仍是圆/椭圆
  - **解决**：磁贴背景改用 `PowerMenuTileFill`（圆角矩形）；皮肤 drawable 仅用于面板背景

### 2026-08-22 — ReSukiSU 管理器与驱动版本不匹配（30701 vs 35061）

- **功能 / 上下文**：`PLASMA_SUKISU_ROOT`、`prepare-plasma-resukisu-manager.sh`
- **症状**：Manager 首页提示管理器版本与 KernelSU 驱动版本不匹配；内核 `KSU_VERSION=30701`，Manager `versionCode=35061`
- **尝试过的方法**：
  1. 核对 `manager_sign.inc` / APK v2 签名 hash（结果：签名匹配，非此因）
- **最终原因**：`ReSukiSU` 为 `--depth 1` 浅克隆，`Kbuild` 用 `git rev-list --count` 得 1 → `KSU_VERSION=30000+1+700=30701`，与 release Manager 35061 不一致
- **解决方法**：`vendor/plasmaos/sukisu/patches/patch_resukisu_manager_version.py` 从 `ReSukiSU.apk` 写入 `plasma_manager_version` 并覆盖 `KSU_VERSION`；`apply-plasma-sukisu.sh` 自动调用；需重编内核/整包
- **管理器仍显示「不支持」**：旧内核 30701 低于 Manager 内置 `MINIMAL_SUPPORTED_KERNEL=35002` 时，`requireNewKernel()` 为真。`prepare-plasma-resukisu-manager.sh` 现通过 `patch_resukisu_dex_minimal_kernel.py` 将 dex 中 35002→30000；vendor `Natives.kt` 同步为 30000。仍建议重编内核对齐 35061
- **后续**：换 Manager 版本后重跑 `prepare-plasma-resukisu-manager.sh` + 内核编译

### 2026-08-22 — Voltage 编译：Launcher3 Avium / misc prefs / AnimationUtils 残留

- **症状**：`launcher_misc_preferences` 缺 `config_allowRotation`；`IconThemeRefreshController` / `SettingsCache.OnChangeListener` 编译失败；`AnimationUtils` 引用不存在的 `FLAG_EXPECTED_PRESENTATION_TIME_READ_ONLY`
- **原因**：先前 Lunaris/Avium/Infinity 补丁残留，Voltage 开关已关但 `source/` 未清干净
- **解决**：`git checkout HEAD -- AnimationUtils.java`；用 Voltage 版 `launcher_misc_preferences.xml` 覆盖 vendor+source；删除 `packages/apps/Launcher3/src/org/avium`

### 2026-08-22 — Voltage 编译：`unknown type sysfs_fan`

- **症状**：`checkpolicy` 失败于 `devicesettings_app.te` → `sysfs_fan`
- **原因**：`apply-cerro-features-to-source.sh` 假定 NubiaParts 声明了 `sysfs_fan`，Voltage 树无该包时类型缺失
- **解决**：无 NubiaParts 时在 `device/nubia/sm8650-common/sepolicy/private/file.te` 声明；apply 脚本按是否存在 NubiaParts 分支处理

### 2026-08-22 — 横屏通知背景 / 摄像头占位 / 隐私指示器 dp

- **对比**：cerro `DisplayCutout` top≈93px；K30 Pro cutout 为空 → 横屏侧边大空来自 cutout 旋转，非“假黑条”
- **实现**：`patch_land_notif_scrim_toggle.py`、`patch_status_bar_insets_settings.py`；设置在 PlasmaAOSP Plus! 外观/快速设置
- **默认**：横屏通知卡片背景关；摄像头占位关；隐私占位 20 dp（可调 0–40）

### 2026-08-22 — Voltage 上 `apply-all`：Lunaris 锚点大批失败

- **症状**：字体/开机动画/AppJump/QS/Avium/homepage/Singularity 等硬退出
- **处理**：
  - 无 `vendor/extras` 时跳过 Lunaris 字体；bootanim 用已有 prebuilts
  - Voltage 锚点：Settings `Powerhub` / homepage Network / SettingsGateway
  - `docs/plasma-patch-toggles.md` 暂关 QS/Avium/Launcher/ROM_HIDE/APPJUMP/UDFPS 等（标注 Voltage A17）
  - Personalizations + SukiSU + branding 已打进 `source/`
- **结果**：`bash scripts/apply-all.sh` → EXIT 0

### 2026-08-22 — Voltage 无 vendor/extras 时 apply-all 字体步骤失败

- **症状**：`apply-plasma-lunaris-fonts.sh` 报「未找到 Lunaris vendor/extras」并中断 `apply-all`
- **原因**：主线已是 Voltage；`CERRO_DEVICE_FEATURES` 仍无条件调用 Lunaris 字体脚本
- **解决**：无 `vendor/extras` 时跳过（exit 0）；`apply-plasma-system` 在无 extras/addons 时跳过自定义 Font overlay

### 2026-08-22 — vendor/artistos→plasmaos，ARTISTOS_*→PLASMA_*

- **脚本**：`scripts/rename-artistos-to-plasma.sh`（先 dry-run，再 `RUN=1`）
- **结果**：`vendor/plasmaos/`；`docs/plasma-patch-toggles.md`；`scripts/apply-plasma-*.sh` / `load-plasma-patch-toggles.sh`；类名/资源 `PlasmaOs*` / `plasma_*`；`devices/.../plasma_sukisu`
- **兼容**：`vendor/artistos`、`docs/artistos-patch-toggles.md`、`load-artistos-patch-toggles.sh` 为指向新名的 symlink
- **踩坑**：
  1. 目录 `artistos_sukisu` 改名后，内部 `artistos_sukisu.*` 文件名不会自动跟着改，需二次 rename；否则 `voltage_cerro.mk` 指向 `plasma_sukisu.rc` 会找不到文件。
  2. 脚本第二遍内容替换曾把自己改坏（`artistos→plasma` 把脚本里的 OLD 字面量也换掉）。修复：永远跳过 `rename-artistos-to-plasma.sh` 自身。
- **注意**：`source/` 内旧 Personalizations 副本需 `apply-all` / `apply-plasma-system` 重放

### 2026-08-22 — 主线改为 Voltage `source/` + 品牌 PlasmaAOSP

- **操作**：`source/`（旧 ASCP）→ `source-ascp/`；`source-voltage/` → `source/`；`source-voltage` symlink → `source/`
- **品牌**：用户可见 ArtistAOSP/ArtistOS → PlasmaAOSP/PlasmaOS（约 421 个仓库文件）；`scripts/apply-plasma-branding.sh` 改 SetupWizard `os_name`、Voltage display version
- **保留**：`vendor/plasmaos/` 路径与 `PLASMA_*` 开关前缀（避免打断 apply）
- **验证**：`source/vendor/voltage` 存在；SetupWizard `os_name=PlasmaAOSP`；`devices/.../plasma_branding.mk` 已挂

### 2026-08-22 — 内置 SukiSU Root（保持 user，非 userdebug）

- **功能 / 上下文**：`docs/features/20260822-sukisu-builtin-root.md`，`PLASMA_SUKISU_ROOT`
- **需求**：系统内 root 授权（类 SukiSU）+ ADB root；不要改成 userdebug；不要伪装 build 属性；默认开 adbroot，欢迎页可关
- **尝试过的方法**：
  1. 改 `userdebug` / `ro.debuggable=1` — 应用易判不安全（否决）
  2. userdebug 再伪装成 user — 属性完整性检测更糟（否决）
  3. 仅 userspace `su` + 改 sepolicy — 痕迹重、维护差（否决）
- **最终方案**：集成 SukiSU 内核（`CONFIG_KSU`），`adb_root` 内核默认 ON；`persist.plasma.adb_root` + Settings/欢迎页开关；应用授权走 Manager；不改 `ro.build.type`
- **解决方法**：`scripts/apply-plasma-sukisu.sh`；真相源 `vendor/plasmaos/sukisu/`；预编译 Manager/ksud 放 `prebuilt/`
- **后续**：需编出 Manager APK 与 `ksud`/`libadbroot.so` 才能完整用 ADB root LD_PRELOAD；内核编不过时核对 `CONFIG_KPROBES` 与 symlink

### 2026-08-22 — 切换到 ReSukiSU 并预装 Manager

- **功能 / 上下文**：同上；用户要求换成 ReSukiSU + 管理器内置
- **尝试过的方法**：nightly.link 拉 Manager — workflow 产物名对不上，404；改用 GitHub Release `v4.2.0-rc1` 的 arm64 APK + `ksud-aarch64-linux-android`
- **最终方案**（随后被下一节取代）：曾预装 Manager APK + ksud + libadbroot
- **注意**：完整预装管理器会影响用户自行安装/升级；已改为只预装 ADB-root 服务

### 2026-08-22 — 只内置 ADB-root 服务（不预装 Manager）

- **需求**：做法与 ReSukiSU 的 adbroot 一致；Settings 开关控制该服务；不能妨碍用户后续自装管理器
- **方案**：曾只预装 ksud + libadbroot（随后用户改回要管理器）

### 2026-08-22 — 横屏镜头侧空隙关不掉；隐私占位要转屏且重启变 20dp

- **症状**：`plasma_sb_land_cutout_reserve` 关着，Settings/QS 横屏靠镜头仍有大块黑空；K30 Pro 无此空。隐私 dp 改完要旋转才生效，重启回到 20。
- **原因**：
  1. Vendor `config_mainBuiltInDisplayCutoutRectApproximation`（~68×93）+ `fill=true` 给**全窗口** DisplayCutout safe inset；只改 SystemUI content insets 不够。
  2. `PhoneStatusBarView` 不在 insets listener 里刷新 padding。
  3. 隐私值写在 `Settings.Secure`，缺省回落硬编码 20。
- **解决**：`patch_cerro_clear_udc_cutout.py`；insets v2 用 `Settings.System` + 横屏人工 93px reserve；`patch_statusbar_insets_live_refresh.py`；外观页改 `SystemSetting*`。
- **验证**：重编 SystemUI + FrameworksResTarget_Vendor（或含该 RRO 的 bacon）；横屏关占位应对齐无挖孔。

### 2026-08-23 — 前摄开启无屏下黑色避让圆（Lunaris 正常）

- **症状**：人脸录入 / 前摄界面顶部应出现黑色圆形 UDC 避让区，Plasma 无；LunarisAOSP 正常。
- **原因**：`patch_cerro_clear_udc_cutout.py` 早期误把 `config_fillMainBuiltInDisplayCutout` 设为 `false`。`DisplayCutoutBaseView.onDraw()` 在 `fill=false` 时直接 return，不绘制 `config_frontBuiltInDisplayCutoutProtection`（`SystemUIResCommon_Sys` 里已配置）。
- **解决**：横屏空隙仍靠清空 RectApproximation。镜头黑点不走 HWC A8 / 零高度 cutout 窗，改用全屏半透明 `DisplayCutoutBaseView` overlay，复用 `enableShowProtection()` 缩放动画；人脸扫描 rim 仍走 `FaceScanningOverlay`。前置 ID 不匹配时按 `LENS_FACING_FRONT` 回落。
- **临时验证**：SystemUI 启动后常显顶部黑圆（`ensurePlasmaUdcProtectOverlay`，不用 rounded-corners overlay flag）。确认位置后再改回仅前摄时显示。
- **横屏跑到侧边（2026-08-25）**：不是镜头回调把圆拧过去。overlay 窗停在自然方向像素，`(width/2, 57)` 是物理 UDC = 横屏短边。改为按 `DisplayInfo.rotation` 用 gravity 钉小窗。
- **两种横屏都在充电口（2026-08-25）**：gravity 是逻辑坐标。90→RIGHT / 270→LEFT 都落在 USB；应对调为 90→LEFT、270→RIGHT。180 的 BOTTOM 保持不变。

### 2026-08-23 — Lunaris 桌面热推：system_ext 满 + bind SELinux

- **症状**：`hotpush-launcher.sh` bind `/data/adb` 后桌面崩溃 `avc: denied read adb_data_file`；强行 `cp` 因 system_ext 100% 写坏 apk，`pm` 找不到 `com.android.launcher3`，FallbackHome。
- **解决**：`adb root` → push 到 `/data/local/tmp` → `chcon system_file` → `mount -o rw,remount /system_ext` → `cp` 替换（删 oat 腾空间）→ **重启**。热推脚本已改为此流程，勿 bind `/data/adb`。
- **验证**：`pm path com.android.launcher3` 有路径；默认 Home 为 `QuickstepLauncher`；长按图标有 Lunaris 分层菜单。

### 2026-08-22 — 内置伪装包名、无桌面图标的管理器

- **需求**：改回预装管理器；包名像系统组件；无桌面图标；只能从设置打开（类似核心破解）
- **方案**：
  1. `prepare-plasma-resukisu-manager.sh`：apktool 改包名为 `com.android.settings.manager`，去掉 `LAUNCHER`，Plasma 密钥重签
  2. 内核加入 `EXPECTED_SIZE_PLASMA` / `EXPECTED_HASH_PLASMA`（保留官方 ReSukiSU 签名）
  3. Settings 用显式 `ComponentName` 打开 `…ui.MainActivity`
  4. 应用标签改为 System / 系统服务
- **坑**：zipalign 必须在签名**之前**；签完再 align 会剥掉 v2/v3 Signing Block，内核无法认证书
- **验证**：`aapt2 dump badging` 无 `launchable-activity`；设置可进管理器

### 2026-08-23 — Root 管理器打开即崩（dex Bad checksum）

- **症状**：设置里点 Root 管理器，弹窗「System / Root Manager 已停止运行」；`logcat` 见 `Failure to verify dex file … Bad checksum (…, expected …)`、`ClassNotFoundException: KernelSUApplication`
- **原因**：`patch_resukisu_dex_minimal_kernel.py` 把 dex 里的 `MINIMAL_SUPPORTED_KERNEL` 从 35002 改成 30000 后，未按 ART 规则重算 dex header（checksum = Adler32 从 offset 12；signature = SHA-1 从 offset 32）
- **解决**：在 `fix_dex_header()` 里补丁后重算 checksum/signature；`bash scripts/prepare-plasma-resukisu-manager.sh` 重生成 `vendor/plasmaos/sukisu/prebuilt/ReSukiSU.apk` 后重编/推送 `ReSukiSU`
- **验证**：`am start -n com.android.settings.manager/.ui.MainActivity` 不崩；dex 自检 `zlib.adler32(d[12:])` 与 header checksum 一致

### 2026-08-23 — Root 管理器提示「未检测到 KernelSU 驱动」

- **症状**：管理器能打开，首页显示 unsupported / 未检测到 KernelSU 驱动；`Natives.isManager` 为 false
- **原因**：
  1. 内核 `throne_tracker` 只扫 `/data/app/…/base.apk`，预装在 `system_ext` 的包名是 `com.android.settings.manager`
  2. Plasma 重签证书 `0x401` 字节 > `CERT_MAX_LENGTH 1024`（`cert length overlimit`）
  3. **`apksigner` 同时签了 v2+v3**，内核 `apk_sign.c` 检测到 v3 block 会直接 `return false`（日志里可能只有 v2 的 sha256，没有 crowning）
- **解决**：`crown_plasma_preinstalled_manager()` + `CERT_MAX_LENGTH 1200` + **仅 v2 签名**（`--v3-signing-enabled false`）+ `boot_completed` 再 crown；重生成 APK 并刷 boot
- **验证**：`dmesg | grep 'PlasmaOS: crowning'`；APK 签名块仅 `0x7109871a`（无 `0xf05368c0`）

### 2026-08-22 — 系统软重置（脏刷保用户应用）

- **功能 / 上下文**：`docs/features/20260822-system-soft-reset.md`，开关随 `PLASMA_PERSONALIZATIONS`
- **症状 / 需求**：脏刷后未清 `/data` 易出玄学 bug（如 QS 只有 Wi‑Fi 无蜂窝磁贴）；用户不要全盘恢复出厂，也不想依赖 TWRP 解密 data；原生 recovery 放不下完整解密栈
- **尝试过的方法**：
  1. adb 改 `sysui_qs_tiles` 加 `cell` — SystemUI `UserTileSpecRepository` 以内存为准会回写覆盖；user 包无 root 时难持久（结果：需 crash SystemUI 竞态写入才临时生效）
  2. 进 recovery 清部分 data — AOSP recovery 无法解密 FBE data（结果：不可行）
- **最终原因**：脏刷保留了旧系统应用状态；需要在**已解密的开机环境**里对系统包做 `clearApplicationUserData`，同时跳过用户安装包
- **解决方法**：PlasmaOS Plus「系统软重置」：枚举 `FLAG_SYSTEM` / `UPDATED_SYSTEM_APP`，`ActivityManager.clearApplicationUserData`，保留用户应用与 `/data/media`，不动 locksettings/keystore 文件；完成后 `PowerManager.reboot`
- **后续**：Voltage 树需 `SOURCE_DIR=source-voltage bash scripts/apply-plasma-system.sh` 后编 Settings；若仍有残留（如权限库异常）再评估是否加可选「重置运行时权限」开关（会波及用户应用授权）

### 2026-08-21 — Voltage：sde_rm.c pp_cfg -Wuninitialized

- **症状**：Kernel Image；`sde_rm.c:1293` `pp_cfg` uninitialized (`-Werror`)
- **解决**：`const struct sde_pingpong_cfg *pp_cfg = NULL;`（callee 内会再赋值）

### 2026-08-21 — Voltage：synx-kernel -Werror uninitialized

- **症状**：Kernel Image 失败；`synx_util.c` `entry` / `synx.c` `map_entry` `-Werror,-Wuninitialized`
- **解决**：声明处初始化为 `NULL`（`kernel/nubia/sm8650-modules/.../synx/`）

### 2026-08-21 — Voltage：WFD prebuilts check_elf / undefined symbols

- **症状**：`libwfdmmsrc_system`（及同类）`check_elf_file` 失败：Unresolved `AudioSystem::*` / `SurfaceComposerClient::createVirtualDisplay` 等
- **原因**：QCOM WFD 预编译对 A17 符号 ABI 漂移；逐个修会连环炸
- **解决**：对 `vendor/nubia/sm8650-common` 中 `libwfd*` prebuilt 统一 `check_elf_files: false` + `allow_undefined_symbols: true`

### 2026-08-21 — Voltage：libwfdservice check_elf V4 vs V5

- **症状**：`libwfdservice.so.check_elf_file`：`DT_NEEDED "android.media.audio.common.types-V4-cpp.so" is not specified in shared_libs`
- **背景**：soong 多版本冲突已把 Android.bp 改成 V5；预编译 .so 仍链接 V4
- **解决**：`libwfdservice` 上 `check_elf_files: false`（保留 shared_libs V5）；勿同时列 V4+V5

### 2026-08-21 — Voltage A17：TouchscreenRotation Treble seapp labeling

- **症状**：`check-selinux-treble-labeling`：Platform app labeled in vendor seapp_contexts（`org.lineageos.touchscreenrotation`）
- **原因**：APK 在 `system_ext`，但 `seapp_contexts`/`.te` 在 `BOARD_VENDOR_SEPOLICY_DIRS`；A17 `BOARD_API_LEVEL>=202604` 强制 Treble labeling
- **解决**：迁到 `sepolicy/private/`（`SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS`），`type …, domain, coredomain;`；删 vendor 侧条目。副本：`vendor/plasmaos/patches/voltage-a17/sepolicy-touchscreenrotation/`
- **复现 / 修订**：迁 private 后 `unknown type vendor_sysfs_touchpanel`（system_ext 看不到 vendor type）。改为 APK `vendor: true` + 策略留在 `sepolicy/vendor/`（Treble 选项 1）


### 2026-08-21 — Voltage：kernel qcom-hv-haptics -Werror uninitialized

- **症状**：`Building Kernel Image` 失败；`qcom-hv-haptics.c:1028: error: variable 'name' is used uninitialized … [-Werror,-Wsometimes-uninitialized]`
- **原因**：`sel` 未落入三个分支时 `name` 未赋值，但后面 `dev_dbg`/`trace` 仍使用；新 clang 当 error
- **解决**：`const char *name = "UNKNOWN";`（`vendor/plasmaos/patches/voltage-a17/0002-qcom-hv-haptics-uninit-name.patch`，cwd=`kernel/nubia/sm8650`）

### 2026-08-21 — Voltage：webview.apk Invalid file (Git LFS)

- **症状**：`aapt2 dump badging external/chromium-webview/prebuilt/arm64/webview.apk` → `failed opening zip: Invalid file`
- **原因**：文件仍是 Git LFS 指针（~134B ASCII），未 `git lfs pull`
- **解决**：`cd external/chromium-webview/prebuilt/arm64 && git lfs pull`（各 arch 子仓各自有 `.git`）
- **相关**：与 `vendor/nubia/cerro/radio` LFS 同类问题

### 2026-08-21 — Voltage：duplicate ro.voltage.device (PQ83A01 vs cerro)

- **症状**：`system-build.prop` → `found duplicate sysprop assignments: ro.voltage.device=PQ83A01` / `=cerro`（约 74%）
- **原因**：`build/soong/scripts/gen_build_prop.py` 用 spoof 后的 `DeviceName`/`SystemDevice`(PQ83A01) 写 `ro.voltage.device`；`vendor/voltage/config/version.mk` 再用 `VOLTAGE_BUILD`(cerro) 写一次
- **解决**：注释掉 `gen_build_prop.py` 里对 `ro.voltage.device` 的 print（保留 version.mk）；真相源副本 `vendor/plasmaos/patches/voltage-a17/gen_build_prop.py`
- **说明**：`PRODUCT_SYSTEM_DEVICE := PQ83A01` 指纹伪装可保留

### 2026-08-21 — Voltage kati：radio/*.img SHA1 mismatch

- **症状**：`vendor/nubia/cerro/Android.mk: aop.img SHA1 mismatch`（及全部 radio）
- **原因**：`vendor/nubia/cerro/radio/*` 仍是 **Git LFS 指针**（~131B ASCII），不是真实镜像；Android.mk 校验的是完整 blob
- **解决**：`cd vendor/nubia/cerro && git lfs pull`（`sm8650-common` 同理）；勿只改 Android.mk 里的 hash
- **对照**：ASCP `source/vendor/nubia/cerro/radio` 已是完整文件时可作 hash 对照

### 2026-08-21 — Voltage soong OOM：加磁盘 swap

- **症状**：soong_build memory stall → `signal: killed` / terminated
- **原因**：仅有 zram(~30G) 时压缩仍占物理内存，soong 峰值易 OOM
- **解决**：`/mnt/data/plasmaaosp-swapfile` 64G（ext4；勿放 btrfs `/var/tmp`）`swapon -p 10`；编译用 `mka bacon -j4`
- **命令**：`sudo swapon -p 10 /mnt/data/plasmaaosp-swapfile`

### 2026-08-21 — Voltage soong：libwfdservice AIDL V4 vs V5

- **功能 / 上下文**：`voltage_cerro` + `vendor/nubia/sm8650-common` prebuilt
- **症状**：`libwfdservice` depends on multiple versions: `android.media.audio.common.types-V4-cpp-source` and `…-V5-cpp-source`
- **最终原因**：A17 `libaudioclient`/`audioclient-types-aidl-cpp` 走 V5；blob Android.bp 仍声明 V4
- **解决方法**：`Android.bp` 中 `types-V4-cpp` → `types-V5-cpp`（见 `vendor/plasmaos/patches/voltage-a17/`）
- **注意**：勿套用 OnlyAOSP 相机/电源方案；这是纯 soong 依赖版本对齐

### 2026-08-21 — Voltage soong：缺 *.certificate.override

- **功能 / 上下文**：`voltage_cerro-cp2a-userdebug`；`vendor/voltage-priv/keys`
- **症状**：大量 `depends on undefined module "….certificate.override"`（art/wifi/permission 等）
- **最终原因**：`keys.mk` 声明了 PRODUCT_CERTIFICATE_OVERRIDES，但未跑 `keys.sh` 生成对应 `Android.bp` + pem/pk8
- **解决方法**：`cd vendor/voltage-priv/keys && ./keys.sh`（见该目录 README）
- **后续**：密钥勿提交到公开仓；本机生成即可

### 2026-08-21 — Voltage soong：automotive_vsock_proxy → cuttlefish_base

- **功能 / 上下文**：`voltage_cerro-cp2a-userdebug` soong bootstrap
- **症状**：`"automotive_vsock_proxy" depends on undefined module "cuttlefish_base"`
- **尝试过的方法**：`repo sync device/google/cuttlefish*`（结果：`slim.xml` 已 `<remove-project>`，repo list 无此项目）
- **最终原因**：Artist `slim.xml` 为省空间去掉 cuttlefish；A17 `platform_testing` 汽车代理仍 `defaults: ["cuttlefish_base"]`
- **解决方法（修订）**：恢复 cuttlefish 后删掉 stub；再缺 `device/generic/trusty`。Voltage 改用宽松 `slim-voltage.xml`（保留 cuttlefish/trusty，只裁模拟器/darwin 等）。
- **后续**：ASCP 仍可用原 `slim.xml`；Voltage 用 `slim-voltage.xml`

### 2026-08-21 — Voltage cerro lunch：缺 device/lineage/sepolicy/libperfmgr

- **功能 / 上下文**：`voltage_cerro-cp2a-userdebug`；`device/nubia/sm8650-common/BoardConfigCommon.mk:208`
- **症状**：`device/lineage/sepolicy/libperfmgr/sepolicy.mk: No such file or directory`
- **尝试过的方法**：确认 Voltage 树无 `device/lineage/`；`-include vendor/lineage/...` 可缺，硬 `include` 不可缺
- **最终原因**：nubia 设备树假设 Lineage sepolicy 仓在树内；VoltageOS 默认不带
- **解决方法**：`git clone -b lineage-24.0 LineageOS/android_device_lineage_sepolicy` → `device/lineage/sepolicy`；local_manifest `artist-patches/.repo/local_manifests/lineage-sepolicy.xml`
- **后续**：对照 OnlyAOSP 时勿照搬相机/功耗；先过 lunch/soong

### 2026-08-21 — VoltageOS clang：repo partial-clone / force-sync 毁掉工作树

- **功能 / 上下文**：`source-voltage` VoltageOS 17；`prebuilts/clang/host/linux-x86`
- **症状**：`Cannot initialize work tree` / `unsupported checkout state`；`--force-sync` 后 `clang_mb=1`
- **尝试过的方法**：
  1. 手动 depth-1 完整克隆再挂到 `.repo/projects`（结果：与 `project-objects` hooks 冲突）
  2. `repo sync --force-sync`（结果：工作树被清空）
- **最终原因**：repo 的 `blob:none` + 代理大包不稳定；force-sync 覆盖本地元数据
- **解决方法**：`local_manifests/zzz-remove-clang.xml` `<remove-project …/>` 让 `repo sync` 成功；**注意 remove-project 会删除该路径**，必须在 sync **之后**再手工 `git clone` clang。编译脚本在 device sync 后检测体积并自动补回。
- **后续**：编译流水线 `scripts/wait-sync-then-build-voltage-cerro.sh`；日志 `source-voltage-build.log`

### 复现 / 修订（2026-08-21 14:46）

- sync 已成功，但 `<remove-project>` 清掉了刚 clone 的 23G clang（`du: 无法访问 …`）。改为「先 sync、后装 clang」。

### 2026-08-21 — feature-mirrors 克隆因 cwd 被删全部失败

- **功能 / 上下文**：`docs/features/20260821-feature-mirrors.md`；续拉 uwu / InfinityX 依赖
- **症状**：`致命错误：无法读取当前工作目录: 没有那个文件或目录` + `remote helper 'https' aborted session`；`fetch-infinityx-feature-mirrors.sh` 报 `failed=12`
- **尝试过的方法**：
  1. 在 `reference/feature-mirrors/uwuaosp/frameworks/base` 内 `rm -rf` 后同 shell 继续 `git clone`（结果：getcwd 崩，后续所有 clone 连锁失败）
  2. Settings / Launcher3 在 cwd 崩前已用 `git fetch` 更新成功（~230M / ~89M）
- **最终原因**：后台脚本 cwd 落在即将被删除的空 clone 目录；删掉后该 shell 的绝对路径 cwd 失效，git https remote-helper 无法启动
- **解决方法**：所有 fetch 在仓库根 `cd /mnt/data/PlasmaAOSP` 执行；uwu 重试日志 `/tmp/fetch-uwu-frameworks-base.log`；IX 依赖重试 `/tmp/fetch-infinityx-deps-retry.log`
- **后续**：拉完后跑文档 §4 验收；勿在目标目录内 `rm -rf` 当前 cwd

### 2026-08-20 — liblx-osal missing linux/msm_audio.h

- **功能 / 上下文**：`CERRO_AUDIO_UAPI` / ASCP+Lineage generated_kernel_includes
- **症状**：`ar_osal_shmem_db.c:23 fatal error: linux/msm_audio.h file not found`
- **尝试过的方法**：
  1. sync `kernel/nubia/sm8650-modules`（结果：源码有头文件，gen 仍无 audio/）
  2. 对照 OnlyAOSP/aosp（结果：同样无 staging 脚本；主内核 headers_install 不含 out-of-tree UAPI）
- **最终原因**：CAF 通过 `generated_kernel_includes` 的 `-I .../usr/include/audio` 找头文件，但 SM8650 audio UAPI 在 `sm8650-modules/.../audio-kernel`，Soong 未装入 genDir
- **解决方法**：`patch_soong_audio_uapi.py` 在 headers_install 后 cp UAPI；`scripts/stage-audio-kernel-uapi.sh` 可即时灌入已有 genDir
- **后续**：重编 bacon；若 soong 重生成仍缺，确认 Android.bp 含 PlasmaOS AUDIO_UAPI 片段

### 2026-08-20 — cerro bacon 缺 kernel/nubia/sm8650-modules（msm_audio.h）

- **功能 / 上下文**：`custom_cerro-bp4a-userdebug` / `m bacon`；`source/.repo/local_manifests/cerro.xml`
- **症状**：编译失败，找不到 `msm_audio.h`（audio-kernel UAPI），根因是 `kernel/nubia/sm8650-modules` 未同步到 ASCP `source/`
- **尝试过的方法**：
  1. 确认 `cerro.xml` 已在 `source/.repo/local_manifests/`（结果：已在）
  2. `repo sync -c --no-tags` 三个项目：`sm8650` / `sm8650-devicetrees` / `sm8650-modules`（结果：成功）
  3. 备选：从 `source-lunaris/kernel/nubia/sm8650-modules` rsync（本次未用）
- **最终原因**：切到 ASCP 主线后只同步了部分 cerro 树；modules 仓库空缺导致 audio-kernel 头文件缺失
- **解决方法**：对上述三个 path 做 `repo sync`；验证 `kernel/nubia/sm8650-modules/qcom/opensource/audio-kernel/include/uapi/audio/linux/msm_audio.h`
- **后续**：完整 cerro 设备树/vendor 仍需按 `cerro.xml` 拉齐；bacon 可 resume

### 2026-08-20 — NebulaAIOS 2.0.13 thermal-engine 与现树相同

- **功能 / 上下文**：`CERRO_THERMAL_ENGINE_A16` / `extract-nebula-a16-camera-thermal.sh`
- **症状**：期望 A16 官方热配置更严以降温
- **尝试过的方法**：
  1. 从 9008 包 lpunpack `vendor_a.img` 抽出 `thermal-engine.conf`（结果：成功）
  2. 与 `source/vendor/nubia/cerro/.../thermal-engine.conf` 比 MD5（结果：完全一致）
- **最终原因**：当前 proprietary 热配置已是该代官方内容；发热主因更可能在 RR/perf/相机 cpuset
- **解决方法**：仍保留 overlay 与开关便于重放；降温依赖 OP12 idle timer + thermal FPS 120 + cpuset 0-5
- **后续**：`/home/rong/nebula-a16-work` 约 24G 可删；相机 A16 blob 已 staging 并可选写入

### 2026-08-20 — cerro 类原生掉帧：对齐 OP12 设备树差异

- **功能 / 上下文**：`docs/features/20260820-cerro-device-opt.md`；对照 `reference/device-trees/op12-*`
- **症状**：类原生相对一加 12 肉眼掉帧；轻负载发烫；相机随 ROM 变新更不稳
- **尝试过的方法**：
  1. 对比 cerro vs OP12 phase duration / peak 120（结果：两边相同，不是主因）
  2. 对比 `vendor.prop`（结果：cerro 缺 idle/power timer，`smooth_motion=0`，`gl_backpressure` 关，无 scroll_opt/framepacing/perf XML）
  3. 风扇相关（结果：Z60U 无风扇，放弃）
- **最终原因**：设备树 SF/perf 配置落后于同平台 OP12；相机 blob 仍为 NebulaAIOS 1.0.26（A15）对 A16 类原生
- **解决方法**：
  - `vendor/plasmaos/device/cerro-opt/` + `apply-plasma-cerro-device-opt.sh`
  - 默认开启 OP12 SF/perf、thermal FPS→120、camera cpuset 0-5
  - A16 thermal/camera 经 `extract-nebula-a16-camera-thermal.sh` 后可选开启
- **后续**：真机对比 OP12 滑动；A16 extract 需 `lpunpack` + 足够磁盘；魔改 GPU `.so` 默认关

### 2026-08-20 — 主线基线由 Lunaris 切换为 ASCP

- **功能 / 上下文**：仓库布局 / `AGENTS.md` / `scripts/init-source.sh`
- **症状**：用户要求把 Lunaris 与 ASCP 位置对调，基底改为 ASCP
- **尝试过的方法**：
  1. 确认 `source/`≈100G（Lunaris）、`source-ascp/`≈263G（ASCP）后同文件系统 `mv` 交换
  2. 检查 ASCP 树是否已有 `device/nubia/cerro`（结果：无；需 local_manifests）
- **最终原因**：此前主线脚本与文档默认 Lunaris；ASCP 只是旁路参考树
- **解决方法**：
  - `source-ascp/` → `source/`（ASCP 主线）
  - `source/` → `source-lunaris/`（Lunaris 参考）
  - `init-source.sh` / `resume-sync.sh` 改为 `ascp-oss/manifest` @ `sixteen-qpr2`
  - 新增 `scripts/sync-ascp-upstream.sh`；`sync-lunaris-upstream.sh` 默认指向 `source-lunaris/`
  - 把 `cerro.xml` / `slim.xml` 拷入 `source/.repo/local_manifests/`
  - 更新 `README.md`、`AGENTS.md`、换机文档与 `build-cerro.sh`（`LUNCH_TARGET` 可覆盖）
- **后续**：
  - 需对 ASCP `repo sync` 拉齐 cerro 设备树（当前 ASCP `device/nubia` 可能仍缺）
  - 原 Lunaris 专用 lunch `artist_cerro-bp4a-userdebug` 在 ASCP 上可能不存在，要补产品 mk 或改 `LUNCH_TARGET`
  - 现有 Artist 补丁链按 Lunaris 路径写的，迁 ASCP 后需逐个重锚并记 TROUBLESHOOTING

### 2026-08-20 — 建立固定排障日志

- **功能 / 上下文**：仓库工作流（`AGENTS.md`）
- **症状**：过往困难只留在聊天和零散文档里，上游更新或换 agent 后无法快速复用
- **尝试过的方法**：
  1. 依赖 `docs/qs-panel-expansion-squish-animation.md` 等单功能长文夹带排障（结果：难检索、不统一）
  2. 依赖 `backups/migration-*/` 聊天归档（结果：不是给 agent 用的结构化日志）
- **最终原因**：没有强制的单一排障文件和工作流
- **解决方法**：新增本文件；`AGENTS.md` 要求每次踩坑追加
- **后续**：旧聊天里的坑按需迁入，不必一次性搬完

## 2026-08-20 — system_ext_sepolicy.cil neverallow bootloader_prop
- **Symptom**: `neverallow ... bootloader_prop` vs `device/lineage/.../system_server.te set_prop(system_server, bootloader_prop)`
- **Cause**: ASCP `system/sepolicy/private/init.te` only exempts `init`; Lunaris also exempts `system_server`.
- **Fix**: `neverallow { domain -init -system_server } bootloader_prop:property_service set;` (+ vendor patch under `vendor/plasmaos/patches/system_sepolicy/`).

## 2026-08-20 — libgralloccore VmMem undeclared
- **Symptom**: `gr_dma_mgr.cpp: error: use of undeclared identifier 'VmMem'`
- **Cause**: ASCP `hardware/qcom-caf/sm8650/libstubs` provided empty `vmmem.h` / stub `libvmmem`; real tree `vendor/qcom/opensource/libvmmem` missing.
- **Fix**: copy Lunaris `vendor/qcom/opensource/libvmmem` via `scripts/apply-libvmmem.sh`; clear stub Android.bp.

## 2026-08-20 — audio UAPI __user compile error
- **Symptom**: `devdep_params.h: __s32 __user *data; error: expected ';'`
- **Cause**: staged raw audio-kernel UAPI into userspace includes; `__user` is kernel-only.
- **Fix**: `stage-audio-kernel-uapi.sh` strips `__user`/`__force`/`__iomem` after copy (also in soong generator cmd).

## 2026-08-20 — audio UAPI __user reappeared after soong regen
- **Cause**: Android.bp inline `sed` used `\\\\b` → shell saw literal `\\b`, so `__user` never stripped; regen overwrote staged headers.
- **Fix**: `vendor/lineage/tools/strip_audio_uapi.sh` called from generated_kernel_includes cmd (+ `scripts/stage-audio-kernel-uapi.sh`).

## 2026-08-20 — dtb.img ufdt missing dsi_bf068 symbol
- **Symptom**: `ufdt_overlay_do_fixups(): Couldn't find 'dsi_bf068_rm692h0_6p8_plus_dsc_cmd' symbol in main dtb` while building `dtb.img`
- **Cause**: ASCP `merge_dtbs.py` `create_adjacency` used `if dt == symbol_dt` (self-edge only); topo sort never put `zte-lcd-supply-cerro` before `zte-cerro-overlay` (touch `panel=<&dsi_bf068...>`).
- **Fix**: restore Lunaris-style consumer→provider edges in `create_adjacency` (vendor copy: `vendor/plasmaos/lineage-tools/merge_dtbs.py`).

## 2026-08-20 — merge_dtbs list_props dropped last fixup
- **Cause**: `list_props` used `splitlines()[:-1]`, dropping final `__fixups__` property (`dsi_bf068_rm692h0_6p8_plus_dsc_cmd` on zte-cerro-overlay).
- **Fix**: keep all non-empty lines; with corrected `create_adjacency`, lcd overlay sorts before cerro touch.

## 2026-08-20 — camera.qcom check_elf missing allocator-V1-ndk
- **Symptom**: `DT_NEEDED "android.hardware.graphics.allocator-V1-ndk.so" is not specified in shared_libs`
- **Cause**: A16 camera.qcom.so needs V1-ndk; Android.bp only listed V2-ndk.
- **Fix**: add `android.hardware.graphics.allocator-V1-ndk` to `vendor/nubia/cerro` `camera.qcom` shared_libs.

### 修订 — camera.qcom V1+V2
- Adding both V1-ndk and V2-ndk to shared_libs fails Soong (`depends on multiple versions of the same aidl_interface`).
- Use `check_elf_files: false` on `camera.qcom` instead; keep V2 in shared_libs (also pulled via libcommonchiutils). Ensure V1 .so is still installed by the graphics allocator package.

## 2026-08-20 — bulk camera/vendor prebuilt check_elf_files false
- Many A16 cerro proprietary `.so` DT_NEEDED `allocator-V1-ndk` while also linking V2 via other deps; Soong rejects both in shared_libs.
- Applied `check_elf_files: false` to remaining `cc_prebuilt_library_shared` in `vendor/nubia/cerro/Android.bp` (~90 modules).

## 2026-08-21 — NubiaCamera preview: missing vendor `libtensorflowlite_gpu_jni.so`
- **Symptom**: Stock `com.android.camera` opens cam 4 → provider SIGSEGV / `create capturesession failed`; `libmfnr_network.so dlopen failed`; `libyuv_sr.so` needs `libtensorflowlite_gpu_jni.so`.
- **Cause**: PlasmaOS previously dropped vendor `libtensorflowlite_gpu_jni` (“axion-sdk provides it”). Axion installs to **/system/lib64**; CamX ZTE nodes load from **vendor** namespace → not visible.
- **Live fix**: `adb remount` + copy `/system/lib64/libtensorflowlite_gpu_jni.so` → `/vendor/lib64/`.
- **Build fix (2026-08-21)**: restore `libtensorflowlite_gpu_jni_vendor` (`stem: libtensorflowlite_gpu_jni`, `soc_specific`) in `vendor/nubia/sm8650-common/Android.bp` + `PRODUCT_PACKAGES`; point CamX `shared_libs` at it. Do **not** delete this again as “duplicate of axion”.
- **Do not**: replace `camera.qcom.so` with `camera.qcom.sm8650.so` alone (missing `GetResourceCost`).
- **NubiaCamera APK**: updated from NebulaAIOS 2.0.13 → `versionName=11.0.001-master_newUI.2603241205` (was `…2509170904`). Backup: `backups/nubia-camera-pre-nebula2013-20260821/`. Extract/apply: `extract-nebula-a16-camera-thermal.sh` + `YES_CAMERA_A16=1`.
- **Optional**: `libcsextimpl.so` still missing for `CameraServiceExtFactory` — not required for basic preview.

## 2026-08-23 — Lunaris 桌面已换但长按菜单仍是 Voltage 风

- **Symptom**: 热推/刷入 Lunaris Launcher3 后，桌面布局变了，长按图标菜单仍是 Voltage 扁平 Compose 样式，无 Lunaris 分层 + 模糊。
- **Cause**:
  1. Lunaris `@17` 默认开 `expandableLongPressMenu`（与 Voltage/AOSP 同款 Compose 菜单）；Lunaris **16.2** 才有 View 分层 + `applyPopupBlurBackground`。
  2. `@17` 的 `QuickstepBackgroundBlurHelper` 删掉了 popup 模糊 API。
  3. `vendor/voltage/overlay/common/packages/apps/Launcher3` 在编译期 merge 进 APK；设备上还有 `Launcher3QuickStep__voltage_cerro__auto_generated_rro_product` 类 RRO。
  4. **只热推 APK** 若 APK 在未 disable overlay、未打 popup 补丁前编译，菜单不会变。
- **Fix**（真相源 `apply_plasma_lunaris_popup.py`，挂 `apply-plasma-lunaris-launcher.sh`）:
  1. 强制 legacy View 菜单（关 Compose expandable menu）
  2. 从 Lunaris 16.2 移植 popup blur helper + `ArrowPopup` 钩子
  3. apply 时 rename Voltage Launcher3 overlay 目录为 `Launcher3.voltage-plasma-disabled`
  4. 重编 `m Launcher3QuickStep` 后再热推/刷机
- **Hot-push 坑**: `/data/adb` bind → SELinux 拒 priv_app；`system_ext` 满 → 半截 cp 丢包名。用 `/data/local/tmp` + `chcon system_file` + remount 全量 cp +  reboot（见 `scripts/hotpush-launcher.sh`）。

## 2026-08-24 — 只要 Lunaris 菜单、桌面仍用 Voltage

- **需求**: 模糊有了，但菜单仍是 Voltage Compose 竖排（应用信息/微件/移除…）；不要整包换 Lunaris 桌面。
- **Fix**: `PLASMA_VOLTAGE_LAUNCHER_POPUP=1`（默认），`PLASMA_LUNARIS_LAUNCHER=0`。`restore-voltage-launcher3.sh` 恢复 Voltage 树后 `apply-plasma-voltage-launcher-popup.sh` 只改长按菜单（关 Compose、blur、有 deep shortcut 时图标条分段）。保留 Voltage overlay。
- **验证**: `strings.xml` 应用名回到 `Launcher3`；重编 `Launcher3QuickStep` + `hotpush-launcher.sh`。

## 2026-08-24 — Voltage 桌面热推后闪崩 ComplexColor

- **Symptom**: `QuickstepLauncher` 启动即崩；`Can't convert to ComplexColor: type=0x2`。
- **Cause（连锁）**:
  1. `DeleteDropTarget`：`DropTargetButton` 继承 `TextAppearance.DeviceDefault`，父布局 `HomeScreenElementTheme` 把 `textColorPrimary` 设成 `?attr/workspaceTextColor`。
  2. 修完后下一处：`search_container_all_apps` 的 `android:textColorHint="?attr/allAppsSearchTextColor"`（type=0x2）。
  3. API 37 上 `TextView` 读 ColorStateList 时无法把未解析的 attr / 动态 system 色当 ComplexColor。
- **Fix**（`apply_plasma_lunaris_popup.py`）:
  - `DropTargetButtonBase` parent → `@android:style/Widget`；去掉 `drop_target_bar` 的 `HomeScreenElementTheme`
  - `drop_target_text` / v31 accent / v34 `system_on_surface*` 改实色
  - `search_container_all_apps` textColor / textColorHint 改实色 hex
  - `HomeScreenElementTheme` 的 `textColorPrimary/Secondary` 改 `@color/workspace_text_color_light`；layout/drawable 里 `?attr/workspaceTextColor|AccentColor|*ShadowColor` 改实色
  - QuickSpace `DoubleShadowTextView`：`launcher:ambientShadowColor` / `keyShadowColor` 改 `#40000000` / `#89000000`；`QuickSpaceText` style 同步
  - `ItemInfoMatcher.getCloneUserId()` 包 `SecurityException`（热推 priv-app 缺 `QUERY_USERS` 时不崩）
- **勿用 `pm install -r` 推 Launcher3**：会把包迁到 `/data/app`，privapp 白名单里的 `QUERY_USERS` 不生效 → `SecurityException: query user`。只用 `hotpush-launcher.sh`（remount system_ext 覆盖）。
- **验证**: 热推后 `pidof com.android.launcher3` 有进程；logcat 无 `FATAL EXCEPTION` / `ComplexColor` / `SecurityException.*QUERY_USERS`。

