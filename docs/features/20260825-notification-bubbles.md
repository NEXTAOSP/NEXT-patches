# 通知消息气泡

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-25 |
| 开关 | `AURORA_NOTIF_BUBBLES=1` |
| Settings 键 | `Settings.Secure.aurora_notif_bubbles`（默认 0） |

## 1. 用户能看到什么

- **设置 → AuroraAOSP Plus → 外观 → 弹出通知以消息气泡打开**
- 打开后：本来会从顶部弹出（heads-up）的通知改为桌面长按菜单里那种 **消息气泡**（app bubble，和「消息气泡」快捷方式同一条 `IBubbles.showAppBubble` 路径）
- 下拉通知栏、把某条通知 **完全展开** 后，右上角展开箭头 **左侧** 出现同尺寸气泡按钮；点了以消息气泡打开该应用
- 没有可启动 Intent 的通知不显示按钮

打开功能开关时会顺便把系统 `notification_bubbles` 设为 1。

## 2. 为什么做成补丁

AOSP 会话气泡（`FLAG_BUBBLE` + shortcut）和桌面「消息气泡」不是一回事。后者走 **Bubble Anything / create-any-bubble**：`BubbleController.expandStackAndSelectBubble(Intent, UserHandle, EntryPoint, …)`。第一版误用会话气泡，还把 expand 按钮包进 LinearLayout，导致展开箭头点了等于点进通知、SystemUI 崩。

Avium 靠打开平台 aconfig `enable_create_any_bubble`。Voltage 这两个 flag 默认关，helper 为 false 时 **`expandStackAndSelectBubble(Intent)` 直接 return**，SystemUI 的 `showAppBubble` 变成空操作。若再 `maybePromoteHeadsUp` 返回 true，heads-up 也被吞掉，看起来「开关开了但什么都没有」。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| helper | `vendor/auroraos/systemui/src/.../AuroraNotificationBubbles.java` |
| 桌面同款 API | `vendor/auroraos/systemui/patches/patch_aurora_app_bubbles_api.py` |
| **create-any-bubble** | `vendor/auroraos/systemui/patches/patch_aurora_bubble_flag_helper.py` |
| 旧 NMS 回滚 | `vendor/auroraos/systemui/patches/patch_aurora_force_bubbles_nms.py`（干净树 no-op） |
| 布局 | `vendor/auroraos/systemui/patches/patch_notification_header_bubble_button.py` |
| SystemUI | `vendor/auroraos/systemui/patches/patch_aurora_notif_bubbles_systemui.py` |
| 设置 UI | Personalizations `aurora_appearance.xml` |
| apply | `scripts/apply-aurora-notif-bubbles.sh` |

MARKER：`AuroraOS: force notification bubbles` / `AuroraOS: header bubble button` / `AuroraOS: app bubble from notifications` / `AuroraOS: enable create-any-bubble`

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `Bubbles.java` / `BubbleController.BubblesImpl` | `expandStackAndSelectAppBubble(Intent, UserHandle)`，内部 `EntryPoint.NOTIFICATION_BUBBLE_BUTTON` |
| `BubbleFlagHelper.enableCreateAnyBubble()` | **强制 true**（Avium 同款平台能力；Voltage aconfig 关着） |
| `BubblesManager.showAppBubble` | 收起 shade 后走上面这条 |
| `notification_2025_*_header.xml` | **expand_button 保持原 include**；左侧并列 `aurora_header_bubble_button` |
| `NotificationHeaderViewWrapper` | 仅 **expanded** 且开关开时显示按钮；点击 `openAsAppBubble` |
| `HeadsUpManagerImpl.showNotification` | 开关开 **且** `enableCreateAnyBubble()` 才 `openAsAppBubble`；否则仍走 heads-up |
| `BubbleCoordinator` | `AuroraNotificationBubbles.init` |

**禁止**再 wrap expand_button。`NotificationHeaderView.HeaderTouchListener` 用 `expand_button.getLeft()` 的 header 坐标；嵌套后点箭头会落到通知 click。

## 5. 不要改

Rising 电源菜单 / `vendor/auroraos/systemui/rising-powermenu/`。不要再改 `BubbleExtractor` / NMS `FLAG_BUBBLE`。

## 6. 验证

必须重编 **framework-res + SystemUI**（布局在 framework-res）。只热推 SystemUI 修不好展开箭头。

```bash
bash scripts/apply-aurora-notif-bubbles.sh
# expand include 必须仍是 NotificationHeaderView 的直接子节点
grep -n 'notification_2025_expand_button' source/frameworks/base/core/res/res/layout/notification_2025_template_header.xml
```

真机：桌面长按应用 → 消息气泡 能开，则通知按钮应开出同一种气泡。展开箭头仍只负责展开/收起。

## 8. 搜索关键词

`AuroraNotificationBubbles`、`showAppBubble`、`expandStackAndSelectAppBubble`、`aurora_header_bubble_button`、`EntryPoint.NOTIFICATION_BUBBLE_BUTTON`
