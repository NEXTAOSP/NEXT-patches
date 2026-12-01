# ColorOS 内容原位放大（SystemUI spring 首批）

> **状态（2026-10-18）**：源码已改；热推 SystemUI 验收。

## 范围

| 改动 | 值 | 锚点 |
|------|----|------|
| `TransitionAnimator.DEFAULT_SPRING_PARAMS` | stiff **400** / damp **1.12** | Oplus Zoom `createSpringInner` bounce=-0.12 response≈0.3142 |
| `ActivityTransitionAnimator.TIMINGS.totalDuration` | **560** | 略慢于 AOSP 500 |

覆盖：通知/QS/系统用 `ActivityTransitionAnimator` 的 grow-from-view。  
**不覆盖**：第三方 App 内帖子默认侧滑进页（需 framework/WM；见 ColorOS_Launcher_REA feature）。

## 脚本

`vendor/plasmaos/systemui/patches/patch_coloros_content_expand_spring.py`

## 热推

```bash
SKIP_APPLY=1 bash scripts/build-systemui-only.sh   # 若无需 Rising apply
bash scripts/hotpush-systemui.sh
```
