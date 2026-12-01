# Avium 便利建议 / 绝招 / 优化配置文件 / 轻量小窗

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-30 |
| 开关 | `AURORA_AVIUM=1`（`docs/aurora-patch-toggles.md`） |
| 上游基线 | AviumUI `avium-16.2`（`vendor/aviumui/`） |

## 1. 用户能看到什么

设置 → 系统 里通过 `com.android.settings.action.EXTRA_SETTINGS` 挂进来（不必改 Settings 源码挂入口）：

| 中文名 | 包名 | 设置里标题 |
|--------|------|------------|
| **Avium 绝招** | `org.exthm.featuresettings` | Avium 绝招 |
| **便利建议** | `org.avium.aviumuseful` | 便利建议（手电筒/耳机音乐/链接/验证码/快递等） |
| **轻量小窗** | `org.avium.systemuiex` | 轻量小窗（底角手势 + **Rising PopUp 101/102 小窗**；可选气泡） |
| **优化配置文件** | `org.plasmaaosp.thermal` | 优化配置文件（档位写入 persist） |

另：`AviumFreeWindow`（`com.sunshine.freeform`）是侧栏/应用列表伴侣，**不是**轻量小窗引擎。真正的小窗是 frameworks 里 Rising Pop-Up View（windowing mode 101 钉住 / 102 迷你窗）。

不做什么：不整棵覆盖 Voltage SystemUI；万象时钟 dump 默认关（`AURORA_AVIUM_LOCKSCREEN=1` 才拷 `org/avium`）。cerro 没有小米 `sconfig`，优化配置只存 `persist.sys.aurora.thermal_profile`。

## 2. 为什么做成补丁

