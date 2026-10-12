# QS 面板展开挤压动画（AviumUI 对齐目标）

> 记录时间：2026-07-06  
> 状态：需求已确认，待实现  
> **与磁贴点按/按压动画无关**——仅指从屏幕顶部下拉/回滑时 QS 磁贴随面板展开/收起的形变。

## 背景

- 通知区展开动画：**已 OK**，不在此范围。
- 问题在 **QS 面板**下拉过程中的磁贴形变。
- 参考设备/系统：**红米 K30 Pro + AviumUI**（截图：下拉到约一半时的中间态）。
- 对比设备/系统：**Z60 Ultra cerro + AuroraAOSP**（同一下拉进度截图）。

## AviumUI 目标行为

### 1. 「层」= 一行磁贴（row）

下拉展开时，磁贴从挤压态逐渐展开；往回滑则反向压回。

- **第一行**：顶边固定，从底边往上压/放开。
- **第二行**：顶边 = 第一行挤压后的底边 + **固定间距**（间距不变）；其余挤压规则与第一行相同。
- 第三行及以后：同理，整页为 **自上而下逐行联动** 的挤压链。
- 下拉中途反向滑动：挤压过程 **可逆**。

### 2. 多层磁贴内部（WiFi、蓝牙等状态较多的卡片）

挤压参与形变的部分：

- 外层大卡片
- 图标背景层（围着图标的小卡片/「磁铁」）

**不参与缩放挤压、仅位移**：

- 图标
- 文字

### 3. 整体观感

连贯的挤压形变，接近 Pixel / Avium 丝滑感；**不是**「上方遮罩往下揭开」那种展开。

## AuroraAOSP 当前问题（cerro）

1. **行级联动**：缺少顶边锚定、底边往上压、行与行顶底同步且间距恒定的整行挤压链。
2. **多层磁贴内部**：仅围着图标的那层小背景有挤压，且为 **以该中心为轴的上下压缩**（简单 scale），不是外层+内层背景联动、图标文字位移。
3. **整体展开**：偏遮罩从上往下移动，不如 Avium/Pixel 丝滑。

## 实现范围（确认后）

- 只改 **QS 展开/收起时的 squish 链路**。
- 不碰：通知区动画、磁贴点按动画、锁屏/分屏 shade 布局（除非与 squish 直接耦合）。

## 关键截图（下拉约 50%）

- AviumUI 参考：`assets/image-f9ed35a4-5021-4e86-a230-8e24be0f0797.png`（红米 K30 Pro）
- AuroraAOSP 现状：`assets/Screenshot_20260705-082250_____-9db72e3a-c858-4668-8603-724eef77de98.png`（cerro）

## 相关代码搜索关键词

`squishiness`, `verticalSquish`, `TilesSquishiness`, `squishinessForQsExpansion`, `QSSquishiness`, `RevealEffect`, `verticalTactileSurfaceReveal`, `SquishTile`

---

## AviumUI vs AuroraAOSP 对比结论（2026-07-06）

### 架构路径差异（最关键）

| | AviumUI 参考（红米 K30 Pro） | AuroraAOSP cerro（Infinity 路线） |
|---|---|---|
| Shade 里 QQS 渲染 | `QuickSettings(qsSceneAdapter)` → **Legacy View** `QSImpl` / `QSTileViewImpl` | `QuickQuickSettings` → **Compose InfiniteGrid** `Tile.kt` |
| Squish 落到磁贴 | `TileLayout.setSquishinessFraction` + `QSTileViewImpl.updateHeight` | `TileSquishinessInteractor` → `Modifier.verticalSquish` |
| vendor 位置 | `vendor/auroraos/.../qs/ui/composable/QuickSettings.kt` + `QSSceneAdapter` | `source/.../shade/ui/composable/ShadeScene.kt` 直接用 Compose |

cerro 的 `apply-aurora-qs-infinity.sh` **没有**走 Avium 的 `QSSceneAdapter` 路线，也 **没有**应用 `pixel_shade_animation.py`。

### AuroraAOSP 具体缺什么

1. **下拉过程中 squishiness 数据源不对**  
   `QuickSettingsControllerImpl.updateExpansion()` 在 `expanded && !splitShade` 时直接 `squishiness = 1`，展开前半段磁贴几乎不挤。  
   仓库里有修复补丁 `vendor/auroraos/systemui/patches/pixel_shade_animation.py`（`squishinessForQsExpansion(qsExpansionFraction)`），但 **infinity 构建链未应用**（仅在 avium/evolution 脚本里）。

2. **Compose `verticalSquish` 算法不符合目标**  
   `SquishTile.kt` 是 **垂直居中压缩**（`scroll = (squishedHeight - expectedHeight) / 2`），不是「顶边固定、底边往上压」。

