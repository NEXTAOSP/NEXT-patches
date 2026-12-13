# PrismEngine（原 OpenMIUI）状态快照

> 每次对话开工前扫一眼；重要结论追加时间线，禁止只靠聊天记忆还原项目。

## 当前状态（2026-11-28 架构重定位快照）

- **产品新定位**：正式更名并重定位为 **PrismEngine** —— 面向类原生 Android（AOSP / uwuAOSP 与第三方 Compose 应用）的**无头语义 UI 与可编程主题架构引擎**。
- **许可与模块战略**：全仓统一纯 **Apache-2.0**；拆分为 `:prism-core`（无头语义原语 + 纯净零捕获 MD3E 默认基线）、`:prism-runtime`（布局拓扑配方引擎 + Zero-GC Motion VM 动画函数微内核 + 交互状态图 + `.prism` 包协议）、可选插件 `:prism-materials-glass` / `:prism-importers-legacy`，以及 100% 基于 `:prism-core` 自举重写的 `:prism-studio`（按路线图彻底清退旧版 SukiSU GPL 派生代码）。
- **核心标杆目标**：同一语义宿主应用零业务代码改动，可在 `md3-expressive`（默认分组列表+底栏）与 `win10-metro`（横向 Panorama 枢轴 + 动态磁贴网格 + 触点感知 3D Tilt + Turnstile 转场）等截然不同的 UI 架构间无缝切换，且非玻璃主题保持 0 层离屏捕获、稳跑 120fps。
- **当前进度**：**M0 全套顶层纲领、核心架构规范（`docs/prism-engine-architecture.md`）与重构路线图（`docs/prism-refactoring-roadmap.md`）已完成**；应用代码与 Gradle 模块尚未修改，等待用户审阅确认后启动 **M1 代码重构**。下方保留原 `OpenMIUI` 阶段完整历史记录供资产迁移溯源。

## 时间线

| 日期 | 事件 |
|------|------|
| 2026-10-22 | 酷安调研 + UI 库优先架构 |
| 2026-10-22 | skills / gate / hooks / git init / AGENTS |
| 2026-10-23 | 一版 P0 Studio 真机回归后，用户决定清空重做 |
| 2026-10-23 | Git 纪律：改代码 → 小提交；阶段完成 → 大提交（重要性）；push 仍需明示 |
| 2026-10-23 | P0 重做完成：assembleDebug + OP12 安装；DoD 勾选 |
| 2026-10-23 | 用户嫌 UI 与 SukiSU 差距大 → 移植液态底栏/阻尼拖拽/Pager/毛玻璃到 design-kit/shell |
| 2026-10-23 | 主题设置全量进 tokens；壳/Studio 全读 Kit；ThemeSettingsTab |
| 2026-10-23 | 主题页按 SukiSU 重排（预览+TabRow+分类）；修色模式跟 Miuix scheme；OP12 测深色/Monet/经典底栏 PASS |
| 2026-10-23 | 种子色 OverlayDropdown 一点回桌面 → 改色块网格；错标系统默认修复；预览色点+分类标题；色/模糊/底栏矩阵 PASS |
| 2026-10-23 | AGENTS §6.1：真机须覆盖全部功能区域（壳/工作室/预览/主题/关于+交叉） |
| 2026-10-23 | 全区域验收：Toast 盖底栏；全部 OverlayDropdown 回桌面；Pager 抢滑块；Catalog 白块无边 → 均已修并复测 |
| 2026-10-23 | Overlay「回桌面」真根因：`No NavigationEventDispatcher` FATAL（非 Pager CLOSE）；升 activity 1.13 + navigationevent；下拉 PASS |
| 2026-10-23 | `onStop` flush + force-stop 后 About：`colorMode=monetDark · floating=true`；底栏 minWidth=76.dp；AGENTS 补进程回归/禁替换/查 crash |
| 2026-10-23 | COUI 切片：assets/`coui-inspired` + 工作室「试用」；真机整页跟随绿强调/经典底栏 PASS（非官方 COUI） |
| 2026-10-24 | AGENTS / gate / coolapk / android-rea：禁止闭源进树时须**优先检索同类开源替代**，再 REA/自研 |
| 2026-10-24 | Git：**自动小提交、勿问**；仅 push 需明示（覆盖「等用户要求再 commit」） |
| 2026-10-24 | `docs/mi-theme-adaptation-roadmap.md`：六步路线；SystemUI=延后可做；MarkUI 酷安摘记（开源未知；结构参考 Eikanya/Miui-theme） |
| 2026-10-25 | `马克笔UI/` 就位（gitignore）；解包 12 月/OS3 mtz；SystemUI theme_values 含 Win10 蓝 accent；真机 K30 Pro Zoom OS4.0 root=OK，**未装主题**（uiVersion 风险） |
| 2026-10-25 | 真机刷 **OS3.0** 后主题商店可切 MarkUI：A 版锁屏/图标/磁贴 PASS；B 版粉预览+版本提示、效果弱；**新 CC 仍像原生**（mtz 仅 plugin/systemui 色与 qs 贴图，见 roadmap §4.7–4.8） |
| 2026-10-26 | ThemeManager 10.5.7.2 REA → `docs/mi-theme-framework-rea.md`；`design-kit` `MtzIo` + Studio 导入；MarkUI 真机 L3 预览 PASS；**不声称** MIUI10–HyperOS4 全功能引擎 |
| 2026-10-26 | 完整导入诉求：资源抽取+试玩页；Pack 补小米面；MarkUI L4 真机 PASS；rights≠payload 加密（MarkUI 明文） |
| 2026-10-26 | 试玩加深：digit/壁纸/应用三分区；主题 Tab 小米面；`isLegal`+rights 文档；真机 96 图标·11/11 数字钟 |
| 2026-10-26 | **用户决定（ZCode 转达）**：付费**加密**包不做，只做不加密样本（#1 的 AES 解密通路取消）；现在起做 #1（修订）+ #3 主题适配色词典，**全部做完才可停**，遇问题自行判断做法；详见 open-work.md 当前节 |
| 2026-10-26 | **#1+#3 完成**：`ColorCatalog`/`skippedEncrypted`；docs 年代样本+AES 取消；Studio 预览色词典；单测+真机 MarkUI 色词典1348/跳过0 PASS；下一当前=MAML |
| 2026-10-26 | **#2 MAML 最小完成**：`MamlLayout`+试玩叠层；MarkUI 锁屏32/AOD4 真机；通知天气仿真；下一当前=COUI Pack 续 |
| 2026-10-26 | **#4 COUI 方言完成**：`CouiDialect`+Studio 导入/夹具；真机紫强调/经典底栏/未映射报告 PASS；下一当前=P1 Overlay |
| 2026-10-26 | **#5 P1 Apply 最小完成**：探测 OM；显式暂存 active Pack；不写 MIUI theme 目录；真机 app-files PASS；下一当前=P2 壳订阅 |
| 2026-10-26 | **#6 P2 壳订阅完成**：`PackSubscription`；修空 zip FileObserver 崩溃；Catalog 示意读 active；真机 qa3 PASS；open-work 清空 |
| 2026-10-26 | **L5 引擎应用**：拒「最小路径」；`MiThemeEngineApply`+KSU 模块；MarkUI-Light 真机写 `/data/system/theme` PASS；下一刀=完整 MAML |
| 2026-10-26 | **MAML 可用引擎**：VariableAnimation 采样/tick + Binder 仿真 + 试玩帧推进；单测 PASS；真机 MarkUI 冒烟无崩；open-work 清空 |
| 2026-10-26 | **字体/开机/铃声预览 + 设置页→Studio 壳**：MtzIo 抽取；Playground 试听/帧预览；settingsColors 优先 mapDraft；导入 stageActive；Catalog 单列滚动；真机 sample+MarkUI PASS |
| 2026-10-26 | **补洞：设置开关/选项样式**：承认此前只有色点假列表；现抽 preference/arrow/radio + sliding 色；预览分类/导航行/滑动开关/单选；真机 MarkUI PASS（仍非系统 Settings 替换） |
| 2026-10-26 | **换肤显示 bug**：对照小米模块作用域 vs Compose 双色源；禁 preference 浅灰进壳；禁导入继承 Monet surface；KitTheme/Blur 同步；docs §6 |
| 2026-10-26 | **换 mtz 残留+设置图标+圆角**：wipe/`assetGeneration`/key(gen)；settings 入口图标 Pass2a；mapDraft 重置圆角；真机 sample→MarkUI PASS；wifi 优先补丁后 adb 断连待补装 |
| 2026-10-26 | **真机回连冒烟**：装包；MarkUI `ic_wifi_settings`+settingsIcons=96；主题 Tab 全量（下拉/浮动/滑块）无 FATAL；force-stop About `monetLight·floating=true` PASS |
| 2026-10-26 | **液态玻璃下类别分隔发黑**：backdrop 采透明 Spacer→黑；内容层写入 `background` + 浅色 vibrancy/白洗；真机 PASS（`33-glass-divider-fixed`） |
| 2026-10-26 | **设置 UI 真吃 mtz**：`MiSettingsChrome`/`ProvideMiSettingsStyle`；Kit 开关·卡片读 sliding/preference；MarkUI 主题 Tab ON≈#0D84FF PASS |
| 2026-10-26 | **关 Monet 误走 MonetLight**：改为 `Light`+Pack `Colors`；真机 Default `#3482FF` 滑块 PASS；开↔关用户确认正确 |
| 2026-10-26 | **Monet→mtz 色控件**：`withMonetColors` 覆写 sliding/字色，保留 preference 图；MarkUI+Monet 开关非 `#0D84FF` PASS |
| 2026-10-26 | **主题后开关无动画**：根因自研 `MiSlidingSwitch` 瞬时跳位（非 Miuix≠小米逻辑）；MarkUI settings 无 anim 资源；补 spring+`motion.controls`；双 clickable 已去；真机中帧 PASS |
| 2026-10-26 | **开关拖拽**：`draggable(startDragImmediately)` + 半程吸附；行 clickable 仅文案区；用户确认拖拽 PASS |
| 2026-10-26 | **Studio 状态栏预览**：隐藏系统顶栏；`StudioStatusBarPreview` 用 mtz stat_sys + 真时钟/电量/Wi‑Fi；MarkUI 96 图标 PASS |
| 2026-10-27 | 状态栏：禁 wifi_signal_0（圆X）；未连用 null；放大+trim；浅色深 glyph；digit 电量；adb frp-oil.com:13305 MarkUI PASS |
| 2026-10-27 | **开关外形**：`MiThemeSwitch` SlidingButton 52×24 + Miuix 拖拽；MarkUI 无 png，色来自 theme_values |
| 2026-10-27 | **Monet 开关色**：恢复 `withMonetColors` 覆写 on/off/thumb；用户确认取色 OK |
| 2026-10-27 | **控件动画接口**：Pack `motion.controls` + 主题 Tab 编辑；`MiThemeSwitch` 再读 spring |
| 2026-10-27 | **页切换动画**：`KitShellHost` 恢复 HorizontalPager + Miuix `springAnimateToPage`/`PagerNavigationSpringSpec`（对齐 SukiSU）；`ControlMotionLivePreview` 覆盖 switch/checkbox/slider/button |
| 2026-10-27 | **开关动画改参**：用户真机确认 PASS |

