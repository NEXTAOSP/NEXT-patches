# [插件参考归档] 小米主题适配路线（Legacy Importer 参考）

> [!NOTE]
> **演进说明（2026-11-27）**：项目已升级重定位为通用可编程主题引擎 **PrismEngine**（见 `docs/prism-engine-architecture.md`）。本文中的 `.mtz` 明文解析、色词典与最小 MAML 能力不再作为核心 SDK 强耦合字段，而是收归可选插件模块 **`:prism-importers-legacy`**（转换输出标准 `.prism` 包）时参考。

> 证据等级：观察 / 推断 / 未知 分开写；闭源产物只进 `artifacts/`，不进 git。

## 0. 产品目标（怎么理解「媲美 / 超过」）

**不是**做小米主题商店引擎的完整兼容层，也**不是**永久不做 SystemUI。

| 目标 | 含义 |
|------|------|
| **适配** | 用户本地 `.mtz`（及同类包）→ 能映射的进 OpenMIUI Pack → Studio / 日后壳可读 |
| **媲美** | 覆盖小米主题常见表面：色 / 图标 / 壁纸 / 锁屏 / 框架感 / 控制中心与通知观感（按壳接入进度） |
| **超过** | 开放 zip、Studio 热改、glass/chrome/motion 旋钮、多方言导入、可回滚、可开源再分发自研 Pack |

**禁止偷换**：因难测就改成「永不支持 SystemUI」。正确表述见下节。

## 1. SystemUI / 壳层：延后，不是不做

| 说法 | 对不对 |
|------|--------|
| 「OpenMIUI 不支持改 SystemUI」 | **错** |
| 「P0 以 Kit/Studio/Pack 为主；SystemUI/Launcher **现在没法稳定测、也还没底座通道，后面做**」 | **对** |

- **现在（P0）**：Pack 先在 Theme Studio 进程内完整可调、可导出；对照表与 schema 要**预留**壳层字段，避免以后推倒重来。  
- **接着（P1）**：uwu/AOSP OverlayManager / RRO / active theme 应用通道——离开 Studio 进程。  
- **再后（P2）**：自研 SystemUI / Launcher **订阅 Pack**（含控制中心、通知、锁屏等表面）。  
- **边界不变**：不把闭源 MiuiSystemUI 资源树或未授权反编译源码打进 git；行为用酷安 + REA 规格化后自研。

## 2. 推荐分步（一次只做当前一步）

### Step 0 — 能力对照表（标尺）

列：小米主题实际覆盖面 × OpenMIUI 状态。

每项标：`可对等` / `可超过` / `仅规格` / `延后（壳）` / `永不承诺（闭源引擎绑定）`。

交付：本文件附录或 `docs/mi-theme-surface-matrix.md`（有内容再拆文件）。

### Step 1 — mtz / 优秀主题调研（REA + 酷安）

方法（强制）：

1. **酷安** skill（`tools/coolapk`）：搜主题名、作者、改动清单、下载线索、是否开源。  
2. **REA**（`reverse-engineer-anything` + `openmiui-android-rea`）：用户提供或本地 `artifacts/` 下的 `.mtz` / 主题包，拆结构，写观察/推断/未知。  
3. **开源优先**：同能力先搜可进树解析器 / 示例主题仓库；无则自研最小映射。

交付：字段词典 +「能抽 / 抽不全 / 抽了暂无壳可接」清单。

参考样本见 **§4 MarkUI**。

### Step 2 — 加厚 Pack 契约

按对照表扩 `runtime-pack/schema`：`tokens` + 预留 `resources/`（图标、壁纸引用）+ 后期 `shell.json`。

原则：**没有表面消费的字段先不进 schema**；Catalog / Studio / 未来壳读的 = 能导出的。

### Step 3 — 导入管道 MVP

本地选 mtz → 只映射确定能落地的 → Studio 草稿 → **未映射列表**明示 → 导出永远是 OpenMIUI Pack（不二次分发闭源包）。

