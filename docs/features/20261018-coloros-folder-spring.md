# ColorOS 17 文件夹开合弹簧参数

> **状态（2026-10-18）**：默认 **禁用**（`LAUNCHER_COLOROS_FOLDER_SPRING=0`）。
> 真机体感：类原生文件夹模型与 ColorOS 不同，弹簧开合显得怪异；补丁与脚本保留，不删。
> 优先级已切到：应用开合/打断动画、内容从原位置放大过渡、极光引擎。


> 将 ColorOS 17（OplusLauncher）文件夹开合 bounce/response 换算后的 SpringForce 刚度/阻尼，写入 Voltage Launcher3 `FolderSpringAnimatorSet`。

| 项 | 内容 |
|----|------|
| 状态 | 已热推真机（待开合体感验收） |
| 日期 | 2026-10-18 |
| 开关 | `LAUNCHER_COLOROS_FOLDER_SPRING=1`（`docs/plasma-patch-toggles.md`）；挂在 `LAUNCHER_AVIUM_LARGE_FOLDERS` 的 apply 脚本末尾 |
| 上游基线 | VoltageOS 17 / `source/` Launcher3QuickStep |
| 证据仓 | `/mnt/data/ColorOS_Launcher_REA`（样本 PYB110 17.0.0.155 / Launcher 17.3.12） |

## 1. 用户能看到什么

- 打开/关闭文件夹时，形状（位姿/缩放）与子图标 alpha 的弹簧手感对齐 ColorOS 17 标定值。  
- 设置路径：无独立开关；随大文件夹 apply 链默认开启。  
- 不做什么：不移植极光模糊、不改预览格 `doPreviewPositionChangeAnim`、不改回桌 `CustomRectF` 七通道。

## 2. 为什么做成补丁

- `source/` 可被 `repo sync` 覆盖；参数必须经 `vendor/plasmaos/launcher3/patches/` 幂等重放。  
- 与 Avium 大文件夹 / Axion resize 共用同一 apply 脚本，避免 expressive folder 树未就绪时单独打空补丁。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 补丁脚本 | `vendor/plasmaos/launcher3/patches/patch_coloros_folder_spring.py` |
| aurora 副本 | `vendor/auroraos/launcher3/patches/patch_coloros_folder_spring.py` |
| apply 包装 | `scripts/apply-plasma-avium-large-folders.sh`（axion resize 之后） |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → `patch_enabled LAUNCHER_AVIUM_LARGE_FOLDERS` |
| 开关 | `LAUNCHER_COLOROS_FOLDER_SPRING`（脚本内 `patch_enabled`；默认 1） |

干净树重放：

```bash
LAUNCHER_AVIUM_LARGE_FOLDERS=1 LAUNCHER_COLOROS_FOLDER_SPRING=1 \
  bash scripts/apply-plasma-avium-large-folders.sh
# 或
bash scripts/apply-all.sh
```

幂等：MARKER `AuroraOS: ColorOS17 folder spring params` 已存在则 skip。

## 4. AOSP 落点

| 路径（相对 `source/`） | 改动类型 | 说明 |
|------------------------|----------|------|
| `packages/apps/Launcher3/src/com/android/launcher3/folder/FolderSpringAnimatorSet.kt` | python 替换常量 | 开/合分刚度；alpha 降到 ColorOS 换算值 |

不要改：COUI / BlurService；预览弹簧另文。

## 5. 实现要点

换算（证据 E1，ColorOS_Launcher_REA）：

```
dampingRatio = 1 − bounce
stiffness    = (2π / response)²
```

| 场景 | bounce/response | stiffness | dampingRatio |
|------|-----------------|-----------|--------------|
| 打开 XY/scale | 0.15 / 0.45 | **194.96** | **0.85** |
| 关闭 XY/scale | */ 0.4（bounce 中值） | **246.74** | **0.87** |
| 子图标 alpha | 0 / 0.3 | **438.65** | **0.99**（原 1.0，SpringAnimationBuilder 要求 &lt;1） |

替换前常量：`STIFFNESS_SHAPE_POSITION=380` / `DAMPING_SHAPE_POSITION=0.8` / `STIFFNESS_ALPHA=1600` / `DAMPING_ALPHA=0.9`。  
新增 helper：`shapeStiffness(isOpening)` / `shapeDamping(isOpening)`。

证据路径（REA 仓）：

- `docs/features/20261018-folder-spring-port.md` §5  
- `analysis/coui_bounce_response_to_springforce.md`  
- `analysis/OplusFolderAnimationManager_open_close_spring_excerpt.java`

## 6. 上游更新后怎么做

1. `bash scripts/apply-all.sh`（或单独 large-folders 脚本）  
2. 若 `STIFFNESS_SHAPE_POSITION` 块漂移：更新 `patch_coloros_folder_spring.py` 的 `OLD_CONSTS` 锚点  
3. 失败记入 `docs/TROUBLESHOOTING.md`

## 7. 验证

```bash
rg 'ColorOS17 folder spring|STIFFNESS_SHAPE_OPEN' \
  source/packages/apps/Launcher3/src/com/android/launcher3/folder/FolderSpringAnimatorSet.kt
# 不应残留
rg 'STIFFNESS_SHAPE_POSITION' source/packages/apps/Launcher3/.../FolderSpringAnimatorSet.kt && echo FAIL || echo OK

cd source && source build/envsetup.sh && lunch voltage_cerro-cp2a-user
m Launcher3QuickStep -j$(nproc)
bash scripts/hotpush-launcher.sh
# APK 侧：strings 含 194.96；真机开合文件夹手感
```

## 8. 搜索关键词

`FolderSpringAnimatorSet`、`STIFFNESS_SHAPE_OPEN`、`ColorOS17 folder spring`、`shapeStiffness`、`LAUNCHER_COLOROS_FOLDER_SPRING`

## 9. 相关文档

- ColorOS 证据：`/mnt/data/ColorOS_Launcher_REA/docs/features/20261018-folder-spring-port.md`  
- 大文件夹链：[20261009-avium-large-folders.md](20261009-avium-large-folders.md)  
- 开关：`docs/plasma-patch-toggles.md`
