# RisingOS 风格电源菜单

| 项 | 内容 |
|----|------|
| 状态 | **Compose + QS 磁贴 + 5 皮肤 bake + Plus 设置页**（SystemUI 已热推验证；Settings 需全量编进 ROM） |
| 日期 | 2026-08-22 |
| 开关 | `PLASMA_RISING_POWERMENU=1` |
| 参考 | `reference/risingos/` |

## 1. 功能

| 能力 | 说明 |
|------|------|
| Compose 网格菜单 | Power Menu / Arrange Tiles、拖拽、缩放、删除 |
| QS 磁贴 | 编辑模式 **对号左侧 +** → 同风格选择页，从 QS 面板磁贴添加 |
| 5 种皮肤 | Cyberpunk / Duoline / Fluid / iOS / Layers（`plasma_pm_style1..5` drawable bake 进 SystemUI，免 product overlay） |
| 样式设置 | `Settings.Secure plasma_powermenu_style`（0=Stock，1–5=皮肤） |
| 动作开关 | Plasma Plus → Power menu（`PlasmaOsPowerMenuSettingsFragment`） |

默认 `Settings.Secure global_actions_use_compose_dialog=1`。

## 2. 真相源

```text
vendor/plasmaos/systemui/rising-powermenu/
├── compose/GlobalActionsComposeDialog.kt
├── compose/PlasmaPowerMenuComposeExtensions.kt   # QS 选择页、皮肤面板
├── compose/PlasmaPowerMenuStyles.kt
├── globalactions/PlasmaPowerMenuQsBridge.java
├── globalactions/QsTilePowerAction.java
├── patches/patch_global_actions_compose_dialoglite.py
├── patches/patch_plasma_powermenu_qs_bridge.py
└── res/drawable*/plasma_pm_style* + plasma_powermenu_fluid.xml（Fluid 依赖）

vendor/plasmaos/personalizations/
├── res/xml/plasma_powermenu_settings.xml
└── src/.../PlasmaOsPowerMenuSettingsFragment.java

scripts/apply-plasma-rising-powermenu.sh
scripts/apply-plasma-system.sh   # 设置页与 gateway
```

## 3. Apply / 编译 / 热推

```bash
bash scripts/apply-all.sh
bash scripts/build-systemui-only.sh
bash scripts/hotpush-systemui-verify.sh   # 勿热推 Settings
# Settings 验证需全量或单独编 Settings 进 ROM：
bash scripts/build-cerro.sh va
```

## 4. 设备验证清单

- [x] 热推后 `boot_completed=1`，SystemUI 不崩
- [ ] 长按电源：Power Menu，铅笔进入编辑
- [ ] 编辑模式：+ 打开 QS 磁贴页，点选后回到网格
- [ ] Plasma Plus → Power menu：样式 ListPreference、动作 Switch
- [ ] 切换 `plasma_powermenu_style` 后重开电源菜单可见皮肤

## 5. 分期 / 限制

- `product` 分区满时 **PowerLayers RRO 仍可能推不上**；皮肤以 SystemUI bake 为准。
- Settings 热推已禁用（`system_ext` 满）；设置页随下次全量 ROM 生效。
