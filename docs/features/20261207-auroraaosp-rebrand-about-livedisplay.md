# AuroraAOSP 全链路品牌/项目名统一、关于本机重绘与 LiveDisplay 彩蛋设计方案

- **日期**：2026-12-07
- **状态**：源码接入并全量 OTA 编译通过（`aurora_cerro-ota.zip`，退出码 0；真机待验收）
- **目标**：将工程从 Agent 认知、文档、构建系统、系统属性、SELinux 策略、用户可见 UI 到 OTA 更新器全链路统一为 **AuroraAOSP / aurora**；重绘关于本机（About Phone）顶部品牌卡片与全页模糊壁纸深浅色背景；并在 LiveDisplay 预览图中加入彩蛋图片。
- **核心约束**：
  1. **绝不触碰**设备真实型号/厂商身份属性（Nubia / `cerro` / `NX721J` / `PQ83A01`）与 Play Integrity / Keybox / Google Photos 等伪装（Spoof）逻辑。
  2. **跨模块属性零断裂**：任何属性改名或新增都必须同步更新 `version.mk`、`property_contexts` 与全量运行时消费者，避免 SELinux 拒绝、空读或构建中断。
  3. **可重放性**：源码改动同步落盘到 `patches/uwu/` 补丁或受控配置中，不破坏上游 `vendor/uwu` 仓库目录与 `repo sync` 能力。

---

## 一、边界划分：什么改、什么绝不改

### 1.1 明确禁止修改（DO NOT TOUCH）

#### A. 设备真实身份与认证属性（`device/nubia/cerro/`）
- `source/device/nubia/cerro/uwu_cerro.mk`（及迁移后的 `aurora_cerro.mk`）中的真实硬件/认证字段：
  - `PRODUCT_BRAND := nubia`
  - `PRODUCT_DEVICE := cerro`
  - `PRODUCT_MANUFACTURER := nubia`
  - `PRODUCT_MODEL := NX721J`
  - `PRODUCT_SYSTEM_DEVICE := PQ83A01`
  - `PRODUCT_SYSTEM_NAME := PQ83A01-UN`
  - `PRODUCT_GMS_CLIENTID_BASE := android-zte`
  - `PRODUCT_BUILD_PROP_OVERRIDES`（`BuildDesc`、`BuildFingerprint`、`DeviceName`、`DeviceProduct`）
- `source/device/nubia/cerro/vendor.prop`（Nubia 相机与 EXIF 身份属性）：
  - `ro.vendor.feature.camera_series_info`、`camera_zte_exif_model`、`nubia.exif.module`、`ro.vendor.product.ztename`
- `source/device/nubia/cerro/BoardConfig.mk`：`BOOT_SECURITY_PATCH`、`VENDOR_SECURITY_PATCH`。

#### B. Spoof / Play Integrity / Keybox / Pixel 特性伪装
- `source/frameworks/base/core/java/com/android/internal/util/PropImitationHooks.java`
- `source/frameworks/base/core/java/com/android/internal/util/custom/Keybox*.java`、`KeyProviderManager.java`、`IKeyboxProvider.java`
- `source/frameworks/base/core/res/res/values/custom_config.xml`（`config_certifiedBuildProperties`、`config_certifiedKeybox`、`config_stockFingerprint`、`config_netflixSpoofModel`、`config_pifUpdateUrl`）
- `source/packages/apps/uwuSettingsExt/src/org/uwuaosp/settingsext/attestation/`
- `source/vendor/uwu/prebuilt/common/etc/sysconfig/pixel_2016_exclusive.xml`

