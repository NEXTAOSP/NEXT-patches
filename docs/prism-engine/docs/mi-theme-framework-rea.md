# 小米主题框架 REA → OpenMIUI 重建规格

> Evidence：真机 ThemeManager + MarkUI mtz。闭源 APK/解包树仅 `artifacts/`，不进 git。  
> 目标愿景：Studio **可预览** MIUI10～HyperOS4 主题包的可映射面，并逐步覆盖「模块 / 设置 / 色板」；**不是**一版复刻完整闭源主题引擎。

## 0. 目标边界（与用户愿景对齐）

| 用户期望 | OpenMIUI 落地方式 |
|----------|-------------------|
| 完整导入 + 试玩 | 抽取 icons/QS/AOD/锁屏/应用色 → Pack；**预览 Tab = 可操作试玩页**（非商店 preview 图） |
| 对照小米可改面 | Pack 增 `icons`/`qs`/`aod`/`lockscreen`/`appUi`/`gesture`；主题 Tab 可调 |
| 每个主题的设置 | `config.xml` → 试玩页开关改 tokens；草稿持久化 |
| 加密/付费 | ThemeManager：`CheckRights` + `/data/system/theme/rights/`；**MarkUI 等社区包为明文 zip**。非 zip 模块标 `encryptedSuspect` 再专项 REA |
| MIUI10～HyperOS4 | 格式分级 L0–L4（见 §3）；年代样本矩阵继续扩 |

**禁止**：把 ThemeManager smali 拷进仓；未测就声称商店 DRM 全通。

## 1. REA 证据（观察，2026-10-25）

### 1.1 ThemeManager（真机 d1c069d2 / OS3）

| 项 | 值 |
|----|-----|
| 包名 | `com.android.thememanager` |
| 版本 | `10.5.7.2`（versionCode 10572），minSdk 34 / target 35 |
| APK | `/product/app/MIUIThemeManager/MIUIThemeManager.apk` → `artifacts/theme-framework-rea/`（~69MB，sha256 `9ff382b7…`） |
| 类规模 | ~13519 classes（JADX） |

**关键类型（观察）**：

- `com.android.thememanager.util.ApplyThemeTask` — 异步应用；持有 `Resource` + `ApplyThemeInfo`；`doInBackground` 解包/写入模块集合。  
- `com.android.thememanager.detail.theme.model.ApplyThemeInfo` — 应用选项：`fontScale` / `fontWeight` / `keepLargeIcon`；`mIgnoreCodeSet` / `mRelatedCodeSet` / `mMixIgnoreCodeSet`（**模块 code 集合**，混搭忽略集）；`THEME_USING_TYPE_{APPLY,TRIAL,RESTORE,…}`。  
- `ThemeResourceProxyTabActivity` / `ThemeResourceConstants` — 资源 Tab 与常量。  

**路径字符串（观察）**：

- 运行时主题根：`/data/system/theme/`、`theme_magic/`、`theme_staging/`、`compatibility-v12/` 等。  
- 包内模块名：`description.xml`、`lockscreen`、`icons`、`framework-res`、`framework-miui-res`、`boots`、`fonts`、`miui.systemui.plugin`、`aod`、`com.android.systemui`、`com.miui.home`…  
- 应用结果文案区分锁屏/桌面成败（`lockscreen_apply_*_home_apply_*`）。

**推断**：引擎 =「校验 description → 按模块 code 解压嵌套 zip → 写入 `/data/system/theme/` → 通知 SystemUI/Home 重载」；混搭 = 对 `IgnoreCodeSet` 跳过部分模块。

### 1.2 mtz 包契约（MarkUI，已拆）

见 `docs/mi-theme-adaptation-roadmap.md` §4.5–4.7。补充：

- 锁屏 **主题内设置**：`lockscreen/advance/config.xml`（CheckBox / NumberInput / StringInput / ImagePicker）— MarkUI 含壁纸、文字深浅、天气/一言、通知样式、偏移等。  
- 控制中心：plugin/systemui **资源覆盖**，无布局改写。

### 1.3 开源对照

