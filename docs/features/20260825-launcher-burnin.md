# 桌面手势条防烧屏开关

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-25 |
| 开关 | `AURORA_LAUNCHER_BURNIN=1` |

## 1. 用户能看到什么

- 桌面设置 → **主屏幕**（以及杂项）里有「手势条防烧屏」开关
- **默认关闭**：底部小白条不再自己挪位置
- 打开后仍可调移动间隔（默认 60s）
- 不改 SystemUI 导航条；只动 Launcher3 taskbar `StashedHandleViewController`

## 2. 为什么做成补丁

Voltage 已有 Misc 页开关，但默认 `true`，主页设置里看不见。中文文案还写着默认关闭，和代码不一致。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Python | `vendor/auroraos/launcher3/patches/patch_launcher_burnin_toggle.py` |
| 文案 | `vendor/auroraos/launcher3/res/values{,-zh-rCN}/aurora_launcher_burnin.xml` |
| apply | `scripts/apply-aurora-launcher-burnin.sh` |

键仍是 `pref_navbar_burn_in_protection` / `LauncherPrefs.NAVBAR_BURN_IN_PROTECTION`（SharedPreferences）。主页与杂项共用同一 key。

**不要**为此打开整个 `AURORA_LAUNCHER_MISC`（那会带 Infinity 插值等）。

英文文案已在 Voltage `voltage_strings.xml`。apply **只复制** `values-zh-rCN/aurora_launcher_burnin.xml`，避免与英文 string 重名导致 aapt 失败。

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `LauncherPrefs.kt` | 默认 `false` |
| `launcher_home_screen_preferences.xml` | 加入开关 + 间隔 |
| `launcher_misc_preferences.xml` | defaultValue false |

已写入 SharedPreferences 的用户保留原值。

## 8. 搜索关键词

`NAVBAR_BURN_IN_PROTECTION`、`StashedHandleViewController`、`pref_navbar_burn_in_protection`