#### C. 上游仓库物理目录与内部包名/Settings Key 契约（高危断裂点，保持兼容）
- **保留上游物理目录 `source/vendor/uwu*`**：`.repo/manifests/` 跟踪 5 个上游仓库，`build/make`、`build/soong`（`uwuVarsPlugin`、`uwuRadio`、`check_boot_jars`）深度绑定该路径。
- **保留内部 Android 包名、ContentProvider、Settings.Secure 键名与广播 Action**：
  - `org.uwuaosp.settingsext`、`org.uwuaosp.aicore`、`org.uwuaosp.prism`、`org.uwuaosp.appops`、`org.evolution.updater`（涉及 `WindowManagerService`、`SystemUI`、`AppJumpBlockPolicy`、`privapp-permissions`、`seapp_contexts`、Room 数据库及脏刷数据兼容性）。
  - `uwuaosp_clipboard_app_rules*`、`uwuaosp_sms_code_*`、`uwuaosp_torch_suggestion_enabled`、`uwuaosp_music_suggestion_*`、`org.uwuaosp.systemui.action.SMS_CODE_RECEIVED`。
  - 所有上述模块**对外展示的名称、文案、Logo、属性与路径**统一改为 AuroraAOSP。

---

## 二、Agent 认知与文档层修改

明确区隔：**项目品牌与产物为 AuroraAOSP（前缀 `aurora`），上游 AOSP 基线为 uwuAOSP 17.0.182**；历史归档文档与 `TROUBLESHOOTING.md` 保持历史真实性不重写。

| 文件 | 修改内容 |
| --- | --- |
| `AGENTS.md` | 新增「项目身份与品牌边界」小节：明确项目名 `AuroraAOSP`、前缀 `aurora`、上游基线 `uwuAOSP 17.0.182`；禁止在新代码/属性/UI/输出中泄露 `uwuAOSP` / `EvolutionX` / `Plasma` / `ArtistOS`，仅在引用上游路径与兼容契约时保留 `uwu`。 |
| `README.md` | 同步基线版本 `17.0.181` → `17.0.182`；说明产品目标已切换为 `aurora_cerro-cp2a-userdebug`（保留 `uwu_cerro` 兼容），明确上游基线 vs AuroraAOSP 品牌产物边界。 |
| `docs/AURORA-REBUILD.md` | §1 明确上游基线（uwuAOSP 17.0.182）与 AuroraAOSP 品牌/属性/产物的分离原则；更新 `lunch` 示例为 `aurora_cerro-cp2a-userdebug` / `user`。 |
| `docs/SOURCE-LAYOUT.md` | 更新 `lunch` 与产品定义说明为 `aurora_cerro`（注明基于 uwuAOSP 17.0 上游基线）。 |
| `docs/PATCH-ONLY-REINSTALL.md` | 更新 `uwu_cerro` → `aurora_cerro`，清理已废弃的 `artist_cerro.mk` / `version.mk.artist` / `uwuAOSP Plus` / `~/uwuaosp/` 过时条目。 |
| `docs/aurora-patch-toggles.md` | 清晰标注旧 Voltage/Plasma 历史开关 vs 当前 AuroraAOSP 生效开关。 |
| `docs/features/README.md` | 顶部补充当前项目身份说明（AuroraAOSP 品牌 + uwuAOSP 17.0 上游基线），保留历史行不变。 |
| `.user_skills/auroraaosp-ui-features/SKILL.md` | 修正第 57 行过时的 `vendor/plasmaos / PLASMA_*` 规则，改为 `vendor/auroraos` / `AuroraAOSP` / `aurora`。 |
| `.user_skills/auroraaosp-build/SKILL.md` | 更新默认 lunch 目标与产物名为 `aurora_cerro-cp2a-userdebug` / `aurora_cerro-ota.zip`。 |
| `.user_skills/auroraaosp-device-port/SKILL.md` | 更新设备产品命名规范为 `aurora_<device>`（注明 `UWU_BUILD` 兼容机制）。 |
| `.user_skills/auroraaosp-flash-verify/SKILL.md` | 更新 `aurora_cerro-cp2a-userdebug` 产物路径与属性核对项（`ro.aurora.*`）。 |
| `.user_skills/auroraaosp-source-sync/SKILL.md` | 对齐上游基线 `uwuAOSP 17.0.182` 说明，区分上游基线与 AuroraAOSP 品牌。 |
| `.user_skills/auroraaosp-patch-replay/SKILL.md` | 明确 `vendor/uwu` 为上游路径、新增品牌补丁位于 `patches/uwu/aurora-branding/`。 |

---

## 三、构建系统、编译输出与系统属性全链路改造

