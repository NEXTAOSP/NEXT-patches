# 原版 PenguinOS 锁屏编辑页面与相关功能完整移植设计文档

> 日期：2026-12-07  
> 上游基线：`Project-PenguinOS/packages_apps_ThemePicker@be00ad3b`、`Project-PenguinOS/packages_apps_WallpaperPicker2@faf9e243`、`Project-PenguinOS/frameworks_base`（`celerity` 分支）  
> 目标设备：`cerro`（`uwu_cerro-cp2a-userdebug`，Android 17 / SDK 37）  
> 范围说明：完整按原版 PenguinOS 架构重新移植 iOS 风格锁屏画廊与锁屏自定义编辑器（`LockScreenGalleryActivity`）及相关全部功能（壁纸画廊、实时解锁特效、景深主体抠图、94 款自定义时钟 + SystemUI 原生时钟预览与微调、渐变/配色/边距/大小/不透明度、锁屏左右快捷方式、主屏搭配样式、动态天气/天文/Emoji/万花筒/照片轮播壁纸、锁屏长按直达与无缝过渡动画），**暂不接入 Prism 引擎**。

---

## 一、现状审计与根因

1. **此前的偏差**：
   - 本地 `reference/upstreams/penguin/` 此前仅检出了 `settings`、`frameworks-base`、`systemui`、`laboratory` 等仓库，未检出 `packages_apps_ThemePicker` 与 `packages_apps_WallpaperPicker2`。
   - 此前在 `uwuSettingsExt` 中基于 Prism 语义原语自建的 `LockscreenEditorActivity` 仅包含参数列表，并非原版 PenguinOS 的 iOS 风格全屏交互式锁屏画廊与所见即所得（WYSIWYG）锁屏编辑器。
2. **已核实的真实上游架构**：
   - 原版 PenguinOS 的锁屏编辑页面完整实现于 **`packages/apps/ThemePicker`**（包名 `com.android.wallpaper`，产物 `system_ext/priv-app/ThemePicker/ThemePicker.apk`）与 **`packages/apps/WallpaperPicker2`** 中，并通过 **`frameworks/base/packages/SystemUI`** 与 **`uwuSettingsExt`** 完成跨模块闭环。
   - 核实 `vendor/uwu/config/common.mk:44` 已将 `ThemePicker` 编入 `PRODUCT_PACKAGES`，且 `vendor/pixel/themepicker` 不覆盖 `com.android.wallpaper`（仅提供 Pixel 壁纸资源包与叠加层，且 `SettingsOverlayThemePicker` 指向 `com.android.wallpaper`）。

---

## 二、完整跨模块依赖与调用链

### 2.1 模块一：`packages/apps/ThemePicker`（锁屏画廊与编辑器核心）
- **新增核心包 `src/com/android/customization/gallery/`（17 个文件）**：
  - `ui/LockScreenGalleryActivity.kt`：主入口 Activity（`action = com.android.wallpaper.action.LOCK_SCREENS`，支持 `gallery` / `clock` / `lock_only` / `over_lock_screen` extras，无启动白屏 `LockScreenGalleryTheme`）。
  - `ui/SwitcherScreen.kt`：iOS 风格多套锁屏卡片横向切换、居中缩放、新增/删除/切换、长按/点按“自定义”。
  - `ui/CustomiseScreen.kt`：所见即所得全屏锁屏编辑界面：
    - 顶部时钟区域点击：选择 SystemUI 原生时钟样式（`SystemClocks`）或全部 94 款自定义时钟（`CustomClocks`），支持字体/粗细/圆角/大小/不透明度/上下左右边距/单色/强调色/双色渐变（起止色、锚点、范围）/专辑封面取色/AOD 动画/充电弹性/时钟天气。
    - 底部左右快捷方式（`KeyguardQuickAffordancePicker`）点选编辑与实时预览。
    - 壁纸滤镜（自然/黑白/双色调/色彩渲染）、景深效果开关（`depth_wallpaper_enabled`）、10 种解锁特效（无/氛围/反氛围/玻璃/反玻璃/磨砂/反磨砂/色块填充/反色块填充/半调/反半调）、主屏联动样式（保持当前/配对/独立照片/模糊/纯色/渐变）。
  - `ui/GalleryScreen.kt`、`ui/EffectPreview.kt`、`ui/GalleryComponents.kt`：壁纸集合选择页（照片、照片轮播、精选内置壁纸 `gallery_paper_0..6.webp`、天气、天文、Emoji、颜色、万花筒、动态壁纸）。
  - `CustomClocks.kt`：加载 94 套时钟名称与布局 ID 并直接以 `com.android.systemui` 的真实视图/资源绘制预览，应用时写入 `Settings.Secure` (`lock_screen_custom_clock_*`) 与 `Settings.System` (`ls_clock_hide`)，切换默认/自定义时钟时广播 `com.android.systemui.action.RESTART_FOR_CLOCK_STYLE`。
    - **AuroraAOSP 适配**：原版从 `com.android.settings` 反射读取 `ClockUtils`，在 AuroraAOSP 中 `ClockUtils` 位于 `org.uwuaosp.settingsext.lockscreen.ClockUtils`，因此改为优先从 `org.uwuaosp.settingsext` 加载（失败时回退 `com.android.settings`），并继续从 `com.android.systemui` inflate 真实布局与调用 `TallStackClock.fit(...)`。
  - `SystemClocks.kt`：缓存与按色阶着色 SystemUI 原生时钟缩略图。
  - `GalleryApplier.kt`：负责应用锁屏/主屏静态壁纸、实时特效壁纸（`GalleryEffectService`）、动态画廊壁纸（`GalleryWallpaperService`），并在开启景深时拉起主体抠图服务。
    - **AuroraAOSP 适配**：原版 `ACTION_EXTRACT_DEPTH` 指定 `.setPackage("com.android.settings")`，在 AuroraAOSP 中主体抠图服务位于 `org.uwuaosp.settingsext`（`WallpaperSubjectExtractorService`），因此改为 `.setPackage("org.uwuaosp.settingsext")`。
  - `GalleryEffectService.kt` & `GalleryEffects.kt` + 9 个 GLSL 着色器（`res/raw/gallery_fx_*.glsl`）：OpenGL ES 3.0 锁屏→桌面解锁过渡特效动态壁纸服务，支持读取景深主体图避免特效覆盖人物主体。
  - `GalleryWallpaperService.kt`、`GalleryRenderer.kt`、`GalleryPlanets.kt`、`GalleryWeather.kt`、`GalleryWallpaper.kt`、`GalleryStore.kt`：支持天气（查询 `content://org.omnirom.omnijaws.provider/weather`）、天文（地球/月球/太阳系/火星，`gallery_earth_land.png`）、照片轮播、Emoji、万花筒、颜色渐变动态壁纸引擎及本地持久化存储。