### Step 4 — 应用通道（P1）

Overlay / active theme：Pack「真生效」出 Studio。无此步则系统级自定义只是 Demo。

**2026-10-26 最小落地（`ThemeApplyChannel`）**：

| 能力 | 行为 |
|------|------|
| 探测 | OverlayManager / `cmd overlay` / root / `/data/system/theme` 存在与可写 |
| 应用（显式） | 写出 `files/openmiui-active/`（Pack zip + `active_theme.json` + colors.xml 草稿） |
| 可选 root | 镜像到 `/data/local/tmp/openmiui-active`（**不**默认写 `/data/system/theme`） |
| 未做 | 签名 RRO APK 安装启用、MIUI ThemeManager 模块落盘、SystemUI 热重载 |

无特权时如实报告「无法启用 Overlay」；uwu/AOSP 特权机再接 RRO 安装。

**P1 排队（文档收口，不挡 P2）**：

| 项 | 状态 |
|----|------|
| 签名 RRO APK 安装/`cmd overlay enable` | **未做**；需特权签名 + uwu/AOSP；本仓仅 `overlay-stub-colors.xml` |
| 写 `/data/system/theme` 模块树 | **L5 已做（显式）**：`MiThemeEngineApply` + KSU 模块；对齐 ThemeManager 扁平 zip 布局；**非**静默 |

### Step 5 — 壳层订阅（P2，含 SystemUI）

Launcher / SystemUI 读 Pack；按对照表**逐项**实验卡（通知、QS、锁屏、图标…）。  
「超过」落在：行为可 Pack 化、可 A/B、可回滚——不是抄闭源资源树。

**2026-10-26 本仓最小落地（`PackSubscription`）——真机 PASS**：

| 能力 | 行为 |
|------|------|
| 读源 | P1 `openmiui-active/`（zip + pointer）；空/半写 zip 拒载；zip 原子写 |
| 通知 | 广播 `org.openmiui.action.THEME_CHANGED`（包内） |
| Studio 证明 | Catalog 状态条/QS/Dock 示意 + 「从 active 重载壳」；About 显示订阅源 |
| 未做 | 改系统 SystemUI/Launcher 进程（需 uwuAOSP 接同一 API） |

证据：`artifacts/device-test/p2-shell-qa3/`（gitignore）。

### Step 6 — 作者工具与生态（P3，可选）

多主题切换/备份、作者向槽位编辑。须 2–5 稳定后再做。

**顺序**：0 → 1 → 2 → 3 → 4 → 5；1 可与开源替代检索并行。勿跳过 0–2 直接上壳。

## 3. 当前 Pack 已能改什么（基线，免重复调研）

Studio 进程内：`color` / `theme` / `layout`·`space`·`shape` / `glass` / `chrome` / `motion` /（弱）`type`；manifest 元数据。  
导出/导入自研 zip；示例 `default` / `wide-padding` / `coui-inspired`。  
本仓 Catalog **已**能订阅 active Pack（P2 最小）。**尚未**：系统 RRO 安装启用、系统 SystemUI/Launcher 进程订阅、完整 mtz 映射、Pack 内图标包/壁纸/`shell.json`。

## 4. MarkUI 调研摘记（酷安，2026-10-24）

### 4.1 身份（观察）

| 项 | 内容 |
|----|------|
| 名称 | **MarkUI**（文案亦作 Markui） |
| 作者 | 酷安 **@Xuzho** |
| 定位 | Windows Phone / Win10 直角风；**WP Dark 精神续作**（原作 @墨蓝Tech 的 WPDark 停更） |
| 标签 | `#MIUI主题#` `#windowsphone#` |
| 分发 | 多版**未上架**主题商店；帖称需「一点科技」/ 网盘（勿把闭源包进 git） |
| 近期 | HyperOS 3 版动态热度高（例：feed `73370972`，赞/评很多） |

### 4.2 已宣称改动面（观察，来自搜索摘要；feed 详情曾验证码未展开全文）