### 3.1 产品目标与编译输出（`aurora_cerro` + Soong Banner）

1. **`source/build/make/core/config.mk`（L501–509）** — **防炸关键点**：
   - 当前仅当 `TARGET_PRODUCT` 匹配 `uwu_%` 时才推导 `UWU_BUILD`，否则会跳过 `BoardConfigUwU.mk` 与 `device/lineage/sepolicy`！
   - 改为同时匹配 `aurora_%` 与 `uwu_%`：
     ```makefile
     ifeq ($(UWU_BUILD),)
     ifneq ($(filter aurora_% uwu_%,$(TARGET_PRODUCT)),)
     UWU_BUILD := $(patsubst uwu_%,%,$(patsubst aurora_%,%,$(TARGET_PRODUCT)))
     endif
     endif
     ```
2. **`source/device/nubia/cerro/aurora_cerro.mk` & `AndroidProducts.mk`**：
   - 新增 `aurora_cerro.mk`（`PRODUCT_NAME := aurora_cerro`，`AURORA_MAINTAINER := Artist_Rong`，清理过时的 RisingOS 注释与未使用的 `RISING_MAINTAINER`，**完整保留** `PRODUCT_BRAND/DEVICE/MANUFACTURER/MODEL/SYSTEM_DEVICE/SYSTEM_NAME/BUILD_PROP_OVERRIDES`）。
   - `AndroidProducts.mk` 加入 `aurora_cerro.mk` 与 `aurora_cerro-cp2a-{user,userdebug}`，保留 `uwu_cerro` 以便平滑回退。
   - 产物文件名自动由 `build/make/core/Makefile:7423` 生成为 **`aurora_cerro-ota.zip`**。
3. **`source/build/soong/ui/build/dumpvars.go`（L185, L246–271, L330）**：
   - `const brand = "AuroraAOSP"`（10 字符），同步将 `style.brand` 扩展为 10 色极光渐变（翡翠绿 `#47FF8C` → 青碧 `#3DFFBD` → 天青 `#6BE5FF` → 紫罗兰 `#8C4DF2`），确保 `len(style.brand) == len(brand)` 严格成立。
   - `BannerVars` 与 `Platform` 栏将 `{"uwuAOSP", makeVars["UWU_VERSION"]}` 改为 `{"AuroraAOSP", makeVars["AURORA_VERSION"]}`（若 `AURORA_VERSION` 为空则回退 `UWU_VERSION`）。
4. **`source/vendor/uwu/build/envsetup.sh` & `source/vendor/uwu/build/soong/bin/hmm`**：
   - `breakfast` 支持 `aurora_$target`；`adb shell getprop` 优先读 `ro.aurora.device` 回退 `ro.uwu.device`；`hmm` 提示文案改为 `"Additional AuroraAOSP functions:"`。
5. **`scripts/start-uwu-build.py` & `scripts/build-cerro.sh`**：
   - 默认 `DEFAULT_PRODUCT = "aurora_cerro-cp2a-userdebug"`。
   - **关键防炸**：`start-uwu-build.py` 第 40 行（`apply-cerro-qdcm-shadow.sh` 触发条件）与第 131/146–147 行产品文件校验必须同时识别 `aurora_cerro` 与 `uwu_cerro`，否则会漏跑 Cerro QDCM 补丁！

### 3.2 系统属性与 SELinux 策略同步改造（全量审计，零断裂）

#### A. 属性定义：`source/vendor/uwu-versions/version.mk`
定义 `AURORA_*` 规范变量（同时保留 `UWU_VERSION := $(AURORA_VERSION)` 等内部 Make 变量别名，防止上游 Makefile 依赖失效），并仅发射 `ro.aurora.*` 与 `ro.modversion`（不再向系统属性表泄露 `ro.uwu.*`）：