3. **没有行级联动挤压链**  
   Legacy `TileLayout.getRowTop()` 会按 squish 压缩行间距；Compose `VerticalSpannedGrid` **每格独立 squish**，没有「上一行底边 = 下一行顶边 + 固定空隙」的联动。

4. **多层磁贴内部分层动画不完整**  
   - Artist：`TileExpandable` 对外层整卡有 `verticalSquish`；`LargeTileContent` 又对 **图标背景 Box 单独** `verticalSquish`（中心压缩，与外层叠加）。  
   - **标签/图标不做位移**，只是外层/内层 scale。  
   - `AxLargeTileContent` 接收 `squishiness` 但 **内部未使用**。  
   - 目标：外层卡 + 图标背景一起挤，图标/文字 **只位移不缩放** —— **未实现**。

5. **Reveal/遮罩感**  
   Artist 有 `verticalTactileSurfaceReveal` + `verticalFadeContentReveal`（`Tile.kt`），但 `TileRevealFlag.isEnabled = false` 全局关闭。用户感知的「遮罩往下揭」可能来自展开 fraction / alpha / translation 与上述不完整 squish 的组合，而非完整 Pixel 挤压链。

6. **Avium Compose 树本身也把外层 squish 关掉了**  
   `vendor/aviumui/.../Tile.kt` 里 `TileExpandable(squishiness = { 1f })` —— 红米参考机的丝滑效果 **主要来自 Legacy View 路径**，不是 Avium 的 Compose Tile。

### 实现记录（2026-07-06）

- `pixel_shade_animation.py` 已打入 `QuickSettingsControllerImpl` + `apply-aurora-qs-infinity.sh`
- `SquishTile.kt`：顶边锚定 `verticalSquish` + `tileSquishContentOffset`（标签位移；图标 offset 已去掉以减错位）
- `CommonTile.kt` / `AxTileStyle.kt` / `Tile.kt`：外层 `TileExpandable` + 双目标磁铁区 `verticalSquish`
- 待验证：行级联动在 `VerticalSpannedGrid` 中是否随 squished height 自然生效

---

## 上下挤压（squish）机制说明（勿删改前必读）

### 数据流（从手指下拉到磁贴形变）

```
手指下拉 Shade
  → QuickSettingsControllerImpl.updateExpansion()
       计算 squishiness（0.1~1.0）
  → mQs.setQsExpansion(..., squishiness)
  → TileSquishinessInteractor / QS Compose ViewModel
  → ShadeScene: viewModel.setTileSquishiness(it)
  → InfiniteGrid Tile(squishiness = { value })
  → Modifier.verticalSquish(squishiness)  // 顶边固定、底边往上压
```

### squishiness 怎么算（`QuickSettingsControllerImpl`）

| 场景 | squishiness |
|------|-------------|
| 竖屏首次下拉（shade 未完全展开，`mShadeExpandedFraction < 1`） | `squishinessForQsExpansion(qsExpansionFraction)` = `0.1 + fraction * 0.9` |
| 通知已全开再拉全 QS / 全 QS 后上滑半通知半 QS | `1`（系统原样，不挤） |
| 锁屏 → 全 shade 过渡 | `LockscreenShadeTransitionController.getQsSquishTransitionFraction()` |
| 其他（如通知列表自己的 squish） | `NotificationStackScrollLayout.getNotificationSquishinessFraction()` |

**不要**在 `expanded && !splitShade` 分支里写死 `squishiness = 1`，否则下拉前半段磁贴不形变。

### Compose 侧形变（`SquishTile.kt` + `Tile.kt`）

1. **`verticalSquish`**（`approachLayout`）
   - lookahead 测**未挤压**高度；布局高度 = `高度 * squishiness`
   - 子节点 `place(0, 0)`：**顶边固定**，底边往上收（不是 AOSP 默认的居中压缩）

2. **应用层级**
   - **外层**：`TileExpandable` 整卡 `verticalSquish`
   - **内层**（WiFi/蓝牙等）：`LargeTileContent` 磁铁背景 Box 再 `verticalSquish`
   - **文字**：`LargeTileLabels` 可用 `tileSquishContentOffset` 做位移（不 scale）
   - **图标**：不再叠 `tileSquishContentOffset`（与顶锚 squish 叠加会错位）

3. **行间距**
   - `LazyVerticalGrid` / `VerticalSpannedGrid` 用挤压后的 cell 高度排布 → 上一行底 ≈ 下一行顶 + 固定 `TileArrangementPadding`（6dp）

### 明确不做 squish 的场景（用户要求）

- 已展开通知 + QS 后再展开**全部 QS 磁贴**
- **全 QS** 后上滑到半通知 / 半 QS
- 横屏 split shade（`mSplitShadeEnabled` 时 controller 走其他分支）

### 相关文件（改动画先查这些）