高自定义样本——Pack / 对照表应对齐这些**表面类别**（实现仍走自研壳 + 开源映射，不进闭源 mtz）：

| 表面 | MarkUI 帖中提及 |
|------|-----------------|
| 深浅色 | 大部分场景深色/浅色 |
| 状态栏 / 通知图标 | 简化、重做通知栏图标 |
| 设置 | 补全设置 icon |
| 控制中心 | 个别微调 / 随版本改 |
| 锁屏 | 锁屏动画优化；Win10X 风格锁屏；动态磁贴 |
| AOD | 息屏显示 |
| 电话 | 半成品电话 UI |
| 键盘 | 附属 **MarkKeyboard**（黑白、Clear/Simple 包） |
| 桌面气质 | 更偏太阳谷 / WP 直角 |

### 4.3 开源与本地研究边界

- 公开仓仍 **未找到** → 不作「已开源」结论。  
- **2026-10-25 用户授权**：本地 `马克笔UI/` 即使非开源，也可用于 **研究 / 测试**；**禁止进 git**（见 `.gitignore`）。规格与对照表可进 docs/notes。  
- 解包工作副本：`artifacts/markui-research/`（gitignore）。

### 4.4 开源替代 / 制作器对照（优先学格式，不抄资源）

| 候选 | 用途 | 许可注意 |
|------|------|----------|
| [Eikanya/Miui-theme](https://github.com/Eikanya/Miui-theme) | 第三方主题**目录面**与 MarkUI 高度同构 | 只学结构 |
| [ryshaal/mtz_extractor](https://github.com/ryshaal/mtz_extractor)（MIT） | 解包/打包 mtz、嵌套 zip | 可作导入管道参考实现 |
| [HanikLZ/xiaomi-theme-packer](https://github.com/HanikLZ/xiaomi-theme-packer) | 旧 Kotlin 打包/ADB 应用 | 较旧，仅对照 |
| [GloriousApps/HyperOS-MTZ-Studio](https://github.com/GloriousApps/HyperOS-MTZ-Studio) | HyperOS 侧 MTZ 工作台（导入/混组/应用） | 核许可后再决定是否参考流程 |
| 小米官方 Theme Editor 文档 | 模块名 ↔ 编辑面对照（锁屏/桌面/全局=framework+systemui+notification…） | 闭源工具；只读公开文档 |

### 4.5 本地包盘点（观察，2026-10-25）

**路径**：`马克笔UI/`（约 405MB，已 gitignore）。

| 子目录 | 内容（观察） |
|--------|----------------|
| `主题本体/` | 多版 `.mtz`：`[12月]MarkUI.mtz`、`[8月OS3]MarkUI-Light.mtz`、修补版、秋更、初版 |
| 键盘 | 百度 `.bds`、搜狗 `.ssf`、Mark UI Keyboard Clear/Simple |
| WP* 配套 | 电话 / 消息 / 天气 / 人脉 / 文件管理 / 闹钟 / 计算器（含 apk/说明，非纯 mtz） |
| 桌面资源 | `LauncherWP8` 工作目录（扁平图标等） |
| 隐藏栏 | adb 隐藏状态栏+导航栏说明 + zip |

**`[12月]MarkUI.mtz` 顶层模块**（每个模块多为嵌套 zip）：  
`description.xml`、`com.android.systemui`、`miui.systemui.plugin`、`com.miui.home`、`com.miui.notification`、`com.miui.securitycenter`、`com.android.settings`、`com.android.contacts`、`com.android.mms`、`framework-res`、`framework-miui-res`、`icons`、`lockscreen`、`aod`、`clock_2x4`、`wallpaper/`、`boots/`。

**`description.xml`（12 月）**：title=MarkUI；author/designer=Xuzho；`uiVersion=10`；`editorVersion=1.5.9`；`miuiAdapterVersion=2.0`。

**`[8月OS3]MarkUI-Light.mtz`**：`uiVersion=17`；`editorVersion=1.6.3`；`miuiAdapterVersion=3.2`；多 `preview/`、`com.miui.fliphome`；说明里写锁屏可自定义、HyperOS 壁纸替换不完美、时钟为动态磁贴。

**模块内惯例（推断可复用于解析器）**：

- App 模块：`theme_values.xml` + `theme_fallback.xml` + `res/drawable-*` + 常有 `nightmode/` 副本。  
- 强调色示例：`#ff0078d7` / `#ff0d84ff`（Win10 蓝）贯穿 systemui / home。  
- SystemUI `theme_values`：约数十个 color（QS / 通知面板 / 电池数字色等）——**全表进 Studio 色词典**（`ColorCatalog` 分类浏览；有建议角色可点写入 Pack `primary`/`qsTile`/…；未映射色仍可见）。  
- Plugin：大量状态栏电池/信号 raw 图 + color。  
- `icons`：`transform_config.xml` + 按包名 png（约 100+）。  
- `lockscreen` / `aod`：MAML 系（`advance/manifest.xml`、`content/manifest.xml`）——Studio 已有**最小坐标叠层**（`MamlLayout`：Group 偏移 + Image/ImageChars/Text；通知/天气仿真；无完整动画/脚本引擎）。真系统锁屏引擎仍 P1。

**能抽 → Pack（近）** vs **延后**：

| 能抽 / 近 | 抽不全或延后 |
|-----------|----------------|
| accent / QS·通知色板、部分 dimen | 完整 MAML 锁屏/AOD/动态磁贴 |
| 图标包清单（包名→资源） | 闭源配套 APK（电话等）二次分发 |
| 壁纸文件引用 | 真机主题引擎应用通道（P1） |
| 模块面名单（对照表） | 与 HyperOS 版本强绑定的资源名漂移 |

### 4.6 研究真机（观察，2026-10-25）

| 项 | 值 |
|----|-----|
| serial | `d1c069d2` |
| 型号 | Redmi K30 Pro Zoom Edition（`lmipro`） |
| 早期探测 | 曾为 **OS4.0**（未装成功主题；无 LSPosed / 无 `/data/adb/modules`；APatch+SukiSU） |
| 用户改刷后 | **OS3.0** / V816 / Android 16；root 仍可用；主题商店可导入并切换 MarkUI |

### 4.7 控制中心在 mtz 里怎么改（观察 → 推断）

MarkUI **有**控制中心相关能力，但走的是**主题资源覆盖**，不是改 SystemUI 布局/Compose。

**包内位置（OS3 Light / 12 月包同构）**：

```text
mtz/
  miui.systemui.plugin/     ← 控制中心主体（插件进程）
    theme_values.xml        ← 色 / 部分「伪 dimen」名
    theme_fallback.xml      ← 资源别名映射（缺图时指向另一张）
    res/drawable-xxhdpi/    ← qs_* / miplay_* 贴图
    nightmode/...           ← 深色镜像
  com.android.systemui/     ← 通知/详情/部分 CC 细节色
    theme_values.xml
    theme_fallback.xml
    res/... + nightmode/
```

| 模块 | 手段 | 例子（OS3 Light，观察） |
|------|------|-------------------------|
| `miui.systemui.plugin` | color + drawable + fallback | ~79 名：`qs_*` tile/卡片、`miplay_*` 媒体、`miui_volume_*` / `toggle_slider_*` 音量亮度、`control_center_universal_corner_radius`、`brightness_panel_slider_clip_radius_*`；图：`qs_background_{enabled,disabled,unavailable,restricted}.png`、`qs_card_background_*.9.png`、`qs_mini_card_*` |
| 同上 `theme_fallback.xml` | **别名** | 注释写明：Wi‑Fi 卡片背景 → 映射到数据卡片同款 `qs_card_cell_background_*.9.png`（省重复素材） |
| `com.android.systemui` | 以色为主 | ~18 个 `control_center_detail_*`（详情页字色/选中底 `#ff0078D7`）；`qs_control_header_clock/date_color`；大量其实是**通知**色，不是改 CC 网格布局 |
| 双份 | `nightmode/` | 深浅色各一套 drawable / theme_values |

**12 月包 → OS3 Light（plugin 色名 diff，观察）**：OS3 新增更多 `miui_volume_*_cc`、`miplay_*`、`brightness_panel_slider_*`、`control_center_universal_corner_radius`；删/换了一批旧 `customize_panel_*` / `header_clock_*` 等——说明作者也在跟系统资源名漂移，**不是一次写死就能盖住新 CC**。

**推断（为何新版 HyperOS CC「不好改 / 看起来没变」）**：

1. 主题引擎只替换**已注册资源名**；新 CC 布局/Compose 节点若不再读 `qs_card_*` / 旧 tile 背景，贴图与色就「写了也不显示」。  
2. MarkUI **没有**在 mtz 里放自定义 CC 布局 XML；只能皮肤化，不能改成 WP 式磁贴排版。  
3. 系统「版本更新提示」明文：*少量界面可能不生效*——与实机仍像原生大胶囊 CC 一致。  
4. OpenMIUI：Pack 先收 **accent / qs enabled / volume 滑条色** 等可映射 token；**结构级 CC** → P2 自研壳订阅 Pack，不指望 mtz overlay alone。

### 4.8 澎湃3 真机切换两版 MarkUI（2026-10-25 晚）

截图目录：`artifacts/device-test/markui-apply-os3/`（gitignore）。

| 版本（列表） | 现象 |
|--------------|------|
| **MarkUI A**（有预览：Einstein/几何锁屏图） | **生效明显**：锁屏 MAML 风、桌面 MarkUI 壁纸、WP 风彩色图标、时钟磁贴带「背景On/切换样式/浅色主题…」 |
| **MarkUI B**（粉红无预览） | 点应用会出 **版本更新提示**（用户已点「我知道了」）；应用后图标偏系统灰白单色；**不像完整 MarkUI** |
| **控制中心（两版）** | 外观仍接近 **原生 HyperOS CC**（大 Wi‑Fi/数据胶囊 + 圆 tile）；与 §4.7 一致——功能在文件里，实机新 CC 难完整吃进 |

**结论**：适配研究优先跟 **MarkUI A / OS3 Light**；CC 做 Pack 色映射 + 文档化资源名即可，结构级复刻留给壳层。

## 5. Agent 操作备忘

- 动手前：填 `notes/active-experiment.md`；当前项见 `notes/open-work.md`。  
- `马克笔UI/` 与 `artifacts/markui-research/`：**永不 commit**；规格进 docs/notes。  
- 链路：酷安 → 本地 mtz → 解包/REA → 开源制作器对照 → Pack 映射规格 →（后）真机应用。  
- 缺闭源能力：**先找同类开源**，再规格 + 自研（`AGENTS.md` §1 / §5）。  
- SystemUI 实验卡写「本轮不改壳 / 无真机壳验收」，**不要**写「项目永不改壳」。  
- 真机装 MarkUI：优先 OS3 包 / 有预览的那版；遇「版本更新提示」点知道了再测；root 不刷不明 zip。

## 6. 修订记录

| 日期 | 变更 |
|------|------|
| 2026-10-24 | 初稿：六步路线；SystemUI=延后可做；MarkUI 酷安摘记；开源状态未知 |
| 2026-10-25 | 本地 `马克笔UI/` 盘点；解包 12 月/OS3；root 真机 OS4 身份；开源制作器列表；研究授权边界 |
| 2026-10-25 | 真机改刷 OS3；两版 MarkUI 切换实测；§4.7 控制中心 mtz 机制；CC 难适配归因 |
| 2026-10-25 | §4.7 加深：plugin 树 / fallback 别名 / 12月→OS3 色名漂移；明确无 CC 布局改写 |
