# RisingOS 风格电源菜单

| 项 | 内容 |
|----|------|
| 状态 | **Rising seventeen Compose + QS 磁贴 + 5 皮肤 bake + Plus 设置页** |
| 日期 | 2026-08-22（2026-08-31 对齐 Rising `seventeen`） |
| 开关 | `AURORA_RISING_POWERMENU=1` |
| 参考 | RisingOS-Revived `frameworks_base` **seventeen**（`c181f6cb`，2026-08-16：滑条/触感/高级重启走 `mRestartItems`）。本地 `reference/risingos/` 仍是 sixteen-qpr2，不要当最新 UI |

## 1. 功能

| 能力 | 说明 |
|------|------|
| Compose 网格菜单 | Power Menu / Arrange Tiles、拖拽、缩放、删除 |
| 关机/重启确认 | Rising 最新滑条（触感阈值 + 动作图标），不是旧矢量图标 |
| 高级重启 | `RESTART_CHOICE` 用 DialogLite 的 `mRestartItems`（Recovery/Bootloader/…），不再写死四项 |
| QS 磁贴 | 编辑模式 **对号左侧 +** → 同风格选择页，从 QS 面板磁贴添加 |
| 5 种皮肤 | Cyberpunk / Duoline / Fluid / iOS / Layers（`aurora_pm_style1..5` drawable bake 进 SystemUI，免 product overlay） |
| 样式设置 | `Settings.Secure aurora_powermenu_style`（0=Stock，1–5=皮肤） |
| 动作开关 | Plasma Plus → Power menu（`AuroraOsPowerMenuSettingsFragment`） |

默认 `Settings.Secure global_actions_use_compose_dialog=1`。

## 2. 真相源

```text
vendor/auroraos/systemui/rising-powermenu/
├── compose/GlobalActionsComposeDialog.kt      # Rising seventeen + Plasma QS/皮肤钩子
├── compose/PlasmaPowerMenuComposeExtensions.kt   # QS 选择页、皮肤面板
├── compose/PlasmaPowerMenuStyles.kt
├── globalactions/PlasmaPowerMenuQsBridge.java
├── globalactions/QsTilePowerAction.java
├── globalactions/GlobalActionsLayoutLite.java    # seventeen 焦点顺序
├── patches/patch_global_actions_compose_dialoglite.py
├── patches/patch_aurora_powermenu_qs_bridge.py
└── res/drawable*/aurora_pm_style* + aurora_powermenu_fluid.xml（Fluid 依赖）

vendor/auroraos/personalizations/
├── res/xml/aurora_powermenu_settings.xml
└── src/.../AuroraOsPowerMenuSettingsFragment.java

scripts/apply-aurora-rising-powermenu.sh
scripts/apply-aurora-system.sh   # 设置页与 gateway
```

Compose 构造：`actions, restartActions, onClick…, blurUtils, qsBridge?`。Java 侧 `mRestartItems` 必传；`mQsBridge` 为最后一参。

## 3. Apply / 编译 / 热推

```bash
bash scripts/apply-all.sh   # 仅 Voltage 基线；uwu 树会拒绝
JOBS=10 bash scripts/build-systemui-only.sh
bash scripts/hotpush-systemui-verify.sh   # 勿热推 Settings
# Settings / 全量包：bash scripts/build-cerro.sh
# 模块增量：python3 scripts/start-uwu-build.py --product uwu_cerro-cp2a-userdebug SystemUI
```

## 4. 设备验证清单

- [ ] 长按电源：Power Menu；关机/重启滑条有触感
- [ ] 打开高级重启：选项来自系统重启动作（含 Recovery 等），不是写死英文四项
- [ ] 铅笔进入编辑；对号左侧 + 打开 QS 磁贴页，点选后回到网格
- [ ] Plasma Plus → Power menu：样式 ListPreference、动作 Switch
- [ ] 切换 `aurora_powermenu_style` 后重开电源菜单可见皮肤

## 5. 分期 / 限制

- `product` 分区满时 **PowerLayers RRO 仍可能推不上**；皮肤以 SystemUI bake 为准。
- Settings 热推已禁用（`system_ext` 满）；设置页随下次全量 ROM 生效。

Rising 官方 Personalizations `POWER_MENU_OVERLAYS` 仍可能缺 Fluid。Plasma 不跟这套数组，走 Secure 整数 + SystemUI 内置 drawable。

