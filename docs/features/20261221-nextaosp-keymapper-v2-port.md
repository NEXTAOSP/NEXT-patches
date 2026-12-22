# NEXTAOSP (VoltageOS 17) 完整移植 KeyMapper v2 系统级按键映射与实体键反馈

- **日期**：2026-12-21
- **目标基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，`NEXTAOSP` `17` 分支）
- **状态**：设计确认，准备移植与编译验证

---

## 1. 上游来源与依赖核查

1. **上游源码基线**：
   - `AuroraAOSP/platform_frameworks_base` (`feat/aurora-keymapper-v2` @ `5ed8faf4`)
   - `AuroraAOSP/platform_packages_apps_Settings` (`feat/aurora-keymapper-v2` @ `6e338c4a`)
   - 本地基础钩子与接线补丁：`patches/uwu/keymapper/frameworks-base-keymapper.patch`、`0001-frameworks_base-keymapper-v2-wiring.patch`、`0002-Settings-keymapper-v2-wiring.patch`
2. **依赖与冲突排查**：
   - **SettingsProvider 校验器**：`Settings.java` 与 `SecureSettingsValidators.java` 需注册 `aurora_keymap`（`ANY_STRING_VALIDATOR`）和 `aurora_keymap_recording`（`BOOLEAN_VALIDATOR`），避免跨区/备份或系统写入被拒。
   - **系统入口去耦合**：原 `0002-Settings-keymapper-v2-wiring.patch` 在 `system_dashboard_fragment.xml` 顺带挂了一个指向 `org.uwuaosp.settingsext.attestation.AuroraSpoofHubActivity` 的 `aurora_spoof_hub_settings`；VoltageOS 17 / NEXTAOSP 已将伪装与环境隐藏统一到 `Powerhub`，不存在 `uwuSettingsExt`，移植时只保留 `aurora_keymapper_settings` 入口，避免点击崩溃。
   - **视觉反馈卡死修复**：合入 [20261213-keymapper-fix-statusbar-padding-batterybar-cutout-dynamicbar-prism.md](20261213-keymapper-fix-statusbar-padding-batterybar-cutout-dynamicbar-prism.md) 第 2.1 节根因修复：
     - `AuroraKeyFeedbackOverlay.kt` 增加 `isKeyHeld` 状态、具名 `autoReleaseRunnable`（`releaseOut` + `autoHideRunnable`）与 `MAX_HOLD_SAFETY_MS = 3500L` 兜底释放，解决短按/双击/丢 `"up"` 事件后边缘形变/液态玻璃永久卡在屏幕上的问题。
     - `AuroraKeyMapper.java` 在切键取消状态或收到 `event.isCanceled()` 时补发 `"up"` 反馈。

---

## 2. 跨模块移植清单

### 2.1 `frameworks/base`
- **System Server 拦截**：
  - `services/core/java/com/android/server/policy/AuroraKeyMapper.java`（v2：短/长/双/三击、连发、组合键 `chord`/`sequence`、亮息屏/媒体/通话/前台应用条件、宏动作链、实时录键广播 `org.auroraaosp.action.KEY_RECORDED`）
  - `services/core/java/com/android/server/policy/PhoneWindowManager.java`（初始化 `mAuroraKeyMapper` 并在 `interceptKeyBeforeQueueing` 拦截）
- **Settings 契约**：
  - `core/java/android/provider/Settings.java`：`AURORA_KEYMAP`、`AURORA_KEYMAP_RECORDING`
  - `packages/SettingsProvider/src/android/provider/settings/validators/SecureSettingsValidators.java`
- **SystemUI 边缘反馈与动作执行**：
  - `packages/SystemUI/src/com/android/systemui/aurora/keymapper/`：
    - `AuroraKeyFeedbackConfig.kt`
    - `AuroraKeyFeedbackOverlay.kt`（含卡死修复、真实 `SurfaceControl` `SAMPLE_BEHIND` 折射 + Canvas 回退）
    - `AuroraKeyHaptics.kt`
    - `AuroraKeyActionExecutor.kt`
    - `AuroraKeyFeedbackStartable.kt`
  - `packages/SystemUI/src/com/android/systemui/dagger/SystemUICoreStartableModule.kt`：绑定 `AuroraKeyFeedbackStartable`

### 2.2 `packages/apps/Settings`
- **Kotlin 页面与编解码**：
  - `src/com/android/settings/aurora/keymapper/AuroraKeyMapperConfig.kt`
  - `src/com/android/settings/aurora/keymapper/AuroraKeyMapperSettings.kt`
  - `src/com/android/settings/aurora/keymapper/AuroraKeyRuleEditorFragment.kt`
  - `src/com/android/settings/aurora/keymapper/AuroraKeyFeedbackLabFragment.kt`
  - `src/com/android/settings/aurora/keymapper/AuroraAlertSliderTileService.kt`（三态软件警报滑块 QS 磁贴）
- **资源与清单接线**：
  - `res/drawable/ic_aurora_keymapper.xml`、`res/drawable/ic_aurora_alert_slider.xml`
  - `res/values/aurora_keymapper_strings.xml`、`res/values-zh-rCN/aurora_keymapper_strings.xml`
  - `res/xml/aurora_keymapper_settings.xml`、`res/xml/system_dashboard_fragment.xml`
  - `AndroidManifest.xml`（注册 `AuroraAlertSliderTileService`）
  - `src/com/android/settings/core/gateway/SettingsGateway.java`（注册 3 个 Fragment）

---

## 3. 补丁与构建接入

- 导出独立可重放补丁到 `patches/nextaosp/keymapper/`：
  - `0001-frameworks-base-keymapper-v2.patch`
  - `0002-packages-apps-Settings-keymapper-v2.patch`
- 将两个补丁登记到 `scripts/build-nextaosp.sh` 的 `SERIES` 中（并确保与现有 `env-hide`、`keybox`、`waffle`、`voltage17` 补丁无冲突）。

## 4. 验证计划

1. 增量编译 `voltage_waffle-cp2a-user` 全量 OTA（`-j12`、无限制 swap、Voltage Recovery），确认 `services`、`framework-minus-apex`、`SystemUI`、`Settings` 全数零报错通过。
2. 产物核验：`services.jar` 包含 `AuroraKeyMapper`，`SystemUI.apk` 包含 `AuroraKeyFeedbackStartable`，`Settings.apk` 包含 `AuroraKeyMapperSettings` 与 `AuroraAlertSliderTileService`。