- 2026-11-05：控件动画接入构建发现 SDK 配置失败：`compileSdk = 37` 找 android-37，但已装官方平台为 android-37.0；依据 AndroidX/AGP minorApiLevel DSL 显式锁 37.0，本机 local.properties 指向 /data/android-sdk。尚待构建验证。
- 2026-11-05：真实 KitCheckbox/KitSlider/KitTextButton 已接 motion.controls；预览改用真实组件。保留 Miuix 0.9.4 Apache-2.0 版权/许可证；新增动画参数单测。clean + testDebugUnitTest + assembleDebug PASS（JDK21）；真机全区域验收进行中，实验卡未 done。旧 /mnt/data 构建路径缓存由 clean 清理。
- 2026-11-05：已从 RubenGlez/mobile-design 安装 MIT mobile-design v0.3.0 到 /home/rong/.codex/skills/mobile-design；16 个引用文件齐全。适用认知负担/信息层级/渐进展开，Compose 保留现有 Miuix；未执行全界面重设计。

- 2026-11-06：用户确定以 Minecraft OS 主题开发驱动通用框架升级；策划见 docs/minecraft-os-theme-plan.md。核实视频/素材 ZIP/FLA 分享入口；PackIo 当前仅打包两个 JSON，资源闭环列为首个框架工作。百度网盘由用户下载两份原文件到 artifacts/minecraft-os/；未下载、未实施主题、未做真机验收；旧控件动画实验保持 running。

- 2026-11-06：Minecraft OS 实物盘点完成，见策划 §7。素材 ZIP=84 图标+3 背景；FLA 目录长度字段多 54 字节，内存纠正后 132 条目 CRC 全通过，原件未改。主时间轴 1080×1920/30fps/1530 帧，31 层；多处整屏图烘焙文字/状态。首个实现切片收敛为资源包+语义图标+可取消的按住进度帧序列；本轮未实施产品/真机验收。

- 2026-11-06：资源主题首片代码实现：Pack v2 PNG/哈希/语义槽位，原子 Session 与防旧写覆盖，KitHoldIcon 按住帧序列、真实导出和 Catalog 参数编辑；Minecraft 13 资源/3 槽位仅本地 artifacts，自绘几何示例进树。34 单测（新增8）+assembleDebug PASS，两个真实包 Kotlin 往返逐字节 PASS；旧示例及新包 CLI 校验 PASS。lint 首轮揭示旧库权限声明/API34 guard 共8错，修复后 Kit/Studio lintDebug PASS（仍有既有 warnings）。adb 无设备，壳/四Tab/全部主题控件/交叉/新控件/冷启动未真机，卡保持 running。

- 2026-11-08：用户切换新主题目标到FlClash。固定上游v0.9.3/be847366及Prism子模块63450c0，完成全目录静态索引与关键机制追踪：152+144文件、4层表面、连续形状/字体角色、控件/导航/搜索/Sheet/Menu/玻璃、平台与条件页面；docs/flclash-theme-research.md含完整索引及Pack接口缺口。296哈希/源码链接/gitlink检查PASS；无Flutter/Dart/adb，未运行FlClash、未生成最终包、未改产品UI。前序Minecraft/控件动画未验收保留；下一为FlClash通用视觉契约接线。

- 2026-11-08：FlClash 基础视觉契约实现：新增可选 visual 浅深色/四层表面/文字角色/卡片轮廓，Kit v3 + appearance.roles.v1；Miuix/Compose 真实组件消费，Studio 示例入口及轮廓/圆角/字级编辑，自研基础 ZIP 0.1.0。没有主题 ID 分支、GPL 组件或新模糊依赖。首轮回归 FAIL 原因：旧 ResourcePackTest 将新支持的 Kit v3 当作非法；已更新为拒绝 v4，并保留 v1/v2 回归；同时保留 legacy surfaceContainerHighest 映射，避免新 inset 字段改变旧包。
- 2026-11-08：FlClash 基础切片验证 PASS：`./gradlew :design-kit:testDebugUnitTest :theme-studio:assembleDebug :design-kit:lintDebug :theme-studio:lintDebug`，38 tests/0 failures/0 errors；目录与 ZIP 的 Python Pack 校验、新旧能力门槛和示例 assets 一致性 PASS。JSON Schema 结构解析已核对，环境无 jsonschema 模块，未声称完整 JSON Schema runner 验证。产物 artifacts/flclash-theme/openmiui-flclash-foundation-0.1.0.zip 与 theme-studio-foundation.apk。`adb devices -l` 为空：壳/底栏、工作室、预览、主题、关于、交叉、新控件、导出重导入与冷启动全部未真机，实验卡保持 running。下一切片控件状态皮肤/开关形变，导航镜片/弹层/材质仍待实现。

- 2026-11-08 一加12真机首轮 FAIL：06/07截图和dump证实圆角/字号拖动不改变数值；Miuix CrossAxis 的 PagerSwipeNode 在 Initial pass 先于子控件消费水平移动。采取 Apache-2.0 同系手势实现的小范围适配，改为 Main pass 子控件优先，保留分页弹簧/RTL/取消，且接上 enableSwipeDismiss，不禁用滑块或替换交互。长标题换行重叠根因：Miuix TopAppBar 只覆写 fontSize，仍继承主题 body main 的22sp行高；KitTopBar 单独提供 title1 的完整继承样式。待装机验证。
- 同轮第三处真机缺陷：深色时模拟状态栏白字叠在 Activity 默认白底（08-dark）；Studio 根 Box 原来无主题背景，壳又避让状态栏。为整个根窗口填当前 Kit background，保持状态栏与整壳一致。
- 2026-11-08 一加12修复回测：26圆角34→19、27字体1.00→1.21、28恢复1.00、29深色Monet/30包内深色、32连续轮廓、34–42模糊/液态玻璃/经典底栏/关于交叉均可操作；43冷启动保留视觉与主题参数。38单测、assembleDebug、Kit/Studio lintDebug PASS。全区域仍在测（动画/资源图标/文件导入导出尚未完成），实验卡保持 running；截图、dump、focus/crash证据 artifacts/device-test/flclash-oneplus12-qa。
- 2026-11-08 玻璃参数接线缺口（源码+真机设置路径）：真实底栏原写死 blur=4dp/lens=24dp/saturation=1.5/highlight=.75，顶栏写死25。修复为读取现有 glass.blurRadiusDp/lensRefractionDp/refraction/vibrancySaturation/highlight；归一化 refraction=.2 保持原镜片量纲，高光保留原默认比例；尚待真机对照0/高blur。
- 2026-11-08：一加12后续矩阵：46–56预测返回/横滑开关/三种Pager/完整状态/页面缩放；c0–c3四类动画选择、开↔关、阻尼/刚度拖动；62真实开关、c1-checkbox-toggle、c2-live-drag/position、c3-button-click均完成。s0–s6所有其它主题滑块及AOD/一言/天气开关完成。r03–r09资源三个滑块/动画/采样；r11/r12取消，r21长按计数0→1；r25真实按住导出+r26普通导出生成ZIP。m14 SAF重导入几何包、m16冷启后688ms/307ms/116dp参数与资源保留，ZIP resources.json逐字节相等PASS。w00宽边距/w01COUI/w02sample.mtz切换与预览已走；sample的#D4D4D4次要文字浅底对比弱，是原导入数据，不纳入FlClash视觉通过结论。系统root应用/真实系统主题目录不在本轮应用内测试授权范围，未操作。
- 2026-11-08：0.2 材质切片：materials.backdrop.v1 + dock/selection 两槽位，均消费真实玻璃参数；旧 glass slider 与 dock 同步，编辑器显示有效 blur 而非被覆盖的全局值。f03零模糊透出可辨文字/f06高模糊文字消融对照PASS，f13冷启后dock值6.880053保留。最终 `testDebugUnitTest + assembleDebug + 两模块lintDebug` PASS（41/0失败，lint 0错误、18+4既有warning）。参考Kyant commit65ab177，保持miuix-blur单后端与既有Kyant派生shader；未添加官方Backdrop依赖。全量种子色收尾中，尚不标整主题完成。
- 2026-11-08 QA自动化异常已区分：两个 uiautomator dump 重叠，导致 UiAutomationService already registered（自动化PID14392）而非Studio崩溃。已保存 automation-collision-crash/events、停止重叠并串行重测；未因此改产品或掩盖crash。全17种子（含当前自定义/壁纸/命名色）逐项截图p-seed-0..16，p03–p08深色Monet→包内深色→跨Tab→冷启，均可操作。


