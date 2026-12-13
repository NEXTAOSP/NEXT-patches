# PrismEngine AOSP / uwuAOSP 系统集成指南

> **许可**：全仓纯 **Apache-2.0**（含 `:prism-core`、`:prism-runtime`、`:prism-studio`），可直接进入 `external/prism-engine/` 或 `packages/modules/PrismEngine/`，无任何 GPL 传染风险。
> **核心规范**：`docs/prism-engine-architecture.md` · `docs/prism-pack-v1.md`

---

## 1. 仓库引入与「一处更新、全系统生效」共享引擎架构

为避免每个系统应用静态打包一份引擎副本导致后续无法统一升级，AOSP 集成采用 **「薄静态契约 + 动态共享主引擎」** 双层架构：

1. 将本仓核心目录放入 AOSP 树 `external/prism-engine/`。
2. 参考 [aosp/Android.bp](../aosp/Android.bp) 与 [aosp/org.prismengine.engine.xml](../aosp/org.prismengine.engine.xml)：
   - `prism-core`：极轻量的薄静态契约与零捕获 MD3E 兜底基线（静态链接进各应用）。
   - `org.prismengine.engine`：**全系统唯一动态共享库**，安装至 `/system_ext/framework/org.prismengine.engine.jar` 并注册权限 XML。所有接入 PrismEngine 的系统应用与第三方应用通过 `<uses-library>` 在运行时动态加载该共享库中的 `RuntimeEngineProvider`（`META-INF/services/org.prismengine.core.PrismEngineProvider`）。
   - **升级效果**：将来无论通过 OTA、APEX 还是替换 `/system_ext/framework/org.prismengine.engine.jar` 更新主 Prism 引擎，**全系统所有支持 PrismEngine 的应用重启进程后立刻统一切换到最新引擎，无需重新编译任何应用 APK**；若遇到 ABI 不匹配（`PRISM_ENGINE_ABI_VERSION`）或异常，自动安全回退至应用内置的 MD3E 基线。
3. 在产品 Makefile（如 `device.mk` 或 `common.mk`）中添加：
   ```makefile
   PRODUCT_PACKAGES += \
       org.prismengine.engine \
       PrismStudio
   ```
4. 配置 SELinux（参考 [aosp/sepolicy/prism_theme.te](../aosp/sepolicy/prism_theme.te)）：创建 `/data/system/prism` 目录并赋予 `prism_theme_data_file` 标签——仅特权主题服务/Studio 拥有写权限，SystemUI / Settings / Launcher 及第三方应用仅具备只读访问权限。

---

## 2. 系统应用 3 步接入范式

任何基于 Jetpack Compose 的 AOSP 系统应用（Settings 子页、SystemUI 面板、Launcher 设置、Dialer 等）只需 3 步即可接入共享主引擎并获得跨拓扑主题变形能力：

### 第 1 步：在 `Android.bp` 静态链接薄契约、动态引用共享主引擎
```bp
static_libs: [
    "prism-core",
],
libs: [
    "org.prismengine.engine",
],
```
并在 `AndroidManifest.xml` 的 `<application>` 节点下声明：
```xml
<uses-library
    android:name="org.prismengine.engine"
    android:required="false" />
```
（设 `required="false"` 可确保即便在不含主引擎的普通 Android 设备上也能正常安装并优雅运行内置 MD3E 基线。）

### 第 2 步：在宿主生命周期接入共享引擎 SPI（或 `SystemThemeObserver`）
- **推荐（全系统统一升级）**：宿主通过 `PrismEngineLoader.loadSafely(File("/data/system/prism/active.prism"))` 经 `ServiceLoader` 自动加载系统共享主引擎 `org.prismengine.engine`，仅依赖 `:prism-core` ABI；
- **系统订阅与防崩看门狗**：当进程可访问 `org.prismengine.engine` 共享库时，直接挂载 `SystemThemeObserver`（内置 `SafeBootGuard` 连续崩溃 2 次自动熔断 + 监听 `/data/system/prism/active.prism` 原子替换与 `org.prismengine.action.THEME_CHANGED` 广播）：
```kotlin
val themeObserver = remember { SystemThemeObserver(context.applicationContext) }
DisposableEffect(themeObserver) {
    onDispose { themeObserver.close() }
}
val snapshot by themeObserver.snapshot.collectAsStateWithLifecycle()
val archetype = remember(snapshot.pack, context.packageName) { snapshot.archetype(context.packageName) }

// 首帧成功绘制后清除崩溃计数，防止异常主题导致系统进程循环崩溃
LaunchedEffect(archetype) {
    themeObserver.markFirstFrameStable()
}
```

### 第 3 步：用无头语义原语替代硬编码容器
将业务状态映射为 `PrismShell` / `PrismSection` / `PrismCollection` / `PrismNode`（`Toggle` / `Action` / `Slider` / `Choice` / `Metric`）与 `PrismOverlay`，交给 `PrismHost(shell, archetype = archetype)` 渲染：
- **严禁在宿主代码中写 `if (themeId == ...)` 分支**；
- 为支持动态磁贴的主题提供可选 `LiveTileMeta(preferredSpan, metric)`，MD3E 主题会自动将其优雅渲染为次级状态文本，MetroUI 主题则会渲染为上下翻面的动态磁贴；
- 如需系统级紧急救援，写入 `/data/system/prism/safe_mode.flag` 或触发连续崩溃熔断（`SafeBootGuard`），所有系统应用立即零风险回退至内置零捕获 `BaselineMd3eArchetype`。

---

## 3. 系统级性能与无障碍红线

- **零捕获默认基线**：`prism-core` 不含任何 `RenderEffect` / `layerBackdrop` / 离屏模糊捕获，默认 MD3E 与纯几何主题（如 Win10 Mobile）在 120Hz 高刷机上滚动 Jank 应保持 **< 3%，P95 < 12ms**。
- **跨进程热更新**：主题服务通过原子替换 `/data/system/prism/active.prism` 并发送 `org.prismengine.action.THEME_CHANGED` 广播，所有订阅中的系统应用无需重启进程即可完成整壳拓扑切换。
