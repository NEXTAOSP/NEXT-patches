# 隐藏应用列表（HideAppList，Neoteric 移植）

| 项 | 内容 |
|----|------|
| 状态 | 源码接入 / 待编译与真机验收 |
| 日期 | 2026-12-08 |
| 开关 | 无编译开关；`Settings.Secure.hide_applist`（默认空 = 不隐藏） |
| 来源 | Neoteric OS `bka`（`HideAppListUtils`，Apache-2.0），`frameworks/base` 与 `uwuSettingsExt` 适配 |
| 设置路径 | 设置 → Spoofing / 密钥信息页 → “隐藏应用列表” |
| 关联 | [环境隐藏施工计划](20261208-env-hide-plan.md)、[选型调研](20261208-env-hide-landscape.md) |

## 1. 用户能看到什么

- 在设置页选择若干应用后，这些应用会从**其它应用的包查询**中消失（`pm list packages`、`queryIntentActivities` 等）。
- 系统应用、root / shell、默认桌面以及应用自身不受影响；桌面仍能显示图标。
- 名单清空即恢复，无需重启。
- 边界：只过滤 `PackageManager` 可见性，**不处理** `/sdcard/Android/data/<包名>` 目录枚举（该通道由模块层 FuseFixer 处理）。

## 2. 实现

| 位置 | 内容 |
|------|------|
| `frameworks/base/core/java/com/android/internal/util/HideAppListUtils.java` | 读 `Settings.Secure.HIDE_APPLIST`，`shouldHideAppList(cr, pkg)` |
| `frameworks/base/core/java/android/provider/Settings.java` | 新增 `HIDE_APPLIST = "hide_applist"` |
| `frameworks/base/services/core/java/com/android/server/pm/ComputerEngine.java` | `shouldFilterApplicationCustom()` 在 `shouldFilterApplication()` 开头生效；调用者 / 系统 / root / shell / 默认桌面 / 同应用豁免 |
| `uwuSettingsExt/.../attestation/HideAppListSecureSettings.java` | 设置读写 |
| `uwuSettingsExt/.../apppicker/AppSelectionActivity.kt` | `SELECTION_MODE_HIDE_APPLIST` 多选模式 |
| `uwuSettingsExt/.../attestation/KeyAttestationSettingsActivity.kt` | “隐藏应用列表”入口 |
| `uwuSettingsExt/res/values*/strings.xml` | 中英文案 |

重放：

```bash
python3 scripts/apply-uwu-hide-applist.py apply
python3 scripts/apply-uwu-hide-applist.py check
```

新 Java 文件真源在 `vendor/auroraos/hide-applist/java/`。

## 3. 上游更新后

- `ComputerEngine` / `Settings` / `AppSelectionActivity` / `KeyAttestationSettingsActivity` 的锚点若漂移，脚本会明确失败；按报错更新锚点，不要只手改 `source/`。
- 语义与 Neoteric 一致：名单内应用**对所有三方应用**不可见，不是 HMA 那种按调用方隐藏；按调用方粒度仍需 HMA-OSS（模块层）。

## 4. 验收

- `apply` 后编译 `services`、`uwuSettingsExt` 通过。
- 设置页能打开多选、保存后 `settings get secure hide_applist` 有值。
- 用三方检测器确认目标包在 `pm list packages` 中不可见；桌面仍可见；清空后恢复。
- 真机按启用 / 关闭 / 失败 / 恢复逐项记录。

## 5. 搜索关键词

`HideAppListUtils`、`HIDE_APPLIST`、`hide_applist`、`SELECTION_MODE_HIDE_APPLIST`、`shouldFilterApplicationCustom`。
