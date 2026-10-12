# Axion 弹性文件夹拖拽缩放

## 状态

已接入（挂在 `LAUNCHER_AVIUM_LARGE_FOLDERS=1` 之后）。对照树：`.work/axionaosp-launcher3`（`AxionAOSP/android_packages_apps_Launcher3` lineage-23.2）。

## 行为（严格按 Axion，非 widget 四柄框）

- 长按桌面文件夹 → `AviumLargeFolderResizeFrame`：**右下 L 形手柄 + 描边轮廓**（隐藏 `widget_resize_frame` 四圆点）
- 仅允许从右/下边扩展或收缩（`canResizeFromLeft/Top = false`）
- 落点提交走 `Workspace.resizeFolder` → `CellLayout.resizeView` → `createAreaForResize`
- 允许尺寸列表：`Workspace.getAllowedFolderSizes`（面板内任意 span）
- 多格文件夹仍用 Avium 网格预览 / 点按直启（`FLAG_LARGE_FOLDER` 或 `spanX/Y > 1`）

## 与旧实现差异

| | 旧 Avium 克隆 | Axion（现） |
|--|--|--|
| UI | `widget_resize_frame` + 四边 handle | 自定义描边 + 右下 L 柄 |
| 方向 | 四边 | 仅右/下 |
| 提交 | `createAreaForAviumLargeFolderResize` | `Workspace.resizeFolder` |
| 触发 | 仅 large flag | 任意桌面文件夹 |

## 真相源

| 路径 | 说明 |
|------|------|
| `vendor/plasmaos/launcher3/src/org/avium/launcher/folder/AviumLargeFolderResizeFrame.java` | Axion 风格拖拽 UI |
| `vendor/plasmaos/launcher3/patches/apply_axion_folder_resize.py` | Workspace / CellLayout / Popup |
| `scripts/apply-plasma-avium-large-folders.sh` | 先 Avium 包，再 Axion resize |

参考：`.work/axionaosp-launcher3/.../AppWidgetResizeFrame.kt` 的 `FolderResizeTarget`。

## 预览 / 缩放 UI / 自动收缩

- `AviumLargeFolderResizeFrame`：对齐 Axion `FolderResizeTarget`（弧形 L 柄、outline 贴背景+标签、live `createAreaForResize`、150ms snap、detach 提交）
- `FolderPreviewLayout.kt` + `AviumLargeFolderPreviewUsage`；`AviumLargeFolderGrid` 行列算法对齐 Axion
- `Workspace.autoShrinkFolder` 保留；不再在每次关文件夹时强制收缩（Axion 仅在减图标后）

## 验证

```bash
LAUNCHER_AVIUM_LARGE_FOLDERS=1 bash scripts/apply-plasma-avium-large-folders.sh
rg 'PlasmaOS: Axion folder resize' source/packages/apps/Launcher3
rg 'getAllowedFolderSizes|resizeView' source/packages/apps/Launcher3/src/com/android/launcher3/{Workspace,CellLayout}.java
# 编 Launcher3 后：长按文件夹应出现右下 L 柄，而非 widget 四圆点框
```
