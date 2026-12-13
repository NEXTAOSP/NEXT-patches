# 酷安调研笔记（OpenMIUI）

> 采集时间：2026-10-22（含「MIUI系统界面组件」+ **HyperLight** 话题图谱增补）  
> 账号：爱玩电脑的小融融（uid 35984933）  
> 来源：收藏夹「系统」+ HyperOS4 / MIUI14 / MIUI系统界面组件 / **HyperLight** + 帖内 `#话题` 外扩

## 0. 对 OpenMIUI 有什么用（结论先行）

收藏夹「系统」**偏刷机/内核/跨品牌 ROM**。UI 规格有两条主线：

- **广度**：[MIUI系统界面组件](https://www.coolapk.com/t/MIUI系统界面组件)（hot≈10万）—— 组件包/教程/合集，约 230 帖热度样本。
- **深度**：[HyperLight](https://www.coolapk.com/t/HyperLight)（hot≈3.7万，作者 [@愛君の名は](https://www.coolapk.com)）—— 当前最完整的 **LSPosed 级 SystemUI/桌面材质规格书**（液态玻璃、堆叠通知、触摸光晕、全局玻璃参数）；约 **156** 帖。

对 OpenMIUI 最有用的结论：

1. **社区在改什么**：控制中心/通知中心材质与布局、堆叠通知与锁屏下沉、状态栏/大时钟、超级岛、仿 iOS 组件；**HyperLight 把其中「高光/液态玻璃 + 通知堆叠」做到版本化 changelog 级细度**。
2. **改法分层（技术路线图）**：
   - **系统界面组件 APK**（常需核心破解 / Root）—— 替换/注入 `MiuiSystemUI` 类资源与布局；
   - **反编译改 smali/xml 教程**（如搜 `isSupportBlurS`、`miui_ns_n*`）—— OpenMIUI 做成 **源码级开关**；
   - **Magisk/LSPosed 模组**（**HyperLight**、HyperChanger、HyperStar、HyperCeiler/西米露、澎湃增强）—— **行为规格宝库**；
   - **主题商店素材** —— 视觉参考，非系统能力。
3. **优先对照作者/系列**：`愛君の名は`（HyperLight + AddedSeriesHome）、`Mari0us`、`MonetCarlos`、`horla`/`EG`、`HyperChanger`/`HyperStar`/`HyperModifier`、MAHDI 多布局控制中心。
4. **挖帖方法**：帖子正文里的 `#话题#` 是图谱入口——从 HyperLight 外扩到 AddedSeriesHome / HyperOS主题 / hypercelier / 高仿iOS 等，比只刷 HyperOS4 总版有效得多。
5. **底座旁证**：收藏里 Lineage/SM8250 内核帖说明 uwuAOSP 路线可行；UI 规格以 §4–§5 为准。

---

## 1. 收藏夹「系统」（id `4895650`，约 56 条）

### 1.1 整体画像

- 实体：约 51 条动态 + 占位/卡片
- 主题分布：KernelSU/SukiSU、Magisk、一加/ColorOS 模块、小米 SM8250 内核、刷机包索引、少量 HyperOS/MIUI 相关
- **与 OpenMIUI 强相关偏少**；大量是 root 环境与他牌 ROM，作「玩机基础设施」参考即可

### 1.2 与 OpenMIUI 相关的收藏条目

| 标签命中 | 帖子 | 作者 | 要点 |
|------|------|------|------|
| 模块, KernelSU | [#66199157](https://www.coolapk.com/feed/66199157) | @一只小小w | 家人们！我肥来啦～ 永久更新链接在此，赶紧收藏别迷路！ 查看链接 提取码：dztb ⚠️ 重要提醒： 里面有SukiSU Ultra和KernelSU NEXT两个版本，千万别刷混了！ 刷的时候一定要对应自己设备的内核版本，版本不对容易变砖 |
| HyperOS, MIUI | [#69700122](https://www.coolapk.com/feed/69700122) | @ApartTUSITU | 基于 LineageOS/android_kernel_xiaomi_sm8250 的 lineage-23 分支，为所有小米 SM8250 (高通骁龙 865/870) 设备编译了内核。Made by SO-TS。 内核源码: 查看链接  |
| MIUI | [#67088487](https://www.coolapk.com/feed/67088487) | @ApartTUSITU | #ProjectTreble# #内核比rom还重要# #OpenTreble# 为所有 Xiaomi SM8250 机型编译了 BACKPORT 5.10 BPF 的内核，可以拿来开安卓 16，并解决了由空指针导致的内核恐慌而重启的问题。 |
| 模块, Magisk | [#69953029](https://www.coolapk.com/feed/69953029) | @慨miru | #那些好用的magisk模块# #一加Ace6# #一加11# 欧加真保9008更新助手【防熔断】3.0版本来了 本来想跑路但是很多人鼓励我继续搞[流泪] 手机端保免授权9008更新工具 这是模块+WEBUI，先刷入打开UI了解一下怎么使用 |
| LSPosed, 控制中心, 桌面, 模块, 通知, 状态栏 | [#73484483](https://www.coolapk.com/feed/73484483) | @Rikumi | ColorOS Mod 1.0.4 版本发布，让 Flyme 精神永续 本模块建议与某 Tool（不让引流）配合使用，功能完全互补，Tool 是调整系统内的功能开关，我的模块是深度修改系统功能，以及改进 ColorOS 一些明显智障的设计。 |
| 桌面, 设置 | [#67795907](https://www.coolapk.com/feed/67795907) | @血乄公子 | OS3体验版 移植小米 17 Pro Max#OS3.0.20.0.WPBCNXM 修复升降，基带，nfc 内核 @ApartTUSITU 提供 升降，nfc @相见即是缘 方案 高级设置 @白羊唐黎明 堆叠桌面 @阳光沐雨 相机 @Sun |
| HyperOS, MIUI, 模块, Magisk | [#53088445](https://www.coolapk.com/feed/53088445) | @Shyee | #红米K30Pro# #HyperOS# #Magisk模块# ####*❤️前提❤️*#### 此文适用于MIUI或HyperOS 不用root也行（需要第三方twrp） 但是你要解bl锁是肯定的 只要你手机是K30Pro/变焦版 包你学 |
| HyperOS, 控制中心, 桌面, 通知, 图标 | [#65988943](https://www.coolapk.com/feed/65988943) | @你姑好像尼姑 | 其实不是中国六大手机OS 华为鸿蒙OS、小米HyperOS、OPPO ColorOS、vivo OriginOS、荣耀MagicOS和魅族Flyme，更改用第三方启动器限制没那么多，系统没有太多深度绑定自家生态的功能，也就是说功能和优化限制 |
| 通知, 手势, 模糊, 设置 | [#69554590](https://www.coolapk.com/feed/69554590) | @风凌惜桜 | 支持设备：OnePlus12(waffle) ROM：YAAP 安卓版本：Android16-QPR2 首个QPR2 release！[惊讶] 更新日志： ROM： • 合并 Android 16 QPR1 • 合并 Android 16  |
| MIUI | [#33011752](https://www.coolapk.com/feed/33011752) | @我有对象你们没有 | 目前没有ID只能刷 @天明一ROM学员 的616版。需要印度佬414做底包 目前已知BUG： 1.在k2分辨率下状态快捷栏间距过大（可以改宽度修复或者关2k显示） 2.连接电脑不可以选“文件传输”选项（无解） 3.小米帐号不能登录（需要在印 |
| 状态栏, 图标, 动画 | [#54044093](https://www.coolapk.com/feed/54044093) | @早苗 | #类原生# #RisingOS# 截止九月已更新至V5.1,其他系统要格式化Data后开机。 已更新八月补丁，全面完善了各个方面。 下拉面板支持了多种样式，类原生T0级审美。 支持开机动画修改，自带字体，克隆应用，游戏模式，深度锁屏自定义， |
| MIUI, 模块, 设置 | [#29352213](https://www.coolapk.com/feed/29352213) | @清欢ヘ | 琛琛MIUI最新版优化模块 GPU530驱动 查看链接 ------ MIUI需要安装杜比音效和nlsound，提高音质在小米自带设置里图形音响器调节即可 链接... 查看更多 |
| 状态栏, 动画 | [#70514325](https://www.coolapk.com/feed/70514325) | @Kingsena | 新人第一次发帖，多多包容哈[微笑] 也希望大佬批评斧正 前言：以下操作皆在解锁bl后完成 警示：在解锁bl前请备份所有资料，解锁刷机有风险，操作不当会变砖。 现在这部手机的类原生资源也是勃勃生机万物竟发的状态，论坛社区内有许多不同的包，当然 |
| 模块, 手势 | [#70639232](https://www.coolapk.com/feed/70639232) | @CN八奈见杏菜 | 将自己用的东西整合一个模块,方便自己。仅12.6测试成功 主要功能与优化内容 该模块主要包含三大类: 1.交互体验优化 沉浸隐藏式mBack：对Flyme经典交互方式“mBack”的改造。传统mBack需要虚拟或实体按键区域，而此功能将其手 |
| 模块, Magisk | [#73442500](https://www.coolapk.com/feed/73442500) | @山田水凉凉 | 啊everybody looking at me，我宣布个事！我们一加ace6的第一个正式类原生avium的非官方包已经新鲜出炉（群在网盘里[流泪][流泪]发不出了来） #酷安夜话# #Magisk模块# #壁纸# |
| 桌面 | [#69668711](https://www.coolapk.com/feed/69668711) | @吐槽菌 | 亮屏8个半小时，说一下基本情况吧：全程双5G，C16_400，sukisu4.1.0（40201）LKM，scene9.1.5，官核，吟惋兮1.4.7beta，scene调节全局省电，konabess用的西门飞雪8Gen3降压 M7，系统桌 |
| MIUI, 动画 | [#64602730](https://www.coolapk.com/feed/64602730) | @CialloUM | 在XDA上找的miui11，感觉有点强，几乎什么bug都修了，指纹人脸息屏啥的都没问题，相机也是小米原相机，动画不割裂感觉比miui12.5还好[受虐滑稽] |
| 桌面, 手势 | [#66079252](https://www.coolapk.com/feed/66079252) | @用户42555831 | www.123pan.com/s/NmVCjv-Ge2Qv 澎湃2 不定期更新 原包来自 @皮神i 大佬的小米15Ultra SYT官改 Bug有些多[流泪]一加比较难修 测过不好的： 指纹 人脸 账号 自动亮度 卡顿 机型识别（连带爆炸： |
| 通知 | [#67142739](https://www.coolapk.com/feed/67142739) | @TYOPXN360 | 弄了个RisingOS，GMS/香草类型的Android16版本，user构建，安全补丁为2025年8月 原本想编译个类原生给我妈用来养老，但又怕某些恶心APP检测root和类原生标识符[真正的音乐] 在考虑是给老妈弄os3还是类原生[流汗 |
| 状态栏 | [#74257886](https://www.coolapk.com/feed/74257886) | @hsinli | #ZinwaQ25# #类原生# 预告之 SharkyOS。基于 AOSP 大幅修改而非 LineageOS，所以可以使用恶心的一众国产软件。Opus 5.5 干了一整天令我震惊瘫坐，现在你可以获得一切系统 App、组件均使用液态玻璃的，符 |
| HyperOS | [#73264007](https://www.coolapk.com/feed/73264007) | @桑多涅の狗 | 突然意识到了一个事情， @我氏真纪厨 之前尝试拿turbo5max（天玑）开了小米17标准版（骁龙）的OS4dsu侧载包，结果没有卡一，没有重启，居然成功进第二屏了，他昨天开的，我今天才意识到，也就是说mtk开高通是有可能性的，明天我让他抓 |
| 模块 | [#73480437](https://www.coolapk.com/feed/73480437) | @临时登录 | #完美环境# #APatch# 看到 @心的旅途1 贡献类原生隐藏环境帖子，蛮好的，也贡献一个吧，两个帖子一起看，互做参考，因为我只上图，不写过程 ①APatch 手动配置排除 ②两个kpm模块 selinux_MAF_fork来自 @Ty |

### 1.3 收藏夹里值得单独记下的几条

- **[#73484483 ColorOS Mod](https://www.coolapk.com/feed/73484483)**（Rikumi）：他牌 SystemUI 深度改造思路（控制中心磁贴、通知/状态栏、与「系统开关类 Tool」互补）。OpenMIUI 可学 **分层：开关层 vs 深度 UI 层**。
- **[#69700122 / #67088487 ApartTUSITU](https://www.coolapk.com/feed/69700122)**：小米 SM8250 + Lineage 内核 / Treble BPF —— 支撑「AOSP 底座 + 自研 UI」可行性，不是 UI 规格。
- **[#66199157](https://www.coolapk.com/feed/66199157)**：SukiSU / KernelSU 环境帖 —— 仅作后续若要测 LSPosed 模块的环境参考，**不进 OpenMIUI 产品依赖**。
- **[#53088445](https://www.coolapk.com/feed/53088445)**：K30Pro HyperOS Magisk 教程向 —— 说明老机 HyperOS 魔改路径仍活跃。

---

## 2. 话题板块

| 话题 | 热度(约) | 关注 | 内容气质 | 对 OpenMIUI |
|------|----------|------|----------|-------------|
| [HyperOS4](https://www.coolapk.com/t/HyperOS4) | hot≈1.1M / 评≈34k | ≈24k | **新品/槽点/柔光玻璃/芯片**为主，模块帖被淹没 | 用来对齐 **OS4 官方体验关键词**（柔光玻璃、超级岛、动画）；找模块要靠定向搜 |
| [MIUI14](https://www.coolapk.com/t/MIUI14) | hot 较低 / 评≈99k | ≈37k | 主题、系统界面组件、手机管家魔改、桌面、Root 教程沉淀多 | **UI 魔改样本更密**，适合挖 SystemUI/主题/管家交互 |

### 2.1 HyperOS4 板块里和「系统体验」相关的信号

- **柔光玻璃 / 液态玻璃**：多帖讨论机型门槛与正式版下放到小米 13 等 —— OpenMIUI 可规划「材质/模糊」作为视觉里程碑，但勿绑死闭源实现。
- **锁屏/账号找回**：体验吐槽多 —— 开源系统可做更清晰的本地安全策略（不必抄小米账号逻辑）。
- **动画与丝滑感**：对比其它 OEM「解锁/下拉动画差一截」 —— 动画曲线与触感是感知核心。
- **广告关闭大全、超级岛关闭**：用户强烈需要可控开关 —— OpenMIUI 设置里应原生提供，而不是依赖模块。
- **[#73246984 柔光玻璃适配扩展](https://www.coolapk.com/feed/73246984)**、**[#73124156 OS4 新特性介绍页](https://www.coolapk.com/feed/73124156)**：可当官方卖点 checklist。

### 2.2 MIUI14 板块高价值历史帖（魔改样本）

| 帖子 | 作者 | 为何有用 |
|------|------|----------|
| [#47370324 系统界面合集](https://www.coolapk.com/feed/47370324) | 李希云 | **MIUI 系统界面组件**修改合集；对应 SystemUI / 插件包路线 |
| [#41659893 主题（控制中心）](https://www.coolapk.com/feed/41659893) | 莫离然然 | 主题级改控制中心/深色模式 —— 主题引擎需求 |
| [#42864163 强自定义桌面](https://www.coolapk.com/feed/42864163) | TAT趙 | 桌面自定义上限参考（堆叠/手势等） |
| [#49244475 / #46489796 手机管家](https://www.coolapk.com/feed/49244475) | 多名作者 | 安全中心/管家功能解禁清单 —— OpenMIUI「安全中心」功能表可对照 |
| [#42557341 Root+LSPosed 教程](https://www.coolapk.com/feed/42557341) | 莫离然然 | 生态入口，非实现本身 |

---

## 3. 定向搜索：OpenMIUI 应优先对照的模块/帖

> 下列均为社区闭源或半闭源产物，**只作行为规格参考**；落地须自研开源实现。

### 3.1 桌面 / Launcher

- **[#74356946](https://www.coolapk.com/feed/74356946)** @耶耶耶耶耶耶斯 · 赞 147 / 评 76  
  这个模块最开始只是为了写个音乐封面，没想到不知不觉做了这么多东西了 下面是主要更新内容 1 封面多了一种「保留壁纸」的样式，不想让专辑封面盖掉自己壁纸的可以试试 2，Apple Music 的动态封面能在锁屏上播了，此功能仅部分歌曲支持，这里感谢 @Andreaのlyz 大佬的 ColorOS-Live-Lyrics-Bridge 项目，灵感和部分实现都来自
- **[#73332335](https://www.coolapk.com/feed/73332335)** @muraya · 赞 43 / 评 39  
  尝试做了一个 Root 模块，在 #HyperOS3# 上补全 #HyperOS4# 桌面运行所需的环境，包括缺失的 Rust 运行库、Flutter 引擎等依赖，尝试让 HyperOS4 的 MiuiHome 在 HyperOS3 上运行[汗] 目前已经成功完成部分依赖补全，并尝试将 HyperOS4 桌面移植到 HyperOS3 环境中。 不过在进一步处
- **[#72902179](https://www.coolapk.com/feed/72902179)** @minishijie · 赞 0 / 评 0  
  #MiuiHome# 这个模块在哪下载
- **[#71166382](https://www.coolapk.com/feed/71166382)** @NikoRur_QwQRuaa · 赞 40 / 评 45  
  NikoHyper FAST移植 For 小米10系列（养老V3） OS3.0.5.0.VMKCNXM NikoHyper Fast Port HyperOS OS3.0.5.0.VMKCNXM For Kona 基于Redmi K60 Pro (socrate) OS3.0.5.0.VMKCNXM 移植，安卓安全补丁2026-02-01# 适配机型： Xi
- **[#70701382](https://www.coolapk.com/feed/70701382)** @NikoRur_QwQRuaa · 赞 75 / 评 93  
  NikoHyper Fast Port HyperOS OS3.0.303.5.WPBCNXM For Kona 基于Xiaomi 17 Pro Max (popsicle) OS3.0.303.5.WPBCNXM 移植，安卓安全补丁2026-02-01# 适配机型： Xiaomi 10 (UMI) Xiaomi 10 Pro (CMI) Xiaomi 10
- **[#74455647](https://www.coolapk.com/feed/74455647)** @钮椰子 · 赞 14 / 评 9  
  HyperOS系统桌面 Mod V7.5 Final HyperOS3/4-A16+ by🅺🅰🆂🅷🅸 #MIUI系统桌面# #堆叠后台# #HyperOS3# 更改日志： •基础发布-7.50.06.2593-09011655 •添加小部件堆叠功能 添加了对自定义应用程序的超级图标支持 添加了iOS启发的应用程序打开动画 •添加了返回到以前的应用程序功能 •

### 3.2 控制中心 / 状态栏 / SystemUI

- **[#72289982](https://www.coolapk.com/feed/72289982)** @体验官 · 赞 43 / 评 41  
  #高仿iOS# #小米解锁BL# #小米17ProMax# 机型：Redmi K90 Pro Max OS版本： 3.0.306.0.WPMCNXM.C09 资源指路： 系统界面挂载包： @Mari0us @小野sama 字体： @horla 图标： @穂月 桌面： @愛君の名は （桌面参数：@ Beiasy） 系统界面组件：@ MootX HyperLig
- **[#74471587](https://www.coolapk.com/feed/74471587)** @围围_脖脖 · 赞 0 / 评 13  
  小米17pro手机，手机已root，通过元模块加载了系统界面，安装了米客等软件。 今天从澎湃3升级到澎湃4后，手机进入不了桌面，进入fastboot后，使用澎湃4的init_boot进行了flash，之后可以进入系统但没有通知栏和状态栏，只能打开电话app和设置中的部分功能，咋办？kernelSU软件进不去。 有什么方法可以恢复吗？主要我相册中的照片。 #H
- **[#74366395](https://www.coolapk.com/feed/74366395)** @只因几你太美88667 · 赞 0 / 评 1  
  有没有什么模块可以禁用状态栏刷新 米客的这个貌似没有效果 #HyperOS4#
- **[#74350953](https://www.coolapk.com/feed/74350953)** @Han亅 · 赞 7 / 评 17  
  #Lsposed# 因为某些需要快速小窗，我去找了些仓库，都没有，看有些小伙伴也需要，就弄了个单独的模块，米客那个右下角上划变小窗的功能，澎湃OS4（Android 17）之后彻底失效了，实测安卓16澎湃os3可以正常使用。 原因是系统把小窗入口方法签名改了，旧模块调用直接抛异常。我顺着系统日志把新签名挖出来，重新写了模块，测试k80p，17u可用 功能 在
- **[#74290777](https://www.coolapk.com/feed/74290777)** @lloydixnax · 赞 117 / 评 71  
  随着接近os4正式版的发布，各类模块都逐渐适配os4，但是hyperhelper依旧停在os3，这一期我们美化用到米客， hypermusiccover，hyperlight，hyperisland以及国外大佬卡卡西做的可自定义系统界面组件 😋那么回归正题 首先是美化部分 1.米客 查看链接 具体效果看上面的图👆 首先是图标左移，我把静音和勿扰放在了左边，电
- **[#74139999](https://www.coolapk.com/feed/74139999)** @有点意思Grd · 赞 0 / 评 0  
  #米客# CustoMIUIzer A14｜HyperOS 1 / Android 14 CustoMIUIzer A14 是面向 HyperOS 1 / Android 14 的系统界面与交互定制模块。 兼容范围与要求 HyperOS 1 / Android 14（SDK 34）； arm64-v8a 设备； libxposed API 101/102； 
- **[#70610236](https://www.coolapk.com/feed/70610236)** @我要买三个 · 赞 188 / 评 123  
  临时root方案需要注意: 🟢 绿名单：安全兼容，放心使用（极低风险） 这些模块完全基于内存覆盖（OverlayFS）或框架层注入，不触碰底层物理文件。即使遇到 Bug 导致死机或卡开机，只需长按电源键硬重启，手机就会恢复未 Root 的正常状态。 【LSPosed 框架及其模块】（需配合软重启生效） - LSPosed (Zygisk/非Zygisk版)：
- **[#74526627](https://www.coolapk.com/feed/74526627)** @Mari0us · 赞 39 / 评 16  
  #MIUI系统界面组件# #HyperOS4# 状态栏时间长按显秒插件 仅在小米 17 手机 4.0.4.0 版本验证通过，其他的不保证兼容。 插件下载 查看链接 使用方法，dex 导入覆盖相应的类即可。
- **[#74428642](https://www.coolapk.com/feed/74428642)** @august_cc · 赞 67 / 评 28  
  #FKColorOS# #一加13# 一、新增与功能增强 控制中心：2×1 磁贴开启状态铺满 新增“2×1 磁贴开启状态铺满”开关，公测与内测设置页均提供，默认关闭。 • 2×1 磁贴开启时使用整块白底，标题与副标题切换为适合白底的深色。 • 白底生效期间隐藏图标后方的独立圆底，保留图标本体、尺寸与交互。 • 复用系统原厂连续圆角路径，跟随磁贴当前形状和尺寸
- **[#74470054](https://www.coolapk.com/feed/74470054)** @LYU1105 · 赞 3 / 评 5  
  #HyperOS4# 小米的设计师究竟是基于什么样的心态，把控制中心和通知中心的顶栏设计成不一样呢？🤔为啥通知中心不显示状态栏图标，控制中心又不显示时间？有没有模块能改这个[流汗滑稽][流汗滑稽]。 另外有没有模块能在开启玻璃效果的时候，把通知背景改成和弹出通知一样的白底黑字[cos滑稽][cos滑稽]
- **[#74339223](https://www.coolapk.com/feed/74339223)** @稿点事情吧 · 赞 46 / 评 49  
  澎湃OS3《釉光》更新了一个版本，改了日历图标和时钟图标，这是国庆前上传的了。 图标目前已经适配1000+了，新的一批图标这两天就上传[笑眼] 最近尝试了一下改控制中心，但音乐模块和音量模块展开的时候会闪一下黑背景，还没找到是哪里的问题[捂脸] #HyperOS主题# #MIUI主题# #HyperOS#
- **[#74324938](https://www.coolapk.com/feed/74324938)** @btm_m · 赞 467 / 评 227  
  HyperChanger v1.2.0 HyperChanger 1.2.0 正式版发布！ 这是一个面向小米 HyperOS 4（Android 17）系统的 LSPosed 自定义模块。本版本在 1.1.3 的锁屏歌词、通知限制和应用内更新基础上，全面扩展 iOS 风格通知与控制中心、锁屏胶囊、应用导航和 Rust 桌面原生 Dock，并完善首次使用引导、

### 3.3 LSPosed 定制（米客等）

- **[#74453928](https://www.coolapk.com/feed/74453928)** @天高海阔地滑 · 赞 7 / 评 7  
  更新 Xposed模块： 查看链接 飞鱼_1.0.3_100003（微信平板模式） 芝麻粒-M_1.4.3_1722 芝麻粒-GR_v1.8.9.7_1490 皮友助手_0.0.9_20261017 WCX_v330_330 Tim小助手_3.3_33 PureDuPan_1.5.0_100413 Pengeek-（米嘞）OS4-26.10.17-test 
- **[#74360677](https://www.coolapk.com/feed/74360677)** @天高海阔地滑 · 赞 6 / 评 1  
  上帝模式Pro_6.13.1_576 Pengeek-OS4-26.10.14-test HyperMusicCover_0.9.1_901000 HyperIsland_3.1.10_2026101301 FuseHide_1.185_185 查看链接 #LSP模块#
- **[#74178971](https://www.coolapk.com/feed/74178971)** @天高海阔地滑 · 赞 2 / 评 5  
  云备份助手_1.6_261005 查看链接 通过 Xposed 模块虚拟小米智能存储设备，将小米备份 App 的 DFS 存储流程重定向到自建 SMB 或 WebDAV 服务，实现备份与恢复数据的云端存储 HyperIsland_3.1.6_2026100401 Pengeek-OS4-26.10.04-test #LSP模块#
- **[#70185492](https://www.coolapk.com/feed/70185492)** @骁亿 · 赞 5 / 评 6  
  米客(Pengeek-25.12.19-test.apk)安装包一直这样，有没有大大知道咋了滴 #Magisk模块# #HyperOS3# #那些好用的magisk模块#
- **[#74433469](https://www.coolapk.com/feed/74433469)** @海角大佬 · 赞 18 / 评 32  
  分享一个澎湃OS4能用的西米露和米客 实测开发版和稳定版都能用[受虐滑稽] #HyperOS4# #米客# #HyperCeiler-R1#
- **[#72914981](https://www.coolapk.com/feed/72914981)** @天宮心ファン · 赞 4 / 评 2  
  #miui主题代码 在新版lsp中，旧版的米客 name.monwf.customiuizer 已经不再兼容101版本的变更被停用，我一直使用的一个功能(图3)由于不能使用出现了图1和图2的字体差异，由于仍然使用的miui14系统，导致现在找到的主题代码全是澎湃相关的。 有miui主题研究者看到了希望分享一下相关配置，或者更专业些的帮忙把米客的这个功能单独提
- **[#71288210](https://www.coolapk.com/feed/71288210)** @不驚 · 赞 2 / 评 22  
  #米客# 新版本米客26.04.13-test 展开侧边栏命令没效果了，是改了还是什么原因？ am broadcast -a name.monwf.customiuizer.mods.action.ShowSideBar -p com.miui.securitycenter #xposededgepro# #ShortX#
- **[#69025205](https://www.coolapk.com/feed/69025205)** @pp360238131 · 赞 1 / 评 0  
  米客 查看链接

### 3.4 超级岛 / 通知 / 小窗

- **[#74534331](https://www.coolapk.com/feed/74534331)** @波奇的金晶 · 赞 2 / 评 1  
  对于在米系手机在系统中无法搜索到焦点通知或者超级岛开关选项的朋友们来说，想关闭这个被写进系统底层的“超级岛”是很困难的。但7步之内也必有解法。 可以按照以下操作。 以我手上目前的设备来举例。Radmi K90promax和Radmi k70pro 系统版本os4.0.4和os3.0.306 首先先将正在使用的米系主力机开个热点并用其他设备连接。 此时超级岛或
- **[#74501474](https://www.coolapk.com/feed/74501474)** @yutouyes · 赞 1 / 评 2  
  为啥app底色不是黑色的时候小岛没有描边，黑色的时候就有描边呢，这个描边有没有办法关掉的 #HyperIsland#
- **[#74501435](https://www.coolapk.com/feed/74501435)** @yutouyes · 赞 0 / 评 0  
  怎么让小岛变成纯黑，不要加轮廓和玻璃啊，和摄像头在一起反差太大了 #HyperIsland# [可怜]

### 3.5 主题 / 材质 / 美化

- **[#74431134](https://www.coolapk.com/feed/74431134)** @布丁范 · 赞 3 / 评 0  
  #HyperOS# HyperOS版本更新动态第369期 Tips💡：本周🚀 小米澎湃OS 4.0 正式推送啦！ 首批机型已开启升级，快来看看有没有你的设备👇 ✅ Xiaomi 17 系列 ✅ REDMI K100 / K90 系列 ✅ Xiaomi Pad 8 系列 ✨ 体验一气呵成的流畅感，部分功能需应用自升级哦📱💨期待大家有更多Xiaomi Hyper

### 3.6 其它系统能力

- **[#74329333](https://www.coolapk.com/feed/74329333)** @鱼楠 · 赞 50 / 评 158  
  小米15充电加速模块 目前HyperOS4.0测试没有问题了 HyperOS3.0和移植三方系统包也可以刷 但是不知道充电有什么问题 一、充电加速 WebUI可调节温度45-58°C区间 刷入时默认55°C 达到设定温度会断充 搭配充电器最好 58°C不配合散热器很容易强制关机保护 可以用 @傻瓜我爱你呀喵 的内核伪装温度更好 取消充电阶梯 全阶段满功率 0
- **[#74536878](https://www.coolapk.com/feed/74536878)** @MIUI主题设计师初见 · 赞 11 / 评 6  
  【模块合集】小米14移植澎湃OS4 自用模块整理 说明 小米14（houji）刷 追梦4.0.25 移植包（基于小米18 Pro Max）后，自己折腾的一堆模块，都是自用稳定版，分享给同机型的兄弟。 模块列表 1. 关闭智能防窥 - 作用：删掉设置里"智能防窥"入口 2. 关闭自适应刷新率Pro - 作用：删掉显示与亮度里的"自适应刷新率Pro"开关 3. 
- **[#74482291](https://www.coolapk.com/feed/74482291)** @做梦书 · 赞 53 / 评 61  
  「基于小米平板8 Pro移植」Xiaomi Pad 5 Pro 12.4 OS4.0.4.1.XLZCNXM 这是 @Gerose 的包，我只是帮忙发出来~ 本包属于Android 17 Hyper OS 4移植，因为OS4本身压力偏大，加上骁龙870也老了，可能会出现掉帧等问题，请勿反馈，属于正常情况 【系统底包信息】 小米平板 5 Pro 12.4 原包
- **[#74063891](https://www.coolapk.com/feed/74063891)** @Colorlaris · 赞 8 / 评 4  
  GLO 使用 CarWith (是否能正常使用请自测) 首先把 com.miui.carlink com.baidu.carlife.xiaomi 转为系统应用 转为系统应用之后 设置的「更多连接选项」里面就会有CarWith了 如图二，进入之后点击 「隐私 」 > 「权限管理」中把权限都给了，有些给不了是Global用的原生权限管理，应该可以不用管 如果「
- **[#74058570](https://www.coolapk.com/feed/74058570)** @StarFR05T · 赞 2 / 评 4  
  有没有能让os4的第三方桌面➕第三方全面屏手势动画更加流畅的方法，我现在适用smart launcher桌面配流体手势，就这个从最近应用的后台管理切换应用会出现如图中的问题，动画已经出来病怯已经浸入软件了，但是后台页面没有即时关闭，导致看起来叠在了一起，很难受 #HyperOS4#
- **[#73705912](https://www.coolapk.com/feed/73705912)** @会飞的胖次 · 赞 19 / 评 17  
  澎湃os4尝鲜包 9008刷入要解bl。运行 `运行我_刷机.bat`， 输入 Qualcomm 9008 COM 端口，然后依次输入 `SLOT_A_CONFIRMED` 与 `TEST043V4`。 9008 刷机说明下面是ai写的说明。 当前发布包仅提供 CLEAN 全量 9008 刷机。 会清除用户数据，刷机前请自行备份。 不提供保数据升级模式。 已

### 3.7 名词 → OpenMIUI 模块映射（建议）

| 社区常见名 | 大致改什么 | OpenMIUI 对应开源目标 |
|------------|------------|----------------------|
| 米客 / Pengeek / CustoMIUIzer | 设置项级定制、手势、通知行为、部分 Hook | `Settings` + 可选扩展 API；能不用 Hook 就不用 |
| HyperOS 系统桌面 Mod / MiuiHome 模块 | 桌面、后台、Dock、模糊 | 自研/Fork Launcher（Launcher3 系） |
| 系统界面组件 / 状态栏显秒 / HyperModifier | SystemUI、状态栏、控制中心材质 | Fork SystemUI + 自研 QS/通知渲染 |
| HyperIsland / 焦点通知 | 灵动岛式通知 | 通知管道 + 专用 UI 组件 |
| **HyperLight** | 液态玻璃实时渲染、堆叠通知、全局玻璃参数、触摸光晕；Hook `com.miui.home` / `com.android.systemui` / `miui.systemui.plugin` | **材质与通知堆叠的一等公民能力**（§5） |
| HyperCeiler / 西米露 | 框架级开关、截屏/验证绕过等 | 设置项与兼容性清单参考，非 UI 本体 |
| 主题 / 柔光玻璃 | 资源与运行时材质 | 主题引擎（壁纸取色/模糊/图标包） |
| 手机管家魔改 | 安全中心功能面 | 自研「安全中心」信息架构 |
| ColorOS Mod（跨品牌） | 深度 SystemUI 改造范式 | 架构参考：插件化 UI vs 开关模块 |

---

## 4. 专题：MIUI系统界面组件（你已关注）★

> 话题：https://www.coolapk.com/t/MIUI系统界面组件 （id `106991`，hot≈102524，follow≈15795）  
> 抓取：`popular` + `dateline_desc` + `lastupdate_desc`，去重后约 **228** 帖；排序以热度/互动为主。  
> 备注：本轮后期 `/v6/feed/detail` 触发验证码，细节以列表摘要为准；需要全文时在 App 内打开或降频重试。

### 4.1 为什么这个话题比 HyperOS4 总版更重要

| 对比 | HyperOS4 总话题 | MIUI系统界面组件 |
|------|-----------------|------------------|
| 内容 | 新品/槽点/芯片/销量 | **几乎全是改 UI** |
| 形态 | 讨论帖 | 组件包、教程、Magisk/模块、合集 |
| OpenMIUI 用法 | 对齐官方卖点名词 | **对齐实现手段与功能清单** |

### 4.2 热度榜（popular 向，节选）

| 赞/评 | 帖子 | 作者 | 类型 | 对 OpenMIUI |
|------|------|------|------|-------------|
| 2117 / 2929 | [#47370324](https://www.coolapk.com/feed/47370324) | 李希云 | 合集 | 系统界面组件「风向标」合集，看社区流行样式 |
| 1359 / 1439 | [#49824031](https://www.coolapk.com/feed/49824031) | 暮年computer | 教程+作品 | Flymios；提到跟改教程/底包作者 |
| 1178 / 1252 | [#46434321](https://www.coolapk.com/feed/46434321) | 大漠丶孤烟 | Magisk 组件 | 早期高热组件分发形态 |
| 816 / 718 | [#62704847](https://www.coolapk.com/feed/62704847) | Mari0us | **教程** | HyperOS3：通知/控制中心「太阳升起」切换；要点：反编译后搜布局 `miui_ns_n*`，按机型改参数 |
| 714 / 440 | [#58307057](https://www.coolapk.com/feed/58307057) | An情话 | **教程** | 时间居中可用米客；强调**手动改过渡动画**比模块更稳 —— OpenMIUI 应做成设置项 |
| 640 / 821 | [#54115753](https://www.coolapk.com/feed/54115753) | MonetCarlos | Magisk 增强 | 状态栏歌词、通知图标数、强制通知模糊等功能表 |
| 613 / 279 | [#42908035](https://www.coolapk.com/feed/42908035) | 浮尘染溪哦 | **公布代码** | 搜 `isSupportBlurS` 强开模糊等 —— 典型「能力开关」应进 AOSP/自研 framework |
| 546 / 403 | [#73430589](https://www.coolapk.com/feed/73430589) | btm_m | HyperChanger | 通知/控制中心/锁屏/设置外观 JSON 预设导入导出 —— **配置模型**可参考 |
| 513 / 1235 | [#48175024](https://www.coolapk.com/feed/48175024) | 雨后_倾城 | 仿 iOS 组件 | 通知栏/音量条样式；需核心破解 |
| 493 / 1118 | [#57039852](https://www.coolapk.com/feed/57039852) | horla | 仿 iOS18 组件 | 澎湃时代「真实可点」控制中心组件 |
| 484 / — | [#61898513](https://www.coolapk.com/feed/61898513) | （列表） | HyperStar | 称页面框架改写，适配手机/平板/折叠 —— 值得 REA |
| 411 / — | [#73557777](https://www.coolapk.com/feed/73557777) | （列表） | HyperOS4 预告 | OS4 自定义控制中心期待帖 |
| 392 / 400 | [#71149015](https://www.coolapk.com/feed/71149015) | Beiasy | **完整美化教程** | 免解 BL / 液态玻璃讨论与教程向 |
| 387 / — | [#56879756](https://www.coolapk.com/feed/56879756) | （列表） | 资料合集 | 国内外组件资料搬运索引 |
| 378 / — | [#73368874](https://www.coolapk.com/feed/73368874) | （列表） | MAHDI 控制中心 | 「小米不做的自定义控制中心」将上 OS4 |
| 377 / — | [#70828001](https://www.coolapk.com/feed/70828001) | （列表） | 多布局组件 | 印度开发者 MAHDI 多布局定制 |
| 362 / — | [#68492298](https://www.coolapk.com/feed/68492298) | （列表） | **改法** | 超级岛：放入 `dynamic_island_background.png` 到组件资源 —— 资源替换范式 |
| 337 / — | [#69286407](https://www.coolapk.com/feed/69286407) | （列表） | **项目地址** | `#AddedSeriesHome#` 帖内含项目地址（打开帖查看） |
| 345 / 659 | [#72605332](https://www.coolapk.com/feed/72605332) | Mari0us | 组件发布 | 「马哈迪的维罗尼卡」V12 等持续更新线 |

### 4.3 按类型整理（OpenMIUI 该学什么）

#### A. 教程 / 改法（优先读，转成自研开关）

| 帖子 | 方法线索 | 开源落地建议 |
|------|----------|--------------|
| [#62704847](https://www.coolapk.com/feed/62704847) Mari0us | 反编译界面 → 搜通知中心布局 `miui_ns_n*` → 改动画参数 | SystemUI 通知/QS 切换动画做成可配置 interpolator |
| [#42908035](https://www.coolapk.com/feed/42908035) | dex 搜 `isSupportBlurS` 强开模糊 | `config`/系统属性控制 blur 能力，不按 SoC 一刀切 |
| [#58307057](https://www.coolapk.com/feed/58307057) | 时间居中 + 修正下拉过渡动画 | Settings 开关；动画曲线进主题/开发者选项 |
| [#68492298](https://www.coolapk.com/feed/68492298) | 超级岛背景 PNG 资源位 | 主题引擎约定资源名/尺寸 |
| [#64115742](https://www.coolapk.com/feed/64115742) | MT 管理器替换 `MiuiSystemUI.apk` / Dynamic 资源 | 说明官方 SystemUI 可插件化；OpenMIUI 用正常 APK 更新通道 |
| [#74460892](https://www.coolapk.com/feed/74460892) | OS4 电池宽度自适应（DEX 编辑，方法来自 Mari0us） | 状态栏电池 drawable 自适应逻辑 |
| [#72615724](https://www.coolapk.com/feed/72615724) | 锁屏大时钟 / 媒体通知 / 信号图标位置 | 锁屏与通知样式预设 |
| [#73525331](https://www.coolapk.com/feed/73525331) | OS3→OS4 美化差异说明 | 版本差异 checklist |
| [#71149015](https://www.coolapk.com/feed/71149015) Beiasy | 完整美化教程向 | 用户旅程：无 Root 主题 vs Root 组件 |

#### B. 模块 / 增强（当功能规格书）

| 名称/帖 | 功能点（列表摘要） | OpenMIUI 对应 |
|---------|-------------------|---------------|
| HyperChanger [#73430589](https://www.coolapk.com/feed/73430589) 等 | 通知&控制中心、锁屏、设置外观；JSON 预设导入导出；设备页自定义 | **统一「外观配置」JSON schema** |
| HyperStar [#61898513](https://www.coolapk.com/feed/61898513) | 页面框架级改写，多形态设备 | 大屏/折叠适配架构 |
| MonetCarlos 澎湃增强 [#54115753](https://www.coolapk.com/feed/54115753) [#53843432](https://www.coolapk.com/feed/53843432) | 状态栏歌词、通知图标数量、通知模糊、游戏加速、iOS 控制中心样式 | 分功能实现，勿做成巨型 Hook 包 |
| HyperModifier（站内相关帖） | 柔光玻璃材质、状态栏图标形状、底栏效果 | 材质与图标主题 API |
| MAHDI / 维罗尼卡 / 多布局控制中心 | 自定义控制中心布局 | QS 面板布局编辑器 |

#### C. 仿 iOS / 主题组件（视觉参考，慎直接依赖）

高热：`Flymios`、`EGiOS`、遇见 iOS、平板通用 iOS 通知栏等。OpenMIUI 可提供 **可选「类 iOS 控制中心」皮肤**，但默认保持 HyperOS/MIUI 气质，避免整系统变成皮肤包工程。

#### D. 带「项目地址 / 开源」字样的帖（需点进 App 取链）

- [#69286407 AddedSeriesHome](https://www.coolapk.com/feed/69286407) — 明确写了项目地址  
- [#70834526 高仿 iOS 控制中心全版本合集](https://www.coolapk.com/feed/70834526) — 覆盖 MIUI13～HyperOS3  
- 站内检索「ApkVerTool」系列 — 工具向开源/半开源（改 APK 版本号），可作周边工具参考，不是 SystemUI 本身  

### 4.4 从该话题抽出的 OpenMIUI 能力清单（建议排期）

1. **控制中心**：多布局、磁贴尺寸、融合中心行数、播放器样式、切换动画（升起/淡入）  
2. **通知中心**：卡片下沉/居中、模糊强度、媒体通知样式、与控制中心顶栏一致性  
3. **状态栏**：图标自定义、电池宽度自适应、歌词、运营商/信号位置  
4. **锁屏 / AOD**：大时钟样式、快捷方式、模糊  
5. **超级岛 / 焦点通知**：背景资源、描边/材质、可关闭  
6. **主题/材质**：柔光玻璃、莫奈取色、全局模糊开关（framework 能力，不靠改 APK）  
7. **配置**：像 HyperChanger 一样支持导入导出「外观预设」  

### 4.5 常改作者（方便继续盯）

- **Mari0us** — 教程输出稳定（布局参数、OS3/OS4）  
- **MonetCarlos** — 澎湃 Magisk 增强功能面全  
- **horla / EG 系** — 仿 iOS 组件演进  
- **btm_m（HyperChanger）** — 现代模块化配置  
- **Beiasy、An情话、浮尘染溪哦** — 教程/代码向  
- **愛君の名は** — HyperLight + AddedSeriesHome（见 §5）

---

## 5. 专题：HyperLight + `#话题` 图谱 ★★

> 话题：https://www.coolapk.com/t/HyperLight （id `136848`，hot≈37167，follow≈4534）  
> 作者主线：[@愛君の名は](https://www.coolapk.com)（同时是 AddedSeriesHome 桌面改作者）  
> 抓取：话题列表约 **156** 帖；并从帖内 `#标签#` 外扩相关话题元数据与热帖。

### 5.1 为什么 HyperLight 值得单独开章

| 维度 | 说明 |
|------|------|
| 定位 | 为 HyperOS3/4 **补全高光模糊 / 液态玻璃** 的 Xposed 模块，统一桌面 + 通知栏 + 控制中心视觉 |
| 目标包（项目帖自述） | `com.miui.home`、`com.android.systemui`、`miui.systemui.plugin` |
| 形态 | **版本化 changelog**（1.1.x → 1.2.x LiquidGlass，libxposed API 101/102），比散装组件帖更适合当规格书 |
| 与 §4 关系 | [#69286407](https://www.coolapk.com/feed/69286407) 同时打了 `#MIUI系统界面组件#` `#AddedSeriesHome#`，并写了**项目地址**（App 内打开取链） |
| OS 演进 | 1.2.0 Beta 起宣称全面适配 OS4、**不再支持 HyperOS3**；Rust 桌面暂未适配 |

### 5.2 功能规格（从更新帖/预告抽出 → OpenMIUI 应对齐）

**材质 / 玻璃**

- 实时液态玻璃渲染（背景捕获 → 排除图层 → 裁切 → 作玻璃背景；作者称捕获约 50ms / 0.3× 裁切仍可能卡顿 —— 开源实现需控刷新与图层）
- 柔光玻璃时钟、通知/控制中心高光材质、图标颜色（浅/深/跟随系统）
- 统一全局玻璃参数 + 官方自调预设（OS4 Beta2 向）
- 触摸光晕 / 动态流光（预告向）

**通知 / 锁屏**

- **堆叠通知**（作者称 OS3 上由 HyperLight 首实装）：透明度与模糊渐变、进入堆叠区上滑、锁屏智能下沉/可拖拽、时钟收缩跟随动画
- 约束：堆叠目前偏「经典样式」通知；锁屏时钟跟随偏「经典锁屏第一样式」
- 通知中心：大时钟居中、日期对调、日期展开动画、运营商显示适配、禁止折叠为历史通知、头部渐变模糊开关

**桌面 / 其它 SystemUI**

- 桌面自动隐藏手势线、隐藏指纹图标逻辑、Dock/文件夹高光材质（与 AddedSeriesHome 同源作者）
- 音乐胶囊 / 音乐卡片与 AOD 截断交互、锁屏快捷按钮背景与滑动内容互斥

**作者自述「首创」时间线**（[#73621693](https://www.coolapk.com/feed/73621693)）

- 2025.3 桌面文件夹网格模糊 + 连贯背景动画（Added By）
- 2025.8 OS2 小搜索框滑动渐显/展开
- 2025.9 OS3 文件夹/Dock 官方高光材质效果  
→ OpenMIUI 可把「文件夹模糊 / Dock 材质 / 搜索框动画」列入 Launcher 里程碑。

### 5.3 高热帖速查（popular）

| 赞 | 帖子 | 要点 |
|----|------|------|
| 908 | [#74215222](https://www.coolapk.com/feed/74215222) | 1.2.2 LiquidGlass；libxposed API 102；音乐胶囊/卡片修复 |
| 806 | [#73876874](https://www.coolapk.com/feed/73876874) | 1.2.1；液态玻璃×柔光时钟、日期调换、锁屏通知变暗 |
| 691 | [#72901394](https://www.coolapk.com/feed/72901394) | 1.1.6；通知横条、堆叠模糊/上滑 |
| 556 | [#72834542](https://www.coolapk.com/feed/72834542) | 「首个真液态玻璃实时渲染」预告 |
| 488 | [#72573924](https://www.coolapk.com/feed/72573924) | 通知/锁屏堆叠下沉可拖拽首次实现预告 |
| 468 | [#72662105](https://www.coolapk.com/feed/72662105) | 堆叠手感、模糊渐变、锁屏时钟跟随细节 |
| 449 | [#73621693](https://www.coolapk.com/feed/73621693) | 作者功能年表（桌面+HL） |
| 424 | [#73305353](https://www.coolapk.com/feed/73305353) | OS4 Beta2：全局玻璃参数 |
| 409 | [#73140517](https://www.coolapk.com/feed/73140517) | 触摸光晕预告 |
| 337 | [#69286407](https://www.coolapk.com/feed/69286407) | **项目简介 + 项目地址**（必开） |
| — | [#72907116](https://www.coolapk.com/feed/72907116) | 液态玻璃卡顿根因自述（背景捕获反射）—— 性能设计必读 |
| — | [#73289452](https://www.coolapk.com/feed/73289452) | 1.2.0 Beta：切 OS4、弃 OS3、Rust 桌面未适配 |

### 5.4 从帖内 `#话题#` 扒出的相关话题图

HyperLight 帖内高频标签：`HyperLight` > `HyperOS4` > `HyperOS3` > `MIUI系统界面组件` > `AddedSeriesHome` > `MIUI主题` …  
据此拉元数据与部分热帖：

| 话题 | hot(约) | follow(约) | 和 OpenMIUI 的关系 |
|------|---------|------------|-------------------|
| [HyperLight](https://www.coolapk.com/t/HyperLight) | 37k | 4.5k | **材质/堆叠规格主线** |
| [MIUI系统界面组件](https://www.coolapk.com/t/MIUI系统界面组件) | 102k | 16k | 组件/教程广度（§4） |
| [AddedSeriesHome](https://www.coolapk.com/t/AddedSeriesHome) | 1.6k | 0.8k | 同作者桌面改；文件夹模糊/Dock 材质 |
| [HyperOS3](https://www.coolapk.com/t/HyperOS3) | 235k | 38k | OS3 时代上下文；噪声大，配合定向标签用 |
| [HyperOS主题](https://www.coolapk.com/t/HyperOS主题) | 27k | 9k | 主题/图标包视觉（如 Pure轻雨、Glassy 折射） |
| [MIUI主题](https://www.coolapk.com/t/MIUI主题) | 134k | 147k | 主题生态最大盘；偏 mtz/图标，非 SystemUI 逻辑 |
| [高仿iOS](https://www.coolapk.com/t/高仿iOS) | 12k | 8k | 视觉对照；默认产品线勿整机 iOS 化 |
| [hypercelier](https://www.coolapk.com/t/hypercelier) | 1.6k | 0.4k | HyperCeiler/西米露：框架开关、OS4 可用性、与主题联动 |
| [HyperOS系统美化](https://www.coolapk.com/t/HyperOS系统美化) / [小米系统美化](https://www.coolapk.com/t/小米系统美化) | 低 | — | 散装美化帖索引，可作补充检索 |

**hypercelier 侧有价值信号（节选）**

- [#73541133](https://www.coolapk.com/feed/73541133)：HyperOS4 基本可用（除 rust 化 App）—— 与 HL 的「Rust 桌面未适配」互相印证  
- 西米露常见：双层信号、允许截屏导致投屏失败、安装验证/LSP 版本兼容 —— 列入 **兼容性/设置项** 而非视觉里程碑

### 5.5 给 OpenMIUI 的落地优先级（本专题）

1. **Framework 材质能力**：模糊/高光/液态玻璃参数统一（能配置、能预设），避免「按机型改 APK」。  
2. **通知堆叠 + 锁屏下沉/时钟跟随**：当一等公民动画与布局，不依赖 Hook。  
3. **Launcher**：文件夹网格模糊、Dock 材质、搜索框显隐动画（对齐 AddedSeriesHome 时间线）。  
4. **性能预算**：背景捕获刷新率/裁切比写进设计约束（对照 [#72907116](https://www.coolapk.com/feed/72907116)）。  
5. **持续盯**：愛君の名は 更新帖 + `#HyperLight#` 外扩标签，比刷 HyperOS4 总版信噪比高。

---

## 6. 建议的下一步（给 Agent / 开发）

1. **优先打开**：[#69286407](https://www.coolapk.com/feed/69286407) 取 HyperLight/AddedSeriesHome **项目地址**；再收 HyperLight 1.2.x 最新 changelog、Mari0us 太阳升起教程、HyperChanger。  
2. **REA**：对 HyperLight APK / 系统界面组件包拆行为规格——重点 Hook 点、玻璃参数、堆叠通知状态机；目标进程 `systemui` / `miui.systemui.plugin` / `miui.home`。  
3. **uwuAOSP 落地顺序**：材质能力（含性能预算）→ 通知堆叠/锁屏跟随 → QS/通知布局动画 → Launcher 文件夹/Dock → 状态栏 → 预设导入导出。  
4. **收藏夹**：新建「OpenMIUI-UI」，主收 HyperLight + MIUI系统界面组件 + AddedSeriesHome；少收刷机内核帖。  
5. **话题图谱习惯**：每挖到高价值帖，扫一遍正文 `#话题#`，用 `/v6/topic/tagFeedList` 外扩，避免只泡在 HyperOS4 总版。  
6. 若 `feed/detail` 遇验证码：降频 / 错峰，或列表摘要 + App 内补链。

---

## 7. 原始链接速查

- 收藏单「系统」：酷安 App → 收藏 → **系统**（id `4895650`）
- 话题：  
  - https://www.coolapk.com/t/HyperLight ← **材质/堆叠规格主线**  
  - https://www.coolapk.com/t/MIUI系统界面组件 ← **组件/教程广度**  
  - https://www.coolapk.com/t/AddedSeriesHome  
  - https://www.coolapk.com/t/hypercelier  
  - https://www.coolapk.com/t/HyperOS主题  
  - https://www.coolapk.com/t/HyperOS4  
  - https://www.coolapk.com/t/MIUI14  
- 关键帖：[#69286407](https://www.coolapk.com/feed/69286407)（项目地址）、[#73621693](https://www.coolapk.com/feed/73621693)（作者功能年表）、[#72907116](https://www.coolapk.com/feed/72907116)（玻璃性能）  
- 本机临时 JSON：`/tmp/coolapk_hyperlight.json`、`/tmp/coolapk_related_topics.json`、`/tmp/coolapk_hypercelier.json`、`/tmp/coolapk_systemui_topic.json`

---

*本文由 OpenMIUI 酷安 skill 自动检索整理；模块版权归原作者，请勿把闭源 APK 提交进本仓库。*
