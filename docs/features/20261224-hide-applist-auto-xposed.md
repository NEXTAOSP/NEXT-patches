# 隐藏应用列表自动隐藏 Xposed 模块

| 项 | 内容 |
|----|------|
| 日期 | 2026-12-24 |
| 状态 | 源码接入 / 静态检查通过 / 未编译 / 真机未验收 |
| 上游基线 | VoltageOS 6.4 / Android 17（`source-voltageos/`，NEXTAOSP） |
| 开关 | Spoofing → 隐藏应用 → 自动隐藏 Xposed 模块；`Settings.Secure.spoof_hide_applist_auto_xposed_enabled`（默认开启） |

## 1. 功能

- 在 Spoofing 的隐藏应用页增加一个开关，默认开启。
- 开启时，自动扫描已安装应用，识别声明了 Xposed 模块元数据的应用并加入“有效隐藏列表”：
  - `xposedmodule`
  - `xposedminversion`
  - `xposeddescription`
  - `xposedscope`
- 关闭时，不再自动包含 Xposed 模块；用户手工隐藏的应用不受影响。
- 自动隐藏不写入 `Settings.Secure.hide_applist`，避免把自动项和用户手工名单混在一起。
- 隐藏应用页会把自动项一并列出，并标注为自动隐藏；自动项不显示单独删除按钮，统一由开关控制。
- 安装、卸载、替换或变更包状态后会重新扫描模块列表（1 秒防抖）。

## 2. 实现位置

| 仓库 | 文件 | 改动 |
|------|------|------|
| `frameworks/base` | `core/java/com/android/internal/util/voltage/HideAppListUtils.java` | 增加 Xposed 元数据识别、自动开关读取、模块包扫描 |
| `frameworks/base` | `core/java/com/android/internal/util/voltage/HideAppListCache.java` | 缓存手工名单、自动模块集合和有效并集；监听开关与实际名单变化；提供手工名单快照 |
| `frameworks/base` | `services/core/java/com/android/server/HideAppListService.java` | 监听包安装/变更事件，重新扫描模块；卸载时只清理手工名单 |
| `frameworks/base` | `services/core/java/com/android/server/pm/ComputerEngine.java` | `canHideApp()` 改用有效缓存集合，保证手工名单为空时自动隐藏仍然生效 |
| `frameworks/base` | `core/java/android/provider/Settings.java` | 新增 `SPOOF_HIDE_APPLIST_AUTO_XPOSED_ENABLED` |
| `frameworks/base` | `packages/SettingsProvider/src/android/provider/settings/validators/SecureSettingsValidators.java` | 为新键注册布尔校验器 |
| `packages/apps/Powerhub` | `src/com/power/hub/fragments/HideAppListSettings.kt` | 开关、自动项展示、手工选择器只编辑手工名单 |
| `packages/apps/Powerhub` | `res/layout/fragment_spoof_hidden.xml` | 自动隐藏开关卡片 |
| `packages/apps/Powerhub` | `res/values/powerhub_strings.xml`、`res/values-zh/powerhub_strings.xml` | 新增英文与中文文案 |

## 3. 重放

补丁组：`patches/nextaosp/hide-applist-xposed/`

```bash
bash scripts/apply-nextaosp-hide-applist-xposed.sh --check
bash scripts/apply-nextaosp-hide-applist-xposed.sh --apply
```

脚本支持幂等执行（已应用时输出 `[SKIP]`）。该组依赖当前 NEXTAOSP 源码树中已提交的 HideAppList 基础实现，**未登记** `scripts/build-nextaosp.sh` 的 `SERIES`；缺口登记见 [未完成与未接入功能清单](20261224-nextaosp-incomplete-features.md) 的 B1。

## 4. 验证

已完成（未编译）：

- 两个补丁均可回退后重新应用到当前 `source-voltageos/`，重复执行返回 `[SKIP]`；
- `xmllint --noout` 校验布局与字符串资源通过；
- `git diff --check` 检查改动文件无空白错误；
- 代码路径核对：`ComputerEngine` 在只有自动隐藏项时也能通过 `canHideApp()`；卸载只从手工名单删除，不把自动项固化进 `hide_applist`。

未完成：ROM 编译、打包、真机确认设置页开关、安装模块自动隐藏、关闭后恢复可见，以及 `dumpsys package` 可见性检查。

## 5. 搜索关键词

`SPOOF_HIDE_APPLIST_AUTO_XPOSED_ENABLED`、`getXposedModulePackages`、`xposedmodule`、`getManualSnapshot`、`row_auto_xposed`、`spoof_hidden_auto_xposed`
