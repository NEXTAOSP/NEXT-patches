# 桌面左右边缘下滑打开应用（Avium EdgeSwipe）

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-09-29 |
| 开关 | `LAUNCHER_AVIUM_INDEX=1` |
| 上游基线 | VoltageOS 17 或 Rising/Axion Launcher3（`AURORA_AXION_LAUNCHER`） |
| 来源 | AviumUI Launcher3；Artist 改良版在 `vendor/auroraos/launcher3/src/org/avium/launcher/` |

## 1. 用户能看到什么

- 主屏幕 NORMAL 态：在左右边缘（避开上下约 80dp 手势区）**纵向下滑**，弹出字母/颜色应用索引，松手打开选中应用。
- 主屏幕设置 → 其他：可分别配置左/右边缘模式（默认 / 停用 / 中文拼音 / 英文 / 颜色）。

## 2. 为什么做成补丁

- 源码在 Avium/`org.avium.launcher`，需挂进 Launcher3 的 `TouchController` 链；`apply-all` 后可重放。
- 与 `AURORA_AXION_LAUNCHER=1` 整包换桌面兼容（补丁含 Rising 锚点）。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 逻辑 | `vendor/auroraos/launcher3/src/org/avium/launcher/{EdgeSwipe,AppIndex}*` |
| 字符串 | `vendor/auroraos/launcher3/res/values{,-zh-rCN}/aurora_edge_swipe_strings.xml` |
| 补丁脚本 | `vendor/auroraos/launcher3/patches/apply_avium_launcher_index.py` |
| 挂载 | `scripts/apply-cerro-lunaris-build.sh`（`LAUNCHER_AVIUM_INDEX`；在 Axion/Lunaris 基座之后） |

**不要**开 `LAUNCHER_AVIUM_FEATURES`（blur/OCR，与本功能无关）。

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `Launcher3/src/org/avium/launcher/**` | 整树同步（排除 IconTheme* / folder） |
| `Launcher.java` | 初始化 EdgeSwipe + 加入 `createTouchControllers` |
| `QuickstepLauncher.java` | 手势模式下同样加入 EdgeSwipe |
| `res/xml/launcher_misc_preferences.xml` | 左/右边缘 ListPreference |
| `WorkspaceAnimator` | Voltage `LauncherDepthController.stateDepth` |

## 5. 验证

1. 桌面左/右边缘下滑 → 索引出现；选中应用可启动。
2. 设置里把一侧设为「停用」→ 该侧不再触发。
3. 侧滑返回手势仍可用（边缘热区约 20dp，上下有 exclusion）。

## 6. 编译 / 刷机

```bash
# 已 apply 后
cd source && source build/envsetup.sh && lunch voltage_cerro-bp2a-userdebug
mka Launcher3QuickStep -j$(nproc)
# 产物在 system_ext；用既有 fastbootd 刷 system_ext，或整包 bacon
```
