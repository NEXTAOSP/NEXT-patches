# AuroraAOSP 新版设计与接入边界

更新于 2026-11-15。本文记录新版方向与源码接入进度。通用工作约定见 [AGENTS.md](../AGENTS.md)。

## 1. 基线与范围

- 新版上游 AOSP 基线为 **uwuAOSP 17.0.184**，项目品牌、产品目标（`aurora_<device>`）、系统属性（`ro.aurora.*`、`ro.modversion`）与构建产物统一为 **AuroraAOSP / aurora**，面向多机型；不再以多套 ROM 功能集合叠加作为开发方式。
- 2026-11-12 已归档本地工作并删除旧 Voltage 编译树；`source/` 切换到 uwuAOSP 官方发布清单；**2026-11-22 已升到 `17.0.182`，之后已升到 `17.0.184`**（`config/sources.json`），同步与 verify 见当日日志。旧功能尚未全部迁移。
- 基线仓库、清单和参考源码清单记录在 `config/sources.json`，目录与下载方式见 [源码布局](SOURCE-LAYOUT.md)。
- `cerro` 是现有设备适配与实测经验来源，不是公共系统能力的唯一目标。新增机型需提供独立产品配置、能力声明与测试记录。
- 本文列出的能力已获得产品方向授权，可按依赖逐项推进；具体来源不清晰或存在互斥实现时，先调查并形成具体选择，不需要为常规实现步骤重复请求批准。
- 旧能力按新版需求逐项迁移；历史实现是参考材料，不因已有代码或历史“已接入”状态而默认带入。

## 2. 液态玻璃与应用底栏

目标：内置 LiquidTab 与 penguinos 的应用底栏液态玻璃修改，并为系统各位置提供可复用的液态玻璃 API。

**QS 目标已明确：类原生面板的实时后景折射、透镜形变与色散；模糊仅作辅助。** 不以普通 blur、白色描边或静态壁纸效果代替验收。源码核对、跨窗口输入方向与零模糊验收见 [原生 QS 液态玻璃](features/20261112-qs-liquid-glass.md)，经典 QS 的首个材质区域已接入，待统一构建和设备验收。