### 2026-11-08 一加12验收矩阵（FlClash 基础/0.2 材质切片）

设备 PJD110 / Android 16 / adb 7f2ff527，未改屏幕覆盖设置；截图与 dump/focus/crash 位于 `artifacts/device-test/flclash-oneplus12-qa/`。看图包括接触表 sheet1–35 与 seeds-a/b/c，原始截图仍单独保留。过程按实际现象修复，不将首次失败覆盖成通过。

| 区域 | 结果与证据 |
|---|---|
| 壳 / 底栏 | PASS：四Tab、经典标签栏与浮动栏、液态开关及内容透出；34–45、f00–13。长标题行高/深色根背景已修复 |
| 工作室 | PASS（应用内）：默认/FlClash/几何/宽边距/COUI/sample.mtz/方言夹具切换；普通与长按真实导出；ZIP SAF重导入；MIUI/COUI文件框取消返回；r22–26、w00–04、m14/m19、z01–06。系统/root应用不在本轮范围 |
| 预览 | PASS：资源图标选择入口（本夹具仅一槽位）、三滑块、动画/采样开关、取消计数0与完成计数1；导出重导入后688ms/307ms/116dp及全部资源保留，m16冷启图；P2订阅预览明确独立标来源，未把它当当前草稿 |
| 主题 / 色彩 | PASS：系统/浅/深、Monet开关及深色交叉、17种子含自定义当前/壁纸/命名色，调色板与Color Spec真下拉；03–22、p-seed-0..16、p03–08 |
| 主题 / 几何及开关 | PASS：轮廓下拉、圆角/字级、页面缩放/图标/返回边缘/锁屏/QS/内容/底栏边距等滑块均拖动；模糊/浮动/液态/角标/预测返回/横滑/状态/AOD/一言/天气等开关；05–56、s0..6。分页抢拖动已修复 |
| 主题 / 四类动画 | PASS交互：四类逐选、动画开关、阻尼/刚度拖动、实际开关/复选框/滑块位置/按钮计数；c0..3、62。z16冷启仍保留disabled/.40604162/3060.9587，实际读取Session快照相等 |
| 关于 / 交叉 | PASS：经典和浮动、浅深/Monet切换后可见，无空白和Studio FATAL；09/40/f10/p04 |
| 材质 / 进程 | PASS：dock与selection两套材质真实接线，0与64blur在有内容的工作室底栏上对比可辨；f03/f06；f13保存dock6.880053，源包8dp。早期0.1 SAF重导入后深色及视觉保留；m19/20 |

范围限制：本次不是完整 FlClash UI 还原；开关形变、搜索、Sheet/Menu/Dialog与状态图标尚未实现。原 sample.mtz 自带浅灰次要文字对比弱，未作为 FlClash 视觉质量通过证据。一次自动化注册冲突已单独保存并重测，未发现 Studio 进程 FATAL。真机操作200余证据步骤不等于所有屏幕像素与上游完全一致。
- 收尾 z22 发现 P2 状态条白字问题：ShellStatusBarStrip错误使用lockscreen.clockTextColor（默认白）画浅色卡片上的时间；修复为该状态表面的onSurface。是语义字段接错，不改作者锁屏色。动画冷启 z16 + animation-cold-session.zip 已确认checkbox enabled=false / damping=.40604162 / stiffness=3060.9587。
- v01着色后暴露原先不可见的布局问题：长Pack名称挤压右侧时间，12:00换行。状态条左列改weight占剩余宽度，右侧时间单行并保留间距；不缩字号或裁断时间。待最终v05截图确认。

- 2026-11-08 本轮完成：236项操作证据，最终v05状态条时间12:00完整单行可读，v06返回Studio、crash buffer为空；z16确认动画参数冷启动保留，z18恢复默认、z19恢复FlClash 0.2、z20 app-files应用、z21订阅与z22预览一致。最终装机APK与交付APK SHA256相等；41单测/0失败，assembleDebug与双模块lintDebug PASS（保留既有warnings）。本轮基材/材质切片验收done，完整FlClash主题仍在open-work，下一为通用开关形变/业务行消费。
- 2026-11-08 Kyant迁移首构建PASS：官方io.github.kyant0:backdrop-android:2.0.1已实际解析，debugRuntimeClasspath不含miuix-blur，Kit无旧blur API imports；drawBackdrop/LayerBackdrop/blur/combined backdrop均使用官方类。双光源高光与sensor以Apache扩展保留，连续色散通过Kyant.runtimeShaderEffect保留；0或1色散走官方lens。依赖将Compose统一升到1.12.0，必须重测Miuix浮层与全区域，不能只凭构建绿交付。
- Kyant高光适配核对：原Miuix通过shader直接drawRect（paint不含stroke alpha），Kyant HighlightModifier先设paint.color再设shader；若原样传透明stroke color会二次衰减灯光。扩展将strokeColor送AGSL、可用shader时paint alpha置1，仍由Kyant Highlight.alpha合成；无shader时保留原fallback色。
- Kyant一加12矩阵回归中，30-floating时被QQ来电VideoInviteActivity打断；停止脚本，不将外部界面当Studio失败或继续盲点。自动化增加每次input前focus范围检查；恢复后重测该切换。
- verifyGlassBackend首轮FAIL是AGP9原始resolvedArtifacts未指定artifactType导致design-kit多个variant歧义；检查只需要模块身份，改用incoming.resolutionResult组件图，避免为依赖门禁强选AAR制品。另一次QQ语音邀请中断matrix2，focus保护已在input前阻止，等待用户处理来电；未点接听/挂断。
- 2026-11-08 迁库代码步验证：41单测、assembleDebug、双模块lintDebug PASS；verifyGlassBackend PASS，APK DEX实际包含com.kyant.backdrop且无旧blur类。迁移初版一加12已走浅深/Monet17种子/两下拉/视觉开关与经典栏等，未见Studio FATAL；后半矩阵被QQ来电中断，仍running，不标完整验收。0.3选中镜片静态blur改0（仅示例主题参数），保持静止图标清晰，按压折射/色散与高光继续由材质控制。
- 2026-11-08 迁移交付状态：官方Kyant2.0.1单后端、0.3产物已生成，装机APK与artifacts/flclash-theme/theme-studio-kyant-0.3.0.apk SHA256相等。代码/41单测/构建/lint/verifyGlassBackend/DEX检查PASS。初版真机前半矩阵的浅深/Monet17色/下拉/视觉开关/经典底栏已有截图，最终高光alpha修正后冷启动与主题页进入正常。QQ来电持续占前台，matrix2尚未执行成功，剩余四控件/滑块/资源导入导出/新后端进程级矩阵未验收；保持running并请用户处理来电后继续，不复用上轮0.2验收冒充新后端全通过。