- **非 gallery 协同改动**：
  - `Android.bp`：增加 `androidx.compose.material_material-icons-extended`、安装 `default-permissions_com.android.wallpaper`、覆盖 `WallpaperCropper`。
  - `AndroidManifest.xml`：声明 `READ_EXTERNAL_STORAGE`、`WRITE_SETTINGS`、`org.omnirom.omnijaws.READ_WEATHER` 权限，注册 `LockScreenGalleryActivity`、`GalleryEffectService`、`GalleryWallpaperService`。
  - `default-permissions_com.android.wallpaper.xml`：默认授予 `com.android.wallpaper` `READ_EXTERNAL_STORAGE`（用于读取景深主体图）。
  - `ThemePickerCustomizationOptionBinder.kt`：壁纸与样式首页点击“时钟”直接打开 `LockScreenGalleryActivity`（`EXTRA_CLOCK = true`）。
  - `ClockFloatingSheetBinder.kt` / `ClockPickerViewModel.kt` / `floating_sheet_clock_style_content.xml` / `styles.xml` / `res_override/values/override.xml`：同步上游圆角/锐角按钮、SettingsLib 文本样式、无白屏主题 `LockScreenGalleryTheme` 与图标预览包名修复。
- **品牌与本地化合规**：
  - `res/values/gallery_strings.xml` 中 `gallery_penguinos` 文案改为 `AuroraAOSP`（不对外泄露第三方 ROM 品牌）；
  - 新增完整简体中文翻译 `res/values-zh-rCN/gallery_strings.xml`。

### 2.2 模块二：`packages/apps/WallpaperPicker2`
- `CustomizationPickerFragment.kt` + `PendingWallpaperDestination.kt` + `WallpaperPreviewViewModel.kt`：
  - 在“壁纸与样式”点击壁纸列表时弹出目标选择对话框（锁屏 / 主屏 / 主屏和锁屏）：选择“锁屏”直接打开 `LockScreenGalleryActivity`（`EXTRA_LOCK_ONLY = true`），选择“主屏”或“两者”保留原壁纸列表并在应用页默认勾选对应屏幕。
- `WallpaperClientImpl.kt`：安全检查 recents provider 权限，防止无权限时抛异常崩溃。
- `AppResourceWallpaperInfo.java` / `LegacyPartnerWallpaperInfo.java` / `PartnerWallpaperInfo.java` / `DefaultCategoryProvider.java`：移除低清 `_small` 缩略图与占位分类。
- 新增中英文文案 `res/values/aurora_strings.xml` 与 `res/values-zh-rCN/aurora_strings.xml`。

### 2.3 模块三：`frameworks/base/packages/SystemUI`
- `LockScreenClockRestartReceiver.java` + `AndroidManifest.xml`：接收 `com.android.systemui.action.RESTART_FOR_CLOCK_STYLE` 广播重启 SystemUI（用于默认时钟与自定义时钟模式切换）。
- `WallpaperPickerIntentUtils.kt`：当 `launchSource == LAUNCH_SOURCE_KEYGUARD` 且 `com.android.wallpaper.action.LOCK_SCREENS` 可解析时返回锁屏画廊 Intent，新增 `isLockScreenGallery()` 与 `EXTRA_OVER_LOCK_SCREEN`。
- `KeyguardSettingsViewBinder.kt`：锁屏长按进入自定义时，若设备已解锁（`isKeyguardLocked && !isDeviceLocked`）则带 `EXTRA_OVER_LOCK_SCREEN = true` 直接在锁屏之上无缝拉起 `LockScreenGalleryActivity`；否则先提示解锁再拉起。
- `WindowManagerOcclusionManager.kt`：识别 `com.android.customization.gallery.ui.LockScreenGalleryActivity` 为自绘过渡（`animatesItself()`），跳过系统默认 occlude/unocclude 动画避免与画廊从锁屏放大/缩回动画打架。

