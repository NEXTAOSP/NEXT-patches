# Avium 大文件夹（可变尺寸）

## 状态

已接入（`LAUNCHER_AVIUM_LARGE_FOLDERS=1`）。与 `LAUNCHER_AVIUM_INDEX` 分离：`apply_avium_launcher_index.py` 仍会删除 `org/avium/launcher/folder/`，大文件夹由独立脚本同步。

## 行为

- 桌面文件夹可设为 2×2 及以上 span（`FLAG_LARGE_FOLDER` / `FolderInfo` spanX/Y）
- 长按菜单：放大、缩小、编辑尺寸（`AviumFolderSizeSheet`）、删除
- 大文件夹图标网格预览、拖入距离、打开/关闭 spring 动画、Recent 回到桌面过渡
- **拖拽缩放**已改为 Axion 实现（右下 L 柄），见 [20261010-axion-folder-resize.md](20261010-axion-folder-resize.md)

## 真相源

| 路径 | 说明 |
|------|------|
| `vendor/plasmaos/launcher3/src/org/avium/launcher/folder/` | `AviumLargeFolder*`、`AviumFolderSizeSheet` 等 |
| `vendor/plasmaos/launcher3/res/values/avium_folder_strings.xml` | 字符串 |
| `vendor/plasmaos/launcher3/res/drawable/ic_aspect_ratio.xml` | 放大/缩小图标 |
| `vendor/plasmaos/launcher3/overlays/avium-large-folders/FolderAnimationData.kt` | 表达式文件夹 spring 数据（整文件 overlay） |
| `vendor/plasmaos/launcher3/patches/apply_avium_large_folders.py` | 拷包 + Launcher3 锚点补丁 |
| `scripts/apply-plasma-avium-large-folders.sh` | 包装脚本 |
| `scripts/apply-cerro-lunaris-build.sh` | `patch_enabled LAUNCHER_AVIUM_LARGE_FOLDERS` 时调用 |

参考对照：`vendor/aviumui/android_packages_apps_Launcher3/`（完整 Axion 集成）

## 开关

`docs/plasma-patch-toggles.md` → `LAUNCHER_AVIUM_LARGE_FOLDERS=1`

## 应用

```bash
LAUNCHER_AVIUM_LARGE_FOLDERS=1 bash scripts/apply-plasma-avium-large-folders.sh
# 或全链
LAUNCHER_AVIUM_LARGE_FOLDERS=1 bash scripts/apply-all.sh
```

## 验证

```bash
rg 'PlasmaOS: Avium large folders' source/packages/apps/Launcher3
rg 'createAreaForAviumLargeFolder' source/packages/apps/Launcher3/src/com/android/launcher3/CellLayout.java
ls source/packages/apps/Launcher3/src/org/avium/launcher/folder/AviumLargeFolderManager.java
```

需完整编译 Launcher3 才能在真机验证 UI。

## 依赖

- Voltage Launcher3 + Quickstep（`packages/apps/Launcher3`）
- 建议与 `LAUNCHER_AVIUM_INDEX=1` 同开（无硬依赖；索引脚本会删掉 folder 包，大文件夹脚本在其后重放即可）

## 维护

上游 Launcher3 锚点漂移时更新 `apply_avium_large_folders.py` 中锚点；`FolderAnimationData.kt` overlay 在 expressive folder 路径变更时需重新合并。
