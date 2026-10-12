# Axion 风格桌面长按菜单（分行圆角）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 |
| 日期 | 2026-10-08 |
| 开关 | 随 `PLASMA_VOLTAGE_LAUNCHER_POPUP=1`（在 Lunaris 分层菜单补丁之后跑） |
| 上游基线 | VoltageOS 17 Launcher3 |

## 1. 用户能看到什么

- 桌面空白处长按：菜单为 **一整条分段圆角条**（上圆角 / 中间 / 下圆角），项与项之间仅 **2dp 细缝**，并带 **Lunaris 毛玻璃**（每段 blur + 半透明 tint）
- 不再是 Voltage `PopupContainer` 包在一张 `popup_background` 里的无缝整块
- **图标长按**仍走 Lunaris：顶部图标条 + 分段块 + 毛玻璃（与空白菜单几何不同，但同属 Lunaris 玻璃风）

## 2. 实现要点（对齐 `axion-tree` OptionsPopupView + Lunaris blur）

| 改动 | 作用 |
|------|------|
| `Launcher.showDefaultOptions` → `OptionsPopupView.show` + `getAllAsOptionItems` | 选项直接挂在 popup 上（与 Axion 相同） |
| `assignMarginsAndBackgrounds(viewGroup, mColors[0])` + 2dp margin | ArrowPopup 画 `mRoundedTop` / `middle_item` / `mRoundedBottom` |
| `ArrowPopup` 对 `TYPE_OPTIONS_POPUP` **启用** Lunaris blur / surface tint | 分段几何 + 毛玻璃；勿再 early-return |
| **禁止**对每项设 `single_item_primary` / 加大 margin | 那是错误实现 |

## 3. 真相源

| 路径 | 角色 |
|------|------|
| `vendor/auroraos/launcher3/patches/patch_workspace_options_popup_axion_style.py` | 补丁（plasmaos 有同步副本） |
| `scripts/apply-plasma-voltage-launcher-popup.sh` | apply 入口（主线） |
| `scripts/apply-aurora-voltage-launcher-popup.sh` | 同逻辑 |

## 4. 验证

```bash
SOURCE_DIR=source bash scripts/apply-plasma-voltage-launcher-popup.sh
# Launcher.java 含 getAllAsOptionItems；OptionsPopupView 含 single_item_primary
cd source && source build/envsetup.sh && lunch voltage_cerro-cp2a-userdebug
m Launcher3QuickStep -j$(nproc)
# hotpush 或 debugfs 刷 system_ext
```

桌面空白长按：四项（或更多）应呈独立圆角行，而非一整块连体菜单。

## 5. 后续（同批需求，未含本补丁）

- 可变大小大文件夹 → Avium `org/avium/launcher/folder`（非 Axion 树）
- 横屏电脑模式 → AxionParts + 缺失的 `axpcmode` 应用，非 Launcher 单改