- 2026-11-08 Kyant 0.3 真机后半矩阵补完（一加12）：`artifacts/device-test/kyant-flclash-qa/matrix2.py` EXIT0；四类控件/滑块/资源/玻璃0↔64/冷启 blur64 保留；crash 空。Kyant 切片 PASS。
- 2026-11-08 开关形变 0.4：新增通用能力 `controls.switch.morph.v1` + `ControlsTokens.switch`；`MiThemeSwitch` 读轨高/拇指/中位拉伸/按压放大/时序/pressedLens；FlClash 示例填 Prism 规格（52×32、按压40、toggle300）；Studio 主题页可编辑。44 单测 + assembleDebug + 双 lint PASS。真机 `artifacts/device-test/flclash-switch-morph-qa/`：试用 0.4.0、轨道高拖到 41、拇指 29、试拨/按压、四 Tab+浮动栏、冷启保留 41/29；装机 APK=`theme-studio-switch-morph-0.4.0.apk`。完整 FlClash（业务行/搜索/Sheet）仍未完成。
- 2026-11-08 业务行 0.5：`controls.listRow.v1` + `KitBusinessRow`/`KitBusinessSwitchRow`/`KitBusinessArrowRow`；`KitSwitchRow`/`KitArrowRow` 在有 listRow 时消费（MiSettings 仍优先）。FlClash 填 Prism ListRow 规格。47 单测 + assemble + 双 lint PASS。真机 `flclash-listrow-0.5-qa`：0.5.0、行高拖到 91、冷启保留、enable=true、crash 空；APK=`theme-studio-listrow-0.5.0.apk`。下一为搜索工具栏。
- 2026-11-08 搜索 0.6：`controls.search.v1` + `KitSearchBar`/`KitSearchableListDemo`；Catalog 真过滤；主题页可编辑。50 单测 + assemble + 双 lint PASS。真机 `flclash-search-0.6-qa`：展开、DNS 过滤、清空、取消、字段高 58 冷启；APK=`theme-studio-search-0.6.0.apk`。下一为 Sheet/Menu/Dialog。
- 2026-11-08 弹层 0.7：新增通用能力 `controls.overlays.v1` + `OverlayTokens`；`KitAlertDialog`/`KitBottomSheet`/`KitAnchorMenu` 用真实 Compose Dialog/Popup（非页内假列表）；Catalog `KitOverlayHostsDemo`；主题页可编辑；FlClash 填 Prism 规格（Dialog 348×34/1.2×404ms、Sheet 38°/9⁄16+0.9/nest 0.9204）。真机 `flclash-overlays-0.7-qa`：Dialog/Sheet/嵌套缩放/菜单·分享 PASS；主题页圆角 34→44 冷启保留；crash 空；装机 APK=`theme-studio-overlays-0.7.0.apk`。完整 FlClash（状态图标/导航透镜）仍未完成。
- 2026-11-08 导航 0.8：`controls.navigation.v1` + `NavigationTokens`；`FloatingBottomBar` 读栏高/内边距/按压放大/果冻拉伸/透镜 magnify；`KitNavGlyph` outline→fill + pop；KitShell Outlined/Rounded 双矢量。FlClash 填 Prism Dock（62/28/0.16/0.2/350ms）。真机 `flclash-nav-0.8-qa`：0.8.0、四 Tab focus、状态图标试用可见、主题页参数、冷启 62/28、FATAL0；APK=`theme-studio-navigation-0.8.0.apk`。完整 FlClash 仍待全区域对齐验收。
- 2026-11-08 FlClash 0.9 收口尝试：Pack `showLabels=true` + 底栏水平边距 21 接到 FloatingBottomBar；补 `motion.controls.button`。真机 `flclash-0.9-full-qa/`：Dock 四标签可见；壳四 Tab 初轮 focus PASS。§6.1 **FAIL/未完成**：HeyTap 商店与全局搜索多次抢前台；crash buffer 中 FATAL 为并发 `uiautomator` 的 `UiAutomationService already registered`，非 `themestudio` 业务崩溃。主题浅深/Monet/浮动栏/模糊/弹层全表与交叉未干净举证。Goal 保持未完成。
- 2026-11-08 FlClash 0.9 §6.1 干净重跑 **PASS**（`artifacts/device-test/flclash-0.9-qa2/`，单实例 dump）：壳四 Tab；0.9.0+Dock 标签；工作室导出/几何/恢复/FlClash/导入 SAF；Catalog 搜索·Dialog·Sheet·Menu·状态图标；主题浅/深/跟随·Monet·浮动开↔关（经典标签）·模糊；弹层/导航编辑器；关于；深色×预览；冷启保留；Studio FATAL 0。menu_focus 自动化假阴性，截图证实菜单项。APK=`theme-studio-flclash-0.9.0.apk`。Goal 可标完成（Kit/Studio 主题面，非官方 App 克隆）。
- 2026-11-08 用户对照原版 FlClash：菜单/控件液态玻璃大量缺失、底栏错位。新 Goal：高度可定制接口做到近原版。0.10：`glass.materials.menu/sheet/alert` + `KitGlassOverlayProvider`（同窗采样，因 Dialog/Popup 采不到 Backdrop）；FlClash Pack 填参；真机 Dialog/菜单毛玻璃可见（`flclash-overlay-glass-0.10-qa`）；底栏暗斑与控件玻璃仍待下一刀。APK=`theme-studio-flclash-0.10.0.apk`。
- 2026-11-08 FlClash 0.11：dock `edgePaddingDp` 取代硬编码 40dp 边缘 smear；选中透镜静置改 accent 洗色（非黑斑）；Pack 预留 `glass.materials.switch`。主题页给每个 Switch 挂 Kyant drawBackdrop → RenderThread SIGSEGV（stack overflow 512 frames）→ **撤回常驻开关玻璃**，槽位保留待单宿主门控。真机 `flclash-dock-switch-0.11-qa/07` 预览选中无工作室旁暗斑；主题页滚动不崩。APK=`theme-studio-flclash-0.11.0.apk`。
- 2026-11-08 FlClash 0.12：根因确认——页内在 `layerBackdrop(glassBackdrop)` 内再 `drawBackdrop(同一 backdrop)` 自采样 → prepareTree 递归栈溢出。引入 `LocalInsideKitBackdropCapture`；`kitGlassSurface` 页内改 Pack 半透明回退，portal/底栏仍真采样。Catalog `KitSwitchGlassDemo`；真机 crash0、菜单玻璃仍在（`flclash-glass-capture-guard-0.12-qa`）。APK=`theme-studio-flclash-0.12.0.apk`。
- 2026-11-08 FlClash 0.13：`ListRowTokens` 增分组标题/leadingTint；`KitListSectionHeader` + `KitGroupedBusinessList`；Catalog 工具/设置/其他分组+outline 图标（宿主供图，非主题 ID）。真机 `flclash-grouped-rows-0.13-qa` crash0。APK=`theme-studio-flclash-0.13.0.apk`。
- 2026-11-08 FlClash 0.14：`controls.segmented.v1` + `KitSegmentedControl`/`KitSegmentedDemo`（规则/全局/直连）；Pack 填参；真机点选全局 crash0（`flclash-segmented-0.14-qa`）。APK=`theme-studio-flclash-0.14.0.apk`。
- 2026-11-08 FlClash 0.15：`controls.dashboardCard.v1`（外卡/内块/徽章/指标）+ `KitDashboardDemo`；Pack 填参；真机试用 0.15.0，状态徽章可切（延迟偏高→断开）crash0（`flclash-dashboard-0.15-qa`）。APK=`theme-studio-flclash-0.15.0.apk`。
- 2026-11-08 FlClash 0.16：`controls.pressable.v1`（primary/tonal/outlined + chip）+ `KitPressableDemo`；Pack 填参；真机点主要/活跃 chip，点击计数与选中态可辨，crash0（`flclash-pressable-0.16-qa`）。APK=`theme-studio-flclash-0.16.0.apk`。
- 2026-11-08 FlClash 0.17：`controls.sparkline.v1` + `KitSparkline`/`KitSparklineDemo`（宿主假数据双线）；Pack 填参；真机点卡换样 seed=1 crash0（`flclash-sparkline-0.17-qa`）。APK=`theme-studio-flclash-0.17.0.apk`。
- 2026-11-08 FlClash 0.18：工作室 Tab 对齐 listRow 分组行皮 + pressable 快捷按钮（导出/导入/FlClash）；能力仍走 Pack，无 themeId。真机 0.18.0 Pack 出入/快捷操作可见，crash0（`flclash-studio-rows-0.18-qa`）。APK=`theme-studio-flclash-0.18.0.apk`。
- 2026-11-08 FlClash 0.19：Catalog `KitInPageGlassDemo` 经 portal 叠真采样玻璃卡（禁页内自采样）；真机打开「真采样玻璃卡」crash0/overflow0（`flclash-inpage-glass-0.19-qa`）。APK=`theme-studio-flclash-0.19.0.apk`。
- 2026-11-08 §6.1 首轮矩阵（FlClash 0.19 / 一加12）：四 Tab、浮动底栏、启用模糊、浅/深/跟随系统、工作室入口、预览配方（仪表盘/按压/折线/真玻璃）、关于、冷启动保留、crash0 → 全 PASS（`flclash-6.1-qa-20261108/report.json`）。
- 2026-11-08 §6.1 补测：Color Spec/调色板/Pager 下拉 PASS；字体/圆角/阻尼/刚度/水平边距滑块 PASS；分段 PASS；对话框真玻璃弹层 PASS（`25-overlay-对话框`）。先前 crash buffer=2 实为并发 `uiautomator dump` UiAutomation 冲突，非 Studio FATAL。
- 2026-11-08 §6.1 收口：页面缩放拖动 PASS；Sheet（Bottom Sheet / glass sheet）PASS；菜单（复制/分享/删除，glass=true）PASS；app_crash=0（`flclash-6.1-qa-20261108/report-closeout.json` + `30-*`）。结合首轮四 Tab/底栏/色模式/工作室/预览配方/关于/冷启动 → **§6.1 按 AGENTS 功能区域矩阵结案 PASS**。残留：页内捕获区内开关等仍走半透明回退（禁自采样），真采样靠 portal/dock/弹层。

- 2026-11-09 Kyant 液态控件全套（用户对照图二/三/四 + ⋮ Q弹菜单）：Kyant AAR 仍无现成 Button/Switch/Slider widget，按官方 catalog（Apache-2.0）移植到 Kit——`KitLiquidButton`（Surface/Tinted）、`KitLiquidSwitch`、`KitLiquidSlider`、`KitLiquidOverflowMenu`（弹簧从 ⋮ 展开 + 滑动选中震动 + 拉伸）；`KitLiquidStage` 本地 LayerBackdrop 真采样（禁壳自采样）。blur 开时 `MiThemeSwitch`/`KitSlider`(连续) 改走液态路径。FlClash Pack 0.20 补 `glass.materials.button/slider`。真机 `artifacts/device-test/kyant-liquid-controls-qa/`：Catalog 彩底三按钮/开关/滑条/菜单展开可见（10/11/15）；主题页业务行开关走液态拇指；Studio FATAL/crash buffer 0。APK=`theme-studio-liquid-0.20.0.apk`。

