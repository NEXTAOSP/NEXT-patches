# 通知消息气泡

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-25 |
| 开关 | `PLASMA_NOTIF_BUBBLES=1` |
| Settings 键 | `Settings.Secure.plasma_notif_bubbles`（默认 0） |

## 1. 用户能看到什么

- **设置 → PlasmaAOSP Plus → 外观 → 弹出通知以消息气泡打开**
- 打开后：本来会从顶部弹出（heads-up）的通知改为桌面长按菜单里那种 **消息气泡**（app bubble，和「消息气泡」快捷方式同一条 `IBubbles.showAppBubble` 路径）
- 下拉通知栏、把某条通知 **完全展开** 后，右上角展开箭头 **左侧** 出现同尺寸气泡按钮；点了以消息气泡打开该应用
- 没有可启动 Intent 的通知不显示按钮

打开功能开关时会顺便把系统 `notification_bubbles` 设为 1。

## 2. 为什么做成补丁

AOSP 会话气泡（`FLAG_BUBBLE` + shortcut）和桌面「消息气泡」不是一回事。后者走 **Bubble Anything / create-any-bubble**：`BubbleController.expandStackAndSelectBubble(Intent, UserHandle, EntryPoint, …)`。第一版误用会话气泡，还把 expand 按钮包进 LinearLayout，导致展开箭头点了等于点进通知、SystemUI 崩。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| helper | `vendor/plasmaos/systemui/src/.../PlasmaNotificationBubbles.java` |
| 桌面同款 API | `vendor/plasmaos/systemui/patches/patch_plasma_app_bubbles_api.py` |
| 旧 NMS 回滚 | `vendor/plasmaos/systemui/patches/patch_plasma_force_bubbles_nms.py`（干净树 no-op） |
| 布局 | `vendor/plasmaos/systemui/patches/patch_notification_header_bubble_button.py` |
| SystemUI | `vendor/plasmaos/systemui/patches/patch_plasma_notif_bubbles_systemui.py` |
| 设置 UI | Personalizations `plasma_appearance.xml` |
| apply | `scripts/apply-plasma-notif-bubbles.sh` |

MARKER：`PlasmaOS: force notification bubbles` / `PlasmaOS: header bubble button` / `PlasmaOS: app bubble from notifications`

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `Bubbles.java` / `BubbleController.BubblesImpl` | `expandStackAndSelectAppBubble(Intent, UserHandle)`，内部 `EntryPoint.NOTIFICATION_BUBBLE_BUTTON` |
| `BubblesManager.showAppBubble` | 收起 shade 后走上面这条 |
| `notification_2025_*_header.xml` | **expand_button 保持原 include**；左侧并列 `plasma_header_bubble_button` |
| `NotificationHeaderViewWrapper` | 仅 **expanded** 且开关开时显示按钮；点击 `openAsAppBubble` |
| `HeadsUpManagerImpl.showNotification` | 开关开则 `openAsAppBubble` 后 return，不再 HUN |
| `BubbleCoordinator` | `PlasmaNotificationBubbles.init` |

**禁止**再 wrap expand_button。`NotificationHeaderView.HeaderTouchListener` 用 `expand_button.getLeft()` 的 header 坐标；嵌套后点箭头会落到通知 click。

## 5. 不要改

Rising 电源菜单 / `vendor/plasmaos/systemui/rising-powermenu/`。不要再改 `BubbleExtractor` / NMS `FLAG_BUBBLE`。

## 6. 验证

必须重编 **framework-res + SystemUI**（布局在 framework-res）。只热推 SystemUI 修不好展开箭头。

```bash
bash scripts/apply-plasma-notif-bubbles.sh
# expand include 必须仍是 NotificationHeaderView 的直接子节点
grep -n 'notification_2025_expand_button' source/frameworks/base/core/res/res/layout/notification_2025_template_header.xml
```

真机：桌面长按应用 → 消息气泡 能开，则通知按钮应开出同一种气泡。展开箭头仍只负责展开/收起。

## 8. 搜索关键词

`PlasmaNotificationBubbles`、`showAppBubble`、`expandStackAndSelectAppBubble`、`plasma_header_bubble_button`、`EntryPoint.NOTIFICATION_BUBBLE_BUTTON`
