# 竖拉 QS / 渐变色 / 隐藏列表 / KSU 设置 / 关于本机

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-10-03 |
| 开关 | `AURORA_QS_STYLE`、`AURORA_PERSONALIZATIONS`、`AURORA_BKA_HIDE`、`AURORA_KSU_GRANT`、`AURORA_PRIVEXEC`、`AURORA_SYSTEM` |
| 上游基线 | VoltageOS 17 |

## 1. 用户能看到什么

- Plus → 快速设置：`qs_quick_pulldown`（关 / 右边 QS / 左边 QS / 整栏 QS）。澎湃样式预设会写成 **右边 QS、左边通知**（值 `1`）。
- 渐变色子页：磁贴 / 亮度 / 音量 / 锁屏时钟开关 + 主题色/自定义 + 起止取色。
- 隐私保护：隐藏开发者状态 / 隐藏应用列表是可勾选应用列表（不再只有标题）。
- KernelSU 系统晚加载页：打开不再因 `SystemProperties.set` 崩溃。
- 内置授权器：去掉「打开应用时暂停」。
- 关于本机：顶部 ROM 卡片 + 电池/芯片/分辨率/存储（uwu/Rising 式信息卡，不是 Voltage 光 logo）。

## 2. 为什么做成补丁

Voltage SystemUI 原先不读 `Settings.System.STATUS_BAR_QUICK_QS_PULLDOWN`。隐藏列表 Fragment 未进 `SettingsGateway`，SubSettings 校验失败后只剩标题。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| QS 下拉 | `vendor/auroraos/systemui/qs-style/patches/patch_qs_quick_pulldown.py` |
| 渐变/下拉 UI | `vendor/auroraos/personalizations/res/xml/aurora_quicksettings.xml`、`aurora_gradient_settings.xml`、`GradientSettings.kt` |
| 隐藏列表 | `vendor/auroraos/bka-hide/settings/Hide*.kt`、`aurora_hide_list.xml` |
| Gateway | `vendor/auroraos/settings/patches/settings_gateway_plasma.py` |
| KSU | `vendor/auroraos/ksu-grant/settings/.../AuroraKsuGrantFragment.java` |
| 暂停列表删除 | `vendor/auroraos/privexec/settings/res/xml/aurora_install_debug_settings.xml` |
| 关于本机 | `vendor/auroraos/settings/patches/patch_about_phone.py`、`PlasmaAboutDevicePreferenceController.kt` |
| apply | `apply-aurora-qs-style.sh`、`apply-aurora-system.sh`、`apply-aurora-bka-hide.sh`、`apply-aurora-settings-wiring.sh`、`apply-aurora-ksu-grant.sh`、`apply-aurora-privexec.sh` |

```bash
bash scripts/apply-all.sh
```

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `frameworks/base/packages/SystemUI/.../QuickSettingsControllerImpl.java` | python | `isOpenQsEvent` 读 `qs_quick_pulldown` |
| `packages/apps/Settings/Personalizations/` | 拷贝 | 设置项与列表 UI |
| `packages/apps/Settings/.../MyDeviceInfoFragment.java` | python | 关于本机卡片 |
| `packages/apps/Settings/.../SettingsGateway.java` | python | 注册 Hide/Gradient |

## 5. 实现要点

- 下拉值：`0` 关、`1` 右 QS、`2` 左 QS、`3` 整栏。
- 隐藏列表改为 `SettingsPreferenceFragment` + `LayoutPreference`，避免非 Preference Fragment 空白页。
- `SystemProperties.set` 全部 try/catch。
- 关于本机关掉 Catalyst `MyDeviceInfoScreen`，走 XML。

## 6. 上游更新后怎么做

`bash scripts/apply-all.sh`。QSCI `isOpenQsEvent` 体变了则更新 `patch_qs_quick_pulldown.py` 的 `OLD_EVENT`。

## 7. 验证

- `QuickSettingsControllerImpl` 含 `STATUS_BAR_QUICK_QS_PULLDOWN`
- `SettingsGateway` 含 `HideDeveloperStatusSettings` / `HideAppListSettings` / `GradientSettings`
- 真机：Plus 快速设置改下拉；渐变自定义取色；隐私两个列表有应用；KSU 晚加载页可打开；关于本机有卡片。

## 8. 搜索关键词

`qs_quick_pulldown`、`STATUS_BAR_QUICK_QS_PULLDOWN`、`aurora_hide_list`、`GradientSettings`、`aurora_about_sw_header`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-10-03 隐藏列表空白 / KSU 设置崩溃