- 参考 [LiquidTab](https://github.com/big-dictator/LiquidTab)。已核对仓库 README：该项目为 LSPosed 模块，包含共用渲染实现和按应用组织的适配代码；不能假定它本身提供了 AOSP framework API。
- 已定位 `Project-PenguinOS`，参考仓库清单见 `config/sources.json`；已在 Dialer 的 `java/com/android/dialer/util/LiquidGlass.java` 和 `GlassPanel.java` 确认玻璃实现。各应用的具体接入范围仍需逐项核对。
- 用户确认另一项参考为 **HyperLight**，作者仓库为 [KiminonawaResa/HyperLight](https://github.com/KiminonawaResa/HyperLight)，已通过代理克隆到 `reference/upstreams/hyperlight/`。当前公开 main 检出仅有 README、图标和忽略配置，尚未取得 Android 模块实现源码，不能标成“源码已取得”。目标玻璃材质与系统界面能力需按 AOSP 接口接入并复用共用渲染核心，不假定 HyperOS 专属 Hook 可直接在 uwuAOSP 使用。
- 已取得 **Backdrop / AndroidLiquidGlass** 与 **HyperSpring** 的实际开源渲染代码，作为 HyperLight 效果的替代实现参考；不依赖 HyperLight 提供源码。首个材质区域已接通实时跨窗口背景输入。
- 系统材质核心统一管理采样、模糊/折射、圆角、高光、色彩和生命周期；分别向 SystemUI、系统应用等实际消费者提供合适接口，避免复制多套渲染核心。
- 第三方应用底栏采用独立适配层，记录包名、版本范围、适配机制及失败回退。系统原生渲染与应用 Hook 的能力边界应明确。
- 引用代码时核对对应 revision 的许可证与 NOTICE；LiquidTab 的代码和所含第三方应用图标不能视为同一授权来源。
- 验收包含深浅色、不同尺寸/方向、键盘和底部 inset、触控/无障碍、应用升级失败回退，以及持续动画时的帧耗时与功耗。
- 无法使用玻璃效果时提供统一的可读材质回退；不能靠遮罩盖住内容来伪造底栏适配完成。

## 3. 截图蒙版与酷安参考能力

按用户指引通过 UsefulSaved 读取保存正文，已读取两条原帖；第三条的项目名称由用户补充确认为 HyperLight。保存内容、用户确认和源码核对结果分别记录，不能把评测中的描述视作已验证实现。

- **截图蒙版：** [酷安 74210631 / YuiOfAstora 的动态](https://www.coolapk.com/feed/74210631?s=YTFiN2Q1YWYyMjUxNjI1ZzZhZjQ4N2Ezega1672)，UsefulSaved **ID 91，正文状态 full，已读**。实际内容是两款导入 Snapmod 的 `.mod` 带壳截图模板；新版截图能力应参考该外框/模板方向。保存正文中的资源超链接仅剩“查看链接”，尚未取得模板文件。已定位并克隆 [gavinliu/Snapmod](https://github.com/gavinliu/Snapmod)，该公开仓库为站点/文档，不能当作 Android 应用源码或模板已取得。
- **额外功能，排除 Pixel 相关部分：** [酷安 74220300 / Shinkai Project 评测](https://www.coolapk.com/feed/74220300?s=OGNjODg5NjkyMjUxNjI1ZzZhZjQ4N2Riega1672)，UsefulSaved **ID 95，正文状态 full，已读**。收藏描述的候选能力包括允许应用降级、悬浮旋转按钮开关、环境伪装、游戏空间的内存管理/弹幕通知、应用克隆、小窗侧栏及本地应用备份。对应来源已定位为 [ShinkaiProject](https://github.com/ShinkaiProject/shinkai_manifest)，相关源码纳入下载清单。实现前用代码与上游对比，区分额外能力与 Pixel 专属功能；不将评测中的流畅度评价作为测量结论，也不整包引入 Pixel 服务。
- **HyperLight：** [酷安 73621693](https://www.coolapk.com/feed/73621693?s=NzYwZDVkNTcyMjUxNjI1ZzZhZjQ4OGJhega1672) 对应项目由用户确认；该编号原帖在 UsefulSaved 中仍未命中，不宣称已读取原帖。另已读取相关收藏 **ID 151 / [红龙驭者椎名立希的动态](https://www.coolapk.com/feed/72415886)** 和 **ID 127 / [安卓模块的液态玻璃都做错了？](https://www.coolapk.com/feed/73089554)**，两条均为 full。前者讨论玻璃效果的可读性与深浅模式混色，后者讨论折射方向；当前工具返回的是保存文本，未核对其配图，不能由此推断精确渲染参数，也不将这两条冒充原帖。

三个方向现已明确为 Snapmod 带壳模板、Shinkai Project 的额外能力、HyperLight。尚缺模板的实际资源地址和 HyperLight 原帖的可核对内容；已有保存正文的条目不再标为“未读”。


隐藏与环境兼容：保留 uwu Keybox/PIF；按 [Neoteric HideDeveloperStatus](features/20261122-neoteric-hide-developer-status.md) 按应用隐藏调试状态。对照与利弊见 [20261122 对照](features/20261122-uwu-neoteric-aospa-hide-compare.md)。旧 [Custom ROM Hide 方案](features/20261115-per-app-rom-hide-plan.md) 已退役。

## 4. Flyme Alive 原生壁纸

目标：参考 Open Alive，实现与 Flyme Alive 对齐的原生系统支持；**不得用类似 Open Alive 的独立动态壁纸实现替代交付**。

- OpenAlive 参考仓库已定位为 [Maga-King/OpenAlive](https://github.com/Maga-King/OpenAlive)。Flyme Alive 的目标版本、素材格式及交互对齐范围仍需验证。
- 先确认目标素材/场景协议、所需渲染能力，以及息屏、锁屏、解锁、桌面和应用切换中实际需要的联动，再确定系统接入点。
- 验收需覆盖目标演示中的系统状态转换和动画衔接；仅能在壁纸选择器中设置并播放，不足以宣称原生支持。
- 区分素材兼容与视觉重现，说明实际支持的资源范围；记录失败回退、资源释放、功耗和不同显示能力下的行为。
- 旧版场景天气壁纸不能直接当作本需求已实现。

## 5. 晚加载 root

- **2026-11-15 用户确认：整体流程与逻辑全部沿用旧版最终 KSU grant 实现。** 以 [旧版功能说明及新版迁移约束](features/20261001-kernelsu-system-grant.md)、`vendor/auroraos/ksu-grant/` 实际代码和排障文档中的最终修订共同为准；旧版设计已由用户反复踩坑调通，不重新选型或擅自简化。
- 保留默认启用策略、管理器选择与配置读取优先级、管理器自身 libksud 与数据目录回退、init 授权及 SELinux 处理、加载页与第三方应用管控、模块存活判断、管理器切换/失败回退、selinux_hide、一次软重启和解冻恢复的完整顺序。旧兼容键、drop-file、修补标记与残留清理条件也随链路迁移。
- uwuAOSP 迁移只适配源码接口、构建/产品接线、SELinux 构建检查及目标设备的 KMI/路径等必要差异，保持旧版行为和默认值；不能借适配删除冻结、放宽或软重启环节。遇到无法等价接入的差异，记录具体阻塞，不静默更换设计。
- 不把 cerro 的 KMI 和路径直接宣称为所有机型通用；设备适配不得改变上述流程。验收覆盖关闭、首次加载、已加载、管理器变化、失败恢复和重启，按旧版实际模块及授权生效判定，不以脚本退出码或文件残留判成功。
- **2026-11-16 已接入 uwuAOSP 源码**（KSU grant、Settings 页、加载页、AMS 锁定、sepolicy 白名单）；2026-11-17 `uwu_cerro-cp2a-user` OTA 构建通过。真机验收因手机 sideload 时 USB 掉线尚未完成，未验收前不宣称功能完成。

## 6. DEX、性能调度与音频

- **DEX / 桌面模式。** 采用 PenguinDex，复用 uwuAOSP 原生外屏窗口管理和连接选择。已接入触控板、桌面控制面板和 Dock。Penguin Launchpad 已接入 Launcher3 应用数据；控制面板复用状态栏点击入口。参见 [PenguinDex 接入](features/20261114-penguin-dex.md)。
- 进出桌面模式必须恢复原有方向、导航、边缘返回和任务栏状态；分别报告本机桌面、外屏、键鼠和热插拔实际支持情况。旧 PC Mode 的已知问题不是可继承的验收结果。
- **Axion 性能自定义调度：** 盘点对应来源的实际功能并逐项接入，支持机型能力内的自定义策略。配置模型与厂商 power/thermal HAL、内核节点后端分离。
- 设置必须有实际消费者和可观察效果，覆盖生效时机、优先级、冲突处理和默认值恢复；不能仅保存属性就声称调度已生效。性能/功耗需同条件测量，不能靠关闭温控作为默认优化。
- **EvoX 杜比：** 核对具体仓库/revision、依赖与可获取的组件，按设备音频栈适配；验证扬声器、有线/蓝牙输出及通话/录音回归，不假定某套音效包适用于所有设备。

## 7. AviumUI 与 WooBoxNX 实用能力

- **AviumUI：** 保留用户希望加入“那几个很好用的功能”的方向。旧版 [便利建议 / 绝招 / 优化配置文件 / 轻量小窗](features/20260830-avium-four-settings.md) 作为候选参考；具体保留项尚待逐项收敛，不将整个套件或锁屏功能自动纳入。
- 优化配置、自由窗口等能力与新版性能调度、DEX 共享对应服务，避免出现两套互相覆盖的策略和手势入口。
- **WooBoxNX：** 参考 [仓库](https://github.com/Blizzardwhite/WooBoxNX) 的部分能力，要求面向多机型、允许自定义。README 明确该项目面向 MyOS14 / RedMagicOS 9 的 Xposed 增强，不能直接当作通用 AOSP 实现。
- 接入前列出采用的具体功能，把 MyOS 专属类/资源 Hook 翻译为对应系统能力或隔离为设备适配；缺少厂商组件时说明不支持，不伪造成功。

## 8. 自定义按键映射与反馈

目标：允许用户自定义按键行为，并独立自定义视觉、震动和声音反馈。

- 输入层区分可映射的实体键、滑块等事件与系统保留动作；按设备能力提供按下/释放、短按、长按或组合等实际支持的触发方式。
- 动作映射与反馈呈现解耦；视觉、震动、声音可独立开关与配置，不依赖一款特定手机的物理按键布局。
- 视觉方向包含 iOS 式按键边缘突起、OnePlus 三段式滑块提示、苹果式屏幕边缘反馈。支持自定义效果、显示位置、尺寸、颜色、持续时间与动画；屏幕旋转、刘海/挖孔、圆角和 inset 应正确适配。
- 震动在硬件能力内提供波形/强度/时长等配置；声音提供音效和音量等配置，遵循静音、勿扰与无障碍相关约定。
- 配置页提供预览与恢复默认；验证锁屏、通话、相机、桌面模式及不同方向下的冲突和恢复，不让反馈层截断基础输入。

## 9. 接入与交付顺序

以下是按依赖的建议，不代表已启动所有功能，也不自动改变用户后续指定的优先级。

1. 固定 uwuAOSP 基线与可重放补丁。按最新安排先接入功能，统一启动独立后台编译，随后验证设备启动和使用场景。
2. 收敛产品配置和 apply 入口，建立公共能力/设备适配边界，保留旧版可追溯性。
3. 以实际消费者建立共用玻璃与交互接口，按功能增量接入；原生 Alive 单独做技术验证，不与普通动态壁纸混淆。
4. DEX 先选型；root、调度与音频按设备能力分别验证。所有用户指定能力都需逐项记录状态，不能用接入数量替代完成度。

每项功能文档至少说明：用户行为、来源/revision、依赖与支持范围、真相源与重放方法、配置/恢复行为、构建目标、实际真机证据和遗留问题。

## 10. PenguinAOSP 对照

已从另一台电脑只读核对 PenguinAOSP。两边的 uwuAOSP 17.0.181 检出在 frameworks/base、frameworks/native、Launcher3、Settings 和 uwuSettingsExt 五个项目的 HEAD 一致。远端很多实现来自未跟踪的工作区文件，具体复用以内容核对为准。

- DEX 已参考远端接线并修正应用数据、手势和释放路径。远端真机记录覆盖 APK 安装，外屏行为待验收。[PenguinDex 接入](features/20261114-penguin-dex.md)
- 远端 FT09 的应用底栏在 ViewRoot 中探测控件并调整布局和触控。可参考其 View 与 Compose 适配细节；Aurora 需要明确应用适配范围以及关闭后原样恢复。QS 使用当前 Aurora 的跨窗口折射。
- 远端 FT22 记录了原生 Doze、Keyguard、息屏亮度和壁纸可见性触点。现有接入依赖 OpenAlive APK，并在 SystemUI 内反射载入其时钟。原生 Alive 移植可复用生命周期定位，仍需自己的系统场景与素材入口。
- 远端 FT23 的设备实现使用 EvoX `cnb` HIDL DMS 栈，记录了 cerro 上服务运行和设置页可打开。Aurora 当前下载的 `cnb-aidl` 使用 AIDL effects，需按设备选择整条音频栈，统一构建之前不可混合两套二进制与策略。
- 远端 FT37 的 Avium 已验证四个设置入口；轻量小窗与特定机型的性能后端仍需运行验证。优先复用 uwu 现成的手电、耳机、验证码和剪贴板便利建议。

## 11. 互联与个人云

设备会话改从 NectarLink 派生；ZeroTier 继续作为系统 TAP。文件备份和个人云本轮不做。Oink 已放弃。设计见 [Aurora 互联规划](AURORA-INTERCONNECT.md)。

## 12. 首批五项

用户授权先选择五项边界清楚的功能完整推进：旋转建议按钮开关、允许应用降级、状态栏时钟显秒、网络流量箭头显示控制、NFC 提示音开关。源码与入口已接入。后续已接入通用截图蒙版、应用分身、经典 QS 首个折射区域、熄屏音量键映射和 PenguinDex 外屏功能。仍待移植的范围包括全部按键反馈、应用底栏与系统其他位置玻璃、Flyme Alive、晚加载 root、Axion 调度、EvoX Dolby、Shinkai 游戏空间/小窗侧栏/本地备份，以及 Avium 和 WooBoxNX 尚未确定的选定能力。Android 构建和设备验收在移植后统一执行。基线、重放/撤销和独立后台构建入口见 [首批说明](../patches/uwu/first-five/README.md)，逐项文档见 [功能索引](features/README.md)。