### 2.4 模块四：`packages/apps/uwuSettingsExt`
- `AndroidManifest.xml`：将 `.depthwallpaper.WallpaperSubjectExtractorService` 设为 `android:exported="true"` 并注册 `com.android.settings.action.EXTRACT_DEPTH_SUBJECT_NOW` intent-filter，使 `ThemePicker` 开启景深效果时可直接触发实时人像分割抠图。
- `AuroraSettingsActivity.kt`：将“锁屏编辑”入口更新为优先拉起原版 `com.android.wallpaper.action.LOCK_SCREENS`（`LockScreenGalleryActivity`），保留原有 Activity 仅作兜底。

---

## 三、验证计划

1. 后台编译 `ThemePicker`、`SystemUI`、`uwuSettingsExt`（限制并发与内存，检查 `EXIT=0`）。
2. 静态核查产物：
   - `ThemePicker.apk` 内包含 `LockScreenGalleryActivity`、`CustomClocks`、`GalleryEffectService`、`GalleryWallpaperService`、9 个 `gallery_fx_*.glsl` 着色器、7 张 `gallery_paper_*.webp`、`gallery_earth_land.png` 及中英文资源，且 `system_ext/etc/default-permissions/default-permissions_com.android.wallpaper.xml` 存在；
   - `SystemUI.apk` 内包含 `LockScreenClockRestartReceiver`、`WallpaperPickerIntentUtils`、`WindowManagerOcclusionManager` 改动；
   - `uwuSettingsExt.apk` 清单中 `WallpaperSubjectExtractorService` 已导出并包含 `EXTRACT_DEPTH_SUBJECT_NOW` action。
3. 真机验证项（`cerro` / `320243913409`，2026-12-07 实测通过）：
   - **组件与权限**：清理脏刷残留的 `/data/system/package_cache/` 并重启后，`com.android.wallpaper.action.LOCK_SCREENS` → `LockScreenGalleryActivity`、`RESTART_FOR_CLOCK_STYLE` → `LockScreenClockRestartReceiver`、`EXTRACT_DEPTH_SUBJECT_NOW` → `WallpaperSubjectExtractorService`、`GalleryEffectService`、`GalleryWallpaperService` 全部解析正常；`WRITE_SETTINGS`、`WRITE_SECURE_SETTINGS`、`CUSTOMIZE_SYSTEM_UI`、`BIND_WALLPAPER`、`org.omnirom.omnijaws.READ_WEATHER` 均已授予，零 SELinux `avc: denied`。
   - **修复实测缺陷（94 款自定义时钟 R8 反射失败）**：初测发现 `CustomClocks.load()` 反射 `uwuSettingsExt.ClockUtils.INSTANCE` 因 R8 混淆抛 `NoSuchFieldException: INSTANCE`。已改为将 94 款时钟布局名与显示名直接内联至 `CustomClocks.kt` 并直接从 `com.android.systemui` 解析真实布局（零跨包反射、免受 R8 影响），重编 `ThemePicker`（`exit_code: 0`）并安装复验通过。
   - **实机界面与功能验收**：
     - 锁屏画廊主切换页（`SwitcherScreen`）：当前壁纸、实时日期时间、主屏缩略图、“自定义”与“+”按钮渲染正常，无崩溃；
     - 自定义编辑页（`CustomiseScreen`）：照片滤镜（自然/黑白/双色调/色彩滤镜，实测双色调即时生效）、景深效果开关、解锁特效栏、时钟面板、快捷方式入口均正常；
     - 时钟面板（`ClockSheet`）：SystemUI 原生表盘（如“镂板体数字”“数字和天气”“粗体模拟指针”“默认数字”）与 94 款自定义时钟（如 `Stylish Clock 3/4/5` 等）均成功实时绘制缩略图并可即时切换大图预览，颜色模式（自定义/强调色/渐变）与微调项完整展示；
     - 壁纸画廊（`GalleryScreen`）：照片、照片随机显示、表情符号、颜色、精选合集、`AuroraAOSP` 品牌合集正常渲染，无第三方品牌泄露。
   - **说明**：在真机上本次通过 `adb install -r -d` 安装了修复后的 `ThemePicker.apk`，后续完整刷机包将自动包含本次 `CustomClocks.kt` 修复；此外脏刷环境下 `READ_EXTERNAL_STORAGE` 需在首次使用景深特效时由系统授权或新刷生效（`default-permissions_com.android.wallpaper.xml` 仅在首次初始化用户时自动授予）。
