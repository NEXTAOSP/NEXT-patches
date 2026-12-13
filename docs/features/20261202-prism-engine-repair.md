# PrismEngine 可用性修复与覆盖补全

> 状态：源码修复完成；AuroraPrismStudio / uwuSettingsExt / Launcher3QuickStep / Settings 已构建通过；Studio 在测试机切换 Metro 通过，系统级与其余宿主待 ROM 真机复验
> 基线：uwuAOSP 17.0.182（Android 17）
> 相关：[PrismEngine 接入](20261129-prism-engine-integration.md)、[系统字体](20261129-prism-system-font.md)、[Phase 2 系统桥接规划](20261129-prism-phase2-system-bridge-plan.md)

## 1. 实际故障

在目标设备上启动 AuroraPrismStudio 后，切换内置主题、导入、混搭或导出都会提示：

```text
启用示范主题失败 · Serializer for class 'JsonObject' is not found.
```

失败发生在把当前 `PrismPack` 写回 `active.prism` 时，不是 Compose 渲染或主题包校验失败。根因是 AOSP `external/kotlinx.serialization` 的 Soong 模块：

- `source/external/kotlinx.serialization/Android.bp` 的 `kotlinx_serialization_json` **没有声明 `kotlin_plugins: ["kotlin-serialize-compiler-plugin"]`**，只有测试模块声明了。
- 因此库内的 `kotlinx.serialization.json.JsonObject` 没有生成 `serializer()` 伴生入口；`PackIo.writeZip()` 的 `PackJson.encodeToString(value)`（`value` 为 `JsonObject`）在运行期查不到序列化器。
- 结果所有“发布主题”的路径都会在写入 ZIP 时失败，Studio 看起来能打开，但无法应用任何主题。

修复不依赖修改全系统的序列化库：`PackIo.writeZip()` 对 JSON 文档改用 `JsonObject.toString()` 写回。JSON 对象本身已通过 `BoundedJsonStructure` 与 `PackJson.parseToJsonElement` 解析，导出内容等价，且不再依赖未生成的库序列化器。`PackManifest`、`EditorProperty` 等本模块 `@Serializable` 类型仍走编译期生成的序列化器。

## 2. 发布与读取链路加固

- `PrismThemePublication.read()` 增加按 `size + last_modified` 的进程内缓存。Settings、uwuSettingsExt、Launcher3 等宿主每次组合都会读取活动主题；原实现每次 `PackIo.import()` 都会把最多 32 MiB 的包重新解压到缓存目录。缓存使切换界面不再重复解析，主题变化仍由 `notifyChange` 触发重新读取。
- `ActiveThemeProvider.query()` 暴露 `size` 与 `last_modified` 两列，作为缓存失效依据；只读 `openFile` 的授权逻辑保持不变，并补齐 Settings、SystemUI、uwuSettingsExt、uwuPrism 到系统宿主白名单。
- `read()` 对 `SecurityException`、`FileNotFoundException`、损坏包和 ZIP 解析异常统一返回带 `diagnostic` 的空快照，宿主回退 MD3E，不会因主题损坏导致 Settings 首页崩溃。
- `PrismSystemBridge` 的 `/data/system/prism` 暂存失败不再静默：`BridgeApplyReport` 增加 `systemStaging`，Studio 会把具体警告显示在“最近操作”中。应用私有目录回退意味着系统进程读不到资源，必须让用户看见，而不是假装成功。
- 新增 `patches/uwu/prism-staging`：`init.uwu-system_ext.rc` 在 `post-fs-data` 创建 `/data/system/prism`（0777 system:system），并 `restorecon_recursive`；`prism_staging.te` 只允许 `init` 创建/重新标记，读写仍由既有 `prism_theme_data_file` 规则限制。这样 Studio 以 `priv_app` 身份也能完成系统级暂存，不再只能落到应用私有目录。
- 系统壁纸在首次覆盖前备份到 Studio 私有目录，`restoreDefaults()` 恢复桌面与锁屏壁纸后删除备份；原实现只能恢复字体与声音，壁纸无法撤回。
- UI 音效映射目前只有协议与暂存，没有 `SoundEffectsHelper` 消费者；桥接会明确提示，不再把“写了 effects.json”当作已生效。


## 2.1 R8 删除 Compose 接口桥

主题发布修复后，切换到 Metro 会触发新的运行时错误：