- 2026-11-09 液态收口：`KitLiquidSwitch` 读 Pack `controls.switch` morph 几何 + `glass.materials.switch`；静止态仍采样轨道/高光（修主题页「实心 Material」观感）；`KitLiquidSlider` 静止折射轨道。单测 `LiquidSwitchGeometryTest`。真机 `kyant-liquid-controls-qa/31` 主题开关蓝轨玻璃拇指、`33` ⋮ 菜单玻璃展开高亮刷新、`34` 滑动选中「菜单·刷新」；crash0。APK=`theme-studio-liquid-0.20.1.apk`。

- 2026-11-09 Pager↔液态拖拽冲突：复现滑条轨横拖切到预览。根因两处——① `inspectDragGestures` 原 Initial pass 与 child-first Pager 抢；② 滑条拖拽层在 track `pointerInput` 兄弟下层，命中被挡。修：Main+slop 后 consume；开关整轨拖；滑条外层 40.dp 命中承载拖拽并去掉挡命中的 track tap。真机 `liquid-pager-conflict-qa/`：圆角 34→57 仍主题（141）；Monet 开关拖切不切页（81）；滑动关闭 ON 空白横滑主题→预览（153）；crash0。

- 2026-11-09 液态开关卡 + ⋮ 菜单对照：旧菜单只是角点缩放，与 FlClash/prism「液滴从锚点长出 + goo 桥」不是一类动画。开源检索：Kyant 无现成菜单；[PrismalAGSL](https://github.com/styropyr0/PrismalAGSL) MIT 液滴 morph；[Liquify](https://github.com/3bdul7akim/liquify) Apache merge 颈（Kyant 同源）。本轮：开关拖动改 `snapValue` 消每帧 spring 卡顿；菜单改 Popup + 从 ⋮ 角弹簧放大（0.72/520），四项完整（`liquid-menu-morph-qa/11-open`）。未叠第二套玻璃、未进 GPL。与 FlClash goo 桥仍有差距 → open-work 可选 Liquify merge / 或换 Prismal 后端。

- 2026-11-09 PrismalAGSL + Liquify **进 Catalog 对照**（壳仍 Kyant）：`liquify:1.1.0` + JitPack `PrismalAGSL:v1.0.7`；`KitPrismalCompareDemo` / `KitLiquifyCompareDemo` 各自独立舞台；`verifyGlassBackend` 报告 `liquify=true prismal=true`；AGENTS/架构文档改「壳 Kyant + Catalog 对照、禁同屏叠画」。真机一加12 `artifacts/device-test/glass-compare-qa/`：04/05 Toggle OFF、07 Menu 复制/分享/删除、08 merge 颈、11 分离 95%；四 Tab 冒烟仍 Studio；crash0。未把对照库接到壳 chrome。

- 2026-11-11 用户新方向：以 SukiSU Ultra 新版 UI 为 Studio 底座，删去 root 等管理业务，融合 OpenMIUI 主题能力并重新分类。上游源码固定 [e16a00b463d56f3b50ee39bda45f0463fc6e8ba8](https://github.com/SukiSU-Ultra/SukiSU-Ultra/tree/e16a00b463d56f3b50ee39bda45f0463fc6e8ba8)，只读 checkout `/tmp/openmiui-sukisu-20261111`，未进树。
- 2026-11-11 核查 PASS（源码事实，非运行验收）：Theme.kt 已有 Miuix/Material 分流；MaterialTheme.kt 使用 MaterialExpressiveTheme + expressive motion；ThemeSettingsCategory.kt 已有色彩/背景/图标文字/首页卡片/底栏/交互/细节/主题包八分类。商店有浏览、详情、上传、作者、来源等页面；不需要从零设计所有 UI。
- 2026-11-11 许可与融合边界：[上游 docs/README.md](https://github.com/SukiSU-Ultra/SukiSU-Ultra/blob/e16a00b463d56f3b50ee39bda45f0463fc6e8ba8/docs/README.md) 明示 Manager 等其余代码为 GPL-3.0-or-later，角色 launcher 图另有授权。直接派生建议仅用于独立 Studio 应用并履行相应源码/声明义务，不把 GPL 源码复制进系统 Kit；本轮未改变任何模块许可。上游壳依赖 miuix-blur，本仓 Kyant 单后端边界须在移植中显式处理，不能倒退或叠画。
- 2026-11-11 融合方案（建议，未实现）：让 MD3 Expressive 与 Miuix 渲染同一个 OpenMIUI Pack/草稿状态，保留 ThemeSessionViewModel/SessionStore 的持久化与既有 mtz/资源/MAML/导出能力；上游 SettingsRepository 不作为第二套独立主题权威。主题包 `.sukisu` 内 theme.json 目前 v1–v5，存在 adaptive/appearance、背景/贴纸/底栏图标，也混有模块排序等业务字段；需适配器+能力/未映射报告，不承诺直接全兼容。上游存在包加密代码，不因此重启已取消的付费加密 mtz 工作。
- 2026-11-11 重分设置建议：色彩；背景；字体与图标；形状与布局；玻璃材质；控件与动效；导航与手势；系统主题资源。现有导入/编辑/预览/导出及无 root 体验需逐项迁移；商店主题源（OpenMIUI 自有源或兼容上游）已询问用户，未擅用上游服务/账号/作者素材。第一实施切片仅纯 UI 壳脱离 root，并检验无 root 启动、双模式与进程级持久化，再接完整框架。应用代码未改，未构建/未真机，不声称 Studio 重做完成。
- 2026-11-11 文档收尾：git diff --check PASS，暂存仅三份 notes，无二进制/凭据。首次 commit 因环境未配置 user.name/email 失败；使用本次命令限定的 Codex <codex@localhost> 身份重试，不修改仓库或全局 Git 身份配置。
- 2026-11-11 用户回答商店选型「融合两者」，覆盖此前待选项：统一主题库同时支持 SukiSU 主题源/包与 OpenMIUI Pack 主题源，经格式适配进入同一导入/编辑/预览流程，保留来源、兼容范围与未映射报告。不是把两套独立设置直接并排；统一主题权威状态仍是目标。此条仅确认产品方向，未实现联网/适配，不承诺上游服务可用或全部主题完全兼容。文档 diff 检查后按项目纪律提交。

- 2026-11-11 Studio 重做首片代码：固定上游 e16a00b，移植 Shapes/Type、Expressive 包装与 Material 导航选中胶囊，GPL 派生仅 theme-studio（LICENSE/NOTICE + APK 内许可文本与关于入口）。采用按需提取 UI 的方式，未把上游 root Manager 引入再隐藏：无上游 Natives/SettingsRepository/root 页面/JNI/service/libsu/刷写构建链。现有 OpenMIUI 手动系统主题应用通道保留，不在启动时执行。
- 2026-11-11 首片接线：StudioTheme 读取 Kit 已解析的颜色角色，原有 Pack/Monet 为唯一主题状态；Material 补全角色采用本仓映射，不声称完全复现上游 MaterialKolor 的 HCT 色板。Pack visual 字体角色、圆角与连续轮廓、mtz 设置皮肤继续可消费；Catalog 继续显示真正的 Kit 主题控件。独立 StudioPreferences 保存宿主界面风格，切换前同步 commit；不复制主题参数进另一套偏好。双 Scaffold 外 SaveableStateHolder 保存页面局部状态；该行为仍待设备验证。
- 2026-11-11 设置重分七类：色彩、形状与字体、玻璃材质、控件与动效、导航与手势、布局、系统主题资源；原有 session 回调多重集合无删除，新增无 visual 包的圆角/字级入口；完整主题预览改为真实 Dialog。Material 原生卡片/开关/滑块/分段/下拉/业务行/按钮，Miuix 路径和 Kyant 浮动玻璃保留；窄屏或大字体时 Material 浮动栏采用等宽图标触区且保留无障碍名称。未引入新 Tab/假商店。
- 2026-11-11 最终代码验证 PASS：JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :design-kit:testDebugUnitTest :theme-studio:testDebugUnitTest :theme-studio:assembleDebug :theme-studio:lintDebug :theme-studio:verifyGlassBackend :theme-studio:verifyStudioUiBoundary；Kit 66 + Studio 2 测试，0 failures/errors；lint 0 errors/6 warnings（4 个原有 + UseKtx/UseTomlInstead），Material Slider 旧重载另有编译 deprecation warning。verifyGlassBackend 保持 Kyant2.0.1、Catalog 对照库；verifyStudioUiBoundary 无上游 manager imports/libsu/JNI。APK manifest 无 service，GPL/NOTICE 资源已打包，未捆绑 KSU/ksud 原生库；Kit/Runtime Pack 没有源码/schema 改动。
- 2026-11-11 产物 artifacts/studio-sukisu-ui/theme-studio-sukisu-ui-first.apk，SHA256 5c1b8628149202e385d155f35a0b2e1abc9bdd3808599053b56c70eea8258da6；日志 verification.log 与 report.json 同目录。未真机：adb devices -l 始终为空；AGENTS §6.1 壳/工作室/预览/主题/关于/交叉，以及新增双模式、七分类、完整预览、许可页、无 root 启动和进程级保存全部待验收。实验卡 running；原版旧 QA 不作本片证据。双主题源商店、SukiSU 包适配与其余新增外观能力尚未实现，当前任务不勾完成。

- 2026-11-11 用户询问新旧功能差异，源码审计补充（非真机）：以 30af1fe^ 对比首片，StudioTab/ThemeSettingsTab/AboutTab 的 session 引用多重集合无删除；design-kit、runtime-pack、CatalogTab、SessionStore 无 diff，导入导出/mtz/COUI/资源/MAML/手动系统主题应用等核心代码保留。但不能据此宣称 MD3 功能完整。明确缺口：StudioComponents 的 Material Switch 使用 onCheckedChange=null，只有父 Row.toggleable，未接原开关拖拽；Material Switch/Slider/Button/ListRow 分支未消费 Kit controls/motion/glass 的全部主题参数，液态玻璃/形变/自定义弹簧/行与按钮皮肤不完整；KitGroupedBusinessList Material 分支丢弃 row.icon。原 Miuix/Kit 路径和 Catalog 预览仍保留对应能力，主题参数未从 Pack 删除。主题页完整预览由页内改为 Dialog。首片属于 UI 接线，双主题源商店/.sukisu 适配/上游背景贴纸等外观能力仍未实现。必须先补 MD3 消费/拖拽/图标缺口，再做完整双模式真机验收；不把源码入口保留等同于等价交付。
- 2026-11-11 用户明确纠正实施方式：直接修改当前 SukiSU Material 以达到旧主题框架能力，禁止 Material 回调旧 Kit 控件作为交付；三套玻璃库要求完整移植。此前「由原 Kit 接管主题控件」仅为计划，产品代码未修改；新实验卡覆盖该计划。按完整 Android 库源码+固定版本/许可/哈希清单接入 Kyant Backdrop、Liquify、PrismalAGSL；Material 自身实现参数/交互绑定。已有完整二进制依赖与完整源码接入、公开能力接线、真机验收是三种不同证据，不能混称完成。
- 2026-11-11 完整玻璃库源码接入代码步 PASS：third-party/glass 保存 Backdrop 65ab177（43文件）、Liquify bf2a1f4（44文件）、Prismal 163376d（82文件）的完整跟踪模块与根 LICENSE；src 逐文件未修改，上游构建脚本另存 build.upstream.gradle.kts，仅新增 Android 构建适配。sources.lock.json 固定全部文件 SHA256，tools/glass/verify_sources.py 全通过；api-index.json 索引全部顶层公开/expect/actual 声明（含未编译的 Backdrop skiko 源码，当前只启用 Android 目标）。assembleDebug + verifyGlassBackend PASS，三模块从源码编译，无同名旧二进制后端。源码完整不等于 Material 接线/真机已完成；Material 参数适配继续进行。Prismal 根 LICENSE 为 MIT，上游发布 POM 标 Apache，原始元数据保留并以根 LICENSE 记录，不擅改原文。

- 2026-11-11 Material 原生主题契约接线代码完成（未真机）：新 ui/material 使用 Material3/Foundation/完整库 API 实现，不调用旧 Kit widget 或旧 shell shader。Switch 是 Material 默认几何+Pack 全形变、按压/松手时序、spring/snap、LTR/RTL 横拖；Slider 扩展 Material3 SliderState/thumb/track 并绑定动效；Button 绑定 pressable/motion/glass；Row/Card 绑定列表几何、图标、分组背景/箭头、mtz 位图/NinePatch、文字与 continuous/rounded 形状。Material 导航独立消费 navigation 与 chrome，玻璃绘制直接调用三库公开 API，不走旧 FloatingBottomBar/KitNavGlyph。
- 2026-11-11 Material 菜单/Dialog/Sheet 使用新的同窗 portal（有真实窗口 fallback），读取 overlay 几何/时序/scrim/材质，Sheet 可纵拖展开/关闭、嵌套缩放；修正 portal 的稳定 render 与嵌套顺序，避免每帧重新注册。开关/滑块轨道或场景采用兄弟捕获；导航/弹层从页捕获采样，不能自采样。后端选择通过独立宿主偏好同步保存，Miuix 仍走原路径，Material 每表面只选一个。
- 2026-11-11 预览/编辑验证路径也改为 Material：四类真实控件（含 Checkbox 的六类 MotionScheme spec）、搜索真过滤/清空/取消、仪表盘状态切换、分段、曲线换样、按钮计数/Chip、Dialog/Sheet/Menu、完整玻璃卡与有真实彩底的 Material 玻璃控件舞台；原 Kit 与原库 A/B 参考路径保留，不冒充 Material 实现。资源主题、mtz/MAML、系统应用通道及导入导出回调未删除。修复原 Kit 三个弹层把 useGlass 当 active 的关闭玻璃窗口丢失问题：独立 usePortal 控制，而不是关掉功能。
- 2026-11-11 最终验证 PASS：JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :design-kit:testDebugUnitTest :theme-studio:testDebugUnitTest :theme-studio:assembleDebug :design-kit:lintDebug :theme-studio:lintDebug :theme-studio:verifyGlassBackend :theme-studio:verifyStudioUiBoundary。Kit66 + Studio7=73 tests，0 failures/errors；lint Kit21 warnings/3 hints、Studio14 warnings、0 errors。原生几何/拖拽方向/边界、disabled motion 与 Checkbox 六 spec、完整示例 Pack 控件/材质/视觉往返测试通过；不把数学单测当触屏真机证据。tools/glass/verify_sources.py 原始169文件 SHA256/文件集通过；verify_material.py 确认新 Material 不调用旧控件/旧 shader 适配，Material 导航不调用旧 bar/glyph。
- 2026-11-11 交付 artifacts/studio-material-full-framework/theme-studio-material-full-framework.apk，SHA256=271e55ce3014b574d3e162df03bb13a2371413b7749420e8fc8079dd413c1bc8；verification.log/report.json 同目录。APK DEX 验证 Canvas/CombinedBackdrop、LiquidGlassGroup、Prismal Toggle/Slider/RangeSlider/Button/Menu 与新 Material 原生入口存在；Prismal7个 AGSL 资源逐字节一致，完整三库许可随应用可读。无 adb 设备：AGENTS 全区域、全部参数、三后端玻璃观感/完整高级 API 组合、真实拖拽/Pager 冲突、进程保存仍未真机；实验保持 running，不声称端到端完整验收。源库完整编译/接口开放与每个高级效果已在产品逐项启用是不同结论，未声称每个上游高级组合都已真机覆盖。

- 2026-11-11 用户追问「还缺啥」后的明确缺口核对：全库源码已接入不等于产品能力齐全。MaterialGlass 目前使用三库基础 surface/effect API，Liquify LiquidGlassGroup 融合/拉断只在 KitLiquifyCompareDemo，尚未接入 Material 菜单/控件过渡；Prismal RangeSlider、自适应亮度、嵌套采样等完整源 API 尚无 Studio 原生配置/使用入口。Kyant/Liquify dispersion 仍是 m.dispersion>0f，未保留旧接口连续强度，这是参数映射缺口。玻璃后端只存 StudioPreferences，尚不随 Pack 导出。主题商店/.sukisu 包适配以及上游背景/贴纸/自定义文字/底栏图标等仍未融合；不能把前轮源码完整或73单测称作这些功能完成。
- 2026-11-11 设备状态变化：adb devices -l 已出现 7f2ff527，getprop ro.product.model=PJD110（一加12）；此前无设备为历史状态，当前可以开展全区域验收。本次只核对缺口和设备身份，未装包、未操作主题或开始 QA，原未真机结论仍成立。
- 2026-11-11 用户授权顺序：先完整真机测试当前版，再把此前列出的所有缺口完整补齐并回归；当前卡切为一加12基线QA，后续顺序实现商店/.sukisu、上游外观、玻璃高级能力/连续色散/Pack后端。测试与源码完整均不得替代用户整体补全目标。

- 2026-11-11 用户否决当前版：严重卡顿、排版混乱、双风格失真，明确仍须通过主题框架实现原生 Material/Miuix。已查看真机005/006/007与上游源码：七分类卡挤满首屏，Material secondary/tertiary均映射primary，根重复记录内容，普通开关/滑块默认进入玻璃路径。单次debug六滑基线189帧，jank15.87%，P95 129ms/P99 250ms，GPU P95 5ms；尚未锁定唯一瓶颈，禁止声称是GPU或某库必然慢。AGENTS新增§6.0a：renderer各自原生默认+显式主题覆盖、任务层次、同负载帧数据、共享采样与四类验收门槛；架构明确单真相源是数据契约，不是统一皮肤。旧全区QA未完成，视觉/性能当前FAIL，先修基础后继续补全。

- 2026-11-11 性能候选未采纳：仅合并Material/Kit根capture，assembleDebug+两门禁和三库source/native guards通过，但同脚本debug六滑前179帧/jank22.35%/P95 89ms；候选冷进程99帧/62.63%/150ms，暖进程74帧/59.46%/200ms；AOT后148帧/30.41%/109ms。温度/进程编译状态亦有差异，不能据此证明改善或唯一根因，撤回这份源码候选、不提交产品代码；保留ignored patch和截图/framestats供后续trace。未删玻璃/禁动画/隐藏控件。当前完成的是设计审计与规则纠偏，UI视觉/性能仍FAIL，原补全工作继续待做。

- 2026-11-11 用户要求治理减法：根AGENTS压缩为工作入口/边界/架构/开发/验证/Git，删除每次微调全区QA、逐控件逐步截图、每次变更填卡、跨模块停工、按失败次数强制调研、微提交+里程碑重复提交等硬流程。保留主题框架、双原生风格、Material自身实现、完整三库、许可与真实功能、适当真机验证/冷启/往返、自动commit不push。全版本清单与历史坑移至按需参考docs/studio-validation.md；gate和alwaysApply只保留轻量指引。将现有未跟踪hooks配置收为单次sessionStart提示，停用postToolUse/beforeShell/preCompact重复灌入；其旧helper文件不改不提交。此为治理调整，不修改应用代码，不把未完成UI或原补全目标标为完成。
- 规则精简验证：git diff --check、引用路径、plain-scalar frontmatter与skill命名、hook配置JSON、sh -n及两种输入下实际sessionStart JSON输出通过。官方quick_validate脚本因本机缺PyYAML无法运行，未安装依赖，改做有限格式检查与人工审阅；未声称该脚本PASS。AGENTS 207→43行，gate55→24行，alwaysApply14→6行；未动应用源码或设备，原UI/性能待办保留。

- 2026-11-11 用户核对「深度可定制初心」：此前总述仅列可调类别，未完整表达深度。架构新增§1.1集中记录完整产品目标：成套设计语言、布局/槽位/页面配方、组件状态、真实状态驱动动效、按角色材质、资源场景、主题声明编辑属性、原生默认与深度覆盖、通用能力扩展、整壳/Pack/后续系统完整消费。AGENTS替换单条核心原则并引用，保持43行；open-work引用，不删待办。修复架构中对已删除AGENTS§6.0a的悬空引用。本轮仅补需求定义，未声称这些能力已实现，未修改应用或设备。

- 2026-11-11 原生双风格修复代码步：新增 appearance.renderers.v1（Material48/Miuix53独立浅深角色、原生继承与单独卡片圆角），严格解析新profile、能力/角色/数值校验、可编辑/重置/Pack与Session往返；Material采用SukiSU同版MaterialKolor5.0.1完整色板后稀疏覆盖，不再把secondary/tertiary压成primary，且旧包色不受Miuix独立override污染。默认包0.2.0，原生列表/分段组、按钮/Slider恢复原生默认，明确材质仍可启玻璃，开关仍可拖/形变；字体含Material30字级与Miuix未指定行高安全缩放。主题分类由七卡改下拉，工作室统一业务列表/分组与诊断折叠，底栏按实测文字宽度显示选中标签；Pager不再常驻相邻Catalog，Material页转场用自身MotionScheme。修复编辑switch擦除其他controls与mtz/COUI残留上一主题profile/visual/controls/materials。
- 前一阶段真机仅部分检查：native-renderer-qa 008/010 Material工作室/主题与011 Miuix图已查看；首启字号Unspecified算术FATAL已修且补单测。截图曾先于Pager稳定导致画面与后续dump不一致，不能当最终全区证据。用户最新要求手机不可插，本轮不连接不装机，继续源码工作；双风格视觉/流畅度/横拖/冷启完整验收仍待设备。
- 本步离线验证：:design-kit:testDebugUnitTest（72）+:theme-studio:testDebugUnitTest（10）共82 tests/0失败；assembleDebug、双lintDebug（0errors）、verifyGlassBackend、verifyStudioUiBoundary BUILD SUCCESSFUL；原始169文件SHA/文件集与Material边界guard通过；默认Pack Python校验通过。MaterialKolor MIT全文已随应用附带。以上仅代码/构建验证，不把用户否决的视觉/性能宣称已完全修好。

- 2026-11-11 玻璃后端随Pack代码步：glass.backend（kyant/liquify/prismal，可空兼容旧包）+materials.backend.v1，原宿主偏好仅作为旧包fallback；选择后写tokens并flush，导入/订阅由tokens派生实际后端，新包覆盖旧宿主偏好。mtz/COUI不继承上一包backend，Miuix壳仍Kyant且界面说明。Kit74+Studio11=85单测、assembleDebug通过；测试三后端ZIP/原子Session往返、无能力/未知值拒绝、Pack优先级，未连接手机，不宣称视觉/进程冷启实测。

- 2026-11-12 深度定制作者属性代码步：editor.properties.v1 + editorProperties，支持number/integer/toggle/color/choice/text、范围/步长/单位、分组/高级项、依赖启停和逐项恢复默认；直接绑定真实tokens，无第二预览状态，拒绝未知/缺失标量、错类型、越界/非步长值、重复目标/ID、缺失/循环依赖与无能力声明。默认值额外跑真实组件契约但不重复哈希素材；编辑用原有IO debounce保存/lifecycle flush，整数不静默截断。新增主题属性分类、原生双风格输入与author-tools示例一键试用（11项、六类型）；导入mtz/COUI清除上包声明。Miuix嵌套theme保持稳定结构并显式传字级，首次角色覆盖不再切换宿主结构。
- 作者属性验证：Kit80+Studio11=91单测/0失败，assembleDebug；双lintDebug0errors、两门禁、Material旧控件边界及三库169文件源锁检查通过（最后稳定主题结构修改后重跑构建/单测）。默认/FlClash/作者包Python校验与畸形属性拒绝通过；用临时uv环境jsonschema4.25.1验证Draft202012 schema及全部仓内/内置包通过，补齐旧schema遗漏的已实现controls/系统字段与材质edgePadding/槽位，未改应用依赖。原生几何/渲染动态效果仍需真机，用户要求不连接手机，本轮未做adb。作者仍需在包中声明并初始化目标，尚无可视化新建声明工具，不声称所有深度定制目标已完成。

- 2026-11-12 Material弹层/预览纠偏：无显式overlay皮肤/材质时，Dialog走BasicAlertDialog/Material Surface，Sheet走真实ModalBottomSheet，Menu用真实Popup+MD3 Expressive DropdownMenuGroup/SelectableDropdownMenuItem；原生默认不因chrome模糊自动套玻璃，显式Pack几何/玻璃仍走可定制portal；useGlass=false优先于材质槽位，关闭玻璃不丢弹层。真实popup按实际窗口定位、RTL/贴边/上翻钳制；Catalog菜单测量真实按钮锚点。Material完整主题预览使用同一Material原生行/开关/Slider/Button与色角色，移除该分支旧Miuix预览；玻璃卡参考显式forceGlass。
- 本步验证：Kit80+Studio14=94单测/0失败（新增native/自定义overlay策略、关玻璃、实际菜单窗口边界与RTL位置），assembleDebug+Studio lintDebug0errors+两门禁通过，三库原文件锁与Material禁止旧控件guard通过。本轮遵从用户要求未连接手机，实际弹窗位置、交互观感/键盘/返回/帧时间仍待真机；不将编译或数学单测当作视觉验收。


- 2026-11-12 用户撤回误发的装机/默认桌面/KDE请求，继续Studio未完功能，不操作设备。新增融合商店：OpenMIUI内置包和HTTPS目录源、SukiSU schema1/设备访问与刷新协议，搜索/筛选/来源启停增删、按源缓存和维护态、下载进度/真实取消、大小/SHA256校验、临时文件及原子替换。访问凭据只在应用私有区，排除备份/设备转移；仓库无真实凭据/远端作者素材。仅GET核对公共目录返回401，未在开发环境申请远程设备凭据，公共源端到端仍待验证。
- 同步补SukiSU v1–v5 SKTH AES-GCM及明文ZIP转换：完整认证后解析，有限解压/转码PNG、资源索引；浅深seed/配色角色/交互/玻璃分支、背景滤镜/锐化/横幅状态条/贴纸变换/文字/导航图标进通用Pack，未映射root业务等明确报告。四个管理器图标按位置映射工作室/预览/关于/主题，无root业务。新增Kit自有appearance.scene.v1与appearance.variants.v1（theme/chrome/motion/scene/glass），Scene编辑器和自绘scene-tools内置主题。通用编辑同步分支同字段但保留其他差异，作者可绑定指定分支；mtz/COUI清除新场景/分支/高级玻璃残留。
- 作者工具不再只读外部声明：原生双风格输入支持新建/编辑/排序/删除元数据、范围/步长/默认、选项/分组/高级/依赖；依赖/删除/默认及真实目标契约校验后才保存。 未变更资源在参数编辑时不重复哈希，导入/导出仍完整校验；新图片内容寻址并清理无引用内部图片，IO验证后防止覆盖较新主题。
- 玻璃补接：新Apache适配使用完整库公开runtime effect API与原Backdrop shader保留版权，Kyant/Liquify连续强度不再转布尔，169上游原文件未改；materials.advanced.v1及9槽材质全参数编辑随Pack/Session保存。Material显式Liquify玻璃菜单由真实LiquidGlassGroup融合/拉断展开收起，选项在收起后回调，避免选后切renderer重开菜单；Prismal范围滑块、每source共享亮度采样、可调亮度/模糊响应、父玻璃导出供嵌套控件采样；渐进导航模糊使用真实Gaussian分支+清晰分支及分区权重，同一表面只用一个后端。高级参考舞台独立，不改变周围chrome。未声称这些GPU效果已实测或卡顿已解决。
- 本轮最终离线验证：Kit86+Studio21=107单测/0失败错误；assembleDebug、双lintDebug（0errors）、verifyGlassBackend/verifyStudioUiBoundary通过；tools/glass/verify_sources.py完整169文件SHA/文件集、verify_material.py边界通过。全部示例/内置包Draft202012 schema和scene-tools Python验证通过。测试包含真实SKTH/认证失败、ZIP与原子Session往返、浅深/指定分支作者编辑、错误类型/缺图/路径/大小/hash拒绝、设备访问协议本地响应和维护/离线缓存。产物artifacts/studio-fused-store-framework/theme-studio-debug.apk，详见report.json/verification.log。无手机/模拟器，未真机渲染、触屏、进程冷启或帧比较；更深层布局/页面配方及uwu系统集成仍按产品目标保留，不把这些代码步称作产品全验收。

- 2026-11-12 真机部分测试：一加12安装aa228ff成功，原应用状态已本地备份。Miuix工作室、切Material、商店搜索Default及主题详情可操作；已查看相应截图，不能代替双风格全区验收。公共SukiSU源刷新返回Software caused connection abort，未记联网通过；场景示例应用显示导入成功，后续冷启/往返与高级GPU交互尚未验收。默认Material暖机六滑aa228ff debug 216帧/jank35.65%/P95 89ms；ae1dab7 debug 171帧/jank49.12%/P95 150ms，均差，单轮安装/编译/温度差异不支持稳定改善结论。已恢复最新debug包，未操作系统主题或默认桌面。证据artifacts/device-test/fused-framework-qa。
- 用户指出仍严重卡顿并换机；新连NX721J/SM8650（320243913409，1116×2480），未预装Studio，已安装aa228ff并冷启动952ms、查看默认工作室截图。采帧前USB断开，ADB列表为空，测试guard已阻止继续输入。准备自适应分辨率、每次操作检查前台、测量区间无uiautomator dump的12滑/atrace脚本；非debug assembleRelease BUILD SUCCESSFUL，本地debug证书签名APK SHA256=1e4970af1d86ce95209958bb5d790dd62ba496b2ea99ac5eddd326e74a257f21，仅留ignored artifacts，未装机。新机帧/trace仍待连接，未定位唯一瓶颈、未改性能源码、视觉/性能仍FAIL。

- 2026-11-28 架构反思与项目重定位（**PrismEngine M0 完成**）：用户明确真正产品愿景并非单纯复刻 MIUI/HyperOS 或堆砌扁平参数表，而是为类原生 Android 提供跨应用统一、可嵌入布局拓扑与自定义动画函数的无头语义主题框架（典型标杆：同一宿主从默认 `md3-expressive` 一键变形为 `win10-metro` 动态磁贴 + Panorama 枢轴 + 3D Pointer Tilt + Turnstile 转场）。经用户拍板：① 项目正式命名为 **PrismEngine**；② 全仓统一纯 **Apache-2.0** 并自举（`:prism-core` 内置零捕获 MD3E 基线，`:prism-studio` 用自家语义原语重写以清退 SukiSU GPL 代码，玻璃后端与 `.mtz`/COUI 导入解耦为可选插件）；③ 本轮先彻底完成全套顶层纲领、架构规范（`docs/prism-engine-architecture.md`）、M1–M6 重构路线图（`docs/prism-refactoring-roadmap.md`）、`README.md`、`AGENTS.md`、规则/hook/验证清单与 `notes/` 切换，尚未修改 Gradle 与应用源码，待用户确认后推进 M1 代码重构。

- 2026-11-28 **PrismEngine M1–M3 闭环全部 PASS（含 NX721J 真机 120fps 验收）**：
  - 落地纯净 Apache-2.0 三模块 `:prism-core`、`:prism-runtime`、`:prism-studio` 与 `verifyPrismBoundaries` 门禁（147 个白名单 Apache-2.0/MIT 依赖，源码级禁止 GPL/Miuix/离屏捕获调用）。
  - 扩展通用 `ControlStyle`（`expressive` / `angular_flat`）与 `OverlayStyle`（`expressive` / `full_bleed_band`）数据契约，实现 Win10 Mobile 直角细轨垂直矩形滑块（单 `awaitEachGesture` 防 Pager 抢滑）、2dp 粗边框直角下拉框、直角开关、粗边框按钮与 WinPhone 全宽贴边横带弹层（Dialog / Sheet / TextInput / Menu），100% 由 `win10-metro.prism` 驱动，零 `themeId` 硬编码。
  - 验证 PASS：`:prism-runtime:testDebugUnitTest`、三模块 `lintDebug`（0 errors）、`assembleDebug` / `assembleRelease`（R8）、`verifyPrismBoundaries` 全绿；`NX721J`（SM8650，1116×2480）Release APK 实测双架构截图核验、动态磁贴背面翻转（`866 Mbps`）、直角滑块横拖 `42.0% → 82.25%` 无误切页、杀进程冷启持久化、crash 0；12 次连续滚动 `gfxinfo`：**MD3 Release Jank 1.69%（827 帧，P50 5ms / P95 10ms）**、**Metro Release Jank 0.00%（839 帧，P50 5ms / P95 6ms / P99 7ms）**。证据见 `artifacts/device-test/prism-nx721j-qa/`。下一里程碑：M4 完善自举 `:prism-studio` 并清退旧 GPL `theme-studio`。
- 2026-11-28 **Win10 Mobile 深度精修 + AOSP 系统集成优化 & AOSP Agent Skill**：
  - 通用契约扩展 `TileSpan.Strip`（`4x1` 紧凑全宽条）、`PaletteMode.Exact`（保真高饱和强调色不被 MaterialKolor 洗淡）、`TransformChannel.FlipX`（上下翻转动态磁贴）；`win10-metro` 升级为纯黑 OLED `#000000` + `#1F1F1F` 磁贴 + `#0078D7` Windows 蓝、轻体（`FontWeight(200)`）同字号 Pivot 枢轴头、WinPhone 标志性圆形细边图标底部 AppBar（Metro Expo 平滑展开）及全宽横带弹窗 250ms Metro Expo Out 滑入动效。
  - AOSP 工程化：新增 `SystemThemeObserver` + `SafeBootGuard`（连续崩溃自动熔断回退 MD3E 基线）及单测 `SystemThemeBridgeTest`，落地 `aosp/Android.bp`、`aosp/sepolicy/prism_theme.te`、`docs/prism-aosp-integration.md` 及专属 Agent Skill `.agents/skills/prism-aosp-integration/SKILL.md`。
  - 验证 PASS：`:prism-runtime:testDebugUnitTest`、三模块 `lintDebug`（0 errors）、`:prism-studio:assembleRelease`（R8）、`verifyPrismBoundaries` 全部通过；新版 Release APK 已签名安装至 `NX721J`，因设备自动锁屏未采集本版实机截图（待解锁后复拍）。
  - 2026-11-28 **AOSP 共享主引擎一处升级优化**：新增 `PrismEngineProvider` SPI、`PrismEngineLoader`（`ServiceLoader` 自动发现 + `PRISM_ENGINE_ABI_VERSION` 校验 + 异常安全回退）与 `RuntimeEngineProvider`（`META-INF/services`）；升级 `aosp/Android.bp` + `aosp/org.prismengine.engine.xml` 为 `/system_ext/framework/org.prismengine.engine.jar` 系统共享库模式，宿主仅静态链接 `prism-core` 并声明 `<uses-library android:name="org.prismengine.engine" android:required="false" />`，确保更新主引擎后全系统支持 Prism 的应用无需重编即可同步使用最新引擎。同步更新 `docs/prism-aosp-integration.md` 与 `.agents/skills/prism-aosp-integration/SKILL.md`。
  - 2026-11-28 **全局通用性铁律 + 单应用定向定制（`apps/<packageName>/`）**：清除 `win10-metro` 中的 `"PRISM STUDIO"` 硬编码标题，新增 `{title}` 占位符模板支持（如 `"{title} 喵～"`），并在 `AGENTS.md` 写入全局主题严禁硬编码宿主标识红线；落地 `.prism` 单应用定向覆写机制（`apps/<packageName>/(archetype|motion|tokens).json` 预编译、按宿主 `packageName` 自动匹配、部分覆写自动继承全局、导入导出无损往返、路径穿越拒绝），配套单测 `PerAppOverrideTest`。
  - 2026-11-28 **全局正则文本变换管道 + 小米 `.mtz` 导入插件 Phase 1**：新增标准 Regex 文本变换管道 `PrismTextPipeline` 并全量接入全界面 8 类文字作用域（保留 TalkBack 原始语义）；新建纯 Apache-2.0 可选插件模块 `:prism-importers-legacy`，实现明文 `.mtz → .prism` 转换器 `MtzToPrismConverter`（`description.xml`、嵌套模块浅深色、`com.android.settings`/`contacts` 等自动生成 `apps/<packageName>/tokens.json` 单应用覆写、加密模块跳过报告与未映射清单），接入 `:prism-studio` 一键导入与转换报告展示，配套单测 `MtzToPrismConverterTest`。