| 文件 | 作用 |
|------|------|
| `vendor/auroraos/systemui/patches/pixel_shade_animation.py` | 注入 `squishinessForQsExpansion` |
| `.../shade/QuickSettingsControllerImpl.java` | squishiness 源 |
| `.../infinitegrid/SquishTile.kt` | 顶锚挤压 modifier |
| `.../infinitegrid/Tile.kt` / `CommonTile.kt` / `AxTileStyle.kt` | 磁贴接线 |
| `.../shade/ui/composable/ShadeScene.kt` | `setTileSquishiness` |
| `backups/baselines/qs-squish-c7c9dfdb/` | squish 基线备份 |

### 参考 APK

| 版本 | SystemUI MD5 | 说明 |
|------|--------------|------|
| squish 首版 | `c7c9dfdb` | 双层 squish + 图标 offset（易错位） |
| squish 迭代 | `4ffac3b5` | 去图标 offset + shade 已开时不挤 |
| 横屏圆角满意版 | `a5a24087` | 见下节，**与 squish 独立** |

---

## 横屏 split-shade 通知圆角（满意基线 — 勿用错补丁）

### 一键恢复（改坏 / sync 后）

```bash
# 只打补丁 + 校验
bash scripts/restore-qs-landscape-split-shade.sh

# 从上次快照还原文件再打补丁
bash scripts/restore-qs-landscape-split-shade.sh --from-baseline

# 编译并热推到手机
bash scripts/restore-qs-landscape-split-shade.sh --build --push

# 满意后存快照（下次 --from-baseline 用）
bash scripts/backup-qs-landscape-split-shade.sh
```

校验脚本：`vendor/auroraos/systemui/patches/verify_qs_shade_landscape_fix.py`  
补丁：`vendor/auroraos/systemui/patches/qs_shade_visibility_fixes.py`（`apply-aurora-qs-infinity.sh` 也会调用）

### 必须满足

1. **背景顶边**：`mScrimController.setNotificationsBounds(left, top, ...)` — scrim 顶 = `top`，**禁止** 30dp 下压、`top - radius` 往上扩
2. **圆角仅努比亚**：`res/values/bools.xml` 默认 `config_nubia_split_shade_notification_rounded_corners=false`；cerro `SystemUIResCerro` overlay = `true`
3. **圆角逻辑**：仅当 `!mIsFullWidth && mSplitShadeEnabled && mNubiaSplitShadeRoundedCorners` 时：
   - `setNotificationScrimBottomRoundedCornersOnly(mScrimCornerRadius)` — scrim **仅底圆角、顶方角**
   - `notificationsScrimBottom = bottom + radius` — 补偿 ScrimDrawable 底边内缩，**视觉下边**与 QS 设置/电源底齐平
   - **NSSL** 保持 a5a24087：`topRadius`/`bottomRadius` 与 split shade 默认一致，**禁止**改为 0
4. **通知卡片**：NSSL 裁剪顶 = `getNotificationsClippingTopBounds(top)`，**禁止** `nsslTop = radius`、**禁止** 用圆角改卡片布局
5. **全机型保留**：左右分栏、NSSL 约束、`setIsFullWidth(false)` when split shade — 与努比亚 bool 无关

### 故意不要调用的补丁

- **`patch_qsc_split_shade_rounded_corners`**：会改 split-shade 优先分支、顶 padding、动卡片 — 与满意版冲突，**不要**加入 `main()`

### 参考 APK（2026-07-07 验证）

- SystemUI：`a30e770cced04b233aa2d98b898f8376`
- 更早基线：`a5a24087aa0575a0774e949a383bd509`
- SystemUIResCerro overlay：cerro `devices/nubia/cerro/overlay/SystemUIResCerro/res/values/bools.xml` = `true`


| 用途 | AviumUI | AuroraAOSP source |
|------|---------|-------------------|
| Shade 下拉 squish 计算 | `shade/QuickSettingsControllerImpl.java` | 同路径，未打 pixel 补丁 |
| Pixel squish 补丁 | N/A | `vendor/auroraos/systemui/patches/pixel_shade_animation.py`（未进 infinity） |
| Legacy 行/磁贴 squish | `qs/TileLayout.java`, `qs/tileimpl/QSTileViewImpl.kt` | 存在但未用于 cerro Compose shade |
| Compose squish 修饰符 | `infinitegrid/SquishTile.kt`（居中） | 同实现 |
| Compose 磁贴 | `infinitegrid/Tile.kt`（squish 禁用） | `Tile.kt`（外层 squish 开启 + reveal 可选） |
| Shade QQS 入口 | vendor `QuickSettings.kt` + `QSSceneAdapter` | `ShadeScene.kt` → `QuickQuickSettings` |
| Scene squish 插值 | `QuickSettings.SharedValues.TilesSquishiness` | 同（Gone 0.3 / Lockscreen 0 / Shade 1） |

