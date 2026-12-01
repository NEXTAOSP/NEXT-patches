# AuroraLynx Material 3 Expressive

AuroraLynx 的 Rust recovery 提供 Material 3 Expressive 和 Miuix。两种风格均可独立选择浅色或深色，使用现有 recovery 设置文件保存。MD3E 设有设备状态、常规刷机、高级刷机和设置四个主页面。界面参考 [SukiSU Nova 的浮动导航](https://github.com/SukiSU-Nova/SukiSU-Nova/blob/1439545f12bffe0263690ba862139b70ee5f20cf/manager/app/src/main/java/com/sukisu/nova/ui/component/bottombar/BottomBarMaterial.kt) 和 [分段控件](https://github.com/SukiSU-Nova/SukiSU-Nova/blob/1439545f12bffe0263690ba862139b70ee5f20cf/manager/app/src/main/java/com/sukisu/nova/ui/component/material/SegmentedList.kt)。

## 功能

- 设备状态显示数据解锁状态、槽位、电量、OTA 合并状态和当前系统。MD3E 状态栏电池按 Android 17 SystemUI Compose `UnifiedBattery` 绘制：24×13 圆角壳体、右侧极柱、电量从左填充、数字为 SVG 字形、充电闪电叠在右缘。
- 常规刷机从本机、USB 或 ADB 进入现有安装流程。本机和 USB 的文件选择器在此入口筛选 ZIP。系统更新和 recovery 更新页均可进入 WLAN。备份、恢复和设备操作沿用现有流程与确认。
- 高级刷机分开提供提取分区和刷入分区入口。后者的本机和 USB 选择器筛选 IMG，复用现有镜像解析、目标分区选择和滑动确认。在此页也可以挂载、管理离线 Root 模块、切槽和使用维护工具。
- 设置集中提供 WLAN、外观、显示与振动、语言与时区、USB 文件传输、关于和恢复凭据。WLAN 入口共享扫描、开关及连接状态。
- MD3E 的外观页可切换风格和深浅色，选择默认颜色、手动六位种子色或壁纸取色。PNG、JPEG 和 WebP 可从本机或 USB 导入。Recovery 按实际屏幕裁切范围用 Celebi（最多 128 色）和 Score 提取种子，再按 Tonal Spot 2025 派生色板。壁纸与取色来源分别设置。卡片和底栏透明度可在 0–35% 调整，默认 15%。
- 壁纸解码限制为 24 MiB、32 MP、边长最多 8192 像素。Recovery 将归一化副本写入自己的存储目录，文件同步后更新设置引用。图片不可用时沿用保存的种子色和纯色背景。移除壁纸保留手动种子色，恢复默认重置所有外观选项。
- 控件动画对齐 SukiSU Nova 的 Material 3 Expressive，按压用 Material 的状态层而不是缩放。列表和卡片从手指按下处扩散一层 10% 的涟漪：225 ms 铺满到最远角、75 ms 淡入、抬手 150 ms 淡出，裁在卡片自己的圆角里。键盘键、圆形按钮和返回/搜索按钮仍按下时按弹簧收到 0.97。开关轨道 52×32 dp，手柄关时 16 dp、开时 24 dp，按住时到 28 dp 并带 40 dp 状态层；关时轨道有 2 dp 描边，手柄里是勾或叉，行程和尺寸都走快速空间弹簧（阻尼 0.6、刚度 800）。滑块按 Compose 的 Expressive 滑块：16 dp 轨道，靠手柄一端 2 dp 圆角、外端 8 dp，4×44 dp 手柄按住在 100 ms 内收到 2 dp（不画状态层），间隙为 6 dp 加半个当前手柄宽，远端 4 dp 停止点用 onSecondaryContainer。滑动确认的 4×44 手柄和手指共用同一段行程，按住时无回弹地收到一半宽，并带上一层状态色。勾选弹出，分段选项的指示条滑到新选项。返回、搜索和顶栏圆形按钮同样回弹。外观里的「减少动态效果」会跳过这些弹簧，Miuix 保持原有按压变暗。输入框使用 16 dp 圆角和强调色指示条，进度条为 16 dp 圆角轨道。
- 侧滑返回按 Android 17 的预测式返回动画：手指从屏幕边进入超过 8 dp 后，当前页随手缩小到 0.85，右边缘离屏幕边 8 dp，圆角取屏幕圆角；下面那页从 96 dp 外以 0.95→0.85 进入并压暗（浅色 0.2、深色 0.8），手指上下移动带出 1/20 屏幕高度的视差。越过 56 dp 抬手后，当前页在 450 ms 的强调减速里回到 1.0、滑出 96 dp，并在前 20% 内淡出，目标页同时扩到整屏、压暗淡掉；没越过则用刚度 1500 的临界弹簧弹回。经过阈值时振动一次。实现在 `app/nav.rs` 的 `BackSwipe`、`begin_swipe`、`swipe_shots` 与 `canvas.rs` 的 `Canvas::back`，合成一帧在主机上约 13 ms（1116×2480）。
- 主题包、外观组件和主题商店接口的移植范围见 [SukiSU 主题移植](20261124-auroralynx-sukisu-theme.md)。
- 壁纸取色与 Android `WallpaperColors` 同一路径：可见区域抽样后用 Celebi 分成最多 128 色，再由 Score 选出种子，按 Tonal Spot、`SPEC_2025`、对比度 0 派生色板。这与 SukiSU 默认的 `PaletteStyle.TonalSpot` 和 `SPEC_2025` 一致。卡片用 `surfaceContainer`，以便在纯色表面上仍能和背景分开；SukiSU 的卡片角色是 `surfaceBright`，两者种子相同，卡片明度不同。

## 重放与验收

1. 运行 `bash scripts/fetch-skyward.sh`，确认固定基线和当前补丁栈可以重放。从命令输出进入 Rust 源码目录，执行 `cargo test --locked -p skyward-ui -p skyward-preview`。
2. 执行 `cargo run --locked -p skyward-preview -- <输出目录> --style-matrix --lang zh-Hans --wallpaper <样图>`。检查四种风格与深浅色组合、四个首页、外观页、分区页，以及导航变换的定时帧。带壁纸的预览由 Rust 的实际合成路径生成。
3. 按 [Recovery 构建与排障](20261122-skyward-recovery.md) 构建 Cerro recovery，记录 ELF、镜像哈希、体积和签名。只有设备、槽位、镜像兼容性与回滚路径确认后，才开始真机操作。
4. 真机分别验证开机解锁帧、四组合切换与重启保存、硬件键和触控、低电和充电、不同明暗的壁纸、导入失败及回退、WLAN、MTP 和分区操作的确认。核对首帧耗时、峰值内存和导航响应，完成后记录逐机结果。

## 发布仓库

项目后续的发布仓库为 [AuroraLynx-Recovery/AuroraLynx-Recovery](https://github.com/AuroraLynx-Recovery/AuroraLynx-Recovery)。2026-11-23 创建为私有空仓库，GitHub 返回唯一拥有仓库访问权限的账号为 `ycrrongos`，未添加团队。发布物应从 AuroraLynx 的可重放源码生成，并保留上游许可及版权。GitHub 凭据由本地持有，不写入代码、配置、构建结果或提交。

## 2026-11-24 Cerro 自刷候选镜像

产品为 `uwu_cerro-cp2a-userdebug`，镜像为 `out/auroralynx/cerro-20261124-md3e/recovery.img`，大小 104857600 字节。构建退出码为 0，AVB 校验通过。解包提取的 AArch64 Recovery ELF 与 staging 文件逐字节匹配，二进制含 AuroraLynx 和 Material 3 Expressive 界面字符串。370 项宿主测试通过，其中包含从 Miuix 切入 MD3E 再切回的交互测试。

- 镜像 SHA-256 为 `783ab6266e6a88a60c94877b3689766a01a6ada3c1429fcf9c15fe0955bf38c8`。
- 包内 `/system/bin/recovery` SHA-256 为 `24e3db530e70b6d79ca28e7db4f656f31d7dca328a2a348345c08cf25391f13c`。
- Miuix 的「设置」页在振动设置下方显示「界面风格」。选择 Material 3 Expressive 后切换到四栏界面。Cerro 由用户自刷，真机结果待记录。

## 2026-11-24 子页面修复候选

修复文件列表的语义配色和图标、键盘与数字确认键前景色、关于页布局、子页面壁纸合成，以及弹簧首次经过目标时提前结束的问题。原生预览器和逐帧示例补齐 VNC 上下文。当前源码与独立合并目录分别通过 384 项宿主测试，ARM64 检查通过。扩展截图保存于本地 md3e-validation/all-page-native。

Cerro 产品构建退出码为 0。候选镜像位于 out/auroralynx/cerro-20261124-md3e-secondary/recovery.img，AVB 校验通过，解包 ELF 与 staging 逐字节一致。镜像 SHA-256 为 a109bda47b94a6c9e261078cacb1194550fbb8038247345bd54708507280ad16，包内 ELF SHA-256 为 63c49c10467f83723d2433652a9eab08a8ed4362ecc6a0b90c8b7f62be546162。真机验收尚未进行。

修复已推送 codex/md3e-secondary-fixes 分支，提交 301b8eeb9dc4b9856c4d9fd7cbf3ce0a7231cace。main 同时有其他提交，独立合并测试通过，向 main 的推送因远端继续更新而被拒绝。

2026-11-24 后续整合已推送 main，远端核对提交为 07eb7ca296bfc3b3794351aaf13774710c83a98f。整合保留并行维护提交，重新执行 384 项宿主测试通过。原生截图矩阵增加关于、文件、安装、清除、挂载、语言、WLAN、备份和重启目的页，含浅深色与壁纸。

仍需完成不同壁纸的文本与控件对比度测量、窄屏长译文验收，以及用户设备上的重启持久化、输入、连接与回滚验收。76 张截图包含主页面、上述目的页和导航定时帧，不能代表所有 recovery 操作状态均已视觉验收。

## 2026-11-25 按压涟漪、开关/滑块修正与 Android 17 预测式返回

上一轮把实验控件动画归档后，本轮按用户列出的问题把它接回并逐项修正：卡片按压改为 Material 状态层，不再缩到 0.97；开关在按压与切换过程中持续重绘且尺寸/颜色按 M3 Expressive；滑块按 SukiSU 的 Expressive 几何重画，消掉手柄与轨道重叠造成的拖影；侧滑返回改为 Android 17 的预测式返回。补丁为 `vendor/auroraos/skyward-devices/patches/0138-md3e-press-ripple-and-predictive-back.patch`，`scripts/fetch-skyward.sh` 从 0001–0138 重新物化后 `cargo test --locked -p skyward-ui -p skyward-preview` 通过 395 项。

- 按压涟漪：状态层从手指处扩散，225 ms 铺到大圆角最远角、75 ms 淡入、抬手 150 ms 淡出，裁在卡片圆角里（`Canvas::ripple`，`row_corners` 找出所在卡片的圆角）。不再缓存“按下快照”缩放，开关/滑块动画不会被旧快照盖住。
- 开关：52×32 dp 轨道（关时 2 dp 描边）、手柄 16/24/28 dp、40 dp 状态层、勾/叉 16 dp；行程与尺寸用阻尼 0.6、刚度 800 的快速空间弹簧。按住由 `MotionCue::switch_press` 驱动，不再依赖整行按下。
- 滑块：按官方 Compose 几何重做——16 dp 轨道、靠手柄端 2 dp 圆角、外端 8 dp、4×44 dp 手柄按住 100 ms 收到 2 dp、间隙 6 dp 加半个当前手柄宽、远端 4 dp 停止点（`onSecondaryContainer`），不再画 20×56 dp 状态层。顺带修正 `Canvas::fill_round_rect_ends` 的半径含义：文档写的是两端半径，实现却按上下取，滑块的轨道因此一半 8 dp、一半 2 dp；现在按左右两端取值，并补了单元测试。
- 预测式返回：`BackSwipe` 在拖动时保留前后两页，按 Android 17 的 Windows 侧滑参数合成（`Canvas::back`）：前页 1.0→0.85、右移 (1−0.85)/2·W−8 dp、屏幕圆角、后页 0.95→0.85 从 96 dp 进入、0.2/0.8 压暗、手指纵向带 1/20 屏高视差；抬手后 450 ms 强调减速（前页回到 1.0、外移 96 dp、前 20% 淡出；后页扩满、压暗淡出），未过阈值以刚度 1500 临界弹簧弹回。
- 二级返回同样生效：每个被打开的页面按栈深保留一份画布（`App::unders`），第一次返回后下一次侧滑仍能画出它下面的页面，不再退回旧的边角提示。
- 主机制作的定时帧在 `motion_shots` 示例（`--bench` 单独计时合成），四组场景覆盖按下、开关、滑块、越过/未越过阈值的侧滑。1116×2480 下整帧合成中位约 13 ms，整轮侧滑帧中位约 6 ms。
- arm64 overlay 构建通过（`scripts/build-skyward.py --device cerro --arch arm64`，退出码 0），帧示例保存在 `out/auroralynx/motion-20261125/`。
- 构建：`uwu_cerro-cp2a-userdebug` 的 `otapackage` 于 2026-11-25 19:13 起以 `-j12`、不换页构建成功（47 分 19 秒，`out/target/product/cerro/uwu_cerro-ota.zip`，增量 1795605208）。此前 94% 卡在 `AuroraInterconnect.apk` 的 uses-library 校验，已在 `vendor/auroraos/interconnect/nectarlink/Android.bp` 声明两个 AndroidX window 可选库，见排障记录。随后以 `--skyward recoveryimage` 起 Cerro recovery 构建。
- 未做：Cerro recovery 镜像的真机刷入与逐项验收（手感、深浅色、二级返回、Miuix 对照）；当前无 adb 设备。

## 2026-11-25 全页底栏与 Miuix 主页走 MD3E 布局

补丁 `vendor/auroraos/skyward-devices/patches/0139-md3e-pages-everywhere-dock.patch`。`bash scripts/fetch-skyward.sh` 物化到 `c7093cfd…` 后 `cargo test --locked -p skyward-ui -p skyward-preview --lib` 通过 **393** 项。

- Home / Advanced / Settings 两种风格都走 `material_home` / `material_advanced` / `material_settings`。Miuix 仍用自己的配色和字体，metrics（含 `dock_h`）与 MD3E 共用。旧 Miuix 三页留在 `legacy_miuix_*`（`#[allow(dead_code)]`），说明在 `experimental/legacy_miuix_pages.rs`。
- 底栏出现在几乎所有 recovery 页面：`dockable` 仅排除 Fastboot（预 recovery 按键环绕自己的选项）。已有页面底栏（文件管理器、选目录）叠在目的栏之上。键盘、数字键盘、终端和 VNC 按 `Theme::dock_top()` 抬到底栏上面。
- `opened()` 按 MD3E 目的图走 tab 再 `Open`：刷机/解密/WLAN 在 Regular，挂载/文件/终端在 Advanced，语言/显示在 Settings 子页；双系统入口在 Home（`dual_boot` 时）。常规刷机的 ZIP 选择器仍不列出 `.img`（镜像从分区刷入进）。
- 未做：Miuix 底栏与新主页的截图矩阵、真机验收；本轮 recovery.img 需重编后才含 0139。

## 2026-11-25 MD3E 电池改为 Android 17 UnifiedBattery

补丁 `vendor/auroraos/skyward-devices/patches/0140-md3e-android17-unified-battery.patch`。此前 MD3E 状态栏电池移植的是 2024 年 `BatteryLayersDrawable`（24×14、极柱在左、电量从右填充、字体数字），和 Android 17 SystemUI 实际图标不一致。

本轮按 `BatteryFrame` / `BatteryGlyph` / `BatteryColors` / `UnifiedBattery` 重画，仅作用于 MD3E 状态栏；Miuix 仍用原来的电池。`bash scripts/fetch-skyward.sh` 物化到 `95eca53a…` 后 `cargo test --locked --offline -p skyward-ui -p skyward-preview` 通过 **397** 项（含 4 项电池几何/配色测试）。


## 2026-11-26 底栏、返回手势与卡片修正

随 [0141 补丁](../../vendor/auroraos/skyward-devices/patches/0141-unified-flash-and-navigation.patch) 重放。底栏单独合成在页面转场之上，页面滚动范围保留底栏高度，页面下方的操作条仍可叠在目的栏上。Miuix 恢复上游波纹和箭头，主页面底栏的选中胶囊随切页滑动，卡片图标使用带渐变的彩色底。MD3E 保留单色图标，分组首行和末行分别按上、下边缘画大圆角，并恢复拖动预览上一页、松手完成或回弹的预测式返回。默认启用动画，减少动态效果设置仍可关闭页面转场。两种主题的真机视觉及手感待验收。

主机渲染核对了两种主题的高级页、打开挂载页和拖动返回三种状态。验证覆盖分组上下圆角、彩色和单色图标分离、转场中的前景底栏及 MD3E 上一页预览。

### 滑块、共用控件动画与键盘底栏

[0142 补丁](../../vendor/auroraos/skyward-devices/patches/0142-shared-controls-and-keyboard-dock.patch) 将滑块尺寸按主题分开。MIUIX 恢复 Skyward 的 27.5 dp 胶囊和 18.7 dp 白色圆形手柄，MD3E 沿用自己的轨道和竖手柄。开关和勾选从共用控件登记的状态变化自动启动过渡，包含挂载等由后台更新的状态，不再为每个界面操作维护动画清单。两套主题共用动画时序，各自保留绘制和颜色。

MIUIX 目的栏保留下缘间距。字母键盘和数字键盘出现时，统一由前景合成替换目的栏，键盘在屏幕底部收尾。关闭键盘时反向过渡，开启「减少动态效果」时直接切换。

399 项界面主机测试通过。主机截图核对了两套主题的底栏、过渡帧和键盘收尾。Cerro 的 `recoveryimage` 构建成功，100 MiB 镜像通过 AVB 校验，解包的程序与本次 arm64 编译产物一致。真机手感待验收。

2026-11-27，0143 补丁将 MD3E 返回和顶部操作按钮的底色统一为卡片背景。助手页与 VNC 页按当前输入目标选择光标，切换输入框重置光标闪烁；共用输入框的返回布局高度增加卡片间距，避免相邻控件贴合。399 项界面主机测试通过，补丁重放通过，本轮尚未重新生成 recovery 镜像。

2026-11-27，0144 修复 Travel::spring_to 在目标不变时仍每帧重设起点的问题。手柄和开关按压弹簧现在可以正常收敛并停止重绘。回归测试验证连续更新相同目标仍保持最初时间并完成弹簧。401 项界面主机测试通过；真机帧耗时尚未测量。