```makefile
AURORA_VERSION_MAJOR := 17
AURORA_VERSION_QPR := 0
AURORA_VERSION_REVISION := 182
...
AURORA_RELEASE_VERSION := $(AURORA_VERSION_MAJOR).$(AURORA_VERSION_QPR).$(AURORA_RELEASE_REVISION_DISPLAY)
AURORA_BUILDTYPE := $(UWU_BUILDTYPE)
AURORA_VERSION_SUFFIX := $(UWU_BUILD_DATE)-$(AURORA_BUILDTYPE)$(UWU_EXTRAVERSION)-$(UWU_BUILD)
AURORA_VERSION := $(AURORA_RELEASE_VERSION)-$(AURORA_VERSION_SUFFIX)
AURORA_DISPLAY_VERSION := $(AURORA_VERSION)
AURORA_MAINTAINER ?= $(UWU_MAINTAINER)

# 兼容内部 Make 变量
UWU_RELEASE_VERSION := $(AURORA_RELEASE_VERSION)
UWU_VERSION := $(AURORA_VERSION)
UWU_DISPLAY_VERSION := $(AURORA_DISPLAY_VERSION)

PRODUCT_PRODUCT_PROPERTIES += \
    ro.aurora.brand=AuroraAOSP \
    ro.aurora.release=$(AURORA_RELEASE_VERSION) \
    ro.aurora.version=$(AURORA_VERSION) \
    ro.aurora.display.version=$(AURORA_DISPLAY_VERSION) \
    ro.aurora.build.version=$(AURORA_RELEASE_VERSION) \
    ro.aurora.releasetype=$(AURORA_BUILDTYPE) \
    ro.aurora.device=$(UWU_BUILD) \
    ro.modversion=AuroraAOSP-$(AURORA_VERSION)

ifneq ($(strip $(AURORA_MAINTAINER)),)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.aurora.maintainer=$(strip $(AURORA_MAINTAINER))
endif
```

#### B. SELinux 策略：`source/vendor/uwu/sepolicy/private/`
1. **`property_contexts`（关键防炸）**：
   - 新增全部 8 个 `ro.aurora.*` + `ro.modversion` 为 `u:object_r:build_prop:s0 exact string`（核实过 `system/sepolicy` 与 `device/lineage/sepolicy` 均未声明 `ro.modversion`，不加会导致 SELinux 拒绝读取或策略检查报错）。
   - 保留原有 `ro.uwu.*` 上下文声明作为无害兼容（属性不再写入，但旧查询不会触发 denial）。
2. **`file_contexts`（与 Updater 锁步）**：
   - 新增 `/data/aurora_updates(/.*)?  u:object_r:ota_package_file:s0`，同时保留 `/data/uwuaosp_updates(/.*)?` 避免脏刷残留目录失去上下文。

#### C. 全量运行时消费者锁步更新（已核实全源码树共 5 处）
| 模块 | 文件与行号 | 原属性读取 | 改后读取链（优先 `aurora`，保底兼容） |
| --- | --- | --- | --- |
| Settings | `spa/about/AboutPhoneHeader.kt:869` | `ro.uwu.release` | `ro.aurora.release` → `ro.uwu.release` |
| Settings | `google/android/settings/update/MaintainerPreferenceController.kt:20` | `ro.uwu.maintainer` | `ro.aurora.maintainer` → `ro.uwu.maintainer` |
| Settings | `google/android/settings/update/SoftwareUpdatePageProvider.kt:118` | `ro.uwu.maintainer` | `ro.aurora.maintainer` → `ro.uwu.maintainer` |
| Launcher3 | `settings/LauncherSettingsScreen.kt:668` | `ro.uwu.release` | `ro.aurora.release` → `ro.uwu.release` |
| SystemUI | `clocks/UserProfileUtils.java:94` | `ro.evolution.device` | `ro.aurora.device` → `ro.evolution.device` |
| Updater | `org/evolution/updater/deviceinfo/DeviceInfoUtils.kt:15-64` | `ro.modversion` / `ro.uwu.release` / `ro.evolution.device` / `evolution.updater.*` | `ro.modversion` → `ro.aurora.release` → `ro.uwu.release` → `Build.DISPLAY`；`ro.aurora.device` → `ro.updater.next_device` → `ro.evolution.device` → `ro.uwu.device` → `Build.DEVICE`；支持 `aurora.updater.*`（回退 `evolution.updater.*`） |