- `source/` 可被 `repo sync` 覆盖。应用在 `vendor/aviumui/` + `vendor/auroraos/`，`bash scripts/apply-aurora-avium.sh` 重放。
- 与 InfinityX QS dump 分开；Avium 锁屏 dump 默认不打进 Voltage SystemUI。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| Avium 应用 | `vendor/aviumui/android_packages_apps_*` |
| 产品 makefile | `vendor/auroraos/product/avium.mk`（cerro `aurora_branding.mk` inherit） |
| 气泡 | `vendor/auroraos/avium/snippets/BubbleExt.java` + `patches/apply_bubble_ext.py` |
| 轻量小窗 WMS | `vendor/auroraos/avium/patches/apply_avium_popup_wms.py`（拷 Avium PopUp/Pinned/Dimmer/Ext + 打 Voltage 锚点） |
| 验证码 | `vendor/auroraos/avium/patches/apply_sms_verification_systemui.py` |
| 优化配置 | `vendor/auroraos/avium/apps/AuroraThermalProfiles/` |
| apply | `scripts/apply-aurora-avium.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → `patch_run AURORA_AVIUM` |
| 开关 | `AURORA_AVIUM` |

干净树重放：

```bash
bash scripts/apply-all.sh
# 或单独：SOURCE_DIR=$PWD/source bash scripts/apply-aurora-avium.sh
```

幂等：MARKER `AuroraOS: AviumBubbleExt` / `AuroraOS: AviumSMS` / `AuroraOS: AviumUI apps`；应用目录 rsync。

## 4. AOSP 落点

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `packages/apps/{AviumUseful,FeatureSettings,AviumSystemUIEX,AuroraThermalProfiles}` | rsync 副本 | EXTRA_SETTINGS 入口 |
| `vendor/auroraos/prebuilt/AviumFreeWindow` | 预编译 APK | 轻量小窗引擎 |
| `frameworks/base/.../NotificationListener.java` | python MARKER | 验证码广播 |
| `frameworks/base/.../BubbleController.java` | python MARKER | `showOrUpdateAppBubble` 用 Voltage 2 参 `createAppBubble` |
| `frameworks/base` WM + Shell `popupview/` | `apply_avium_popup_wms.py` | Rising PopUp 101/102；合并 Voltage `WindowManagerServiceExt` |
| `frameworks/native` / PWM | python，失败不中止 | 底角手势；Voltage 锚点可能漂 |

不要改：不要把 Avium `org/avium` 锁屏整包拷进 Voltage SystemUI（除非 `AURORA_AVIUM_LOCKSCREEN=1`）。不要拷小米 `thermal_message/sconfig`。

## 5. 实现要点

- Settings 入口：`com.android.settings.action.EXTRA_SETTINGS` + `com.android.settings.category.ia.system`
- FeatureSettings 属性名超过 `PROP_NAME_MAX` 时缩短为 `persist.avium.clkscr.*`
- 轻量小窗：设置里 `persist.avium.popup_view`=`bubble` → `org.avium.LAUNCH_BUBBLE`；`free window` → `setLaunchWindowingMode(102)`，由 WMS `PopUpWindowController` 走 `WINDOWING_MODE_MINI_WINDOW_EXT`。产品属性 `ro.rising.feature.pop_up_view=true`。Voltage 已有 Nameless `WindowManagerServiceExt`（分辨率），PopUp init **合并进去**，禁止整文件覆盖。`FLAG_CHANGE_SHOULD_SKIP_TRANSITIONS` 用 `0x400`，避开 Voltage `FLAG_BACK_GESTURE_ANIMATION=0x80`。Voltage 17 必须在 `WindowContainerVisibilityHelperImpl` 里让 popup **不要**把底下全屏 task 标成不可见（小窗仍是全屏 bounds + surface 缩放）。
- 便利建议验证码：`org.avium.action.VERIFICATION_CODE_RECEIVED`
- MARKER：`AuroraOS: AviumBubbleExt`、`AuroraOS: AviumSMS`、`AuroraOS: Avium PopUp WMS`

## 6. 上游更新后怎么做

1. `bash scripts/fetch-aviumui.sh` / `fetch-avium-four-features.sh`（如需刷新对照）
2. `bash scripts/apply-all.sh`
3. 若失败：更新 `apply_avium_popup_wms.py` / `apply_bubble_ext.py` / SMS / FeatureSettings 锚点，不要只手改 `source/`
4. 记入 `docs/TROUBLESHOOTING.md`

已知易漂移点：PWM/inputflinger 底角手势；FeatureSettings 从 ViewModel 迁到 `CategorySettingsFragment.kt`；Voltage `Bubble.createAppBubble` 只有 2 参。

## 7. 验证

- apply 后：`packages/apps/AviumUseful`、`FeatureSettings`、`AviumSystemUIEX`、`AuroraThermalProfiles` 存在；`BubbleController` 含 `AuroraOS: AviumBubbleExt`；`WindowConfiguration.WINDOWING_MODE_MINI_WINDOW_EXT` 存在；`apply-aurora-avium.sh` 调用 `apply_avium_popup_wms.py`
- 编译（当时 Voltage；`SKIP_APPLY`/`va` 已不适用）：当前用 `JOBS=10 bash scripts/build-cerro.sh` 或 `python3 scripts/start-uwu-build.py` 指定模块
- 真机：设置 → 系统 → 轻量小窗 选「轻量小窗」（非气泡）后，底角手势打开的是缩小窗口（可拖、可钉），不是 Android 气泡；气泡模式仍可用

## 8. 搜索关键词

`WINDOWING_MODE_MINI_WINDOW_EXT`、`PopUpWindowController`、`org.avium.LAUNCH_BUBBLE`、`BubbleExt`、`thermal_title`、`FeatureSettings`、`AviumUseful`、`AviumSystemUIEX`、`AuroraThermalProfiles`、`AuroraOS: AviumSMS`、`AuroraOS: Avium PopUp WMS`

## 9. 相关文档

- `docs/TROUBLESHOOTING.md`：2026-08-30 Avium 四功能 Voltage 锚点；轻量小窗 WMS；Shizuku/adbroot
- 开关：`docs/aurora-patch-toggles.md`
