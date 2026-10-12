# Voltage 桌面 + Lunaris 长按菜单

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-24（2026-10-09 改为严格 Lunaris-AOSP） |
| 开关 | `PLASMA_VOLTAGE_LAUNCHER_POPUP=1`（默认） |
| 互斥 | `PLASMA_LUNARIS_LAUNCHER=0`（整包换 Lunaris 桌面时勿开） |

## 1. 用户能看到什么

- **桌面仍是 Voltage Launcher3**（图标、抽屉、QuickStep 行为不变）
- **应用长按菜单**严格对齐 **Lunaris-AOSP View**（对照 `vendor/auroraos/launcher3/lunaris-tree`）：
  - 有 deep shortcut：走 `addAllShortcuts`
  - 仅系统快捷方式：竖排系统行（**不**强制顶部图标条）
  - `deep + system ≤ SHORTCUT_COLLAPSE_THRESHOLD(6)`：系统与 deep 同容器竖排毛玻璃 sheet
  - 超过阈值：顶部图标条 + Lunaris `max(width, n * touch_size)` 加宽；deep / 非折叠系统项各自独立 sheet
  - **类别之间分开**（系统 / 应用 / 顶条），**类别内不做 Axion 缝隙分段**
- **桌面空白长按**另见 [`20261008-axion-workspace-options-popup.md`](20261008-axion-workspace-options-popup.md)
- Compose expandable 菜单关闭（代码硬关 + Voltage aconfig `DISABLED`）

## 2. 实现要点

| 补丁 | 作用 |
|------|------|
| 关闭 `expandableLongPressMenu` + aconfig `DISABLED` | 走 View 分层布局 |
| `QuickstepBackgroundBlurHelper` popup 模糊 | Lunaris 移植 |
| `ArrowPopup` blur | 容器 / 类别 sheet 毛玻璃（非逐行 Axion seam） |
| `patch_menu_collapse_style` | **保持** Lunaris 控制流；会撤销历史「强制图标条」补丁 |
| `patch_app_popup_axion_seams` | no-op（禁止类内 seam / 5 图标特判） |
| `patch_icon_strip_inset` | 恢复 stock `system_shortcut_icons_container` |

## 3. 真相源

| 路径 | 角色 |
|------|------|
| `scripts/apply-plasma-voltage-launcher-popup.sh` | apply 入口 |
| `vendor/plasmaos/launcher3/patches/apply_plasma_lunaris_popup.py` | 菜单补丁 |
| `vendor/auroraos/launcher3/patches/apply_aurora_lunaris_popup.py` | Aurora 镜像 |
| `vendor/auroraos/launcher3/lunaris-tree/.../PopupContainerWithArrow.kt` | 行为对照 |
| `vendor/*/launcher3/popup-blur/**` | blur helper 副本 |

## 4. 验证

```bash
bash scripts/apply-plasma-voltage-launcher-popup.sh
# 或
bash scripts/apply-all.sh
```

对照 Lunaris：系统项很少且无 deep 时应为**竖排 sheet**；总和 >6 才出现顶部图标条。