---

## 四、用户可见 UI 文案全面品牌统一

### 4.1 Settings (`source/packages/apps/Settings/`)
- `res/values/uwu_strings.xml` & `res/values-zh-rCN/uwu_strings.xml`：
  - `uwu_settings_ext_title`：`"AuroraAOSP Plus"` / `"AuroraAOSP 扩展"`（或 `"AuroraAOSP Plus"`）
  - `uwu_settings_ext_summary`：`"AuroraAOSP features and tools"` / `"AuroraAOSP 功能与工具"`
  - `about_phone_rom_version_label`：`"AuroraAOSP version"` / `"AuroraAOSP 版本"`
- `tests/uitests/src/com/android/settings/ui/AboutPhoneSettingsTests.kt:53`：同步将断言从 `"uwuAOSP version"` 改为 `"AuroraAOSP version"`。

### 4.2 uwuSettingsExt (`source/packages/apps/uwuSettingsExt/`)
- `res/values/strings.xml` & `res/values-zh-rCN/strings.xml`：
  - `app_name`：`"AuroraAOSP Extensions"` / `"AuroraAOSP 扩展功能"`
  - `settings_ext_ai_core_title`：`"AuroraAI Core"`
  - `qs_style_title`：`"Aurora tile style"` / `"Aurora 磁贴样式"`
- `src/org/uwuaosp/settingsext/background/BackgroundManagementSettingsActivity.kt:286`：诊断日志头改为 `"[INFO] AuroraAOSP background management diagnostics"`。

### 4.3 Launcher3 (`source/packages/apps/Launcher3/`)
- `res/values/uwu_strings.xml` & `res/values-zh-rCN/uwu_strings.xml`：
  - `at_a_glance_provider_uwu_launcher` / `_summary`：`"AuroraLauncher"` / `"Use AuroraLauncher’s built-in information."` / `"使用 AuroraLauncher 内置的资讯。"`
  - `launcher_release_name` / `launcher_release_summary`：`"AuroraLauncher"` / `"AuroraLauncher %1$s"`

### 4.4 Updater (`source/packages/apps/Updater/`)
- `app/src/main/res/values/strings.xml`：
  - `download_path`：`/data/aurora_updates/`（与 `app/init.uwu-updater.rc`、`vendor/uwu/sepolicy/private/file_contexts` 三方锁步！）
  - `export_path`：`"AuroraAOSP updates/"`
  - `brand_name`：`"AuroraAOSP"`
  - `header_build_version` / `list_build_version` / `list_build_version_date`：将 `"Evolution X"` 替换为 `"AuroraAOSP"`（**批量同步更新全部 68 个 `res/values*/strings.xml` 语言文件**，避免中文等非英文环境残留 `"Evolution X"`）。
- `app/src/main/res/values/evolution_strings.xml`（及 `values-pt-rBR`）：将 `"Evolution X"` 替换为 `"AuroraAOSP"`。
- `app/src/main/java/org/evolution/updater/ui/EvolutionLogoGlow.kt`（及 `SystemUpdateScreen.kt`）：替换 EvoX 轮廓路径绘制为 **AuroraAOSP 极光发光艺术字**（与关于本机共用设计语言，避免系统更新页仍画出 Evolution X 图形）。

### 4.5 其他细节
- `source/frameworks/base/packages/SystemUI/`：`LyricResponseParser.java:270` HTTP User-Agent 改为 `"AuroraAOSP-SystemUI-Lyric/1.0"`。
- `source/uwu-sdk/uwuComponentGallery/res/values{,-zh-rCN}/strings.xml`：展示文案中的 `uwuAOSP` 替换为 `AuroraAOSP`。

---

## 五、关于本机（About Phone）UI 重绘方案