```text
java.lang.AbstractMethodError: abstract method
"void org.prismengine.core.PrismArchetype.Render(...)" on receiver
java.lang.Class<org.prismengine.runtime.ProgrammableArchetype>
```

`ProgrammableArchetype` 的 Kotlin 源码和 `aurora_prism_runtime.jar` 中都有 `Render`，但 `AuroraPrismStudio` 的 R8 产物只剩构造器和 `getRecipe`。R8 把通过 `PrismArchetype` 接口调用的 `@Composable Render` 桥删除/内联，却没有同步改写 `PrismHost` 的接口调用，导致 `AbstractMethodError`。

处理：为 Studio、Settings、Launcher3、uwuSettingsExt 的 R8 规则加入 `org.prismengine.**` 的 keep（类、接口与成员）。否则这些应用在启用主题后首次渲染 Prism 语义宿主时会崩溃。补丁系列为 `patches/uwu/prism-r8-keep`。

## 3. 宿主覆盖补全

本次补齐此前“补丁已生成但未应用”的接入：

- `uwuSettingsExt` 的“界面设置”页由 Prism 语义宿主渲染，统一 QS 形状、系统字体入口和默认/PUI 图标样式。
- Launcher3 搜索栏设置页由 Prism 语义宿主渲染，保留开关、搜索源、外观调节与重置。
- `uwuSettingsExt` 首页新增“Prism Studio”入口，主题、布局与系统外观有明确入口；此前只能从桌面图标进入。
- Settings 首页、所有使用 `uwuCompose` 的 Compose 页面继续通过 `SettingsTheme` 读取活动主题的颜色、字体和圆角。

## 4. 重放

```bash
python3 scripts/prepare-uwu-prism-engine.py
bash scripts/apply-uwu-prism-all.sh
```

或逐项：

```bash
python3 scripts/apply-uwu-prism-interface.py apply
python3 scripts/apply-uwu-prism-launcher.py apply
python3 scripts/apply-uwu-prism-extra.py apply
```

构建目标：`AuroraPrismStudio`、`aurora_prism_runtime`、`uwuSettingsExt`、`Launcher3QuickStep`、`Settings`。

2026-12-02 构建结果：上述四个应用目标全部 `build completed successfully`；`uwuSettingsExt` 约 9 分钟，`Launcher3QuickStep`/`Settings` 约 13 分 16 秒。

2026-12-02 设备验证：测试机安装新 Studio，切换 Metro 后进入 Panorama 主题、无 `AbstractMethodError`；桥接正确提示 `/data/system/prism` 需要 init/系统 UID（该测试机未安装 Aurora init 规则）。

## 5. 验收

- 启动 Studio → 切换 Metro → 返回“主题”页，“最近操作”应显示已启用，不再出现序列化器错误。
- 导入有效 `.prism` / `.mtz`、单项混搭、导出、恢复 MD3E；损坏包应保留旧主题并在诊断中说明。
- Settings 首页在活动主题下使用 Prism 语义布局；恢复默认后回到原生首页。
- 检查 `/data/system/prism` 是否可写：若显示回退警告，说明当前构建还缺少系统 UID/init 目录权限，不能宣称系统级图标/QS/UDFPS 已生效。
- 真机待验收项：跨进程主题刷新、字体/壁纸/铃声恢复、Settings/Launcher/uwuSettingsExt 三宿主双主题。

## 6. 未完成边界

`system.icons.v1`、`system.qs_header.v1`、`system.udfps.v1`、`system.haptics.v1` 与系统 UI 音效原先只有协议与暂存层，AOSP/SystemUI 侧没有消费端。2026-12-03 已补齐（`PrismIconRegistry` + `ResourcesImpl`、`PrismAudioEffects` + `SoundEffectsHelper`、`PrismSystemTheme`/`PrismQsHeader`/`PrismHaptics`/`PrismUdfpsIcon`），详见 [20261203-prism-system-channels.md](20261203-prism-system-channels.md)。

当前只到“编译通过”这一层，真机验收仍缺（本轮 cerro 不可用）。`launcher_map.json`（Launcher 图标）与 UDFPS `animationFrames`（多帧动画）已在同日补齐，系统 UI 音效也支持 `THEME_CHANGED` 运行时热重载，不再需要重启 SystemUI/audioserver。仍未消费的字段只剩 `haptics.json` 的 `ringtoneWaveform`/`notificationWaveform`；另有一处结构性疑点：`udfps_keyguard_view.xml` 在本树没有 include 引用，UDFPS 动画帧是否会被真正绘制要等真机确认。