| 项目 | 用途 |
|------|------|
| [ryshaal/mtz_extractor](https://github.com/ryshaal/mtz_extractor) MIT | 解包/打包嵌套 zip |
| [Eikanya/Miui-theme](https://github.com/Eikanya/Miui-theme) | 模块目录面 |
| 本仓 `design-kit` `MtzIo` | 自研解析 → Pack（开源） |

## 2. 重建架构（OpenMIUI）

```text
.mtz ──► MtzIo.parse ──► MiThemeDraft
              │              ├ description / uiVersion / adapter
              │              ├ modules[] (present + size)
              │              ├ lockscreenSettings[] (config.xml)
              │              ├ theme_values 色采样
              │              └ unmapped[]
              ▼
         mapToThemePack() ──► ThemePack (manifest + tokens)
              ▼
         Studio：整壳预览 + 「小米主题」信息卡（模块/设置只读→可编）
```

系统真应用（写 `/data/system/theme`）= **L5** `MiThemeEngineApply`（显式；KSU 模块 `openmiui-theme-apply` 可代落盘）。

## 3. 年代兼容分级（MIUI10～HyperOS4）

| 级别 | 含义 | 典型 |
|------|------|------|
| **L0 结构** | 能列出顶层模块 + description | 多数 mtz（zip） |
| **L1 元数据** | title/author/uiVersion/miuiAdapterVersion/description | MIUI10+ description.xml |
| **L2 色映射** | theme_values → Pack color/theme | 有 systemui/plugin/home 的包 |
| **L3 设置面** | 解析 config.xml / 同类设置 | 现代 MAML 锁屏（MarkUI） |
| **L4 资源试玩** | 抽取 icons/QS/AOD/锁屏资源 + 可操作试玩页 | MarkUI OS3 PASS |
| **L5 系统应用** | 写入 theme 目录并生效 | P1+；需权限/版本匹配 |
| **LX 未知** | 加密/DRM/超新资源名 | 标未映射，不假装 PASS |

**策略**：导入时报告达到的最高 L；旧包缺字段不崩溃；新包未知模块进 `unmapped`。

## 4. 里程碑

1. **MVP（本轮）**：MtzIo + Studio 选 mtz → 模块清单 + description + 锁屏设置列表 + 色映射整壳；MarkUI OS3 自检 PASS。  
2. **预览增强**：icons/wallpaper/preview 缩略图；未映射色名表。  
3. **设置可编辑草稿**：config 项写入草稿 JSON（仍导出 OpenMIUI Pack）。  
4. **P1（已开最小通道）**：Studio 显式暂存 active Pack；root 可镜像 `/data/local/tmp/openmiui-active`。**不**默认写 `/data/system/theme`（需另卡对齐 ThemeManager 模块布局）。  
5. **样本矩阵**：每年代至少 1 个公开/用户提供 mtz 打 L0–L3。

## 5. 付费 / 加密通路（REA，2026-10-26）

| 证据 | 结论 |
|------|------|
| 字符串 `isLegal(context, contentFile, rightsFile)`、`/data/system/theme/rights/`、`check rights isLegal` | **权益文件校验**，内容与 rights 成对；非「整包 AES 再当 zip」的唯一路径 |
| `com.android.thememanager.util.ai.SubEncryptData`（字段 `aes` / `preFdsSignatureUrl`） | **AI 订阅**元数据 DTO，不是 mtz 模块解压器 |
| `AES/CBC/PKCS5Padding` 等 | 应用内多处通用加密；与 rights 配套使用时需具体 content 样本才能还原密钥派生 |
| MarkUI OS3 Light 模块头 `PK\x03\x04` | **明文 zip**，Studio 直接抽取 |

OpenMIUI 导入策略（**2026-10-26 修订**）：

1. 模块为明文 zip → 抽取色/资源。  
2. 含 rights 侧车 → 记入 draft；系统应用交给 `isLegal`（P1）。  
3. 非 zip / 加密模块 → **`skippedEncrypted` 跳过**，**不做 AES 解密**（产品决定：付费加密包不做）。  
4. 年代样本：只收明文，见 `docs/mi-theme-era-samples.md`。

## 6. 换肤兼容：小米框架 vs Compose/Miuix（2026-10-26）

| 小米 ThemeManager / 运行时（观察） | OpenMIUI / Miuix（缺口与对策） |
|-----------------------------------|--------------------------------|
| **模块作用域**：`com.android.settings` 的 `theme_values` 只进 Settings 进程资源树 | 误把 preference secondary（`#D4D4D4`）灌进 Studio 整壳 `onSurfaceVariant` → 说明字发灰不可读。**已修**：壳色用 `shellReadableOnSurfaceVariant`；次要灰只留 `appUi.settingsSecondaryColor` |
| 资源覆盖 + `theme_fallback` + `nightmode/` 双份 | Studio 未实现 fallback 别名解析；深色 nightmode 预览弱 |
| 应用后广播 `miui.intent.action.THEME_CHANGED`；进程重载 Resources | Compose 无 Resources 覆盖：`LocalKitColors` 与 `MiuixTheme.colorScheme` 双源。**已修**：关 Monet 时 ThemeController=`Light`+Pack `Colors`（勿再用 MonetLight）；开 Monet 走动态；毛玻璃读 Kit surface |
| `/data/system/theme` + `compatibility-v12/` 等兼容树 | L5 已落模块；版本兼容树未跟 |
| 系统控件换图（sliding button / preference 9-patch） | Studio 仅预览；Miuix `SwitchPreference` 仍是矢量开关，靠色同步 |

**仍缺（排队）**：theme_fallback 解析；nightmode 预览；Miuix 控件全面改读 Kit（不仅底栏）；ease/Intent/live CP；签名 RRO；SystemUI 订阅。

## 7. 修订

| 日期 | 事件 |
|------|------|
| 2026-10-25 | 初稿：ThemeManager 10.5.7.2 REA；ApplyThemeTask/Info；mtz→Pack 架构与 L0–L5 |
| 2026-10-26 | 试玩页 L4；digit/壁纸/应用面；付费 rights REA 结论 |
| 2026-10-26 | **取消** AES 解密通路；明文样本矩阵；色词典进 Studio |
| 2026-10-26 | §6 换肤兼容：作用域色 vs Compose 双源；对比度/Kit↔Miuix 同步修补 |