### 5.1 顶部品牌大卡片：EvolutionX → AuroraAOSP 极光卡片
- **现状**：`AboutPhoneHeader.kt:144-229` 调用 `AboutPhoneEvoLogo` 绘制 `R.array.evolution_logo_paths`（Evolution X 字样 + Vice City 紫粉橙配色）。
- **改动**：
  1. 新建 `AboutPhoneAuroraLogo.kt`（替换 `AboutPhoneEvoLogo` 的调用），采用 **AuroraAOSP 官方极光色谱**（参考 `AuroraAOSP-bootanim/gen.py`：翡翠绿 `#47FF8C` → 青碧 `#3DFFBD` → 天青 `#6BE5FF` → 紫罗兰 `#8C4DF2`）：
     - 顶部绘制简洁的极光弧光/星芒与 **AuroraAOSP** 渐变发光字标（Compose Text/Canvas + 动态扫光渐变 + 柔和外发光，严格遵循 `Settings.Global.ANIMATOR_DURATION_SCALE` 动画开关与无障碍 `contentDescription = "AuroraAOSP"`）。
     - 保留下方设备名 + 系统版本胶囊（从 `ro.aurora.release` 读取），点击仍直达 `android.settings.SYSTEM_UPDATE_SETTINGS`。
  2. 同步更新 `patches/uwu/evo-about-updater/`（或迁移至 `patches/uwu/aurora-branding/`）确保补丁重放一致。

### 5.2 全页背景：系统壁纸 + Blur 模糊 + 深浅色自适应叠层
- **现状**：
  - `AboutPhone.kt` 使用 `RegularScaffold` → `SettingsScaffold`，`containerColor = MaterialTheme.colorScheme.settingsBackground`（完全不透明），`CustomizedLargeTopAppBar` 也是不透明底色。
  - `AboutPhoneHeader.kt` 中各卡片均为不透明 `surfaceBright`。
  - 项目中**已完整保留** `source/packages/apps/Settings/src/com/android/settings/spa/about/AboutHeaderWallpaper.kt`（`rememberAboutHeaderWallpaper(context)`，已支持静态壁纸、Emoji 壁纸、动态壁纸截屏及 `ACTION_WALLPAPER_CHANGED` 实时刷新）。
- **改动设计**：
  1. 在 `AboutPhone.kt`（`AboutPhonePageProvider.Page`）中构建全屏分层容器 `Box(Modifier.fillMaxSize())`：
     - **底层（Wallpaper + Blur）**：复用 `rememberAboutHeaderWallpaper(context)`，通过 `AndroidView(ImageView, scaleType = CENTER_CROP)` 渲染系统壁纸，并应用 `RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)`（建议暗色模式 `24.dp`、浅色模式 `28.dp`，兼顾色彩氛围与高可读性；若壁纸为 `null` 则无缝回退至 `MaterialTheme.colorScheme.settingsBackground`）。
     - **中层（深浅色自适应主题蒙版）**：在模糊壁纸之上叠加一层与页面深浅色一致的半透明着色层：
       - **浅色模式**：`MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)`（底部略实、顶部略透的垂直柔和渐变，保证深色标题与图标清晰可读）。
       - **深色模式**：`MaterialTheme.colorScheme.surface.copy(alpha = 0.56f)`（保留壁纸暗部极光氛围，同时保证浅色文字高对比度）。
     - **顶层（透明 Scaffold + 滚动内容）**：
       - 使用 `Scaffold(containerColor = Color.Transparent, topBar = { LargeTopAppBar(..., colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))) })`，配合 `nestedScroll(scrollBehavior.nestedScrollConnection)` 与 `verticalScroll`，保持与系统设置一致的大标题折叠体验。
  2. 在 `AboutPhoneHeader.kt` 中将所有信息卡片（`HeaderCard`、`TopCards`、`VersionStrip`、`DetailsGrid`、`BuildNumberRow`、`MoreInfoRow`）改为**通透毛玻璃风半透明卡片**：
     - 浅色模式：`MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.74f)` + `1.dp` `outlineVariant.copy(alpha = 0.40f)` 细描边。
     - 深色模式：`MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.66f)` + `1.dp` `outlineVariant.copy(alpha = 0.35f)` 细描边。
     - 确保对比度符合 WCAG 可读标准，且滚动丝滑无掉帧。

---

## 六、LiveDisplay 彩蛋图片接入方案

