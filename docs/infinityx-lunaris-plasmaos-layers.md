# InfinityX × Lunaris × PlasmaOS 分层说明

PlasmaAOSP 在 **Lunaris 3.12** 源码上叠三层改动，目标：**InfinityX 负责现代 QS/UI 动画**，**Lunaris 保留省电、触感、scrim、OnTheGo 等**，**PlasmaOS 保留 cerro/Avium/个人化等自有功能**。

## 应用顺序（编译前）

```mermaid
flowchart LR
  A[Lunaris 3.12 基线] --> B[PLASMA_SYSTEM]
  B --> C[RESTORE_LUNARIS_SYSTEMUI]
  C --> D[Avium / UDFPS / Launcher / 横屏修复]
```

| 步骤 | 开关 | 作用 |
|------|------|------|
| 1 | `repo sync` + Lunaris | 上游 SystemUI、省电、BatteryBar、`lunaris/` 包 |
| 2 | `PLASMA_SYSTEM` + `QS_INFINITY` | InfinityX QS、Compose 磁贴、系统动画、Personalizations 等 |
| 3 | `RESTORE_LUNARIS_SYSTEMUI` | 从 git **恢复**被 Infinity/vendor 覆盖的 Lunaris 文件 |
| 4 | `PLASMA_AVIUM` 等 | 锁屏歌词、UDFPS、桌面 Avium、横屏分屏通知修复 |

**关键原则**：Infinity 先写入 QS/部分 SystemUI，再用 `restore-lunaris-systemui-build.sh` 白名单把 Lunaris 必须保留的路径 checkout 回来。

## 谁替换什么

| 区域 | InfinityX | Lunaris（须保留） | PlasmaOS 独有 |
|------|-----------|-------------------|---------------|
| **快速设置 QS** | Compose 面板、连接条、磁贴布局、亮度滑块（全量 InfinityX） | — | `QS_SHADE_VISIBILITY` 横屏分屏 NSSL；Settings QS 预设常量 |
| **SystemUI 动画** | `AnimationUtils`、应用打开插值 | — | Pixel shade squish（`QS_PIXEL_SHADE_ANIMATION`） |
| **Scrim / 亮度** | InfinityX 亮度仓库 + Compose 滑块 | `ScrimController`、`ScrimUtils`、`ScrimView`（Lunaris scrim 仍保留） | cerro overlay 隐私点 8dp |
| **省电 / 触感** | — | `lunaris/`（BatteryBar、IdleManager）、`axion/volume` | 原理见 [`features/20260823-lunaris-power-save.md`](features/20260823-lunaris-power-save.md)；Voltage 主线无 IdleManager，低电弹窗是 AOSP `PowerUI` |
| **OnTheGo / Logo** | — | footer、logo drawable、`ic_qs_onthego` 等 | — |
| **锁屏** | — | Lunaris 锁屏时钟基线 | **Avium** 歌词、样式钩子（不再打 Moto 时钟补丁） |
| **指纹** | — | `UdfpsIconDrawable` 基类 | **UDFPS** 自定义图标 overlay |
| **Launcher** | Infinity 过渡插值（`PLASMA_LAUNCHER_MISC`） | Lunaris/uwu 基线 | Avium 索引/功能、主题图标 `LAUNCHER_*` |
| **输入法** | — | — | **Gboard** 默认（`CERRO_GBOARD_DEFAULT_IME`） |
| **设置** | Infinity QS 相关常量 | Singularity/Lunaris 主题页 | Personalizations、ROM 隐藏、品牌重命名 |
| **字体 / 铃声** | — | `vendor/extras` 字体（若存在） | Minecraft/Unifont、氧OS 扁平铃声 |

## `restore-lunaris-systemui-build.sh` 白名单（摘要）

从 `frameworks/base` git HEAD 恢复，避免 Infinity/vendor 删掉编译依赖：

- `packages/SystemUI/src/com/android/systemui/lunaris/` — 省电条、空闲管理
- `axion/volume/` — 触感音量
- `ScrimController` / `ScrimUtils` / `ScrimView` / 亮度相关 Kotlin
- QS footer、`onthego` 资源与对话框
- 大量 `ic_*` logo drawable、`lunaris_strings.xml`
- `UdfpsIconDrawable.java`（Artist UDFPS 在其上再 patch）

## 开关速查

| 目标 | 建议开关 |
|------|----------|
| 仅测纯净 Lunaris | 全部 `=0`，或 `SKIP_APPLY=1` 编译 |
| Infinity QS + Lunaris 省电 | `QS_INFINITY=1`，`RESTORE_LUNARIS_SYSTEMUI=1` |
| 完整 PlasmaOS cerro | 保持 [plasma-patch-toggles.md](plasma-patch-toggles.md) 默认 `1` |
| 只要 Avium，不要 Infinity 动画 | `PLASMA_INFINITY_ANIMATIONS=0`，`QS_INFINITY=0`，`QS_SHADE_VISIBILITY=1` |
| 关掉氧OS 铃声但保留其它 | `PLASMA_OXYGEN_SOUNDS=0` |

## 横屏分屏通知栏

- `QS_INFINITY=1` 时：横屏修复由 `apply-plasma-qs-infinity.sh` 内联调用 `qs_shade_visibility_fixes.py`（若子开关开启）。
- `QS_INFINITY=0` 时：`apply-cerro-lunaris-build.sh` 在链末单独跑 `QS_SHADE_VISIBILITY`。

勿在 `qs_shade_visibility_fixes.py` 的 `main()` 中启用会破坏分屏的 `topMargin=0` 或错误圆角补丁；好状态见 `backups/baselines/LATEST-QS-LANDSCAPE-SPLIT-SHADE` 与 `scripts/restore-qs-landscape-split-shade.sh`。

## 相关脚本

| 脚本 | 说明 |
|------|------|
| `scripts/apply-cerro-lunaris-build.sh` | 按 MD 开关打补丁 |
| `scripts/apply-plasma-system.sh` | `PLASMA_SYSTEM` 子项分段执行 |
| `scripts/load-plasma-patch-toggles.sh` | 读取 MD，`section_enabled` / `patch_enabled` |
| `scripts/restore-lunaris-systemui-build.sh` | Lunaris SystemUI 白名单恢复 |
| `scripts/sync-lunaris-upstream.sh` | 同步 Lunaris 3.12，不应用 Artist 补丁 |
