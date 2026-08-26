# Voltage 桌面 + Lunaris 长按菜单

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-24 |
| 开关 | `PLASMA_VOLTAGE_LAUNCHER_POPUP=1`（默认） |
| 互斥 | `PLASMA_LUNARIS_LAUNCHER=0`（整包换 Lunaris 桌面时勿开） |

## 1. 用户能看到什么

- **桌面仍是 Voltage Launcher3**（图标、抽屉、QuickStep 行为不变）
- **长按图标菜单**为 Lunaris 风格：系统操作收成顶部图标条、微件单独一块、应用快捷方式分层圆角块 + **背景模糊**
- 不再是 Voltage 的 Compose 扁平列表（第二张截图那种「应用信息 / 微件 / 移除…」竖排）

## 2. 实现要点

| 补丁 | 作用 |
|------|------|
| 关闭 `expandableLongPressMenu` | 不用 Compose 菜单，走 View 分层布局 |
| `QuickstepBackgroundBlurHelper` popup 模糊 | 从 Lunaris 16.2 移植 |
| `ArrowPopup` blur 钩子 | 容器圆角 + 跨窗口模糊 |
| 有 deep shortcut 时强制分段布局 | 系统快捷方式收成图标条（Lunaris 第一张图） |

## 3. 真相源

| 路径 | 角色 |
|------|------|
| `scripts/apply-plasma-voltage-launcher-popup.sh` | apply 入口 |
| `scripts/restore-voltage-launcher3.sh` | 若曾整包换 Lunaris，先 `repo sync` 恢复 Voltage 树 |
| `vendor/plasmaos/launcher3/patches/apply_plasma_lunaris_popup.py` | 菜单补丁（`--skip-voltage-overlay` 保留 Voltage overlay） |
| `vendor/plasmaos/launcher3/popup-blur/**` | blur helper 副本 |

## 4. 验证

```bash
bash scripts/apply-plasma-voltage-launcher-popup.sh
cd source && source build/envsetup.sh && lunch voltage_cerro-cp2a-userdebug
m Launcher3QuickStep -j$(nproc)
bash scripts/hotpush-launcher.sh
```

对比：浏览器等多快捷方式 app 应出现 **顶部图标条 + 微件条 + 下方快捷方式**；音乐等 app 在仅有系统快捷方式时仍可能为竖排（与 Lunaris 16.2 阈值行为一致）。