- **彩蛋原图**：`/home/rong/.config/QQ/nt_qq_40341078805d09e1b45e69aba71be173/nt_data/Pic/2026-12/Ori/b93797dfa8b9f5045b5f14fc71e637d9.jpg`（783×783 JPEG，67 KB）。
- **接入方式（不破坏 AOSP 原生「颜色」页）**：
  1. 将彩蛋图片复制到受控补丁资源目录（`patches/uwu/aurora-branding/assets/livedisplay_easter_egg.jpg`）及源码树 `source/packages/apps/Settings/res/drawable-nodpi/livedisplay_easter_egg.jpg`（转换/校验为标准基线 JPEG，清除无关 EXIF 异常头）。
  2. 新增布局 `source/packages/apps/Settings/res/layout/color_mode_view4.xml`（与 `color_mode_view1~3.xml` 结构一致：`ImageView` `match_parent` × `@dimen/color_mode_preview_height`，`scaleType="centerCrop"`，`src="@drawable/livedisplay_easter_egg"`）。
  3. 修改 `source/packages/apps/Settings/src/com/android/settings/livedisplay/LiveDisplaySettings.java`：
     - `getViewPagerResource()` 增加 `R.layout.color_mode_view4`（共 4 张图，原 3 张标准校准图完整保留，第 4 张为彩蛋图）。
     - `addViewPager()` 将原先硬编码的 `new View[3]` 与 `mPageList.add(mViewPagerImages[0..2])` 改为按 `tmpviewPagerList.size()` 动态循环初始化，确保左右箭头与 4 个圆点指示器完全正常。
  4. AOSP `ColorModePreferenceFragment` 仍只引用 `color_mode_view1~3`，零副作用。

---

## 七、执行顺序与验证清单（2 小时后执行）

1. **执行前检查**：核对 `git status` 与并发修复的改动，确认无冲突后再落地，并将源码改动整理为可重放补丁（`patches/uwu/aurora-branding/`）。
2. **分批实施**：
   - Phase 1：Agent 认知与文档层（`AGENTS.md`、`README.md`、`docs/`、`.user_skills/`）。
   - Phase 2：构建系统、属性与 SELinux（`config.mk`、`aurora_cerro.mk`、`AndroidProducts.mk`、`version.mk`、`property_contexts`、`file_contexts`、`dumpvars.go`、`envsetup.sh`、`hmm`、`start-uwu-build.py`、`build-cerro.sh`）。
   - Phase 3：跨模块运行时消费者与 UI 文案（`Settings`、`Launcher3`、`SystemUI`、`uwuSettingsExt`、`Updater` 全 68 语言 + Logo + `/data/aurora_updates/`）。
   - Phase 4：关于本机 AuroraAOSP 顶部卡片 + 全页模糊壁纸深浅色背景 + LiveDisplay 彩蛋图片。
3. **编译与静态核验**：
   - 在独立后台 systemd 服务中执行 `aurora_cerro-cp2a-userdebug` 构建（`otapackage`），核查构建日志 Banner 显示 `AuroraAOSP`、无 SELinux `checkpolicy` / `property_contexts` 错误、输出 `aurora_cerro-ota.zip`。
   - 核验产物 `build.prop`：`ro.aurora.*` 与 `ro.modversion=AuroraAOSP-...` 存在；`ro.uwu.*` 不再出现；`ro.product.brand=nubia` / `ro.product.model=NX721J` 与 `PropImitationHooks` 完好无损。
4. **真机验收项（刷入后）**：
   - `adb shell getprop | grep -iE 'aurora|uwu|evolution|modversion'` 验证属性干净且符合预期。
   - 打开「设置 → 关于本机」：核对 AuroraAOSP 发光卡片、壁纸模糊背景在浅色/深色模式及静态/动态壁纸下的观感与可读性；点击卡片跳转系统更新正常。
   - 打开「设置 → 显示 → LiveDisplay」：滑动预览图确认 4 张图（含第 4 张彩蛋图）与圆点指示器、左右切换正常。
   - 检查「系统更新」、「AuroraAOSP 扩展」、「桌面设置」无残留 `uwuAOSP` / `Evolution X` 文案，且无 SELinux `avc: denied`。
